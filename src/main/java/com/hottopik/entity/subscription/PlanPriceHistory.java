package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Lịch sử thay đổi giá (ghi khi Operation Manager đổi giá). Không có chức năng sửa/xóa trên giao diện.
// ===== PlanPriceHistory: BẢNG plan_price_history (LỊCH SỬ GIÁ GÓI) =====
// Ghi ở SubscriptionPlanService (Operation Manager đổi giá); hiển thị ở BillingPageSupport
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "plan_price_history", schema = "dbo", // ánh xạ tới bảng plan_price_history
        indexes = @Index(name = "IX_plan_price_history_plan", columnList = "plan_id, created_at")) // chỉ mục theo gói + ngày tạo
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class PlanPriceHistory { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "plan_id", nullable = false, updatable = false, foreignKey = @ForeignKey(name = "FK_plan_price_history_plan")) // khoá ngoại plan_id, bắt buộc
    private SubscriptionPlan plan; // gói bị đổi giá

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "plan_name", nullable = false, length = 100, updatable = false) // cột plan_name, bắt buộc, tối đa 100 ký tự, không cho sửa
    private String planName; // tên gói lúc đổi giá

    @Column(name = "old_price", updatable = false) // cột old_price, không cho sửa
    private Long oldPrice; // giá cũ

    @Column(name = "new_price", nullable = false, updatable = false) // cột new_price, bắt buộc, không cho sửa
    private Long newPrice; // giá mới

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(length = 1000, updatable = false) // cấu hình cột, tối đa 1000 ký tự, không cho sửa
    private String reason; // lý do

    @Column(name = "request_id", updatable = false) // cột request_id, không cho sửa
    private Long requestId; // id yêu cầu (luồng cũ)

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "requested_by", length = 100, updatable = false) // cột requested_by, tối đa 100 ký tự, không cho sửa
    private String requestedBy; // người yêu cầu

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "approved_by", length = 100, updatable = false) // cột approved_by, tối đa 100 ký tự, không cho sửa
    private String approvedBy; // người duyệt

    @Column(name = "requested_at", updatable = false) // cột requested_at, không cho sửa
    private LocalDateTime requestedAt; // lúc yêu cầu

    @Column(name = "approved_at", updatable = false) // cột approved_at, không cho sửa
    private LocalDateTime approvedAt; // lúc duyệt

    @Column(name = "effective_at", nullable = false, updatable = false) // cột effective_at, bắt buộc, không cho sửa
    private LocalDateTime effectiveAt; // lúc giá có hiệu lực

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        createdAt = PaymentDateTimeUtil.now(); // thời điểm tạo = bây giờ → PaymentDateTimeUtil.now() dòng 23
    }

    // ---- Hiển thị (không ánh xạ cột)
    public String getOldPriceText() { return com.hottopik.util.PaymentAmountUtil.format(oldPrice); } // giá cũ dạng chữ
    public String getNewPriceText() { return com.hottopik.util.PaymentAmountUtil.format(newPrice); } // giá mới dạng chữ
    public String getRequestedAtText() { return PaymentDateTimeUtil.display(requestedAt); } // lúc yêu cầu dạng chữ → PaymentDateTimeUtil.display() dòng 49
    public String getApprovedAtText() { return PaymentDateTimeUtil.display(approvedAt); } // lúc duyệt dạng chữ → PaymentDateTimeUtil.display() dòng 49
    public String getEffectiveAtText() { return PaymentDateTimeUtil.display(effectiveAt); } // lúc hiệu lực dạng chữ → PaymentDateTimeUtil.display() dòng 49
}
