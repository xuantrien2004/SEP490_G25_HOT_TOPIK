package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter

// Một dạng trong thứ tự lộ trình. orderNo tăng trong cả bản, mỗi track giữ thứ tự riêng khi đổi chỗ.
// ===== ProgramVersionItem: BẢNG MỤC TRONG LỘ TRÌNH (1 MẪU CÂU HỎI) =====
// Dùng ở ProgramRoadmapService, ProgramVersionSeeder
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "program_version_items", schema = "dbo", // ánh xạ tới bảng program_version_items
        uniqueConstraints = @UniqueConstraint(name = "uq_program_item_template", columnNames = {"program_id", "template_id"})) // (lộ trình, mẫu) không trùng
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class ProgramVersionItem { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "program_id", nullable = false) // khoá ngoại program_id, bắt buộc
    private ProgramVersion program; // lộ trình

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "template_id", nullable = false) // khoá ngoại template_id, bắt buộc
    private QuestionTemplate template; // mẫu

    @Column(name = "order_no", nullable = false) // cột order_no, bắt buộc
    private int orderNo; // số đơn
}
