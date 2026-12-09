
package com.hottopik.dto; // gói com.hottopik.dto

import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu List

// ===== GrammarForm: FORM THÊM / SỬA NGỮ PHÁP =====
// Bind ở ContentPortalController; truyền vào GrammarService; tạo từ Excel ở GrammarExcelService
public class GrammarForm { // class form

    private Long id; // id (khoá chính)

    private Integer groupId; // id nhóm

    private Short level; // cấp độ TOPIK

    private String pattern; // mẫu

    private String translation; // bản dịch

    private String meaning; // nghĩa

    private String explanation; // giải thích

    private String notes; // ghi chú

    private Boolean isFrequent = false; // thường gặp (mặc định false)

    private Short sortOrder = 0; // thứ tự hiển thị (mặc định 0)

    private String status = "DRAFT"; // trạng thái (mặc định "DRAFT")

    private List<GrammarExampleForm> examples = new ArrayList<>(); // ví dụ (mặc định new ArrayList<>())

    public GrammarForm() { // constructor rỗng (JPA / Spring cần)
    }

    public Long getId() { // getter id
        return id; // trả id
    }

    public void setId(Long id) { // setter id
        this.id = id; // gán id
    }

    public Integer getGroupId() { // getter groupId
        return groupId; // trả groupId
    }

    public void setGroupId(Integer groupId) { // setter groupId
        this.groupId = groupId; // gán groupId
    }

    public Short getLevel() { // getter level
        return level; // trả level
    }

    public void setLevel(Short level) { // setter level
        this.level = level; // gán level
    }

    public String getPattern() { // getter pattern
        return pattern; // trả pattern
    }

    public void setPattern(String pattern) { // setter pattern
        this.pattern = pattern; // gán pattern
    }

    public String getTranslation() { // getter translation
        return translation; // trả translation
    }

    public void setTranslation(String translation) { // setter translation
        this.translation = translation; // gán translation
    }

    public String getMeaning() { // getter meaning
        return meaning; // trả meaning
    }

    public void setMeaning(String meaning) { // setter meaning
        this.meaning = meaning; // gán meaning
    }

    public String getExplanation() { // getter explanation
        return explanation; // trả explanation
    }

    public void setExplanation(String explanation) { // setter explanation
        this.explanation = explanation; // gán explanation
    }

    public String getNotes() { // getter notes
        return notes; // trả notes
    }

    public void setNotes(String notes) { // setter notes
        this.notes = notes; // gán notes
    }

    public Boolean getIsFrequent() { // getter isFrequent
        return isFrequent; // trả isFrequent
    }

    public void setIsFrequent(Boolean isFrequent) { // setter isFrequent
        this.isFrequent = isFrequent; // gán isFrequent
    }

    public Short getSortOrder() { // getter sortOrder
        return sortOrder; // trả sortOrder
    }

    public void setSortOrder(Short sortOrder) { // setter sortOrder
        this.sortOrder = sortOrder; // gán sortOrder
    }

    public String getStatus() { // getter status
        return status; // trả status
    }

    public void setStatus(String status) { // setter status
        this.status = status; // gán status
    }

    public List<GrammarExampleForm> getExamples() { // getter examples
        return examples; // trả examples
    }

    public void setExamples(List<GrammarExampleForm> examples) { // setter examples
        this.examples = examples != null // null -> danh sách rỗng
                ? examples // có thì dùng
                : new ArrayList<>(); // không có
    }
}
