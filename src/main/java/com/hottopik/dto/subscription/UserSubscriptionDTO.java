package com.hottopik.dto.subscription; // gói com.hottopik.dto.subscription

import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)

import java.time.LocalDateTime; // ngày giờ
import java.util.List; // kiểu List

// ===== UserSubscriptionDTO: GÓI HIỆN TẠI CỦA HỌC VIÊN =====
// Tạo ở UserSubscriptionService; hiển thị ở trang Gói của tôi và danh sách Premium của Operation
// Gói hiện tại của học viên. premium = false nghĩa là đang dùng quyền Free.
public record UserSubscriptionDTO( // record bất biến
        boolean premium, // có Premium không
        Long subscriptionId, // id bản ghi Premium
        Long userId, // id học viên
        String userName, // tên học viên
        String userEmail, // email
        String planName, // tên gói
        String status, // trạng thái
        LocalDateTime startsAt, // lúc bắt đầu
        LocalDateTime endsAt, // lúc hết hạn
        long remainingDays, // số ngày còn lại
        int usedPercent, // % thời hạn đã dùng
        List<PlanFeatureDTO> features // quyền lợi
) { // thân record

    public String getStartsAtText() { // getter startsAtText
        return PaymentDateTimeUtil.display(startsAt); // định dạng ngày bắt đầu → PaymentDateTimeUtil.display() dòng 49
    }

    public String getEndsAtText() { // getter endsAtText
        return endsAt == null ? "Không thời hạn" : PaymentDateTimeUtil.display(endsAt); // null -> không thời hạn → PaymentDateTimeUtil.display() dòng 49
    }

    public boolean isExpiringSoon() { // getter expiringSoon
        return premium && endsAt != null && remainingDays <= 3; // còn <= 3 ngày (hiện cảnh báo gia hạn)
    }
}
