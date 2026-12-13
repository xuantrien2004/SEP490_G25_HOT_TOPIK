package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.WritingSubmissionDTO; // bài Viết (AI ghi điểm vào đây)
import com.hottopik.entity.exam.WritingPrompt; // đề Viết
import com.hottopik.service.ai.AiGradingService; // service được kiểm thử
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.junit.jupiter.api.extension.ExtendWith; // gắn extension JUnit
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean
import org.springframework.boot.test.system.CapturedOutput; // nội dung log đã ghi
import org.springframework.boot.test.system.OutputCaptureExtension; // bắt log in ra console

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC63 – AiGradingService.gradeSubmission(WritingSubmissionDTO sub, WritingPrompt prompt) – nhánh KHÔNG gọi API (khoá xai.grok.api-key trống trong test).
 * Excel: sheet "UTC63_gradeWritingWithAi".
 * Luồng thật: học viên nộp bài Viết → WritingSubmissionService.submit()/submitExamWithAi() → AiGradingService.gradeSubmission()
 * → (không có khoá API) applyFallbackGrading() chấm theo luật → điểm/nhận xét ghi vào bài → writing/feedback.html.
 */
@ExtendWith(OutputCaptureExtension.class) // bắt log để kiểm tra dòng INFO
class Utc63GradeWritingWithAiTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired AiGradingService ai; // service AI chấm

    // Dòng log INFO khi chấm theo luật: "Sử dụng bộ chấm Fallback theo chuẩn tiêu chí TOPIK cho câu {n}".
    // Console Windows có thể đổi chữ có dấu thành '?', nên chỉ so phần không dấu "Fallback … TOPIK … {n}".
    static boolean fallbackLogged(CapturedOutput log, int no) {
        return log.getOut().matches("(?s).*Fallback[^\\n]*TOPIK[^\\n]*" + no + "\\R.*"); // tìm đúng dòng log của câu no
    }

    /** Bài Viết câu no với nội dung answer. */
    static WritingSubmissionDTO sub(int no, String answer) {
        WritingSubmissionDTO s = new WritingSubmissionDTO(); // tạo bài
        s.setQuestionNo(no); // số câu
        s.setStudentAnswer(answer); // bài làm
        return s; // trả bài
    }

    @Test @DisplayName("UTC63 UTCID01 B: câu 51 chỉ có khoảng trắng → 0 điểm, 'Bài chưa có nội dung làm bài.', 2 tiêu chí 0, tối đa 10")
    void UTC63_UTCID01_blankAnswer() {
        WritingSubmissionDTO s = sub(51, "  "); // bài trống
        ai.gradeSubmission(s, prompt(51)); // chấm
        assertEquals(0, s.getAiScore()); // điểm AI 0
        assertEquals(0, s.getTotalScore()); // tổng 0
        assertEquals("Bài chưa có nội dung làm bài.", s.getOverallFeedback()); // nhận xét
        assertEquals(2, s.getCriteriaScores().size()); // 2 tiêu chí (㉠, ㉡)
        assertTrue(s.getCriteriaScores().stream().allMatch(c -> c.getScore() == 0)); // đều 0
        assertEquals(10, s.getMaxScore()); // tối đa 10
    }

    @Test @DisplayName("UTC63 UTCID02 A: câu 53 'hello world' (không có chữ Hàn) → 0 điểm, cảnh báo không hợp lệ, hiện bài mẫu của đề, tối đa 30")
    void UTC63_UTCID02_noKorean() {
        WritingPrompt p = prompt(53); // đề 53
        WritingSubmissionDTO s = sub(53, "hello world"); // bài không có tiếng Hàn
        ai.gradeSubmission(s, p); // chấm
        assertEquals(0, s.getTotalScore()); // 0 điểm
        assertTrue(s.getOverallFeedback().startsWith("⚠️ Nội dung bài làm không hợp lệ (không chứa tiếng Hàn)")); // cảnh báo
        assertEquals(p.getModelAnswer(), s.getModelAnswer()); // lấy bài mẫu của đề
        assertEquals(30, s.getMaxScore()); // tối đa 30
    }

    @Test @DisplayName("UTC63 UTCID03 N: câu 51 đúng cả ㉠ và ㉡ → 10 (5 + 5), log INFO Fallback")
    void UTC63_UTCID03_q51BothKeys(CapturedOutput log) {
        WritingSubmissionDTO s = sub(51, "㉠ 모집합니다\n㉡ 연락해 주십시오"); // bài đúng
        ai.gradeSubmission(s, prompt(51)); // chấm
        assertEquals(10, s.getTotalScore()); // 10 điểm
        assertTrue(fallbackLogged(log, 51)); // có ghi log INFO Fallback
    }

    @Test @DisplayName("UTC63 UTCID04 N: câu 51 ㉠ đúng, ㉡ có tiếng Hàn nhưng sai ý → 8 (5 + 3)")
    void UTC63_UTCID04_q51SecondWrong(CapturedOutput log) {
        WritingSubmissionDTO s = sub(51, "㉠ 모집합니다\n㉡ 밥을 먹었어요"); // ㉡ sai ý
        ai.gradeSubmission(s, prompt(51)); // chấm
        assertEquals(8, s.getTotalScore()); // 5 + 3
        assertTrue(fallbackLogged(log, 51)); // có ghi log INFO Fallback
    }

    @Test @DisplayName("UTC63 UTCID05 B: câu 51 chỉ viết ㉠ → 5 (㉡ = 0)")
    void UTC63_UTCID05_q51OnlyFirst(CapturedOutput log) {
        WritingSubmissionDTO s = sub(51, "㉠ 모집합니다"); // thiếu ㉡
        ai.gradeSubmission(s, prompt(51)); // chấm
        assertEquals(5, s.getTotalScore()); // chỉ ㉠
        assertEquals(0, s.getCriteriaScores().get(1).getScore()); // ㉡ = 0
        assertTrue(fallbackLogged(log, 51)); // có ghi log INFO Fallback
    }

    @Test @DisplayName("UTC63 UTCID06 N: câu 53, 250 ký tự, có từ nối 따라서, kết thúc -다. → 24 (nội dung 6 + cấu trúc 6 + ngôn ngữ 12)")
    void UTC63_UTCID06_q53Good(CapturedOutput log) {
        String text = "따라서" + "가".repeat(245) + "다."; // 3 + 245 + 2 = 250 ký tự
        WritingSubmissionDTO s = sub(53, text); // bài 53
        ai.gradeSubmission(s, prompt(53)); // chấm
        assertEquals(250, text.length()); // xác nhận độ dài dữ liệu test
        assertEquals(24, s.getTotalScore()); // 6 + 6 + 12
        assertTrue(fallbackLogged(log, 53)); // có ghi log INFO Fallback
    }

    @Test @DisplayName("UTC63 UTCID07 B: câu 53, 50 ký tự, đuôi -습니다. → 12; nhận xét nhắc tối thiểu 200 ký tự")
    void UTC63_UTCID07_q53TooShort(CapturedOutput log) {
        String text = "가".repeat(46) + "습니다."; // 46 + 4 = 50 ký tự
        WritingSubmissionDTO s = sub(53, text); // bài 53 ngắn
        ai.gradeSubmission(s, prompt(53)); // chấm
        assertEquals(12, s.getTotalScore()); // 2 + 4 + 6
        assertTrue(s.getOverallFeedback().contains("Độ dài chưa đạt mức tối thiểu 200 ký tự")); // nhắc độ dài
        assertTrue(fallbackLogged(log, 53)); // có ghi log INFO Fallback
    }

    @Test @DisplayName("UTC63 UTCID08 N: câu 54, 3 đoạn ~600 ký tự, kết thúc -다. → 38 (10 + 10 + 18), tối đa 50")
    void UTC63_UTCID08_q54Good(CapturedOutput log) {
        String para = "가".repeat(198) + "다."; // 1 đoạn 200 ký tự
        WritingSubmissionDTO s = sub(54, para + "\n" + para + "\n" + para); // 3 đoạn, 602 ký tự
        ai.gradeSubmission(s, prompt(54)); // chấm
        assertEquals(38, s.getTotalScore()); // 10 + 10 + 18
        assertEquals(50, s.getMaxScore()); // tối đa 50
        assertTrue(fallbackLogged(log, 54)); // có ghi log INFO Fallback
    }

    @Test @DisplayName("UTC63 UTCID09 B: câu 54, 200 ký tự 1 đoạn, đuôi -습니다. → 19 (3 + 6 + 10)")
    void UTC63_UTCID09_q54ShortHonorific(CapturedOutput log) {
        WritingSubmissionDTO s = sub(54, "가".repeat(196) + "습니다."); // 200 ký tự, kính ngữ
        ai.gradeSubmission(s, prompt(54)); // chấm
        assertEquals(19, s.getTotalScore()); // 3 + 6 + 10
        assertTrue(fallbackLogged(log, 54)); // có ghi log INFO Fallback
    }

    @Test @DisplayName("UTC63 UTCID10 A: sub = null → không ném lỗi, không làm gì")
    void UTC63_UTCID10_nullSubmission() {
        assertDoesNotThrow(() -> ai.gradeSubmission(null, prompt(51))); // gọi với null
    }
}
