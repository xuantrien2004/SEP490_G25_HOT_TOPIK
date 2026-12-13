package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.entity.exam.PracticeAttempt; // entity lượt luyện tập
import com.hottopik.repository.exam.PracticeAttemptRepository; // repository lượt luyện tập (kiểm tra đã xoá chưa)
import com.hottopik.service.PracticeService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean

import java.util.List; // danh sách
import java.util.Map; // map

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC02 – PracticeService.save(Long userId, Long attemptId, Map submitted, List flags, int elapsedSeconds, boolean pause).
 * Excel: sheet "UTC02_saveAndPausePractice".
 * Luồng thật: trang practice/play.html (JS tự lưu / nút Thoát) → PracticeController.savePractice()/pausePractice() → PracticeService.save() → bảng practice_attempts.
 */
class Utc02SaveAndPausePracticeTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired PracticeService practice; // service luyện tập
    @Autowired PracticeAttemptRepository attempts; // đọc lại lượt trong DB

    static final long OWNER = 92001L; // học viên sở hữu lượt
    PracticeAttempt open; // lượt đang làm dở dùng cho các case
    String q1; // id câu 1 của lượt (dạng chuỗi, đúng như form gửi lên)
    String q2; // id câu 2 của lượt

    @BeforeEach // trước mỗi case
    void openAttempt() { // tạo lượt dở có ít nhất 2 câu
        hideExistingSources(); // ẩn dữ liệu khởi tạo
        bankForType("I-N1", 2); // ngân hàng dạng I-N1 (4 câu/lượt)
        user(OWNER, "STUDENT", false); // tạo học viên 92001
        open = practice.start(OWNER, "utc92001@hottopik.test", "I-N1", 0); // mở lượt luyện tập
        String[] ids = open.getQuestionIds().split(","); // các id câu
        q1 = ids[0]; // câu 1
        q2 = ids[1]; // câu 2
    }

    @Test @DisplayName("UTC02 UTCID01 N: lưu đáp án + cờ Chưa chắc + thời gian → ghi đủ vào lượt, chưa nộp")
    void UTC02_UTCID01_saveAnswersFlagsAndTime() {
        PracticeAttempt a = practice.save(OWNER, open.getId(), Map.of(q1, "2"), List.of(q2), 325, false); // tự lưu
        assertEquals(Map.of(q1, 2), PracticeService.readAnswers(a.getAnswersJson())); // answersJson = {q1:2}
        assertEquals(List.of(q2), PracticeService.readFlags(a.getFlagsJson())); // flagsJson = [q2]
        assertEquals(325, a.getElapsedSeconds()); // thời gian đã làm
        assertNull(a.getCompletedAt()); // chưa nộp
    }

    @Test @DisplayName("UTC02 UTCID02 N: Lưu và thoát khi đã có đáp án → lượt được giữ làm bản nháp")
    void UTC02_UTCID02_pauseWithAnswerKeepsDraft() {
        PracticeAttempt a = practice.save(OWNER, open.getId(), Map.of(q1, "3"), List.of(), 60, true); // pause = true
        assertNotNull(a); // trả lượt
        assertTrue(attempts.findById(open.getId()).isPresent()); // vẫn còn trong DB
        assertNull(a.getCompletedAt()); // vẫn là bản nháp
    }

    @Test @DisplayName("UTC02 UTCID03 B: Lưu và thoát khi chưa làm gì → trả null và xoá lượt")
    void UTC02_UTCID03_pauseWithoutActivityDeletes() {
        assertNull(practice.save(OWNER, open.getId(), Map.of(), List.of(), 15, true)); // không đáp án, không cờ, pause
        assertTrue(attempts.findById(open.getId()).isEmpty()); // lượt đã bị xoá
    }

    @Test @DisplayName("UTC02 UTCID04 B: tự lưu (không pause) khi chưa làm gì → lượt vẫn giữ, answersJson = {}")
    void UTC02_UTCID04_autosaveEmptyKeepsAttempt() {
        PracticeAttempt a = practice.save(OWNER, open.getId(), Map.of(), List.of(), 15, false); // autosave rỗng
        assertNotNull(a); // vẫn trả lượt
        assertEquals("{}", a.getAnswersJson()); // chưa có đáp án
    }

    @Test @DisplayName("UTC02 UTCID05 A: lựa chọn ngoài 1..4 hoặc không phải số → bị bỏ, answersJson = {}")
    void UTC02_UTCID05_invalidChoicesAreDropped() {
        PracticeAttempt a = practice.save(OWNER, open.getId(), Map.of(q1, "5", q2, "abc"), List.of(), 30, false); // giá trị sai
        assertEquals("{}", a.getAnswersJson()); // không lưu giá trị sai
    }

    @Test @DisplayName("UTC02 UTCID06 A: cờ có id lạ và cờ rỗng → chỉ giữ cờ của câu thuộc lượt")
    void UTC02_UTCID06_unknownAndBlankFlagsAreDropped() {
        PracticeAttempt a = practice.save(OWNER, open.getId(), Map.of(), List.of("999999", " ", q1), 30, false); // 3 cờ
        assertEquals(List.of(q1), PracticeService.readFlags(a.getFlagsJson())); // chỉ còn cờ q1
    }

    @Test @DisplayName("UTC02 UTCID07 B: elapsedSeconds = 0 → giữ nguyên thời gian đã lưu trước (120)")
    void UTC02_UTCID07_zeroElapsedKeepsPreviousTime() {
        practice.save(OWNER, open.getId(), Map.of(), List.of(), 120, false); // lần tự lưu trước: 120 giây
        PracticeAttempt a = practice.save(OWNER, open.getId(), Map.of(q1, "1"), List.of(), 0, false); // lần này gửi 0
        assertEquals(120, a.getElapsedSeconds()); // vẫn 120
    }

    @Test @DisplayName("UTC02 UTCID08 N: câu đã khoá bằng nút Kiểm tra → giữ đáp án đã khoá, bỏ giá trị gửi lên")
    void UTC02_UTCID08_checkedAnswerIsKept() {
        practice.check(OWNER, open.getId(), Long.valueOf(q1), 4); // bấm Kiểm tra câu 1 với lựa chọn 4 → khoá
        PracticeAttempt a = practice.save(OWNER, open.getId(), Map.of(q1, "1"), List.of(), 30, false); // client gửi 1
        assertEquals(Map.of(q1, 4), PracticeService.readAnswers(a.getAnswersJson())); // vẫn là 4
    }

    @Test @DisplayName("UTC02 UTCID09 A: học viên khác lưu lượt không phải của mình → IllegalArgumentException")
    void UTC02_UTCID09_otherLearnerCannotSave() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> practice.save(92002L, open.getId(), Map.of(), List.of(), 10, false)); // userId 92002
        assertEquals("Không tìm thấy lượt luyện tập.", e.getMessage()); // không lộ lượt của người khác
    }

    @Test @DisplayName("UTC02 UTCID10 A: lượt đã nộp → trả lượt đã nộp, không ghi đè đáp án")
    void UTC02_UTCID10_completedAttemptIsNotOverwritten() {
        practice.submit(OWNER, open.getId(), Map.of()); // nộp bài trống
        PracticeAttempt a = practice.save(OWNER, open.getId(), Map.of(q1, "2"), List.of(), 99, false); // cố lưu sau khi nộp
        assertNotNull(a.getCompletedAt()); // vẫn là lượt đã nộp
        assertEquals("{}", a.getAnswersJson()); // đáp án không bị ghi đè
    }
}
