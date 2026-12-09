package com.hottopik.dto; // gói com.hottopik.dto

// ===== BulkToggleRequest: YÊU CẦU BẬT / TẮT HÀNG LOẠT TỪ VỰNG =====
// Nhận JSON ở ContentVocabularyController
public class BulkToggleRequest { // class DTO
    private String type;     // "WORD", "TOPIC", "LEVEL", "TOPIC_VOCAB"
    private String target;   // ID, Topic Name, or Level (1-6)
    private Integer level;   // Optional level (1-6)
    private boolean active;  // true = ACTIVE, false = INACTIVE

    public BulkToggleRequest() {} // constructor rỗng (JPA / Spring cần)

    public BulkToggleRequest(String type, String target, boolean active) { // constructor không có cấp
        this.type = type; // gán type
        this.target = target; // gán target
        this.active = active; // gán active
    }

    public BulkToggleRequest(String type, String target, Integer level, boolean active) { // constructor có cấp
        this.type = type; // gán type
        this.target = target; // gán target
        this.level = level; // gán level
        this.active = active; // gán active
    }

    public String getType() { // getter type
        return type; // trả type
    }
    public void setType(String type) { // setter type
        this.type = type; // gán type
    }
    public String getTarget() { // getter target
        return target; // trả target
    }
    public void setTarget(String target) { // setter target
        this.target = target; // gán target
    }
    public Integer getLevel() { // getter level
        return level; // trả level
    }
    public void setLevel(Integer level) { // setter level
        this.level = level; // gán level
    }
    public boolean isActive() { // getter active
        return active; // trả active
    }
    public void setActive(boolean active) { // setter active
        this.active = active; // gán active
    }
}
