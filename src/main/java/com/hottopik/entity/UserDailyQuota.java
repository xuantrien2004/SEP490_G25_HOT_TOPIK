package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter

import java.time.LocalDate; // ngày
import java.time.LocalDateTime; // ngày giờ

// Theo dõi hạn mức sử dụng theo ngày của học viên (Practice attempts, AI writing evaluations).
// Tự động phân tách theo ngày (usageDate) để reset định ngạch mà không cần cronjob.
// ===== UserDailyQuota: BẢNG user_daily_quota (HẠN MỨC SỬ DỤNG THEO NGÀY) =====
// Dùng ở LearnerQuotaService (giới hạn lượt luyện, AI chấm Viết, thưởng thêm lượt)
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "user_daily_quota", schema = "dbo", // ánh xạ tới bảng user_daily_quota
        uniqueConstraints = @UniqueConstraint(name = "UQ_user_daily_quota", columnNames = {"user_id", "usage_date"})) // (học viên, ngày) không trùng
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class UserDailyQuota { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng

    @Column(name = "usage_date", nullable = false) // cột usage_date, bắt buộc
    private LocalDate usageDate; // ngày sử dụng

    @Column(name = "practice_count", nullable = false) // cột practice_count, bắt buộc
    private int practiceCount = 0; // số lượng luyện tập (mặc định 0)

    @Column(name = "ai_writing_count", nullable = false) // cột ai_writing_count, bắt buộc
    private int aiWritingCount = 0; // số lượng bài viết AI (mặc định 0)

    @Column(name = "bonus_practice_count", nullable = false) // cột bonus_practice_count, bắt buộc
    private int bonusPracticeCount = 0; // số lượng luyện tập thưởng (mặc định 0)

    @Column(name = "bonus_ai_writing_count", nullable = false) // cột bonus_ai_writing_count, bắt buộc
    private int bonusAiWritingCount = 0; // số lượng bài viết AI thưởng (mặc định 0)

    @Column(name = "bonus_teacher_review_count", nullable = false) // cột bonus_teacher_review_count, bắt buộc
    private int bonusTeacherReviewCount = 0; // số lượng xem xét giáo viên thưởng (mặc định 0)

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt = LocalDateTime.now(); // thời điểm tạo (mặc định LocalDateTime.now())

    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt = LocalDateTime.now(); // thời điểm sửa (mặc định LocalDateTime.now())

    // ===== CONSTRUCTOR: BẢN GHI HẠN MỨC MỚI CHO 1 NGÀY =====
    public UserDailyQuota(Long userId, LocalDate usageDate) { // gọi từ LearnerQuotaService khi chưa có bản ghi của ngày
        this.userId = userId; // gán userId
        this.usageDate = usageDate; // gán usageDate
        this.practiceCount = 0; // số lượt luyện = 0
        this.aiWritingCount = 0; // số lượt AI chấm = 0
        this.createdAt = LocalDateTime.now(); // ngày tạo
        this.updatedAt = LocalDateTime.now(); // ngày sửa
    }

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        if (createdAt == null) createdAt = LocalDateTime.now(); // chưa có thì gán ngày tạo
        updatedAt = createdAt; // thời điểm sửa = thời điểm tạo
        if (usageDate == null) usageDate = LocalDate.now(); // chưa có ngày thì lấy hôm nay
    }

    @PreUpdate // JPA tự gọi trước khi UPDATE
    void onUpdate() { // cập nhật thời điểm sửa trước khi UPDATE
        updatedAt = LocalDateTime.now(); // thời điểm sửa = bây giờ
    }
}
