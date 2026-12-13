package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Lịch sử kích hoạt / gia hạn / hết hạn Premium. Unique index lọc (order_id, action ACTIVATED/RENEWED)
// đảm bảo một đơn hàng chỉ cấp hoặc gia hạn Premium một lần.
// ===== SubscriptionHistory: BẢNG subscription_history (LỊCH SỬ PREMIUM) =====
// Ghi ở UserSubscriptionService.addHistory(); hiển thị ở trang Gói của tôi
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "subscription_history", schema = "dbo", // ánh xạ tới bảng subscription_history
        indexes = { // các chỉ mục
                @Index(name = "IX_subscription_history_user", columnList = "user_id, created_at"), // chỉ mục trên cột user_id, created_at
                @Index(name = "IX_subscription_history_order", columnList = "order_id") // chỉ mục trên cột order_id
        })
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class SubscriptionHistory { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "subscription_id", nullable = false, updatable = false) // cột subscription_id, bắt buộc, không cho sửa
    private Long subscriptionId; // id bản ghi Premium (subscriptions)

    @Column(name = "user_id", nullable = false, updatable = false) // cột user_id, bắt buộc, không cho sửa
    private Long userId; // id học viên / người dùng

    @Column(name = "order_id", updatable = false) // cột order_id, không cho sửa
    private Long orderId; // đơn đã cấp quyền (null = cấp bù / hết hạn)

    @Column(name = "plan_version_id", updatable = false) // cột plan_version_id, không cho sửa
    private Long planVersionId; // id phiên bản gói

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(name = "action_type", nullable = false, length = 20, updatable = false) // cột action_type, bắt buộc, tối đa 20 ký tự, không cho sửa
    private SubscriptionAction actionType; // kích hoạt / gia hạn / hết hạn / huỷ

    @Column(name = "old_end_date", updatable = false) // cột old_end_date, không cho sửa
    private LocalDateTime oldEndDate; // ngày hết hạn trước sự kiện

    @Column(name = "new_end_date", updatable = false) // cột new_end_date, không cho sửa
    private LocalDateTime newEndDate; // ngày hết hạn sau sự kiện

    @Column(name = "duration_days", updatable = false) // cột duration_days, không cho sửa
    private Integer durationDays; // số ngày được cộng / trừ

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(length = 500, updatable = false) // cấu hình cột, tối đa 500 ký tự, không cho sửa
    private String description; // mô tả

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        createdAt = PaymentDateTimeUtil.now(); // thời điểm tạo = bây giờ → PaymentDateTimeUtil.now() dòng 23
    }

    // ---- Hiển thị (không ánh xạ cột)
    public String getCreatedAtText() { return PaymentDateTimeUtil.display(createdAt); } // ngày tạo dạng chữ → PaymentDateTimeUtil.display() dòng 49
    public String getOldEndDateText() { return PaymentDateTimeUtil.display(oldEndDate); } // ngày hết hạn cũ dạng chữ → PaymentDateTimeUtil.display() dòng 49
    public String getNewEndDateText() { return PaymentDateTimeUtil.display(newEndDate); } // ngày hết hạn mới dạng chữ → PaymentDateTimeUtil.display() dòng 49
}
