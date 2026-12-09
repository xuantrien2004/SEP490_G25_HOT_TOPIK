
package com.hottopik.dto; // gói com.hottopik.dto

// ===== GrammarGroupForm: FORM NHÓM NGỮ PHÁP =====
// Bind ở ContentPortalController; dùng ở GrammarGroupService, GrammarExcelService
public class GrammarGroupForm { // class form

    private Integer id; // id (khoá chính)

    private Short level; // cấp độ TOPIK

    private Short groupNo; // số nhóm

    private String nameVi; // tiếng Việt tên

    public GrammarGroupForm() { // constructor rỗng (JPA / Spring cần)
    }

    public Integer getId() { // getter id
        return id; // trả id
    }

    public void setId(Integer id) { // setter id
        this.id = id; // gán id
    }

    public Short getLevel() { // getter level
        return level; // trả level
    }

    public void setLevel(Short level) { // setter level
        this.level = level; // gán level
    }

    public Short getGroupNo() { // getter groupNo
        return groupNo; // trả groupNo
    }

    public void setGroupNo(Short groupNo) { // setter groupNo
        this.groupNo = groupNo; // gán groupNo
    }

    public String getNameVi() { // getter nameVi
        return nameVi; // trả nameVi
    }

    public void setNameVi(String nameVi) { // setter nameVi
        this.nameVi = nameVi; // gán nameVi
    }
}
