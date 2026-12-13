package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.entity.exam.Exam; // đề thi (thưởng hoàn thành đề)
import com.hottopik.entity.exam.ExamKind; // loại đề
import com.hottopik.entity.exam.Track; // cấp thi
import com.hottopik.repository.CoinTransactionRepository; // sổ giao dịch Xu
import com.hottopik.service.CoinService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC64 – CoinService.earnCoins(Long userId, int amount, String itemCode, String referenceKey, String description)
 * và các hàm thưởng gọi nó: earnPracticeReward, earnExamReward, earnDailyActiveReward.
 * Excel: sheet "UTC64_earnCoins".
 * Luồng thật: PracticeService.submit() / LearnerExamService.finish() / QuestionReportService.resolveReport() → CoinService.earn…()
 * → UserRepository.findForUpdate() (khoá dòng) → bảng users.coin_balance + coin_transactions (chống cộng trùng theo referenceKey).
 */
class Utc64EarnCoinsTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired CoinService coins; // service Xu
    @Autowired CoinTransactionRepository ledger; // sổ giao dịch Xu

    static final long LEARNER = 165001L; // học viên 165001 (0 Xu)

    @BeforeEach // trước mỗi case
    void learner() { user(LEARNER, "STUDENT", false); } // tạo học viên 0 Xu

    @Test @DisplayName("UTC64 UTCID01 N: cộng 10 Xu với khoá UTC:1 → trả 10, số dư 10, có dòng sổ Xu UTC:1")
    void UTC64_UTCID01_earn() {
        assertEquals(10, coins.earnCoins(LEARNER, 10, "UTC", "UTC:1", "Thưởng test")); // cộng 10
        assertEquals(10, coins.getBalance(LEARNER)); // số dư 10
        assertTrue(ledger.existsByUserIdAndReferenceKey(LEARNER, "UTC:1")); // có giao dịch
    }

    @Test @DisplayName("UTC64 UTCID02 A: khoá UTC:1 đã được trả → lần 2 trả 0, số dư giữ 10")
    void UTC64_UTCID02_duplicateKey() {
        coins.earnCoins(LEARNER, 10, "UTC", "UTC:1", "Thưởng test"); // lần 1
        assertEquals(0, coins.earnCoins(LEARNER, 10, "UTC", "UTC:1", "Thưởng test")); // lần 2 bị chặn
        assertEquals(10, coins.getBalance(LEARNER)); // không cộng thêm
    }

    @Test @DisplayName("UTC64 UTCID03 B: số Xu = 0 → không cộng, trả 0")
    void UTC64_UTCID03_zeroAmount() {
        assertEquals(0, coins.earnCoins(LEARNER, 0, "UTC", "UTC:2", "Thưởng test")); // amount 0
    }

    @Test @DisplayName("UTC64 UTCID04 A: user không tồn tại (987654) → trả 0")
    void UTC64_UTCID04_unknownUser() {
        assertEquals(0, coins.earnCoins(987654L, 10, "UTC", "UTC:3", "Thưởng test")); // không có user
    }

    @Test @DisplayName("UTC64 UTCID05 B: bài Lộ trình trả lời 5/10 câu (đúng 50%) → +3 Xu")
    void UTC64_UTCID05_roadmapHalfAnswered() {
        assertEquals(3, coins.earnPracticeReward(LEARNER, 501L, true, 5, 10)); // đạt ngưỡng 50%
    }

    @Test @DisplayName("UTC64 UTCID06 B: luyện tập trả lời 4/10 câu (dưới 50%) → 0 Xu")
    void UTC64_UTCID06_practiceBelowHalf() {
        assertEquals(0, coins.earnPracticeReward(LEARNER, 502L, false, 4, 10)); // dưới ngưỡng
    }

    @Test @DisplayName("UTC64 UTCID07 B: đã nhận 5 lần thưởng luyện tập hôm nay → lần thứ 6 trả 0, số dư 10")
    void UTC64_UTCID07_dailyCap() {
        for (long id = 601; id <= 605; id++) coins.earnPracticeReward(LEARNER, id, false, 10, 10); // 5 lần × 2 Xu
        assertEquals(0, coins.earnPracticeReward(LEARNER, 606L, false, 10, 10)); // lần 6 bị chặn
        assertEquals(10, coins.getBalance(LEARNER)); // 5 × 2 = 10
    }

    @Test @DisplayName("UTC64 UTCID08 B: hoàn thành đề Full 3/10 câu (đúng 30%), gọi 2 lần → 25 rồi 0 (mỗi đề thưởng 1 lần)")
    void UTC64_UTCID08_fullExamOnce() {
        Exam full = exam(Track.TOPIK_I, ExamKind.FULL, 1, 1, 40, 60, 0); // đề Full
        assertEquals(25, coins.earnExamReward(LEARNER, full, 3, 10)); // lần đầu
        assertEquals(0, coins.earnExamReward(LEARNER, full, 3, 10)); // lần 2
    }

    @Test @DisplayName("UTC64 UTCID09 B: đề Mini 2/10 câu → 0; sau đó 3/10 câu → 10")
    void UTC64_UTCID09_miniExamThreshold() {
        Exam mini = exam(Track.TOPIK_I, ExamKind.READING, 0, 1, 0, 60, 0); // đề Mini
        assertEquals(0, coins.earnExamReward(LEARNER, mini, 2, 10)); // dưới 30%
        assertEquals(10, coins.earnExamReward(LEARNER, mini, 3, 10)); // đạt 30%
    }

    @Test @DisplayName("UTC64 UTCID10 N: thưởng bài đầu tiên trong ngày, gọi 2 lần → 5 rồi 0, số dư 5")
    void UTC64_UTCID10_dailyActiveOnce() {
        assertEquals(5, coins.earnDailyActiveReward(LEARNER)); // lần đầu trong ngày
        assertEquals(0, coins.earnDailyActiveReward(LEARNER)); // lần 2
        assertEquals(5, coins.getBalance(LEARNER)); // số dư 5
    }

    @Test @DisplayName("UTC64 UTCID11 N: thưởng luyện Viết trong ngày, gọi 2 lần → 5 rồi 0")
    void UTC64_UTCID11_writingDailyOnce() {
        assertEquals(5, coins.earnWritingDailyReward(LEARNER)); // lần đầu trong ngày
        assertEquals(0, coins.earnWritingDailyReward(LEARNER)); // lần 2 bị chặn
    }

    @Test @DisplayName("UTC64 UTCID12 A: thưởng báo lỗi đúng cho cùng 1 báo lỗi (#55), gọi 2 lần → 5 rồi 0, số dư 5")
    void UTC64_UTCID12_reportRewardOncePerReport() {
        assertEquals(5, coins.earnReportReward(LEARNER, 55L, "E0055")); // lần đầu
        assertEquals(0, coins.earnReportReward(LEARNER, 55L, "E0055")); // cùng báo lỗi → không trả lần 2
        assertEquals(5, coins.getBalance(LEARNER)); // số dư 5
    }
}
