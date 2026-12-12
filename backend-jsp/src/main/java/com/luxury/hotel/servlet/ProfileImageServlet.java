package com.luxury.hotel.servlet;

import com.luxury.hotel.config.AppConfig;
import com.luxury.hotel.security.AuthUser;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;

/**
 * /api/users/profile-image/* 接口：处理头像图片的上传与读取。
 * 上传时用 UUID 重命名文件并按 UPLOAD_DIR 落盘；读取时校验路径归一化结果仍在
 * 上传目录内，防止通过 ../ 做目录穿越。
 */
public class ProfileImageServlet extends BaseApiServlet {

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = request.getPathInfo();
        if (path == null || path.length() <= 1) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String filename = path.substring(1);
        Path baseDir = uploadDir();
        Path file = baseDir.resolve(filename).normalize();
        if (!file.startsWith(baseDir) || !Files.isRegularFile(file)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String contentType = Files.probeContentType(file);
        response.setContentType(contentType != null ? contentType : "image/jpeg");
        response.setContentLengthLong(Files.size(file));
        try (InputStream input = Files.newInputStream(file)) {
            input.transferTo(response.getOutputStream());
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        String contentType = request.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith("multipart/form-data")) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        Part filePart;
        try {
            filePart = request.getPart("file");
        } catch (ServletException | IllegalStateException e) {
            log.warn("Invalid profile image upload: {}", e.getMessage());
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        if (filePart == null || filePart.getSize() == 0) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        String extension = "";
        String submittedName = filePart.getSubmittedFileName();
        if (submittedName != null && submittedName.lastIndexOf('.') >= 0) {
            extension = submittedName.substring(submittedName.lastIndexOf('.'));
            if (!extension.matches("\\.[A-Za-z0-9]{1,10}")) {
                extension = "";
            }
        }
        String filename = UUID.randomUUID() + extension;
        Path directory = uploadDir();
        Files.createDirectories(directory);
        try (InputStream input = filePart.getInputStream()) {
            Files.copy(input, directory.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
        }

        String url = request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort()
                + request.getContextPath() + "/api/users/profile-image/" + filename;
        writeJson(response, HttpServletResponse.SC_OK, Map.of("url", url));
    }

    private Path uploadDir() {
        return Paths.get(AppConfig.uploadDir()).toAbsolutePath().normalize();
    }
}
