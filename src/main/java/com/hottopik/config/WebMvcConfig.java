package com.hottopik.config; // gói cấu hình

import org.springframework.beans.factory.annotation.Autowired; // inject
import org.springframework.context.annotation.Configuration; // class cấu hình
import org.springframework.web.servlet.config.annotation.InterceptorRegistry; // nơi đăng ký interceptor
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer; // cấu hình Spring MVC

// ===== WebMvcConfig: ĐĂNG KÝ INTERCEPTOR =====
@Configuration // class cấu hình
public class WebMvcConfig implements WebMvcConfigurer { // cài đặt WebMvcConfigurer

    private final RoleSecurityInterceptor roleSecurityInterceptor; // interceptor phân quyền
    private final SubscriptionSessionInterceptor subscriptionSessionInterceptor; // interceptor đồng bộ Premium

    // [Luồng] Constructor: Spring tự tạo bean WebMvcConfig và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired // Spring inject
    public WebMvcConfig(RoleSecurityInterceptor roleSecurityInterceptor, // constructor
                        SubscriptionSessionInterceptor subscriptionSessionInterceptor) { // 2 interceptor
        this.roleSecurityInterceptor = roleSecurityInterceptor; // gán
        this.subscriptionSessionInterceptor = subscriptionSessionInterceptor; // gán
    }

    // ===== ĐĂNG KÝ INTERCEPTOR =====
    // Đăng ký RoleSecurityInterceptor cho mọi URL: trang học viên bắt buộc đăng nhập; các cổng quản trị, nội dung, vận hành và giảng viên kiểm tra thêm vai trò.
    @Override // ghi đè
    public void addInterceptors(InterceptorRegistry registry) { // Spring gọi khi khởi động
        registry.addInterceptor(roleSecurityInterceptor) // interceptor phân quyền
                .addPathPatterns("/**") // mọi URL
                .excludePathPatterns("/css/**", "/js/**", "/images/**", "/static/**", "/error", "/favicon.ico", // trừ tài nguyên tĩnh
                        "/", "/ve-topik", "/about-topik", "/lam-thu", "/trial", "/faq", "/terms", // trang công khai (UC-02, UC-05)
                        "/placement/media/**", // audio/ảnh của trang Làm thử
                        "/login", "/register", "/verify-otp", "/resend-verify-otp", "/verify-email", // đăng nhập, đăng ký, OTP
                        "/forgot-password", "/reset-password-otp", "/resend-reset-otp", "/logout", // quên mật khẩu, đăng xuất
                        "/auth/google", "/auth/google-client-id", // Google Sign-In
                        "/payment/vnpay/ipn", "/payment/vnpay/return"); // VNPay gọi về (không có session)
        // Module gói học: cập nhật quyền Premium của học viên theo database ở mỗi request.
        registry.addInterceptor(subscriptionSessionInterceptor) // interceptor đồng bộ Premium
                .addPathPatterns("/**") // mọi URL
                .excludePathPatterns("/css/**", "/js/**", "/images/**", "/static/**", "/error", "/favicon.ico", // trừ tài nguyên tĩnh
                        "/payment/vnpay/ipn"); // và IPN của VNPay
    }
}
