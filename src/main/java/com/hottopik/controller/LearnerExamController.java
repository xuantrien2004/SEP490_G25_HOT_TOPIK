// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Các entity đề thi: ExamAttempt, Exam, MediaAsset, Skill, ExamKind, Track...
import com.hottopik.entity.exam.*;
// Lỗi nghiệp vụ của phần đề thi (vd: đề không tồn tại, cần VIP); controller bắt và hiện thông báo
import com.hottopik.service.exam.ExamDomainException;
// Service nhập đề: tìm file media của nguồn đề
import com.hottopik.service.exam.ExamImportService;
// Service làm bài thi của học viên: thư viện đề, bắt đầu, lưu, nộp, kết quả
import com.hottopik.service.exam.LearnerExamService;
// Tiện ích trả file audio/ảnh (hỗ trợ tua audio bằng header Range, chặn sniff kiểu nội dung)
import com.hottopik.service.exam.MediaResponses;
// Danh mục dạng câu TOPIK (mã dạng, phần thi)
import com.hottopik.service.exam.QuestionTypeCatalog;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Response servlet (ghi file trực tiếp, gửi mã lỗi)
import jakarta.servlet.http.HttpServletResponse;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @GetMapping, @PostMapping, @PathVariable, @RequestParam, @RequestHeader, @ResponseBody, @ExceptionHandler
import org.springframework.web.bind.annotation.*;
// Lỗi khi tham số đường dẫn không đổi được kiểu (vd id là chữ thay vì số)
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
// Gửi thông báo flash sang trang sau redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Ngoại lệ đọc/ghi file
import java.io.IOException;
// Làm việc với file
import java.nio.file.Files;
// Đường dẫn file
import java.nio.file.Path;
// Map giữ nguyên thứ tự thêm vào
import java.util.LinkedHashMap;
// Kiểu map key-value
import java.util.Map;
// Kiểu "có thể rỗng"
import java.util.Optional;

// Controller Đề thi của học viên: thư viện đề, làm bài, tự lưu, nộp ca/nộp bài, gửi bài Viết cho giáo viên, xem kết quả, media
@Controller
public class LearnerExamController { // khai báo class LearnerExamController
    // Service làm bài thi
    private final LearnerExamService service;
    // Service nhập đề (tìm media)
    private final ExamImportService imports;

    // Tiêm service Xu nếu có (không bắt buộc)
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    // Service Xu: đồng bộ số dư Xu trong session sau khi nộp bài (có thể đã bị trừ/cộng Xu)
    private com.hottopik.service.CoinService coinService;

    // Tiêm service tiêu chí chấm Viết nếu có (không bắt buộc)
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    // Service tiêu chí chấm Viết: khung "Tiêu chí chấm kỹ năng Viết" ở cột phải trang Đề thi
    private com.hottopik.service.exam.WritingCriterionService writingCriteria;

    // Constructor: Spring truyền 2 service vào
    // [Luồng] Constructor: Spring tự tạo bean LearnerExamController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public LearnerExamController(LearnerExamService service, ExamImportService imports) {
        // Gán service làm bài thi
        this.service = service;
        // Gán service nhập đề
        this.imports = imports;
    }

    // ===== THƯ VIỆN ĐỀ THI =====
    // URL: GET /de-thi hoặc /exam (menu "Đề thi" trên navbar)
    // Đưa examData (cấp độ -> loại đề -> danh sách thẻ đề) vào exam/index.html; JavaScript trên trang dựng thẻ và trạng thái trống
    @GetMapping({"/de-thi", "/exam"}) // ← gọi từ: templates/error.html dòng 62, templates/fragments/footer.html dòng 43, templates/fragments/navbar.html dòng 47, templates/fragments/navbar.html dòng 274 … (+5)
    public String library(Model model, HttpSession session) { // hàm library: library (trả String)
        // Lấy người dùng đang đăng nhập (khách cũng xem được thư viện)
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Có đăng nhập và đang là VIP không (đề VIP sẽ mở/khóa theo cờ này)
        boolean isVip = user != null && user.isVip();
        // Gọi LearnerExamService.library(): đề đang phát hành, kèm tiến độ lượt làm của người dùng (khách thì userId = null)
        model.addAttribute("examData", service.library(user == null ? null : user.getId(), isVip)); // → LearnerExamService.library() dòng 115
        // Người dùng hiện tại
        model.addAttribute("currentUser", user);
        // Cờ VIP cho template
        model.addAttribute("isVip", isVip);
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Đề thi TOPIK · HOT TOPIK");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "exam");
        // Tiêu chí chấm Viết câu 51–54 (+ quy tắc chung 53–54) cho khung ở cột phải
        if (writingCriteria != null) model.addAttribute("writingCriteriaGroups", writingCriteria.allGroups()); // → WritingCriterionService.allGroups() dòng 62
        // Trả về template src/main/resources/templates/exam/index.html
        return "exam/index"; // → templates/exam/index.html
    }

    // ===== BẮT ĐẦU / LÀM LẠI ĐỀ =====
    // URL: POST /exam/{id}/start hoặc /exam/{id}/retry (nút "Bắt đầu", "Làm tiếp", "Làm lại" trên thẻ đề ở exam/index.html)
    // Service quyết định dùng lượt đang dở hay tạo lượt mới, rồi chuyển sang /lam-bai/{attemptId}
    @PostMapping({"/exam/{id}/start", "/exam/{id}/retry"}) // ← gọi từ: templates/exam/result.html dòng 254
    public String start(@PathVariable Long id, HttpSession session, // hàm start: bắt đầu (trả String)
                        jakarta.servlet.http.HttpServletRequest request, RedirectAttributes flash) { // request = request HTTP; flash = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        try { // bắt lỗi cho khối lệnh bên dưới
            // Cờ VIP để service kiểm tra quyền làm đề VIP
            boolean isVip = user.isVip();
            // Gọi LearnerExamService.start(): URL kết thúc bằng "/retry" thì bỏ lượt dở và tạo lượt mới (INSERT dbo.exam_attempts)
            ExamAttempt attempt = service.start(user.getId(), id, request.getRequestURI().endsWith("/retry"), isVip); // → LearnerExamService.start() dòng 197
            // Chuyển sang trang làm bài play() bên dưới
            return "redirect:/lam-bai/" + attempt.getId();
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi nghiệp vụ (đề không mở, cần VIP...) -> hiện thông báo ở thư viện đề
            flash.addFlashAttribute("examError", e.getMessage());
            // Quay về thư viện đề
            return "redirect:/exam"; // → LearnerExamController.library() dòng 79
        }
    }

    // ===== TRANG LÀM BÀI THI =====
    // URL: GET /lam-bai/{id} hoặc /exam/attempt/{id} (id = mã lượt làm bài)
    // Gọi từ: start() ở trên, hoặc nút "Làm tiếp" trong thư viện đề / lịch sử
    // Đề Full Mock tách ca độc lập (Nghe -> Đọc -> Viết), mỗi ca có đồng hồ riêng
    // Trả về view exam/play.html: đồng hồ đếm ngược ca hiện tại, câu hỏi kèm audio/đoạn văn, phiếu câu hỏi bên cạnh
    @GetMapping({"/lam-bai/{id}", "/exam/attempt/{id}"})
    public String play(@PathVariable Long id, HttpSession session, Model model) { // hàm play: phát (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Gọi LearnerExamService.play(): nạp lượt làm của chính người dùng, ca hiện tại, thời gian còn lại, câu hỏi (đơn + nhóm)
        LearnerExamService.Paper paper = service.play(user.getId(), id); // → LearnerExamService.play() dòng 253
        // Lượt đã hoàn thành -> sang trang kết quả result()
        if (paper.attempt().getCompletedAt() != null) return "redirect:/ket-qua/" + id;
        // Đưa các thuộc tính chung vào model (hàm common() cuối file)
        common(model, user, paper); // → LearnerExamController.common() dòng 452
        // JSON các câu đã bấm "Kiểm tra" trong lượt này (để trang tô lại kết quả khi mở lại)
        model.addAttribute("checkedAnswersJson",paper.attempt().getCheckedAnswersJson());
        // Các câu đã được tính điểm lúc kiểm tra (CheckedAnswers.read đọc JSON thành map key -> đáp án)
        model.addAttribute("creditedAnswers",com.hottopik.service.exam.CheckedAnswers.read(paper.attempt().getCreditedAnswersJson()));
        // Chuyển từng câu thành QuestionPlayerItem (dữ liệu cho JS trình phát câu hỏi dùng chung)
        model.addAttribute("playerQuestions", paper.questions().stream()
                .map(q -> com.hottopik.dto.QuestionPlayerItem.exam(q, id)).toList()); // chuyển đổi từng phần tử
        // Trả về template src/main/resources/templates/exam/play.html
        return "exam/play"; // → templates/exam/play.html
    }

    // ===== TỰ LƯU BÀI LÀM (AJAX) =====
    // URL: POST /exam/attempt/{id}/save?pause=... (JS ở exam/play.html gọi định kỳ và khi đổi đáp án)
    // Nhận map khóa q<examItemId> (trắc nghiệm) / w<promptId> (Viết); trả thời gian và trạng thái để trình duyệt đồng bộ
    @PostMapping("/exam/attempt/{id}/save") // ← gọi từ: templates/exam/play.html dòng 204
    // Trả JSON (record SaveResult)
    @ResponseBody
    public LearnerExamService.SaveResult save(@PathVariable Long id, // hàm save: lưu (trả LearnerExamService.SaveResult)
                                              jakarta.servlet.http.HttpServletRequest request, // request = request HTTP
                                              @RequestParam(defaultValue = "false") boolean pause, HttpSession session) { // pause = tham số query / form (mặc định false)
        // Gọi LearnerExamService.save(): lưu đáp án (extractAnswers lấy từ form), pause = tạm dừng, submit = false (chưa nộp)
        return service.save(userId(session), id, extractAnswers(request), pause, false); // → LearnerExamService.save() dòng 369 → LearnerExamController.userId() dòng 443 → LearnerExamController.extractAnswers() dòng 265
    }

    // ===== KIỂM TRA ĐÁP ÁN 1 CÂU (AJAX) =====
    // URL: POST /exam/attempt/{id}/check/{key}?selected=... (nút "Kiểm tra" trên câu ở exam/play.html)
    // key = khóa câu (q<examItemId>), selected = số phương án đã chọn; trả QuestionFeedback (đúng/sai, giải thích)
    @PostMapping("/exam/attempt/{id}/check/{key}")
    // Trả JSON
    @ResponseBody
    public com.hottopik.dto.QuestionFeedback check(@PathVariable Long id, @PathVariable String key, // hàm check: kiểm tra (trả com.hottopik.dto.QuestionFeed…)
                                                  @RequestParam int selected, HttpSession session) { // selected = tham số query / form
        // Gọi LearnerExamService.check(): chấm câu, ghi vào checked_answers_json của lượt làm
        return service.check(userId(session), id, key, selected); // → LearnerExamService.check() dòng 507 → LearnerExamController.userId() dòng 443
    }

    // ===== NỘP CA THI / CHUYỂN CA / LƯU VÀ THOÁT =====
    // URL: POST /exam/attempt/{id}/pause (nút "Lưu và thoát") hoặc /exam/attempt/{id}/submit (nút "Nộp phần thi hiện tại")
    // submit: còn ca sau thì chuyển ca (Nghe -> Đọc -> Viết), ca cuối thì hoàn thành và tính điểm
    // pause: lưu thời gian còn lại thực tế, giữ nguyên ca đang làm
    @PostMapping({"/exam/attempt/{id}/pause", "/exam/attempt/{id}/submit"}) // ← gọi từ: templates/exam/play.html dòng 45, templates/exam/play.html dòng 67, templates/exam/play.html dòng 208
    public String finish(@PathVariable Long id, // hàm finish: kết thúc (trả String)
                         HttpSession session, // session = phiên đăng nhập (session)
                         jakarta.servlet.http.HttpServletRequest request, RedirectAttributes flash) { // request = request HTTP; flash = thông báo flash qua redirect
        // Chưa đăng nhập -> trang đăng nhập
        if (AuthHelper.getLoggedInUser(session) == null) return "redirect:/login"; // → AuthHelper.getLoggedInUser() dòng 16
        // URL kết thúc bằng "/submit" = nộp; ngược lại là lưu và thoát
        boolean submit = request.getRequestURI().endsWith("/submit");
        // Gọi LearnerExamService.save(): pause = !submit; UPDATE dbo.exam_attempts (đáp án, ca hiện tại, thời gian còn lại, completed_at)
        LearnerExamService.SaveResult result = service.save(userId(session), id, extractAnswers(request), !submit, submit); // → LearnerExamService.save() dòng 369 → LearnerExamController.userId() dòng 443 → LearnerExamController.extractAnswers() dòng 265
        // Đã hoàn thành toàn bộ bài thi
        if (result.completed()) {
            // Cập nhật số dư Xu trong session (CoinService.syncSessionBalance đọc lại từ DB)
            if (coinService != null) coinService.syncSessionBalance(session); // → CoinService.syncSessionBalance() dòng 395
            // Sang trang kết quả
            return "redirect:/ket-qua/" + id;
        }
        // Chưa làm câu nào -> không lưu tiến độ
        if (result.noProgress()) {
            // Thông báo cho người học
            flash.addFlashAttribute("examMessage", "Bạn chưa làm câu nào nên tiến độ sẽ không được lưu.");
        // Nộp xong 1 ca nhưng còn ca sau
        } else if (submit && !result.completed()) {
            // Thông báo chuyển ca
            flash.addFlashAttribute("examMessage", "Đã hoàn thành phần thi! Đang chuyển sang kỹ năng tiếp theo.");
        }
        // Quay về URL service chỉ định (trang làm bài ca tiếp theo, hoặc thư viện đề khi lưu và thoát)
        return "redirect:" + result.backUrl();
    }

    // ===== GỬI BÀI VIẾT CHO GIÁO VIÊN CHẤM =====
    // URL: POST /exam/attempt/{id}/submit-teacher (nộp bài kèm gửi giáo viên, từ exam/play.html)
    //   hoặc /exam/attempt/{id}/send-teacher (gửi sau khi đã có kết quả, từ exam/result.html)
    // Việc gửi giáo viên có tốn Xu, nên sau khi gửi đồng bộ lại số dư Xu trong session
    @PostMapping({"/exam/attempt/{id}/submit-teacher", "/exam/attempt/{id}/send-teacher"}) // ← gọi từ: templates/exam/play.html dòng 210
    public String sendTeacher(@PathVariable Long id, // hàm sendTeacher: gửi giáo viên (trả String)
                              HttpSession session, // session = phiên đăng nhập (session)
                              jakarta.servlet.http.HttpServletRequest request, RedirectAttributes flash) { // request = request HTTP; flash = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // "/submit-teacher" = nộp bài đồng thời gửi; "/send-teacher" = chỉ gửi bài đã nộp
        boolean submit = request.getRequestURI().endsWith("/submit-teacher");
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi LearnerExamService.sendWritingToTeacher(): (nếu submit thì nộp bài) rồi tạo bài nộp chờ giáo viên chấm
            service.sendWritingToTeacher(user, id, extractAnswers(request), submit); // → LearnerExamService.sendWritingToTeacher() dòng 292 → LearnerExamController.extractAnswers() dòng 265
            // Nộp kèm gửi -> đồng bộ số dư Xu trong session
            if (submit && coinService != null) coinService.syncSessionBalance(session); // → CoinService.syncSessionBalance() dòng 395
            // Thông báo thành công
            flash.addFlashAttribute("successMessage", "Đã gửi bài viết cho Giáo viên. Bạn sẽ nhận thông báo khi có kết quả.");
            // Sang trang kết quả
            return "redirect:/ket-qua/" + id;
        } catch (ExamDomainException | IllegalArgumentException ex) { // nếu gặp lỗi ExamDomainException | IllegalArgumentException
            // Lỗi (không đủ Xu, đã gửi rồi...) -> hiện thông báo
            flash.addFlashAttribute("errorMessage", ex.getMessage());
            // Quay lại trang làm bài (nếu đang nộp) hoặc trang kết quả
            return "redirect:" + (submit ? "/lam-bai/" : "/ket-qua/") + id;
        }
    }

    // ===== TRANG KẾT QUẢ: AI CHẤM THAM KHẢO BÀI VIẾT =====
    // URL: POST /exam/attempt/{id}/ai-grade (nút "AI chấm tham khảo" ở exam/result.html); promptId = 1 câu, bỏ trống = mọi câu
    // Chỉ chấm câu đã gửi Giáo viên, đang chờ nhận chấm và chưa có điểm AI (LearnerExamService.gradeWritingWithAi)
    @PostMapping("/exam/attempt/{id}/ai-grade") // ← gọi từ: templates/exam/result.html dòng 241, templates/exam/result.html dòng 242, templates/exam/result.html dòng 623, templates/exam/result.html dòng 624
    public String aiGrade(@PathVariable Long id, // id lượt làm
                          @RequestParam(required = false) Long promptId, // câu Viết cần chấm (null = tất cả)
                          HttpSession session, RedirectAttributes flash) { // session đăng nhập; flash = thông báo qua redirect
        UserDTO user = AuthHelper.getLoggedInUser(session); // người dùng đang đăng nhập → AuthHelper.getLoggedInUser() dòng 16
        if (user == null) return "redirect:/login"; // chưa đăng nhập -> trang đăng nhập → AuthController.login() dòng 75
        try { // bắt lỗi nghiệp vụ
            int graded = service.gradeWritingWithAi(user.getId(), id, promptId); // AI chấm các câu đang chờ Giáo viên → LearnerExamService.gradeWritingWithAi() dòng 640
            if (graded > 0) flash.addFlashAttribute("successMessage", "AI đã chấm tham khảo " + graded + " câu Viết. Điểm chính thức vẫn là điểm Giáo viên chấm."); // thành công
            else flash.addFlashAttribute("errorMessage", "Chưa chấm AI được: bạn đã dùng hết lượt AI chấm hôm nay hoặc không còn câu nào đang chờ Giáo viên."); // không chấm được câu nào
        } catch (ExamDomainException | IllegalArgumentException ex) { // lượt chưa nộp / không thuộc học viên
            flash.addFlashAttribute("errorMessage", ex.getMessage()); // báo lỗi
        }
        return "redirect:/ket-qua/" + id; // quay lại trang kết quả
    }

    // Hàm phụ: lấy đáp án từ toàn bộ tham số form thành map khóa -> giá trị
    // Một khóa có nhiều giá trị (vd radio + ô ẩn) thì lấy giá trị KHÔNG rỗng đầu tiên
    // [Luồng] Gọi từ: LearnerExamController.save() dòng 163, LearnerExamController.finish() dòng 191, LearnerExamController.sendTeacher() dòng 228
    private static Map<String, String> extractAnswers(jakarta.servlet.http.HttpServletRequest request) {
        // Map kết quả, giữ thứ tự tham số
        Map<String, String> map = new LinkedHashMap<>();
        // Duyệt từng tham số k với mảng giá trị vals
        request.getParameterMap().forEach((k, vals) -> {
            // Có ít nhất 1 giá trị
            if (vals != null && vals.length > 0) {
                // Mặc định rỗng (chưa chọn)
                String chosen = "";
                // Tìm giá trị không rỗng đầu tiên
                for (String v : vals) {
                    // Giá trị có nội dung
                    if (v != null && !v.isBlank()) {
                        // Lấy giá trị này
                        chosen = v;
                        // Dừng tìm
                        break;
                    }
                }
                // Ghi vào map
                map.put(k, chosen);
            }
        });
        // Trả map đáp án cho service
        return map;
    }

    // ===== GỬI 1 CÂU VIẾT CHO GIÁO VIÊN =====
    // URL: POST /exam/attempt/{id}/send-teacher-q?promptId=... (nút gửi trên từng câu Viết ở exam/result.html)
    @PostMapping("/exam/attempt/{id}/send-teacher-q")
    public String sendTeacherQ(@PathVariable Long id, // hàm sendTeacherQ: gửi giáo viên Q (trả String)
                               @RequestParam Long promptId, // promptId = tham số query / form
                               HttpSession session, // session = phiên đăng nhập (session)
                               RedirectAttributes flash) { // flash = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi LearnerExamService.sendSingleWritingToTeacher(): gửi riêng câu Viết promptId của lượt id
            service.sendSingleWritingToTeacher(user, id, promptId); // → LearnerExamService.sendSingleWritingToTeacher() dòng 349
            // Thông báo thành công
            flash.addFlashAttribute("successMessage", "Đã gửi câu viết cho Giáo viên.");
        } catch (ExamDomainException | IllegalArgumentException ex) { // nếu gặp lỗi ExamDomainException | IllegalArgumentException
            // Lỗi -> hiện thông báo
            flash.addFlashAttribute("errorMessage", ex.getMessage());
        }
        // Luôn quay về trang kết quả
        return "redirect:/ket-qua/" + id;
    }

    // ===== TRANG KẾT QUẢ THI THỬ =====
    // URL: GET /ket-qua/{id} hoặc /exam/attempt/{id}/result
    // Gọi từ: finish() sau khi nộp ca cuối, hoặc link trong Lịch sử thi
    // Chỉ nạp lượt đã hoàn thành của chính người dùng; tính điểm chuẩn TOPIK I (200đ) / TOPIK II (300đ) và cấp đạt được
    // Trả về view exam/result.html: bảng điểm, tab lọc kỹ năng, giải thích từng câu, nút gửi bài Viết cho giáo viên
    @GetMapping({"/ket-qua/{id}", "/exam/attempt/{id}/result"}) // ← gọi từ: templates/exam/play.html dòng 206, templates/exam/result.html dòng 761, templates/learner/dashboard.html dòng 87, templates/progress/index.html dòng 504
    public String result(@PathVariable Long id, HttpSession session, Model model) { // hàm result: kết quả (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Gọi LearnerExamService.result(): nạp lượt đã hoàn thành + câu hỏi + đáp án đã chọn
        LearnerExamService.Paper paper = service.result(user.getId(), id); // → LearnerExamService.result() dòng 283
        // Thuộc tính chung (hàm common() cuối file)
        common(model, user, paper); // → LearnerExamController.common() dòng 452
        // Gọi LearnerExamService.writingReviews(): kết quả chấm (AI/giáo viên) của từng câu Viết trong lượt này, theo promptId
        var reviews = service.writingReviews(user.getId(), id); // → LearnerExamService.writingReviews() dòng 322
        // Gọi LearnerExamService.sentToTeacherByPrompt(): các câu Viết người dùng đã gửi giáo viên, theo promptId
        var sentByPrompt = service.sentToTeacherByPrompt(user.getId()); // → LearnerExamService.sentToTeacherByPrompt() dòng 344
        // Cùng một quy tắc với lúc gửi (WritingSubmissionService.examSendBlockReason) để nút hiện đúng khi được gửi.
        // Map promptId -> có được gửi giáo viên không
        java.util.Map<Long, Boolean> canSendByPrompt = new java.util.HashMap<>();
        // Duyệt từng câu Viết của bài
        for (var q : paper.writing())
            // examSendBlockReason trả null = không bị chặn = được gửi
            canSendByPrompt.put(q.id(), com.hottopik.service.WritingSubmissionService.examSendBlockReason(
                    reviews.get(q.id()), sentByPrompt.get(q.id()), q.no(), q.selected()) == null); // gọi reviews.get()
        // Kết quả chấm câu Viết
        model.addAttribute("writingReviews", reviews);
        // Trạng thái đã gửi giáo viên
        model.addAttribute("sentByPrompt", sentByPrompt);
        // Câu nào được gửi
        model.addAttribute("canSendByPrompt", canSendByPrompt);
        // Có ít nhất 1 câu được gửi -> hiện nút gửi chung
        model.addAttribute("canSendWriting", canSendByPrompt.containsValue(true));

        // Các câu được tính điểm lúc bấm "Kiểm tra" khi làm bài
        java.util.Map<String, String> creditedAnswers = com.hottopik.service.exam.CheckedAnswers.read(paper.attempt().getCreditedAnswersJson());
        // Gọi ExamScoreCalculator.calculate(): điểm từng kỹ năng (Nghe, Đọc, Viết), tổng điểm, cấp TOPIK đạt được
        com.hottopik.dto.ExamScoreDTO scoreSummary = com.hottopik.service.exam.ExamScoreCalculator.calculate(paper, reviews, creditedAnswers, sentByPrompt);
        // Gọi LearnerExamService.allWritingReviewsByAttempt(): kết quả chấm Viết của mọi lượt (dùng cho lịch sử điểm)
        var allReviews = service.allWritingReviewsByAttempt(user.getId()); // → LearnerExamService.allWritingReviewsByAttempt() dòng 330
        // Gọi ExamScoreCalculator.calculateHistory(): các lượt làm đề này trước đây kèm điểm, để so sánh
        java.util.List<com.hottopik.dto.ExamScoreDTO.HistoryItem> historyItems = com.hottopik.service.exam.ExamScoreCalculator.calculateHistory(paper, scoreSummary, allReviews);
        // Bảng điểm
        // [Luồng] Đưa bảng điểm vào Model tên "scoreSummary" → exam/result.html đọc ${scoreSummary.gradeBadge}, ${scoreSummary.totalEarnedScore}…
        model.addAttribute("scoreSummary", scoreSummary);
        // Lịch sử các lượt
        model.addAttribute("historyItems", historyItems);
        // Trả về template src/main/resources/templates/exam/result.html
        return "exam/result"; // → templates/exam/result.html
    }

    // ===== FILE MEDIA CỦA ĐỀ THI (AUDIO/ẢNH) =====
    // URL: GET /exam/media/{sourceId}/{filename} (thẻ <audio>/<img> trong exam/play.html và exam/result.html)
    // Mẫu thứ 2 "/**" bắt tên file có dấu "/" bên trong
    @GetMapping({"/exam/media/{sourceId}/{filename:.+}", "/exam/media/{sourceId}/**"})
    public void media(@PathVariable Long sourceId, // hàm media: media
                      @PathVariable(required = false) String filename, // filename = lấy từ đường dẫn URL (không bắt buộc)
                      @RequestHeader(value = "Range", required = false) String range, // range = đọc từ header HTTP (không bắt buộc)
                      jakarta.servlet.http.HttpServletRequest request, // request = request HTTP
                      HttpSession session, HttpServletResponse response) throws IOException { // session = phiên đăng nhập (session); response = response HTTP
        // Gọi LearnerExamService.canReadMedia(): người dùng có quyền xem media của nguồn đề này không (vd đề VIP)
        if (!service.canReadMedia(userId(session), sourceId)) { // → LearnerExamService.canReadMedia() dòng 681 → LearnerExamController.userId() dòng 443
            // Không có quyền -> HTTP 403
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            // Dừng
            return;
        }
        // Khớp mẫu "/**" thì không có biến filename -> tự cắt từ URL
        if (filename == null || filename.isBlank()) {
            // URL đầy đủ của request
            String uri = request.getRequestURI();
            // Phần đầu cố định
            String prefix = "/exam/media/" + sourceId + "/";
            // Vị trí phần đầu trong URL
            int idx = uri.indexOf(prefix);
            // Tìm thấy
            if (idx >= 0) {
                // Tên file = phần sau tiền tố
                filename = uri.substring(idx + prefix.length());
            }
        }
        // Gọi ExamImportService.findMedia(): tìm bản ghi media theo nguồn đề + tên file
        Optional<MediaAsset> asset = imports.findMedia(sourceId, filename); // → ExamImportService.findMedia() dòng 3662
        // Không có bản ghi
        if (asset.isEmpty()) {
            // HTTP 404
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            // Dừng
            return;
        }
        // Đường dẫn file trên đĩa (data/storage/sources/{id}/media/...)
        Path path = imports.mediaPath(asset.get()); // → ExamImportService.mediaPath() dòng 3715
        // File không tồn tại trên đĩa
        if (!Files.exists(path)) {
            // HTTP 404
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            // Dừng
            return;
        }
        // Gọi MediaResponses.play(): ghi file ra response, hỗ trợ header Range để tua audio
        MediaResponses.play(path, filename, asset.get().getKind(), range, response); // → MediaResponses.play() dòng 41
    }

    // Bắt mọi ExamDomainException ném ra trong controller này: hiện thông báo và quay về thư viện đề
    // [Luồng] Spring tự gọi khi một hàm trong controller này ném ExamDomainException.class
    @ExceptionHandler(ExamDomainException.class)
    public String domainError(ExamDomainException e, RedirectAttributes flash) { // hàm domainError: domain Error (trả String)
        // Thông báo lỗi nghiệp vụ
        flash.addFlashAttribute("examError", e.getMessage());
        // Quay về thư viện đề
        return "redirect:/exam";
    }

    // Nút mẫu cũ trỏ tới mã kiểu mock-91-resume. Spring không đổi được sang số nên trước đây ra trang lỗi.
    // Bắt lỗi id không phải số trong URL: hiện thông báo thân thiện thay vì trang lỗi
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public String unknownExam(RedirectAttributes flash) { // hàm unknownExam: unknown đề thi (trả String)
        // Thông báo mã bài không còn
        flash.addFlashAttribute("examError", "Đề này không mở được vì mã bài không còn trong hệ thống. Hãy chọn một đề trong thư viện.");
        // Quay về thư viện đề
        return "redirect:/exam";
    }

    // Hàm phụ: lấy id người dùng từ session; chưa đăng nhập thì null (service sẽ tự từ chối)
    // [Luồng] Gọi từ: LearnerExamController.save() dòng 163, LearnerExamController.check() dòng 175, LearnerExamController.finish() dòng 191, LearnerExamController.media() dòng 379
    private static Long userId(HttpSession session) {
        // Người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Trả id hoặc null
        return user == null ? null : user.getId();
    }

    // Hàm phụ: đưa các thuộc tính dùng chung cho cả trang làm bài (play) và trang kết quả (result)
    // [Luồng] Gọi từ: LearnerExamController.play() dòng 141, LearnerExamController.result() dòng 330
    private static void common(Model model, UserDTO user, LearnerExamService.Paper paper) {
        // Toàn bộ dữ liệu bài thi
        model.addAttribute("paper", paper);
        // JSON các câu đã kiểm tra
        model.addAttribute("checkedAnswersJson", paper.attempt().getCheckedAnswersJson());
        // Các câu được tính điểm lúc kiểm tra
        model.addAttribute("creditedAnswers",com.hottopik.service.exam.CheckedAnswers.read(paper.attempt().getCreditedAnswersJson()));
        // Người dùng hiện tại
        model.addAttribute("currentUser", user);
        // Tiêu đề tab = tên đề
        model.addAttribute("pageTitle", paper.title() + " · HOT TOPIK");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "exam");
        // Gọi QuestionTypeCatalog.sections(): các phần thi theo cấp TOPIK I/II (để chia nhóm câu)
        model.addAttribute("sections", QuestionTypeCatalog.sections(paper.track())); // → QuestionTypeCatalog.sections() dòng 213
        // Link quay lại đúng cấp độ/loại đề trong thư viện (hàm back() bên dưới)
        model.addAttribute("backUrl", back(paper)); // → LearnerExamController.back() dòng 481
        // Đề thi của lượt làm (có thể null)
        Exam exam = paper.attempt() != null ? paper.attempt().getExam() : null;
        // Gọi LearnerExamService.availableSkills(): các kỹ năng có trong đề (Nghe/Đọc/Viết)
        java.util.List<Skill> availableSkills = LearnerExamService.availableSkills(exam); // → LearnerExamService.availableSkills() dòng 749
        // Danh sách kỹ năng cho tab lọc
        model.addAttribute("availableSkills", availableSkills);
        // Đề Full nhiều kỹ năng -> giao diện chia ca
        model.addAttribute("isMultiSkill", availableSkills.size() > 1 && paper.kind() == ExamKind.FULL);
    }

    // Hàm phụ: dựng URL quay lại thư viện đề, vd "/exam?track=I&kind=full"
    // [Luồng] Gọi từ: LearnerExamController.common() dòng 468
    private static String back(LearnerExamService.Paper paper) {
        // track = I hoặc II; kind = loại đề viết thường (full, skill...)
        return "/exam?track=" + (paper.track() == Track.TOPIK_I ? "I" : "II")
                + "&kind=" + paper.kind().name().toLowerCase(java.util.Locale.ROOT); // tiếp biểu thức của dòng trên
    }
}
