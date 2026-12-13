package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Đơn mua gói học. Lưu snapshot tên/giá/thời hạn tại thời điểm mua và tham chiếu phiên bản gói (bất biến),
// nên thay đổi giá về sau không ảnh hưởng đơn hàng cũ.
// ===== SubscriptionOrder: BẢNG subscription_orders (ĐƠN MUA GÓI) =====
// Tạo ở SubscriptionOrderService.createOrder(); cập nhật ở PaymentService, UserSubscriptionService (hoàn tiền)
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "subscription_orders", schema = "dbo", // ánh xạ tới bảng subscription_orders
        uniqueConstraints = @UniqueConstraint(name = "UQ_subscription_orders_code", columnNames = "order_code"), // mã đơn không trùng
        indexes = { // các chỉ mục
                @Index(name = "IX_subscription_orders_user", columnList = "user_id, created_at"), // chỉ mục trên cột user_id, created_at
                @Index(name = "IX_subscription_orders_status_exp", columnList = "status, expires_at") // chỉ mục trên cột status, expires_at
        })
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class SubscriptionOrder { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "order_code", nullable = false, length = 30, updatable = false) // cột order_code, bắt buộc, tối đa 30 ký tự, không cho sửa
    private String orderCode; // mã đơn (HT + thời gian + số ngẫu nhiên)

    @Column(name = "user_id", nullable = false, updatable = false) // cột user_id, bắt buộc, không cho sửa
    private Long userId; // id học viên mua

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "plan_id", nullable = false, updatable = false, foreignKey = @ForeignKey(name = "FK_subscription_orders_plan")) // khoá ngoại plan_id, bắt buộc
    private SubscriptionPlan plan; // gói được mua

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "plan_version_id", updatable = false, foreignKey = @ForeignKey(name = "FK_subscription_orders_version")) // khoá ngoại plan_version_id
    private SubscriptionPlanVersion planVersion; // phiên bản gói lúc mua

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "plan_name_snapshot", nullable = false, length = 100, updatable = false) // cột plan_name_snapshot, bắt buộc, tối đa 100 ký tự, không cho sửa
    private String planNameSnapshot; // tên gói chốt lúc mua

    @Column(name = "plan_price_snapshot", nullable = false, updatable = false) // cột plan_price_snapshot, bắt buộc, không cho sửa
    private Long planPriceSnapshot; // giá gói chốt lúc mua

    @Column(name = "duration_days_snapshot", nullable = false, updatable = false) // cột duration_days_snapshot, bắt buộc, không cho sửa
    private Integer durationDaysSnapshot; // số ngày chốt lúc mua

    @Column(name = "total_amount", nullable = false, updatable = false) // cột total_amount, bắt buộc, không cho sửa
    private Long totalAmount; // tổng tiền phải trả

    @Column(nullable = false, length = 3, updatable = false) // cấu hình cột, bắt buộc, tối đa 3 ký tự, không cho sửa
    private String currency = "VND"; // tiền tệ (mặc định "VND")

    @Column(name = "payment_environment", nullable = false, length = 10, updatable = false) // cột payment_environment, bắt buộc, tối đa 10 ký tự, không cho sửa
    private String paymentEnvironment = "SANDBOX"; // môi trường thanh toán (mặc định "SANDBOX")

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 20) // cấu hình cột, bắt buộc, tối đa 20 ký tự
    private OrderStatus status = OrderStatus.PENDING_PAYMENT; // trạng thái (mặc định OrderStatus.PENDING_PAYMENT)

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @Column(name = "expires_at", nullable = false) // cột expires_at, bắt buộc
    private LocalDateTime expiresAt; // hạn thanh toán

    @Column(name = "paid_at") // cột paid_at
    private LocalDateTime paidAt; // lúc thanh toán

    @Column(name = "cancelled_at") // cột cancelled_at
    private LocalDateTime cancelledAt; // lúc huỷ

    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa

    // Hoàn tiền do Operation Manager / Admin thực hiện trực tiếp (Sandbox: chỉ ghi nhận, không gọi API hoàn tiền VNPay).
    @Column(name = "refunded_at") // cột refunded_at
    private LocalDateTime refundedAt; // lúc hoàn tiền

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "refund_reason", length = 500) // cột refund_reason, tối đa 500 ký tự
    private String refundReason; // lý do hoàn tiền

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "refunded_by", length = 150) // cột refunded_by, tối đa 150 ký tự
    private String refundedBy; // người hoàn tiền

    @Version // khoá lạc quan: chống 2 người sửa đè nhau
    @Column(nullable = false) // cấu hình cột, bắt buộc
    private Long version; // phiên bản (khoá lạc quan)

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        createdAt = PaymentDateTimeUtil.now(); // thời điểm tạo = bây giờ → PaymentDateTimeUtil.now() dòng 23
        updatedAt = createdAt; // thời điểm sửa = thời điểm tạo
    }

    @PreUpdate // JPA tự gọi trước khi UPDATE
    void onUpdate() { // cập nhật thời điểm sửa trước khi UPDATE
        updatedAt = PaymentDateTimeUtil.now(); // thời điểm sửa = bây giờ → PaymentDateTimeUtil.now() dòng 23
    }

    // ===== ĐƠN ĐANG CHỜ THANH TOÁN? =====
    public boolean isPendingPayment() { // gọi từ PaymentService
        return status == OrderStatus.PENDING_PAYMENT; // PENDING_PAYMENT
    }

    // ===== ĐƠN ĐÃ QUÁ HẠN TẠI THỜI ĐIỂM now? =====
    public boolean isExpiredAt(LocalDateTime now) { // gọi từ SubscriptionOrderService, PaymentService
        return expiresAt != null && !expiresAt.isAfter(now); // có hạn và hạn <= now
    }

    // ---- Hiển thị (không ánh xạ cột)
    public String getTotalAmountText() { return com.hottopik.util.PaymentAmountUtil.format(totalAmount); } // tổng tiền dạng chữ
    public String getCreatedAtText() { return PaymentDateTimeUtil.display(createdAt); } // ngày tạo dạng chữ → PaymentDateTimeUtil.display() dòng 49
    public String getExpiresAtText() { return PaymentDateTimeUtil.display(expiresAt); } // hạn thanh toán dạng chữ → PaymentDateTimeUtil.display() dòng 49
    public String getPaidAtText() { return PaymentDateTimeUtil.display(paidAt); } // ngày trả dạng chữ → PaymentDateTimeUtil.display() dòng 49
    public String getRefundedAtText() { return PaymentDateTimeUtil.display(refundedAt); } // ngày hoàn tiền dạng chữ → PaymentDateTimeUtil.display() dòng 49
}
