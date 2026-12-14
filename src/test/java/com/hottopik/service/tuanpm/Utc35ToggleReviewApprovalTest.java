package com.hottopik.service.tuanpm; // gói unit test của TuanPM (Report 5: UTC28–UTC35)

import com.hottopik.entity.Review; // entity đánh giá
import com.hottopik.repository.ReviewRepository; // repository đánh giá
import com.hottopik.service.OperationService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.test.util.ReflectionTestUtils; // gán field private

import java.util.Optional; // kết quả có thể rỗng

import static org.junit.jupiter.api.Assertions.*; // các hàm assert
import static org.mockito.ArgumentMatchers.any; // khớp tham số bất kỳ
import static org.mockito.Mockito.*; // mock, when, verify

/**
 * UTC35 – OperationService.toggleReviewApproval(Long reviewId): Operation Manager ẩn / hiện đánh giá của học viên.
 * Excel: sheet "UTC35_toggleReviewApproval".
 * APPROVED (không phân biệt hoa thường) → PENDING (ẩn); PENDING → APPROVED (hiện).
 * reviewId null hoặc không tồn tại → trả false, không lưu.
 */
class Utc35ToggleReviewApprovalTest {

    ReviewRepository reviews; // mock repository đánh giá
    OperationService service; // service được kiểm thử

    @BeforeEach // trước mỗi case
    void setUp() {
        reviews = mock(ReviewRepository.class); // tạo mock
        service = new OperationService(); // service thật
        ReflectionTestUtils.setField(service, "reviewRepository", reviews); // gắn mock vào field @Autowired
    }

    /** Giả lập đánh giá id với trạng thái cho trước đang có trong DB. */
    Review stored(long id, String status) {
        Review r = Review.builder().id(id).rating((short) 4).content("ok").status(status).build(); // đánh giá
        when(reviews.findById(id)).thenReturn(Optional.of(r)); // tìm thấy
        return r; // trả đánh giá
    }

    @Test @DisplayName("UTC35 UTCID01 N: đánh giá 1 APPROVED (đang hiện) → true, chuyển PENDING (ẩn), có lưu")
    void UTC35_UTCID01_hideVisibleReview() {
        Review r = stored(1L, "APPROVED"); // đang hiện

        assertTrue(service.toggleReviewApproval(1L)); // đổi trạng thái

        assertEquals("PENDING", r.getStatus()); // đã ẩn
        verify(reviews).save(r); // có lưu
    }

    @Test @DisplayName("UTC35 UTCID02 N: đánh giá 2 PENDING (đang ẩn) → true, chuyển APPROVED (hiện), có lưu")
    void UTC35_UTCID02_showHiddenReview() {
        Review r = stored(2L, "PENDING"); // đang ẩn

        assertTrue(service.toggleReviewApproval(2L)); // đổi trạng thái

        assertEquals("APPROVED", r.getStatus()); // đã hiện lại
        verify(reviews).save(r); // có lưu
    }

    @Test @DisplayName("UTC35 UTCID03 B: đánh giá 3 \"approved\" (chữ thường) → true, coi là đang hiện nên chuyển PENDING")
    void UTC35_UTCID03_lowercaseApproved() {
        Review r = stored(3L, "approved"); // chữ thường

        assertTrue(service.toggleReviewApproval(3L)); // đổi trạng thái

        assertEquals("PENDING", r.getStatus()); // đã ẩn
        verify(reviews).save(r); // có lưu
    }

    @Test @DisplayName("UTC35 UTCID04 A: đánh giá 99 không tồn tại → false, không lưu")
    void UTC35_UTCID04_reviewNotFound() {
        when(reviews.findById(99L)).thenReturn(Optional.empty()); // không có

        assertFalse(service.toggleReviewApproval(99L)); // trả false

        verify(reviews, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC35 UTCID05 A: reviewId = null → false, không truy vấn DB (không có exception)")
    void UTC35_UTCID05_nullId() {
        assertFalse(service.toggleReviewApproval(null)); // trả false

        verifyNoInteractions(reviews); // kiểm tra null trước khi truy vấn
    }
}
