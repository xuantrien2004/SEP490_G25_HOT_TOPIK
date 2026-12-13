package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.PlanTier; // entity PlanTier
import com.hottopik.entity.subscription.SubscriptionFeature; // entity SubscriptionFeature
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.Collection; // kiểu Collection
import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== SubscriptionFeatureRepository: QUYỀN LỢI GÓI HỌC =====
// Dùng ở SubscriptionAccessService, SubscriptionPlanService, PlanVersionService, SubscriptionDataSeeder
public interface SubscriptionFeatureRepository extends JpaRepository<SubscriptionFeature, Long> { // kế thừa CRUD sẵn

    // [Luồng] Gọi từ: SubscriptionAccessService.hasFeature() dòng 83, SubscriptionDataSeeder.feature() dòng 70
    Optional<SubscriptionFeature> findByCode(String code); // SELECT theo code

    // [Luồng] Gọi từ: PlanVersionService.defaultFeatureCodes() dòng 37, SubscriptionPlanService.getActiveFeatures() dòng 76, SubscriptionPlanService.toDTOs() dòng 325
    List<SubscriptionFeature> findByActiveTrueOrderBySortOrderAscIdAsc(); // SELECT theo active = true, sắp sortOrder tăng, id tăng

    // [Luồng] Gọi từ: SubscriptionPlanService.mergeFeatureCodes() dòng 300, 302
    List<SubscriptionFeature> findByActiveTrueAndTierOrderBySortOrderAscIdAsc(PlanTier tier); // SELECT theo active = true và tier, sắp sortOrder tăng, id tăng

    // [Luồng] Gọi từ: PlanVersionService.createVersion() dòng 70
    List<SubscriptionFeature> findByCodeIn(Collection<String> codes); // SELECT theo code thuộc danh sách
}
