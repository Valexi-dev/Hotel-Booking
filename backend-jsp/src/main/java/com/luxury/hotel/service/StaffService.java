package com.luxury.hotel.service;

import com.luxury.hotel.dto.StaffDTO;
import com.luxury.hotel.exception.ApiException;
import org.mindrot.jbcrypt.BCrypt;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 员工管理业务逻辑。关键规则：新增/删除员工时，会同步创建或删除对应的
 * STAFF 登录账号（初始密码固定为 staff123，使用 BCrypt 加密），两步在同一事务中完成。
 */
// 【文件导读】StaffService 是主站「员工管理」的业务层：管理员后台 /admin 的「员工管理」面板列表、新增/编辑/删除员工，以及前台工作台 /staff 判断当前员工属于哪家酒店，都靠这个类。
// 业务入口：① GET /admin（ViewServlet.adminDashboard）调 getAllStaff 放进 request 属性 staff，admin-dashboard.jsp 用 c:forEach 渲染表格；
// ② GET /staff（ViewServlet.staffDashboard）调 getAllStaff，按邮箱找到当前登录员工，检查 role 是否含 receptionist，再决定只能查看 assigned_hotel 那家酒店的订单；
// ③ REST 接口（StaffServlet，web.xml 映射 /api/staff/*）：GET /api/staff、GET /api/staff/hotel/{hotelId}、GET /api/staff/{id}、POST /api/staff、PUT /api/staff/{id}、DELETE /api/staff/{id}；AuthorizationRules 规定 /api/staff 相关路径只有 ADMIN 角色能访问；
// ④ admin-dashboard.js 的「新增/编辑员工」表单提交时发 POST 或 PUT，删除按钮发 DELETE，成功后弹 toast 并在 600ms 后整页刷新，重新执行 ViewServlet.adminDashboard 拿到最新列表。
// 数据来源：staff 表（staff_id、email、first_name、last_name、role、salary、assigned_hotel）JOIN hotels 取 hotel_name；登录账号在 users 表，两表通过 email 对应、没有外键；密码用 BCrypt 加密；连接来自 DataSource 连接池。
// 关键规则：新增员工时同时创建对应的 STAFF 登录账号（初始密码固定为 staff123，BCrypt 加密），删除员工时同时删掉 users 表里同邮箱的账号，两步在同一个事务里完成；邮箱重复返回 400，酒店不存在返回 404。
// 做完交给谁：查询方法返回 StaffDTO / List<StaffDTO>，Servlet 转成 JSON，ViewServlet 放进 request 属性给 JSP；新增/修改返回重新查出的 StaffDTO。
// 对照版本：backend/ 的 Spring 版 StaffServiceImpl 用 @Service + @Transactional + StaffRepository/UserRepository/PasswordEncoder 实现同样规则；本类用 JDBC 手写事务。
// 读代码建议：先看 createStaff（最完整，涉及两张表和事务），再看 updateStaff、deleteStaff，最后看 query、findById、map 等私有方法。
public class StaffService {

    /** 对写操作复用当前事务的连接，按已认证邮箱核对前台岗位及所属酒店。 */
    public static long requireFrontDeskHotel(Connection connection, String email) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT assigned_hotel FROM staff WHERE email = ? AND LOWER(role) LIKE '%receptionist%'")) {
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) throw new ApiException(403, "Only registered receptionists may perform this action.");
                return rs.getLong("assigned_hotel");
            }
        }
    }

    // static final 常量：static 属于类、final 不可改；这里存「员工 + 所属酒店名」的公共查询语句。
    // SELECT 里取 s.staff_id、s.first_name、s.last_name、s.email、s.role、s.salary、s.assigned_hotel，并用 JOIN hotels h ON s.assigned_hotel = h.hotel_id 多带出 h.hotel_name。
    // 为什么要 JOIN：staff 表只存所属酒店的 id，而管理员后台表格要显示酒店名；getAllStaff、getStaffByHotelId、findById 三处共用这段列清单，只在后面拼不同的 WHERE / ORDER BY。
    private static final String SELECT_STAFF =
            "SELECT s.staff_id, s.first_name, s.last_name, s.email, s.role, s.salary, "
                    + "s.assigned_hotel, h.hotel_name "
                    + "FROM staff s JOIN hotels h ON s.assigned_hotel = h.hotel_id";

    // private final DataSource dataSource：private 表示只有本类能用，final 表示构造后不能再换连接池；类型用接口 DataSource，只关心「能借连接」。
    // 依赖注入（构造器注入）：StaffServlet.init() 和 ViewServlet.init() 从 ServletContext 取出启动时放好的连接池，再 new StaffService(dataSource) 传入；本类不自己创建连接池，也不保存单个请求的数据，所有请求共用一个实例是安全的。
    private final DataSource dataSource;

    // 构造器：new 对象时把传入的连接池存进字段，供后面所有方法借连接使用。
    public StaffService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // 查询全部员工，按 staff_id 升序排列。
    // 返回值 List<StaffDTO>：每个 StaffDTO 含 staffId、firstName、lastName、email、role、salary、assignedHotelId、assignedHotelName；没有员工时返回空列表。
    // 调用方：ViewServlet.adminDashboard（后台员工表格）、ViewServlet.staffDashboard（找当前登录员工并判断岗位）、StaffServlet.doGet（GET /api/staff）。
    // 实现很薄：直接复用私有 query 方法，把 SELECT_STAFF 拼上 ORDER BY s.staff_id 执行。
    public List<StaffDTO> getAllStaff() throws SQLException {
        return query(SELECT_STAFF + " ORDER BY s.staff_id");
    }

    // 查询某家酒店名下的全部员工，按 staff_id 升序。
    // 参数 hotelId：酒店主键，作为 query 的可变参数传入并绑定到 WHERE s.assigned_hotel = ?；返回值同样是 List<StaffDTO>。
    // 调用方：StaffServlet.doGet 的 GET /api/staff/hotel/{hotelId}；页面首屏目前没有直接用它（后台显示全部员工），属于 REST 接口保留的按酒店筛选能力。
    public List<StaffDTO> getStaffByHotelId(long hotelId) throws SQLException {
        return query(SELECT_STAFF + " WHERE s.assigned_hotel = ? ORDER BY s.staff_id", hotelId);
    }

    // 按员工主键查单个员工，查不到抛 404 ApiException。
    // 参数 staffId：员工主键；返回值 StaffDTO：包含所属酒店名。
    // Optional 的 orElseThrow：findById 返回 Optional<StaffDTO>，有值就取出来，为空就执行 lambda 抛 new ApiException(404, "Staff member not found with id: 数字")；这个异常由 BaseApiServlet 转成 JSON 错误，调用方 GET /api/staff/{id} 会收到 404。
    public StaffDTO getStaffById(long staffId) throws SQLException {
        // 提交后用新连接按 staffId 重新查一次，返回带 assignedHotelName 的完整 StaffDTO；orElseThrow 查不到时抛 SQLException，前端收到 500（数据实际已写入，属于边界情况）。
        return findById(staffId)
                .orElseThrow(() -> new ApiException(404, "Staff member not found with id: " + staffId));
    }

    // 新增员工：POST /api/staff（StaffServlet.doPost），请求体 JSON 解析成 StaffDTO，管理员表单提交的字段是 firstName、lastName、email、role、salary、assignedHotelId。
    // 参数 dto：要新增的员工信息；返回值 StaffDTO：提交成功后重新从数据库查出的完整员工（含数据库生成的 staffId 和 JOIN 出的 assignedHotelName），Servlet 以 HTTP 201 + JSON 返回。
    // 流程：① 检查 staff 表邮箱是否已存在（400）；② 检查 users 表邮箱是否已存在（400）；③ 开启事务：检查所属酒店是否存在（404）→ INSERT staff → 用同一个姓名和邮箱 INSERT 一条 users 记录（role=STAFF、status=ACTIVE、初始密码 staff123 的 BCrypt 哈希）→ commit；④ 用新生成的 staffId 重新查询返回。
    // 为什么要同时建 users 账号：员工也要登录 /staff 前台工作台，登录走的是 users 表（AuthServlet 用邮箱查 users 并校验 BCrypt 密码）；staff 表只保存人事信息，不存密码。
    // 异常：邮箱重复、酒店不存在抛 ApiException（400/404）；数据库异常抛 SQLException；事务中任一步失败都会 rollback，不会出现「员工建好了但没有登录账号」的半成品。
    // 页面效果：管理员在 /admin 填完表单点保存，成功后弹「员工已创建」toast、弹窗关闭、约 0.6 秒后整页刷新，表格多出一行；新员工可用该邮箱 + 初始密码 staff123 登录。
    // 安全提示：初始密码固定为 staff123 是沿用原 Spring 版本的演示约定，代码里没有强制首次登录改密；正式上线应改为随机初始密码或邮件激活。
    public StaffDTO createStaff(StaffDTO dto) throws SQLException {
        // 第一道重名校验：staff 表里已有同邮箱 → 抛 400，消息 Staff email is already in use.，页面 toast 直接显示这句英文。
        // 这里调用 existsByStaffEmail 会单独借一条连接查询，发生在事务之外；极少数并发同时新增同邮箱时，数据库 staff.email 的唯一索引（UK）会兜底报错，最终返回 500。
        if (existsByStaffEmail(dto.getEmail())) {
            throw new ApiException(400, "Staff email is already in use.");
        }
        // 第二道重名校验：users 表里已有同邮箱 → 抛 400，消息 Email is already in use by another user.。
        // 为什么两张表都要查：员工登录账号存在 users 表（email 有唯一索引），如果只查 staff 表，用已注册顾客的邮箱新增员工会在插入 users 时撞唯一索引失败。
        if (existsByUserEmail(dto.getEmail())) {
            throw new ApiException(400, "Email is already in use by another user.");
        }

        // staffId 声明在 try 外面：连接关闭、事务提交后还要用它重新查询刚创建的员工。
        // try-with-resources 借连接；connection.setAutoCommit(false) 关闭自动提交开启事务，下面的 INSERT staff 和 INSERT users 必须一起成功或一起撤销。
        long staffId;
        try (Connection connection = dataSource.getConnection()) {
            // 关闭自动提交：从这里开始的两条 INSERT 都在同一个事务里，最后统一 commit()；中途抛异常会走 catch 里的 rollbackQuietly 撤销。
            connection.setAutoCommit(false);
            try {
                // 所属酒店存在性校验：assignedHotelId 在 hotels 表查不到 → 404 ApiException，消息 Hotel not found with id: 数字。
                // 使用事务连接 connection 查询，和后面的插入处于同一个事务；hotelExists 接收包装类 Long，id 为 null 时直接返回 false，所以漏传酒店 id 也会得到 404。
                if (!hotelExists(connection, dto.getAssignedHotelId())) {
                    throw new ApiException(404, "Hotel not found with id: " + dto.getAssignedHotelId());
                }
                // 插入员工人事信息的 SQL：六列对应六个 ?；salary 用 setBigDecimal 绑定，因为数据库列是 decimal(10,2)，用 BigDecimal 表示金额避免浮点误差；assigned_hotel 是外键，指向 hotels.hotel_id。
                // 下面 statement.executeUpdate() 执行插入，再通过 RETURN_GENERATED_KEYS 取回数据库自增生成的 staff_id。
                String sql = "INSERT INTO staff (email, first_name, last_name, role, salary, assigned_hotel) "
                        + "VALUES (?, ?, ?, ?, ?, ?)";
                // Statement.RETURN_GENERATED_KEYS：让 JDBC 在 INSERT 后返回自增主键；getGeneratedKeys() 取到的第 1 列就是新员工的 staff_id，存入外层变量 staffId。
                // 取不到时三元表达式回退为 0L（正常不会发生）。
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    statement.setString(1, dto.getEmail());
                    statement.setString(2, dto.getFirstName());
                    statement.setString(3, dto.getLastName());
                    statement.setString(4, dto.getRole());
                    statement.setBigDecimal(5, dto.getSalary());
                    statement.setLong(6, dto.getAssignedHotelId());
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        staffId = keys.next() ? keys.getLong(1) : 0L;
                    }
                }

                // 准备当前时间，users 表的 created_at 和 updated_at 两列共用同一个 now，保证创建时间和更新时间一致。
                Timestamp now = Timestamp.valueOf(LocalDateTime.now());
                // 创建员工登录账号：向 users 表插入姓名、邮箱、密码哈希；role 和 status 直接写成 SQL 字面量 'STAFF'、'ACTIVE'（不从前端取，防止有人伪造角色），所以 VALUES 里只有 6 个 ?：firstName、lastName、email、密码哈希、created_at、updated_at。
                // 这条 INSERT 与上面的 INSERT staff 在同一个事务连接 connection 上执行，要么都成功，要么一起回滚。
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO users (first_name, last_name, email, password, role, status, created_at, updated_at) "
                                + "VALUES (?, ?, ?, ?, 'STAFF', 'ACTIVE', ?, ?)")) {
                    statement.setString(1, dto.getFirstName());
                    statement.setString(2, dto.getLastName());
                    statement.setString(3, dto.getEmail());
                    // 密码处理：BCrypt.gensalt() 每次生成随机盐，BCrypt.hashpw(明文, 盐) 把初始密码 staff123 计算成不可逆的哈希字符串存进 users.password（varchar(255)）。
                    // 为什么用 BCrypt：它是带盐的慢哈希，同一个密码每次哈希结果都不同，数据库泄露也无法反推明文；登录时用 BCrypt.checkpw(输入密码, 库里的哈希) 比对。
                    // 注意：初始密码写死在代码里，仅用于演示；不要在注释或日志里打印密码哈希。
                    statement.setString(4, BCrypt.hashpw("staff123", BCrypt.gensalt()));
                    statement.setTimestamp(5, now);
                    statement.setTimestamp(6, now);
                    statement.executeUpdate();
                }
                // 提交事务：到这里 staff 表的人事记录和 users 表的登录账号一起生效；之后若重新查询失败也不影响已提交的数据。
                connection.commit();
            // 多重捕获：同时接住数据库异常 SQLException 和运行时异常（如 ApiException、空指针）。先 rollbackQuietly 把两条 INSERT 都撤销，再把原异常抛出：ApiException 由 BaseApiServlet 转成 JSON，SQLException 由 StaffServlet 包成 ServletException 走 500。
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        // 提交后重新查询，返回更新后的完整 StaffDTO（含 JOIN 出来的酒店名）；查不到抛 SQLException。
        return findById(staffId)
                .orElseThrow(() -> new SQLException("Created staff member could not be reloaded"));
    }

    // 修改员工：PUT /api/staff/{staffId}（StaffServlet.doPut），管理员编辑表单提交后进入这里。
    // 参数 staffId：要修改的员工主键；参数 dto：表单里的新值（firstName、lastName、email、role、salary、assignedHotelId）；返回值 StaffDTO：更新后重新查出的完整记录，Servlet 以 200 + JSON 返回。
    // 流程：开启事务 → 查员工是否存在（不存在 404）→ 查所属酒店是否存在（404）→ 如果邮箱改了且新邮箱已被其他员工占用（400）→ UPDATE staff → commit → 重新查询返回。
    // 页面效果：保存成功后弹「员工已更新」toast、关闭弹窗、整页刷新，表格中该行显示新值。
    // 如实说明：本方法只更新 staff 表，不会同步修改 users 表里对应登录账号的邮箱和姓名；因此把员工邮箱改掉后，他原来的 users 登录账号仍用旧邮箱，删除员工时按新邮箱去删 users 可能删不到旧账号。这是当前实现的简化，答辩被问到可如实说明。
    // 老师可能追问：改了员工邮箱后，旧邮箱的登录账号还能用吗？→ 当前实现只更新 staff 表，users 表里旧邮箱账号仍在，所以旧邮箱仍可登录、新邮箱暂时不能登录；删除该员工时按 staff.email 去删 users，也可能删不到旧账号。这是 updateStaff 没有同步 users 表的已知简化。
    public StaffDTO updateStaff(long staffId, StaffDTO dto) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // 用事务连接查询现有员工，返回 Optional<StaffDTO>：Optional 是「可能有值、可能为空」的盒子，后面用 isPresent/isEmpty/get 处理，避免直接拿 null 判空。
                // 这里调用的是带 Connection 参数的重载版本 findById(connection, staffId)，复用当前事务连接，不再额外借连接。
                Optional<StaffDTO> existing = findById(connection, staffId);
                // 员工不存在 → 抛 404 ApiException，消息 Staff member not found with id: 数字。Optional.isEmpty() 是 Java 11 新增的方法，等价于 !isPresent()。
                if (existing.isEmpty()) {
                    throw new ApiException(404, "Staff member not found with id: " + staffId);
                }
                // 修改后的所属酒店也必须存在，否则 404；防止把员工分配给一个不存在的 hotel_id（数据库外键也会拦，但先查能给出友好提示）。
                if (!hotelExists(connection, dto.getAssignedHotelId())) {
                    throw new ApiException(404, "Hotel not found with id: " + dto.getAssignedHotelId());
                }
                // existing.get() 从 Optional 里取出原来的 StaffDTO，记下旧邮箱 currentEmail，用来判断这次提交有没有改邮箱。
                String currentEmail = existing.get().getEmail();
                // 只有「邮箱确实变了」且「新邮箱已被其他员工使用」时才抛 400，消息 Email is already in use by another staff member.。
                // 先比较再查库：如果邮箱没变（equalsIgnoreCase 忽略大小写），跳过重复检查，否则会把自己当成重复邮箱误报 400；如果只改大小写，视为改动并允许更新（staff.email 唯一索引区分大小写取决于数据库排序规则）。
                // 注意 existsByStaffEmail 内部自己借连接，不在当前事务里；并发时仍由数据库唯一索引兜底。
                if (!currentEmail.equalsIgnoreCase(dto.getEmail()) && existsByStaffEmail(dto.getEmail())) {
                    throw new ApiException(400, "Email is already in use by another staff member.");
                }
                // UPDATE staff 语句：依次更新 first_name、last_name、email、role、salary、assigned_hotel，最后一个 ? 是 WHERE staff_id = ? 的主键。
                // 七个 setXxx 的序号必须与 ? 的先后顺序一一对应（1~6 是字段值，7 是 staffId）；这条 UPDATE 只改 staff 表，不碰 users 表。
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE staff SET first_name = ?, last_name = ?, email = ?, role = ?, salary = ?, "
                                + "assigned_hotel = ? WHERE staff_id = ?")) {
                    statement.setString(1, dto.getFirstName());
                    statement.setString(2, dto.getLastName());
                    statement.setString(3, dto.getEmail());
                    statement.setString(4, dto.getRole());
                    statement.setBigDecimal(5, dto.getSalary());
                    statement.setLong(6, dto.getAssignedHotelId());
                    statement.setLong(7, staffId);
                    statement.executeUpdate();
                }
                // 提交事务：UPDATE 生效。
                connection.commit();
            // 异常处理：回滚事务后重新抛出原异常；如果是 ApiException（404/400），BaseApiServlet 会转成对应状态码的 JSON，前端 toast 显示英文消息。
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        return findById(staffId)
                .orElseThrow(() -> new SQLException("Updated staff member could not be reloaded"));
    }

    // 删除员工：DELETE /api/staff/{staffId}（StaffServlet.doDelete），管理员后台删除按钮确认后调用。
    // 参数 staffId：员工主键；返回 void，成功时 Servlet 返回 HTTP 204 No Content。
    // 流程：开启事务 → 先按 staff_id 查邮箱（查不到 404）→ DELETE FROM users WHERE email = ?（删掉登录账号）→ DELETE FROM staff WHERE staff_id = ?（删掉人事记录）→ commit。
    // 为什么先查邮箱：staff 表没有存 user_id，users 表与 staff 表只靠 email 对应，所以必须先从 staff 行拿到 email 才能删 users；两条 DELETE 在同一个事务里，任一失败都回滚。
    // 页面效果：确认框点确定后请求成功，弹「员工已删除」toast，约 0.6 秒后整页刷新，表格少一行；该员工再用邮箱登录会失败（users 里已无记录）。
    // 注意：如果之前用 updateStaff 改过该员工的邮箱，users 里旧邮箱账号不会被这里删掉（见 updateStaff 的说明）。
    public void deleteStaff(long staffId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // 先声明 email 变量，后面从 staff 表查出来后存进去，供删除 users 时使用；声明在 try 内、赋值前是未初始化状态，由编译器保证赋值后才会被读取。
                String email;
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT email FROM staff WHERE staff_id = ?")) {
                    statement.setLong(1, staffId);
                    try (ResultSet rs = statement.executeQuery()) {
                        // 按 staff_id 查不到记录 → 抛 404 ApiException，触发 catch 回滚并返回 404；注意这里没有提前关闭连接，异常抛出后由 try-with-resources 自动关闭。
                        if (!rs.next()) {
                            throw new ApiException(404, "Staff member not found with id: " + staffId);
                        }
                        // 取第 1 列 email 字符串；SQL 只 SELECT email 一列，所以列序号 1 就是邮箱。
                        email = rs.getString(1);
                    }
                }
                // 先删登录账号：users.email 有唯一索引，按邮箱删最多删掉一条；这一步和下一步在同一个事务里，若删 staff 失败会连这一步一起回滚。
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM users WHERE email = ?")) {
                    statement.setString(1, email);
                    statement.executeUpdate();
                }
                // 再删员工人事记录：按主键 staff_id 删除，精确且不会误删；两条 DELETE 顺序执行完后一起提交。
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM staff WHERE staff_id = ?")) {
                    statement.setLong(1, staffId);
                    statement.executeUpdate();
                }
                // 提交事务：users 和 staff 两条删除一起生效；如果 commit 前任何一步失败，rollback 后两条都不生效，不会出现「账号删了人事还在」或反过来的情况。
                connection.commit();
            // 异常处理：回滚事务并原样抛出，ApiException（404）或 SQLException（500）分别由 BaseApiServlet / StaffServlet 处理。
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
    }

    // 私有查询助手：执行带 0 个或多个 long 参数的 SELECT，把每一行映射成 StaffDTO 后返回列表。
    // long... parameters 是可变参数（varargs）：调用时可以不传（getAllStaff），也可以传一个或多个 long（getStaffByHotelId 传 hotelId），编译器会自动把它包装成 long[] 数组。
    // 参数 sql：完整 SELECT 语句；返回值：List<StaffDTO>，没有结果时是空列表。
    private List<StaffDTO> query(String sql, long... parameters) throws SQLException {
        List<StaffDTO> staff = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            // 循环绑定占位符：parameters 是 long 数组，parameters.length 是参数个数；i 从 0 开始，但 JDBC 的 ? 序号从 1 开始，所以 setLong(i + 1, parameters[i])。
            // 不传参数时 length 为 0，循环体一次也不执行，直接查询全部员工。
            for (int i = 0; i < parameters.length; i++) {
                statement.setLong(i + 1, parameters[i]);
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    staff.add(map(rs));
                }
            }
        }
        return staff;
    }

    // 私有辅助（重载 1）：只给 staffId 时，自己借一条连接，再委托给下面的 findById(connection, staffId) 查询，用完由 try-with-resources 归还连接。
    // 方法重载（overload）指同一个类里方法名相同、参数列表不同；这里一个接收 Connection + id，一个只接收 id，编译器按调用时传的参数自动选。
    private Optional<StaffDTO> findById(long staffId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return findById(connection, staffId);
        }
    }

    // 私有辅助（重载 2）：使用调用方传入的连接执行 SELECT_STAFF + WHERE s.staff_id = ?，返回 Optional<StaffDTO>：查到就 Optional.of(map(rs))，查不到 Optional.empty()。
    // 传入连接的意义：createStaff / updateStaff 在事务里调用它时，读到的数据和事务是同一个连接视图，也省去再借一条连接。
    private Optional<StaffDTO> findById(Connection connection, long staffId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                SELECT_STAFF + " WHERE s.staff_id = ?")) {
            statement.setLong(1, staffId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    // 检查 staff 表是否已有该邮箱：把 SQL 交给通用 exists 助手执行，有行返回 true。
    private boolean existsByStaffEmail(String email) throws SQLException {
        return exists("SELECT 1 FROM staff WHERE email = ?", email);
    }

    // 检查 users 表是否已有该邮箱（登录账号是否已存在）：同样复用 exists 助手。
    private boolean existsByUserEmail(String email) throws SQLException {
        return exists("SELECT 1 FROM users WHERE email = ?", email);
    }

    // 通用邮箱存在性检查：自己借连接、自己关闭；PreparedStatement 绑定第 1 个 ? 为 email；rs.next() 有行返回 true，无行返回 false。
    // 因为调用方都是在事务外做前置检查，所以这里不需要传事务连接。
    private boolean exists(String sql, String email) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    // 检查 hotels 表里是否存在该酒店，使用调用方的事务连接；参数是包装类 Long，先判 null（null 直接返回 false），避免 setLong 时自动拆箱抛空指针。
    // SQL 只查 SELECT 1，不关心酒店具体字段，有行即存在。
    private boolean hotelExists(Connection connection, Long hotelId) throws SQLException {
        if (hotelId == null) {
            return false;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM hotels WHERE hotel_id = ?")) {
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    // 把 ResultSet 当前行映射成 StaffDTO：按列名取 staff_id、first_name、last_name、email、role、salary、assigned_hotel、hotel_name。
    // StaffDTO 是 JavaBean（私有字段 + getter/setter），Jackson 序列化 JSON 时按 getter 生成属性名 staffId、firstName、assignedHotelName 等；JSP 里也能用 EL 的 ${member.staffId} 读取；admin-dashboard.jsp 还会用 msg.json(member) 把整个对象嵌进页面 JSON，供编辑弹窗回填。
    private StaffDTO map(ResultSet rs) throws SQLException {
        StaffDTO dto = new StaffDTO();
        dto.setStaffId(rs.getLong("staff_id"));
        dto.setFirstName(rs.getString("first_name"));
        dto.setLastName(rs.getString("last_name"));
        dto.setEmail(rs.getString("email"));
        dto.setRole(rs.getString("role"));
        // salary 列是 decimal(10,2)，用 getBigDecimal 读出并保持精确小数，避免 double 的精度误差；前端表单提交时用 Number(...) 传回，Jackson 反序列化成 BigDecimal。
        dto.setSalary(rs.getBigDecimal("salary"));
        dto.setAssignedHotelId(rs.getLong("assigned_hotel"));
        dto.setAssignedHotelName(rs.getString("hotel_name"));
        return dto;
    }

    // 回滚助手：事务失败时调用 connection.rollback()；回滚本身也可能抛 SQLException，这里捕获忽略，避免掩盖真正导致失败的原始异常（原始异常仍会被 throw 出去）。
    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // 回滚本身可能再抛异常，这里忽略，避免掩盖原始业务异常
        }
    }
}
