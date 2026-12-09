package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ

// Nguồn đề: một bộ câu hỏi nhập từ Excel, ví dụ "TOPIK II kỳ 83 (2022)".
// ===== ExamSource: BẢNG exam_sources (NGUỒN ĐỀ GỐC ĐÃ IMPORT) =====
// Tạo ở ExamImportService; dùng ở ContentPortalController, PlacementController, seeder
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "exam_sources", schema = "dbo") // ánh xạ tới bảng exam_sources
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class ExamSource { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, length = 200) // cấu hình cột, bắt buộc, tối đa 200 ký tự
    private String name; // tên

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Track track; // track

    @Column(name = "exam_year") // cột exam_year
    private Integer year; // năm đề

    @Column(name = "exam_round") // cột exam_round
    private Integer round; // kỳ thi (lần thứ)

    @Column(name = "expected_count", nullable = false) // cột expected_count, bắt buộc
    private int expectedCount; // số lượng dự kiến

    @Column(name = "is_assessment", nullable = false) // cột is_assessment, bắt buộc
    private boolean assessment; // đánh giá

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "copyright_note", nullable = false, length = 1000) // cột copyright_note, bắt buộc, tối đa 1000 ký tự
    private String copyrightNote; // ghi chú bản quyền

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(length = 1000) // cấu hình cột, tối đa 1000 ký tự
    private String note; // ghi chú

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private SourceStatus status = SourceStatus.DRAFT; // trạng thái (mặc định SourceStatus.DRAFT)

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "created_by", length = 120) // cột created_by, tối đa 120 ký tự
    private String createdBy; // người tạo

    @Column(name = "activated_at") // cột activated_at
    private LocalDateTime activatedAt; // lúc kích hoạt

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa

    // Nguồn khai đủ số câu của đề thật thì phải kiểm tra đủ cấu trúc và được tạo Full Mock nháp.
    // ===== LÀ ĐỀ THẬT ĐỦ SỐ CÂU? =====
    public boolean isFullExam() { // getter fullExam
        return expectedCount == (track == Track.TOPIK_I ? 70 : 104); // TOPIK I đủ 70 câu, TOPIK II đủ 104 câu
    }
}
