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
public class UserAuthDao {

    private static final String FIND_BY_EMAIL =
            "SELECT id, email, role, status, first_name, last_name FROM users WHERE email = ?";

    private final DataSource dataSource;

    public UserAuthDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public Optional<AuthUser> findByEmail(String email) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(FIND_BY_EMAIL)) {
            statement.setQueryTimeout(5);
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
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
