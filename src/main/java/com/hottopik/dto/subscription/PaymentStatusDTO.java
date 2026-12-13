package com.hottopik.dto.subscription; // gói com.hottopik.dto.subscription

// ===== PaymentStatusDTO: TRẠNG THÁI THANH TOÁN CHO TRANG KẾT QUẢ =====
// Tạo ở PaymentService.toStatus(); SubscriptionController / VNPayPaymentController trả về trang hoặc JSON polling
// Trạng thái hiển thị của đơn hàng cho trang kết quả / polling.
// state: SUCCESS, FAILED, CANCELLED, EXPIRED, VERIFYING, PENDING, REQUIRES_REVIEW.
// finalState = true thì frontend dừng polling.
public record PaymentStatusDTO( // record bất biến
        String orderCode, // mã đơn
        String state, // trạng thái hiển thị
        boolean finalState, // đã kết thúc (dừng polling)
        String message, // thông điệp cho học viên
        String orderStatus, // trạng thái đơn
        String paymentStatus, // trạng thái lần thanh toán
        String planName, // tên gói
        Long amount, // số tiền
        String amountText, // số tiền dạng chữ
        String transactionNo, // mã giao dịch VNPay
        String paidAtText, // lúc thanh toán dạng chữ
        String premiumStartText, // ngày bắt đầu Premium
        String premiumEndText, // ngày hết hạn Premium
        String failureReason, // lý do thất bại
        boolean canRetry // cho phép thanh toán lại
) {} // thân record rỗng
