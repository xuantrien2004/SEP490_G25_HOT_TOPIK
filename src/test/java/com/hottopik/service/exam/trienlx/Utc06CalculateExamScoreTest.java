package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.ExamScoreDTO; // bảng điểm trả về cho trang kết quả
import com.hottopik.dto.WritingSubmissionDTO; // kết quả chấm câu Viết
import com.hottopik.entity.exam.ExamAttempt; // lượt thi
import com.hottopik.entity.exam.ExamKind; // loại đề
import com.hottopik.entity.exam.Skill; // kỹ năng
import com.hottopik.entity.exam.Track; // cấp thi
import com.hottopik.service.exam.ExamScoreCalculator; // lớp được kiểm thử (hàm static, không truy cập DB)
import com.hottopik.service.exam.LearnerExamService.Paper; // dữ liệu bài thi
import com.hottopik.service.exam.LearnerExamService.QuestionView; // 1 câu trắc nghiệm
import com.hottopik.service.exam.LearnerExamService.WritingView; // 1 câu Viết
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test

import java.time.LocalDateTime; // thời điểm nộp
import java.util.*; // List, Map…

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC06 – ExamScoreCalculator.calculate(Paper paper, Map reviews, Map creditedAnswers).
 * Excel: sheet "UTC06_calculateExamScore". Hàm thuần (pure function): dựng Paper trong bộ nhớ, không cần Spring/DB.
 * Luồng thật: GET /ket-qua/{id} → LearnerExamController.result() → ExamScoreCalculator.calculate() → Model "scoreSummary"
 * → exam/result.html hiển thị ${scoreSummary.gradeBadge} ("Xuất sắc" / "Đạt" / "Cần cố gắng").
 */
class Utc06CalculateExamScoreTest { // không cần Spring nên không kế thừa TrienlxTestSupport

    /** Tạo n câu của kỹ năng skill, trong đó {@code correct} câu đầu chọn đúng (đáp án 1), còn lại chọn sai (2). */
    static List<QuestionView> mc(Skill skill, int startNo, int n, int correct) {
        List<QuestionView> list = new ArrayList<>(); // danh sách câu
        for (int i = 0; i < n; i++) { // tạo từng câu
            int no = startNo + i; // số câu
            list.add(new QuestionView((long) no, no, "q" + no, skill, "Câu " + no, "HD", "Đề " + no, null, null, null, // id, số, key, kỹ năng, nhãn…
                    List.of(), i < correct ? "1" : "2", 1, "Giải thích", null)); // lựa chọn: đúng (1) hoặc sai (2); đáp án đúng = 1
        }
        return list; // trả danh sách
    }

    /** Dựng Paper (bài thi) trong bộ nhớ. */
    static Paper paper(Track track, ExamKind kind, List<QuestionView> qs, List<WritingView> writing) {
        ExamAttempt a = new ExamAttempt(); // lượt thi giả
        a.setId(1L); // id
        a.setCompletedAt(LocalDateTime.now()); // đã nộp
        a.setTotal(qs.size()); // tổng số câu
        return new Paper(a, "Đề UTC", track, kind, 0, qs, writing, List.of()); // Paper đủ tham số
    }

    /** Ghép 2 danh sách câu. */
    static List<QuestionView> join(List<QuestionView> a, List<QuestionView> b) { List<QuestionView> r = new ArrayList<>(a); r.addAll(b); return r; } // nối danh sách

    @Test @DisplayName("UTC06 UTCID01 B: TOPIK I Full đúng hết 30/30 + 40/40 → 100 + 100 = 200/200, 'Xuất sắc'")
    void UTC06_UTCID01_topik1FullPerfect() {
        ExamScoreDTO s = ExamScoreCalculator.calculate(paper(Track.TOPIK_I, ExamKind.FULL, join(mc(Skill.LISTENING, 1, 30, 30), mc(Skill.READING, 31, 40, 40)), List.of()), Map.of(), Map.of()); // tính điểm
        assertEquals(100.0, s.getListenScore(), 0.001); // Nghe tối đa 100
        assertEquals(100.0, s.getReadScore(), 0.001); // Đọc tối đa 100
        assertEquals(200.0, s.getTotalEarnedScore(), 0.001); // tổng 200
        assertEquals(200.0, s.getTotalMaxScore(), 0.001); // tối đa 200
        assertEquals("Xuất sắc", s.getGradeBadge()); // xếp loại
    }

    @Test @DisplayName("UTC06 UTCID02 N: Nghe 29/30, Đọc 40/40 → Nghe 96.57, tổng 196.57")
    void UTC06_UTCID02_topik1FullOneListeningWrong() {
        ExamScoreDTO s = ExamScoreCalculator.calculate(paper(Track.TOPIK_I, ExamKind.FULL, join(mc(Skill.LISTENING, 1, 30, 29), mc(Skill.READING, 31, 40, 40)), List.of()), Map.of(), Map.of()); // tính điểm
        assertEquals(96.57, s.getListenScore(), 0.001); // 29 × 3.33
        assertEquals(196.57, s.getTotalEarnedScore(), 0.001); // tổng
    }

    @Test @DisplayName("UTC06 UTCID03 B: Nghe 15/30, Đọc 20/40 → 99.95/200 (49.98%) → 'Cần cố gắng'")
    void UTC06_UTCID03_justBelowHalf() {
        ExamScoreDTO s = ExamScoreCalculator.calculate(paper(Track.TOPIK_I, ExamKind.FULL, join(mc(Skill.LISTENING, 1, 30, 15), mc(Skill.READING, 31, 40, 20)), List.of()), Map.of(), Map.of()); // tính điểm
        assertEquals(99.95, s.getTotalEarnedScore(), 0.001); // 49.95 + 50
        assertEquals("Cần cố gắng", s.getGradeBadge()); // dưới 50%
        assertEquals("danger", s.getGradeCss()); // màu đỏ
    }

    @Test @DisplayName("UTC06 UTCID04 B: Nghe 15/30, Đọc 21/40 → 102.45/200 → 'Đạt'")
    void UTC06_UTCID04_justAboveHalf() {
        ExamScoreDTO s = ExamScoreCalculator.calculate(paper(Track.TOPIK_I, ExamKind.FULL, join(mc(Skill.LISTENING, 1, 30, 15), mc(Skill.READING, 31, 40, 21)), List.of()), Map.of(), Map.of()); // tính điểm
        assertEquals(102.45, s.getTotalEarnedScore(), 0.001); // 49.95 + 52.5
        assertEquals("Đạt", s.getGradeBadge()); // từ 50% trở lên
    }

    @Test @DisplayName("UTC06 UTCID05 B: Nghe 30/30, Đọc 24/40 → 160/200 (đúng 80%) → 'Xuất sắc'")
    void UTC06_UTCID05_exactlyEightyPercent() {
        ExamScoreDTO s = ExamScoreCalculator.calculate(paper(Track.TOPIK_I, ExamKind.FULL, join(mc(Skill.LISTENING, 1, 30, 30), mc(Skill.READING, 31, 40, 24)), List.of()), Map.of(), Map.of()); // tính điểm
        assertEquals(160.0, s.getTotalEarnedScore(), 0.001); // 100 + 60
        assertEquals("Xuất sắc", s.getGradeBadge()); // ngưỡng 80% tính là Xuất sắc
    }

    @Test @DisplayName("UTC06 UTCID06 N: Mini Đọc 1 câu trả lời sai nhưng được cộng điểm sau sửa đề (credited) → readCorrect 1, 2.5/2.5")
    void UTC06_UTCID06_creditedAnswerCounts() {
        List<QuestionView> qs = mc(Skill.READING, 1, 1, 0); // 1 câu, chọn sai
        ExamScoreDTO s = ExamScoreCalculator.calculate(paper(Track.TOPIK_I, ExamKind.READING, qs, List.of()), Map.of(), Map.of("q1", "2")); // q1 được cộng điểm
        assertEquals(1, s.getReadCorrect()); // tính là đúng
        assertEquals(2.5, s.getReadScore(), 0.001); // 2.5 điểm
        assertEquals(2.5, s.getReadMaxScore(), 0.001); // tối đa 2.5
    }

    /** 4 câu Viết TOPIK II với bài làm cho trước (null/"" = bỏ trống). */
    static List<WritingView> writing(String a51, String a52, String a53, String a54) {
        return List.of( // danh sách câu Viết
                new WritingView(51L, "w51", 51, "P51", null, List.of(), a51, null, null, "모집합니다", "연락해 주십시오"), // câu 51 kèm đáp án ㉠/㉡
                new WritingView(52L, "w52", 52, "P52", null, List.of(), a52, null, null, "증가한다", "감소한다"), // câu 52
                new WritingView(53L, "w53", 53, "P53", null, List.of(), a53, null, null), // câu 53
                new WritingView(54L, "w54", 54, "P54", null, List.of(), a54, null, null)); // câu 54
    }

    static WritingSubmissionDTO review(String status, Integer total, String rejectReason) { // kết quả chấm của Giáo viên
        WritingSubmissionDTO r = new WritingSubmissionDTO(); // tạo DTO
        r.setStatus(status); // trạng thái
        r.setTotalScore(total); // điểm
        r.setRejectReason(rejectReason); // lý do từ chối
        return r; // trả DTO
    }

    @Test @DisplayName("UTC06 UTCID07 N: Viết: 51 đúng, 52 trống, 53 đã chấm 25, 54 đang chờ → 35 điểm, PARTIAL, 'Cần cố gắng'")
    void UTC06_UTCID07_writingPartial() {
        Paper p = paper(Track.TOPIK_II, ExamKind.WRITING, List.of(), writing("㉠ 모집합니다 ㉡ 연락해 주십시오", "", "에세이 53", "에세이 54")); // bài Viết
        ExamScoreDTO s = ExamScoreCalculator.calculate(p, Map.of(53L, review("graded", 25, null), 54L, review("waiting", null, null)), Map.of()); // tính điểm
        assertEquals("AUTO", s.getWriting51Status()); // 51 chấm tự động
        assertEquals(10.0, s.getWriting51Score(), 0.001); // 51 đủ 10 điểm
        assertEquals("EMPTY", s.getWriting52Status()); // 52 bỏ trống
        assertEquals("GRADED", s.getWriting53Status()); // 53 Giáo viên đã chấm
        assertEquals("WAITING", s.getWriting54Status()); // 54 đang chờ
        assertEquals(35.0, s.getWritingTotalScore(), 0.001); // 10 + 0 + 25
        assertEquals("PARTIAL", s.getWritingStatus()); // còn câu chờ chấm
        assertEquals("Cần cố gắng", s.getGradeBadge()); // 35/100
    }

    @Test @DisplayName("UTC06 UTCID08 A: Viết: 54 bị Giáo viên từ chối ('Lạc đề'), 53 chưa gửi → 54 REJECTED 0, 53 NOT_SUBMITTED, NOT_SUBMITTED")
    void UTC06_UTCID08_writingRejected() {
        Paper p = paper(Track.TOPIK_II, ExamKind.WRITING, List.of(), writing("", "", "에세이 53", "에세이 54")); // 51/52 trống
        ExamScoreDTO s = ExamScoreCalculator.calculate(p, Map.of(54L, review("submitted", null, "Lạc đề")), Map.of()); // 54 bị từ chối
        assertEquals("REJECTED", s.getWriting54Status()); // 54 bị từ chối
        assertEquals(0.0, s.getWriting54Score(), 0.001); // 0 điểm
        assertEquals("Giáo viên từ chối chấm: Lạc đề", s.getWriting54Feedback()); // nhận xét kèm lý do
        assertEquals("NOT_SUBMITTED", s.getWriting53Status()); // 53 chưa gửi chấm
        assertEquals(0.0, s.getWritingTotalScore(), 0.001); // tổng 0
        assertEquals("NOT_SUBMITTED", s.getWritingStatus()); // trạng thái chung
    }

    @Test @DisplayName("UTC06 UTCID09 N: Viết: chỉ 53 có bài và đang chờ chấm → WAITING, tổng Viết null, tối đa 100")
    void UTC06_UTCID09_writingWaiting() {
        Paper p = paper(Track.TOPIK_II, ExamKind.WRITING, List.of(), writing("", "", "에세이 53", "")); // chỉ 53
        ExamScoreDTO s = ExamScoreCalculator.calculate(p, Map.of(53L, review("waiting", null, null)), Map.of()); // 53 chờ chấm
        assertEquals("WAITING", s.getWritingStatus()); // đang chờ
        assertNull(s.getWritingTotalScore()); // chưa có điểm Viết
        assertEquals(100.0, s.getWritingMaxScore(), 0.001); // tối đa 100
    }

    @Test @DisplayName("UTC06 UTCID10 A: bài rỗng, reviews null, creditedAnswers null → không có phần thi, 0/0, 'Cần cố gắng'")
    void UTC06_UTCID10_emptyPaper() {
        ExamScoreDTO s = ExamScoreCalculator.calculate(paper(Track.TOPIK_I, ExamKind.READING, List.of(), List.of()), null, null); // tham số null
        assertFalse(s.isHasListening()); // không có Nghe
        assertFalse(s.isHasReading()); // không có Đọc
        assertFalse(s.isHasWriting()); // không có Viết
        assertEquals(0.0, s.getTotalEarnedScore(), 0.001); // 0 điểm
        assertEquals(0.0, s.getTotalMaxScore(), 0.001); // tối đa 0
        assertEquals("Cần cố gắng", s.getGradeBadge()); // tỉ lệ 0
    }

    @Test @DisplayName("UTC06 UTCID11 N: TOPIK II Full: Nghe 40/50, Đọc 45/50, Viết đã chấm 8 + 9 + 25 + 42 → 80 + 90 + 84 = 254/300, 'Xuất sắc'")
    void UTC06_UTCID11_topik2FullWithGradedWriting() {
        Paper p = paper(Track.TOPIK_II, ExamKind.FULL, join(mc(Skill.LISTENING, 1, 50, 40), mc(Skill.READING, 51, 50, 45)), writing("a51", "a52", "a53", "a54")); // đề Full TOPIK II
        Map<Long, WritingSubmissionDTO> reviews = Map.of(51L, review("graded", 8, null), 52L, review("graded", 9, null), 53L, review("graded", 25, null), 54L, review("graded", 42, null)); // Giáo viên đã chấm cả 4 câu
        ExamScoreDTO s = ExamScoreCalculator.calculate(p, reviews, Map.of()); // tính điểm
        assertEquals(80.0, s.getListenScore(), 0.001); // 40 × 2
        assertEquals(90.0, s.getReadScore(), 0.001); // 45 × 2
        assertEquals(84.0, s.getWritingTotalScore(), 0.001); // điểm Giáo viên chấm
        assertEquals(254.0, s.getTotalEarnedScore(), 0.001); // tổng
        assertEquals(300.0, s.getTotalMaxScore(), 0.001); // thang 300
        assertEquals("Xuất sắc", s.getGradeBadge()); // 84.7%
    }
}
