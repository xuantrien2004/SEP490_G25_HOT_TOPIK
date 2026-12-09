package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// ===== UserNotification: BẢNG user_notifications (THÔNG BÁO IN-APP) =====
// Ghi ở SubscriptionNotifier, QuestionReportService, WritingSubmissionService...; hiển thị ở chuông thông báo
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "user_notifications", schema = "dbo", indexes = { // ánh xạ tới bảng user_notifications
        @Index(name = "ix_notifications_user", columnList = "user_id, is_read, created_at") // chỉ mục trên cột user_id, is_read, created_at
}) // kết thúc chỉ mục
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class UserNotification { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng

    @Column(nullable = false, length = 200) // cấu hình cột, bắt buộc, tối đa 200 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String title; // tiêu đề

    @Column(nullable = false, length = 1000) // cấu hình cột, bắt buộc, tối đa 1000 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String message; // nội dung thông báo

    @Column(length = 50) // cấu hình cột, tối đa 50 ký tự
    private String type; // REPORT_RESOLVED, REPORT_REJECTED, SYSTEM

    @Column(length = 500) // cấu hình cột, tối đa 500 ký tự
    private String link; // đường dẫn

    @Column(name = "is_read", nullable = false) // cột is_read, bắt buộc
    private boolean read = false; // đã đọc (mặc định false)

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo
}
