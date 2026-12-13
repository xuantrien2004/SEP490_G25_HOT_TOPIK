package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.PaymentStatus; // entity PaymentStatus
import com.hottopik.entity.subscription.PaymentTransaction; // entity PaymentTransaction
import jakarta.persistence.LockModeType; // kiểu khoá
import org.springframework.data.domain.Page; // trang kết quả
import org.springframework.data.domain.Pageable; // tham số phân trang
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Lock; // khoá bản ghi khi đọc
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn

import java.time.LocalDateTime; // ngày giờ
import java.util.Collection; // kiểu Collection
import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== PaymentTransactionRepository: GIAO DỊCH THANH TOÁN VNPAY =====
// Dùng ở PaymentService, RevenueService, SubscriptionOrderService
public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> { // kế thừa CRUD sẵn

    // Khóa ghi giao dịch khi xử lý IPN / đối soát: hai callback đồng thời được xử lý tuần tự.
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("SELECT t FROM PaymentTransaction t WHERE t.paymentProvider = :provider " // theo nhà cung cấp
            + "AND t.paymentEnvironment = :env AND t.providerTxnRef = :txnRef") // môi trường + mã giao dịch
    Optional<PaymentTransaction> findByTxnRefForUpdate(@Param("provider") String provider, @Param("env") String env, // provider, env
                                                       @Param("txnRef") String txnRef); // txnRef = mã giao dịch

    // Khoá ghi giao dịch theo id
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("SELECT t FROM PaymentTransaction t WHERE t.id = :id") // câu JPQL tự viết
    Optional<PaymentTransaction> findByIdForUpdate(@Param("id") Long id); // id giao dịch

    @Query("SELECT t FROM PaymentTransaction t JOIN FETCH t.order o WHERE t.providerTxnRef = :txnRef") // câu JPQL tự viết
    Optional<PaymentTransaction> findByProviderTxnRef(@Param("txnRef") String txnRef); // giao dịch theo mã, kèm đơn

    @Query("SELECT t FROM PaymentTransaction t JOIN FETCH t.order o JOIN FETCH o.plan WHERE t.id = :id") // câu JPQL tự viết
    Optional<PaymentTransaction> findDetailById(@Param("id") Long id); // chi tiết giao dịch kèm đơn + gói

    List<PaymentTransaction> findByOrder_IdOrderByCreatedAtDesc(Long orderId); // SELECT theo order.id, sắp createdAt giảm

    List<PaymentTransaction> findByOrder_IdAndStatus(Long orderId, PaymentStatus status); // SELECT theo order.id và status

    long countByOrder_Id(Long orderId); // đếm theo order.id

    long countByStatus(PaymentStatus status); // đếm theo status

    // Tìm kiếm giao dịch cho Operation/Admin. Từ khóa: mã đơn, mã VNPay, mã tham chiếu hoặc người mua (userIds).
    @Query(value = "SELECT t FROM PaymentTransaction t JOIN FETCH t.order o WHERE " // câu lấy dữ liệu
            + "(:status IS NULL OR t.status = :status) AND (:planId IS NULL OR o.plan.id = :planId) " // lọc trạng thái, gói
            + "AND (:fromTime IS NULL OR t.createdAt >= :fromTime) AND (:toTime IS NULL OR t.createdAt < :toTime) " // lọc khoảng thời gian
            + "AND (:keyword IS NULL OR o.orderCode LIKE CONCAT('%', :keyword, '%') " // từ khoá: mã đơn
            + "OR t.providerTransactionNo LIKE CONCAT('%', :keyword, '%') OR t.providerTxnRef LIKE CONCAT('%', :keyword, '%') " // mã VNPay, mã tham chiếu
            + "OR o.userId IN :userIds)", // hoặc người mua
            countQuery = "SELECT COUNT(t) FROM PaymentTransaction t JOIN t.order o WHERE " // câu đếm tổng
            + "(:status IS NULL OR t.status = :status) AND (:planId IS NULL OR o.plan.id = :planId) " // cùng điều kiện
            + "AND (:fromTime IS NULL OR t.createdAt >= :fromTime) AND (:toTime IS NULL OR t.createdAt < :toTime) " // tiếp
            + "AND (:keyword IS NULL OR o.orderCode LIKE CONCAT('%', :keyword, '%') " // tiếp
            + "OR t.providerTransactionNo LIKE CONCAT('%', :keyword, '%') OR t.providerTxnRef LIKE CONCAT('%', :keyword, '%') " // tiếp
            + "OR o.userId IN :userIds)") // tiếp
    Page<PaymentTransaction> search(@Param("keyword") String keyword, @Param("userIds") Collection<Long> userIds, // từ khoá, id người mua
                                    @Param("status") PaymentStatus status, @Param("planId") Long planId, // trạng thái, gói
                                    @Param("fromTime") LocalDateTime from, @Param("toTime") LocalDateTime to, Pageable pageable); // khoảng thời gian, phân trang

    // Giao dịch Sandbox thành công đã xác minh trong khoảng thời gian (báo cáo doanh thu mô phỏng).
    @Query("SELECT t FROM PaymentTransaction t JOIN FETCH t.order o WHERE t.status = com.hottopik.entity.subscription.PaymentStatus.SUCCESS " // SUCCESS
            + "AND t.paymentEnvironment = 'SANDBOX' AND t.paidAt >= :fromTime AND t.paidAt < :toTime ORDER BY t.paidAt") // SANDBOX, trong khoảng
    List<PaymentTransaction> findSuccessBetween(@Param("fromTime") LocalDateTime from, @Param("toTime") LocalDateTime to); // from, to

    // Tổng tiền thành công trong khoảng
    @Query("SELECT COALESCE(SUM(t.paidAmount), 0) FROM PaymentTransaction t WHERE t.status = com.hottopik.entity.subscription.PaymentStatus.SUCCESS " // SUM số tiền SUCCESS
            + "AND t.paymentEnvironment = 'SANDBOX' AND t.paidAt >= :fromTime AND t.paidAt < :toTime") // SANDBOX, trong khoảng
    Long sumSuccessAmount(@Param("fromTime") LocalDateTime from, @Param("toTime") LocalDateTime to); // from, to

    // Tổng tiền thành công mọi thời điểm
    @Query("SELECT COALESCE(SUM(t.paidAmount), 0) FROM PaymentTransaction t WHERE t.status = com.hottopik.entity.subscription.PaymentStatus.SUCCESS " // SUM số tiền SUCCESS
            + "AND t.paymentEnvironment = 'SANDBOX'") // SANDBOX
    Long sumAllSuccessAmount(); // hàm

    List<PaymentTransaction> findTop10ByStatusOrderByPaidAtDesc(PaymentStatus status); // SELECT tối đa 10 bản theo status, sắp paidAt giảm
}
