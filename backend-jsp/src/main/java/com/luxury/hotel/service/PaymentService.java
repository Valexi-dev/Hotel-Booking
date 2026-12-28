package com.luxury.hotel.service;

import com.luxury.hotel.dao.NotificationDao;
import com.luxury.hotel.dto.PaymentDTO;
import com.luxury.hotel.dto.PaymentRequest;
import com.luxury.hotel.exception.ApiException;
import com.luxury.hotel.security.AuthUser;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 支付业务逻辑。关键规则：只有本人、状态为 PENDING、且入住日未过的订单可以支付；
 * 支付金额以数据库中的订单总额为准（前端传入必须一致）；支付成功即把订单置为
 * CONFIRMED 并刷新房态，以上步骤在同一事务中完成，异常则整体回滚。
 */
// 【文件导读】PaymentService 是主站「支付」这一步的业务层：页面不直接查库，而是由 /api/payments/* 接口（PaymentServlet）把请求交给它，
// 再由它用 JDBC 读写 payments、bookings、rooms、hotels、notifications 这几张表。
// 业务入口有两条：① 预订向导 /book 第 5 步点击「确认支付」时，booking-wizard.js 先 POST /api/bookings 建一笔 PENDING 订单，再 POST /api/payments 提交 bookingId、amount、paymentMethod；
// 「我的订单」/dashboard 里的「立即支付」会跳到 /book?bookingId=xxx 复用同一笔待支付订单，同样只调 POST /api/payments（失败可在原页重试，不会重复建单）。
// ② 管理员接口：GET /api/payments 查看全部支付、GET /api/payments/booking/{id} 按订单查支付、POST /api/payments/{id}/refund 退款。
// 数据来源：DataSource（HikariCP 连接池，由 DataSourceListener 启动时放进 ServletContext）借连接；当前用户 authUser 由 JwtAuthFilter 解析 JWT 后放进 request 属性，再经 PaymentServlet 传进来。
// 做完交给谁：成功返回 PaymentDTO，PaymentServlet 以 HTTP 201 + JSON 写回浏览器，向导用其中的 transactionId 填收据编号；
// 同时在同一事务里把订单 PENDING 改为 CONFIRMED、刷新房态、给用户写一条站内通知，用户刷新 /dashboard 后订单状态和铃铛通知都会变。
// 重要前提：这是「模拟支付」，没有接真实银行或第三方网关，不会真的扣钱；支付成功只是校验通过后改数据库。
// 阅读顺序建议：先看 processPayment（主流程），再看 refundPayment（退款），最后看下面一组私有查询/更新小方法。
public class PaymentService {

    // static final 常量：static 表示属于类而不是某个对象，final 表示赋值后不能再改；
    // 把查询列清单抽成常量，getAllPayments、findById、findByBookingId 三处拼 SQL 时共用，改列名只改一处。
    // 注意它只写到 FROM payments，后面的 WHERE、ORDER BY 由各方法自己拼接。
    private static final String SELECT_PAYMENT =
            "SELECT payment_id, booking_id, amount, payment_method, transaction_id, payment_status, payment_date "
                    + "FROM payments";

    // 两个字段都用 private final：private 表示只有本类能访问，final 表示构造完成后不能再指向别的对象。
    // dataSource 是数据库连接池（HikariCP），每次 dataSource.getConnection() 借一条连接，用完由 try-with-resources 自动归还；
    // notificationDao 是通知表的访问对象（DAO），本类不直接写 notifications 的 SQL，而是复用它的 insert 和 deletePendingPaymentNotifications。
    // 依赖注入（这里是构造器注入）：PaymentServlet 在 init() 里 new PaymentService(dataSource) 把连接池传进来，而不是让本类自己创建连接池；
    // 这样换数据库配置或写测试时只改外部传入的对象，本类不用动。
    private final DataSource dataSource;
    private final NotificationDao notificationDao;

    // 构造器：创建 PaymentService 时接收一个 DataSource 存到字段，并顺手 new 一个 NotificationDao 共用同一个连接池。
    // 因为 NotificationDao.insert(connection, ...) 支持传入已有连接，所以通知写入能和支付更新放在同一个事务里。
    public PaymentService(DataSource dataSource) {
        this.dataSource = dataSource;
        this.notificationDao = new NotificationDao(dataSource);
    }

    // 核心方法：处理一次支付请求（POST /api/payments）。
    // 参数 request：PaymentServlet 用 Jackson 从请求体 JSON 解析出的 PaymentRequest，包含 bookingId、amount、paymentMethod，银联还会带 cardNumber、cvv、expiryDate。
    // 参数 authUser：当前登录用户（JwtAuthFilter 解析令牌后查库得到，含 id、email、role，不含密码）。
    // 返回值 PaymentDTO：提交成功后重新从数据库读出的支付记录，含 paymentId、transactionId、paymentStatus=COMPLETED、paymentDate 等，序列化成 JSON 返回给向导。
    // 异常：参数或业务规则不满足时抛 ApiException（400/401/403/404），由 BaseApiServlet 统一转成 JSON 错误；数据库故障抛 SQLException（受检异常，方法签名必须声明 throws）。
    // 整体流程：空值预检 → 借连接并关闭自动提交开启事务 → 锁订单行 → 依次校验归属/状态/过期/金额/维修/日期冲突/银联卡格式 → 处理已有支付记录 → 确认订单 → 写支付记录 → 刷新房态 → 写通知 → 提交；任一步失败都回滚。
    // 老师可能追问：为什么校验这么多？因为前端传来的金额和订单号都能被改，真正可信的只有数据库里加锁后读到的订单数据。
    public PaymentDTO processPayment(PaymentRequest request, AuthUser authUser) throws SQLException {
        // 第一层预检：没登录直接 401。正常情况下 JwtAuthFilter 已经拦住未登录请求，这里是服务层兜底，防止别的调用方绕过 Servlet 直接调用。
        // 后面三个 if 分别检查 bookingId、amount、paymentMethod 是否为空，缺一个就 400；
        // 虽然 PaymentServlet 也做了一遍同样的校验，但 Service 自己再查一次，保证任何入口调用它都不会把空值带进 SQL。
        // 页面上看到的效果：这些 400 会被向导 catch 后弹出红色 toast，内容就是这里的英文 message（如 Booking ID is required.），支付按钮恢复可点。
        if (authUser == null) {
            throw new ApiException(401, "Unauthorized");
        }
        if (request.getBookingId() == null) {
            throw new ApiException(400, "Booking ID is required.");
        }
        if (request.getAmount() == null) {
            throw new ApiException(400, "Amount is required.");
        }
        if (request.getPaymentMethod() == null || request.getPaymentMethod().trim().isEmpty()) {
            throw new ApiException(400, "Payment method is required.");
        }

        // paymentId 声明在 try 外面：因为下面连接关闭后还要用它重新查一次支付记录，如果在 try 里声明，出了花括号就访问不到了。
        // try-with-resources 写法：圆括号里借到的 Connection 在代码块结束时自动 close() 归还连接池，即使中间抛异常也会关闭，不会泄漏连接（连接池连接有限，泄漏多了整个网站都会卡住）。
        // connection.setAutoCommit(false) 关闭自动提交，表示从这里开始的 UPDATE/INSERT 不会立刻生效，必须显式 commit()，这就是「事务」；
        // 事务保证「订单改 CONFIRMED、支付写 COMPLETED、房态刷新、通知写入」要么一起成功，要么一起撤销。
        long paymentId;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // 锁定订单行，防止两个并发支付请求同时确认同一订单而重复扣款。
                // 加载订单并加行锁：第三个参数 true 会在 SQL 末尾拼上 FOR UPDATE，MySQL 会把这条订单行锁住直到事务结束。
                // 为什么要锁：如果用户手快连点两次支付，两个请求同时读到 PENDING 都会通过校验；有了行锁，第二个请求必须等第一个提交后再读，
                // 此时状态已是 CONFIRMED，就会被下面的状态检查拦下，不会重复扣款。
                // BookingPaymentRow 是文件底部的 record（只读数据袋），一次性装下订单、房间、酒店三张表里本流程要用的字段。
                BookingPaymentRow booking = loadBookingForPayment(connection, request.getBookingId(), true);
                // 订单不存在 → 404，前端 toast 显示 Booking not found with id: 数字。
                // 下面几个 if 是支付前的业务规则，顺序从「是不是你的」到「现在能不能付」，任何一条不满足都会抛 ApiException 并触发回滚。
                if (booking == null) {
                    throw new ApiException(404, "Booking not found with id: " + request.getBookingId());
                }
                // 归属校验：只有下单本人能支付，否则 403。这里用 Long 对象的 equals 比较而不是 ==，因为 id 是包装类型 Long，== 比的是对象地址，数字大时可能误判。
                // 注意：管理员也不能替别人支付，管理员的入口是退款接口，不是这里。
                if (!authUser.getId().equals(booking.userId())) {
                    throw new ApiException(403, "You can only pay for your own bookings.");
                }
                // 状态校验：只有 PENDING（待支付）订单能付。常量写在前面再调用 equals，可以避免 booking.status() 为 null 时空指针。
                // 已 CONFIRMED 的订单再付会得到 400 Payment can only be processed for PENDING bookings.；已取消、已完成同理。
                if (!"PENDING".equals(booking.status())) {
                    throw new ApiException(400, "Payment can only be processed for PENDING bookings.");
                }
                // 过期校验：入住日早于今天就视为过期。例：今天 12 月 21 日，订单入住日是 12 月 20 日 → 12-20.isBefore(12-21) 为真 → 400。
                // 这跟 /dashboard 上的逻辑一致：customer-dashboard.jsp 对这类 PENDING 订单不显示「立即支付」按钮，而是显示红色 Expired 标签；
                // 即便有人绕过页面直接调接口，也会被这里拦住。入住日等于今天仍然可以支付。
                if (booking.checkInDate() != null && booking.checkInDate().isBefore(LocalDate.now())) {
                    throw new ApiException(400,
                            "This booking has expired because its check-in date has passed.");
                }
                // 以数据库中保存的订单总额为准，前端提交的金额必须与之完全一致。
                // 金额校验：request.getAmount() 必须和数据库里的 booking.total_amount 完全相等，否则 400 并返回正确金额。
                // BigDecimal 用 compareTo 而不是 equals：equals 连小数位数都比，900 和 900.00 会被判不等；compareTo 只比数值大小。
                // 例子：房间每晚 ¥500，住 2 晚原价 ¥1000，用了 9 折优惠码后订单总额存为 ¥900.00；前端向导算出的也是 900，两边 compareTo 为 0 才放行。
                // 为什么要以数据库为准：前端金额在浏览器里可以被改，只信数据库才能防止「付 1 元订 1000 元的房」。
                // 如果前端算错了（比如优惠没同步），向导会先提示金额有变化让用户重新确认，不会静默扣款。
                if (request.getAmount().compareTo(booking.totalAmount()) != 0) {
                    throw new ApiException(400,
                            "Payment amount does not match booking total amount of: " + booking.totalAmount());
                }
                // 支付前再次检查人工占房及维修，避免先下单、后锁房的旧订单继续付款。
                if (BookingRules.blocksNewBookings(booking.roomStatus(), booking.source())) {
                    throw new ApiException(400, "MAINTENANCE".equals(booking.roomStatus())
                            ? "Room is under maintenance and cannot be paid for."
                            : "Room is no longer available for the selected dates.");
                }
                // 最后一道日期冲突检查：订单可能是几天前创建的 PENDING 单，期间同一房间的同一日期段可能被别的订单占用了，支付前再查一次。
                // 具体 SQL 和例子见下面的 hasConflictingBooking；不冲突才继续。
                if (hasConflictingBooking(connection, booking)) {
                    throw new ApiException(400, "Room is no longer available for the selected dates.");
                }
                // 支付方式校验：先去掉前后空格。选 UnionPay（银联）时，要求卡号去掉空白后至少 13 位、CVV 至少 3 位，否则 400。
                // 注意这是模拟校验：只检查长度，不连银行、不校验卡号校验位，也不保存卡号和 CVV（payments 表里没有这两列，请求结束后就丢了）；
                // expiryDate 虽然前端会传，这里也没校验；微信/支付宝在前端会传占位值 SIMULATED-QR 和 000，所以只对 UnionPay 做检查。
                String method = request.getPaymentMethod().trim();
                if ("UnionPay".equalsIgnoreCase(method)) {
                    String card = request.getCardNumber();
                    String cvv = request.getCvv();
                    if (card == null || card.replaceAll("\\s+", "").length() < 13
                            || cvv == null || cvv.length() < 3) {
                        throw new ApiException(400, "Invalid UnionPay card details submitted.");
                    }
                }

                // 处理重复支付 / 重试：payments 表对 booking_id 有唯一索引（一个订单最多一条支付记录），所以先按 booking_id 查有没有旧记录并加锁。
                // 典型场景：上次支付失败或中途异常，数据库里可能留着 PENDING/FAILED 的旧记录，这次要复用同一行改成 COMPLETED，而不是插第二行触发唯一键冲突。
                PaymentRow existing = findPaymentByBookingId(connection, booking.bookingId(), true);
                // 旧记录已经是 COMPLETED 说明这单付过了，直接 400 拒绝；这是重复请求的第二道保险（第一道是订单状态只允许 PENDING）。
                if (existing != null && "COMPLETED".equals(existing.status())) {
                    throw new ApiException(400, "This booking has already been paid.");
                }
                // 把订单从 PENDING 改成 CONFIRMED。confirmBooking 的 UPDATE 带了 AND booking_status = 'PENDING' 条件，返回受影响行数；
                // 如果返回 0，说明在等待锁或处理期间订单已被别的请求改掉，抛 400 让事务回滚。这是防重复确认的第三道保险。
                if (confirmBooking(connection, booking.bookingId()) == 0) {
                    throw new ApiException(400, "Payment can only be processed for PENDING bookings.");
                }

                // 生成模拟交易号：UUID.randomUUID() 生成一个几乎不会重复的随机串（形如 8-4-4-4-12 位十六进制），
                // 转大写后截取前 12 个字符拼上 TXN- 前缀，例如 TXN-3F2A9C1B-7D4（第 9 位是 UUID 自带的连字符）；
                // payments.transaction_id 有唯一索引，收据上显示的 invoice-ref 就是它。
                String transactionId = "TXN-" + UUID.randomUUID().toString().toUpperCase().substring(0, 12);
                // 没有旧支付记录就 INSERT 一条 COMPLETED；有旧记录（比如上次失败留下的）就把那一行 UPDATE 成 COMPLETED 并换上新交易号。
                // 两条路最终都得到 paymentId，下面提交后用它在独立连接里重查完整记录。
                if (existing == null) {
                    paymentId = insertPayment(connection, booking.bookingId(), booking.totalAmount(),
                            method, transactionId, "COMPLETED");
                } else {
                    paymentId = existing.paymentId();
                    updatePaymentCompleted(connection, paymentId, booking.totalAmount(), method, transactionId);
                }

                // 刷新房态：RoomStatusService 会按当前预订情况重新推导这个房间该显示什么状态并写回 rooms.room_status。
                // 规则：管理员指定或维修中的房间不动；有 CHECKED_IN 在住 → OCCUPIED；有覆盖今天的 CONFIRMED 订单 → BOOKED；否则 AVAILABLE。
                // 因为传的是同一个 connection，房态更新也在本事务内，订单确认和房态变化不会一个成功一个失败。
                RoomStatusService.refresh(connection, booking.roomId());

                // 写站内通知：给下单用户插一条标题 Booking Payment Confirmed 的通知，消息里带金额、房号、酒店名（如 Your payment of ¥900.00 for Room 101 at ... is successful.），
                // 同样用当前 connection，跟支付记录同生共死；用户下次打开页面时导航栏铃铛的未读数会 +1，通知中心里能看到这条（app.js 里有对应的中文翻译规则）。
                notificationDao.insert(connection, booking.userId(), "Booking Payment Confirmed",
                        "Your payment of ¥" + booking.totalAmount() + " for Room " + booking.roomNumber()
                                + " at " + booking.hotelName() + " is successful.");

                try {
                    // 清理下单时留下的待支付通知：标题为 New Booking Reservation 且消息里含 Room 房号 的通知已经过时，支付成功后删掉，避免用户同时看到「待支付」和「已支付」两条。
                    // 这里单独用 try/catch 只记日志不抛出：清理通知属于锦上添花，就算失败也不应该让已经成功的支付回滚；
                    // org.slf4j.LoggerFactory 是日志框架 SLF4J 的入口，error 会把异常堆栈写到服务端日志，方便排查。
                    notificationDao.deletePendingPaymentNotifications(connection, booking.userId(),
                            booking.roomNumber());
                } catch (SQLException e) {
                    org.slf4j.LoggerFactory.getLogger(PaymentService.class)
                            .error("Failed to delete redundant pending payment notification", e);
                }

                // 提交事务：到这里所有 UPDATE/INSERT 才真正生效并释放行锁。
                // 下面的 catch (SQLException | RuntimeException e) 同时接住数据库异常和业务异常（ApiException 继承 RuntimeException），
                // 先 rollbackQuietly 回滚本事务里所有改动，再把原异常继续抛出：ApiException 交给 BaseApiServlet 变成对应状态码的 JSON，SQLException 交给 Servlet 包装成 500。
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        // 提交并关闭连接后，用一条新连接重新查这笔支付（findById 返回 Optional），保证返回的 DTO 里带数据库生成的主键、交易号和支付时间；
        // 查不到属于异常情况，用 orElseThrow 抛 SQLException，最终变成 500。Optional 是「可能有值也可能没有」的容器，比直接返回 null 更不容易忘记判空：orElseThrow 在为空时抛异常，isPresent()/get() 才取值。
        return findById(paymentId)
                .orElseThrow(() -> new SQLException("Created payment could not be reloaded"));
    }

    // 按订单号查支付记录（GET /api/payments/booking/{bookingId}），找不到抛 404 ApiException。
    // 实际限制：PaymentServlet 对这个接口只要求已登录，没有校验订单归属，也没有限制管理员；服务层同样不做归属判断，
    // 所以任何已登录用户只要知道 bookingId 就能查到对应的支付信息（含金额和交易号）。答辩时被问到可以如实说明这是简化实现。
    public PaymentDTO getPaymentByBookingId(long bookingId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            // findByBookingId 返回 Optional<PaymentDTO>，为空时 orElseThrow 抛 404；try-with-resources 在本方法结束时自动归还连接。
            return findByBookingId(connection, bookingId)
                    .orElseThrow(() -> new ApiException(404, "Payment not found for booking id: " + bookingId));
        }
    }

    // 退款方法：管理员接口 POST /api/payments/{paymentId}/refund（PaymentServlet 中 requireAdmin 校验 ADMIN 角色后调用）。
    // 参数 paymentId：payments 表主键；返回退款后的 PaymentDTO（paymentStatus 变成 REFUNDED）。
    // 规则：支付必须存在且当前是 COMPLETED；对应订单必须是 PENDING 或 CONFIRMED（已入住 CHECKED_IN、已完成 COMPLETED、已取消 CANCELLED 都不能退）。
    // 效果：支付改 REFUNDED、订单改 CANCELLED、刷新房态、给用户发一条 Refund Processed 通知，全部在一个事务里完成。
    // 补充：当前 JSP 管理页没有退款按钮，这个接口主要供 REST 调用；用户在 /dashboard 点「取消预订」时，走的是 BookingService.updateBookingStatus 里的 handleCancellationPayment，
    // 那里同样会把 COMPLETED 的支付改成 REFUNDED，但不会调本方法。
    public PaymentDTO refundPayment(long paymentId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // 先锁住支付行（forUpdate=true）：并发退款同一笔支付时只有一个能通过 COMPLETED 检查，避免退两次。
                // Optional.isEmpty() 判断查不到，抛 404；Optional.get() 取出真正的 PaymentDTO。
                Optional<PaymentDTO> found = findById(connection, paymentId, true);
                if (found.isEmpty()) {
                    throw new ApiException(404, "Payment not found with id: " + paymentId);
                }
                PaymentDTO payment = found.get();
                // 只有已完成（COMPLETED）的支付才需要退；PENDING/FAILED/REFUNDED 再退款会得到 400。
                if (!"COMPLETED".equals(payment.getPaymentStatus())) {
                    throw new ApiException(400, "Only completed payments can be refunded.");
                }

                // 再锁住对应订单行，检查订单当前状态；订单不存在理论上不可能（外键约束），这里仍做 404 防御。
                BookingPaymentRow booking = loadBookingForPayment(connection, payment.getBookingId(), true);
                if (booking == null) {
                    throw new ApiException(404, "Booking not found with id: " + payment.getBookingId());
                }
                // 只有还在进行中的订单（待支付或已确认未入住）可以退款；已入住、已完成、已取消的订单 400。
                if (!"PENDING".equals(booking.status()) && !"CONFIRMED".equals(booking.status())) {
                    throw new ApiException(400, "Only active bookings can be refunded.");
                }

                // 三处联动写入：支付状态改 REFUNDED（之后营收统计不再计入这笔）、订单状态改 CANCELLED、刷新房态释放房间。
                // 这里直接 UPDATE 订单状态，没有走 BookingService 的状态机，是因为前面已经把可退款的订单状态限定在 PENDING/CONFIRMED，两者都能合法转为 CANCELLED。
                updatePaymentStatus(connection, paymentId, "REFUNDED");
                updateBookingStatus(connection, payment.getBookingId(), "CANCELLED");
                RoomStatusService.refresh(connection, booking.roomId());

                // 给用户发退款通知，消息包含退款金额和订单号，页面通知中心可读。
                notificationDao.insert(connection, booking.userId(), "Refund Processed",
                        "Your refund of ¥" + payment.getAmount() + " for Booking ID: "
                                + payment.getBookingId() + " has been processed.");

                // 提交退款事务；失败则回滚，保证不会出现「支付已标退款但订单没取消」或相反的半成功状态。
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        // 用新连接重查退款后的支付记录返回；查不到抛 SQLException。
        return findById(paymentId)
                .orElseThrow(() -> new SQLException("Refunded payment could not be reloaded"));
    }

    // 管理员查看全部支付记录（GET /api/payments，PaymentServlet 先 requireAdmin 再调用）。
    // 返回值：按 payment_id 升序的 List<PaymentDTO>；List 是有序集合，ArrayList 是可动态扩容的数组实现；
    // 这里用 try-with-resources 一次声明三个资源（连接、语句、结果集），关闭顺序与声明相反：先关 ResultSet，再关 Statement，最后归还 Connection。
    // 实际限制：没有分页，会把 payments 整表读出来；数据量大时应加分页或限制条数。
    public List<PaymentDTO> getAllPayments() throws SQLException {
        List<PaymentDTO> payments = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(SELECT_PAYMENT + " ORDER BY payment_id");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                payments.add(map(rs));
            }
        }
        return payments;
    }

    // 私有重载：自己借连接查单条支付，forUpdate=false（普通读，不加锁）。
    // 返回 Optional：查到有值，查不到是 empty，由调用方决定是抛 404 还是抛 SQLException。
    private Optional<PaymentDTO> findById(long paymentId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return findById(connection, paymentId, false);
        }
    }

    // 带连接的重载：供事务内部复用同一个 connection。forUpdate 为 true 时在 SQL 末尾追加 FOR UPDATE，锁住这一行支付记录。
    // SQL 里的问号是 PreparedStatement 占位符，下一行 setLong(1, paymentId) 绑定，不是字符串拼接，能防止 SQL 注入。
    // rs.next() 把游标移到第一行并返回是否有数据；有就 map(rs) 转 DTO 包进 Optional.of，否则 Optional.empty()。
    private Optional<PaymentDTO> findById(Connection connection, long paymentId, boolean forUpdate)
            throws SQLException {
        String sql = SELECT_PAYMENT + " WHERE payment_id = ?" + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, paymentId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    // 按 booking_id 查支付记录，返回 Optional<PaymentDTO>；booking_id 在 payments 表有唯一索引，所以最多一行。
    private Optional<PaymentDTO> findByBookingId(Connection connection, long bookingId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_PAYMENT + " WHERE booking_id = ?")) {
            statement.setLong(1, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    // 轻量查询：只取 payment_id 和 payment_status，包成 PaymentRow record 返回，查不到返回 null。
    // 支付主流程只需要判断旧记录是否已 COMPLETED、以及复用旧 payment_id，不需要读全部字段。
    private PaymentRow findPaymentByBookingId(Connection connection, long bookingId, boolean forUpdate)
            throws SQLException {
        String sql = "SELECT payment_id, payment_status FROM payments WHERE booking_id = ?"
                + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? new PaymentRow(rs.getLong("payment_id"), rs.getString("payment_status")) : null;
            }
        }
    }

    // 一次 JOIN 三张表把支付需要的订单信息读全：bookings（状态、金额、入住/离店日、用户）、rooms（房号、房态、所属酒店）、hotels（酒店名，用于通知文案）。
    // forUpdate=true 时拼 FOR UPDATE 锁行；查不到返回 null，由调用方决定抛 404。
    // rs.getDate(...) 得到 java.sql.Date，再 toLocalDate() 转成 Java 8 的 LocalDate 方便做日期比较；表中这两列 NOT NULL，所以这里直接调用不会空指针。
    private BookingPaymentRow loadBookingForPayment(Connection connection, long bookingId, boolean forUpdate)
            throws SQLException {
        String sql = "SELECT b.booking_id, b.booking_status, b.total_amount, b.user_id, "
                + "b.check_in_date, b.check_out_date, r.room_id, r.room_number, r.room_status, r.room_status_source, h.hotel_name "
                + "FROM bookings b JOIN rooms r ON b.room_id = r.room_id "
                + "JOIN hotels h ON r.hotel_id = h.hotel_id WHERE b.booking_id = ?"
                + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new BookingPaymentRow(rs.getLong("booking_id"), rs.getString("booking_status"),
                        rs.getBigDecimal("total_amount"), rs.getLong("user_id"), rs.getLong("room_id"),
                        rs.getString("room_number"), rs.getString("room_status"), rs.getString("room_status_source"),
                        rs.getString("hotel_name"),
                        rs.getDate("check_in_date").toLocalDate(), rs.getDate("check_out_date").toLocalDate());
            }
        }
    }

    /**
     * 待支付订单可能在早前创建，其间数据可能已变化；
     * 支付这一步再按左闭右开规则做一次日期冲突检查，作为最后一道防线。
     */
    // 支付前的日期冲突复查：同一房间、排除本订单自己（booking_id <> ?）、状态属于 PENDING/CONFIRMED/CHECKED_IN 的其他订单，
    // 只要满足 existing.check_in < 本单.check_out 且 existing.check_out > 本单.check_in 就算冲突（左闭右开，离店日不算住宿）。
    // 参数绑定顺序容易看错：第 3 个 ? 是 check_in_date < ? 绑定的是本单离店日，第 4 个 ? 是 check_out_date > ? 绑定的是本单入住日。
    // 例子：本单 5 月 1 日入住、5 月 3 日离店；已有订单 5 月 3 日入住、5 月 5 日离店 → 5-3 < 5-3 不成立 → 不冲突，前一位客人当天退房、新客人当天入住是允许的；
    // 若已有订单 5 月 2 日入住、5 月 4 日离店 → 5-2 < 5-3 且 5-4 > 5-1 都成立 → 冲突，返回 true，支付被拒并提示房间已不可用。
    // LIMIT 1 表示只要找到一条冲突就够，不用把所有冲突都查出来。
    private boolean hasConflictingBooking(Connection connection, BookingPaymentRow booking) throws SQLException {
        String sql = "SELECT booking_id FROM bookings WHERE room_id = ? AND booking_id <> ? "
                + "AND booking_status IN ('PENDING','CONFIRMED','CHECKED_IN') "
                + "AND check_in_date < ? AND check_out_date > ? LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, booking.roomId());
            statement.setLong(2, booking.bookingId());
            statement.setDate(3, java.sql.Date.valueOf(booking.checkOutDate()));
            statement.setDate(4, java.sql.Date.valueOf(booking.checkInDate()));
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    // 把订单置为 CONFIRMED 的条件更新：只有当前还是 PENDING 才会被改，返回受影响行数（1 成功，0 说明状态已被别人改过）。
    private int confirmBooking(Connection connection, long bookingId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE bookings SET booking_status = 'CONFIRMED' WHERE booking_id = ? AND booking_status = 'PENDING'")) {
            statement.setLong(1, bookingId);
            return statement.executeUpdate();
        }
    }

    // 插入支付记录并返回数据库自增的 payment_id。
    // prepareStatement(sql, Statement.RETURN_GENERATED_KEYS) 让驱动把自增主键带回来，executeUpdate 后再用 getGeneratedKeys() 读取；
    // setQueryTimeout(10) 设置这条语句最多等 10 秒，避免数据库卡住时请求一直挂着；
    // payment_date 用 Timestamp.valueOf(LocalDateTime.now()) 写入当前时间；万一取不到主键返回 0L（正常不会发生）。
    private long insertPayment(Connection connection, long bookingId, BigDecimal amount, String method,
                               String transactionId, String status) throws SQLException {
        String sql = "INSERT INTO payments (amount, payment_date, payment_method, payment_status, "
                + "transaction_id, booking_id) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setQueryTimeout(10);
            statement.setBigDecimal(1, amount);
            statement.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            statement.setString(3, method);
            statement.setString(4, status);
            statement.setString(5, transactionId);
            statement.setLong(6, bookingId);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : 0L;
            }
        }
    }

    // 复用旧支付行：把金额、支付时间、方式、交易号全部刷新，状态改成 COMPLETED。
    private void updatePaymentCompleted(Connection connection, long paymentId, BigDecimal amount, String method,
                                        String transactionId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE payments SET amount = ?, payment_date = ?, payment_method = ?, "
                        + "payment_status = 'COMPLETED', transaction_id = ? WHERE payment_id = ?")) {
            statement.setBigDecimal(1, amount);
            statement.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            statement.setString(3, method);
            statement.setString(4, transactionId);
            statement.setLong(5, paymentId);
            statement.executeUpdate();
        }
    }

    // 通用状态更新，退款时把 COMPLETED 改成 REFUNDED；参数用占位符绑定，不拼字符串。
    private void updatePaymentStatus(Connection connection, long paymentId, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE payments SET payment_status = ? WHERE payment_id = ?")) {
            statement.setString(1, status);
            statement.setLong(2, paymentId);
            statement.executeUpdate();
        }
    }

    // 通用订单状态更新，退款时把订单改成 CANCELLED。
    private void updateBookingStatus(Connection connection, long bookingId, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE bookings SET booking_status = ? WHERE booking_id = ?")) {
            statement.setString(1, status);
            statement.setLong(2, bookingId);
            statement.executeUpdate();
        }
    }

    // 把 ResultSet 当前行转成 PaymentDTO（给前端看的展示对象）：列名对应 payments 表字段，驼峰属性名对应 JSON 字段名。
    // payment_date 可能为 null（表里允许为空），所以先取出 Timestamp 判空再转 LocalDateTime，避免空指针。
    private PaymentDTO map(ResultSet rs) throws SQLException {
        PaymentDTO dto = new PaymentDTO();
        dto.setPaymentId(rs.getLong("payment_id"));
        dto.setBookingId(rs.getLong("booking_id"));
        dto.setAmount(rs.getBigDecimal("amount"));
        dto.setPaymentMethod(rs.getString("payment_method"));
        dto.setTransactionId(rs.getString("transaction_id"));
        dto.setPaymentStatus(rs.getString("payment_status"));
        Timestamp paymentDate = rs.getTimestamp("payment_date");
        dto.setPaymentDate(paymentDate == null ? null : paymentDate.toLocalDateTime());
        return dto;
    }

    // 安静回滚：事务失败时调用。回滚本身也可能抛 SQLException（例如连接已断），这里吞掉它，
    // 是为了不让回滚的异常盖住真正导致失败的原始异常，原始异常会由调用处继续抛出。
    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // 回滚本身可能再抛异常，这里忽略，避免掩盖原始业务异常
        }
    }

    // Java record（记录类）：Java 16 起支持的简化不可变数据类，一行声明字段，编译器自动生成构造器、访问方法（如 booking.userId()）、equals、hashCode、toString。
    // BookingPaymentRow 把 loadBookingForPayment 查到的订单、房间、酒店字段打包在一起，避免方法返回一堆零散值。
    private record BookingPaymentRow(long bookingId, String status, BigDecimal totalAmount, long userId,
                                     long roomId, String roomNumber, String roomStatus, String source, String hotelName,
                                     LocalDate checkInDate, LocalDate checkOutDate) {
    }

    // 另一个小 record：只装 payment_id 和 payment_status，用于判断是否已支付以及复用旧记录。
    private record PaymentRow(long paymentId, String status) {
    }
}
