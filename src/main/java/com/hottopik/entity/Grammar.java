
package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import java.time.LocalDateTime; // ngày giờ
import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu List

// ===== Grammar: BẢNG grammars (MẪU NGỮ PHÁP) =====
// Quản lý ở GrammarService, GrammarExcelService (Content Manager); hiển thị ở trang lý thuyết của học viên
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "grammars", schema = "dbo") // ánh xạ tới bảng grammars
public class Grammar { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn( // khoá ngoại tới nhóm ngữ pháp
            name = "group_id", // cột group_id
            nullable = false, // bắt buộc
            foreignKey = @ForeignKey(name = "FK_grammars_group_id") // tên ràng buộc FK
    ) // kết thúc
    private GrammarGroup grammarGroup; // nhóm ngữ pháp

    @Column(name = "level", nullable = false) // cột level, bắt buộc
    private Short level; // cấp độ TOPIK

    @Column(name = "pattern", nullable = false, length = 100, columnDefinition = "nvarchar(100)") // cột pattern, bắt buộc, tối đa 100 ký tự, kiểu nvarchar(100)
    private String pattern; // mẫu

    @Column(name = "translation", nullable = false, length = 200, columnDefinition = "nvarchar(200)") // cột translation, bắt buộc, tối đa 200 ký tự, kiểu nvarchar(200)
    private String translation; // bản dịch

    @Column(name = "meaning", length = 1000, columnDefinition = "nvarchar(1000)") // cột meaning, tối đa 1000 ký tự, kiểu nvarchar(1000)
    private String meaning; // nghĩa

    @Lob // dữ liệu lớn (NVARCHAR(MAX) / CLOB)
    @Column(name = "explanation", columnDefinition = "nvarchar(max)") // cột explanation, kiểu nvarchar(max) (văn bản dài)
    private String explanation; // giải thích

    @Lob // dữ liệu lớn (NVARCHAR(MAX) / CLOB)
    @Column(name = "notes", columnDefinition = "nvarchar(max)") // cột notes, kiểu nvarchar(max) (văn bản dài)
    private String notes; // ghi chú

    @Column(name = "is_frequent", nullable = false) // cột is_frequent, bắt buộc
    private Boolean isFrequent = false; // thường gặp (mặc định false)

    @Column(name = "sort_order", nullable = false) // cột sort_order, bắt buộc
    private Short sortOrder = 0; // thứ tự hiển thị (mặc định 0)

    @Column(name = "status", nullable = false, length = 10) // cột status, bắt buộc, tối đa 10 ký tự
    private String status = "DRAFT"; // trạng thái (mặc định "DRAFT")

    @Column( // cấu hình cột
            name = "created_at", // cột created_at
            nullable = false // bắt buộc
    ) // kết thúc
    private LocalDateTime createdAt; // thời điểm tạo

    @Column( // cấu hình cột
            name = "updated_at", // cột updated_at
            nullable = false // bắt buộc

    ) // kết thúc
    private LocalDateTime updatedAt; // thời điểm sửa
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

    @OneToMany( // danh sách câu ví dụ
            mappedBy = "grammar", // phía ngược của GrammarExample.grammar
            fetch = FetchType.LAZY, // tải lười
            cascade = CascadeType.ALL, // lưu / xoá ngữ pháp thì lưu / xoá luôn ví dụ
            orphanRemoval = true // gỡ ví dụ khỏi list thì xoá khỏi DB
    ) // kết thúc
    @OrderBy("sortOrder ASC, id ASC") // sắp ví dụ theo thứ tự
    private List<GrammarExample> examples = new ArrayList<>(); // ví dụ (mặc định new ArrayList<>())

    public Grammar() { // constructor rỗng (JPA / Spring cần)
    }

    public Long getId() { // getter id
        return id; // trả id
    }

    public void setId(Long id) { // setter id
        this.id = id; // gán id
    }

    public GrammarGroup getGrammarGroup() { // getter grammarGroup
        return grammarGroup; // trả grammarGroup
    }

    public void setGrammarGroup(GrammarGroup grammarGroup) { // setter grammarGroup
        this.grammarGroup = grammarGroup; // gán grammarGroup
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
    public void setCreatedAt(LocalDateTime createdAt) { // setter createdAt
        this.createdAt = createdAt; // gán createdAt
    }

    public void setUpdatedAt(LocalDateTime updatedAt) { // setter updatedAt
        this.updatedAt = updatedAt; // gán updatedAt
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

    public LocalDateTime getCreatedAt() { // getter createdAt
        return createdAt; // trả createdAt
    }

    public LocalDateTime getUpdatedAt() { // getter updatedAt
        return updatedAt; // trả updatedAt
    }

    public List<GrammarExample> getExamples() { // getter examples
        return examples; // trả examples
    }

    public void setExamples(List<GrammarExample> examples) { // setter examples
        this.examples.clear(); // xoá các ví dụ cũ

        if (examples != null) { // có danh sách mới
            for (GrammarExample example : examples) { // duyệt
                addExample(example); // thêm qua addExample() để gắn 2 chiều → Grammar.addExample() dòng 215
            }
        }
    }

    // ===== THÊM 1 CÂU VÍ DỤ (GẮN 2 CHIỀU) =====
    public void addExample(GrammarExample example) { // gọi từ setExamples(), GrammarExampleService
        if (example != null) { // không null
            examples.add(example); // thêm vào danh sách
            example.setGrammar(this); // gắn ví dụ về ngữ pháp này
        }
    }

    // ===== GỠ 1 CÂU VÍ DỤ =====
    public void removeExample(GrammarExample example) {
        if (example != null) { // không null
            examples.remove(example); // gỡ khỏi danh sách (orphanRemoval sẽ xoá khỏi DB)
            example.setGrammar(null); // bỏ liên kết
        }
    }
}
