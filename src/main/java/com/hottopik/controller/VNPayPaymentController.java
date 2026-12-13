// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Service thanh toán VNPay: kiểm tra chữ ký, xử lý Return URL, IPN, trạng thái đơn
import com.hottopik.service.subscription.PaymentService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Request HTTP (lấy IP người dùng)
import jakarta.servlet.http.HttpServletRequest;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Hằng kiểu nội dung (application/json)
import org.springframework.http.MediaType;
// Đối tượng response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Annotation ánh xạ request GET
import org.springframework.web.bind.annotation.GetMapping;
// Lấy biến trên đường dẫn URL
import org.springframework.web.bind.annotation.PathVariable;
// Lấy tham số query
import org.springframework.web.bind.annotation.RequestParam;
// Trả dữ liệu (JSON) thay vì tên view
import org.springframework.web.bind.annotation.ResponseBody;

// Mã hóa tham số khi ghép vào URL redirect
import java.net.URLEncoder;
// Bảng mã UTF-8
import java.nio.charset.StandardCharsets;
// Kiểu map key-value
import java.util.Map;
// Ngoại lệ "không tìm thấy" do PaymentService ném khi đơn không tồn tại
import java.util.NoSuchElementException;

// Controller các endpoint VNPay Sandbox:
// - Return URL: VNPay chuyển trình duyệt học viên về; chỉ dùng để hiển thị, KHÔNG kích hoạt Premium từ tham số URL
// - IPN: VNPay gọi thẳng server (server-to-server) bằng GET; không cần đăng nhập nhưng bắt buộc chữ ký hợp lệ;
//   trả JSON {"RspCode","Message"} theo tài liệu VNPay 2.1.0. Đây mới là nơi kích hoạt gói
// - Trạng thái đơn: cần đăng nhập và phải là chủ đơn hàng
@Controller
public class VNPayPaymentController { // khai báo class VNPayPaymentController

    // Service thanh toán, tiêm qua constructor
    private final PaymentService paymentService;

    // Constructor: Spring truyền PaymentService vào
    // [Luồng] Constructor: Spring tự tạo bean VNPayPaymentController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public VNPayPaymentController(PaymentService paymentService) {
        // Gán service thanh toán
        this.paymentService = paymentService;
    }

    // ===== RETURN URL =====
    // URL: GET /payment/vnpay/return?vnp_...=... (VNPay chuyển trình duyệt về sau khi thanh toán xong/hủy)
    // Kiểm tra chữ ký rồi chuyển sang trang kết quả thanh toán của SubscriptionController
    @GetMapping("/payment/vnpay/return")
    public String vnpayReturn(@RequestParam Map<String, String> params, HttpServletRequest request) { // hàm vnpayReturn: vnpay Return (trả String)
        // Gọi PaymentService.handleReturn(): xác thực chữ ký vnp_SecureHash, trả mã đơn hàng hoặc null nếu sai chữ ký
        String orderCode = paymentService.handleReturn(params, request.getRemoteAddr()); // → PaymentService.handleReturn() dòng 169
        // Chữ ký không hợp lệ -> trang kết quả với cờ invalid=1
        if (orderCode == null) return "redirect:/subscription/payment/result?invalid=1"; // → SubscriptionController.result() dòng 375
        // Hợp lệ -> trang kết quả kèm mã đơn (mã hóa URL), trang này tự hỏi trạng thái đơn qua API status() bên dưới
        return "redirect:/subscription/payment/result?orderCode=" + URLEncoder.encode(orderCode, StandardCharsets.UTF_8); // → SubscriptionController.result() dòng 375
    }

    // ===== IPN (INSTANT PAYMENT NOTIFICATION) =====
    // URL: GET /payment/vnpay/ipn (VNPay gọi server-to-server, không qua trình duyệt)
    // Route này được loại khỏi SubscriptionSessionInterceptor trong WebMvcConfig vì không có session người dùng
    @GetMapping(value = "/payment/vnpay/ipn", produces = MediaType.APPLICATION_JSON_VALUE)
    // Trả JSON
    @ResponseBody
    public Map<String, String> vnpayIpn(@RequestParam Map<String, String> params) { // hàm vnpayIpn: vnpay Ipn (trả Map<String, String>)
        // Gọi PaymentService.handleIpn(): kiểm tra chữ ký, số tiền, trạng thái đơn; thanh toán thành công thì kích hoạt gói VIP
        PaymentService.IpnResponse r = paymentService.handleIpn(params); // → PaymentService.handleIpn() dòng 119
        // Trả về đúng định dạng VNPay yêu cầu: {"RspCode": "00", "Message": "Confirm Success"} ...
        return Map.of("RspCode", r.rspCode(), "Message", r.message());
    }

    // ===== TRẠNG THÁI ĐƠN HÀNG (POLLING) =====
    // URL: GET /api/payments/{orderCode}/status
    // Gọi từ: JS ở trang kết quả thanh toán, hỏi lặp lại đến khi đơn chuyển sang thành công/thất bại
    @GetMapping(value = "/api/payments/{orderCode}/status", produces = MediaType.APPLICATION_JSON_VALUE)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> status(@PathVariable String orderCode, HttpSession session, HttpServletRequest request) { // hàm status: trạng thái (trả ResponseEntity<?>)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> HTTP 401
        if (user == null) return ResponseEntity.status(401).body(Map.of("message", "Vui lòng đăng nhập."));
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PaymentService.getPaymentStatus(): kiểm tra đơn thuộc user.getId() rồi trả trạng thái đơn
            return ResponseEntity.ok(paymentService.getPaymentStatus(orderCode, user.getId(), request.getRemoteAddr())); // → PaymentService.getPaymentStatus() dòng 411
        } catch (NoSuchElementException e) { // nếu gặp lỗi NoSuchElementException
            // Không có đơn hoặc không phải chủ đơn -> HTTP 404
            return ResponseEntity.status(404).body(Map.of("message", "Không tìm thấy đơn hàng."));
        }
    }
}
