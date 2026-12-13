package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.service.exam.Writing5152Evaluator; // lớp được kiểm thử (hàm static)
import com.hottopik.service.exam.Writing5152Evaluator.EvaluationResult; // kết quả chấm
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC07 – Writing5152Evaluator.evaluate(int questionNo, String studentAnswer, String keys1, String keys2, String modelAnswer).
 * Excel: sheet "UTC07_evaluateWriting5152". Hàm thuần, không cần Spring/DB.
 * Luồng thật: ExamScoreCalculator.calculate() gọi evaluate() để chấm tự động câu 51/52 → điểm hiện ở exam/result.html.
 */
class Utc07EvaluateWriting5152Test { // không cần Spring

    static final String K1 = "모집합니다"; // đáp án ㉠ câu 51
    static final String K2 = "연락해 주십시오"; // đáp án ㉡ câu 51
    static final String MODEL = "㉠ 모집합니다 ㉡ 연락해 주십시오"; // bài mẫu câu 51

    @Test @DisplayName("UTC07 UTCID01 N: câu 51 đúng cả 2 ý → 10 điểm, tóm tắt 'Ý ㉠: 5.0/5đ · Ý ㉡: 5.0/5đ'")
    void UTC07_UTCID01_q51BothCorrect() {
        EvaluationResult r = Writing5152Evaluator.evaluate(51, "㉠ 모집합니다 ㉡ 연락해 주십시오", K1, K2, MODEL); // chấm
        assertEquals(10.0, r.totalScore(), 0.001); // tối đa 10
        assertEquals("Ý ㉠: 5.0/5đ · Ý ㉡: 5.0/5đ", r.summary()); // dòng tóm tắt
    }

    @Test @DisplayName("UTC07 UTCID02 N: câu 52 đúng cả 2 ý (đuôi văn viết) → 10 điểm")
    void UTC07_UTCID02_q52BothCorrect() {
        assertEquals(10.0, Writing5152Evaluator.evaluate(52, "㉠ 증가한다 ㉡ 감소한다", "증가한다", "감소한다", null).totalScore(), 0.001); // chấm câu 52
    }

    @Test @DisplayName("UTC07 UTCID03 B: bài chỉ có khoảng trắng → 0 điểm, 'Chưa làm bài'")
    void UTC07_UTCID03_blankAnswer() {
        EvaluationResult r = Writing5152Evaluator.evaluate(51, "   ", K1, K2, MODEL); // bài trống
        assertEquals(0.0, r.totalScore(), 0.001); // 0 điểm
        assertEquals("Chưa làm bài", r.summary()); // tóm tắt
    }

    @Test @DisplayName("UTC07 UTCID04 B: chỉ có ký hiệu ㉠ ㉡ → 0 điểm, ý ㉠ 'Chưa làm (0đ)'")
    void UTC07_UTCID04_markersOnly() {
        EvaluationResult r = Writing5152Evaluator.evaluate(51, "㉠ ㉡", K1, K2, MODEL); // chỉ ký hiệu
        assertEquals(0.0, r.totalScore(), 0.001); // 0 điểm
        assertEquals("Ý ㉠: Chưa làm (0đ)", r.part1().feedback()); // nhận xét ý ㉠
    }

    @Test @DisplayName("UTC07 UTCID05 A: câu 51 ý ㉠ dùng đuôi thân mật (-아요/어요) → ngôn ngữ 1.0, nội dung 2.5, tổng 8.5")
    void UTC07_UTCID05_informalEnding() {
        EvaluationResult r = Writing5152Evaluator.evaluate(51, "㉠ 모집해요 ㉡ 연락해 주십시오", K1, K2, MODEL); // ㉠ đuôi thân mật
        assertEquals(1.0, r.part1().languageScore(), 0.001); // bị trừ điểm ngôn ngữ
        assertEquals(2.5, r.part1().contentScore(), 0.001); // nội dung vẫn đúng ý
        assertEquals(8.5, r.totalScore(), 0.001); // 3.5 + 5
    }

    @Test @DisplayName("UTC07 UTCID06 A: câu 52 ý ㉠ dùng kính ngữ -습니다 → bị nhắc 'Tuyệt đối không dùng đuôi kính ngữ ở câu 52…', ngôn ngữ ≤ 1.0; ý ㉡ 5.0")
    void UTC07_UTCID06_honorificInQ52() {
        EvaluationResult r = Writing5152Evaluator.evaluate(52, "㉠ 증가합니다 ㉡ 감소한다", "증가한다", "감소한다", null); // ㉠ kính ngữ
        assertTrue(r.part1().feedback().contains("Tuyệt đối không dùng đuôi kính ngữ ở câu 52")); // nhận xét đúng lỗi
        assertTrue(r.part1().languageScore() <= 1.0); // điểm ngôn ngữ bị trừ
        assertEquals(5.0, r.part2().totalScore(), 0.001); // ý ㉡ đủ điểm
    }

    @Test @DisplayName("UTC07 UTCID07 A: câu 51 ý ㉠ dùng đuôi văn viết -ㄴ/는다 → nhắc 'Dùng đuôi văn viết (-ㄴ/는다)…', ngôn ngữ 0.5")
    void UTC07_UTCID07_writtenEndingInQ51() {
        EvaluationResult r = Writing5152Evaluator.evaluate(51, "㉠ 모집한다 ㉡ 연락해 주십시오", K1, K2, MODEL); // ㉠ đuôi văn viết
        assertTrue(r.part1().feedback().contains("Dùng đuôi văn viết (-ㄴ/는다)")); // nhận xét đúng lỗi
        assertEquals(0.5, r.part1().languageScore(), 0.001); // điểm ngôn ngữ 0.5
    }

    @Test @DisplayName("UTC07 UTCID08 N: 2 ý viết trên 2 dòng, không có ký hiệu ㉠/㉡ → vẫn tách đúng, 10 điểm")
    void UTC07_UTCID08_twoLinesWithoutMarkers() {
        assertEquals(10.0, Writing5152Evaluator.evaluate(51, "모집합니다\n연락해 주십시오", K1, K2, MODEL).totalScore(), 0.001); // tách theo dòng
    }

    @Test @DisplayName("UTC07 UTCID09 N: keys1/keys2 null → lấy đáp án từ bài mẫu, 10 điểm")
    void UTC07_UTCID09_keysFromModelAnswer() {
        assertEquals(10.0, Writing5152Evaluator.evaluate(51, "㉠ 모집합니다 ㉡ 연락해 주십시오", null, null, MODEL).totalScore(), 0.001); // không có keys
    }

    @Test @DisplayName("UTC07 UTCID10 N: keys1 có nhiều đáp án '모집합니다/뽑습니다', học viên viết 뽑습니다 → 10 điểm")
    void UTC07_UTCID10_alternativeKeyAccepted() {
        assertEquals(10.0, Writing5152Evaluator.evaluate(51, "㉠ 뽑습니다 ㉡ 연락해 주십시오", "모집합니다/뽑습니다", K2, MODEL).totalScore(), 0.001); // đáp án thay thế
    }
}
