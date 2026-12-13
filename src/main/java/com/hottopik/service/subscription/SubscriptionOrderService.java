package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.config.PaymentProperties; // cấu hình thanh toán (hạn đơn, môi trường...)
import com.hottopik.entity.subscription.*; // entity đơn, gói, phiên bản, giao dịch, trạng thái
import com.hottopik.repository.subscription.PaymentTransactionRepository; // repo giao dịch thanh toán
import com.hottopik.repository.subscription.SubscriptionOrderRepository; // repo đơn mua gói
import com.hottopik.repository.subscription.SubscriptionPlanRepository; // repo gói học
import com.hottopik.repository.subscription.SubscriptionPlanVersionRepository; // repo phiên bản gói
import com.hottopik.util.OrderCodeGenerator; // sinh mã đơn hàng
import com.hottopik.util.PaymentAmountUtil; // định dạng số tiền
import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại
import org.springframework.data.domain.Page; // trang kết quả
import org.springframework.data.domain.PageRequest; // yêu cầu phân trang
import org.springframework.data.domain.Sort; // sắp xếp
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.time.LocalDateTime; // mốc thời gian
import java.util.List; // kiểu List
import java.util.NoSuchElementException; // lỗi không tìm thấy
import java.util.Optional; // kiểu Optional

// ===== SubscriptionOrderService: ĐƠN MUA GÓI HỌC =====
// Gọi từ SubscriptionController (checkout, lịch sử đơn) và PaymentService
// Đơn mua gói học. Giá luôn lấy từ database (không tin giá frontend gửi lên) và được chốt vào snapshot của đơn.
// Tạo đơn KHÔNG kích hoạt Premium.
@Service // Spring bean
public class SubscriptionOrderService { // khai báo class

    private final SubscriptionOrderRepository orders; // repo đơn
    private final SubscriptionPlanRepository plans; // repo gói
    private final SubscriptionPlanVersionRepository versions; // repo phiên bản gói
    private final PaymentTransactionRepository transactions; // repo giao dịch
    private final PaymentProperties props; // cấu hình thanh toán
    private final BillingAuditService audit; // audit log thanh toán

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean SubscriptionOrderService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public SubscriptionOrderService(SubscriptionOrderRepository orders, SubscriptionPlanRepository plans, // repo đơn, gói
                                    SubscriptionPlanVersionRepository versions, PaymentTransactionRepository transactions, // repo phiên bản, giao dịch
                                    PaymentProperties props, BillingAuditService audit) { // cấu hình, audit
        this.orders = orders; // gán repo đơn
        this.plans = plans; // gán repo gói
        this.versions = versions; // gán repo phiên bản
        this.transactions = transactions; // gán repo giao dịch
        this.props = props; // gán cấu hình
        this.audit = audit; // gán audit
    }

    // ===== ĐƠN CHỜ THANH TOÁN CÓ THỂ DÙNG LẠI =====
    // Gọi từ SubscriptionController (trang checkout)
    // Đơn chờ thanh toán còn hiệu lực của học viên cho gói này (để trang checkout gợi ý tiếp tục thanh toán).
    @Transactional(readOnly = true) // chỉ đọc
    public Optional<SubscriptionOrder> findReusablePendingOrder(Long userId, Long planId) { // userId, planId
        return orders.findFirstByUserIdAndPlan_IdAndStatusAndExpiresAtAfterOrderByCreatedAtDesc( // đơn mới nhất PENDING_PAYMENT chưa hết hạn → SubscriptionOrderRepository.findFirstByUserIdAndPlan_IdAndStatusAndExpiresAtAfterOrderByCreatedAtDesc() dòng 38
                userId, planId, OrderStatus.PENDING_PAYMENT, PaymentDateTimeUtil.now()); // tham số → PaymentDateTimeUtil.now() dòng 23
    }

    // ===== TẠO ĐƠN MUA GÓI =====
    // Gọi từ SubscriptionController (POST xác nhận mua)
    // Tạo đơn (hoặc tái sử dụng đơn chờ thanh toán còn hiệu lực của cùng gói – chống bấm nhiều lần).
    // @param expectedPrice giá học viên nhìn thấy khi xác nhận; khác giá hiện tại thì ném PriceChangedException.
    @Transactional // giao dịch DB
    public SubscriptionOrder createOrder(Long userId, Long planId, Long expectedPrice, BillingActor actor) { // userId = học viên, planId = gói, expectedPrice = giá đã thấy, actor = người làm
        if (userId == null) throw new SecurityException("Vui lòng đăng nhập để mua gói học."); // chưa đăng nhập
        SubscriptionPlan plan = plans.findById(planId).filter(SubscriptionPlan::isPurchasable) // gói phải còn bán
                .orElseThrow(() -> new IllegalArgumentException("Gói học không tồn tại hoặc đã ngừng bán.")); // không có -> lỗi
        LocalDateTime now = PaymentDateTimeUtil.now(); // thời điểm hiện tại → PaymentDateTimeUtil.now() dòng 23

        for (SubscriptionOrder o : orders.findByUserIdAndPlan_IdAndStatus(userId, planId, OrderStatus.PENDING_PAYMENT)) { // duyệt đơn chờ thanh toán cùng gói → SubscriptionOrderRepository.findByUserIdAndPlan_IdAndStatus() dòng 41
            if (!o.isExpiredAt(now)) { // còn hiệu lực
                return o; // đơn còn hiệu lực: dùng lại với giá đã chốt
            }
            // Đơn quá hạn: chuyển EXPIRED. Nếu sau đó VNPay báo đã thanh toán, giao dịch sẽ vào REQUIRES_REVIEW để đối soát.
            o.setStatus(OrderStatus.EXPIRED); // hết hạn -> EXPIRED
            for (PaymentTransaction t : transactions.findByOrder_IdAndStatus(o.getId(), PaymentStatus.PENDING)) { // giao dịch PENDING của đơn → PaymentTransactionRepository.findByOrder_IdAndStatus() dòng 42
                t.setStatus(PaymentStatus.EXPIRED); // -> EXPIRED
                t.setFailureReason("Hết thời gian thanh toán."); // lý do
            }
            orders.saveAndFlush(o); // UPDATE đơn
        }

        if (expectedPrice == null || !expectedPrice.equals(plan.getPrice())) { // giá đã đổi so với giá học viên thấy
            throw new PriceChangedException(plan.getPrice()); // ném PriceChangedException kèm giá mới
        }
        SubscriptionPlanVersion version = versions.findByPlan_IdAndVersionNumber(plan.getId(), plan.getCurrentVersionNo()) // phiên bản gói hiện tại → SubscriptionPlanVersionRepository.findByPlan_IdAndVersionNumber() dòng 22
                .orElseThrow(() -> new IllegalStateException("Gói học chưa có phiên bản được phê duyệt.")); // chưa có -> lỗi

        SubscriptionOrder order = new SubscriptionOrder(); // đơn mới
        order.setOrderCode(newUniqueCode()); // mã đơn duy nhất (newUniqueCode) → SubscriptionOrderService.newUniqueCode() dòng 111
        order.setUserId(userId); // học viên
        order.setPlan(plan); // gói
        order.setPlanVersion(version); // phiên bản gói
        order.setPlanNameSnapshot(version.getName()); // chốt tên gói
        order.setPlanPriceSnapshot(version.getPrice()); // chốt giá
        order.setDurationDaysSnapshot(version.getDurationDays()); // chốt số ngày
        order.setTotalAmount(version.getPrice()); // tổng tiền
        order.setCurrency(PaymentProperties.CURRENCY); // tiền tệ VND
        order.setPaymentEnvironment(PaymentProperties.ENVIRONMENT); // môi trường SANDBOX
        order.setStatus(OrderStatus.PENDING_PAYMENT); // chờ thanh toán
        order.setExpiresAt(now.plusMinutes(props.getExpirationMinutes())); // hạn thanh toán = now + số phút cấu hình → PaymentProperties.getExpirationMinutes() dòng 118
        order = orders.saveAndFlush(order); // INSERT đơn
        audit.log(actor, "CREATE_PAYMENT_ORDER", "SUBSCRIPTION_ORDER", order.getId(), null, // ghi audit log → BillingAuditService.log() dòng 25
                PaymentAmountUtil.format(order.getTotalAmount()), // số tiền → PaymentAmountUtil.format() dòng 36
                "Tạo đơn " + order.getOrderCode() + " – " + order.getPlanNameSnapshot() + " (Sandbox)"); // mô tả
        return order; // trả đơn, controller chuyển sang PaymentService tạo URL VNPay
    }

    // Hàm phụ: sinh mã đơn không trùng (thử 5 lần)
    // [Luồng] Gọi từ: SubscriptionOrderService.createOrder() dòng 90
    private String newUniqueCode() {
        for (int i = 0; i < 5; i++) { // thử tối đa 5 lần
            String code = OrderCodeGenerator.newOrderCode(); // sinh mã qua OrderCodeGenerator → OrderCodeGenerator.newOrderCode() dòng 20
            if (orders.findByOrderCode(code).isEmpty()) return code; // chưa có trong DB thì dùng → SubscriptionOrderRepository.findByOrderCode() dòng 24
        }
        throw new IllegalStateException("Không tạo được mã đơn hàng, vui lòng thử lại."); // không sinh được
    }

    // ===== LẤY ĐƠN CỦA CHÍNH HỌC VIÊN =====
    // Gọi từ SubscriptionController, PaymentService
    // Chống IDOR: học viên chỉ xem được đơn của mình; đơn của người khác được báo như không tồn tại.
    @Transactional(readOnly = true) // chỉ đọc
    public SubscriptionOrder getOrderForUser(String orderCode, Long userId) { // orderCode = mã đơn
        return orders.findByOrderCode(orderCode) // tìm đơn → SubscriptionOrderRepository.findByOrderCode() dòng 24
                .filter(o -> userId != null && userId.equals(o.getUserId())) // phải là đơn của user này
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy đơn hàng.")); // không có -> lỗi
    }

    // ===== LỊCH SỬ ĐƠN CỦA HỌC VIÊN =====
    // Gọi từ SubscriptionController (trang Đơn hàng của tôi)
    // Đơn hàng của học viên (lọc trạng thái, mới nhất trước).
    @Transactional(readOnly = true) // chỉ đọc
    public Page<SubscriptionOrder> getUserOrders(Long userId, OrderStatus status, int page, int size) { // status = lọc trạng thái (null = tất cả), page / size = phân trang
        return orders.findByUser(userId, status, PageRequest.of(Math.max(page, 0), size, Sort.by(Sort.Direction.DESC, "createdAt"))); // query phân trang, mới nhất trước → SubscriptionOrderRepository.findByUser() dòng 35
    }

    // ===== CÁC LẦN THANH TOÁN CỦA ĐƠN =====
    // Các lần thanh toán của một đơn, mới nhất trước.
    // [Luồng] Gọi từ: PaymentService.getPaymentStatus() dòng 414, 426, PaymentService.cancelOrder() dòng 519, SubscriptionController.orderDetail() dòng 300
    @Transactional(readOnly = true) // chỉ đọc
    public List<PaymentTransaction> getAttempts(Long orderId) { // orderId
        return transactions.findByOrder_IdOrderByCreatedAtDesc(orderId); // SELECT giao dịch theo đơn → PaymentTransactionRepository.findByOrder_IdOrderByCreatedAtDesc() dòng 40
    }
}
