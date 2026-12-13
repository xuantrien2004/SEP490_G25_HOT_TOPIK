package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== Skill: KỸ NĂNG NGHE / ĐỌC / VIẾT =====
public enum Skill { // enum
    LISTENING("Nghe"), // hằng LISTENING: Nghe
    READING("Đọc"), // hằng READING: Đọc
    WRITING("Viết"); // hằng WRITING: Viết

    private final String label; // nhãn tiếng Việt để hiển thị

    Skill(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
