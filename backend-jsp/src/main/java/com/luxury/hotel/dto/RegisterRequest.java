package com.luxury.hotel.dto;

/**
 * 注册（POST /api/auth/register）的请求体。
 */
// 【文件导读】RegisterRequest 是“注册请求”的数据载体，只装用户注册时填的 6 个字段，本身不做校验、不碰数据库。
// 两个入口：① REST 接口 POST /api/auth/register：AuthServlet.register 用 BaseApiServlet.readJson(request, RegisterRequest.class) 把请求体 JSON 反序列化成它，再交给 ValidationUtil.validate(body) 校验，通过后由 UserDao.insert 写入 users 表；
// ② 页面表单 POST /register：ViewServlet.registerSubmit 用 request.getParameter 逐项取值、trim 后 new RegisterRequest() 并逐个 set，同样交给 ValidationUtil.validate，角色固定写 CUSTOMER。
// 数据去向：ValidationUtil（校验 firstName/lastName/email/password/phone）→ AuthServlet/ViewServlet（检查 role、BCrypt 哈希密码、查邮箱是否已注册）→ UserDao.insert（写入 users 表的 first_name、last_name、email、password、phone、role 列）。
// 安全提示：password 字段里是明文密码，只在内存中短暂存在，写库前一定会被 BCrypt.hashpw 算成约 60 字符的加盐哈希，不会原样入库，也不会被写进日志或响应。
// role 字段的真实边界：ValidationUtil 不校验 role；AuthServlet 收到非空 role 会转大写并对照 ADMIN/CUSTOMER/STAFF 白名单，所以直接调 REST 注册接口并传 role 可以创建管理员或员工账号；页面 /register 表单则忽略 role、固定写 CUSTOMER。
// 对照版本：backend/ 的 Spring Boot 版也有同名 RegisterRequest，字段上带 Bean Validation 注解由 Spring 自动校验；JSP 版去掉了注解，改由 ValidationUtil 手写 if 校验，字段名保持一致以便两套前端通用。
public class RegisterRequest {

    // 名字，对应 users.first_name（varchar(50) NOT NULL），JSON 键名 firstName。
    // 校验：必填、不超过 50 字符；AuthServlet 原样传给 UserDao.insert，页面注册会先 trim 再装进来。
    private String firstName;
    // 姓氏，对应 users.last_name（varchar(50) NOT NULL），JSON 键名 lastName。
    // 校验：必填、不超过 50 字符；和 firstName 一起展示在导航栏问候语、评价作者名等位置。
    private String lastName;
    // 登录邮箱，对应 users.email（varchar(100) NOT NULL，唯一索引），JSON 键名 email。
    // 校验：必填、正则格式、不超过 100 字符；注册前先 existsByEmail 查重，重复返回 400，并发时由唯一索引兜底（SQLIntegrityConstraintViolationException）。
    // 邮箱既是登录账号，也是后续 JWT 令牌的 subject（JwtUtil 签发时写入），所以同一邮箱在 users 表里只能有一条记录。
    private String email;
    // 明文密码，注意它不对应数据库里的原值：users.password（varchar(255)）存的是 BCrypt 加盐哈希。
    // 校验：必填、长度 6~40（业务策略，不是列长度限制）；不 trim，密码里的空格也算密码的一部分；页面注册失败回显时密码不会回填到表单。
    private String password;
    // 手机号，对应 users.phone（varchar(20)，可为空），JSON 键名 phone。
    // 校验：选填；填了只检查长度不超过 20，不检查是不是数字或手机号格式（ValidationUtil 的真实限制）。
    // 页面注册时 trim 助手把没填的 null 变成空串再 set 进来，所以通过页面注册的账号 phone 常是空字符串而不是 SQL NULL；REST 请求不传 phone 则是 null。
    private String phone;
    // 注册角色，对应 users.role 枚举列 enum('ADMIN','CUSTOMER','STAFF')，JSON 键名 role，可选。
    // AuthServlet：role 为 null 时默认 CUSTOMER；非空时 toUpperCase() 后必须在白名单里，否则 400 Error: Invalid Role specified!。
    // ViewServlet：页面注册不读取这个字段，直接给 UserDao.insert 传 CUSTOMER，防止有人伪造表单参数注册成管理员。
    private String role;

    // 无参构造器：Jackson 反序列化请求体时先用它 new 出空对象，再按 JSON 字段名调用对应的 setter 填值；ViewServlet.registerSubmit 也是 new RegisterRequest() 后手工 set。
    // 显式写出来比依赖编译器默认生成的构造器更清楚，也保证以后加了有参构造器时 Jackson 仍有可用的无参构造器。
    public RegisterRequest() {
    }

    // JavaBean 约定：私有字段 + 公开的 getXxx/setXxx（boolean 用 isXxx）。下面这些 getter/setter 都只是直接读写字段，没有额外逻辑，不再逐个注释。
    // Jackson 按 getter 决定 JSON 键名（getFirstName → firstName），按 setter 接收 JSON 值；JSP EL 的 ${body.firstName} 也会调用 getFirstName()。
    // 记住三者对应即可：Java 字段 firstName ↔ JSON 键 firstName ↔ users 表列 first_name，其余字段同理。
    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }
}
