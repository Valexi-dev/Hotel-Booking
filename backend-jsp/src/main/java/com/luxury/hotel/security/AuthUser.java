package com.luxury.hotel.security;

/**
 * 轻量级登录主体对象：由 JwtAuthFilter 校验令牌后放入请求属性 authUser，
 * 供各 Servlet 获取当前用户身份，注意其中不包含密码哈希。
 */
public class AuthUser {

    private final Long id;
    private final String email;
    private final String role;
    private final String firstName;
    private final String lastName;
    private final String status;

    public AuthUser(Long id, String email, String role, String firstName, String lastName, String status) {
        this.id = id;
        this.email = email;
        this.role = role;
        this.firstName = firstName;
        this.lastName = lastName;
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getRole() {
        return role;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getStatus() {
        return status;
    }

    public boolean isActive() {
        return "ACTIVE".equalsIgnoreCase(status);
    }
}
