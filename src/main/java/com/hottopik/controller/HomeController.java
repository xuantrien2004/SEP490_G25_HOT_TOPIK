// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// Entity đánh giá website (bảng dbo.reviews)
import com.hottopik.entity.Review;
// Repository truy vấn bảng dbo.reviews
import com.hottopik.repository.ReviewRepository;
// Service đánh giá (tính điểm trung bình, tổng số đánh giá)
import com.hottopik.service.ReviewService;
// Kiểu trang dữ liệu (import giữ lại, chưa dùng)
import org.springframework.data.domain.Page;
// Tạo yêu cầu phân trang (import giữ lại, chưa dùng)
import org.springframework.data.domain.PageRequest;
// Kiểu phân trang (import giữ lại, chưa dùng)
import org.springframework.data.domain.Pageable;
// Mở transaction cho hàm (để nạp lười - lazy load - quan hệ User của Review)
import org.springframework.transaction.annotation.Transactional;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// Ánh xạ request GET
import org.springframework.web.bind.annotation.GetMapping;
// Lấy tham số query
import org.springframework.web.bind.annotation.RequestParam;

// Kiểu danh sách
import java.util.List;

// Controller các trang công khai cho khách (Guest): Trang chủ, Về TOPIK, Làm thử 8 câu, FAQ, Điều khoản
@Controller
public class HomeController { // khai báo class HomeController

    // Spring tiêm repository đánh giá vào thuộc tính
    @Autowired
    // Repository đánh giá: lấy các đánh giá đang công khai kèm thông tin người viết
    private ReviewRepository reviewRepository;

    // Spring tiêm service đánh giá
    @Autowired
    // Service đánh giá: tính điểm trung bình và tổng số
    private ReviewService reviewService;

    // Tiêm service gói học nếu có (không bắt buộc)
    @Autowired(required = false)
    // Service gói học: lấy các gói VIP đang bán để hiện bảng giá ở trang chủ
    private com.hottopik.service.subscription.SubscriptionPlanService planService;

    // Spring tiêm service bài kiểm tra trình độ
    @Autowired
    // Service bài kiểm tra trình độ: cung cấp 8 câu cố định cho trang Làm thử (trialQuestions)
    private com.hottopik.service.PlacementService placementService;

    // Hàm phụ: đưa điểm trung bình và tổng số đánh giá vào model
    // Điểm trung bình + tổng số tính trên TẤT CẢ đánh giá (kể cả bị ẩn) và không phụ thuộc bộ lọc sao,
    // để việc ẩn đánh giá xấu không làm điểm trung bình đẹp hơn
    private void addRatingSummary(Model model) {
        // Gọi ReviewService.getRatingSummary(): trả về (average, total)
        ReviewService.RatingSummary summary = reviewService.getRatingSummary();
        // Điểm trung bình hiển thị ở khối đánh giá
        model.addAttribute("avgRating", summary.average());
        // Tổng số đánh giá
        model.addAttribute("totalReviews", summary.total());
    }

    // ===== TRANG CHỦ =====
    // URL: GET /?rating=1..5 (rating là bộ lọc số sao, không bắt buộc)
    // Trả về view guest/home.html: giới thiệu, bảng giá VIP, danh sách đánh giá công khai
    // Mở transaction chỉ đọc để template truy cập được review.user (nạp lười)
    @Transactional(readOnly = true)
    @GetMapping("/") // xử lý GET /
    public String index( // hàm index: index (trả String)
            @RequestParam(value = "rating", required = false) Integer rating, // rating = tham số query / form (không bắt buộc)
            Model model // tiếp câu lệnh của dòng trên
    ) { // tiếp câu lệnh của dòng trên
        // Danh sách đánh giá sẽ hiển thị
        List<Review> approvedReviews;

        // Có chọn số sao thì lọc theo số sao, không thì lấy tất cả
        if (rating != null) {
            // Truy vấn đánh giá trạng thái APPROVED có đúng số sao, kèm User (ReviewRepository.findByStatusAndRatingWithUser)
            approvedReviews = reviewRepository.findByStatusAndRatingWithUser("APPROVED", rating.shortValue());
        } else { // trường hợp còn lại
            // Truy vấn mọi đánh giá APPROVED kèm User (ReviewRepository.findByStatusWithUser)
            approvedReviews = reviewRepository.findByStatusWithUser("APPROVED");
        }

        // Truyền toàn bộ danh sách sang view; JS ở guest/home.html tự phân trang phía trình duyệt
        model.addAttribute("approvedReviews", approvedReviews);
        // Số sao đang lọc, để nút lọc tương ứng sáng lên
        model.addAttribute("selectedRating", rating);
        // Thêm điểm trung bình và tổng số đánh giá (hàm phụ ở trên)
        addRatingSummary(model);

        try { // bắt lỗi cho khối lệnh bên dưới
            // Có service gói học thì lấy bảng giá
            if (planService != null) {
                // Gọi SubscriptionPlanService.getActivePlans(): các gói đang bán
                var activePlans = planService.getActivePlans();
                // Chỉ giữ gói Premium (VIP)
                var vipPlans = activePlans.stream()
                        // Lọc theo cờ isPremium của SubscriptionPlanDTO
                        .filter(com.hottopik.dto.subscription.SubscriptionPlanDTO::isPremium)
                        .toList(); // ra danh sách
                // Danh sách gói VIP cho khối bảng giá ở trang chủ
                model.addAttribute("vipPlans", vipPlans);
            }
        // Lỗi đọc bảng giá không được làm hỏng trang chủ -> bỏ qua
        } catch (Exception ignored) {}

        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "HOT TOPIK — Nền tảng luyện thi TOPIK chuẩn Hàn Quốc");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "home");
        // Trả về template src/main/resources/templates/guest/home.html
        return "guest/home";
    }

    // ===== TRANG VỀ TOPIK =====
    // URL: GET /ve-topik hoặc /about-topik
    // Trả về view topik/index.html, kèm danh sách đánh giá công khai và điểm trung bình
    // Giữ transaction để template nạp lười được User của từng Review
    @Transactional(readOnly = true)
    @GetMapping({"/ve-topik", "/about-topik"}) // xử lý GET /ve-topik
    public String aboutTopik(Model model) { // hàm aboutTopik: about Topik (trả String)
        // Lấy mọi đánh giá APPROVED kèm thông tin người viết
        List<Review> approvedReviews = reviewRepository.findByStatusWithUser("APPROVED");

        // Danh sách đánh giá cho template
        model.addAttribute("approvedReviews", approvedReviews);
        // Điểm trung bình và tổng số đánh giá
        addRatingSummary(model);

        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Về kỳ thi TOPIK · HOT TOPIK");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "ve-topik");
        // Trả về template src/main/resources/templates/topik/index.html
        return "topik/index";
    }

    // ===== TRANG LÀM THỬ 8 CÂU (GUEST) =====
    // URL: GET /lam-thu hoặc /trial (nút "Thử 8 câu ngay" ở trang chủ, link ở footer)
    // Trả về view guest/trial.html
    @GetMapping({"/lam-thu", "/trial"})
    public String trial(Model model) { // hàm trial: làm thử (trả String)
        // Gọi PlacementService.trialQuestions(): 8 câu cố định trong ngân hàng (Nghe câu 1–4 + Đọc câu 31–34 TOPIK I),
        // mọi Guest, mọi lần mở trang đều nhận cùng 1 bộ; JS trong trial.html dựng câu hỏi từ danh sách này
        model.addAttribute("trialQuestions", placementService.trialQuestions());
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Làm thử 8 câu miễn phí · HOT TOPIK");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "trial");
        // Trả về template src/main/resources/templates/guest/trial.html
        return "guest/trial";
    }

    // ===== TRANG CÂU HỎI THƯỜNG GẶP =====
    // URL: GET /faq
    @GetMapping("/faq")
    public String faq(Model model) { // hàm faq: faq (trả String)
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Câu hỏi thường gặp");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "faq");
        // Trả về template src/main/resources/templates/info/faq.html
        return "info/faq";
    }

    // ===== TRANG ĐIỀU KHOẢN & CHÍNH SÁCH BẢO MẬT =====
    // URL: GET /terms
    @GetMapping("/terms")
    public String terms(Model model) { // hàm terms: terms (trả String)
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Điều khoản & Chính sách bảo mật");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "terms");
        // Trả về template src/main/resources/templates/info/terms.html
        return "info/terms";
    }
}
