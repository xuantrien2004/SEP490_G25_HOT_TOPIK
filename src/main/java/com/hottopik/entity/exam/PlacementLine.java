package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter

// Một dạng và số câu trong đề kiểm tra trình độ 20 câu.
// ===== PlacementLine: BẢNG placement_lines (CẤU HÌNH ĐỀ ĐẦU VÀO: DẠNG + SỐ CÂU) =====
// Dùng ở PlacementService, PlacementBankSeeder
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "placement_lines", schema = "dbo", uniqueConstraints = @UniqueConstraint( // ánh xạ tới bảng placement_lines
        name = "uq_placement_line", columnNames = {"paper_code", "type_code"})) // (mã đề, dạng) không trùng
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class PlacementLine { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "paper_code", nullable = false, length = 20) // cột paper_code, bắt buộc, tối đa 20 ký tự
    private String paperCode; // mã đề

    @Column(name = "type_code", nullable = false, length = 10) // cột type_code, bắt buộc, tối đa 10 ký tự
    private String typeCode; // mã loại

    @Column(name = "question_count", nullable = false) // cột question_count, bắt buộc
    private int questionCount; // số lượng câu hỏi

    @Column(name = "sort_order", nullable = false) // cột sort_order, bắt buộc
    private int sortOrder; // thứ tự hiển thị
}
