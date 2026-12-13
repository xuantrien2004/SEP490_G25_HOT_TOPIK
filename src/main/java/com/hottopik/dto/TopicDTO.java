package com.hottopik.dto; // gói com.hottopik.dto

// ===== TopicDTO: CHỦ ĐỀ TỪ VỰNG CHO GIAO DIỆN =====
// Dùng ở VocabularyService, ContentVocabularyController, TheoryController
public class TopicDTO { // class DTO
    private Long id; // id (khoá chính)
    private String name; // tên
    private Integer topikLevel; // cấp TOPIK
    private String description; // mô tả
    private int wordCount; // số lượng từ
    private int activeCount; // số lượng đang bật
    private String status; // ACTIVE / INACTIVE

    public TopicDTO() { // constructor rỗng (JPA / Spring cần)
        this.status = "ACTIVE"; // mặc định ACTIVE
    }

    public TopicDTO(Long id, String name, Integer topikLevel, String description, int wordCount, int activeCount, String status) { // constructor đầy đủ
        this.id = id; // gán id
        this.name = name; // gán name
        this.topikLevel = topikLevel; // gán topikLevel
        this.description = description; // gán description
        this.wordCount = wordCount; // gán wordCount
        this.activeCount = activeCount; // gán activeCount
        this.status = (status != null && !status.isEmpty()) ? status : "ACTIVE"; // trống -> ACTIVE
    }

    public Long getId() { // getter id
        return id; // trả id
    }
    public void setId(Long id) { // setter id
        this.id = id; // gán id
    }
    public String getName() { // getter name
        return name; // trả name
    }
    public void setName(String name) { // setter name
        this.name = name; // gán name
    }
    public Integer getTopikLevel() { // getter topikLevel
        return topikLevel; // trả topikLevel
    }
    public void setTopikLevel(Integer topikLevel) { // setter topikLevel
        this.topikLevel = topikLevel; // gán topikLevel
    }
    public String getDescription() { // getter description
        return description; // trả description
    }
    public void setDescription(String description) { // setter description
        this.description = description; // gán description
    }
    public int getWordCount() { // getter wordCount
        return wordCount; // trả wordCount
    }
    public void setWordCount(int wordCount) { // setter wordCount
        this.wordCount = wordCount; // gán wordCount
    }
    public int getActiveCount() { // getter activeCount
        return activeCount; // trả activeCount
    }
    public void setActiveCount(int activeCount) { // setter activeCount
        this.activeCount = activeCount; // gán activeCount
    }
    public String getStatus() { // getter status
        return status; // trả status
    }
    public void setStatus(String status) { // setter status
        this.status = status; // gán status
    }
    public boolean isActive() { // getter active
        return "ACTIVE".equalsIgnoreCase(this.status); // đang hiển thị
    }
}
