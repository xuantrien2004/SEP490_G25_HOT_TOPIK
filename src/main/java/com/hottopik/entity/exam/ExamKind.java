package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== ExamKind: LOẠI ĐỀ (FULL / MINI) =====
public enum ExamKind { // enum
    FULL("Full Mock"), LISTENING("Mini Nghe"), READING("Mini Đọc"), WRITING("Mini Viết"); // Full Mock, Mini Nghe, Mini Đọc, Mini Viết

    private final String label; // nhãn tiếng Việt để hiển thị

    ExamKind(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
