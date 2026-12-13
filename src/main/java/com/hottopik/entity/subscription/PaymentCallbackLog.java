package com.hottopik.entity.subscription; // gói com.hottopik.entity.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Nhật ký Return URL / IPN / QueryDR để đối soát. Chỉ lưu hash của payload, không lưu dữ liệu nhạy cảm.
// ===== PaymentCallbackLog: BẢNG payment_callback_logs (NHẬT KÝ CALLBACK VNPAY) =====
// Ghi bởi PaymentCallbackLogService; xem ở trang giao dịch (BillingPageSupport)
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "payment_callback_logs", schema = "dbo", // ánh xạ tới bảng payment_callback_logs
        indexes = { // các chỉ mục
                @Index(name = "IX_payment_callback_logs_order", columnList = "order_code, received_at"), // chỉ mục trên cột order_code, received_at
                @Index(name = "IX_payment_callback_logs_event", columnList = "event_key") // chỉ mục trên cột event_key
        })
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class PaymentCallbackLog { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(nullable = false, length = 20) // cấu hình cột, bắt buộc, tối đa 20 ký tự
    private String provider = "VNPAY"; // nhà cung cấp (mặc định "VNPAY")

    @Column(name = "payment_environment", nullable = false, length = 10) // cột payment_environment, bắt buộc, tối đa 10 ký tự
    private String paymentEnvironment = "SANDBOX"; // môi trường thanh toán (mặc định "SANDBOX")

    // RETURN, IPN, QUERY.
    @Column(name = "callback_type", nullable = false, length = 10) // cột callback_type, bắt buộc, tối đa 10 ký tự
    private String callbackType; // RETURN / IPN / QUERY

    // Khóa sự kiện: txnRef + transactionNo + responseCode, dùng để nhận diện callback lặp lại.
    @Column(name = "event_key", length = 120) // cột event_key, tối đa 120 ký tự
    private String eventKey; // khoá nhận diện callback lặp

    @Column(name = "order_code", length = 40) // cột order_code, tối đa 40 ký tự
    private String orderCode; // mã đơn

    @Column(name = "provider_transaction_no", length = 40) // cột provider_transaction_no, tối đa 40 ký tự
    private String providerTransactionNo; // số giao dịch nhà cung cấp

    // RECEIVED, PROCESSED, DUPLICATE, INVALID_SIGNATURE, REJECTED, ERROR.
    @Column(name = "processing_status", nullable = false, length = 30) // cột processing_status, bắt buộc, tối đa 30 ký tự
    private String processingStatus; // trạng thái xử lý callback

    @Column(name = "payload_hash", length = 64) // cột payload_hash, tối đa 64 ký tự
    private String payloadHash; // SHA-256 của toàn bộ tham số

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "error_message", length = 500) // cột error_message, tối đa 500 ký tự
    private String errorMessage; // nội dung lỗi

    @Column(name = "received_at", nullable = false) // cột received_at, bắt buộc
    private LocalDateTime receivedAt; // lúc nhận

    @Column(name = "processed_at") // cột processed_at
    private LocalDateTime processedAt; // lúc xử lý

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        if (receivedAt == null) receivedAt = PaymentDateTimeUtil.now(); // chưa có thì gán thời điểm nhận = bây giờ → PaymentDateTimeUtil.now() dòng 23
    }
}
