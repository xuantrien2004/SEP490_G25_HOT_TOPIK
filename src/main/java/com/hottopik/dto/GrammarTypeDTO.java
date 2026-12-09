package com.hottopik.dto; // gói com.hottopik.dto

// ===== GrammarTypeDTO: NHÓM / LOẠI NGỮ PHÁP CHO TRANG QUẢN LÝ =====
// Dùng ở ContentManagementService, ContentPortalController
public class GrammarTypeDTO { // class DTO
    private Integer id; // Thêm trường id này
    private String name; // tên
    private int level; // cấp độ TOPIK
    private int groupNo; // số nhóm
    private int grammarCount; // số lượng ngữ pháp
    private String description; // mô tả
    private boolean active; // đang bật?

    // Cập nhật constructor có nhận id hoặc thêm getter/setter đầy đủ
    public GrammarTypeDTO(Integer id, String name, int level, int grammarCount, String description, boolean active) { // constructor không có số nhóm
        this(id, name, level, 0, grammarCount, description, active); // gọi constructor đầy đủ với groupNo = 0
    }

    public GrammarTypeDTO(Integer id, String name, int level, int groupNo, int grammarCount, String description, boolean active) { // constructor đầy đủ
        this.id = id; // gán id
        this.name = name; // gán name
        this.level = level; // gán level
        this.groupNo = groupNo; // gán groupNo
        this.grammarCount = grammarCount; // gán grammarCount
        this.description = description; // gán description
        this.active = active; // gán active
    }

    // Getters và Setters
    public Integer getId() { return id; } // getter id
    public void setId(Integer id) { this.id = id; } // setter id

    public String getName() { return name; } // getter name
    public void setName(String name) { this.name = name; } // setter name

    public int getLevel() { return level; } // getter level
    public void setLevel(int level) { this.level = level; } // setter level

    public int getGroupNo() { return groupNo; } // getter groupNo
    public void setGroupNo(int groupNo) { this.groupNo = groupNo; } // setter groupNo

    public int getGrammarCount() { return grammarCount; } // getter grammarCount
    public void setGrammarCount(int grammarCount) { this.grammarCount = grammarCount; } // setter grammarCount

    public String getDescription() { return description; } // getter description
    public void setDescription(String description) { this.description = description; } // setter description

    public boolean isActive() { return active; } // getter active
    public void setActive(boolean active) { this.active = active; } // setter active
}
