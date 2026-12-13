// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model chứa dữ liệu truyền sang template Thymeleaf
import org.springframework.ui.Model;
// Annotation ánh xạ request GET
import org.springframework.web.bind.annotation.GetMapping;

// Spring đăng ký lớp này là Controller
@Controller
// Controller của màn hình Onboarding (chọn cách bắt đầu học cho học viên mới)
public class OnboardingController {

    // ===== MÀN HÌNH ONBOARDING =====
    // URL: GET /onboarding (học viên mới được dẫn tới sau khi đăng ký/đăng nhập lần đầu)
    // Trả về view onboarding/index.html: chọn làm bài kiểm tra đầu vào hoặc tự khai báo trình độ
    @GetMapping("/onboarding") // ← gọi từ: templates/guest/home.html dòng 67, templates/guest/home.html dòng 370, templates/placement/declare.html dòng 26, templates/placement/intro.html dòng 22 … (+1)
    public String onboarding(Model model) { // hàm onboarding: onboarding (trả String)
        // Tiêu đề tab trình duyệt, được fragments/head.html đọc ra
        model.addAttribute("pageTitle", "Chọn cách bắt đầu");
        // Trả về template src/main/resources/templates/onboarding/index.html
        return "onboarding/index"; // → templates/onboarding/index.html
    }
}
