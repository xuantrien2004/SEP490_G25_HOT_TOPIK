package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.entity.UserNotification; // entity thông báo in-app
import com.hottopik.repository.UserNotificationRepository; // repo thông báo

import lombok.extern.slf4j.Slf4j; // Lombok tạo logger
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Propagation; // kiểu lan truyền transaction
import org.springframework.transaction.annotation.Transactional; // giao dịch DB
import org.springframework.transaction.support.TransactionSynchronization; // callback sau commit
import org.springframework.transaction.support.TransactionSynchronizationManager; // đăng ký callback

import java.util.List; // kiểu List

// ===== SubscriptionNotifier: THÔNG BÁO GÓI HỌC / THANH TOÁN =====
// Gọi từ PaymentService, UserSubscriptionService
// Gửi thông báo in-app bằng bảng user_notifications sẵn có (chuông thông báo của học viên).
// Thông báo được gửi SAU KHI transaction nghiệp vụ commit và trong transaction riêng,
// nên lỗi gửi thông báo không làm rollback giao dịch thanh toán đã xác nhận.
@Slf4j // tạo logger
@Service // Spring bean
public class SubscriptionNotifier { // khai báo class

    private final UserNotificationRepository notifications; // repo thông báo

    // [Luồng] Constructor: Spring tự tạo bean SubscriptionNotifier và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public SubscriptionNotifier(UserNotificationRepository notifications) { // constructor SubscriptionNotifier
        this.notifications = notifications; // gán repo thông báo
    }

    // ===== CHẠY VIỆC SAU KHI COMMIT =====
    // Chạy sau khi transaction hiện tại commit (hoặc chạy ngay nếu không có transaction).
    // [Luồng] Gọi từ: SubscriptionNotifier.afterCommit() dòng 45, PaymentService.applyResult() dòng 344, 385, UserSubscriptionService.activateOrRenew() dòng 114, UserSubscriptionService.refundOrder() dòng 187, UserSubscriptionService.expireSubscriptions() dòng 334
    public void afterCommit(Runnable task) { // task = việc gửi thông báo
        Runnable safe = () -> { // bọc an toàn
            try { // thử chạy
                task.run(); // chạy việc
            } catch (Exception e) { // lỗi
                log.warn("Gửi thông báo thất bại (không ảnh hưởng giao dịch): {}", e.getMessage()); // chỉ cảnh báo
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) { // đang có transaction
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() { // đăng ký callback
                @Override // ghi đè
                public void afterCommit() { // chạy sau commit → SubscriptionNotifier.afterCommit() dòng 34
                    safe.run(); // chạy việc
                }
            });
        } else { // trường hợp còn lại
            safe.run(); // không có transaction: chạy ngay
        }
    }

    // ===== GỬI THÔNG BÁO CHO 1 USER =====
    // Lưu một thông báo in-app cho học viên (transaction riêng).
    // [Luồng] Gọi từ: SubscriptionNotifier.notifyOnce() dòng 75, PaymentService.applyResult() dòng 344, 385, UserSubscriptionService.activateOrRenew() dòng 114, UserSubscriptionService.refundOrder() dòng 187
    @Transactional(propagation = Propagation.REQUIRES_NEW) // transaction riêng
    public void notifyUser(Long userId, String type, String title, String message, String link) { // userId, loại, tiêu đề, nội dung, link
        if (userId == null) return; // không có user
        UserNotification n = new UserNotification(); // thông báo mới
        n.setUserId(userId); // người nhận
        n.setType(type); // loại
        n.setTitle(cut(title, 200)); // tiêu đề (tối đa 200) → SubscriptionNotifier.cut() dòng 81
        n.setMessage(cut(message, 1000)); // nội dung (tối đa 1000) → SubscriptionNotifier.cut() dòng 81
        n.setLink(link); // link mở khi bấm
        notifications.save(n); // INSERT user_notifications
    }

    // ===== GỬI THÔNG BÁO 1 LẦN =====
    // Chống gửi trùng nhắc hạn: (user, type, link) đã có thì bỏ qua.
    // [Luồng] Gọi từ: UserSubscriptionService.expireSubscriptions() dòng 334, UserSubscriptionService.remindExpiring() dòng 352
    @Transactional(propagation = Propagation.REQUIRES_NEW) // transaction riêng
    public void notifyOnce(Long userId, String type, String title, String message, String link) { // tham số như notifyUser()
        if (userId == null || notifications.existsByUserIdAndTypeAndLink(userId, type, link)) return; // đã có thông báo giống hệt thì bỏ → UserNotificationRepository.existsByUserIdAndTypeAndLink() dòng 19
        notifyUser(userId, type, title, message, link); // gửi qua notifyUser() → SubscriptionNotifier.notifyUser() dòng 58
    }


    // Hàm phụ: cắt chuỗi (null -> "")
    // [Luồng] Gọi từ: SubscriptionNotifier.notifyUser() dòng 63, 64
    private static String cut(String s, int max) {
        return s == null ? "" : (s.length() <= max ? s : s.substring(0, max)); // cắt
    }
}
