package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.Review; // entity Review
import org.springframework.data.domain.Page; // trang kết quả
import org.springframework.data.domain.Pageable; // tham số phân trang
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== ReviewRepository: TRUY VẤN BẢNG reviews (ĐÁNH GIÁ CỦA HỌC VIÊN) =====
// Dùng ở ReviewService, OperationService, HomeController
// Truy vấn đánh giá: lọc theo trạng thái / số sao (JOIN FETCH user để tránh lỗi lazy) và tính trung bình tất cả đánh giá.
@Repository // Spring bean repository
public interface ReviewRepository extends JpaRepository<Review, Long> { // kế thừa CRUD sẵn

    // Mọi đánh giá kèm user, mới nhất trước
    // [Luồng] Gọi từ: OperationService.getReviews() dòng 183
    @Query("SELECT r FROM Review r JOIN FETCH r.user ORDER BY r.createdAt DESC") // câu JPQL tự viết
    List<Review> findAllWithUser(); // hàm

    // Dùng JOIN FETCH để load luôn thông tin User, tránh tuyệt đối lỗi LazyInitializationException (Dùng cho danh sách đầy đủ)
    // [Luồng] Gọi từ: HomeController.index() dòng 88, HomeController.aboutTopik() dòng 130, ReviewService.getApprovedReviews() dòng 98
    @Query("SELECT r FROM Review r JOIN FETCH r.user WHERE LOWER(r.status) = LOWER(:status) ORDER BY r.createdAt DESC") // câu JPQL tự viết
    List<Review> findByStatusWithUser(@Param("status") String status); // status = trạng thái

    // Hỗ trợ phân trang cho toàn bộ review theo trạng thái kèm JOIN FETCH user
    @Query(value = "SELECT r FROM Review r JOIN FETCH r.user WHERE LOWER(r.status) = LOWER(:status)", // câu lấy dữ liệu
            countQuery = "SELECT COUNT(r) FROM Review r WHERE LOWER(r.status) = LOWER(:status)") // câu đếm tổng (cho phân trang)
    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    Page<Review> findByStatusWithUserPage(@Param("status") String status, Pageable pageable); // status, pageable = trang / kích thước

    // Hỗ trợ phân trang VÀ lọc theo số sao kèm JOIN FETCH user
    @Query(value = "SELECT r FROM Review r JOIN FETCH r.user WHERE LOWER(r.status) = LOWER(:status) AND r.rating = :rating", // câu lấy dữ liệu
            countQuery = "SELECT COUNT(r) FROM Review r WHERE LOWER(r.status) = LOWER(:status) AND r.rating = :rating") // câu đếm
    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    Page<Review> findByStatusAndRating(@Param("status") String status, @Param("rating") Short rating, Pageable pageable); // status, rating = số sao, pageable
    // Lọc theo số sao cho trang chủ. Phải JOIN FETCH user: open-in-view=false nên template đọc rev.user
    // sau khi transaction đóng sẽ ném LazyInitializationException nếu user chưa được nạp sẵn.
    // [Luồng] Gọi từ: HomeController.index() dòng 85
    @Query("SELECT r FROM Review r JOIN FETCH r.user WHERE LOWER(r.status) = LOWER(:status) AND r.rating = :rating ORDER BY r.createdAt DESC") // câu JPQL tự viết
    List<Review> findByStatusAndRatingWithUser(@Param("status") String status, @Param("rating") Short rating); // status, rating

    // Điểm trung bình trên TẤT CẢ review (kể cả review bị Operation Manager ẩn), null khi bảng rỗng.
    // Ẩn review chỉ ẩn nội dung bình luận, không được làm thay đổi điểm trung bình.
    // [Luồng] Gọi từ: ReviewService.getRatingSummary() dòng 129
    @Query("SELECT AVG(r.rating) FROM Review r") // câu JPQL tự viết
    Double averageRatingAll(); // trung bình số sao

    // Mỗi học viên chỉ có 1 đánh giá. Lấy bản mới nhất để vẫn chạy đúng nếu DB cũ còn sót bản trùng.
    // [Luồng] Gọi từ: ReviewService.saveReview() dòng 61, ReviewService.getMyReview() dòng 89
    Optional<Review> findFirstByUser_IdOrderByCreatedAtDescIdDesc(Long userId); // đánh giá mới nhất của học viên
}