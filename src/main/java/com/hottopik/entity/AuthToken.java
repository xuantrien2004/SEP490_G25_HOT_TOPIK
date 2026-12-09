package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.*; // các class trong gói lombok
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ

// ===== AuthToken: BẢNG auth_tokens (TOKEN XÁC MINH EMAIL / ĐẶT LẠI MẬT KHẨU) =====
// Tạo và kiểm tra ở UserService (đăng ký, quên mật khẩu)
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "auth_tokens") // ánh xạ tới bảng auth_tokens
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class AuthToken { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng

    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private String type; // VERIFY, RESET, REFRESH

    @Column(name = "token_hash", nullable = false, unique = true, length = 128) // cột token_hash, bắt buộc, tối đa 128 ký tự, không trùng
    private String tokenHash; // băm token

    @Column(name = "expires_at", nullable = false) // cột expires_at, bắt buộc
    private LocalDateTime expiresAt; // lúc hết hạn

    @Column(name = "used_at") // cột used_at
    private LocalDateTime usedAt; // lúc đã dùng

    @Column(length = 45) // cấu hình cột, tối đa 45 ký tự
    private String ip; // IP

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa
}
