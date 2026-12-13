package com.hottopik.controller; // gói controller

import com.hottopik.dto.UserDTO; // người dùng trong session
import com.hottopik.entity.exam.WritingCriterion; // entity tiêu chí chấm Viết
import com.hottopik.service.AdminSystemService; // ghi nhật ký thao tác (audit_logs)
import com.hottopik.service.exam.Actor; // mã vai trò Content Manager
import com.hottopik.service.exam.ExamDomainException; // lỗi nghiệp vụ (dữ liệu không hợp lệ)
import com.hottopik.service.exam.WritingCriterionService; // service tiêu chí chấm Viết
import com.hottopik.util.AuthHelper; // lấy người dùng đăng nhập từ session
import jakarta.servlet.http.HttpServletRequest; // request HTTP (lấy IP ghi nhật ký)
import jakarta.servlet.http.HttpSession; // phiên đăng nhập
import org.springframework.beans.factory.annotation.Autowired; // tiêm bean không bắt buộc
import org.springframework.stereotype.Controller; // Spring MVC controller
import org.springframework.ui.Model; // dữ liệu đưa sang view
import org.springframework.web.bind.annotation.GetMapping; // map GET
import org.springframework.web.bind.annotation.PathVariable; // biến trên URL
import org.springframework.web.bind.annotation.PostMapping; // map POST
import org.springframework.web.bind.annotation.RequestParam; // tham số form
import org.springframework.web.servlet.mvc.support.RedirectAttributes; // thông báo flash qua redirect

// ===== ContentWritingCriteriaController: TRANG QUẢN LÝ TIÊU CHÍ CHẤM KỸ NĂNG VIẾT =====
// URL /content/writing-criteria (RoleSecurityInterceptor chỉ cho Content Manager vào /content/**).
// Content Manager thêm / sửa / xóa tiêu chí câu 51–54; AiGradingService đọc ngay dữ liệu mới khi chấm bài tiếp theo.
@Controller // Spring MVC controller
public class ContentWritingCriteriaController { // khai báo class

    private static final String PAGE = "/content/writing-criteria"; // đường dẫn trang

    private final WritingCriterionService criteria; // service tiêu chí

    // Tiêm service nhật ký nếu có (không bắt buộc)
    @Autowired(required = false)
    // Service ghi nhật ký thao tác Content Manager
    private AdminSystemService adminSystemService;

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean ContentWritingCriteriaController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public ContentWritingCriteriaController(WritingCriterionService criteria) { // Spring truyền service
        this.criteria = criteria; // gán service
    }

    // ===== TRANG DANH SÁCH =====
    // URL: GET /content/writing-criteria (?q=51..54|0 mở sẵn tab câu đó)
    @GetMapping(PAGE) // ← gọi từ: templates/admin/vocabulary.html dòng 157, templates/content/dashboard.html dòng 138, templates/content/grammar.html dòng 248, templates/content/hanja-words.html dòng 137 … (+3)
    public String page(@RequestParam(value = "q", required = false) Integer q, // q = câu đang mở
                       HttpSession session, Model model) { // session = phiên đăng nhập; model = dữ liệu cho view
        UserDTO u = contentManager(session); // Content Manager đang đăng nhập → ContentWritingCriteriaController.contentManager() dòng 122
        if (u == null) return "redirect:/login?unauthorized=1"; // không đủ quyền / chưa đăng nhập → AuthController.login() dòng 75
        model.addAttribute("currentUser", u); // người dùng (thanh bên content-shell)
        model.addAttribute("pageTitle", "Tiêu chí chấm Viết · HOT TOPIK"); // tiêu đề tab
        model.addAttribute("groups", criteria.allGroups()); // nhóm tiêu chí 51, 52, 53, 54, chung 53–54 → WritingCriterionService.allGroups() dòng 62
        model.addAttribute("activeQ", q != null && WritingCriterionService.QUESTION_NOS.contains(q) ? q : 51); // tab mở sẵn
        return "content/writing-criteria"; // template content/writing-criteria.html
    }

    // ===== THÊM =====
    // URL: POST /content/writing-criteria/create (form "Thêm tiêu chí" của từng tab gửi kèm câu của tab đó)
    @PostMapping(PAGE + "/create") // ← gọi từ: templates/content/writing-criteria.html dòng 87
    public String create(@RequestParam int questionNo, // câu của tab đang thêm (51..54, 0 = chung 53–54), không chọn trên form
                         @RequestParam String title, // tên tiêu chí
                         @RequestParam String content, // mô tả
                         @RequestParam(required = false) Integer maxScore, // điểm tối đa (trống = hướng dẫn)
                         @RequestParam(required = false) Integer sortOrder, // thứ tự hiển thị
                         HttpSession session, HttpServletRequest request, RedirectAttributes ra) { // session, request, flash
        UserDTO u = contentManager(session); // Content Manager đang đăng nhập → ContentWritingCriteriaController.contentManager() dòng 122
        if (u == null) return "redirect:/login?unauthorized=1"; // không đủ quyền → AuthController.login() dòng 75
        try { // bắt lỗi dữ liệu
            WritingCriterion c = criteria.create(questionNo, title, content, maxScore, sortOrder, u.getFullName()); // INSERT → WritingCriterionService.create() dòng 136
            log(u, request, "CREATE_WRITING_CRITERION", "Thêm tiêu chí \"" + c.getTitle() + "\" (" + WritingCriterionService.labelOf(questionNo) + ")", questionNo); // ghi nhật ký → ContentWritingCriteriaController.log() dòng 129 → WritingCriterionService.labelOf() dòng 54
            ra.addFlashAttribute("flashOk", "Đã thêm tiêu chí \"" + c.getTitle() + "\"."); // thông báo thành công
        } catch (ExamDomainException e) { // dữ liệu không hợp lệ
            ra.addFlashAttribute("flashError", e.getMessage()); // thông báo lỗi
        }
        return "redirect:" + PAGE + "?q=" + questionNo; // quay lại tab câu vừa thao tác
    }

    // ===== SỬA =====
    // URL: POST /content/writing-criteria/{id}/update (không đổi được câu áp dụng)
    @PostMapping(PAGE + "/{id}/update") // ← gọi từ: templates/content/writing-criteria.html dòng 188
    public String update(@PathVariable Long id, // id tiêu chí
                         @RequestParam String title, // tên tiêu chí
                         @RequestParam String content, // mô tả
                         @RequestParam(required = false) Integer maxScore, // điểm tối đa (trống = hướng dẫn)
                         @RequestParam(required = false) Integer sortOrder, // thứ tự hiển thị
                         HttpSession session, HttpServletRequest request, RedirectAttributes ra) { // session, request, flash
        UserDTO u = contentManager(session); // Content Manager đang đăng nhập → ContentWritingCriteriaController.contentManager() dòng 122
        if (u == null) return "redirect:/login?unauthorized=1"; // không đủ quyền → AuthController.login() dòng 75
        int q = 51; // tab quay về mặc định (khi không tìm thấy tiêu chí)
        try { // bắt lỗi dữ liệu
            WritingCriterion c = criteria.update(id, title, content, maxScore, sortOrder, u.getFullName()); // UPDATE (giữ câu áp dụng) → WritingCriterionService.update() dòng 145
            q = c.getQuestionNo(); // câu của tiêu chí vừa sửa
            log(u, request, "UPDATE_WRITING_CRITERION", "Sửa tiêu chí \"" + c.getTitle() + "\" (" + WritingCriterionService.labelOf(q) + ")", q); // ghi nhật ký → ContentWritingCriteriaController.log() dòng 129 → WritingCriterionService.labelOf() dòng 54
            ra.addFlashAttribute("flashOk", "Đã lưu tiêu chí \"" + c.getTitle() + "\"."); // thông báo thành công
        } catch (ExamDomainException e) { // dữ liệu không hợp lệ / không tìm thấy
            ra.addFlashAttribute("flashError", e.getMessage()); // thông báo lỗi
            q = criteria.questionNoOf(id); // vẫn quay về đúng tab của tiêu chí (nếu còn) → WritingCriterionService.questionNoOf() dòng 154
        }
        return "redirect:" + PAGE + "?q=" + q; // quay lại tab câu
    }

    // ===== XÓA =====
    // URL: POST /content/writing-criteria/{id}/delete
    @PostMapping(PAGE + "/{id}/delete") // ← gọi từ: templates/content/writing-criteria.html dòng 174
    public String delete(@PathVariable Long id, // id tiêu chí
                         HttpSession session, HttpServletRequest request, RedirectAttributes ra) { // session, request, flash
        UserDTO u = contentManager(session); // Content Manager đang đăng nhập → ContentWritingCriteriaController.contentManager() dòng 122
        if (u == null) return "redirect:/login?unauthorized=1"; // không đủ quyền → AuthController.login() dòng 75
        int q = 51; // tab quay về mặc định
        try { // bắt lỗi
            WritingCriterion c = criteria.delete(id); // DELETE → WritingCriterionService.delete() dòng 161
            q = c.getQuestionNo(); // tab của tiêu chí vừa xóa
            log(u, request, "DELETE_WRITING_CRITERION", "Xóa tiêu chí \"" + c.getTitle() + "\" (" + WritingCriterionService.labelOf(q) + ")", q); // ghi nhật ký → ContentWritingCriteriaController.log() dòng 129 → WritingCriterionService.labelOf() dòng 54
            ra.addFlashAttribute("flashOk", "Đã xóa tiêu chí \"" + c.getTitle() + "\"."); // thông báo thành công
        } catch (ExamDomainException e) { // không tìm thấy
            ra.addFlashAttribute("flashError", e.getMessage()); // thông báo lỗi
        }
        return "redirect:" + PAGE + "?q=" + q; // quay lại tab câu
    }

    // Hàm phụ: trả người dùng nếu là Content Manager, ngược lại null
    // [Luồng] Gọi từ: ContentWritingCriteriaController.page() dòng 47, ContentWritingCriteriaController.create() dòng 65, ContentWritingCriteriaController.update() dòng 86, ContentWritingCriteriaController.delete() dòng 106
    private static UserDTO contentManager(HttpSession session) {
        UserDTO u = AuthHelper.getLoggedInUser(session); // người dùng đăng nhập → AuthHelper.getLoggedInUser() dòng 16
        return u != null && Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole()) ? u : null; // chỉ Content Manager
    }

    // Hàm phụ: ghi 1 dòng nhật ký thao tác (bấm dòng nhật ký sẽ mở đúng tab câu)
    // [Luồng] Gọi từ: ContentWritingCriteriaController.create() dòng 69, ContentWritingCriteriaController.update() dòng 92, ContentWritingCriteriaController.delete() dòng 112
    private void log(UserDTO u, HttpServletRequest request, String action, String details, int questionNo) {
        if (adminSystemService == null) return; // không có service nhật ký
        adminSystemService.logAction(u.getFullName(), u.getRole(), action, "WRITING_CRITERIA", details, // người làm, vai trò, hành động, đối tượng, mô tả → AdminSystemService.logAction() dòng 157
                request.getRemoteAddr(), PAGE + "?q=" + questionNo); // IP, đường dẫn nguồn
    }
}
