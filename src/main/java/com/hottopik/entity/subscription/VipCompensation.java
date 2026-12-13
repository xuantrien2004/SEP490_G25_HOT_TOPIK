package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Lần cấp bù ngày VIP (Premium) do Operation Manager / Admin thực hiện trực tiếp.
// Số ngày được cộng thật vào bảng subscriptions (kèm dòng subscription_history tương ứng); Xu tặng kèm ghi vào coin_transactions.
// ===== VipCompensation: BẢNG vip_compensations (LỊCH SỬ CẤP BÙ VIP) =====
// Ghi ở OperationService khi Operation Manager cấp bù ngày Premium / xu
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "vip_compensations", schema = "dbo", // ánh xạ tới bảng vip_compensations
        indexes = @Index(name = "IX_vip_compensations_user", columnList = "user_id, created_at")) // chỉ mục user + ngày tạo
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class VipCompensation { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id", nullable = false, updatable = false) // cột user_id, bắt buộc, không cho sửa
    private Long userId; // học viên được cấp bù

    @Column(name = "subscription_id", nullable = false, updatable = false) // cột subscription_id, bắt buộc, không cho sửa
    private Long subscriptionId; // bản ghi Premium được cộng ngày

    @Column(name = "history_id", updatable = false) // cột history_id, không cho sửa
    private Long historyId; // dòng lịch sử Premium tương ứng

    @Column(name = "days_granted", nullable = false, updatable = false) // cột days_granted, bắt buộc, không cho sửa
    private Integer daysGranted; // số ngày cấp bù

    @Column(name = "coins_granted", nullable = false, updatable = false) // cột coins_granted, bắt buộc, không cho sửa
    private Integer coinsGranted = 0; // số xu tặng kèm (mặc định 0)

    @Column(name = "old_end_date", updatable = false) // cột old_end_date, không cho sửa
    private LocalDateTime oldEndDate; // ngày hết hạn trước khi cấp

    @Column(name = "new_end_date", updatable = false) // cột new_end_date, không cho sửa
    private LocalDateTime newEndDate; // ngày hết hạn sau khi cấp

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(length = 500, nullable = false, updatable = false) // cấu hình cột, bắt buộc, tối đa 500 ký tự, không cho sửa
    private String reason; // lý do

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "actor_name", length = 150, updatable = false) // cột actor_name, tối đa 150 ký tự, không cho sửa
    private String actorName; // tên người thực hiện

    @Column(name = "actor_role", length = 50, updatable = false) // cột actor_role, tối đa 50 ký tự, không cho sửa
    private String actorRole; // vai trò người thực hiện

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        createdAt = PaymentDateTimeUtil.now(); // thời điểm tạo = bây giờ → PaymentDateTimeUtil.now() dòng 23
    }
}
