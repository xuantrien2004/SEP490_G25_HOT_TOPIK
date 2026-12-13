package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.entity.subscription.*; // entity gói, phiên bản, quyền lợi, PlanTier
import com.hottopik.repository.subscription.*; // các repository gói học
import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)
import org.springframework.stereotype.Service; // đánh dấu Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.util.*; // List, Map...
import java.util.stream.Collectors; // gom stream

// ===== PlanVersionService: PHIÊN BẢN GÓI HỌC + QUYỀN LỢI =====
// Gọi từ SubscriptionPlanService (tạo nháp, sửa gói, đổi giá, mở bán) và SubscriptionDataSeeder (phiên bản đầu tiên).
// Mỗi lần gói thay đổi sinh 1 SubscriptionPlanVersion bất biến; đơn hàng (SubscriptionOrderService) chốt theo phiên bản này.
// (Thay cho PlanApprovalService cũ: luồng Admin phê duyệt đã gỡ, chỉ giữ phần tạo phiên bản.)
@Service // Spring bean (service)
public class PlanVersionService { // khai báo class PlanVersionService

    private final SubscriptionPlanVersionRepository versions; // các phiên bản
    private final SubscriptionFeatureRepository features; // quyền lợi
    private final SubscriptionPlanFeatureRepository planFeatures; // quyền lợi gói

    // ===== CONSTRUCTOR: Spring truyền 3 repository =====
    // [Luồng] Constructor: Spring tự tạo bean PlanVersionService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public PlanVersionService(SubscriptionPlanVersionRepository versions, SubscriptionFeatureRepository features, // constructor PlanVersionService
                              SubscriptionPlanFeatureRepository planFeatures) { // planFeatures = quyền lợi gói
        this.versions = versions; // gán versions do Spring truyền vào
        this.features = features; // gán features do Spring truyền vào
        this.planFeatures = planFeatures; // gán planFeatures do Spring truyền vào
    }


    // ===== QUYỀN LỢI MẶC ĐỊNH THEO LOẠI GÓI =====
    // Gọi từ SubscriptionPlanService.submitDraft(), currentFeatureCodes(), createVersion()
    // Quyền lợi mặc định theo loại gói: Free = quyền lợi FREE; Premium = FREE + PREMIUM (chỉ những quyền lợi đang bật).
    public List<String> defaultFeatureCodes(PlanTier tier) { // tier = FREE / PREMIUM
        return features.findByActiveTrueOrderBySortOrderAscIdAsc().stream() // quyền lợi đang bật → SubscriptionFeatureRepository.findByActiveTrueOrderBySortOrderAscIdAsc() dòng 19
                .filter(f -> f.getTier() == PlanTier.FREE || tier == PlanTier.PREMIUM) // Free, hoặc mọi quyền lợi nếu gói Premium
                .map(SubscriptionFeature::getCode) // lấy mã
                .collect(Collectors.toList()); // danh sách
    }

    // ===== QUYỀN LỢI CỦA PHIÊN BẢN HIỆN TẠI =====
    // Gọi từ SubscriptionPlanService.requestPriceChange()
    // Mã quyền lợi của phiên bản gói hiện hành (gói chưa duyệt lần nào thì lấy quyền lợi mặc định).
    public List<String> currentFeatureCodes(SubscriptionPlan plan) { // plan = gói
        if (plan.getCurrentVersionNo() <= 0) return defaultFeatureCodes(plan.getTier()); // chưa có phiên bản -> mặc định → PlanVersionService.defaultFeatureCodes() dòng 36
        return versions.findByPlan_IdAndVersionNumber(plan.getId(), plan.getCurrentVersionNo()) // phiên bản hiện tại → SubscriptionPlanVersionRepository.findByPlan_IdAndVersionNumber() dòng 22
                .map(v -> planFeatures.findActiveByVersionIds(List.of(v.getId())).stream() // quyền lợi của phiên bản → SubscriptionPlanFeatureRepository.findActiveByVersionIds() dòng 19
                        .map(pf -> pf.getFeature().getCode()).collect(Collectors.toList())) // lấy mã
                .orElseGet(() -> defaultFeatureCodes(plan.getTier())); // không tìm thấy -> mặc định → PlanVersionService.defaultFeatureCodes() dòng 36
    }

    // ===== TẠO PHIÊN BẢN GÓI MỚI =====
    // Gọi từ SubscriptionPlanService (sửa gói, đổi giá, mở bán), SubscriptionDataSeeder; đơn hàng chốt theo phiên bản này
    // Tạo phiên bản mới (bất biến) từ dữ liệu hiện tại của gói. Không sửa phiên bản cũ.
    @Transactional // giao dịch DB
    public SubscriptionPlanVersion createVersion(SubscriptionPlan plan, List<String> featureCodes, String actorName) { // plan = gói, featureCodes = quyền lợi, actorName = người tạo
        SubscriptionPlanVersion v = new SubscriptionPlanVersion(); // phiên bản mới
        v.setPlan(plan); // thuộc gói
        v.setVersionNumber(plan.getCurrentVersionNo() + 1); // số phiên bản = hiện tại + 1
        v.setName(plan.getName()); // tên
        v.setDescription(plan.getDescription()); // mô tả
        v.setPrice(plan.getPrice()); // giá
        v.setDurationDays(plan.getDurationDays()); // số ngày
        v.setEffectiveAt(PaymentDateTimeUtil.now()); // hiệu lực từ bây giờ → PaymentDateTimeUtil.now() dòng 23
        v.setCreatedBy(actorName); // người tạo
        versions.save(v); // INSERT phiên bản
        List<String> codes = featureCodes == null || featureCodes.isEmpty() ? defaultFeatureCodes(plan.getTier()) : featureCodes; // không truyền quyền lợi -> mặc định → PlanVersionService.defaultFeatureCodes() dòng 36
        for (SubscriptionFeature f : features.findByCodeIn(codes)) { // duyệt quyền lợi theo mã → SubscriptionFeatureRepository.findByCodeIn() dòng 25
            if (f.getTier() == PlanTier.PREMIUM && plan.getTier() != PlanTier.PREMIUM) continue; // gói Free không nhận quyền lợi Premium
            SubscriptionPlanFeature pf = new SubscriptionPlanFeature(); // liên kết mới
            pf.setPlanVersion(v); // phiên bản
            pf.setFeature(f); // quyền lợi
            planFeatures.save(pf); // INSERT
        }
        plan.setCurrentVersionNo(v.getVersionNumber()); // gói trỏ tới phiên bản mới
        return v; // trả phiên bản
    }
}
