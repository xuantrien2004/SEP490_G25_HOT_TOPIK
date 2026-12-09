package com.hottopik.dto; // gói com.hottopik.dto

// ===== GrammarLevelSummaryDTO: TỔNG HỢP NGỮ PHÁP THEO CẤP (DỮ LIỆU MẪU) =====
// Dùng ở ContentManagementService
public class GrammarLevelSummaryDTO { // class DTO
    private Integer level; // cấp độ TOPIK
    private String levelName; // tên cấp TOPIK
    private Integer typeCount; // số lượng loại
    private Integer grammarCount; // số lượng ngữ pháp
    private boolean active; // đang bật?

    public GrammarLevelSummaryDTO() {} // constructor rỗng (JPA / Spring cần)

    public GrammarLevelSummaryDTO(Integer level, String levelName, Integer typeCount, Integer grammarCount, boolean active) { // constructor
        this.level = level; // gán level
        this.levelName = levelName; // gán levelName
        this.typeCount = typeCount; // gán typeCount
        this.grammarCount = grammarCount; // gán grammarCount
        this.active = active; // gán active
    }

    public Integer getLevel() { return level; } // getter level
    public void setLevel(Integer level) { this.level = level; } // setter level

    public String getLevelName() { return levelName; } // getter levelName
    public void setLevelName(String levelName) { this.levelName = levelName; } // setter levelName

    public Integer getTypeCount() { return typeCount; } // getter typeCount
    public void setTypeCount(Integer typeCount) { this.typeCount = typeCount; } // setter typeCount

    public Integer getGrammarCount() { return grammarCount; } // getter grammarCount
    public void setGrammarCount(Integer grammarCount) { this.grammarCount = grammarCount; } // setter grammarCount

    public boolean isActive() { return active; } // getter active
    public void setActive(boolean active) { this.active = active; } // setter active
}
