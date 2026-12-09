package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== GradingMode: CÁCH CHẤM =====
public enum GradingMode { // enum
    AUTO("Chấm tự động"), // hằng AUTO: Chấm tự động
    MANUAL("Chấm thủ công"), // hằng MANUAL: Chấm thủ công
    AI_ASSISTED("AI hỗ trợ, người duyệt"); // hằng AI_ASSISTED: AI hỗ trợ, người duyệt

    private final String label; // nhãn tiếng Việt để hiển thị

    GradingMode(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
