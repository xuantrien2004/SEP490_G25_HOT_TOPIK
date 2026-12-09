package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.*; // các class trong gói lombok
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ

// ===== User: BẢNG users (TÀI KHOẢN) =====
// Dùng ở UserService (đăng ký, đăng nhập), CoinService (xu), OperationService, ReviewService...
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "users") // ánh xạ tới bảng users
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class User { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(nullable = false, unique = true, length = 255) // cấu hình cột, bắt buộc, tối đa 255 ký tự, không trùng
    private String email; // email

    @Column(name = "password_hash", nullable = false, length = 255) // cột password_hash, bắt buộc, tối đa 255 ký tự
    private String passwordHash; // mật khẩu đã băm BCrypt

    @Column(name = "display_name", nullable = false, length = 40) // cột display_name, bắt buộc, tối đa 40 ký tự
    private String displayName; // tên hiển thị

    @Column(nullable = false, length = 20) // cấu hình cột, bắt buộc, tối đa 20 ký tự
    @Builder.Default // giá trị mặc định khi dùng builder
    private String role = "STUDENT"; // STUDENT, MENTOR, CONTENT_MANAGER, OPERATION_MANAGER, ADMIN

    @Column(nullable = false, length = 20) // cấu hình cột, bắt buộc, tối đa 20 ký tự
    @Builder.Default // giá trị mặc định khi dùng builder
    private String status = "PENDING_VERIFY"; // PENDING_VERIFY, ACTIVE, LOCKED, DELETED

    @Column(nullable = false, length = 50) // cấu hình cột, bắt buộc, tối đa 50 ký tự
    @Builder.Default // giá trị mặc định khi dùng builder
    private String timezone = "Asia/Ho_Chi_Minh"; // múi giờ

    @Column(name = "current_level") // cột current_level
    private Short currentLevel; // 0 to 6

    @Column(name = "level_source", length = 10) // cột level_source, tối đa 10 ký tự
    private String levelSource; // PLACEMENT, SELF

    @Column(name = "target_level") // cột target_level
    private Short targetLevel; // 1 to 6

    @Column(name = "coin_balance", nullable = false) // cột coin_balance, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Integer coinBalance = 0; // số dư xu (mặc định 0)

    @Column(name = "daily_goal_minutes", nullable = false) // cột daily_goal_minutes, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Short dailyGoalMinutes = 20; // mục tiêu học mỗi ngày (phút)

    @Column(name = "studied_days", nullable = false) // cột studied_days, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Integer studiedDays = 0; // số ngày đã học

    @Column(name = "failed_login_count", nullable = false) // cột failed_login_count, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Short failedLoginCount = 0; // số lượng đăng nhập thất bại (mặc định 0)

    @Column(name = "locked_until") // cột locked_until
    private LocalDateTime lockedUntil; // khoá đến thời điểm

    @Column(name = "lock_reason", length = 500) // cột lock_reason, tối đa 500 ký tự
    private String lockReason; // lý do khoá

    @Column(name = "email_verified_at") // cột email_verified_at
    private LocalDateTime emailVerifiedAt; // lúc đã xác minh email

    @Column(name = "last_login_at") // cột last_login_at
    private LocalDateTime lastLoginAt; // lúc đăng nhập lần cuối

    @Column(name = "avatar_url", length = 500) // cột avatar_url, tối đa 500 ký tự
    private String avatarUrl; // đường dẫn ảnh đại diện

    @Column(name = "phone", length = 20) // cột phone (ddl-auto=update tự thêm), tối đa 20 ký tự
    private String phone; // số điện thoại (trước đây chỉ lưu RAM nên mất sau khi đăng nhập lại)

    @Column(name = "leaf_color", length = 20) // cột leaf_color, tối đa 20 ký tự
    private String leafColor; // màu lá (giao diện hồ sơ)

    @Column(name = "deleted_at") // cột deleted_at
    private LocalDateTime deletedAt; // thời điểm xoá

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa
}
