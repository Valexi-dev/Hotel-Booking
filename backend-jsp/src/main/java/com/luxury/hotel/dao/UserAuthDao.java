package com.luxury.hotel.dao;

import com.luxury.hotel.security.AuthUser;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/**
 * 认证过滤器专用的精简查询：只按邮箱取出身份与权限所需的字段，
 * 不加载完整用户信息，避免把密码哈希带进请求上下文。
 */
// 【文件导读】UserAuthDao 是“认证过滤器专用的精简用户查询”：只按邮箱从 users 表取 6 个和身份/权限有关的列（id、email、role、status、first_name、last_name），不查密码哈希、手机号、头像。
// 为什么单独写一个 DAO 而不是用 UserDao：JwtAuthFilter 对每个 /api/* 请求都要根据 JWT 里的邮箱查一次用户，只需要判断“账号在不在、是否启用、是什么角色”；不查 password 列，就不会把密码哈希带进请求属性或日志，也少传几个字段。
// 谁调用：JwtAuthFilter.doFilter()——解析 Authorization: Bearer 令牌、校验签名与过期时间后，用令牌里的邮箱调 findByEmail(email)，把返回的 AuthUser 放进 request 属性 authUser（以及 authUserId / authEmail / authRole），再交给 AuthorizationRules 做路由级授权。
// 查哪张表：users（WHERE email = ?，email 上有唯一索引，所以最多一行）。
// 返回给谁：Optional<AuthUser>；AuthUser 是只含身份字段的轻量对象，供各 Servlet 用 authUser(request) 取出当前登录者；查不到或已停用时过滤器不会放行（记录 authError）。
// 异常：数据库异常抛 SQLException，JwtAuthFilter 捕获后记日志并返回 503“Authentication service unavailable”。
public class UserAuthDao {

    // FIND_BY_EMAIL：认证专用的查询语句。列清单特意只取 id、email、role、status、first_name、last_name，故意不含 password 列，避免密码哈希进入请求上下文。
    // private static final：仅本类可用、全类共用一份、不可变；WHERE email = ? 用占位符接收用户输入，防止 SQL 注入。
    private static final String FIND_BY_EMAIL =
            "SELECT id, email, role, status, first_name, last_name FROM users WHERE email = ?";

    // dataSource：连接池引用，由 JwtAuthFilter.init() 在过滤器初始化时从 ServletContext 属性中取出并传入；本类只保存引用，不负责创建或关闭连接池。
    // private final：只在本类内部使用，且构造后不可更换；本类没有可变状态，多线程共享一个实例是安全的。
    private final DataSource dataSource;

    // 构造器：保存连接池引用，构造时不会连接数据库；每次调用 findByEmail 才向连接池借连接。
    public UserAuthDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // findByEmail(email)：按邮箱查登录身份，查到返回 Optional.of(AuthUser)，查不到返回 Optional.empty()。
    // 参数 email 来自 JWT 令牌的 subject（JwtUtil.getEmail 解析出来的），不是请求参数里直接传的；返回的 AuthUser 字段对应关系：
    // id → AuthUser.id；email → email；role → role（ADMIN / CUSTOMER / STAFF，授权规则据此判断）；first_name → firstName；last_name → lastName；status → status（ACTIVE / INACTIVE，AuthUser.isActive() 判断是否启用）。
    // statement.setQueryTimeout(5)：最多等 5 秒；setString(1, email) 把邮箱绑定到唯一的占位符 ?。
    // try-with-resources 依次声明 Connection、PreparedStatement、ResultSet，方法结束自动关闭并把连接归还连接池。
    // 调用方后续判断：found.isPresent() && found.get().isActive() 才认为登录有效；否则把 authError 设为“User is inactive or not found”。
    public Optional<AuthUser> findByEmail(String email) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(FIND_BY_EMAIL)) {
            statement.setQueryTimeout(5);
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                // 把结果行的 6 列按 AuthUser 构造器的顺序装进去：getLong(“id”)、getString(“email”)、getString(“role”)、getString(“first_name”)、getString(“last_name”)、getString(“status”)。
                // 注意这里用列名而不是下标，SQL 里列顺序调整了也不影响；整个对象不含密码哈希，可以放心放进 request 属性。
                return Optional.of(new AuthUser(
                        rs.getLong("id"),
                        rs.getString("email"),
                        rs.getString("role"),
                        rs.getString("first_name"),
                        rs.getString("last_name"),
                        rs.getString("status")
                ));
            }
        }
    }
}
