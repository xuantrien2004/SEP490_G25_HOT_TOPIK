package com.hottopik.util; // gói tiện ích

import jakarta.servlet.http.HttpSession; // session HTTP

import java.nio.charset.StandardCharsets; // UTF-8
import java.security.MessageDigest; // so sánh thời gian hằng
import java.security.SecureRandom; // sinh số ngẫu nhiên an toàn
import java.util.Base64; // mã hoá Base64

// ===== CsrfGuard: CHỐNG CSRF CHO MODULE GÓI HỌC / THANH TOÁN =====
// Gọi từ SubscriptionController, OperationSubscriptionController, BillingPageSupport
// Dự án không dùng Spring Security (phân quyền bằng RoleSecurityInterceptor), nên module gói học/thanh toán
// tự chống CSRF bằng token gắn với session: form POST gửi kèm field "_csrf" (hoặc header X-CSRF-TOKEN).
// Không ảnh hưởng các module khác.
public final class CsrfGuard { // class tiện ích tĩnh

    public static final String SESSION_KEY = "BILLING_CSRF_TOKEN"; // key lưu token trong session
    public static final String PARAM = "_csrf"; // tên field trong form
    private static final SecureRandom RANDOM = new SecureRandom(); // bộ sinh ngẫu nhiên

    // [Luồng] Constructor private: CsrfGuard là lớp tiện ích chỉ có hàm static (gọi thẳng CsrfGuard.tênHàm(...)), không tạo đối tượng
    private CsrfGuard() {} // không cho tạo đối tượng

    // ===== LẤY / TẠO TOKEN =====
    // Controller gọi để đưa token vào model (form ẩn _csrf)
    // Lấy (hoặc tạo mới) CSRF token gắn với session.
    // [Luồng] Gọi từ: BillingPageSupport.prepare() dòng 77, SubscriptionController.common() dòng 86
    public static String token(HttpSession session) { // session hiện tại
        Object existing = session.getAttribute(SESSION_KEY); // token đã có
        if (existing instanceof String s) return s; // có thì dùng lại
        byte[] raw = new byte[32]; // 32 byte ngẫu nhiên
        RANDOM.nextBytes(raw); // sinh ngẫu nhiên
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw); // mã hoá Base64 URL-safe
        session.setAttribute(SESSION_KEY, token); // lưu vào session
        return token; // trả token
    }

    // ===== KIỂM TRA TOKEN =====
    // So sánh token gửi lên với token trong session (so sánh thời gian hằng).
    // [Luồng] Gọi từ: CsrfGuard.require() dòng 53, OperationSubscriptionController.create() dòng 137, OperationSubscriptionController.update() dòng 220, OperationSubscriptionController.act() dòng 465, SubscriptionController.confirmCheckout() dòng 240, SubscriptionController.retry() dòng 331
    public static boolean isValid(HttpSession session, String provided) { // provided = token form gửi lên
        if (session == null || provided == null) return false; // thiếu -> sai
        Object expected = session.getAttribute(SESSION_KEY); // token trong session
        return expected instanceof String s // phải là chuỗi
                && MessageDigest.isEqual(s.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8)); // so sánh thời gian hằng
    }

    // ===== BẮT BUỘC TOKEN HỢP LỆ =====
    // Gọi ở đầu các action POST của module thanh toán
    // Ném SecurityException nếu token không hợp lệ.
    // [Luồng] Gọi từ: SubscriptionController.cancel() dòng 353
    public static void require(HttpSession session, String provided) { // session, token gửi lên
        if (!isValid(session, provided)) { // không hợp lệ → CsrfGuard.isValid() dòng 41
            throw new SecurityException("Phiên làm việc đã hết hạn hoặc yêu cầu không hợp lệ. Vui lòng tải lại trang và thử lại."); // ném lỗi, controller bắt và báo
        }
    }
}
