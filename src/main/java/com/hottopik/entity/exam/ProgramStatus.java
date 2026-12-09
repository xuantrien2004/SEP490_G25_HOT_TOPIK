package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== ProgramStatus: TRẠNG THÁI PHIÊN BẢN LỘ TRÌNH =====
public enum ProgramStatus { // enum
    DRAFT("Nháp"), // hằng DRAFT: Nháp
    PENDING_APPROVAL("Chờ duyệt"), // hằng PENDING_APPROVAL: Chờ duyệt
    PUBLISHED("Đã phát hành"), // hằng PUBLISHED: Đã phát hành
    ARCHIVED("Lưu trữ"); // hằng ARCHIVED: Lưu trữ

    private final String label; // nhãn tiếng Việt để hiển thị

    ProgramStatus(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
