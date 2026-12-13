// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Entity báo lỗi câu hỏi (bảng dbo.question_reports)
import com.hottopik.entity.QuestionReport;
// Entity thông báo của người dùng (bảng dbo.user_notifications)
import com.hottopik.entity.UserNotification;
// Service nhập đề, dùng để tìm file media
import com.hottopik.service.exam.ExamImportService;
// Entity đề Viết (bảng dbo.writing_prompts), dùng làm form sửa câu Viết
import com.hottopik.entity.exam.WritingPrompt;
// Gửi thông báo flash sang trang sau redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
// Entity file media của nguồn đề
import com.hottopik.entity.exam.MediaAsset;
// Mã trạng thái HTTP
import org.springframework.http.HttpStatus;
// Ngoại lệ trả về mã HTTP (401, 403, 404)
import org.springframework.web.server.ResponseStatusException;
// Làm việc với file
import java.nio.file.Files;
// Đường dẫn file
import java.nio.file.Path;
// Ngoại lệ đọc file
import java.io.IOException;
// Service nghiệp vụ báo lỗi (tạo báo lỗi, thông báo, nội dung câu bị báo)
import com.hottopik.service.QuestionReportService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Response HTTP (ghi file media, trả 404)
import jakarta.servlet.http.HttpServletResponse;
// Lombok sinh constructor cho các thuộc tính final
import lombok.RequiredArgsConstructor;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @GetMapping, @PostMapping, @PathVariable, @RequestParam, @ResponseBody, @ModelAttribute
import org.springframework.web.bind.annotation.*;

// Map có thể thêm phần tử
import java.util.HashMap;
// Kiểu danh sách
import java.util.List;
// Kiểu map key-value
import java.util.Map;
// Kiểu "có thể rỗng"
import java.util.Optional;

// Controller chức năng Báo lỗi câu hỏi và Thông báo:
// học viên gửi báo lỗi, xem phản hồi; Content Manager xem/sửa câu bị báo; chuông thông báo trên navbar
@Controller
// Lombok sinh constructor nhận 4 thuộc tính final bên dưới
@RequiredArgsConstructor
public class QuestionReportController { // khai báo class QuestionReportController

    // Service báo lỗi
    private final QuestionReportService reportService;
    // Service nhập đề (tìm file media)
    private final ExamImportService imports;
    // Service lịch sử sửa câu (bản trước/sau, điều chỉnh điểm)
    private final com.hottopik.service.QuestionCorrectionService corrections;
    // Service kiểm tra lượt làm bài gắn với báo lỗi (học viên có thật sự làm câu này không)
    private final com.hottopik.service.ReportAttemptService reportAttempts;

    // Tiêm service nhật ký nếu có (không bắt buộc)
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    // Service ghi audit log
    private com.hottopik.service.AdminSystemService adminSystemService;

    // ===== GỬI BÁO LỖI CÂU HỎI (AJAX) =====
    // URL: POST /api/question-reports
    // Gọi từ: modal "Báo lỗi" (fragments/report-modal.html) trên câu hỏi khi làm thi/luyện tập
    // Dữ liệu form: questionId, issueType (loại lỗi), details (mô tả 3–2000 ký tự), attemptId, attemptKind...
    // Kết quả: tạo báo lỗi trạng thái OPEN, trả JSON {success, reportId, message}; Content Manager xử lý ở tab "Xử lý Báo lỗi"
    @PostMapping("/api/question-reports") // ← gọi từ: templates/fragments/report-modal.html dòng 160, templates/practice/mini-test.html dòng 399
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> submitReport( // hàm submitReport: gửi báo lỗi (trả ResponseEntity<Map<String, Ob…)
            @RequestParam(required = false) Long questionId, // questionId = tham số query / form (không bắt buộc)
            @RequestParam(required = false) String questionCode, // questionCode = tham số query / form (không bắt buộc)
            @RequestParam(required = false) String questionSummary, // questionSummary = tham số query / form (không bắt buộc)
            @RequestParam(required = false) Long examId, // examId = tham số query / form (không bắt buộc)
            @RequestParam(required = false) String examTitle, // examTitle = tham số query / form (không bắt buộc)
            @RequestParam(required = false) Integer questionNo, // questionNo = tham số query / form (không bắt buộc)
            @RequestParam(defaultValue = "MC") String questionKind, // questionKind = tham số query / form (mặc định MC)
            @RequestParam(required = false) Long attemptId, // attemptId = tham số query / form (không bắt buộc)
            @RequestParam(required = false) String attemptKind, // attemptKind = tham số query / form (không bắt buộc)
            @RequestParam String issueType, // issueType = tham số query / form
            @RequestParam String details, // details = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)

        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> HTTP 401 kèm thông báo
        if (user == null) return ResponseEntity.status(401).body(Map.of("success", false, "message", "Vui lòng đăng nhập để báo lỗi."));
        // Id người báo lỗi
        Long userId = user.getId();
        // Họ tên người báo lỗi (lưu vào báo lỗi để Content Manager thấy)
        String name = user.getFullName();
        // Email người báo lỗi
        String email = user.getEmail();

        // Mô tả phải dài 3–2000 ký tự
        if (details == null || details.trim().length() < 3 || details.length() > 2000) {
            // Sai độ dài -> HTTP 400 kèm thông báo
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false, // tiếp chuỗi của dòng trên
                    "message", "Vui lòng mô tả chi tiết lỗi từ 3 đến 2000 ký tự để ban Quản lý nội dung kiểm tra." // tiếp chuỗi của dòng trên
            ));
        }
        // Gọi ReportAttemptService.validate(): xác nhận lượt làm bài attemptId thuộc người học và có chứa câu này
        // (chống báo lỗi khống để nhận Xu); không hợp lệ thì service ném lỗi
        reportAttempts.validate(userId, attemptId, attemptKind, questionId, questionKind, examId); // → ReportAttemptService.validate() dòng 51
        // Gọi QuestionReportService.createReport(): lưu bản chụp câu gốc, tạo báo lỗi OPEN (INSERT dbo.question_reports)
        QuestionReport report = reportService.createReport( // → QuestionReportService.createReport() dòng 90
                // Người báo lỗi và câu bị báo
                userId, name, email, questionId, questionCode, questionSummary,
                // Ngữ cảnh đề thi, loại lỗi, mô tả, loại câu (MC/WRITING) và lượt làm bài
                examId, examTitle, questionNo, issueType, details, questionKind, attemptId, attemptKind
        );

        // JSON trả về cho JS của modal
        Map<String, Object> resp = new HashMap<>();
        // Thành công
        resp.put("success", true);
        // Id báo lỗi vừa tạo
        resp.put("reportId", report.getId());
        // Thông báo cảm ơn; JS đóng modal và hiện toast
        resp.put("message", "Đã gửi báo lỗi thành công! Cảm ơn bạn đã đóng góp giúp hoàn thiện đề thi HOT TOPIK.");
        // Trả HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== CHI TIẾT PHẢN HỒI BÁO LỖI =====
    // URL: GET /bao-loi/{id} (link trong thông báo sau khi báo lỗi được xử lý)
    // Chủ báo lỗi (hoặc Content Manager/Admin) xem câu gốc và kết quả xử lý; đồng thời đánh dấu thông báo liên quan đã đọc
    // Trả về view report/detail.html
    @GetMapping("/bao-loi/{id}")
    public String viewReportDetail(@PathVariable Long id, Model model, HttpSession session) { // hàm viewReportDetail: trang báo lỗi chi tiết (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Nạp báo lỗi và kiểm tra quyền xem (hàm ownedReport() cuối file)
        QuestionReport report = ownedReport(id, user); // → QuestionReportController.ownedReport() dòng 433
        // Gọi QuestionReportService.reportedQuestion(): nội dung câu bị báo (ngữ liệu, audio, ảnh, đáp án)
        var question = reportService.reportedQuestion(report); // → QuestionReportService.reportedQuestion() dòng 326
        // Lấy thông báo của người dùng
        reportService.getUserNotifications(user.getId()).stream() // → QuestionReportService.getUserNotifications() dòng 285
                // Chỉ giữ thông báo trỏ tới báo lỗi này và chưa đọc
                .filter(n -> ("/bao-loi/" + id).equals(n.getLink()) && !n.isRead())
                // Đánh dấu đã đọc từng thông báo (QuestionReportService.markNotificationAsRead)
                .forEach(n -> reportService.markNotificationAsRead(n.getId(), user.getId())); // → QuestionReportService.markNotificationAsRead() dòng 310

        // Báo lỗi cho template (loại lỗi, mô tả, trạng thái, ghi chú xử lý)
        model.addAttribute("report", report);
        // Chỉ chủ báo lỗi mới có link quay lại đúng câu trong lượt đã nộp (ReportAttemptService.historyLink)
        if (user.getId().equals(report.getUserId())) model.addAttribute("historyQuestionUrl", reportAttempts.historyLink(report)); // → ReportAttemptService.historyLink() dòng 73
        // Nội dung câu bị báo
        model.addAttribute("question", question);
        // Báo lỗi đã xử lý xong thì hiện so sánh câu trước/sau khi sửa
        if("RESOLVED".equals(report.getStatus())) {
            // Gọi QuestionCorrectionService.byReport(): bản ghi sửa câu gắn với báo lỗi này (nếu có)
            corrections.byReport(id).ifPresent(r->{ // → QuestionCorrectionService.byReport() dòng 201
                // Câu trước khi sửa và sau khi sửa (đọc từ JSON before/after)
                model.addAttribute("beforeQuestion",corrections.read(r.getBeforeJson()));model.addAttribute("afterQuestion",corrections.read(r.getAfterJson())); // → QuestionCorrectionService.read() dòng 219
                // Các lần điều chỉnh điểm của người học do lần sửa này
                model.addAttribute("adjustments",corrections.adjustments(r.getId(),user.getId())); // → QuestionCorrectionService.adjustments() dòng 214
            });
            // Dữ liệu cũ chưa có bản ghi sửa câu: dùng 2 bản JSON lưu trực tiếp trên báo lỗi
            if(!model.containsAttribute("beforeQuestion") && report.getOriginalQuestionJson()!=null && report.getResolvedQuestionJson()!=null) {
                // Câu trước khi sửa; đổi link media "/cau-hoi-da-sua/REV/" thành "/bao-loi/{id}/" để hàm media() bên dưới phục vụ
                model.addAttribute("beforeQuestion",corrections.read(report.getOriginalQuestionJson().replace("/cau-hoi-da-sua/REV/","/bao-loi/"+id+"/"))); // → QuestionCorrectionService.read() dòng 219
                // Câu sau khi sửa, đổi link media tương tự
                model.addAttribute("afterQuestion",corrections.read(report.getResolvedQuestionJson().replace("/cau-hoi-da-sua/REV/","/bao-loi/"+id+"/"))); // → QuestionCorrectionService.read() dòng 219
            }
        }
        // Chỉ hiện đáp án khi báo lỗi đã đóng (không còn OPEN), hoặc người xem là Content Manager
        model.addAttribute("showAnswers", !"OPEN".equals(report.getStatus()) || user.isContentManager());
        // Người dùng hiện tại
        model.addAttribute("currentUser", user);
        // Tiêu đề tab có mã báo lỗi
        model.addAttribute("pageTitle", "Chi tiết phản hồi Báo lỗi #" + report.getId() + " · HOT TOPIK");
        // Trả về template src/main/resources/templates/report/detail.html
        return "report/detail"; // → templates/report/detail.html
    }

    // ===== TRANG THÔNG BÁO CỦA TÔI =====
    // URL: GET /thong-bao hoặc /notifications (link "Xem tất cả" ở chuông thông báo)
    // Lấy danh sách theo userId của phiên đăng nhập; mở danh sách KHÔNG tự đánh dấu đã đọc tất cả
    @GetMapping({"/thong-bao", "/notifications"}) // ← gọi từ: templates/fragments/navbar.html dòng 98, templates/report/correction.html dòng 19, templates/report/detail.html dòng 29
    public String viewNotifications(Model model, HttpSession session) { // hàm viewNotifications: trang Notifications (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Id người dùng
        Long userId = user.getId();

        // Gọi QuestionReportService.getUserNotifications(): mọi thông báo của người dùng, mới nhất trước
        List<UserNotification> notifications = reportService.getUserNotifications(userId); // → QuestionReportService.getUserNotifications() dòng 285
        // Danh sách thông báo cho template
        model.addAttribute("notifications", notifications);
        // Người dùng hiện tại
        model.addAttribute("currentUser", user);
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Thông báo của tôi · HOT TOPIK");
        // Trả về template src/main/resources/templates/report/notifications.html
        return "report/notifications"; // → templates/report/notifications.html
    }

    // ===== TÓM TẮT THÔNG BÁO CHO CHUÔNG NAVBAR (AJAX) =====
    // URL: GET /api/notifications/summary
    // Chuông thông báo (fragments/navbar.html) gọi định kỳ để lấy số chưa đọc + 10 thông báo mới nhất (không phải WebSocket/push)
    @GetMapping("/api/notifications/summary") // ← gọi từ: static/js/app.js dòng 23
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getNotificationsSummary(HttpSession session) { // hàm getNotificationsSummary: lấy Notifications tóm tắt (trả ResponseEntity<Map<String, Ob…)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> HTTP 401 không có body
        if (user == null) return ResponseEntity.status(401).build();
        // Id người dùng
        Long userId = user.getId();

        // Gọi QuestionReportService.getUnreadNotificationCount(): số thông báo chưa đọc (số đỏ trên chuông)
        long unread = reportService.getUnreadNotificationCount(userId); // → QuestionReportService.getUnreadNotificationCount() dòng 301
        // Gọi QuestionReportService.getTopUserNotifications(): 10 thông báo mới nhất cho menu thả xuống
        List<UserNotification> top = reportService.getTopUserNotifications(userId); // → QuestionReportService.getTopUserNotifications() dòng 293

        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Số chưa đọc
        resp.put("unreadCount", unread);
        // Danh sách thông báo
        resp.put("notifications", top);
        // Trả HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== ĐÁNH DẤU 1 THÔNG BÁO ĐÃ ĐỌC (AJAX) =====
    // URL: POST /api/notifications/{id}/read (bấm vào 1 thông báo trong chuông)
    @PostMapping("/api/notifications/{id}/read")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> markAsRead(@PathVariable Long id, HttpSession session) { // hàm markAsRead: mark As Read (trả ResponseEntity<Map<String, Ob…)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> HTTP 401
        if (user == null) return ResponseEntity.status(401).build();
        // Id người dùng (service chỉ cho đánh dấu thông báo của chính người này)
        Long userId = user.getId();
        // Gọi QuestionReportService.markNotificationAsRead(): UPDATE is_read = 1
        reportService.markNotificationAsRead(id, userId); // → QuestionReportService.markNotificationAsRead() dòng 310
        // Trả {success: true}
        return ResponseEntity.ok(Map.of("success", true));
    }

    // ===== FRAGMENT "XEM CÂU HỎI LIÊN QUAN" CHO CONTENT MANAGER =====
    // URL: GET /content/reports/{id}/question
    // Trả fragment HTML "content" trong report/question.html (không phải trang đầy đủ) để modal nhúng đúng ngữ liệu/audio/ảnh/đáp án
    @GetMapping("/content/reports/{id}/question")
    public String contentQuestion(@PathVariable Long id, Model model, HttpSession session) { // hàm contentQuestion: câu hỏi nội dung (trả String)
        // Nạp báo lỗi và kiểm tra quyền
        QuestionReport report = ownedReport(id, AuthHelper.getLoggedInUser(session)); // → QuestionReportController.ownedReport() dòng 433 → AuthHelper.getLoggedInUser() dòng 16
        // Nội dung câu bị báo
        model.addAttribute("question", reportService.reportedQuestion(report)); // → QuestionReportService.reportedQuestion() dòng 326
        // Báo lỗi
        model.addAttribute("report", report);
        // Content Manager luôn thấy đáp án
        model.addAttribute("showAnswers", true);
        // Trả về fragment th:fragment="content" trong templates/report/question.html
        return "report/question :: content";
    }

    // ===== MỞ FORM SỬA CÂU BỊ BÁO LỖI =====
    // URL: GET /content/reports/{id}/edit (nút "Sửa câu" ở tab Xử lý Báo lỗi)
    // Câu trắc nghiệm: chuyển sang Ngân hàng câu hỏi, tự mở đúng câu kèm reportId
    // Câu Viết: mở form riêng report/edit-writing.html
    @GetMapping("/content/reports/{id}/edit") // ← gọi từ: templates/content/dashboard.html dòng 498, templates/content/dashboard.html dòng 499
    public String editQuestion(@PathVariable Long id, Model model, HttpSession session, RedirectAttributes flash) { // hàm editQuestion: sửa câu hỏi (trả String)
        // Lấy người dùng, bắt buộc là Content Manager (hàm contentEditor() bên dưới)
        UserDTO user = contentEditor(session); // → QuestionReportController.contentEditor() dòng 380
        // Nạp báo lỗi và kiểm tra quyền
        QuestionReport report = ownedReport(id, user); // → QuestionReportController.ownedReport() dòng 433
        // Báo lỗi đã đóng hoặc câu gốc không còn -> không sửa được
        if (!"OPEN".equals(report.getStatus()) || reportService.reportedQuestion(report) == null) { // → QuestionReportService.reportedQuestion() dòng 326
            // Thông báo lỗi
            flash.addFlashAttribute("flashError", "Báo lỗi đã xử lý hoặc không còn liên kết câu hỏi gốc để sửa.");
            // Quay về tab Xử lý Báo lỗi của cổng Content
            return "redirect:/content?tab=reports"; // → ContentPortalController.dashboard() dòng 137
        }
        // Câu trắc nghiệm (không phải Viết)
        if (!reportService.isWriting(report)) { // → QuestionReportService.isWriting() dòng 358
            // Mở Ngân hàng câu hỏi: questions.html tự mở modal câu openQuestionId và gắn reportId vào form sửa
            return "redirect:/content/questions?openQuestionId=" + report.getQuestionId() + "&reportId=" + id; // → ContentExamController.questions() dòng 1696
        }
        // Báo lỗi cho form sửa câu Viết
        model.addAttribute("report", report);
        // Nếu chưa có dữ liệu form (lần đầu mở, không phải quay lại sau lỗi) thì nạp câu Viết cần sửa
        if (!model.containsAttribute("writing")) model.addAttribute("writing", reportService.writingToEdit(report)); // → QuestionReportService.writingToEdit() dòng 366
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Sửa câu hỏi báo lỗi · HOT TOPIK");
        // Trả về template src/main/resources/templates/report/edit-writing.html
        return "report/edit-writing"; // → templates/report/edit-writing.html
    }

    // ===== LƯU CÂU VIẾT ĐÃ SỬA & ĐÓNG BÁO LỖI =====
    // URL: POST /content/reports/{id}/writing (form ở report/edit-writing.html)
    // Lưu câu Viết, đóng báo lỗi, cộng +5 Xu cho người báo và gửi thông báo
    @PostMapping("/content/reports/{id}/writing") // ← gọi từ: templates/report/edit-writing.html dòng 29
    public String saveWriting(@PathVariable Long id, @ModelAttribute("writing") WritingPrompt form, // hàm saveWriting: lưu bài viết (trả String)
                              @RequestParam String resolutionNote, HttpSession session, RedirectAttributes flash) { // resolutionNote = tham số query / form
        // Bắt buộc là Content Manager
        UserDTO user = contentEditor(session); // → QuestionReportController.contentEditor() dòng 380
        // Nạp báo lỗi và kiểm tra quyền
        QuestionReport report = ownedReport(id, user); // → QuestionReportController.ownedReport() dòng 433
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi QuestionReportService.updateWritingAndResolve(): cập nhật dbo.writing_prompts, đóng báo lỗi, thưởng Xu, gửi thông báo
            reportService.updateWritingAndResolve(id, form, resolutionNote, user.getFullName()); // → QuestionReportService.updateWritingAndResolve() dòng 377
            // Có service nhật ký thì ghi lại
            if (adminSystemService != null) {
                // Báo lỗi có gắn câu hỏi
                if (report.getQuestionId() != null) {
                    // Mã câu để hiển thị trong nhật ký; không có mã thì dùng "ID #<id>"
                    String qCode = report.getQuestionCode() != null ? report.getQuestionCode() : ("ID #" + report.getQuestionId());
                    // Đường dẫn mở lại câu Viết trong Ngân hàng câu hỏi (lọc theo mã + tự mở modal openWritingId)
                    String qUrl = "/content/questions?"
                            // Có mã câu thì thêm tham số tìm kiếm q=<mã> (mã hóa URL)
                            + (report.getQuestionCode() != null
                                ? "q=" + java.net.URLEncoder.encode(report.getQuestionCode(), java.nio.charset.StandardCharsets.UTF_8) + "&" // tiếp biểu thức của dòng trên
                                : "") // tiếp biểu thức của dòng trên
                            // Id câu Viết để questions.html tự mở
                            + "openWritingId=" + report.getQuestionId();
                    // Ghi nhật ký "Sửa câu Viết"
                    adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                            user.getFullName(), // gọi user.getFullName()
                            user.getRole(), // gọi user.getRole()
                            "UPDATE_WRITING_QUESTION", // tiếp chuỗi của dòng trên
                            "QUESTION", // tiếp chuỗi của dòng trên
                            "Sửa câu Viết " + qCode + " theo báo lỗi #" + id, // tiếp chuỗi của dòng trên
                            "127.0.0.1", // tiếp chuỗi của dòng trên
                            qUrl // tiếp câu lệnh của dòng trên
                    );
                }
                // Ghi nhật ký "Giải quyết báo lỗi"
                adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                        user.getFullName(), // gọi user.getFullName()
                        user.getRole(), // gọi user.getRole()
                        "RESOLVE_CONTENT_REPORT", // tiếp chuỗi của dòng trên
                        "CONTENT_REPORT", // tiếp chuỗi của dòng trên
                        "Đã sửa câu Viết và giải quyết báo lỗi #" + id + " (+5 Xu cho học viên)", // tiếp chuỗi của dòng trên
                        "127.0.0.1", // tiếp chuỗi của dòng trên
                        "/content?tab=reports&reportId=" + id // tiếp chuỗi của dòng trên
                );
            }
            // Thông báo thành công
            flash.addFlashAttribute("flashOk", "Đã lưu câu hỏi, xử lý báo lỗi và gửi thông báo cho người học.");
            // Quay về tab Xử lý Báo lỗi
            return "redirect:/content?tab=reports"; // → ContentPortalController.dashboard() dòng 137
        } catch (IllegalArgumentException ex) { // nếu gặp lỗi IllegalArgumentException
            // Dữ liệu không hợp lệ -> báo lỗi
            flash.addFlashAttribute("error", ex.getMessage());
            // Giữ lại dữ liệu đã nhập để form không bị trống khi mở lại
            flash.addFlashAttribute("writing", form);
            // Mở lại form sửa (editQuestion())
            return "redirect:/content/reports/" + id + "/edit";
        }
    }

    // Hàm phụ: lấy người dùng và bắt buộc là Content Manager
    // [Luồng] Gọi từ: QuestionReportController.editQuestion() dòng 290, QuestionReportController.saveWriting() dòng 322
    private UserDTO contentEditor(HttpSession session) {
        // Lấy người dùng từ session
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> HTTP 401
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        // Không phải Content Manager -> HTTP 403
        if (!user.isContentManager()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        // Hợp lệ
        return user;
    }

    // ===== FILE MEDIA CỦA CÂU BỊ BÁO LỖI =====
    // URL: GET /bao-loi/{id}/media/{filename}
    // Kiểm tra quyền trước, chỉ trả file thật sự gắn với câu này (bản hiện tại hoặc bản gốc lúc báo lỗi);
    // không cho dùng URL này để đọc tùy ý file trong kho
    @GetMapping("/bao-loi/{id}/media/{filename:.+}")
    public void media(@PathVariable Long id, @PathVariable String filename, // id = báo lỗi, filename = tên file media
                      @RequestHeader(value = "Range", required = false) String range, // range = header Range (tua audio), không bắt buộc
                      HttpSession session, HttpServletResponse response) throws IOException { // session = phiên đăng nhập; response = nơi ghi file
        // Nạp báo lỗi và kiểm tra quyền
        QuestionReport report = ownedReport(id, AuthHelper.getLoggedInUser(session)); // → QuestionReportController.ownedReport() dòng 433 → AuthHelper.getLoggedInUser() dòng 16
        // Nội dung câu bị báo (phiên bản hiện tại)
        var q = reportService.reportedQuestion(report); // → QuestionReportService.reportedQuestion() dòng 326
        // Không có câu hoặc câu không thuộc nguồn đề -> 404
        if (q == null || q.sourceId() == null) { response.sendError(HttpServletResponse.SC_NOT_FOUND); return; } // HTTP 404
        // Phần đuôi URL cần khớp: "/" + tên file đã mã hóa URL
        String suffix = "/" + org.springframework.web.util.UriUtils.encodePathSegment(filename, java.nio.charset.StandardCharsets.UTF_8);
        // Bản câu gốc lúc báo lỗi (đọc từ original_question_json), có thể null
        var before = report.getOriginalQuestionJson()==null ? null : corrections.read(report.getOriginalQuestionJson()); // → QuestionCorrectionService.read() dòng 219
        // File có thuộc bản gốc không: so với ảnh đề, audio, ảnh các phương án
        boolean originalAllowed = before!=null && java.util.stream.Stream.concat(java.util.stream.Stream.of(before.image(),before.audio()),before.options().stream().map(com.hottopik.service.exam.LearnerExamService.Choice::image)).anyMatch(url->url!=null&&url.endsWith(suffix));
        // File được phép nếu thuộc bản gốc HOẶC thuộc bản hiện tại (ảnh đề, audio, ảnh phương án)
        boolean allowed = originalAllowed || java.util.stream.Stream.concat(java.util.stream.Stream.of(q.image(), q.audio()),
                        q.options().stream().map(com.hottopik.service.exam.LearnerExamService.Choice::image)) // tiếp câu lệnh của dòng trên
                .anyMatch(url -> url != null && url.endsWith(suffix)); // có phần tử thoả điều kiện?
        // Không thuộc câu này -> 404
        if (!allowed) { response.sendError(HttpServletResponse.SC_NOT_FOUND); return; } // HTTP 404
        // Gọi ExamImportService.findMedia(): tìm bản ghi media theo nguồn đề + tên file
        Optional<MediaAsset> asset = imports.findMedia(q.sourceId(), filename); // → ExamImportService.findMedia() dòng 3662
        // Không có bản ghi -> 404
        if (asset.isEmpty()) { response.sendError(HttpServletResponse.SC_NOT_FOUND); return; } // HTTP 404
        // Đường dẫn file trên đĩa
        Path path = imports.mediaPath(asset.get()); // → ExamImportService.mediaPath() dòng 3715
        // File không tồn tại -> 404
        if (!Files.exists(path)) { response.sendError(HttpServletResponse.SC_NOT_FOUND); return; } // HTTP 404
        // Gọi MediaResponses.play(): ghi file ra response với Content-Type theo đuôi file (không kèm charset), hỗ trợ Range để tua audio
        com.hottopik.service.exam.MediaResponses.play(path, filename, asset.get().getKind(), range, response);
    }

    // Hàm phụ: nạp báo lỗi và kiểm tra quyền xem
    // Chặn khách và báo lỗi của học viên khác; Content Manager được đọc để xử lý.
    // Không tìm thấy hoặc không có quyền đều trả 404 (không lộ việc báo lỗi có tồn tại)
    // [Luồng] Gọi từ: QuestionReportController.viewReportDetail() dòng 152, QuestionReportController.contentQuestion() dòng 272, QuestionReportController.editQuestion() dòng 292, QuestionReportController.saveWriting() dòng 324, QuestionReportController.media() dòng 400
    private QuestionReport ownedReport(Long id, UserDTO user) {
        // Chưa đăng nhập -> HTTP 401
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        // Gọi QuestionReportService.getReportById() rồi lọc: là chủ báo lỗi, hoặc Content Manager, hoặc Admin
        return reportService.getReportById(id).filter(r -> user.getId().equals(r.getUserId()) // → QuestionReportService.getReportById() dòng 176
                || user.isContentManager()) // tiếp biểu thức của dòng trên
                // Không thỏa -> HTTP 404
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
