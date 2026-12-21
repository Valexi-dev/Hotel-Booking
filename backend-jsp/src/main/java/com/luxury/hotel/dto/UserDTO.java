package com.luxury.hotel.dto;

/**
 * 用户展示对象，字段结构与原 Spring Boot 接口一致。
 * 有意不包含密码哈希，避免敏感信息被序列化返回给前端。
 */
// 【文件导读】UserDTO 是“对外安全的用户展示对象”，只带 users 表里可以给前端看的字段，有意不包含 password 列（密码哈希）。
// 数据来源：UserDao 把 users 表一行先映射成内部类 UserRecord（含密码哈希，只在服务端用），再通过 UserRecord.toDTO() 或 findCustomers() 转成 UserDTO；字段来自 users 表的 id、first_name、last_name、email、phone、profile_image、role、status，不含 created_at、updated_at、password。
// 谁在用它：① UsersServlet：GET /api/users/profile 返回当前登录用户的 UserDTO；PUT /api/users/profile 把请求体 JSON 反序列化成 UserDTO，只取 firstName、lastName、phone、profileImage（没传的字段沿用数据库当前值），更新后返回新的 UserDTO；GET /api/users（仅管理员）返回所有 CUSTOMER 的 UserDTO 列表；DELETE /api/users/{id}（仅管理员）删除用户；
// ② customer-dashboard.jsp 的资料表单提交 PUT /api/users/profile，请求体就是 {firstName, lastName, phone, profileImage} 四个字段，成功后把值同步进 localStorage 并刷新页面——页面首屏显示的姓名、头像来自 Session 里的 ViewUser，而不是这个 DTO；③ 目前页面没有用 EL 渲染 UserDTO 的地方，它主要作为 REST 接口的 JSON 结构和请求体。
// 安全要点：响应里永远不会出现密码哈希；PUT /api/users/profile 只允许改自己的姓名、电话、头像地址，请求体里即使传了 id、email、role、status 也会被 Servlet 忽略（用数据库当前值覆盖），防止用户自己提权或改邮箱。
// 校验：DTO 本身没有校验注解；UsersServlet.updateProfile 只做 null 合并，不校验长度或格式，超长最终由数据库列长度兜底（SQL 异常 → 500）。
// 对照版本：backend/ 的 Spring 版也有同名 UserDTO，字段相同；Spring 版用 JPA 实体映射，JSP 版用手写 JDBC + UserRecord 中转。
public class UserDTO {

    // 用户主键，对应 users.id；由 UserRecord.toDTO() 填入。响应 JSON 键名 id；PUT /api/users/profile 不使用请求体里的 id，始终用 JWT 邮箱查出的当前用户 id。
    private Long id;
    // 名字，对应 users.first_name（varchar(50) NOT NULL）；JSON 键名 firstName，资料表单可以修改。
    private String firstName;
    // 姓氏，对应 users.last_name（varchar(50) NOT NULL）；JSON 键名 lastName，资料表单可以修改。
    private String lastName;
    // 登录邮箱，对应 users.email（varchar(100)，唯一索引）；JSON 键名 email。只读展示字段：资料更新接口不会修改邮箱，请求体里传了也会用数据库当前值填回响应。
    private String email;
    // 电话，对应 users.phone（varchar(20)，可为 null）；JSON 键名 phone，资料表单可以修改；请求体不传或传 null 时 UsersServlet 沿用数据库原值。
    private String phone;
    // 系统角色，对应 users.role 枚举 ADMIN/CUSTOMER/STAFF；JSON 键名 role。只读：资料更新接口不允许改角色，响应里填数据库当前值。
    private String role;
    // 头像地址，对应 users.profile_image（varchar(255)，可为 null）；JSON 键名 profileImage，资料表单可以修改。
    // 值可以是 DiceBear 头像 URL，也可以是 ProfileImageServlet 上传后返回的 /api/users/profile-image/xxx 地址；页面用 fn:escapeXml 输出，避免属性注入。
    private String profileImage;
    // 账号状态，对应 users.status 枚举 ACTIVE/INACTIVE；JSON 键名 status。只读：账号是否启用由数据库/管理员维护，资料接口不改它；被停用的账号无法登录，旧 JWT 也会被 JwtAuthFilter 拒绝。
    private String status;

    // 无参构造器：Jackson 把 PUT /api/users/profile 的请求体反序列化成 UserDTO 时先用它创建空对象，再按 JSON 字段调用 setter。
    public UserDTO() {
    }

    // 全参构造器：UserDao.UserRecord.toDTO() 和 UsersServlet.updateProfile 组装响应对象时一次性给 8 个字段赋值；参数顺序是 (id, firstName, lastName, email, phone, role, profileImage, status)，调用处必须按同样顺序传。
    // 注意它故意没有 passwordHash 参数——这个构造器产出的对象可以直接交给 Jackson 返回给浏览器。
    public UserDTO(Long id, String firstName, String lastName, String email, String phone,
                   String role, String profileImage, String status) {
        this.id = id;
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.phone = phone;
        this.role = role;
        this.profileImage = profileImage;
        this.status = status;
    }

    // JavaBean 说明：下面这组 getter/setter 都是直接读写字段。Jackson 按 getter 生成 JSON 键（getId → id、getProfileImage → profileImage），反序列化请求体时按 setter 赋值；目前没有 JSP 用 EL 读 UserDTO，但写法与其它 DTO 一致，将来放进 request 属性也能直接被 ${user.email} 读取。
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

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

    public String getProfileImage() {
        return profileImage;
    }

    public void setProfileImage(String profileImage) {
        this.profileImage = profileImage;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
