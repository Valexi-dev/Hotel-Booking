package com.luxury.hotel.util;

import com.luxury.hotel.dto.LoginRequest;
import com.luxury.hotel.dto.RefreshRequest;
import com.luxury.hotel.dto.RegisterRequest;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Replicates the Bean Validation rules previously declared on the DTOs.
 */
public final class ValidationUtil {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private ValidationUtil() {
    }

    public static Map<String, String> validate(RegisterRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (isBlank(request.getFirstName())) {
            errors.put("firstName", "First name is required");
        } else if (request.getFirstName().length() > 50) {
            errors.put("firstName", "First name cannot exceed 50 characters");
        }

        if (isBlank(request.getLastName())) {
            errors.put("lastName", "Last name is required");
        } else if (request.getLastName().length() > 50) {
            errors.put("lastName", "Last name cannot exceed 50 characters");
        }

        if (isBlank(request.getEmail())) {
            errors.put("email", "Email is required");
        } else if (!EMAIL_PATTERN.matcher(request.getEmail().trim()).matches()) {
            errors.put("email", "Invalid email format");
        } else if (request.getEmail().length() > 100) {
            errors.put("email", "Email cannot exceed 100 characters");
        }

        if (isBlank(request.getPassword())) {
            errors.put("password", "Password is required");
        } else if (request.getPassword().length() < 6 || request.getPassword().length() > 40) {
            errors.put("password", "Password must be between 6 and 40 characters");
        }

        if (request.getPhone() != null && request.getPhone().length() > 20) {
            errors.put("phone", "Phone number cannot exceed 20 characters");
        }
        return errors;
    }

    public static Map<String, String> validate(LoginRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (isBlank(request.getEmail())) {
            errors.put("email", "Email is required");
        } else if (!EMAIL_PATTERN.matcher(request.getEmail().trim()).matches()) {
            errors.put("email", "Invalid email format");
        }
        if (isBlank(request.getPassword())) {
            errors.put("password", "Password is required");
        }
        return errors;
    }

    public static Map<String, String> validate(RefreshRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (isBlank(request.getRefreshToken())) {
            errors.put("refreshToken", "Refresh token is required");
        }
        return errors;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
