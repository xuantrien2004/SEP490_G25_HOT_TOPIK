package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.SubscriptionAction; // entity SubscriptionAction
import com.hottopik.entity.subscription.SubscriptionHistory; // entity SubscriptionHistory
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.Collection; // kiểu Collection
import java.util.List; // kiểu List

// ===== SubscriptionHistoryRepository: LỊCH SỬ KÍCH HOẠT / GIA HẠN / HẾT HẠN PREMIUM =====
// Dùng ở UserSubscriptionService
public interface SubscriptionHistoryRepository extends JpaRepository<SubscriptionHistory, Long> { // kế thừa CRUD sẵn

    boolean existsByOrderIdAndActionTypeIn(Long orderId, Collection<SubscriptionAction> actions); // đơn đã được dùng để cấp Premium chưa (chống cấp 2 lần)

    List<SubscriptionHistory> findByUserIdOrderByCreatedAtDescIdDesc(Long userId); // SELECT theo userId, sắp createdAt giảm, id giảm

    List<SubscriptionHistory> findByOrderIdAndActionTypeIn(Long orderId, Collection<SubscriptionAction> actions); // SELECT theo orderId và actionType thuộc danh sách
}
