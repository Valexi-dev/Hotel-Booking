package com.luxury.hotel.exception;

/**
 * 业务异常：携带希望返回给前端的 HTTP 状态码与错误信息，
 * 由 Servlet 统一捕获后转成 JSON 错误响应，无需每个方法重复处理。
 */
public class ApiException extends RuntimeException {

    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
