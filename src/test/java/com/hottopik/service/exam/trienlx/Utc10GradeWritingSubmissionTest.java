package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.WritingSubmissionDTO; // bài Viết
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.web.server.ResponseStatusException; // lỗi HTTP 403

import java.util.Map; // map điểm tiêu chí

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC10 – WritingSubmissionService.gradeSubmission(String id, UserDTO teacher, Map criteria, Integer total, String feedback, String model, String decision, String message).
 * Excel: sheet "UTC10_gradeWritingSubmission".
 * Luồng thật: Giáo viên bấm "Hoàn tất chấm" ở writing/grading.html → MentorController → WritingSubmissionService.gradeSubmission()
 * → bảng writing_submissions (status "graded") + user_notifications (thông báo cho học viên).
 */
class Utc10GradeWritingSubmissionTest extends WritingTestSupport { // dùng dữ liệu bài Viết chung

    static final Map<String, Integer> NONE = Map.of(); // không có điểm tiêu chí (câu 53/54 chấm tổng)

    /** Câu 51 của học viên VIP đã được Giáo viên 1 nhận chấm. */
    WritingSubmissionDTO claimedQ51() {
        WritingSubmissionDTO s = writing.submitExam(vip, p51.getId(), "㉠ 모집합니다 ㉡ 연락해 주십시오", 990001L, "Đề UTC"); // gửi câu 51
        writing.claimSubmission(s.getId(), mentor1); // Giáo viên 1 nhận
        return s; // trả bài
    }

    @Test @DisplayName("UTC10 UTCID01 N: chấm câu 53 = 25, nhận xét có khoảng trắng → graded, 25, nhận xét đã trim, 'Đã chấm', học viên có 1 thông báo")
    void UTC10_UTCID01_gradeQ53() {
        WritingSubmissionDTO s = claimedQ53(); // bài đã nhận
        assertTrue(writing.gradeSubmission(s.getId(), mentor1, NONE, 25, " Bài viết tốt ", null, null, null)); // chấm
        WritingSubmissionDTO after = reload(s.getId()); // đọc lại
        assertEquals("graded", after.getStatus()); // đã chấm
        assertEquals(25, after.getTotalScore()); // điểm
        assertEquals("Bài viết tốt", after.getOverallFeedback()); // nhận xét đã trim
        assertEquals("Đã chấm", after.getDueDeadline()); // nhãn
        assertEquals(1, notificationsOf(vip.getId())); // 1 thông báo cho học viên
    }

    @Test @DisplayName("UTC10 UTCID02 N: câu 51 chấm từng chỗ trống ㉠ = 5, ㉡ = 3 → tổng 8")
    void UTC10_UTCID02_gradeQ51ByBlanks() {
        WritingSubmissionDTO s = claimedQ51(); // bài câu 51
        assertTrue(writing.gradeSubmission(s.getId(), mentor1, Map.of("Chỗ trống ㉠", 5, "Chỗ trống ㉡", 3), null, "Ổn", null, null, null)); // chấm
        assertEquals(8, reload(s.getId()).getTotalScore()); // 5 + 3
    }

    @Test @DisplayName("UTC10 UTCID03 B: điểm 31 > 30 → IllegalArgumentException")
    void UTC10_UTCID03_scoreAboveMax() {
        WritingSubmissionDTO s = claimedQ53(); // bài đã nhận
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.gradeSubmission(s.getId(), mentor1, NONE, 31, "Nhận xét", null, null, null)); // gọi hàm
        assertEquals("Điểm phải từ 0 đến 30.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC10 UTCID04 B: điểm đúng bằng tối đa 30 → chấm thành công")
    void UTC10_UTCID04_scoreEqualsMax() {
        WritingSubmissionDTO s = claimedQ53(); // bài đã nhận
        assertTrue(writing.gradeSubmission(s.getId(), mentor1, NONE, 30, "Xuất sắc", null, null, null)); // chấm 30
        assertEquals(30, reload(s.getId()).getTotalScore()); // lưu 30
    }

    @Test @DisplayName("UTC10 UTCID05 B: câu 51 chỗ trống ㉠ = 6 > 5 → IllegalArgumentException")
    void UTC10_UTCID05_blankScoreAboveMax() {
        WritingSubmissionDTO s = claimedQ51(); // bài câu 51
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.gradeSubmission(s.getId(), mentor1, Map.of("Chỗ trống ㉠", 6, "Chỗ trống ㉡", 3), null, "Ổn", null, null, null)); // gọi hàm
        assertEquals("Điểm mỗi chỗ trống phải từ 0 đến 5", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC10 UTCID06 A: nhận xét chỉ có khoảng trắng → IllegalArgumentException")
    void UTC10_UTCID06_blankFeedback() {
        WritingSubmissionDTO s = claimedQ53(); // bài đã nhận
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.gradeSubmission(s.getId(), mentor1, NONE, 20, "  ", null, null, null)); // gọi hàm
        assertEquals("Nhận xét bắt buộc, tối đa 6000 ký tự.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC10 UTCID07 A: bài còn waiting (chưa ai nhận) → false, vẫn waiting")
    void UTC10_UTCID07_notClaimedYet() {
        WritingSubmissionDTO s = sendQ53(990001L); // chỉ mới gửi
        assertFalse(writing.gradeSubmission(s.getId(), mentor1, NONE, 20, "Nhận xét", null, null, null)); // không chấm được
        assertEquals("waiting", reload(s.getId()).getStatus()); // trạng thái giữ nguyên
    }

    @Test @DisplayName("UTC10 UTCID08 A: Giáo viên 2 chấm bài Giáo viên 1 đã nhận → false")
    void UTC10_UTCID08_otherTeacherCannotGrade() {
        WritingSubmissionDTO s = claimedQ53(); // Giáo viên 1 đã nhận
        assertFalse(writing.gradeSubmission(s.getId(), mentor2, NONE, 20, "Nhận xét", null, null, null)); // Giáo viên 2 chấm
    }

    @Test @DisplayName("UTC10 UTCID09 A: tài khoản học viên (STUDENT) gọi chấm → HTTP 403")
    void UTC10_UTCID09_learnerForbidden() {
        WritingSubmissionDTO s = claimedQ53(); // bài đã nhận
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> writing.gradeSubmission(s.getId(), vip, NONE, 20, "Nhận xét", null, null, null)); // học viên gọi
        assertEquals(403, e.getStatusCode().value()); // 403
    }

    @Test @DisplayName("UTC10 UTCID10 N: bài 18 điểm bị khiếu nại, Giáo viên chọn 'uphold' kèm giải thích → graded, giữ 18, khiếu nại đã xử lý")
    void UTC10_UTCID10_upholdAppeal() {
        WritingSubmissionDTO s = gradedQ53(); // đã chấm 18
        writing.appealSubmission(s.getId(), vip.getId(), "Em nghĩ bài của em đáng điểm cao hơn."); // học viên khiếu nại
        assertTrue(writing.gradeSubmission(s.getId(), mentor1, NONE, null, null, null, "uphold", "Điểm đã phản ánh đúng bài làm.")); // giữ nguyên
        WritingSubmissionDTO after = reload(s.getId()); // đọc lại
        assertEquals("graded", after.getStatus()); // đã chấm
        assertEquals(18, after.getTotalScore()); // giữ 18
        assertTrue(after.isAppealResolved()); // khiếu nại đã xử lý
        assertEquals("uphold", after.getAppealDecision()); // quyết định
    }
}
