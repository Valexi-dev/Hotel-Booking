package com.luxury.hotel.dto;

/**
 * 刷新令牌（POST /api/auth/refresh）的请求体。
 */
// 【文件导读】RefreshRequest 是刷新令牌接口 POST /api/auth/refresh 的请求体，只有一个 refreshToken 字段。
// 前端什么时候传：app.js 的 LUX.api 发现某个接口返回 401，且 localStorage 的 user 里有 refreshToken 时，自动调用 LUX.refresh，向 /api/auth/refresh 发只含 refreshToken 键的 JSON；刷新成功后把响应里的新 accessToken（和 refreshToken）合并回 localStorage，再重试原请求一次；刷新失败就清掉本地用户，让用户重新登录。
// 服务端怎么校验：AuthServlet.refresh 用 readJson 反序列化本类，请求体为 null 时返回 400 errors {refreshToken: Refresh token is required}；否则交给 ValidationUtil.validate(RefreshRequest) 检查 refreshToken 非空，空或纯空白返回 400 Validation Failed。非空后调 jwtUtil.validate(token) 验签并检查是否过期，不通过返回 401 Invalid or expired refresh token；通过后取 subject 邮箱查用户，用户已被删除也返回 401；成功则签发新 accessToken，返回 AuthResponse（refreshToken 仍是请求里的原值，没有做令牌轮换）。
// 补充：这个方法不检查用户 status 是否 ACTIVE；但之后访问业务接口时 JwtAuthFilter 每次会查库校验状态，被停用账号仍会被拒。页面会话 ViewUser 有 30 分钟不活动过期，和这里的 JWT 刷新是两套机制。
public class RefreshRequest {

    // refreshToken：登录或页面登录时 JwtUtil.generateRefreshToken(email) 签发的刷新令牌，默认有效期 7 天（604800000 毫秒），以邮箱为 subject；前端从 localStorage 的 user.refreshToken 取出提交，也随页面 head.jspf 的 data-refresh-token 下发。
    // 它是必填且不能全是空白；服务端只验证签名、过期和用户是否存在，不存数据库、没有黑名单，也没有在刷新时换发新的 refreshToken；字段为 null 或空白会得到 400，签名不对、被篡改或已过期得到 401。
    private String refreshToken;

    // 无参构造器：空实现，创建出的对象 refreshToken 为 null；Jackson 反序列化请求体时需要它，先实例化再调用 setRefreshToken。
    public RefreshRequest() {
    }

    // getter/setter 是标准 JavaBean 读写：setRefreshToken 把 JSON 的 refreshToken 写进字段，getRefreshToken 供 ValidationUtil 和 AuthServlet 读取；若放进 request 属性，EL 的 ${refreshRequest.refreshToken} 会调用 getRefreshToken()。
    // Jackson 按属性名匹配 JSON 键，未知字段会被 JsonUtil 的 FAIL_ON_UNKNOWN_PROPERTIES=false 忽略；缺失字段保持 null，交给校验工具报 400；类里没有校验注解，所有检查都在 ValidationUtil 和 JwtUtil 完成。
    public String getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(String refreshToken) {
        this.refreshToken = refreshToken;
    }
}
