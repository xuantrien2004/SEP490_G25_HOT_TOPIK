package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.entity.exam.PracticeAttempt; // entity lượt luyện tập
import com.hottopik.repository.CoinTransactionRepository; // sổ giao dịch Xu (kiểm tra thưởng)
import com.hottopik.service.CoinService; // service Xu (đọc số dư)
import com.hottopik.service.PracticeService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean

import java.util.HashMap; // map có thể sửa
import java.util.Map; // map

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC03 – PracticeService.submit(Long userId, Long attemptId, Map submitted, int elapsedSeconds, boolean isRoadmap).
 * Excel: sheet "UTC03_submitPractice".
 * Luồng thật: nút Nộp bài ở practice/play.html → PracticeController.submitPractice() (hoặc RoadmapController khi isRoadmap)
 * → PracticeService.submit() chấm điểm → CoinService.earnPracticeReward()/earnDailyActiveReward() cộng Xu → bảng practice_attempts, coin_transactions.
 */
class Utc03SubmitPracticeTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired PracticeService practice; // service luyện tập
    @Autowired CoinService coins; // service Xu
    @Autowired CoinTransactionRepository ledger; // sổ giao dịch Xu

    static final long OWNER = 93001L; // học viên 93001 (số dư 0)
    PracticeAttempt open; // lượt đang làm
    String[] ids; // id các câu của lượt (đáp án đúng của mọi câu trong ngân hàng test = 2)

    @BeforeEach // trước mỗi case
    void openAttempt() { // lượt TOPIK I có 4 câu (≥ 3 câu như Excel)
        hideExistingSources(); // ẩn dữ liệu khởi tạo
        bankForType("I-N1", 2); // ngân hàng dạng I-N1
        user(OWNER, "STUDENT", false); // học viên 93001, 0 Xu
        open = practice.start(OWNER, "utc93001@hottopik.test", "I-N1", 0); // mở lượt
        ids = open.getQuestionIds().split(","); // các id câu
    }

    Map<String, String> allCorrect() { // form trả lời đúng hết
        Map<String, String> m = new HashMap<>(); // tạo map
        for (String id : ids) m.put(id, "2"); // đáp án đúng = 2
        return m; // trả form
    }

    @Test @DisplayName("UTC03 UTCID01 N: trả lời đúng hết → score = số câu, đã nộp, elapsedSeconds = 700")
    void UTC03_UTCID01_allCorrect() {
        PracticeAttempt a = practice.submit(OWNER, open.getId(), allCorrect(), 700, false); // nộp
        assertEquals(ids.length, a.getScore()); // đúng hết
        assertNotNull(a.getCompletedAt()); // đã khoá lượt
        assertEquals(700, a.getElapsedSeconds()); // thời gian làm
    }

    @Test @DisplayName("UTC03 UTCID02 N: 2 câu đúng, còn lại sai → score = 2")
    void UTC03_UTCID02_twoCorrect() {
        Map<String, String> m = new HashMap<>(); // form
        for (int i = 0; i < ids.length; i++) m.put(ids[i], i < 2 ? "2" : "1"); // 2 câu đầu đúng, còn lại chọn 1 (sai)
        assertEquals(2, practice.submit(OWNER, open.getId(), m, 300, false).getScore()); // score 2
    }

    @Test @DisplayName("UTC03 UTCID03 B: không trả lời câu nào → score 0, answersJson = {}")
    void UTC03_UTCID03_noAnswer() {
        PracticeAttempt a = practice.submit(OWNER, open.getId(), Map.of(), 0, false); // nộp trống
        assertEquals(0, a.getScore()); // 0 điểm
        assertEquals("{}", a.getAnswersJson()); // không đáp án
    }

    @Test @DisplayName("UTC03 UTCID04 A: lựa chọn ngoài 1..4 → coi như chưa trả lời")
    void UTC03_UTCID04_invalidChoice() {
        PracticeAttempt a = practice.submit(OWNER, open.getId(), Map.of(ids[0], "7"), 10, false); // chọn 7
        assertEquals(0, a.getScore()); // 0 điểm
        assertEquals("{}", a.getAnswersJson()); // giá trị sai bị bỏ
    }

    @Test @DisplayName("UTC03 UTCID05 N: câu đã Kiểm tra đúng rồi gửi đáp án sai lúc nộp → vẫn tính đáp án đã khoá")
    void UTC03_UTCID05_checkedAnswerCounts() {
        practice.check(OWNER, open.getId(), Long.valueOf(ids[0]), 2); // khoá câu 1 với đáp án đúng
        assertEquals(1, practice.submit(OWNER, open.getId(), Map.of(ids[0], "1"), 10, false).getScore()); // gửi sai nhưng vẫn 1 điểm
    }

    @Test @DisplayName("UTC03 UTCID06 A: nộp lại lần 2 → trả kết quả lần nộp đầu (không chấm lại)")
    void UTC03_UTCID06_resubmitReturnsFirstResult() {
        PracticeAttempt first = practice.submit(OWNER, open.getId(), Map.of(ids[0], "2"), 10, false); // lần 1: 1 câu đúng
        int score = first.getScore(); // điểm lần 1
        var completed = first.getCompletedAt(); // thời điểm nộp lần 1
        PracticeAttempt second = practice.submit(OWNER, open.getId(), allCorrect(), 10, false); // lần 2: đúng hết
        assertEquals(score, second.getScore()); // điểm không đổi
        assertEquals(completed, second.getCompletedAt()); // thời điểm nộp không đổi
    }

    @Test @DisplayName("UTC03 UTCID07 A: học viên khác nộp lượt không phải của mình → IllegalArgumentException")
    void UTC03_UTCID07_otherLearnerCannotSubmit() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> practice.submit(93002L, open.getId(), Map.of(), 10, false)); // userId 93002
        assertEquals("Không tìm thấy lượt luyện tập.", e.getMessage()); // thông báo đúng
    }

    @Test @DisplayName("UTC03 UTCID08 N: bài Lộ trình làm đủ → +3 Xu lộ trình +5 Xu bài đầu ngày = 8 Xu, có giao dịch PRACTICE_ATTEMPT:{id}")
    void UTC03_UTCID08_roadmapRewardCoins() {
        PracticeAttempt a = practice.submit(OWNER, open.getId(), allCorrect(), 100, true); // isRoadmap = true
        assertEquals(8, coins.getBalance(OWNER)); // 3 + 5
        assertTrue(ledger.existsByUserIdAndReferenceKey(OWNER, "PRACTICE_ATTEMPT:" + a.getId())); // có dòng sổ Xu theo lượt
    }

    @Test @DisplayName("UTC03 UTCID09 N: luyện tập tự do làm đủ → +2 Xu luyện tập +5 Xu bài đầu ngày = 7 Xu")
    void UTC03_UTCID09_practiceRewardCoins() {
        practice.submit(OWNER, open.getId(), allCorrect(), 100, false); // isRoadmap = false
        assertEquals(7, coins.getBalance(OWNER)); // 2 + 5
    }

    @Test @DisplayName("UTC03 UTCID10 B: trả lời dưới 50% số câu → không được Xu")
    void UTC03_UTCID10_lessThanHalfGetsNoCoins() {
        practice.submit(OWNER, open.getId(), Map.of(ids[0], "1"), 100, false); // trả lời 1/4 câu
        assertEquals(0, coins.getBalance(OWNER)); // số dư vẫn 0
    }
}
