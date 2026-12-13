package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Quyền lợi học tập. Chỉ quyền lợi is_active = true mới được hiển thị/quảng cáo:
// quyền lợi chưa được triển khai trong code được seed ở trạng thái tắt.
// ===== SubscriptionFeature: BẢNG subscription_features (QUYỀN LỢI) =====
// Seed ở SubscriptionDataSeeder; đọc ở SubscriptionAccessService, SubscriptionPlanService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "subscription_features", schema = "dbo", // ánh xạ tới bảng subscription_features
        uniqueConstraints = @UniqueConstraint(name = "UQ_subscription_features_code", columnNames = "code")) // mã quyền lợi không trùng
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class SubscriptionFeature { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(nullable = false, length = 50) // cấu hình cột, bắt buộc, tối đa 50 ký tự
    private String code; // mã

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, length = 150) // cấu hình cột, bắt buộc, tối đa 150 ký tự
    private String name; // tên

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(length = 500) // cấu hình cột, tối đa 500 ký tự
    private String description; // mô tả

    // FREE = có trong mọi gói; PREMIUM = chỉ gói Premium.
    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private PlanTier tier; // Free hay Premium

    @Column(name = "is_active", nullable = false) // cột is_active, bắt buộc
    private boolean active; // đang bật?

    @Column(name = "sort_order", nullable = false) // cột sort_order, bắt buộc
    private int sortOrder; // thứ tự hiển thị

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
}
