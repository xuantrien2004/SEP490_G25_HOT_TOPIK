package com.hottopik.dto.subscription; // gói com.hottopik.dto.subscription

// ===== PlanFeatureDTO: 1 QUYỀN LỢI HIỂN THỊ =====
// Tạo ở SubscriptionPlanService, UserSubscriptionService; hiển thị ở trang bảng giá / Gói của tôi
// Một quyền lợi hiển thị cho người dùng.
public record PlanFeatureDTO(String code, String name, String description, String tier, Integer limitValue) { // mã, tên, mô tả, FREE / PREMIUM, hạn mức

    public boolean isPremiumOnly() { // getter premiumOnly
        return "PREMIUM".equals(tier); // chỉ có ở gói Premium
    }
}
