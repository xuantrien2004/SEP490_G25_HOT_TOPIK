package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.UserDTO; // DTO người dùng
import com.hottopik.dto.WritingSubmissionDTO; // bài Viết
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.web.server.ResponseStatusException; // lỗi HTTP 403

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC09 – WritingSubmissionService.submitExam(UserDTO user, Long promptId, String answer, Long attemptId, String title).
 * Excel: sheet "UTC09_submitWritingToTeacher".
 * Luồng thật: nộp đề thi có phần Viết → LearnerExamService.submitWritingOnFinish() → WritingSubmissionService.submitExamToTeacherOrAi()
 * → submitExam() → bảng writing_submissions (status "waiting") → Giáo viên thấy ở teacher/dashboard.html.
 */
class Utc09SubmitWritingToTeacherTest extends WritingTestSupport { // dùng dữ liệu bài Viết chung

    @Test @DisplayName("UTC09 UTCID01 N: VIP gửi câu 53 → waiting, 'Đang chờ Giáo viên nhận chấm', nguồn 'Đề thi', tiêu đề, tối đa 30")
    void UTC09_UTCID01_vipSendsQ53() {
        WritingSubmissionDTO s = sendQ53(990001L); // gọi hàm
        assertEquals("waiting", s.getStatus()); // chờ Giáo viên
        assertEquals("Đang chờ Giáo viên nhận chấm", s.getDueDeadline()); // nhãn
        assertEquals("Đề thi", s.getSource()); // nguồn
        assertEquals("Đề UTC · Viết câu 53", s.getTitle()); // tiêu đề
        assertEquals(30, s.getMaxScore()); // tối đa 30
    }

    @Test @DisplayName("UTC09 UTCID02 A: học viên miễn phí → HTTP 403 'Gửi Giáo viên chấm là quyền lợi VIP.'")
    void UTC09_UTCID02_freeLearnerForbidden() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> writing.submitExam(free, p53.getId(), ESSAY, 990001L, "Đề UTC")); // gọi hàm
        assertEquals(403, e.getStatusCode().value()); // 403
        assertEquals("Gửi Giáo viên chấm là quyền lợi VIP.", e.getReason()); // lý do
    }

    @Test @DisplayName("UTC09 UTCID03 B: câu 51 chỉ có '㉠ ㉡' → không gửi được (chưa có nội dung)")
    void UTC09_UTCID03_emptyQ51() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.submitExam(vip, p51.getId(), "㉠ ㉡", 990001L, "Đề UTC")); // gọi hàm
        assertEquals("Câu này chưa có nội dung nên không thể gửi Giáo viên chấm.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC09 UTCID04 A: câu 53 đã gửi ở lượt thi khác → 'Câu này đã được gửi Giáo viên chấm.'")
    void UTC09_UTCID04_alreadySentInAnotherAttempt() {
        sendQ53(990001L); // gửi ở lượt 990001
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> sendQ53(990002L)); // gửi lại ở lượt 990002
        assertEquals("Câu này đã được gửi Giáo viên chấm.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC09 UTCID05 A: câu 53 đã được Giáo viên chấm → không gửi lại được")
    void UTC09_UTCID05_alreadyGraded() {
        gradedQ53(); // câu 53 đã chấm
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> sendQ53(990002L)); // lượt mới
        assertEquals("Câu này đã được Giáo viên chấm, không thể gửi lại.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC09 UTCID06 A: câu 53 của lượt này bị Giáo viên từ chối → phải làm lại đề mới gửi lại được")
    void UTC09_UTCID06_rejectedInThisAttempt() {
        WritingSubmissionDTO s = sendQ53(990001L); // gửi
        writing.rejectSubmission(s.getId(), mentor1, "Lạc đề"); // Giáo viên từ chối
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> sendQ53(990001L)); // gửi lại cùng lượt
        assertEquals("Giáo viên đã từ chối chấm câu này. Hãy làm lại đề để gửi lại Giáo viên chấm.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC09 UTCID07 N: câu 53 của lượt này đã được AI chấm (submitted) → gửi GV dùng lại đúng bài đó, chuyển waiting")
    void UTC09_UTCID07_aiGradedIsForwarded() {
        WritingSubmissionDTO ai = writing.submitExamWithAi(vip, p53.getId(), ESSAY, 990001L, "Đề UTC"); // AI chấm trước
        WritingSubmissionDTO s = sendQ53(990001L); // gửi Giáo viên
        assertEquals(ai.getId(), s.getId()); // cùng bài
        assertEquals("waiting", s.getStatus()); // chuyển sang chờ Giáo viên
    }

    @Test @DisplayName("UTC09 UTCID08 B: tuần này đã gửi câu 53 và 54 (hết 2 lượt) → báo hết hạn mức")
    void UTC09_UTCID08_weeklyQuotaUsedUp() {
        sendQ53(990001L); // lượt 1
        writing.submitExam(vip, p54.getId(), ESSAY, 990001L, "Đề UTC"); // lượt 2
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.submitExam(vip, p52.getId(), "㉠ 증가한다 ㉡ 감소한다", 990001L, "Đề UTC")); // lượt 3
        assertEquals("Bạn đã sử dụng hết hạn mức 2 bài gửi Giáo viên tuần này (hoặc dùng Xu để đổi thêm lượt).", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC09 UTCID09 A: promptId không tồn tại → 'Đề viết không còn khả dụng.'")
    void UTC09_UTCID09_unknownPrompt() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.submitExam(vip, 987654321L, ESSAY, 990001L, "Đề UTC")); // gọi hàm
        assertEquals("Đề viết không còn khả dụng.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC09 UTCID10 A: id của học viên VIP nhưng email khác (phiên không khớp tài khoản) → từ chối")
    void UTC09_UTCID10_sessionDoesNotMatchAccount() {
        UserDTO fake = new UserDTO(); // phiên giả mạo
        fake.setId(vip.getId()); // cùng id
        fake.setEmail("khac@hottopik.test"); // email khác với DB
        fake.setRole("STUDENT"); // học viên
        fake.setVip(true); // VIP
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.submitExam(fake, p53.getId(), ESSAY, 990001L, "Đề UTC")); // gọi hàm
        assertTrue(e.getMessage().startsWith("Phiên đăng nhập không khớp tài khoản đã lưu trong hệ thống.")); // thông báo
    }
}
