package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

// Trạng thái một lần thanh toán VNPay Sandbox.
// ===== PaymentStatus: TRẠNG THÁI 1 LẦN THANH TOÁN =====
// Dùng ở PaymentTransaction.status, PaymentService
public enum PaymentStatus { // enum
    PENDING("Đang chờ"), // hằng PENDING: Đang chờ
    SUCCESS("Thành công"), // hằng SUCCESS: Thành công
    FAILED("Thất bại"), // hằng FAILED: Thất bại
    CANCELLED("Đã hủy"), // hằng CANCELLED: Đã hủy
    EXPIRED("Hết hạn"), // hằng EXPIRED: Hết hạn
    REQUIRES_REVIEW("Cần đối soát"); // hằng REQUIRES_REVIEW: Cần đối soát

    private final String label; // nhãn tiếng Việt để hiển thị

    PaymentStatus(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter nhãn (giao diện gọi .label)
        return label; // trả nhãn
    }
}
