package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Ảnh chụp bất biến của gói học sau mỗi lần thay đổi được duyệt. Đơn hàng tham chiếu phiên bản này.
// ===== SubscriptionPlanVersion: BẢNG subscription_plan_versions (PHIÊN BẢN GÓI) =====
// Tạo ở PlanVersionService.createVersion(); đơn hàng tham chiếu để giữ đúng giá đã mua
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "subscription_plan_versions", schema = "dbo", // ánh xạ tới bảng subscription_plan_versions
        uniqueConstraints = @UniqueConstraint(name = "UQ_plan_versions_plan_no", columnNames = {"plan_id", "version_number"})) // (gói, số phiên bản) không trùng
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class SubscriptionPlanVersion { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "plan_id", nullable = false, foreignKey = @ForeignKey(name = "FK_plan_versions_plan")) // khoá ngoại plan_id, bắt buộc
    private SubscriptionPlan plan; // gói

    @Column(name = "version_number", nullable = false, updatable = false) // cột version_number, bắt buộc, không cho sửa
    private int versionNumber; // số phiên bản

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, length = 100, updatable = false) // cấu hình cột, bắt buộc, tối đa 100 ký tự, không cho sửa
    private String name; // tên

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(length = 1000, updatable = false) // cấu hình cột, tối đa 1000 ký tự, không cho sửa
    private String description; // mô tả

    @Column(nullable = false, updatable = false) // cấu hình cột, bắt buộc, không cho sửa
    private Long price; // giá (VND)

    @Column(name = "duration_days", updatable = false) // cột duration_days, không cho sửa
    private Integer durationDays; // số ngày hiệu lực

    @Column(name = "effective_at", nullable = false, updatable = false) // cột effective_at, bắt buộc, không cho sửa
    private LocalDateTime effectiveAt; // lúc phiên bản có hiệu lực

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "created_by", length = 100, updatable = false) // cột created_by, tối đa 100 ký tự, không cho sửa
    private String createdBy; // người tạo

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        createdAt = PaymentDateTimeUtil.now(); // thời điểm tạo = bây giờ → PaymentDateTimeUtil.now() dòng 23
        if (effectiveAt == null) effectiveAt = createdAt; // chưa gán thì hiệu lực = lúc tạo
    }
}
