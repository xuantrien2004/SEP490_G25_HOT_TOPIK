package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== ExamStatus: TRẠNG THÁI ĐỀ THI =====
public enum ExamStatus { // enum
    DRAFT("Nháp"), PENDING_APPROVAL("Chờ duyệt"), PUBLISHED("Đã phát hành"), ARCHIVED("Lưu trữ"); // Nháp, Chờ duyệt (cũ), Đã phát hành, Lưu trữ

    private final String label; // nhãn tiếng Việt để hiển thị

    ExamStatus(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
