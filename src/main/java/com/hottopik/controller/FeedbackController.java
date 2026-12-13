// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO dữ liệu đánh giá gửi lên từ form (số sao, nội dung)
import com.hottopik.dto.ReviewDTO;
// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Entity người dùng (bảng dbo.users)
import com.hottopik.entity.User;
// Repository truy vấn bảng dbo.users
import com.hottopik.repository.UserRepository;
// Service đánh giá website (lưu, lấy đánh giá của học viên)
import com.hottopik.service.ReviewService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Lombok sinh constructor cho các thuộc tính final
import lombok.RequiredArgsConstructor;
// Lombok sinh constructor nhận đủ tham số
import lombok.AllArgsConstructor;
// Lombok sinh getter
import lombok.Getter;
// Lombok sinh setter
import lombok.Setter;
// Mã trạng thái HTTP
import org.springframework.http.HttpStatus;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Ánh xạ request GET
import org.springframework.web.bind.annotation.GetMapping;
// Ánh xạ request POST
import org.springframework.web.bind.annotation.PostMapping;
// Đọc body JSON của request thành đối tượng Java
import org.springframework.web.bind.annotation.RequestBody;
// Trả JSON thay vì tên view
import org.springframework.web.bind.annotation.ResponseBody;

// Thông tin người dùng do Spring Security cung cấp (nếu có)
import java.security.Principal;

// Controller API đánh giá website cho học viên: gửi / sửa đánh giá và lấy đánh giá hiện có của chính mình
// Gọi từ: modal đánh giá (JS fetch) trên các trang học viên; đánh giá hiển thị ở trang chủ (HomeController)
@Controller
// Lombok sinh constructor nhận reviewService và userRepository
@RequiredArgsConstructor
public class FeedbackController { // khai báo class FeedbackController

    // Service đánh giá
    private final ReviewService reviewService;
    // Repository người dùng (tra id theo email)
    private final UserRepository userRepository;

    // Hàm phụ: xác định id người dùng hiện tại
    // [Luồng] Gọi từ: FeedbackController.submitFeedback() dòng 80, FeedbackController.myFeedback() dòng 111
    private Long currentUserId(HttpSession session, Principal principal) {
        // Nếu có Principal (đăng nhập qua Spring Security) thì tra theo email
        if (principal != null) {
            // Tìm User theo email = principal.getName() trong dbo.users
            User currentUser = userRepository.findByEmail(principal.getName()).orElse(null); // → UserRepository.findByEmail() dòng 20
            // Tìm thấy thì trả id
            if (currentUser != null) return currentUser.getId();
        }
        // Không có Principal thì đọc người dùng từ session (luồng đăng nhập chính của hệ thống)
        UserDTO loggedIn = session != null ? AuthHelper.getLoggedInUser(session) : null; // → AuthHelper.getLoggedInUser() dòng 16
        // Trả id hoặc null nếu chưa đăng nhập
        return loggedIn != null ? loggedIn.getId() : null;
    }

    // ===== GỬI / SỬA ĐÁNH GIÁ =====
    // URL: POST /api/feedback/submit, body JSON ReviewDTO {rating, comment}
    // Mỗi học viên chỉ có 1 đánh giá: lần đầu tạo mới, các lần sau cập nhật chính đánh giá đó
    @PostMapping("/api/feedback/submit") // ← gọi từ: templates/guest/home.html dòng 524, templates/topik/index.html dòng 515
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> submitFeedback(@RequestBody ReviewDTO reviewDTO, HttpSession session, Principal principal) { // hàm submitFeedback: gửi góp ý (trả ResponseEntity<?>)
        // Lấy id người dùng hiện tại bằng hàm phụ ở trên
        Long currentUserId = currentUserId(session, principal); // → FeedbackController.currentUserId() dòng 58
        // Chưa đăng nhập -> HTTP 401 kèm thông báo
        if (currentUserId == null) {
            // Trả ApiResponse(success=false, message=...)
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ApiResponse(false, "Cậu cần đăng nhập để gửi đánh giá nhé!")); // gắn nội dung response
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ReviewService.saveReview(): kiểm tra dữ liệu, tạo mới hoặc cập nhật đánh giá (bảng dbo.reviews)
            ReviewService.SaveResult result = reviewService.saveReview(currentUserId, reviewDTO); // → ReviewService.saveReview() dòng 49
            // Thành công: result.created() = true nếu là đánh giá mới, false nếu là cập nhật
            return ResponseEntity.ok().body(new ApiResponse(true, result.created()
                    ? "Cảm ơn cậu đã gửi đánh giá! Đánh giá của cậu đã được đăng tải thành công." // tiếp biểu thức của dòng trên
                    : "Đã cập nhật đánh giá của cậu!")); // tiếp biểu thức của dòng trên
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Dữ liệu không hợp lệ (số sao, độ dài nội dung...) -> HTTP 400 kèm thông báo từ service
            return ResponseEntity.badRequest().body(new ApiResponse(false, e.getMessage()));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khác -> HTTP 400 kèm thông báo chung
            return ResponseEntity.badRequest().body(new ApiResponse(false, "Không thể lưu đánh giá lúc này, cậu thử lại sau nhé."));
        }
    }

    // ===== LẤY ĐÁNH GIÁ CỦA CHÍNH MÌNH =====
    // URL: GET /api/feedback/mine
    // Dùng để form đánh giá tự điền sẵn số sao và nội dung khi mở lại
    @GetMapping("/api/feedback/mine") // ← gọi từ: static/js/review-form.js dòng 17
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> myFeedback(HttpSession session, Principal principal) { // hàm myFeedback: my góp ý (trả ResponseEntity<?>)
        // Lấy id người dùng hiện tại
        Long currentUserId = currentUserId(session, principal); // → FeedbackController.currentUserId() dòng 58
        // Chưa đăng nhập -> HTTP 401 với {exists: false}
        if (currentUserId == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(java.util.Map.of("exists", false));
        // Gọi ReviewService.getMyReview(): tìm đánh giá của người dùng (Optional)
        return reviewService.getMyReview(currentUserId) // → ReviewService.getMyReview() dòng 87
                // Có đánh giá: trả {exists, rating, comment, visible}
                .<ResponseEntity<?>>map(r -> ResponseEntity.ok(java.util.Map.of(
                        // Đã có đánh giá
                        "exists", true,
                        // Số sao (kiểu short trong entity, ép sang int)
                        "rating", (int) r.getRating(),
                        // Nội dung đánh giá
                        "comment", r.getContent(),
                        // Đánh giá đang hiển thị công khai (trạng thái APPROVED) hay bị ẩn
                        "visible", "APPROVED".equalsIgnoreCase(r.getStatus()))))
                // Chưa có đánh giá: trả {exists: false}
                .orElseGet(() -> ResponseEntity.ok(java.util.Map.of("exists", false)));
    }

    // Lớp phụ dùng làm body JSON trả về: {success: true/false, message: "..."}
    // Lombok sinh constructor 2 tham số
    @AllArgsConstructor
    // Lombok sinh getter (Jackson cần getter để chuyển thành JSON)
    @Getter
    // Lombok sinh setter
    @Setter
    public static class ApiResponse { // khai báo class ApiResponse
        // Thao tác thành công hay không
        private boolean success;
        // Thông báo hiển thị cho người dùng
        private String message;
    }
}
