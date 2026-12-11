package com.group7.evr.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

/**
 * Verifies Bearer HMAC-SHA256 JWT tokens on protected /api/** endpoints
 * and enforces coarse-grained RBAC for /api/admin/** and /api/staff/**.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtTokenService jwtTokenService;

    @Value("${app.auth.enforce-jwt:true}")
    private boolean enforceJwt;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!enforceJwt) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        String method = request.getMethod();

        if (!path.startsWith("/api/") || HttpMethod.OPTIONS.matches(method) || isPublicEndpoint(path, method)) {
            filterChain.doFilter(request, response);
            return;
        }

        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Phiên đăng nhập không hợp lệ hoặc đã hết hạn.");
            return;
        }

        String token = authHeader.substring(7).trim();
        Map<String, Object> claims;
        try {
            claims = jwtTokenService.parseAndValidate(token);
        } catch (IllegalArgumentException ex) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Token xác thực không hợp lệ hoặc đã hết hạn.");
            return;
        }

        String role = claims.get("role") != null ? claims.get("role").toString().toUpperCase() : "";
        request.setAttribute("authenticatedUserId", claims.get("sub"));
        request.setAttribute("authenticatedUserRole", role);

        if (path.startsWith("/api/admin/") && !"ADMIN".equals(role)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Bạn không có quyền quản trị viên để truy cập chức năng này.");
            return;
        }

        if ((path.equals("/api/users")
                || path.equals("/api/users/risk")
                || path.matches("^/api/users/\\d+/status$")) && !"ADMIN".equals(role)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Bạn không có quyền quản trị viên để quản lý người dùng.");
            return;
        }

        if (path.matches("^/api/users/\\d+/verify$") && !"STAFF".equals(role) && !"ADMIN".equals(role)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Chỉ nhân viên hoặc quản trị viên mới có quyền xác minh tài khoản.");
            return;
        }

        if ((path.equals("/api/staff") || path.matches("^/api/staff/\\d+$"))
                && !HttpMethod.GET.matches(method)
                && !"ADMIN".equals(role)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Chỉ quản trị viên mới có quyền thêm, sửa hoặc xóa nhân viên.");
            return;
        }

        if (path.startsWith("/api/staff/") && !"STAFF".equals(role) && !"ADMIN".equals(role)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Chỉ nhân viên trạm hoặc quản trị viên mới có quyền truy cập.");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isPublicEndpoint(String path, String method) {
        if (path.equals("/api/users/login")
                || path.equals("/api/users/register")
                || path.equals("/api/users/verify-email")
                || path.equals("/api/users/verify-otp")
                || path.equals("/api/users/resend-otp")
                || (HttpMethod.POST.matches(method) && path.equals("/api/users/resend-verification"))) {
            return true;
        }
        if (HttpMethod.GET.matches(method)) {
            return path.startsWith("/api/stations")
                    || path.startsWith("/api/vehicles")
                    || path.startsWith("/api/charging-ports")
                    || path.startsWith("/api/contracts/vehicle/");
        }
        return false;
    }

    private void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"message\":\"" + message.replace("\"", "\\\"") + "\"}");
    }
}
