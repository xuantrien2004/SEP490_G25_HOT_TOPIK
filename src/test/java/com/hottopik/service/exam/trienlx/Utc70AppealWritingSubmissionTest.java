package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.WritingSubmissionDTO; // bài Viết
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.web.server.ResponseStatusException; // lỗi HTTP 404

import java.util.Map; // map

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC70 – WritingSubmissionService.appealSubmission(String id, Long learnerId, String reason)
 * (và bước Giáo viên xử lý khiếu nại qua gradeSubmission(..., decision, message)).
 * Excel: sheet "UTC70_appealWritingSubmission".
 * Luồng thật: nút "Khiếu nại" ở writing/feedback.html → WritingController → WritingSubmissionService.appealSubmission() → bảng writing_submissions (status "appeal").
 */
class Utc70AppealWritingSubmissionTest extends WritingTestSupport { // dùng dữ liệu bài Viết chung

    static final String REASON = "Em nghĩ bài của em đáng điểm cao hơn."; // lý do hợp lệ (≥ 10 ký tự)

    @Test @DisplayName("UTC70 UTCID01 N: khiếu nại bài đã chấm 18 → true, appeal, appealUsed, originalScore 18, lý do đã trim")
    void UTC70_UTCID01_appealGraded() {
        WritingSubmissionDTO s = gradedQ53(); // bài 18 điểm
        assertTrue(writing.appealSubmission(s.getId(), vip.getId(), "  " + REASON + "  ")); // khiếu nại
        WritingSubmissionDTO after = reload(s.getId()); // đọc lại
        assertEquals("appeal", after.getStatus()); // đang khiếu nại
        assertTrue(after.isAppealUsed()); // đã dùng quyền khiếu nại
        assertEquals(18, after.getOriginalScore()); // lưu điểm gốc
        assertEquals(REASON, after.getAppealReason()); // lý do đã trim
    }

    @Test @DisplayName("UTC70 UTCID02 B: lý do 9 ký tự → IllegalArgumentException")
    void UTC70_UTCID02_reasonTooShort() {
        WritingSubmissionDTO s = gradedQ53(); // bài đã chấm
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.appealSubmission(s.getId(), vip.getId(), "123456789")); // 9 ký tự
        assertEquals("Lý do cần từ 10 đến 2000 ký tự.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC70 UTCID03 B: lý do đúng 10 ký tự → true")
    void UTC70_UTCID03_reasonExactlyTen() {
        WritingSubmissionDTO s = gradedQ53(); // bài đã chấm
        assertTrue(writing.appealSubmission(s.getId(), vip.getId(), "1234567890")); // 10 ký tự
    }

    @Test @DisplayName("UTC70 UTCID04 B: lý do 2001 ký tự → IllegalArgumentException")
    void UTC70_UTCID04_reasonTooLong() {
        WritingSubmissionDTO s = gradedQ53(); // bài đã chấm
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.appealSubmission(s.getId(), vip.getId(), "a".repeat(2001))); // 2001 ký tự
        assertEquals("Lý do cần từ 10 đến 2000 ký tự.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC70 UTCID05 A: bài còn waiting (chưa chấm) → false")
    void UTC70_UTCID05_notGradedYet() {
        WritingSubmissionDTO s = sendQ53(990001L); // chưa chấm
        assertFalse(writing.appealSubmission(s.getId(), vip.getId(), REASON)); // không khiếu nại được
    }

    @Test @DisplayName("UTC70 UTCID06 A: khiếu nại đã được xử lý (sửa thành 22) → không khiếu nại lần 2")
    void UTC70_UTCID06_onlyOneAppeal() {
        WritingSubmissionDTO s = gradedQ53(); // bài 18 điểm
        writing.appealSubmission(s.getId(), vip.getId(), REASON); // khiếu nại lần 1
        writing.gradeSubmission(s.getId(), mentor1, Map.of(), 22, "Đã chấm lại", null, "revise", "Đã cộng thêm điểm."); // Giáo viên sửa thành 22
        assertFalse(writing.appealSubmission(s.getId(), vip.getId(), REASON)); // lần 2 bị từ chối
    }

    @Test @DisplayName("UTC70 UTCID07 A: học viên khác khiếu nại bài không phải của mình → HTTP 404")
    void UTC70_UTCID07_otherLearnerGets404() {
        WritingSubmissionDTO s = gradedQ53(); // bài của học viên VIP
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> writing.appealSubmission(s.getId(), free.getId(), REASON)); // học viên khác
        assertEquals(404, e.getStatusCode().value()); // 404
    }

    @Test @DisplayName("UTC70 UTCID08 N: sau khiếu nại, Giáo viên chọn 'revise' với tổng 24 → 24, originalScore 18, khiếu nại đã xử lý")
    void UTC70_UTCID08_teacherRevises() {
        WritingSubmissionDTO s = gradedQ53(); // bài 18 điểm
        writing.appealSubmission(s.getId(), vip.getId(), REASON); // khiếu nại
        assertTrue(writing.gradeSubmission(s.getId(), mentor1, Map.of(), 24, "Đã chấm lại", null, "revise", "Đã cộng thêm điểm.")); // sửa điểm
        WritingSubmissionDTO after = reload(s.getId()); // đọc lại
        assertEquals(24, after.getTotalScore()); // điểm mới
        assertEquals(18, after.getOriginalScore()); // điểm gốc
        assertEquals("revise", after.getAppealDecision()); // quyết định
        assertTrue(after.isAppealResolved()); // đã xử lý
    }

    @Test @DisplayName("UTC70 UTCID09 A: Giáo viên chọn 'uphold' nhưng lời giải thích trống → IllegalArgumentException")
    void UTC70_UTCID09_upholdNeedsMessage() {
        WritingSubmissionDTO s = gradedQ53(); // bài 18 điểm
        writing.appealSubmission(s.getId(), vip.getId(), REASON); // khiếu nại
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.gradeSubmission(s.getId(), mentor1, Map.of(), null, null, null, "uphold", " ")); // giải thích trống
        assertEquals("Vui lòng giải thích lý do giữ nguyên kết quả.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC70 UTCID10 A: Giáo viên chấm bài đang khiếu nại mà không chọn quyết định → IllegalArgumentException")
    void UTC70_UTCID10_decisionRequired() {
        WritingSubmissionDTO s = gradedQ53(); // bài 18 điểm
        writing.appealSubmission(s.getId(), vip.getId(), REASON); // khiếu nại
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.gradeSubmission(s.getId(), mentor1, Map.of(), 20, "Nhận xét", null, null, null)); // không có decision
        assertEquals("Chọn sửa kết quả hoặc giữ nguyên kết quả khiếu nại.", e.getMessage()); // thông báo
    }
}
