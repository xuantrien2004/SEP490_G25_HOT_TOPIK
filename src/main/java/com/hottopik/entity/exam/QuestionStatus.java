package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== QuestionStatus: TRẠNG THÁI CÂU HỎI =====
public enum QuestionStatus { // enum
    ACTIVE("Đang dùng"), HIDDEN("Đã ẩn"), DRAFT("Nháp"); // đang dùng, đã ẩn, nháp

    private final String label; // nhãn tiếng Việt để hiển thị

    QuestionStatus(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
