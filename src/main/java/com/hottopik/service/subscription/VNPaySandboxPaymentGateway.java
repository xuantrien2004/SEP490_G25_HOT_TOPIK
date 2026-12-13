package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.fasterxml.jackson.databind.JsonNode; // nút JSON (phản hồi QueryDR)
import com.fasterxml.jackson.databind.ObjectMapper; // Jackson
import com.hottopik.config.PaymentProperties; // cấu hình VNPay (tmnCode, hashSecret, URL...)
import com.hottopik.util.OrderCodeGenerator; // sinh requestId
import com.hottopik.util.PaymentAmountUtil; // đổi VND <-> vnp_Amount (x100)
import com.hottopik.util.PaymentDateTimeUtil; // định dạng thời gian VNPay
import com.hottopik.util.VNPaySignatureUtil; // ký / xác minh HMAC-SHA512
import lombok.extern.slf4j.Slf4j; // Lombok tạo logger
import org.springframework.stereotype.Service; // Spring bean

import java.net.URI; // địa chỉ API
import java.net.http.HttpClient; // HTTP client
import java.net.http.HttpRequest; // dựng request
import java.net.http.HttpResponse; // phản hồi
import java.nio.charset.StandardCharsets; // UTF-8
import java.time.Duration; // timeout
import java.util.LinkedHashMap; // Map giữ thứ tự
import java.util.Map; // kiểu Map

// ===== VNPaySandboxPaymentGateway: CỔNG THANH TOÁN VNPAY SANDBOX =====
// Cài đặt PaymentGateway; được inject vào PaymentService và SubscriptionController
// Tích hợp VNPay SANDBOX (API 2.1.0). Không có cấu hình Production: URL bị kiểm tra phải là sandbox.vnpayment.vn.
// Tham số và quy tắc ký theo tài liệu VNPay 2.1.0 (https://sandbox.vnpaytest.vn/apis/docs/):
// - Tạo URL: vnp_Version, vnp_Command=pay, vnp_TmnCode, vnp_Amount (VND x 100), vnp_CurrCode=VND, vnp_TxnRef,
//   vnp_OrderInfo, vnp_OrderType, vnp_Locale, vnp_ReturnUrl, vnp_IpAddr, vnp_CreateDate, vnp_ExpireDate (yyyyMMddHHmmss, GMT+7),
//   vnp_SecureHash = HMAC-SHA512 trên chuỗi tham số đã sắp xếp.
// - QueryDR: POST JSON, checksum nối bằng '|'.
// Hãy đối chiếu lại tài liệu chính thức trước khi demo (VNPay có thể cập nhật).
@Slf4j // tạo logger
@Service // Spring bean
public class VNPaySandboxPaymentGateway implements PaymentGateway { // cài đặt interface PaymentGateway

    private final PaymentProperties props; // cấu hình VNPay
    private final ObjectMapper json; // Jackson
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(); // HTTP client (kết nối tối đa 5 giây)

    // ===== CONSTRUCTOR =====
    public VNPaySandboxPaymentGateway(PaymentProperties props, ObjectMapper json) { // Spring truyền cấu hình và ObjectMapper
        this.props = props; // gán cấu hình
        this.json = json; // gán Jackson
    }

    @Override // cài đặt interface
    // Tên nhà cung cấp
    public String provider() {
        return PaymentProperties.PROVIDER; // "VNPAY"
    }

    @Override // cài đặt interface
    // Đã cấu hình chưa
    public boolean isConfigured() {
        return props.isConfigured(); // hỏi PaymentProperties
    }

    @Override // cài đặt interface
    // Kiểm tra sẵn sàng (cấu hình đủ + URL sandbox)
    public void assertReady() {
        props.assertSandboxReady(); // ném lỗi nếu chưa sẵn sàng
    }

    @Override // cài đặt interface
    // Mã merchant
    public String merchantCode() {
        return props.getTmnCode(); // TMN code
    }

    // ===== TẠO URL THANH TOÁN =====
    // Gọi từ PaymentService khi học viên bấm thanh toán
    // Tạo URL thanh toán VNPay Sandbox: ghép tham số vnp_*, sắp xếp, ký HMAC-SHA512.
    @Override // cài đặt interface
    public String createPaymentUrl(PaymentUrlRequest r) { // r = dữ liệu đơn (mã, số tiền, mô tả, IP, thời điểm)
        assertReady(); // kiểm tra cấu hình
        Map<String, String> p = new LinkedHashMap<>(); // tham số gửi VNPay
        p.put("vnp_Version", props.getVersion()); // phiên bản API
        p.put("vnp_Command", "pay"); // lệnh thanh toán
        p.put("vnp_TmnCode", props.getTmnCode()); // mã merchant
        p.put("vnp_Amount", PaymentAmountUtil.toVnpAmount(r.amountVnd())); // số tiền x100
        p.put("vnp_CurrCode", PaymentProperties.CURRENCY); // VND
        p.put("vnp_TxnRef", r.txnRef()); // mã giao dịch = mã đơn
        p.put("vnp_OrderInfo", r.orderInfo()); // mô tả đơn
        p.put("vnp_OrderType", "other"); // loại hàng
        p.put("vnp_Locale", "vn"); // ngôn ngữ trang VNPay
        p.put("vnp_ReturnUrl", props.getReturnUrl()); // URL VNPay trả học viên về
        p.put("vnp_IpAddr", r.ipAddr()); // IP học viên
        p.put("vnp_CreateDate", r.createDate()); // thời điểm tạo
        p.put("vnp_ExpireDate", r.expireDate()); // thời điểm hết hạn
        String query = VNPaySignatureUtil.buildQuery(p); // chuỗi query đã sắp xếp
        String hash = VNPaySignatureUtil.sign(p, props.getHashSecret()); // chữ ký HMAC-SHA512
        return props.getPaymentUrl() + "?" + query + "&" + VNPaySignatureUtil.SECURE_HASH + "=" + hash; // URL đầy đủ để redirect
    }

    // ===== XÁC MINH CHỮ KÝ CALLBACK =====
    // Gọi từ PaymentService khi nhận Return URL / IPN
    // Kiểm tra chữ ký dữ liệu VNPay gửi về (Return URL / IPN).
    @Override // cài đặt interface
    public boolean verifyCallback(Map<String, String> params) { // params = tham số VNPay gửi về
        return props.isConfigured() && VNPaySignatureUtil.verify(params, props.getHashSecret()); // đã cấu hình và chữ ký đúng
    }

    // ===== ĐỐI SOÁT GIAO DỊCH (QUERYDR) =====
    // Gọi từ PaymentService khi kiểm tra lại trạng thái đơn
    // Gọi API QueryDR để hỏi kết quả giao dịch; chỉ tin phản hồi có chữ ký hợp lệ.
    @Override // cài đặt interface
    public GatewayResult queryTransaction(String txnRef, String transactionDate, String orderInfo, String ipAddr) { // txnRef = mã đơn, transactionDate = ngày tạo giao dịch
        try { // kiểm tra cấu hình
            assertReady(); // ném nếu chưa sẵn sàng
        } catch (IllegalStateException e) { // chưa cấu hình
            return failed("Chưa cấu hình VNPay Sandbox nên chưa thể đối soát."); // trả kết quả thất bại
        }
        String requestId = OrderCodeGenerator.requestId(); // id yêu cầu
        String createDate = PaymentDateTimeUtil.toVnp(PaymentDateTimeUtil.now()); // thời điểm tạo
        String command = "querydr"; // lệnh querydr
        String data = String.join("|", requestId, props.getVersion(), command, props.getTmnCode(), txnRef, // chuỗi ký nối bằng "|"
                transactionDate, createDate, ipAddr, orderInfo); // các trường theo thứ tự tài liệu
        Map<String, String> body = new LinkedHashMap<>(); // thân request JSON
        body.put("vnp_RequestId", requestId); // id yêu cầu
        body.put("vnp_Version", props.getVersion()); // phiên bản
        body.put("vnp_Command", command); // lệnh
        body.put("vnp_TmnCode", props.getTmnCode()); // merchant
        body.put("vnp_TxnRef", txnRef); // mã đơn
        body.put("vnp_OrderInfo", orderInfo); // mô tả
        body.put("vnp_TransactionDate", transactionDate); // ngày giao dịch
        body.put("vnp_CreateDate", createDate); // ngày tạo
        body.put("vnp_IpAddr", ipAddr); // IP
        body.put("vnp_SecureHash", VNPaySignatureUtil.hmacSHA512(props.getHashSecret(), data)); // chữ ký
        try { // bắt lỗi mạng
            HttpRequest req = HttpRequest.newBuilder(URI.create(props.getApiUrl())) // dựng request tới API
                    .timeout(Duration.ofSeconds(10)) // timeout 10 giây
                    .header("Content-Type", "application/json") // JSON
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body), StandardCharsets.UTF_8)) // POST thân JSON
                    .build(); // tạo request
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)); // gửi và chờ phản hồi
            if (resp.statusCode() != 200) return failed("VNPay QueryDR trả về HTTP " + resp.statusCode()); // HTTP khác 200 -> thất bại
            JsonNode n = json.readTree(resp.body()); // đọc JSON
            String apiCode = text(n, "vnp_ResponseCode"); // mã kết quả API
            // Phản hồi lỗi của VNPay (ví dụ 91 không tìm thấy, 99 giao dịch chưa hoàn tất / lỗi khác) có thể không kèm chữ ký.
            // Chỉ dùng để hiển thị lý do, KHÔNG dùng để cập nhật trạng thái giao dịch.
            if (text(n, "vnp_SecureHash").isEmpty() && !"00".equals(apiCode)) { // lỗi không có chữ ký
                return new GatewayResult(false, apiCode, "VNPay chưa trả kết quả giao dịch (mã " + apiCode + ": " // trả kết quả chỉ để hiển thị
                        + text(n, "vnp_Message") + "). Có thể học viên chưa hoàn tất thanh toán.", txnRef, null, // kèm thông điệp
                        null, null, null, null, null, null); // không có dữ liệu giao dịch
            }
            String checksumData = String.join("|", text(n, "vnp_ResponseId"), text(n, "vnp_Command"), apiCode, // chuỗi để kiểm chữ ký phản hồi
                    text(n, "vnp_Message"), text(n, "vnp_TmnCode"), text(n, "vnp_TxnRef"), text(n, "vnp_Amount"), // các trường
                    text(n, "vnp_BankCode"), text(n, "vnp_PayDate"), text(n, "vnp_TransactionNo"), // tiếp
                    text(n, "vnp_TransactionType"), text(n, "vnp_TransactionStatus"), text(n, "vnp_OrderInfo"), // tiếp
                    text(n, "vnp_PromotionCode"), text(n, "vnp_PromotionAmount")); // tiếp
            String expected = VNPaySignatureUtil.hmacSHA512(props.getHashSecret(), checksumData); // chữ ký mong đợi
            if (!expected.equalsIgnoreCase(text(n, "vnp_SecureHash"))) { // chữ ký không khớp
                log.warn("[VNPay Sandbox] Chữ ký phản hồi QueryDR không hợp lệ cho txnRef={}", txnRef); // cảnh báo
                return failed("Chữ ký phản hồi đối soát không hợp lệ."); // thất bại
            }
            if (!"00".equals(apiCode)) { // mã API khác 00
                return new GatewayResult(false, apiCode, text(n, "vnp_Message"), txnRef, text(n, "vnp_TmnCode"), // trả lỗi kèm thông điệp
                        null, null, null, null, null, null); // không có dữ liệu giao dịch
            }
            // Kết quả truy vấn hợp lệ: transactionStatus = 00 nghĩa là thanh toán thành công.
            String status = text(n, "vnp_TransactionStatus"); // trạng thái giao dịch
            return new GatewayResult(true, apiCode, text(n, "vnp_Message"), text(n, "vnp_TxnRef"), text(n, "vnp_TmnCode"), // trả kết quả đã xác minh
                    "00".equals(status) ? "00" : status, status, blankToNull(text(n, "vnp_TransactionNo")), // mã phản hồi, trạng thái, mã giao dịch VNPay
                    blankToNull(text(n, "vnp_BankCode")), PaymentAmountUtil.fromVnpAmount(text(n, "vnp_Amount")), // ngân hàng, số tiền
                    blankToNull(text(n, "vnp_PayDate"))); // thời điểm thanh toán
        } catch (InterruptedException e) { // bị ngắt
            Thread.currentThread().interrupt(); // giữ cờ ngắt
            return failed("Đối soát bị gián đoạn."); // thất bại
        } catch (Exception e) { // lỗi khác
            log.warn("[VNPay Sandbox] Không gọi được QueryDR cho txnRef={}: {}", txnRef, e.getMessage()); // cảnh báo
            return failed("Không kết nối được API đối soát VNPay Sandbox."); // thất bại
        }
    }

    // Hàm phụ: kết quả thất bại kèm thông điệp
    private static GatewayResult failed(String message) {
        return new GatewayResult(false, null, message, null, null, null, null, null, null, null, null); // mọi trường null
    }

    // Hàm phụ: đọc trường chữ từ JSON (không có -> "")
    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field); // lấy nút
        return v == null || v.isNull() ? "" : v.asText(); // null -> ""
    }

    // Hàm phụ: chuỗi trống -> null
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s; // kiểm tra
    }
}
