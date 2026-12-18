package com.group7.evr.config;

import com.group7.evr.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * Spring MVC Session-based Authentication & RBAC Interceptor.
 */
@Component
public class SessionAuthInterceptor implements HandlerInterceptor {

    public static final String SESSION_USER_KEY = "CURRENT_USER";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        String path = request.getRequestURI();
        String method = request.getMethod();

        if (isPublicPath(path, method)) {
            return true;
        }

        HttpSession session = request.getSession(false);
        User currentUser = session != null ? (User) session.getAttribute(SESSION_USER_KEY) : null;

        if (currentUser == null) {
            response.sendRedirect("/login");
            return false;
        }

        String role = currentUser.getRole() != null ? currentUser.getRole().name().toUpperCase() : "";

        if (path.startsWith("/admin") && !"ADMIN".equals(role)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Bạn không có quyền quản trị viên để truy cập chức năng này.");
            return false;
        }

        if (path.startsWith("/staff") && !"STAFF".equals(role) && !"ADMIN".equals(role)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Chỉ nhân viên trạm hoặc quản trị viên mới có quyền truy cập.");
            return false;
        }

        return true;
    }

    private boolean isPublicPath(String path, String method) {
        if (path.equals("/")
                || path.equals("/login")
                || path.equals("/register")
                || path.equals("/register/success")
                || path.equals("/verify-otp")
                || path.equals("/resend-otp")
                || path.equals("/verify-email")
                || path.equals("/google-login")
                || path.equals("/logout")
                || path.startsWith("/error")
                || path.equals("/favicon.ico")
                || path.startsWith("/css/")
                || path.startsWith("/js/")
                || path.startsWith("/images/")
                || path.startsWith("/uploads/")) {
            return true;
        }
        if (HttpMethod.GET.matches(method)) {
            return path.equals("/stations")
                    || path.startsWith("/stations/")
                    || path.equals("/vehicles")
                    || path.startsWith("/vehicles/");
        }
        return false;
    }
}
