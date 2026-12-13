package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.SubscriptionStatus; // entity SubscriptionStatus
import com.hottopik.entity.subscription.UserSubscription; // entity UserSubscription
import jakarta.persistence.LockModeType; // kiểu khoá
import org.springframework.data.domain.Page; // trang kết quả
import org.springframework.data.domain.Pageable; // tham số phân trang
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Lock; // khoá bản ghi khi đọc
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn

import java.time.LocalDateTime; // ngày giờ
import java.util.List; // kiểu List

// ===== UserSubscriptionRepository: PREMIUM CỦA HỌC VIÊN (BẢNG subscriptions) =====
// Dùng ở SubscriptionAccessService, UserSubscriptionService, RevenueService
public interface UserSubscriptionRepository extends JpaRepository<UserSubscription, Long> { // kế thừa CRUD sẵn

    // Premium hợp lệ tại thời điểm now (không phụ thuộc Scheduler đã cập nhật EXPIRED hay chưa).
    @Query("SELECT s FROM UserSubscription s WHERE s.userId = :userId AND s.status = com.hottopik.entity.subscription.SubscriptionStatus.ACTIVE " // của học viên, ACTIVE
            + "AND s.startsAt <= :now AND (s.endsAt IS NULL OR s.endsAt > :now) ORDER BY s.endsAt DESC") // đã bắt đầu, chưa hết hạn
    // [Luồng] Gọi từ: SubscriptionAccessService.getValidSubscription() dòng 46
    List<UserSubscription> findValid(@Param("userId") Long userId, @Param("now") LocalDateTime now); // userId, now

    // Khoá ghi các bản ghi ACTIVE của học viên
    // [Luồng] Gọi từ: UserSubscriptionService.lockCurrent() dòng 123
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("SELECT s FROM UserSubscription s WHERE s.userId = :userId AND s.status = com.hottopik.entity.subscription.SubscriptionStatus.ACTIVE") // câu JPQL tự viết
    List<UserSubscription> findActiveForUpdate(@Param("userId") Long userId); // userId

    // [Luồng] Gọi từ: UserSubscriptionService.expireSubscriptions() dòng 322
    List<UserSubscription> findTop200ByStatusAndEndsAtLessThanEqual(SubscriptionStatus status, LocalDateTime now); // SELECT tối đa 200 bản theo status và endsAt <=

    // Premium sắp hết hạn trong khoảng (nhắc gia hạn)
    @Query("SELECT s FROM UserSubscription s WHERE s.status = com.hottopik.entity.subscription.SubscriptionStatus.ACTIVE " // ACTIVE
            + "AND s.endsAt > :now AND s.endsAt <= :until") // hết hạn trong (now, until]
    // [Luồng] Gọi từ: UserSubscriptionService.remindExpiring() dòng 348
    List<UserSubscription> findEndingBetween(@Param("now") LocalDateTime now, @Param("until") LocalDateTime until); // now, until

    @Query(value = "SELECT s FROM UserSubscription s WHERE s.status = com.hottopik.entity.subscription.SubscriptionStatus.ACTIVE " // mọi Premium còn hiệu lực
            + "AND s.startsAt <= :now AND (s.endsAt IS NULL OR s.endsAt > :now)", // đã bắt đầu, chưa hết hạn
            countQuery = "SELECT COUNT(s) FROM UserSubscription s WHERE s.status = com.hottopik.entity.subscription.SubscriptionStatus.ACTIVE " // câu đếm
            + "AND s.startsAt <= :now AND (s.endsAt IS NULL OR s.endsAt > :now)") // cùng điều kiện
    // [Luồng] Gọi từ: UserSubscriptionService.getActivePremiumUsers() dòng 296
    Page<UserSubscription> findAllValid(@Param("now") LocalDateTime now, Pageable pageable); // now, phân trang

    // Số học viên đang có Premium
    @Query("SELECT COUNT(DISTINCT s.userId) FROM UserSubscription s WHERE s.status = com.hottopik.entity.subscription.SubscriptionStatus.ACTIVE " // đếm user khác nhau
            + "AND s.startsAt <= :now AND (s.endsAt IS NULL OR s.endsAt > :now)") // còn hiệu lực
    // [Luồng] Gọi từ: RevenueService.getDashboard() dòng 122
    long countValidUsers(@Param("now") LocalDateTime now); // now
}
