package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

// Loại sự kiện trong lịch sử Premium.
// ===== SubscriptionAction: LOẠI SỰ KIỆN TRONG LỊCH SỬ PREMIUM =====
// Dùng ở SubscriptionHistory.actionType, UserSubscriptionService
public enum SubscriptionAction { // enum
    ACTIVATED("Kích hoạt"), // hằng ACTIVATED: Kích hoạt
    RENEWED("Gia hạn"), // hằng RENEWED: Gia hạn
    EXPIRED("Hết hạn"), // hằng EXPIRED: Hết hạn
    CANCELLED("Hủy"), // hằng CANCELLED: Hủy
    SUSPENDED("Tạm khóa"); // hằng SUSPENDED: Tạm khóa

    private final String label; // nhãn tiếng Việt để hiển thị

    SubscriptionAction(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter nhãn (giao diện gọi .label)
        return label; // trả nhãn
    }
}
