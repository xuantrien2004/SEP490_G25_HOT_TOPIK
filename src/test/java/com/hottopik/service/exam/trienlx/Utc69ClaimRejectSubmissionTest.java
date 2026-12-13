package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.WritingSubmissionDTO; // bài Viết
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.web.server.ResponseStatusException; // lỗi HTTP 403/404

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC69 – WritingSubmissionService.claimSubmission(String id, UserDTO teacher) và rejectSubmission(String id, UserDTO teacher, String reason).
 * Excel: sheet "UTC69_claimRejectSubmission".
 * Luồng thật: nút "Nhận chấm" / "Từ chối" ở teacher/dashboard.html → MentorController → WritingSubmissionService → bảng writing_submissions
 * (từ chối thì thêm 1 dòng user_notifications cho học viên).
 */
class Utc69ClaimRejectSubmissionTest extends WritingTestSupport { // dùng dữ liệu bài Viết chung

    @Test @DisplayName("UTC69 UTCID01 N: Giáo viên 1 nhận bài đang chờ → true, claimed, gán Giáo viên 1, 'Đang chấm'")
    void UTC69_UTCID01_claimWaiting() {
        WritingSubmissionDTO s = sendQ53(990001L); // bài waiting
        assertTrue(writing.claimSubmission(s.getId(), mentor1)); // nhận
        WritingSubmissionDTO after = reload(s.getId()); // đọc lại
        assertEquals("claimed", after.getStatus()); // đang chấm
        assertEquals(mentor1.getId(), after.getMentorId()); // Giáo viên 1
        assertEquals("Đang chấm", after.getDueDeadline()); // nhãn
    }

    @Test @DisplayName("UTC69 UTCID02 A: Giáo viên 2 nhận bài Giáo viên 1 đã nhận → false, Giáo viên giữ nguyên")
    void UTC69_UTCID02_claimAlreadyClaimed() {
        WritingSubmissionDTO s = claimedQ53(); // Giáo viên 1 đã nhận
        assertFalse(writing.claimSubmission(s.getId(), mentor2)); // Giáo viên 2 nhận
        assertEquals(mentor1.getId(), reload(s.getId()).getMentorId()); // vẫn Giáo viên 1
    }

    @Test @DisplayName("UTC69 UTCID03 N: bài đang khiếu nại, Giáo viên đã chấm (Giáo viên 1) nhận lại → true")
    void UTC69_UTCID03_originalTeacherClaimsAppeal() {
        WritingSubmissionDTO s = gradedQ53(); // Giáo viên 1 chấm 18
        writing.appealSubmission(s.getId(), vip.getId(), "Em nghĩ bài của em đáng điểm cao hơn."); // khiếu nại
        assertTrue(writing.claimSubmission(s.getId(), mentor1)); // Giáo viên 1 nhận lại
    }

    @Test @DisplayName("UTC69 UTCID04 A: bài đang khiếu nại, Giáo viên khác (Giáo viên 2) nhận → false")
    void UTC69_UTCID04_otherTeacherCannotClaimAppeal() {
        WritingSubmissionDTO s = gradedQ53(); // Giáo viên 1 chấm
        writing.appealSubmission(s.getId(), vip.getId(), "Em nghĩ bài của em đáng điểm cao hơn."); // khiếu nại
        assertFalse(writing.claimSubmission(s.getId(), mentor2)); // Giáo viên 2 không được nhận
    }

    @Test @DisplayName("UTC69 UTCID05 A: tài khoản học viên gọi nhận chấm → HTTP 403")
    void UTC69_UTCID05_learnerCannotClaim() {
        WritingSubmissionDTO s = sendQ53(990001L); // bài waiting
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> writing.claimSubmission(s.getId(), vip)); // học viên gọi
        assertEquals(403, e.getStatusCode().value()); // 403
    }

    @Test @DisplayName("UTC69 UTCID06 A: id không phải số ('abc') → HTTP 404")
    void UTC69_UTCID06_badIdIs404() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> writing.claimSubmission("abc", mentor1)); // id sai
        assertEquals(404, e.getStatusCode().value()); // 404
    }

    @Test @DisplayName("UTC69 UTCID07 N: từ chối bài đang chờ với lý do có khoảng trắng → true, submitted, lý do đã trim, bỏ Giáo viên, học viên có 1 thông báo")
    void UTC69_UTCID07_rejectWaiting() {
        WritingSubmissionDTO s = sendQ53(990001L); // bài waiting
        assertTrue(writing.rejectSubmission(s.getId(), mentor1, "  Bài làm lạc đề  ")); // từ chối
        WritingSubmissionDTO after = reload(s.getId()); // đọc lại
        assertEquals("submitted", after.getStatus()); // trả về học viên
        assertEquals("Bài làm lạc đề", after.getRejectReason()); // lý do đã trim
        assertNull(after.getMentorId()); // bỏ Giáo viên
        assertEquals(1, notificationsOf(vip.getId())); // 1 thông báo
    }

    @Test @DisplayName("UTC69 UTCID08 B: từ chối với lý do chỉ có khoảng trắng → dùng lý do mặc định 'Giáo viên từ chối yêu cầu chấm bài.'")
    void UTC69_UTCID08_rejectWithBlankReason() {
        WritingSubmissionDTO s = sendQ53(990001L); // bài waiting
        assertTrue(writing.rejectSubmission(s.getId(), mentor1, "   ")); // lý do trống
        assertEquals("Giáo viên từ chối yêu cầu chấm bài.", reload(s.getId()).getRejectReason()); // lý do mặc định (có dấu như trong code)
    }

    @Test @DisplayName("UTC69 UTCID09 A: từ chối bài đã được nhận (claimed) → false, vẫn claimed")
    void UTC69_UTCID09_cannotRejectClaimed() {
        WritingSubmissionDTO s = claimedQ53(); // bài claimed
        assertFalse(writing.rejectSubmission(s.getId(), mentor1, "Lý do")); // không từ chối được
        assertEquals("claimed", reload(s.getId()).getStatus()); // trạng thái giữ nguyên
    }

    @Test @DisplayName("UTC69 UTCID10 A: tài khoản học viên gọi từ chối → HTTP 403")
    void UTC69_UTCID10_learnerCannotReject() {
        WritingSubmissionDTO s = sendQ53(990001L); // bài waiting
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> writing.rejectSubmission(s.getId(), vip, "x")); // học viên gọi
        assertEquals(403, e.getStatusCode().value()); // 403
    }
}
