package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Một lần thử thanh toán VNPay Sandbox của đơn hàng (mỗi lần có vnp_TxnRef riêng).
// Không lưu số thẻ, tên chủ thẻ, OTP hay mật khẩu ngân hàng.
// ===== PaymentTransaction: BẢNG payment_transactions (1 LẦN THANH TOÁN VNPAY) =====
// Tạo ở PaymentService.createPayment(); cập nhật khi nhận IPN / Return URL / QueryDR
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "payment_transactions", schema = "dbo", // ánh xạ tới bảng payment_transactions
        uniqueConstraints = @UniqueConstraint(name = "UQ_payment_transactions_ref", // (provider, môi trường, mã giao dịch) không trùng
                columnNames = {"payment_provider", "payment_environment", "provider_txn_ref"}), // các cột của ràng buộc
        indexes = { // các chỉ mục
                @Index(name = "IX_payment_transactions_order", columnList = "order_id"), // chỉ mục trên cột order_id
                @Index(name = "IX_payment_transactions_status", columnList = "status, created_at") // chỉ mục trên cột status, created_at
        })
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class PaymentTransaction { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "order_id", nullable = false, updatable = false, foreignKey = @ForeignKey(name = "FK_payment_transactions_order")) // khoá ngoại order_id, bắt buộc
    private SubscriptionOrder order; // đơn mua gói của lần thanh toán này

    @Column(name = "payment_provider", nullable = false, length = 20, updatable = false) // cột payment_provider, bắt buộc, tối đa 20 ký tự, không cho sửa
    private String paymentProvider = "VNPAY"; // nhà cung cấp thanh toán (mặc định "VNPAY")

    @Column(name = "payment_environment", nullable = false, length = 10, updatable = false) // cột payment_environment, bắt buộc, tối đa 10 ký tự, không cho sửa
    private String paymentEnvironment = "SANDBOX"; // môi trường thanh toán (mặc định "SANDBOX")

    // vnp_TxnRef gửi sang VNPay.
    @Column(name = "provider_txn_ref", nullable = false, length = 40, updatable = false) // cột provider_txn_ref, bắt buộc, tối đa 40 ký tự, không cho sửa
    private String providerTxnRef; // vnp_TxnRef (mã đơn + "P" + lần thử)

    // vnp_CreateDate của lần thử (QueryDR cần giá trị này làm vnp_TransactionDate).
    @Column(name = "provider_create_date", nullable = false, length = 14, updatable = false) // cột provider_create_date, bắt buộc, tối đa 14 ký tự, không cho sửa
    private String providerCreateDate; // vnp_CreateDate dạng yyyyMMddHHmmss

    // vnp_TransactionNo do VNPay cấp.
    @Column(name = "provider_transaction_no", length = 40) // cột provider_transaction_no, tối đa 40 ký tự
    private String providerTransactionNo; // vnp_TransactionNo do VNPay cấp

    @Column(name = "bank_code", length = 20) // cột bank_code, tối đa 20 ký tự
    private String bankCode; // ngân hàng học viên chọn

    @Column(name = "expected_amount", nullable = false, updatable = false) // cột expected_amount, bắt buộc, không cho sửa
    private Long expectedAmount; // số tiền cần trả (VND)

    @Column(name = "paid_amount") // cột paid_amount
    private Long paidAmount; // số tiền VNPay xác nhận đã trả

    @Column(nullable = false, length = 3, updatable = false) // cấu hình cột, bắt buộc, tối đa 3 ký tự, không cho sửa
    private String currency = "VND"; // tiền tệ (mặc định "VND")

    @Column(name = "response_code", length = 10) // cột response_code, tối đa 10 ký tự
    private String responseCode; // vnp_ResponseCode

    @Column(name = "transaction_status", length = 10) // cột transaction_status, tối đa 10 ký tự
    private String transactionStatus; // vnp_TransactionStatus

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 20) // cấu hình cột, bắt buộc, tối đa 20 ký tự
    private PaymentStatus status = PaymentStatus.PENDING; // trạng thái (mặc định PaymentStatus.PENDING)

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "failure_reason", length = 500) // cột failure_reason, tối đa 500 ký tự
    private String failureReason; // lý do thất bại / cần đối soát

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @Column(name = "paid_at") // cột paid_at
    private LocalDateTime paidAt; // lúc đã trả

    @Column(name = "last_queried_at") // cột last_queried_at
    private LocalDateTime lastQueriedAt; // lần đối soát QueryDR gần nhất (giới hạn 10 giây / lần)

    // Kết quả VNPay ghi trên Return URL (đã kiểm tra chữ ký). Chỉ để biết khách báo đã thanh toán khi chưa nhận được
    // IPN/QueryDR; KHÔNG dùng để kích hoạt Premium.
    @Column(name = "return_response_code", length = 10) // cột return_response_code, tối đa 10 ký tự
    private String returnResponseCode; // mã phản hồi trên Return URL

    @Column(name = "return_transaction_status", length = 10) // cột return_transaction_status, tối đa 10 ký tự
    private String returnTransactionStatus; // trạng thái trên Return URL

    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa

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

    // ===== ĐANG CHỜ KẾT QUẢ? =====
    public boolean isPending() { // gọi từ PaymentService
        return status == PaymentStatus.PENDING; // PENDING
    }

    // Return URL (đã xác minh chữ ký) báo thành công nhưng chưa có xác nhận chính thức qua IPN / QueryDR.
    public boolean isReturnReportedSuccess() { // gọi từ PaymentService, isAwaitingConfirmation()
        return "00".equals(returnResponseCode) && "00".equals(returnTransactionStatus); // cả 2 mã trên Return URL đều 00
    }

    // Đang chờ xác nhận chính thức: chưa có dữ liệu thanh toán được xác thực (paidAmount) và chưa SUCCESS.
    public boolean isAwaitingConfirmation() { // gọi từ PaymentService.canApply() / applyResult() / toStatus()
        return isReturnReportedSuccess() && paidAmount == null // Return URL báo thành công nhưng chưa có số tiền xác thực
                && (status == PaymentStatus.PENDING || status == PaymentStatus.REQUIRES_REVIEW); // và vẫn đang chờ / cần đối soát
    }

    // ---- Hiển thị (không ánh xạ cột)
    public String getExpectedAmountText() { return com.hottopik.util.PaymentAmountUtil.format(expectedAmount); } // tổng tiền dạng "99.000đ"
    public String getCreatedAtText() { return PaymentDateTimeUtil.display(createdAt); } // ngày tạo dạng dd/MM/yyyy HH:mm → PaymentDateTimeUtil.display() dòng 49
    public String getPaidAtText() { return PaymentDateTimeUtil.display(paidAt); } // ngày trả dạng dd/MM/yyyy HH:mm → PaymentDateTimeUtil.display() dòng 49
}
