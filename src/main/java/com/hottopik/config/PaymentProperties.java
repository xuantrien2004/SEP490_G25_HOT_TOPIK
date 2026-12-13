package com.hottopik.config; // gói cấu hình

import org.springframework.beans.factory.annotation.Value; // đọc biến môi trường / cấu hình
import org.springframework.stereotype.Component; // Spring bean

import java.net.URI; // phân tích URL

// ===== PaymentProperties: CẤU HÌNH VNPAY SANDBOX =====
// Dùng ở VNPaySandboxPaymentGateway, PaymentService, SubscriptionOrderService
// Cấu hình VNPay Sandbox. Đọc trực tiếp từ biến môi trường (VNPAY_TMN_CODE, VNPAY_HASH_SECRET, ...),
// không ghi credential vào source code / application.properties. Xem docs/vnpay-sandbox/HUONG_DAN_VNPAY_SANDBOX.md.
// Module này CHỈ chạy môi trường SANDBOX: URL thanh toán và URL API phải thuộc host Sandbox (sandbox.vnpaytest.vn / sandbox.vnpayment.vn),
// nếu cấu hình nhầm sang Production thì hệ thống từ chối tạo giao dịch.
@Component // Spring bean
public class PaymentProperties { // khai báo class

    public static final String ENVIRONMENT = "SANDBOX"; // môi trường
    public static final String PROVIDER = "VNPAY"; // nhà cung cấp
    public static final String CURRENCY = "VND"; // tiền tệ
    // Host Sandbox chính thức: VNPay hiện cấp sandbox.vnpaytest.vn (email đăng ký), tài liệu cũ dùng sandbox.vnpayment.vn.
    public static final java.util.Set<String> SANDBOX_HOSTS = java.util.Set.of("sandbox.vnpaytest.vn", "sandbox.vnpayment.vn"); // các host sandbox hợp lệ

    @Value("${VNPAY_TMN_CODE:}") // biến VNPAY_TMN_CODE
    private String tmnCode; // mã merchant

    @Value("${VNPAY_HASH_SECRET:}") // biến VNPAY_HASH_SECRET
    private String hashSecret; // khoá ký (không log)

    // Trang thanh toán mở trên trình duyệt: sandbox.vnpayment.vn có chứng chỉ công khai hợp lệ
    // (một số mạng lọc DNS như Cisco Umbrella chặn sandbox.vnpaytest.vn trên trình duyệt).
    @Value("${VNPAY_PAYMENT_URL:https://sandbox.vnpayment.vn/paymentv2/vpcpay.html}") // biến VNPAY_PAYMENT_URL
    private String paymentUrl; // URL trang thanh toán

    @Value("${VNPAY_RETURN_URL:http://localhost:8080/payment/vnpay/return}") // biến VNPAY_RETURN_URL
    private String returnUrl; // URL VNPay trả học viên về (VNPayPaymentController)

    // Chỉ để hiển thị trong hướng dẫn: IPN URL được khai báo trên cổng merchant của VNPay Sandbox.
    @Value("${VNPAY_IPN_URL:}") // biến VNPAY_IPN_URL
    private String ipnUrl; // URL IPN

    // API QueryDR do server (Java) gọi: sandbox.vnpaytest.vn dùng được với truststore mặc định của Java 17,
    // còn chứng chỉ gốc của sandbox.vnpayment.vn (Sectigo R46) chưa có trong JDK cũ.
    @Value("${VNPAY_API_URL:https://sandbox.vnpaytest.vn/merchant_webapi/api/transaction}") // biến VNPAY_API_URL
    private String apiUrl; // URL API QueryDR

    @Value("${VNPAY_VERSION:2.1.0}") // biến VNPAY_VERSION
    private String version; // phiên bản API

    @Value("${PAYMENT_EXPIRATION_MINUTES:15}") // biến PAYMENT_EXPIRATION_MINUTES
    private int expirationMinutes; // số phút chờ thanh toán

    // Mặc định TẮT. Bật (true) khi VNPay Sandbox không gửi IPN và QueryDR không trả kết quả: khi đó dữ liệu Return URL
    // có chữ ký HMAC-SHA512 hợp lệ, đúng merchant, đúng số tiền, mã 00/00 được dùng làm căn cứ xác nhận thanh toán.
    // Chỉ dùng cho demo / kiểm thử Sandbox.
    @Value("${VNPAY_ACCEPT_SIGNED_RETURN:false}") // biến VNPAY_ACCEPT_SIGNED_RETURN
    private boolean acceptSignedReturn; // cờ tin Return URL có chữ ký

    // true = cho phép xác nhận bằng Return URL có chữ ký (chỉ dùng demo Sandbox).
    // [Luồng] Gọi từ: PaymentService.handleReturn() dòng 191
    public boolean isAcceptSignedReturn() { return acceptSignedReturn; } // getter, dùng ở PaymentService.handleReturn()

    // ===== ĐÃ CẤU HÌNH CHƯA =====
    // Gọi từ VNPaySandboxPaymentGateway.isConfigured()
    // Đã khai báo đủ TMN Code và Hash Secret chưa.
    public boolean isConfigured() { // hàm
        return !isBlank(tmnCode) && !isBlank(hashSecret); // có mã merchant và khoá ký → PaymentProperties.isBlank() dòng 98
    }

    // ===== KIỂM TRA SẴN SÀNG =====
    // Gọi từ VNPaySandboxPaymentGateway.assertReady()
    // Ném lỗi nếu thiếu credential hoặc URL không thuộc VNPay Sandbox.
    public void assertSandboxReady() { // hàm
        if (!isConfigured()) { // thiếu cấu hình → PaymentProperties.isConfigured() dòng 65
            throw new IllegalStateException("Chưa cấu hình VNPay Sandbox (VNPAY_TMN_CODE, VNPAY_HASH_SECRET). " // báo lỗi
                    + "Vui lòng xem hướng dẫn trong docs/vnpay-sandbox.");
        }
        assertSandboxUrl(paymentUrl, "VNPAY_PAYMENT_URL"); // URL thanh toán phải là sandbox → PaymentProperties.assertSandboxUrl() dòng 83
        assertSandboxUrl(apiUrl, "VNPAY_API_URL"); // URL API phải là sandbox → PaymentProperties.assertSandboxUrl() dòng 83
    }

    // Hàm phụ: URL phải là https và thuộc host sandbox
    // [Luồng] Gọi từ: PaymentProperties.assertSandboxReady() dòng 77, 78
    static void assertSandboxUrl(String url, String name) { // url, tên biến
        try { // thử
            URI uri = URI.create(url.trim()); // phân tích URL
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(); // host
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !SANDBOX_HOSTS.contains(host)) { // không https hoặc không phải sandbox
                throw new IllegalStateException(name + " phải là URL https của VNPay Sandbox (" + String.join(", ", SANDBOX_HOSTS) // báo lỗi
                        + "). Hệ thống không cho phép dùng VNPay Production.");
            }
        } catch (IllegalArgumentException | NullPointerException e) { // URL hỏng
            throw new IllegalStateException(name + " không hợp lệ."); // báo lỗi
        }
    }

    // Hàm phụ: chuỗi trống
    // [Luồng] Gọi từ: PaymentProperties.isConfigured() dòng 66
    private static boolean isBlank(String s) {
        return s == null || s.isBlank(); // kiểm tra
    }

    // [Luồng] Gọi từ: VNPaySandboxPaymentGateway.merchantCode() dòng 71, VNPaySandboxPaymentGateway.createPaymentUrl() dòng 83, VNPaySandboxPaymentGateway.queryTransaction() dòng 120, 126
    public String getTmnCode() { return tmnCode == null ? "" : tmnCode.trim(); } // getter mã merchant
    // Không log giá trị này.
    // [Luồng] Gọi từ: VNPaySandboxPaymentGateway.createPaymentUrl() dòng 95, VNPaySandboxPaymentGateway.verifyCallback() dòng 104, VNPaySandboxPaymentGateway.queryTransaction() dòng 132, 155
    public String getHashSecret() { return hashSecret == null ? "" : hashSecret.trim(); } // getter khoá ký
    // [Luồng] Gọi từ: VNPaySandboxPaymentGateway.createPaymentUrl() dòng 96
    public String getPaymentUrl() { return paymentUrl.trim(); } // getter URL thanh toán
    // [Luồng] Gọi từ: VNPaySandboxPaymentGateway.createPaymentUrl() dòng 90
    public String getReturnUrl() { return returnUrl.trim(); } // getter Return URL
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public String getIpnUrl() { return ipnUrl; } // getter IPN URL
    // [Luồng] Gọi từ: VNPaySandboxPaymentGateway.queryTransaction() dòng 134
    public String getApiUrl() { return apiUrl.trim(); } // getter URL API
    // [Luồng] Gọi từ: VNPaySandboxPaymentGateway.createPaymentUrl() dòng 81, VNPaySandboxPaymentGateway.queryTransaction() dòng 120, 124
    public String getVersion() { return version.trim(); } // getter phiên bản
    // [Luồng] Gọi từ: PaymentService.createPayment() dòng 97, 98, SubscriptionOrderService.createOrder() dòng 101
    public int getExpirationMinutes() { return expirationMinutes > 0 ? Math.min(expirationMinutes, 60) : 15; } // số phút chờ (1..60, mặc định 15)
}
