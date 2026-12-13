package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.entity.exam.*; // Exam, ExamAttempt, Skill, Track…
import com.hottopik.repository.exam.ExamAttemptRepository; // repository lượt thi (đọc lại sau khi lưu)
import com.hottopik.service.exam.ExamDomainException; // lỗi nghiệp vụ
import com.hottopik.service.exam.LearnerExamService; // service được kiểm thử
import com.hottopik.service.exam.LearnerExamService.SaveResult; // kết quả trả về JSON cho trình duyệt
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean
import org.springframework.web.server.ResponseStatusException; // lỗi HTTP 404

import java.util.Map; // map

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC05 – LearnerExamService.save(Long userId, Long attemptId, Map submitted, boolean pause, boolean submit).
 * Excel: sheet "UTC05_pauseAndSwitchSkill".
 * Luồng thật: JS ở exam/play.html (tự lưu, Lưu và thoát, Nộp phần thi) → fetch POST /exam/attempt/{id}/save
 * → LearnerExamController.save() → LearnerExamService.save() → bảng exam_attempts → trả SaveResult (JSON).
 */
class Utc05PauseAndSwitchSkillTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired LearnerExamService service; // service thi thử
    @Autowired ExamAttemptRepository attempts; // đọc lại lượt thi

    static final long OWNER = 95001L; // học viên VIP sở hữu lượt
    Exam mini; // đề Mini Đọc TOPIK I (60 phút = 3600 s)
    ExamAttempt open; // lượt đang làm
    String q1; // key câu 1 trên form ("q" + ExamItem.id)

    @BeforeEach // trước mỗi case
    void openAttempt() { // mở lượt Mini Đọc
        hideExistingSources(); // ẩn dữ liệu khởi tạo
        user(OWNER, "STUDENT", true); // học viên VIP
        mini = exam(Track.TOPIK_I, ExamKind.READING, 0, 2, 0, 60, 0); // đề Mini Đọc
        open = service.start(OWNER, mini.getId(), false, true); // lượt đang làm
        q1 = "q" + mini.getItems().get(0).getId(); // key câu 1
    }

    @Test @DisplayName("UTC05 UTCID01 N: tự lưu {q1: 2} → chưa hoàn tất, answersJson = {\"q1\":\"2\"}")
    void UTC05_UTCID01_autosaveAnswer() {
        SaveResult r = service.save(OWNER, open.getId(), Map.of(q1, "2"), false, false); // autosave
        assertFalse(r.completed()); // chưa nộp
        assertEquals("{\"" + q1 + "\":\"2\"}", attempts.findById(open.getId()).orElseThrow().getAnswersJson()); // đáp án đã ghi
    }

    @Test @DisplayName("UTC05 UTCID02 A: câu 1 đã lưu \"3\", gửi lựa chọn sai \"9\" → bị xoá, answersJson = {}")
    void UTC05_UTCID02_invalidChoiceRemovesAnswer() {
        service.save(OWNER, open.getId(), Map.of(q1, "3"), false, false); // lưu trước "3"
        service.save(OWNER, open.getId(), Map.of(q1, "9"), false, false); // gửi "9"
        assertEquals("{}", attempts.findById(open.getId()).orElseThrow().getAnswersJson()); // lựa chọn bị xoá
    }

    @Test @DisplayName("UTC05 UTCID03 B: Lưu và thoát khi chưa làm gì → noProgress, backUrl về thư viện, xoá lượt")
    void UTC05_UTCID03_pauseWithoutProgressDeletes() {
        SaveResult r = service.save(OWNER, open.getId(), Map.of(), true, false); // pause, không đáp án
        assertTrue(r.noProgress()); // báo lượt rỗng
        assertEquals("/exam?track=I&kind=reading", r.backUrl()); // quay về thư viện đúng loại đề
        assertTrue(attempts.findById(open.getId()).isEmpty()); // lượt đã bị xoá
    }

    @Test @DisplayName("UTC05 UTCID04 N: Lưu và thoát khi có đánh dấu cờ → giữ lượt, tạm dừng đồng hồ (lastActiveAt = null)")
    void UTC05_UTCID04_pauseWithFlagKeepsAttempt() {
        SaveResult r = service.save(OWNER, open.getId(), Map.of("flag_1", "1"), true, false); // pause có cờ
        assertFalse(r.noProgress()); // không phải lượt rỗng
        ExamAttempt a = attempts.findById(open.getId()).orElseThrow(); // đọc lại lượt
        assertNull(a.getLastActiveAt()); // đồng hồ dừng
    }

    @Test @DisplayName("UTC05 UTCID05 N: trình duyệt gửi remainingSeconds = 100 → đồng hồ = 100")
    void UTC05_UTCID05_clientRemainingSecondsAccepted() {
        assertEquals(100, service.save(OWNER, open.getId(), Map.of("remainingSeconds", "100"), false, false).remainingSeconds()); // nhận 100 giây
    }

    @Test @DisplayName("UTC05 UTCID06 A: remainingSeconds = 99999 → không được tăng (tối đa 3600)")
    void UTC05_UTCID06_clientCannotIncreaseTime() {
        assertTrue(service.save(OWNER, open.getId(), Map.of("remainingSeconds", "99999"), false, false).remainingSeconds() <= 3600); // không vượt giờ server
    }

    @Test @DisplayName("UTC05 UTCID07 B: đề Viết TOPIK II, câu 53 dài 6001 ký tự → ExamDomainException")
    void UTC05_UTCID07_writingOver6000Chars() {
        WritingPrompt p53 = prompt(53); // đề Viết câu 53
        Exam writing = exam(Track.TOPIK_II, ExamKind.WRITING, 0, 0, 0, 0, 50, prompt(51), prompt(52), p53, prompt(54)); // đề Mini Viết
        ExamAttempt a = service.start(OWNER, writing.getId(), false, true); // mở lượt Viết
        String text = "가".repeat(6001); // 6001 ký tự
        ExamDomainException e = assertThrows(ExamDomainException.class, () -> service.save(OWNER, a.getId(), Map.of("w" + p53.getId(), text), false, false)); // gọi hàm
        assertEquals("Bài Viết không được vượt quá 6000 ký tự mỗi câu.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC05 UTCID08 N: nộp bài Mini (submit = true) → completed = true, có completedAt")
    void UTC05_UTCID08_submitMiniCompletes() {
        assertTrue(service.save(OWNER, open.getId(), Map.of(q1, "1"), false, true).completed()); // nộp
        assertNotNull(attempts.findById(open.getId()).orElseThrow().getCompletedAt()); // đã ghi thời điểm nộp
    }

    @Test @DisplayName("UTC05 UTCID09 N: Full TOPIK I đang ở phần Nghe, nộp phần → chuyển sang Đọc, đồng hồ 3600 s, backUrl /lam-bai/{id}")
    void UTC05_UTCID09_submitListeningSwitchesToReading() {
        Exam full = exam(Track.TOPIK_I, ExamKind.FULL, 2, 2, 40, 60, 0); // đề Full TOPIK I
        ExamAttempt a = service.start(OWNER, full.getId(), false, true); // lượt đang ở phần Nghe
        SaveResult r = service.save(OWNER, a.getId(), Map.of(), false, true); // nộp phần Nghe
        assertFalse(r.completed()); // chưa nộp cả đề
        assertEquals("/lam-bai/" + a.getId(), r.backUrl()); // tải lại trang làm bài
        ExamAttempt after = attempts.findById(a.getId()).orElseThrow(); // đọc lại lượt
        assertEquals(Skill.READING, after.getCurrentSkill()); // đã sang phần Đọc
        assertEquals(3600, after.getRemainingSeconds()); // đồng hồ phần Đọc
    }

    @Test @DisplayName("UTC05 UTCID10 A: học viên khác lưu lượt không phải của mình → HTTP 404")
    void UTC05_UTCID10_otherLearnerGets404() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.save(95002L, open.getId(), Map.of(), false, false)); // userId 95002
        assertEquals(404, e.getStatusCode().value()); // 404
        assertEquals("Không tìm thấy bài làm.", e.getReason()); // lý do
    }
}
