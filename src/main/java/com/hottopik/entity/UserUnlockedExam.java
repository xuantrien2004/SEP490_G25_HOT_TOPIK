package com.hottopik.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "user_unlocked_exams", schema = "dbo",
        uniqueConstraints = @UniqueConstraint(name = "UQ_user_unlocked_exam", columnNames = {"user_id", "exam_id"}))
@Getter
@Setter
@NoArgsConstructor
public class UserUnlockedExam {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "exam_id", nullable = false)
    private Long examId;

    @Column(name = "spent_coins", nullable = false)
    private int spentCoins = 0;

    @Column(name = "unlocked_at", nullable = false, updatable = false)
    private LocalDateTime unlockedAt = LocalDateTime.now();

    public UserUnlockedExam(Long userId, Long examId, int spentCoins) {
        this.userId = userId;
        this.examId = examId;
        this.spentCoins = spentCoins;
        this.unlockedAt = LocalDateTime.now();
    }

    @PrePersist
    void onCreate() {
        if (unlockedAt == null) unlockedAt = LocalDateTime.now();
    }
}
