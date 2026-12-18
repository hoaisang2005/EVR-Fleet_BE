package com.group7.evr.config;

import com.group7.evr.entity.User;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;

@ControllerAdvice
public class GlobalExceptionHandler {

    @ModelAttribute("currentUser")
    public User populateCurrentUser(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object attr = session.getAttribute(SessionAuthInterceptor.SESSION_USER_KEY);
        return attr instanceof User user ? user : null;
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String handleMaxUploadSize(MaxUploadSizeExceededException ex, HttpServletResponse response, Model model) {
        response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
        model.addAttribute("errorTitle", "Tệp tải lên quá lớn");
        model.addAttribute("errorMessage", "Kích thước tệp vượt quá giới hạn cho phép (tối đa 5 MB).");
        return "error/error";
    }

    @ExceptionHandler(ResponseStatusException.class)
    public String handleResponseStatus(ResponseStatusException ex, HttpServletResponse response, Model model) {
        response.setStatus(ex.getStatusCode().value());
        model.addAttribute("errorTitle", "Lỗi " + ex.getStatusCode().value());
        model.addAttribute("errorMessage", ex.getReason() != null ? ex.getReason() : "Yêu cầu không hợp lệ.");
        return "error/error";
    }

    @ExceptionHandler(Exception.class)
    public String handleGeneralException(Exception ex, HttpServletResponse response, Model model) {
        int status = (ex instanceof IllegalStateException)
                ? HttpStatus.CONFLICT.value()
                : HttpStatus.BAD_REQUEST.value();
        response.setStatus(status);
        model.addAttribute("errorTitle", "Không thể xử lý yêu cầu");
        model.addAttribute("errorMessage", ex.getMessage() != null ? ex.getMessage() : "Đã xảy ra lỗi hệ thống.");
        return "error/error";
    }
}
