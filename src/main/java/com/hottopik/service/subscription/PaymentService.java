package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.config.PaymentProperties; // cấu hình VNPay
import com.hottopik.dto.subscription.PaymentStatusDTO; // DTO trạng thái thanh toán (trang kết quả)
import com.hottopik.dto.subscription.PaymentTransactionDTO; // DTO giao dịch (trang quản lý)
import com.hottopik.entity.User; // entity user
import com.hottopik.entity.subscription.*; // entity đơn, giao dịch, trạng thái...
import com.hottopik.repository.UserRepository; // repo user
import com.hottopik.repository.subscription.PaymentTransactionRepository; // repo giao dịch thanh toán
import com.hottopik.repository.subscription.SubscriptionOrderRepository; // repo đơn mua gói
import com.hottopik.util.OrderCodeGenerator; // sinh mã giao dịch
import com.hottopik.util.PaymentAmountUtil; // đổi / định dạng số tiền
import com.hottopik.util.PaymentDateTimeUtil; // thời gian theo định dạng VNPay
import lombok.extern.slf4j.Slf4j; // Lombok tạo logger
import org.springframework.beans.factory.annotation.Autowired; // tự inject
import org.springframework.context.annotation.Lazy; // inject trễ
import org.springframework.data.domain.Page; // trang kết quả
import org.springframework.data.domain.PageRequest; // phân trang
import org.springframework.data.domain.Sort; // sắp xếp
import org.springframework.scheduling.annotation.Scheduled; // chạy định kỳ
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.time.Duration; // khoảng thời gian
import java.time.LocalDateTime; // mốc thời gian
import java.util.*; // List, Map, Optional...
import java.util.function.Function; // Function.identity()
import java.util.stream.Collectors; // gom stream

// ===== PaymentService: LUỒNG THANH TOÁN VNPAY SANDBOX =====
// Gọi từ SubscriptionController (tạo thanh toán, trạng thái, huỷ đơn), VNPayPaymentController (IPN, Return URL),
// BillingPageSupport (quản lý giao dịch), RevenueService (toDTOs)
// Luồng thanh toán VNPay Sandbox.
// - Return URL chỉ dùng để hiển thị: KHÔNG kích hoạt Premium dựa vào Return URL.
// - Kết quả chỉ được ghi nhận khi có căn cứ xác thực: IPN có chữ ký hợp lệ, hoặc API QueryDR (server-to-server).
// - Cập nhật Payment, Order, Subscription trong cùng một transaction; giao dịch bị khóa ghi (PESSIMISTIC_WRITE)
//   nên IPN gửi lặp / đồng thời chỉ được xử lý một lần; SUCCESS không bao giờ bị ghi đè.
@Slf4j // tạo logger
@Service // Spring bean
public class PaymentService { // khai báo class

    private final PaymentGateway gateway; // cổng thanh toán (VNPaySandboxPaymentGateway)
    private final PaymentProperties props; // cấu hình VNPay
    private final SubscriptionOrderRepository orders; // repo đơn
    private final PaymentTransactionRepository transactions; // repo giao dịch
    private final SubscriptionOrderService orderService; // service đơn hàng
    private final UserSubscriptionService userSubscriptionService; // service cấp Premium
    private final SubscriptionAccessService access; // service kiểm tra Premium
    private final PaymentCallbackLogService callbackLog; // nhật ký callback
    private final UserRepository userRepository; // repo user
    private final BillingAuditService audit; // audit log
    private final SubscriptionNotifier notifier; // thông báo

    @Autowired // Spring tự inject
    @Lazy // inject trễ
    private PaymentService self; // chính bean này (gọi qua proxy để @Transactional có hiệu lực)

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean PaymentService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public PaymentService(PaymentGateway gateway, PaymentProperties props, SubscriptionOrderRepository orders, // cổng, cấu hình, repo đơn
                          PaymentTransactionRepository transactions, SubscriptionOrderService orderService, // repo giao dịch, service đơn
                          UserSubscriptionService userSubscriptionService, SubscriptionAccessService access, // service Premium, kiểm tra
                          PaymentCallbackLogService callbackLog, UserRepository userRepository, // nhật ký, repo user
                          BillingAuditService audit, SubscriptionNotifier notifier) { // audit, thông báo
        this.gateway = gateway; // gán cổng
        this.props = props; // gán cấu hình
        this.orders = orders; // gán repo đơn
        this.transactions = transactions; // gán repo giao dịch
        this.orderService = orderService; // gán service đơn
        this.userSubscriptionService = userSubscriptionService; // gán service Premium
        this.access = access; // gán service kiểm tra
        this.callbackLog = callbackLog; // gán nhật ký
        this.userRepository = userRepository; // gán repo user
        this.audit = audit; // gán audit
        this.notifier = notifier; // gán thông báo
    }

    // ===== RECORD IpnResponse: PHẢN HỒI TRẢ CHO VNPAY =====
    public record IpnResponse(String rspCode, String message) {} // RspCode + Message

    // ------------------------------------------------------------------ tạo lần thanh toán

    // ===== TẠO LẦN THANH TOÁN, TRẢ URL VNPAY =====
    // Gọi từ SubscriptionController sau khi tạo đơn (hoặc học viên bấm thử lại)
    // Tạo một lần thanh toán mới cho đơn (lần đầu hoặc thử lại) và trả về URL VNPay Sandbox.
    @Transactional // giao dịch DB
    public String createPayment(String orderCode, Long userId, String ipAddr) { // orderCode = mã đơn, userId = học viên, ipAddr = IP khách
        gateway.assertReady(); // kiểm tra cấu hình VNPay → VNPaySandboxPaymentGateway.assertReady() dòng 63
        SubscriptionOrder found = orderService.getOrderForUser(orderCode, userId); // lấy đơn (chống IDOR) → SubscriptionOrderService.getOrderForUser() dòng 123
        SubscriptionOrder order = orders.findByIdForUpdate(found.getId()).orElseThrow(); // khoá ghi đơn → SubscriptionOrderRepository.findByIdForUpdate() dòng 30
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        if (!order.isPendingPayment()) throw new IllegalStateException("Đơn hàng không còn ở trạng thái chờ thanh toán."); // đơn phải đang chờ thanh toán
        if (order.isExpiredAt(now)) throw new IllegalStateException("Đơn hàng đã hết hạn thanh toán. Vui lòng tạo đơn mới."); // đơn chưa hết hạn
        int attempt = (int) transactions.countByOrder_Id(order.getId()) + 1; // lần thử thứ mấy → PaymentTransactionRepository.countByOrder_Id() dòng 44
        if (attempt > 10) throw new IllegalStateException("Bạn đã thử thanh toán quá nhiều lần cho đơn này. Vui lòng tạo đơn mới."); // tối đa 10 lần

        LocalDateTime expire = order.getExpiresAt().isBefore(now.plusMinutes(props.getExpirationMinutes())) // hạn của lần thanh toán: không vượt hạn đơn → PaymentProperties.getExpirationMinutes() dòng 118
                ? order.getExpiresAt() : now.plusMinutes(props.getExpirationMinutes()); // chọn mốc sớm hơn → PaymentProperties.getExpirationMinutes() dòng 118
        PaymentTransaction txn = new PaymentTransaction(); // giao dịch mới
        txn.setOrder(order); // đơn
        txn.setPaymentProvider(PaymentProperties.PROVIDER); // VNPAY
        txn.setPaymentEnvironment(PaymentProperties.ENVIRONMENT); // SANDBOX
        txn.setProviderTxnRef(OrderCodeGenerator.txnRef(order.getOrderCode(), attempt)); // mã giao dịch = mã đơn + số lần thử → OrderCodeGenerator.txnRef() dòng 27
        txn.setProviderCreateDate(PaymentDateTimeUtil.toVnp(now)); // ngày tạo dạng VNPay → PaymentDateTimeUtil.toVnp() dòng 30
        txn.setExpectedAmount(order.getTotalAmount()); // số tiền mong đợi
        txn.setCurrency(order.getCurrency()); // tiền tệ
        txn.setStatus(PaymentStatus.PENDING); // PENDING
        transactions.saveAndFlush(txn); // INSERT

        return gateway.createPaymentUrl(new PaymentGateway.PaymentUrlRequest(txn.getProviderTxnRef(), order.getTotalAmount(), // tạo URL qua VNPaySandboxPaymentGateway.createPaymentUrl() dòng 78
                orderInfo(order), safeIp(ipAddr), txn.getProviderCreateDate(), PaymentDateTimeUtil.toVnp(expire))); // mô tả, IP, ngày tạo, ngày hết hạn → PaymentService.orderInfo() dòng 677 → PaymentService.safeIp() dòng 684 → PaymentDateTimeUtil.toVnp() dòng 30
    }

    // ------------------------------------------------------------------ IPN

    // ===== NHẬN IPN TỪ VNPAY =====
    // Gọi từ VNPayPaymentController (GET /vnpay/ipn)
    // VNPay gọi server-to-server. Không cần đăng nhập nhưng bắt buộc chữ ký hợp lệ.
    public IpnResponse handleIpn(Map<String, String> params) { // params = tham số VNPay gửi
        Long logId = callbackLog.received("IPN", params); // ghi nhật ký callback → PaymentCallbackLogService.received() dòng 33
        if (!gateway.verifyCallback(params)) { // sai chữ ký → VNPaySandboxPaymentGateway.verifyCallback() dòng 103
            log.warn("[SECURITY][VNPay Sandbox IPN] Sai chữ ký, txnRef={}", params.get("vnp_TxnRef")); // cảnh báo bảo mật
            callbackLog.finish(logId, "INVALID_SIGNATURE", "Chữ ký không hợp lệ"); // cập nhật nhật ký → PaymentCallbackLogService.finish() dòng 55
            return new IpnResponse("97", "Invalid Checksum"); // trả mã 97
        }
        try { // thử xử lý
            IpnResponse r = self.processIpn(params); // xử lý qua proxy (processIpn trong transaction) → PaymentService.processIpn() dòng 141
            callbackLog.finish(logId, "00".equals(r.rspCode()) ? "PROCESSED" : ("02".equals(r.rspCode()) ? "DUPLICATE" : "REJECTED"), r.message()); // cập nhật nhật ký theo mã → PaymentCallbackLogService.finish() dòng 55
            return r; // trả phản hồi
        } catch (Exception e) { // lỗi
            log.error("[VNPay Sandbox IPN] Lỗi xử lý txnRef={}: {}", params.get("vnp_TxnRef"), e.getMessage()); // ghi lỗi
            callbackLog.finish(logId, "ERROR", e.getMessage()); // cập nhật nhật ký → PaymentCallbackLogService.finish() dòng 55
            return new IpnResponse("99", "Unknown error"); // trả mã 99
        }
    }

    // ===== XỬ LÝ IPN ĐÃ ĐÚNG CHỮ KÝ =====
    // Gọi từ handleIpn() qua self
    // Xử lý IPN đã đúng chữ ký: kiểm tra merchant, giao dịch, số tiền, trạng thái rồi ghi nhận kết quả (idempotent).
    @Transactional // giao dịch DB
    public IpnResponse processIpn(Map<String, String> p) { // p = tham số VNPay
        if (!gateway.merchantCode().equals(p.get("vnp_TmnCode"))) { // sai mã merchant → VNPaySandboxPaymentGateway.merchantCode() dòng 70
            log.warn("[SECURITY][VNPay Sandbox IPN] Sai mã merchant cho txnRef={}", p.get("vnp_TxnRef")); // cảnh báo
            return new IpnResponse("99", "Invalid merchant"); // trả mã 99
        }
        Optional<PaymentTransaction> found = transactions.findByTxnRefForUpdate( // khoá ghi giao dịch theo mã → PaymentTransactionRepository.findByTxnRefForUpdate() dòng 26
                PaymentProperties.PROVIDER, PaymentProperties.ENVIRONMENT, p.get("vnp_TxnRef")); // tham số
        if (found.isEmpty()) return new IpnResponse("01", "Order not found"); // không có -> mã 01
        PaymentTransaction txn = found.get(); // giao dịch
        PaymentGateway.GatewayResult r = new PaymentGateway.GatewayResult(true, "00", null, p.get("vnp_TxnRef"), // dựng kết quả từ tham số IPN
                p.get("vnp_TmnCode"), p.get("vnp_ResponseCode"), p.get("vnp_TransactionStatus"), p.get("vnp_TransactionNo"), // mã phản hồi, trạng thái, mã VNPay
                p.get("vnp_BankCode"), PaymentAmountUtil.fromVnpAmount(p.get("vnp_Amount")), p.get("vnp_PayDate")); // ngân hàng, số tiền, ngày thanh toán → PaymentAmountUtil.fromVnpAmount() dòng 22

        if (r.amountVnd() == null || !r.amountVnd().equals(txn.getExpectedAmount())) { // sai số tiền
            markAmountMismatch(txn, r); // đánh dấu cần đối soát → PaymentService.markAmountMismatch() dòng 391
            return new IpnResponse("04", "Invalid amount"); // trả mã 04
        }
        if (!canApply(txn, r)) return new IpnResponse("02", "Order already confirmed"); // đã xử lý rồi -> mã 02 → PaymentService.canApply() dòng 303
        applyResult(txn, r, null, BillingActor.VNPAY_IPN); // ghi nhận kết quả (applyResult) → PaymentService.applyResult() dòng 314
        return new IpnResponse("00", "Confirm Success"); // trả mã 00
    }

    // ------------------------------------------------------------------ Return URL

    // ===== XỬ LÝ RETURN URL (HỌC VIÊN QUAY VỀ TỪ VNPAY) =====
    // Gọi từ VNPayPaymentController (GET /vnpay/return)
    // Return URL: xác minh chữ ký rồi đối soát bằng QueryDR (phương án dùng được trên localhost khi VNPay không gọi
    // được IPN). Trả về mã đơn để hiển thị, hoặc null nếu dữ liệu không hợp lệ.
    public String handleReturn(Map<String, String> params, String ipAddr) { // params, IP khách
        Long logId = callbackLog.received("RETURN", params); // ghi nhật ký → PaymentCallbackLogService.received() dòng 33
        if (!gateway.verifyCallback(params)) { // sai chữ ký → VNPaySandboxPaymentGateway.verifyCallback() dòng 103
            log.warn("[SECURITY][VNPay Sandbox Return] Sai chữ ký, txnRef={}", params.get("vnp_TxnRef")); // cảnh báo
            callbackLog.finish(logId, "INVALID_SIGNATURE", "Chữ ký không hợp lệ"); // cập nhật nhật ký → PaymentCallbackLogService.finish() dòng 55
            return null; // trả null
        }
        Optional<PaymentTransaction> txn = transactions.findByProviderTxnRef(params.get("vnp_TxnRef")); // tìm giao dịch → PaymentTransactionRepository.findByProviderTxnRef() dòng 35
        if (txn.isEmpty()) { // không có
            callbackLog.finish(logId, "REJECTED", "Không tìm thấy giao dịch"); // cập nhật nhật ký → PaymentCallbackLogService.finish() dòng 55
            return null; // trả null
        }
        if (txn.get().isPending()) { // giao dịch đang chờ
            try { // thử
                // Ghi nhận tín hiệu từ Return URL (chỉ để không hết hạn nhầm đơn đã trả tiền; không kích hoạt Premium).
                self.recordReturnResult(txn.get().getId(), params.get("vnp_ResponseCode"), params.get("vnp_TransactionStatus")); // lưu mã kết quả từ Return URL → PaymentService.recordReturnResult() dòng 234
                self.reconcile(txn.get().getId(), ipAddr, params.get("vnp_ResponseCode"), BillingActor.SYSTEM, true); // đối soát ngay bằng QueryDR (reconcile) → PaymentService.reconcile() dòng 255
            } catch (Exception e) { // lỗi
                log.warn("[VNPay Sandbox] Đối soát sau Return URL thất bại: {}", e.getMessage()); // cảnh báo
            }
        }
        String note = null; // ghi chú
        if (props.isAcceptSignedReturn()) { // cấu hình cho phép tin Return URL có chữ ký → PaymentProperties.isAcceptSignedReturn() dòng 60
            try { // thử
                note = self.confirmFromSignedReturn(params); // xác nhận từ Return URL → PaymentService.confirmFromSignedReturn() dòng 208
            } catch (Exception e) { // lỗi
                log.warn("[VNPay Sandbox] Không xác nhận được từ Return URL: {}", e.getMessage()); // cảnh báo
                note = "Lỗi xác nhận từ Return URL"; // ghi chú
            }
        }
        callbackLog.finish(logId, "PROCESSED", note); // cập nhật nhật ký → PaymentCallbackLogService.finish() dòng 55
        return txn.get().getOrder().getOrderCode(); // trả mã đơn để controller chuyển tới trang kết quả
    }

    // ===== XÁC NHẬN TỪ RETURN URL CÓ CHỮ KÝ =====
    // Gọi từ handleReturn() qua self
    // Chỉ chạy khi VNPAY_ACCEPT_SIGNED_RETURN=true. Chữ ký Return URL đã được kiểm tra ở handleReturn; ở đây kiểm tra thêm
    // merchant, số tiền, trạng thái giao dịch rồi ghi nhận kết quả giống IPN (cùng transaction, cùng khóa ghi, idempotent).
    @Transactional // giao dịch DB
    public String confirmFromSignedReturn(Map<String, String> p) { // p = tham số
        if (!gateway.verifyCallback(p)) return "Sai chữ ký"; // kiểm chữ ký lại → VNPaySandboxPaymentGateway.verifyCallback() dòng 103
        if (!gateway.merchantCode().equals(p.get("vnp_TmnCode"))) return "Sai mã merchant"; // sai merchant → VNPaySandboxPaymentGateway.merchantCode() dòng 70
        Optional<PaymentTransaction> found = transactions.findByTxnRefForUpdate( // khoá ghi giao dịch → PaymentTransactionRepository.findByTxnRefForUpdate() dòng 26
                PaymentProperties.PROVIDER, PaymentProperties.ENVIRONMENT, p.get("vnp_TxnRef")); // tham số
        if (found.isEmpty()) return "Không tìm thấy giao dịch"; // không có
        PaymentTransaction txn = found.get(); // giao dịch
        PaymentGateway.GatewayResult r = new PaymentGateway.GatewayResult(true, "00", null, p.get("vnp_TxnRef"), // dựng kết quả
                p.get("vnp_TmnCode"), p.get("vnp_ResponseCode"), p.get("vnp_TransactionStatus"), p.get("vnp_TransactionNo"), // mã, trạng thái, mã VNPay
                p.get("vnp_BankCode"), PaymentAmountUtil.fromVnpAmount(p.get("vnp_Amount")), p.get("vnp_PayDate")); // ngân hàng, số tiền, ngày → PaymentAmountUtil.fromVnpAmount() dòng 22
        if (r.amountVnd() == null || !r.amountVnd().equals(txn.getExpectedAmount())) { // sai số tiền
            markAmountMismatch(txn, r); // đánh dấu cần đối soát → PaymentService.markAmountMismatch() dòng 391
            return "Sai số tiền"; // trả ghi chú
        }
        if (!canApply(txn, r)) return "Giao dịch đã được xử lý"; // đã xử lý → PaymentService.canApply() dòng 303
        BillingActor actor = new BillingActor(null, "VNPay Sandbox (Return URL có chữ ký)", "SYSTEM"); // người thực hiện
        applyResult(txn, r, null, actor); // ghi nhận kết quả → PaymentService.applyResult() dòng 314
        audit.log(actor, "PAYMENT_CONFIRMED_BY_SIGNED_RETURN", "PAYMENT_TRANSACTION", txn.getId(), null, txn.getStatus().name(), // ghi audit log → BillingAuditService.log() dòng 25
                "Xác nhận giao dịch " + txn.getProviderTxnRef() + " bằng dữ liệu Return URL có chữ ký (VNPAY_ACCEPT_SIGNED_RETURN=true)"); // mô tả
        return "Xác nhận bằng Return URL có chữ ký"; // trả ghi chú
    }

    // ===== LƯU MÃ KẾT QUẢ TỪ RETURN URL =====
    // Gọi từ handleReturn() qua self
    // Lưu mã kết quả VNPay ghi trên Return URL (đã kiểm tra chữ ký) để không hết hạn nhầm đơn đã trả tiền.
    @Transactional // giao dịch DB
    public void recordReturnResult(Long txnId, String responseCode, String transactionStatus) { // txnId, mã phản hồi, trạng thái
        PaymentTransaction txn = transactions.findByIdForUpdate(txnId).orElseThrow(); // khoá ghi giao dịch → PaymentTransactionRepository.findByIdForUpdate() dòng 32
        if (!txn.isPending()) return; // không còn chờ thì bỏ
        txn.setReturnResponseCode(cut(responseCode, 10)); // lưu mã phản hồi → PaymentService.cut() dòng 243
        txn.setReturnTransactionStatus(cut(transactionStatus, 10)); // lưu trạng thái → PaymentService.cut() dòng 243
    }

    // Hàm phụ: cắt chuỗi tối đa max ký tự
    // [Luồng] Gọi từ: PaymentService.recordReturnResult() dòng 237, 238
    private static String cut(String s, int max) {
        return s == null ? null : (s.length() <= max ? s : s.substring(0, max)); // cắt
    }

    // ------------------------------------------------------------------ đối soát QueryDR

    // ===== ĐỐI SOÁT QUERYDR =====
    // Gọi từ handleReturn, getPaymentStatus, cancelOrder, expireOrders (qua self)
    // Đối soát một giao dịch bằng API QueryDR của VNPay Sandbox. Chỉ ghi nhận kết quả khi phản hồi có chữ ký hợp lệ.
    // @param responseCodeHint vnp_ResponseCode từ Return URL đã xác minh chữ ký (để phân biệt hủy / thất bại).
    // @param force true = bỏ qua giới hạn tần suất 10 giây.
    @Transactional // giao dịch DB
    public PaymentGateway.GatewayResult reconcile(Long txnId, String ipAddr, String responseCodeHint, BillingActor actor, boolean force) { // txnId, IP, mã gợi ý, người làm, bỏ giới hạn tần suất?
        PaymentTransaction txn = transactions.findByIdForUpdate(txnId) // khoá ghi giao dịch → PaymentTransactionRepository.findByIdForUpdate() dòng 32
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy giao dịch.")); // không có -> lỗi
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        if (!force && txn.getLastQueriedAt() != null && Duration.between(txn.getLastQueriedAt(), now).getSeconds() < 10) { // hỏi chưa đến 10 giây
            return null; // bỏ qua
        }
        txn.setLastQueriedAt(now); // lưu lần hỏi
        SubscriptionOrder order = txn.getOrder(); // đơn
        PaymentGateway.GatewayResult q = gateway.queryTransaction(txn.getProviderTxnRef(), txn.getProviderCreateDate(), // gọi VNPaySandboxPaymentGateway.queryTransaction() dòng 111
                orderInfo(order), safeIp(ipAddr)); // mô tả, IP → PaymentService.orderInfo() dòng 677 → PaymentService.safeIp() dòng 684
        Map<String, String> logParams = new HashMap<>(); // tham số ghi nhật ký
        logParams.put("vnp_TxnRef", txn.getProviderTxnRef()); // mã giao dịch
        logParams.put("vnp_TransactionNo", q.transactionNo()); // mã VNPay
        logParams.put("vnp_ResponseCode", q.apiCode()); // mã API
        logParams.put("vnp_TransactionStatus", q.transactionStatus()); // trạng thái
        Long logId = callbackLog.received("QUERY", logParams); // ghi nhật ký QUERY → PaymentCallbackLogService.received() dòng 33
        if (!q.queryOk()) { // truy vấn thất bại
            callbackLog.finish(logId, "REJECTED", q.message()); // cập nhật nhật ký → PaymentCallbackLogService.finish() dòng 55
            return q; // trả kết quả
        }
        if (q.tmnCode() != null && !q.tmnCode().isBlank() && !gateway.merchantCode().equals(q.tmnCode())) { // sai merchant → VNPaySandboxPaymentGateway.merchantCode() dòng 70
            callbackLog.finish(logId, "REJECTED", "Sai mã merchant"); // cập nhật nhật ký → PaymentCallbackLogService.finish() dòng 55
            return q; // trả kết quả
        }
        if ("01".equals(q.transactionStatus())) { // giao dịch chưa hoàn tất
            callbackLog.finish(logId, "PROCESSED", "Giao dịch chưa hoàn tất"); // cập nhật nhật ký → PaymentCallbackLogService.finish() dòng 55
            return q; // chưa hoàn tất: giữ trạng thái đang xác minh
        }
        if (q.isSuccess() && (q.amountVnd() == null || !q.amountVnd().equals(txn.getExpectedAmount()))) { // thành công nhưng sai số tiền → PaymentGateway.GatewayResult.isSuccess() dòng 47
            markAmountMismatch(txn, q); // đánh dấu cần đối soát → PaymentService.markAmountMismatch() dòng 391
            callbackLog.finish(logId, "PROCESSED", "Sai số tiền"); // cập nhật nhật ký → PaymentCallbackLogService.finish() dòng 55
            return q; // trả kết quả
        }
        if (canApply(txn, q)) { // được phép áp dụng → PaymentService.canApply() dòng 303
            applyResult(txn, q, responseCodeHint, actor); // ghi nhận kết quả → PaymentService.applyResult() dòng 314
            if (!"SYSTEM".equals(actor.role())) { // người làm không phải hệ thống
                audit.log(actor, "PAYMENT_RECONCILED", "PAYMENT_TRANSACTION", txn.getId(), null, txn.getStatus().name(), // ghi audit log → BillingAuditService.log() dòng 25
                        "Đối soát VNPay Sandbox giao dịch " + txn.getProviderTxnRef()); // mô tả
            }
        }
        callbackLog.finish(logId, "PROCESSED", null); // cập nhật nhật ký → PaymentCallbackLogService.finish() dòng 55
        return q; // trả kết quả
    }

    // Hàm phụ: kết quả này có được áp dụng không
    // Không ghi đè SUCCESS; chỉ áp dụng cho giao dịch đang chờ, hoặc thanh toán thành công đến muộn (để đưa vào đối soát).
    // [Luồng] Gọi từ: PaymentService.processIpn() dòng 158, PaymentService.confirmFromSignedReturn() dòng 222, PaymentService.reconcile() dòng 289
    private boolean canApply(PaymentTransaction txn, PaymentGateway.GatewayResult r) {
        if (txn.getStatus() == PaymentStatus.PENDING) return true; // đang chờ -> được
        // Đơn đang "cần đối soát" chỉ vì chờ xác nhận chính thức: IPN / QueryDR thành công đến muộn vẫn được áp dụng.
        if (r.isSuccess() && txn.isAwaitingConfirmation()) return true; // đang chờ xác nhận chính thức -> được → PaymentGateway.GatewayResult.isSuccess() dòng 47
        return r.isSuccess() && (txn.getStatus() == PaymentStatus.EXPIRED || txn.getStatus() == PaymentStatus.CANCELLED // thành công đến muộn sau khi hết hạn / huỷ / thất bại → PaymentGateway.GatewayResult.isSuccess() dòng 47
                || txn.getStatus() == PaymentStatus.FAILED); // -> được (để đưa vào đối soát)
    }

    // ===== Hàm phụ: GHI NHẬN KẾT QUẢ THANH TOÁN =====
    // Gọi từ processIpn, confirmFromSignedReturn, reconcile
    // Ghi nhận kết quả đã xác thực. Gọi trong transaction, giao dịch đã bị khóa ghi.
    private void applyResult(PaymentTransaction txn, PaymentGateway.GatewayResult r, String responseCodeHint, BillingActor actor) { // txn = giao dịch, r = kết quả, mã gợi ý, người làm
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        txn.setResponseCode(r.responseCode()); // mã phản hồi
        txn.setTransactionStatus(r.transactionStatus()); // trạng thái giao dịch
        if (r.transactionNo() != null && !r.transactionNo().isBlank() && !"0".equals(r.transactionNo())) { // có mã giao dịch VNPay
            txn.setProviderTransactionNo(r.transactionNo()); // lưu
        }
        if (r.bankCode() != null) txn.setBankCode(r.bankCode()); // ngân hàng
        SubscriptionOrder order = orders.findByIdForUpdate(txn.getOrder().getId()).orElseThrow(); // khoá ghi đơn → SubscriptionOrderRepository.findByIdForUpdate() dòng 30

        if (r.isSuccess()) { // thanh toán thành công → PaymentGateway.GatewayResult.isSuccess() dòng 47
            boolean awaiting = txn.isAwaitingConfirmation() && order.getStatus() == OrderStatus.REQUIRES_REVIEW; // đơn đang chờ xác nhận chính thức
            LocalDateTime paidAt = Optional.ofNullable(PaymentDateTimeUtil.fromVnp(r.payDate())).orElse(now); // thời điểm thanh toán → PaymentDateTimeUtil.fromVnp() dòng 37
            txn.setPaidAmount(r.amountVnd()); // số tiền đã trả
            txn.setPaidAt(paidAt); // thời điểm
            if (order.getStatus() == OrderStatus.PENDING_PAYMENT || awaiting) { // đơn còn chờ thanh toán (hoặc chờ xác nhận)
                txn.setStatus(PaymentStatus.SUCCESS); // -> SUCCESS
                txn.setFailureReason(null); // xoá lý do lỗi
                order.setStatus(OrderStatus.PAID); // đơn -> PAID
                order.setPaidAt(paidAt); // thời điểm trả
                orders.save(order); // UPDATE đơn
                transactions.saveAndFlush(txn); // UPDATE giao dịch
                userSubscriptionService.activateOrRenew(order); // cấp / gia hạn Premium qua UserSubscriptionService.activateOrRenew() dòng 72
                audit.log(actor, "PAYMENT_SUCCESS", "SUBSCRIPTION_ORDER", order.getId(), null, // ghi audit log → BillingAuditService.log() dòng 25
                        PaymentAmountUtil.format(r.amountVnd()), "Thanh toán thử nghiệm thành công đơn " + order.getOrderCode() // số tiền, mô tả → PaymentAmountUtil.format() dòng 36
                                + " (mã VNPay " + txn.getProviderTransactionNo() + ")"); // mã VNPay
                Long userId = order.getUserId(); // học viên
                String msg = "Đơn " + order.getOrderCode() + " – " + order.getPlanNameSnapshot() + " đã thanh toán thử nghiệm thành công " // nội dung thông báo
                        + PaymentAmountUtil.format(r.amountVnd()) + " (VNPay Sandbox, không phát sinh tiền thật)."; // ghi chú Sandbox → PaymentAmountUtil.format() dòng 36
                String link = "/subscription/payment/result?orderCode=" + order.getOrderCode(); // link
                notifier.afterCommit(() -> notifier.notifyUser(userId, "PAYMENT_SUCCESS", "Thanh toán thử nghiệm thành công", msg, link)); // gửi thông báo sau commit → SubscriptionNotifier.afterCommit() dòng 34 → SubscriptionNotifier.notifyUser() dòng 58
            } else { // đơn đã ở trạng thái khác
                txn.setStatus(PaymentStatus.REQUIRES_REVIEW); // giao dịch -> cần đối soát
                txn.setFailureReason(order.getStatus() == OrderStatus.PAID // lý do
                        ? "Đơn đã được thanh toán bởi một giao dịch khác – cần đối soát." // đã có giao dịch khác thanh toán
                        : "VNPay báo thanh toán thành công sau khi đơn đã " + order.getStatus().getLabel().toLowerCase() + " – cần đối soát."); // hoặc đơn đã hết hạn / huỷ
                if (order.getStatus() != OrderStatus.PAID && order.getStatus() != OrderStatus.REFUNDED) { // đơn chưa thanh toán / hoàn tiền
                    order.setStatus(OrderStatus.REQUIRES_REVIEW); // -> cần đối soát
                    orders.save(order); // UPDATE
                }
                audit.log(actor, "PAYMENT_REQUIRES_REVIEW", "PAYMENT_TRANSACTION", txn.getId(), null, null, // ghi audit log → BillingAuditService.log() dòng 25
                        txn.getFailureReason() + " Đơn " + order.getOrderCode()); // mô tả
            }
            return; // xong
        }

        String code = r.responseCode(); // mã phản hồi
        if ("07".equals(code)) { // mã 07 (nghi ngờ)
            // VNPay: trừ tiền thành công nhưng giao dịch bị nghi ngờ – không cấp Premium, chờ đối soát.
            txn.setStatus(PaymentStatus.REQUIRES_REVIEW); // -> cần đối soát
            txn.setFailureReason(describe(code)); // lý do → PaymentService.describe() dòng 692
            if (order.getStatus() == OrderStatus.PENDING_PAYMENT) order.setStatus(OrderStatus.REQUIRES_REVIEW); // đơn -> cần đối soát
            audit.log(actor, "PAYMENT_REQUIRES_REVIEW", "PAYMENT_TRANSACTION", txn.getId(), null, null, describe(code)); // ghi audit log → BillingAuditService.log() dòng 25 → PaymentService.describe() dòng 692
            return; // xong
        }
        String reasonCode = responseCodeHint != null && !"00".equals(responseCodeHint) && !"00".equals(code) ? responseCodeHint : code; // ưu tiên mã từ Return URL để phân biệt huỷ / thất bại
        PaymentStatus status = "24".equals(reasonCode) ? PaymentStatus.CANCELLED // 24 = huỷ
                : "11".equals(reasonCode) ? PaymentStatus.EXPIRED : PaymentStatus.FAILED; // 11 = hết hạn, còn lại = thất bại
        if (txn.getStatus() != PaymentStatus.PENDING) return; // kết quả thất bại đến muộn: giữ nguyên
        txn.setStatus(status); // đặt trạng thái
        txn.setFailureReason(describe(reasonCode)); // lý do → PaymentService.describe() dòng 692
        // Chính sách thử lại: đơn vẫn chờ thanh toán đến khi hết hạn để học viên thử lại.
        if (order.getStatus() == OrderStatus.PENDING_PAYMENT && order.isExpiredAt(now)) { // đơn đã quá hạn
            order.setStatus(OrderStatus.EXPIRED); // -> EXPIRED
        }
        audit.log(actor, status == PaymentStatus.CANCELLED ? "PAYMENT_CANCELLED" : "PAYMENT_FAILED", "PAYMENT_TRANSACTION", // ghi audit log → BillingAuditService.log() dòng 25
                txn.getId(), null, null, "Đơn " + order.getOrderCode() + ": " + describe(reasonCode)); // mô tả → PaymentService.describe() dòng 692
        if (status == PaymentStatus.FAILED) { // thất bại
            Long userId = order.getUserId(); // học viên
            String msg = "Đơn " + order.getOrderCode() + ": " + describe(reasonCode) + " Bạn có thể thử thanh toán lại."; // nội dung → PaymentService.describe() dòng 692
            String link = "/subscription/payment/" + order.getOrderCode(); // link thanh toán lại
            notifier.afterCommit(() -> notifier.notifyUser(userId, "PAYMENT_FAILED", "Thanh toán thử nghiệm thất bại", msg, link)); // gửi thông báo sau commit → SubscriptionNotifier.afterCommit() dòng 34 → SubscriptionNotifier.notifyUser() dòng 58
        }
    }

    // Hàm phụ: số tiền VNPay trả khác đơn -> cần đối soát
    // [Luồng] Gọi từ: PaymentService.processIpn() dòng 155, PaymentService.confirmFromSignedReturn() dòng 219, PaymentService.reconcile() dòng 285
    private void markAmountMismatch(PaymentTransaction txn, PaymentGateway.GatewayResult r) {
        if (txn.getStatus() == PaymentStatus.SUCCESS) return; // đã SUCCESS thì giữ
        txn.setStatus(PaymentStatus.REQUIRES_REVIEW); // -> cần đối soát
        txn.setPaidAmount(r.amountVnd()); // số tiền thực trả
        txn.setResponseCode(r.responseCode()); // mã phản hồi
        txn.setTransactionStatus(r.transactionStatus()); // trạng thái
        if (r.transactionNo() != null && !"0".equals(r.transactionNo())) txn.setProviderTransactionNo(r.transactionNo()); // mã VNPay
        txn.setFailureReason("Số tiền VNPay trả về (" + PaymentAmountUtil.format(r.amountVnd()) + ") khác số tiền đơn hàng (" // lý do → PaymentAmountUtil.format() dòng 36
                + PaymentAmountUtil.format(txn.getExpectedAmount()) + ")."); // số tiền đơn → PaymentAmountUtil.format() dòng 36
        SubscriptionOrder order = orders.findByIdForUpdate(txn.getOrder().getId()).orElseThrow(); // khoá ghi đơn → SubscriptionOrderRepository.findByIdForUpdate() dòng 30
        if (order.getStatus() == OrderStatus.PENDING_PAYMENT) order.setStatus(OrderStatus.REQUIRES_REVIEW); // đơn -> cần đối soát
        audit.log(BillingActor.VNPAY_IPN, "PAYMENT_REQUIRES_REVIEW", "PAYMENT_TRANSACTION", txn.getId(), // ghi audit log → BillingAuditService.log() dòng 25
                String.valueOf(txn.getExpectedAmount()), String.valueOf(r.amountVnd()), txn.getFailureReason()); // số tiền cũ / mới, lý do
    }

    // ------------------------------------------------------------------ trạng thái / hủy / hết hạn

    // ===== TRẠNG THÁI THANH TOÁN (POLLING) =====
    // Gọi từ SubscriptionController, VNPayPaymentController (trang kết quả gọi định kỳ)
    // Polling từ trang kết quả: chỉ đọc trạng thái trong DB; nếu đang chờ thì thử đối soát QueryDR (giới hạn 10 giây/lần).
    public PaymentStatusDTO getPaymentStatus(String orderCode, Long userId, String ipAddr) { // orderCode, userId, IP
        SubscriptionOrder order = orderService.getOrderForUser(orderCode, userId); // lấy đơn của học viên → SubscriptionOrderService.getOrderForUser() dòng 123
        if (order.isPendingPayment() && gateway.isConfigured()) { // đơn đang chờ và đã cấu hình VNPay → VNPaySandboxPaymentGateway.isConfigured() dòng 56
            for (PaymentTransaction t : orderService.getAttempts(order.getId())) { // các lần thanh toán → SubscriptionOrderService.getAttempts() dòng 141
                if (t.isPending() && Duration.between(t.getCreatedAt(), PaymentDateTimeUtil.now()).getSeconds() >= 5) { // đang chờ và đã quá 5 giây → PaymentDateTimeUtil.now() dòng 23
                    try { // thử
                        self.reconcile(t.getId(), ipAddr, null, BillingActor.SYSTEM, false); // đối soát (giới hạn 10 giây) → PaymentService.reconcile() dòng 255
                    } catch (Exception e) { // lỗi
                        log.debug("Đối soát khi polling thất bại: {}", e.getMessage()); // ghi debug
                    }
                    break; // chỉ đối soát 1 lần
                }
            }
            order = orderService.getOrderForUser(orderCode, userId); // đọc lại đơn sau đối soát → SubscriptionOrderService.getOrderForUser() dòng 123
        }
        return toStatus(order, orderService.getAttempts(order.getId())); // chuyển sang DTO trạng thái (toStatus) → PaymentService.toStatus() dòng 432 → SubscriptionOrderService.getAttempts() dòng 141
    }

    // ===== ĐỔI SANG TRẠNG THÁI HIỂN THỊ =====
    // Gọi từ getPaymentStatus() và SubscriptionController
    // Đổi trạng thái đơn + lần thanh toán thành trạng thái hiển thị (SUCCESS, VERIFYING, FAILED...) cho trang kết quả.
    public PaymentStatusDTO toStatus(SubscriptionOrder order, List<PaymentTransaction> attempts) { // order = đơn, attempts = các lần thanh toán
        PaymentTransaction latest = attempts.isEmpty() ? null : attempts.get(0); // lần mới nhất
        PaymentTransaction success = attempts.stream().filter(t -> t.getStatus() == PaymentStatus.SUCCESS).findFirst().orElse(null); // lần thành công
        String state; // trạng thái hiển thị
        boolean finalState = true; // đã kết thúc (dừng polling)
        boolean canRetry = false; // cho thử lại
        String message; // thông điệp
        switch (order.getStatus()) { // theo trạng thái đơn
            case PAID -> { // đã thanh toán
                state = "SUCCESS"; // SUCCESS
                message = "Thanh toán thử nghiệm thành công. Premium đã được kích hoạt."; // thông điệp
            }
            case REQUIRES_REVIEW -> { // cần đối soát
                state = "REQUIRES_REVIEW"; // REQUIRES_REVIEW
                message = latest != null && latest.isAwaitingConfirmation() // đang chờ xác nhận chính thức
                        ? "VNPay đã báo thanh toán thành công nhưng chưa gửi xác nhận chính thức. Premium sẽ tự kích hoạt khi nhận được " // thông điệp
                          + "xác nhận (IPN) hoặc khi ban quản trị đối soát thành công."
                        : "Giao dịch cần được đối soát. Ban quản trị sẽ kiểm tra với VNPay Sandbox; Premium chưa được kích hoạt."; // cần đối soát
            }
            case CANCELLED -> { // đã huỷ
                state = "CANCELLED"; // CANCELLED
                message = "Đơn hàng đã được hủy."; // thông điệp
            }
            case REFUNDED -> { // hoàn tiền
                state = "REFUNDED"; // REFUNDED
                message = "Đơn hàng đã được hoàn tiền. Thời hạn Premium từ đơn này đã được thu hồi."; // thông điệp
            }
            case EXPIRED -> { // hết hạn
                state = "EXPIRED"; // EXPIRED
                message = "Đơn hàng đã hết hạn thanh toán. Vui lòng tạo đơn mới."; // thông điệp
            }
            case FAILED -> { // thất bại
                state = "FAILED"; // FAILED
                message = "Thanh toán thất bại."; // thông điệp
            }
            default -> { // đơn đang chờ thanh toán
                boolean orderOpen = !order.isExpiredAt(PaymentDateTimeUtil.now()); // đơn còn hạn → PaymentDateTimeUtil.now() dòng 23
                if (latest == null) { // chưa thanh toán lần nào
                    state = "PENDING"; // PENDING
                    message = "Đơn hàng đang chờ thanh toán."; // thông điệp
                    canRetry = orderOpen; // cho thử nếu còn hạn
                } else if (latest.isPending()) { // đang chờ kết quả
                    state = "VERIFYING"; // VERIFYING
                    finalState = false; // chưa kết thúc
                    message = latest.isReturnReportedSuccess() // VNPay đã báo thành công trên Return URL
                            ? "VNPay đã báo thanh toán thành công. Hệ thống đang chờ xác nhận chính thức từ VNPay (IPN) " // thông điệp
                              + "trước khi kích hoạt Premium. Bạn có thể đóng trang này, Premium sẽ tự kích hoạt khi có xác nhận."
                            : "Giao dịch đang được xác minh. Vui lòng chờ trong giây lát."; // hoặc đang xác minh
                } else if (latest.getStatus() == PaymentStatus.CANCELLED) { // đã huỷ trên VNPay
                    state = "CANCELLED"; // CANCELLED
                    message = "Bạn đã hủy thanh toán trên VNPay Sandbox. Premium chưa được kích hoạt."; // thông điệp
                    canRetry = orderOpen; // cho thử lại
                } else if (latest.getStatus() == PaymentStatus.EXPIRED) { // hết hạn phiên
                    state = "EXPIRED"; // EXPIRED
                    message = "Phiên thanh toán đã hết hạn. Premium chưa được kích hoạt."; // thông điệp
                    canRetry = orderOpen; // cho thử lại
                } else { // thất bại
                    state = "FAILED"; // FAILED
                    message = "Thanh toán thất bại. Premium chưa được kích hoạt."; // thông điệp
                    canRetry = orderOpen; // cho thử lại
                }
            }
        }
        PaymentTransaction shown = success != null ? success : latest; // giao dịch hiển thị
        String premiumStart = null; // ngày bắt đầu Premium
        String premiumEnd = null; // ngày hết hạn
        if (order.getStatus() == OrderStatus.PAID) { // đã thanh toán
            Optional<UserSubscription> sub = access.getValidSubscription(order.getUserId()); // Premium hiện tại → SubscriptionAccessService.getValidSubscription() dòng 44
            if (sub.isPresent()) { // có
                premiumStart = PaymentDateTimeUtil.display(sub.get().getStartsAt()); // bắt đầu → PaymentDateTimeUtil.display() dòng 49
                premiumEnd = sub.get().getEndsAt() == null ? "Không thời hạn" : PaymentDateTimeUtil.display(sub.get().getEndsAt()); // hết hạn → PaymentDateTimeUtil.display() dòng 49
            }
        }
        return new PaymentStatusDTO(order.getOrderCode(), state, finalState, message, order.getStatus().name(), // dựng PaymentStatusDTO
                shown == null ? null : shown.getStatus().name(), order.getPlanNameSnapshot(), order.getTotalAmount(), // trạng thái giao dịch, gói, số tiền
                PaymentAmountUtil.format(order.getTotalAmount()), shown == null ? null : shown.getProviderTransactionNo(), // số tiền chữ, mã VNPay → PaymentAmountUtil.format() dòng 36
                shown == null || shown.getPaidAt() == null ? null : PaymentDateTimeUtil.display(shown.getPaidAt()), // thời điểm trả → PaymentDateTimeUtil.display() dòng 49
                premiumStart, premiumEnd, shown == null ? null : shown.getFailureReason(), canRetry); // Premium, lý do lỗi, cho thử lại
    }

    // ===== HỌC VIÊN HUỶ ĐƠN =====
    // Gọi từ SubscriptionController
    // Học viên hủy đơn chưa thanh toán. Trước khi hủy, đối soát các lần thanh toán đang chờ để tránh hủy nhầm đơn đã trả.
    public void cancelOrder(String orderCode, Long userId, String ipAddr) { // orderCode, userId, IP
        SubscriptionOrder order = orderService.getOrderForUser(orderCode, userId); // lấy đơn của học viên → SubscriptionOrderService.getOrderForUser() dòng 123
        if (!order.isPendingPayment()) throw new IllegalStateException("Chỉ hủy được đơn hàng đang chờ thanh toán."); // chỉ đơn đang chờ
        if (gateway.isConfigured()) { // đã cấu hình VNPay → VNPaySandboxPaymentGateway.isConfigured() dòng 56
            for (PaymentTransaction t : orderService.getAttempts(order.getId())) { // các lần thanh toán → SubscriptionOrderService.getAttempts() dòng 141
                if (t.isPending()) { // đang chờ
                    try { // thử
                        self.reconcile(t.getId(), ipAddr, null, BillingActor.SYSTEM, true); // đối soát trước khi huỷ → PaymentService.reconcile() dòng 255
                    } catch (Exception e) { // lỗi
                        log.debug("Đối soát trước khi hủy thất bại: {}", e.getMessage()); // ghi debug
                    }
                }
            }
        }
        self.doCancel(order.getId(), userId); // huỷ trong transaction (doCancel) → PaymentService.doCancel() dòng 536
    }

    // ===== HUỶ ĐƠN (TRONG TRANSACTION) =====
    // Gọi từ cancelOrder() qua self
    // Hủy đơn trong transaction (khóa ghi đơn); các lần thanh toán đang chờ chuyển sang CANCELLED.
    @Transactional // giao dịch DB
    public void doCancel(Long orderId, Long userId) { // orderId, userId
        SubscriptionOrder order = orders.findByIdForUpdate(orderId).orElseThrow(); // khoá ghi đơn → SubscriptionOrderRepository.findByIdForUpdate() dòng 30
        if (!userId.equals(order.getUserId())) throw new NoSuchElementException("Không tìm thấy đơn hàng."); // không phải đơn của mình
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) { // đơn vừa đổi trạng thái
            throw new IllegalStateException("Đơn hàng vừa được cập nhật trạng thái (" + order.getStatus().getLabel() + "), không thể hủy."); // báo lỗi
        }
        order.setStatus(OrderStatus.CANCELLED); // -> CANCELLED
        order.setCancelledAt(PaymentDateTimeUtil.now()); // thời điểm huỷ → PaymentDateTimeUtil.now() dòng 23
        for (PaymentTransaction t : transactions.findByOrder_IdAndStatus(orderId, PaymentStatus.PENDING)) { // giao dịch đang chờ → PaymentTransactionRepository.findByOrder_IdAndStatus() dòng 42
            t.setStatus(PaymentStatus.CANCELLED); // -> CANCELLED
            t.setFailureReason("Học viên hủy đơn hàng trên HOT TOPIK."); // lý do
        }
        audit.log(new BillingActor(userId, "Học viên #" + userId, "STUDENT"), "PAYMENT_CANCELLED", "SUBSCRIPTION_ORDER", // ghi audit log → BillingAuditService.log() dòng 25
                orderId, null, null, "Học viên hủy đơn " + order.getOrderCode()); // mô tả
    }

    // ===== JOB: XỬ LÝ ĐƠN HẾT HẠN =====
    // Mỗi phút: đơn quá hạn (thêm 5 phút chờ IPN đến muộn) được đối soát rồi chuyển EXPIRED nếu vẫn chưa thanh toán.
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Scheduled(fixedDelay = 60_000, initialDelay = 45_000) // chạy mỗi 60 giây (chờ 45 giây sau khởi động)
    public void expireOrders() { // hàm
        List<SubscriptionOrder> due; // các đơn đến hạn
        try { // thử truy vấn
            due = orders.findTop100ByStatusAndExpiresAtBeforeOrderByExpiresAtAsc(OrderStatus.PENDING_PAYMENT, // tối đa 100 đơn chờ đã quá hạn → SubscriptionOrderRepository.findTop100ByStatusAndExpiresAtBeforeOrderByExpiresAtAsc() dòng 43
                    PaymentDateTimeUtil.now().minusMinutes(5)); // thêm 5 phút chờ IPN đến muộn → PaymentDateTimeUtil.now() dòng 23
        } catch (Exception e) { // lỗi
            log.debug("Bỏ qua kiểm tra đơn hết hạn: {}", e.getMessage()); // ghi debug
            return; // bỏ qua
        }
        for (SubscriptionOrder o : due) { // duyệt
            try { // thử
                if (gateway.isConfigured()) { // đã cấu hình VNPay → VNPaySandboxPaymentGateway.isConfigured() dòng 56
                    for (PaymentTransaction t : transactions.findByOrder_IdAndStatus(o.getId(), PaymentStatus.PENDING)) { // giao dịch đang chờ → PaymentTransactionRepository.findByOrder_IdAndStatus() dòng 42
                        self.reconcile(t.getId(), "127.0.0.1", null, BillingActor.SYSTEM, true); // đối soát lần cuối → PaymentService.reconcile() dòng 255
                    }
                }
                self.expireOrder(o.getId()); // chuyển hết hạn (expireOrder) → PaymentService.expireOrder() dòng 583
            } catch (Exception e) { // lỗi
                log.warn("Không xử lý được đơn hết hạn {}: {}", o.getOrderCode(), e.getMessage()); // cảnh báo
            }
        }
    }

    // ===== CHUYỂN ĐƠN HẾT HẠN =====
    // Gọi từ expireOrders() qua self
    // Chuyển đơn quá hạn sang EXPIRED, hoặc REQUIRES_REVIEW nếu VNPay đã báo thành công trên Return URL.
    @Transactional // giao dịch DB
    public void expireOrder(Long orderId) { // orderId
        SubscriptionOrder order = orders.findByIdForUpdate(orderId).orElseThrow(); // khoá ghi đơn → SubscriptionOrderRepository.findByIdForUpdate() dòng 30
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) return; // không còn chờ thì bỏ
        List<PaymentTransaction> pending = transactions.findByOrder_IdAndStatus(orderId, PaymentStatus.PENDING); // giao dịch đang chờ → PaymentTransactionRepository.findByOrder_IdAndStatus() dòng 42
        boolean reportedPaid = pending.stream().anyMatch(PaymentTransaction::isReturnReportedSuccess); // Return URL đã báo thành công?
        // Khách đã được VNPay báo thành công (Return URL có chữ ký) nhưng chưa có IPN/QueryDR: không hết hạn nhầm,
        // chuyển sang cần đối soát; IPN / QueryDR thành công đến sau vẫn kích hoạt Premium.
        order.setStatus(reportedPaid ? OrderStatus.REQUIRES_REVIEW : OrderStatus.EXPIRED); // đơn -> cần đối soát hoặc EXPIRED
        for (PaymentTransaction t : pending) { // duyệt giao dịch
            if (t.isReturnReportedSuccess()) { // đã báo thành công
                t.setStatus(PaymentStatus.REQUIRES_REVIEW); // -> cần đối soát
                t.setFailureReason("VNPay báo thanh toán thành công trên trang quay về nhưng chưa nhận được xác nhận chính thức " // lý do
                        + "(IPN / QueryDR) – cần đối soát.");
            } else { // còn lại
                t.setStatus(PaymentStatus.EXPIRED); // -> EXPIRED
                t.setFailureReason("Hết thời gian thanh toán."); // lý do
            }
        }
        if (reportedPaid) { // có báo thành công
            audit.log(BillingActor.SYSTEM, "PAYMENT_REQUIRES_REVIEW", "SUBSCRIPTION_ORDER", orderId, null, null, // ghi audit log → BillingAuditService.log() dòng 25
                    "Đơn " + order.getOrderCode() + " chưa xác nhận được qua IPN/QueryDR dù VNPay báo thành công trên Return URL"); // mô tả
        }
    }

    // ------------------------------------------------------------------ quản lý giao dịch

    // ===== TÌM GIAO DỊCH (QUẢN LÝ) =====
    // Gọi từ BillingPageSupport
    // Tìm kiếm giao dịch cho Operation / Admin (từ khóa: mã đơn, mã VNPay, email, tên người mua).
    @Transactional(readOnly = true) // chỉ đọc
    public Page<PaymentTransactionDTO> search(String keyword, PaymentStatus status, Long planId, // từ khoá, trạng thái, gói
                                              LocalDateTime from, LocalDateTime to, int page, int size) { // khoảng thời gian, phân trang
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim(); // từ khoá đã trim
        List<Long> userIds = new ArrayList<>(); // id user khớp từ khoá
        userIds.add(-1L); // tránh IN () rỗng
        if (kw != null) { // có từ khoá
            userRepository.findTop200ByEmailContainingIgnoreCaseOrDisplayNameContainingIgnoreCase(kw, kw) // tìm user theo email / tên → UserRepository.findTop200ByEmailContainingIgnoreCaseOrDisplayNameContainingIgnoreCase() dòng 38
                    .forEach(u -> userIds.add(u.getId())); // thêm id
        }
        Page<PaymentTransaction> result = transactions.search(kw, userIds, status, planId, from, to, // query tìm kiếm → PaymentTransactionRepository.search() dòng 61
                PageRequest.of(Math.max(page, 0), size, Sort.by(Sort.Direction.DESC, "createdAt"))); // mới nhất trước
        return toDTOs(result); // chuyển DTO → PaymentService.toDTOs() dòng 652
    }

    // ===== CHI TIẾT GIAO DỊCH =====
    // Gọi từ BillingPageSupport
    // Chi tiết một giao dịch.
    @Transactional(readOnly = true) // chỉ đọc
    public Optional<PaymentTransactionDTO> getTransaction(Long id) { // id
        return transactions.findDetailById(id).map(t -> toDTOs(List.of(t)).get(0)); // tìm và chuyển DTO → PaymentTransactionRepository.findDetailById() dòng 38 → PaymentService.toDTOs() dòng 652
    }

    // ===== THỐNG KÊ GIAO DỊCH =====
    // Gọi từ BillingPageSupport
    // Thống kê số giao dịch theo trạng thái cho thẻ tóm tắt.
    @Transactional(readOnly = true) // chỉ đọc
    public Map<String, Long> transactionSummary() {
        Map<String, Long> m = new LinkedHashMap<>(); // map kết quả
        m.put("total", transactions.count()); // tổng
        m.put("success", transactions.countByStatus(PaymentStatus.SUCCESS)); // thành công → PaymentTransactionRepository.countByStatus() dòng 46
        m.put("pending", transactions.countByStatus(PaymentStatus.PENDING)); // đang chờ → PaymentTransactionRepository.countByStatus() dòng 46
        m.put("failed", transactions.countByStatus(PaymentStatus.FAILED) + transactions.countByStatus(PaymentStatus.CANCELLED) // thất bại + huỷ → PaymentTransactionRepository.countByStatus() dòng 46
                + transactions.countByStatus(PaymentStatus.EXPIRED)); // + hết hạn → PaymentTransactionRepository.countByStatus() dòng 46
        m.put("review", transactions.countByStatus(PaymentStatus.REQUIRES_REVIEW)); // cần đối soát → PaymentTransactionRepository.countByStatus() dòng 46
        return m; // trả map
    }

    // Hàm phụ: Page giao dịch -> Page DTO
    // [Luồng] Gọi từ: PaymentService.search() dòng 624, PaymentService.getTransaction() dòng 632, PaymentService.toDTOs() dòng 653, RevenueService.getDashboard() dòng 117
    private Page<PaymentTransactionDTO> toDTOs(Page<PaymentTransaction> page) {
        List<PaymentTransactionDTO> list = toDTOs(page.getContent()); // chuyển danh sách → PaymentService.toDTOs() dòng 652
        return new org.springframework.data.domain.PageImpl<>(list, page.getPageable(), page.getTotalElements()); // đóng gói Page
    }

    // Hàm phụ: danh sách giao dịch -> DTO. Gọi cả từ RevenueService
    // [Luồng] Gọi từ: RevenueService.getDashboard() dòng 117, PaymentService.search() dòng 624, PaymentService.getTransaction() dòng 632
    List<PaymentTransactionDTO> toDTOs(List<PaymentTransaction> list) {
        Map<Long, User> users = userRepository.findAllById(list.stream().map(t -> t.getOrder().getUserId()).distinct().toList()) // lấy user của các đơn
                .stream().collect(Collectors.toMap(User::getId, Function.identity())); // map id -> user
        return list.stream().map(t -> { // duyệt
            SubscriptionOrder o = t.getOrder(); // đơn
            User u = users.get(o.getUserId()); // user
            return new PaymentTransactionDTO(t.getId(), o.getOrderCode(), t.getProviderTxnRef(), t.getProviderTransactionNo(), // dựng PaymentTransactionDTO
                    o.getUserId(), u == null ? "—" : u.getDisplayName(), u == null ? "—" : u.getEmail(), // học viên
                    o.getPlanNameSnapshot(), t.getExpectedAmount(), t.getPaidAmount(), t.getBankCode(), t.getResponseCode(), // gói, số tiền, ngân hàng, mã
                    t.getTransactionStatus(), t.getStatus().name(), t.getStatus().getLabel(), o.getStatus().name(), // trạng thái
                    o.getStatus().getLabel(), t.getFailureReason(), t.getPaymentEnvironment(), t.getCreatedAt(), t.getPaidAt()); // lý do, môi trường, thời điểm
        }).toList(); // ra danh sách
    }

    // ------------------------------------------------------------------ helpers

    // Hàm phụ: mô tả đơn gửi VNPay
    // [Luồng] Gọi từ: PaymentService.createPayment() dòng 111, PaymentService.reconcile() dòng 265
    private static String orderInfo(SubscriptionOrder order) {
        // vnp_OrderInfo: tiếng Việt không dấu, không ký tự đặc biệt.
        return "Thanh toan don hang " + order.getOrderCode(); // không dấu
    }

    // Hàm phụ: IP an toàn (IPv6 / trống -> 127.0.0.1)
    // [Luồng] Gọi từ: PaymentService.createPayment() dòng 111, PaymentService.reconcile() dòng 265
    private static String safeIp(String ip) {
        if (ip == null || ip.isBlank() || ip.contains(":")) return "127.0.0.1"; // IP không hợp lệ
        return ip.length() > 45 ? ip.substring(0, 45) : ip; // tối đa 45 ký tự
    }

    // ===== MÃ PHẢN HỒI VNPAY -> MÔ TẢ =====
    // Ý nghĩa mã phản hồi VNPay (theo bảng mã lỗi trong tài liệu VNPay 2.1.0, cần đối chiếu khi tài liệu cập nhật).
    // [Luồng] Gọi từ: PaymentService.applyResult() dòng 364, 366, 374 …
    public static String describe(String code) { // code = vnp_ResponseCode
        if (code == null) return "Không xác định được kết quả giao dịch."; // không có mã
        return switch (code) { // theo mã
            case "00" -> "Giao dịch thành công."; // trường hợp "00"
            case "07" -> "VNPay báo trừ tiền thành công nhưng giao dịch bị nghi ngờ – cần đối soát."; // trường hợp "07"
            case "09" -> "Thẻ/Tài khoản chưa đăng ký dịch vụ InternetBanking."; // trường hợp "09"
            case "10" -> "Xác thực thông tin thẻ/tài khoản không đúng quá 3 lần."; // trường hợp "10"
            case "11" -> "Đã hết hạn chờ thanh toán."; // trường hợp "11"
            case "12" -> "Thẻ/Tài khoản bị khóa."; // trường hợp "12"
            case "13" -> "Nhập sai mật khẩu xác thực giao dịch (OTP)."; // trường hợp "13"
            case "24" -> "Bạn đã hủy giao dịch trên VNPay Sandbox."; // trường hợp "24"
            case "51" -> "Tài khoản không đủ số dư."; // trường hợp "51"
            case "65" -> "Tài khoản đã vượt quá hạn mức giao dịch trong ngày."; // trường hợp "65"
            case "75" -> "Ngân hàng thanh toán đang bảo trì."; // trường hợp "75"
            case "79" -> "Nhập sai mật khẩu thanh toán quá số lần quy định."; // trường hợp "79"
            case "01" -> "Giao dịch chưa hoàn tất."; // trường hợp "01"
            case "02" -> "Giao dịch bị lỗi."; // trường hợp "02"
            default -> "Giao dịch không thành công (mã " + code + ")."; // các trường hợp khác
        };
    }
}
