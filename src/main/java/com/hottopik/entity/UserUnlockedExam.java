package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter

import java.time.LocalDateTime; // ngày giờ

// ===== UserUnlockedExam: BẢNG user_unlocked_exams (ĐỀ ĐÃ MỞ KHOÁ BẰNG XU) =====
// Ghi ở CoinService; đọc ở LearnerExamService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "user_unlocked_exams", schema = "dbo", // ánh xạ tới bảng user_unlocked_exams
        uniqueConstraints = @UniqueConstraint(name = "UQ_user_unlocked_exam", columnNames = {"user_id", "exam_id"})) // (học viên, đề) không trùng
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class UserUnlockedExam { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng

    @Column(name = "exam_id", nullable = false) // cột exam_id, bắt buộc
    private Long examId; // id đề thi

    @Column(name = "spent_coins", nullable = false) // cột spent_coins, bắt buộc
    private int spentCoins = 0; // xu đã tiêu (mặc định 0)

    @Column(name = "unlocked_at", nullable = false, updatable = false) // cột unlocked_at, bắt buộc, không cho sửa
    private LocalDateTime unlockedAt = LocalDateTime.now(); // lúc mở khoá (mặc định LocalDateTime.now())

    // ===== CONSTRUCTOR =====
    public UserUnlockedExam(Long userId, Long examId, int spentCoins) { // gọi từ CoinService khi mở khoá đề
        this.userId = userId; // gán userId
        this.examId = examId; // gán examId
        this.spentCoins = spentCoins; // gán spentCoins
        this.unlockedAt = LocalDateTime.now(); // thời điểm mở khoá = bây giờ
    }

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        if (unlockedAt == null) unlockedAt = LocalDateTime.now(); // chưa có thì gán = bây giờ
    }
}
