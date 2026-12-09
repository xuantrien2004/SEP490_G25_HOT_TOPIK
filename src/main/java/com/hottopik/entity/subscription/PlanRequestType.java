package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

// Loại thao tác trên gói học (trước đây là loại yêu cầu gửi Admin duyệt; nay dùng cho đổi trạng thái gói + audit log).
// ===== PlanRequestType: LOẠI THAO TÁC TRÊN GÓI =====
// Vẫn dùng ở SubscriptionPlanService.requestStatusChange() (ACTIVATE / DEACTIVATE / ARCHIVE) và audit log
public enum PlanRequestType { // enum
    CREATE_PLAN("Tạo gói mới"), // hằng CREATE_PLAN: Tạo gói mới
    UPDATE_PRICE("Thay đổi giá"), // hằng UPDATE_PRICE: Thay đổi giá
    UPDATE_DURATION("Thay đổi thời hạn"), // hằng UPDATE_DURATION: Thay đổi thời hạn
    UPDATE_BENEFITS("Thay đổi quyền lợi"), // hằng UPDATE_BENEFITS: Thay đổi quyền lợi
    UPDATE_PLAN("Cập nhật thông tin gói"), // hằng UPDATE_PLAN: Cập nhật thông tin gói
    ACTIVATE_PLAN("Kích hoạt bán"), // hằng ACTIVATE_PLAN: Kích hoạt bán
    DEACTIVATE_PLAN("Ngừng bán"), // hằng DEACTIVATE_PLAN: Ngừng bán
    ARCHIVE_PLAN("Lưu trữ gói"); // hằng ARCHIVE_PLAN: Lưu trữ gói

    private final String label; // nhãn tiếng Việt để hiển thị

    PlanRequestType(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter nhãn (giao diện gọi .label)
        return label; // trả nhãn
    }
}
