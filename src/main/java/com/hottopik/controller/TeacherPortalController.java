// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// DTO bài viết học viên nộp (dbo.writing_submissions)
import com.hottopik.dto.WritingSubmissionDTO;
// Điểm 1 tiêu chí chấm (tên tiêu chí, điểm tối đa, điểm)
import com.hottopik.dto.WritingSubmissionDTO.CriterionScore;
// Service người dùng (sửa hồ sơ, đổi mật khẩu)
import com.hottopik.service.UserService;
// Service bài viết (nhận chấm, từ chối, chấm, lưu nháp chấm, trả lời câu hỏi)
import com.hottopik.service.WritingSubmissionService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @RequestMapping, @GetMapping, @PostMapping, @RequestParam, @RequestBody, @ResponseBody
import org.springframework.web.bind.annotation.*;
// Gửi thông báo flash sang trang sau redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Request servlet (đọc các ô điểm criterion_i)
import jakarta.servlet.http.HttpServletRequest;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// List, Map, HashMap, Objects, Optional, Collections...
import java.util.*;
// Gom stream thành danh sách
import java.util.stream.Collectors;

// Controller Khu Giáo viên (Mentor): bàn chấm bài Viết với các tab Chờ chấm / Đang chấm / Đã chấm / Khiếu nại,
// nhận bài, từ chối, chấm điểm, lưu nháp chấm, trả lời câu hỏi học viên, hồ sơ giáo viên.
// RoleSecurityInterceptor chặn /teacher/** cho người không phải giáo viên; các hàm vẫn tự kiểm tra isMentor()/isAdmin()
@Controller
public class TeacherPortalController { // khai báo class TeacherPortalController

    // Service bài viết
    private final WritingSubmissionService writingSubmissionService;
    // Service người dùng
    private final UserService userService;

    // Constructor: Spring truyền 2 service vào
    // [Luồng] Constructor: Spring tự tạo bean TeacherPortalController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired
    public TeacherPortalController(WritingSubmissionService writingSubmissionService, UserService userService) { // constructor TeacherPortalController
        // Gán service bài viết
        this.writingSubmissionService = writingSubmissionService;
        // Gán service người dùng
        this.userService = userService;
    }

    // ===== BÀN CHẤM CỦA GIÁO VIÊN =====
    // URL: GET/POST /teacher?tab=queue|mine|done|appeal|calib&qf=0|51..54&sel=&preview= (hoặc /mentor)
    // tab: tab danh sách; qf: lọc theo số câu; sel: id bài mở bàn chấm chi tiết; preview: id bài xem trước
    // Trả về view teacher/dashboard.html
    @RequestMapping(value = {"/teacher", "/mentor"}, method = {RequestMethod.GET, RequestMethod.POST}) // ← gọi từ: templates/fragments/navbar.html dòng 226, templates/teacher/dashboard.html dòng 59, templates/teacher/dashboard.html dòng 66, templates/teacher/dashboard.html dòng 73 … (+18)
    public String dashboard(@RequestParam(value = "tab", defaultValue = "queue") String tab, // hàm dashboard: bảng điều khiển (trả String)
                            @RequestParam(value = "qf", defaultValue = "0") int qf, // qf = tham số query / form (mặc định 0)
                            @RequestParam(value = "sel", required = false) String sel, // sel = tham số query / form (không bắt buộc)
                            @RequestParam(value = "preview", required = false) String preview, // preview = tham số query / form (không bắt buộc)
                            Model model, // model = dữ liệu đưa sang view
                            HttpSession session) { // session = phiên đăng nhập (session)

        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (currentUser == null) {
            return "redirect:/login"; // chuyển hướng về /login → AuthController.login() dòng 75
        }
        // Không phải giáo viên -> trang Hôm nay
        if (!currentUser.isMentor()) {
            return "redirect:/today"; // chuyển hướng về /today → LearnerController.today() dòng 119
        }

        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Tab đang mở
        model.addAttribute("currentTab", tab);
        // Bộ lọc số câu đang chọn
        model.addAttribute("currentQf", qf);
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Khu Giáo viên · Chấm bài Viết TOPIK");

        // Đếm số bài của từng tab
        // Gọi WritingSubmissionService.getAllSubmissions(): mọi bài nộp
        List<WritingSubmissionDTO> all = writingSubmissionService.getAllSubmissions(); // → WritingSubmissionService.getAllSubmissions() dòng 73
        // Chờ chấm: trạng thái "waiting"
        long queueCount = all.stream().filter(s -> "waiting".equalsIgnoreCase(s.getStatus())).count();
        // Đang chấm của tôi: "claimed" và mentorId = giáo viên hiện tại
        long mineCount = all.stream().filter(s -> "claimed".equalsIgnoreCase(s.getStatus()) && Objects.equals(s.getMentorId(), currentUser.getId())).count();
        // Đã chấm: "graded"
        long doneCount = all.stream().filter(s -> "graded".equalsIgnoreCase(s.getStatus())).count();
        // Khiếu nại: "appeal"
        long appealCount = all.stream().filter(s -> "appeal".equalsIgnoreCase(s.getStatus())).count();

        // Số trên tab "Chờ chấm"
        model.addAttribute("queueCount", queueCount);
        // Số trên tab "Đang chấm"
        model.addAttribute("mineCount", mineCount);
        // Số trên tab "Đã chấm"
        model.addAttribute("doneCount", doneCount);
        // Số trên tab "Khiếu nại"
        model.addAttribute("appealCount", appealCount);

        // Có sel -> mở bàn chấm chi tiết của bài đó
        if (sel != null && !sel.trim().isEmpty()) {
            // Gọi WritingSubmissionService.getById(): đọc bài sel
            Optional<WritingSubmissionDTO> selectedOpt = writingSubmissionService.getById(sel); // → WritingSubmissionService.getById() dòng 93
            // Tìm thấy
            if (selectedOpt.isPresent()) {
                // Bài được chọn
                WritingSubmissionDTO selected = selectedOpt.get();
                // Bật chế độ bàn chấm
                model.addAttribute("showDesk", true);
                // Bài trên bàn chấm
                model.addAttribute("deskItem", selected);
                // Bài do chính giáo viên này nhận và đang "claimed" hoặc "appeal" -> được nhập điểm
                model.addAttribute("isClaimedByMe", Objects.equals(selected.getMentorId(), currentUser.getId()) && ("claimed".equalsIgnoreCase(selected.getStatus()) || "appeal".equalsIgnoreCase(selected.getStatus())));
                // Trả về template teacher/dashboard.html (chế độ bàn chấm)
                return "teacher/dashboard"; // → templates/teacher/dashboard.html
            }
        }

        // Có preview -> hiện khung xem trước bài
        if (preview != null && !preview.trim().isEmpty()) {
            // Đọc bài preview; có thì đưa vào model
            writingSubmissionService.getById(preview).ifPresent(p -> { // → WritingSubmissionService.getById() dòng 93
                // Bài xem trước
                model.addAttribute("previewItem", p);
                // Bật khung xem trước
                model.addAttribute("showPreview", true);
            });
        }

        // Không mở bàn chấm -> hiện danh sách bài của tab hiện tại
        model.addAttribute("showDesk", false);
        // Danh sách bài của tab
        List<WritingSubmissionDTO> tabList;
        // Chọn danh sách theo tab
        switch (tab.toLowerCase()) {
            // Tab "Đang chấm": bài "claimed" của giáo viên này
            case "mine":
                tabList = all.stream() // cập nhật tabList
                        .filter(s -> "claimed".equalsIgnoreCase(s.getStatus()) && Objects.equals(s.getMentorId(), currentUser.getId())) // lọc phần tử
                        .collect(Collectors.toList()); // gom kết quả
                break; // thoát khỏi switch / vòng lặp
            // Tab "Đã chấm": bài "graded"
            case "done":
                tabList = all.stream() // cập nhật tabList
                        .filter(s -> "graded".equalsIgnoreCase(s.getStatus())) // lọc phần tử
                        .collect(Collectors.toList()); // gom kết quả
                break; // thoát khỏi switch / vòng lặp
            // Tab "Khiếu nại": bài "appeal"
            case "appeal":
                tabList = all.stream() // cập nhật tabList
                        .filter(s -> "appeal".equalsIgnoreCase(s.getStatus())) // lọc phần tử
                        .collect(Collectors.toList()); // gom kết quả
                break; // thoát khỏi switch / vòng lặp
            // Tab "Hiệu chuẩn": chưa có dữ liệu
            case "calib":
                tabList = Collections.emptyList(); // cập nhật tabList
                break; // thoát khỏi switch / vòng lặp
            // Tab "Chờ chấm" (mặc định): bài "waiting"
            case "queue":
            default: // các trường hợp khác
                tabList = all.stream() // cập nhật tabList
                        .filter(s -> "waiting".equalsIgnoreCase(s.getStatus())) // lọc phần tử
                        .collect(Collectors.toList()); // gom kết quả
                break; // thoát khỏi switch / vòng lặp
        }

        // Lọc theo số câu (qf > 0)
        if (qf > 0) {
            tabList = tabList.stream() // cập nhật tabList
                    .filter(s -> s.getQuestionNo() == qf) // lọc phần tử
                    .collect(Collectors.toList()); // gom kết quả
        }

        // Danh sách bài cho template
        model.addAttribute("submissionList", tabList);

        // Ẩn bài đang xem trước khỏi danh sách (tránh hiện 2 lần)
        if (preview != null && !preview.trim().isEmpty()) {
            // Id bài xem trước
            final String previewId = preview.trim();
            // Bỏ bài đó khỏi danh sách
            tabList = tabList.stream()
                    .filter(s -> !previewId.equals(s.getId())) // lọc phần tử
                    .collect(Collectors.toList()); // gom kết quả
            // Ghi đè danh sách trong model
            model.addAttribute("submissionList", tabList);
        }
        // Trả về template src/main/resources/templates/teacher/dashboard.html
        return "teacher/dashboard"; // → templates/teacher/dashboard.html
    }

    // ===== GIÁO VIÊN NHẬN BÀI ĐỂ CHẤM =====
    // URL: POST /teacher/claim?id=... (nút "Nhận chấm" ở tab Chờ chấm)
    // Service khóa bản ghi, kiểm tra còn "waiting", gán giáo viên và đổi sang "claimed" (UPDATE dbo.writing_submissions)
    // Thành công -> mở tab "Đang chấm" và bàn chấm của bài đó
    @PostMapping("/teacher/claim") // ← gọi từ: templates/teacher/dashboard.html dòng 296, templates/teacher/dashboard.html dòng 387
    public String claim(@RequestParam("id") String id, // hàm claim: claim (trả String)
                        HttpSession session, // session = phiên đăng nhập (session)
                        RedirectAttributes redirectAttributes) { // redirectAttributes = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải giáo viên -> HTTP 403
        if (user == null || (!user.isMentor())) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);
        // Gọi WritingSubmissionService.claimSubmission(): false nếu bài đã có người nhận / không còn chờ
        boolean ok = writingSubmissionService.claimSubmission(id, user); // → WritingSubmissionService.claimSubmission() dòng 406
        // Nhận thành công
        if (ok) {
            // Thông báo kèm hạn 48 giờ
            redirectAttributes.addFlashAttribute("successMessage", "Đã nhận bài thành công! Bạn có 48 giờ để hoàn tất chấm.");
            // Mở tab Đang chấm + bàn chấm
            return "redirect:/teacher?tab=mine&sel=" + id; // → TeacherPortalController.dashboard() dòng 64
        } else { // trường hợp còn lại
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Không thể nhận bài này hoặc bài đã có giáo viên khác nhận.");
            // Về tab Chờ chấm
            return "redirect:/teacher?tab=queue"; // → TeacherPortalController.dashboard() dòng 64
        }
    }

    // ===== GIÁO VIÊN TỪ CHỐI YÊU CẦU CHẤM =====
    // URL: POST /teacher/reject (nút "Từ chối" ở tab Chờ chấm; gửi id, reason)
    // Bài trả về cho học viên kèm lý do, vẫn giữ trong lịch sử luyện tập
    @PostMapping("/teacher/reject") // ← gọi từ: templates/teacher/dashboard.html dòng 963
    public String reject(@RequestParam("id") String id, @RequestParam(value = "reason", required = false, defaultValue = "") String reason, HttpSession session, RedirectAttributes flash) { // hàm reject: từ chối (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải giáo viên -> HTTP 403
        if (user == null || (!user.isMentor())) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);
        // Gọi WritingSubmissionService.rejectSubmission(): thành công -> thông báo đã từ chối
        if (writingSubmissionService.rejectSubmission(id, user, reason)) flash.addFlashAttribute("successMessage", "Đã từ chối yêu cầu chấm; bài văn được giữ trong lịch sử luyện tập của học viên."); // → WritingSubmissionService.rejectSubmission() dòng 416
        // Thất bại (bài không còn chờ nhận) -> thông báo lỗi
        else flash.addFlashAttribute("errorMessage", "Bài không còn ở trạng thái chờ nhận.");
        // Về tab Chờ chấm
        return "redirect:/teacher?tab=queue"; // → TeacherPortalController.dashboard() dòng 64
    }

    // ===== HOÀN TẤT CHẤM ĐIỂM / XỬ LÝ KHIẾU NẠI =====
    // URL: POST /teacher/grade (nút "Nộp kết quả" ở bàn chấm)
    // Form: id, overallFeedback, modelAnswer (không bắt buộc), criterion_0..n (điểm tiêu chí), totalScore,
    //       appealDecision (uphold/revise khi là khiếu nại), appealMessage
    // Service lưu điểm + nhận xét, đổi sang "graded", gửi thông báo cho học viên (dbo.user_notifications)
    @PostMapping("/teacher/grade") // ← gọi từ: templates/teacher/dashboard.html dòng 490
    public String grade(@RequestParam("id") String id, // hàm grade: chấm (trả String)
                        @RequestParam("overallFeedback") String overallFeedback, // overallFeedback = tham số query / form
                        @RequestParam(value = "modelAnswer", required = false) String modelAnswer, // modelAnswer = tham số query / form (không bắt buộc)
                        HttpServletRequest request, // request = request HTTP
                        HttpSession session, // session = phiên đăng nhập (session)
                        RedirectAttributes redirectAttributes) { // redirectAttributes = thông báo flash qua redirect

        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải giáo viên -> HTTP 403
        if (user == null || (!user.isMentor())) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);

        // Đọc bài cần chấm
        Optional<WritingSubmissionDTO> subOpt = writingSubmissionService.getById(id); // → WritingSubmissionService.getById() dòng 93
        // Không có bài
        if (!subOpt.isPresent()) {
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy bài nộp.");
            // Về tab Đang chấm
            return "redirect:/teacher?tab=mine"; // → TeacherPortalController.dashboard() dòng 64
        }

        // Bài cần chấm
        WritingSubmissionDTO sub = subOpt.get();
        // Đọc điểm các tiêu chí từ form (hàm extractCriteriaScores bên dưới)
        Map<String, Integer> criteriaScoresMap = extractCriteriaScores(sub, request); // → TeacherPortalController.extractCriteriaScores() dòng 367

        // Bài văn mẫu là không bắt buộc
        try {
        // Gọi WritingSubmissionService.gradeSubmission(): kiểm tra điểm hợp lệ, lưu kết quả, gửi thông báo
        boolean ok = writingSubmissionService.gradeSubmission(id, user, criteriaScoresMap, // → WritingSubmissionService.gradeSubmission() dòng 430
                // Điểm tổng (hàm parseTotalScore bên dưới)
                parseTotalScore(request), // → TeacherPortalController.parseTotalScore() dòng 391
                // Nhận xét, bài mẫu, quyết định và lời nhắn khiếu nại
                overallFeedback, modelAnswer, request.getParameter("appealDecision"), request.getParameter("appealMessage"));
        // Lưu thành công
        if (ok) {
            // Thông báo kèm tên học viên
            redirectAttributes.addFlashAttribute("successMessage", "Đã gửi kết quả chấm bài thành công cho học viên " + sub.getLearnerName() + "!");
            // Mở tab Đã chấm + bài vừa chấm
            return "redirect:/teacher?tab=done&sel=" + id; // → TeacherPortalController.dashboard() dòng 64
        } else { // trường hợp còn lại
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Có lỗi xảy ra khi lưu kết quả chấm bài.");
            // Quay lại bàn chấm
            return "redirect:/teacher?tab=mine&sel=" + id; // → TeacherPortalController.dashboard() dòng 64
        }
        } catch (IllegalArgumentException ex) { // nếu gặp lỗi IllegalArgumentException
            // Điểm không hợp lệ (vượt tối đa, thiếu nhận xét...) -> thông báo
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            // Quay lại bàn chấm
            return "redirect:/teacher?tab=mine&sel=" + id; // → TeacherPortalController.dashboard() dòng 64
        }
    }

    // ===== LƯU NHÁP BÀI ĐANG CHẤM DỞ =====
    // URL: POST /teacher/save-draft (nút "💾 Lưu và thoát" ở bàn chấm; JS đặt form.noValidate = true để bỏ qua ô bắt buộc)
    // Lưu tạm điểm, nhận xét; GIỮ NGUYÊN trạng thái "claimed"/"appeal" và KHÔNG gửi thông báo cho học viên
    @PostMapping("/teacher/save-draft") // ← gọi từ: templates/teacher/dashboard.html dòng 832
    public String saveDraft(@RequestParam("id") String id, // hàm saveDraft: lưu Draft (trả String)
                            @RequestParam(value = "tab", defaultValue = "mine") String tab, // tab = tham số query / form (mặc định mine)
                            @RequestParam(value = "overallFeedback", required = false, defaultValue = "") String overallFeedback, // overallFeedback = tham số query / form (mặc định )
                            @RequestParam(value = "modelAnswer", required = false) String modelAnswer, // modelAnswer = tham số query / form (không bắt buộc)
                            HttpServletRequest request, // request = request HTTP
                            HttpSession session, // session = phiên đăng nhập (session)
                            RedirectAttributes redirectAttributes) { // redirectAttributes = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải giáo viên -> HTTP 403
        if (user == null || (!user.isMentor())) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN); // báo lỗi
        }

        // Đọc bài
        Optional<WritingSubmissionDTO> subOpt = writingSubmissionService.getById(id); // → WritingSubmissionService.getById() dòng 93
        // Không có bài
        if (subOpt.isEmpty()) {
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy bài nộp.");
            // Về tab đang mở
            return "redirect:/teacher?tab=" + tab; // → TeacherPortalController.dashboard() dòng 64
        }

        // Bài đang chấm
        WritingSubmissionDTO sub = subOpt.get();
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi WritingSubmissionService.saveGradingDraft(): UPDATE điểm/nhận xét tạm, giữ nguyên trạng thái
            boolean ok = writingSubmissionService.saveGradingDraft( // → WritingSubmissionService.saveGradingDraft() dòng 475
                    id, user, extractCriteriaScores(sub, request), parseTotalScore(request), // hàm extractCriteriaScores: extract Criteria Scores (trả user,) → TeacherPortalController.extractCriteriaScores() dòng 367 → TeacherPortalController.parseTotalScore() dòng 391
                    overallFeedback, modelAnswer,
                    request.getParameter("appealDecision"), request.getParameter("appealMessage")); // gọi request.getParameter()
            // Lưu thành công
            if (ok) {
                // Thông báo
                redirectAttributes.addFlashAttribute("successMessage", "Đã lưu tạm điểm và nhận xét đang chấm dở. Bạn có thể quay lại chấm tiếp bất cứ lúc nào.");
            } else { // trường hợp còn lại
                // Thông báo lỗi
                redirectAttributes.addFlashAttribute("errorMessage", "Không thể lưu nháp bài viết này.");
            }
        } catch (IllegalArgumentException ex) { // nếu gặp lỗi IllegalArgumentException
            // Dữ liệu không hợp lệ -> thông báo
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            // Quay lại bàn chấm
            return "redirect:/teacher?tab=" + tab + "&sel=" + id; // → TeacherPortalController.dashboard() dòng 64
        }
        // Về tab đang mở (thoát bàn chấm)
        return "redirect:/teacher?tab=" + tab; // → TeacherPortalController.dashboard() dòng 64
    }

    // Hàm phụ: đọc điểm tiêu chí từ các ô form "criterion_0", "criterion_1"... theo đúng thứ tự tiêu chí của bài
    // Trả map tên tiêu chí -> điểm; ô rỗng hoặc không phải số thì bỏ qua
    // [Luồng] Gọi từ: TeacherPortalController.grade() dòng 280, TeacherPortalController.saveDraft() dòng 343
    private Map<String, Integer> extractCriteriaScores(WritingSubmissionDTO sub, HttpServletRequest request) {
        // Map kết quả
        Map<String, Integer> criteriaScoresMap = new HashMap<>();
        // Duyệt từng tiêu chí của bài
        for (int i = 0; i < sub.getCriteriaScores().size(); i++) {
            // Tiêu chí thứ i
            CriterionScore cs = sub.getCriteriaScores().get(i);
            // Giá trị ô "criterion_i"
            String valStr = request.getParameter("criterion_" + i);
            // Có nhập
            if (valStr != null && !valStr.trim().isEmpty()) {
                try { // bắt lỗi cho khối lệnh bên dưới
                    // Đổi sang số và ghi theo tên tiêu chí
                    criteriaScoresMap.put(cs.getName(), Integer.parseInt(valStr.trim()));
                // Không phải số -> bỏ qua
                } catch (NumberFormatException ignored) {}
            }
        }
        // Trả map điểm
        return criteriaScoresMap;
    }

    // Hàm phụ: đọc ô "totalScore"; rỗng hoặc không phải số -> null
    // [Luồng] Gọi từ: TeacherPortalController.grade() dòng 287, TeacherPortalController.saveDraft() dòng 343
    private Integer parseTotalScore(HttpServletRequest request) {
        // Giá trị thô
        String raw = request.getParameter("totalScore");
        // Rỗng -> null
        if (raw == null || raw.isBlank()) return null;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Đổi sang số
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException ex) { // nếu gặp lỗi NumberFormatException
            // Không phải số -> null
            return null;
        }
    }

    // ===== GIÁO VIÊN TRẢ LỜI CÂU HỎI CỦA HỌC VIÊN =====
    // URL: POST /teacher/reply-ask (form trả lời ở tab Đã chấm; gửi id, reply ≥ 3 ký tự)
    // Câu hỏi đến từ WritingController.ask() phía học viên
    @PostMapping("/teacher/reply-ask") // ← gọi từ: templates/teacher/dashboard.html dòng 786
    public String replyAsk(@RequestParam("id") String id, // hàm replyAsk: reply Ask (trả String)
                           @RequestParam("reply") String reply, // reply = tham số query / form
                           HttpSession session, // session = phiên đăng nhập (session)
                           RedirectAttributes redirectAttributes) { // redirectAttributes = thông báo flash qua redirect
        // Câu trả lời quá ngắn
        if (reply == null || reply.trim().length() < 3) {
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Câu trả lời cần ít nhất 3 ký tự.");
            // Quay lại bài
            return "redirect:/teacher?tab=done&sel=" + id; // → TeacherPortalController.dashboard() dòng 64
        }
        // Gọi WritingSubmissionService.replyQuestion(): lưu câu trả lời và báo cho học viên
        boolean ok = writingSubmissionService.replyQuestion(id, AuthHelper.getLoggedInUser(session), reply); // → WritingSubmissionService.replyQuestion() dòng 717 → AuthHelper.getLoggedInUser() dòng 16
        // Thành công
        if (ok) {
            // Thông báo
            redirectAttributes.addFlashAttribute("successMessage", "Đã gửi câu trả lời giải đáp cho học viên!");
        } else { // trường hợp còn lại
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Không thể gửi câu trả lời.");
        }
        // Quay lại bài
        return "redirect:/teacher?tab=done&sel=" + id; // → TeacherPortalController.dashboard() dòng 64
    }

    // ==========================================
    // CÁC HÀM HỒ SƠ GIÁO VIÊN
    // ==========================================

    // ===== TRANG HỒ SƠ GIÁO VIÊN =====
    // URL: GET /teacher/profile (menu tài khoản)
    // Trả về view teacher/profile.html kèm số bài chờ chấm / đang chấm / đã chấm
    @GetMapping("/teacher/profile") // ← gọi từ: templates/fragments/navbar.html dòng 228, templates/teacher/dashboard.html dòng 98
    public String teacherProfile(HttpSession session, Model model) { // hàm teacherProfile: giáo viên hồ sơ (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (currentUser == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Không phải giáo viên -> trang Hôm nay
        if (!currentUser.isMentor()) {
            return "redirect:/today"; // chuyển hướng về /today → LearnerController.today() dòng 119
        }

        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Hồ sơ Giáo viên (Mentor Profile) · HOT TOPIK");

        // Thống kê của giáo viên
        // Mọi bài nộp
        List<WritingSubmissionDTO> all = writingSubmissionService.getAllSubmissions(); // → WritingSubmissionService.getAllSubmissions() dòng 73
        // Số bài chờ chấm
        long queueCount = all.stream().filter(s -> "waiting".equalsIgnoreCase(s.getStatus())).count();
        // Số bài giáo viên này đang chấm
        long mineCount = all.stream().filter(s -> "claimed".equalsIgnoreCase(s.getStatus()) && Objects.equals(s.getMentorId(), currentUser.getId())).count();
        // Số bài đã chấm
        long doneCount = all.stream().filter(s -> "graded".equalsIgnoreCase(s.getStatus())).count();

        // Đưa các số vào model
        model.addAttribute("queueCount", queueCount);
        model.addAttribute("mineCount", mineCount); // đưa "mineCount" sang view
        model.addAttribute("doneCount", doneCount); // đưa "doneCount" sang view

        // Trả về template src/main/resources/templates/teacher/profile.html
        return "teacher/profile"; // → templates/teacher/profile.html
    }

    // ===== CẬP NHẬT HỒ SƠ GIÁO VIÊN (AJAX, JSON) =====
    // URL: POST /teacher/profile/update (nút "Lưu" ở teacher/profile.html)
    // Giống AdminController.updateAdminProfile() nhưng không chỉnh múi giờ và không ghi audit log
    @PostMapping("/teacher/profile/update") // ← gọi từ: templates/teacher/profile.html dòng 273
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateTeacherProfile( // hàm updateTeacherProfile: cập nhật giáo viên hồ sơ (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải giáo viên
        if (currentUser == null || (!currentUser.isMentor())) {
            // Thất bại
            resp.put("success", false);
            // Thông báo từ chối
            resp.put("message", "Từ chối quyền truy cập.");
            // HTTP 403
            return ResponseEntity.status(403).body(resp);
        }

        // Họ tên
        String fullName = (String) payload.get("fullName");
        // Số điện thoại
        String phone = (String) payload.get("phone");
        // Ảnh đại diện
        String avatar = (String) payload.get("avatar");
        // Giới thiệu
        String bio = (String) payload.get("bio");
        // Chuyên môn
        String specialty = (String) payload.get("specialty");
        // Không chỉnh múi giờ tại hồ sơ Giáo viên.
        String timezone = null; // Không chỉnh múi giờ tại hồ sơ Giáo viên.

        // Họ tên rỗng hoặc ngoài khoảng 2–40 ký tự
        if (fullName == null || fullName.trim().length() < 2 || fullName.trim().length() > 40) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Họ và tên phải từ 2 đến 40 ký tự!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }

        // Gọi UserService.updateUserProfile(): UPDATE dbo.users
        boolean ok = userService.updateUserProfile(currentUser.getId(), fullName, phone, avatar, bio, specialty, timezone); // → UserService.updateUserProfile() dòng 1052
        // Lưu thành công
        if (ok) {
            // Cập nhật họ tên trên đối tượng session
            currentUser.setFullName(fullName.trim());
            // Tên hiển thị
            currentUser.setDisplayName(fullName.trim());
            // Số điện thoại (rỗng -> null)
            if (phone != null) currentUser.setPhone(phone.trim().isEmpty() ? null : phone.trim());
            // Ảnh đại diện
            if (avatar != null) currentUser.setAvatar(avatar.trim().isEmpty() ? null : avatar.trim());
            // Giới thiệu
            if (bio != null) currentUser.setBio(bio.trim().isEmpty() ? null : bio.trim());
            // Chuyên môn
            if (specialty != null) currentUser.setSpecialty(specialty.trim().isEmpty() ? null : specialty.trim());
            // Múi giờ (luôn null ở đây nên không chạy)
            if (timezone != null) currentUser.setTimezone(timezone.trim().isEmpty() ? null : timezone.trim());

            // Ghi lại đối tượng người dùng vào session
            session.setAttribute("LOGGED_IN_USER", currentUser);

            // Thành công
            resp.put("success", true);
            // Người dùng mới
            resp.put("user", currentUser);
            // Thông báo
            resp.put("message", "Đã cập nhật hồ sơ Giáo viên thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } else { // trường hợp còn lại
            // Lưu thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Không thể cập nhật hồ sơ lúc này!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }
    }

    // ===== XÓA SỐ ĐIỆN THOẠI / KHÔI PHỤC ẢNH ĐẠI DIỆN (AJAX) =====
    // URL: POST /teacher/profile/clear-field?field=phone|avatar
    @PostMapping("/teacher/profile/clear-field") // ← gọi từ: templates/teacher/profile.html dòng 298, templates/teacher/profile.html dòng 338
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> clearTeacherField( // hàm clearTeacherField: xóa trống giáo viên trường (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("field") String field, // field = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Không phải giáo viên
        if (currentUser == null || (!currentUser.isMentor())) {
            // Thất bại
            resp.put("success", false);
            // Thông báo từ chối
            resp.put("message", "Từ chối quyền truy cập.");
            // HTTP 403
            return ResponseEntity.status(403).body(resp);
        }
        // Xóa số điện thoại
        if ("phone".equalsIgnoreCase(field)) {
            // phone = "" -> service xóa số điện thoại
            userService.updateUserProfile(currentUser.getId(), null, "", null, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Xóa trên đối tượng session
            currentUser.setPhone(null);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", currentUser);
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã xóa số điện thoại khỏi hồ sơ!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        // Khôi phục ảnh đại diện mặc định
        } else if ("avatar".equalsIgnoreCase(field)) {
            // Ảnh mặc định DiceBear theo email
            String defaultAvatar = "https://api.dicebear.com/7.x/bottts/svg?seed=" + currentUser.getEmail();
            // Lưu vào DB
            userService.updateUserProfile(currentUser.getId(), null, null, defaultAvatar, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Cập nhật đối tượng session
            currentUser.setAvatar(defaultAvatar);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", currentUser);
            // Thành công
            resp.put("success", true);
            // Link ảnh mới
            resp.put("avatar", defaultAvatar);
            // Thông báo
            resp.put("message", "Đã khôi phục ảnh đại diện mặc định!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        }
        // Trường không hợp lệ
        resp.put("success", false);
        // Thông báo lỗi
        resp.put("message", "Trường thông tin không hợp lệ.");
        // HTTP 400
        return ResponseEntity.badRequest().body(resp);
    }

    // ===== ĐỔI MẬT KHẨU GIÁO VIÊN (AJAX, JSON) =====
    // URL: POST /teacher/profile/change-password (body JSON {oldPassword, newPassword})
    @PostMapping("/teacher/profile/change-password") // ← gọi từ: templates/teacher/profile.html dòng 362
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> changeTeacherPassword( // hàm changeTeacherPassword: đổi giáo viên mật khẩu (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Không phải giáo viên
        if (currentUser == null || (!currentUser.isMentor())) {
            // Thất bại
            resp.put("success", false);
            // Thông báo từ chối
            resp.put("message", "Từ chối quyền truy cập.");
            // HTTP 403
            return ResponseEntity.status(403).body(resp);
        }

        // Mật khẩu hiện tại
        String oldPass = (String) payload.get("oldPassword");
        // Mật khẩu mới
        String newPass = (String) payload.get("newPassword");
        // Mật khẩu mới < 6 ký tự
        if (newPass == null || newPass.trim().length() < 6) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Mật khẩu mới phải từ 6 ký tự trở lên!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }

        // Gọi UserService.changePassword(): so mật khẩu cũ, đúng thì lưu mật khẩu mới đã mã hóa
        boolean ok = userService.changePassword(currentUser.getId(), oldPass, newPass); // → UserService.changePassword() dòng 1007
        // Đổi thành công
        if (ok) {
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã đổi mật khẩu Giáo viên thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } else { // trường hợp còn lại
            // Mật khẩu hiện tại sai
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Mật khẩu hiện tại không đúng. Vui lòng thử lại!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }
    }
}
