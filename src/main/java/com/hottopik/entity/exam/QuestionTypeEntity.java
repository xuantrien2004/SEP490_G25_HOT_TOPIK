package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

// Bản ghi DB của 42 dạng câu, đồng bộ từ QuestionTypeCatalog lúc khởi động.
// ===== QuestionTypeEntity: BẢNG question_types (LOẠI CÂU HỎI, KHOÁ LÀ MÃ) =====
// Seed ở QuestionTypeSeeder
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "question_types", schema = "dbo") // ánh xạ tới bảng question_types
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class QuestionTypeEntity { // khai báo entity

    @Id // khoá chính
    @Column(length = 10) // cấu hình cột, tối đa 10 ký tự
    private String code; // mã

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Track track; // track

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Skill skill; // kỹ năng

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "name_vi", nullable = false, length = 200) // cột name_vi, bắt buộc, tối đa 200 ký tự
    private String name; // tên

    @Column(name = "number_ranges", nullable = false, length = 60) // cột number_ranges, bắt buộc, tối đa 60 ký tự
    private String ranges; // khoảng số câu áp dụng

    @Column(name = "zone_min", nullable = false) // cột zone_min, bắt buộc
    private int zoneMin; // tối thiểu vùng

    @Column(name = "zone_max", nullable = false) // cột zone_max, bắt buộc
    private int zoneMax; // tối đa vùng

    @Column(name = "questions_per_session", nullable = false) // cột questions_per_session, bắt buộc
    private int requiredCount; // số câu cần có

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "instruction_ko", length = 500) // cột instruction_ko, tối đa 500 ký tự
    private String instructionKo; // hướng dẫn tiếng Hàn

    @Column(name = "order_in_roadmap") // cột order_in_roadmap
    private Integer sortOrder; // thứ tự hiển thị

    // Khuôn hiển thị. Nhiều dạng chuẩn có thể dùng chung một khuôn.
    @Column(name = "template_code", length = 20) // cột template_code, tối đa 20 ký tự
    private String templateCode; // mã mẫu
}
