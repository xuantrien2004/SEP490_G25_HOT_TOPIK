package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== Track: TOPIK I / TOPIK II =====
public enum Track { // enum
    TOPIK_I("TOPIK I"), // hằng TOPIK_I: TOPIK I
    TOPIK_II("TOPIK II"); // hằng TOPIK_II: TOPIK II

    private final String label; // nhãn tiếng Việt để hiển thị

    Track(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
