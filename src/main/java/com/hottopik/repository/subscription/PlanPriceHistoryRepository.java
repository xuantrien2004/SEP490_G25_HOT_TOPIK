package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.PlanPriceHistory; // entity PlanPriceHistory
import org.springframework.data.domain.Page; // trang kết quả
import org.springframework.data.domain.Pageable; // tham số phân trang
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn

// ===== PlanPriceHistoryRepository: LỊCH SỬ GIÁ GÓI =====
// Dùng ở SubscriptionPlanService
// Chỉ đọc và thêm mới; không cung cấp chức năng sửa/xóa lịch sử giá trên giao diện.
public interface PlanPriceHistoryRepository extends JpaRepository<PlanPriceHistory, Long> { // kế thừa CRUD sẵn

    @Query(value = "SELECT h FROM PlanPriceHistory h WHERE (:planId IS NULL OR h.plan.id = :planId)", // lọc theo gói (null = tất cả)
            countQuery = "SELECT COUNT(h) FROM PlanPriceHistory h WHERE (:planId IS NULL OR h.plan.id = :planId)") // câu đếm
    // [Luồng] Gọi từ: SubscriptionPlanService.getPriceHistory() dòng 286
    Page<PlanPriceHistory> search(@Param("planId") Long planId, Pageable pageable); // planId, phân trang
}
