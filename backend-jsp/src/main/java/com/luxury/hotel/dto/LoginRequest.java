package com.luxury.hotel.dto;

/**
 * 登录（POST /api/auth/login）的请求体。
 */
// 【文件导读】LoginRequest 是登录接口 POST /api/auth/login 的请求体，只有邮箱和密码两个字段。
// 前端传什么：调用方发 JSON，里面是 email 和 password 两个键；注意 JSP 主站的 /login 页面是传统表单提交，走 ViewServlet.loginSubmit，并不使用本 DTO，也不经过 /api/auth/login；本 DTO 服务的是 REST 接口调用方（例如脚本、React 对照版、接口测试）。
// 服务端怎么校验：AuthServlet.login 用 readJson 反序列化本类，请求体为 null 时返回 400 errors {request: Request body is required}；否则交给 ValidationUtil.validate(LoginRequest)，邮箱必填且要匹配邮箱正则（登录这里不检查 100 字符上限），密码只要求非空不检查长度；校验失败返回 HTTP 400 {error: Validation Failed, errors: {字段: 提示}}。
// 校验通过后：userDao.findByEmail 查 users 表，再用 BCrypt.checkpw 比对密码；邮箱不存在或密码错误统一返回 401 Invalid email or password（不区分以免暴露哪些邮箱已注册），账号 status 不是 ACTIVE 返回 403 Account is inactive；成功后由 AuthServlet.buildAuthResponse 返回 AuthResponse。
public class LoginRequest {

    // email：登录邮箱，对应 users.email（varchar(100) 唯一索引）；必填，先 trim 后做格式正则校验，但真正传给 userDao.findByEmail 的是原始字符串（带首尾空格会查不到），格式不对返回 400；正常不会为 null。
    // password：登录密码明文，仅用于 BCrypt.checkpw(明文, 数据库哈希) 校验，不会写入数据库也不会出现在日志或响应中；必填（非空即可），长度规则 6 到 40 只在注册时检查；数据库 users.password 存的是 BCrypt 加盐哈希。
    // 两个字段都是 private 且没有校验注解，校验规则集中在 ValidationUtil，和注册请求共用同一个工具类。
    private String email;
    private String password;

    // 无参构造器：空实现，创建出的对象 email 和 password 都是 null；Jackson 反序列化请求体时需要它先实例化对象，再调用 setEmail、setPassword 填值。
    public LoginRequest() {
    }

    // getter/setter 是标准 JavaBean 写法：setEmail 把 JSON 里的 email 写进字段，getEmail 给 ValidationUtil 和 AuthServlet 读；EL 里如果把它放进 request 属性，${loginRequest.email} 会调用 getEmail()。
    // Jackson 反序列化时按属性名匹配 JSON 键，多出来的字段（例如前端误传的 role）会被 JsonUtil 的 FAIL_ON_UNKNOWN_PROPERTIES=false 忽略；字段缺失时保持 null，由后续校验判空并报 400。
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
}
