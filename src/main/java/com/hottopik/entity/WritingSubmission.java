package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

// Bài nộp bất biến; payload giữ nguyên đề, bài làm và lịch sử chấm tại thời điểm nộp.
// ===== WritingSubmission: BẢNG BÀI VIẾT GỬI GIÁO VIÊN CHẤM =====
// Ghi ở WritingSubmissionService; chấm ở TeacherPortal; đọc ở QuestionCorrectionService, LearnerQuotaService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "writing_submissions", schema = "dbo") // ánh xạ tới bảng writing_submissions
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
public class WritingSubmission { // khai báo entity
    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)
    // Bảng hiện có dùng user_id làm FK; learner_id vẫn được giữ cho các truy vấn bài nộp hiện tại.
    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng
    @Column(name = "learner_id", nullable = false) // cột learner_id, bắt buộc
    private Long learnerId; // id học viên
    @Column(name = "prompt_id", nullable = false) // cột prompt_id, bắt buộc
    private Long promptId; // id đề bài
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private String mode; // chế độ (luyện tập / thi thử)
    @Column(name = "mentor_id") // cột mentor_id
    private Long mentorId; // id giáo viên
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, length = 40) // cấu hình cột, bắt buộc, tối đa 40 ký tự
    private String status; // trạng thái
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, columnDefinition = "nvarchar(max)") // cấu hình cột, bắt buộc, kiểu nvarchar(max) (văn bản dài)
    private String payload; // dữ liệu gửi về
    @Version // khoá lạc quan: chống 2 người sửa đè nhau
    private Long version; // phiên bản (khoá lạc quan)
}
