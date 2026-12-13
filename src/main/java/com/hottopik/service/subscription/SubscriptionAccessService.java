package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.entity.subscription.PlanTier; // enum FREE / PREMIUM
import com.hottopik.entity.subscription.SubscriptionFeature; // entity quyền lợi
import com.hottopik.entity.subscription.SubscriptionPlanFeature; // liên kết phiên bản gói - quyền lợi (kèm hạn mức)
import com.hottopik.entity.subscription.UserSubscription; // entity gói đang dùng của học viên
import com.hottopik.repository.subscription.SubscriptionFeatureRepository; // repo quyền lợi
import com.hottopik.repository.subscription.SubscriptionPlanFeatureRepository; // repo quyền lợi theo phiên bản gói
import com.hottopik.repository.subscription.UserSubscriptionRepository; // repo gói của học viên
import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (múi giờ thanh toán)
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.time.Duration; // tính số phút còn lại
import java.time.LocalDateTime; // mốc thời gian
import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== SubscriptionAccessService: KIỂM TRA QUYỀN PREMIUM =====
// Gọi từ SubscriptionSessionInterceptor (gắn cờ VIP vào session), PaymentService, UserSubscriptionService
// Kiểm tra quyền lợi học tập (Entitlement). Role không đổi khi mua Premium (vẫn là học viên);
// quyền Premium chỉ dựa vào bản ghi subscription hợp lệ TẠI THỜI ĐIỂM truy cập
// (ACTIVE + đã bắt đầu + chưa hết hạn), không phụ thuộc Scheduler.
@Service // Spring bean
public class SubscriptionAccessService { // khai báo class

    private final UserSubscriptionRepository subscriptions; // repo gói của học viên
    private final SubscriptionFeatureRepository features; // repo quyền lợi
    private final SubscriptionPlanFeatureRepository planFeatures; // repo quyền lợi theo phiên bản gói

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean SubscriptionAccessService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public SubscriptionAccessService(UserSubscriptionRepository subscriptions, SubscriptionFeatureRepository features, // Spring truyền repo
                                     SubscriptionPlanFeatureRepository planFeatures) { // repo quyền lợi theo phiên bản
        this.subscriptions = subscriptions; // gán repo gói học viên
        this.features = features; // gán repo quyền lợi
        this.planFeatures = planFeatures; // gán repo quyền lợi phiên bản
    }

    // ===== GÓI PREMIUM ĐANG HỢP LỆ =====
    // Gọi từ PaymentService, UserSubscriptionService và các hàm dưới
    // Premium đang hợp lệ của học viên (ACTIVE, đã bắt đầu, chưa hết hạn), nếu có.
    @Transactional(readOnly = true) // chỉ đọc
    public Optional<UserSubscription> getValidSubscription(Long userId) { // userId = id học viên
        if (userId == null) return Optional.empty(); // khách thì không có
        List<UserSubscription> valid = subscriptions.findValid(userId, PaymentDateTimeUtil.now()); // query findValid: ACTIVE, đã bắt đầu, chưa hết hạn → UserSubscriptionRepository.findValid() dòng 24 → PaymentDateTimeUtil.now() dòng 23
        return valid.isEmpty() ? Optional.empty() : Optional.of(valid.get(0)); // lấy bản đầu tiên
    }

    // ===== RECORD PremiumSnapshot: TÊN GÓI + NGÀY HẾT HẠN =====
    public record PremiumSnapshot(String planName, LocalDateTime endsAt) {} // dùng để hiện trên header

    // ===== ẢNH CHỤP PREMIUM CHO SESSION =====
    // Gọi từ SubscriptionSessionInterceptor mỗi request
    // Tên gói + ngày hết hạn của Premium hợp lệ (đọc trong transaction để không lỗi lazy loading).
    @Transactional(readOnly = true) // chỉ đọc
    public Optional<PremiumSnapshot> premiumSnapshot(Long userId) { // userId = id học viên
        return getValidSubscription(userId).map(s -> new PremiumSnapshot( // lấy gói hợp lệ rồi chuyển thành PremiumSnapshot → SubscriptionAccessService.getValidSubscription() dòng 44
                s.getPlanVersion() != null ? s.getPlanVersion().getName() // tên theo phiên bản gói
                        : s.getPlan() != null ? s.getPlan().getName() : "Premium", // hoặc tên gói, mặc định "Premium"
                s.getEndsAt())); // ngày hết hạn
    }

    // ===== CÓ PREMIUM KHÔNG =====
    // Học viên có Premium hợp lệ tại thời điểm hiện tại không.
    // [Luồng] Gọi từ: SubscriptionAccessService.isPremium() dòng 74
    public boolean hasActiveSubscription(Long userId) { // userId
        return getValidSubscription(userId).isPresent(); // có gói hợp lệ → SubscriptionAccessService.getValidSubscription() dòng 44
    }

    // Tên gọi khác của hasActiveSubscription, dùng ở các chức năng Premium.
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public boolean isPremium(Long userId) { // userId
        return hasActiveSubscription(userId); // gọi hasActiveSubscription() → SubscriptionAccessService.hasActiveSubscription() dòng 67
    }

    // ===== CÓ QUYỀN LỢI NÀY KHÔNG =====
    // Quyền lợi FREE: ai cũng có. Quyền lợi PREMIUM: cần Premium hợp lệ và phiên bản gói đã mua có quyền lợi đó
    // (dữ liệu cũ không có phiên bản gói thì được hưởng toàn bộ quyền lợi Premium đang bật).
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true) // chỉ đọc
    public boolean hasFeature(Long userId, String featureCode) { // featureCode = mã quyền lợi (vd TEACHER_WRITING_REVIEW)
        Optional<SubscriptionFeature> feature = features.findByCode(featureCode).filter(SubscriptionFeature::isActive); // quyền lợi đang bật → SubscriptionFeatureRepository.findByCode() dòng 16
        if (feature.isEmpty()) return false; // không có / đã tắt
        if (feature.get().getTier() == PlanTier.FREE) return true; // quyền lợi Free
        Optional<UserSubscription> sub = getValidSubscription(userId); // gói hợp lệ → SubscriptionAccessService.getValidSubscription() dòng 44
        if (sub.isEmpty()) return false; // không có Premium
        if (sub.get().getPlanVersion() == null) return true; // dữ liệu cũ không có phiên bản -> có
        return planFeatures.findActiveByVersionIds(List.of(sub.get().getPlanVersion().getId())).stream() // quyền lợi của phiên bản gói đã mua → SubscriptionPlanFeatureRepository.findActiveByVersionIds() dòng 19
                .anyMatch(pf -> pf.getFeature().getCode().equals(featureCode)); // có mã cần tìm
    }

    // ===== HẠN MỨC QUYỀN LỢI =====
    // Hạn mức của quyền lợi theo gói hiện tại; null = không có hạn mức riêng.
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true) // chỉ đọc
    public Integer getFeatureLimit(Long userId, String featureCode) { // userId, mã quyền lợi
        return getValidSubscription(userId) // gói hợp lệ → SubscriptionAccessService.getValidSubscription() dòng 44
                .filter(s -> s.getPlanVersion() != null) // có phiên bản gói
                .flatMap(s -> planFeatures.findActiveByVersionIds(List.of(s.getPlanVersion().getId())).stream() // quyền lợi của phiên bản → SubscriptionPlanFeatureRepository.findActiveByVersionIds() dòng 19
                        .filter(pf -> pf.getFeature().getCode().equals(featureCode)) // đúng mã
                        .map(SubscriptionPlanFeature::getLimitValue) // lấy hạn mức
                        .findFirst()) // đầu tiên
                .orElse(null); // không có -> null
    }

    // ===== SỐ NGÀY PREMIUM CÒN LẠI =====
    // Số ngày còn lại (làm tròn lên); 0 nếu không có Premium; -1 nếu Premium không thời hạn (dữ liệu cũ).
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public long getRemainingDays(Long userId) { // userId
        return getValidSubscription(userId).map(s -> remainingDays(s, PaymentDateTimeUtil.now())).orElse(0L); // tính qua remainingDays() → SubscriptionAccessService.getValidSubscription() dòng 44 → SubscriptionAccessService.remainingDays() dòng 116 → PaymentDateTimeUtil.now() dòng 23
    }

    // Hàm phụ: số ngày còn lại tại thời điểm now (package-private để test)
    // [Luồng] Gọi từ: SubscriptionAccessService.getRemainingDays() dòng 111, UserSubscriptionService.getCurrentSubscription() dòng 260, UserSubscriptionService.getActivePremiumUsers() dòng 304
    static long remainingDays(UserSubscription s, LocalDateTime now) {
        if (s.getEndsAt() == null) return -1; // không có hạn -> -1
        long minutes = Duration.between(now, s.getEndsAt()).toMinutes(); // số phút còn lại
        return minutes <= 0 ? 0 : (minutes + 1439) / 1440; // làm tròn lên theo ngày (1440 phút)
    }
}
