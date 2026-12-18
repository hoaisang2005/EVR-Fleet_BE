package com.group7.evr.controllers;

import com.group7.evr.config.SessionAuthInterceptor;
import com.group7.evr.dto.UserRegistrationRequest;
import com.group7.evr.entity.User;
import com.group7.evr.service.UserService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Map;

@Controller
@RequiredArgsConstructor
public class AuthMvcController {

    private final UserService userService;

    @GetMapping("/login")
    public String loginPage(
            @RequestParam(required = false) String verified,
            @RequestParam(required = false) String loggedOut,
            @RequestParam(required = false) String reason,
            HttpSession session,
            Model model
    ) {
        Object existing = session.getAttribute(SessionAuthInterceptor.SESSION_USER_KEY);
        if (existing instanceof User u) {
            return "redirect:" + resolveHomeByRole(u);
        }
        if ("true".equalsIgnoreCase(verified)) {
            model.addAttribute("successMessage", "Tài khoản đã được xác thực thành công! Bạn có thể đăng nhập ngay.");
        } else if ("false".equalsIgnoreCase(verified)) {
            model.addAttribute("errorMessage", reason != null ? reason : "Liên kết xác thực không hợp lệ hoặc đã hết hạn.");
        }
        if ("true".equalsIgnoreCase(loggedOut)) {
            model.addAttribute("successMessage", "Bạn đã đăng xuất khỏi hệ thống.");
        }
        model.addAttribute("googleConfig", userService.getGoogleAuthConfig());
        return "auth/login";
    }

    @PostMapping("/login")
    public String doLogin(
            @RequestParam String email,
            @RequestParam String password,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Map<String, Object> result = userService.login(email, password);
            User loggedUser = (User) result.get("user");
            session.setAttribute(SessionAuthInterceptor.SESSION_USER_KEY, loggedUser);
            return "redirect:" + resolveHomeByRole(loggedUser);
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            redirectAttributes.addFlashAttribute("lastEmail", email);
            return "redirect:/login";
        }
    }

    @PostMapping("/google-login")
    public String doGoogleLogin(
            @RequestParam(required = false) String credential,
            @RequestParam(required = false) String devEmail,
            @RequestParam(required = false) String devName,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Map<String, Object> result = userService.loginWithGoogle(credential, devEmail, devName);
            User loggedUser = (User) result.get("user");
            session.setAttribute(SessionAuthInterceptor.SESSION_USER_KEY, loggedUser);
            redirectAttributes.addFlashAttribute("successMessage", result.get("message"));
            return "redirect:" + resolveHomeByRole(loggedUser);
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/login";
        }
    }

    @RequestMapping(value = "/logout", method = {RequestMethod.GET, RequestMethod.POST})
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login?loggedOut=true";
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        if (!model.containsAttribute("registrationRequest")) {
            model.addAttribute("registrationRequest", new UserRegistrationRequest());
        }
        model.addAttribute("googleConfig", userService.getGoogleAuthConfig());
        return "auth/register";
    }

    @PostMapping("/register")
    public String doRegister(
            @Valid @ModelAttribute("registrationRequest") UserRegistrationRequest request,
            BindingResult bindingResult,
            @RequestParam(value = "personalIdImage", required = false) MultipartFile personalIdImage,
            @RequestParam(value = "licenseImage", required = false) MultipartFile licenseImage,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        if (bindingResult.hasErrors()) {
            String msg = bindingResult.getFieldErrors().isEmpty()
                    ? "Thông tin đăng ký không hợp lệ."
                    : bindingResult.getFieldErrors().get(0).getDefaultMessage();
            model.addAttribute("errorMessage", msg);
            model.addAttribute("googleConfig", userService.getGoogleAuthConfig());
            return "auth/register";
        }
        try {
            User created = userService.register(request, personalIdImage, licenseImage);
            redirectAttributes.addFlashAttribute("email", created.getEmail());
            redirectAttributes.addFlashAttribute("autoVerified", Boolean.TRUE.equals(created.getEmailVerified()));
            redirectAttributes.addFlashAttribute("devOtp", created.getDevOtp());
            return "redirect:/register/success?email=" + created.getEmail();
        } catch (Exception ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("googleConfig", userService.getGoogleAuthConfig());
            return "auth/register";
        }
    }

    @GetMapping("/register/success")
    public String registerSuccessPage(@RequestParam(required = false) String email, Model model) {
        if (!model.containsAttribute("email") && email != null) {
            model.addAttribute("email", email);
        }
        return "auth/verify-otp";
    }

    @PostMapping("/verify-otp")
    public String doVerifyOtp(
            @RequestParam String email,
            @RequestParam String otp,
            RedirectAttributes redirectAttributes
    ) {
        try {
            userService.verifyOtp(email, otp);
            return "redirect:/login?verified=true";
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            redirectAttributes.addFlashAttribute("email", email);
            return "redirect:/register/success?email=" + email;
        }
    }

    @PostMapping("/resend-otp")
    public String doResendOtp(@RequestParam String email, RedirectAttributes redirectAttributes) {
        try {
            String devOtp = userService.resendOtp(email);
            redirectAttributes.addFlashAttribute("email", email);
            if (devOtp != null) {
                redirectAttributes.addFlashAttribute("devOtp", devOtp);
                redirectAttributes.addFlashAttribute("successMessage", "Chế độ Dev: Mã OTP mới đã được tạo.");
            } else {
                redirectAttributes.addFlashAttribute("successMessage", "Mã OTP mới đã được gửi đến email của bạn.");
            }
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("email", email);
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/register/success?email=" + email;
    }

    @GetMapping("/verify-email")
    public String verifyEmailLink(@RequestParam("token") String token, RedirectAttributes redirectAttributes) {
        try {
            userService.verifyEmailToken(token);
            return "redirect:/login?verified=true";
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/login?verified=false";
        }
    }

    private String resolveHomeByRole(User user) {
        if (user == null || user.getRole() == null) {
            return "/";
        }
        return switch (user.getRole()) {
            case ADMIN -> "/admin/dashboard";
            case STAFF -> "/staff/dashboard";
            case CUSTOMER -> "/dashboard";
        };
    }
}
