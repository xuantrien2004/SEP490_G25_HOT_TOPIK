package com.hottopik.util; // gói tiện ích

import com.hottopik.dto.UserDTO; // DTO user lưu trong session

import jakarta.servlet.http.HttpSession; // session HTTP

// ===== AuthHelper: LẤY USER ĐĂNG NHẬP + KIỂM TRA VAI TRÒ =====
// Gọi từ hầu hết controller, RoleSecurityInterceptor, SubscriptionSessionInterceptor, CoinService
public class AuthHelper { // class tiện ích tĩnh

    public static final String SESSION_KEY = "LOGGED_IN_USER"; // key lưu user trong session (AuthController đặt khi đăng nhập)

    // ===== LẤY USER ĐĂNG NHẬP =====
    // Lấy thông tin người dùng đang đăng nhập từ HttpSession.
    // [Luồng] Gọi từ: AuthHelper.hasRole() dòng 29, AdminController.adminDashboard() dòng 60, AdminController.toggleStaffLock() dòng 103, AdminController.createStaff() dòng 178, AdminController.adminProfile() dòng 269, AdminController.updateAdminProfile() dòng 298 … (+171 nơi khác)
    public static UserDTO getLoggedInUser(HttpSession session) { // session = phiên hiện tại; trả UserDTO hoặc null
        if (session == null) return null; // Chưa có session thì trả về null
        Object obj = session.getAttribute(SESSION_KEY); // Lấy attribute LOGGED_IN_USER từ session
        if (obj instanceof UserDTO) { // đúng kiểu UserDTO
            return (UserDTO) obj; // Ép kiểu về UserDTO nếu đúng loại
        }
        return null; // không đúng -> null
    }

    // ===== KIỂM TRA VAI TRÒ =====
    // Kiểm tra người dùng trong session có thuộc một trong các vai trò được phép hay không.
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public static boolean hasRole(HttpSession session, String... allowedRoles) { // allowedRoles = danh sách vai trò được phép
        UserDTO user = getLoggedInUser(session); // Lấy user hiện tại → AuthHelper.getLoggedInUser() dòng 16
        if (user == null || user.getRole() == null) { // chưa đăng nhập / không có vai trò
            return false; // Chưa đăng nhập hoặc chưa có role
        }
        String uRole = normalizeRole(user.getRole()); // Chuẩn hóa role của user → AuthHelper.normalizeRole() dòng 44
        for (String r : allowedRoles) { // duyệt vai trò được phép
            if (uRole.equalsIgnoreCase(normalizeRole(r))) { // so sánh sau khi chuẩn hoá → AuthHelper.normalizeRole() dòng 44
                return true; // Khớp với ít nhất 1 role được phép
            }
        }
        return false; // không khớp vai trò nào
    }

    // Hàm phụ: chuẩn hoá tên vai trò. Gọi từ hasRole()
    // Chuẩn hóa tên vai trò (bỏ tiền tố ROLE_, quy đổi TEACHER -> MENTOR và USER/VIP -> STUDENT).
    private static String normalizeRole(String role) { // role = vai trò gốc
        if (role == null) return ""; // null -> ""
        String r = role.trim().toUpperCase(); // Xóa khoảng trắng và viết hoa
        if (r.startsWith("ROLE_")) { // có tiền tố ROLE_
            r = r.substring(5); // Cắt bỏ tiền tố "ROLE_"
        }
        if ("TEACHER".equals(r)) return "MENTOR"; // Quy đổi TEACHER về MENTOR
        if ("USER".equals(r) || "VIP".equals(r)) return "STUDENT"; // Quy đổi USER/VIP về STUDENT
        return r; // trả vai trò đã chuẩn hoá
    }
}
