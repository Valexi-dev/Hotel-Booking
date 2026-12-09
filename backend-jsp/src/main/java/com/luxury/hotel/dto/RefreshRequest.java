package com.luxury.hotel.dto;

/**
 * JavaBean for POST /api/auth/refresh.
 */
public class RefreshRequest {

    private String refreshToken;

    public RefreshRequest() {
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(String refreshToken) {
        this.refreshToken = refreshToken;
    }
}
