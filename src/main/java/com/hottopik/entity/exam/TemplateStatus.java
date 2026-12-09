package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== TemplateStatus: TRẠNG THÁI MẪU CÂU HỎI =====
public enum TemplateStatus { // enum
    DRAFT("Nháp"), // hằng DRAFT: Nháp
    ACTIVE("Đang dùng"), // hằng ACTIVE: Đang dùng
    INACTIVE("Ngừng dùng"); // hằng INACTIVE: Ngừng dùng

    private final String label; // nhãn tiếng Việt để hiển thị

    TemplateStatus(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
