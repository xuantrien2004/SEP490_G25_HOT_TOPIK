package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

// Loại gói: miễn phí hoặc Premium (các gói Premium cùng nhóm quyền lợi, chỉ khác giá và thời hạn).
// ===== PlanTier: LOẠI GÓI FREE / PREMIUM =====
public enum PlanTier { // enum
    FREE("Miễn phí"), // hằng FREE: Miễn phí
    PREMIUM("Premium"); // hằng PREMIUM: Premium

    private final String label; // nhãn tiếng Việt để hiển thị

    PlanTier(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter nhãn (giao diện gọi .label)
        return label; // trả nhãn
    }
}
