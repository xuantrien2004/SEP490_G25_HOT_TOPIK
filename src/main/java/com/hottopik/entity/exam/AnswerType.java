package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== AnswerType: KIỂU ĐÁP ÁN CỦA MẪU CÂU HỎI =====
public enum AnswerType { // enum
    CHOICE_INDEX("Chỉ số phương án đúng"), // hằng CHOICE_INDEX: Chỉ số phương án đúng
    ORDER("Thứ tự các câu"), // hằng ORDER: Thứ tự các câu
    ACCEPT_KEYS("Danh sách đáp án chấp nhận"), // hằng ACCEPT_KEYS: Danh sách đáp án chấp nhận
    FREE_TEXT("Bài viết tự do"); // hằng FREE_TEXT: Bài viết tự do

    private final String label; // nhãn tiếng Việt để hiển thị

    AnswerType(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
