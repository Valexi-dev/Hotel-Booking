package com.luxury.hotel.service;

import com.luxury.hotel.dao.NotificationDao;
import com.luxury.hotel.dto.BookingDTO;
import com.luxury.hotel.dto.BookingRequest;
import com.luxury.hotel.dto.HotelAvailabilityDTO;
import com.luxury.hotel.dto.RoomAvailabilityDTO;
import com.luxury.hotel.exception.ApiException;
import com.luxury.hotel.security.AuthUser;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 预订业务逻辑，直接基于 JDBC 与手写事务实现。
 *
 * <p>创建预订、修改状态、取消预订都在显式事务中完成：先锁定房间（或预订）行，
 * 再校验日期冲突与状态流转，最后统一提交；出现异常则整体回滚，避免出现
 * 「订单改了、房间状态没改」这类半成功数据。</p>
 */
// 【文件导读】这是主站预订业务的核心类：查空房、创建订单、按用户/酒店查订单、变更订单状态（确认/入住/退房/取消）、取消退款，全部在这里完成。
// 业务入口（页面按钮 → 接口 → 本类）：
// 1) book.jsp 的支付向导点「确认支付」时，assets/js/booking-wizard.js 先 POST /api/bookings 创建待支付订单 → BookingServlet.doPost → createBooking；
// 2) hotel-detail.jsp 点「查询空房」→ GET /api/bookings/availability → BookingServlet → checkHotelAvailability，返回每间房可不可订及原因；
// 3) customer-dashboard.jsp 点「取消预订」→ PUT /api/bookings/{id}/cancel → BookingServlet → cancelBooking；
// 4) staff-dashboard.jsp 点「办理入住/退房」→ PUT /api/bookings/{id}/status → BookingServlet → updateBookingStatus；
// 5) 页面渲染路径：ViewServlet 的 /dashboard 调 getBookingsByUserId / findAll / findBookingsByHotelId 把订单放进 request 属性交给 JSP 显示；
// 登录接口 BookingServlet 的 GET /api/bookings/my 和 GET /api/bookings 也会调本类查询方法返回 JSON。
// 数据从哪里来：所有数据都通过 JDBC 直接访问 MySQL 的 bookings、users、rooms、hotels、promotions、payments、staff、notifications 表；
// DataSource（HikariCP 连接池）由 Servlet 的 init() 从 ServletContext 取出后通过构造器传进来（手写构造器注入，不是 Spring 的 @Autowired）。
// 做完交给谁：返回 BookingDTO / HotelAvailabilityDTO 给 Servlet，由 Servlet 用 Jackson 转成 JSON 给浏览器脚本，或由 ViewServlet 放进 request 交给 JSP；
// 写库结果（订单、房态、支付状态、通知）在事务提交后落到数据库，用户刷新页面或看通知中心就能看到。
// 并发与事务：创建订单先锁房间行再查冲突；改状态先锁订单行再锁房间行；两组操作都在显式事务里，成功才 commit，出错整体 rollback，
// 避免出现「订单改了、房态没改」或「两个请求同时订到同一间房」的问题。
// 权限边界：本类只管业务规则，不校验「谁在调用」；身份和角色权限由 BookingServlet（JWT 里的 AuthUser）和 ViewServlet 负责。
public class BookingService {

    /** 只有这些状态会占用房间，参与同期冲突判断。 */
    // OVERLAP_STATUS_FILTER 是拼进 SQL 的状态过滤片段 'PENDING','CONFIRMED','CHECKED_IN'，直接引用 BookingRules 里的常量，保证全系统只有一份定义。
    // private 表示只在本类内部使用；static 表示属于类而不是某个对象；final 表示赋值后不能再改。
    // 它会被拼进 hasOverlappingBooking 和 checkHotelAvailability 的 SQL：只有这三种状态的订单占着房间，会阻止同一房间同期再下单；
    // CANCELLED 和 COMPLETED 不占房，所以取消后同一日期可以马上再订。
    private static final String OVERLAP_STATUS_FILTER = BookingRules.OCCUPYING_STATUS_FILTER;

    // SELECT_BOOKING 是查询订单的统一 SELECT 语句前缀，被 findById、getBookingsByUserId、findAll、findBookingsByHotelId 复用，后面再拼接 WHERE / ORDER BY。
    // 它把 4 张表连起来查（JOIN ... ON 表示按外键关联）：bookings b 订单表、users u 下单用户表、rooms r 房间表、hotels h 酒店表。
    // 为什么要连表：页面上的订单卡片需要同时显示客人姓名/邮箱（users）、房号（rooms）、酒店名（hotels），一次查出来比逐条再查效率高。
    // 查出的列包括订单号、用户 id/邮箱/姓/名、房间 id/房号、酒店英文名/中文名/id、入住日、离店日、人数、总金额、下单时间、订单状态；
    // 注意 booking_date 是「下单时间」，不是入住日期，入住日期是 check_in_date。
    private static final String SELECT_BOOKING =
            "SELECT b.booking_id, b.user_id, u.email, u.first_name, u.last_name, b.room_id, "
                    + "r.room_number, h.hotel_name, h.hotel_name_zh, h.hotel_id, "
                    + "b.check_in_date, b.check_out_date, b.guest_count, b.total_amount, "
                    + "b.booking_date, b.booking_status "
                    + "FROM bookings b JOIN users u ON b.user_id = u.id "
                    + "JOIN rooms r ON b.room_id = r.room_id "
                    + "JOIN hotels h ON r.hotel_id = h.hotel_id";

    // dataSource 是数据库连接池（HikariCP 实现的 DataSource），本类每次要访问数据库时调用 dataSource.getConnection() 借一条连接，用完自动归还。
    // final 表示构造器里赋值后不能再指向别的连接池；private 表示外部不能直接拿它。
    // 本类没有用 Spring 的 @Autowired 注解，而是靠下面的构造器由 Servlet 手动把 dataSource 传进来，这叫构造器注入，好处是依赖一目了然、也方便测试时替换。
    // 谁创建本类：BookingServlet.init() 和 ViewServlet.init() 各自 new BookingService(dataSource)，其中 dataSource 来自 ServletContext 的全局属性。
    private final DataSource dataSource;
    // notificationDao 是站内通知的数据访问对象（DAO），负责往 notifications 表插入通知、查管理员/酒店员工的用户 id。
    // 它在构造器里用同一个 dataSource 创建，因此通知读写和订单读写走同一个连接池；传入事务连接时还能和订单写在同一个事务里。
    // 典型通知：下单成功通知用户待支付、状态变更通知、取消退款成功通知、通知管理员和对应酒店员工。
    private final NotificationDao notificationDao;

    // 构造器：public 表示 Servlet 可以创建本类实例；参数 dataSource 是连接池，由调用方从 ServletContext 取出后传入。
    // 这里没有 @Autowired 之类的框架注解，Spring 对照版才用注解自动注入；JSP 主站采用最直接的手工构造器注入，答辩时可以说清楚「谁 new 了我、参数从哪来」。
    // 构造器只做两件事：保存连接池引用、创建通知 DAO，不在这里打开连接，也不做任何数据库操作。
    public BookingService(DataSource dataSource) {
        this.dataSource = dataSource;
        // this.notificationDao 表示给「当前对象的字段」赋值，用来区分同名字段和参数；NotificationDao 只保存 dataSource，构造很轻，不会连接数据库。
        this.notificationDao = new NotificationDao(dataSource);
    }

    /**
     * 创建一笔待支付（PENDING）的预订，并返回落库后的订单。
     *
     * <p>校验顺序：先校验日期与人数——入住、离店都不能为空，离店必须晚于入住，
     * 入住日不早于今天，人数至少 1 人；再要求 roomId、userId 非空。之后在同一事务内
     * 先锁定房间行（{@code SELECT ... FOR UPDATE}），再依次确认房间存在、非维修中、
     * 人数不超过容量、所选区间没有重叠订单、下单用户存在。先锁房间再查冲突，
     * 是为了让同一房间的并发请求串行执行，避免两个请求同时通过冲突校验而重复预订。</p>
     *
     * <p>金额按「房价 × 住宿晚数」计算，晚数由 {@link BookingRules#nightsBetween} 得出，
     * 离店日不计入；若带促销码，则忽略大小写匹配状态为 ACTIVE 的促销标题，
     * 按折扣百分比一次性折减，促销不存在或已失效直接报 404。订单以 PENDING 状态写入，
     * 并在同一事务内给下单用户写一条通知，这条通知与订单同生共死；发给管理员/员工的通知
     * 由 {@link #safeNotifyAdminsAndStaff} 发出，其中捕获的 SQL 异常只记日志、不中断主流程。
     * 其余 SQL 异常与业务异常都会整体回滚。</p>
     *
     * <p>返回值是提交后用独立连接重新读取的订单，因此带有数据库生成的 booking_id 与下单时间。
     * 本方法不校验调用者身份，权限由上层接口负责：BookingServlet 中管理员可为任意用户下单，
     * 其他角色只能为自己的账号下单。</p>
     */
    // 创建一笔待支付（PENDING）订单，是 book.jsp 支付向导第一步「确认支付」最终调用的业务方法。
    // 参数 request 是 BookingServlet 把前端 JSON 反序列化得到的 BookingRequest，包含 userId、roomId、checkInDate、checkOutDate、guestCount、promoCode。
    // 返回 BookingDTO：包含数据库生成的 bookingId、下单时间 bookingDate、算好的 totalAmount 等，Servlet 以 HTTP 201 和 JSON 返回给 booking-wizard.js。
    // 抛出 SQLException 表示数据库层面出错（Servlet 会转成 500）；业务校验失败抛 ApiException（RuntimeException 的子类），由 BaseApiServlet 转成 400/404 JSON。
    // 金额例子（假设房间每晚 1288.00 元）：12-06 入住、12-09 离店住 3 晚，基础金额 3864.00 元；若优惠码折扣 20%，折后 3864.00 × (1 - 0.20) = 3091.20 元。
    // 老师可能追问：为什么下单时还要再查一次有没有冲突，页面不是已经查过空房了吗？答：页面查空房只是只读快照，不锁房；
    // 从查询到点支付之间别人可能已经订走。所以下单时在事务里锁住房间行再查一次，才是真正决定能不能订到的一步。
    public BookingDTO createBooking(BookingRequest request) throws SQLException {
        // 先把请求里的 3 个关键值取到局部变量，后面反复使用。LocalDate 是只带年月日的日期类型（例如 2026-12-06），不带时区和时分秒，适合表示入住/离店日期；
        // Integer guestCount 是包装类型，可能是 null，所以后面校验前必须先判空，不能直接当 int 用。
        LocalDate checkIn = request.getCheckInDate();
        LocalDate checkOut = request.getCheckOutDate();
        Integer guestCount = request.getGuestCount();
        // 第一步：先校验日期与人数（都不为空、离店晚于入住、入住日不早于今天、人数至少 1），任一不满足直接抛 400。
        // 为什么先校验日期再查数据库：这些条件不需要访问数据库就能判断，先挡住可以少占一次连接；
        // 注意 BookingServlet 在调本方法前也做过类似校验，但 Service 仍保留自己的校验，因为 Service 可能被其他入口直接调用，不能依赖上层。
        validateStay(checkIn, checkOut, guestCount);
        // 房间 id 和用户 id 是下单必需的外键，缺了无法写库，这里提前抛 400，提示缺 Room ID / User ID。
        if (request.getRoomId() == null) {
            throw new ApiException(400, "Room ID is required.");
        }
        if (request.getUserId() == null) {
            throw new ApiException(400, "User ID is required.");
        }

        // bookingId 在 try 代码块外面声明、在事务里面赋值：因为事务结束、连接关闭后还要用它重新查询刚创建的订单并返回，
        // 如果声明在 try 里面，出了 try 作用域就访问不到了。long 是 64 位整数，对应数据库 bigint 主键。
        long bookingId;
        // 这里用 try-with-resources 语法：圆括号里向连接池借一条 Connection，代码块执行完（无论正常结束还是抛异常）会自动 close，把连接还给连接池。
        // connection.setAutoCommit(false) 关闭「每条 SQL 自动提交」，从此开启一个显式事务：后面的插入、更新、通知都不会立刻生效，
        // 必须等 connection.commit() 才一起生效；中途任何异常都会走到 catch 里 connection.rollback() 全部撤销。
        // 为什么要事务：下单要同时写 bookings 一行、notifications 若干行，必须「要么都成功、要么都不写」，不能出现订单写进去了通知却没写、或者订单写一半的脏数据。
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // 先锁住房间行，保证同一房间的两个并发请求不能同时通过冲突校验而重复预订。
                // 第二步：锁定并读取房间行。loadRoomForUpdate 执行的是 SELECT ... FROM rooms ... WHERE room_id = ? FOR UPDATE，
                // FOR UPDATE 是 MySQL InnoDB 的行锁（排他锁）：锁住这间房对应的行，直到本事务提交或回滚才释放。
                // 并发例子：两个用户同时订同一间房，第一个请求拿到锁继续检查并插入订单；第二个请求会卡在这一行等待，
                // 等第一个提交后才继续执行后面的冲突查询，从而看到新订单并返回「所选日期不可订」，不会出现两个人都通过校验重复预订。
                // 如果两个请求订的是不同房间，锁的是不同的行，互不阻塞。返回值 RoomRow 是下面的 record 小对象，装着房号、房价、容量、房态、酒店名和酒店 id。
                RoomRow room = loadRoomForUpdate(connection, request.getRoomId());
                // 房间不存在（可能被删了或前端传了不存在的 id）→ 抛 404 业务异常；此时事务还没有写任何东西，catch 中回滚后原样抛出，Servlet 返回 404 JSON。
                if (room == null) {
                    throw new ApiException(404, "Room not found with id: " + request.getRoomId());
                }
                // 维修中的房间不能下单，抛 400。常量写在 equalsIgnoreCase 前面是为了防止 roomStatus 为 null 时出现空指针（常量.equals(变量) 的常见写法），忽略大小写更稳妥。
                // 如实说明：这里只拦 MAINTENANCE，不拦数据库里显示的 BOOKED / OCCUPIED；因为「某个日期区间能不能订」以 bookings 表的日期重叠为准，
                // 而不是看 rooms.room_status 这个可能过期的存储值（它可能只反映今天的状态）。
                if ("MAINTENANCE".equalsIgnoreCase(room.roomStatus())) {
                    throw new ApiException(400, "Room is under maintenance and cannot be booked.");
                }
                // 第三步：人数不能超过房间容量（rooms.capacity）。room.capacity() 可能为 null，所以先判断非空；guestCount 是 Integer，与 int 比较时会自动拆箱成基本类型。
                // 超员就抛 400，错误信息里带上房间容量；不过 book.jsp 的支付向导在创建订单失败时统一提示用户去订单页处理，并不直接展示这条英文 message。
                if (room.capacity() != null && guestCount > room.capacity()) {
                    throw new ApiException(400,
                            "Guest count exceeds the room capacity of " + room.capacity() + ".");
                }
                // 第四步：检查所选日期区间内，这间房有没有状态为 PENDING / CONFIRMED / CHECKED_IN 的重叠订单；有就抛 400「Room is not available for the selected dates.」。
                // 日期例子：已有订单 12-06 入住、12-09 离店（占 12-06、12-07、12-08 三晚）。新订单 12-09 入住、12-11 离店 → 不冲突，因为前客 12-09 上午退房，新客下午入住；
                // 新订单 12-08 入住、12-10 离店 → 冲突，因为 12-08 这一晚两人都要住；新订单 12-04 入住、12-06 离店 → 不冲突，新客 12-06 上午退房，前客下午入住。
                // 这一步在房间行锁之后执行，是事务里第一条普通查询，所以它建立的读快照能看到「排队等锁期间」别人已提交的订单。
                if (hasOverlappingBooking(connection, room.roomId(), checkIn, checkOut)) {
                    throw new ApiException(400, "Room is not available for the selected dates.");
                }
                // 第五步：确认下单用户存在。找不到抛 404；这里查出的 user 用于写订单外键和拼通知文案（名字、邮箱）。
                // 为什么本方法不检查「当前登录人是不是这个 userId」：那是权限问题，由 BookingServlet.doPost 负责：管理员可以为任意用户下单，其他角色只能为自己下单，越权会在进入本方法前就被 403 拦下。
                UserRow user = loadUser(connection, request.getUserId());
                if (user == null) {
                    throw new ApiException(404, "User not found with id: " + request.getUserId());
                }

                // 第六步：算住宿晚数和总金额。晚数交给纯规则 nightsBetween：离店日减入住日，离店日不计入；例如 12-06 到 12-09 得到 3。
                // 金额用 BigDecimal（精确十进制小数，适合表示钱）计算：单价 × 晚数，避免 double 浮点数的舍入误差。
                // 例：房价 1288.00 × 3 = 3864.00，写入 bookings.total_amount（decimal(10,2)）。
                long daysBetween = BookingRules.nightsBetween(checkIn, checkOut);
                // multiply 是 BigDecimal 的乘法；BigDecimal.valueOf(long) 把晚数转成 BigDecimal 再相乘，结果仍是 BigDecimal。
                // 为什么不用 double：double 用二进制近似表示小数，0.1 + 0.2 可能不等于 0.3；金额计算必须用十进制精确类型。
                BigDecimal totalAmount = room.pricePerNight().multiply(BigDecimal.valueOf(daysBetween));

                // 第七步：如果用户填了优惠码（非 null、去掉首尾空格后非空），就查活动并打折。
                // 折扣例子：原价 3864.00 元，折扣 20% → 折扣率 20 ÷ 100 = 0.20，乘数 1 - 0.20 = 0.80，折后 3864.00 × 0.80 = 3091.20 元。
                // 如实说明这里与优惠码校验接口的区别：页面第 3 步调 GET /api/promotions/verify/{code}（PromotionService.verifyPromoCode）会检查活动是否已开始、是否已过期，
                // 过期还会把状态改成 EXPIRED；但下单时本方法调用的 findActivePromotion 只按标题忽略大小写匹配且 status = 'ACTIVE'，并不检查 start_date / end_date。
                // 也就是说如果某个活动状态仍是 ACTIVE 但已过期（没人触发过 verify），下单时仍会按它的折扣计算；这是当前实现的真实边界，不要答辩时夸大成「下单时严格校验活动日期」。
                // 另外优惠码匹配的是 promotions.title 字段，系统没有单独的优惠码列。
                String promoCode = request.getPromoCode();
                if (promoCode != null && !promoCode.trim().isEmpty()) {
                    BigDecimal discountPercentage = findActivePromotion(connection, promoCode.trim());
                    // 查不到 ACTIVE 的对应活动（不存在、已停用或标题不匹配）→ 抛 404「Invalid or expired Promotion code」。
                    // 因为 ApiException 是 RuntimeException，会跳过 commit 进入 catch 回滚，不会留下半成品订单；前端收到 404 错误响应，book.jsp 向导会提示用户到订单页处理，不会静默忽略错误继续支付。
                    if (discountPercentage == null) {
                        throw new ApiException(404, "Invalid or expired Promotion code: " + promoCode);
                    }
                    // 折扣计算：BigDecimal.ONE 就是 1；divide(BigDecimal.valueOf(100)) 把百分比换成小数（20 → 0.20），
                    // 1 减去它得到乘数 0.80，再乘到总金额上。discount_percentage 在表里是 decimal(5,2) 两位小数，除以 100 不会产生除不尽的循环小数，所以这里不需要指定舍入方式。
                    BigDecimal discountMultiplier = BigDecimal.ONE
                            .subtract(discountPercentage.divide(BigDecimal.valueOf(100)));
                    totalAmount = totalAmount.multiply(discountMultiplier);
                }

                // 第八步：真正插入订单行。insertBooking 把状态写死为 PENDING（待支付），booking_date 写当前时间，并用 RETURN_GENERATED_KEYS 取回自增主键 booking_id。
                // 此时订单还在未提交的事务里，其他连接（包括其他用户查空房）看不到它；要等下面的 commit 之后才对外可见。
                bookingId = insertBooking(connection, room.roomId(), user.id(), checkIn, checkOut,
                        guestCount, totalAmount);

                // 第九步：给下单用户写一条站内通知，告诉他在哪家酒店、哪个房号有一笔待支付订单。注意这里传的是事务 connection，所以通知和订单同生共死：
                // 如果这条通知插入失败（SQLException），整个事务回滚，订单也不会存在——不会出现「订单创建了但用户没收到待支付提醒」的不一致。
                // 标题 New Booking Reservation 有特殊用途：支付成功后 PaymentService 会调用 NotificationDao.deletePendingPaymentNotifications 按这个标题删掉旧的待支付通知，避免通知中心残留。
                notificationDao.insert(connection, user.id(), "New Booking Reservation",
                        "Your reservation at " + room.hotelName() + ", Room " + room.roomNumber()
                                + " is pending payment.");
                // 第十步：通知管理员和该房间所属酒店的员工（通过 hotelId 找 staff.assigned_hotel 对应的登录账号）。
                // 这个方法内部捕获 SQLException 只记日志，不往外抛，所以通知管理员失败不会让订单创建失败；但正常插入的通知仍在本事务里，随 commit 一起提交。
                // 消息内容包含客人姓名、订单号、酒店名，方便后台人员知道有新订单。
                safeNotifyAdminsAndStaff(connection, room.hotelId(), "New Booking Created",
                        "Customer " + user.firstName() + " " + user.lastName() + " created booking ID #"
                                + bookingId + " for " + room.hotelName() + ".");

                // 第十一步：提交事务。到这里为止的订单插入、用户通知、管理员/员工通知一起生效，锁也在这时释放；之前排队等锁的请求可以继续执行。
                connection.commit();
                // 提交成功后连接在 try 结束时自动归还连接池；下面的 return 会重新借一条新连接查询订单，所以能读到已提交的数据。
            // catch (SQLException | RuntimeException e) 是多重捕获：数据库异常（SQLException）和运行时异常（包括 ApiException 业务异常）都进入这里。
            // 处理方式：先 rollbackQuietly 回滚整个事务（撤销可能已经执行的 insert、通知），再把原异常原样抛出。
            // 抛出后由 BaseApiServlet 统一处理：ApiException 按自带状态码（400/404）输出 JSON 错误信息，SQLException 变成 500。
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        // 最后一步：提交后用 findById(bookingId) 重新查库，返回包含自增 bookingId、bookingDate、联表酒店/房间/用户信息的 BookingDTO。
        // findById 返回 Optional<BookingDTO>（可能为空的小容器）：orElseThrow 表示「有值就取出，没有就抛异常」；
        // 这里的 Lambda 表达式 () -> new SQLException(...) 是延迟创建异常的方式，只有真的查不到时才执行。
        // 为什么重新查而不是自己拼 DTO：数据库生成的主键、下单时间、以及和表结构相关的字段以库里为准，重新查最准确。
        // 返回给 BookingServlet 后写 JSON（HTTP 201），booking-wizard.js 拿到 bookingId 后继续调用 POST /api/payments 完成支付。
        return findById(bookingId)
                .orElseThrow(() -> new SQLException("Created booking could not be reloaded"));
    }

    // 按订单号查询单个订单，查不到抛 404 ApiException。返回 BookingDTO（含联表用户、房间、酒店信息）。
    // 调用方：BookingServlet 的 GET /api/bookings/{id}；以及 ViewServlet 的 /book 页面续付场景（URL 带 bookingId 时读取原待支付订单）。
    public BookingDTO getBookingById(long bookingId) throws SQLException {
        return findById(bookingId)
                .orElseThrow(() -> new ApiException(404, "Booking not found with id: " + bookingId));
    }

    // 查询某个用户的全部订单，返回 List<BookingDTO>（列表，按顺序存放多个订单对象，没有订单时返回空列表而不是 null）。
    // 调用方：BookingServlet 的 GET /api/bookings/my（只返回当前登录用户自己的订单），以及 ViewServlet 的 /dashboard 客户面板，
    // 后者把结果放进 request 属性 bookings，由 customer-dashboard.jsp 用 JSTL 循环渲染成「我的预订」卡片。
    public List<BookingDTO> getBookingsByUserId(long userId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            // 在通用 SELECT 后拼接 WHERE b.user_id = ?（只查该用户的订单）和 ORDER BY b.booking_date DESC（按下单时间倒序，最新订单排最前）；
            // userId 作为参数绑定到 ? 占位符，而不是拼字符串，避免 SQL 注入。
            return query(connection, SELECT_BOOKING
                    + " WHERE b.user_id = ? ORDER BY b.booking_date DESC", userId);
        }
    }

    // 按「当前登录者身份」决定能看到哪些订单，供 BookingServlet 的 GET /api/bookings 使用（查看全部订单列表的接口）。
    // 参数 authUser 是 JwtAuthFilter 校验 JWT 后放进 request 属性的登录用户信息（id、email、role 等），不是从请求参数里读的，所以用户无法伪造。
    // 规则：未登录 401；ADMIN 看全部订单；角色不是 STAFF 一律 403；STAFF 还要去 staff 表按邮箱查档案，必须是 receptionist（前台接待员）才能看，
    // 而且只能看自己 assigned_hotel 所属酒店的订单，防止前台看到别家酒店的数据。
    // 失败后果：抛出的 401/403 ApiException 会被 BaseApiServlet 转成对应状态码和英文 message 返回给前端。
    public List<BookingDTO> getAllBookingsForUser(AuthUser authUser) throws SQLException {
        if (authUser == null) {
            throw new ApiException(401, "Unauthorized");
        }
        // 管理员分支：直接返回 findAll() 查出的全部订单，不分酒店。equalsIgnoreCase 忽略大小写比较角色字符串。
        if ("ADMIN".equalsIgnoreCase(authUser.getRole())) {
            return findAll();
        }
        if (!"STAFF".equalsIgnoreCase(authUser.getRole())) {
            throw new ApiException(403, "Forbidden");
        }
        // 普通 STAFF 分支：用登录邮箱去 staff 员工表查档案，拿到员工的 role（岗位）和 assigned_hotel（所属酒店）。
        // 为什么查表而不是直接用 JWT 里的 role：users 表里的角色只有 ADMIN / CUSTOMER / STAFF 三种，前台接待、经理等具体岗位记录在 staff 表里，所以要再查一次。
        // staff == null 说明这个账号虽然有 STAFF 角色，但员工表里没有对应档案，返回 403 拒绝访问。
        StaffRow staff = findStaffByEmail(authUser.getEmail());
        if (staff == null) {
            throw new ApiException(403, "Access Denied: Only registered staff members are authorized.");
        }
        // 岗位校验：把 staff.role 转成小写（Locale.ROOT 表示不依赖系统语言环境，避免土耳其语等地区大小写转换出问题），再判断是否包含 receptionist。
        // 用 contains 而不是 equals，是为了兼容类似 Front Desk Receptionist 这样的岗位写法；其他岗位（例如 Manager）会被 403 拒绝，提示只有前台接待员能访问前台操作面板。
        if (!staff.role().toLowerCase(Locale.ROOT).contains("receptionist")) {
            throw new ApiException(403,
                    "Access Denied: Only Receptionists are authorized to access the front-desk operations dashboard.");
        }
        // 校验通过后只返回该员工所属酒店的订单，实现「前台只看自己酒店」的数据隔离。
        return findBookingsByHotelId(staff.hotelId());
    }

    // 查询系统里的全部订单，按 booking_id 升序。调用方：ViewServlet 的管理员/前台面板（/dashboard）、以及 getAllBookingsForUser 的管理员分支。
    public List<BookingDTO> findAll() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            // 没有 WHERE 条件，直接查全部；ORDER BY b.booking_id 让订单按创建顺序稳定排列，方便页面展示和核对。
            return query(connection, SELECT_BOOKING + " ORDER BY b.booking_id");
        }
    }

    // 查询某一家酒店的全部订单。调用方：ViewServlet 的前台面板（按员工 assigned_hotel 过滤）和 getAllBookingsForUser 的接待员分支。
    public List<BookingDTO> findBookingsByHotelId(long hotelId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            // 按 hotels 表的 hotel_id 过滤（房间属于酒店，所以通过 h.hotel_id 就能筛出该酒店所有房间的订单）；hotelId 绑定到占位符，防止注入。
            return query(connection, SELECT_BOOKING + " WHERE h.hotel_id = ? ORDER BY b.booking_id", hotelId);
        }
    }

    /**
     * 按单人入住查询房间是否可订，等价于默认 {@code guestCount = 1} 的四参数重载。
     */
    // 三参数重载：不传人数时默认按 1 人入住来判断，直接调用下面的四参数版本。
    // 目前 BookingServlet 的 /api/bookings/check 接口会解析 guests 参数（缺省按 1）后调用四参数版本，这个三参数版本主要方便内部或测试以默认 1 人调用。
    public boolean checkAvailability(long roomId, LocalDate checkIn, LocalDate checkOut) throws SQLException {
        // 参数依次是房间 id、入住日、离店日，最后的 1 表示默认 1 位客人；返回 true 可订、false 不可订。
        return checkAvailability(roomId, checkIn, checkOut, 1);
    }

    /**
     * 查询指定房间在给定住宿区间内是否可订。
     *
     * <p>出现以下任一情况返回 false：日期为空或离店不晚于入住；房间不存在；
     * 房间处于维修状态；入住人数超过容量；存在状态为 PENDING、CONFIRMED 或 CHECKED_IN
     * 的重叠订单。重叠按左闭右开判断——已有订单的入住日早于本次离店日，且其离店日
     * 晚于本次入住日，因此「上一单当天离店、下一单当天入住」不算冲突。</p>
     *
     * <p>这是只读预检：不锁定房间行、不预留房间，结论只代表查询时的快照。真正下单时
     * {@link #createBooking} 会重新锁定房间行并再次校验，所以查询通过并不保证随后一定订得到，
     * 两次查询之间也可能被其他订单改变结果。</p>
     */
    // 查询单间房在指定日期和人数下是否可订，是「只读预检」：只查不改、不加锁、不预留房间，结果只代表这一瞬间的快照。
    // 入口：BookingServlet 的 GET /api/bookings/check?roomId=&checkIn=&checkOut=&guests=，返回 true/false 的 JSON。
    // 判断顺序：日期是否合法 → 房间是否存在且非维修 → 人数是否超容量 → 有没有重叠订单；任一不满足返回 false，全部通过才返回 true。
    // 和 createBooking 的区别：这里不加 FOR UPDATE 行锁，也不真正写订单；查询通过不代表随后一定订得到，因为两次操作之间可能被别人抢先下单。
    // 所以页面展示可订只是提示，最终能不能订到以 createBooking 加锁后的复核为准；另外本方法只返回 true/false，不说明不可订的原因（酒店维度的批量接口才会给原因）。
    // 如实说明：本方法不校验 guestCount 是否小于 1、也不校验入住日是否早于今天，这两项由 BookingServlet 在调用前校验（parseGuestCount 与 validateStayDates）。
    public boolean checkAvailability(long roomId, LocalDate checkIn, LocalDate checkOut, int guestCount)
            throws SQLException {
        // 日期为空，或者离店日不晚于入住日（同一天或倒过来），直接返回 false，避免后面算晚数或查区间时出错。
        // 服务层再判断一次是防御性做法，即使有人绕过 Servlet 直接调用本方法也不会得到错误结论。
        if (checkIn == null || checkOut == null || !checkOut.isAfter(checkIn)) {
            return false;
        }
        // 借一条连接，用完自动归还；这里没有 setAutoCommit(false)，所以是普通只读查询，不开启事务、不持锁。
        // loadRoom 执行的是不带 FOR UPDATE 的普通 SELECT，只读取房间信息；同一次查询里后续的冲突检查也复用这条连接。
        try (Connection connection = dataSource.getConnection()) {
            RoomRow room = loadRoom(connection, roomId);
            // 房间不存在或者处于维修状态，都视为不可订，返回 false。
            if (room == null || "MAINTENANCE".equalsIgnoreCase(room.roomStatus())) {
                return false;
            }
            // 人数超过房间容量返回 false；容量为 null 时跳过比较。与 createBooking 不同，这里用返回 false 表示失败，而不是抛异常。
            if (room.capacity() != null && guestCount > room.capacity()) {
                return false;
            }
            // 最后一步：没有重叠订单就返回 true，有重叠返回 false。hasOverlappingBooking 只统计 PENDING / CONFIRMED / CHECKED_IN 三种占房状态，
            // 并按左闭右开判断（前客离店日当天可以接新客入住）。注意这条查询没有锁，并发下结果可能很快过期。
            return !hasOverlappingBooking(connection, roomId, checkIn, checkOut);
        }
    }

    /**
     * 批量查询某酒店所有房间在给定区间、给定人数下的可订情况。
     *
     * <p>用一条 SQL 完成：相关子查询按房间统计冲突订单数，冲突条件同为左闭右开
     * （已有订单的入住日早于本次离店日，且其离店日晚于本次入住日），只统计会占用房间的状态。
     * 因此参数绑定顺序是「离店日、入住日、hotelId」，分别对应 SQL 中的
     * {@code check_in_date < ?}、{@code check_out_date > ?} 与 {@code r.hotel_id = ?}。</p>
     *
     * <p>每间房的原因按优先级取第一条：维修、超容量、已被预订，三者皆无才算可订，
     * 只有可订的房间计入 availableRooms。capacity 在表中为 NOT NULL，代码仍用
     * {@code wasNull} 防御性区分 SQL NULL 与 0，容量为空时跳过人数比较。
     * 结果用于列表展示，同样不锁定房间行，最终能否下单仍以 {@link #createBooking}
     * 加锁后的复核为准。</p>
     */
    // 批量查询某家酒店所有房间在指定日期区间、指定人数下的可订情况，一次返回每间房的结果和汇总数字。
    // 入口：hotel-detail.jsp 的「查询空房」表单 → GET /api/bookings/availability?hotelId=&checkIn=&checkOut=&guests= → BookingServlet → 本方法；
    // 返回 HotelAvailabilityDTO 由 Servlet 转成 JSON，页面脚本 applyRoomState 根据每间房的 available 和 reason 更新房态标签与「预订」按钮：
    // reason 为 MAINTENANCE 显示维修中、CAPACITY 显示人数超限、BOOKED 显示已被预订，按钮置灰不可点；availableRooms 为 0 时显示无房提示。
    // 数据来源：rooms 表查该酒店所有房间，再用相关子查询统计 bookings 表里每间房的冲突订单数；同样是只读快照，不锁房，最终能否下单仍以 createBooking 为准。
    // 如实说明：本方法假设调用方已经校验过日期合法（BookingServlet 的 validateStayDates 会检查离店晚于入住且入住日不早于今天），方法内部没有再校验日期顺序。
    public HotelAvailabilityDTO checkHotelAvailability(long hotelId, LocalDate checkIn, LocalDate checkOut,
                                                       int guestCount) throws SQLException {
        HotelAvailabilityDTO result = new HotelAvailabilityDTO();
        result.setHotelId(hotelId);
        result.setCheckIn(checkIn);
        result.setCheckOut(checkOut);
        result.setGuestCount(guestCount);

        // 这一条 SQL 同时完成「列出酒店所有房间」和「统计每间房冲突订单数」：外层查 rooms，括号里的相关子查询针对每一行房间统计 bookings；
        // 子查询条件：同一房间、状态在占房状态集合内、且 check_in_date < ? 并且 check_out_date > ?（左闭右开重叠条件）；子查询没有匹配时 COUNT(*) 返回 0。
        // 占位符顺序要特别小心：第 1 个 ? 在 check_in_date < ?，应绑定「新订单的离店日 checkOut」；第 2 个 ? 在 check_out_date > ?，应绑定「新订单的入住日 checkIn」；第 3 个是酒店 id。
        // 为什么这么对应：已有订单的入住日要早于新订单的离店日，已有订单的离店日要晚于新订单的入住日，两个条件同时成立才算重叠。
        // ORDER BY r.room_id 保证返回顺序稳定，页面房间列表不会每次乱跳。
        String sql = "SELECT r.room_id, r.room_number, r.capacity, r.room_status, "
                + "(SELECT COUNT(*) FROM bookings b WHERE b.room_id = r.room_id "
                + "AND b.booking_status IN (" + OVERLAP_STATUS_FILTER + ") "
                + "AND b.check_in_date < ? AND b.check_out_date > ?) AS conflicts "
                + "FROM rooms r WHERE r.hotel_id = ? ORDER BY r.room_id";
        // List 是有序、可重复的集合接口，ArrayList 是它常用的可自动扩容实现；这里准备把每个房间的结果依次放进去。
        // availableRooms 是计数器，统计可订房间数量，最后写进汇总字段。
        List<RoomAvailabilityDTO> rooms = new ArrayList<>();
        int availableRooms = 0;
        // try-with-resources 圆括号里可以同时声明多个资源（用分号隔开），代码块结束时按相反顺序自动关闭 PreparedStatement 和 Connection，异常时也会关。
        // statement.setQueryTimeout(10) 设置查询最多等 10 秒，防止慢查询把请求线程一直挂住；超时会抛 SQLException 由上层转成 500。
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            // 绑定三个占位符：第 1 个是 checkOut（对应 check_in_date < ?），第 2 个是 checkIn（对应 check_out_date > ?），第 3 个是 hotelId。
            // Date.valueOf(LocalDate) 把 Java 日期转成 JDBC 需要的 java.sql.Date；这里不能把入住离店顺序写反，否则冲突判断会完全相反。
            statement.setDate(1, Date.valueOf(checkOut));
            statement.setDate(2, Date.valueOf(checkIn));
            statement.setLong(3, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    // while (rs.next()) 每循环一次就取出一行房间记录，新建一个 RoomAvailabilityDTO 装这间房的结果，最后统一加进 rooms 列表。
                    RoomAvailabilityDTO room = new RoomAvailabilityDTO();
                    room.setRoomId(rs.getLong("room_id"));
                    room.setRoomNumber(rs.getString("room_number"));
                    // getInt 遇到数据库 NULL 时会返回 0，无法区分「容量是 0」和「容量为空」，所以紧跟一句 rs.wasNull() 判断刚才读的列是不是 NULL。
                    // wasNull() 为 true 就把容量设为 null，后续比较时跳过人数检查；表结构里 capacity 是 NOT NULL，这里属于防御性处理。
                    int capacity = rs.getInt("capacity");
                    room.setCapacity(rs.wasNull() ? null : capacity);
                    // reason 记录不可订的原因，为空表示可订。原因按固定优先级只取第一条：先看维修 MAINTENANCE，再看人数超容量 CAPACITY，最后看是否有冲突订单 BOOKED。
                    // 为什么要有优先级：一间维修房即使人数也超了，页面更应该提示「维修中」；按顺序判断能让提示稳定、可预期。
                    String reason = null;
                    // 优先级 1：读取 rooms.room_status 存储值，为 MAINTENANCE 就标维修，不再看后面条件。
                    // 这里只关心存储值是不是维修标记，其他房态（BOOKED/OCCUPIED 等）不参与判断，是否被订走以子查询 conflicts 的日期冲突结果为准。
                    if ("MAINTENANCE".equalsIgnoreCase(rs.getString("room_status"))) {
                        reason = "MAINTENANCE";
                    } else if (room.getCapacity() != null && guestCount > room.getCapacity()) {
                        reason = "CAPACITY";
                    } else if (rs.getLong("conflicts") > 0) {
                        reason = "BOOKED";
                    }
                    room.setReason(reason);
                    room.setAvailable(reason == null);
                    // 前面 setReason 写入原因、setAvailable(reason == null) 设为可订；这里只有可订的房间才让 availableRooms 加 1。
                    if (reason == null) {
                        availableRooms++;
                    }
                    rooms.add(room);
                }
            }
        }
        // 把每间房的结果和汇总数据装进 HotelAvailabilityDTO：totalRooms 是酒店房间总数，availableRooms 是可订数量；返回给 Servlet 序列化成 JSON。
        // 页面用 rooms 数组逐间更新标签和按钮，用 availableRooms / totalRooms 显示「可订 X / 共 Y 间」的汇总提示。
        result.setRooms(rooms);
        result.setTotalRooms(rooms.size());
        result.setAvailableRooms(availableRooms);
        return result;
    }

    /**
     * 变更订单状态，并同步房间状态与支付记录。
     *
     * <p>入参先 trim 再转大写，校验是否属于系统认可的状态。整个变更在一个事务内完成：
     * 先对订单行加锁（{@code FOR UPDATE}），读不到则 404；若新状态与当前状态相同，
     * 只补发通知，不重复走流转。状态确有变化时先按状态机校验
     * （PENDING → CONFIRMED/CANCELLED，CONFIRMED → CHECKED_IN/CANCELLED，
     * CHECKED_IN → COMPLETED），再锁定所属房间行，使同一房间的房态变更串行执行。</p>
     *
     * <p>两把锁之后会重新读取一次订单：这一步普通查询的快照建立在加锁之后，
     * 因而能看到等待锁期间其他请求已提交的结果，避免拿旧数据做后续校验。
     * 转为 CHECKED_IN 时额外校验入住窗口（不早于入住日、且未到离店日）、房间非维修，
     * 并且同房间没有其他在住订单。写回状态后调用 {@link RoomStatusService#refresh}
     * 依据当前预订情况刷新房态；转为 CANCELLED 时还会处理支付：已完成的支付改为
     * REFUNDED 并通知用户，仍待支付的改为 FAILED，没有支付记录则跳过。</p>
     *
     * <p>状态更新与用户通知在同一事务中提交，SQL 异常或业务异常都会整体回滚；
     * 发给管理员/员工的通知由 {@link #safeNotifyAdminsAndStaff} 发出，其异常只记日志、不影响本事务。
     * 维修中的房间不会被房态刷新改回，这个人工标记是刻意保留的。</p>
     */
    // 变更订单状态，并在同一事务里同步房态和支付记录；是前台「办理入住/办理退房」和用户「取消预订」共同走的核心方法。
    // 入口：staff-dashboard.jsp 按钮发 PUT /api/bookings/{id}/status（请求体 {status: 'CHECKED_IN'} 或 {status: 'COMPLETED'}）→ BookingServlet.doPut → 本方法；
    // cancelBooking 内部也会调用本方法并传 'CANCELLED'；管理员通过状态接口也可以改状态。权限校验在 Servlet 层（需要 STAFF 或 ADMIN），本方法不判断调用者。
    // 参数 bookingId 是订单号；rawStatus 是前端传来的原始状态字符串，可能带空格或小写，所以先规范化。返回更新后重新查库得到的 BookingDTO。
    // 合法状态流转（状态机）：PENDING 待支付 → CONFIRMED 已确认 / CANCELLED 已取消；CONFIRMED → CHECKED_IN 已入住 / CANCELLED；
    // CHECKED_IN → COMPLETED 已完成；CANCELLED 和 COMPLETED 是终点。支付成功由 PaymentService 负责把 PENDING 改成 CONFIRMED，不走本方法。
    // 例子：订单 #12 当前 CONFIRMED，前台点「办理入住」传 CHECKED_IN：校验在入住日期窗口内、房间非维修、同房间没有其他在住客人后改为 CHECKED_IN，房间刷新为 OCCUPIED。
    // 老师可能追问：为什么更新状态要先锁订单再锁房间？答：同一订单的并发修改先在订单行上排队；同一房间的不同订单要改房态时在房间行上排队，
    // 统一按「订单 → 房间」顺序加锁，避免同一房间两个订单同时被置为在住。
    public BookingDTO updateBookingStatus(long bookingId, String rawStatus) throws SQLException {
        // 先规范化输入：null 保持 null；否则去掉首尾空格并转成大写（Locale.ROOT 不依赖系统语言）。例如 " confirmed " 会变成 "CONFIRMED"。
        // 后面数据库比较和状态机判断都用规范化后的 status；但通知文案里仍然用了原始 rawStatus，属于当前实现的小细节。
        String status = rawStatus == null ? null : rawStatus.trim().toUpperCase(Locale.ROOT);
        // 白名单校验：不是系统认可的状态直接抛 400，避免把乱填的值写进 MySQL 的 enum 列导致数据库报错。
        if (!BookingRules.isValidStatus(status)) {
            throw new ApiException(400, "Invalid booking status: " + rawStatus);
        }

        // 开启显式事务：状态更新、房态刷新、支付状态变更、通知全部在同一个事务里，任何一步出错都整体回滚。
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // 第一步：对订单行加排他锁（SELECT ... FOR UPDATE），读出订单当前所属房间 roomId 和当前状态 status。
                // 加锁后其他想改同一订单的请求会等待，直到本事务提交或回滚；如果订单不存在返回 null，抛 404。
                // 返回值 BookingLock 是 record 小对象，用 locked.status()、locked.roomId() 取值。
                BookingLock locked = lockBooking(connection, bookingId);
                if (locked == null) {
                    throw new ApiException(404, "Booking not found with id: " + bookingId);
                }
                BookingDTO booking;
                // 分支判断：新状态和当前状态不同才执行流转；相同则走 else 分支，只重新读订单并补发通知，不重复校验状态机、不刷新房态、不处理退款。
                // 这样重复提交同一个状态不会报错（幂等），比如网络重试再次把 CONFIRMED 订单设为 CONFIRMED 仍然成功。
                if (!status.equals(locked.status())) {
                    // 第二步：按状态机校验能否从 locked.status() 变成 status，不合法抛 400，例如不能从 PENDING 直接变成 COMPLETED，也不能把 COMPLETED 改成 CANCELLED。
                    validateTransition(locked.status(), status);
                    // 按房间串行化房态流转，避免同一房间的两个订单同时被置为在住。
                    // 第三步：锁定该订单所属的房间行（SELECT room_status FROM rooms WHERE room_id = ? FOR UPDATE），并拿到房间当前存储的房态。
                    // 锁房间是为了让同一房间的房态变更串行执行，避免两个订单同时被办理入住；返回的 roomStatus 后面用于入住校验（是否维修）。
                    String roomStatus = lockRoom(connection, locked.roomId());
                    // 这次普通查询发生在两把锁之后，快照已包含「等待锁期间」其他请求提交的入住结果。
                    // 第四步：在两把锁都拿到之后，用普通查询重新读取完整订单信息（入住/离店日期、用户 id、房号、酒店 id 等，供后续校验和通知使用）。
                    // 为什么不用 locked 里的数据：locked 只有 room_id 和 status 两列，不够用；而且重新查询发生在加锁之后，
                    // 在 MySQL InnoDB 默认的可重复读隔离级别下，事务的读快照是在第一次普通查询时才建立，所以这次查询能看到「等锁期间」其他事务已提交的最新结果。
                    booking = findById(connection, bookingId)
                            .orElseThrow(() -> new ApiException(404,
                                    "Booking not found with id: " + bookingId));
                    // 只有转为已入住 CHECKED_IN 时才做额外校验：房间存在且非维修、入住/离店日期存在、今天在入住窗口内、同房间没有其他在住订单。
                    // 转为 COMPLETED（退房）或 CANCELLED（取消）不走这里；如实说明：退房在 Service 里除状态机外没有再校验日期，前台在客人实际离店时点击即可。
                    if ("CHECKED_IN".equals(status)) {
                        validateCheckIn(connection, booking, roomStatus);
                    }
                    // 第五步：执行 UPDATE bookings SET booking_status = ? WHERE booking_id = ?，把新状态写进数据库（还在事务里，未提交）。
                    updateBookingStatus(connection, bookingId, status);
                    // 第六步：在同一事务、同一条连接里刷新房间存储状态：有 CHECKED_IN 订单写 OCCUPIED，有覆盖今天的 CONFIRMED 订单写 BOOKED，否则写 AVAILABLE；
                    // 维修中的房间不会被改动。因为用的是同一个 connection，刷新时能读到刚才还没提交的订单状态变化。
                    RoomStatusService.refresh(connection, booking.getRoomId());
                    // 第七步：只有转为已取消 CANCELLED 才处理支付记录：已支付的改 REFUNDED 并通知用户，待支付的改 FAILED，没有支付记录则跳过。
                    // 放在状态更新和房态刷新之后、同一事务里执行，保证「订单取消」和「退款/支付失效」要么一起成功、要么一起回滚。
                    if ("CANCELLED".equals(status)) {
                        handleCancellationPayment(connection, booking);
                    }
                } else {
                    // else 分支（新状态与当前状态相同）：只重新读出订单用于发通知，不执行状态机校验、不刷新房态、也不处理支付。
                    booking = findById(connection, bookingId)
                            .orElseThrow(() -> new ApiException(404,
                                    "Booking not found with id: " + bookingId));
                }

                // 第八步：给订单所属用户写站内通知（同样在本事务里，失败会回滚状态变更）；消息里用原始 rawStatus 拼出更新后的状态，通知中心能看到。
                notificationDao.insert(connection, booking.getUserId(), "Booking Status Updated",
                        "Your booking reservation status for Room " + booking.getRoomNumber()
                                + " has been updated to " + rawStatus + ".");
                // 第九步：通知管理员和该订单所属酒店的员工；safeNotifyAdminsAndStaff 内部吞掉 SQLException 只记日志，失败不影响主事务。
                safeNotifyAdminsAndStaff(connection, booking.getHotelId(), "Booking Status Changed",
                        "Booking ID #" + bookingId + " status updated to " + rawStatus + ".");

                // 第十步：提交事务，订单状态、房态、支付记录（如取消时）、用户通知一起生效并释放订单行锁和房间行锁。
                connection.commit();
            // 任何数据库异常或业务异常（ApiException 也是 RuntimeException）都在这里回滚：状态、房态、支付、通知全部撤销，再把异常抛给 Servlet 统一转成 JSON 错误。
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        // 提交后用新连接重新查询订单并返回 BookingDTO；Servlet 以 200 JSON 返回，staff-dashboard.jsp 的脚本收到成功提示后约 0.6 秒刷新页面，
        // 用户会看到订单从「入住」列表移到「退房」列表，或从列表消失（已取消）。
        return findById(bookingId)
                .orElseThrow(() -> new SQLException("Updated booking could not be reloaded"));
    }

    /**
     * 由用户本人取消自己的订单。
     *
     * <p>先按订单号读出订单，再要求已登录且登录邮箱与订单邮箱一致，否则一律 403；
     * 已完成或已取消的订单不允许再取消。校验通过后转交 {@link #updateBookingStatus}，
     * 由后者在事务中重新加锁，执行状态流转、房态刷新以及退款或支付失效处理。</p>
     *
     * <p>因此这里的读取与判断不在事务内，只起快速失败的作用；
     * 真正的状态约束与并发控制仍然发生在 updateBookingStatus 里。</p>
     */
    // 用户本人取消自己的订单。入口：customer-dashboard.jsp 订单卡片上的「取消预订」按钮（只对 PENDING 和 CONFIRMED 显示），
    // 点击后浏览器先弹确认框，再发 PUT /api/bookings/{id}/cancel → BookingServlet → 本方法；返回取消后的 BookingDTO。
    // 流程：先读订单 → 校验已登录且登录邮箱与订单邮箱一致 → 拒绝已完成/已取消 → 交给 updateBookingStatus 改成 CANCELLED（内部重新加锁、校验状态机、刷新房态、处理退款）。
    // 如实说明：这里前面的读取和判断不在事务里，只起快速失败的作用；真正的状态约束与并发控制仍在 updateBookingStatus 的加锁事务里，
    // 例如两个人同时点取消，第二个请求在锁上等待后发现状态已经是 CANCELLED，与新状态相同，会走「同状态只补发通知」的分支，不会重复退款，也不会报错（幂等成功）。
    // 另外 CHECKED_IN（已入住）订单也不允许取消，但本方法没有单独列它，而是交给状态机返回 400「Booking status cannot change from CHECKED_IN to CANCELLED.」。
    public BookingDTO cancelBooking(long bookingId, AuthUser authUser) throws SQLException {
        // 先按订单号读订单；订单不存在时 getBookingById 会抛 404。
        BookingDTO booking = getBookingById(bookingId);
        // 身份校验：未登录，或登录用户的邮箱与订单上的下单邮箱不一致，一律抛 403 Forbidden。
        // AuthUser 来自 JwtAuthFilter 解析 JWT 后放入 request 的属性，前端改不了；这里用 equals 精确比较邮箱（区分大小写）。
        // 这意味着即使是管理员，也不能通过这个「用户取消」接口取消别人的订单；管理员要改状态走 PUT /status 接口。
        if (authUser == null || !booking.getUserEmail().equals(authUser.getEmail())) {
            throw new ApiException(403, "Forbidden");
        }
        // 已完成或已取消的订单直接抛 400「Booking cannot be cancelled」，给用户明确提示，不用等到状态机那一层。
        if ("COMPLETED".equals(booking.getBookingStatus()) || "CANCELLED".equals(booking.getBookingStatus())) {
            throw new ApiException(400, "Booking cannot be cancelled");
        }
        // 委托给 updateBookingStatus：重新在事务中锁订单和房间、按状态机校验、写 CANCELLED、刷新房态，并按支付情况把已支付改成 REFUNDED 或把待支付改成 FAILED，最后返回最新订单。
        return updateBookingStatus(bookingId, "CANCELLED");
    }

    // 私有查询方法：自己借连接按订单号查订单。返回 Optional<BookingDTO>——Optional 是 Java 用来表达「可能有值，也可能没有」的容器，
    // 调用方必须显式处理「没有」的情况（例如 orElseThrow 抛 404），比直接返回 null 更不容易漏判空指针。
    // 调用方：getBookingById（查不到转 404）、createBooking 提交后重查、updateBookingStatus 提交后重查。
    private Optional<BookingDTO> findById(long bookingId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return findById(connection, bookingId);
        }
    }

    // 重载版本：接收调用方已有的 connection，从而参与调用方的事务，能读到本事务里刚写入但还没提交的数据（例如 updateBookingStatus 里改完状态后重读）。
    // 内部复用 query 查询，结果列表为空返回 Optional.empty()，否则取第一条包成 Optional.of(...)。
    private Optional<BookingDTO> findById(Connection connection, long bookingId) throws SQLException {
        List<BookingDTO> bookings = query(connection, SELECT_BOOKING + " WHERE b.booking_id = ?", bookingId);
        return bookings.isEmpty() ? Optional.empty() : Optional.of(bookings.get(0));
    }

    // 对订单行加排他锁并读取房间 id 与当前状态：SELECT room_id, booking_status FROM bookings WHERE booking_id = ? FOR UPDATE。
    // FOR UPDATE 会让其他同样锁这一行的请求等待，直到本事务提交或回滚，用来串行化对同一订单的状态修改。
    // 查不到订单返回 null（调用方转 404）；查到则封装成 BookingLock 小对象返回。锁会一直持有到调用方 commit 或 rollback。
    private BookingLock lockBooking(Connection connection, long bookingId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT room_id, booking_status FROM bookings WHERE booking_id = ? FOR UPDATE")) {
            statement.setLong(1, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new BookingLock(rs.getLong("room_id"), rs.getString("booking_status"));
            }
        }
    }

    // 对房间行加排他锁并返回当前存储的 room_status：SELECT room_status FROM rooms WHERE room_id = ? FOR UPDATE。
    // 房间不存在时返回 null（调用方在入住校验里会转成 404）；锁同样持续到事务结束。用于让同一房间的房态变更串行执行。
    private String lockRoom(Connection connection, long roomId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT room_status FROM rooms WHERE room_id = ? FOR UPDATE")) {
            statement.setLong(1, roomId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /**
     * 办理入住的业务校验：只能在入住日到离店日之间办理，房间不能处于维修状态，
     * 且同一房间不能已有其他在住客人。
     */
    // 办理入住前的业务校验，只在订单转为 CHECKED_IN 时由 updateBookingStatus 调用（private 表示仅供本类内部使用）。
    // 参数：connection 是当前事务连接；booking 是加锁后重新读出的完整订单（取入住/离店日、房间 id、订单 id）；roomStatus 是 lockRoom 读到的房间存储房态。
    // 没有返回值；任何一项不满足就抛 ApiException（400 或 404），异常会让 updateBookingStatus 回滚整个事务，前台页面弹出失败提示且订单状态不变。
    // 检查顺序：房间存在 → 非维修 → 入住/离店日期存在 → 今天在入住窗口内 → 同房间没有其他在住客人。
    // 日期例子：订单 12-06 入住、12-09 离店。12-05 办理 → 报「不能早于入住日」；12-06 到 12-08 办理 → 允许；12-09 办理 → 报「已过离店日」。
    private void validateCheckIn(Connection connection, BookingDTO booking, String roomStatus)
            throws SQLException {
        // roomStatus 为 null 说明 lockRoom 没查到房间行（例如房间被删除），抛 404。
        if (roomStatus == null) {
            throw new ApiException(404, "Room not found with id: " + booking.getRoomId());
        }
        // 房间处于维修状态时不能办理入住，抛 400；即使订单已确认付款也一样，需要先把房间从维修改回正常。
        if ("MAINTENANCE".equalsIgnoreCase(roomStatus)) {
            throw new ApiException(400, "Room is under maintenance and cannot be checked in.");
        }
        // 取服务器当前日期（不带时分秒）作为「今天」；判断能否入住只比较日期，不比较具体钟点。
        LocalDate today = LocalDate.now();
        LocalDate checkIn = booking.getCheckInDate();
        LocalDate checkOut = booking.getCheckOutDate();
        // 订单日期缺失属于异常数据，抛 400，避免后面比较日期时空指针。
        if (checkIn == null || checkOut == null) {
            throw new ApiException(400, "Booking stay dates are missing.");
        }
        // 窗口校验：今天必须满足 入住日 <= 今天 < 离店日。不满足时再细分两种文案：今天早于入住日 → 提示不能提前入住；否则（今天已到或超过离店日）→ 提示已过离店日不能入住。
        // 这是业务层最后一道日期校验；页面上的按钮是否禁用由 ViewServlet 计算 checkInBlocked 控制，但即使绕过页面直接发请求，这里也会拦住。
        if (!BookingRules.isCheckInWindowOpen(today, checkIn, checkOut)) {
            throw new ApiException(400, today.isBefore(checkIn)
                    ? "Guest cannot check in before the scheduled check-in date."
                    : "Guest cannot check in after the scheduled check-out date.");
        }
        // 一间房同时只能有一位在住客人：检查同一房间是否存在别的 CHECKED_IN 订单，有就抛 400「Room already has an in-house guest.」。
        if (hasOtherCheckedInBooking(connection, booking.getRoomId(), booking.getBookingId())) {
            throw new ApiException(400, "Room already has an in-house guest.");
        }
    }

    // 查询同房间除本订单外是否还有 CHECKED_IN 状态的订单。参数 roomId 是房间 id，bookingId 是本订单 id（用 booking_id <> ? 把自己排除掉）。
    // SELECT booking_id ... LIMIT 1：只要找到任意一条就返回 true（rs.next() 有行即真），没有返回 false。
    private boolean hasOtherCheckedInBooking(Connection connection, long roomId, long bookingId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT booking_id FROM bookings WHERE room_id = ? AND booking_id <> ? "
                        + "AND booking_status = 'CHECKED_IN' LIMIT 1")) {
            statement.setLong(1, roomId);
            statement.setLong(2, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    // 通用的订单查询辅助方法：接收调用方的连接、完整 SQL 和可变参数 long... parameters（可以传 0 个、1 个或多个 long 参数）。
    // 关键步骤：prepareStatement 预编译 SQL → setQueryTimeout(10) 限制最多等 10 秒 → 循环把参数按顺序绑定到第 1、2、3... 个 ? → 执行查询 → 每行调用 map 转成 BookingDTO 加入列表。
    // 返回 List<BookingDTO>，没有结果时返回空列表（不是 null）；SQL 或数据库异常直接抛 SQLException 给上层。
    private List<BookingDTO> query(Connection connection, String sql, long... parameters) throws SQLException {
        List<BookingDTO> bookings = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            for (int i = 0; i < parameters.length; i++) {
                statement.setLong(i + 1, parameters[i]);
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    // ResultSet 可以理解成查询结果的游标，rs.next() 把游标移到下一行并返回是否还有行；每有一行就交给 map 转成一个 BookingDTO 放进列表。
                    bookings.add(map(rs));
                }
            }
        }
        return bookings;
    }

    // 把结果集的一行映射成 BookingDTO 对象：按列名从 rs 取值，再调用 DTO 的 setter 写入。列名要和 SELECT_BOOKING 里查出的列名一致。
    // 几个细节：日期列用 getDate 读出 java.sql.Date 再转成 LocalDate，时间列用 getTimestamp 转 LocalDateTime，转换前判空避免空指针；
    // userName 由 first_name 和 last_name 拼成；hotelNameZh 给中文界面显示酒店中文名；bookingDate 是下单时间，不是入住日期。
    private BookingDTO map(ResultSet rs) throws SQLException {
        BookingDTO dto = new BookingDTO();
        dto.setBookingId(rs.getLong("booking_id"));
        dto.setUserId(rs.getLong("user_id"));
        dto.setUserEmail(rs.getString("email"));
        // 取出用户的名和姓，分别放进 userFirstName、userLastName，再拼一个完整 userName。
        // 为什么要分开存：staff-dashboard.jsp 和 book.jsp 会根据界面语言调整姓和名的显示顺序，所以 DTO 里两个字段都保留。
        String firstName = rs.getString("first_name");
        String lastName = rs.getString("last_name");
        dto.setUserFirstName(firstName);
        dto.setUserLastName(lastName);
        // userName 是「名 + 空格 + 姓」的英文顺序拼接，供不区分语言的列表直接显示；users 表里 first_name、last_name 都是 NOT NULL。
        dto.setUserName(firstName + " " + lastName);
        dto.setRoomId(rs.getLong("room_id"));
        dto.setRoomNumber(rs.getString("room_number"));
        dto.setHotelName(rs.getString("hotel_name"));
        dto.setHotelNameZh(rs.getString("hotel_name_zh"));
        dto.setHotelId(rs.getLong("hotel_id"));
        // 数据库 date 列读出来是 java.sql.Date，转成 java.time.LocalDate 供业务代码使用；值为 SQL NULL 时保持 null。下面的 check_out_date 同理。
        Date checkIn = rs.getDate("check_in_date");
        dto.setCheckInDate(checkIn == null ? null : checkIn.toLocalDate());
        Date checkOut = rs.getDate("check_out_date");
        dto.setCheckOutDate(checkOut == null ? null : checkOut.toLocalDate());
        dto.setGuestCount(rs.getInt("guest_count"));
        dto.setTotalAmount(rs.getBigDecimal("total_amount"));
        // booking_date 是 datetime 类型（下单时间，含时分秒），读出 Timestamp 后转成 LocalDateTime；为 NULL 时 DTO 里保持 null。
        Timestamp bookingDate = rs.getTimestamp("booking_date");
        dto.setBookingDate(bookingDate == null ? null : bookingDate.toLocalDateTime());
        dto.setBookingStatus(rs.getString("booking_status"));
        return dto;
    }

    // 校验入住日期、离店日期和人数是否合法，只被 createBooking 调用。没有返回值，不合法直接抛 400 ApiException，消息会作为 JSON 的 message 显示给用户。
    // 四条规则按顺序检查：日期不能为空；离店日必须严格晚于入住日；入住日不能早于今天；人数不能为空且至少 1 人。
    // 为什么服务层还要校验：虽然 BookingServlet 的 validate() 也做了类似检查，但直接调用 Service 的其他代码或测试可能绕过 Servlet，业务规则不能只放在接口层。
    private void validateStay(LocalDate checkIn, LocalDate checkOut, Integer guestCount) {
        if (checkIn == null || checkOut == null) {
            throw new ApiException(400, "Check-in and check-out dates are required.");
        }
        // isAfter 表示严格晚于：同一天入住离店（等于）或离店早于入住都算不合法，因为至少要住 1 晚，也保证后面 nightsBetween 得到正数。
        if (!checkOut.isAfter(checkIn)) {
            throw new ApiException(400, "Check-out date must be after check-in date.");
        }
        // 入住日不能早于今天（isBefore 严格早于）；等于今天表示当天入住，是允许的，所以这里不拦。
        if (checkIn.isBefore(LocalDate.now())) {
            throw new ApiException(400, "Check-in date must be in the present or future.");
        }
        // 先判 null 再比较大小：guestCount 是 Integer，如果为 null 直接写 guestCount < 1 会自动拆箱并抛空指针，所以用 || 短路先挡空值；人数 0 或负数也不合法。
        if (guestCount == null || guestCount < 1) {
            throw new ApiException(400, "Guest count must be at least 1.");
        }
    }

    // 调用 BookingRules.isAllowedTransition 校验状态流转是否合法；不合法就抛 400，错误信息把 from 和 to 都带上，方便前台和排查问题。
    // 规则表：PENDING → CONFIRMED / CANCELLED；CONFIRMED → CHECKED_IN / CANCELLED；CHECKED_IN → COMPLETED；其余一律拒绝。
    private void validateTransition(String from, String to) {
        if (!BookingRules.isAllowedTransition(from, to)) {
            throw new ApiException(400,
                    "Booking status cannot change from " + from + " to " + to + ".");
        }
    }

    /**
     * 半开区间的冲突判断：已有订单满足 existing.check_in &lt; new.check_out 且
     * existing.check_out &gt; new.check_in 时，视为与新住宿区间重叠。
     * 在 createBooking 中本方法运行于房间行锁之后，是该事务的第一次一致性读，
     * 因此能看到锁授予之前已提交的全部订单。
     */
    // 判断指定房间在 [checkIn, checkOut) 这个左闭右开区间内是否已有占房订单。参数：连接、房间 id、新订单入住日、新订单离店日；有冲突返回 true。
    // SQL 条件：room_id = ? 且 booking_status IN ('PENDING','CONFIRMED','CHECKED_IN') 且 check_in_date < ? 且 check_out_date > ?，LIMIT 1 找到一条就返回。
    // 日期例子（已有订单 12-06 入住、12-09 离店）：新订单 12-09→12-11 不冲突（12-09 前客上午退房，新客下午入住，不共享夜晚）；
    // 新订单 12-08→12-10 冲突（12-08 这晚两人都要住）；新订单 12-04→12-06 不冲突（新客 12-06 上午退房，前客下午入住）。
    // 谁调用：createBooking 在拿到房间行锁之后调用，此时这是事务里第一条普通查询，读快照建立在锁之后，能看到等锁期间其他请求已提交的订单；
    // checkAvailability 也在不加锁的情况下调用它做只读预检。
    private boolean hasOverlappingBooking(Connection connection, long roomId, LocalDate checkIn,
                                          LocalDate checkOut) throws SQLException {
        // 参数绑定顺序与 SQL 中的问号一一对应：第 1 个是 roomId；第 2 个是 checkOut，对应 check_in_date < ?；第 3 个是 checkIn，对应 check_out_date > ?。
        // 特别容易写反：因为已有订单的入住日要早于新订单的离店日、已有订单的离店日要晚于新订单的入住日，所以先绑离店日再绑入住日。
        // 状态过滤用 OVERLAP_STATUS_FILTER 拼接，已取消和已完成的订单不参与冲突判断。
        String sql = "SELECT booking_id FROM bookings WHERE room_id = ? AND booking_status IN ("
                + OVERLAP_STATUS_FILTER + ") AND check_in_date < ? AND check_out_date > ? LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setLong(1, roomId);
            statement.setDate(2, Date.valueOf(checkOut));
            statement.setDate(3, Date.valueOf(checkIn));
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    // 读取房间信息的重载版本（不加锁），直接转调三参数版本并传 forUpdate = false；供只读的 checkAvailability 使用。
    private RoomRow loadRoom(Connection connection, long roomId) throws SQLException {
        return loadRoom(connection, roomId, false);
    }

    // 读取房间信息并加行锁的重载版本，转调三参数版本并传 forUpdate = true；供 createBooking 在下单前锁房使用。
    private RoomRow loadRoomForUpdate(Connection connection, long roomId) throws SQLException {
        return loadRoom(connection, roomId, true);
    }

    // 读取房间的统一实现：参数 connection 是调用方连接（可能在事务中），roomId 是房间 id，forUpdate 为 true 时在 SQL 末尾加 FOR UPDATE 行锁。
    // SQL 把 rooms 和 hotels 连起来查，因为下单和通知需要酒店名称（hotel_name）与酒店 id（hotel_id，用于找该酒店员工发通知）。
    // 返回 RoomRow 小对象（房间 id、房号、每晚价格、容量、存储房态、酒店英文名、酒店 id）；房间不存在返回 null，由调用方决定转 404 还是返回 false。
    private RoomRow loadRoom(Connection connection, long roomId, boolean forUpdate) throws SQLException {
        // SQL 由固定前缀拼接 (forUpdate ? " FOR UPDATE" : "") 组成：需要锁时变成 SELECT ... FOR UPDATE，不需要锁时就是普通查询。
        // 这是本文件里两种「读房间」共用同一段 SQL 的原因，避免加锁版和不加锁版字段不一致。
        String sql = "SELECT r.room_id, r.room_number, r.price_per_night, r.capacity, r.room_status, "
                + "h.hotel_name, h.hotel_id "
                + "FROM rooms r JOIN hotels h ON r.hotel_id = h.hotel_id WHERE r.room_id = ?"
                + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, roomId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                // getInt 读到 SQL NULL 会返回 0，所以紧跟 rs.wasNull() 判断上一列是否真的是 NULL；是 NULL 就存成 Integer 的 null，否则存实际整数。
                // 随后把这一行的 7 个字段一起传给 RoomRow 的构造器创建不可变小对象。
                int capacity = rs.getInt("capacity");
                Integer capacityValue = rs.wasNull() ? null : capacity;
                String roomStatus = rs.getString("room_status");
                String hotelName = rs.getString("hotel_name");
                long hotelId = rs.getLong("hotel_id");
                return new RoomRow(rs.getLong("room_id"), rs.getString("room_number"),
                        rs.getBigDecimal("price_per_night"), capacityValue, roomStatus, hotelName, hotelId);
            }
        }
    }

    // 按用户 id 查询下单用户的基本信息。参数 userId 用包装类型 Long，允许为 null（null 时直接返回 null，不查库）。
    // 只查 id、email、first_name、last_name 四列，不查 password 等敏感列，遵循最小必要原则；查不到返回 null，由调用方转 404。
    // 返回 UserRow 小对象，供 insertBooking 写 user_id 外键、拼通知文案里的客人姓名。
    private UserRow loadUser(Connection connection, Long userId) throws SQLException {
        if (userId == null) {
            return null;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, email, first_name, last_name FROM users WHERE id = ?")) {
            statement.setLong(1, userId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new UserRow(rs.getLong("id"), rs.getString("email"),
                        rs.getString("first_name"), rs.getString("last_name"));
            }
        }
    }

    // 按优惠码查询当前可用的折扣百分比。参数 code 是去掉首尾空格后的优惠码（实际匹配 promotions.title 标题列）；返回折扣百分比（例如 20.00），找不到返回 null。
    // 匹配规则：LOWER(title) = LOWER(?) 忽略大小写比较标题，并且 status = 'ACTIVE'，LIMIT 1 取一条。
    // 如实说明：这条 SQL 没有检查 start_date / end_date，也没有把过期活动顺手改成 EXPIRED；页面校验接口 PromotionService.verifyPromoCode 才检查日期。
    // 所以若某个活动状态仍是 ACTIVE 但已过期，下单时仍会按它的折扣计算；如果活动还没到开始日期但状态是 ACTIVE，verify 会拒绝而这里会接受。这是主站实现的真实限制。
    private BigDecimal findActivePromotion(Connection connection, String code) throws SQLException {
        // LOWER(?) 把绑定的参数转小写，和 LOWER(title) 比较，实现不区分大小写；status = 'ACTIVE' 是写死的字符串条件，不是占位符。
        // rs.next() 有结果就返回 discount_percentage 列（BigDecimal 类型），没有结果返回 null，调用方据此判断优惠码无效。
        String sql = "SELECT discount_percentage FROM promotions WHERE LOWER(title) = LOWER(?) "
                + "AND status = 'ACTIVE' LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, code);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getBigDecimal("discount_percentage") : null;
            }
        }
    }

    // 向 bookings 表插入一笔新订单，并返回数据库生成的自增 booking_id。参数依次是事务连接、房间 id、用户 id、入住日、离店日、人数、总金额。
    // SQL 里 booking_status 直接写死为 'PENDING'（新订单一律待支付）；booking_date 绑定当前时间 LocalDateTime.now()；其余 6 个字段用占位符绑定。
    // 本方法不提交事务，运行在调用方 createBooking 的事务里；插入的行在 commit 前对其他连接不可见。
    // 返回值来自 RETURN_GENERATED_KEYS：如果取不到（理论上的异常情况）返回 0L，调用方随后重查会因查不到而抛 SQLException。
    private long insertBooking(Connection connection, long roomId, long userId, LocalDate checkIn,
                               LocalDate checkOut, Integer guestCount, BigDecimal totalAmount) throws SQLException {
        String sql = "INSERT INTO bookings (booking_date, booking_status, check_in_date, check_out_date, "
                + "guest_count, total_amount, room_id, user_id) VALUES (?, 'PENDING', ?, ?, ?, ?, ?, ?)";
        // prepareStatement 的第二个参数 Statement.RETURN_GENERATED_KEYS 告诉 JDBC 驱动：执行 INSERT 后要能取回自增主键。
        // 占位符按列顺序绑定：1 下单时间、2 入住日、3 离店日、4 人数、5 总金额、6 房间 id、7 用户 id；setQueryTimeout(10) 防止插入卡住超过 10 秒。
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setQueryTimeout(10);
            statement.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now()));
            statement.setDate(2, Date.valueOf(checkIn));
            statement.setDate(3, Date.valueOf(checkOut));
            statement.setInt(4, guestCount);
            statement.setBigDecimal(5, totalAmount);
            statement.setLong(6, roomId);
            statement.setLong(7, userId);
            statement.executeUpdate();
            // getGeneratedKeys 返回只含自增主键的结果集；keys.next() 有值就取第一列作为 bookingId，没有就返回 0L。
            try (ResultSet keys = statement.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : 0L;
            }
        }
    }

    // 真正执行状态更新的私有方法：UPDATE bookings SET booking_status = ? WHERE booking_id = ?。
    // 这里不再加 AND booking_status = 旧状态 之类的条件，因为调用前已经在行锁保护下用状态机校验过；订单必然存在（lockBooking 已确认），所以也不检查影响行数。
    // 与公有方法 updateBookingStatus(long, String) 同名但参数不同，属于方法重载，靠参数列表区分。
    private void updateBookingStatus(Connection connection, long bookingId, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE bookings SET booking_status = ? WHERE booking_id = ?")) {
            statement.setString(1, status);
            statement.setLong(2, bookingId);
            statement.executeUpdate();
        }
    }

    // 订单取消时同步处理对应的支付记录，只在 updateBookingStatus 转为 CANCELLED 时调用。参数 connection 是当前事务连接，booking 是取消后的订单信息（取订单号、用户 id、房号）。
    // 为什么最多只有一条支付记录：payments 表的 booking_id 有唯一约束（一个订单对应一笔支付）。
    // 处理规则：没有支付记录 → 什么都不做；已支付 COMPLETED → 改为 REFUNDED 并给用户发退款通知；待支付 PENDING → 改为 FAILED；其他状态（FAILED/REFUNDED）不动。
    // 如实说明：这里所谓「退款」只是把 payments.payment_status 改成 REFUNDED 并写通知，系统支付本身是模拟支付，没有接真实银行或第三方退款接口，不会产生真实资金流转。
    // 所有更新都在调用方事务里，和订单状态改成 CANCELLED 一起提交或一起回滚。
    private void handleCancellationPayment(Connection connection, BookingDTO booking) throws SQLException {
        String select = "SELECT payment_id, amount, payment_status FROM payments WHERE booking_id = ?";
        Long paymentId = null;
        BigDecimal amount = null;
        String paymentStatus = null;
        try (PreparedStatement statement = connection.prepareStatement(select)) {
            statement.setLong(1, booking.getBookingId());
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    paymentId = rs.getLong("payment_id");
                    amount = rs.getBigDecimal("amount");
                    paymentStatus = rs.getString("payment_status");
                }
            }
        }
        // paymentId 仍是 null 说明该订单还没有任何支付记录（例如未付款的待支付订单直接取消），直接返回，不用改支付表。
        if (paymentId == null) {
            return;
        }
        // 已完成的支付改为 REFUNDED，并给用户写一条通知，文案包含退款金额 ¥amount 和房号；这条通知也在同一事务里。
        if ("COMPLETED".equals(paymentStatus)) {
            updatePaymentStatus(connection, paymentId, "REFUNDED");
            notificationDao.insert(connection, booking.getUserId(), "Booking Refund Processed",
                    "Your payment of ¥" + amount + " for Room " + booking.getRoomNumber()
                            + " has been successfully refunded to your original payment method.");
        // 待支付的支付记录改为 FAILED，表示这笔支付不会再成功；这个分支没有额外给用户发通知，用户收到的通知来自状态变更那一步。
        } else if ("PENDING".equals(paymentStatus)) {
            updatePaymentStatus(connection, paymentId, "FAILED");
        }
    }

    // 私有辅助方法：UPDATE payments SET payment_status = ? WHERE payment_id = ?，用于取消时把支付改为 REFUNDED 或 FAILED；复用调用方事务连接。
    private void updatePaymentStatus(Connection connection, long paymentId, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE payments SET payment_status = ? WHERE payment_id = ?")) {
            statement.setString(1, status);
            statement.setLong(2, paymentId);
            statement.executeUpdate();
        }
    }

    // 按邮箱查询 staff 员工表里的岗位和所属酒店，供 getAllBookingsForUser 判断 STAFF 账号是不是前台接待员、属于哪家酒店。
    // 注意它自己向连接池借了一条连接（不在调用方事务里），用完自动归还；SQL 只查 role 和 assigned_hotel 两列。
    // 查不到返回 null（调用方转 403）；查到返回 StaffRow 小对象。
    private StaffRow findStaffByEmail(String email) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT role, assigned_hotel FROM staff WHERE email = ?")) {
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new StaffRow(rs.getString("role"), rs.getLong("assigned_hotel"));
            }
        }
    }

    // 给管理员和指定酒店的员工批量写站内通知。参数：事务连接、酒店 id、通知标题、通知正文。
    // 名字里的 safe 表示「安全调用、不向外抛 SQLException」：内部用 try/catch 包住，失败只通过 SLF4J 记录错误日志，不让预订或状态变更主流程失败。
    // 做法：先查所有管理员（users 表 role = 'ADMIN' 的 id），逐个插入通知；再查该酒店员工对应的用户 id（staff 表按 assigned_hotel 过滤后按邮箱关联 users），逐个插入。
    // 它传的是调用方的事务连接，所以成功的通知会和主业务一起提交；但要注意：如果循环中途某条插入失败，前面已经插入的通知不会撤销，仍会随主事务提交，只是后面的通知被跳过。
    // 另外这里只捕获 SQLException，不捕获运行时异常；MySQL 下单条 SQL 失败默认只影响该语句、不会自动把整个事务标记为必须回滚，所以主流程可以继续 commit。
    private void safeNotifyAdminsAndStaff(Connection connection, long hotelId, String title, String message) {
        try {
            // 增强 for 循环（for-each）：遍历 findAdminUserIds 返回的 List<Long> 管理员用户 id 列表，对每个 id 调 notificationDao.insert 写一条通知。
            for (Long adminId : notificationDao.findAdminUserIds(connection)) {
                notificationDao.insert(connection, adminId, title, message);
            }
            // 再遍历该酒店的员工用户 id：NotificationDao 用 staff JOIN users ON u.email = s.email 找到登录账号，只通知 assigned_hotel 等于本房间所属酒店的员工。
            for (Long staffUserId : notificationDao.findStaffUserIdsForHotel(connection, hotelId)) {
                notificationDao.insert(connection, staffUserId, title, message);
            }
        // 捕获通知过程中的 SQL 异常，用 SLF4J 的 LoggerFactory 取得日志器记录 error（包含异常堆栈），然后吞掉异常继续主流程；这就是「通知失败不影响下单/改状态」的实现位置。
        } catch (SQLException e) {
            // 与原有实现一致：通知下发失败不能影响预订主流程，只记录日志。
            org.slf4j.LoggerFactory.getLogger(BookingService.class)
                    .error("Failed to send admin/staff notifications", e);
        }
    }

    // 安全回滚辅助方法：调用 connection.rollback() 撤销当前事务里所有未提交的改动。
    // 为什么叫 quietly（安静地）：rollback 本身也可能抛 SQLException，这里把它忽略，避免新异常覆盖掉真正的业务异常或原始 SQL 异常。
    // 回滚后连接会在 try-with-resources 结束时关闭并归还连接池，连接池会负责清理这条连接的状态。
    private void rollbackQuietly(Connection connection) {
        try {
            // 真正执行回滚；如果回滚失败，catch 里什么都不做，只留注释说明原因。
            connection.rollback();
        } catch (SQLException ignored) {
            // 回滚本身可能再抛异常，这里忽略，避免掩盖原始业务异常
        }
    }

    // record 是 Java 16 引入的「不可变数据载体」写法：编译器自动生成构造器、访问器 roomId()/status()、equals、hashCode、toString。
    // 它和 JavaBean 不同：字段是 private final 且没有 setter，只用来在类内部临时装几个值，不会被 JSP 通过 EL 读取。
    // BookingLock 装的是 lockBooking 查出的订单所属房间 id 和当前状态；下面三个 record 同理，都是本类私有的小袋子，用来减少 Map 或重复查询。
    private record BookingLock(long roomId, String status) {
    }

    // RoomRow 装 loadRoom 查出的房间与酒店信息：房间 id、房号、每晚价格、容量（可能为 null）、存储房态、酒店英文名、酒店 id；用 room.pricePerNight() 这种访问器取值。
    private record RoomRow(long roomId, String roomNumber, BigDecimal pricePerNight, Integer capacity,
                           String roomStatus, String hotelName, long hotelId) {
    }

    // UserRow 装 loadUser 查出的下单用户信息：用户 id、邮箱、名、姓，用于写订单外键和拼通知文案。
    private record UserRow(long id, String email, String firstName, String lastName) {
    }

    // StaffRow 装 findStaffByEmail 查出的员工档案：岗位字符串 role（判断是否包含 receptionist）和所属酒店 id（过滤订单范围）。
    private record StaffRow(String role, long hotelId) {
    }
}
