package com.hottopik.service.tuanpm; // gói unit test của TuanPM (Report 5: UTC28–UTC35)

import com.hottopik.repository.ReviewRepository; // repository đánh giá
import com.hottopik.repository.UserRepository; // repository người dùng
import com.hottopik.service.ReviewService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test

import static org.junit.jupiter.api.Assertions.*; // các hàm assert
import static org.mockito.ArgumentMatchers.any; // khớp tham số bất kỳ
import static org.mockito.Mockito.*; // mock, when, verify

/**
 * UTC29 – ReviewService.getRatingSummary(): tính điểm trung bình và tổng số đánh giá.
 * Excel: sheet "UTC29_getRatingSummary".
 * Tính trên TẤT CẢ đánh giá (kể cả đánh giá bị ẩn), làm tròn 1 chữ số; chưa có đánh giá thì trả 5.0 / 0.
 */
class Utc29GetRatingSummaryTest {

    ReviewRepository reviews; // mock repository đánh giá
    ReviewService service; // service được kiểm thử

    @BeforeEach // trước mỗi case
    void setUp() {
        reviews = mock(ReviewRepository.class); // tạo mock
        service = new ReviewService(reviews, mock(UserRepository.class)); // service dùng mock
    }

    @Test @DisplayName("UTC29 UTCID01 N: 3 đánh giá 5, 5, 1 sao (đánh giá 1 sao bị ẩn) → average = 3.7, total = 3")
    void UTC29_UTCID01_hiddenReviewIsCounted() {
        when(reviews.count()).thenReturn(3L); // 3 đánh giá trong bảng
        when(reviews.averageRatingAll()).thenReturn(11.0 / 3); // (5 + 5 + 1) / 3 = 3.666…

        ReviewService.RatingSummary summary = service.getRatingSummary(); // tính tổng hợp

        assertEquals(3.7, summary.average()); // làm tròn 1 chữ số
        assertEquals(3, summary.total()); // đánh giá bị ẩn vẫn được đếm
        verify(reviews, never()).findByStatusWithUser(any()); // không lọc theo trạng thái
    }

    @Test @DisplayName("UTC29 UTCID02 B: chưa có đánh giá nào → average = 5.0 (mặc định), total = 0")
    void UTC29_UTCID02_noReview() {
        when(reviews.count()).thenReturn(0L); // bảng rỗng
        when(reviews.averageRatingAll()).thenReturn(null); // AVG trả null

        ReviewService.RatingSummary summary = service.getRatingSummary(); // tính tổng hợp

        assertEquals(5.0, summary.average()); // giá trị mặc định
        assertEquals(0, summary.total()); // không có đánh giá
    }
}
