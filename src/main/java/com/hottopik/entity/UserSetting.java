package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.*; // các class trong gói lombok
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.math.BigDecimal; // số thập phân chính xác
import java.time.LocalDateTime; // ngày giờ
import java.time.LocalTime; // dùng LocalTime

// ===== UserSetting: BẢNG user_settings (CÀI ĐẶT NGƯỜI DÙNG) =====
// Dùng ở UserService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "user_settings") // ánh xạ tới bảng user_settings
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class UserSetting { // khai báo entity

    @Id // khoá chính
    @Column(name = "user_id") // cột user_id
    private Long userId; // id học viên / người dùng

    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    @Builder.Default // giá trị mặc định khi dùng builder
    private String theme = "LIGHT"; // LIGHT, DARK, SYSTEM

    @Column(name = "font_size", nullable = false, length = 10) // cột font_size, bắt buộc, tối đa 10 ký tự
    @Builder.Default // giá trị mặc định khi dùng builder
    private String fontSize = "M"; // S, M, L

    @Column(name = "show_romanization", nullable = false) // cột show_romanization, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Boolean showRomanization = true; // hiện phiên âm La-tinh

    @Column(name = "audio_speed", nullable = false, precision = 3, scale = 2) // cột audio_speed, bắt buộc, độ chính xác 3
    @Builder.Default // giá trị mặc định khi dùng builder
    private BigDecimal audioSpeed = new BigDecimal("1.00"); // tốc độ phát audio

    @Column(name = "reminder_enabled", nullable = false) // cột reminder_enabled, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Boolean reminderEnabled = false; // bật nhắc học

    @Column(name = "reminder_time") // cột reminder_time
    private LocalTime reminderTime; // giờ nhắc

    @Column(name = "reminder_email", nullable = false) // cột reminder_email, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Boolean reminderEmail = false; // nhắc qua email

    @Column(name = "browser_push_enabled", nullable = false) // cột browser_push_enabled, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Boolean browserPushEnabled = false; // bật thông báo trình duyệt

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa
}
