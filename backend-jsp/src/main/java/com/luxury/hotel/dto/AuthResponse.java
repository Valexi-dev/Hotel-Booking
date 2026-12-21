package com.luxury.hotel.dto;

/**
 * 登录与刷新令牌后返回的认证信息，字段结构与原后端保持一致，前端可直接复用。
 */
// 【文件导读】AuthResponse 是登录接口 POST /api/auth/login 和刷新令牌接口 POST /api/auth/refresh 成功时的响应体，会被序列化成 JSON 返回给调用方。
// 它不对应单独一张表：字段来自 users 表的一行（由 UserDao.findByEmail 查出的 UserRecord）加上 JwtUtil 现场签发的两个 JWT，在 AuthServlet.buildAuthResponse 里用全参构造器一次性组装。
// 谁在读它：浏览器里的 app.js 在 LUX.api 收到 401 时拿 refreshToken 调刷新接口，再把新的 accessToken/refreshToken 写回 localStorage 的 user；页面脚本也从 localStorage 取 userId、email、firstName 等去调用下单、通知等 REST 接口。
// 与页面登录的区别：JSP 主站的 /login 表单提交走 ViewServlet.loginSubmit，成功后把资料和同一对令牌装进 Session 里的 ViewUser，再通过 head.jspf 的 data-* 属性交给 app.js，并不直接解析 AuthResponse；本类主要服务 /api/auth/* 的 JSON 调用方以及 React 对照版。
// 安全要点：响应里永远不包含 password 哈希；权限控制仍以服务端 JwtAuthFilter 和 AuthorizationRules 为准，前端拿到的 role 只用于界面显示。
public class AuthResponse {

    // 以下字段都是 private（只有本类内部能直接访问），由 AuthServlet 组装后交给 Jackson 按 getter 名转成 JSON 键；这里没有任何校验注解，因为它是服务端生成的响应，值都来自数据库和 JwtUtil。
    // accessToken：访问令牌，JwtUtil.generateAccessToken(email) 以邮箱为 subject 签发，默认有效期 24 小时（AppConfig.jwtExpirationMs 默认 86400000 毫秒）；app.js 每次调用接口把它放进 Authorization: Bearer 请求头，缺失或过期时服务端返回 401。
    // refreshToken：刷新令牌，generateRefreshToken(email) 签发，默认 7 天（604800000 毫秒）；只在 POST /api/auth/refresh 的请求体里使用，浏览器把它和 accessToken 一起存在 localStorage 的 user 对象中。
    // email：登录账号，对应 users.email（唯一索引），也是两个 JWT 的 subject；页面收据、个人资料和接口调用都会用到，正常不会为空。
    // role：用户角色，对应 users.role 枚举 ADMIN/CUSTOMER/STAFF；前端可以用它决定显示哪些入口，但真正的权限校验在服务端完成，不能只信前端。
    // firstName、lastName：名和姓，对应 users.first_name、users.last_name（均为 NOT NULL）；页面问候语、订单收据和员工面板的姓名展示用。
    // userId：用户主键，对应 users.id（bigint 自增）；booking-wizard.js 下单时作为 BookingRequest.userId 提交，app.js 查通知时拼 /api/notifications/user/{userId}。
    // phone：手机号，对应 users.phone（varchar(20)，允许为 null）；个人资料回填与展示，未填写时为 null。
    // profileImage：头像地址，对应 users.profile_image（varchar(255)，允许为 null）；页面头像展示，未上传时为 null 或空。
    private String accessToken;
    private String refreshToken;
    private String email;
    private String role;
    private String firstName;
    private String lastName;
    private Long userId;
    private String phone;
    private String profileImage;

    // 无参构造器：方法体为空，九个字段都保持 null；Jackson 反序列化或 JavaBean 工具需要无参构造才能先创建对象再逐个 set。
    // 登录响应主要走下面的全参构造器，保留这个无参构造是为了和原 Spring 版 DTO 结构一致，也方便测试时先 new 再 set。
    public AuthResponse() {
    }

    // 全参构造器：参数顺序与字段声明顺序完全一致（两个令牌、邮箱、角色、名、姓、userId、电话、头像），AuthServlet.buildAuthResponse 用它一行完成赋值。
    // 注意参数里没有密码哈希，说明响应对象在设计上就排除了敏感字段；传入的值直接赋给字段，不做校验或脱敏。
    public AuthResponse(String accessToken, String refreshToken, String email, String role,
                        String firstName, String lastName, Long userId, String phone, String profileImage) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.email = email;
        this.role = role;
        this.firstName = firstName;
        this.lastName = lastName;
        this.userId = userId;
        this.phone = phone;
        this.profileImage = profileImage;
    }

    // 下面是一组标准 getter/setter：字段私有、方法公开，这就是 JavaBean 的“属性”机制，外部代码不能直接改字段，只能通过 setXxx 写入、getXxx 读取。
    // 对 JSP 来说，如果 AuthResponse 被放进 request 属性，EL 写 ${authResponse.accessToken} 会自动调用 getAccessToken()，${authResponse.userId} 调 getUserId()（去掉 get、首字母小写），不需要写方法名。
    // 对 JSON 来说，BaseApiServlet.writeJson 用的 Jackson 按 getter 名生成键：getAccessToken 对应 accessToken、getProfileImage 对应 profileImage；字段为 null 时 JSON 里输出 null。
    // 每个 getter/setter 都只是简单返回或赋值，没有业务逻辑，所以不逐个重复解释；setter 主要供 Jackson 反序列化和测试使用。
    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(String refreshToken) {
        this.refreshToken = refreshToken;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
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

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getProfileImage() {
        return profileImage;
    }

    public void setProfileImage(String profileImage) {
        this.profileImage = profileImage;
    }
}
