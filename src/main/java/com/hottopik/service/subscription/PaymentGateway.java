package com.hottopik.service.subscription; // gói service gói học / thanh toán

import java.util.Map; // kiểu Map (tham số callback)

// ===== PaymentGateway: GIAO DIỆN CỔNG THANH TOÁN =====
// Dùng ở PaymentService và SubscriptionController (kiểm tra cấu hình)
// Tách nghiệp vụ thanh toán khỏi nhà cung cấp. Bản triển khai duy nhất trong luồng chính: VNPaySandboxPaymentGateway.
// (Unit test có thể mock interface này; luồng demo chính không dùng mock.)
public interface PaymentGateway { // interface

    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    String provider(); // tên nhà cung cấp (VNPAY)

    // [Luồng] Gọi từ: SubscriptionController.checkout() dòng 221, SubscriptionController.orderDetail() dòng 310, PaymentService.getPaymentStatus() dòng 413, PaymentService.cancelOrder() dòng 518, PaymentService.expireOrders() dòng 567 …
    boolean isConfigured(); // đã cấu hình khoá chưa

    // Ném IllegalStateException nếu chưa cấu hình hoặc URL không phải Sandbox.
    // [Luồng] Gọi từ: SubscriptionController.confirmCheckout() dòng 248, PaymentService.createPayment() dòng 88
    void assertReady(); // kiểm tra sẵn sàng

    // [Luồng] Gọi từ: PaymentService.processIpn() dòng 142, PaymentService.confirmFromSignedReturn() dòng 210, PaymentService.reconcile() dòng 276
    String merchantCode(); // mã merchant (TMN code)

    // [Luồng] Gọi từ: PaymentService.createPayment() dòng 110
    String createPaymentUrl(PaymentUrlRequest request); // tạo URL chuyển hướng sang trang thanh toán

    // Kiểm tra chữ ký dữ liệu VNPay gửi về (Return URL / IPN).
    // [Luồng] Gọi từ: PaymentService.handleIpn() dòng 121, PaymentService.handleReturn() dòng 171, PaymentService.confirmFromSignedReturn() dòng 209
    boolean verifyCallback(Map<String, String> params); // true nếu chữ ký đúng

    // Đối soát server-to-server (QueryDR). Trả kết quả đã xác minh chữ ký, hoặc queryOk = false nếu không xác minh được.
    // [Luồng] Gọi từ: PaymentService.reconcile() dòng 264
    GatewayResult queryTransaction(String txnRef, String transactionDate, String orderInfo, String ipAddr); // hỏi trạng thái giao dịch trên VNPay

    // ===== RECORD PaymentUrlRequest: DỮ LIỆU TẠO URL THANH TOÁN =====
    record PaymentUrlRequest(String txnRef, long amountVnd, String orderInfo, String ipAddr, // mã giao dịch, số tiền, mô tả, IP khách
                             String createDate, String expireDate) {} // thời điểm tạo, thời điểm hết hạn

    // ===== RECORD GatewayResult =====
    // Kết quả giao dịch phía nhà cung cấp.
    // responseCode: mã kết quả thanh toán (vnp_ResponseCode); transactionStatus: vnp_TransactionStatus.
    record GatewayResult(boolean queryOk, String apiCode, String message, String txnRef, String tmnCode, // truy vấn thành công, mã API, thông điệp, mã giao dịch, mã merchant
                         String responseCode, String transactionStatus, String transactionNo, String bankCode, // mã phản hồi, trạng thái, mã giao dịch VNPay, ngân hàng
                         Long amountVnd, String payDate) { // số tiền, thời điểm thanh toán

        // Thanh toán thành công khi cả mã phản hồi và trạng thái giao dịch đều là 00.
        public boolean isSuccess() { // thành công?
            return "00".equals(responseCode) && "00".equals(transactionStatus); // cả hai mã đều 00
        }
    }
}
