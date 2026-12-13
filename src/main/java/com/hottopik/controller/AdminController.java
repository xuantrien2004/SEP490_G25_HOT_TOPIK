// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Service hệ thống của Admin: ghi và đọc nhật ký kiểm toán (audit log)
import com.hottopik.service.AdminSystemService;
// Service người dùng: danh sách nhân sự, khóa/mở khóa, tạo tài khoản, sửa hồ sơ, đổi mật khẩu
import com.hottopik.service.UserService;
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

// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Map có thể thêm phần tử (dùng làm JSON trả về)
import java.util.HashMap;
// Kiểu map key-value
import java.util.Map;

// Controller Cổng Quản trị viên (Admin): quản lý nhân sự nội bộ, xem audit log, hồ sơ Admin.
// Mọi URL bắt đầu bằng /admin; RoleSecurityInterceptor (config) chặn trước người không phải Admin,
// các hàm bên dưới vẫn tự kiểm tra lại isAdmin()
@Controller
// Tiền tố URL chung cho mọi hàm trong lớp
@RequestMapping("/admin")
public class AdminController { // khai báo class AdminController

    // Service người dùng
    private final UserService userService;
    // Service audit log
    private final AdminSystemService adminSystemService;

    // Constructor: Spring tiêm 2 service vào
    // [Luồng] Constructor: Spring tự tạo bean AdminController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired
    public AdminController(UserService userService, // constructor AdminController
                           AdminSystemService adminSystemService) { // adminSystemService = service admin System
        // Gán service người dùng
        this.userService = userService;
        // Gán service audit log
        this.adminSystemService = adminSystemService;
    }

    // ===== TRANG TỔNG QUAN CỔNG ADMIN =====
    // URL: GET /admin (menu "Quản trị" sau khi Admin đăng nhập)
    // Trả về view admin/dashboard.html: bảng nhân sự nội bộ + nhật ký kiểm toán
    @GetMapping // ← gọi từ: templates/admin/dashboard.html dòng 24, templates/admin/profile.html dòng 22, templates/admin/profile.html dòng 61, templates/admin/profile.html dòng 92 … (+3)
    public String adminDashboard(HttpSession session, Model model) { // hàm adminDashboard: admin bảng điều khiển (trả String)
        // Lấy người dùng đang đăng nhập từ session (AuthHelper đọc thuộc tính "LOGGED_IN_USER")
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // Lấy user đang đăng nhập từ session → AuthHelper.getLoggedInUser() dòng 16

        // Kiểm tra quyền: chỉ Admin mới được vào /admin
        if (currentUser == null) {
            // Chưa đăng nhập -> về trang đăng nhập (AuthController)
            return "redirect:/login"; // Chưa đăng nhập -> về trang login → AuthController.login() dòng 75
        }
        // Không phải Admin -> đưa về đúng cổng của vai trò đó
        if (!currentUser.isAdmin()) {
            // Content Manager -> cổng Nội dung (ContentPortalController)
            if (currentUser.isContentManager()) {
                return "redirect:/content"; // chuyển hướng về /content → ContentPortalController.dashboard() dòng 137
            // Operation Manager -> cổng Vận hành (OperationPortalController)
            } else if (currentUser.isOperationManager()) {
                return "redirect:/operation"; // chuyển hướng về /operation → OperationPortalController.dashboard() dòng 75
            }
            // Còn lại (học viên) -> trang Hôm nay
            return "redirect:/today"; // → LearnerController.today() dòng 119
        }

        // Người dùng hiện tại (navbar, tên Admin)
        model.addAttribute("currentUser", currentUser);
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Cổng Quản trị viên (Administrator) · HOT TOPIK");
        // Gọi UserService.getStaffUsers(): tài khoản nội bộ (Content, Operation, Teacher, Admin) cho bảng nhân sự
        model.addAttribute("staffUsers", userService.getStaffUsers()); // Danh sách nhân sự nội bộ → UserService.getStaffUsers() dòng 807
        // Gọi AdminSystemService.getAuditLogs(): toàn bộ nhật ký kiểm toán, mới nhất trước
        model.addAttribute("auditLogs", adminSystemService.getAuditLogs()); // Nhật ký kiểm toán hệ thống → AdminSystemService.getAuditLogs() dòng 111

        // Trả về template src/main/resources/templates/admin/dashboard.html
        return "admin/dashboard"; // Render template admin/dashboard.html
    }

    // ===== KHÓA / MỞ KHÓA TÀI KHOẢN NHÂN SỰ (AJAX) =====
    // URL: POST /admin/staff/toggle-lock (nút khóa/mở khóa trên bảng nhân sự ở admin/dashboard.html)
    // Đảo trạng thái ACTIVE <-> LOCKED, ghi audit log, trả JSON {success, status, message}
    @PostMapping("/staff/toggle-lock") // ← gọi từ: templates/admin/dashboard.html dòng 821
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleStaffLock( // hàm toggleStaffLock: bật/tắt Staff khóa (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("userId") Long userId, // userId = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Chưa đăng nhập hoặc không phải Admin
        if (currentUser == null || !currentUser.isAdmin()) {
            // Thất bại
            resp.put("success", false);
            // Thông báo từ chối
            resp.put("message", "Từ chối quyền truy cập.");
            // HTTP 403
            return ResponseEntity.status(403).body(resp);
        }

        // Admin không được tự khóa / mở khóa chính mình
        if (userId != null && userId.equals(currentUser.getId())) {
            resp.put("success", false);
            resp.put("message", "Bạn không thể khóa tài khoản của chính mình.");
            return ResponseEntity.badRequest().body(resp); // HTTP 400
        }
        // Admin chỉ quản lý tài khoản nhân sự (học viên do Operation Manager quản lý)
        UserDTO staffTarget = userService.findById(userId).orElse(null); // → UserService.findById() dòng 822
        if (staffTarget == null || !(staffTarget.isAdmin() || staffTarget.isContentManager()
                || staffTarget.isOperationManager() || staffTarget.isMentor())) {
            resp.put("success", false);
            resp.put("message", "Chỉ khóa/mở khóa được tài khoản nhân sự.");
            return ResponseEntity.badRequest().body(resp); // HTTP 400
        }

        // Gọi UserService.toggleUserLock(): đảo trạng thái tài khoản userId trong dbo.users; false nếu không có user
        boolean ok = userService.toggleUserLock(userId); // → UserService.toggleUserLock() dòng 986
        // Đổi trạng thái thành công
        if (ok) {
            // Đọc lại tài khoản để biết trạng thái mới và email
            UserDTO target = userService.findById(userId).orElse(null); // → UserService.findById() dòng 822
            // Trạng thái mới (ACTIVE/LOCKED); không đọc được thì "UNKNOWN"
            String st = target != null ? target.getStatus() : "UNKNOWN";
            // Gọi AdminSystemService.logAction(): ghi 1 dòng audit log (người làm, vai trò, hành động, đối tượng, mô tả, IP)
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "TOGGLE_USER_STATUS", // tiếp chuỗi của dòng trên
                    "USER", // tiếp chuỗi của dòng trên
                    "Đổi trạng thái tài khoản ID " + userId + " (" + (target != null ? target.getEmail() : "") + ") sang " + st, // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );
            // Thành công
            resp.put("success", true);
            // Trạng thái mới để JS đổi nhãn trên bảng
            resp.put("status", st);
            // Thông báo thành công
            resp.put("message", "Đã cập nhật trạng thái nhân sự thành công!");
        } else { // trường hợp còn lại
            // Không có người dùng userId
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Không tìm thấy người dùng.");
        }
        // Trả HTTP 200 (cả trường hợp không tìm thấy, JS đọc cờ success)
        return ResponseEntity.ok(resp);
    }

    // ===== TẠO TÀI KHOẢN NHÂN SỰ NỘI BỘ (AJAX) =====
    // URL: POST /admin/staff/create (form "Thêm nhân sự" trên admin/dashboard.html)
    // Kiểm tra họ tên 2–40 ký tự, email có "@", mật khẩu ≥ 6 ký tự; tạo tài khoản vai trò Content/Operation/Teacher/Admin
    @PostMapping("/staff/create") // ← gọi từ: templates/admin/dashboard.html dòng 750
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> createStaff( // hàm createStaff: tạo Staff (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("fullName") String fullName, // fullName = tham số query / form
            @RequestParam("email") String email, // email = tham số query / form
            @RequestParam("password") String password, // password = tham số query / form
            @RequestParam("role") String role, // role = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Chỉ Admin được tạo nhân sự
        if (currentUser == null || !currentUser.isAdmin()) {
            // Thất bại
            resp.put("success", false);
            // Thông báo từ chối
            resp.put("message", "Từ chối quyền truy cập.");
            // HTTP 403
            return ResponseEntity.status(403).body(resp);
        }

        // Họ tên rỗng hoặc ngoài khoảng 2–40 ký tự
        if (fullName == null || fullName.trim().length() < 2 || fullName.trim().length() > 40) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi họ tên
            resp.put("message", "Họ và tên nhân sự phải từ 2 đến 40 ký tự.");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }

        // Vai trò chỉ được là 1 trong 4 vai trò nhân sự (chấp nhận cả tiền tố ROLE_)
        String staffRole = role == null ? "" : role.trim().toUpperCase().replaceFirst("^ROLE_", "");
        if (!java.util.Set.of("ADMIN", "CONTENT_MANAGER", "OPERATION_MANAGER", "MENTOR").contains(staffRole)) {
            resp.put("success", false);
            resp.put("message", "Vai trò nhân sự không hợp lệ.");
            return ResponseEntity.badRequest().body(resp); // HTTP 400
        }

        // Email rỗng hoặc không có "@"
        if (email == null || email.trim().isEmpty() || !email.contains("@")) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi email
            resp.put("message", "Email không hợp lệ.");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }

        // Mật khẩu ngắn hơn 6 ký tự
        if (password == null || password.trim().length() < 6) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi mật khẩu
            resp.put("message", "Mật khẩu ban đầu phải từ 6 ký tự trở lên.");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }

        // Gọi UserService.createStaffUser(): mã hóa mật khẩu, INSERT dbo.users với vai trò role; false nếu email đã tồn tại
        boolean created = userService.createStaffUser(fullName.trim(), email.trim(), password.trim(), role.trim()); // → UserService.createStaffUser() dòng 385
        // Tạo thành công
        if (created) {
            // Ghi audit log "Tạo nhân sự"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "CREATE_STAFF_USER", // tiếp chuỗi của dòng trên
                    "STAFF", // tiếp chuỗi của dòng trên
                    "Admin tạo tài khoản nhân sự mới: " + email.trim() + " (" + role.trim() + ")", // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );
            // Thành công
            resp.put("success", true);
            // Thông báo thành công; JS tải lại bảng nhân sự
            resp.put("message", "Tạo tài khoản nhân sự " + email.trim() + " thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } else { // trường hợp còn lại
            // Email đã tồn tại
            resp.put("success", false);
            // Thông báo trùng email
            resp.put("message", "Email " + email.trim() + " đã tồn tại trên hệ thống.");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }
    }

    // ==========================================
    // CÁC HÀM HỒ SƠ CÁ NHÂN CỦA ADMIN
    // ==========================================

    // ===== TRANG HỒ SƠ ADMIN =====
    // URL: GET /admin/profile (menu tài khoản trên navbar)
    // Trả về view admin/profile.html kèm 8 dòng nhật ký gần nhất của vai trò Admin
    @GetMapping("/profile") // ← gọi từ: templates/admin/dashboard.html dòng 42, templates/admin/profile.html dòng 40, templates/fragments/navbar.html dòng 207
    public String adminProfile(HttpSession session, Model model) { // hàm adminProfile: admin hồ sơ (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (currentUser == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Không phải Admin -> trang Hôm nay
        if (!currentUser.isAdmin()) {
            return "redirect:/today"; // chuyển hướng về /today → LearnerController.today() dòng 119
        }

        // Người dùng hiện tại (thông tin hồ sơ)
        model.addAttribute("currentUser", currentUser);
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Hồ sơ Quản trị viên (Administrator) · HOT TOPIK");
        // Gọi AdminSystemService.getAuditLogsForRole("ROLE_ADMIN") rồi chỉ lấy 8 dòng đầu (mới nhất)
        model.addAttribute("recentLogs", adminSystemService.getAuditLogsForRole("ROLE_ADMIN") // → AdminSystemService.getAuditLogsForRole() dòng 130
                .stream().limit(8).collect(java.util.stream.Collectors.toList())); // tạo stream
        // Trả về template src/main/resources/templates/admin/profile.html
        return "admin/profile"; // → templates/admin/profile.html
    }

    // ===== CẬP NHẬT HỒ SƠ ADMIN (AJAX, JSON) =====
    // URL: POST /admin/profile/update (nút "Lưu" ở admin/profile.html, gửi body JSON)
    // Lưu DB rồi cập nhật lại đối tượng người dùng trong session để navbar hiện tên mới ngay
    @PostMapping("/profile/update") // ← gọi từ: templates/admin/profile.html dòng 359
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateAdminProfile( // hàm updateAdminProfile: cập nhật Admin hồ sơ (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Chỉ Admin
        if (currentUser == null || !currentUser.isAdmin()) {
            // Thất bại
            resp.put("success", false);
            // Thông báo từ chối
            resp.put("message", "Từ chối quyền truy cập.");
            // HTTP 403
            return ResponseEntity.status(403).body(resp);
        }

        // Họ tên từ body JSON
        String fullName = (String) payload.get("fullName");
        // Số điện thoại
        String phone = (String) payload.get("phone");
        // Link ảnh đại diện
        String avatar = (String) payload.get("avatar");
        // Giới thiệu ngắn
        String bio = (String) payload.get("bio");
        // Chuyên môn
        String specialty = (String) payload.get("specialty");
        // Múi giờ
        String timezone = (String) payload.get("timezone");

        // Họ tên rỗng hoặc ngoài khoảng 2–40 ký tự
        if (fullName == null || fullName.trim().length() < 2 || fullName.trim().length() > 40) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Họ và tên phải từ 2 đến 40 ký tự!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }

        // Gọi UserService.updateUserProfile(): UPDATE dbo.users các trường hồ sơ của Admin
        boolean ok = userService.updateUserProfile(currentUser.getId(), fullName, phone, avatar, bio, specialty, timezone); // → UserService.updateUserProfile() dòng 1052
        // Lưu thành công
        if (ok) {
            // Cập nhật họ tên trên đối tượng trong session
            currentUser.setFullName(fullName.trim());
            // Tên hiển thị = họ tên
            currentUser.setDisplayName(fullName.trim());
            // Có gửi số điện thoại: rỗng thì xóa (null), ngược lại lưu bản đã cắt khoảng trắng
            if (phone != null) currentUser.setPhone(phone.trim().isEmpty() ? null : phone.trim());
            // Tương tự cho ảnh đại diện
            if (avatar != null) currentUser.setAvatar(avatar.trim().isEmpty() ? null : avatar.trim());
            // Tương tự cho giới thiệu
            if (bio != null) currentUser.setBio(bio.trim().isEmpty() ? null : bio.trim());
            // Tương tự cho chuyên môn
            if (specialty != null) currentUser.setSpecialty(specialty.trim().isEmpty() ? null : specialty.trim());
            // Tương tự cho múi giờ
            if (timezone != null) currentUser.setTimezone(timezone.trim().isEmpty() ? null : timezone.trim());

            // Ghi lại đối tượng người dùng vào session (khóa "LOGGED_IN_USER" mà AuthHelper đọc)
            session.setAttribute("LOGGED_IN_USER", currentUser);

            // Ghi audit log "Cập nhật hồ sơ Admin"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "UPDATE_ADMIN_PROFILE", // tiếp chuỗi của dòng trên
                    "ADMIN_PROFILE", // tiếp chuỗi của dòng trên
                    "Cập nhật thông tin hồ sơ Quản trị viên", // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );

            // Thành công
            resp.put("success", true);
            // Người dùng mới để JS cập nhật giao diện
            resp.put("user", currentUser);
            // Thông báo thành công
            resp.put("message", "Đã cập nhật hồ sơ Quản trị viên thành công!");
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

    // ===== XÓA SỐ ĐIỆN THOẠI / KHÔI PHỤC ẢNH ĐẠI DIỆN MẶC ĐỊNH (AJAX) =====
    // URL: POST /admin/profile/clear-field?field=phone|avatar (nút "Xóa" cạnh trường tương ứng ở admin/profile.html)
    @PostMapping("/profile/clear-field") // ← gọi từ: templates/admin/profile.html dòng 386, templates/admin/profile.html dòng 426
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> clearAdminField( // hàm clearAdminField: xóa trống Admin trường (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("field") String field, // field = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Chỉ Admin
        if (currentUser == null || !currentUser.isAdmin()) {
            // Thất bại
            resp.put("success", false);
            // Thông báo từ chối
            resp.put("message", "Từ chối quyền truy cập.");
            // HTTP 403
            return ResponseEntity.status(403).body(resp);
        }
        // Xóa số điện thoại
        if ("phone".equalsIgnoreCase(field)) {
            // Gọi UserService.updateUserProfile() chỉ với phone = "" (service hiểu là xóa); các tham số null = giữ nguyên
            userService.updateUserProfile(currentUser.getId(), null, "", null, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Xóa trên đối tượng trong session
            currentUser.setPhone(null);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", currentUser);
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã xóa số điện thoại khỏi hồ sơ!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        // Khôi phục ảnh đại diện
        } else if ("avatar".equalsIgnoreCase(field)) {
            // Ảnh mặc định sinh từ dịch vụ DiceBear theo email (mỗi email một hình)
            String defaultAvatar = "https://api.dicebear.com/7.x/bottts/svg?seed=" + currentUser.getEmail();
            // Lưu link ảnh mặc định vào DB
            userService.updateUserProfile(currentUser.getId(), null, null, defaultAvatar, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Cập nhật trên đối tượng trong session
            currentUser.setAvatar(defaultAvatar);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", currentUser);
            // Thành công
            resp.put("success", true);
            // Link ảnh mới để JS đổi ảnh trên trang
            resp.put("avatar", defaultAvatar);
            // Thông báo
            resp.put("message", "Đã khôi phục ảnh đại diện mặc định!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        }
        // Tên trường không phải phone/avatar
        resp.put("success", false);
        // Thông báo lỗi
        resp.put("message", "Trường thông tin không hợp lệ.");
        // HTTP 400
        return ResponseEntity.badRequest().body(resp);
    }

    // ===== ĐỔI MẬT KHẨU ADMIN (AJAX, JSON) =====
    // URL: POST /admin/profile/change-password (form đổi mật khẩu ở admin/profile.html)
    // Body JSON: {oldPassword, newPassword}; mật khẩu mới ≥ 6 ký tự; thành công thì ghi audit log nhóm SECURITY
    @PostMapping("/profile/change-password") // ← gọi từ: templates/admin/profile.html dòng 450
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> changeAdminPassword( // hàm changeAdminPassword: đổi Admin mật khẩu (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Chỉ Admin
        if (currentUser == null || !currentUser.isAdmin()) {
            // Thất bại
            resp.put("success", false);
            // Thông báo từ chối
            resp.put("message", "Từ chối quyền truy cập.");
            // HTTP 403
            return ResponseEntity.status(403).body(resp);
        }

        // Mật khẩu hiện tại từ body JSON
        String oldPass = (String) payload.get("oldPassword");
        // Mật khẩu mới
        String newPass = (String) payload.get("newPassword");
        // Mật khẩu mới rỗng hoặc ngắn hơn 6 ký tự
        if (newPass == null || newPass.trim().length() < 6) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Mật khẩu mới phải từ 6 ký tự trở lên!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }

        // Gọi UserService.changePassword(): so mật khẩu cũ với bản mã hóa trong DB, đúng thì lưu mật khẩu mới (đã mã hóa)
        boolean ok = userService.changePassword(currentUser.getId(), oldPass, newPass); // → UserService.changePassword() dòng 1007
        // Đổi thành công
        if (ok) {
            // Ghi audit log nhóm SECURITY
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "CHANGE_ADMIN_PASSWORD", // tiếp chuỗi của dòng trên
                    "SECURITY", // tiếp chuỗi của dòng trên
                    "Đổi mật khẩu tài khoản Administrator thành công", // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã đổi mật khẩu Quản trị viên thành công!");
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
