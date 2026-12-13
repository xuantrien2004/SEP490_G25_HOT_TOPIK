package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Gói học đang/sắp bán. Giá và thời hạn ở đây là giá "chính thức" hiện tại; mọi thay đổi trên gói đã bán
// do Operation Manager sửa trực tiếp (SubscriptionPlanService). Mỗi lần sửa sinh một SubscriptionPlanVersion bất biến.
// ===== SubscriptionPlan: BẢNG subscription_plans (GÓI HỌC) =====
// Quản lý ở SubscriptionPlanService (Operation Manager); hiển thị ở trang bảng giá
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "subscription_plans", schema = "dbo", // ánh xạ tới bảng subscription_plans
        uniqueConstraints = @UniqueConstraint(name = "UQ_subscription_plans_code", columnNames = "code"), // mã gói không trùng
        indexes = @Index(name = "IX_subscription_plans_status", columnList = "status, sort_order")) // chỉ mục trạng thái + thứ tự
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class SubscriptionPlan { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(nullable = false, length = 40) // cấu hình cột, bắt buộc, tối đa 40 ký tự
    private String code; // mã gói (vd PREMIUM_1M)

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, length = 100) // cấu hình cột, bắt buộc, tối đa 100 ký tự
    private String name; // tên

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(length = 1000) // cấu hình cột, tối đa 1000 ký tự
    private String description; // mô tả

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private PlanTier tier = PlanTier.PREMIUM; // loại gói (mặc định PlanTier.PREMIUM)

    // VND, số nguyên. Gói Free = 0, gói Premium > 0 (có check constraint).
    @Column(nullable = false) // cấu hình cột, bắt buộc
    private Long price; // giá hiện tại

    // null = không giới hạn (chỉ dùng cho gói Free).
    @Column(name = "duration_days") // cột duration_days
    private Integer durationDays; // số ngày (null = vô thời hạn)

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 20) // cấu hình cột, bắt buộc, tối đa 20 ký tự
    private SubscriptionPlanStatus status = SubscriptionPlanStatus.DRAFT; // trạng thái bán

    @Column(name = "is_featured", nullable = false) // cột is_featured, bắt buộc
    private boolean featured; // gói nổi bật (đánh dấu trên trang giá)

    @Column(name = "sort_order", nullable = false) // cột sort_order, bắt buộc
    private int sortOrder; // thứ tự hiển thị

    // Số phiên bản đã được duyệt gần nhất (0 = chưa từng được duyệt).
    @Column(name = "current_version_no", nullable = false) // cột current_version_no, bắt buộc
    private int currentVersionNo; // số phiên bản hiện hành

    // Optimistic locking: yêu cầu phê duyệt lưu giá trị này để phát hiện gói đã bị thay đổi.
    @Version // khoá lạc quan: chống 2 người sửa đè nhau
    @Column(nullable = false) // cấu hình cột, bắt buộc
    private Long version; // version cho khoá lạc quan

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "created_by", length = 100) // cột created_by, tối đa 100 ký tự
    private String createdBy; // người tạo

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "updated_by", length = 100) // cột updated_by, tối đa 100 ký tự
    private String updatedBy; // người sửa

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        createdAt = PaymentDateTimeUtil.now(); // thời điểm tạo = bây giờ → PaymentDateTimeUtil.now() dòng 23
        updatedAt = createdAt; // thời điểm sửa = thời điểm tạo
    }

    @PreUpdate // JPA tự gọi trước khi UPDATE
    void onUpdate() { // cập nhật thời điểm sửa trước khi UPDATE
        updatedAt = PaymentDateTimeUtil.now(); // thời điểm sửa = bây giờ → PaymentDateTimeUtil.now() dòng 23
    }

    // ===== GÓI PREMIUM? =====
    public boolean isPremium() { // gọi từ PlanVersionService, SubscriptionPlanService
        return tier == PlanTier.PREMIUM; // tier = PREMIUM
    }

    // ===== CÒN MUA ĐƯỢC? =====
    public boolean isPurchasable() { // gọi từ SubscriptionOrderService.createOrder()
        return status == SubscriptionPlanStatus.ACTIVE && isPremium(); // đang bán và là Premium
    }
}
