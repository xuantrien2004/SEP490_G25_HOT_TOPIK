package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// ===== ExamAttempt: BẢNG exam_attempts (LƯỢT LÀM ĐỀ THI THỬ) =====
// Tạo / lưu / nộp ở LearnerExamService; đọc ở ProgressService, ReportAttemptService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "exam_attempts", schema = "dbo", indexes = { // ánh xạ tới bảng exam_attempts
        @Index(name = "ix_exam_attempt_user_exam", columnList = "user_id,exam_id,started_at") // chỉ mục trên cột user_id,exam_id,started_at
}) // kết thúc chỉ mục
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class ExamAttempt { // khai báo entity
    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "exam_id", nullable = false) // khoá ngoại exam_id, bắt buộc
    private Exam exam; // đề thi

    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "answers_json", nullable = false, columnDefinition = "nvarchar(max)") // cột answers_json, bắt buộc, kiểu nvarchar(max) (văn bản dài)
    private String answersJson = "{}"; // (JSON) đáp án (mặc định "{}")

    @Column(name = "remaining_seconds", nullable = false) // cột remaining_seconds, bắt buộc
    private int remainingSeconds; // số giây còn lại (lưu khi tạm dừng)

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(name = "current_skill", length = 20) // cột current_skill, tối đa 20 ký tự
    private Skill currentSkill; // kỹ năng hiện tại

    @Column(name = "listening_seconds") // cột listening_seconds
    private Integer listeningSeconds; // giây đã dùng phần Nghe

    @Column(name = "reading_seconds") // cột reading_seconds
    private Integer readingSeconds; // giây đã dùng phần Đọc

    @Column(name = "writing_seconds") // cột writing_seconds
    private Integer writingSeconds; // giây đã dùng phần Viết

    @Column(name = "last_active_at") // cột last_active_at
    private LocalDateTime lastActiveAt; // lúc đang bật lần cuối

    @Column(name = "started_at", nullable = false) // cột started_at, bắt buộc
    private LocalDateTime startedAt = LocalDateTime.now(); // thời điểm bắt đầu (mặc định LocalDateTime.now())

    @Column(name = "credited_answers_json", length = 4000) // cột credited_answers_json, tối đa 4000 ký tự
    private String creditedAnswersJson = "{}"; // đáp án được cộng điểm sau sửa câu (JSON)

    @Column(name = "checked_answers_json", length = 4000) // cột checked_answers_json, tối đa 4000 ký tự
    private String checkedAnswersJson = "{}"; // đáp án đã kiểm tra (JSON)

    @Column(name = "completed_at") // cột completed_at
    private LocalDateTime completedAt; // thời điểm hoàn thành

    @Column(nullable = false) // cấu hình cột, bắt buộc
    private int correct; // đúng

    @Column(nullable = false) // cấu hình cột, bắt buộc
    private int total; // tổng
}
