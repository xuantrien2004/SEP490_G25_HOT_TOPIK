// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// Enum trạng thái câu hỏi (ACTIVE = đang dùng)
import com.hottopik.entity.exam.QuestionStatus;
// Entity đề Viết (bảng dbo.writing_prompts): câu số 51..54, đề bài, biểu đồ, đáp án mẫu
import com.hottopik.entity.exam.WritingPrompt;
// Repository truy vấn bảng dbo.writing_prompts
import com.hottopik.repository.exam.WritingPromptRepository;
// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// DTO bài viết đã nộp (dbo.writing_submissions)
import com.hottopik.dto.WritingSubmissionDTO;
// Kiểu 1 cột biểu đồ trong bài viết (import giữ lại, chưa dùng)
import com.hottopik.dto.WritingSubmissionDTO.ChartItem;
// Service người dùng
import com.hottopik.service.UserService;
// Service bài viết: lưu nháp, nộp, chấm AI, gửi giáo viên, hỏi đáp, đánh giá, khiếu nại
import com.hottopik.service.WritingSubmissionService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @GetMapping, @PostMapping, @RequestParam, @PathVariable
import org.springframework.web.bind.annotation.*;
// Gửi thông báo flash sang trang sau redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// List, Map, ArrayList, Random...
import java.util.*;

// Controller Luyện Viết TOPIK II câu 51–54 của học viên:
// làm bài trên giấy ô Wonkwanji, tự lưu nháp, nộp bài, chấm AI, gửi giáo viên chấm, xem phản hồi, hỏi đáp, đánh giá, khiếu nại
@Controller
public class WritingController { // khai báo class WritingController

    // Service bài viết
    private final WritingSubmissionService writingSubmissionService;
    // Service người dùng
    private final UserService userService;
    // Repository đề Viết
    private final WritingPromptRepository writingPromptRepository;
    // Service hạn mức: số lượt chấm AI / gửi giáo viên còn lại
    private final com.hottopik.service.LearnerQuotaService quotaService;
    // Service nhập đề: tìm file ảnh biểu đồ của câu 53
    @Autowired private com.hottopik.service.exam.ExamImportService imports;
    // Service Xu (không bắt buộc): đồng bộ số dư Xu trong session sau khi nộp
    @Autowired(required = false) private com.hottopik.service.CoinService coinService;

    // Constructor: Spring truyền các service/repository vào
    // [Luồng] Constructor: Spring tự tạo bean WritingController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired
    public WritingController(WritingSubmissionService writingSubmissionService, // constructor WritingController
                             UserService userService, // userService = service người dùng
                             WritingPromptRepository writingPromptRepository, // writingPromptRepository = repo bài viết Prompt
                             com.hottopik.service.LearnerQuotaService quotaService) { // quotaService = service hạn mức
        // Gán service bài viết
        this.writingSubmissionService = writingSubmissionService;
        // Gán service người dùng
        this.userService = userService;
        // Gán repository đề Viết
        this.writingPromptRepository = writingPromptRepository;
        // Gán service hạn mức
        this.quotaService = quotaService;
    }

    // ===== TRANG LUYỆN VIẾT =====
    // URL: GET /writing?question=51..54&promptId=&random=&newAttempt=&resume= (menu Luyện tập -> Viết)
    // Lấy đề Viết ACTIVE theo số câu; ưu tiên promptId hợp lệ, sau đó ngẫu nhiên (random) hoặc đề mới nhất.
    // Câu 53, 54 chỉ dành cho VIP. Không có đề thì template chỉ hiện cảnh báo.
    // Trả về view writing/index.html
    @GetMapping("/writing") // ← gọi từ: templates/fragments/writing-form.html dòng 24, templates/practice/prepare.html dòng 322, templates/practice/prepare.html dòng 323, templates/writing/feedback.html dòng 131 … (+6)
    public String writing(@RequestParam(value = "question", defaultValue = "51") int question, // hàm writing: bài viết (trả String)
                          @RequestParam(value = "promptId", required = false) Long promptId, // promptId = tham số query / form (không bắt buộc)
                          @RequestParam(value = "random", required = false, defaultValue = "false") boolean random, // random = tham số query / form (mặc định false)
                          @RequestParam(value = "newAttempt", required = false, defaultValue = "false") boolean newAttempt, // newAttempt = tham số query / form (mặc định false)
                          @RequestParam(value = "resume", required = false, defaultValue = "false") boolean resume, // resume = tham số query / form (mặc định false)
                          Model model, // model = dữ liệu đưa sang view
                          HttpSession session, // session = phiên đăng nhập (session)
                          RedirectAttributes flash) { // flash = thông báo flash qua redirect

        // Lấy người dùng đang đăng nhập (khách xem được câu 51, 52)
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16

        // Chặn người dùng Free truy cập câu 53, 54
        if ((question == 53 || question == 54) && (currentUser == null || !currentUser.isVip())) {
            // Thông báo cần nâng cấp VIP
            flash.addFlashAttribute("errorMessage", "Luyện viết câu " + question + " là quyền lợi dành riêng cho học viên VIP. Vui lòng nâng cấp VIP để trải nghiệm!");
            // Chuyển về câu 51
            return "redirect:/writing?question=51"; // → WritingController.writing() dòng 79
        }

        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Cờ VIP (hiện/ẩn nút "Gửi Giáo viên chấm")
        model.addAttribute("isVip", currentUser != null && currentUser.isVip());
        // Gọi LearnerQuotaService.getAiWritingQuota(): số lượt chấm AI còn lại cho câu này
        model.addAttribute("aiWritingQuota", quotaService.getAiWritingQuota(currentUser, question)); // → LearnerQuotaService.getAiWritingQuota() dòng 187
        // Gọi LearnerQuotaService.getTeacherReviewQuota(): số lượt gửi giáo viên còn lại
        model.addAttribute("teacherReviewQuota", quotaService.getTeacherReviewQuota(currentUser)); // → LearnerQuotaService.getTeacherReviewQuota() dòng 241
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Luyện Viết TOPIK II · Câu " + question);
        // Mục navbar đang sáng
        model.addAttribute("activePage", "writing");
        // Số câu đang luyện
        model.addAttribute("currentQuestion", question);

        // Lấy đề từ ngân hàng câu hỏi do Content Manager tạo
        // Truy vấn dbo.writing_prompts: câu số question, trạng thái ACTIVE, mới nhất trước
        List<WritingPrompt> bankPrompts = writingPromptRepository.findByNoAndStatusOrderByIdDesc(question, QuestionStatus.ACTIVE); // → WritingPromptRepository.findByNoAndStatusOrderByIdDesc() dòng 19
        // Đề sẽ hiển thị
        WritingPrompt currentPrompt = null;
        // Có đề trong ngân hàng
        if (!bankPrompts.isEmpty()) {
            // Có chỉ định promptId -> tìm đúng đề đó trong danh sách
            if (promptId != null) {
                currentPrompt = bankPrompts.stream().filter(p -> p.getId().equals(promptId)).findFirst().orElse(null); // cập nhật currentPrompt
            }
            // Chưa chọn được đề
            if (currentPrompt == null) {
                // Yêu cầu đề ngẫu nhiên và có hơn 1 đề -> chọn ngẫu nhiên
                if (random && bankPrompts.size() > 1) {
                    currentPrompt = bankPrompts.get(new Random().nextInt(bankPrompts.size())); // cập nhật currentPrompt
                } else { // trường hợp còn lại
                    // Ngược lại -> đề mới nhất
                    currentPrompt = bankPrompts.get(0);
                }
            }
        }
        // Danh sách đề (để chuyển đề)
        model.addAttribute("bankPrompts", bankPrompts);
        // Đề đang làm
        model.addAttribute("currentPrompt", currentPrompt);
        // Đề có dữ liệu biểu đồ dạng JSON (câu 53) -> đổi thành danh sách {label, value} để vẽ
        if(currentPrompt!=null && currentPrompt.getChartJson()!=null && !currentPrompt.getChartJson().isBlank()) {
            try { // bắt lỗi cho khối lệnh bên dưới
                // Đọc chuỗi JSON thành cây (Jackson ObjectMapper)
                var rows = new com.fasterxml.jackson.databind.ObjectMapper().readTree(currentPrompt.getChartJson());
                // Danh sách dòng biểu đồ
                List<Map<String,String>> chartRows=new ArrayList<>();
                // Mỗi dòng có thể là mảng [nhãn, giá trị] hoặc đối tượng {label, value} -> chuẩn hóa về {label, value}
                for(var row:rows)chartRows.add(Map.of("label",row.isArray()?row.path(0).asText():row.path("label").asText(),"value",row.isArray()?row.path(1).asText():row.path("value").asText()));
                // Dữ liệu biểu đồ cho template
                model.addAttribute("writingChart",chartRows);
            }
            // JSON lỗi -> không vẽ biểu đồ
            catch(Exception ex){model.addAttribute("writingChart",null);}
        }

        // Số bài người dùng đã nộp / đã được chấm
        // Email người dùng (biến giữ lại, chưa dùng)
        String email = currentUser != null ? currentUser.getEmail() : "learner@hottopik.com";
        // Gọi WritingSubmissionService.getSubmissionsByLearner(): mọi bài của người dùng (khách = rỗng)
        List<WritingSubmissionDTO> mySubs = currentUser == null ? List.of() : writingSubmissionService.getSubmissionsByLearner(currentUser.getId()); // → WritingSubmissionService.getSubmissionsByLearner() dòng 79
        // Đếm bài có trạng thái "graded" (đã chấm)
        long gradedCount = mySubs.stream().filter(s -> "graded".equalsIgnoreCase(s.getStatus())).count();
        // Tổng số bài
        model.addAttribute("mySubmissionsCount", mySubs.size());
        // Số bài đã chấm
        model.addAttribute("myGradedCount", gradedCount);

        // Nạp bản nháp của đề này (nếu có) để học viên viết tiếp
        // Chỉ nạp khi đã đăng nhập, có đề, không yêu cầu làm mới và không phải đề ngẫu nhiên
        if (currentUser != null && currentPrompt != null && !newAttempt && !random) {
            // Gọi WritingSubmissionService.getDraft(): bản nháp (status = draft) của người dùng cho đề này
            WritingSubmissionDTO draft = writingSubmissionService.getDraft(currentUser.getId(), question, currentPrompt.getId()); // → WritingSubmissionService.getDraft() dòng 651
            // Có bản nháp
            if (draft != null) {
                // Nội dung đã viết
                model.addAttribute("draftAnswer", draft.getStudentAnswer());
                // Id bản nháp
                model.addAttribute("draftId", draft.getId());
                // Số giây đã làm (đồng hồ chạy tiếp từ đây)
                model.addAttribute("draftDuration", draft.getDurationSeconds() != null ? draft.getDurationSeconds() : 0);
            }
        }

        // Trả về template src/main/resources/templates/writing/index.html
        return "writing/index"; // → templates/writing/index.html
    }

    // ===== TỰ LƯU NHÁP BÀI VIẾT (AJAX) =====
    // URL: POST /writing/draft (static/js/writing-form.js gọi mỗi 15 giây, hoặc navigator.sendBeacon khi đóng tab)
    // Form: promptId, answer (câu 51–52 phân cách ㉠ ... \n ㉡ ...), durationSeconds
    // Trả JSON {"id", "status": "draft", "durationSeconds"}; client hiện "Đã lưu nháp lúc HH:mm:ss"
    @PostMapping("/writing/draft") // ← gọi từ: templates/writing/index.html dòng 369
    // Trả JSON
    @org.springframework.web.bind.annotation.ResponseBody
    public org.springframework.http.ResponseEntity<?> saveDraft( // hàm saveDraft: lưu Draft (trả org.springframework.http.Resp…)
            @RequestParam Long promptId, // promptId = tham số query / form
            @RequestParam(defaultValue = "") String answer, // answer = tham số query / form (mặc định )
            @RequestParam(required = false, defaultValue = "0") int durationSeconds, // durationSeconds = tham số query / form (mặc định 0)
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> HTTP 401
        if (user == null) return org.springframework.http.ResponseEntity.status(401).build();
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi WritingSubmissionService.saveDraft(): INSERT/UPDATE bản nháp trong dbo.writing_submissions
            WritingSubmissionDTO draft = writingSubmissionService.saveDraft(user, promptId, answer, durationSeconds); // → WritingSubmissionService.saveDraft() dòng 588
            // Service bỏ qua (vd bài đã nộp, nội dung rỗng) -> báo "ignored"
            if (draft == null) {
                return org.springframework.http.ResponseEntity.ok(Map.of("status", "ignored")); // HTTP 200 kèm dữ liệu
            }
            // HTTP 200 kèm id bản nháp và số giây
            return org.springframework.http.ResponseEntity.ok(Map.of("id", draft.getId(), "status", "draft", "durationSeconds", durationSeconds));
        } catch (Exception ex) { // nếu gặp lỗi Exception
            // Lỗi -> HTTP 400 kèm thông báo
            return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    // ===== CHI TIẾT BÀI LUYỆN VIẾT ĐÃ NỘP (CHƯA GỬI GIÁO VIÊN) =====
    // URL: GET /writing/history?id=... (sau khi nộp bài tự luyện, hoặc từ lịch sử luyện tập)
    // Bài đã gửi giáo viên thì chuyển sang trang phản hồi /writing/feedback
    @GetMapping("/writing/history") // ← gọi từ: templates/practice/prepare.html dòng 328, templates/practice/prepare.html dòng 329
    public String history(@RequestParam String id, Model model, HttpSession session, // hàm history: lịch sử (trả String)
                          RedirectAttributes flash) { // flash = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Gọi WritingSubmissionService.owned(): bài id phải thuộc người dùng, không thì service ném lỗi
        WritingSubmissionDTO sub = writingSubmissionService.owned(id, user.getId()); // → WritingSubmissionService.owned() dòng 99
        // Nếu bài đã được gửi GV → chuyển sang trang feedback
        if (!"submitted".equalsIgnoreCase(sub.getStatus()) && !"draft".equalsIgnoreCase(sub.getStatus())) {
            return "redirect:/writing/feedback?id=" + id; // chuyển hướng về /writing/feedback?id= → WritingController.feedback() dòng 254
        }
        // Người dùng hiện tại
        model.addAttribute("currentUser", user);
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Chi tiết bài luyện Viết · HOT TOPIK");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "practice");
        // Bài viết
        model.addAttribute("sub", sub);
        // Gọi WritingSubmissionService.hasAnswer(): bài có nội dung thì mới hiện nút gửi giáo viên
        model.addAttribute("canSendTeacher", WritingSubmissionService.hasAnswer(sub.getQuestionNo(), sub.getStudentAnswer())); // → WritingSubmissionService.hasAnswer() dòng 378
        // Trả về template src/main/resources/templates/writing/history.html
        return "writing/history"; // → templates/writing/history.html
    }

    // ===== BÀI VIẾT GỬI GIÁO VIÊN & PHẢN HỒI =====
    // URL: GET /writing/feedback?id=&page= (hoặc /bai-cham, /mentor-reviews)
    // Danh sách bài đã gửi giáo viên (chờ chấm / đang chấm / đã chấm / khiếu nại), gom theo lượt thi, 10 nhóm/trang;
    // bên phải hiện chi tiết bài đang chọn
    @GetMapping({"/writing/feedback", "/mentor-reviews", "/bai-cham"}) // ← gọi từ: templates/exam/result.html dòng 618, templates/fragments/navbar.html dòng 41, templates/practice/prepare.html dòng 333, templates/practice/prepare.html dòng 334 … (+8)
    public String feedback(@RequestParam(value = "id", required = false) String id, // hàm feedback: nhận xét (trả String)
                           @RequestParam(value = "page", required = false) Integer page, // page = tham số query / form (không bắt buộc)
                           Model model, // model = dữ liệu đưa sang view
                           HttpSession session) { // session = phiên đăng nhập (session)

        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (currentUser == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Chỉ hiện bài đã gửi GV (waiting/claimed/graded/appeal), mới nhất trước
        // Giữ bài khác "submitted" (hoặc "submitted" nhưng bị giáo viên trả lại có lý do), và bỏ bản nháp
        List<WritingSubmissionDTO> allSubs = writingSubmissionService.getSubmissionsByLearner(currentUser.getId()).stream() // → WritingSubmissionService.getSubmissionsByLearner() dòng 79
                .filter(s -> (!"submitted".equalsIgnoreCase(s.getStatus()) || (s.getRejectReason() != null && !s.getRejectReason().isBlank())) && !"draft".equalsIgnoreCase(s.getStatus())).toList(); // lọc phần tử

        // Gom theo examAttemptId (null = luyện tập riêng lẻ)
        // Khóa: "exam-<attemptId>" (các câu cùng 1 lượt thi) hoặc "solo-<id bài>"; giá trị: danh sách câu
        java.util.LinkedHashMap<String, List<WritingSubmissionDTO>> grouped = new java.util.LinkedHashMap<>();
        // Duyệt từng bài
        for (WritingSubmissionDTO s : allSubs) {
            // Tạo khóa nhóm
            String key = s.getExamAttemptId() != null ? "exam-" + s.getExamAttemptId() : "solo-" + s.getId();
            // Thêm bài vào nhóm (tạo nhóm nếu chưa có)
            grouped.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(s);
        }
        // Chuyển map thành danh sách nhóm để phân trang
        List<java.util.Map.Entry<String, List<WritingSubmissionDTO>>> groups = new java.util.ArrayList<>(grouped.entrySet());

        // Phân trang: 10 nhóm mỗi trang
        int pageSize = 10;
        // Tổng số trang (ít nhất 1)
        int totalPages = Math.max(1, (int) Math.ceil((double) groups.size() / pageSize));

        // Bài đang chọn để xem chi tiết
        WritingSubmissionDTO currentSub = null;
        // Có truyền id
        if (id != null && !id.trim().isEmpty()) {
            // Bài phải thuộc người dùng
            currentSub = writingSubmissionService.owned(id, currentUser.getId()); // → WritingSubmissionService.owned() dòng 99
            // Bài chưa gửi giáo viên (submitted không bị trả lại) hoặc là nháp -> sang trang chi tiết bài luyện
            if (("submitted".equalsIgnoreCase(currentSub.getStatus()) && (currentSub.getRejectReason() == null || currentSub.getRejectReason().isBlank())) || "draft".equalsIgnoreCase(currentSub.getStatus())) {
                return "redirect:/writing/history?id=" + id; // chuyển hướng về /writing/history?id= → WritingController.history() dòng 223
            }
        }

        // Tự động xác định trang hiển thị
        int resolvedPage = 0;
        // Có truyền page -> kẹp trong khoảng [0, totalPages-1]
        if (page != null) {
            resolvedPage = Math.max(0, Math.min(page, totalPages - 1)); // cập nhật resolvedPage
        // Không truyền page nhưng có bài đang chọn -> tìm trang chứa bài đó
        } else if (currentSub != null) {
            // Id bài cần tìm
            final String targetId = currentSub.getId();
            // Duyệt từng nhóm
            for (int i = 0; i < groups.size(); i++) {
                // Nhóm i có chứa bài cần tìm
                if (groups.get(i).getValue().stream().anyMatch(s -> s.getId().equals(targetId))) {
                    // Trang = chỉ số nhóm / số nhóm mỗi trang
                    resolvedPage = i / pageSize;
                    // Dừng tìm
                    break;
                }
            }
        }

        // Các nhóm thuộc trang đang xem
        List<java.util.Map.Entry<String, List<WritingSubmissionDTO>>> pageGroups =
                groups.subList(resolvedPage * pageSize, Math.min((resolvedPage + 1) * pageSize, groups.size())); // gọi groups.subList()

        // Nếu chưa chọn bài (ví dụ bấm số trang phân trang), mặc định chọn bài đầu tiên của trang hiện tại
        if (currentSub == null) {
            // Trang có nhóm và nhóm đầu có bài -> chọn bài đầu
            if (!pageGroups.isEmpty() && !pageGroups.get(0).getValue().isEmpty()) {
                currentSub = pageGroups.get(0).getValue().get(0); // cập nhật currentSub
            // Ngược lại -> bài đầu tiên của toàn danh sách
            } else if (!allSubs.isEmpty()) {
                currentSub = allSubs.get(0); // cập nhật currentSub
            }
        }

        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Bài viết gửi Giáo viên · HOT TOPIK");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "mentor-reviews");
        // Mọi bài đã gửi
        model.addAttribute("mySubmissions", allSubs);
        // Các nhóm của trang hiện tại (cột trái)
        model.addAttribute("groupedSubs", pageGroups);
        // Bài đang xem chi tiết (cột phải)
        model.addAttribute("sub", currentSub);
        // Trang hiện tại
        model.addAttribute("currentPage", resolvedPage);
        // Tổng số trang
        model.addAttribute("totalPages", totalPages);
        // Bài có nội dung thì được gửi lại giáo viên
        model.addAttribute("canSendTeacher", currentSub != null && WritingSubmissionService.hasAnswer(currentSub.getQuestionNo(), currentSub.getStudentAnswer())); // → WritingSubmissionService.hasAnswer() dòng 378

        // Trả về template src/main/resources/templates/writing/feedback.html
        return "writing/feedback"; // → templates/writing/feedback.html
    }


    // ===== ẢNH BIỂU ĐỒ CỦA ĐỀ VIẾT =====
    // URL: GET /writing/prompt/{id}/chart (thẻ <img> câu 53 ở writing/index.html); cần đăng nhập, đề phải ACTIVE
    @GetMapping("/writing/prompt/{id}/chart")
    public org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> promptChart(@PathVariable Long id,HttpSession session) throws java.io.IOException { // hàm promptChart: prompt Chart (trả org.springframework.http.Resp…)
        // Chưa đăng nhập -> HTTP 401
        if(AuthHelper.getLoggedInUser(session)==null)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED); // → AuthHelper.getLoggedInUser() dòng 16
        // Tìm đề id đang ACTIVE; không có -> HTTP 404
        var p=writingPromptRepository.findById(id).filter(w->w.getStatus()==QuestionStatus.ACTIVE).orElseThrow(()->new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND));
        // Trả file ảnh (hàm chart(WritingPrompt) bên dưới)
        return chart(p); // → WritingController.chart() dòng 383
    }
    // ===== ẢNH BIỂU ĐỒ ĐÃ LƯU KÈM BÀI NỘP =====
    // URL: GET /writing/submission/{id}/chart (trang phản hồi của học viên và trang chấm của giáo viên)
    // Giáo viên xem được mọi bài; học viên chỉ xem bài của mình
    @GetMapping("/writing/submission/{id}/chart")
    public org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> submissionChart(@PathVariable String id,HttpSession session) throws java.io.IOException { // hàm submissionChart: submission Chart (trả org.springframework.http.Resp…)
        // Lấy người dùng; chưa đăng nhập -> HTTP 401
        UserDTO user=AuthHelper.getLoggedInUser(session);if(user==null)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED); // → AuthHelper.getLoggedInUser() dòng 16
        // Giáo viên: đọc bài bất kỳ (getById); học viên: chỉ bài của mình (owned)
        var sub=user.isMentor()?writingSubmissionService.getById(id).orElseThrow():writingSubmissionService.owned(id,user.getId()); // → WritingSubmissionService.getById() dòng 93 → WritingSubmissionService.owned() dòng 99
        // Trả file ảnh theo nguồn đề + tên file đã lưu trên bài nộp
        return chart(sub.getSourceId(),sub.getChartFilename()); // → WritingController.chart() dòng 389
    }
    // Hàm phụ: lấy nguồn đề + tên file ảnh biểu đồ từ đề Viết rồi gọi chart(sourceId, filename)
    // [Luồng] Gọi từ: WritingController.promptChart() dòng 367
    private org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> chart(WritingPrompt p) throws java.io.IOException {
        // Đề không thuộc nguồn nào thì sourceId = null
        return chart(p.getSource()==null?null:p.getSource().getId(),p.getChartImage()); // → WritingController.chart() dòng 389
    }
    // Hàm phụ: trả file ảnh trong kho media của nguồn đề; thiếu thông tin hoặc không có file -> 404
    // [Luồng] Gọi từ: WritingController.submissionChart() dòng 379, WritingController.chart() dòng 385
    private org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> chart(Long sourceId,String filename) throws java.io.IOException {
        // Thiếu nguồn hoặc tên file -> 404
        if(sourceId==null || filename==null)return org.springframework.http.ResponseEntity.notFound().build();
        // Gọi ExamImportService.findMedia(): bản ghi media; không có -> 404
        var asset=imports.findMedia(sourceId,filename);if(asset.isEmpty())return org.springframework.http.ResponseEntity.notFound().build();
        // Đường dẫn file trên đĩa; không tồn tại -> 404
        var file=imports.mediaPath(asset.get());if(!java.nio.file.Files.exists(file))return org.springframework.http.ResponseEntity.notFound().build();
        // Đoán kiểu nội dung theo đuôi file
        var type=java.nio.file.Files.probeContentType(file);
        // HTTP 200 kèm nội dung file (không đoán được kiểu thì application/octet-stream)
        return org.springframework.http.ResponseEntity.ok().contentType(org.springframework.http.MediaType.parseMediaType(type==null?"application/octet-stream":type)).body(new org.springframework.core.io.FileSystemResource(file));
    }
    // ===== NỘP BÀI VIẾT / GỬI GIÁO VIÊN CHẤM =====
    // URL: POST /writing/submit (nút "Nộp bài") hoặc /writing/submit-mentor / teacher=true (nút "Gửi Giáo viên chấm", chỉ VIP)
    // Form: promptId, answer, teacher
    // Câu 51–52 được chấm sơ bộ tự động; trạng thái "waiting" (gửi giáo viên) hoặc "submitted" (tự luyện); bài khóa chỉnh sửa.
    // Gửi giáo viên -> bài xuất hiện ngay ở tab "Chờ chấm" của giáo viên (/teacher)
    @PostMapping({"/writing/submit", "/writing/submit-mentor"}) // ← gọi từ: templates/writing/index.html dòng 220
    public String submit(@RequestParam Long promptId, @RequestParam String answer, // hàm submit: gửi (trả String)
                         @RequestParam(defaultValue="false") boolean teacher, // teacher = tham số query / form (mặc định false)
                         jakarta.servlet.http.HttpServletRequest request, HttpSession session, RedirectAttributes flash) { // request = request HTTP; session = phiên đăng nhập (session); flash = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user=AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if(user==null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Gửi giáo viên nếu teacher=true hoặc URL là /submit-mentor
        boolean toTeacher=teacher || request.getRequestURI().endsWith("/submit-mentor");

        // Gửi giáo viên cần kiểm tra quyền VIP và hạn mức
        if (toTeacher) {
            // Không phải VIP
            if (!user.isVip()) {
                // Thông báo cần VIP
                flash.addFlashAttribute("errorMessage", "Gửi Giáo viên chấm là quyền lợi dành riêng cho học viên VIP.");
                // Số câu của đề (để quay lại đúng trang); không tìm thấy -> 51
                int no = writingPromptRepository.findById(promptId).map(WritingPrompt::getNo).orElse(51);
                // Quay lại trang luyện viết
                return "redirect:/writing?question=" + no + "&promptId=" + promptId; // → WritingController.writing() dòng 79
            }
            // Gọi LearnerQuotaService.getTeacherReviewQuota(): còn lượt gửi giáo viên không
            var teacherQuota = quotaService.getTeacherReviewQuota(user); // → LearnerQuotaService.getTeacherReviewQuota() dòng 241
            // Hết lượt
            if (!teacherQuota.canSubmit()) {
                // Thông báo của hạn mức
                flash.addFlashAttribute("errorMessage", teacherQuota.message());
                // Số câu của đề
                int no = writingPromptRepository.findById(promptId).map(WritingPrompt::getNo).orElse(51);
                // Quay lại trang luyện viết
                return "redirect:/writing?question=" + no + "&promptId=" + promptId; // → WritingController.writing() dòng 79
            }
        }

        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi WritingSubmissionService.submit(): lưu bài (INSERT/UPDATE dbo.writing_submissions), chấm sơ bộ câu 51–52, đặt trạng thái
            WritingSubmissionDTO sub=writingSubmissionService.submit(user,promptId,answer,toTeacher); // → WritingSubmissionService.submit() dòng 106
            // Cập nhật số dư Xu trong session (CoinService.syncSessionBalance)
            if (coinService != null) coinService.syncSessionBalance(session);
            // Thông báo thành công tương ứng
            flash.addFlashAttribute("successMessage",toTeacher ? "Đã gửi bài cho Giáo viên. Bạn sẽ nhận thông báo khi có kết quả; bài đã khóa chỉnh sửa." : "Đã nộp bài. Bạn có thể đối chiếu đáp án tham khảo; bài đã khóa chỉnh sửa.");
            // Nộp thường (không gửi GV) → trang chi tiết bài luyện; gửi GV → trang feedback GV
            if (toTeacher) return "redirect:/writing/feedback?id="+sub.getId(); // → WritingController.feedback() dòng 254
            // Nộp thường -> trang chi tiết bài luyện (history)
            return "redirect:/writing/history?id="+sub.getId(); // → WritingController.history() dòng 223
        } catch(IllegalArgumentException ex) { // nếu gặp lỗi IllegalArgumentException
            // Lỗi (bài rỗng, quá độ dài...) -> thông báo
            flash.addFlashAttribute("errorMessage",ex.getMessage());
            // Giữ lại nội dung đã viết
            flash.addFlashAttribute("draftAnswer",answer);
            // Số câu của đề; không tìm thấy -> 53
            int no=writingPromptRepository.findById(promptId).map(WritingPrompt::getNo).orElse(53);
            // Quay lại trang luyện viết
            return "redirect:/writing?question="+no+"&promptId="+promptId; // → WritingController.writing() dòng 79
        }
    }
    // ===== CHẤM BÀI BẰNG AI =====
    // URL: POST /writing/ai-grade?id=... (nút "Chấm bằng AI" ở writing/history.html)
    // Kiểm tra hạn mức chấm AI, chấm theo tiêu chí NIIED, trừ 1 lượt
    @PostMapping("/writing/ai-grade") // ← gọi từ: templates/writing/history.html dòng 178
    public String regradeAi(@RequestParam String id, HttpSession session, RedirectAttributes flash) { // hàm regradeAi: regrade AI (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Gọi WritingSubmissionService.getById(): đọc bài nộp
        var subOpt = writingSubmissionService.getById(id); // → WritingSubmissionService.getById() dòng 93
        // Không có bài
        if (subOpt.isEmpty()) {
            // Thông báo lỗi
            flash.addFlashAttribute("errorMessage", "Không tìm thấy bài nộp.");
            // Về trang luyện viết
            return "redirect:/writing"; // → WritingController.writing() dòng 79
        }
        // Số câu của bài (51–54)
        int qNo = subOpt.get().getQuestionNo();
        // Gọi LearnerQuotaService.getAiWritingQuota(): còn lượt chấm AI cho câu này không
        var aiQuota = quotaService.getAiWritingQuota(user, qNo); // → LearnerQuotaService.getAiWritingQuota() dòng 187
        // Hết lượt
        if (!aiQuota.canGrade()) {
            // Thông báo của hạn mức
            flash.addFlashAttribute("errorMessage", aiQuota.message());
            // Về trang chi tiết bài
            return "redirect:/writing/history?id=" + id; // → WritingController.history() dòng 223
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi WritingSubmissionService.regradeWithAi(): gửi bài cho AI chấm (service.ai), lưu điểm + nhận xét
            writingSubmissionService.regradeWithAi(id, user.getId()); // → WritingSubmissionService.regradeWithAi() dòng 345
            // Gọi LearnerQuotaService.consumeAiWritingQuota(): trừ 1 lượt chấm AI
            quotaService.consumeAiWritingQuota(user); // → LearnerQuotaService.consumeAiWritingQuota() dòng 223
            // Thông báo thành công
            flash.addFlashAttribute("successMessage", "AI đã hoàn tất chấm điểm và nhận xét bài viết theo chuẩn tiêu chí NIIED.");
        } catch (Exception ex) { // nếu gặp lỗi Exception
            // Lỗi gọi AI -> thông báo
            flash.addFlashAttribute("errorMessage", "Không thể chấm điểm AI: " + ex.getMessage());
        }
        // Về trang chi tiết bài
        return "redirect:/writing/history?id=" + id; // → WritingController.history() dòng 223
    }
    // ===== GỬI BÀI ĐÃ NỘP CHO GIÁO VIÊN =====
    // URL: POST /writing/send-teacher?id=... (nút "Gửi Giáo viên" ở writing/history.html hoặc feedback.html); chỉ VIP
    @PostMapping("/writing/send-teacher")
    public String sendTeacher(@RequestParam String id,HttpSession session,RedirectAttributes flash) { // hàm sendTeacher: gửi giáo viên (trả String)
        // Lấy người dùng; chưa đăng nhập -> trang đăng nhập
        UserDTO user=AuthHelper.getLoggedInUser(session);if(user==null)return "redirect:/login"; // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải VIP
        if (!user.isVip()) {
            // Thông báo cần VIP
            flash.addFlashAttribute("errorMessage", "Gửi Giáo viên chấm là quyền lợi dành riêng cho học viên VIP.");
            // Về trang phản hồi
            return "redirect:/writing/feedback?id=" + id; // → WritingController.feedback() dòng 254
        }
        // Kiểm tra hạn mức gửi giáo viên
        var teacherQuota = quotaService.getTeacherReviewQuota(user); // → LearnerQuotaService.getTeacherReviewQuota() dòng 241
        // Hết lượt
        if (!teacherQuota.canSubmit()) {
            // Thông báo của hạn mức
            flash.addFlashAttribute("errorMessage", teacherQuota.message());
            // Về trang phản hồi
            return "redirect:/writing/feedback?id=" + id; // → WritingController.feedback() dòng 254
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi WritingSubmissionService.sendToTeacher(): chuyển bài sang trạng thái chờ giáo viên chấm
            writingSubmissionService.sendToTeacher(id,user); // → WritingSubmissionService.sendToTeacher() dòng 359
            // Thông báo thành công
            flash.addFlashAttribute("successMessage","Đã gửi bài cho Giáo viên. Vui lòng chờ thông báo kết quả.");
        // Lỗi (đã gửi rồi, bài rỗng...) -> thông báo
        } catch(IllegalArgumentException ex) { flash.addFlashAttribute("errorMessage",ex.getMessage()); }
        // Về trang phản hồi
        return "redirect:/writing/feedback?id="+id; // → WritingController.feedback() dòng 254
    }
    // ===== HỌC VIÊN ĐẶT CÂU HỎI CHO GIÁO VIÊN VỀ BÀI ĐÃ CHẤM =====
    // URL: POST /writing/ask (form hỏi đáp ở writing/feedback.html; gửi id, question)
    @PostMapping("/writing/ask")
    public String ask(@RequestParam String id,@RequestParam String question,HttpSession session,RedirectAttributes flash) { // hàm ask: ask (trả String)
        // Lấy người dùng; chưa đăng nhập -> trang đăng nhập
        UserDTO user=AuthHelper.getLoggedInUser(session);if(user==null)return "redirect:/login"; // → AuthHelper.getLoggedInUser() dòng 16
        // Gọi WritingSubmissionService.askQuestion(): lưu câu hỏi vào bài (chỉ bài của chính người dùng)
        boolean ok=writingSubmissionService.askQuestion(id,user.getId(),question); // → WritingSubmissionService.askQuestion() dòng 541
        // Thông báo thành công hoặc lỗi
        flash.addFlashAttribute(ok?"successMessage":"errorMessage",ok?"Đã gửi câu hỏi.":"Không thể gửi câu hỏi.");
        // Về trang phản hồi
        return "redirect:/writing/feedback?id="+id; // → WritingController.feedback() dòng 254
    }
    // ===== HỌC VIÊN ĐÁNH GIÁ CHẤT LƯỢNG CHẤM CỦA GIÁO VIÊN =====
    // URL: POST /writing/rate (chọn số sao ở writing/feedback.html; gửi id, rating)
    @PostMapping("/writing/rate")
    public String rate(@RequestParam String id,@RequestParam int rating,HttpSession session,RedirectAttributes flash) { // hàm rate: rate (trả String)
        // Lấy người dùng; chưa đăng nhập -> trang đăng nhập
        UserDTO user=AuthHelper.getLoggedInUser(session);if(user==null)return "redirect:/login"; // → AuthHelper.getLoggedInUser() dòng 16
        // Gọi WritingSubmissionService.rateSubmission(): lưu số sao cho bài đã chấm
        boolean ok=writingSubmissionService.rateSubmission(id,user.getId(),rating); // → WritingSubmissionService.rateSubmission() dòng 710
        // Thông báo thành công hoặc lỗi
        flash.addFlashAttribute(ok?"successMessage":"errorMessage",ok?"Đã gửi đánh giá.":"Không thể gửi đánh giá.");
        // Về trang phản hồi
        return "redirect:/writing/feedback?id="+id; // → WritingController.feedback() dòng 254
    }
    // ===== KHIẾU NẠI ĐIỂM BÀI VIẾT =====
    // URL: POST /writing/appeal (modal "Khiếu nại điểm số" ở writing/feedback.html; gửi id, reason 10–2000 ký tự)
    // Chỉ bài đã chấm (graded), mỗi bài khiếu nại 1 lần; service sao lưu điểm gốc và chuyển trạng thái "appeal".
    // Giáo viên thấy bài ở tab "Khiếu nại" của /teacher; học viên thấy banner "Đang chờ giáo viên phúc khảo"
    @PostMapping("/writing/appeal") // ← gọi từ: templates/writing/feedback.html dòng 746
    public String appeal(@RequestParam String id,@RequestParam String reason,HttpSession session,RedirectAttributes flash) { // hàm appeal: appeal (trả String)
        // Lấy người dùng; chưa đăng nhập -> trang đăng nhập
        UserDTO user=AuthHelper.getLoggedInUser(session);if(user==null)return "redirect:/login"; // → AuthHelper.getLoggedInUser() dòng 16
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi WritingSubmissionService.appealSubmission(): UPDATE status = 'appeal', appeal_used = 1, appealed_at = now
            boolean ok=writingSubmissionService.appealSubmission(id,user.getId(),reason); // → WritingSubmissionService.appealSubmission() dòng 529
            // Thông báo thành công hoặc lý do không khiếu nại được
            flash.addFlashAttribute(ok?"successMessage":"errorMessage",ok?"Đã gửi khiếu nại. Mỗi bài chỉ được khiếu nại một lần.":"Bài chưa được chấm hoặc đã gửi khiếu nại.");
        // Lý do không hợp lệ (độ dài) -> thông báo
        } catch(IllegalArgumentException ex) { flash.addFlashAttribute("errorMessage",ex.getMessage()); }
        // Về trang phản hồi
        return "redirect:/writing/feedback?id="+id; // → WritingController.feedback() dòng 254
    }
}
