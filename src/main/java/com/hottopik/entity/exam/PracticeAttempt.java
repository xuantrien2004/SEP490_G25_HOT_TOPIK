package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo

import java.time.LocalDateTime; // ngày giờ

// ===== PracticeAttempt: BẢNG practice_attempts (LƯỢT LUYỆN DẠNG CÂU) =====
// Dùng ở PracticeService, ProgressService, ReportAttemptService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "practice_attempts", schema = "dbo", indexes = { // ánh xạ tới bảng practice_attempts
        @Index(name = "ix_practice_user_type", columnList = "user_id, type_code, completed_at") // chỉ mục trên cột user_id, type_code, completed_at
}) // kết thúc chỉ mục
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class PracticeAttempt { // khai báo entity
    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng

    @Column(name = "user_email", nullable = false, length = 255) // cột user_email, bắt buộc, tối đa 255 ký tự
    private String userEmail; // email người dùng

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Track track; // track

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Skill skill; // kỹ năng

    @Column(name = "type_code", nullable = false, length = 10) // cột type_code, bắt buộc, tối đa 10 ký tự
    private String typeCode; // mã loại

    @Column(name = "question_ids", nullable = false, length = 4000) // cột question_ids, bắt buộc, tối đa 4000 ký tự
    private String questionIds; // các id câu hỏi

    @Column(name = "answers_json", nullable = false, length = 4000) // cột answers_json, bắt buộc, tối đa 4000 ký tự
    private String answersJson = "{}"; // (JSON) đáp án (mặc định "{}")

    @Column(name = "score", nullable = false) // cột score, bắt buộc
    private int score; // điểm

    @Column(name = "total", nullable = false) // cột total, bắt buộc
    private int total; // tổng

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "started_at", nullable = false, updatable = false) // cột started_at, bắt buộc, không cho sửa
    private LocalDateTime startedAt; // thời điểm bắt đầu

    @Column(name = "credited_answers_json", length = 4000) // cột credited_answers_json, tối đa 4000 ký tự
    private String creditedAnswersJson = "{}"; // đáp án được cộng điểm sau sửa câu (JSON)

    @Column(name = "checked_answers_json", length = 4000) // cột checked_answers_json, tối đa 4000 ký tự
    private String checkedAnswersJson = "{}"; // đáp án đã kiểm tra (JSON)

    @Column(name = "flags_json", length = 4000) // cột flags_json, tối đa 4000 ký tự
    private String flagsJson = "[]"; // câu đánh dấu (JSON)

    @Column(name = "elapsed_seconds") // cột elapsed_seconds
    private Integer elapsedSeconds = 0; // số giây đã làm

    @Column(name = "completed_at") // cột completed_at
    private LocalDateTime completedAt; // thời điểm hoàn thành
}
