// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO thông báo hệ thống (tiêu đề, nội dung, nhóm nhận)
import com.hottopik.dto.AnnouncementDTO;
// DTO đơn hàng VNPay (mã đơn, khách, số tiền, trạng thái)
import com.hottopik.dto.OrderDTO;
// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Service hệ thống: audit log, ngân sách AI
import com.hottopik.service.AdminSystemService;
// Service vận hành: đơn hàng, hoàn tiền, giá gói, cấp bù VIP, đánh giá, thông báo
import com.hottopik.service.OperationService;
// Service người dùng: danh sách học viên, khóa/mở khóa, hồ sơ
import com.hottopik.service.UserService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @RequestMapping, @GetMapping, @PostMapping, @RequestParam, @RequestBody, @ResponseBody
import org.springframework.web.bind.annotation.*;

// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Ngày giờ hiện tại (tính hạn khóa)
import java.time.LocalDateTime;
// Định dạng ngày giờ thành chuỗi
import java.time.format.DateTimeFormatter;
// Map có thể thêm phần tử (JSON trả về)
import java.util.HashMap;
// Kiểu map key-value
import java.util.Map;

// Controller Cổng Operation Manager (/operation): tổng quan, khóa/mở khóa học viên, hoàn tiền đơn VIP,
// cập nhật giá gói, cấp bù VIP + Xu, kiểm duyệt đánh giá, phát thông báo, ngân sách AI, hồ sơ Operation Manager.
// Operation Manager thao tác trực tiếp (không qua Admin phê duyệt); mọi thao tác ghi audit log.
// RoleSecurityInterceptor chỉ cho Operation Manager vào /operation/**; các hàm vẫn tự kiểm tra isOperationManager()
@Controller
// Tiền tố URL chung
@RequestMapping("/operation")
public class OperationPortalController { // khai báo class OperationPortalController

    // Service người dùng
    private final UserService userService;
    // Service vận hành
    private final OperationService operationService;
    // Service audit log / ngân sách AI
    private final AdminSystemService adminSystemService;

    // Constructor: Spring truyền 3 service vào
    // [Luồng] Constructor: Spring tự tạo bean OperationPortalController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired
    public OperationPortalController(UserService userService, // constructor OperationPortalController
                                     OperationService operationService, // operationService = service vận hành
                                     AdminSystemService adminSystemService) { // adminSystemService = service admin System
        // Gán service người dùng
        this.userService = userService;
        // Gán service vận hành
        this.operationService = operationService;
        // Gán service audit log
        this.adminSystemService = adminSystemService;
    }

    // ===== TRANG TỔNG QUAN OPERATION MANAGER =====
    // URL: GET /operation (sau khi Operation Manager đăng nhập)
    // Nạp học viên, đơn hàng, giá gói, lịch sử cấp bù, đánh giá, thông báo, ngân sách AI, nhật ký, khối "Tác vụ cần xử lý"
    // Trả về view operation/dashboard.html
    @GetMapping // ← gọi từ: templates/fragments/billing.html dòng 66, templates/fragments/billing.html dòng 68, templates/fragments/billing.html dòng 70, templates/fragments/billing.html dòng 72 … (+10)
    public String dashboard(HttpSession session, Model model) { // hàm dashboard: bảng điều khiển (trả String)
        // Lấy user hiện tại từ session
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // Lấy user hiện tại từ session → AuthHelper.getLoggedInUser() dòng 16

        // Kiểm tra quyền: chỉ Operation Manager
        if (currentUser == null) {
            // Chưa đăng nhập -> về trang login
            return "redirect:/login"; // Chưa đăng nhập -> về trang login → AuthController.login() dòng 75
        }
        // Không phải Operation Manager
        if (!currentUser.isOperationManager()) {
            // Content Manager -> cổng Content
            if (currentUser.isContentManager()) {
                return "redirect:/content"; // chuyển hướng về /content → ContentPortalController.dashboard() dòng 137
            }
            // Học viên -> về trang học hôm nay
            return "redirect:/today"; // Học viên -> về trang học hôm nay → LearnerController.today() dòng 119
        }

        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Cổng Operation Manager · HOT TOPIK");

        // Danh sách học viên (khóa tạm thời / vĩnh viễn do Operation Manager thực hiện trực tiếp)
        model.addAttribute("learners", userService.getLearners()); // → UserService.getLearners() dòng 814

        // Nạp dữ liệu đơn hàng VNPay thật, bảng giá, lịch sử cấp bù, đánh giá, thông báo, ngân sách AI và nhật ký
        // Gọi OperationService.getOrders(): đơn hàng gói VIP
        java.util.List<OrderDTO> orders = operationService.getOrders(); // → OperationService.getOrders() dòng 117
        // Bảng đơn hàng
        model.addAttribute("orders", orders);
        // Bảng giá gói
        model.addAttribute("packagePrices", operationService.getPackagePrices()); // → OperationService.getPackagePrices() dòng 166
        // Lịch sử cấp bù VIP
        model.addAttribute("compensationHistory", operationService.getCompensationHistory()); // → OperationService.getCompensationHistory() dòng 210
        // Đánh giá của học viên
        model.addAttribute("reviews", operationService.getReviews()); // → OperationService.getReviews() dòng 180
        // Thông báo đã phát
        model.addAttribute("announcements", operationService.getAnnouncements()); // → OperationService.getAnnouncements() dòng 200
        // Ngân sách dịch vụ AI (AdminSystemService.getAiBudgets)
        model.addAttribute("aiBudgets", adminSystemService.getAiBudgets()); // → AdminSystemService.getAiBudgets() dòng 104
        // Nhật ký của vai trò Operation Manager
        model.addAttribute("auditLogs", adminSystemService.getAuditLogsForRole("ROLE_OPERATION_MANAGER")); // → AdminSystemService.getAuditLogsForRole() dòng 130

        // Thông số cho khối "Tác vụ cần xử lý (Urgent Tasks)"
        // Số đánh giá chưa duyệt
        long pendingReviewCount = operationService.getReviews().stream().filter(r -> !r.isApproved()).count(); // → OperationService.getReviews() dòng 180
        // Số đơn đã thanh toán
        long paidOrderCount = orders.stream().filter(o -> "PAID".equalsIgnoreCase(o.getStatus())).count();
        // Số gói có giá đề xuất
        long proposedPriceCount = operationService.getPackagePrices().stream().filter(p -> "PROPOSED".equalsIgnoreCase(p.getProposalStatus())).count(); // → OperationService.getPackagePrices() dòng 166

        // Nếu chưa có dữ liệu phát sinh thực tế -> hiển thị tối thiểu 1 tác vụ mẫu để giữ bố cục thẻ cảnh báo.
        // Số đánh giá chờ duyệt; bằng 0 thì hiển thị 1 (giá trị mặc định để khối không trống)
        model.addAttribute("pendingReviewCount", pendingReviewCount > 0 ? pendingReviewCount : 1);
        // Số đơn đã thanh toán
        model.addAttribute("paidOrderCount", paidOrderCount);
        // Số gói có giá đề xuất; bằng 0 thì hiển thị 1 (giá trị mặc định)
        model.addAttribute("proposedPriceCount", proposedPriceCount > 0 ? proposedPriceCount : 1);

        // Lấy đánh giá chưa duyệt đầu tiên để hiển thị xem nhanh trên khối tác vụ khẩn cấp (fallback mẫu nếu rỗng).
        // Đánh giá cần chú ý: đánh giá chưa duyệt đầu tiên (hoặc của "Phạm Minh Anh")
        operationService.getReviews().stream() // → OperationService.getReviews() dòng 180
                .filter(r -> !r.isApproved() || "Phạm Minh Anh".equalsIgnoreCase(r.getAuthorName())) // lọc phần tử
                .findFirst() // lấy phần tử đầu tiên
                .ifPresentOrElse( // có thì xử lý, không có thì dùng mặc định
                        // Có -> hiện tên và nội dung
                        r -> {
                            model.addAttribute("urgentReviewAuthor", r.getAuthorName()); // đưa "urgentReviewAuthor" sang view (lấy từ r.getAuthorName())
                            model.addAttribute("urgentReviewComment", r.getComment()); // đưa "urgentReviewComment" sang view (lấy từ r.getComment())
                        },
                        // Không có -> nội dung mẫu cố định
                        () -> {
                            model.addAttribute("urgentReviewAuthor", "Phạm Minh Anh"); // đưa "urgentReviewAuthor" sang view
                            model.addAttribute("urgentReviewComment", "Giao diện Bé Ssak dịu mắt, học từ vựng mỗi ngày không bị áp lực."); // đưa "urgentReviewComment" sang view
                        }
                );

        // Đơn VNPay đã thanh toán gần nhất (chưa có đơn thật thì không hiển thị dữ liệu giả)
        orders.stream()
                .filter(o -> "PAID".equalsIgnoreCase(o.getStatus())) // lọc phần tử
                .findFirst() // lấy phần tử đầu tiên
                .ifPresent(o -> { // có thì xử lý
                    // Mã đơn
                    model.addAttribute("latestPaidOrderCode", o.getOrderCode());
                    // Tên khách
                    model.addAttribute("latestPaidOrderCustomer", o.getCustomerName());
                    // Số tiền định dạng "199,000 đ"
                    model.addAttribute("latestPaidOrderAmount", String.format("%,.0f đ", o.getAmount()));
                });

        // Lấy gói VIP đang có đề xuất điều chỉnh giá đầu tiên để nhắc Operation Manager theo dõi.
        // Gói có giá đề xuất đầu tiên; không có thì hiển thị "Gói VIP 3 Tháng" (giá trị mẫu)
        operationService.getPackagePrices().stream() // → OperationService.getPackagePrices() dòng 166
                .filter(p -> "PROPOSED".equalsIgnoreCase(p.getProposalStatus())) // lọc phần tử
                .findFirst() // lấy phần tử đầu tiên
                .ifPresentOrElse( // có thì xử lý, không có thì dùng mặc định
                        p -> model.addAttribute("urgentPackageName", p.getName()), // gọi model.addAttribute()
                        () -> model.addAttribute("urgentPackageName", "Gói VIP 3 Tháng") // tiếp câu lệnh của dòng trên
                );

        // Trả về template src/main/resources/templates/operation/dashboard.html
        return "operation/dashboard"; // → templates/operation/dashboard.html
    }

    // ===== KHÓA TÀI KHOẢN HỌC VIÊN (TẠM THỜI / VĨNH VIỄN) =====
    // URL: POST /operation/users/lock (modal "Khóa tài khoản" ở tab Quản lý học viên; JS trong operation.js)
    // Tham số: userId, lockType (TEMPORARY/PERMANENT), days (7/14/30), reason (bắt buộc)
    // Khóa trực tiếp (không cần Admin duyệt): UPDATE dbo.users (status LOCKED, lock_until, lock_reason) + audit log
    // Trả JSON {success, status, lockedUntil, message...}; JS cập nhật nhãn trạng thái và hiện toast
    @PostMapping("/users/lock") // ← gọi từ: templates/operation/dashboard.html dòng 1332, templates/operation/dashboard.html dòng 1369
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> lockLearner( // hàm lockLearner: khóa học viên (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("userId") Long userId, // userId = tham số query / form
            @RequestParam("lockType") String lockType, // lockType = tham số query / form
            @RequestParam(value = "days", required = false, defaultValue = "7") Integer days, // days = tham số query / form (mặc định 7)
            @RequestParam("reason") String reason, // reason = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy user hiện tại
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // Lấy user hiện tại → AuthHelper.getLoggedInUser() dòng 16
        // Map JSON trả về
        Map<String, Object> resp = new HashMap<>(); // Map JSON trả về

        // Kiểm tra quyền Operation Manager
        if (currentUser == null || !currentUser.isOperationManager()) {
            // Thất bại
            resp.put("success", false);
            // Thông báo từ chối
            resp.put("message", "Từ chối quyền truy cập.");
            // HTTP 403
            return ResponseEntity.status(403).body(resp);
        }

        // Bắt buộc phải có lý do khi khóa học viên
        if (reason == null || reason.trim().isEmpty()) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Vui lòng nhập lý do khóa tài khoản học viên.");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }

        // Tìm học viên mục tiêu (UserService.findById)
        UserDTO target = userService.findById(userId).orElse(null); // Tìm học viên mục tiêu → UserService.findById() dòng 822
        // Không có
        if (target == null || !target.isStudent()) { // không có hoặc không phải học viên (OM chỉ quản lý học viên)
            // Thất bại
            resp.put("success", false);
            // Thông báo
            resp.put("message", "Không tìm thấy học viên tương ứng.");
            // HTTP 200 (JS đọc cờ success)
            return ResponseEntity.ok(resp);
        }

        // Email học viên (không có thì "ID #id") để ghi nhật ký
        String targetEmail = target.getEmail() != null ? target.getEmail() : ("ID #" + userId);
        // Họ tên học viên
        String targetName = target.getFullName() != null ? target.getFullName() : "Học viên";

        // Khóa vĩnh viễn
        if ("PERMANENT".equalsIgnoreCase(lockType)) {
            // Gọi UserService.lockUserPermanently(): khóa vĩnh viễn trực tiếp, không cần Admin duyệt
            boolean okPerm = userService.lockUserPermanently(userId, reason.trim()); // → UserService.lockUserPermanently() dòng 899
            // Thất bại
            if (!okPerm) {
                resp.put("success", false); // ghi khoá "success" vào resp
                resp.put("message", "Không thể khóa vĩnh viễn tài khoản " + targetEmail + ". Vui lòng thử lại."); // ghi khoá "message" vào resp
                return ResponseEntity.ok(resp); // HTTP 200 kèm dữ liệu
            }

            // Ghi audit log "Khóa vĩnh viễn"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "LOCK_LEARNER_PERMANENT", // tiếp chuỗi của dòng trên
                    "LEARNER", // tiếp chuỗi của dòng trên
                    "Khóa vĩnh viễn tài khoản " + targetEmail + " (" + targetName + "). Lý do: " + reason.trim(), // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );

            // Thành công
            resp.put("success", true);
            // Không chờ duyệt
            resp.put("pendingApproval", false);
            // Trạng thái mới
            resp.put("status", "LOCKED");
            // Thông báo
            resp.put("message", "Đã khóa vĩnh viễn tài khoản " + targetEmail + " thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } else { // trường hợp còn lại
            // Tạm khóa: có số ngày (mặc định 7), ghi rõ lý do để Admin xem trong nhật ký
            int lockDays = (days != null && days > 0) ? days : 7;
            // Gọi UserService.lockUserTemporarily(): status LOCKED, lock_until = hôm nay + lockDays
            boolean ok = userService.lockUserTemporarily(userId, lockDays, reason.trim()); // → UserService.lockUserTemporarily() dòng 855
            // Thành công
            if (ok) {
                // Thời điểm hết hạn khóa dạng dd/MM/yyyy HH:mm
                String expiryStr = LocalDateTime.now().plusDays(lockDays).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
                // Ghi audit log "Tạm khóa"
                adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                        currentUser.getFullName(), // gọi currentUser.getFullName()
                        currentUser.getRole(), // gọi currentUser.getRole()
                        "LOCK_LEARNER_TEMP", // tiếp chuỗi của dòng trên
                        "LEARNER", // tiếp chuỗi của dòng trên
                        "Tạm khóa tài khoản " + targetEmail + " trong " + lockDays + " ngày (đến " + expiryStr + "). Lý do: " + reason.trim(), // tiếp chuỗi của dòng trên
                        "127.0.0.1" // tiếp chuỗi của dòng trên
                );

                // Thành công
                resp.put("success", true);
                // Trạng thái mới
                resp.put("status", "LOCKED");
                // Hạn khóa
                resp.put("lockedUntil", expiryStr);
                // Lý do
                resp.put("lockReason", reason.trim());
                // Thông báo
                resp.put("message", "Đã tạm khóa tài khoản " + targetEmail + " trong " + lockDays + " ngày thành công!");
            } else { // trường hợp còn lại
                // Thất bại
                resp.put("success", false);
                // Thông báo lỗi
                resp.put("message", "Không thể tạm khóa học viên. Vui lòng thử lại.");
            }
            // HTTP 200
            return ResponseEntity.ok(resp);
        }
    }

    // ===== MỞ KHÓA TÀI KHOẢN HỌC VIÊN =====
    // URL: POST /operation/users/unlock?userId=... (nút "Mở khóa" trên dòng học viên)
    @PostMapping("/users/unlock") // ← gọi từ: templates/operation/dashboard.html dòng 1292
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> unlockLearner( // hàm unlockLearner: mở khóa học viên (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("userId") Long userId, // userId = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Tìm học viên
        UserDTO target = userService.findById(userId).orElse(null); // → UserService.findById() dòng 822
        // Không có
        if (target == null || !target.isStudent()) { // không có hoặc không phải học viên (OM chỉ quản lý học viên)
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Không tìm thấy học viên."); // ghi khoá "message" vào resp
            return ResponseEntity.ok(resp); // HTTP 200 kèm dữ liệu
        }

        // Gọi UserService.unlockUser(): status ACTIVE, xóa hạn khóa
        boolean ok = userService.unlockUser(userId); // → UserService.unlockUser() dòng 943
        // Thành công
        if (ok) {
            // Email học viên cho nhật ký
            String targetEmail = target.getEmail() != null ? target.getEmail() : ("ID #" + userId);
            // Ghi audit log "Mở khóa"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "UNLOCK_LEARNER", // tiếp chuỗi của dòng trên
                    "LEARNER", // tiếp chuỗi của dòng trên
                    "Mở khóa tài khoản học viên " + targetEmail, // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );
            // Thành công
            resp.put("success", true);
            // Trạng thái mới
            resp.put("status", "ACTIVE");
            // Thông báo
            resp.put("message", "Đã mở khóa tài khoản học viên " + targetEmail + " thành công!");
        } else { // trường hợp còn lại
            // Thất bại
            resp.put("success", false);
            resp.put("message", "Không thể mở khóa tài khoản."); // ghi khoá "message" vào resp
        }
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== ĐẢO TRẠNG THÁI KHÓA / MỞ KHÓA =====
    // URL: POST /operation/users/toggle-lock?userId=...
    // Đang khóa -> gọi unlockLearner(); đang hoạt động -> gọi lockLearner() tạm khóa 7 ngày với lý do mặc định
    @PostMapping("/users/toggle-lock")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleUserLock( // hàm toggleUserLock: bật/tắt người dùng khóa (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("userId") Long userId, // userId = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Tìm học viên
        UserDTO target = userService.findById(userId).orElse(null); // → UserService.findById() dòng 822
        // Đang bị khóa -> mở khóa
        if (target != null && "LOCKED".equalsIgnoreCase(target.getStatus())) {
            return unlockLearner(userId, session); // trả unlockLearner(userId, session) → OperationPortalController.unlockLearner() dòng 310
        } else { // trường hợp còn lại
            // Đang hoạt động -> tạm khóa 7 ngày
            return lockLearner(userId, "TEMPORARY", 7, "Tạm khóa bởi ban vận hành", session); // → OperationPortalController.lockLearner() dòng 186
        }
    }

    // ===== HOÀN TIỀN ĐƠN HÀNG VIP (TRỰC TIẾP) =====
    // URL: POST /operation/orders/refund (hoặc /orders/request-refund) — nút "Hoàn tiền ngay" ở tab Đơn hàng
    // Tham số: orderId, reason. Chỉ đơn PAID. Không qua Admin phê duyệt.
    // OperationService.directRefundOrder() -> UserSubscriptionService.refundOrder(): đơn chuyển REFUNDED,
    // thu hồi số ngày Premium đã cấp, ghi audit log ORDER_REFUNDED và báo cho học viên
    @PostMapping({"/orders/refund", "/orders/request-refund"}) // ← gọi từ: templates/operation/dashboard.html dòng 1421
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> refundOrder( // hàm refundOrder: đơn hoàn tiền (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("orderId") Long orderId, // orderId = tham số query / form
            @RequestParam(value = "reason", required = false) String reason, // reason = tham số query / form (không bắt buộc)
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Gọi OperationService.getOrderById(): đọc đơn
        OrderDTO order = operationService.getOrderById(orderId).orElse(null); // → OperationService.getOrderById() dòng 125
        // Không có đơn
        if (order == null) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Không tìm thấy đơn hàng."); // ghi khoá "message" vào resp
            return ResponseEntity.ok(resp); // HTTP 200 kèm dữ liệu
        }

        // Chỉ hoàn tiền đơn đã thanh toán
        if (!"PAID".equalsIgnoreCase(order.getStatus())) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Chỉ hoàn tiền được đơn hàng đã thanh toán."); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Lý do hoàn tiền; không nhập thì dùng lý do mặc định
        String refundRsn = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Khách hàng yêu cầu hoàn tiền";
        // Kết quả hoàn tiền
        boolean ok;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi OperationService.directRefundOrder(): hoàn tiền trực tiếp, ghi audit log trong service
            ok = operationService.directRefundOrder(orderId, refundRsn, currentUser); // Hoàn tiền trực tiếp, ghi audit log trong service → OperationService.directRefundOrder() dòng 240
        } catch (RuntimeException e) { // nếu gặp lỗi RuntimeException
            // Lỗi -> HTTP 400
            resp.put("success", false);
            resp.put("message", "Không thể hoàn tiền đơn hàng: " + e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
        // Thành công
        if (ok) {
            resp.put("success", true); // ghi khoá "success" vào resp
            // Không chờ duyệt
            resp.put("pendingApproval", false);
            // Trạng thái mới
            resp.put("status", "REFUNDED");
            // Thông báo
            resp.put("message", "Đã hoàn tiền đơn hàng #" + order.getOrderCode() + " thành công!");
        } else { // trường hợp còn lại
            // Thất bại
            resp.put("success", false);
            resp.put("message", "Không thể hoàn tiền đơn hàng."); // ghi khoá "message" vào resp
        }
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== CẬP NHẬT GIÁ GÓI VIP =====
    // URL: POST /operation/prices/update (hoặc /prices/propose — tên cũ); tham số packageId, newPrice|proposedPrice, reason
    @PostMapping({"/prices/update", "/prices/propose"})
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updatePrice( // hàm updatePrice: cập nhật giá (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("packageId") Long packageId, // packageId = tham số query / form
            @RequestParam(value = "newPrice", required = false) Double newPrice, // newPrice = tham số query / form (không bắt buộc)
            @RequestParam(value = "proposedPrice", required = false) Double proposedPrice, // proposedPrice = tham số query / form (không bắt buộc)
            @RequestParam(value = "reason", required = false) String reason, // reason = tham số query / form (không bắt buộc)
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Giá cuối: ưu tiên newPrice, rồi proposedPrice, không có thì 0
        double finalPrice = newPrice != null ? newPrice : (proposedPrice != null ? proposedPrice : 0);
        // Giá ≤ 0 -> HTTP 400
        if (finalPrice <= 0) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Mức giá phải lớn hơn 0đ."); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Lý do; không nhập thì mặc định
        String priceRsn = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Điều chỉnh chính sách giá gói";
        // Gọi OperationService.updatePackagePrice(): cập nhật giá gói
        boolean ok = operationService.updatePackagePrice(packageId, finalPrice, currentUser.getFullName()); // → OperationService.updatePackagePrice() dòng 249
        // Thành công
        if (ok) {
            // Ghi audit log "Cập nhật giá gói"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "UPDATE_PACKAGE_PRICE", // tiếp chuỗi của dòng trên
                    "PACKAGE_PRICE", // tiếp chuỗi của dòng trên
                    "Operation Manager cập nhật giá gói ID #" + packageId + " sang mức " + (int)finalPrice + "đ. Lý do: " + priceRsn, // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );
            // Thành công
            resp.put("success", true);
            // Không chờ duyệt
            resp.put("pendingApproval", false);
            // Thông báo
            resp.put("message", "Đã cập nhật giá mới cho gói VIP thành công!");
        } else { // trường hợp còn lại
            // Không có gói
            resp.put("success", false);
            resp.put("message", "Không tìm thấy gói học."); // ghi khoá "message" vào resp
        }
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== CẤP BÙ NGÀY VIP + XU (TRỰC TIẾP) =====
    // URL: POST /operation/vip/compensate (hoặc /vip/propose-compensation — tên cũ)
    // Tham số: userId, days (> 0), bonusCoins (≥ 0), reason (bắt buộc)
    @PostMapping({"/vip/compensate", "/vip/propose-compensation"}) // ← gọi từ: templates/operation/dashboard.html dòng 1487
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> compensateVip( // hàm compensateVip: compensate VIP (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("userId") Long userId, // userId = tham số query / form
            @RequestParam("days") int days, // days = tham số query / form
            @RequestParam(value = "bonusCoins", required = false, defaultValue = "0") int bonusCoins, // bonusCoins = tham số query / form (mặc định 0)
            @RequestParam("reason") String reason, // reason = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Số ngày ≤ 0 -> HTTP 400
        if (days <= 0) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Số ngày cấp bù/gia hạn phải lớn hơn 0."); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Thiếu lý do -> HTTP 400
        if (reason == null || reason.trim().isEmpty()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Vui lòng nhập lý do cấp bù hoặc gia hạn quyền lợi."); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Tìm học viên
        UserDTO target = userService.findById(userId).orElse(null); // → UserService.findById() dòng 822
        // Không có
        if (target == null || !target.isStudent()) { // không có hoặc không phải học viên (OM chỉ quản lý học viên)
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Không tìm thấy học viên."); // ghi khoá "message" vào resp
            return ResponseEntity.ok(resp); // HTTP 200 kèm dữ liệu
        }

        // Xu âm -> HTTP 400
        if (bonusCoins < 0) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Số Xu tặng kèm không được âm."); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Bản ghi cấp bù
        com.hottopik.dto.VipCompensationRecordDTO rec;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi OperationService.compensateVip(): cộng ngày Premium, cộng Xu (coin_transactions), lưu lịch sử cấp bù, báo học viên
            rec = operationService.compensateVip(userId, days, bonusCoins, reason.trim(), currentUser); // → OperationService.compensateVip() dòng 266
        } catch (RuntimeException e) { // nếu gặp lỗi RuntimeException
            // Lỗi -> thông báo
            resp.put("success", false);
            resp.put("message", "Không thể cấp bù quyền lợi: " + e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.ok(resp); // HTTP 200 kèm dữ liệu
        }

        // Ghi audit log "Cấp bù VIP"
        adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                currentUser.getFullName(), // gọi currentUser.getFullName()
                currentUser.getRole(), // gọi currentUser.getRole()
                "VIP_COMPENSATION", // tiếp chuỗi của dòng trên
                "LEARNER_VIP", // tiếp chuỗi của dòng trên
                "Operation Manager cấp bù " + days + " ngày VIP (" + rec.getCoinsGranted() + " Xu) cho " + target.getEmail() + ". Lý do: " + reason.trim(), // tiếp chuỗi của dòng trên
                "127.0.0.1" // tiếp chuỗi của dòng trên
        );
        // Thành công
        resp.put("success", true);
        // Không chờ duyệt
        resp.put("pendingApproval", false);
        // Id bản ghi cấp bù
        resp.put("compensationId", rec.getId());
        // Thông báo
        resp.put("message", "Đã cấp bù " + days + " ngày VIP (" + rec.getCoinsGranted() + " Xu) cho học viên " + target.getFullName() + " thành công!");
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== DUYỆT / ẨN ĐÁNH GIÁ HỌC VIÊN =====
    // URL: POST /operation/reviews/toggle-approve?reviewId=... (công tắc ở tab Đánh giá)
    // Đánh giá được duyệt mới hiện ở trang chủ (HomeController lọc APPROVED)
    @PostMapping("/reviews/toggle-approve") // ← gọi từ: templates/operation/dashboard.html dòng 1508
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleReview( // hàm toggleReview: bật/tắt đánh giá (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("reviewId") Long reviewId, // reviewId = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Gọi OperationService.toggleReviewApproval(): đảo trạng thái duyệt
        boolean ok = operationService.toggleReviewApproval(reviewId); // → OperationService.toggleReviewApproval() dòng 319
        // Thành công
        if (ok) {
            // Ghi nhật ký vận hành khi kiểm duyệt/ẩn đánh giá
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "MODERATE_REVIEW", // tiếp chuỗi của dòng trên
                    "REVIEW", // tiếp chuỗi của dòng trên
                    "Cập nhật trạng thái hiển thị của đánh giá ID #" + reviewId, // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );

            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã cập nhật hiển thị đánh giá thành công!");
        } else { // trường hợp còn lại
            // Không có đánh giá
            resp.put("success", false);
            resp.put("message", "Không tìm thấy đánh giá."); // ghi khoá "message" vào resp
        }
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== PHÁT THÔNG BÁO =====
    // URL: POST /operation/announcements/send (form ở tab Thông báo)
    // Tham số: title, content, audience (ALL hoặc nhóm), targetUserId (gửi đích danh 1 học viên)
    @PostMapping("/announcements/send") // ← gọi từ: templates/operation/dashboard.html dòng 1565
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendAnnouncement( // hàm sendAnnouncement: gửi thông báo chung (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("title") String title, // title = tham số query / form
            @RequestParam("content") String content, // content = tham số query / form
            @RequestParam(value = "audience", defaultValue = "ALL") String audience, // audience = tham số query / form (mặc định ALL)
            @RequestParam(value = "targetUserId", required = false) Long targetUserId, // targetUserId = tham số query / form (không bắt buộc)
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Kiểm tra tiêu đề và nội dung thông báo
        if (title == null || title.trim().isEmpty() || content == null || content.trim().isEmpty()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Vui lòng nhập đầy đủ tiêu đề và nội dung thông báo."); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Nếu gửi đích danh thì tìm tên/email người nhận để lưu hiển thị
        String targetUserName = null;
        // Có người nhận đích danh
        if (targetUserId != null) {
            // Tìm người nhận
            UserDTO u = userService.findById(targetUserId).orElse(null); // → UserService.findById() dòng 822
            // Có -> lấy họ tên (không có thì email)
            if (u != null) {
                targetUserName = u.getFullName() != null ? u.getFullName() : u.getEmail(); // cập nhật targetUserName
            }
        }

        // Gọi OperationService.sendAnnouncement(): tạo và phát thông báo qua NotificationService
        AnnouncementDTO ann = operationService.sendAnnouncement( // Tạo và phát thông báo qua NotificationService → OperationService.sendAnnouncement() dòng 336
                title.trim(), content.trim(), audience, targetUserId, targetUserName, currentUser.getFullName()
        );

        // Ghi audit log "Phát thông báo"
        adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                currentUser.getFullName(), // gọi currentUser.getFullName()
                currentUser.getRole(), // gọi currentUser.getRole()
                "SEND_ANNOUNCEMENT", // tiếp chuỗi của dòng trên
                "ANNOUNCEMENT", // tiếp chuỗi của dòng trên
                "Phát thông báo: \"" + title + "\" tới nhóm: " + ann.getTargetAudienceLabel() + (targetUserName != null ? " (" + targetUserName + ")" : ""), // tiếp chuỗi của dòng trên
                "127.0.0.1" // tiếp chuỗi của dòng trên
        );
        // Thành công
        resp.put("success", true);
        // Thông báo vừa tạo (JS thêm vào bảng)
        resp.put("announcement", ann);
        // Thông báo kết quả
        resp.put("message", "Đã phát thông báo thành công đến nhóm: " + ann.getTargetAudienceLabel() + "!");
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== CẬP NHẬT NGÂN SÁCH DỊCH VỤ AI =====
    // URL: POST /operation/ai-budget/update (tham số id, limit > 0 (USD), threshold 10–100 (%))
    @PostMapping("/ai-budget/update") // ← gọi từ: templates/operation/dashboard.html dòng 1609
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateAiBudget( // hàm updateAiBudget: cập nhật AI ngân sách (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("id") Long id, // id = tham số query / form
            @RequestParam("limit") double limit, // limit = tham số query / form
            @RequestParam("threshold") int threshold, // threshold = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Hạn mức ≤ 0 hoặc ngưỡng ngoài 10–100 -> HTTP 400
        if (limit <= 0 || threshold < 10 || threshold > 100) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Hạn mức phải lớn hơn 0$ và ngưỡng cảnh báo từ 10% đến 100%."); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Gọi AdminSystemService.updateAiBudget(): lưu hạn mức + ngưỡng cảnh báo
        boolean ok = adminSystemService.updateAiBudget(id, limit, threshold); // → AdminSystemService.updateAiBudget() dòng 230
        // Thành công
        if (ok) {
            // Ghi audit log "Cập nhật ngân sách AI"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "UPDATE_AI_BUDGET", // tiếp chuỗi của dòng trên
                    "AI_SERVICE", // tiếp chuỗi của dòng trên
                    "Operation Manager cập nhật ngân sách dịch vụ AI #" + id + ": Hạn mức $" + (int)limit + ", Ngưỡng " + threshold + "%", // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã cập nhật hạn mức và ngưỡng cảnh báo ngân sách AI thành công!");
        } else { // trường hợp còn lại
            // Không có dịch vụ
            resp.put("success", false);
            resp.put("message", "Không tìm thấy dịch vụ AI tương ứng."); // ghi khoá "message" vào resp
        }
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ==========================================
    // CÁC HÀM HỒ SƠ OPERATION MANAGER
    // ==========================================

    // ===== TRANG HỒ SƠ OPERATION MANAGER =====
    // URL: GET /operation/profile; kèm 8 dòng nhật ký gần nhất của vai trò Operation Manager
    @GetMapping("/profile") // ← gọi từ: templates/fragments/navbar.html dòng 221, templates/operation/dashboard.html dòng 57, templates/operation/profile.html dòng 40
    public String operationProfile(HttpSession session, Model model) { // hàm operationProfile: vận hành hồ sơ (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (currentUser == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Không phải Operation Manager -> trang Hôm nay
        if (!currentUser.isOperationManager()) {
            return "redirect:/today"; // chuyển hướng về /today → LearnerController.today() dòng 119
        }

        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Hồ sơ Quản lý Vận hành (Operation) · HOT TOPIK");
        // 8 dòng nhật ký mới nhất của vai trò ROLE_OPERATION_MANAGER
        model.addAttribute("recentLogs", adminSystemService.getAuditLogsForRole("ROLE_OPERATION_MANAGER") // → AdminSystemService.getAuditLogsForRole() dòng 130
                .stream().limit(8).collect(java.util.stream.Collectors.toList())); // tạo stream
        // Trả về template src/main/resources/templates/operation/profile.html
        return "operation/profile"; // → templates/operation/profile.html
    }

    // ===== CẬP NHẬT HỒ SƠ OPERATION MANAGER (AJAX, JSON) =====
    // URL: POST /operation/profile/update (giống AdminController.updateAdminProfile)
    @PostMapping("/profile/update") // ← gọi từ: templates/operation/profile.html dòng 369
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateOperationProfile( // hàm updateOperationProfile: cập nhật vận hành hồ sơ (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Họ tên
        String fullName = (String) payload.get("fullName");
        // Số điện thoại
        String phone = (String) payload.get("phone");
        // Ảnh đại diện
        String avatar = (String) payload.get("avatar");
        // Giới thiệu
        String bio = (String) payload.get("bio");
        // Chuyên môn
        String specialty = (String) payload.get("specialty");
        // Múi giờ
        String timezone = (String) payload.get("timezone");

        // Họ tên ngoài khoảng 2–40 ký tự -> HTTP 400
        if (fullName == null || fullName.trim().length() < 2 || fullName.trim().length() > 40) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Họ và tên phải từ 2 đến 40 ký tự!"); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Gọi UserService.updateUserProfile(): UPDATE dbo.users
        boolean ok = userService.updateUserProfile(currentUser.getId(), fullName, phone, avatar, bio, specialty, timezone); // → UserService.updateUserProfile() dòng 1052
        // Thành công
        if (ok) {
            // Cập nhật đối tượng session: họ tên
            currentUser.setFullName(fullName.trim());
            // Tên hiển thị
            currentUser.setDisplayName(fullName.trim());
            // Số điện thoại (rỗng -> null)
            if (phone != null) currentUser.setPhone(phone.trim().isEmpty() ? null : phone.trim());
            // Ảnh đại diện
            if (avatar != null) currentUser.setAvatar(avatar.trim().isEmpty() ? null : avatar.trim());
            // Giới thiệu
            if (bio != null) currentUser.setBio(bio.trim().isEmpty() ? null : bio.trim());
            // Chuyên môn
            if (specialty != null) currentUser.setSpecialty(specialty.trim().isEmpty() ? null : specialty.trim());
            // Múi giờ
            if (timezone != null) currentUser.setTimezone(timezone.trim().isEmpty() ? null : timezone.trim());

            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", currentUser);

            // Ghi audit log "Cập nhật hồ sơ"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "UPDATE_OPERATION_PROFILE", // tiếp chuỗi của dòng trên
                    "OPERATION_PROFILE", // tiếp chuỗi của dòng trên
                    "Cập nhật thông tin hồ sơ Operation Manager", // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );

            // Thành công
            resp.put("success", true);
            // Người dùng mới
            resp.put("user", currentUser);
            // Thông báo
            resp.put("message", "Đã cập nhật hồ sơ Quản lý Vận hành thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } else { // trường hợp còn lại
            // Thất bại -> HTTP 400
            resp.put("success", false);
            resp.put("message", "Không thể cập nhật hồ sơ lúc này!"); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

    // ===== XÓA SỐ ĐIỆN THOẠI / KHÔI PHỤC ẢNH ĐẠI DIỆN (AJAX) =====
    // URL: POST /operation/profile/clear-field?field=phone|avatar
    @PostMapping("/profile/clear-field") // ← gọi từ: templates/operation/profile.html dòng 396, templates/operation/profile.html dòng 436
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> clearOperationField( // hàm clearOperationField: xóa trống vận hành trường (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("field") String field, // field = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }
        // Xóa số điện thoại
        if ("phone".equalsIgnoreCase(field)) {
            // phone = "" -> service xóa
            userService.updateUserProfile(currentUser.getId(), null, "", null, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Xóa trên session
            currentUser.setPhone(null);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", currentUser);
            // Thành công
            resp.put("success", true);
            resp.put("message", "Đã xóa số điện thoại khỏi hồ sơ!"); // ghi khoá "message" vào resp
            // HTTP 200
            return ResponseEntity.ok(resp);
        // Khôi phục ảnh đại diện
        } else if ("avatar".equalsIgnoreCase(field)) {
            // Ảnh mặc định DiceBear theo email
            String defaultAvatar = "https://api.dicebear.com/7.x/bottts/svg?seed=" + currentUser.getEmail();
            // Lưu vào DB
            userService.updateUserProfile(currentUser.getId(), null, null, defaultAvatar, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Cập nhật session
            currentUser.setAvatar(defaultAvatar);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", currentUser);
            // Thành công
            resp.put("success", true);
            // Link ảnh mới
            resp.put("avatar", defaultAvatar);
            // Thông báo
            resp.put("message", "Đã khôi phục ảnh đại diện mặc định!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        }
        // Trường không hợp lệ -> HTTP 400
        resp.put("success", false);
        resp.put("message", "Trường thông tin không hợp lệ."); // ghi khoá "message" vào resp
        return ResponseEntity.badRequest().body(resp); // trả HTTP 400
    }

    // ===== ĐỔI MẬT KHẨU OPERATION MANAGER (AJAX, JSON) =====
    // URL: POST /operation/profile/change-password (body JSON {oldPassword, newPassword}); thành công ghi audit log SECURITY
    @PostMapping("/profile/change-password") // ← gọi từ: templates/operation/profile.html dòng 460
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> changeOperationPassword( // hàm changeOperationPassword: đổi vận hành mật khẩu (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Không phải Operation Manager -> HTTP 403
        if (currentUser == null || !currentUser.isOperationManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Mật khẩu hiện tại
        String oldPass = (String) payload.get("oldPassword");
        // Mật khẩu mới
        String newPass = (String) payload.get("newPassword");
        // Mật khẩu mới < 6 ký tự -> HTTP 400
        if (newPass == null || newPass.trim().length() < 6) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Mật khẩu mới phải từ 6 ký tự trở lên!"); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Gọi UserService.changePassword(): so mật khẩu cũ, đúng thì lưu mật khẩu mới đã mã hóa
        boolean ok = userService.changePassword(currentUser.getId(), oldPass, newPass); // → UserService.changePassword() dòng 1007
        // Thành công
        if (ok) {
            // Ghi audit log nhóm SECURITY
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "CHANGE_OPERATION_PASSWORD", // tiếp chuỗi của dòng trên
                    "SECURITY", // tiếp chuỗi của dòng trên
                    "Đổi mật khẩu tài khoản Operation Manager thành công", // tiếp chuỗi của dòng trên
                    "127.0.0.1" // tiếp chuỗi của dòng trên
            );
            // Thành công
            resp.put("success", true);
            resp.put("message", "Đã đổi mật khẩu Quản lý Vận hành thành công!"); // ghi khoá "message" vào resp
            // HTTP 200
            return ResponseEntity.ok(resp);
        } else { // trường hợp còn lại
            // Mật khẩu hiện tại sai -> HTTP 400
            resp.put("success", false);
            resp.put("message", "Mật khẩu hiện tại không đúng. Vui lòng thử lại!"); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }
}
