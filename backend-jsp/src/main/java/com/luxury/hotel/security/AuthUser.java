package com.luxury.hotel.security;

/**
 * Lightweight authenticated principal stored on the request by JwtAuthFilter.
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
