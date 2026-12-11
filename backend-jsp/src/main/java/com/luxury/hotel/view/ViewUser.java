package com.luxury.hotel.view;

import java.io.Serializable;

/**
 * Session-scoped authenticated user for server-rendered JSP pages. It also
 * carries the JWT pair so the browser can call the unchanged REST API.
 */
public class ViewUser implements Serializable {

    private final long userId;
    private final String email;
    private final String firstName;
    private final String lastName;
    private final String phone;
    private final String profileImage;
    private final String role;
    private final String accessToken;
    private final String refreshToken;

    public ViewUser(long userId, String email, String firstName, String lastName, String phone,
                    String profileImage, String role, String accessToken, String refreshToken) {
        this.userId = userId;
        this.email = email;
        this.firstName = firstName;
        this.lastName = lastName;
        this.phone = phone;
        this.profileImage = profileImage;
        this.role = role;
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
    }

    public long getUserId() {
        return userId;
    }

    public String getEmail() {
        return email;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getPhone() {
        return phone;
    }

    public String getProfileImage() {
        return profileImage;
    }

    public String getRole() {
        return role;
    }

    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(role);
    }

    public boolean isStaff() {
        return "STAFF".equalsIgnoreCase(role);
    }

    public boolean isCustomer() {
        return "CUSTOMER".equalsIgnoreCase(role);
    }

    public String getAccessToken() {
        return accessToken;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public String getDashboardPath() {
        if (isAdmin()) {
            return "/admin";
        }
        if (isStaff()) {
            return "/staff";
        }
        return "/dashboard";
    }
}
