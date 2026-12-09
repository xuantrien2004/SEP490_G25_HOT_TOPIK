package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.UserNotification; // entity UserNotification
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List

// ===== UserNotificationRepository: TRUY VẤN BẢNG user_notifications (THÔNG BÁO IN-APP) =====
// Dùng ở SubscriptionNotifier, QuestionReportService, QuestionCorrectionService, WritingSubmissionService
public interface UserNotificationRepository extends JpaRepository<UserNotification, Long> { // kế thừa CRUD sẵn
    List<UserNotification> findByUserIdOrderByCreatedAtDesc(Long userId); // mọi thông báo của user
    List<UserNotification> findTop10ByUserIdOrderByCreatedAtDesc(Long userId); // 10 thông báo mới nhất (chuông)
    long countByUserIdAndReadFalse(Long userId); // số thông báo chưa đọc
    // Module gói học: chống gửi trùng thông báo nhắc hạn Premium
    boolean existsByUserIdAndTypeAndLink(Long userId, String type, String link); // kiểm tra tồn tại theo userId và type và link
}
