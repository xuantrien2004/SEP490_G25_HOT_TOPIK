package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.UserDTO; // DTO người dùng
import com.hottopik.service.LearnerQuotaService; // service được kiểm thử
import com.hottopik.service.LearnerQuotaService.AiWritingQuotaInfo; // hạn mức AI chấm
import com.hottopik.service.LearnerQuotaService.PracticeQuotaInfo; // hạn mức luyện tập
import com.hottopik.service.LearnerQuotaService.TeacherReviewQuotaInfo; // hạn mức gửi Giáo viên
import com.hottopik.service.WritingSubmissionService; // gửi bài cho Giáo viên (dữ liệu UTCID10)
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC66 – LearnerQuotaService.getPracticeQuota(UserDTO) / getAiWritingQuota(UserDTO, int) / getTeacherReviewQuota(UserDTO).
 * Excel: sheet "UTC66_checkLearnerQuota".
 * Luồng thật: PracticeController / WritingController / LearnerExamController gọi trước khi cho làm bài → LearnerQuotaService
 * → bảng user_daily_quotas (lượt đã dùng, lượt thưởng) và writing_submissions (bài gửi Giáo viên trong tuần) → hiện thông báo trên trang.
 */
class Utc66CheckLearnerQuotaTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired LearnerQuotaService quota; // service hạn mức
    @Autowired WritingSubmissionService writing; // service bài Viết

    UserDTO free; // học viên miễn phí
    UserDTO vip; // học viên VIP

    @BeforeEach // trước mỗi case
    void learners() { // chưa dùng lượt nào hôm nay
        free = user(167001L, "STUDENT", false); // miễn phí
        vip = user(167002L, "STUDENT", true); // VIP
    }

    @Test @DisplayName("UTC66 UTCID01 N: miễn phí chưa luyện tập → được luyện, còn 3, 'Còn 3/3 lượt luyện tập hôm nay'")
    void UTC66_UTCID01_freePracticeFresh() {
        PracticeQuotaInfo q = quota.getPracticeQuota(free); // gọi hàm
        assertTrue(q.canPractice()); // được luyện
        assertEquals(3, q.remainingCount()); // còn 3
        assertEquals("Còn 3/3 lượt luyện tập hôm nay", q.message()); // thông báo
    }

    @Test @DisplayName("UTC66 UTCID02 B: đã dùng 3 lượt → không được luyện, thông báo hết lượt")
    void UTC66_UTCID02_freePracticeUsedUp() {
        for (int i = 0; i < 3; i++) quota.consumePracticeQuota(free); // dùng 3 lượt
        PracticeQuotaInfo q = quota.getPracticeQuota(free); // gọi hàm
        assertFalse(q.canPractice()); // hết lượt
        assertTrue(q.message().startsWith("Bạn đã sử dụng hết 3 lượt luyện tập hôm nay.")); // thông báo
    }

    @Test @DisplayName("UTC66 UTCID03 B: đã dùng 3 lượt + đổi 1 lượt thưởng → giới hạn 4, còn 1")
    void UTC66_UTCID03_bonusPractice() {
        for (int i = 0; i < 3; i++) quota.consumePracticeQuota(free); // dùng 3 lượt
        quota.grantBonusPractice(free.getId()); // +1 lượt thưởng (đổi Xu)
        PracticeQuotaInfo q = quota.getPracticeQuota(free); // gọi hàm
        assertEquals(4, q.dailyLimit()); // giới hạn 4
        assertEquals(1, q.remainingCount()); // còn 1
    }

    @Test @DisplayName("UTC66 UTCID04 N: VIP → không giới hạn, đã dùng 0, 'Không giới hạn'")
    void UTC66_UTCID04_vipPractice() {
        PracticeQuotaInfo q = quota.getPracticeQuota(vip); // gọi hàm
        assertTrue(q.canPractice()); // luôn được luyện
        assertEquals(0, q.usedCount()); // đã dùng 0
        assertEquals("Không giới hạn", q.message()); // thông báo
    }

    @Test @DisplayName("UTC66 UTCID05 N: miễn phí, AI chấm câu 51 → được chấm, giới hạn 2")
    void UTC66_UTCID05_freeAiQ51() {
        AiWritingQuotaInfo q = quota.getAiWritingQuota(free, 51); // gọi hàm
        assertTrue(q.canGrade()); // được chấm
        assertEquals(2, q.dailyLimit()); // 2 lượt/ngày
    }

    @Test @DisplayName("UTC66 UTCID06 A: miễn phí, AI chấm câu 53 → không được (quyền VIP)")
    void UTC66_UTCID06_freeAiQ53() {
        AiWritingQuotaInfo q = quota.getAiWritingQuota(free, 53); // gọi hàm
        assertFalse(q.canGrade()); // không được chấm
        assertEquals("Luyện viết và chấm AI câu 53 là quyền lợi dành riêng cho học viên VIP.", q.message()); // thông báo
    }

    @Test @DisplayName("UTC66 UTCID07 B: miễn phí đã dùng 2 lượt AI hôm nay, câu 52 → hết lượt")
    void UTC66_UTCID07_freeAiUsedUp() {
        quota.consumeAiWritingQuota(free); quota.consumeAiWritingQuota(free); // dùng 2 lượt AI
        AiWritingQuotaInfo q = quota.getAiWritingQuota(free, 52); // gọi hàm
        assertFalse(q.canGrade()); // hết lượt
        assertEquals("Bạn đã sử dụng hết 2 lượt AI chấm hôm nay.", q.message()); // thông báo
    }

    @Test @DisplayName("UTC66 UTCID08 N: VIP, AI chấm câu 54 → 'Còn 20/20 lượt AI chấm hôm nay'")
    void UTC66_UTCID08_vipAiQ54() {
        assertEquals("Còn 20/20 lượt AI chấm hôm nay", quota.getAiWritingQuota(vip, 54).message()); // thông báo
    }

    @Test @DisplayName("UTC66 UTCID09 A: miễn phí gửi Giáo viên → không được (quyền VIP)")
    void UTC66_UTCID09_freeTeacherReview() {
        TeacherReviewQuotaInfo q = quota.getTeacherReviewQuota(free); // gọi hàm
        assertFalse(q.canSubmit()); // không được gửi
        assertEquals("Gửi bài cho Giáo viên chấm là quyền lợi dành riêng cho học viên VIP.", q.message()); // thông báo
    }

    @Test @DisplayName("UTC66 UTCID10 N: VIP đã gửi 1 bài câu 53 tuần này → đã dùng 1, 'Còn 1/2 bài gửi Giáo viên trong tuần này'")
    void UTC66_UTCID10_vipTeacherReviewUsedOne() {
        writing.submitExam(vip, prompt(53).getId(), "한국어 공부는 매우 중요하다. 매일 연습한다.", 990001L, "Đề UTC"); // gửi 1 bài
        TeacherReviewQuotaInfo q = quota.getTeacherReviewQuota(vip); // gọi hàm
        assertEquals(1, q.usedCount()); // đã dùng 1
        assertEquals("Còn 1/2 bài gửi Giáo viên trong tuần này", q.message()); // thông báo
    }
}
