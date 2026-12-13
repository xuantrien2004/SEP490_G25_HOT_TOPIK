package com.hottopik.dto; // gói com.hottopik.dto

// ===== TopikLevelSummaryDTO: TỔNG HỢP TỪ VỰNG THEO CẤP TOPIK =====
// Dùng ở VocabularyService, ContentVocabularyController
public class TopikLevelSummaryDTO { // class DTO
    private int level;             // 1 - 6
    private String name;           // TOPIK I · Cấp 1, etc.
    private String tier;           // TOPIK I hoặc TOPIK II
    private String subTitle;       // Sơ cấp 1, Trung cấp 1, Cao cấp 2...
    private int topicCount;        // Số lượng chủ đề (ví dụ 6 chủ đề)
    private int wordCount;         // Tổng số từ vựng
    private int activeWordCount;   // Số từ đang hiển thị
    private String status;         // ACTIVE / INACTIVE

    public TopikLevelSummaryDTO() { // constructor rỗng (JPA / Spring cần)
        this.status = "ACTIVE"; // mặc định ACTIVE
    }

    public TopikLevelSummaryDTO(int level, String name, String tier, String subTitle, int topicCount, int wordCount, int activeWordCount, String status) { // constructor đầy đủ
        this.level = level; // gán level
        this.name = name; // gán name
        this.tier = tier; // gán tier
        this.subTitle = subTitle; // gán subTitle
        this.topicCount = topicCount; // gán topicCount
        this.wordCount = wordCount; // gán wordCount
        this.activeWordCount = activeWordCount; // gán activeWordCount
        this.status = status; // gán status
    }

    public int getLevel() { // getter level
        return level; // trả level
    }
    public void setLevel(int level) { // setter level
        this.level = level; // gán level
    }
    public String getName() { // getter name
        return name; // trả name
    }
    public void setName(String name) { // setter name
        this.name = name; // gán name
    }
    public String getTier() { // getter tier
        return tier; // trả tier
    }
    public void setTier(String tier) { // setter tier
        this.tier = tier; // gán tier
    }
    public String getSubTitle() { // getter subTitle
        return subTitle; // trả subTitle
    }
    public void setSubTitle(String subTitle) { // setter subTitle
        this.subTitle = subTitle; // gán subTitle
    }
    public int getTopicCount() { // getter topicCount
        return topicCount; // trả topicCount
    }
    public void setTopicCount(int topicCount) { // setter topicCount
        this.topicCount = topicCount; // gán topicCount
    }
    public int getWordCount() { // getter wordCount
        return wordCount; // trả wordCount
    }
    public void setWordCount(int wordCount) { // setter wordCount
        this.wordCount = wordCount; // gán wordCount
    }
    public int getActiveWordCount() { // getter activeWordCount
        return activeWordCount; // trả activeWordCount
    }
    public void setActiveWordCount(int activeWordCount) { // setter activeWordCount
        this.activeWordCount = activeWordCount; // gán activeWordCount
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
