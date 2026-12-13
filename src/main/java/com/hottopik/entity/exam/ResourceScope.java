package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// Tài nguyên nằm ở nhóm dùng chung, ở từng câu, ở từng lựa chọn, hoặc không dùng.
// ===== ResourceScope: VỊ TRÍ TÀI NGUYÊN (ẢNH / AUDIO / ĐOẠN VĂN) =====
public enum ResourceScope { // enum
    NONE("Không dùng"), // hằng NONE: Không dùng
    GROUP("Dùng chung cho cả nhóm"), // hằng GROUP: Dùng chung cho cả nhóm
    QUESTION("Riêng từng câu"), // hằng QUESTION: Riêng từng câu
    OPTIONS("Gắn từng lựa chọn"); // hằng OPTIONS: Gắn từng lựa chọn

    private final String label; // nhãn tiếng Việt để hiển thị

    ResourceScope(String label) { // constructor enum: nhận nhãn
        this.label = label; // gán label
    }

    public String getLabel() { // getter label
        return label; // trả label
    }
}
