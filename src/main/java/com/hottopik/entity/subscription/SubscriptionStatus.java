package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

// Trạng thái Premium của học viên. Không có bản ghi ACTIVE hợp lệ = dùng quyền Free.
// ===== SubscriptionStatus: TRẠNG THÁI PREMIUM CỦA HỌC VIÊN =====
public enum SubscriptionStatus { // enum
    ACTIVE("Đang hoạt động"), // hằng ACTIVE: Đang hoạt động
    EXPIRED("Đã hết hạn"), // hằng EXPIRED: Đã hết hạn
    CANCELLED("Đã hủy"), // hằng CANCELLED: Đã hủy
    SUSPENDED("Tạm khóa"); // hằng SUSPENDED: Tạm khóa

    private final String label; // nhãn tiếng Việt để hiển thị

    SubscriptionStatus(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter nhãn (giao diện gọi .label)
        return label; // trả nhãn
    }
}
