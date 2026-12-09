
package com.hottopik.dto; // gói com.hottopik.dto

// ===== GrammarExampleForm: FORM 1 CÂU VÍ DỤ NGỮ PHÁP =====
// Bind ở ContentPortalController; dùng ở GrammarService, GrammarExampleService, GrammarExcelService
public class GrammarExampleForm { // class form

    private Long id; // id (khoá chính)

    private String sentenceKo; // tiếng Hàn câu

    private String sentenceVi; // tiếng Việt câu

    private Short sortOrder = 0; // thứ tự hiển thị (mặc định 0)

    public GrammarExampleForm() { // constructor rỗng (JPA / Spring cần)
    }

    public Long getId() { // getter id
        return id; // trả id
    }

    public void setId(Long id) { // setter id
        this.id = id; // gán id
    }

    public String getSentenceKo() { // getter sentenceKo
        return sentenceKo; // trả sentenceKo
    }

    public void setSentenceKo(String sentenceKo) { // setter sentenceKo
        this.sentenceKo = sentenceKo; // gán sentenceKo
    }

    public String getSentenceVi() { // getter sentenceVi
        return sentenceVi; // trả sentenceVi
    }

    public void setSentenceVi(String sentenceVi) { // setter sentenceVi
        this.sentenceVi = sentenceVi; // gán sentenceVi
    }

    public Short getSortOrder() { // getter sortOrder
        return sortOrder; // trả sortOrder
    }

    public void setSortOrder(Short sortOrder) { // setter sortOrder
        this.sortOrder = sortOrder; // gán sortOrder
    }
}
