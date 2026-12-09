package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.SubscriptionPlan; // entity SubscriptionPlan
import com.hottopik.entity.subscription.SubscriptionPlanStatus; // entity SubscriptionPlanStatus
import jakarta.persistence.LockModeType; // kiểu khoá
import org.springframework.data.domain.Page; // trang kết quả
import org.springframework.data.domain.Pageable; // tham số phân trang
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Lock; // khoá bản ghi khi đọc
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== SubscriptionPlanRepository: GÓI HỌC =====
// Dùng ở SubscriptionPlanService, SubscriptionOrderService, SubscriptionDataSeeder
public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlan, Long> { // kế thừa CRUD sẵn

    Optional<SubscriptionPlan> findByCode(String code); // SELECT theo code

    boolean existsByCodeIgnoreCase(String code); // kiểm tra tồn tại theo code (không phân biệt hoa thường)

    List<SubscriptionPlan> findByStatusOrderBySortOrderAscIdAsc(SubscriptionPlanStatus status); // SELECT theo status, sắp sortOrder tăng, id tăng

    List<SubscriptionPlan> findAllByOrderBySortOrderAscIdAsc(); // SELECT tất cả, sắp sortOrder tăng, id tăng

    long countByStatus(SubscriptionPlanStatus status); // đếm theo status

    @Query("SELECT p FROM SubscriptionPlan p WHERE (:status IS NULL OR p.status = :status) AND " // lọc trạng thái
            + "(:keyword IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%')) " // từ khoá trong tên
            + "OR LOWER(p.code) LIKE LOWER(CONCAT('%', :keyword, '%')))") // hoặc mã
    Page<SubscriptionPlan> search(@Param("keyword") String keyword, @Param("status") SubscriptionPlanStatus status, Pageable pageable); // keyword, status, phân trang

    // Khoá ghi gói
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("SELECT p FROM SubscriptionPlan p WHERE p.id = :id") // câu JPQL tự viết
    Optional<SubscriptionPlan> findByIdForUpdate(@Param("id") Long id); // id gói
}
