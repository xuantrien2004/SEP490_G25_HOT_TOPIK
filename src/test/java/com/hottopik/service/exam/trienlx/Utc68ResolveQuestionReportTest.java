package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.entity.QuestionReport; // entity báo lỗi
import com.hottopik.entity.UserNotification; // thông báo gửi học viên
import com.hottopik.entity.exam.*; // Exam, Question…
import com.hottopik.repository.CoinTransactionRepository; // sổ giao dịch Xu
import com.hottopik.repository.UserNotificationRepository; // repository thông báo
import com.hottopik.service.CoinService; // service Xu
import com.hottopik.service.QuestionReportService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean

import java.util.List; // danh sách

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC68 – QuestionReportService.resolveReport(Long reportId, String resolutionNote, String resolvedBy)
 * và rejectReport(Long reportId, String rejectionReason, String resolvedBy).
 * Excel: sheet "UTC68_resolveQuestionReport".
 * Luồng thật: Content Manager bấm "Đã sửa" / "Từ chối" ở content/reports.html → ContentPortalController → QuestionReportService
 * → question_reports (RESOLVED/REJECTED) + CoinService.earnReportReward() (+5 Xu) + user_notifications.
 */
class Utc68ResolveQuestionReportTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired QuestionReportService reports; // service báo lỗi
    @Autowired CoinService coins; // service Xu
    @Autowired CoinTransactionRepository ledger; // sổ Xu
    @Autowired UserNotificationRepository notifications; // thông báo

    static final long LEARNER = 169001L; // học viên đã báo lỗi
    QuestionReport open; // báo lỗi đang OPEN

    @BeforeEach // trước mỗi case
    void openReport() { // học viên có 1 báo lỗi OPEN trên câu ngân hàng
        user(LEARNER, "STUDENT", false); // học viên 0 Xu
        ExamSource s = activeSource(Track.TOPIK_I); // nguồn
        Question q = question(s, group(s, "I-N1", Skill.LISTENING, 1), "I-N1", Skill.LISTENING, 1, 1, QuestionPurpose.PRACTICE); // câu
        open = reports.createReport(LEARNER, "Học viên", "utc169001@hottopik.test", q.getId(), null, null, null, null, null, "Sai đáp án", "x", "MC"); // báo lỗi
    }

    List<UserNotification> notes() { return notifications.findAll().stream().filter(n -> n.getUserId() == LEARNER).toList(); } // thông báo của học viên

    @Test @DisplayName("UTC68 UTCID01 N: xử lý xong với ghi chú có khoảng trắng → RESOLVED, ghi chú trim, có thời điểm và ảnh chụp sau sửa, +5 Xu, thông báo REPORT_RESOLVED")
    void UTC68_UTCID01_resolve() {
        assertTrue(reports.resolveReport(open.getId(), " Đã sửa đáp án ", "CM")); // xử lý
        QuestionReport r = reports.getReportById(open.getId()).orElseThrow(); // đọc lại
        assertEquals("RESOLVED", r.getStatus()); // đã xử lý
        assertEquals("Đã sửa đáp án", r.getResolutionNote()); // ghi chú đã trim
        assertNotNull(r.getResolvedAt()); // thời điểm xử lý
        assertNotNull(r.getResolvedQuestionJson()); // ảnh chụp câu sau sửa
        assertEquals(5, coins.getBalance(LEARNER)); // +5 Xu
        assertTrue(ledger.existsByUserIdAndReferenceKey(LEARNER, "REPORT_RESOLVED:" + open.getId())); // sổ Xu
        assertEquals("REPORT_RESOLVED", notes().get(0).getType()); // loại thông báo
        assertEquals("/bao-loi/" + open.getId(), notes().get(0).getLink()); // link xem báo lỗi
    }

    @Test @DisplayName("UTC68 UTCID02 B: ghi chú trống, resolvedBy null → ghi chú mặc định, người xử lý 'Content Manager'")
    void UTC68_UTCID02_resolveDefaults() {
        reports.resolveReport(open.getId(), "  ", null); // xử lý
        QuestionReport r = reports.getReportById(open.getId()).orElseThrow(); // đọc lại
        assertEquals("Đã kiểm tra và chỉnh sửa nội dung câu hỏi chính xác theo chuẩn NIIED.", r.getResolutionNote()); // mặc định
        assertEquals("Content Manager", r.getResolvedBy()); // mặc định
    }

    @Test @DisplayName("UTC68 UTCID03 A: xử lý lần 2 báo lỗi đã RESOLVED → false, vẫn 5 Xu, 1 thông báo")
    void UTC68_UTCID03_resolveTwice() {
        reports.resolveReport(open.getId(), "ok", "CM"); // lần 1
        assertFalse(reports.resolveReport(open.getId(), "ok", "CM")); // lần 2
        assertEquals(5, coins.getBalance(LEARNER)); // không cộng thêm
        assertEquals(1, notes().size()); // 1 thông báo
    }

    @Test @DisplayName("UTC68 UTCID04 A: xử lý reportId 987654321 không tồn tại → false")
    void UTC68_UTCID04_resolveUnknown() {
        assertFalse(reports.resolveReport(987654321L, "ok", "CM")); // không có
    }

    @Test @DisplayName("UTC68 UTCID05 N: từ chối với lý do có khoảng trắng → REJECTED, lý do trim, 0 Xu, thông báo REPORT_REJECTED")
    void UTC68_UTCID05_reject() {
        assertTrue(reports.rejectReport(open.getId(), "  Đáp án đã đúng  ", "CM")); // từ chối
        QuestionReport r = reports.getReportById(open.getId()).orElseThrow(); // đọc lại
        assertEquals("REJECTED", r.getStatus()); // bị từ chối
        assertEquals("Đáp án đã đúng", r.getRejectionReason()); // lý do trim
        assertEquals(0, coins.getBalance(LEARNER)); // không thưởng
        assertEquals("REPORT_REJECTED", notes().get(0).getType()); // loại thông báo
    }

    @Test @DisplayName("UTC68 UTCID06 B: từ chối với lý do rỗng → lý do mặc định")
    void UTC68_UTCID06_rejectDefaultReason() {
        reports.rejectReport(open.getId(), "", "CM"); // từ chối
        assertEquals("Đã kiểm tra lại câu hỏi, nội dung và đáp án hoàn toàn chính xác.", reports.getReportById(open.getId()).orElseThrow().getRejectionReason()); // mặc định
    }

    @Test @DisplayName("UTC68 UTCID07 A: từ chối báo lỗi đã RESOLVED → false, vẫn RESOLVED")
    void UTC68_UTCID07_rejectResolved() {
        reports.resolveReport(open.getId(), "ok", "CM"); // đã xử lý
        assertFalse(reports.rejectReport(open.getId(), "x", "CM")); // không từ chối được
        assertEquals("RESOLVED", reports.getReportById(open.getId()).orElseThrow().getStatus()); // giữ RESOLVED
    }

    @Test @DisplayName("UTC68 UTCID08 A: xử lý báo lỗi đã REJECTED → false, 0 Xu")
    void UTC68_UTCID08_resolveRejected() {
        reports.rejectReport(open.getId(), "x", "CM"); // đã từ chối
        assertFalse(reports.resolveReport(open.getId(), "ok", "CM")); // không xử lý được
        assertEquals(0, coins.getBalance(LEARNER)); // không thưởng
    }

    @Test @DisplayName("UTC68 UTCID09 A: từ chối reportId 987654321 không tồn tại → false")
    void UTC68_UTCID09_rejectUnknown() {
        assertFalse(reports.rejectReport(987654321L, "x", "CM")); // không có
    }

    @Test @DisplayName("UTC68 UTCID10 N: xử lý xong → số báo lỗi OPEN giảm 1")
    void UTC68_UTCID10_pendingCountDecreases() {
        long before = reports.getPendingCount(); // số OPEN trước
        reports.resolveReport(open.getId(), "ok", "CM"); // xử lý
        assertEquals(before - 1, reports.getPendingCount()); // giảm 1
    }
}
