package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.*; // các class trong gói lombok
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ

// ===== Topic: BẢNG topics (CHỦ ĐỀ TỪ VỰNG) =====
// Quản lý ở VocabularyService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "topics", schema = "dbo") // ánh xạ tới bảng topics
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class Topic { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "level", nullable = false) // cột level, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Integer level = 1; // cấp độ TOPIK (mặc định 1)

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "name", length = 100, nullable = false, columnDefinition = "NVARCHAR(100)") // cột name, bắt buộc, tối đa 100 ký tự, kiểu NVARCHAR(100)
    private String name; // tên

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "description", length = 500, columnDefinition = "NVARCHAR(500)") // cột description, tối đa 500 ký tự, kiểu NVARCHAR(500)
    private String description; // mô tả

    @Column(name = "status", length = 10, nullable = false) // cột status, bắt buộc, tối đa 10 ký tự
    @Builder.Default // giá trị mặc định khi dùng builder
    private String status = "ACTIVE"; // trạng thái (mặc định "ACTIVE")

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa
}
