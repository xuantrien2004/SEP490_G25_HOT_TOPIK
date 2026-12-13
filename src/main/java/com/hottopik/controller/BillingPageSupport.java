// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Enum trạng thái giao dịch (PENDING, SUCCESS, FAILED...)
import com.hottopik.entity.subscription.PaymentStatus;
// Repository nhật ký callback VNPay (bảng dbo.payment_callback_logs)
import com.hottopik.repository.subscription.PaymentCallbackLogRepository;
// PaymentService, RevenueService, SubscriptionPlanService...
import com.hottopik.service.subscription.*;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Tiện ích tạo/kiểm tra mã chống giả mạo request (CSRF) lưu trong session
import com.hottopik.util.CsrfGuard;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Annotation định dạng ngày ISO (yyyy-MM-dd)
import org.springframework.format.annotation.DateTimeFormat;
// Hằng tên header HTTP
import org.springframework.http.HttpHeaders;
// Kiểu nội dung trả về
import org.springframework.http.MediaType;
// Response có mã HTTP + header + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là 1 bean Spring dùng chung (không phải Controller)
import org.springframework.stereotype.Component;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;

// Kiểu ngày (không có giờ)
import java.time.LocalDate;

// Lớp hỗ trợ dùng chung cho các trang quản lý gói học & thanh toán (giao dịch, doanh thu, lịch sử giá).
// Được OperationSubscriptionController tiêm vào (thuộc tính "support") và gọi trong các hàm của nó
@Component
public class BillingPageSupport { // khai báo class BillingPageSupport

    // Service thanh toán (tìm kiếm giao dịch, chi tiết giao dịch, thống kê)
    private final PaymentService paymentService;
    // Service doanh thu (tính dashboard, xuất Excel)
    private final RevenueService revenueService;
    // Service gói học (danh sách gói, lịch sử giá)
    private final SubscriptionPlanService planService;
    // Repository nhật ký callback từ VNPay
    private final PaymentCallbackLogRepository callbackLogs;

    // Constructor: Spring truyền các service/repository vào
    // [Luồng] Constructor: Spring tự tạo bean BillingPageSupport và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public BillingPageSupport(PaymentService paymentService, RevenueService revenueService,
                              SubscriptionPlanService planService, PaymentCallbackLogRepository callbackLogs) { // planService = service gói; callbackLogs = callback nhật ký
        // Gán service thanh toán
        this.paymentService = paymentService;
        // Gán service doanh thu
        this.revenueService = revenueService;
        // Gán service gói học
        this.planService = planService;
        // Gán repository nhật ký callback
        this.callbackLogs = callbackLogs;
    }

    // Gắn các thuộc tính chung cho mọi trang quản lý: người dùng, cổng (portal), menu đang chọn, tiêu đề, mã CSRF
    // Trả về người dùng để Controller gọi tự kiểm tra quyền
    // [Luồng] Gọi từ: OperationSubscriptionController.list() dòng 94, OperationSubscriptionController.createForm() dòng 118, OperationSubscriptionController.create() dòng 135, OperationSubscriptionController.editForm() dòng 169, OperationSubscriptionController.update() dòng 218, OperationSubscriptionController.priceHistory() dòng 342 … (+6 nơi khác)
    public UserDTO prepare(HttpSession session, Model model, String portal, String active, String title) {
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Người dùng hiện tại cho thanh bên (fragments/billing.html)
        model.addAttribute("currentUser", user);
        // Cổng đang dùng ("operation" hoặc "admin"); fragments/billing.html dựa vào đây để hiện menu phù hợp
        model.addAttribute("portal", portal);
        // Mục menu đang sáng (vd "transactions", "revenue")
        model.addAttribute("activeMenu", active);
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", title);
        // Gọi CsrfGuard.token(): lấy/tạo mã CSRF trong session để các form POST gửi kèm
        model.addAttribute("csrfToken", CsrfGuard.token(session)); // → CsrfGuard.token() dòng 28
        // Trả người dùng cho Controller gọi
        return user;
    }

    // Nạp danh sách giao dịch theo bộ lọc và thống kê nhanh cho trang "Giao dịch Sandbox"
    // [Luồng] Gọi từ: OperationSubscriptionController.transactions() dòng 393
    public void transactions(Model model, String q, String status, Long planId,
                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, // tiếp câu lệnh của dòng trên
                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, int page) { // tiếp câu lệnh của dòng trên
        // Đổi chuỗi trạng thái trên URL thành enum PaymentStatus (hàm parseStatus bên dưới); sai thì null = không lọc
        PaymentStatus st = parseStatus(status); // → BillingPageSupport.parseStatus() dòng 169
        // Gọi PaymentService.search(): tìm giao dịch theo từ khóa, trạng thái, gói, khoảng ngày; trang page, 15 dòng/trang
        model.addAttribute("transactions", paymentService.search(q, st, planId, // → PaymentService.search() dòng 613
                // from: đầu ngày from; to: đầu ngày hôm sau (để bao gồm trọn ngày to)
                from == null ? null : from.atStartOfDay(), to == null ? null : to.plusDays(1).atStartOfDay(), page, 15));
        // Gọi PaymentService.transactionSummary(): số giao dịch thành công/thất bại/đang chờ, tổng tiền
        model.addAttribute("summary", paymentService.transactionSummary()); // → PaymentService.transactionSummary() dòng 639
        // Gọi SubscriptionPlanService.getAllForManagement(): danh sách gói cho ô lọc "Gói"
        model.addAttribute("plans", planService.getAllForManagement()); // → SubscriptionPlanService.getAllForManagement() dòng 128
        // Tất cả trạng thái giao dịch cho ô lọc "Trạng thái"
        model.addAttribute("paymentStatuses", PaymentStatus.values());
        // Giữ lại từ khóa đã nhập trên ô tìm kiếm
        model.addAttribute("q", q == null ? "" : q);
        // Giữ lại trạng thái đang lọc
        model.addAttribute("statusFilter", st == null ? "" : st.name());
        // Giữ lại gói đang lọc
        model.addAttribute("planFilter", planId);
        // Giữ lại ngày bắt đầu đang lọc
        model.addAttribute("fromFilter", from);
        // Giữ lại ngày kết thúc đang lọc
        model.addAttribute("toFilter", to);
    }

    // Nạp chi tiết 1 giao dịch và nhật ký callback VNPay của nó; trả false nếu không tìm thấy
    // [Luồng] Gọi từ: OperationSubscriptionController.transactionDetail() dòng 405
    public boolean transactionDetail(Model model, Long id) {
        // Gọi PaymentService.getTransaction(): tìm giao dịch theo id (Optional)
        var txn = paymentService.getTransaction(id); // → PaymentService.getTransaction() dòng 631
        // Không có -> báo Controller trả trang lỗi/404
        if (txn.isEmpty()) return false;
        // Dữ liệu giao dịch cho template transaction-detail.html
        model.addAttribute("txn", txn.get());
        // 20 callback mới nhất của đơn này, tra theo mã đơn txnRef (bảng dbo.payment_callback_logs)
        model.addAttribute("callbackLogs", callbackLogs.findTop20ByOrderCodeOrderByReceivedAtDesc(txn.get().txnRef())); // → PaymentCallbackLogRepository.findTop20ByOrderCodeOrderByReceivedAtDesc() dòng 13
        // Tìm thấy
        return true;
    }

    // Nạp số liệu báo cáo doanh thu theo khoảng thời gian cho trang "Doanh thu Sandbox"
    // [Luồng] Gọi từ: OperationSubscriptionController.revenue() dòng 437
    public void revenue(Model model, String range, LocalDate from, LocalDate to) {
        // Gọi RevenueService.resolveRange(): đổi lựa chọn (7 ngày, 30 ngày, tùy chọn...) thành khoảng ngày cụ thể
        RevenueService.Range r = revenueService.resolveRange(range, from, to); // → RevenueService.resolveRange() dòng 52
        // Khoảng thời gian đang xem
        model.addAttribute("range", r);
        // Gọi RevenueService.getDashboard(): tổng doanh thu, số đơn, biểu đồ theo ngày, theo gói
        model.addAttribute("dashboard", revenueService.getDashboard(r)); // → RevenueService.getDashboard() dòng 75
        // Giữ lại ngày bắt đầu đã chọn
        model.addAttribute("fromFilter", from);
        // Giữ lại ngày kết thúc đã chọn
        model.addAttribute("toFilter", to);
    }

    // Tạo và trả file Excel báo cáo doanh thu Sandbox để trình duyệt tải về
    // [Luồng] Gọi từ: OperationSubscriptionController.exportRevenue() dòng 449
    public ResponseEntity<byte[]> exportRevenue(String range, LocalDate from, LocalDate to) {
        // Gọi RevenueService.exportExcel() với khoảng thời gian đã quy đổi -> mảng byte của file .xlsx
        byte[] data = revenueService.exportExcel(revenueService.resolveRange(range, from, to)); // → RevenueService.exportExcel() dòng 130 → RevenueService.resolveRange() dòng 52
        // Trả HTTP 200
        return ResponseEntity.ok()
                // Header yêu cầu trình duyệt tải về với tên file cố định
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"bao-cao-doanh-thu-sandbox.xlsx\"")
                // Kiểu nội dung của file Excel .xlsx
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                // Nội dung file
                .body(data);
    }

    // Nạp lịch sử thay đổi giá gói (lọc theo gói nếu có) cho trang "Lịch sử giá"
    // [Luồng] Gọi từ: OperationSubscriptionController.priceHistory() dòng 344, OperationSubscriptionController.allPriceHistory() dòng 357
    public void priceHistory(Model model, Long planId, int page) {
        // Gọi SubscriptionPlanService.getPriceHistory(): đọc bảng dbo.plan_price_history, 20 dòng/trang
        model.addAttribute("history", planService.getPriceHistory(planId, page, 20)); // → SubscriptionPlanService.getPriceHistory() dòng 285
        // Danh sách gói cho ô lọc
        model.addAttribute("plans", planService.getAllForManagement()); // → SubscriptionPlanService.getAllForManagement() dòng 128
        // Giữ lại gói đang lọc
        model.addAttribute("planFilter", planId);
    }

    // Hàm phụ: đổi chuỗi thành enum PaymentStatus; rỗng hoặc sai tên thì trả null (= không lọc)
    // [Luồng] Gọi từ: BillingPageSupport.transactions() dòng 88
    private static PaymentStatus parseStatus(String status) {
        try { // bắt lỗi cho khối lệnh bên dưới
            // Rỗng -> null; ngược lại tra enum theo tên (vd "SUCCESS")
            return status == null || status.isBlank() ? null : PaymentStatus.valueOf(status);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Tên không khớp enum nào -> null
            return null;
        }
    }
}
