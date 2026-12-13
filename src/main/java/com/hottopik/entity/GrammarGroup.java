
package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import java.time.LocalDateTime; // ngày giờ
import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu List
import com.fasterxml.jackson.annotation.JsonIgnore; // bỏ qua khi xuất JSON
import org.springframework.data.annotation.CreatedDate; // dùng CreatedDate
import org.springframework.data.annotation.LastModifiedDate; // dùng LastModifiedDate
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

// ===== GrammarGroup: BẢNG grammar_groups (NHÓM NGỮ PHÁP THEO CẤP) =====
// Quản lý ở GrammarGroupService; hiển thị ở TheoryController, ContentPortalController
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table( // ánh xạ bảng
        name = "grammar_groups", // tên bảng grammar_groups
        schema = "dbo", // schema dbo
        uniqueConstraints = { // ràng buộc không trùng
                @UniqueConstraint( // ràng buộc không trùng
                        name = "UQ_grammar_groups", // tên ràng buộc
                        columnNames = {"level", "group_no"} // (cấp, số nhóm) không trùng
                ) // kết thúc
        }
) // kết thúc @Table
public class GrammarGroup { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Integer id; // id (khoá chính)

    @Column(name = "level", nullable = false) // cột level, bắt buộc
    private Short level; // cấp độ TOPIK

    @Column(name = "group_no", nullable = false) // cột group_no, bắt buộc
    private Short groupNo; // số nhóm

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column( // cấu hình cột
            name = "name_vi", // cột name_vi
            nullable = false, // bắt buộc
            length = 100, // tối đa 100 ký tự
            columnDefinition = "nvarchar(100)" // kiểu nvarchar(100) (Unicode)
    ) // kết thúc
    private String nameVi; // tiếng Việt tên

    @Column(name = "status", nullable = false, length = 10) // cột status, bắt buộc, tối đa 10 ký tự
    private String status = "ACTIVE"; // trạng thái (mặc định "ACTIVE")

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

    // Tự động cập nhật thời gian trước khi UPDATE vào Database
    @PreUpdate // JPA tự gọi trước khi UPDATE
    protected void onUpdate() { // cập nhật thời điểm sửa trước khi UPDATE
        this.updatedAt = LocalDateTime.now(); // ngày sửa = bây giờ
    }

    @JsonIgnore // không xuất ra JSON
    @OneToMany(mappedBy = "grammarGroup", fetch = FetchType.LAZY) // quan hệ một-nhiều, tải lười (chỉ query khi dùng tới), phía ngược của trường grammarGroup
    private List<Grammar> grammars = new ArrayList<>(); // danh sách ngữ pháp trong nhóm

    public GrammarGroup() { // constructor rỗng (JPA / Spring cần)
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

    public String getStatus() { // getter status
        return status; // trả status
    }

    public void setStatus(String status) { // setter status
        this.status = (status == null || status.isBlank()) ? "ACTIVE" : status.trim().toUpperCase(); // trống -> ACTIVE, còn lại viết hoa
    }

    public LocalDateTime getCreatedAt() { // getter createdAt
        return createdAt; // trả createdAt
    }

    public LocalDateTime getUpdatedAt() { // getter updatedAt
        return updatedAt; // trả updatedAt
    }

    public List<Grammar> getGrammars() { // getter grammars
        return grammars; // trả grammars
    }

    public void setGrammars(List<Grammar> grammars) { // setter grammars
        this.grammars = grammars; // gán grammars
    }
}
