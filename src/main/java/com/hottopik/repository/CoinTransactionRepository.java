package com.hottopik.repository;

import com.hottopik.entity.CoinTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface CoinTransactionRepository extends JpaRepository<CoinTransaction, Long> {
    boolean existsByUserIdAndReferenceKey(Long userId, String referenceKey);

    List<CoinTransaction> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    long countByUserIdAndItemCodeAndCreatedAtBetween(Long userId, String itemCode, LocalDateTime start, LocalDateTime end);
}
