// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Entity báo lỗi câu hỏi (dbo.question_reports)
import com.hottopik.entity.QuestionReport;
// Entity thông báo người dùng (dbo.user_notifications)
import com.hottopik.entity.UserNotification;
// Repository báo lỗi
import com.hottopik.repository.QuestionReportRepository;
// Repository thông báo người dùng
import com.hottopik.repository.UserNotificationRepository;
// Repository người dùng
import com.hottopik.repository.UserRepository;
// Entity đề thi: Question, WritingPrompt, Exam, ExamSource, QuestionGroup...
import com.hottopik.entity.exam.*;
// Repository câu hỏi
import com.hottopik.repository.exam.QuestionRepository;
// Repository đề Viết
import com.hottopik.repository.exam.WritingPromptRepository;
// Repository đề thi
import com.hottopik.repository.exam.ExamRepository;
// 1 phương án (chữ hoặc ảnh)
import com.hottopik.service.exam.LearnerExamService.Choice;
// Nút JSON
import com.fasterxml.jackson.databind.JsonNode;
// Đọc/ghi JSON
import com.fasterxml.jackson.databind.ObjectMapper;
// Mã trạng thái HTTP
import org.springframework.http.HttpStatus;
// Ngoại lệ mang mã HTTP
import org.springframework.web.server.ResponseStatusException;
// Lombok: tạo constructor cho các trường final
import lombok.RequiredArgsConstructor;
// Lombok: tạo biến log
import lombok.extern.slf4j.Slf4j;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Ngày giờ
import java.time.LocalDateTime;
// Kiểu danh sách
import java.util.List;
// Giá trị có thể rỗng
import java.util.Optional;
// So sánh an toàn null
import java.util.Objects;

// Service báo lỗi câu hỏi: học viên tạo báo lỗi, Content Manager giải quyết (+5 Xu) / từ chối,
// sửa câu trắc nghiệm/Viết kèm đóng báo lỗi, thông báo cho học viên.
// Dùng bởi QuestionReportController (học viên), ContentPortalController, ContentExamController
@Service
// Constructor tự sinh cho các trường final
@RequiredArgsConstructor
@Slf4j // annotation @Slf4j
public class QuestionReportService { // khai báo class QuestionReportService

    // Repository báo lỗi
    private final QuestionReportRepository reportRepository;
    // Repository thông báo người dùng
    private final UserNotificationRepository notificationRepository;
    // Repository người dùng
    private final UserRepository userRepository;
    // Repository câu hỏi
    private final QuestionRepository questions;
    // Repository đề Viết
    private final WritingPromptRepository writingPrompts;
    // Repository đề thi
    private final ExamRepository exams;
    // Service ghi nhận sửa câu (phiên bản trước/sau, tính lại điểm)
    private final QuestionCorrectionService corrections;
    // Service ngân hàng câu hỏi (cập nhật câu)
    private final com.hottopik.service.exam.QuestionBankService bank;

    // Service Xu (không bắt buộc)
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CoinService coinService; // service xu

    // Ảnh chụp nội dung 1 câu: đề, đoạn văn, script, audio, ảnh, phương án, đáp án, giải thích,
    // bài mẫu, hướng dẫn chấm, biểu đồ, id nguồn đề
    public record ReportQuestion(String prompt, String passage, String script, String audio, String image,
                                 List<Choice> options, Integer answer, String explanation, // options = lựa chọn; answer = đáp án; explanation = giải thích
                                 String modelAnswer, String rubric, JsonNode chart, Long sourceId) {} // tiếp câu lệnh của dòng trên

    // ===== TẠO BÁO LỖI (KHÔNG KÈM LƯỢT LÀM BÀI) =====
    // Gọi bản đầy đủ bên dưới với attemptId/attemptKind = null
    // [Luồng] Gọi từ: QuestionReportService.createReport() dòng 94, QuestionReportController.submitReport() dòng 122
    @Transactional
    public QuestionReport createReport(Long userId, String reporterName, String reporterEmail, // hàm createReport: tạo báo lỗi (trả QuestionReport)
                                       Long questionId, String questionCode, String questionSummary, // questionId = id câu hỏi; questionCode = mã câu hỏi; questionSummary = tóm tắt câu hỏi
                                       Long examId, String examTitle, Integer questionNo, // examId = id đề thi; examTitle = tiêu đề đề thi; questionNo = số câu hỏi
                                       String issueType, String details, String questionKind) { // issueType = loại vấn đề; details = chi tiết; questionKind = loại câu hỏi
        return createReport(userId, reporterName, reporterEmail, questionId, questionCode, questionSummary, // trả createReport(userId, reporterName, reporterEmail,… → QuestionReportService.createReport() dòng 90
                examId, examTitle, questionNo, issueType, details, questionKind, null, null); // tiếp câu lệnh của dòng trên
    }

    // ===== TẠO BÁO LỖI =====
    // Gọi từ QuestionReportController khi học viên bấm "Báo lỗi" và gửi form
    @Transactional
    public QuestionReport createReport(Long userId, String reporterName, String reporterEmail, // hàm createReport: tạo báo lỗi (trả QuestionReport)
                                       Long questionId, String questionCode, String questionSummary, // questionId = id câu hỏi; questionCode = mã câu hỏi; questionSummary = tóm tắt câu hỏi
                                       Long examId, String examTitle, Integer questionNo, // examId = id đề thi; examTitle = tiêu đề đề thi; questionNo = số câu hỏi
                                       String issueType, String details, String questionKind, Long attemptId, String attemptKind) { // issueType = loại vấn đề; details = chi tiết; questionKind = loại câu hỏi; attemptId = id lượt làm; attemptKind = loại lượt làm
        // questionKind phân biệt hai bảng Question và WritingPrompt vì hai bảng có thể trùng ID.
        // Có questionId thì lấy lại mã/nội dung/số câu từ DB, không tin summary/code gửi từ nút báo lỗi.
        // Có examId thì xác minh câu thuộc đề rồi lấy tên đề chuẩn; báo lỗi demo không có bank ID chỉ giữ nội dung mô tả.
        boolean writing = "WRITING".equals(questionKind);
        // Loại câu chỉ được là MC hoặc WRITING
        if (questionKind != null && !"MC".equals(questionKind) && !writing) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại câu hỏi không hợp lệ."); // báo lỗi: Loại câu hỏi không hợp lệ.
        }
        // Câu trắc nghiệm / đề Viết theo id
        Question q = writing || questionId == null ? null : questions.findById(questionId).orElse(null);
        WritingPrompt w = !writing || questionId == null ? null : writingPrompts.findById(questionId).orElse(null); // w = kết quả writingPrompts.findById()
        // Có id mà không thấy câu -> HTTP 400
        if (q == null && w == null && questionId != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không tìm thấy câu hỏi được báo lỗi.");
        if (questionId != null) { // nếu questionId có giá trị
            // Lấy mã, nội dung, số câu từ DB
            questionCode = writing ? w.getCode() : q.getCode();
            questionSummary = writing ? w.getPromptKo() : q.getPromptKo(); // cập nhật questionSummary
            questionNo = writing ? w.getNo() : q.getOriginalNo(); // cập nhật questionNo
        } else { // trường hợp còn lại
            // The older demo mini-test has no bank ID; retain its preview without linking another row.
            if (questionSummary == null || questionSummary.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không có nội dung câu hỏi được báo lỗi.");
            examId = null; // cập nhật examId
        }
        if (examId != null) { // nếu examId có giá trị
            // Đề phải có và chứa câu này; lấy tên đề chuẩn
            Exam exam = exams.findForComposerById(examId).orElseThrow(() -> // → ExamRepository.findForComposerById() dòng 38
                    new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không tìm thấy đề thi.")); // tạo mới ResponseStatusException
            boolean contains = writing ? exam.writingPrompts().stream().anyMatch(p -> p.getId().equals(questionId)) // contains = kết quả exam.writingPrompts() → Exam.writingPrompts() dòng 120
                    : exam.getItems().stream().anyMatch(i -> i.getQuestion().getId().equals(questionId)); // tiếp biểu thức của dòng trên
            if (!contains) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc đề thi này."); // nếu !contains -> báo lỗi
            examTitle = exam.getName(); // cập nhật examTitle
        } else if (questionId != null) { // ngược lại, nếu questionId có giá trị
            // Không có đề -> tên nguồn đề của câu
            ExamSource source = writing ? w.getSource() : q.getSource();
            examTitle = source == null ? null : source.getName(); // cập nhật examTitle
        }
        // Dựng báo lỗi trạng thái OPEN, thưởng dự kiến 5 Xu
        QuestionReport report = new QuestionReport();
        report.setQuestionKind(questionId == null ? null : writing ? "WRITING" : "MC"); // gọi report.setQuestionKind()
        report.setUserId(Objects.requireNonNull(userId)); // gọi report.setUserId()
        report.setReporterName(reporterName != null ? reporterName : "Học viên"); // gọi report.setReporterName()
        report.setReporterEmail(reporterEmail != null ? reporterEmail : "learner@hottopik.com"); // gọi report.setReporterEmail()
        report.setQuestionId(questionId); // gọi report.setQuestionId()
        report.setQuestionCode(questionCode != null ? questionCode : (questionNo != null ? "Câu " + questionNo : "Q-" + System.currentTimeMillis() % 1000)); // gọi report.setQuestionCode()
        report.setQuestionSummary(questionSummary == null ? null : questionSummary.substring(0, Math.min(1000, questionSummary.length()))); // gọi report.setQuestionSummary()
        report.setExamId(examId); // gọi report.setExamId()
        report.setAttemptId(attemptId); // gọi report.setAttemptId()
        report.setAttemptKind(attemptId == null ? null : attemptKind); // gọi report.setAttemptKind()
        report.setExamTitle(examTitle); // gọi report.setExamTitle()
        report.setQuestionNo(questionNo); // gọi report.setQuestionNo()
        report.setIssueType(issueType != null && !issueType.isBlank() ? issueType : "Nội dung câu hỏi có lỗi"); // gọi report.setIssueType()
        report.setDetails(details != null ? details.trim() : ""); // gọi report.setDetails()
        report.setStatus("OPEN"); // gọi report.setStatus()
        report.setRewardCoins(5); // gọi report.setRewardCoins()
        // Lưu ảnh chụp nội dung câu gốc lúc báo lỗi (QuestionCorrectionService.snapshot)
        if(q!=null || w!=null)try { report.setOriginalQuestionJson(new ObjectMapper().writeValueAsString(writing ? corrections.snapshot(w) : corrections.snapshot(q))); }catch(Exception ex){throw new IllegalStateException(ex);} // → QuestionCorrectionService.snapshot() dòng 64
        // INSERT
        return reportRepository.save(report);
    }

    // ===== MỌI BÁO LỖI (MỚI NHẤT TRƯỚC) =====
    // Tab "Xử lý Báo lỗi" ở ContentPortalController.dashboard()
    // [Luồng] Gọi từ: ContentPortalController.dashboard() dòng 178
    @Transactional(readOnly = true)
    public List<QuestionReport> getAllReports() { // hàm getAllReports: lấy tất cả Reports (trả List<QuestionReport>)
        return reportRepository.findAllByOrderByCreatedAtDesc(); // trả kết quả của reportRepository.findAllByOrderByCreatedAtDesc() → QuestionReportRepository.findAllByOrderByCreatedAtDesc() dòng 17
    }

    // ===== 1 BÁO LỖI THEO ID =====
    // [Luồng] Gọi từ: ContentExamController.updateQuestion() dòng 1886, QuestionReportController.ownedReport() dòng 437
    @Transactional(readOnly = true)
    public Optional<QuestionReport> getReportById(Long id) { // hàm getReportById: lấy báo lỗi theo id (trả Optional<QuestionReport>)
        return reportRepository.findById(id); // trả kết quả của reportRepository.findById()
    }

    // ===== SỐ BÁO LỖI ĐANG CHỜ (OPEN) =====
    // [Luồng] Gọi từ: ContentPortalController.dashboard() dòng 168
    @Transactional(readOnly = true)
    public long getPendingCount() { // hàm getPendingCount: lấy đang chờ đếm (trả long)
        return reportRepository.countByStatus("OPEN"); // trả kết quả của reportRepository.countByStatus() → QuestionReportRepository.countByStatus() dòng 23
    }

    // ===== GIẢI QUYẾT BÁO LỖI (+5 XU) =====
    // Transaction khóa báo lỗi và chỉ nhận OPEN -> RESOLVED, chống bấm lặp/cạnh tranh phát thưởng cùng báo lỗi.
    // Lưu ghi chú/người xử lý/thời điểm, cộng 5 xu và tạo UserNotification REPORT_RESOLVED chưa đọc cho chủ báo lỗi.
    // Hàm này xác nhận đã xử lý; việc sửa nội dung câu phải được thực hiện ở luồng chỉnh sửa trước đó.
    // [Luồng] Gọi từ: QuestionReportService.updateWritingAndResolve() dòng 407, QuestionReportService.updateMcAndResolve() dòng 432, ContentPortalController.resolveReport() dòng 250
    @Transactional
    public boolean resolveReport(Long reportId, String resolutionNote, String resolvedBy) { // hàm resolveReport: xử lý xong báo lỗi (trả boolean)
        // Khóa dòng báo lỗi (SELECT ... FOR UPDATE)
        Optional<QuestionReport> opt = reportRepository.findForUpdate(reportId); // → QuestionReportRepository.findForUpdate() dòng 29
        if (opt.isEmpty()) return false; // nếu opt rỗng -> dừng, trả kết quả

        QuestionReport report = opt.get(); // report = kết quả opt.get()
        // Đã đóng -> không xử lý lại
        if (!"OPEN".equals(report.getStatus())) return false;
        // Lưu ảnh chụp nội dung câu SAU khi sửa
        if(report.getQuestionId()!=null) {
            Object after = isWriting(report) ? writingPrompts.findById(report.getQuestionId()).map(corrections::snapshot).orElse(null) : questions.findById(report.getQuestionId()).map(corrections::snapshot).orElse(null); // after = kết quả writingPrompts.findById() → QuestionReportService.isWriting() dòng 358 → QuestionCorrectionService.snapshot() dòng 64
            if(after!=null)try {report.setResolvedQuestionJson(new ObjectMapper().writeValueAsString(after));}catch(Exception ex){throw new IllegalStateException(ex);} // nếu after!=null
        }
        // Đóng báo lỗi
        report.setStatus("RESOLVED");
        report.setResolutionNote(resolutionNote != null && !resolutionNote.isBlank() ? resolutionNote.trim() : "Đã kiểm tra và chỉnh sửa nội dung câu hỏi chính xác theo chuẩn NIIED."); // gọi report.setResolutionNote()
        report.setResolvedBy(resolvedBy != null ? resolvedBy : "Content Manager"); // gọi report.setResolvedBy()
        report.setResolvedAt(LocalDateTime.now()); // gọi report.setResolvedAt()
        report.setRewardCoins(5); // gọi report.setRewardCoins()
        reportRepository.save(report); // gọi reportRepository.save()

        // Cộng +5 xu cho học viên báo lỗi (qua CoinService để ghi lịch sử giao dịch chống cộng trùng)
        if (report.getUserId() != null) {
            if (coinService != null) { // nếu coinService có giá trị
                // CoinService.earnReportReward(): referenceKey "REPORT_RESOLVED:{id}"
                coinService.earnReportReward(report.getUserId(), reportId, report.getQuestionCode()); // → CoinService.earnReportReward() dòng 213
            } else { // trường hợp còn lại
                // Dự phòng: cộng trực tiếp vào số dư
                userRepository.findById(report.getUserId()).ifPresent(user -> {
                    int currentCoins = user.getCoinBalance() != null ? user.getCoinBalance() : 0; // currentCoins = kết quả user.getCoinBalance()
                    user.setCoinBalance(currentCoins + 5); // gọi user.setCoinBalance()
                    userRepository.save(user); // gọi userRepository.save()
                    log.info("Cộng +5 xu cho user ID {} sau khi duyệt báo lỗi #{}", user.getId(), reportId); // ghi log
                });
            }

            // Gửi thông báo đến học viên
            UserNotification noti = new UserNotification();
            noti.setUserId(report.getUserId()); // gọi noti.setUserId()
            noti.setTitle("Báo lỗi câu hỏi đã được sửa (+5 Xu) 🎉"); // gọi noti.setTitle()
            // Các điều chỉnh điểm của người báo lỗi trong phiên bản sửa mới nhất
            String adjustment = corrections.byReport(reportId).map(r -> corrections.adjustments(r.getId(),report.getUserId()).stream().filter(a -> a.before()!=a.after()).map(a -> a.kind()+" #"+a.attemptId()+": "+a.before()+" → "+a.after()+"/"+a.total()).collect(java.util.stream.Collectors.joining("; "))).orElse(""); // → QuestionCorrectionService.byReport() dòng 201 → QuestionCorrectionService.adjustments() dòng 214
            String message = "Báo lỗi cho " + report.getQuestionCode() + " đã được chỉnh sửa (+5 Xu). " + adjustment; // message = kết quả report.getQuestionCode()
            noti.setMessage(message.substring(0,Math.min(1000,message.length()))); // gọi noti.setMessage()
            noti.setType("REPORT_RESOLVED"); // gọi noti.setType()
            // Link tới trang phản hồi báo lỗi
            noti.setLink("/bao-loi/" + report.getId());
            noti.setRead(false); // gọi noti.setRead()
            notificationRepository.save(noti); // gọi notificationRepository.save()
        }

        return true; // trả true
    }

    // ===== TỪ CHỐI BÁO LỖI =====
    // Transaction khóa báo lỗi, chỉ OPEN -> REJECTED; lưu lý do và thông tin người xử lý.
    // Tạo REPORT_REJECTED dẫn /bao-loi/{id} cho chính người gửi; nhánh này không cộng xu.
    // Gọi lại khi đã đóng trả false, không sinh thêm thông báo.
    // [Luồng] Gọi từ: ContentPortalController.rejectReport() dòng 1128
    @Transactional
    public boolean rejectReport(Long reportId, String rejectionReason, String resolvedBy) { // hàm rejectReport: từ chối báo lỗi (trả boolean)
        // Khóa dòng báo lỗi
        Optional<QuestionReport> opt = reportRepository.findForUpdate(reportId); // → QuestionReportRepository.findForUpdate() dòng 29
        if (opt.isEmpty()) return false; // nếu opt rỗng -> dừng, trả kết quả

        QuestionReport report = opt.get(); // report = kết quả opt.get()
        if (!"OPEN".equals(report.getStatus())) return false; // nếu !"OPEN".equals(report.getStatus()) -> dừng, trả kết quả
        // Đóng với trạng thái REJECTED
        report.setStatus("REJECTED");
        report.setRejectionReason(rejectionReason != null && !rejectionReason.isBlank() ? rejectionReason.trim() : "Đã kiểm tra lại câu hỏi, nội dung và đáp án hoàn toàn chính xác."); // gọi report.setRejectionReason()
        report.setResolvedBy(resolvedBy != null ? resolvedBy : "Content Manager"); // gọi report.setResolvedBy()
        report.setResolvedAt(LocalDateTime.now()); // gọi report.setResolvedAt()
        reportRepository.save(report); // gọi reportRepository.save()

        // Gửi thông báo đến học viên kèm lý do từ chối
        if (report.getUserId() != null) {
            UserNotification noti = new UserNotification(); // noti = tạo mới UserNotification
            noti.setUserId(report.getUserId()); // gọi noti.setUserId()
            noti.setTitle("Phản hồi báo lỗi: " + report.getQuestionCode()); // gọi noti.setTitle()
            noti.setMessage("Content Manager đã kiểm tra báo lỗi của bạn (Không phát hiện lỗi). Bấm để xem giải thích chi tiết."); // gọi noti.setMessage()
            noti.setType("REPORT_REJECTED"); // gọi noti.setType()
            noti.setLink("/bao-loi/" + report.getId()); // gọi noti.setLink()
            noti.setRead(false); // gọi noti.setRead()
            notificationRepository.save(noti); // gọi notificationRepository.save()
        }

        return true; // trả true
    }

    // ===== MỌI THÔNG BÁO CỦA HỌC VIÊN =====
    // [Luồng] Gọi từ: QuestionReportController.viewReportDetail() dòng 156, QuestionReportController.viewNotifications() dòng 208
    @Transactional(readOnly = true)
    public List<UserNotification> getUserNotifications(Long userId) { // hàm getUserNotifications: lấy người dùng Notifications (trả List<UserNotification>)
        if (userId == null) return List.of(); // nếu userId chưa có -> dừng, trả kết quả
        return notificationRepository.findByUserIdOrderByCreatedAtDesc(userId); // trả kết quả của notificationRepository.findByUserIdOrderByCreatedAtDesc() → UserNotificationRepository.findByUserIdOrderByCreatedAtDesc() dòng 12
    }

    // ===== 10 THÔNG BÁO MỚI NHẤT (CHUÔNG THÔNG BÁO) =====
    // [Luồng] Gọi từ: QuestionReportController.getNotificationsSummary() dòng 236
    @Transactional(readOnly = true)
    public List<UserNotification> getTopUserNotifications(Long userId) { // hàm getTopUserNotifications: lấy Top người dùng Notifications (trả List<UserNotification>)
        if (userId == null) return List.of(); // nếu userId chưa có -> dừng, trả kết quả
        return notificationRepository.findTop10ByUserIdOrderByCreatedAtDesc(userId); // trả kết quả của notificationRepository.findTop10ByUserIdOrderByCreatedAtDesc() → UserNotificationRepository.findTop10ByUserIdOrderByCreatedAtDesc() dòng 14
    }

    // ===== SỐ THÔNG BÁO CHƯA ĐỌC =====
    // [Luồng] Gọi từ: QuestionReportController.getNotificationsSummary() dòng 234
    @Transactional(readOnly = true)
    public long getUnreadNotificationCount(Long userId) { // hàm getUnreadNotificationCount: lấy Unread thông báo đếm (trả long)
        if (userId == null) return 0; // nếu userId chưa có -> dừng, trả kết quả
        return notificationRepository.countByUserIdAndReadFalse(userId); // trả kết quả của notificationRepository.countByUserIdAndReadFalse() → UserNotificationRepository.countByUserIdAndReadFalse() dòng 16
    }

    // ===== ĐÁNH DẤU 1 THÔNG BÁO ĐÃ ĐỌC =====
    // Chỉ cập nhật read=true khi userId trùng người nhận; gửi ID của người khác không thay đổi thông báo của họ.
    // [Luồng] Gọi từ: QuestionReportController.viewReportDetail() dòng 160, QuestionReportController.markAsRead() dòng 261
    @Transactional
    public void markNotificationAsRead(Long notificationId, Long userId) { // hàm markNotificationAsRead: mark thông báo As Read
        if (notificationId == null) return; // nếu notificationId chưa có -> dừng, trả kết quả
        notificationRepository.findById(notificationId).ifPresent(n -> { // gọi notificationRepository.findById()
            if (userId != null && userId.equals(n.getUserId())) { // nếu userId có giá trị và userId.equals(n.getUserId())
                n.setRead(true); // gọi n.setRead()
                notificationRepository.save(n); // gọi notificationRepository.save()
            }
        });
    }

    // ===== NỘI DUNG CÂU ĐƯỢC BÁO LỖI (HIỆN TẠI) =====
    // Đọc nội dung câu gốc theo loại MC/WRITING, ghép đoạn văn/lời thoại/media/lời giải thành DTO cho modal và trang phản hồi.
    // Báo lỗi cũ thiếu loại phải khớp nội dung legacy để tránh lấy câu không liên quan chỉ vì trùng ID.
    // Không có liên kết đáng tin thì trả null để template hiển thị summary đã lưu, không đoán sang câu khác.
    // [Luồng] Gọi từ: QuestionReportService.writingToEdit() dòng 367, ContentExamController.updateQuestion() dòng 1889, QuestionReportController.viewReportDetail() dòng 154, QuestionReportController.contentQuestion() dòng 274, QuestionReportController.editQuestion() dòng 294, QuestionReportController.media() dòng 402
    @Transactional(readOnly = true)
    public ReportQuestion reportedQuestion(QuestionReport report) { // hàm reportedQuestion: reported câu hỏi (trả ReportQuestion)
        if (report.getQuestionId() == null) return null; // nếu report.getQuestionId() chưa có -> dừng, trả kết quả
        boolean writing = isWriting(report); // writing = isWriting(report) → QuestionReportService.isWriting() dòng 358
        if (writing) { // nếu writing
            // Đề Viết
            WritingPrompt w = writingPrompts.findById(report.getQuestionId()).orElse(null);
            if (w == null || !matchesLegacy(report, w.getPromptKo())) return null; // nếu w chưa có hoặc !matchesLegacy(report, w.getPromptKo()) -> dừng, trả kết quả → QuestionReportService.matchesLegacy() dòng 444
            Long source = w.getSource() == null ? null : w.getSource().getId(); // source = kết quả w.getSource()
            // Dữ liệu biểu đồ JSON
            JsonNode chart = null;
            try { if (w.getChartJson() != null) chart = new ObjectMapper().readTree(w.getChartJson()); } // đọc JSON biểu đồ của đề Viết (nếu có)
            catch (Exception ignored) { } // nếu gặp lỗi Exception
            return new ReportQuestion(w.getPromptKo(), null, null, null, media(report, w.getChartImage()), // trả kết quả của w.getPromptKo() → QuestionReportService.media() dòng 458
                    List.of(), null, null, w.getModelAnswer(), w.getRubricNote(), chart, source); // gọi w.getModelAnswer()
        }
        // Câu trắc nghiệm
        Question q = questions.findById(report.getQuestionId()).orElse(null);
        if (q == null || !matchesLegacy(report, q.getPromptKo())) return null; // nếu q chưa có hoặc !matchesLegacy(report, q.getPromptKo()) -> dừng, trả kết quả → QuestionReportService.matchesLegacy() dòng 444
        QuestionGroup g = q.getGroup(); // g = kết quả q.getGroup()
        ExamSource source = q.getSource() != null ? q.getSource() : g == null ? null : g.getSource(); // source = kết quả q.getSource()
        // Phương án ảnh -> link media; chữ -> giữ chữ
        List<Choice> options = q.options().stream().map(o -> isImage(o) // → Question.options() dòng 126 → QuestionReportService.isImage() dòng 452
                ? new Choice(null, media(report, o)) : new Choice(o, null)).toList(); // tiếp biểu thức của dòng trên → QuestionReportService.media() dòng 458
        return new ReportQuestion(q.getPromptKo(), g == null ? null : g.getPassageKo(), // trả kết quả của q.getPromptKo()
                g == null ? null : g.getScriptKo(), g == null ? null : media(report, g.getAudioFile()), // cập nhật g → QuestionReportService.media() dòng 458
                g == null ? null : media(report, g.getImageFile()), options, q.getAnswerIndex(), // cập nhật g → QuestionReportService.media() dòng 458
                q.getExplanationVi(), null, null, null, source == null ? null : source.getId()); // gọi q.getExplanationVi()
    }

    // ===== BÁO LỖI CÓ PHẢI CỦA CÂU VIẾT KHÔNG =====
    // Có loại WRITING, hoặc báo lỗi cũ không có loại mà mã câu bắt đầu "Viết"
    // [Luồng] Gọi từ: QuestionReportService.resolveReport() dòng 203, QuestionReportService.reportedQuestion() dòng 328, QuestionReportService.writingToEdit() dòng 367, QuestionReportService.updateMcAndResolve() dòng 428, ContentExamController.updateQuestion() dòng 1888, QuestionReportController.editQuestion() dòng 301
    public boolean isWriting(QuestionReport report) {
        return "WRITING".equals(report.getQuestionKind()) || (report.getQuestionKind() == null // trả về view templates/WRITING.html
                && report.getQuestionCode() != null && report.getQuestionCode().startsWith("Viết")); // tiếp biểu thức của dòng trên
    }

    // ===== ĐỀ VIẾT CẦN SỬA CỦA BÁO LỖI =====
    // [Luồng] Gọi từ: QuestionReportService.updateWritingAndResolve() dòng 382, QuestionReportController.editQuestion() dòng 308
    @Transactional(readOnly = true)
    public WritingPrompt writingToEdit(QuestionReport report) { // hàm writingToEdit: bài viết sang sửa (trả WritingPrompt)
        if (!isWriting(report) || reportedQuestion(report) == null) { // nếu !isWriting(report) hoặc reportedQuestion(report) == null → QuestionReportService.isWriting() dòng 358 → QuestionReportService.reportedQuestion() dòng 326
            throw new IllegalArgumentException("Không tìm thấy câu Viết được báo lỗi."); // báo lỗi: Không tìm thấy câu Viết được báo lỗi.
        }
        return writingPrompts.findById(report.getQuestionId()).orElseThrow(); // trả kết quả của writingPrompts.findById()
    }

    // ===== SỬA ĐỀ VIẾT VÀ ĐÓNG BÁO LỖI =====
    // Lưu sửa câu Viết và đóng báo lỗi trong transaction ngoài: kiểm tra độ dài, JSON biểu đồ, cập nhật entity rồi resolveReport tạo phản hồi.
    // [Luồng] Gọi từ: QuestionReportController.saveWriting() dòng 327
    @Transactional
    public void updateWritingAndResolve(Long reportId, WritingPrompt form, String note, String editor) { // hàm updateWritingAndResolve: cập nhật bài viết And xử lý xong
        // Khóa báo lỗi, phải OPEN
        QuestionReport report = reportRepository.findForUpdate(reportId).orElseThrow(); // → QuestionReportRepository.findForUpdate() dòng 29
        if (!"OPEN".equals(report.getStatus())) throw new IllegalArgumentException("Báo lỗi đã được xử lý."); // nếu !"OPEN".equals(report.getStatus()) -> báo lỗi
        // Đề Viết và ảnh chụp trước khi sửa
        WritingPrompt prompt = writingToEdit(report); // → QuestionReportService.writingToEdit() dòng 366
        var before = corrections.snapshot(prompt); // before = kết quả corrections.snapshot() → QuestionCorrectionService.snapshot() dòng 64
        // Kiểm tra độ dài các trường (requireText bên dưới)
        requireText(form.getPromptKo(), 4000, "Đề bài", true); // → QuestionReportService.requireText() dòng 436
        requireText(form.getModelAnswer(), 4000, "Bài viết tham khảo", true); // gọi form.getModelAnswer() → QuestionReportService.requireText() dòng 436
        requireText(form.getKeys1(), 1000, "Đáp án ô 1", false); // gọi form.getKeys1() → QuestionReportService.requireText() dòng 436
        requireText(form.getKeys2(), 1000, "Đáp án ô 2", false); // gọi form.getKeys2() → QuestionReportService.requireText() dòng 436
        requireText(form.getChartJson(), 2000, "Dữ liệu biểu đồ", false); // gọi form.getChartJson() → QuestionReportService.requireText() dòng 436
        requireText(form.getRubricNote(), 2000, "Hướng dẫn chấm", false); // gọi form.getRubricNote() → QuestionReportService.requireText() dòng 436
        requireText(note, 2000, "Ghi chú gửi người học", true); // gọi hàm requireText() → QuestionReportService.requireText() dòng 436
        // Dữ liệu biểu đồ phải là JSON hợp lệ
        if (form.getChartJson() != null && !form.getChartJson().isBlank()) {
            try { new ObjectMapper().readTree(form.getChartJson()); } // kiểm tra JSON biểu đồ gửi lên có hợp lệ không
            catch (Exception ex) { throw new IllegalArgumentException("Dữ liệu biểu đồ phải là JSON hợp lệ."); } // nếu gặp lỗi Exception
        }
        // Gán nội dung mới
        prompt.setPromptKo(form.getPromptKo().trim());
        prompt.setModelAnswer(form.getModelAnswer().trim()); // gọi prompt.setModelAnswer()
        prompt.setKeys1(form.getKeys1()); // gọi prompt.setKeys1()
        prompt.setKeys2(form.getKeys2()); // gọi prompt.setKeys2()
        prompt.setChartJson(form.getChartJson()); // gọi prompt.setChartJson()
        prompt.setRubricNote(form.getRubricNote()); // gọi prompt.setRubricNote()
        // Ghi phiên bản sửa + thông báo người đã làm
        corrections.recordWriting(prompt,before,reportId,correctionType(report),note); // → QuestionCorrectionService.recordWriting() dòng 91 → QuestionReportService.correctionType() dòng 413
        // Đóng báo lỗi (+5 Xu)
        resolveReport(reportId, note, editor); // → QuestionReportService.resolveReport() dòng 193
    }

    // ===== LOẠI SỬA THEO LOẠI LỖI HỌC VIÊN CHỌN =====
    // "chính tả" -> SPELLING, "đáp án" -> ANSWER, "hình/ảnh" -> IMAGE, "audio/âm thanh" -> AUDIO, còn lại CONTENT
    // [Luồng] Gọi từ: QuestionReportService.updateWritingAndResolve() dòng 405, QuestionReportService.updateMcAndResolve() dòng 430
    public static String correctionType(QuestionReport r) {
        String type=Objects.toString(r.getIssueType(),"").toLowerCase(java.util.Locale.ROOT); // type = kết quả r.getIssueType()
        if(type.contains("chính tả"))return "SPELLING"; // nếu type.contains("chính tả") -> dừng, trả kết quả
        if(type.contains("đáp án"))return "ANSWER"; // nếu type.contains("đáp án") -> dừng, trả kết quả
        if(type.contains("hình")||type.contains("ảnh"))return "IMAGE"; // nếu type.contains("hình")hoặctype.contains("ảnh") -> dừng, trả kết quả
        if(type.contains("audio")||type.contains("âm thanh"))return "AUDIO"; // nếu type.contains("audio")hoặctype.contains("âm thanh") -> dừng, trả kết quả
        return "CONTENT"; // trả về view templates/CONTENT.html
    }
    // ===== SỬA CÂU TRẮC NGHIỆM VÀ ĐÓNG BÁO LỖI =====
    // Gọi từ ContentExamController.updateQuestion() khi có reportId; tất cả trong 1 transaction
    @Transactional
    public void updateMcAndResolve(Long id,String prompt,List<String> options,Integer answer,String explanation,String reason, // hàm updateMcAndResolve: cập nhật Mc And xử lý xong
            com.hottopik.service.exam.Actor actor,Long reportId,String type,String policy,String note,com.hottopik.service.exam.QuestionBankService.GroupChange groupChange) { // actor = người thực hiện; reportId = id báo lỗi; type = loại; policy = policy; note = ghi chú; groupChange = nhóm đổi
        // Khóa báo lỗi; phải OPEN, là trắc nghiệm và đúng câu
        QuestionReport report=reportRepository.findForUpdate(reportId).orElseThrow(); // → QuestionReportRepository.findForUpdate() dòng 29
        if(!"OPEN".equals(report.getStatus()) || isWriting(report) || !id.equals(report.getQuestionId()))throw new IllegalArgumentException("Báo lỗi không thuộc câu hỏi hoặc đã xử lý."); // nếu !"OPEN".equals(report.getStatus()) hoặc isWriting(report) hoặc !id.eq… -> báo lỗi → QuestionReportService.isWriting() dòng 358
        // QuestionBankService.update(): lưu câu, ghi phiên bản sửa, tính lại điểm (loại sửa AUTO -> theo loại lỗi)
        bank.update(id,prompt,options,answer,explanation,reason,actor,reportId,(type==null||"AUTO".equals(type))?correctionType(report):type,policy,groupChange); // → QuestionBankService.update() dòng 237 → QuestionReportService.correctionType() dòng 413
        // Đóng báo lỗi (+5 Xu)
        resolveReport(reportId,note,actor.name()); // → QuestionReportService.resolveReport() dòng 193
    }
    // Hàm phụ: kiểm tra trường văn bản (bắt buộc nếu required, tối đa max ký tự)
    // [Luồng] Gọi từ: QuestionReportService.updateWritingAndResolve() dòng 385, 386, 387 …
    private static void requireText(String value, int max, String label, boolean required) {
        if ((required && (value == null || value.isBlank())) || (value != null && value.length() > max)) { // nếu (required và (value chưa có hoặc value trống)) hoặc (value có giá trị…
            throw new IllegalArgumentException(label + (required ? " bắt buộc và" : "") + " tối đa " + max + " ký tự."); // báo lỗi: bắt buộc và
        }
    }

    // Hàm phụ: báo lỗi có loại thì tin id; báo lỗi cũ không có loại thì nội dung phải khớp summary đã lưu
    // [Luồng] Gọi từ: QuestionReportService.reportedQuestion() dòng 332, 343
    private static boolean matchesLegacy(QuestionReport report, String prompt) {
        // Old reports did not distinguish writing IDs from multiple-choice IDs. Never show an unrelated row.
        return report.getQuestionKind() != null || (report.getQuestionSummary() != null
                && Objects.equals(report.getQuestionSummary(), prompt)); // tiếp biểu thức của dòng trên
    }

    // Hàm phụ: giá trị là tên file ảnh không
    // [Luồng] Gọi từ: QuestionReportService.reportedQuestion() dòng 347
    private static boolean isImage(String value) {
        return value != null && value.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(png|jpe?g|gif|webp)$"); // trả kết quả của value.toLowerCase()
    }

    // Hàm phụ: tên file -> link /bao-loi/{id báo lỗi}/media/{tên đã mã hóa}
    // [Luồng] Gọi từ: QuestionReportService.reportedQuestion() dòng 338, 348, 350 …
    private static String media(QuestionReport report, String filename) {
        return filename == null || filename.isBlank() ? null : "/bao-loi/" + report.getId() + "/media/" // trả kết quả của filename.isBlank()
                + org.springframework.web.util.UriUtils.encodePathSegment(filename, java.nio.charset.StandardCharsets.UTF_8); // tiếp biểu thức của dòng trên
    }
}
