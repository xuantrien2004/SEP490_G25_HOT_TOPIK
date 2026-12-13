package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá

// DTO cấu hình hạn mức và mức sử dụng ngân sách các dịch vụ AI hàng tháng (Admin & Operation).
// ===== AiBudgetDTO: NGÂN SÁCH AI THEO DỊCH VỤ =====
// Tạo / đọc ở AdminSystemService (trang Admin)
public class AiBudgetDTO implements Serializable { // class DTO tuần tự hoá được
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private Long id; // id (khoá chính)
    private String serviceName; // tên dịch vụ AI
    private double monthlyLimitUsd; // hạn mức tháng (USD)
    private double currentUsageUsd; // đã dùng (USD)
    private int alertThresholdPercent; // ngưỡng cảnh báo (%)
    private String status; // NORMAL, WARNING, CRITICAL

    public AiBudgetDTO() {} // constructor rỗng (JPA / Spring cần)

    public AiBudgetDTO(Long id, String serviceName, double monthlyLimitUsd, double currentUsageUsd, int alertThresholdPercent, String status) { // constructor đầy đủ
        this.id = id; // gán id
        this.serviceName = serviceName; // gán serviceName
        this.monthlyLimitUsd = monthlyLimitUsd; // gán monthlyLimitUsd
        this.currentUsageUsd = currentUsageUsd; // gán currentUsageUsd
        this.alertThresholdPercent = alertThresholdPercent; // gán alertThresholdPercent
        this.status = status; // gán status
    }

    public Long getId() { return id; } // getter id
    public void setId(Long id) { this.id = id; } // setter id

    public String getServiceName() { return serviceName; } // getter serviceName
    public void setServiceName(String serviceName) { this.serviceName = serviceName; } // setter serviceName

    public double getMonthlyLimitUsd() { return monthlyLimitUsd; } // getter monthlyLimitUsd
    public void setMonthlyLimitUsd(double monthlyLimitUsd) { this.monthlyLimitUsd = monthlyLimitUsd; } // setter monthlyLimitUsd

    public double getCurrentUsageUsd() { return currentUsageUsd; } // getter currentUsageUsd
    public void setCurrentUsageUsd(double currentUsageUsd) { this.currentUsageUsd = currentUsageUsd; } // setter currentUsageUsd

    public int getAlertThresholdPercent() { return alertThresholdPercent; } // getter alertThresholdPercent
    public void setAlertThresholdPercent(int alertThresholdPercent) { this.alertThresholdPercent = alertThresholdPercent; } // setter alertThresholdPercent

    public String getStatus() { return status; } // getter status
    public void setStatus(String status) { this.status = status; } // setter status

    // Tính phần trăm ngân sách AI đã sử dụng so với hạn mức hàng tháng.
    public double getUsagePercent() { // getter usagePercent
        if (monthlyLimitUsd <= 0) return 0; // chưa đặt hạn mức -> 0
        return (currentUsageUsd / monthlyLimitUsd) * 100.0; // % đã dùng = đã dùng / hạn mức x 100
    }

    // Alias lấy số tiền (USD) đã sử dụng trong tháng hiện tại.
    public double getUsedThisMonth() { // getter usedThisMonth
        return currentUsageUsd; // trả currentUsageUsd
    }

    // Định dạng phần trăm đã sử dụng với 1 chữ số thập phân để hiển thị lên giao diện.
    public String getFormattedUsagePercent() { // getter formattedUsagePercent
        return String.format(java.util.Locale.US, "%.1f", getUsagePercent()); // % đã dùng, 1 chữ số thập phân
    }
}
