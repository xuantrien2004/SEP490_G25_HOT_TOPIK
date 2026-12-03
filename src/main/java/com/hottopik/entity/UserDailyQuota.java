package com.hottopik.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Theo dõi hạn mức sử dụng theo ngày của học viên (Practice attempts, AI writing evaluations).
 * Tự động phân tách theo ngày (usageDate) để reset định ngạch mà không cần cronjob.
 */
@Entity
@Table(name = "user_daily_quota", schema = "dbo",
        uniqueConstraints = @UniqueConstraint(name = "UQ_user_daily_quota", columnNames = {"user_id", "usage_date"}))
@Getter
@Setter
@NoArgsConstructor
public class UserDailyQuota {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "usage_date", nullable = false)
    private LocalDate usageDate;

    @Column(name = "practice_count", nullable = false)
    private int practiceCount = 0;

    @Column(name = "ai_writing_count", nullable = false)
    private int aiWritingCount = 0;

    @Column(name = "bonus_practice_count", nullable = false)
    private int bonusPracticeCount = 0;

    @Column(name = "bonus_ai_writing_count", nullable = false)
    private int bonusAiWritingCount = 0;

    @Column(name = "bonus_teacher_review_count", nullable = false)
    private int bonusTeacherReviewCount = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public UserDailyQuota(Long userId, LocalDate usageDate) {
        this.userId = userId;
        this.usageDate = usageDate;
        this.practiceCount = 0;
        this.aiWritingCount = 0;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        updatedAt = createdAt;
        if (usageDate == null) usageDate = LocalDate.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
