package com.group7.evr.config;

import org.springframework.http.HttpStatus;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, Object> handleValidationException(BindException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        String firstMessage = "Dữ liệu đầu vào không hợp lệ";
        for (FieldError err : ex.getBindingResult().getFieldErrors()) {
            String msg = err.getDefaultMessage() != null ? err.getDefaultMessage() : "Giá trị không hợp lệ";
            fieldErrors.putIfAbsent(err.getField(), msg);
            if (fieldErrors.size() == 1) {
                firstMessage = msg;
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", firstMessage);
        body.put("errors", fieldErrors);
        return body;
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
    public Map<String, String> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex) {
        return Map.of("message", "Kích thước tệp tải lên vượt quá giới hạn cho phép (tối đa 5 MB).");
    }

    @ExceptionHandler(SecurityException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public Map<String, String> handleSecurityException(SecurityException ex) {
        return Map.of("message", ex.getMessage() != null ? ex.getMessage() : "Bạn không có quyền thực hiện thao tác này.");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleBadRequest(IllegalArgumentException ex) {
        return Map.of("message", ex.getMessage() != null ? ex.getMessage() : "Yêu cầu không hợp lệ");
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleConflict(IllegalStateException ex) {
        return Map.of("message", ex.getMessage() != null ? ex.getMessage() : "Xung đột trạng thái dữ liệu");
    }

    @ExceptionHandler(RuntimeException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleRuntimeException(RuntimeException ex) {
        return Map.of("message", ex.getMessage() != null ? ex.getMessage() : "Đã xảy ra lỗi xử lý yêu cầu");
    }
}
