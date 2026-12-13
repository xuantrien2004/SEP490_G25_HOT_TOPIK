package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter

import java.time.LocalDateTime; // ngày giờ

// Premium của học viên. Tái sử dụng bảng dbo.subscriptions đã có (UserRepository.countActiveSubscriptions
// đọc bảng này lúc đăng nhập), chỉ bổ sung cột plan_id, plan_version_id, version, created_at, updated_at.
// Các cột mới đều cho phép NULL để không làm hỏng dữ liệu cũ.
// ===== UserSubscription: BẢNG subscriptions (PREMIUM CỦA HỌC VIÊN) =====
// Ghi ở UserSubscriptionService; đọc ở SubscriptionAccessService (kiểm tra quyền Premium)
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "subscriptions", schema = "dbo", // ánh xạ tới bảng subscriptions
        indexes = @Index(name = "IX_subscriptions_user_status", columnList = "user_id, status, ends_at")) // chỉ mục user + trạng thái + ngày hết hạn
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class UserSubscription { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "plan_id", foreignKey = @ForeignKey(name = "FK_subscriptions_plan")) // khoá ngoại plan_id
    private SubscriptionPlan plan; // gói đang dùng

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "plan_version_id", foreignKey = @ForeignKey(name = "FK_subscriptions_plan_version")) // khoá ngoại plan_version_id
    private SubscriptionPlanVersion planVersion; // phiên bản gói đã mua

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 20) // cấu hình cột, bắt buộc, tối đa 20 ký tự
    private SubscriptionStatus status = SubscriptionStatus.ACTIVE; // trạng thái (mặc định SubscriptionStatus.ACTIVE)

    @Column(name = "starts_at", nullable = false) // cột starts_at, bắt buộc
    private LocalDateTime startsAt; // lúc bắt đầu Premium

    // null chỉ có ở dữ liệu cũ (Premium không thời hạn).
    @Column(name = "ends_at") // cột ends_at
    private LocalDateTime endsAt; // lúc hết hạn Premium

    @Version // khoá lạc quan: chống 2 người sửa đè nhau
    private Long version; // phiên bản (khoá lạc quan)

    @Column(name = "created_at") // cột created_at
    private LocalDateTime createdAt; // thời điểm tạo

    @Column(name = "updated_at") // cột updated_at
    private LocalDateTime updatedAt; // thời điểm sửa

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        createdAt = PaymentDateTimeUtil.now(); // thời điểm tạo = bây giờ → PaymentDateTimeUtil.now() dòng 23
        updatedAt = createdAt; // thời điểm sửa = thời điểm tạo
        if (version == null) version = 0L; // bản ghi cũ chưa có version thì gán 0
    }

    @PreUpdate // JPA tự gọi trước khi UPDATE
    void onUpdate() { // cập nhật thời điểm sửa trước khi UPDATE
        updatedAt = PaymentDateTimeUtil.now(); // thời điểm sửa = bây giờ → PaymentDateTimeUtil.now() dòng 23
    }

    // ===== CÒN HIỆU LỰC TẠI THỜI ĐIỂM now? =====
    // Gọi từ UserSubscriptionService (lockCurrent, refundOrder)
    // Hợp lệ tại thời điểm now: ACTIVE, đã bắt đầu và chưa hết hạn (không phụ thuộc Scheduler).
    public boolean isValidAt(LocalDateTime now) { // now = thời điểm kiểm tra
        return status == SubscriptionStatus.ACTIVE // đang ACTIVE
                && startsAt != null && !startsAt.isAfter(now) // đã bắt đầu
                && (endsAt == null || endsAt.isAfter(now)); // chưa hết hạn (null = vô thời hạn)
    }
}
