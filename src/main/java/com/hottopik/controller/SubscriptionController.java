// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// DTO trạng thái thanh toán của 1 đơn (hiển thị ở trang kết quả)
import com.hottopik.dto.subscription.PaymentStatusDTO;
// DTO 1 gói học (tên, giá, thời hạn, quyền lợi, cờ Premium)
import com.hottopik.dto.subscription.SubscriptionPlanDTO;
// Enum trạng thái đơn hàng (PENDING, PAID, CANCELLED, EXPIRED...)
import com.hottopik.entity.subscription.OrderStatus;
// Entity đơn hàng mua gói (bảng dbo.subscription_orders)
import com.hottopik.entity.subscription.SubscriptionOrder;
// SubscriptionPlanService, SubscriptionOrderService, PaymentService, UserSubscriptionService, PaymentGateway,
// BillingActor, PriceChangedException...
import com.hottopik.service.subscription.*;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Tiện ích mã chống giả mạo request (CSRF)
import com.hottopik.util.CsrfGuard;
// Request HTTP (lấy IP người dùng gửi cho VNPay)
import jakarta.servlet.http.HttpServletRequest;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Lombok tạo biến log (không dùng trực tiếp trong file)
import lombok.extern.slf4j.Slf4j;
// Ngoại lệ vi phạm ràng buộc DB (vd tạo trùng đơn đang chờ do bấm nhiều lần)
import org.springframework.dao.DataIntegrityViolationException;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @GetMapping, @PostMapping, @RequestMapping, @ModelAttribute, @PathVariable, @RequestParam
import org.springframework.web.bind.annotation.*;
// Gửi thông báo flash sang trang sau redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Ngoại lệ "không tìm thấy" do các service ném ra
import java.util.NoSuchElementException;
// Kiểu "có thể rỗng"
import java.util.Optional;

// Controller trang gói học của học viên: bảng giá, checkout, chuyển sang VNPay Sandbox, kết quả, gói của tôi, lịch sử giao dịch.
// Người dùng hiện tại luôn lấy từ session; KHÔNG nhận userId hay giá tiền từ frontend để tính tiền
// Lombok tạo logger
@Slf4j
// Spring đăng ký lớp này là Controller
@Controller
// Mọi URL trong lớp này bắt đầu bằng /subscription
@RequestMapping("/subscription")
public class SubscriptionController { // khai báo class SubscriptionController

    // Service gói học (bảng giá, chi tiết gói, danh sách quyền lợi)
    private final SubscriptionPlanService planService;
    // Service đơn hàng (tạo đơn, tìm đơn của người dùng, các lần thanh toán)
    private final SubscriptionOrderService orderService;
    // Service thanh toán (tạo URL VNPay, hủy đơn, trạng thái thanh toán)
    private final PaymentService paymentService;
    // Service gói đang dùng của người học (gói hiện tại, lịch sử kích hoạt)
    private final UserSubscriptionService userSubscriptionService;
    // Cổng thanh toán (VNPay): kiểm tra đã cấu hình khóa bí mật chưa
    private final PaymentGateway gateway;

    // Constructor: Spring truyền các service vào
    public SubscriptionController(SubscriptionPlanService planService, SubscriptionOrderService orderService,
                                  PaymentService paymentService, UserSubscriptionService userSubscriptionService, // paymentService = service thanh toán; userSubscriptionService = service người dùng gói học
                                  PaymentGateway gateway) { // gateway = gateway
        // Gán service gói học
        this.planService = planService;
        // Gán service đơn hàng
        this.orderService = orderService;
        // Gán service thanh toán
        this.paymentService = paymentService;
        // Gán service gói đang dùng
        this.userSubscriptionService = userSubscriptionService;
        // Gán cổng thanh toán
        this.gateway = gateway;
    }

    // Hàm @ModelAttribute: Spring tự chạy TRƯỚC mọi hàm xử lý trong Controller này
    // Thêm mã CSRF, mục menu đang chọn và người dùng hiện tại cho mọi trang gói học
    @ModelAttribute
    public void common(HttpSession session, Model model) { // hàm common: common
        // Gọi CsrfGuard.token(): lấy/tạo mã CSRF; các form POST trong subscription/*.html gửi kèm mã này
        model.addAttribute("csrfToken", CsrfGuard.token(session));
        // Mục "VIP" trên navbar đang sáng
        model.addAttribute("activePage", "vip");
        // Người dùng hiện tại
        model.addAttribute("currentUser", AuthHelper.getLoggedInUser(session));
    }

    // ===== BẢNG GIÁ =====
    // URL: GET /subscription/plans (VipController cũng redirect /vip về đây)
    // Trả về view subscription/plans.html: gói Free, các gói Premium, bảng so sánh quyền lợi, gói hiện tại
    @GetMapping("/plans")
    public String plans(HttpSession session, Model model) { // hàm plans: các gói (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập thì phải đăng nhập trước
        if (user == null) {
            // Chuyển tới trang đăng nhập (AuthController)
            return "redirect:/login";
        }
        // Gọi SubscriptionPlanService.getActivePlans(): tất cả gói đang bán (Free + Premium)
        var all = planService.getActivePlans();
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Gói học Premium");
        // Gói Free = gói đầu tiên không phải Premium (null nếu không có)
        model.addAttribute("freePlan", all.stream().filter(p -> !p.isPremium()).findFirst().orElse(null));
        // Các gói Premium để hiện thẻ giá
        model.addAttribute("premiumPlans", all.stream().filter(SubscriptionPlanDTO::isPremium).toList());
        // Gọi SubscriptionPlanService.getActiveFeatures(): các dòng quyền lợi cho bảng so sánh Free / Premium
        model.addAttribute("features", planService.getActiveFeatures());
        // Chỉ học viên mới có gói
        if (user.isStudent()) {
            // Gọi UserSubscriptionService.getCurrentSubscription(): gói đang dùng (để hiện nhãn "Gói hiện tại")
            model.addAttribute("currentSub", userSubscriptionService.getCurrentSubscription(user.getId()));
        }
        // Trả về template src/main/resources/templates/subscription/plans.html
        return "subscription/plans";
    }

    // ===== CHI TIẾT 1 GÓI =====
    // URL: GET /subscription/plans/{id}
    // Trả về view subscription/plan-detail.html
    @GetMapping("/plans/{id}")
    public String planDetail(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) { // hàm planDetail: gói chi tiết (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) {
            // Chuyển tới trang đăng nhập
            return "redirect:/login";
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi SubscriptionPlanService.getPlanDetail(): nạp gói đang bán theo id; không có thì ném NoSuchElementException
            SubscriptionPlanDTO plan = planService.getPlanDetail(id);
            // Tiêu đề tab = tên gói
            model.addAttribute("pageTitle", plan.name());
            // Dữ liệu gói cho template
            model.addAttribute("plan", plan);
            // Học viên: thêm gói đang dùng
            if (user.isStudent()) {
                // Gói đang dùng
                model.addAttribute("currentSub", userSubscriptionService.getCurrentSubscription(user.getId()));
            }
            // Trả về template src/main/resources/templates/subscription/plan-detail.html
            return "subscription/plan-detail";
        } catch (NoSuchElementException e) { // nếu gặp lỗi NoSuchElementException
            // Gói không tồn tại / ngừng bán -> thông báo lỗi
            ra.addFlashAttribute("errorMessage", e.getMessage());
            // Quay về bảng giá
            return "redirect:/subscription/plans";
        }
    }

    // ===== GÓI CỦA TÔI =====
    // URL: GET /subscription/my-plan hoặc /subscription/history
    // Trả về view subscription/my-plan.html: gói hiện tại, số ngày còn lại, quyền lợi, lịch sử kích hoạt/gia hạn
    @GetMapping({"/my-plan", "/history"})
    public String myPlan(HttpSession session, Model model, RedirectAttributes ra) { // hàm myPlan: my gói (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login";
        // Nhân sự (Admin, Content, Operation, Teacher) không mua gói -> staffNotAllowed() báo lỗi
        if (!user.isStudent()) return staffNotAllowed(ra);
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Gói của tôi");
        // Gói đang dùng
        model.addAttribute("currentSub", userSubscriptionService.getCurrentSubscription(user.getId()));
        // Gọi UserSubscriptionService.getSubscriptionHistory(): các lần kích hoạt / gia hạn gói
        model.addAttribute("history", userSubscriptionService.getSubscriptionHistory(user.getId()));
        // Gọi SubscriptionOrderService.getUserOrders(): 5 đơn gần nhất (mọi trạng thái), lấy nội dung trang 0
        model.addAttribute("recentOrders", orderService.getUserOrders(user.getId(), null, 0, 5).getContent());
        // Trả về template src/main/resources/templates/subscription/my-plan.html
        return "subscription/my-plan";
    }

    // ===== TRANG XÁC NHẬN ĐƠN HÀNG (CHECKOUT) =====
    // URL: GET /subscription/checkout/{planId} (nút "Mua gói" ở plans.html / plan-detail.html)
    // Giá luôn lấy từ database. Trả về view subscription/checkout.html
    @GetMapping("/checkout/{planId}")
    public String checkout(@PathVariable Long planId, HttpSession session, Model model, RedirectAttributes ra) { // hàm checkout: checkout (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login";
        // Chỉ học viên mới mua gói
        if (!user.isStudent()) return staffNotAllowed(ra);
        // Gói được chọn
        SubscriptionPlanDTO plan;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Nạp gói theo id từ database
            plan = planService.getPlanDetail(planId);
        } catch (NoSuchElementException e) { // nếu gặp lỗi NoSuchElementException
            // Gói không tồn tại -> thông báo lỗi
            ra.addFlashAttribute("errorMessage", e.getMessage());
            // Quay về bảng giá
            return "redirect:/subscription/plans";
        }
        // Gói Free không cần thanh toán
        if (!plan.isPremium()) {
            // Thông báo thông tin
            ra.addFlashAttribute("infoMessage", "Gói Free không cần thanh toán – bạn đang được dùng các quyền lợi Free.");
            // Quay về bảng giá
            return "redirect:/subscription/plans";
        }
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Xác nhận đơn hàng");
        // Gói cần mua (tên, giá, thời hạn)
        model.addAttribute("plan", plan);
        // Thông tin người mua hiển thị trên đơn
        model.addAttribute("buyer", user);
        // Gói đang dùng (để báo sẽ gia hạn nối tiếp)
        model.addAttribute("currentSub", userSubscriptionService.getCurrentSubscription(user.getId()));
        // Gọi SubscriptionOrderService.findReusablePendingOrder(): đơn chờ thanh toán của cùng gói còn dùng lại được (nếu có)
        model.addAttribute("pendingOrder", orderService.findReusablePendingOrder(user.getId(), planId).orElse(null));
        // Gọi PaymentGateway.isConfigured(): VNPay đã cấu hình chưa (chưa thì template khóa nút thanh toán)
        model.addAttribute("gatewayReady", gateway.isConfigured());
        // Trả về template src/main/resources/templates/subscription/checkout.html
        return "subscription/checkout";
    }

    // ===== XÁC NHẬN ĐẶT MUA -> CHUYỂN SANG VNPAY =====
    // URL: POST /subscription/checkout (form ở checkout.html), dữ liệu: planId, expectedPrice, mã CSRF
    // Tạo đơn (chốt giá) rồi chuyển sang VNPay Sandbox; nếu giá đã đổi so với lúc xem thì quay lại để xác nhận giá mới
    @PostMapping("/checkout")
    public String confirmCheckout(@RequestParam Long planId, @RequestParam(required = false) Long expectedPrice, // hàm confirmCheckout: xác nhận Checkout (trả String)
                                  @RequestParam(value = CsrfGuard.PARAM, required = false) String csrf, // csrf = tham số query / form (không bắt buộc)
                                  HttpSession session, HttpServletRequest request, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); request = request HTTP; model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login";
        // Chỉ học viên mới mua gói
        if (!user.isStudent()) return staffNotAllowed(ra);
        // Gọi CsrfGuard.isValid(): mã CSRF gửi lên phải khớp mã trong session
        if (!CsrfGuard.isValid(session, csrf)) {
            // Mã sai/hết hạn -> báo lỗi
            ra.addFlashAttribute("errorMessage", "Phiên làm việc đã hết hạn. Vui lòng tải lại trang và thử lại.");
            // Quay lại trang checkout
            return "redirect:/subscription/checkout/" + planId;
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PaymentGateway.assertReady(): chưa cấu hình / cấu hình sai môi trường thì ném lỗi, không tạo đơn
            gateway.assertReady();
        } catch (IllegalStateException e) { // nếu gặp lỗi IllegalStateException
            // Báo lỗi cấu hình cổng thanh toán
            ra.addFlashAttribute("errorMessage", e.getMessage());
            // Quay lại trang checkout
            return "redirect:/subscription/checkout/" + planId;
        }
        // Đơn hàng sẽ thanh toán
        SubscriptionOrder order;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi SubscriptionOrderService.createOrder(): đọc giá hiện tại từ DB, so với expectedPrice, tạo đơn PENDING (INSERT dbo.subscription_orders)
            order = orderService.createOrder(user.getId(), planId, expectedPrice, BillingActor.of(user));
        } catch (PriceChangedException e) { // nếu gặp lỗi PriceChangedException
            // Giá đã đổi so với lúc người dùng xem -> báo cảnh báo để xác nhận lại
            ra.addFlashAttribute("warningMessage", e.getMessage());
            // Quay lại trang checkout (hiện giá mới)
            return "redirect:/subscription/checkout/" + planId;
        } catch (DataIntegrityViolationException e) { // nếu gặp lỗi DataIntegrityViolationException
            // Bấm xác nhận nhiều lần cùng lúc làm trùng đơn: dùng lại đơn đang chờ thay vì tạo mới
            Optional<SubscriptionOrder> existing = orderService.findReusablePendingOrder(user.getId(), planId);
            // Không tìm thấy đơn dùng lại được -> báo lỗi
            if (existing.isEmpty()) {
                // Thông báo lỗi
                ra.addFlashAttribute("errorMessage", "Không tạo được đơn hàng, vui lòng thử lại.");
                // Quay lại trang checkout
                return "redirect:/subscription/checkout/" + planId;
            }
            // Dùng đơn đang chờ
            order = existing.get();
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) { // nếu gặp lỗi IllegalArgumentException | IllegalStateException …
            // Các lỗi nghiệp vụ khác (gói không bán, không đủ điều kiện...) -> báo lỗi
            ra.addFlashAttribute("errorMessage", e.getMessage());
            // Quay lại trang checkout
            return "redirect:/subscription/checkout/" + planId;
        }
        // Tạo URL thanh toán VNPay và hiện trang chuyển hướng (hàm redirectToGateway() bên dưới)
        return redirectToGateway(order.getOrderCode(), user, request, model, ra);
    }

    // ===== CHI TIẾT ĐƠN HÀNG =====
    // URL: GET /subscription/payment/{orderCode} hoặc /subscription/transactions/{orderCode}
    // Chỉ chủ đơn xem được. Trả về view subscription/order-detail.html
    @GetMapping({"/payment/{orderCode}", "/transactions/{orderCode}"})
    public String orderDetail(@PathVariable String orderCode, HttpSession session, Model model, RedirectAttributes ra) { // hàm orderDetail: đơn chi tiết (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login";
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi SubscriptionOrderService.getOrderForUser(): nạp đơn theo mã và kiểm tra đúng chủ đơn
            SubscriptionOrder order = orderService.getOrderForUser(orderCode, user.getId());
            // Gọi SubscriptionOrderService.getAttempts(): các lần thanh toán của đơn (mỗi lần mở VNPay là 1 lần)
            var attempts = orderService.getAttempts(order.getId());
            // Tiêu đề tab có mã đơn
            model.addAttribute("pageTitle", "Đơn hàng " + order.getOrderCode());
            // Dữ liệu đơn
            model.addAttribute("order", order);
            // Danh sách lần thanh toán
            model.addAttribute("attempts", attempts);
            // Gọi PaymentService.toStatus(): tổng hợp trạng thái hiển thị của đơn
            model.addAttribute("status", paymentService.toStatus(order, attempts));
            // VNPay đã cấu hình chưa (để bật/tắt nút "Thanh toán lại")
            model.addAttribute("gatewayReady", gateway.isConfigured());
            // Trả về template src/main/resources/templates/subscription/order-detail.html
            return "subscription/order-detail";
        } catch (NoSuchElementException e) { // nếu gặp lỗi NoSuchElementException
            // Không có đơn hoặc không phải chủ đơn -> báo lỗi
            ra.addFlashAttribute("errorMessage", e.getMessage());
            // Quay về lịch sử giao dịch
            return "redirect:/subscription/transactions";
        }
    }

    // ===== THANH TOÁN LẠI ĐƠN CÒN HIỆU LỰC =====
    // URL: POST /subscription/payment/{orderCode}/retry (nút "Thanh toán lại" ở order-detail.html)
    @PostMapping("/payment/{orderCode}/retry")
    public String retry(@PathVariable String orderCode, @RequestParam(value = CsrfGuard.PARAM, required = false) String csrf, // hàm retry: thử lại (trả String)
                        HttpSession session, HttpServletRequest request, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); request = request HTTP; model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login";
        // Kiểm tra mã CSRF
        if (!CsrfGuard.isValid(session, csrf)) {
            // Mã sai -> báo lỗi
            ra.addFlashAttribute("errorMessage", "Phiên làm việc đã hết hạn. Vui lòng tải lại trang và thử lại.");
            // Quay lại chi tiết đơn
            return "redirect:/subscription/payment/" + orderCode;
        }
        // Tạo lần thanh toán mới và chuyển sang VNPay
        return redirectToGateway(orderCode, user, request, model, ra);
    }

    // ===== HỦY ĐƠN CHƯA THANH TOÁN =====
    // URL: POST /subscription/payment/{orderCode}/cancel (nút "Hủy đơn" ở order-detail.html)
    // Trước khi hủy, PaymentService đối soát với VNPay để tránh hủy đơn thực ra đã thanh toán
    @PostMapping("/payment/{orderCode}/cancel")
    public String cancel(@PathVariable String orderCode, @RequestParam(value = CsrfGuard.PARAM, required = false) String csrf, // hàm cancel: cancel (trả String)
                         HttpSession session, HttpServletRequest request, RedirectAttributes ra) { // session = phiên đăng nhập (session); request = request HTTP; ra = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login";
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi CsrfGuard.require(): mã CSRF sai thì ném SecurityException
            CsrfGuard.require(session, csrf);
            // Gọi PaymentService.cancelOrder(): đối soát rồi chuyển đơn sang CANCELLED (chỉ chủ đơn)
            paymentService.cancelOrder(orderCode, user.getId(), request.getRemoteAddr());
            // Thông báo thành công
            ra.addFlashAttribute("successMessage", "Đã hủy đơn hàng " + orderCode + ".");
        } catch (NoSuchElementException e) { // nếu gặp lỗi NoSuchElementException
            // Không có đơn -> báo lỗi
            ra.addFlashAttribute("errorMessage", e.getMessage());
            // Quay về lịch sử giao dịch
            return "redirect:/subscription/transactions";
        } catch (IllegalStateException | SecurityException e) { // nếu gặp lỗi IllegalStateException | SecurityException
            // Đơn không hủy được (đã thanh toán...) hoặc CSRF sai -> báo lỗi
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        // Quay lại chi tiết đơn
        return "redirect:/subscription/payment/" + orderCode;
    }

    // ===== KẾT QUẢ THANH TOÁN =====
    // URL: GET /subscription/payment/result?orderCode=...|invalid=1
    // VNPayPaymentController.vnpayReturn() redirect về đây. Chỉ hiển thị trạng thái đã được backend xác nhận trong database
    @GetMapping("/payment/result")
    public String result(@RequestParam(required = false) String orderCode, @RequestParam(required = false) String invalid, // hàm result: kết quả (trả String)
                         HttpSession session, HttpServletRequest request, Model model) { // session = phiên đăng nhập (session); request = request HTTP; model = dữ liệu đưa sang view
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login";
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Kết quả thanh toán");
        // Chữ ký VNPay sai hoặc không có mã đơn -> trang báo kết quả không hợp lệ
        if (invalid != null || orderCode == null) {
            // Cờ cho template hiện thông báo "không hợp lệ"
            model.addAttribute("invalidReturn", true);
            // Trả về template subscription/payment-result.html
            return "subscription/payment-result";
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PaymentService.getPaymentStatus(): trạng thái thật của đơn trong DB (kiểm tra chủ đơn)
            PaymentStatusDTO status = paymentService.getPaymentStatus(orderCode, user.getId(), request.getRemoteAddr());
            // Trạng thái cho template (JS trên trang còn hỏi lại qua /api/payments/{orderCode}/status)
            model.addAttribute("status", status);
        } catch (NoSuchElementException e) { // nếu gặp lỗi NoSuchElementException
            // Không có đơn -> coi là không hợp lệ
            model.addAttribute("invalidReturn", true);
        }
        // Trả về template src/main/resources/templates/subscription/payment-result.html
        return "subscription/payment-result";
    }

    // ===== LỊCH SỬ GIAO DỊCH CỦA HỌC VIÊN =====
    // URL: GET /subscription/transactions?status=...&page=...
    // Trả về view subscription/transactions.html (lọc trạng thái, 10 đơn/trang)
    @GetMapping("/transactions")
    public String transactions(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page, // hàm transactions: giao dịch (trả String)
                               HttpSession session, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login";
        // Chỉ học viên có giao dịch
        if (!user.isStudent()) return staffNotAllowed(ra);
        // Đổi chuỗi trạng thái thành enum (hàm parse() bên dưới); sai thì null = không lọc
        OrderStatus filter = parse(status);
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Lịch sử giao dịch");
        // Gọi SubscriptionOrderService.getUserOrders(): đơn của người học theo bộ lọc, trang page, 10 đơn/trang
        model.addAttribute("orders", orderService.getUserOrders(user.getId(), filter, page, 10));
        // Giữ lại trạng thái đang lọc
        model.addAttribute("statusFilter", filter == null ? "" : filter.name());
        // Tất cả trạng thái cho ô lọc
        model.addAttribute("orderStatuses", OrderStatus.values());
        // Trả về template src/main/resources/templates/subscription/transactions.html
        return "subscription/transactions";
    }

    // Hàm phụ: tạo lần thanh toán VNPay cho đơn và hiện trang tự chuyển hướng sang VNPay
    private String redirectToGateway(String orderCode, UserDTO user, HttpServletRequest request, Model model, RedirectAttributes ra) {
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PaymentService.createPayment(): tạo bản ghi lần thanh toán, ký HMAC-SHA512, trả URL VNPay Sandbox
            String url = paymentService.createPayment(orderCode, user.getId(), request.getRemoteAddr());
            // Nạp lại đơn (kiểm tra chủ đơn) để hiện thông tin trên trang chuyển hướng
            SubscriptionOrder order = orderService.getOrderForUser(orderCode, user.getId());
            // Tiêu đề tab trình duyệt
            model.addAttribute("pageTitle", "Chuyển đến VNPay Sandbox");
            // Dữ liệu đơn
            model.addAttribute("order", order);
            // URL VNPay; subscription/redirect.html tự chuyển trình duyệt sang URL này
            model.addAttribute("paymentUrl", url);
            // Trả về template src/main/resources/templates/subscription/redirect.html
            return "subscription/redirect";
        } catch (NoSuchElementException e) { // nếu gặp lỗi NoSuchElementException
            // Không có đơn -> báo lỗi
            ra.addFlashAttribute("errorMessage", e.getMessage());
            // Quay về lịch sử giao dịch
            return "redirect:/subscription/transactions";
        } catch (IllegalStateException | IllegalArgumentException e) { // nếu gặp lỗi IllegalStateException | IllegalArgumentException
            // Đơn hết hạn / đã thanh toán / cổng chưa sẵn sàng -> báo lỗi
            ra.addFlashAttribute("errorMessage", e.getMessage());
            // Quay lại chi tiết đơn
            return "redirect:/subscription/payment/" + orderCode;
        }
    }

    // Hàm phụ: chặn tài khoản nhân sự (không phải học viên) dùng chức năng mua gói
    private static String staffNotAllowed(RedirectAttributes ra) {
        // Thông báo lỗi
        ra.addFlashAttribute("errorMessage", "Chỉ tài khoản học viên mới mua và sử dụng gói học.");
        // Quay về bảng giá
        return "redirect:/subscription/plans";
    }

    // Hàm phụ: đổi chuỗi thành enum OrderStatus; rỗng hoặc sai tên thì trả null (= không lọc)
    private static OrderStatus parse(String status) {
        try { // bắt lỗi cho khối lệnh bên dưới
            // Rỗng -> null; ngược lại tra enum theo tên
            return status == null || status.isBlank() ? null : OrderStatus.valueOf(status);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Sai tên -> null
            return null;
        }
    }
}
