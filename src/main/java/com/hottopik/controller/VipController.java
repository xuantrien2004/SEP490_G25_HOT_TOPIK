// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Annotation ánh xạ request GET
import org.springframework.web.bind.annotation.GetMapping;

// Controller giữ lại các đường dẫn VIP cũ (trước đây giá viết cứng trong HTML, trang thanh toán giả).
// Nay toàn bộ chuyển sang module Gói học mới (SubscriptionController): giá lấy từ database, thanh toán qua VNPay Sandbox.
// Giữ URL cũ để các link trong navbar và các trang khác vẫn chạy. Các template vip/*.html cũ không bị xóa.
@Controller
public class VipController { // khai báo class VipController

    // URL cũ: GET /vip hoặc /vip/thanh-toan
    // [Luồng] URL: GET /vip, GET /vip/thanh-toan ← gọi từ: templates/exam/play.html, templates/exam/result.html, templates/fragments/footer.html, templates/fragments/navbar.html, templates/learner/profile.html …
    @GetMapping({"/vip", "/vip/thanh-toan"}) // ← gọi từ: templates/exam/play.html dòng 156, templates/exam/result.html dòng 822, templates/fragments/footer.html dòng 67, templates/fragments/navbar.html dòng 158 … (+16)
    public String vip() { // hàm vip: VIP (trả String)
        // Chuyển sang trang bảng giá gói học mới (SubscriptionController xử lý /subscription/plans)
        return "redirect:/subscription/plans"; // → SubscriptionController.plans() dòng 97
    }

    // URL cũ: GET /vip/ket-qua (trang kết quả thanh toán giả)
    // [Luồng] URL: GET /vip/ket-qua ← gọi từ: templates/vip/checkout.html
    @GetMapping("/vip/ket-qua")
    public String result() { // hàm result: kết quả (trả String)
        // Chuyển sang trang lịch sử giao dịch thật (SubscriptionController xử lý /subscription/transactions)
        return "redirect:/subscription/transactions"; // → SubscriptionController.transactions() dòng 407
    }

    // URL cũ: GET /goi-cua-toi hoặc /vip/my-package
    // [Luồng] URL: GET /goi-cua-toi, GET /vip/my-package ← gọi từ: templates/fragments/navbar.html, templates/learner/profile.html, templates/vip/result.html
    @GetMapping({"/goi-cua-toi", "/vip/my-package"}) // ← gọi từ: templates/fragments/navbar.html dòng 153, templates/fragments/navbar.html dòng 236, templates/learner/profile.html dòng 291, templates/vip/result.html dòng 67
    public String myPackage() { // hàm myPackage: my Package (trả String)
        // Chuyển sang trang "Gói của tôi" mới (SubscriptionController xử lý /subscription/my-plan)
        return "redirect:/subscription/my-plan"; // → SubscriptionController.myPlan() dòng 162
    }
}
