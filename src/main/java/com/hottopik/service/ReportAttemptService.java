// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Entity báo lỗi câu hỏi
import com.hottopik.entity.QuestionReport;
// Entity lượt thi đề
import com.hottopik.entity.exam.ExamAttempt;
// Entity lượt luyện tập
import com.hottopik.entity.exam.PracticeAttempt;
// Repository lượt thi đề
import com.hottopik.repository.exam.ExamAttemptRepository;
// Repository đề thi
import com.hottopik.repository.exam.ExamRepository;
// Repository lượt luyện tập
import com.hottopik.repository.exam.PracticeAttemptRepository;
// Lombok: tạo constructor cho các trường final
import lombok.RequiredArgsConstructor;
// Mã trạng thái HTTP
import org.springframework.http.HttpStatus;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;
// Ngoại lệ mang mã HTTP
import org.springframework.web.server.ResponseStatusException;
// Tiện ích mảng
import java.util.Arrays;
// So sánh an toàn null
import java.util.Objects;

// Service kiểm tra "ngữ cảnh lượt làm bài" của báo lỗi câu hỏi và dựng link về đúng lượt làm bài.
// Dùng bởi QuestionReportController (khi học viên gửi báo lỗi) và QuestionReportService (link lịch sử)
@Service
// Constructor tự sinh cho 3 repository
@RequiredArgsConstructor
// Mặc định chỉ đọc
@Transactional(readOnly = true)
public class ReportAttemptService { // khai báo class ReportAttemptService
    // Repository lượt luyện tập
    private final PracticeAttemptRepository practices;
    // Repository lượt thi đề
    private final ExamAttemptRepository attempts;
    // Repository đề thi
    private final ExamRepository exams;

    // ===== KIỂM TRA NGỮ CẢNH LƯỢT LÀM BÀI CỦA BÁO LỖI =====
    // Ngữ cảnh attempt là tùy chọn để tương thích form cũ; đã gửi ngữ cảnh thì phải đủ và thuộc user + câu được báo lỗi.
    // PRACTICE kiểm tra questionIds; EXAM kiểm tra MC/WritingPrompt thuộc đề của lượt làm, kèm examId nếu form có.
    // Sai -> ném HTTP 400 (invalid())
    // [Luồng] Gọi từ: QuestionReportController.submitReport() dòng 120
    public void validate(Long userId, Long attemptId, String kind, Long questionId, String questionKind, Long examId) {
        // Không gửi ngữ cảnh -> bỏ qua
        if (attemptId == null && (kind == null || kind.isBlank())) return;
        // Gửi thiếu -> lỗi
        if (attemptId == null || questionId == null) throw invalid(); // → ReportAttemptService.invalid() dòng 121
        if ("PRACTICE".equals(kind)) { // nếu "PRACTICE".equals(kind)
            // Lượt luyện tập phải thuộc user
            PracticeAttempt a = practices.findByIdAndUserId(attemptId, userId).orElseThrow(this::invalid); // → PracticeAttemptRepository.findByIdAndUserId() dòng 29 → ReportAttemptService.invalid() dòng 121
            // Luyện tập không có câu Viết; câu phải nằm trong lượt
            if ("WRITING".equals(questionKind) || !contains(a, questionId)) throw invalid(); // → ReportAttemptService.contains() dòng 108 → ReportAttemptService.invalid() dòng 121
        } else if ("EXAM".equals(kind)) { // ngược lại, nếu "EXAM".equals(kind)
            // Lượt thi phải thuộc user
            ExamAttempt a = attempts.findById(attemptId).filter(it -> userId.equals(it.getUserId())).orElseThrow(this::invalid); // → ReportAttemptService.invalid() dòng 121
            // Đúng đề (nếu có examId) và câu thuộc đề
            if ((examId != null && !examId.equals(a.getExam().getId())) || !contains(a, questionId, questionKind)) throw invalid(); // → ReportAttemptService.contains() dòng 98 → ReportAttemptService.invalid() dòng 121
        } else throw invalid(); // trường hợp còn lại → ReportAttemptService.invalid() dòng 121
    }

    // ===== LINK VỀ ĐÚNG LƯỢT LÀM BÀI CỦA BÁO LỖI =====
    // Chỉ tạo liên kết cho báo lỗi đã đóng, lượt của đúng người gửi đã nộp và còn chứa câu này.
    // Anchor #question-ID hoặc #writing-ID khớp ID trên template kết quả; báo lỗi cũ thiếu attempt không được đoán lượt.
    // [Luồng] Gọi từ: QuestionReportController.viewReportDetail() dòng 165
    public String historyLink(QuestionReport report) {
        // Báo lỗi còn OPEN hoặc không có câu -> không có link
        if ("OPEN".equals(report.getStatus()) || report.getQuestionId() == null) return null;
        // Id lượt làm bài
        Long id = report.getAttemptId();
        if (id != null) { // nếu id có giá trị
            // Luyện tập -> /practice/result/{id}#question-{qid}
            if ("PRACTICE".equals(report.getAttemptKind())) {
                return practices.findByIdAndUserId(id, report.getUserId()) // trả kết quả của practices.findByIdAndUserId() → PracticeAttemptRepository.findByIdAndUserId() dòng 29
                        .filter(a -> a.getCompletedAt() != null && contains(a, report.getQuestionId())) // lọc phần tử → ReportAttemptService.contains() dòng 108
                        .map(a -> "/practice/result/" + a.getId() + "#question-" + report.getQuestionId()).orElse(null); // chuyển đổi từng phần tử
            }
            // Thi đề -> /ket-qua/{id}#question-{qid} hoặc #writing-{qid}
            if ("EXAM".equals(report.getAttemptKind())) {
                return attempts.findById(id).filter(a -> report.getUserId().equals(a.getUserId()) // trả kết quả của attempts.findById()
                                && a.getCompletedAt() != null && contains(a, report.getQuestionId(), report.getQuestionKind())) // tiếp biểu thức của dòng trên → ReportAttemptService.contains() dòng 98
                        .map(a -> "/ket-qua/" + a.getId() + anchor(report)).orElse(null); // chuyển đổi từng phần tử → ReportAttemptService.anchor() dòng 115
            }
        }
        // Old reports do not identify an attempt. Do not guess a different historical submission.
        return null;
    }

    // Hàm phụ: câu (trắc nghiệm hoặc Viết) có thuộc đề của lượt thi không
    // [Luồng] Gọi từ: ReportAttemptService.validate() dòng 65, ReportAttemptService.historyLink() dòng 88
    private boolean contains(ExamAttempt attempt, Long questionId, String kind) {
        // Đọc đề kèm các câu (ExamRepository.findForComposerById)
        var exam = exams.findForComposerById(attempt.getExam().getId()).orElseThrow(this::invalid); // → ExamRepository.findForComposerById() dòng 38 → ReportAttemptService.invalid() dòng 121
        // Viết -> tìm trong đề Viết; trắc nghiệm -> tìm trong các câu của đề
        return "WRITING".equals(kind) ? exam.writingPrompts().stream().anyMatch(p -> Objects.equals(p.getId(), questionId))
                : exam.getItems().stream().anyMatch(i -> Objects.equals(i.getQuestion().getId(), questionId)); // tiếp biểu thức của dòng trên
    }

    // Hàm phụ: câu có trong chuỗi questionIds "1,2,3" của lượt luyện tập không
    // [Luồng] Gọi từ: ReportAttemptService.validate() dòng 60, ReportAttemptService.historyLink() dòng 82
    private static boolean contains(PracticeAttempt attempt, Long questionId) {
        return attempt.getQuestionIds() != null && Arrays.stream(attempt.getQuestionIds().split(",")) // trả kết quả của attempt.getQuestionIds()
                .anyMatch(id -> id.equals(questionId.toString())); // có phần tử thoả điều kiện?
    }

    // Hàm phụ: anchor #writing-ID hoặc #question-ID
    // [Luồng] Gọi từ: ReportAttemptService.historyLink() dòng 89
    private static String anchor(QuestionReport report) {
        return ("WRITING".equals(report.getQuestionKind()) ? "#writing-" : "#question-") + report.getQuestionId(); // trả kết quả của report.getQuestionKind()
    }

    // Hàm phụ: ngoại lệ HTTP 400 "câu không thuộc lượt làm bài"
    // [Luồng] Gọi từ: ReportAttemptService.validate() dòng 55, 58, 60 …, ReportAttemptService.contains() dòng 100
    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc lượt làm bài của bạn."); // trả new ResponseStatusException(HttpStatus.BAD_REQUES…
    }
}
