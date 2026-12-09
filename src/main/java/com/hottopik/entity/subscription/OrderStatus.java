package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

// Trạng thái đơn hàng (khác với trạng thái từng lần thanh toán PaymentStatus).
// ===== OrderStatus: TRẠNG THÁI ĐƠN MUA GÓI =====
// Dùng ở SubscriptionOrder.status, PaymentService, SubscriptionOrderService, UserSubscriptionService
public enum OrderStatus { // enum
    PENDING_PAYMENT("Chờ thanh toán"), // hằng PENDING_PAYMENT: Chờ thanh toán
    PAID("Đã thanh toán"), // hằng PAID: Đã thanh toán
    FAILED("Thất bại"), // hằng FAILED: Thất bại
    CANCELLED("Đã hủy"), // hằng CANCELLED: Đã hủy
    EXPIRED("Hết hạn"), // hằng EXPIRED: Hết hạn
    REQUIRES_REVIEW("Cần đối soát"), // hằng REQUIRES_REVIEW: Cần đối soát
    REFUNDED("Đã hoàn tiền"); // hằng REFUNDED: Đã hoàn tiền

    private final String label; // nhãn tiếng Việt để hiển thị

    OrderStatus(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter nhãn (giao diện gọi .label)
        return label; // trả nhãn
    }
}
