package com.luxury.hotel.filter;

import com.luxury.hotel.config.AppConfig;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 跨域过滤器：作用等同于原 Spring 的 CorsConfigurationSource。
 * 允许来源取自配置项 APP_CORS_ALLOWED_ORIGINS（可用逗号分隔多个，或配置为 *），
 * 同时处理浏览器的 OPTIONS 预检请求。
 */
public class CorsFilter implements Filter {

    private Set<String> allowedOrigins;
    private boolean allowAll;

    @Override
    public void init(FilterConfig filterConfig) {
        String configured = AppConfig.corsAllowedOrigins();
        allowAll = configured != null && configured.trim().equals("*");
        allowedOrigins = new HashSet<>();
        if (!allowAll) {
            Arrays.stream(configured.split("\\s*,\\s*"))
                    .filter(value -> !value.isBlank())
                    .forEach(allowedOrigins::add);
        }
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String origin = httpRequest.getHeader("Origin");
        if (origin != null && (allowAll || allowedOrigins.contains(origin))) {
            httpResponse.setHeader("Access-Control-Allow-Origin", origin);
            httpResponse.setHeader("Vary", "Origin");
            httpResponse.setHeader("Access-Control-Allow-Credentials", "true");
        }

        httpResponse.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, PATCH, OPTIONS");
        httpResponse.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type, Cache-Control, X-Requested-With");
        httpResponse.setHeader("Access-Control-Expose-Headers", "Authorization");
        httpResponse.setHeader("Access-Control-Max-Age", "3600");

        if ("OPTIONS".equalsIgnoreCase(httpRequest.getMethod())) {
            httpResponse.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }

        chain.doFilter(request, response);
    }
}
