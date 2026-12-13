package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.*; // các class trong gói lombok
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ

// ===== Review: BẢNG reviews (ĐÁNH GIÁ CỦA HỌC VIÊN) =====
// Ghi ở ReviewService; Operation Manager ẩn / hiện ở OperationService; hiển thị ở trang chủ
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "reviews") // ánh xạ tới bảng reviews
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class Review { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    // Người viết review (Liên kết với bảng users)
    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "user_id", nullable = false) // khoá ngoại user_id, bắt buộc
    private User user; // người dùng

    @Column(nullable = false) // cấu hình cột, bắt buộc
    private Short rating; // 1 đến 5 sao

    @Column(nullable = false, length = 1000,columnDefinition = "nvarchar(1000)") // cấu hình cột, bắt buộc, tối đa 1000 ký tự, kiểu nvarchar(1000)
    private String content; // Nội dung đánh giá

    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    @Builder.Default // giá trị mặc định khi dùng builder
    private String status = "PENDING"; // PENDING, APPROVED, HIDDEN

    // Người kiểm duyệt (Operation Manager - liên kết với bảng users)
    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "moderated_by") // khoá ngoại moderated_by
    private User moderatedBy; // người kiểm duyệt

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa
}