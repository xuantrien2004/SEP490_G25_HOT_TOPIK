package com.hottopik.repository;

import com.hottopik.entity.UserDailyQuota;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserDailyQuotaRepository extends JpaRepository<UserDailyQuota, Long> {

    Optional<UserDailyQuota> findByUserIdAndUsageDate(Long userId, LocalDate usageDate);

    List<UserDailyQuota> findByUserIdAndUsageDateBetween(Long userId, LocalDate startDate, LocalDate endDate);
}
