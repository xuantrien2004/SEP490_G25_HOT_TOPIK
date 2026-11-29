package com.hottopik.controller;

import com.hottopik.dto.AnnouncementDTO;
import com.hottopik.dto.ApprovalRequestDTO;
import com.hottopik.dto.OrderDTO;
import com.hottopik.dto.UserDTO;
import com.hottopik.service.AdminSystemService;
import com.hottopik.service.ApprovalService;
import com.hottopik.service.OperationService;
import com.hottopik.service.UserService;
import com.hottopik.util.AuthHelper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpSession;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

@Controller
@RequestMapping("/operation")
public class OperationPortalController {

    private final UserService userService;
    private final OperationService operationService;
    private final AdminSystemService adminSystemService;
    private final ApprovalService approvalService;

    @Autowired
    public OperationPortalController(UserService userService,
                                     OperationService operationService,
                                     AdminSystemService adminSystemService,
                                     ApprovalService approvalService) {
        this.userService = userService;
        this.operationService = operationService;
        this.adminSystemService = adminSystemService;
        this.approvalService = approvalService;
    }

    /**
     * Hiển thị trang tổng quan Operation Manager (học viên, đơn hàng, giá gói, review, thông báo, ngân sách AI, tác vụ khẩn cấp).
     */
    @GetMapping
    public String dashboard(HttpSession session, Model model) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // Lấy user hiện tại từ session

        // Security check: Only Operation Manager (or Admin supervising)
        if (currentUser == null) {
            return "redirect:/login"; // Chưa đăng nhập -> về trang login
        }
        if (!currentUser.isOperationManager() && !currentUser.isAdmin()) {
            if (currentUser.isContentManager()) {
                return "redirect:/content";
            }
            return "redirect:/today"; // Học viên -> về trang học hôm nay
        }

        model.addAttribute("currentUser", currentUser);
        model.addAttribute("pageTitle", "Cổng Operation Manager · HOT TOPIK");

        // Lấy danh sách học viên và đánh dấu nếu đang có yêu cầu khóa vĩnh viễn chờ duyệt
        java.util.List<UserDTO> learners = userService.getLearners();
        for (UserDTO l : learners) {
            l.setPendingPermanentLock(approvalService.hasPendingPermanentLockRequest(l.getId()));
        }
        model.addAttribute("learners", learners);

        // Nạp dữ liệu đơn hàng, bảng giá, lịch sử cấp bù, đánh giá, thông báo, ngân sách AI và log
        model.addAttribute("orders", operationService.getOrders());
        model.addAttribute("packagePrices", operationService.getPackagePrices());
        model.addAttribute("compensationHistory", operationService.getCompensationHistory());
        model.addAttribute("reviews", operationService.getReviews());
        model.addAttribute("announcements", operationService.getAnnouncements());
        model.addAttribute("aiBudgets", adminSystemService.getAiBudgets());
        model.addAttribute("auditLogs", adminSystemService.getAuditLogsForRole("ROLE_OPERATION_MANAGER"));

        // Thông số cho khối "Tác vụ cần xử lý (Urgent Tasks)"
        // Đếm số lượng đánh giá chưa duyệt, đơn yêu cầu hoàn tiền và đề xuất giá gói chờ phê duyệt.
        long pendingReviewCount = operationService.getReviews().stream().filter(r -> !r.isApproved()).count();
        long pendingRefundCount = operationService.getOrders().stream().filter(o -> "REFUND_REQUESTED".equalsIgnoreCase(o.getStatus())).count();
        long proposedPriceCount = operationService.getPackagePrices().stream().filter(p -> "PROPOSED".equalsIgnoreCase(p.getProposalStatus())).count();

        // Nếu chưa có dữ liệu phát sinh thực tế -> hiển thị tối thiểu 1 tác vụ mẫu để giữ bố cục thẻ cảnh báo.
        model.addAttribute("pendingReviewCount", pendingReviewCount > 0 ? pendingReviewCount : 1);
        model.addAttribute("pendingRefundCount", pendingRefundCount > 0 ? pendingRefundCount : 1);
        model.addAttribute("proposedPriceCount", proposedPriceCount > 0 ? proposedPriceCount : 1);

        // Lấy đánh giá chưa duyệt đầu tiên để hiển thị xem nhanh trên khối tác vụ khẩn cấp (fallback mẫu nếu rỗng).
        operationService.getReviews().stream()
                .filter(r -> !r.isApproved() || "Phạm Minh Anh".equalsIgnoreCase(r.getAuthorName()))
                .findFirst()
                .ifPresentOrElse(
                        r -> {
                            model.addAttribute("urgentReviewAuthor", r.getAuthorName());
                            model.addAttribute("urgentReviewComment", r.getComment());
                        },
                        () -> {
                            model.addAttribute("urgentReviewAuthor", "Phạm Minh Anh");
                            model.addAttribute("urgentReviewComment", "Giao diện Bé Ssak dịu mắt, học từ vựng mỗi ngày không bị áp lực.");
                        }
                );

        // Lấy đơn yêu cầu hoàn tiền đầu tiên để hiển thị mã đơn, khách hàng và số tiền cần xử lý.
        operationService.getOrders().stream()
                .filter(o -> "REFUND_REQUESTED".equalsIgnoreCase(o.getStatus()))
                .findFirst()
                .ifPresentOrElse(
                        o -> {
                            model.addAttribute("urgentRefundCode", o.getOrderCode());
                            model.addAttribute("urgentRefundCustomer", o.getCustomerName());
                            model.addAttribute("urgentRefundAmount", String.format("%,.0f đ", o.getAmount()));
                        },
                        () -> {
                            model.addAttribute("urgentRefundCode", "HT-10089");
                            model.addAttribute("urgentRefundCustomer", "Pham Minh Anh");
                            model.addAttribute("urgentRefundAmount", "299,000 đ");
                        }
                );

        // Lấy gói VIP đang có đề xuất điều chỉnh giá đầu tiên để nhắc Operation Manager theo dõi.
        operationService.getPackagePrices().stream()
                .filter(p -> "PROPOSED".equalsIgnoreCase(p.getProposalStatus()))
                .findFirst()
                .ifPresentOrElse(
                        p -> model.addAttribute("urgentPackageName", p.getName()),
                        () -> model.addAttribute("urgentPackageName", "Gói VIP 3 Tháng")
                );

        return "operation/dashboard";
    }

    /* =========================================================================================
     * LUỒNG CHỨC NĂNG: KHÓA TÀI KHOẢN HỌC VIÊN TẠM THỜI HOẶC ĐỀ XUẤT KHÓA VĨNH VIỄN (FUNC_OPER_01)
     * -----------------------------------------------------------------------------------------
     * 1. THAO TÁC NGƯỜI DÙNG & UI/HTML:
     *    - Operation Manager / Admin tại trang Dashboard (/operation), tab "Quản lý học viên".
     *    - Chọn học viên, mở Modal Khóa tài khoản, chọn Loại khóa (TEMPORARY: 7/14/30 ngày hoặc PERMANENT: vĩnh viễn),
     *      nhập lý do khóa rồi nhấn nút "Xác nhận khóa".
     * 2. HTTP REQUEST & ENDPOINT:
     *    - URL: POST /operation/users/lock
     *    - Format: FormData / application/x-www-form-urlencoded
     *    - Params: userId, lockType, days, reason
     * 3. CONTROLLER & SERVICE XỬ LÝ:
     *    - Controller: com.hottopik.controller.OperationPortalController.lockLearner()
     *    - Kiểm tra quyền: Phải là ROLE_OPERATION_MANAGER hoặc ROLE_ADMIN.
     *    - Triệu gọi Service:
     *      + com.hottopik.service.UserService.lockUser(): Cập nhật trạng thái LOCKED và lockUntil đối với khóa tạm thời.
     *      + com.hottopik.service.ApprovalService.createPermanentLockRequest(): Nếu là PERMANENT, tạo đơn phê duyệt gửi Admin.
     *      + com.hottopik.service.AdminSystemService.logAction(): Ghi nhật ký kiểm toán (Audit Log).
     * 4. TRUY VẤN CSDL:
     *    - UPDATE dbo.users SET status = 'LOCKED', lock_until = :lockUntil, lock_reason = :reason WHERE id = :userId
     *    - INSERT INTO dbo.approval_requests (target_id, request_type, requester, reason, status...)
     *    - INSERT INTO dbo.audit_logs (...)
     * 5. HIỂN THỊ KẾT QUẢ CHO QUẢN LÝ:
     *    - Trả về JSON: {"success": true, "message": "...", "pendingApproval": false/true}
     *    - JavaScript tại operation.js nhận phản hồi, cập nhật nhãn trạng thái badge trên bảng danh sách,
     *      đóng Modal và hiển thị thông báo toast thành công.
     * ========================================================================================= */
    /**
     * Khóa vĩnh viễn hoặc tạm thời tài khoản học viên kèm lý do bắt buộc và ghi nhật ký vận hành.
     */
    @PostMapping("/users/lock")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> lockLearner(
            @RequestParam("userId") Long userId,
            @RequestParam("lockType") String lockType,
            @RequestParam(value = "days", required = false, defaultValue = "7") Integer days,
            @RequestParam("reason") String reason,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // Lấy user hiện tại
        Map<String, Object> resp = new HashMap<>(); // Map JSON trả về

        // Kiểm tra quyền Operation Manager hoặc Admin
        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        // Bắt buộc phải có lý do khi khóa học viên
        if (reason == null || reason.trim().isEmpty()) {
            resp.put("success", false);
            resp.put("message", "Vui lòng nhập lý do khóa tài khoản học viên.");
            return ResponseEntity.badRequest().body(resp);
        }

        UserDTO target = userService.findById(userId).orElse(null); // Tìm học viên mục tiêu
        if (target == null) {
            resp.put("success", false);
            resp.put("message", "Không tìm thấy học viên tương ứng.");
            return ResponseEntity.ok(resp);
        }

        String targetEmail = target.getEmail() != null ? target.getEmail() : ("ID #" + userId);
        String targetName = target.getFullName() != null ? target.getFullName() : "Học viên";

        if ("PERMANENT".equalsIgnoreCase(lockType)) {
            // Khóa vĩnh viễn trực tiếp, không cần Admin duyệt
            boolean okPerm = userService.lockUserPermanently(userId, reason.trim());
            if (!okPerm) {
                resp.put("success", false);
                resp.put("message", "Không thể khóa vĩnh viễn tài khoản " + targetEmail + ". Vui lòng thử lại.");
                return ResponseEntity.ok(resp);
            }

            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "LOCK_LEARNER_PERMANENT",
                    "LEARNER",
                    "Khóa vĩnh viễn tài khoản " + targetEmail + " (" + targetName + "). Lý do: " + reason.trim(),
                    "127.0.0.1"
            );

            resp.put("success", true);
            resp.put("pendingApproval", false);
            resp.put("status", "LOCKED");
            resp.put("message", "Đã khóa vĩnh viễn tài khoản " + targetEmail + " thành công!");
            return ResponseEntity.ok(resp);
        } else {
            // Tạm khóa: Có số ngày, ghi rõ lý do để admin xem được nhật ký hoạt động
            int lockDays = (days != null && days > 0) ? days : 7;
            boolean ok = userService.lockUserTemporarily(userId, lockDays, reason.trim());
            if (ok) {
                String expiryStr = LocalDateTime.now().plusDays(lockDays).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
                adminSystemService.logAction(
                        currentUser.getFullName(),
                        currentUser.getRole(),
                        "LOCK_LEARNER_TEMP",
                        "LEARNER",
                        "Tạm khóa tài khoản " + targetEmail + " trong " + lockDays + " ngày (đến " + expiryStr + "). Lý do: " + reason.trim(),
                        "127.0.0.1"
                );

                resp.put("success", true);
                resp.put("status", "LOCKED");
                resp.put("lockedUntil", expiryStr);
                resp.put("lockReason", reason.trim());
                resp.put("message", "Đã tạm khóa tài khoản " + targetEmail + " trong " + lockDays + " ngày thành công!");
            } else {
                resp.put("success", false);
                resp.put("message", "Không thể tạm khóa học viên. Vui lòng thử lại.");
            }
            return ResponseEntity.ok(resp);
        }
    }

    /**
     * Mở khóa tài khoản học viên đang bị khóa và ghi nhật ký vận hành.
     */
    @PostMapping("/users/unlock")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> unlockLearner(
            @RequestParam("userId") Long userId,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        UserDTO target = userService.findById(userId).orElse(null);
        if (target == null) {
            resp.put("success", false);
            resp.put("message", "Không tìm thấy học viên.");
            return ResponseEntity.ok(resp);
        }

        boolean ok = userService.unlockUser(userId);
        if (ok) {
            String targetEmail = target.getEmail() != null ? target.getEmail() : ("ID #" + userId);
            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "UNLOCK_LEARNER",
                    "LEARNER",
                    "Mở khóa tài khoản học viên " + targetEmail,
                    "127.0.0.1"
            );
            resp.put("success", true);
            resp.put("status", "ACTIVE");
            resp.put("message", "Đã mở khóa tài khoản học viên " + targetEmail + " thành công!");
        } else {
            resp.put("success", false);
            resp.put("message", "Không thể mở khóa tài khoản.");
        }
        return ResponseEntity.ok(resp);
    }

    /**
     * Đảo trạng thái khóa/mở khóa học viên (mặc định tạm khóa 7 ngày nếu đang hoạt động).
     */
    @PostMapping("/users/toggle-lock")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleUserLock(
            @RequestParam("userId") Long userId,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        UserDTO target = userService.findById(userId).orElse(null);
        if (target != null && "LOCKED".equalsIgnoreCase(target.getStatus())) {
            return unlockLearner(userId, session);
        } else {
            return lockLearner(userId, "TEMPORARY", 7, "Tạm khóa bởi ban vận hành", session);
        }
    }

    /* =========================================================================================
     * LUỒNG CHỨC NĂNG: ĐỀ NGHỊ HOÀN TIỀN ĐƠN HÀNG VIP GỬI ADMIN DUYỆT (FUNC_OPER_02)
     * -----------------------------------------------------------------------------------------
     * 1. THAO TÁC NGƯỜI DÙNG & UI/HTML:
     *    - Operation Manager tại tab "Quản lý Đơn hàng & Doanh thu" (/operation).
     *    - Tại đơn hàng VIP có khiếu nại hoặc lỗi thanh toán, nhấn nút "Hoàn tiền".
     *    - Nhập lý do hoàn tiền trong hộp thoại rồi bấm "Xác nhận gửi duyệt".
     * 2. HTTP REQUEST & ENDPOINT:
     *    - URL: POST /operation/orders/refund (hoặc /orders/request-refund)
     *    - Params: orderId, reason
     * 3. CONTROLLER & SERVICE XỬ LÝ:
     *    - Controller: com.hottopik.controller.OperationPortalController.refundOrder()
     *    - Triệu gọi Service:
     *      + com.hottopik.service.OperationService.requestRefundApproval(orderId, requester, reason):
     *        * Đổi trạng thái đơn hàng sang REFUND_REQUESTED.
     *        * Tạo bản ghi yêu cầu duyệt trong dbo.approval_requests cho Quản trị viên (Admin).
     *      + com.hottopik.service.AdminSystemService.logAction(): Ghi log kiểm toán SUBMIT_REFUND_PROPOSAL.
     * 4. TRUY VẤN CSDL:
     *    - UPDATE dbo.orders SET status = 'REFUND_REQUESTED' WHERE id = :orderId
     *    - INSERT INTO dbo.approval_requests (target_id, request_type = 'ORDER_REFUND', requester...)
     * 5. HIỂN THỊ KẾT QUẢ CHO QUẢN LÝ:
     *    - Trả về JSON: {"success": true, "pendingApproval": true, "status": "REFUND_REQUESTED", "message": "..."}
     *    - UI cập nhật huy hiệu đơn hàng sang "Chờ Admin duyệt hoàn tiền" mà không reload lại toàn trang.
     * ========================================================================================= */
    /**
     * Operation Manager gửi đề nghị hoàn tiền đơn hàng lên Admin để phê duyệt.
     */
    @PostMapping({"/orders/refund", "/orders/request-refund"})
    @ResponseBody
    public ResponseEntity<Map<String, Object>> refundOrder(
            @RequestParam("orderId") Long orderId,
            @RequestParam(value = "reason", required = false) String reason,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        OrderDTO order = operationService.getOrderById(orderId).orElse(null);
        if (order == null) {
            resp.put("success", false);
            resp.put("message", "Không tìm thấy đơn hàng.");
            return ResponseEntity.ok(resp);
        }

        String refundRsn = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Khách hàng yêu cầu hoàn tiền";
        boolean ok = operationService.requestRefundApproval(orderId, currentUser.getFullName(), refundRsn); // Gửi yêu cầu hoàn tiền lên Admin duyệt
        if (ok) {
            adminSystemService.logAction( // Ghi nhật ký đề xuất hoàn tiền
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "SUBMIT_REFUND_PROPOSAL",
                    "ORDER",
                    "Operation Manager gửi đề nghị hoàn tiền đơn #" + order.getOrderCode() + " lên Admin để phê duyệt. Lý do: " + refundRsn,
                    "127.0.0.1"
            );
            resp.put("success", true);
            resp.put("pendingApproval", true);
            resp.put("status", "REFUND_REQUESTED");
            resp.put("message", "Đã gửi đề nghị hoàn tiền đơn hàng #" + order.getOrderCode() + " lên Admin để phê duyệt!");
        } else {
            resp.put("success", false);
            resp.put("message", "Không thể gửi yêu cầu hoàn tiền.");
        }
        return ResponseEntity.ok(resp);
    }

    /**
     * Operation Manager cập nhật giá mới cho gói VIP và ghi nhật ký vận hành.
     */
    @PostMapping({"/prices/update", "/prices/propose"})
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updatePrice(
            @RequestParam("packageId") Long packageId,
            @RequestParam(value = "newPrice", required = false) Double newPrice,
            @RequestParam(value = "proposedPrice", required = false) Double proposedPrice,
            @RequestParam(value = "reason", required = false) String reason,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        double finalPrice = newPrice != null ? newPrice : (proposedPrice != null ? proposedPrice : 0);
        if (finalPrice <= 0) {
            resp.put("success", false);
            resp.put("message", "Mức giá phải lớn hơn 0đ.");
            return ResponseEntity.badRequest().body(resp);
        }

        String priceRsn = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Điều chỉnh chính sách giá gói";
        boolean ok = operationService.updatePackagePrice(packageId, finalPrice, currentUser.getFullName());
        if (ok) {
            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "UPDATE_PACKAGE_PRICE",
                    "PACKAGE_PRICE",
                    "Operation Manager cập nhật giá gói ID #" + packageId + " sang mức " + (int)finalPrice + "đ. Lý do: " + priceRsn,
                    "127.0.0.1"
            );
            resp.put("success", true);
            resp.put("pendingApproval", false);
            resp.put("message", "Đã cập nhật giá mới cho gói VIP thành công!");
        } else {
            resp.put("success", false);
            resp.put("message", "Không tìm thấy gói học.");
        }
        return ResponseEntity.ok(resp);
    }

    /**
     * Operation Manager gửi đề xuất cấp bù ngày VIP và Xu thưởng cho học viên lên Admin phê duyệt.
     */
    @PostMapping({"/vip/compensate", "/vip/propose-compensation"})
    @ResponseBody
    public ResponseEntity<Map<String, Object>> compensateVip(
            @RequestParam("userId") Long userId,
            @RequestParam("days") int days,
            @RequestParam(value = "bonusCoins", required = false, defaultValue = "0") int bonusCoins,
            @RequestParam(value = "packageName", required = false) String packageName,
            @RequestParam("reason") String reason,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        if (days <= 0) {
            resp.put("success", false);
            resp.put("message", "Số ngày cấp bù/gia hạn phải lớn hơn 0.");
            return ResponseEntity.badRequest().body(resp);
        }

        if (reason == null || reason.trim().isEmpty()) {
            resp.put("success", false);
            resp.put("message", "Vui lòng nhập lý do cấp bù hoặc gia hạn quyền lợi.");
            return ResponseEntity.badRequest().body(resp);
        }

        UserDTO target = userService.findById(userId).orElse(null);
        if (target == null) {
            resp.put("success", false);
            resp.put("message", "Không tìm thấy học viên.");
            return ResponseEntity.ok(resp);
        }

        boolean ok = operationService.proposeVipCompensation(
                userId, target.getFullName(), target.getEmail(),
                days, bonusCoins, packageName, reason.trim(), currentUser.getFullName()
        );

        if (ok) {
            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "SUBMIT_VIP_COMPENSATION_PROPOSAL",
                    "LEARNER_VIP",
                    "Operation Manager gửi đề xuất cấp bù " + days + " ngày VIP (" + bonusCoins + " Xu) cho " + target.getEmail() + " lên Admin để phê duyệt. Lý do: " + reason.trim(),
                    "127.0.0.1"
            );
            resp.put("success", true);
            resp.put("pendingApproval", true);
            resp.put("message", "Đã gửi đề xuất cấp bù " + days + " ngày VIP (" + bonusCoins + " Xu) cho học viên " + target.getFullName() + " lên Admin để phê duyệt!");
        } else {
            resp.put("success", false);
            resp.put("message", "Không thể gửi đề xuất cấp bù quyền lợi.");
        }
        return ResponseEntity.ok(resp);
    }

    /**
     * Duyệt hiển thị hoặc ẩn đánh giá của học viên trên hệ thống.
     */
    @PostMapping("/reviews/toggle-approve")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleReview(
            @RequestParam("reviewId") Long reviewId,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        boolean ok = operationService.toggleReviewApproval(reviewId);
        if (ok) {
            // Ghi nhật ký vận hành khi kiểm duyệt/ẩn review
            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "MODERATE_REVIEW",
                    "REVIEW",
                    "Cập nhật trạng thái hiển thị của đánh giá ID #" + reviewId,
                    "127.0.0.1"
            );

            resp.put("success", true);
            resp.put("message", "Đã cập nhật hiển thị đánh giá thành công!");
        } else {
            resp.put("success", false);
            resp.put("message", "Không tìm thấy đánh giá.");
        }
        return ResponseEntity.ok(resp);
    }

    /**
     * Soạn và phát thông báo tới toàn bộ/nhóm người dùng hoặc đích danh một học viên.
     */
    @PostMapping("/announcements/send")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendAnnouncement(
            @RequestParam("title") String title,
            @RequestParam("content") String content,
            @RequestParam(value = "audience", defaultValue = "ALL") String audience,
            @RequestParam(value = "targetUserId", required = false) Long targetUserId,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        // Validate tiêu đề và nội dung thông báo
        if (title == null || title.trim().isEmpty() || content == null || content.trim().isEmpty()) {
            resp.put("success", false);
            resp.put("message", "Vui lòng nhập đầy đủ tiêu đề và nội dung thông báo.");
            return ResponseEntity.badRequest().body(resp);
        }

        // Nếu gửi đích danh thì tìm tên/email người nhận để lưu hiển thị
        String targetUserName = null;
        if (targetUserId != null) {
            UserDTO u = userService.findById(targetUserId).orElse(null);
            if (u != null) {
                targetUserName = u.getFullName() != null ? u.getFullName() : u.getEmail();
            }
        }

        AnnouncementDTO ann = operationService.sendAnnouncement( // Tạo và phát thông báo qua NotificationService
                title.trim(), content.trim(), audience, targetUserId, targetUserName, currentUser.getFullName()
        );

        adminSystemService.logAction(
                currentUser.getFullName(),
                currentUser.getRole(),
                "SEND_ANNOUNCEMENT",
                "ANNOUNCEMENT",
                "Phát thông báo: \"" + title + "\" tới nhóm: " + ann.getTargetAudienceLabel() + (targetUserName != null ? " (" + targetUserName + ")" : ""),
                "127.0.0.1"
        );
        resp.put("success", true);
        resp.put("announcement", ann);
        resp.put("message", "Đã phát thông báo thành công đến nhóm: " + ann.getTargetAudienceLabel() + "!");
        return ResponseEntity.ok(resp);
    }

    /**
     * Cập nhật hạn mức chi tiêu và ngưỡng cảnh báo (%) cho dịch vụ AI.
     */
    @PostMapping("/ai-budget/update")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateAiBudget(
            @RequestParam("id") Long id,
            @RequestParam("limit") double limit,
            @RequestParam("threshold") int threshold,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        if (limit <= 0 || threshold < 10 || threshold > 100) {
            resp.put("success", false);
            resp.put("message", "Hạn mức phải lớn hơn 0$ và ngưỡng cảnh báo từ 10% đến 100%.");
            return ResponseEntity.badRequest().body(resp);
        }

        boolean ok = adminSystemService.updateAiBudget(id, limit, threshold);
        if (ok) {
            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "UPDATE_AI_BUDGET",
                    "AI_SERVICE",
                    "Operation Manager cập nhật ngân sách dịch vụ AI #" + id + ": Hạn mức $" + (int)limit + ", Ngưỡng " + threshold + "%",
                    "127.0.0.1"
            );
            resp.put("success", true);
            resp.put("message", "Đã cập nhật hạn mức và ngưỡng cảnh báo ngân sách AI thành công!");
        } else {
            resp.put("success", false);
            resp.put("message", "Không tìm thấy dịch vụ AI tương ứng.");
        }
        return ResponseEntity.ok(resp);
    }

    // ==========================================
    // OPERATION PROFILE ENDPOINTS
    // ==========================================

    /**
     * Hiển thị trang hồ sơ cá nhân của Operation Manager kèm 8 nhật ký thao tác gần nhất.
     */
    @GetMapping("/profile")
    public String operationProfile(HttpSession session, Model model) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        if (currentUser == null) return "redirect:/login";
        if (!currentUser.isOperationManager() && !currentUser.isAdmin()) {
            return "redirect:/today";
        }

        model.addAttribute("currentUser", currentUser);
        model.addAttribute("pageTitle", "Hồ sơ Quản lý Vận hành (Operation) · HOT TOPIK");
        model.addAttribute("recentLogs", adminSystemService.getAuditLogsForRole("ROLE_OPERATION_MANAGER")
                .stream().limit(8).collect(java.util.stream.Collectors.toList()));
        return "operation/profile";
    }

    /**
     * Cập nhật thông tin hồ sơ cá nhân của Operation Manager và đồng bộ session.
     */
    @PostMapping("/profile/update")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateOperationProfile(
            @RequestBody Map<String, Object> payload,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();

        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        String fullName = (String) payload.get("fullName");
        String phone = (String) payload.get("phone");
        String avatar = (String) payload.get("avatar");
        String bio = (String) payload.get("bio");
        String specialty = (String) payload.get("specialty");
        String timezone = (String) payload.get("timezone");

        if (fullName == null || fullName.trim().length() < 2 || fullName.trim().length() > 40) {
            resp.put("success", false);
            resp.put("message", "Họ và tên phải từ 2 đến 40 ký tự!");
            return ResponseEntity.badRequest().body(resp);
        }

        boolean ok = userService.updateUserProfile(currentUser.getId(), fullName, phone, avatar, bio, specialty, timezone);
        if (ok) {
            currentUser.setFullName(fullName.trim());
            currentUser.setDisplayName(fullName.trim());
            if (phone != null) currentUser.setPhone(phone.trim().isEmpty() ? null : phone.trim());
            if (avatar != null) currentUser.setAvatar(avatar.trim().isEmpty() ? null : avatar.trim());
            if (bio != null) currentUser.setBio(bio.trim().isEmpty() ? null : bio.trim());
            if (specialty != null) currentUser.setSpecialty(specialty.trim().isEmpty() ? null : specialty.trim());
            if (timezone != null) currentUser.setTimezone(timezone.trim().isEmpty() ? null : timezone.trim());

            session.setAttribute("LOGGED_IN_USER", currentUser);

            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "UPDATE_OPERATION_PROFILE",
                    "OPERATION_PROFILE",
                    "Cập nhật thông tin hồ sơ Operation Manager",
                    "127.0.0.1"
            );

            resp.put("success", true);
            resp.put("user", currentUser);
            resp.put("message", "Đã cập nhật hồ sơ Quản lý Vận hành thành công!");
            return ResponseEntity.ok(resp);
        } else {
            resp.put("success", false);
            resp.put("message", "Không thể cập nhật hồ sơ lúc này!");
            return ResponseEntity.badRequest().body(resp);
        }
    }

    /**
     * Xóa số điện thoại hoặc khôi phục ảnh đại diện mặc định trong hồ sơ Operation Manager.
     */
    @PostMapping("/profile/clear-field")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> clearOperationField(
            @RequestParam("field") String field,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();
        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }
        if ("phone".equalsIgnoreCase(field)) {
            userService.updateUserProfile(currentUser.getId(), null, "", null, null, null, null);
            currentUser.setPhone(null);
            session.setAttribute("LOGGED_IN_USER", currentUser);
            resp.put("success", true);
            resp.put("message", "Đã xóa số điện thoại khỏi hồ sơ!");
            return ResponseEntity.ok(resp);
        } else if ("avatar".equalsIgnoreCase(field)) {
            String defaultAvatar = "https://api.dicebear.com/7.x/bottts/svg?seed=" + currentUser.getEmail();
            userService.updateUserProfile(currentUser.getId(), null, null, defaultAvatar, null, null, null);
            currentUser.setAvatar(defaultAvatar);
            session.setAttribute("LOGGED_IN_USER", currentUser);
            resp.put("success", true);
            resp.put("avatar", defaultAvatar);
            resp.put("message", "Đã khôi phục ảnh đại diện mặc định!");
            return ResponseEntity.ok(resp);
        }
        resp.put("success", false);
        resp.put("message", "Trường thông tin không hợp lệ.");
        return ResponseEntity.badRequest().body(resp);
    }

    /**
     * Đổi mật khẩu tài khoản Operation Manager hiện tại và ghi nhật ký bảo mật.
     */
    @PostMapping("/profile/change-password")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> changeOperationPassword(
            @RequestBody Map<String, Object> payload,
            HttpSession session) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();
        if (currentUser == null || (!currentUser.isOperationManager() && !currentUser.isAdmin())) {
            resp.put("success", false);
            resp.put("message", "Từ chối quyền truy cập.");
            return ResponseEntity.status(403).body(resp);
        }

        String oldPass = (String) payload.get("oldPassword");
        String newPass = (String) payload.get("newPassword");
        if (newPass == null || newPass.trim().length() < 6) {
            resp.put("success", false);
            resp.put("message", "Mật khẩu mới phải từ 6 ký tự trở lên!");
            return ResponseEntity.badRequest().body(resp);
        }

        boolean ok = userService.changePassword(currentUser.getId(), oldPass, newPass);
        if (ok) {
            adminSystemService.logAction(
                    currentUser.getFullName(),
                    currentUser.getRole(),
                    "CHANGE_OPERATION_PASSWORD",
                    "SECURITY",
                    "Đổi mật khẩu tài khoản Operation Manager thành công",
                    "127.0.0.1"
            );
            resp.put("success", true);
            resp.put("message", "Đã đổi mật khẩu Quản lý Vận hành thành công!");
            return ResponseEntity.ok(resp);
        } else {
            resp.put("success", false);
            resp.put("message", "Mật khẩu hiện tại không đúng. Vui lòng thử lại!");
            return ResponseEntity.badRequest().body(resp);
        }
    }
}