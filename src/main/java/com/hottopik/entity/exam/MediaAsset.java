package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// ===== MediaAsset: BẢNG media_assets (ẢNH / AUDIO CỦA NGUỒN ĐỀ) =====
// Tạo ở ExamImportService; dùng ở QuestionBankService, seeder
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "media_assets", schema = "dbo", // ánh xạ tới bảng media_assets
        uniqueConstraints = @UniqueConstraint(name = "uq_media_source_file", columnNames = {"source_id", "filename"})) // (nguồn, tên tệp) không trùng
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class MediaAsset { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "source_id") // khoá ngoại source_id
    private ExamSource source; // nguồn

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, length = 255) // cấu hình cột, bắt buộc, tối đa 255 ký tự
    private String filename; // tên tệp

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private MediaKind kind; // loại

    @Column(name = "size_bytes", nullable = false) // cột size_bytes, bắt buộc
    private long sizeBytes; // dung lượng (byte)

    @Column(name = "storage_path", nullable = false, length = 500) // cột storage_path, bắt buộc, tối đa 500 ký tự
    private String storagePath; // đường dẫn lưu trữ

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo
}
