package com.luxury.hotel.servlet;

import com.luxury.hotel.exception.ApiException;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.util.JsonUtil;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Base class that centralises JSON handling and exception-to-JSON conversion.
 */
public abstract class BaseApiServlet extends HttpServlet {

    protected static final Logger log = LoggerFactory.getLogger(BaseApiServlet.class);

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            if ("PATCH".equalsIgnoreCase(request.getMethod())) {
                doPatch(request, response);
                return;
            }
            super.service(request, response);
        } catch (ApiException e) {
            writeErrorBody(response, e.getStatus(), reasonPhrase(e.getStatus()), e.getMessage());
        } catch (Exception e) {
            if (response.isCommitted()) {
                log.error("Unhandled API error after response commit: {} {}", request.getMethod(), request.getRequestURI(), e);
                throw new ServletException(e);
            }
            log.error("Unhandled API error: {} {}", request.getMethod(), request.getRequestURI(), e);
            writeError(response, 500, "Internal server error");
        }
    }

    /**
     * HttpServlet does not dispatch PATCH; subclasses may override this method.
     */
    protected void doPatch(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Method not allowed");
    }

    protected <T> T readJson(HttpServletRequest request, Class<T> type) throws IOException {
        return JsonUtil.MAPPER.readValue(request.getInputStream(), type);
    }

    protected void writeJson(HttpServletResponse response, int status, Object body) throws IOException {
        if (response.isCommitted()) {
            log.warn("Response already committed; skipping JSON write.");
            return;
        }
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        JsonUtil.MAPPER.writeValue(response.getWriter(), body);
    }

    protected void writeError(HttpServletResponse response, int status, String message) throws IOException {
        writeJson(response, status, Map.of("message", message));
    }

    /**
     * Error payload used by the old GlobalExceptionHandler ({timestamp,status,error,message}).
     */
    protected void writeErrorBody(HttpServletResponse response, int status, String error, String message)
            throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", status);
        body.put("error", error);
        body.put("message", message);
        writeJson(response, status, body);
    }

    /**
     * Validation failure payload matching the old MethodArgumentNotValidException handler.
     */
    protected void writeValidationError(HttpServletResponse response, Map<String, String> errors) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", 400);
        body.put("error", "Validation Failed");
        body.put("errors", errors);
        writeJson(response, 400, body);
    }

    protected DataSource dataSource() {
        return (DataSource) getServletContext().getAttribute("dataSource");
    }

    /**
     * Reason phrases used by the old GlobalExceptionHandler payloads.
     */
    private static String reasonPhrase(int status) {
        return switch (status) {
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 409 -> "Conflict";
            case 503 -> "Service Unavailable";
            default -> "Internal Server Error";
        };
    }

    protected AuthUser authUser(HttpServletRequest request) {
        return (AuthUser) request.getAttribute("authUser");
    }
}
