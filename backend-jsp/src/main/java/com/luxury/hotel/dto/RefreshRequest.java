package com.luxury.hotel.dto;

/**
 * 刷新令牌（POST /api/auth/refresh）的请求体。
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
