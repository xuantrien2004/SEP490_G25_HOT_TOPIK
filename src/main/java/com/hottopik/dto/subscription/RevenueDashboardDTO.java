package com.hottopik.dto.subscription; // gói com.hottopik.dto.subscription

import com.hottopik.util.PaymentAmountUtil; // định dạng số tiền

import java.util.List; // kiểu List

// ===== RevenueDashboardDTO: SỐ LIỆU TRANG DOANH THU =====
// Tạo ở RevenueService.getDashboard(); hiển thị qua BillingPageSupport
// Báo cáo doanh thu MÔ PHỎNG (chỉ từ giao dịch VNPay Sandbox SUCCESS đã xác minh).
public record RevenueDashboardDTO( // record bất biến
        String rangeLabel, // nhãn khoảng thời gian
        String fromText, // từ ngày
        String toText, // đến ngày
        long totalRevenueAllTime, // tổng doanh thu mọi thời điểm
        long revenueInRange, // doanh thu trong khoảng
        long revenueToday, // doanh thu hôm nay
        long revenueThisMonth, // doanh thu tháng này
        long successCountInRange, // số giao dịch thành công trong khoảng
        long plansSoldInRange, // số gói bán trong khoảng
        long activePremiumUsers, // số học viên Premium đang dùng
        long averageOrderValue, // giá trị trung bình mỗi đơn
        List<PlanRevenue> byPlan, // doanh thu theo gói
        List<String> chartLabels, // nhãn trục X biểu đồ
        List<Long> chartRevenue, // doanh thu theo mốc
        List<Long> chartCount, // số giao dịch theo mốc
        List<PaymentTransactionDTO> recent // giao dịch gần đây
) { // thân record

    public record PlanRevenue(String planName, long count, long revenue) { // doanh thu 1 gói: tên, số đơn, doanh thu
        public String getRevenueText() { // getter revenueText
            return PaymentAmountUtil.format(revenue); // định dạng doanh thu → PaymentAmountUtil.format() dòng 36
        }
    }

    // Hàm phụ cho template: định dạng số tiền
    public String money(long value) { // value = số tiền
        return PaymentAmountUtil.format(value); // định dạng → PaymentAmountUtil.format() dòng 36
    }
}
