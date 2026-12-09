package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

// Trạng thái gói học. Chỉ gói ACTIVE được bán cho học viên.
// ===== SubscriptionPlanStatus: TRẠNG THÁI GÓI HỌC =====
public enum SubscriptionPlanStatus { // enum
    DRAFT("Bản nháp"), // hằng DRAFT: Bản nháp
    PENDING_APPROVAL("Chờ phê duyệt lần đầu"), // hằng PENDING_APPROVAL: Chờ phê duyệt lần đầu
    ACTIVE("Đang bán"), // hằng ACTIVE: Đang bán
    INACTIVE("Tạm ngừng bán"), // hằng INACTIVE: Tạm ngừng bán
    ARCHIVED("Ngừng kinh doanh"); // hằng ARCHIVED: Ngừng kinh doanh

    private final String label; // nhãn tiếng Việt để hiển thị

    SubscriptionPlanStatus(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter nhãn (giao diện gọi .label)
        return label; // trả nhãn
    }
}
