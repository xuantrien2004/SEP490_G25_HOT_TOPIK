package com.hottopik.util; // gói tiện ích

// ===== PaymentAmountUtil: XỬ LÝ SỐ TIỀN =====
// Gọi từ PaymentService, VNPaySandboxPaymentGateway, các service / entity / DTO thanh toán
// Tiền VND lưu dạng Long (không dùng float/double). VNPay yêu cầu vnp_Amount = số tiền VND x 100.
public final class PaymentAmountUtil { // class tiện ích tĩnh

    // [Luồng] Constructor private: PaymentAmountUtil là lớp tiện ích chỉ có hàm static (gọi thẳng PaymentAmountUtil.tênHàm(...)), không tạo đối tượng
    private PaymentAmountUtil() {} // không cho tạo đối tượng

    // ===== VND -> vnp_Amount =====
    // Gọi từ VNPaySandboxPaymentGateway.createPaymentUrl()
    // Đổi VND sang vnp_Amount (nhân 100).
    public static String toVnpAmount(long vnd) { // vnd = số tiền
        if (vnd <= 0) throw new IllegalArgumentException("Số tiền thanh toán phải lớn hơn 0."); // phải > 0
        return String.valueOf(Math.multiplyExact(vnd, 100L)); // nhân 100 (báo lỗi nếu tràn số)
    }

    // ===== vnp_Amount -> VND =====
    // Gọi từ PaymentService (IPN, Return URL), VNPaySandboxPaymentGateway (QueryDR)
    // Đổi vnp_Amount về VND; trả null nếu dữ liệu không hợp lệ (không phải số, âm, hoặc không chia hết cho 100).
    public static Long fromVnpAmount(String vnpAmount) { // vnpAmount = chuỗi số tiền VNPay gửi
        if (vnpAmount == null || vnpAmount.isBlank()) return null; // trống -> null
        try { // thử
            long raw = Long.parseLong(vnpAmount.trim()); // đọc số
            if (raw < 0 || raw % 100 != 0) return null; // âm / lẻ -> null
            return raw / 100; // chia 100
        } catch (NumberFormatException e) { // không phải số
            return null; // null
        }
    }

    // ===== ĐỊNH DẠNG TIỀN HIỂN THỊ =====
    // Định dạng tiền để hiển thị, ví dụ 99.000đ.
    // [Luồng] Gọi từ: PaymentService.applyResult() dòng 338, 342, PaymentService.markAmountMismatch() dòng 398, 399, PaymentService.toStatus() dòng 507, PaymentTransactionDTO.getAmountText() dòng 36, PaymentTransactionDTO.getPaidAmountText() dòng 40, RevenueDashboardDTO.money() dòng 37 … (+4 nơi khác)
    public static String format(Long vnd) { // vnd = số tiền
        if (vnd == null) return "—"; // null -> "—"
        return String.format("%,d", vnd).replace(',', '.') + "đ"; // phân cách hàng nghìn bằng dấu chấm + "đ"
    }
}
