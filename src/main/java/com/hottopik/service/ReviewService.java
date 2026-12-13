// Gói chứa các Service của hệ thống
package com.hottopik.service;

// DTO đánh giá
import com.hottopik.dto.ReviewDTO;
// Entity đánh giá (dbo.reviews)
import com.hottopik.entity.Review;
// Entity người dùng
import com.hottopik.entity.User;
// Repository đánh giá
import com.hottopik.repository.ReviewRepository;
// Repository người dùng
import com.hottopik.repository.UserRepository;
// Lombok: tạo constructor cho các trường final
import lombok.RequiredArgsConstructor;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Kiểu danh sách
import java.util.List;
// Gom stream thành danh sách
import java.util.stream.Collectors;

// Service đánh giá website: mỗi học viên một đánh giá (gửi lần đầu là tạo, lần sau là sửa)
// và tính điểm trung bình (tính cả đánh giá bị ẩn).
// Dùng bởi FeedbackController (gửi đánh giá) và HomeController (hiển thị ở trang chủ)
@Service
// Constructor tự sinh cho 2 repository
@RequiredArgsConstructor
public class ReviewService { // khai báo class ReviewService

    // Repository đánh giá
    private final ReviewRepository reviewRepository;
    // Repository người dùng
    private final UserRepository userRepository;

    // Kết quả lưu: created=true khi tạo mới, false khi cập nhật đánh giá đã có.
    public record SaveResult(Review review, boolean created) {}

    // ===== LƯU ĐÁNH GIÁ =====
    // Mỗi học viên chỉ có 1 đánh giá: chưa có thì tạo mới (đăng ngay, APPROVED như trước),
    // đã có thì cập nhật số sao + nội dung của chính đánh giá đó.
    // Cập nhật giữ nguyên trạng thái hiển thị: đánh giá đã bị Operation Manager ẩn vẫn ẩn,
    // để không lách kiểm duyệt bằng cách sửa nội dung.
    // [Luồng] Gọi từ: FeedbackController.submitFeedback() dòng 89
    @Transactional
    public SaveResult saveReview(Long userId, ReviewDTO reviewDTO) { // hàm saveReview: lưu đánh giá (trả SaveResult)
        // Không có dữ liệu -> lỗi
        if (reviewDTO == null) throw new IllegalArgumentException("Dữ liệu đánh giá không hợp lệ.");
        // Số sao 1..5
        int rating = reviewDTO.getRating();
        if (rating < 1 || rating > 5) throw new IllegalArgumentException("Số sao phải từ 1 đến 5."); // nếu rating < 1 hoặc rating > 5 -> báo lỗi
        // Nội dung (cắt khoảng trắng), bắt buộc, tối đa 1000 ký tự
        String content = reviewDTO.getComment() == null ? "" : reviewDTO.getComment().trim();
        if (content.isEmpty()) throw new IllegalArgumentException("Cậu vui lòng nhập nội dung góp ý nhé!"); // nếu content rỗng -> báo lỗi
        if (content.length() > 1000) throw new IllegalArgumentException("Nội dung đánh giá tối đa 1000 ký tự."); // nếu content.length() > 1000 -> báo lỗi

        // Đánh giá mới nhất của học viên (nếu có)
        Review existing = reviewRepository.findFirstByUser_IdOrderByCreatedAtDescIdDesc(userId).orElse(null); // → ReviewRepository.findFirstByUser_IdOrderByCreatedAtDescIdDesc() dòng 55
        // Đã có -> cập nhật số sao + nội dung
        if (existing != null) {
            existing.setRating((short) rating); // gọi existing.setRating()
            existing.setContent(content); // gọi existing.setContent()
            return new SaveResult(reviewRepository.save(existing), false); // trả kết quả của reviewRepository.save()
        }

        // Chưa có -> đọc người dùng
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng")); // không có thì báo lỗi
        // Tạo đánh giá mới, trạng thái APPROVED
        Review review = Review.builder()
                .user(user) // gọi tiếp user()
                .rating((short) rating) // gọi tiếp rating()
                .content(content) // gọi tiếp content()
                .status("APPROVED") // gọi tiếp status()
                .build(); // tạo đối tượng
        // INSERT và trả kết quả "tạo mới"
        return new SaveResult(reviewRepository.save(review), true);
    }

    // ===== ĐÁNH GIÁ HIỆN CÓ CỦA HỌC VIÊN =====
    // Để điền sẵn vào form sửa; rỗng nếu chưa đánh giá
    // [Luồng] Gọi từ: FeedbackController.myFeedback() dòng 115
    @Transactional(readOnly = true)
    public java.util.Optional<Review> getMyReview(Long userId) { // hàm getMyReview: lấy My đánh giá (trả java.util.Optional<Review>)
        if (userId == null) return java.util.Optional.empty(); // nếu userId chưa có -> dừng, trả kết quả
        return reviewRepository.findFirstByUser_IdOrderByCreatedAtDescIdDesc(userId); // trả kết quả của reviewRepository.findFirstByUser_IdOrderByCreatedAtDescIdDesc() → ReviewRepository.findFirstByUser_IdOrderByCreatedAtDescIdDesc() dòng 55
    }

    // ===== DANH SÁCH ĐÁNH GIÁ ĐANG HIỂN THỊ =====
    // Lấy danh sách các đánh giá đã được duyệt (APPROVED) kèm JOIN FETCH để tránh LazyInitializationException
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public List<ReviewDTO> getApprovedReviews() { // hàm getApprovedReviews: lấy đã duyệt đánh giá (trả List<ReviewDTO>)
        // Gọi ReviewRepository.findByStatusWithUser("APPROVED")
        List<Review> approvedReviews = reviewRepository.findByStatusWithUser("APPROVED"); // → ReviewRepository.findByStatusWithUser() dòng 28

        // Đổi từng đánh giá thành ReviewDTO
        return approvedReviews.stream().map(review -> {
            // Tên hiển thị của tác giả (không có -> "Ẩn danh")
            String authorName = (review.getUser() != null) ? review.getUser().getDisplayName() : "Ẩn danh";

            return new ReviewDTO( // trả new ReviewDTO(
                    review.getId(), // gọi review.getId()
                    authorName, // tiếp câu lệnh của dòng trên
                    review.getRating(), // gọi review.getRating()
                    review.getContent(), // gọi review.getContent()
                    true, // approved = true vì đã được duyệt
                    review.getCreatedAt() != null ? review.getCreatedAt().toString() : ""
            );
        }).collect(Collectors.toList()); // gom thành danh sách
    }

    // Điểm trung bình (làm tròn 1 chữ số) và tổng số đánh giá dùng cho khối tổng quan.
    public record RatingSummary(double average, long total) {}

    // ===== ĐIỂM TRUNG BÌNH ĐÁNH GIÁ =====
    // Tính trên TẤT CẢ review, kể cả review bị Operation Manager ẩn: ẩn chỉ để giấu nội dung bình luận,
    // không được dùng để "làm đẹp" điểm trung bình. Cũng không phụ thuộc bộ lọc số sao đang chọn.
    // Chưa có review nào thì hiển thị mặc định 5.0 như trước.
    // [Luồng] Gọi từ: HomeController.addRatingSummary() dòng 62
    @Transactional(readOnly = true)
    public RatingSummary getRatingSummary() { // hàm getRatingSummary: lấy Rating tóm tắt (trả RatingSummary)
        // Tổng số đánh giá
        long total = reviewRepository.count();
        // Trung bình số sao (ReviewRepository.averageRatingAll)
        Double avg = reviewRepository.averageRatingAll(); // → ReviewRepository.averageRatingAll() dòng 51
        // Chưa có -> 5.0, 0
        if (total == 0 || avg == null) return new RatingSummary(5.0, 0);
        // Làm tròn 1 chữ số thập phân
        return new RatingSummary(Math.round(avg * 10.0) / 10.0, total);
    }
}
