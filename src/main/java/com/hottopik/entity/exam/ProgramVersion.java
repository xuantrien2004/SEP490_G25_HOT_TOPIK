package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.ColumnDefault; // giá trị mặc định
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ

// Một bản thứ tự dạng học. Học viên tạo lộ trình cá nhân từ bản đang phát hành.
// Viết không nằm trong bản này.
// ===== ProgramVersion: BẢNG program_versions (PHIÊN BẢN LỘ TRÌNH HỌC) =====
// Quản lý ở ProgramRoadmapService (Content Manager); học viên theo qua LearnerRoadmapService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "program_versions", schema = "dbo", // ánh xạ tới bảng program_versions
        uniqueConstraints = @UniqueConstraint(name = "uq_program_versions_code", columnNames = "version_code")) // mã phiên bản không trùng
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class ProgramVersion { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "version_code", nullable = false, length = 20) // cột version_code, bắt buộc, tối đa 20 ký tự
    private String versionCode; // mã phiên bản

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(length = 500) // cấu hình cột, tối đa 500 ký tự
    private String note; // ghi chú

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 20) // cấu hình cột, bắt buộc, tối đa 20 ký tự
    private ProgramStatus status = ProgramStatus.DRAFT; // trạng thái (mặc định ProgramStatus.DRAFT)

    // Các mốc ôn, ví dụ 2,7,14.
    @Column(name = "review_offsets", nullable = false, length = 30) // cột review_offsets, bắt buộc, tối đa 30 ký tự
    private String reviewOffsets = "2,7,14"; // các mốc ôn lại (ngày)

    @Column(name = "weekly_review_questions", nullable = false) // cột weekly_review_questions, bắt buộc
    private int weeklyReviewQuestions = 20; // số câu ôn mỗi tuần

    // Tỉ lệ ba chặng Làm quen, Tăng tốc, Nước rút. Cộng đủ 100.
    @Column(name = "phase_split", nullable = false, length = 20) // cột phase_split, bắt buộc, tối đa 20 ký tự
    private String phaseSplit = "40,40,20"; // tỉ lệ các giai đoạn (%)

    @Column(name = "sessions_per_type", nullable = false) // cột sessions_per_type, bắt buộc
    @ColumnDefault("4") // giá trị mặc định ở DB
    private int sessionsPerType = 4; // số buổi cho mỗi dạng

    @Column(name = "questions_per_session", nullable = false) // cột questions_per_session, bắt buộc
    @ColumnDefault("8") // giá trị mặc định ở DB
    private int questionsPerSession = 8; // số câu mỗi buổi

    @Column(name = "pending_action", length = 10) // cột pending_action, tối đa 10 ký tự
    private String pendingAction; // thao tác đang chờ (luồng duyệt cũ)

    @Column(name = "approval_request_id") // cột approval_request_id
    private Long approvalRequestId; // id yêu cầu duyệt (luồng cũ)

    @Column(name = "created_by") // cột created_by
    private Long createdBy; // người tạo

    @Column(name = "published_at") // cột published_at
    private LocalDateTime publishedAt; // lúc xuất bản

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa
}
