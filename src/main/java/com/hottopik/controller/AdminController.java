package com.hottopik.controller;

import com.hottopik.dto.UserDTO;
import com.hottopik.service.AdminSystemService;
import com.hottopik.service.UserService;
import com.hottopik.util.AuthHelper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpSession;
import java.util.HashMap;
import java.util.Map;

@Controller
@RequestMapping("/admin")
public class AdminController {

    private final UserService userService;
    private final AdminSystemService adminSystemService;

    @Autowired
    public AdminController(UserService userService,
                           AdminSystemService adminSystemService) {
        this.userService = userService;
        this.adminSystemService = adminSystemService;
    }

    /**
     * Hiển thị trang tổng quan Cổng Quản trị viên (quản lý nhân sự, audit log).
     */
    @GetMapping
    public String adminDashboard(HttpSession session, Model model) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // Lấy user đang đăng nhập từ session

        // Security check: chỉ Admin mới được vào /admin
        if (currentUser == null) {
            return "redirect:/login"; // Chưa đăng nhập -> về trang login
        }
        if (!currentUser.isAdmin()) {
            // Điều hướng đúng cổng nếu là vai trò khác
            if (currentUser.isContentManager()) {
                return "redirect:/content";
            } else if (currentUser.isOperationManager()) {
                return "redirect:/operation";
            }
            return "redirect:/today";
        }

        // Nạp dữ liệu tổng quan cho Dashboard Admin
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("pageTitle", "Cổng Quản trị viên (Administrator) · HOT TOPIK");
        model.addAttribute("staffUsers", userService.getStaffUsers()); // Danh sách nhân sự nội bộ
        model.addAttribute("auditLogs", adminSystemService.getAuditLogs()); // Nhật ký kiểm toán hệ thống

        return "admin/dashboard"; // Render template admin/dashboard.html
    }

    /**
     * Khóa hoặc mở khóa tài khoản nhân sự nội bộ và ghi audit log.
     */
    @PostMapping("/staff/toggle-lock")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleStaffLock(
            @RequestParam("userId") Long userId,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || !currentUser.isAdmin()) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        boolean ok = userService.toggleUserLock(userId);
        if (ok) {
            UserDTO target = userService.findById(userId).orElse(null);
            String st = target != null ? target.getStatus() : "UNKNOWN";
            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "TOGGLE_USER_STATUS",
                    "USER",
                    "Đổi trạng thái tài khoản ID " + userId + " (" + (target != null ? target.getEmail() : "") + ") sang " + st,
                    "127.0.0.1"
            );
            resp.put("success", true);
            resp.put("status", st);
            resp.put("message", "Đã cập nhật trạng thái nhân sự thành công!");
        } else {
            resp.put("success", false);
            resp.put("message", "Không tìm thấy người dùng.");
        }
        return ResponseEntity.ok(resp);
    }

    /**
     * Kiểm tra dữ liệu đầu vào và tạo tài khoản nhân sự nội bộ mới (Content, Operation, Teacher, Admin).
     */
    @PostMapping("/staff/create")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> createStaff(
            @RequestParam("fullName") String fullName,
            @RequestParam("email") String email,
            @RequestParam("password") String password,
            @RequestParam("role") String role,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || !currentUser.isAdmin()) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        if (fullName == null || fullName.trim().length() < 2 || fullName.trim().length() > 40) {
            resp.put("success", false);
            resp.put("message", "Họ và tên nhân sự phải từ 2 đến 40 ký tự.");
            return ResponseEntity.badRequest().body(resp);
        }

        if (email == null || email.trim().isEmpty() || !email.contains("@")) {
            resp.put("success", false);
            resp.put("message", "Email không hợp lệ.");
            return ResponseEntity.badRequest().body(resp);
        }

        if (password == null || password.trim().length() < 6) {
            resp.put("success", false);
            resp.put("message", "Mật khẩu ban đầu phải từ 6 ký tự trở lên.");
            return ResponseEntity.badRequest().body(resp);
        }

        boolean created = userService.createStaffUser(fullName.trim(), email.trim(), password.trim(), role.trim());
        if (created) {
            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "CREATE_STAFF_USER",
                    "STAFF",
                    "Admin tạo tài khoản nhân sự mới: " + email.trim() + " (" + role.trim() + ")",
                    "127.0.0.1"
            );
            resp.put("success", true);
            resp.put("message", "Tạo tài khoản nhân sự " + email.trim() + " thành công!");
            return ResponseEntity.ok(resp);
        } else {
            resp.put("success", false);
            resp.put("message", "Email " + email.trim() + " đã tồn tại trên hệ thống.");
            return ResponseEntity.badRequest().body(resp);
        }
    }

    // ==========================================
    // ADMIN PROFILE ENDPOINTS
    // ==========================================

    /**
     * Hiển thị trang hồ sơ cá nhân của Admin kèm 8 nhật ký thao tác gần nhất.
     */
    @GetMapping("/profile")
    public String adminProfile(HttpSession session, Model model) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        if (currentUser == null) return "redirect:/login";
        if (!currentUser.isAdmin()) {
            return "redirect:/today";
        }

        model.addAttribute("currentUser", currentUser);
        model.addAttribute("pageTitle", "Hồ sơ Quản trị viên (Administrator) · HOT TOPIK");
        model.addAttribute("recentLogs", adminSystemService.getAuditLogsForRole("ROLE_ADMIN")
                .stream().limit(8).collect(java.util.stream.Collectors.toList()));
        return "admin/profile";
    }

    /**
     * Cập nhật thông tin hồ sơ cá nhân của Admin và đồng bộ lại session.
     */
    @PostMapping("/profile/update")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateAdminProfile(
            @RequestBody Map<String, Object> payload,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || !currentUser.isAdmin()) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        String fullName = (String) payload.get("fullName");
        String phone = (String) payload.get("phone");
        String avatar = (String) payload.get("avatar");
        String bio = (String) payload.get("bio");
        String specialty = (String) payload.get("specialty");
        String timezone = (String) payload.get("timezone");

        if (fullName == null || fullName.trim().length() < 2 || fullName.trim().length() > 40) {
            resp.put("success", false);
            resp.put("message", "Họ và tên phải từ 2 đến 40 ký tự!");
            return ResponseEntity.badRequest().body(resp);
        }

        boolean ok = userService.updateUserProfile(currentUser.getId(), fullName, phone, avatar, bio, specialty, timezone);
        if (ok) {
            currentUser.setFullName(fullName.trim());
            currentUser.setDisplayName(fullName.trim());
            if (phone != null) currentUser.setPhone(phone.trim().isEmpty() ? null : phone.trim());
            if (avatar != null) currentUser.setAvatar(avatar.trim().isEmpty() ? null : avatar.trim());
            if (bio != null) currentUser.setBio(bio.trim().isEmpty() ? null : bio.trim());
            if (specialty != null) currentUser.setSpecialty(specialty.trim().isEmpty() ? null : specialty.trim());
            if (timezone != null) currentUser.setTimezone(timezone.trim().isEmpty() ? null : timezone.trim());

            session.setAttribute("LOGGED_IN_USER", currentUser);

            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "UPDATE_ADMIN_PROFILE",
                    "ADMIN_PROFILE",
                    "Cập nhật thông tin hồ sơ Quản trị viên",
                    "127.0.0.1"
            );

            resp.put("success", true);
            resp.put("user", currentUser);
            resp.put("message", "Đã cập nhật hồ sơ Quản trị viên thành công!");
            return ResponseEntity.ok(resp);
        } else {
            resp.put("success", false);
            resp.put("message", "Không thể cập nhật hồ sơ lúc này!");
            return ResponseEntity.badRequest().body(resp);
        }
    }

    /**
     * Xóa số điện thoại hoặc khôi phục ảnh đại diện mặc định trong hồ sơ Admin.
     */
    @PostMapping("/profile/clear-field")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> clearAdminField(
            @RequestParam("field") String field,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();
        if (currentUser == null || !currentUser.isAdmin()) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }
        if ("phone".equalsIgnoreCase(field)) {
            userService.updateUserProfile(currentUser.getId(), null, "", null, null, null, null);
            currentUser.setPhone(null);
            session.setAttribute("LOGGED_IN_USER", currentUser);
            resp.put("success", true);
            resp.put("message", "Đã xóa số điện thoại khỏi hồ sơ!");
            return ResponseEntity.ok(resp);
        } else if ("avatar".equalsIgnoreCase(field)) {
            String defaultAvatar = "https://api.dicebear.com/7.x/bottts/svg?seed=" + currentUser.getEmail();
            userService.updateUserProfile(currentUser.getId(), null, null, defaultAvatar, null, null, null);
            currentUser.setAvatar(defaultAvatar);
            session.setAttribute("LOGGED_IN_USER", currentUser);
            resp.put("success", true);
            resp.put("avatar", defaultAvatar);
            resp.put("message", "Đã khôi phục ảnh đại diện mặc định!");
            return ResponseEntity.ok(resp);
        }
        resp.put("success", false);
        resp.put("message", "Trường thông tin không hợp lệ.");
        return ResponseEntity.badRequest().body(resp);
    }

    /**
     * Đổi mật khẩu tài khoản Admin hiện tại và ghi nhận audit log bảo mật.
     */
    @PostMapping("/profile/change-password")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> changeAdminPassword(
            @RequestBody Map<String, Object> payload,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();
        if (currentUser == null || !currentUser.isAdmin()) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        String oldPass = (String) payload.get("oldPassword");
        String newPass = (String) payload.get("newPassword");
        if (newPass == null || newPass.trim().length() < 6) {
            resp.put("success", false);
            resp.put("message", "Mật khẩu mới phải từ 6 ký tự trở lên!");
            return ResponseEntity.badRequest().body(resp);
        }

        boolean ok = userService.changePassword(currentUser.getId(), oldPass, newPass);
        if (ok) {
            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "CHANGE_ADMIN_PASSWORD",
                    "SECURITY",
                    "Đổi mật khẩu tài khoản Administrator thành công",
                    "127.0.0.1"
            );
            resp.put("success", true);
            resp.put("message", "Đã đổi mật khẩu Quản trị viên thành công!");
            return ResponseEntity.ok(resp);
        } else {
            resp.put("success", false);
            resp.put("message", "Mật khẩu hiện tại không đúng. Vui lòng thử lại!");
            return ResponseEntity.badRequest().body(resp);
        }
    }
}
