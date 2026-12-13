package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// ===== QuestionReport: BẢNG question_reports (HỌC VIÊN BÁO LỖI CÂU HỎI) =====
// Ghi ở QuestionReportService; xử lý ở QuestionCorrectionService (Content Manager)
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "question_reports", schema = "dbo", indexes = { // ánh xạ tới bảng question_reports
        @Index(name = "ix_reports_user", columnList = "user_id, status"), // chỉ mục trên cột user_id, status
        @Index(name = "ix_reports_question", columnList = "question_id") // chỉ mục trên cột question_id
}) // kết thúc danh sách chỉ mục
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class QuestionReport { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng

    @Column(name = "reporter_name", nullable = false, length = 100) // cột reporter_name, bắt buộc, tối đa 100 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String reporterName; // tên người báo

    @Column(name = "reporter_email", nullable = false, length = 255) // cột reporter_email, bắt buộc, tối đa 255 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String reporterEmail; // email người báo

    @Column(name = "question_id") // cột question_id
    private Long questionId; // id câu hỏi

    @Column(name = "question_kind", length = 20) // cột question_kind, tối đa 20 ký tự
    private String questionKind; // loại câu hỏi

    @Column(name = "question_code", length = 50) // cột question_code, tối đa 50 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String questionCode; // mã câu hỏi

    @Column(name = "question_summary", length = 1000) // cột question_summary, tối đa 1000 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String questionSummary; // tóm tắt câu hỏi

    @Column(name = "exam_id") // cột exam_id
    private Long examId; // id đề thi

    @Column(name = "attempt_id") // cột attempt_id
    private Long attemptId; // id lượt làm

    @Column(name = "attempt_kind", length = 10) // cột attempt_kind, tối đa 10 ký tự
    private String attemptKind; // loại lượt làm

    @Column(name = "exam_title", length = 255) // cột exam_title, tối đa 255 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String examTitle; // tiêu đề đề thi

    @Column(name = "question_no") // cột question_no
    private Integer questionNo; // số câu hỏi

    @Column(name = "issue_type", nullable = false, length = 100) // cột issue_type, bắt buộc, tối đa 100 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String issueType; // loại vấn đề

    @Column(name = "details", nullable = false, length = 2000) // cột details, bắt buộc, tối đa 2000 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String details; // chi tiết

    @Column(name = "status", nullable = false, length = 20) // cột status, bắt buộc, tối đa 20 ký tự
    private String status = "OPEN"; // OPEN, RESOLVED, REJECTED

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "original_question_json", columnDefinition = "nvarchar(max)") // cột original_question_json, kiểu nvarchar(max) (văn bản dài)
    private String originalQuestionJson; // (JSON) câu hỏi gốc
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name="resolved_question_json", columnDefinition="nvarchar(max)") // cột resolved_question_json, kiểu nvarchar(max) (văn bản dài)
    private String resolvedQuestionJson; // (JSON) câu hỏi xử lý

    @Column(name = "resolution_note", length = 2000) // cột resolution_note, tối đa 2000 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String resolutionNote; // ghi chú xử lý

    @Column(name = "rejection_reason", length = 2000) // cột rejection_reason, tối đa 2000 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String rejectionReason; // lý do từ chối

    @Column(name = "reward_coins", nullable = false) // cột reward_coins, bắt buộc
    private int rewardCoins = 5; // xu thưởng (mặc định 5)

    @Column(name = "resolved_by", length = 100) // cột resolved_by, tối đa 100 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String resolvedBy; // bởi xử lý

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @Column(name = "resolved_at") // cột resolved_at
    private LocalDateTime resolvedAt; // lúc xử lý
}
