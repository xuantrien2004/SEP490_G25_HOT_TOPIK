package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.*; // các class trong gói lombok
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ

// ===== EmailOutbox: BẢNG email_outbox (HÀNG ĐỢI EMAIL CẦN GỬI) =====
// Ghi và gửi ở UserService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "email_outbox") // ánh xạ tới bảng email_outbox
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class EmailOutbox { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "to_email", nullable = false, length = 255) // cột to_email, bắt buộc, tối đa 255 ký tự
    private String toEmail; // email đến

    @Column(nullable = false, length = 50) // cấu hình cột, bắt buộc, tối đa 50 ký tự
    private String template; // VERIFY_EMAIL, RESET_PASSWORD, REMINDER, etc.

    @Column(columnDefinition = "NVARCHAR(MAX)") // cấu hình cột, kiểu NVARCHAR(MAX) (văn bản dài)
    private String payload; // JSON format

    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    @Builder.Default // giá trị mặc định khi dùng builder
    private String status = "PENDING"; // PENDING, SENT, FAILED

    @Column(nullable = false) // cấu hình cột, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Short attempts = 0; // lượt làm (mặc định 0)

    @Column(name = "last_error", length = 1000) // cột last_error, tối đa 1000 ký tự
    private String lastError; // lỗi lần cuối

    @Column(name = "sent_at") // cột sent_at
    private LocalDateTime sentAt; // lúc gửi

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa
}
