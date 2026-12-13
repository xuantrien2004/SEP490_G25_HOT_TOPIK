package com.hottopik.dto.subscription; // gói com.hottopik.dto.subscription

import com.hottopik.util.PaymentAmountUtil; // định dạng số tiền
import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)

import java.time.LocalDateTime; // ngày giờ
import java.util.List; // kiểu List

// ===== SubscriptionPlanDTO: GÓI HỌC CHO GIAO DIỆN =====
// Tạo ở SubscriptionPlanService.toDTOs(); dùng ở SubscriptionController, HomeController, OperationSubscriptionController
// Gói học dùng cho giao diện (không expose Entity).
public record SubscriptionPlanDTO( // record bất biến
        Long id, // id (khoá chính)
        String code, // mã
        String name, // tên
        String description, // mô tả
        String tier, // loại gói
        Long price, // giá (VND)
        Integer durationDays, // số ngày hiệu lực
        String status, // trạng thái
        String statusLabel, // nhãn trạng thái
        boolean featured, // nổi bật
        int sortOrder, // thứ tự hiển thị
        int currentVersionNo, // số phiên bản hiện hành
        Long version, // version khoá lạc quan
        LocalDateTime updatedAt, // thời điểm sửa
        String updatedBy, // người sửa
        List<PlanFeatureDTO> features // quyền lợi
) { // thân record

    public boolean isPremium() { // getter premium
        return "PREMIUM".equals(tier); // tier = PREMIUM
    }

    public boolean isActive() { // getter active
        return "ACTIVE".equals(status); // đang bán
    }

    public boolean isDraft() { // getter draft
        return "DRAFT".equals(status); // bản nháp
    }


    public String getPriceText() { // getter priceText
        return price != null && price == 0 ? "0đ" : PaymentAmountUtil.format(price); // Free -> "0đ", còn lại định dạng tiền → PaymentAmountUtil.format() dòng 36
    }

    public String getDurationText() { // getter durationText
        return durationDays == null ? "Không giới hạn" : durationDays + " ngày"; // null -> không giới hạn
    }

    // Giá quy đổi theo tháng (30 ngày) để học viên dễ so sánh.
    public String getMonthlyPriceText() { // getter monthlyPriceText
        if (price == null || durationDays == null || durationDays <= 0 || price == 0) return null; // thiếu dữ liệu -> null
        return PaymentAmountUtil.format(Math.round(price * 30.0 / durationDays)) + "/tháng"; // giá / số ngày x 30 → PaymentAmountUtil.format() dòng 36
    }

    public String getUpdatedAtText() { // getter updatedAtText
        return PaymentDateTimeUtil.display(updatedAt); // định dạng ngày sửa → PaymentDateTimeUtil.display() dòng 49
    }
}
