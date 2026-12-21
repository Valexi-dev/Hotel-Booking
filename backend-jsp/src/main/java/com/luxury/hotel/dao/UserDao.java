package com.luxury.hotel.dao;

import com.luxury.hotel.dto.UserDTO;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * users 表的 JDBC 访问：包含登录查库、注册入库、资料修改以及后台客户列表。
 */
// 【文件导读】UserDao 是 users 表的访问层：登录查用户（含密码哈希）、注册查重与入库、读取/修改个人资料、管理员查看客户列表和删除用户。
// 谁在调用：① ViewServlet：/login 登录提交调 findByEmail() 取 UserRecord 再用 BCrypt.checkpw 比对密码；/register 注册调 existsByEmail() 查重、insert() 写库、再 findByEmail() 回读；每次页面渲染 prepare() 调 findByEmail() 刷新 Session 里的用户快照；
// ② AuthServlet（/api/auth/register、/login、/refresh）：同一套注册/登录逻辑的 REST 版本，校验通过后签发 JWT；
// ③ UsersServlet（/api/users、/api/users/profile）：GET 列表给管理员看客户、GET/PUT /profile 读取和修改当前登录者资料（姓名、电话、头像地址）、DELETE /{id} 删除用户；
// ④ ViewServlet.createSession() 接收 UserRecord 生成 ViewUser 和 JWT。
// 查哪些表：users（id、first_name、last_name、email、password、phone、profile_image、role、status、created_at、updated_at）。
// 返回给谁：查询返回 UserRecord（含密码哈希的完整记录，只在服务端用）或 UserDTO（不含密码，可安全返回给前端）；页面路由放进 request/Session 给 JSP 用，REST 接口序列化成 JSON。
// 安全约定：password 列存的是 BCrypt 加盐哈希，不是明文；UserRecord.getPasswordHash() 只给登录校验用，UserRecord.toDTO() 和 findCustomers() 都会去掉密码哈希，绝不返回给浏览器。
// 异常：SQLException 向上抛给 Servlet；邮箱唯一索引冲突时会抛 SQLIntegrityConstraintViolationException，调用方（注册流程）单独捕获并提示“邮箱已被占用”。
public class UserDao {

    // COLUMNS：users 表查询共用的 9 个列名清单：id, first_name, last_name, email, password, phone, profile_image, role, status。
    // 包含 password 是因为登录校验需要哈希；但映射后只在 UserRecord 内部保存，不会通过 DTO 输出。
    // private static final：只在本类使用、全类共用、不可变。
    private static final String COLUMNS =
            "id, first_name, last_name, email, password, phone, profile_image, role, status";

    // dataSource：连接池引用，由 ViewServlet / AuthServlet / UsersServlet 在 init() 里从 ServletContext 取出后传入；DAO 本身不创建连接池。
    // private final：只在本类内部使用，构造后不能更换；本类没有可变字段，多线程共享实例是安全的。
    private final DataSource dataSource;

    // 构造器：保存连接池引用，构造时不会连接数据库；每个方法调用时临时借连接，try-with-resources 自动归还。
    public UserDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // findByEmail(email)：按邮箱查用户，返回 Optional<UserRecord>（含密码哈希、状态、角色等完整字段）；查不到返回 Optional.empty()。
    // SQL：SELECT ... FROM users WHERE email = ?；users.email 上有唯一索引，所以最多返回一行。
    // 调用方：ViewServlet 登录（BCrypt.checkpw 校验密码、isActive 判断启用）、注册后回读、prepare() 刷新会话；AuthServlet 登录/刷新令牌；UsersServlet 读取/修改个人资料。
    // 注意：返回对象含密码哈希，只能在服务端使用，不能直接序列化给前端；要返回给前端请调用 toDTO()。
    public Optional<UserRecord> findByEmail(String email) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE email = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(5);
            // ? 绑定邮箱（setString 防注入）；setQueryTimeout(5) 限制最多等 5 秒；
            // rs.next() 为 true 说明查到了用户，用 map(rs) 映射成 UserRecord 包进 Optional；否则返回 Optional.empty()，由调用方决定提示“账号或密码错误”。
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    // findById(id)：按主键 id 查用户，返回 Optional<UserRecord>；查不到返回 Optional.empty()。
    // SQL 用 WHERE id = ?，? 绑定 long 类型的 id（setLong）；和 findByEmail 共用 COLUMNS 与 map()，所以返回字段一致。
    // 当前主流程都按邮箱查（Session 和 JWT 里存的都是邮箱），本方法作为按主键查询的对称入口保留，目前没有被 ViewServlet / Servlet 直接调用。
    public Optional<UserRecord> findById(long id) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(5);
            statement.setLong(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    // existsByEmail(email)：判断邮箱是否已被注册，返回 true/false；SELECT 1 只关心有没有行，rs.next() 有行就是已存在。
    // 调用方：ViewServlet 注册提交、AuthServlet 注册接口，在 insert 前先查一次给出友好提示“Error: Email is already in use!”。
    // 并发兜底：两个请求可能同时通过这个检查，最终由 users.email 的唯一索引拦住后插入的那个，调用方捕获 SQLIntegrityConstraintViolationException 后给出同样的提示。
    public boolean existsByEmail(String email) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM users WHERE email = ?")) {
            statement.setQueryTimeout(5);
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    // insert(firstName, lastName, email, passwordHash, phone, role)：向 users 表插入一个新用户，返回带自增 id 的 UserRecord。
    // 参数说明：passwordHash 必须是调用方用 BCrypt.hashpw 算好的哈希（不是明文）；role 是 ADMIN / CUSTOMER / STAFF 之一（页面注册固定传 CUSTOMER，REST 注册可传角色但会先校验）；phone 可为 null。
    // 调用方：ViewServlet 注册提交（POST /register）、AuthServlet 注册接口（POST /api/auth/register）。
    public UserRecord insert(String firstName, String lastName, String email, String passwordHash,
                             String phone, String role) throws SQLException {
        // INSERT 写 9 列，其中 status 直接写常量 'ACTIVE'（新账号默认启用），所以 VALUES 里只有 8 个 ? 占位符；
        // created_at 和 updated_at 都绑定同一个当前时间 now，这样新用户资料完整、排序也有依据。
        String sql = "INSERT INTO users (first_name, last_name, email, password, phone, role, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)";
        // LocalDateTime 是 Java 8 的日期时间类型，JDBC 认的是 java.sql.Timestamp，所以用 Timestamp.valueOf(...) 转成 Timestamp 再绑定到第 7、8 个占位符。
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        // PreparedStatement.RETURN_GENERATED_KEYS：告诉 JDBC 执行完 INSERT 后把数据库生成的自增 id 带回来，下面用 getGeneratedKeys() 读取。
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
            statement.setQueryTimeout(10);
            statement.setString(1, firstName);
            statement.setString(2, lastName);
            statement.setString(3, email);
            statement.setString(4, passwordHash);
            statement.setString(5, phone);
            statement.setString(6, role);
            statement.setTimestamp(7, now);
            statement.setTimestamp(8, now);
            statement.executeUpdate();
            // getGeneratedKeys() 返回只有一列（新 id）的结果集；keys.next() 移到第一行后 keys.getLong(1) 就是新用户的 id，keys.next() 为 false 时兜底 0L（正常不会发生）。
            try (ResultSet keys = statement.getGeneratedKeys()) {
                long id = keys.next() ? keys.getLong(1) : 0L;
                // 直接用入参和刚取到的新 id 拼一个 UserRecord 返回：profileImage 传 null（新用户还没有头像），status 是“ACTIVE”，与刚写入数据库的值一致，避免为了回读再查一次库。
                return new UserRecord(id, firstName, lastName, email, passwordHash, phone, null, role, "ACTIVE");
            }
        }
    }

    // updateProfile(id, firstName, lastName, phone, profileImage)：修改用户个人资料（名、姓、电话、头像地址），并把 updated_at 刷新为当前时间；不修改邮箱、密码、角色、状态。
    // 调用方：UsersServlet PUT /api/users/profile；Servlet 先把请求体里没传的字段用数据库当前值补齐（例如只改头像时姓名保持原值），再调用本方法，所以这里收到的是完整的四个字段。
    // profileImage 存的是头像图片的 URL 字符串（由 ProfileImageServlet 上传后返回的 /api/users/profile-image/xxx 地址），不是图片二进制。
    // SQL 的 WHERE id = ? 绑定当前登录用户的 id（从 Session/JWT 邮箱查出来的记录 id），用户无法通过改参数去改别人的资料。
    // 返回值 void，不检查受影响行数；调用方随后直接返回合并后的 UserDTO，页面刷新时 ViewServlet.prepare() 会重新查库更新 Session 里的头像和姓名。
    public void updateProfile(long id, String firstName, String lastName, String phone, String profileImage)
            throws SQLException {
        String sql = "UPDATE users SET first_name = ?, last_name = ?, phone = ?, profile_image = ?, updated_at = ? WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setString(1, firstName);
            statement.setString(2, lastName);
            statement.setString(3, phone);
            statement.setString(4, profileImage);
            // 第 5 个占位符是 updated_at，每次保存资料都写当前时间，方便知道资料最后一次修改时间。
            statement.setTimestamp(5, Timestamp.valueOf(LocalDateTime.now()));
            statement.setLong(6, id);
            statement.executeUpdate();
        }
    }

    // findCustomers()：查询所有角色为 CUSTOMER 的用户，按 id 升序，返回 List<UserDTO>（不含密码哈希）。
    // SQL：SELECT ... FROM users WHERE role = 'CUSTOMER' ORDER BY id；role 是写死在 SQL 里的常量，没有用户输入，不需要占位符。
    // 每行先 map(rs) 成 UserRecord，再调用 toDTO() 去掉密码哈希转成 UserDTO——这是“对外只暴露安全字段”的关键一步。
    // 调用方：UsersServlet GET /api/users（requireAdmin 校验管理员后调用），管理员后台用它展示客户列表。
    public List<UserDTO> findCustomers() throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE role = 'CUSTOMER' ORDER BY id";
        List<UserDTO> customers = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    // 先 map(rs) 得到内部记录 UserRecord，再立刻 .toDTO() 转成不含密码的 UserDTO 加入列表；这样即使列表被序列化成 JSON 返回给浏览器，也不会泄露密码哈希。
                    customers.add(map(rs).toDTO());
                }
            }
        }
        return customers;
    }

    // deleteById(id)：按主键删除用户，返回 true 表示删掉了一行，false 表示没有这个 id。
    // 调用方：UsersServlet DELETE /api/users/{id}（仅 ADMIN），成功返回 204 No Content，不存在返回 404。
    // 注意外键约束：bookings、notifications、favorites、reviews 等表都用外键引用 users.id；如果该用户还有订单、通知、收藏或评价，DELETE 会被数据库外键拒绝并抛 SQLException，最终 500。演示中通常只删除没有关联数据的测试账号。
    public boolean deleteById(long id) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM users WHERE id = ?")) {
            statement.setQueryTimeout(10);
            statement.setLong(1, id);
            return statement.executeUpdate() > 0;
        }
    }

    // map(rs)：把 users 表一行映射成 UserRecord（含密码哈希的内部记录）。数据库列 → 字段：
    // id → id；first_name → firstName；last_name → lastName；email → email；password → passwordHash；phone → phone；profile_image → profileImage；role → role；status → status。
    // 为什么列名是 password 而字段叫 passwordHash：提醒读代码的人这一列存的是哈希不是明文。
    private UserRecord map(ResultSet rs) throws SQLException {
        return new UserRecord(
                rs.getLong("id"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getString("email"),
                rs.getString("password"),
                rs.getString("phone"),
                rs.getString("profile_image"),
                rs.getString("role"),
                rs.getString("status")
        );
    }

    /**
     * 数据库完整行（含密码哈希），仅供服务层校验密码使用，绝不直接返回给前端。
     */
    // UserRecord：本类的静态嵌套类（static 表示不需要外部 UserDao 实例就能存在，final 表示不能被继承），是一个“不可变数据载体”：所有字段 private final、只提供 getter、没有 setter，构造后内容不能改。
    // 为什么要单独包一层：数据库一行里有密码哈希，直接放进 UserDTO 会有被序列化给前端的风险；UserRecord 只在服务端流转（登录校验、建 Session、拼 JWT），要返回前端时调用 toDTO() 转成不含密码的 UserDTO。
    // 和 Spring 对照版的区别：Spring 版通常用 JPA 实体类直接映射表；主站是手写 JDBC，所以用一个普通嵌套类来装一行查询结果。
    public static final class UserRecord {

        // 字段与 users 表列的对应：id = 主键；firstName / lastName = 名 / 姓；email = 登录邮箱（唯一）；passwordHash = BCrypt 密码哈希（对应 password 列）；phone = 电话；profileImage = 头像地址；role = 角色（ADMIN / CUSTOMER / STAFF）；status = 状态（ACTIVE / INACTIVE）。
        // 全部 private final：外部不能直接改字段，只能通过构造器赋值、通过 getter 读取，避免某处代码意外改掉密码哈希或角色。
        private final long id;
        private final String firstName;
        private final String lastName;
        private final String email;
        private final String passwordHash;
        private final String phone;
        private final String profileImage;
        private final String role;
        private final String status;

        // 构造器：按固定顺序给 9 个字段赋值；this.id = id 表示给“当前对象的字段”赋值，用来区分同名参数和字段。
        // 调用方：UserDao.map() 从数据库行构造，UserDao.insert() 插入成功后构造；参数顺序与 users 表查询列顺序一致。
        public UserRecord(long id, String firstName, String lastName, String email, String passwordHash,
                          String phone, String profileImage, String role, String status) {
            this.id = id;
            this.firstName = firstName;
            this.lastName = lastName;
            this.email = email;
            this.passwordHash = passwordHash;
            this.phone = phone;
            this.profileImage = profileImage;
            this.role = role;
            this.status = status;
        }

        // 下面是一组 getter（只读访问器）：方法名以 get 开头、没有参数、返回对应字段。字段是 private 的，外部只能通过 record.getEmail()、record.getRole() 这样读取。
        // 注意 getPasswordHash() 返回的是 BCrypt 哈希，只供登录校验使用，不要放进任何返回给前端的对象里。
        public long getId() {
            return id;
        }

        public String getFirstName() {
            return firstName;
        }

        public String getLastName() {
            return lastName;
        }

        public String getEmail() {
            return email;
        }

        public String getPasswordHash() {
            return passwordHash;
        }

        public String getPhone() {
            return phone;
        }

        public String getProfileImage() {
            return profileImage;
        }

        public String getRole() {
            return role;
        }

        public String getStatus() {
            return status;
        }

        // isActive()：判断账号是否启用，把 status 与“ACTIVE”做忽略大小写比较（equalsIgnoreCase），是则返回 true。
        // 调用方：ViewServlet 登录流程和 AuthServlet 登录接口用它拒绝 INACTIVE 账号；AuthServlet 登录时若停用返回 403“Account is inactive”。
        public boolean isActive() {
            return "ACTIVE".equalsIgnoreCase(status);
        }

        // toDTO()：把内部记录转成可对外展示的 UserDTO，故意不传 passwordHash，所以即使这个 DTO 被序列化成 JSON 返回给浏览器，也不会泄露密码哈希。
        // 参数顺序对应 UserDTO 的构造器：(id, firstName, lastName, email, phone, role, profileImage, status)。
        // 调用方：UsersServlet 读取/修改资料后返回 JSON，以及 UserDao.findCustomers() 组装客户列表。
        public UserDTO toDTO() {
            return new UserDTO(id, firstName, lastName, email, phone, role, profileImage, status);
        }
    }
}
