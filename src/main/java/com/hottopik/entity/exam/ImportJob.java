package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Một lần tải file Excel cho nguồn đề; "Tải lại file đã sửa" tạo job mới và job cũ thành SUPERSEDED.
// ===== ImportJob: BẢNG import_jobs (PHIÊN IMPORT FILE ĐỀ) =====
// Tạo ở ExamImportService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "import_jobs", schema = "dbo") // ánh xạ tới bảng import_jobs
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class ImportJob { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "source_id") // khoá ngoại source_id
    private ExamSource source; // nguồn

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "file_name", nullable = false, length = 255) // cột file_name, bắt buộc, tối đa 255 ký tự
    private String fileName; // tên tệp

    @Column(name = "file_path", nullable = false, length = 500) // cột file_path, bắt buộc, tối đa 500 ký tự
    private String filePath; // đường dẫn tệp

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 12) // cấu hình cột, bắt buộc, tối đa 12 ký tự
    private ImportJobStatus status = ImportJobStatus.VALIDATING; // trạng thái (mặc định ImportJobStatus.VALIDATING)

    @Column(name = "mcq_rows", nullable = false) // cột mcq_rows, bắt buộc
    private int mcqRows; // số dòng câu trắc nghiệm

    @Column(name = "writing_rows", nullable = false) // cột writing_rows, bắt buộc
    private int writingRows; // số dòng câu Viết

    @Column(name = "error_count", nullable = false) // cột error_count, bắt buộc
    private int errorCount; // số lượng lỗi

    @Column(name = "warning_count", nullable = false) // cột warning_count, bắt buộc
    private int warningCount; // số cảnh báo

    @Lob // dữ liệu lớn (NVARCHAR(MAX) / CLOB)
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "issues_json") // cột issues_json
    private String issuesJson; // danh sách lỗi / cảnh báo (JSON)

    // Bản đề đang sửa trên web. Excel chỉ tạo bản này; kích hoạt đọc bản này, không đọc lại file.
    @Lob // dữ liệu lớn (NVARCHAR(MAX) / CLOB)
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "draft_json") // cột draft_json
    private String draftJson; // (JSON) bản nháp

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "created_by", length = 120) // cột created_by, tối đa 120 ký tự
    private String createdBy; // người tạo

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @Column(name = "validated_at") // cột validated_at
    private LocalDateTime validatedAt; // lúc kiểm tra xong
}
