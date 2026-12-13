package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.SubscriptionPlanFeature; // entity SubscriptionPlanFeature
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn

import java.util.Collection; // kiểu Collection
import java.util.List; // kiểu List

// ===== SubscriptionPlanFeatureRepository: QUYỀN LỢI THEO PHIÊN BẢN GÓI =====
// Dùng ở SubscriptionAccessService, SubscriptionPlanService, UserSubscriptionService, PlanVersionService
public interface SubscriptionPlanFeatureRepository extends JpaRepository<SubscriptionPlanFeature, Long> { // kế thừa CRUD sẵn

    // Quyền lợi đang bật của nhiều phiên bản cùng lúc (tránh N+1 khi hiển thị danh sách gói).
    @Query("SELECT pf FROM SubscriptionPlanFeature pf JOIN FETCH pf.feature f JOIN FETCH pf.planVersion v " // nạp kèm quyền lợi + phiên bản
            + "WHERE v.id IN :versionIds AND f.active = true ORDER BY f.sortOrder, f.id") // phiên bản thuộc danh sách, quyền lợi đang bật
    // [Luồng] Gọi từ: PlanVersionService.currentFeatureCodes() dòng 49, SubscriptionAccessService.hasFeature() dòng 89, SubscriptionAccessService.getFeatureLimit() dòng 100, SubscriptionPlanService.toDTOs() dòng 319, UserSubscriptionService.getCurrentSubscription() dòng 269
    List<SubscriptionPlanFeature> findActiveByVersionIds(@Param("versionIds") Collection<Long> versionIds); // versionIds
}
