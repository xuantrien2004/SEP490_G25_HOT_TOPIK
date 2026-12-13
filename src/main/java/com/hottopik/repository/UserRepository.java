package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.User; // entity người dùng
import jakarta.persistence.LockModeType; // kiểu khoá
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Lock; // khoá bản ghi khi đọc
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.time.LocalDateTime; // ngày giờ
import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

@Repository // Spring bean repository
// ===== UserRepository: TRUY VẤN BẢNG users =====
// Dùng ở UserService, CoinService, OperationService, PaymentService, ReviewService, SubscriptionNotifier...
public interface UserRepository extends JpaRepository<User, Long> { // kế thừa CRUD sẵn
    // [Luồng] Gọi từ: FeedbackController.currentUserId() dòng 62, FullMockHistorySeeder.run() dòng 95, UserSeeder.run() dòng 80, UserService.authenticate() dòng 227, UserService.registerStudent() dòng 298, UserService.createStaffUser() dòng 398 … (+4 nơi khác)
    Optional<User> findByEmail(String email); // đăng nhập / quên mật khẩu
    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    boolean existsByEmail(String email); // kiểm tra email đã đăng ký

    // Đọc user và khoá ghi (cộng / trừ xu an toàn)
    // [Luồng] Gọi từ: CoinService.earnCoins() dòng 128, CoinService.deductCoins() dòng 325
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("SELECT u FROM User u WHERE u.id = :id") // câu JPQL tự viết
    Optional<User> findForUpdate(@Param("id") Long id); // id = id user

    // Đếm Premium còn hiệu lực trong bảng subscriptions (SQL thuần)
    @Query(value = "SELECT COUNT(*) FROM dbo.subscriptions WHERE user_id = :userId AND status = 'ACTIVE' " // ACTIVE
            + "AND starts_at <= :now AND (ends_at IS NULL OR ends_at > :now)", nativeQuery = true) // đã bắt đầu, chưa hết hạn
    // [Luồng] Gọi từ: UserService.mapToDTO() dòng 751
    long countActiveSubscriptions(Long userId, LocalDateTime now); // userId, now = thời điểm hiện tại

    // Module gói học: tìm người mua theo email / tên khi lọc giao dịch
    // [Luồng] Gọi từ: PaymentService.search() dòng 619
    List<User> findTop200ByEmailContainingIgnoreCaseOrDisplayNameContainingIgnoreCase(String email, String displayName); // SELECT tối đa 200 bản theo email chứa (không phân biệt hoa thường) hoặc displayName chứa (không phân biệt hoa thường)
}
