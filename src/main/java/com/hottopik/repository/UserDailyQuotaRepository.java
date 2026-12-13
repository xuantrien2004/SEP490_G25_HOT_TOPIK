package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.UserDailyQuota; // entity UserDailyQuota
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.time.LocalDate; // ngày
import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

@Repository // Spring bean repository
// ===== UserDailyQuotaRepository: TRUY VẤN BẢNG user_daily_quota (HẠN MỨC THEO NGÀY) =====
// Dùng ở LearnerQuotaService
public interface UserDailyQuotaRepository extends JpaRepository<UserDailyQuota, Long> { // kế thừa CRUD sẵn

    // [Luồng] Gọi từ: LearnerQuotaService.getOrCreateDailyQuota() dòng 120, 130, LearnerQuotaService.getPracticeQuota() dòng 151, LearnerQuotaService.getAiWritingQuota() dòng 201
    Optional<UserDailyQuota> findByUserIdAndUsageDate(Long userId, LocalDate usageDate); // hạn mức của học viên trong 1 ngày

    // [Luồng] Gọi từ: LearnerQuotaService.getTeacherReviewQuota() dòng 273
    List<UserDailyQuota> findByUserIdAndUsageDateBetween(Long userId, LocalDate startDate, LocalDate endDate); // hạn mức trong khoảng ngày (thống kê)
}
