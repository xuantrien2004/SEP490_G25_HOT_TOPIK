package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import java.time.LocalDateTime; // ngày giờ
import com.fasterxml.jackson.annotation.JsonIgnore; // bỏ qua khi xuất JSON

// ===== GrammarExample: BẢNG grammar_examples (CÂU VÍ DỤ NGỮ PHÁP) =====
// Quản lý ở GrammarExampleService; nạp kèm Grammar.examples
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "grammar_examples", schema = "dbo") // ánh xạ tới bảng grammar_examples
public class GrammarExample { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @JsonIgnore // không xuất ra JSON
    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn( // khoá ngoại tới ngữ pháp
            name = "grammar_id", // cột grammar_id
            nullable = false, // bắt buộc
            foreignKey = @ForeignKey(name = "FK_grammar_examples_grammar_id") // tên ràng buộc FK
    ) // kết thúc
    private Grammar grammar; // ngữ pháp

    @Column(name = "sentence_ko", nullable = false, length = 500, columnDefinition = "nvarchar(500)") // cột sentence_ko, bắt buộc, tối đa 500 ký tự, kiểu nvarchar(500)
    private String sentenceKo; // tiếng Hàn câu

    @Column(name = "sentence_vi", nullable = false, length = 500, columnDefinition = "nvarchar(500)") // cột sentence_vi, bắt buộc, tối đa 500 ký tự, kiểu nvarchar(500)
    private String sentenceVi; // tiếng Việt câu

    @Column(name = "sort_order", nullable = false) // cột sort_order, bắt buộc
    private Short sortOrder = 0; // thứ tự hiển thị (mặc định 0)

    // Đã xóa insertable = false, updatable = false để Hibernate truyền giá trị
    @Column( // cấu hình cột
            name = "created_at", // cột created_at
            nullable = false // bắt buộc
    ) // kết thúc
    private LocalDateTime createdAt; // thời điểm tạo

    // Đã xóa insertable = false, updatable = false để Hibernate truyền giá trị
    @Column( // cấu hình cột
            name = "updated_at", // cột updated_at
            nullable = false // bắt buộc
    ) // kết thúc
    private LocalDateTime updatedAt; // thời điểm sửa

    // Tự động gán thời gian trước khi INSERT
    @PrePersist // JPA tự gọi trước khi INSERT
    protected void onCreate() { // gán giá trị mặc định trước khi INSERT
        LocalDateTime now = LocalDateTime.now(); // thời điểm hiện tại
        if (this.createdAt == null) { // chưa có ngày tạo
            this.createdAt = now; // gán = bây giờ
        }
        if (this.updatedAt == null) { // chưa có ngày sửa
            this.updatedAt = now; // gán = bây giờ
        }
    }

    // Tự động cập nhật thời gian trước khi UPDATE
    @PreUpdate // JPA tự gọi trước khi UPDATE
    protected void onUpdate() { // cập nhật thời điểm sửa trước khi UPDATE
        this.updatedAt = LocalDateTime.now(); // ngày sửa = bây giờ
    }

    public GrammarExample() { // constructor rỗng (JPA / Spring cần)
    }

    public Long getId() { // getter id
        return id; // trả id
    }

    public void setId(Long id) { // setter id
        this.id = id; // gán id
    }

    public Grammar getGrammar() { // getter grammar
        return grammar; // trả grammar
    }

    public void setGrammar(Grammar grammar) { // setter grammar
        this.grammar = grammar; // gán grammar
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

    public LocalDateTime getCreatedAt() { // getter createdAt
        return createdAt; // trả createdAt
    }

    public void setCreatedAt(LocalDateTime createdAt) { // setter createdAt
        this.createdAt = createdAt; // gán createdAt
    }

    public LocalDateTime getUpdatedAt() { // getter updatedAt
        return updatedAt; // trả updatedAt
    }

    public void setUpdatedAt(LocalDateTime updatedAt) { // setter updatedAt
        this.updatedAt = updatedAt; // gán updatedAt
    }
}