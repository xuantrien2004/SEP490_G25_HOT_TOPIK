package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter

import java.time.LocalDateTime; // ngày giờ

// Một lượt làm bài kiểm tra trình độ.
// ===== PlacementAttempt: BẢNG placement_attempts (LƯỢT KIỂM TRA ĐẦU VÀO) =====
// Dùng ở PlacementService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "placement_attempts", schema = "dbo") // ánh xạ tới bảng placement_attempts
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class PlacementAttempt { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id") // cột user_id
    private Long userId; // id học viên / người dùng

    @Column(name = "user_email", length = 200) // cột user_email, tối đa 200 ký tự
    private String userEmail; // email người dùng

    @Column(name = "paper_code", nullable = false, length = 20) // cột paper_code, bắt buộc, tối đa 20 ký tự
    private String paperCode; // mã đề

    @Column(name = "question_ids", nullable = false, length = 2000) // cột question_ids, bắt buộc, tối đa 2000 ký tự
    private String questionIds; // các id câu hỏi

    @Column(nullable = false) // cấu hình cột, bắt buộc
    private int total; // tổng

    @Column(name = "answers_json", nullable = false, length = 4000) // cột answers_json, bắt buộc, tối đa 4000 ký tự
    private String answersJson = "{}"; // (JSON) đáp án (mặc định "{}")

    @Column(name = "correct_count", nullable = false) // cột correct_count, bắt buộc
    private int correctCount; // số lượng đúng

    @Column(name = "listen_correct", nullable = false) // cột listen_correct, bắt buộc
    private int listenCorrect; // đúng nghe

    @Column(name = "listen_total", nullable = false) // cột listen_total, bắt buộc
    private int listenTotal; // tổng nghe

    @Column(name = "read_correct", nullable = false) // cột read_correct, bắt buộc
    private int readCorrect; // đúng đã đọc

    @Column(name = "read_total", nullable = false) // cột read_total, bắt buộc
    private int readTotal; // tổng đã đọc

    @Column(nullable = false) // cấu hình cột, bắt buộc
    private int points; // điểm

    @Column(name = "completed_at") // cột completed_at
    private LocalDateTime completedAt; // thời điểm hoàn thành

    @Column(name = "started_at", nullable = false) // cột started_at, bắt buộc
    private LocalDateTime startedAt = LocalDateTime.now(); // thời điểm bắt đầu (mặc định LocalDateTime.now())
}
