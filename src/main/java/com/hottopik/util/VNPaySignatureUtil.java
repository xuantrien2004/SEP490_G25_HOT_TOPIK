package com.hottopik.util; // gói tiện ích

import javax.crypto.Mac; // HMAC
import javax.crypto.spec.SecretKeySpec; // khoá HMAC
import java.net.URLEncoder; // URL encode
import java.nio.charset.StandardCharsets; // UTF-8 / US-ASCII
import java.security.MessageDigest; // băm + so sánh thời gian hằng
import java.util.Map; // kiểu Map
import java.util.StringJoiner; // nối chuỗi
import java.util.TreeMap; // Map sắp theo key

// ===== VNPaySignatureUtil: KÝ / XÁC MINH CHỮ KÝ VNPAY =====
// Gọi từ VNPaySandboxPaymentGateway, PaymentCallbackLogService
// Chữ ký VNPay API 2.1.0: sắp xếp tham số theo tên (tăng dần), bỏ giá trị rỗng,
// hashData = key=URLEncode(value, US-ASCII) nối bằng '&', ký HMAC-SHA512 bằng Hash Secret (hex).
// Đối chiếu lại với tài liệu https://sandbox.vnpaytest.vn/apis/ trước khi chạy thật.
public final class VNPaySignatureUtil { // class tiện ích tĩnh

    public static final String SECURE_HASH = "vnp_SecureHash"; // tên tham số chữ ký
    public static final String SECURE_HASH_TYPE = "vnp_SecureHashType"; // tên tham số loại chữ ký

    // [Luồng] Constructor private: VNPaySignatureUtil là lớp tiện ích chỉ có hàm static (gọi thẳng VNPaySignatureUtil.tênHàm(...)), không tạo đối tượng
    private VNPaySignatureUtil() {} // không cho tạo đối tượng

    // ===== HMAC-SHA512 =====
    // Gọi từ sign() và VNPaySandboxPaymentGateway (QueryDR)
    // Tính HMAC-SHA512 (hex chữ thường).
    public static String hmacSHA512(String key, String data) { // key = Hash Secret, data = chuỗi cần ký
        try { // thử
            Mac mac = Mac.getInstance("HmacSHA512"); // thuật toán
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512")); // nạp khoá
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8)); // tính chữ ký
            StringBuilder sb = new StringBuilder(raw.length * 2); // chuỗi hex
            for (byte b : raw) sb.append(String.format("%02x", b & 0xff)); // mỗi byte -> 2 ký tự hex
            return sb.toString(); // trả hex
        } catch (Exception e) { // lỗi
            throw new IllegalStateException("Không tạo được chữ ký HMAC-SHA512.", e); // báo lỗi
        }
    }

    // ===== CHUỖI DỮ LIỆU ĐỂ KÝ =====
    // Gọi từ sign()
    // Chuỗi dữ liệu dùng để ký: chỉ gồm tham số vnp_*, bỏ vnp_SecureHash / vnp_SecureHashType và giá trị rỗng.
    public static String buildHashData(Map<String, String> params) { // params = tham số
        StringJoiner joiner = new StringJoiner("&"); // nối bằng "&"
        for (Map.Entry<String, String> e : sorted(params).entrySet()) { // duyệt tham số đã lọc + sắp xếp → VNPaySignatureUtil.sorted() dòng 84
            joiner.add(e.getKey() + "=" + encode(e.getValue())); // key=value (value đã encode) → VNPaySignatureUtil.encode() dòng 97
        }
        return joiner.toString(); // trả chuỗi
    }

    // ===== QUERY STRING GỬI VNPAY =====
    // Gọi từ VNPaySandboxPaymentGateway.createPaymentUrl()
    // Query string gửi sang VNPay (key và value đều được URL encode).
    public static String buildQuery(Map<String, String> params) { // params = tham số
        StringJoiner joiner = new StringJoiner("&"); // nối bằng "&"
        for (Map.Entry<String, String> e : sorted(params).entrySet()) { // duyệt tham số đã sắp xếp → VNPaySignatureUtil.sorted() dòng 84
            joiner.add(encode(e.getKey()) + "=" + encode(e.getValue())); // encode cả key và value → VNPaySignatureUtil.encode() dòng 97
        }
        return joiner.toString(); // trả chuỗi
    }

    // ===== KÝ THAM SỐ =====
    // Gọi từ verify() và VNPaySandboxPaymentGateway.createPaymentUrl()
    // Ký bộ tham số vnp_* bằng Hash Secret.
    public static String sign(Map<String, String> params, String secret) { // params, secret = Hash Secret
        return hmacSHA512(secret, buildHashData(params)); // HMAC-SHA512 trên chuỗi dữ liệu → VNPaySignatureUtil.hmacSHA512() dòng 28 → VNPaySignatureUtil.buildHashData() dòng 44
    }

    // ===== XÁC MINH CHỮ KÝ =====
    // Gọi từ VNPaySandboxPaymentGateway.verifyCallback()
    // Kiểm tra chữ ký của dữ liệu VNPay gửi về (Return URL / IPN). So sánh thời gian hằng để tránh timing attack.
    public static boolean verify(Map<String, String> params, String secret) { // params = tham số VNPay gửi, secret = Hash Secret
        if (params == null || secret == null || secret.isBlank()) return false; // thiếu dữ liệu -> sai
        String received = params.get(SECURE_HASH); // chữ ký nhận được
        if (received == null || received.isBlank()) return false; // không có chữ ký -> sai
        String expected = sign(params, secret); // tự ký lại → VNPaySignatureUtil.sign() dòng 66
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII), // so sánh thời gian hằng
                received.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII)); // chữ ký nhận (viết thường)
    }

    // Hàm phụ: lọc tham số vnp_* có giá trị và sắp theo tên
    // [Luồng] Gọi từ: VNPaySignatureUtil.buildHashData() dòng 46, VNPaySignatureUtil.buildQuery() dòng 57
    private static TreeMap<String, String> sorted(Map<String, String> params) {
        TreeMap<String, String> sorted = new TreeMap<>(); // Map sắp xếp
        params.forEach((k, v) -> { // duyệt
            if (k != null && k.startsWith("vnp_") && !SECURE_HASH.equals(k) && !SECURE_HASH_TYPE.equals(k) // chỉ vnp_*, bỏ chữ ký
                    && v != null && !v.isEmpty()) { // bỏ giá trị rỗng
                sorted.put(k, v); // thêm
            }
        });
        return sorted; // trả Map
    }

    // Hàm phụ: URL encode US-ASCII
    // [Luồng] Gọi từ: VNPaySignatureUtil.buildHashData() dòng 47, VNPaySignatureUtil.buildQuery() dòng 58
    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.US_ASCII); // encode
    }

    // ===== BĂM SHA-256 =====
    // Gọi từ PaymentCallbackLogService
    // SHA-256 của payload để lưu log đối soát mà không lưu toàn bộ dữ liệu.
    public static String sha256(String data) { // data = chuỗi cần băm
        try { // thử
            byte[] raw = MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.UTF_8)); // băm
            StringBuilder sb = new StringBuilder(); // chuỗi hex
            for (byte b : raw) sb.append(String.format("%02x", b & 0xff)); // mỗi byte -> hex
            return sb.toString(); // trả hex
        } catch (Exception e) { // lỗi
            return null; // null
        }
    }
}
