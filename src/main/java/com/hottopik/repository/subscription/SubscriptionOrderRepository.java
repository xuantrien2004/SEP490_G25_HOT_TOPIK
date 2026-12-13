package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.OrderStatus; // entity OrderStatus
import com.hottopik.entity.subscription.SubscriptionOrder; // entity SubscriptionOrder
import jakarta.persistence.LockModeType; // kiểu khoá
import org.springframework.data.domain.Page; // trang kết quả
import org.springframework.data.domain.Pageable; // tham số phân trang
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Lock; // khoá bản ghi khi đọc
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn

import java.time.LocalDateTime; // ngày giờ
import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== SubscriptionOrderRepository: ĐƠN MUA GÓI =====
// Dùng ở SubscriptionOrderService, PaymentService, UserSubscriptionService, OperationService
public interface SubscriptionOrderRepository extends JpaRepository<SubscriptionOrder, Long> { // kế thừa CRUD sẵn

    // Đơn theo mã kèm gói
    // [Luồng] Gọi từ: SubscriptionOrderService.newUniqueCode() dòng 114, SubscriptionOrderService.getOrderForUser() dòng 124
    @Query("SELECT o FROM SubscriptionOrder o JOIN FETCH o.plan WHERE o.orderCode = :orderCode") // câu JPQL tự viết
    Optional<SubscriptionOrder> findByOrderCode(@Param("orderCode") String orderCode); // orderCode

    // Khoá ghi đơn
    // [Luồng] Gọi từ: PaymentService.createPayment() dòng 90, PaymentService.applyResult() dòng 322, PaymentService.markAmountMismatch() dòng 400, PaymentService.doCancel() dòng 537, PaymentService.expireOrder() dòng 584, UserSubscriptionService.refundOrder() dòng 149
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("SELECT o FROM SubscriptionOrder o WHERE o.id = :id") // câu JPQL tự viết
    Optional<SubscriptionOrder> findByIdForUpdate(@Param("id") Long id); // id đơn

    @Query(value = "SELECT o FROM SubscriptionOrder o WHERE o.userId = :userId AND (:status IS NULL OR o.status = :status)", // đơn của học viên, lọc trạng thái
            countQuery = "SELECT COUNT(o) FROM SubscriptionOrder o WHERE o.userId = :userId AND (:status IS NULL OR o.status = :status)") // câu đếm
    // [Luồng] Gọi từ: SubscriptionOrderService.getUserOrders() dòng 134
    Page<SubscriptionOrder> findByUser(@Param("userId") Long userId, @Param("status") OrderStatus status, Pageable pageable); // userId, status, phân trang

    // Đơn đang chờ thanh toán còn hiệu lực của cùng học viên + gói (tái sử dụng khi bấm thanh toán nhiều lần).
    Optional<SubscriptionOrder> findFirstByUserIdAndPlan_IdAndStatusAndExpiresAtAfterOrderByCreatedAtDesc( // SELECT bản đầu tiên theo userId, plan.id, status, expiresAt sau mốc, sắp createdAt giảm
            Long userId, Long planId, OrderStatus status, LocalDateTime now); // userId, planId, status, now

    List<SubscriptionOrder> findByUserIdAndPlan_IdAndStatus(Long userId, Long planId, OrderStatus status); // SELECT theo userId và plan.id và status

    List<SubscriptionOrder> findTop100ByStatusAndExpiresAtBeforeOrderByExpiresAtAsc(OrderStatus status, LocalDateTime now); // đơn chờ đã quá hạn (job hết hạn)

    long countByStatus(OrderStatus status); // đếm theo status

    // Đơn hàng mới nhất trước (Operation Manager theo dõi / hoàn tiền).
    List<SubscriptionOrder> findTop500ByOrderByCreatedAtDescIdDesc(); // SELECT tối đa 500 bản tất cả, sắp createdAt giảm, id giảm
}
