package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter

import java.time.LocalDateTime; // ngày giờ

// "Sổ ngữ pháp" của học viên: mỗi dòng là một mẫu ngữ pháp người học đánh dấu ⭐ để ôn lại.
// Lưu ở DB (không dùng localStorage như Sổ từ chưa thuộc) để giữ được khi đổi máy và để sau này
// quiz ngữ pháp đọc được danh sách từ server. Mỗi người chỉ lưu một mẫu một lần (unique user_id + grammar_id).
// ===== UserSavedGrammar: BẢNG user_saved_grammars (SỔ TAY NGỮ PHÁP) =====
// Dùng ở SavedGrammarService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "user_saved_grammars", schema = "dbo", // ánh xạ tới bảng user_saved_grammars
        uniqueConstraints = @UniqueConstraint(name = "UQ_user_saved_grammars", columnNames = {"user_id", "grammar_id"}), // (học viên, ngữ pháp) không trùng
        indexes = @Index(name = "ix_saved_grammars_user", columnList = "user_id, created_at")) // chỉ mục học viên + ngày lưu
// Ngữ pháp học viên lưu vào sổ tay (mỗi học viên lưu một ngữ pháp tối đa một lần).
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class UserSavedGrammar { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "grammar_id", nullable = false, foreignKey = @ForeignKey(name = "FK_saved_grammars_grammar")) // khoá ngoại grammar_id, bắt buộc
    private Grammar grammar; // ngữ pháp

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        if (createdAt == null) createdAt = LocalDateTime.now(); // chưa có thì gán = bây giờ
    }
}
