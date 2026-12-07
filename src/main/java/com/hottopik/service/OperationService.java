package com.hottopik.service;

import com.hottopik.dto.*;
import com.hottopik.entity.Review;
import com.hottopik.entity.User;
import com.hottopik.entity.subscription.SubscriptionHistory;
import com.hottopik.entity.subscription.SubscriptionOrder;
import com.hottopik.entity.subscription.VipCompensation;
import com.hottopik.repository.ReviewRepository;
import com.hottopik.repository.UserRepository;
import com.hottopik.repository.subscription.SubscriptionOrderRepository;
import com.hottopik.repository.subscription.VipCompensationRepository;
import com.hottopik.service.subscription.BillingActor;
import com.hottopik.service.subscription.UserSubscriptionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Service
public class OperationService {

    private final Map<Long, PackagePriceDTO> packagePrices = new ConcurrentHashMap<>();
    private final Map<Long, AnnouncementDTO> announcements = new ConcurrentHashMap<>();
    private final AtomicLong annIdGen = new AtomicLong(10);
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private UserService userService;

    @Autowired
    private NotificationService notificationService;

    @Autowired(required = false)
    private ReviewRepository reviewRepository;

    @Autowired(required = false)
    private SubscriptionOrderRepository orderRepository;

    @Autowired(required = false)
    private VipCompensationRepository compensationRepository;

    @Autowired(required = false)
    private UserSubscriptionService userSubscriptionService;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired(required = false)
    private CoinService coinService;

    /**
     * Khởi tạo dữ liệu mẫu ban đầu cho bảng giá gói VIP và thông báo.
     * Đơn hàng và lịch sử cấp bù đọc trực tiếp từ database (đơn VNPay Sandbox thật), không sinh dữ liệu mẫu.
     */
    @PostConstruct
    public void init() {
        // Seed Package Prices
        packagePrices.put(1L, new PackagePriceDTO(1L, "PKG-1M", "Gói VIP 1 Tháng", 30, 129000.0, 129000.0, "ACTIVE", "Truy cập mọi tính năng luyện đề & AI 30 ngày"));
        packagePrices.put(2L, new PackagePriceDTO(2L, "PKG-3M", "Gói VIP 3 Tháng", 90, 279000.0, 279000.0, "ACTIVE", "Tiết kiệm 25%, tặng kèm lộ trình bứt tốc TOPIK"));
        packagePrices.put(3L, new PackagePriceDTO(3L, "PKG-LIFE", "Gói VIP Trọn đời", 3650, 499000.0, 499000.0, "ACTIVE", "Sở hữu vĩnh viễn trọn bộ tài nguyên học thi TOPIK"));

        // Seed Announcements
        announcements.put(1L, new AnnouncementDTO(1L, "Cập nhật kho từ vựng TOPIK 1-6 chuẩn mới", "Hệ thống vừa cập nhật 800+ từ vựng bám sát đề thi thật tháng 10/2026.", "ALL", "Trần Quốc Tuấn", "2026-10-06 09:00"));
        announcements.put(2L, new AnnouncementDTO(2L, "Ưu đãi gói VIP Mùa thi", "Giảm ngay 20% khi nâng cấp gói VIP 3 tháng cho tất cả học viên.", "ALL", "Trần Quốc Tuấn", "2026-10-07 08:30"));
    }

    /**
     * Danh sách đơn mua gói Premium thanh toán qua VNPay Sandbox (bảng subscription_orders), mới nhất trước.
     * Chưa có đơn nào thì trả về danh sách rỗng.
     */
    @Transactional(readOnly = true)
    public List<OrderDTO> getOrders() {
        if (orderRepository == null) return Collections.emptyList();
        return toOrderDtos(orderRepository.findTop500ByOrderByCreatedAtDescIdDesc());
    }

    /**
     * Tìm đơn hàng VNPay theo ID.
     */
    @Transactional(readOnly = true)
    public Optional<OrderDTO> getOrderById(Long id) {
        if (orderRepository == null || id == null) return Optional.empty();
        return orderRepository.findById(id).map(o -> toOrderDtos(List.of(o)).get(0));
    }

    private List<OrderDTO> toOrderDtos(List<SubscriptionOrder> list) {
        Map<Long, User> users = new HashMap<>();
        if (userRepository != null && !list.isEmpty()) {
            userRepository.findAllById(list.stream().map(SubscriptionOrder::getUserId).distinct().toList())
                    .forEach(u -> users.put(u.getId(), u));
        }
        List<OrderDTO> result = new ArrayList<>();
        for (SubscriptionOrder o : list) {
            User u = users.get(o.getUserId());
            OrderDTO dto = new OrderDTO(o.getId(), o.getOrderCode(),
                    u != null && u.getDisplayName() != null ? u.getDisplayName() : "Học viên #" + o.getUserId(),
                    u != null ? u.getEmail() : null,
                    o.getPlanNameSnapshot(), o.getTotalAmount() == null ? 0 : o.getTotalAmount(),
                    "VNPay Sandbox", o.getStatus().name(), format(o.getCreatedAt()));
            dto.setStatusLabel(o.getStatus().getLabel());
            dto.setRefundReason(o.getRefundReason());
            dto.setRefundedAt(format(o.getRefundedAt()));
            dto.setRefundedBy(o.getRefundedBy());
            result.add(dto);
        }
        return result;
    }

    private static String format(LocalDateTime time) {
        return time == null ? null : time.format(FORMATTER);
    }

    /**
     * Lấy danh sách bảng giá các gói VIP hiện có.
     */
    public List<PackagePriceDTO> getPackagePrices() {
        return new ArrayList<>(packagePrices.values());
    }

    /**
     * Tìm thông tin gói VIP theo ID.
     */
    public Optional<PackagePriceDTO> getPackageById(Long id) {
        return Optional.ofNullable(packagePrices.get(id));
    }

    /**
     * Lấy danh sách đánh giá (Review) của học viên từ DB kèm tên người gửi và trạng thái duyệt.
     */
    @Transactional(readOnly = true)
    public List<ReviewDTO> getReviews() {
        if (reviewRepository == null) return Collections.emptyList();
        return reviewRepository.findAllWithUser().stream().map(r -> {
            ReviewDTO dto = new ReviewDTO();
            dto.setId(r.getId());
            dto.setAuthorName(r.getUser() != null && r.getUser().getDisplayName() != null
                    ? r.getUser().getDisplayName() : "Học viên HOT TOPIK");
            dto.setRating(r.getRating() == null ? 5 : r.getRating().intValue());
            dto.setComment(r.getContent());
            dto.setApproved("APPROVED".equalsIgnoreCase(r.getStatus()));
            dto.setCreatedAt(r.getCreatedAt() == null ? "" : r.getCreatedAt().format(FORMATTER));
            return dto;
        }).collect(Collectors.toList());
    }

    /**
     * Lấy danh sách thông báo đã phát, sắp xếp mới nhất trước.
     */
    public List<AnnouncementDTO> getAnnouncements() {
        List<AnnouncementDTO> list = new ArrayList<>(announcements.values());
        list.sort(Comparator.comparing(AnnouncementDTO::getId).reversed());
        return list;
    }

    /**
     * Lấy lịch sử cấp bù / gia hạn quyền lợi VIP, sắp xếp mới nhất trước.
     */
    @Transactional(readOnly = true)
    public List<VipCompensationRecordDTO> getCompensationHistory() {
        if (compensationRepository == null) return Collections.emptyList();
        List<VipCompensation> list = compensationRepository.findTop200ByOrderByCreatedAtDescIdDesc();
        Map<Long, User> users = new HashMap<>();
        if (userRepository != null && !list.isEmpty()) {
            userRepository.findAllById(list.stream().map(VipCompensation::getUserId).distinct().toList())
                    .forEach(u -> users.put(u.getId(), u));
        }
        return list.stream().map(c -> toRecord(c, users.get(c.getUserId()))).collect(Collectors.toList());
    }

    private VipCompensationRecordDTO toRecord(VipCompensation c, User u) {
        return new VipCompensationRecordDTO(c.getId(), c.getUserId(),
                u != null && u.getDisplayName() != null ? u.getDisplayName() : "Học viên #" + c.getUserId(),
                u != null ? u.getEmail() : null,
                c.getDaysGranted(), c.getCoinsGranted(), c.getReason(), c.getActorName(), c.getActorRole(),
                format(c.getCreatedAt()));
    }

    /**
     * Hoàn tiền trực tiếp đơn VNPay Sandbox đã thanh toán (Operation Manager toàn quyền, không chờ Admin duyệt):
     * đơn chuyển REFUNDED, thu hồi số ngày Premium mà đơn đã cấp, ghi audit log và thông báo cho học viên.
     * @return false nếu không tìm thấy đơn.
     * @throws IllegalStateException nếu đơn chưa ở trạng thái đã thanh toán.
     */
    @Transactional
    public boolean directRefundOrder(Long orderId, String reason, UserDTO actor) {
        if (userSubscriptionService == null || orderRepository == null || orderId == null) return false;
        if (orderRepository.findById(orderId).isEmpty()) return false;
        userSubscriptionService.refundOrder(orderId, reason, BillingActor.of(actor));
        return true;
    }

    /**
     * Cập nhật trực tiếp giá gói học (Khi Admin phê duyệt hoặc Admin cập nhật)
     */
    public boolean updatePackagePrice(Long packageId, double newPrice, String actorName) {
        PackagePriceDTO pkg = packagePrices.get(packageId);
        if (pkg != null && newPrice > 0) {
            pkg.setCurrentPrice(newPrice);
            pkg.setProposedPrice(newPrice);
            pkg.setProposalStatus("ACTIVE");
            return true;
        }
        return false;
    }

    /**
     * Cấp bù ngày VIP trực tiếp (Operation Manager / Admin, không chờ duyệt) và lưu vào database:
     * cộng ngày vào subscriptions + subscription_history, ghi bản ghi vip_compensations,
     * Xu tặng kèm ghi vào coin_transactions; gửi thông báo cá nhân cho học viên.
     */
    @Transactional
    public VipCompensationRecordDTO compensateVip(Long userId, int days, int bonusCoins, String reason, UserDTO actor) {
        if (userSubscriptionService == null || compensationRepository == null) {
            throw new IllegalStateException("Chức năng cấp bù cần kết nối database.");
        }
        String rsn = reason != null && !reason.trim().isEmpty() ? reason.trim() : "Cấp bù quyền lợi VIP";
        if (rsn.length() > 500) rsn = rsn.substring(0, 500);
        BillingActor billingActor = BillingActor.of(actor);
        SubscriptionHistory h = userSubscriptionService.grantCompensation(userId, days, rsn, billingActor);

        int coins = 0;
        if (bonusCoins > 0 && coinService != null) {
            coins = coinService.earnCoins(userId, bonusCoins, "VIP_COMPENSATION", "VIP_COMPENSATION:" + h.getId(),
                    "Xu tặng kèm cấp bù " + days + " ngày VIP");
        }

        VipCompensation c = new VipCompensation();
        c.setUserId(userId);
        c.setSubscriptionId(h.getSubscriptionId());
        c.setHistoryId(h.getId());
        c.setDaysGranted(days);
        c.setCoinsGranted(coins);
        c.setOldEndDate(h.getOldEndDate());
        c.setNewEndDate(h.getNewEndDate());
        c.setReason(rsn);
        c.setActorName(billingActor.name());
        c.setActorRole(actor.isAdmin() ? "Admin" : "Operation Manager");
        c = compensationRepository.save(c);

        if (notificationService != null) {
            UserDTO target = userService.findById(userId).orElse(null);
            notificationService.createPersonalNotification(
                    userId, target != null ? target.getEmail() : null,
                    "🎁 Bạn được cấp bù " + days + " ngày VIP" + (coins > 0 ? " và tặng " + coins + " Xu!" : "!"),
                    "HOT TOPIK đã gia hạn " + days + " ngày quyền lợi Premium, hiệu lực đến " + format(h.getNewEndDate())
                            + (coins > 0 ? ", kèm " + coins + " Xu thưởng." : ".") + " Lý do: " + rsn,
                    "VIP", "🎁", "/subscription/my-plan"
            );
        }
        User u = userRepository == null ? null : userRepository.findById(userId).orElse(null);
        return toRecord(c, u);
    }

    /**
     * Bật/tắt trạng thái phê duyệt hiển thị (APPROVED/PENDING) cho đánh giá của học viên.
     * Review ẩn vẫn được tính vào điểm trung bình.
     */
    public boolean toggleReviewApproval(Long reviewId) {
        // findById(null) của Spring Data ném exception -> chặn trước, trả false như trường hợp không tìm thấy
        if (reviewRepository == null || reviewId == null) return false;
        Optional<Review> review = reviewRepository.findById(reviewId);
        if (review.isPresent()) {
            Review rev = review.get();
            rev.setStatus("APPROVED".equalsIgnoreCase(rev.getStatus()) ? "PENDING" : "APPROVED");
            reviewRepository.save(rev);
            return true;
        }
        return false;
    }

    /**
     * Operation Manager: Soạn và phát thông báo theo nhóm người nhận hoặc đích danh học viên
     */
    public AnnouncementDTO sendAnnouncement(String title, String content, String audience,
                                            Long targetUserId, String targetUserName, String authorName) {
        long id = annIdGen.incrementAndGet();
        AnnouncementDTO ann = new AnnouncementDTO(
                id, title, content, audience,
                targetUserId, targetUserName, authorName,
                LocalDateTime.now().format(FORMATTER)
        );
        announcements.put(id, ann);

        // Phát vào hệ thống thông báo người học
        if (notificationService != null) {
            if ("SPECIFIC".equalsIgnoreCase(audience) && targetUserId != null) {
                notificationService.createPersonalNotification(
                        targetUserId, null, title, content, "ANNOUNCEMENT", "📢", "/thong-bao"
                );
            } else {
                notificationService.createBroadcastNotification(
                        title, content, audience, "ANNOUNCEMENT", "📢", "/thong-bao",
                        LocalDateTime.now().format(FORMATTER)
                );
            }
        }

        return ann;
    }

    /**
     * Phát thông báo tới toàn bộ hoặc nhóm người dùng (overload không chỉ định user cụ thể).
     */
    public AnnouncementDTO sendAnnouncement(String title, String content, String audience, String authorName) {
        return sendAnnouncement(title, content, audience, null, null, authorName);
    }
}
