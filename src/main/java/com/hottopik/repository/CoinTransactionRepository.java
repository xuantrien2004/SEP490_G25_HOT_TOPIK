package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.CoinTransaction; // entity CoinTransaction
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.time.LocalDateTime; // ngày giờ
import java.util.List; // kiểu List

@Repository // Spring bean repository
// ===== CoinTransactionRepository: TRUY VẤN BẢNG coin_transactions (LỊCH SỬ XU) =====
// Dùng ở CoinService
public interface CoinTransactionRepository extends JpaRepository<CoinTransaction, Long> { // kế thừa CRUD sẵn
    // [Luồng] Gọi từ: CoinService.earnCoins() dòng 124
    boolean existsByUserIdAndReferenceKey(Long userId, String referenceKey); // đã có giao dịch với khoá tham chiếu này chưa (chống cộng / trừ xu 2 lần)

    // [Luồng] Gọi từ: CoinService.getTransactions() dòng 365
    List<CoinTransaction> findByUserIdOrderByCreatedAtDescIdDesc(Long userId); // lịch sử xu của học viên, mới nhất trước

    // [Luồng] Gọi từ: CoinService.earnPracticeReward() dòng 170
    long countByUserIdAndItemCodeAndCreatedAtBetween(Long userId, String itemCode, LocalDateTime start, LocalDateTime end); // đếm số lần dùng 1 vật phẩm trong khoảng thời gian (giới hạn theo ngày)
}
