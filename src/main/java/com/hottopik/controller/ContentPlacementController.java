// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Service ghi nhật ký thao tác (audit log) của hệ thống
import com.hottopik.service.AdminSystemService;
// Service bài kiểm tra trình độ đầu vào (cấu trúc đề, bốc câu, chấm)
import com.hottopik.service.PlacementService;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Hằng vai trò (ROLE_CONTENT, ROLE_ADMIN...) và thông tin người thao tác
import com.hottopik.service.exam.Actor;
// Ngoại lệ nghiệp vụ có thông báo tiếng Việt
import com.hottopik.service.exam.ExamDomainException;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Request HTTP (đọc toàn bộ tham số form)
import jakarta.servlet.http.HttpServletRequest;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// Ánh xạ request GET
import org.springframework.web.bind.annotation.GetMapping;
// Ánh xạ request POST
import org.springframework.web.bind.annotation.PostMapping;
// Tiền tố URL chung của lớp
import org.springframework.web.bind.annotation.RequestMapping;
// Lấy tham số form/query
import org.springframework.web.bind.annotation.RequestParam;
// Gửi thông báo flash sang trang sau redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Map giữ thứ tự thêm vào
import java.util.LinkedHashMap;
// Kiểu map key-value
import java.util.Map;

// Controller cho Content Manager chốt cấu trúc 10 câu Nghe + 10 câu Đọc của từng bài kiểm tra trình độ
// (URL /content/placement, menu "Đề kiểm tra trình độ" ở cổng Content)
@Controller
// Mọi URL trong lớp này bắt đầu bằng /content/placement (RoleSecurityInterceptor chỉ cho Content Manager vào)
@RequestMapping("/content/placement")
public class ContentPlacementController { // khai báo class ContentPlacementController

    // Service bài kiểm tra trình độ, tiêm qua constructor
    private final PlacementService placement;

    // Tiêm service nhật ký nếu có (không bắt buộc)
    @Autowired(required = false)
    // Service ghi audit log
    private AdminSystemService adminSystemService;

    // Constructor: Spring truyền PlacementService vào
    // [Luồng] Constructor: Spring tự tạo bean ContentPlacementController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public ContentPlacementController(PlacementService placement) {
        // Gán service bài kiểm tra trình độ
        this.placement = placement;
    }

    // ===== TRANG SOẠN CẤU TRÚC ĐỀ KIỂM TRA TRÌNH ĐỘ =====
    // URL: GET /content/placement
    // Trả về view content/placement/editor.html: mỗi bài (theo track) có bảng số câu cho từng dạng Nghe/Đọc
    @GetMapping // ← gọi từ: templates/admin/vocabulary.html dòng 168, templates/content/dashboard.html dòng 149, templates/content/dashboard.html dòng 879, templates/content/grammar.html dòng 259 … (+4)
    public String editor(HttpSession session, Model model) { // hàm editor: editor (trả String)
        // Lấy người dùng có quyền xem (hàm viewer() bên dưới)
        UserDTO user = viewer(session); // → ContentPlacementController.viewer() dòng 159
        // Không có quyền -> hàm denied() quyết định chuyển về /login hay /today
        if (user == null) return denied(session); // → ContentPlacementController.denied() dòng 170
        // Người dùng hiện tại cho thanh bên của cổng Content
        model.addAttribute("currentUser", user);
        // Chỉ Content Manager được sửa (canEdit = true) để template bật/tắt các ô nhập
        model.addAttribute("canEdit", Actor.ROLE_CONTENT.equalsIgnoreCase(user.getRole()));
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Đề kiểm tra trình độ");
        // Gọi PlacementService.editor(): mỗi bài kiểm tra kèm số câu đã chốt cho từng dạng và số câu có sẵn trong ngân hàng
        model.addAttribute("papers", placement.editor()); // → PlacementService.editor() dòng 89
        // Trả về template src/main/resources/templates/content/placement/editor.html
        return "content/placement/editor"; // → templates/content/placement/editor.html
    }

    // ===== LƯU CẤU TRÚC ĐỀ =====
    // URL: POST /content/placement (form ở content/placement/editor.html)
    // Dữ liệu form: paper = mã bài; các field còn lại: <mã dạng> = <số câu>
    @PostMapping // ← gọi từ: templates/content/placement/editor.html dòng 34
    public String save(@RequestParam String paper, HttpServletRequest request, HttpSession session, RedirectAttributes flash) { // hàm save: lưu (trả String)
        // Lấy người dùng có quyền xem
        UserDTO user = viewer(session); // → ContentPlacementController.viewer() dòng 159
        // Không có quyền -> chuyển hướng
        if (user == null) return denied(session); // → ContentPlacementController.denied() dòng 170
        // Chỉ Content Manager được lưu
        if (!Actor.ROLE_CONTENT.equalsIgnoreCase(user.getRole())) {
            // Thông báo lỗi hiện ở trang soạn
            flash.addFlashAttribute("flashError", "Chỉ Content Manager sửa được cấu trúc đề.");
            // Quay lại trang soạn
            return "redirect:/content/placement"; // → ContentPlacementController.editor() dòng 68
        }
        // Map <mã dạng, số câu> đọc từ form, giữ thứ tự
        Map<String, Integer> counts = new LinkedHashMap<>();
        // Duyệt toàn bộ tham số của form
        request.getParameterMap().forEach((key, values) -> {
            // Bỏ qua field "paper" và field rỗng
            if ("paper".equals(key) || values.length == 0 || values[0].isBlank()) return;
            try { // bắt lỗi cho khối lệnh bên dưới
                // Chuyển giá trị sang số nguyên và lưu theo mã dạng
                counts.put(key, Integer.parseInt(values[0]));
            } catch (NumberFormatException ignored) { // nếu gặp lỗi NumberFormatException
                // Không phải số thì ghi -1 để PlacementService.save() báo lỗi dữ liệu
                counts.put(key, -1);
            }
        });
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PlacementService.save(): kiểm tra tổng đúng 10 Nghe + 10 Đọc, số câu không vượt ngân hàng, rồi lưu dbo.placement_lines
            placement.save(paper, counts); // → PlacementService.save() dòng 115
            // Có service nhật ký thì ghi lại thao tác
            if (adminSystemService != null) {
                // Tóm tắt các dạng có số câu > 0, ví dụ "I-N1: 2, I-D1: 3"
                String summary = counts.entrySet().stream()
                        // Chỉ giữ dạng có số câu dương
                        .filter(e -> e.getValue() != null && e.getValue() > 0)
                        // Chuyển thành chuỗi "mã: số"
                        .map(e -> e.getKey() + ": " + e.getValue())
                        // Nối bằng dấu phẩy
                        .collect(java.util.stream.Collectors.joining(", "));
                // Gọi AdminSystemService.logAction(): ghi 1 dòng vào nhật ký thao tác (xem ở trang Nhật ký)
                adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                        // Tên người thao tác
                        user.getFullName(),
                        // Vai trò người thao tác
                        user.getRole(),
                        // Mã hành động
                        "UPDATE_PLACEMENT",
                        // Phân hệ
                        "PLACEMENT",
                        // Mô tả chi tiết kèm tóm tắt số câu
                        "Cập nhật cấu trúc Đề kiểm tra trình độ (" + paper + ")" + (summary.isEmpty() ? "" : ": " + summary),
                        // Địa chỉ IP (ghi cố định localhost)
                        "127.0.0.1",
                        // Đường dẫn liên quan để mở lại từ nhật ký
                        "/content/placement"
                );
            }
            // Thông báo thành công
            flash.addFlashAttribute("flashOk", "Đã lưu cấu trúc 10 Nghe + 10 Đọc.");
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Dữ liệu không hợp lệ -> hiện thông báo lỗi từ PlacementService
            flash.addFlashAttribute("flashError", e.getMessage());
        }
        // Quay lại trang soạn (editor() ở trên)
        return "redirect:/content/placement"; // → ContentPlacementController.editor() dòng 68
    }

    // Hàm phụ: trả người dùng nếu là Content Manager hoặc Admin, ngược lại null
    // (Admin đã bị RoleSecurityInterceptor chặn khỏi /content trước khi tới đây)
    // [Luồng] Gọi từ: ContentPlacementController.editor() dòng 70, ContentPlacementController.save() dòng 91
    private static UserDTO viewer(HttpSession session) {
        // Lấy người dùng từ session
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> null
        if (user == null) return null;
        // So vai trò với hằng trong Actor
        return Actor.ROLE_CONTENT.equalsIgnoreCase(user.getRole()) ? user : null;
    }

    // Hàm phụ: nơi chuyển hướng khi không có quyền
    // [Luồng] Gọi từ: ContentPlacementController.editor() dòng 72, ContentPlacementController.save() dòng 93
    private static String denied(HttpSession session) {
        // Chưa đăng nhập -> trang đăng nhập; đã đăng nhập nhưng sai vai trò -> trang Hôm nay của học viên
        return AuthHelper.getLoggedInUser(session) == null ? "redirect:/login" : "redirect:/today"; // → AuthHelper.getLoggedInUser() dòng 16
    }
}
