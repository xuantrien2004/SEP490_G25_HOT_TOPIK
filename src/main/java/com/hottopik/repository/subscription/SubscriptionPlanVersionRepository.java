package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.SubscriptionPlanVersion; // entity SubscriptionPlanVersion
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn

import java.util.Collection; // kiểu Collection
import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== SubscriptionPlanVersionRepository: PHIÊN BẢN GÓI =====
// Dùng ở SubscriptionPlanService, SubscriptionOrderService, PlanVersionService
public interface SubscriptionPlanVersionRepository extends JpaRepository<SubscriptionPlanVersion, Long> { // kế thừa CRUD sẵn

    // Phiên bản hiện hành của nhiều gói trong một truy vấn.
    // [Luồng] Gọi từ: SubscriptionPlanService.toDTOs() dòng 315
    @Query("SELECT v FROM SubscriptionPlanVersion v JOIN FETCH v.plan p WHERE p.id IN :planIds AND v.versionNumber = p.currentVersionNo") // câu JPQL tự viết
    List<SubscriptionPlanVersion> findCurrentByPlanIds(@Param("planIds") Collection<Long> planIds); // planIds

    // [Luồng] Gọi từ: PlanVersionService.currentFeatureCodes() dòng 48, SubscriptionOrderService.createOrder() dòng 86
    Optional<SubscriptionPlanVersion> findByPlan_IdAndVersionNumber(Long planId, int versionNumber); // SELECT theo plan.id và versionNumber

    // [Luồng] Gọi từ: SubscriptionPlanService.getVersions() dòng 278
    List<SubscriptionPlanVersion> findByPlan_IdOrderByVersionNumberDesc(Long planId); // SELECT theo plan.id, sắp versionNumber giảm
}
