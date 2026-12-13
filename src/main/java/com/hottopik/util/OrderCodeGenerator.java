package com.hottopik.util; // gói tiện ích

import java.security.SecureRandom; // sinh số ngẫu nhiên an toàn
import java.time.format.DateTimeFormatter; // định dạng thời gian

// ===== OrderCodeGenerator: SINH MÃ ĐƠN / MÃ GIAO DỊCH =====
// Gọi từ SubscriptionOrderService, PaymentService, VNPaySandboxPaymentGateway
// Mã đơn hàng / mã tham chiếu VNPay chỉ gồm chữ và số (vnp_TxnRef không nên có ký tự đặc biệt).
public final class OrderCodeGenerator { // class tiện ích tĩnh

    private static final SecureRandom RANDOM = new SecureRandom(); // bộ sinh ngẫu nhiên
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyMMddHHmmss"); // định dạng yyMMddHHmmss

    // [Luồng] Constructor private: OrderCodeGenerator là lớp tiện ích chỉ có hàm static (gọi thẳng OrderCodeGenerator.tênHàm(...)), không tạo đối tượng
    private OrderCodeGenerator() {} // không cho tạo đối tượng

    // ===== MÃ ĐƠN HÀNG =====
    // Gọi từ SubscriptionOrderService.newUniqueCode()
    // Ví dụ: HT2611251430228391. Cột order_code có unique constraint, service thử lại nếu trùng.
    public static String newOrderCode() { // hàm
        return "HT" + PaymentDateTimeUtil.now().format(TIME) + String.format("%04d", RANDOM.nextInt(10_000)); // "HT" + thời gian + 4 số ngẫu nhiên → PaymentDateTimeUtil.now() dòng 23
    }

    // ===== MÃ GIAO DỊCH VNPAY =====
    // Gọi từ PaymentService.createPayment()
    // Mỗi lần thử thanh toán có một vnp_TxnRef riêng: mã đơn + "P" + số lần thử.
    public static String txnRef(String orderCode, int attempt) { // orderCode = mã đơn, attempt = lần thử
        return orderCode + "P" + attempt; // ghép chuỗi
    }

    // ===== MÃ YÊU CẦU QUERYDR =====
    // Gọi từ VNPaySandboxPaymentGateway.queryTransaction()
    // Mã yêu cầu duy nhất cho API QueryDR (vnp_RequestId).
    public static String requestId() { // hàm
        return PaymentDateTimeUtil.now().format(TIME) + String.format("%06d", RANDOM.nextInt(1_000_000)); // thời gian + 6 số ngẫu nhiên → PaymentDateTimeUtil.now() dòng 23
    }
}
