package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter

import java.time.LocalDateTime; // ngày giờ

// Quyền lợi thuộc một phiên bản gói học (bất biến cùng phiên bản).
// ===== SubscriptionPlanFeature: BẢNG subscription_plan_features (QUYỀN LỢI CỦA 1 PHIÊN BẢN GÓI) =====
// Tạo ở PlanVersionService.createVersion(); đọc ở SubscriptionAccessService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "subscription_plan_features", schema = "dbo", // ánh xạ tới bảng subscription_plan_features
        uniqueConstraints = @UniqueConstraint(name = "UQ_plan_features_version_feature", columnNames = {"plan_version_id", "feature_id"})) // mỗi phiên bản không trùng quyền lợi
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class SubscriptionPlanFeature { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "plan_version_id", nullable = false, foreignKey = @ForeignKey(name = "FK_plan_features_version")) // khoá ngoại plan_version_id, bắt buộc
    private SubscriptionPlanVersion planVersion; // phiên bản gói

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "feature_id", nullable = false, foreignKey = @ForeignKey(name = "FK_plan_features_feature")) // khoá ngoại feature_id, bắt buộc
    private SubscriptionFeature feature; // quyền lợi

    // Hạn mức (nếu quyền lợi có giới hạn số lượt). null = theo mặc định của tính năng.
    @Column(name = "limit_value") // cột limit_value
    private Integer limitValue; // hạn mức (null = mặc định)

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        createdAt = PaymentDateTimeUtil.now(); // thời điểm tạo = bây giờ → PaymentDateTimeUtil.now() dòng 23
    }
}
