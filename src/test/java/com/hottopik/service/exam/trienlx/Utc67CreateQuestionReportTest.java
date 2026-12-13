package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.entity.QuestionReport; // entity báo lỗi (bảng question_reports)
import com.hottopik.entity.exam.*; // Exam, Question, WritingPrompt…
import com.hottopik.service.QuestionReportService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean
import org.springframework.web.server.ResponseStatusException; // lỗi HTTP 400

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC67 – QuestionReportService.createReport(userId, reporterName, reporterEmail, questionId, questionCode, questionSummary,
 * examId, examTitle, questionNo, issueType, details, questionKind).
 * Excel: sheet "UTC67_createQuestionReport".
 * Luồng thật: nút "Báo lỗi" (fragment report modal) → POST /bao-loi → QuestionReportController → QuestionReportService.createReport()
 * → đọc lại câu hỏi/đề từ DB (không tin dữ liệu form) → bảng question_reports (status OPEN).
 */
class Utc67CreateQuestionReportTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired QuestionReportService reports; // service báo lỗi

    static final long LEARNER = 168001L; // học viên báo lỗi
    Exam exam; // đề Nghe đã phát hành chứa câu q
    Question q; // câu trong ngân hàng (thuộc đề)

    @BeforeEach // trước mỗi case
    void data() { // dựng học viên, đề, câu
        user(LEARNER, "STUDENT", false); // học viên
        exam = exam(Track.TOPIK_I, ExamKind.LISTENING, 1, 0, 40, 0, 0); // đề Nghe 1 câu
        q = exam.getItems().get(0).getQuestion(); // câu q
    }

    /** Gọi createReport với các tham số thường dùng. */
    QuestionReport report(String name, Long questionId, String code, String summary, Long examId, Integer no, String issue, String details, String kind) {
        return reports.createReport(LEARNER, name, "utc168001@hottopik.test", questionId, code, summary, examId, null, no, issue, details, kind); // gọi service
    }

    @Test @DisplayName("UTC67 UTCID01 N: báo lỗi câu ngân hàng (form gửi mã/tóm tắt/số câu giả) → OPEN, lấy mã/nội dung/số câu thật từ DB, thưởng 5, có ảnh chụp câu")
    void UTC67_UTCID01_reportBankQuestion() {
        QuestionReport r = report("Học viên A", q.getId(), "FAKE", "giả", null, 99, "Sai đáp án", "  chi tiết  ", "MC"); // gọi hàm
        assertEquals("OPEN", r.getStatus()); // chờ xử lý
        assertEquals("MC", r.getQuestionKind()); // câu trắc nghiệm
        assertEquals(q.getCode(), r.getQuestionCode()); // mã thật
        assertEquals(q.getPromptKo(), r.getQuestionSummary()); // nội dung thật
        assertEquals(q.getOriginalNo(), r.getQuestionNo()); // số câu thật
        assertEquals(q.getSource().getName(), r.getExamTitle()); // tên nguồn đề
        assertEquals("chi tiết", r.getDetails()); // đã trim
        assertEquals(5, r.getRewardCoins()); // thưởng dự kiến
        assertNotNull(r.getOriginalQuestionJson()); // ảnh chụp câu lúc báo
    }

    @Test @DisplayName("UTC67 UTCID02 N: báo lỗi kèm đề thi chứa câu → giữ examId, examTitle = tên đề")
    void UTC67_UTCID02_reportWithExam() {
        QuestionReport r = report("Học viên A", q.getId(), null, null, exam.getId(), null, "Sai đáp án", "x", "MC"); // gọi hàm
        assertEquals(exam.getId(), r.getExamId()); // giữ examId
        assertEquals(exam.getName(), r.getExamTitle()); // tên đề
    }

    @Test @DisplayName("UTC67 UTCID03 N: báo lỗi đề Viết câu 53 → kind WRITING, mã của đề Viết, số câu 53")
    void UTC67_UTCID03_reportWritingPrompt() {
        WritingPrompt p = prompt(53); // đề Viết 53
        QuestionReport r = report("Học viên A", p.getId(), null, null, null, null, "Sai đề", "x", "WRITING"); // gọi hàm
        assertEquals("WRITING", r.getQuestionKind()); // loại Viết
        assertEquals(p.getCode(), r.getQuestionCode()); // mã đề Viết
        assertEquals(53, r.getQuestionNo()); // câu 53
    }

    @Test @DisplayName("UTC67 UTCID04 B: issueType ' ', reporterName null, details null → dùng giá trị mặc định")
    void UTC67_UTCID04_defaults() {
        QuestionReport r = report(null, q.getId(), null, null, null, null, " ", null, "MC"); // gọi hàm
        assertEquals("Nội dung câu hỏi có lỗi", r.getIssueType()); // loại lỗi mặc định
        assertEquals("Học viên", r.getReporterName()); // tên mặc định
        assertEquals("", r.getDetails()); // chi tiết rỗng
    }

    @Test @DisplayName("UTC67 UTCID05 A: questionKind 'ESSAY' → HTTP 400 'Loại câu hỏi không hợp lệ.'")
    void UTC67_UTCID05_invalidKind() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> report("A", q.getId(), null, null, null, null, "x", "x", "ESSAY")); // gọi hàm
        assertEquals(400, e.getStatusCode().value()); // 400
        assertEquals("Loại câu hỏi không hợp lệ.", e.getReason()); // lý do
    }

    @Test @DisplayName("UTC67 UTCID06 A: questionId 987654321 không tồn tại → HTTP 400")
    void UTC67_UTCID06_unknownQuestion() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> report("A", 987654321L, null, null, null, null, "x", "x", "MC")); // gọi hàm
        assertEquals("Không tìm thấy câu hỏi được báo lỗi.", e.getReason()); // lý do
    }

    @Test @DisplayName("UTC67 UTCID07 A: câu không thuộc đề được chọn → HTTP 400 'Câu hỏi không thuộc đề thi này.'")
    void UTC67_UTCID07_questionNotInExam() {
        ExamSource s = activeSource(Track.TOPIK_I); // nguồn khác
        Question other = question(s, group(s, "I-N1", Skill.LISTENING, 1), "I-N1", Skill.LISTENING, 1, 1, QuestionPurpose.PRACTICE); // câu khác
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> report("A", other.getId(), null, null, exam.getId(), null, "x", "x", "MC")); // gọi hàm
        assertEquals("Câu hỏi không thuộc đề thi này.", e.getReason()); // lý do
    }

    @Test @DisplayName("UTC67 UTCID08 A: examId 987654321 không tồn tại → HTTP 400 'Không tìm thấy đề thi.'")
    void UTC67_UTCID08_unknownExam() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> report("A", q.getId(), null, null, 987654321L, null, "x", "x", "MC")); // gọi hàm
        assertEquals("Không tìm thấy đề thi.", e.getReason()); // lý do
    }

    @Test @DisplayName("UTC67 UTCID09 B: không có questionId và tóm tắt chỉ có khoảng trắng → HTTP 400")
    void UTC67_UTCID09_noQuestionContent() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> report("A", null, null, " ", null, null, "x", "x", null)); // gọi hàm
        assertEquals("Không có nội dung câu hỏi được báo lỗi.", e.getReason()); // lý do
    }

    @Test @DisplayName("UTC67 UTCID10 N: không có questionId, có tóm tắt 'Câu demo số 3', số câu 3 → kind null, bỏ examId, mã 'Câu 3'")
    void UTC67_UTCID10_reportWithoutBankQuestion() {
        QuestionReport r = report("A", null, null, "Câu demo số 3", exam.getId(), 3, "x", "x", null); // gọi hàm
        assertNull(r.getQuestionKind()); // không xác định loại
        assertNull(r.getExamId()); // examId bị bỏ
        assertEquals("Câu 3", r.getQuestionCode()); // mã sinh từ số câu
        assertEquals("Câu demo số 3", r.getQuestionSummary()); // giữ tóm tắt
    }
}
