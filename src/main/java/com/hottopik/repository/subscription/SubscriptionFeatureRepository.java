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

    Optional<SubscriptionFeature> findByCode(String code); // SELECT theo code

    List<SubscriptionFeature> findByActiveTrueOrderBySortOrderAscIdAsc(); // SELECT theo active = true, sắp sortOrder tăng, id tăng

    List<SubscriptionFeature> findByActiveTrueAndTierOrderBySortOrderAscIdAsc(PlanTier tier); // SELECT theo active = true và tier, sắp sortOrder tăng, id tăng

    List<SubscriptionFeature> findByCodeIn(Collection<String> codes); // SELECT theo code thuộc danh sách
}
