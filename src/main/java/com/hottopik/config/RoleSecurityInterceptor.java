package com.hottopik.config; // gói cấu hình

import com.hottopik.dto.UserDTO; // DTO user
import com.hottopik.util.AuthHelper; // lấy user từ session
import jakarta.servlet.http.HttpServletRequest; // request HTTP
import jakarta.servlet.http.HttpServletResponse; // response HTTP
import jakarta.servlet.http.HttpSession; // session
import org.springframework.stereotype.Component; // Spring bean
import org.springframework.core.annotation.AnnotatedElementUtils; // đọc annotation (kể cả meta-annotation)
import org.springframework.http.ResponseEntity; // kiểu trả về JSON
import org.springframework.web.bind.annotation.ResponseBody; // đánh dấu trả JSON
import org.springframework.web.method.HandlerMethod; // method controller xử lý request
import org.springframework.web.servlet.HandlerInterceptor; // interceptor của Spring MVC

// ===== RoleSecurityInterceptor: PHÂN QUYỀN THEO URL =====
// Đăng ký ở WebMvcConfig cho mọi URL (trừ trang công khai): khách bị chuyển /login; /admin, /content, /operation, /teacher kiểm tra thêm vai trò
@Component // Spring bean
public class RoleSecurityInterceptor implements HandlerInterceptor { // cài đặt HandlerInterceptor

    // ===== CHẠY TRƯỚC MỖI REQUEST =====
    // Trả false = chặn (đã redirect về /login?unauthorized=1), true = cho vào controller
    // Kiểm tra phiên đăng nhập và phân quyền theo tiền tố URL (/admin, /content, /operation, /teacher) trước khi vào Controller.
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Override // ghi đè
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception { // request, response, handler
        String uri = request.getRequestURI(); // Lấy đường dẫn URI hiện tại của request
        HttpSession session = request.getSession(false); // Lấy session hiện có (không tạo mới nếu chưa có)
        UserDTO user = AuthHelper.getLoggedInUser(session); // Đọc thông tin người dùng đang đăng nhập từ session → AuthHelper.getLoggedInUser() dòng 16

        // 0. Trang học viên / API (ngoài các trang công khai đã loại trừ ở WebMvcConfig): bắt buộc đăng nhập
        boolean staffArea = uri.startsWith("/admin") || uri.startsWith("/content")
                || uri.startsWith("/operation") || uri.startsWith("/teacher"); // các cổng quản lý xử lý riêng bên dưới
        if (user == null && !staffArea) { // khách chưa đăng nhập
            if (uri.startsWith("/api/") || returnsJson(handler)) { // API / AJAX trả JSON -> 401 kèm JSON thay vì chuyển trang → RoleSecurityInterceptor.returnsJson() dòng 99
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"success\":false,\"message\":\"Vui lòng đăng nhập.\"}");
            } else {
                response.sendRedirect("/login"); // trang học viên -> về trang đăng nhập
            }
            return false; // chặn
        }

        // 1. Kiểm tra Cổng Quản trị Admin (/admin)
        if (uri.startsWith("/admin")) { // URL bắt đầu bằng /admin
            if (user == null) { // chưa đăng nhập
                response.sendRedirect("/login?unauthorized=1"); // Chưa đăng nhập -> chuyển về trang login
                return false; // chặn
            }
            if (!user.isAdmin()) { // không phải Admin
                response.sendRedirect("/login?unauthorized=1"); // Không phải Admin -> từ chối
                return false; // chặn
            }
        }

        // 2. Kiểm tra Cổng Quản lý nội dung (/content)
        if (uri.startsWith("/content")) { // URL /content
            if (user == null) { // chưa đăng nhập
                response.sendRedirect("/login?unauthorized=1"); // Chưa đăng nhập -> chuyển về trang login
                return false; // chặn
            }
            // Chỉ Content Manager được vào /content; Admin không được truy cập cổng Nội dung.
            if (!user.isContentManager()) { // không phải Content Manager
                response.sendRedirect("/login?unauthorized=1"); // Không phải Content Manager -> từ chối
                return false; // chặn
            }
        }

        // 3. Kiểm tra Cổng Quản lý vận hành (/operation)
        if (uri.startsWith("/operation")) { // URL /operation
            if (user == null) { // chưa đăng nhập
                response.sendRedirect("/login?unauthorized=1"); // Chưa đăng nhập -> chuyển về trang login
                return false; // chặn
            }
            // Chỉ Operation Manager được vào /operation; Admin không được truy cập cổng Vận hành.
            if (!user.isOperationManager()) { // không phải Operation Manager
                response.sendRedirect("/login?unauthorized=1"); // Không phải Operation Manager -> từ chối
                return false; // chặn
            }
        }

        // 4. Kiểm tra Cổng Giảng viên Mentor (/teacher)
        if (uri.startsWith("/teacher")) { // URL /teacher
            if (user == null) { // chưa đăng nhập
                response.sendRedirect("/login?unauthorized=1"); // Chưa đăng nhập -> chuyển về trang login
                return false; // chặn
            }
            if (!user.isMentor()) { // không phải Mentor
                response.sendRedirect("/login?unauthorized=1"); // Không có quyền Mentor -> từ chối
                return false; // chặn
            }
        }

        return true; // Tất cả kiểm tra hợp lệ -> cho phép request đi tiếp
    }

    // Hàm phụ: handler trả dữ liệu JSON (@ResponseBody, @RestController hoặc ResponseEntity) thay vì trang HTML
    // [Luồng] Gọi từ: RoleSecurityInterceptor.preHandle() dòng 34
    private static boolean returnsJson(Object handler) {
        if (!(handler instanceof HandlerMethod hm)) return false; // không phải method của controller
        return hm.hasMethodAnnotation(ResponseBody.class) // method có @ResponseBody
                || AnnotatedElementUtils.hasAnnotation(hm.getBeanType(), ResponseBody.class) // @RestController
                || ResponseEntity.class.isAssignableFrom(hm.getMethod().getReturnType()); // trả ResponseEntity
    }
}
