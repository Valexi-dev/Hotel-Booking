package com.luxury.hotel.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.util.Date;

/**
 * JWT 工具类：与原 Spring Boot 后端签发的令牌格式兼容，
 * 载荷以邮箱作为 subject，使用同一 Base64 密钥进行 HMAC-SHA 签名。
 */
// 【文件导读】JwtUtil 是 JWT（JSON Web Token）的签发与校验工具：把登录用户的邮箱做成一张“服务器签过名的电子通行证”，之后每次 /api/* 请求由 JwtAuthFilter 验签并取出邮箱。
// 对照版本：它对应原 Spring Boot 版的 backend/src/main/java/com/luxury/hotel/security/JwtUtils.java，两套后端使用同一个 Base64 密钥和同样的载荷格式（subject=邮箱、iat、exp），所以令牌格式互相兼容。
// 谁创建它：JwtAuthFilter.init()（鉴权每个 /api/* 请求）、AuthServlet.init()（登录、刷新令牌时签发）、ViewServlet.init()（登录成功时签发令牌放进 Session 供页面脚本使用），三处都用 AppConfig.jwtSecret()、jwtExpirationMs()、jwtRefreshExpirationMs() 构造，保证用同一把密钥。
// 提供什么：generateAccessToken(email) 签发短期访问令牌（默认 24 小时）；generateRefreshToken(email) 签发长期刷新令牌（默认 7 天）；validate(token) 验签并检查过期返回 true/false；getEmail(token) 从已验签的令牌里取出 subject 邮箱。
// JWT 长什么样：由三段 Base64URL 字符串用点连接——Header（签名算法，如 HS256）、Payload（载荷：sub 邮箱、iat 签发时间、exp 过期时间）、Signature（用密钥对前两段做的 HMAC 签名）。Payload 只是 Base64 编码不是加密，任何人都能解开看到邮箱，所以里面不放密码等敏感信息；关键是签名：改了任何一段，验签就会失败。
// 流程例子：登录成功 → AuthServlet 调 generateAccessToken(email) 得到令牌返回浏览器 → app.js 存进 localStorage，之后每次 LUX.api 请求加请求头 Authorization: Bearer 令牌 → JwtAuthFilter 调 validate(token) 验签查过期，通过后 getEmail(token) 取邮箱再查库拿角色 → 令牌过期或签名不对时 validate 返回 false，过滤器把 authUser 置空，受保护接口返回 401，前端再用 refreshToken 调 /api/auth/refresh 换新令牌。
// 老师可能追问：Session 和 JWT 有什么区别？→ Session 是服务器内存里保存的会话数据，浏览器只拿一个 JSESSIONID（放在 Cookie 里），服务器按 id 找回数据，能随时销毁，但多台服务器要共享会话存储；JWT 是把用户信息（这里只有邮箱）和过期时间写成载荷、由服务器签名后交给客户端保存，服务器不存任何状态，验签即可信任，适合 REST 接口和跨端调用，代价是无法主动作废——登出只清浏览器本地副本，已签发令牌在过期前仍有效，除非改密钥或像本项目这样每请求查库检查用户是否启用。本系统页面导航用 Session（ViewUser），页面里的脚本调 /api/* 用 JWT（AuthUser），两套并存。
public class JwtUtil {

    // 签名和验签用的 HMAC 密钥（javax.crypto.SecretKey 接口），final 表示构造后不能更换；它只保存在服务端，不发给浏览器。
    // 密钥一旦泄露，别人就能伪造任意邮箱的令牌，所以 AppConfig 提醒上线必须用 JWT_SECRET 环境变量覆盖默认密钥。
    private final SecretKey key;
    // 访问令牌有效期（毫秒），来自 AppConfig.jwtExpirationMs()，默认 86400000 毫秒即 24 小时；有效期短一些是为了降低令牌泄露后的风险，过期后前端用刷新令牌换新的。
    private final long accessExpirationMs;
    // 刷新令牌有效期（毫秒），来自 AppConfig.jwtRefreshExpirationMs()，默认 604800000 毫秒即 7 天；刷新令牌只用于 POST /api/auth/refresh 换取新的访问令牌。
    private final long refreshExpirationMs;

    // 构造器：参数 base64Secret 是 Base64 编码的密钥字符串（AppConfig.jwtSecret()）；accessExpirationMs、refreshExpirationMs 是两种令牌的有效期毫秒数。
    // 为什么在构造器里解码密钥：密钥只需处理一次，之后签发/验签复用同一个 SecretKey 对象；本类没有可变状态，多个请求线程共用一个实例是安全的。
    public JwtUtil(String base64Secret, long accessExpirationMs, long refreshExpirationMs) {
        // Decoders.BASE64.decode 把 Base64 字符串解码成字节数组（字符串不是合法 Base64 会抛 IllegalArgumentException）；
        // Keys.hmacShaKeyFor 根据字节长度自动选 HMAC-SHA 算法（至少 256 位即 32 字节，太短会抛 WeakKeyException），生成 HMAC 签名密钥。这一步在 Servlet/Filter 的 init() 里只执行一次。
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64Secret));
        this.accessExpirationMs = accessExpirationMs;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    // 生成访问令牌：参数 email 是登录用户邮箱（写入载荷的 subject），返回三段式 JWT 字符串，过期时间用 accessExpirationMs。
    // 调用方：AuthServlet.login（登录成功）、AuthServlet.refresh（换新令牌）、ViewServlet.createSession（登录后把令牌放进 Session 再带给页面脚本）。
    public String generateAccessToken(String email) {
        return buildToken(email, accessExpirationMs);
    }

    // 生成刷新令牌：参数 email 同上，过期时间用更长的 refreshExpirationMs。调用方与 generateAccessToken 相同。
    // 如实说明：本类没有在载荷里放“令牌类型”字段，访问令牌和刷新令牌结构完全一样、只有 exp 不同，所以刷新令牌在过期前理论上也能当访问令牌用，访问令牌也能拿去 /api/auth/refresh 换新令牌；这是沿用原接口约定的简化设计。
    public String generateRefreshToken(String email) {
        return buildToken(email, refreshExpirationMs);
    }

    // 私有辅助：按传入的有效期构造令牌，generateAccessToken 和 generateRefreshToken 都委托给它，避免重复写签发代码。参数 email 作为 subject，expirationMs 决定 exp。
    // 这里用的是 jjwt 0.12 的链式 Builder API：subject/issuedAt/expiration 设置载荷，signWith 签名，compact 输出最终字符串。
    private String buildToken(String email, long expirationMs) {
        // 当前时间，签发时间 iat 和过期时间 exp 共用同一个 now 作基准，避免取两次时间产生毫秒级误差。
        Date now = new Date();
        return Jwts.builder()
                // 载荷 sub = 邮箱，这是后续 JwtAuthFilter 查库的唯一线索；令牌里故意不放角色和账号状态，角色每次请求都从数据库查最新值。
                .subject(email)
                .issuedAt(now)
                // 过期时间 = 当前毫秒数 + 有效期。之后 JwtUtil.parse 验签时会自动校验 exp，过期会抛 ExpiredJwtException（JwtException 的子类），validate 把它转成 false。
                .expiration(new Date(now.getTime() + expirationMs))
                // 用 HMAC 密钥签名，jjwt 根据密钥长度自动选择 HS256/HS384/HS512 算法；签名保证载荷没有被篡改。
                .signWith(key)
                // 把 JWT 序列化成 header.payload.signature 三段字符串，也就是返回给调用方的令牌。
                .compact();
    }

    // 验签并检查过期：参数 token 是浏览器带来的令牌字符串；返回 true 表示签名正确、未过期、格式合法，false 表示任何一项不通过。
    // 关键步骤：直接调用 parse(token)；把 JwtException（过期、签名不符、格式错误、算法不匹配等都是它的子类）和 IllegalArgumentException（token 为 null 或空串等）一起捕获并返回 false，所以调用方不会因为坏令牌抛异常。
    // 注意边界：validate 返回 true 只代表“令牌本身有效”，不代表用户仍存在或已启用——那一步由 JwtAuthFilter 查库并调用 AuthUser.isActive() 完成。
    public boolean validate(String token) {
        try {
            // 解析成功说明验签和过期检查都通过，直接返回 true。
            parse(token);
            return true;
        // 多重捕获（用 | 同时接住两种异常）：任何令牌问题都统一当作“无效”，返回 false，不把异常堆栈暴露给调用方。
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    // 从令牌里取出 subject（登录邮箱）。调用方都必须先用 validate 确认令牌有效（JwtAuthFilter、AuthServlet.refresh 都是先 validate 再 getEmail）；如果直接对无效令牌调用，parse 会抛 JwtException 这种未受检异常，没人接就会变成 500。
    public String getEmail(String token) {
        return parse(token).getSubject();
    }

    // 私有方法：用同一个 key 验签并解析令牌，返回 Claims（JWT 载荷，类似 Map，getSubject() 取 sub）。
    // Jwts.parser().verifyWith(key) 指定验签密钥，build() 创建解析器，parseSignedClaims(token) 校验格式、签名和 exp/nbf 并返回 Jws，getPayload() 取出 Claims；任何一步失败都抛 JwtException，由调用方决定是返回 false（validate）还是向上抛（getEmail）。
    private Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
