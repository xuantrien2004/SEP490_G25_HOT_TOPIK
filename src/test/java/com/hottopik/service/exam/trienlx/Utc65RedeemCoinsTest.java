package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.UserDTO; // DTO người dùng
import com.hottopik.entity.exam.Exam; // đề thi
import com.hottopik.entity.exam.ExamKind; // loại đề
import com.hottopik.entity.exam.ExamStatus; // trạng thái đề
import com.hottopik.entity.exam.Track; // cấp thi
import com.hottopik.repository.UserUnlockedExamRepository; // bảng đề đã mở khoá bằng Xu
import com.hottopik.service.CoinService; // service được kiểm thử
import com.hottopik.service.CoinService.RedeemResult; // kết quả đổi Xu
import com.hottopik.service.LearnerQuotaService; // hạn mức (kiểm tra lượt được cộng)
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC65 – CoinService.redeemPracticeSlot / redeemAiWritingSlot / redeemMentorReviewSlot / redeemFullMockExam.
 * Excel: sheet "UTC65_redeemCoins".
 * Luồng thật: nút "Đổi" ở learner/coins.html → POST /xu/doi → LearnerController.redeemCoin() → CoinService.redeem…()
 * → users.coin_balance (trừ Xu) + coin_transactions (REDEEM) + user_daily_quotas / user_unlocked_exams.
 */
class Utc65RedeemCoinsTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired CoinService coins; // service Xu
    @Autowired LearnerQuotaService quota; // service hạn mức
    @Autowired UserUnlockedExamRepository unlocked; // đề đã mở khoá

    UserDTO free; // học viên miễn phí 166001
    UserDTO vip; // học viên VIP 166002

    @BeforeEach // trước mỗi case
    void learners() { // tạo học viên
        free = user(166001L, "STUDENT", false); // miễn phí
        vip = user(166002L, "STUDENT", true); // VIP
    }

    @Test @DisplayName("UTC65 UTCID01 N: miễn phí 50 Xu đổi lượt luyện tập → trừ 20, còn 30, thông báo, hạn mức hôm nay 4")
    void UTC65_UTCID01_redeemPractice() {
        setCoins(free.getId(), 50); // 50 Xu
        RedeemResult r = coins.redeemPracticeSlot(free); // đổi
        assertEquals(20, r.spentCoins()); // trừ 20
        assertEquals(30, r.newBalance()); // còn 30
        assertEquals("Đã đổi thành công +1 lượt Luyện tập theo dạng hôm nay (-20 Xu)!", r.message()); // thông báo
        assertEquals(4, quota.getPracticeQuota(free).dailyLimit()); // 3 + 1
    }

    @Test @DisplayName("UTC65 UTCID02 A: VIP đổi lượt luyện tập → báo VIP đã không giới hạn")
    void UTC65_UTCID02_vipCannotRedeemPractice() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> coins.redeemPracticeSlot(vip)); // gọi hàm
        assertEquals("Tài khoản VIP đã được luyện tập không giới hạn.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC65 UTCID03 B: 19 Xu (thiếu 1) → báo không đủ Xu")
    void UTC65_UTCID03_notEnoughCoins() {
        setCoins(free.getId(), 19); // 19 Xu
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> coins.redeemPracticeSlot(free)); // gọi hàm
        assertEquals("Số dư Xu không đủ (hiện có 19 Xu, cần 20 Xu).", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC65 UTCID04 B: đúng 20 Xu → đổi được, còn 0")
    void UTC65_UTCID04_exactCoins() {
        setCoins(free.getId(), 20); // 20 Xu
        assertEquals(0, coins.redeemPracticeSlot(free).newBalance()); // còn 0
    }

    @Test @DisplayName("UTC65 UTCID05 N: 35 Xu đổi lượt AI chấm → còn 0, hạn mức AI hôm nay 3")
    void UTC65_UTCID05_redeemAiSlot() {
        setCoins(free.getId(), 35); // 35 Xu
        assertEquals(0, coins.redeemAiWritingSlot(free).newBalance()); // còn 0
        assertEquals(3, quota.getAiWritingQuota(free, 51).dailyLimit()); // 2 + 1
    }

    @Test @DisplayName("UTC65 UTCID06 A: học viên miễn phí đổi lượt Giáo viên chấm → chỉ áp dụng cho VIP")
    void UTC65_UTCID06_freeCannotRedeemMentor() {
        setCoins(free.getId(), 500); // nhiều Xu
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> coins.redeemMentorReviewSlot(free)); // gọi hàm
        assertEquals("Đổi lượt Mentor (Giáo viên) chấm chỉ áp dụng cho tài khoản VIP.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC65 UTCID07 N: VIP 100 Xu đổi lượt Giáo viên chấm → còn 0, hạn mức tuần 3")
    void UTC65_UTCID07_vipRedeemsMentor() {
        setCoins(vip.getId(), 100); // 100 Xu
        assertEquals(0, coins.redeemMentorReviewSlot(vip).newBalance()); // còn 0
        assertEquals(3, quota.getTeacherReviewQuota(vip).weeklyLimit()); // 2 + 1
    }

    /** 2 đề Full TOPIK I đang phát hành; đề tạo sau (id lớn hơn) là đề miễn phí mặc định. */
    Exam[] twoFulls() {
        exams.findAll().forEach(e -> { e.setStatus(ExamStatus.DRAFT); exams.save(e); }); // ẩn đề khởi tạo
        Exam older = exam(Track.TOPIK_I, ExamKind.FULL, 1, 1, 40, 60, 0); // đề cũ
        Exam newest = exam(Track.TOPIK_I, ExamKind.FULL, 1, 1, 40, 60, 0); // đề mới nhất
        return new Exam[]{older, newest}; // trả 2 đề
    }

    @Test @DisplayName("UTC65 UTCID08 N: 200 Xu mở khoá đề Full cũ → còn 50, đề được ghi đã mở khoá")
    void UTC65_UTCID08_unlockOlderFull() {
        Exam[] e = twoFulls(); // 2 đề Full
        setCoins(free.getId(), 200); // 200 Xu
        assertEquals(50, coins.redeemFullMockExam(free, e[0].getId()).newBalance()); // trừ 150
        assertTrue(unlocked.existsByUserIdAndExamId(free.getId(), e[0].getId())); // đã mở khoá
    }

    @Test @DisplayName("UTC65 UTCID09 A: mở khoá đề Full mới nhất (đề miễn phí mặc định) → báo đã miễn phí")
    void UTC65_UTCID09_cannotUnlockDefaultFree() {
        Exam[] e = twoFulls(); // 2 đề Full
        setCoins(free.getId(), 200); // 200 Xu
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> coins.redeemFullMockExam(free, e[1].getId())); // gọi hàm
        assertEquals("Đề này đã được mở miễn phí mặc định cho tài khoản của bạn.", ex.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC65 UTCID10 A: user null (chưa đăng nhập) đổi lượt AI → yêu cầu đăng nhập")
    void UTC65_UTCID10_guestMustLogin() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> coins.redeemAiWritingSlot(null)); // gọi hàm
        assertEquals("Vui lòng đăng nhập để sử dụng Xu.", e.getMessage()); // thông báo
    }
}
