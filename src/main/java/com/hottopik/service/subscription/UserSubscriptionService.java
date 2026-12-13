package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.dto.subscription.PlanFeatureDTO; // DTO quyền lợi
import com.hottopik.dto.subscription.UserSubscriptionDTO; // DTO gói hiện tại của học viên
import com.hottopik.entity.User; // entity user
import com.hottopik.entity.subscription.*; // entity gói học viên, đơn, lịch sử, trạng thái...
import com.hottopik.repository.UserRepository; // repo user
import com.hottopik.repository.subscription.SubscriptionHistoryRepository; // repo lịch sử Premium
import com.hottopik.repository.subscription.SubscriptionOrderRepository; // repo đơn mua gói
import com.hottopik.repository.subscription.SubscriptionPlanFeatureRepository; // repo quyền lợi theo phiên bản
import com.hottopik.repository.subscription.UserSubscriptionRepository; // repo gói học viên
import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại
import lombok.extern.slf4j.Slf4j; // Lombok tạo logger
import org.springframework.data.domain.Page; // trang kết quả
import org.springframework.data.domain.PageRequest; // phân trang
import org.springframework.data.domain.Sort; // sắp xếp
import org.springframework.scheduling.annotation.Scheduled; // chạy định kỳ
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.time.Duration; // khoảng thời gian
import java.time.LocalDateTime; // mốc thời gian
import java.time.format.DateTimeFormatter; // định dạng ngày giờ
import java.util.*; // List, Map, Optional...
import java.util.function.Function; // Function.identity()
import java.util.stream.Collectors; // gom stream

// ===== UserSubscriptionService: PREMIUM CỦA HỌC VIÊN =====
// Gọi từ PaymentService (cấp quyền sau thanh toán), SubscriptionController (gói của tôi), OperationService (hoàn tiền, cấp bù), OperationSubscriptionController
// Kích hoạt / gia hạn / hết hạn Premium. Mỗi đơn hàng chỉ được cấp hoặc gia hạn một lần
// (kiểm tra lịch sử + unique index lọc trên subscription_history.order_id).
@Slf4j // tạo logger
@Service // Spring bean
public class UserSubscriptionService { // khai báo class

    private static final List<SubscriptionAction> GRANT_ACTIONS = List.of(SubscriptionAction.ACTIVATED, SubscriptionAction.RENEWED); // các hành động cấp quyền (kích hoạt, gia hạn)

    private final UserSubscriptionRepository subscriptions; // repo gói học viên
    private final SubscriptionHistoryRepository history; // repo lịch sử
    private final SubscriptionPlanFeatureRepository planFeatures; // repo quyền lợi phiên bản
    private final SubscriptionAccessService access; // service kiểm tra Premium
    private final SubscriptionPlanService planService; // service gói học
    private final UserRepository userRepository; // repo user
    private final BillingAuditService audit; // audit log
    private final SubscriptionNotifier notifier; // thông báo in-app
    private final SubscriptionOrderRepository orders; // repo đơn

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean UserSubscriptionService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public UserSubscriptionService(UserSubscriptionRepository subscriptions, SubscriptionHistoryRepository history, // repo gói học viên, lịch sử
                                   SubscriptionPlanFeatureRepository planFeatures, SubscriptionAccessService access, // repo quyền lợi, service kiểm tra
                                   SubscriptionPlanService planService, UserRepository userRepository, // service gói, repo user
                                   BillingAuditService audit, SubscriptionNotifier notifier, // audit, thông báo
                                   SubscriptionOrderRepository orders) { // repo đơn
        this.subscriptions = subscriptions; // gán repo gói học viên
        this.history = history; // gán repo lịch sử
        this.planFeatures = planFeatures; // gán repo quyền lợi
        this.access = access; // gán service kiểm tra
        this.planService = planService; // gán service gói
        this.userRepository = userRepository; // gán repo user
        this.audit = audit; // gán audit
        this.notifier = notifier; // gán thông báo
        this.orders = orders; // gán repo đơn
    }

    // ===== KÍCH HOẠT / GIA HẠN PREMIUM TỪ ĐƠN =====
    // Gọi từ PaymentService khi thanh toán VNPay thành công
    // Gọi trong transaction xác nhận thanh toán. Còn Premium hợp lệ thì cộng thêm thời hạn vào ngày hết hạn hiện tại;
    // đã hết hạn thì tính từ thời điểm kích hoạt mới.
    // @return bản ghi subscription sau khi cấp/gia hạn; không làm gì nếu đơn đã được dùng để cấp quyền.
    @Transactional // giao dịch DB
    public UserSubscription activateOrRenew(SubscriptionOrder order) { // order = đơn đã thanh toán
        if (history.existsByOrderIdAndActionTypeIn(order.getId(), GRANT_ACTIONS)) { // đơn đã cấp quyền rồi (chống IPN gửi lặp) → SubscriptionHistoryRepository.existsByOrderIdAndActionTypeIn() dòng 15
            return access.getValidSubscription(order.getUserId()).orElse(null); // trả gói hiện tại, không cấp lại → SubscriptionAccessService.getValidSubscription() dòng 44
        }
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        int days = order.getDurationDaysSnapshot(); // số ngày của gói đã chốt
        UserSubscription current = lockCurrent(order.getUserId(), now); // khoá và lấy Premium đang hiệu lực (lockCurrent) → UserSubscriptionService.lockCurrent() dòng 122

        SubscriptionAction action; // loại hành động
        LocalDateTime oldEnd; // ngày hết hạn cũ
        if (current != null) { // đang có Premium
            action = SubscriptionAction.RENEWED; // gia hạn
            oldEnd = current.getEndsAt(); // ngày hết hạn cũ
            if (oldEnd != null) current.setEndsAt(oldEnd.plusDays(days)); // cộng thêm số ngày
            current.setPlan(order.getPlan()); // cập nhật gói
            if (order.getPlanVersion() != null) current.setPlanVersion(order.getPlanVersion()); // cập nhật phiên bản gói
        } else { // trường hợp còn lại
            action = SubscriptionAction.ACTIVATED; // kích hoạt mới
            oldEnd = null; // không có ngày cũ
            current = new UserSubscription(); // bản ghi mới
            current.setUserId(order.getUserId()); // học viên
            current.setPlan(order.getPlan()); // gói
            current.setPlanVersion(order.getPlanVersion()); // phiên bản gói
            current.setStatus(SubscriptionStatus.ACTIVE); // ACTIVE
            current.setStartsAt(now); // bắt đầu từ bây giờ
            current.setEndsAt(now.plusDays(days)); // hết hạn = now + số ngày
        }
        current = subscriptions.saveAndFlush(current); // INSERT/UPDATE subscription
        addHistory(current, order, action, oldEnd, current.getEndsAt(), days, // ghi lịch sử (addHistory) → UserSubscriptionService.addHistory() dòng 230
                (action == SubscriptionAction.ACTIVATED ? "Kích hoạt " : "Gia hạn ") + order.getPlanNameSnapshot() // mô tả
                        + " (" + days + " ngày) từ đơn " + order.getOrderCode()); // kèm mã đơn

        audit.log(BillingActor.SYSTEM, action == SubscriptionAction.ACTIVATED ? "SUBSCRIPTION_ACTIVATED" : "SUBSCRIPTION_RENEWED", // ghi audit log → BillingAuditService.log() dòng 25
                "USER_SUBSCRIPTION", current.getId(), fmt(oldEnd), fmt(current.getEndsAt()), // ngày cũ / mới → UserSubscriptionService.fmt() dòng 370
                "Premium của user #" + order.getUserId() + " từ đơn " + order.getOrderCode()); // mô tả

        Long userId = order.getUserId(); // id học viên (cho lambda)
        String endText = fmt(current.getEndsAt()); // ngày hết hạn dạng chữ → UserSubscriptionService.fmt() dòng 370
        String title = action == SubscriptionAction.ACTIVATED ? "Premium đã được kích hoạt" : "Premium đã được gia hạn"; // tiêu đề thông báo
        String message = "Gói " + order.getPlanNameSnapshot() + " có hiệu lực đến " + endText // nội dung
                + ". (Thanh toán thử nghiệm VNPay Sandbox – không phát sinh tiền thật.)"; // ghi chú Sandbox
        String type = action == SubscriptionAction.ACTIVATED ? "PREMIUM_ACTIVATED" : "PREMIUM_RENEWED"; // loại thông báo
        notifier.afterCommit(() -> notifier.notifyUser(userId, type, title, message, "/subscription/my-plan")); // gửi thông báo sau khi commit (SubscriptionNotifier) → SubscriptionNotifier.afterCommit() dòng 34 → SubscriptionNotifier.notifyUser() dòng 58
        return current; // trả subscription
    }

    // ===== Hàm phụ: KHOÁ VÀ LẤY PREMIUM HIỆN TẠI =====
    // Gọi từ activateOrRenew(), grantCompensation()
    // Khóa các bản ghi ACTIVE của học viên, trả về Premium còn hiệu lực xa nhất (nếu có).
    // Bản ghi ACTIVE nhưng đã quá hạn (Scheduler chưa chạy) được chuyển EXPIRED trước khi tạo mới.
    private UserSubscription lockCurrent(Long userId, LocalDateTime now) {
        List<UserSubscription> active = subscriptions.findActiveForUpdate(userId); // SELECT FOR UPDATE các bản ghi ACTIVE → UserSubscriptionRepository.findActiveForUpdate() dòng 30
        UserSubscription current = null; // bản ghi được chọn
        for (UserSubscription s : active) { // duyệt
            if (s.isValidAt(now) && (current == null || later(s.getEndsAt(), current.getEndsAt()))) { // còn hiệu lực và hết hạn xa nhất → UserSubscriptionService.later() dòng 362
                current = s; // chọn
            }
        }
        for (UserSubscription s : active) { // duyệt lại
            if (s != current) { // các bản ghi khác
                LocalDateTime oldEnd = s.getEndsAt(); // ngày hết hạn
                s.setStatus(SubscriptionStatus.EXPIRED); // -> EXPIRED
                addHistory(s, null, SubscriptionAction.EXPIRED, oldEnd, oldEnd, null, "Hết hạn trước khi kích hoạt gói mới"); // ghi lịch sử → UserSubscriptionService.addHistory() dòng 230
            }
        }
        subscriptions.flush(); // đẩy thay đổi xuống DB
        return current; // trả bản ghi được chọn
    }

    // ------------------------------------------------------------------ hoàn tiền / cấp bù (Operation Manager toàn quyền, không chờ Admin duyệt)

    // ===== HOÀN TIỀN ĐƠN =====
    // Gọi từ OperationService (Operation Manager bấm hoàn tiền)
    // Hoàn tiền đơn VNPay Sandbox đã thanh toán: chuyển đơn sang REFUNDED và thu hồi đúng số ngày Premium mà đơn đã cấp
    // (nếu gói đó còn hiệu lực). Sandbox không phát sinh tiền thật nên hệ thống chỉ ghi nhận hoàn tiền, không gọi API VNPay.
    @Transactional // giao dịch DB
    public SubscriptionOrder refundOrder(Long orderId, String reason, BillingActor actor) { // orderId, lý do, người làm
        SubscriptionOrder order = orders.findByIdForUpdate(orderId) // khoá đơn → SubscriptionOrderRepository.findByIdForUpdate() dòng 30
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng.")); // không có -> lỗi
        if (order.getStatus() != OrderStatus.PAID) { // chỉ đơn đã thanh toán
            throw new IllegalStateException("Chỉ hoàn tiền được đơn hàng đã thanh toán."); // báo lỗi
        }
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        String rsn = clip(reason == null || reason.isBlank() ? "Hoàn tiền đơn hàng" : reason.trim(), 500); // lý do (tối đa 500) → UserSubscriptionService.clip() dòng 224
        order.setStatus(OrderStatus.REFUNDED); // -> REFUNDED
        order.setRefundedAt(now); // thời điểm hoàn
        order.setRefundReason(rsn); // lý do
        order.setRefundedBy(clip(actor.name(), 150)); // người hoàn → UserSubscriptionService.clip() dòng 224
        orders.save(order); // UPDATE đơn

        String premiumNote = ""; // ghi chú về Premium
        List<SubscriptionHistory> grants = history.findByOrderIdAndActionTypeIn(order.getId(), GRANT_ACTIONS); // lịch sử cấp quyền từ đơn này → SubscriptionHistoryRepository.findByOrderIdAndActionTypeIn() dòng 21
        UserSubscription s = grants.isEmpty() ? null : subscriptions.findById(grants.get(0).getSubscriptionId()).orElse(null); // subscription được cấp
        if (s != null && s.isValidAt(now)) { // còn hiệu lực
            int days = order.getDurationDaysSnapshot(); // số ngày đơn đã cấp
            LocalDateTime oldEnd = s.getEndsAt(); // ngày hết hạn cũ
            LocalDateTime shortened = oldEnd == null ? null : oldEnd.minusDays(days); // trừ số ngày
            if (shortened != null && shortened.isAfter(now)) { // vẫn còn sau khi trừ
                s.setEndsAt(shortened); // rút ngắn hạn
                premiumNote = " Premium bị trừ " + days + " ngày, còn hiệu lực đến " + fmt(shortened) + "."; // ghi chú → UserSubscriptionService.fmt() dòng 370
            } else {
                s.setStatus(SubscriptionStatus.CANCELLED); // hết luôn -> CANCELLED
                if (now.isAfter(s.getStartsAt())) s.setEndsAt(now); // kết thúc ngay bây giờ
                premiumNote = " Premium từ đơn này đã bị thu hồi."; // ghi chú
            }
            subscriptions.saveAndFlush(s); // UPDATE subscription
            addHistory(s, order, SubscriptionAction.CANCELLED, oldEnd, s.getEndsAt(), days, // ghi lịch sử thu hồi → UserSubscriptionService.addHistory() dòng 230
                    clip("Hoàn tiền đơn " + order.getOrderCode() + " – thu hồi " + days + " ngày Premium. Lý do: " + rsn, 500)); // mô tả → UserSubscriptionService.clip() dòng 224
        }
        audit.log(actor, "ORDER_REFUNDED", "SUBSCRIPTION_ORDER", order.getId(), OrderStatus.PAID.name(), OrderStatus.REFUNDED.name(), // ghi audit log → BillingAuditService.log() dòng 25
                "Hoàn tiền đơn " + order.getOrderCode() + " (" + order.getTotalAmountText() + ")." + premiumNote + " Lý do: " + rsn); // mô tả

        Long userId = order.getUserId(); // id học viên
        String message = "Đơn " + order.getOrderCode() + " – " + order.getPlanNameSnapshot() + " (" + order.getTotalAmountText() // nội dung thông báo
                + ") đã được hoàn tiền." + premiumNote + " Lý do: " + rsn; // kèm ghi chú Premium
        notifier.afterCommit(() -> notifier.notifyUser(userId, "ORDER_REFUNDED", "Đơn hàng đã được hoàn tiền", message, // gửi thông báo sau commit → SubscriptionNotifier.afterCommit() dòng 34 → SubscriptionNotifier.notifyUser() dòng 58
                "/subscription/payment/result?orderCode=" + order.getOrderCode())); // link xem kết quả đơn
        return order; // trả đơn
    }

    // ===== CẤP BÙ NGÀY PREMIUM =====
    // Gọi từ OperationService (xử lý khiếu nại)
    // Cấp bù ngày Premium: còn Premium hợp lệ thì cộng thêm vào ngày hết hạn, chưa có thì kích hoạt mới từ bây giờ.
    // Lưu vào subscriptions + subscription_history (order_id = NULL vì không gắn với đơn hàng).
    @Transactional // giao dịch DB
    public SubscriptionHistory grantCompensation(Long userId, int days, String reason, BillingActor actor) { // userId, số ngày, lý do, người làm
        if (userId == null || days <= 0) throw new IllegalArgumentException("Số ngày cấp bù phải lớn hơn 0."); // số ngày phải > 0
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        UserSubscription current = lockCurrent(userId, now); // khoá và lấy Premium hiện tại → UserSubscriptionService.lockCurrent() dòng 122
        SubscriptionAction action; // loại hành động
        LocalDateTime oldEnd; // ngày hết hạn cũ
        if (current != null) { // đang có Premium
            action = SubscriptionAction.RENEWED; // gia hạn
            oldEnd = current.getEndsAt(); // ngày cũ
            if (oldEnd != null) current.setEndsAt(oldEnd.plusDays(days)); // cộng thêm ngày
        } else { // trường hợp còn lại
            action = SubscriptionAction.ACTIVATED; // kích hoạt mới
            oldEnd = null; // không có ngày cũ
            current = new UserSubscription(); // bản ghi mới
            current.setUserId(userId); // học viên
            current.setStatus(SubscriptionStatus.ACTIVE); // ACTIVE
            current.setStartsAt(now); // bắt đầu bây giờ
            current.setEndsAt(now.plusDays(days)); // hết hạn = now + số ngày
        }
        current = subscriptions.saveAndFlush(current); // INSERT/UPDATE
        SubscriptionHistory h = addHistory(current, null, action, oldEnd, current.getEndsAt(), days, // ghi lịch sử → UserSubscriptionService.addHistory() dòng 230
                clip("Cấp bù " + days + " ngày Premium bởi " + actor.name() + ". Lý do: " + reason, 500)); // mô tả → UserSubscriptionService.clip() dòng 224
        return h; // trả lịch sử
    }

    // Hàm phụ: cắt chuỗi tối đa max ký tự
    // [Luồng] Gọi từ: UserSubscriptionService.refundOrder() dòng 155, 159, 179, UserSubscriptionService.grantCompensation() dòng 218
    private static String clip(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max); // cắt
    }

    // ===== Hàm phụ: GHI LỊCH SỬ PREMIUM =====
    // Gọi từ activateOrRenew, lockCurrent, refundOrder, grantCompensation, expireSubscriptions
    private SubscriptionHistory addHistory(UserSubscription s, SubscriptionOrder order, SubscriptionAction action,
                                           LocalDateTime oldEnd, LocalDateTime newEnd, Integer days, String description) { // ngày cũ / mới, số ngày, mô tả
        SubscriptionHistory h = new SubscriptionHistory(); // bản ghi mới
        h.setSubscriptionId(s.getId()); // subscription
        h.setUserId(s.getUserId()); // học viên
        h.setOrderId(order == null ? null : order.getId()); // đơn (có thể null)
        h.setPlanVersionId(order != null && order.getPlanVersion() != null ? order.getPlanVersion().getId() // phiên bản gói theo đơn
                : s.getPlanVersion() == null ? null : s.getPlanVersion().getId()); // hoặc theo subscription
        h.setActionType(action); // hành động
        h.setOldEndDate(oldEnd); // ngày hết hạn cũ
        h.setNewEndDate(newEnd); // ngày hết hạn mới
        h.setDurationDays(days); // số ngày
        h.setDescription(description); // mô tả
        return history.save(h); // INSERT
    }

    // ------------------------------------------------------------------ đọc dữ liệu

    // ===== GÓI HIỆN TẠI CỦA HỌC VIÊN =====
    // Gọi từ SubscriptionController (trang Gói của tôi, checkout)
    // Gói hiện tại của học viên (Premium hoặc Free), số ngày còn lại, % đã dùng và quyền lợi.
    @Transactional(readOnly = true) // chỉ đọc
    public UserSubscriptionDTO getCurrentSubscription(Long userId) { // userId
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        Optional<UserSubscription> sub = access.getValidSubscription(userId); // Premium hợp lệ → SubscriptionAccessService.getValidSubscription() dòng 44
        if (sub.isEmpty()) { // không có Premium
            List<PlanFeatureDTO> free = planService.getActiveFeatures().stream().filter(f -> !f.isPremiumOnly()).toList(); // quyền lợi Free → SubscriptionPlanService.getActiveFeatures() dòng 75
            return new UserSubscriptionDTO(false, null, userId, null, null, "Free", "FREE", null, null, 0, 0, free); // DTO gói Free
        }
        UserSubscription s = sub.get(); // subscription
        long remaining = SubscriptionAccessService.remainingDays(s, now); // số ngày còn lại → SubscriptionAccessService.remainingDays() dòng 116
        int usedPercent = 0; // % đã dùng
        if (s.getEndsAt() != null) { // có ngày hết hạn
            long total = Math.max(1, Duration.between(s.getStartsAt(), s.getEndsAt()).toMinutes()); // tổng số phút
            long used = Math.max(0, Duration.between(s.getStartsAt(), now).toMinutes()); // số phút đã dùng
            usedPercent = (int) Math.min(100, used * 100 / total); // phần trăm
        }
        List<PlanFeatureDTO> fs; // quyền lợi
        if (s.getPlanVersion() != null) { // có phiên bản gói
            fs = planFeatures.findActiveByVersionIds(List.of(s.getPlanVersion().getId())).stream() // quyền lợi của phiên bản → SubscriptionPlanFeatureRepository.findActiveByVersionIds() dòng 19
                    .map(pf -> new PlanFeatureDTO(pf.getFeature().getCode(), pf.getFeature().getName(), // chuyển DTO
                            pf.getFeature().getDescription(), pf.getFeature().getTier().name(), pf.getLimitValue())) // kèm hạn mức
                    .toList(); // danh sách
        } else { // trường hợp còn lại
            fs = planService.getActiveFeatures(); // dữ liệu cũ: mọi quyền lợi đang bật → SubscriptionPlanService.getActiveFeatures() dòng 75
        }
        String planName = s.getPlanVersion() != null ? s.getPlanVersion().getName() // tên gói
                : s.getPlan() != null ? s.getPlan().getName() : "Premium"; // dự phòng
        return new UserSubscriptionDTO(true, s.getId(), userId, null, null, planName, s.getStatus().name(), // dựng DTO
                s.getStartsAt(), s.getEndsAt(), remaining, usedPercent, fs); // ngày, còn lại, %, quyền lợi
    }

    // ===== LỊCH SỬ PREMIUM CỦA HỌC VIÊN =====
    // Gọi từ SubscriptionController
    // Lịch sử kích hoạt / gia hạn / hết hạn của học viên.
    @Transactional(readOnly = true) // chỉ đọc
    public List<SubscriptionHistory> getSubscriptionHistory(Long userId) {
        return history.findByUserIdOrderByCreatedAtDescIdDesc(userId); // SELECT mới nhất trước → SubscriptionHistoryRepository.findByUserIdOrderByCreatedAtDescIdDesc() dòng 18
    }

    // ===== HỌC VIÊN ĐANG DÙNG PREMIUM =====
    // Gọi từ OperationSubscriptionController
    // Danh sách học viên đang dùng Premium (cho Operation Manager).
    @Transactional(readOnly = true) // chỉ đọc
    public Page<UserSubscriptionDTO> getActivePremiumUsers(int page, int size) { // phân trang
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        Page<UserSubscription> result = subscriptions.findAllValid(now, // subscription còn hiệu lực → UserSubscriptionRepository.findAllValid() dòng 46
                PageRequest.of(Math.max(page, 0), size, Sort.by(Sort.Direction.ASC, "endsAt"))); // sắp theo ngày hết hạn
        Map<Long, User> users = userRepository.findAllById(result.getContent().stream().map(UserSubscription::getUserId).toList()) // lấy user theo id
                .stream().collect(Collectors.toMap(User::getId, Function.identity())); // map id -> user
        return result.map(s -> { // chuyển từng bản ghi sang DTO
            User u = users.get(s.getUserId()); // user
            String planName = s.getPlanVersion() != null ? s.getPlanVersion().getName() // tên gói
                    : s.getPlan() != null ? s.getPlan().getName() : "Premium (dữ liệu cũ)"; // dự phòng
            long remaining = SubscriptionAccessService.remainingDays(s, now); // số ngày còn lại → SubscriptionAccessService.remainingDays() dòng 116
            return new UserSubscriptionDTO(true, s.getId(), s.getUserId(), u == null ? "—" : u.getDisplayName(), // tên, email
                    u == null ? "—" : u.getEmail(), planName, s.getStatus().name(), s.getStartsAt(), s.getEndsAt(), // gói, trạng thái, ngày
                    remaining, 0, List.of()); // còn lại
        });
    }

    // ------------------------------------------------------------------ Scheduler

    // ===== JOB: CHUYỂN PREMIUM QUÁ HẠN SANG EXPIRED =====
    // Mỗi phút: chuyển Premium quá hạn sang EXPIRED. Quyền truy cập vẫn được kiểm tra theo thời gian thực.
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000) // chạy mỗi 60 giây (chờ 30 giây sau khởi động)
    @Transactional // giao dịch DB
    public void expireSubscriptions() {
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        List<UserSubscription> due; // các bản ghi đến hạn
        try { // thử truy vấn
            due = subscriptions.findTop200ByStatusAndEndsAtLessThanEqual(SubscriptionStatus.ACTIVE, now); // tối đa 200 bản ghi ACTIVE đã quá hạn → UserSubscriptionRepository.findTop200ByStatusAndEndsAtLessThanEqual() dòng 33
        } catch (Exception e) { // lỗi (vd DB chưa sẵn sàng)
            log.debug("Bỏ qua kiểm tra hết hạn Premium: {}", e.getMessage()); // ghi debug
            return; // bỏ qua lần này
        }
        for (UserSubscription s : due) { // duyệt
            s.setStatus(SubscriptionStatus.EXPIRED); // -> EXPIRED
            addHistory(s, null, SubscriptionAction.EXPIRED, s.getEndsAt(), s.getEndsAt(), null, "Premium hết hạn, quay về quyền Free"); // ghi lịch sử → UserSubscriptionService.addHistory() dòng 230
            audit.log(BillingActor.SYSTEM, "SUBSCRIPTION_EXPIRED", "USER_SUBSCRIPTION", s.getId(), null, null, // ghi audit log → BillingAuditService.log() dòng 25
                    "Premium của user #" + s.getUserId() + " hết hạn"); // mô tả
            Long userId = s.getUserId(); // id học viên
            String link = "/subscription/my-plan?expired=" + s.getId(); // link thông báo
            notifier.afterCommit(() -> notifier.notifyOnce(userId, "PREMIUM_EXPIRED", "Premium đã hết hạn", // gửi thông báo 1 lần sau commit → SubscriptionNotifier.afterCommit() dòng 34 → SubscriptionNotifier.notifyOnce() dòng 73
                    "Gói Premium của bạn đã hết hạn. Dữ liệu và tiến độ học vẫn được giữ nguyên – gia hạn để tiếp tục dùng quyền lợi Premium.", // nội dung
                    link));
        }
    }

    // ===== JOB: NHẮC GIA HẠN =====
    // Mỗi giờ: nhắc gia hạn trước 3 ngày và 1 ngày (mỗi mốc gửi một lần).
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 90_000) // chạy mỗi giờ (chờ 90 giây sau khởi động)
    @Transactional(readOnly = true) // chỉ đọc
    public void remindExpiring() {
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        try { // bỏ qua lỗi
            for (UserSubscription s : subscriptions.findEndingBetween(now, now.plusDays(3))) { // các Premium hết hạn trong 3 ngày tới → UserSubscriptionRepository.findEndingBetween() dòng 39
                boolean oneDay = !s.getEndsAt().isAfter(now.plusDays(1)); // còn dưới 1 ngày
                String type = oneDay ? "PREMIUM_EXPIRING_1D" : "PREMIUM_EXPIRING_3D"; // loại nhắc
                String link = "/subscription/my-plan?remind=" + s.getId() + "-" + s.getEndsAt().toLocalDate(); // link (khác nhau theo mốc để chống trùng)
                notifier.notifyOnce(s.getUserId(), type, "Premium sắp hết hạn", // gửi 1 lần → SubscriptionNotifier.notifyOnce() dòng 73
                        "Gói Premium của bạn sẽ hết hạn lúc " + fmt(s.getEndsAt()) + ". Gia hạn để không bị gián đoạn quyền lợi.", link); // nội dung → UserSubscriptionService.fmt() dòng 370
            }
        } catch (Exception e) { // lỗi
            log.debug("Bỏ qua nhắc hạn Premium: {}", e.getMessage()); // ghi debug
        }
    }

    // Hàm phụ: a hết hạn sau b (null = vô thời hạn)
    // [Luồng] Gọi từ: UserSubscriptionService.lockCurrent() dòng 126
    private static boolean later(LocalDateTime a, LocalDateTime b) {
        if (a == null) return true; // a vô thời hạn
        if (b == null) return false; // b vô thời hạn
        return a.isAfter(b); // so sánh
    }

    // Hàm phụ: định dạng "dd/MM/yyyy HH:mm"
    // [Luồng] Gọi từ: UserSubscriptionService.activateOrRenew() dòng 105, 109, UserSubscriptionService.refundOrder() dòng 171, UserSubscriptionService.remindExpiring() dòng 353
    private static String fmt(LocalDateTime t) {
        return t == null ? null : t.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")); // null giữ null
    }
}
