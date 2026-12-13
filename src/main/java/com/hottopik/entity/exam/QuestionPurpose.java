package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== QuestionPurpose: MỤC ĐÍCH CÂU HỎI =====
public enum QuestionPurpose { // enum
    EXAM("Thi"), PRACTICE("Luyện"), ASSESSMENT("Đánh giá đầu vào"); // thi, luyện, đánh giá đầu vào

    private final String label; // nhãn tiếng Việt để hiển thị

    QuestionPurpose(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
