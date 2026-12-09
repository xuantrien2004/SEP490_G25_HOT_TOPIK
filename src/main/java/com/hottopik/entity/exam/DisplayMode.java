package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== DisplayMode: CÁCH HIỂN THỊ CÂU HỎI CHO HỌC VIÊN =====
public enum DisplayMode { // enum
    SINGLE_CHOICE("Chọn một đáp án"), // hằng SINGLE_CHOICE: Chọn một đáp án
    IMAGE_CHOICE("Chọn tranh hoặc biểu đồ"), // hằng IMAGE_CHOICE: Chọn tranh hoặc biểu đồ
    ORDERING("Chọn thứ tự đúng"), // hằng ORDERING: Chọn thứ tự đúng
    FILL_BLANK("Điền vào chỗ trống"), // hằng FILL_BLANK: Điền vào chỗ trống
    INSERT("Chọn vị trí chèn câu"), // hằng INSERT: Chọn vị trí chèn câu
    TEXT_INPUT("Viết câu trả lời"); // hằng TEXT_INPUT: Viết câu trả lời

    private final String label; // nhãn tiếng Việt để hiển thị

    DisplayMode(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
