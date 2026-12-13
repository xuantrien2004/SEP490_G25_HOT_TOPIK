// Gói chứa các Service của hệ thống
package com.hottopik.service;

// DTO: OrderDTO, PackagePriceDTO, AnnouncementDTO, ReviewDTO, VipCompensationRecordDTO, UserDTO...
import com.hottopik.dto.*;
// Entity đánh giá
import com.hottopik.entity.Review;
// Entity người dùng
import com.hottopik.entity.User;
// Entity lịch sử gói (dbo.subscription_history)
import com.hottopik.entity.subscription.SubscriptionHistory;
// Entity đơn mua gói (dbo.subscription_orders)
import com.hottopik.entity.subscription.SubscriptionOrder;
// Entity bản ghi cấp bù VIP (dbo.vip_compensations)
import com.hottopik.entity.subscription.VipCompensation;
// Repository đánh giá
import com.hottopik.repository.ReviewRepository;
// Repository người dùng
import com.hottopik.repository.UserRepository;
// Repository đơn mua gói
import com.hottopik.repository.subscription.SubscriptionOrderRepository;
// Repository cấp bù VIP
import com.hottopik.repository.subscription.VipCompensationRepository;
// Người thực hiện thao tác gói
import com.hottopik.service.subscription.BillingActor;
// Service gói của người dùng (hoàn tiền, cấp bù)
import com.hottopik.service.subscription.UserSubscriptionService;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Chạy hàm sau khi bean được tạo
import jakarta.annotation.PostConstruct;
// Ngày giờ
import java.time.LocalDateTime;
// Định dạng ngày giờ
import java.time.format.DateTimeFormatter;
// List, Map, Optional, Collections, Comparator...
import java.util.*;
// Map an toàn đa luồng
import java.util.concurrent.ConcurrentHashMap;
// Bộ đếm id an toàn đa luồng
import java.util.concurrent.atomic.AtomicLong;
// Gom stream
import java.util.stream.Collectors;

// Service nghiệp vụ Operation Manager: đơn VNPay, bảng giá gói (trong bộ nhớ), đánh giá, thông báo,
// hoàn tiền trực tiếp, cấp bù ngày VIP. Dùng bởi OperationPortalController
@Service
public class OperationService { // khai báo class OperationService

    // Bảng giá gói VIP (trong bộ nhớ)
    private final Map<Long, PackagePriceDTO> packagePrices = new ConcurrentHashMap<>();
    // Các thông báo đã phát (trong bộ nhớ)
    private final Map<Long, AnnouncementDTO> announcements = new ConcurrentHashMap<>();
    // Bộ sinh id thông báo
    private final AtomicLong annIdGen = new AtomicLong(10);
    // Định dạng thời gian
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    // Service người dùng
    @Autowired
    private UserService userService; // service người dùng

    // Service thông báo
    @Autowired
    private NotificationService notificationService; // service thông báo

    // Repository đánh giá (không bắt buộc)
    @Autowired(required = false)
    private ReviewRepository reviewRepository; // repo đánh giá

    // Repository đơn mua gói
    @Autowired(required = false)
    private SubscriptionOrderRepository orderRepository; // repo đơn

    // Repository cấp bù VIP
    @Autowired(required = false)
    private VipCompensationRepository compensationRepository; // repo cấp bù

    // Service gói của người dùng
    @Autowired(required = false)
    private UserSubscriptionService userSubscriptionService; // service người dùng gói học

    // Repository người dùng
    @Autowired(required = false)
    private UserRepository userRepository; // repo người dùng

    // Service Xu
    @Autowired(required = false)
    private CoinService coinService; // service xu

    // ===== KHỞI TẠO DỮ LIỆU MẪU =====
    // Khởi tạo dữ liệu mẫu ban đầu cho bảng giá gói VIP và thông báo.
    // Đơn hàng và lịch sử cấp bù đọc trực tiếp từ database (đơn VNPay Sandbox thật), không sinh dữ liệu mẫu.
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @PostConstruct
    public void init() { // hàm init: khởi tạo
        // Seed Package Prices
        packagePrices.put(1L, new PackagePriceDTO(1L, "PKG-1M", "Gói VIP 1 Tháng", 30, 129000.0, 129000.0, "ACTIVE", "Truy cập mọi tính năng luyện đề & AI 30 ngày"));
        packagePrices.put(2L, new PackagePriceDTO(2L, "PKG-3M", "Gói VIP 3 Tháng", 90, 279000.0, 279000.0, "ACTIVE", "Tiết kiệm 25%, tặng kèm lộ trình bứt tốc TOPIK")); // gọi packagePrices.put()
        packagePrices.put(3L, new PackagePriceDTO(3L, "PKG-LIFE", "Gói VIP Trọn đời", 3650, 499000.0, 499000.0, "ACTIVE", "Sở hữu vĩnh viễn trọn bộ tài nguyên học thi TOPIK")); // gọi packagePrices.put()

        // Seed Announcements
        announcements.put(1L, new AnnouncementDTO(1L, "Cập nhật kho từ vựng TOPIK 1-6 chuẩn mới", "Hệ thống vừa cập nhật 800+ từ vựng bám sát đề thi thật tháng 10/2026.", "ALL", "Trần Quốc Tuấn", "2026-10-06 09:00"));
        announcements.put(2L, new AnnouncementDTO(2L, "Ưu đãi gói VIP Mùa thi", "Giảm ngay 20% khi nâng cấp gói VIP 3 tháng cho tất cả học viên.", "ALL", "Trần Quốc Tuấn", "2026-10-07 08:30")); // gọi announcements.put()
    }

    // ===== DANH SÁCH ĐƠN VNPAY =====
    // Danh sách đơn mua gói Premium thanh toán qua VNPay Sandbox (bảng subscription_orders), mới nhất trước (tối đa 500).
    // Chưa có đơn nào thì trả về danh sách rỗng.
    // [Luồng] Gọi từ: OperationPortalController.dashboard() dòng 104
    @Transactional(readOnly = true)
    public List<OrderDTO> getOrders() { // hàm getOrders: lấy Orders (trả List<OrderDTO>)
        if (orderRepository == null) return Collections.emptyList(); // nếu orderRepository chưa có -> dừng, trả kết quả
        return toOrderDtos(orderRepository.findTop500ByOrderByCreatedAtDescIdDesc()); // trả kết quả của orderRepository.findTop500ByOrderByCreatedAtDescIdDesc() → OperationService.toOrderDtos() dòng 132 → SubscriptionOrderRepository.findTop500ByOrderByCreatedAtDescIdDesc() dòng 48
    }

    // ===== 1 ĐƠN THEO ID =====
    // [Luồng] Gọi từ: OperationPortalController.refundOrder() dòng 421
    @Transactional(readOnly = true)
    public Optional<OrderDTO> getOrderById(Long id) { // hàm getOrderById: lấy đơn theo id (trả Optional<OrderDTO>)
        if (orderRepository == null || id == null) return Optional.empty(); // nếu orderRepository chưa có hoặc id chưa có -> dừng, trả kết quả
        return orderRepository.findById(id).map(o -> toOrderDtos(List.of(o)).get(0)); // trả kết quả của orderRepository.findById() → OperationService.toOrderDtos() dòng 132
    }

    // Hàm phụ: đổi đơn thành OrderDTO kèm tên/email học viên (đọc tất cả user 1 lần)
    // [Luồng] Gọi từ: OperationService.getOrders() dòng 119, OperationService.getOrderById() dòng 127
    private List<OrderDTO> toOrderDtos(List<SubscriptionOrder> list) {
        // Id user -> User
        Map<Long, User> users = new HashMap<>();
        if (userRepository != null && !list.isEmpty()) { // nếu userRepository có giá trị và !list rỗng
            userRepository.findAllById(list.stream().map(SubscriptionOrder::getUserId).distinct().toList()) // tiếp câu lệnh của dòng trên
                    .forEach(u -> users.put(u.getId(), u)); // xử lý từng phần tử
        }
        List<OrderDTO> result = new ArrayList<>(); // result = tạo mới ArrayList<>
        for (SubscriptionOrder o : list) { // duyệt từng o trong list
            User u = users.get(o.getUserId()); // u = kết quả users.get()
            // Mã đơn, tên học viên, email, tên gói, tổng tiền, cổng, trạng thái, ngày tạo
            OrderDTO dto = new OrderDTO(o.getId(), o.getOrderCode(),
                    u != null && u.getDisplayName() != null ? u.getDisplayName() : "Học viên #" + o.getUserId(), // gọi u.getDisplayName()
                    u != null ? u.getEmail() : null, // gọi u.getEmail()
                    o.getPlanNameSnapshot(), o.getTotalAmount() == null ? 0 : o.getTotalAmount(), // gọi o.getPlanNameSnapshot()
                    "VNPay Sandbox", o.getStatus().name(), format(o.getCreatedAt())); // tiếp chuỗi của dòng trên → OperationService.format() dòng 160
            // Nhãn trạng thái tiếng Việt và thông tin hoàn tiền
            dto.setStatusLabel(o.getStatus().getLabel());
            dto.setRefundReason(o.getRefundReason()); // gọi dto.setRefundReason()
            dto.setRefundedAt(format(o.getRefundedAt())); // gọi dto.setRefundedAt() → OperationService.format() dòng 160
            dto.setRefundedBy(o.getRefundedBy()); // gọi dto.setRefundedBy()
            result.add(dto); // gọi result.add()
        }
        return result; // trả result
    }

    // Hàm phụ: định dạng ngày giờ (null -> null)
    // [Luồng] Gọi từ: OperationService.toOrderDtos() dòng 147, 151, OperationService.toRecord() dòng 230, OperationService.compensateVip() dòng 305
    private static String format(LocalDateTime time) {
        return time == null ? null : time.format(FORMATTER); // trả kết quả của time.format()
    }

    // ===== BẢNG GIÁ GÓI VIP =====
    // [Luồng] Gọi từ: OperationPortalController.dashboard() dòng 108, 126, 166
    public List<PackagePriceDTO> getPackagePrices() {
        return new ArrayList<>(packagePrices.values()); // trả kết quả của packagePrices.values()
    }

    // ===== 1 GÓI THEO ID =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public Optional<PackagePriceDTO> getPackageById(Long id) {
        return Optional.ofNullable(packagePrices.get(id)); // trả kết quả của packagePrices.get()
    }

    // ===== DANH SÁCH ĐÁNH GIÁ =====
    // Lấy danh sách đánh giá (Review) của học viên từ DB kèm tên người gửi và trạng thái hiển thị.
    // [Luồng] Gọi từ: OperationPortalController.dashboard() dòng 112, 122, 136
    @Transactional(readOnly = true)
    public List<ReviewDTO> getReviews() { // hàm getReviews: lấy đánh giá (trả List<ReviewDTO>)
        if (reviewRepository == null) return Collections.emptyList(); // nếu reviewRepository chưa có -> dừng, trả kết quả
        // ReviewRepository.findAllWithUser(): JOIN FETCH user
        return reviewRepository.findAllWithUser().stream().map(r -> { // → ReviewRepository.findAllWithUser() dòng 23
            ReviewDTO dto = new ReviewDTO(); // dto = tạo mới ReviewDTO
            dto.setId(r.getId()); // gọi dto.setId()
            // Tên tác giả (mặc định "Học viên HOT TOPIK")
            dto.setAuthorName(r.getUser() != null && r.getUser().getDisplayName() != null
                    ? r.getUser().getDisplayName() : "Học viên HOT TOPIK"); // tiếp biểu thức của dòng trên
            dto.setRating(r.getRating() == null ? 5 : r.getRating().intValue()); // gọi dto.setRating()
            dto.setComment(r.getContent()); // gọi dto.setComment()
            // Đang hiển thị = APPROVED
            dto.setApproved("APPROVED".equalsIgnoreCase(r.getStatus()));
            dto.setCreatedAt(r.getCreatedAt() == null ? "" : r.getCreatedAt().format(FORMATTER)); // gọi dto.setCreatedAt()
            return dto; // trả dto
        }).collect(Collectors.toList()); // gom kết quả
    }

    // ===== THÔNG BÁO ĐÃ PHÁT (MỚI NHẤT TRƯỚC) =====
    // [Luồng] Gọi từ: OperationPortalController.dashboard() dòng 114
    public List<AnnouncementDTO> getAnnouncements() {
        List<AnnouncementDTO> list = new ArrayList<>(announcements.values()); // list = tạo mới ArrayList<>
        list.sort(Comparator.comparing(AnnouncementDTO::getId).reversed()); // gọi list.sort()
        return list; // trả list
    }

    // ===== LỊCH SỬ CẤP BÙ VIP =====
    // Lấy lịch sử cấp bù / gia hạn quyền lợi VIP (tối đa 200), sắp xếp mới nhất trước.
    // [Luồng] Gọi từ: OperationPortalController.dashboard() dòng 110
    @Transactional(readOnly = true)
    public List<VipCompensationRecordDTO> getCompensationHistory() { // hàm getCompensationHistory: lấy cấp bù lịch sử (trả List<VipCompensationRecordDTO>)
        if (compensationRepository == null) return Collections.emptyList(); // nếu compensationRepository chưa có -> dừng, trả kết quả
        List<VipCompensation> list = compensationRepository.findTop200ByOrderByCreatedAtDescIdDesc(); // list = kết quả compensationRepository.findTop200ByOrderByCreatedAtDescIdDesc() → VipCompensationRepository.findTop200ByOrderByCreatedAtDescIdDesc() dòng 13
        // Id user -> User
        Map<Long, User> users = new HashMap<>();
        if (userRepository != null && !list.isEmpty()) { // nếu userRepository có giá trị và !list rỗng
            userRepository.findAllById(list.stream().map(VipCompensation::getUserId).distinct().toList()) // tiếp câu lệnh của dòng trên
                    .forEach(u -> users.put(u.getId(), u)); // xử lý từng phần tử
        }
        // Đổi từng bản ghi (toRecord bên dưới)
        return list.stream().map(c -> toRecord(c, users.get(c.getUserId()))).collect(Collectors.toList()); // → OperationService.toRecord() dòng 225
    }

    // Hàm phụ: bản ghi cấp bù -> DTO (tên/email học viên, số ngày, số Xu, lý do, người thực hiện, thời điểm)
    // [Luồng] Gọi từ: OperationService.getCompensationHistory() dòng 220, OperationService.compensateVip() dòng 312
    private VipCompensationRecordDTO toRecord(VipCompensation c, User u) {
        return new VipCompensationRecordDTO(c.getId(), c.getUserId(), // trả kết quả của c.getId()
                u != null && u.getDisplayName() != null ? u.getDisplayName() : "Học viên #" + c.getUserId(), // gọi u.getDisplayName()
                u != null ? u.getEmail() : null, // gọi u.getEmail()
                c.getDaysGranted(), c.getCoinsGranted(), c.getReason(), c.getActorName(), c.getActorRole(), // gọi c.getDaysGranted()
                format(c.getCreatedAt())); // vòng lặp theo chỉ số → OperationService.format() dòng 160
    }

    // ===== HOÀN TIỀN TRỰC TIẾP 1 ĐƠN =====
    // Hoàn tiền trực tiếp đơn VNPay Sandbox đã thanh toán (Operation Manager toàn quyền, không chờ Admin duyệt):
    // đơn chuyển REFUNDED, thu hồi số ngày Premium mà đơn đã cấp, ghi audit log và thông báo cho học viên
    // (thực hiện trong UserSubscriptionService.refundOrder()).
    // Trả false nếu không tìm thấy đơn; ném IllegalStateException nếu đơn chưa ở trạng thái đã thanh toán.
    // [Luồng] Gọi từ: OperationPortalController.refundOrder() dòng 442
    @Transactional
    public boolean directRefundOrder(Long orderId, String reason, UserDTO actor) { // hàm directRefundOrder: direct hoàn tiền đơn (trả boolean)
        if (userSubscriptionService == null || orderRepository == null || orderId == null) return false; // nếu userSubscriptionService chưa có hoặc orderRepository chưa có hoặc ord… -> dừng, trả kết quả
        if (orderRepository.findById(orderId).isEmpty()) return false; // nếu orderRepository.findById(orderId) rỗng -> dừng, trả kết quả
        userSubscriptionService.refundOrder(orderId, reason, BillingActor.of(actor)); // gọi userSubscriptionService.refundOrder() → UserSubscriptionService.refundOrder() dòng 148 → BillingActor.of() dòng 16
        return true; // trả true
    }

    // ===== CẬP NHẬT GIÁ GÓI (TRONG BỘ NHỚ) =====
    // [Luồng] Gọi từ: OperationPortalController.updatePrice() dòng 502
    public boolean updatePackagePrice(Long packageId, double newPrice, String actorName) {
        PackagePriceDTO pkg = packagePrices.get(packageId); // pkg = kết quả packagePrices.get()
        if (pkg != null && newPrice > 0) { // nếu pkg có giá trị và newPrice > 0
            pkg.setCurrentPrice(newPrice); // gọi pkg.setCurrentPrice()
            pkg.setProposedPrice(newPrice); // gọi pkg.setProposedPrice()
            pkg.setProposalStatus("ACTIVE"); // gọi pkg.setProposalStatus()
            return true; // trả true
        }
        return false; // trả false
    }

    // ===== CẤP BÙ NGÀY VIP =====
    // Cấp bù ngày VIP trực tiếp (Operation Manager / Admin, không chờ duyệt) và lưu vào database:
    // cộng ngày vào subscriptions + subscription_history (UserSubscriptionService.grantCompensation),
    // ghi bản ghi vip_compensations, Xu tặng kèm ghi vào coin_transactions; gửi thông báo cá nhân cho học viên.
    // [Luồng] Gọi từ: OperationPortalController.compensateVip() dòng 587
    @Transactional
    public VipCompensationRecordDTO compensateVip(Long userId, int days, int bonusCoins, String reason, UserDTO actor) { // hàm compensateVip: compensate VIP (trả VipCompensationRecordDTO)
        if (userSubscriptionService == null || compensationRepository == null) { // nếu userSubscriptionService chưa có hoặc compensationRepository chưa có
            throw new IllegalStateException("Chức năng cấp bù cần kết nối database."); // báo lỗi: Chức năng cấp bù cần kết nối database.
        }
        // Lý do (mặc định, tối đa 500 ký tự)
        String rsn = reason != null && !reason.trim().isEmpty() ? reason.trim() : "Cấp bù quyền lợi VIP";
        if (rsn.length() > 500) rsn = rsn.substring(0, 500); // nếu rsn.length() > 500
        // Người thực hiện
        BillingActor billingActor = BillingActor.of(actor); // → BillingActor.of() dòng 16
        // Cộng ngày vào gói, trả dòng lịch sử (ngày hết hạn cũ/mới)
        SubscriptionHistory h = userSubscriptionService.grantCompensation(userId, days, rsn, billingActor); // → UserSubscriptionService.grantCompensation() dòng 197

        // Xu tặng kèm (referenceKey theo id lịch sử để không cộng trùng)
        int coins = 0;
        if (bonusCoins > 0 && coinService != null) { // nếu bonusCoins > 0 và coinService có giá trị
            coins = coinService.earnCoins(userId, bonusCoins, "VIP_COMPENSATION", "VIP_COMPENSATION:" + h.getId(), // cập nhật coins → CoinService.earnCoins() dòng 118
                    "Xu tặng kèm cấp bù " + days + " ngày VIP"); // tiếp chuỗi của dòng trên
        }

        // Bản ghi cấp bù
        VipCompensation c = new VipCompensation();
        c.setUserId(userId); // gọi c.setUserId()
        c.setSubscriptionId(h.getSubscriptionId()); // gọi c.setSubscriptionId()
        c.setHistoryId(h.getId()); // gọi c.setHistoryId()
        c.setDaysGranted(days); // gọi c.setDaysGranted()
        c.setCoinsGranted(coins); // gọi c.setCoinsGranted()
        c.setOldEndDate(h.getOldEndDate()); // gọi c.setOldEndDate()
        c.setNewEndDate(h.getNewEndDate()); // gọi c.setNewEndDate()
        c.setReason(rsn); // gọi c.setReason()
        c.setActorName(billingActor.name()); // gọi c.setActorName()
        c.setActorRole(actor.isAdmin() ? "Admin" : "Operation Manager"); // gọi c.setActorRole()
        c = compensationRepository.save(c); // cập nhật c

        // Thông báo cá nhân cho học viên
        if (notificationService != null) {
            UserDTO target = userService.findById(userId).orElse(null); // target = kết quả userService.findById() → UserService.findById() dòng 822
            notificationService.createPersonalNotification( // gọi notificationService.createPersonalNotification() → NotificationService.createPersonalNotification() dòng 210
                    userId, target != null ? target.getEmail() : null, // gọi target.getEmail()
                    "🎁 Bạn được cấp bù " + days + " ngày VIP" + (coins > 0 ? " và tặng " + coins + " Xu!" : "!"), // tiếp chuỗi của dòng trên
                    "HOT TOPIK đã gia hạn " + days + " ngày quyền lợi Premium, hiệu lực đến " + format(h.getNewEndDate()) // tiếp chuỗi của dòng trên → OperationService.format() dòng 160
                            + (coins > 0 ? ", kèm " + coins + " Xu thưởng." : ".") + " Lý do: " + rsn, // tiếp biểu thức của dòng trên
                    "VIP", "🎁", "/subscription/my-plan" // tiếp chuỗi của dòng trên
            );
        }
        // Trả DTO kèm tên học viên
        User u = userRepository == null ? null : userRepository.findById(userId).orElse(null);
        return toRecord(c, u); // trả toRecord(c, u) → OperationService.toRecord() dòng 225
    }

    // ===== ẨN / HIỆN 1 ĐÁNH GIÁ =====
    // Bật/tắt trạng thái hiển thị (APPROVED/PENDING) cho đánh giá của học viên.
    // Review ẩn vẫn được tính vào điểm trung bình.
    // [Luồng] Gọi từ: OperationPortalController.toggleReview() dòng 638
    public boolean toggleReviewApproval(Long reviewId) {
        // findById(null) của Spring Data ném exception -> chặn trước, trả false như trường hợp không tìm thấy
        if (reviewRepository == null || reviewId == null) return false;
        Optional<Review> review = reviewRepository.findById(reviewId); // review = kết quả reviewRepository.findById()
        if (review.isPresent()) { // nếu review.isPresent()
            Review rev = review.get(); // rev = kết quả review.get()
            // Đảo APPROVED <-> PENDING
            rev.setStatus("APPROVED".equalsIgnoreCase(rev.getStatus()) ? "PENDING" : "APPROVED");
            reviewRepository.save(rev); // gọi reviewRepository.save()
            return true; // trả true
        }
        return false; // trả false
    }

    // ===== PHÁT THÔNG BÁO =====
    // Operation Manager: Soạn và phát thông báo theo nhóm người nhận hoặc đích danh học viên
    // [Luồng] Gọi từ: OperationService.sendAnnouncement() dòng 369, OperationPortalController.sendAnnouncement() dòng 708
    public AnnouncementDTO sendAnnouncement(String title, String content, String audience,
                                            Long targetUserId, String targetUserName, String authorName) { // targetUserId = id người dùng mục tiêu; targetUserName = tên người dùng mục tiêu; authorName = author tên
        // Lưu vào danh sách thông báo đã phát
        long id = annIdGen.incrementAndGet();
        AnnouncementDTO ann = new AnnouncementDTO( // ann = tạo mới AnnouncementDTO
                id, title, content, audience,
                targetUserId, targetUserName, authorName, // id + tên học viên nhận (gửi đích danh), tên người gửi
                LocalDateTime.now().format(FORMATTER) // tiếp câu lệnh của dòng trên
        );
        announcements.put(id, ann); // gọi announcements.put()

        // Phát vào hệ thống thông báo người học
        if (notificationService != null) {
            if ("SPECIFIC".equalsIgnoreCase(audience) && targetUserId != null) { // nếu "SPECIFIC".equalsIgnoreCase(audience) và targetUserId có giá trị
                // Đích danh -> NotificationService.createPersonalNotification()
                notificationService.createPersonalNotification( // → NotificationService.createPersonalNotification() dòng 210
                        targetUserId, null, title, content, "ANNOUNCEMENT", "📢", "/thong-bao" // tiếp câu lệnh của dòng trên
                );
            } else { // trường hợp còn lại
                // Theo nhóm -> NotificationService.createBroadcastNotification()
                notificationService.createBroadcastNotification( // → NotificationService.createBroadcastNotification() dòng 189
                        title, content, audience, "ANNOUNCEMENT", "📢", "/thong-bao", // tiếp câu lệnh của dòng trên
                        LocalDateTime.now().format(FORMATTER) // tiếp câu lệnh của dòng trên
                );
            }
        }

        return ann; // trả ann
    }

    // Phát thông báo tới toàn bộ hoặc nhóm người dùng (overload không chỉ định user cụ thể).
    // [Luồng] Gọi từ: OperationPortalController.sendAnnouncement() dòng 708
    public AnnouncementDTO sendAnnouncement(String title, String content, String audience, String authorName) {
        return sendAnnouncement(title, content, audience, null, null, authorName); // trả sendAnnouncement(title, content, audience, null, … → OperationService.sendAnnouncement() dòng 336
    }
}
