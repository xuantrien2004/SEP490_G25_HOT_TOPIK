package com.hottopik.config; // gói cấu hình

import com.hottopik.dto.UserDTO; // DTO user trong session
import com.hottopik.service.UserService; // service user (kiểm tra VIP cũ)
import com.hottopik.service.subscription.SubscriptionAccessService; // service kiểm tra Premium
import com.hottopik.util.AuthHelper; // lấy user từ session
import jakarta.servlet.http.HttpServletRequest; // request
import jakarta.servlet.http.HttpServletResponse; // response
import jakarta.servlet.http.HttpSession; // session
import lombok.extern.slf4j.Slf4j; // Lombok tạo logger
import org.springframework.stereotype.Component; // Spring bean
import org.springframework.web.servlet.HandlerInterceptor; // interceptor

import java.util.Optional; // kiểu Optional

// ===== SubscriptionSessionInterceptor: ĐỒNG BỘ CỜ PREMIUM VÀO SESSION =====
// Đăng ký ở WebMvcConfig cho mọi URL (trừ tài nguyên tĩnh và IPN)
// Đồng bộ cờ Premium (UserDTO.vip) trong session với database ở MỖI request của học viên.
// Các chỗ đang kiểm tra user.isVip() ở backend/template (ví dụ "Gửi Giáo viên chấm") vì vậy luôn dùng
// trạng thái thật: mua xong có quyền ngay, hết hạn là mất quyền ngay – không cần đăng nhập lại và
// không phụ thuộc Scheduler. Role của học viên không thay đổi.
@Slf4j // tạo logger
@Component // Spring bean
public class SubscriptionSessionInterceptor implements HandlerInterceptor { // cài đặt HandlerInterceptor

    private final SubscriptionAccessService access; // service kiểm tra Premium
    private final UserService userService; // service user

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean SubscriptionSessionInterceptor và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public SubscriptionSessionInterceptor(SubscriptionAccessService access, UserService userService) { // Spring truyền 2 service
        this.access = access; // gán
        this.userService = userService; // gán
    }

    // Đánh dấu cờ VIP trong session đang do module gói học quản lý (đã từng khớp với subscription trong DB).
    static final String SYNCED_KEY = "PREMIUM_SYNCED_FROM_SUBSCRIPTION"; // key trong session

    // ===== CHẠY TRƯỚC MỖI REQUEST =====
    // Trước mỗi request của học viên: cập nhật cờ Premium trong session theo database.
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Override // ghi đè
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) { // request, response, handler
        HttpSession session = request.getSession(false); // session hiện có
        UserDTO user = AuthHelper.getLoggedInUser(session); // user đăng nhập → AuthHelper.getLoggedInUser() dòng 16
        if (user == null || user.getId() == null || !user.isStudent()) return true; // không phải học viên -> bỏ qua
        try { // thử
            Optional<SubscriptionAccessService.PremiumSnapshot> premium = access.premiumSnapshot(user.getId()); // Premium hợp lệ (SubscriptionAccessService.premiumSnapshot) → SubscriptionAccessService.premiumSnapshot() dòng 57
            if (premium.isPresent()) { // có Premium
                user.setVip(true); // bật VIP
                user.setVipPackage(premium.get().planName()); // tên gói
                user.setVipExpireAt(premium.get().endsAt()); // ngày hết hạn
                session.setAttribute(SYNCED_KEY, Boolean.TRUE); // đánh dấu do module này bật
            } else if (Boolean.TRUE.equals(session.getAttribute(SYNCED_KEY)) && !userService.hasLegacyVipGrant(user.getId())) { // không còn Premium, cờ do module này bật, không có VIP cũ → UserService.hasLegacyVipGrant() dòng 998
                // Premium đã hết hạn / không còn hợp lệ: hạ về Free ngay, không chờ đăng nhập lại.
                // Chỉ hạ cờ do chính module này bật, không động tới cờ VIP do chức năng khác đặt.
                user.setVip(false); // tắt VIP
                user.setVipPackage(null); // xoá tên gói
                user.setVipExpireAt(null); // xoá ngày hết hạn
                session.removeAttribute(SYNCED_KEY); // bỏ đánh dấu
            }
        } catch (Exception e) { // lỗi
            // DB chưa sẵn sàng (chế độ fallback): giữ nguyên trạng thái trong session.
            log.debug("Không đồng bộ được Premium cho user #{}: {}", user.getId(), e.getMessage()); // ghi debug
        }
        return true; // luôn cho request đi tiếp
    }
}
