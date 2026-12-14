package com.hottopik.service.tuanpm; // gói unit test của TuanPM (Report 5: UTC28–UTC35)

import com.hottopik.dto.ReviewDTO; // dữ liệu form đánh giá
import com.hottopik.entity.Review; // entity đánh giá
import com.hottopik.entity.User; // entity người dùng
import com.hottopik.repository.ReviewRepository; // repository đánh giá
import com.hottopik.repository.UserRepository; // repository người dùng
import com.hottopik.service.ReviewService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test

import java.util.Optional; // kết quả có thể rỗng

import static org.junit.jupiter.api.Assertions.*; // các hàm assert
import static org.mockito.ArgumentMatchers.any; // khớp tham số bất kỳ
import static org.mockito.Mockito.*; // mock, when, verify

/**
 * UTC28 – ReviewService.saveReview(Long userId, ReviewDTO dto): gửi hoặc cập nhật đánh giá website.
 * Excel: sheet "UTC28_saveReview".
 * Mỗi user chỉ có 1 đánh giá: lần đầu tạo mới (APPROVED), các lần sau cập nhật chính đánh giá đó.
 */
class Utc28SaveReviewTest {

    static final long USER = 7L; // user 7 trong Excel

    ReviewRepository reviews; // mock repository đánh giá
    UserRepository users; // mock repository người dùng
    ReviewService service; // service được kiểm thử

    @BeforeEach // trước mỗi case
    void setUp() {
        reviews = mock(ReviewRepository.class); // tạo mock
        users = mock(UserRepository.class); // tạo mock
        service = new ReviewService(reviews, users); // service dùng 2 mock
        when(reviews.save(any(Review.class))).thenAnswer(inv -> inv.getArgument(0)); // save trả lại chính entity
    }

    /** Dựng form đánh giá với số sao và nội dung cho trước. */
    static ReviewDTO dto(int rating, String comment) {
        ReviewDTO d = new ReviewDTO(); // form mới
        d.setRating(rating); // số sao
        d.setComment(comment); // nội dung
        return d; // trả form
    }

    @Test @DisplayName("UTC28 UTCID01 N: user 7 chưa có đánh giá, 4 sao \" Rất hữu ích \" → created = true, APPROVED, nội dung đã trim")
    void UTC28_UTCID01_createFirstReview() {
        when(reviews.findFirstByUser_IdOrderByCreatedAtDescIdDesc(USER)).thenReturn(Optional.empty()); // chưa có đánh giá
        when(users.findById(USER)).thenReturn(Optional.of(new User())); // user tồn tại

        ReviewService.SaveResult result = service.saveReview(USER, dto(4, "  Rất hữu ích  ")); // gửi đánh giá

        assertTrue(result.created()); // tạo mới
        assertEquals((short) 4, result.review().getRating()); // 4 sao
        assertEquals("Rất hữu ích", result.review().getContent()); // đã bỏ khoảng trắng
        assertEquals("APPROVED", result.review().getStatus()); // hiển thị ngay
    }

    @Test @DisplayName("UTC28 UTCID02 N: user 7 đã có đánh giá id 3 (APPROVED), 5 sao \"mới\" → created = false, cập nhật đánh giá cũ")
    void UTC28_UTCID02_updateExistingReview() {
        Review existing = Review.builder().id(3L).rating((short) 2).content("cũ").status("APPROVED").build(); // đánh giá id 3
        when(reviews.findFirstByUser_IdOrderByCreatedAtDescIdDesc(USER)).thenReturn(Optional.of(existing)); // đã có

        ReviewService.SaveResult result = service.saveReview(USER, dto(5, "mới")); // gửi lần 2

        assertFalse(result.created()); // không tạo mới
        assertSame(existing, result.review()); // vẫn là đánh giá id 3
        assertEquals((short) 5, existing.getRating()); // số sao mới
        assertEquals("mới", existing.getContent()); // nội dung mới
        verify(reviews, times(1)).save(existing); // chỉ lưu 1 lần, không thêm dòng mới
        verifyNoInteractions(users); // không cần đọc user
    }

    @Test @DisplayName("UTC28 UTCID03 N: đánh giá đang bị Operation Manager ẩn (PENDING), sửa thành 5 sao \"đã sửa\" → vẫn PENDING")
    void UTC28_UTCID03_editHiddenReviewStaysHidden() {
        Review hidden = Review.builder().id(3L).rating((short) 1).content("spam").status("PENDING").build(); // đánh giá bị ẩn
        when(reviews.findFirstByUser_IdOrderByCreatedAtDescIdDesc(USER)).thenReturn(Optional.of(hidden)); // đã có

        ReviewService.SaveResult result = service.saveReview(USER, dto(5, "đã sửa")); // sửa đánh giá

        assertFalse(result.created()); // cập nhật, không tạo mới
        assertEquals("đã sửa", hidden.getContent()); // nội dung đã đổi
        assertEquals("PENDING", hidden.getStatus()); // vẫn bị ẩn
    }

    @Test @DisplayName("UTC28 UTCID04 B: rating = 0 (dưới mức tối thiểu) → \"Số sao phải từ 1 đến 5.\"")
    void UTC28_UTCID04_ratingBelowMin() {
        var ex = assertThrows(IllegalArgumentException.class, () -> service.saveReview(USER, dto(0, "ok"))); // 0 sao
        assertEquals("Số sao phải từ 1 đến 5.", ex.getMessage()); // đúng thông báo
        verify(reviews, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC28 UTCID05 B: rating = 6 (vượt mức tối đa) → \"Số sao phải từ 1 đến 5.\"")
    void UTC28_UTCID05_ratingAboveMax() {
        var ex = assertThrows(IllegalArgumentException.class, () -> service.saveReview(USER, dto(6, "ok"))); // 6 sao
        assertEquals("Số sao phải từ 1 đến 5.", ex.getMessage()); // đúng thông báo
        verify(reviews, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC28 UTCID06 A: nội dung trống \" \" → \"Cậu vui lòng nhập nội dung góp ý nhé!\"")
    void UTC28_UTCID06_blankComment() {
        var ex = assertThrows(IllegalArgumentException.class, () -> service.saveReview(USER, dto(5, " "))); // nội dung trống
        assertEquals("Cậu vui lòng nhập nội dung góp ý nhé!", ex.getMessage()); // đúng thông báo
        verify(reviews, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC28 UTCID07 B: nội dung 1001 ký tự → \"Nội dung đánh giá tối đa 1000 ký tự.\"")
    void UTC28_UTCID07_commentTooLong() {
        var ex = assertThrows(IllegalArgumentException.class, () -> service.saveReview(USER, dto(5, "a".repeat(1001)))); // 1001 ký tự
        assertEquals("Nội dung đánh giá tối đa 1000 ký tự.", ex.getMessage()); // đúng thông báo
        verify(reviews, never()).save(any()); // không lưu
    }
}
