package com.hottopik.util; // gói tiện ích

import java.time.LocalDateTime; // mốc thời gian
import java.time.ZoneId; // múi giờ
import java.time.format.DateTimeFormatter; // định dạng
import java.time.format.DateTimeParseException; // lỗi đọc ngày

// ===== PaymentDateTimeUtil: THỜI GIAN MODULE THANH TOÁN =====
// Gọi từ toàn bộ service / entity / DTO gói học, thanh toán và UserService
// Thời gian của module gói học/thanh toán thống nhất theo Asia/Ho_Chi_Minh (VNPay dùng GMT+7).
public final class PaymentDateTimeUtil { // class tiện ích tĩnh

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh"); // múi giờ Việt Nam
    private static final DateTimeFormatter VNP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss"); // định dạng VNPay
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"); // định dạng hiển thị

    // [Luồng] Constructor private: PaymentDateTimeUtil là lớp tiện ích chỉ có hàm static (gọi thẳng PaymentDateTimeUtil.tênHàm(...)), không tạo đối tượng
    private PaymentDateTimeUtil() {} // không cho tạo đối tượng

    // ===== THỜI ĐIỂM HIỆN TẠI =====
    // Thời điểm hiện tại theo giờ Việt Nam.
    // [Luồng] Gọi từ: OrderCodeGenerator.newOrderCode() dòng 21, OrderCodeGenerator.requestId() dòng 35, PaymentCallbackLog.onCreate() dòng 69, PaymentCallbackLogService.finish() dòng 61, PaymentService.createPayment() dòng 91, PaymentService.reconcile() dòng 258 … (+38 nơi khác)
    public static LocalDateTime now() { // hàm
        return LocalDateTime.now(ZONE); // now theo GMT+7
    }

    // ===== ĐỔI SANG ĐỊNH DẠNG VNPAY =====
    // Định dạng yyyyMMddHHmmss mà VNPay yêu cầu.
    // [Luồng] Gọi từ: PaymentService.createPayment() dòng 104, 111, VNPaySandboxPaymentGateway.queryTransaction() dòng 118
    public static String toVnp(LocalDateTime time) { // time = mốc thời gian
        return time.format(VNP); // định dạng
    }

    // ===== ĐỌC NGÀY GIỜ VNPAY =====
    // Đọc ngày giờ dạng yyyyMMddHHmmss từ VNPay; trả null nếu sai định dạng.
    // [Luồng] Gọi từ: PaymentService.applyResult() dòng 326
    public static LocalDateTime fromVnp(String value) { // value = chuỗi VNPay gửi
        if (value == null || value.isBlank()) return null; // trống -> null
        try { // thử
            return LocalDateTime.parse(value.trim(), VNP); // đọc
        } catch (DateTimeParseException e) { // sai định dạng
            return null; // null
        }
    }

    // ===== ĐỊNH DẠNG HIỂN THỊ =====
    // Định dạng dd/MM/yyyy HH:mm để hiển thị.
    // [Luồng] Gọi từ: PaymentService.toStatus() dòng 501, 502, 508, PaymentTransaction.getCreatedAtText() dòng 134, PaymentTransaction.getPaidAtText() dòng 135, PaymentTransactionDTO.getCreatedAtText() dòng 44, PaymentTransactionDTO.getPaidAtText() dòng 48, PlanPriceHistory.getRequestedAtText() dòng 76 … (+13 nơi khác)
    public static String display(LocalDateTime time) { // time = mốc thời gian
        return time == null ? "—" : time.format(DISPLAY); // null -> "—"
    }
}
