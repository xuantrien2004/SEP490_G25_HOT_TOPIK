package com.hottopik.dto.subscription; // gói com.hottopik.dto.subscription

import com.hottopik.util.PaymentAmountUtil; // định dạng số tiền
import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại (giờ VN)

import java.time.LocalDateTime; // ngày giờ

// ===== PaymentTransactionDTO: 1 GIAO DỊCH CHO TRANG QUẢN LÝ / BÁO CÁO =====
// Tạo ở PaymentService.toDTOs(); dùng ở BillingPageSupport, RevenueService
// Một lần thanh toán Sandbox (dùng cho Transaction Management và lịch sử giao dịch).
public record PaymentTransactionDTO( // record bất biến
        Long id, // id giao dịch
        String orderCode, // mã đơn
        String txnRef, // vnp_TxnRef
        String transactionNo, // mã giao dịch VNPay
        Long userId, // id người mua
        String buyerName, // tên người mua
        String buyerEmail, // email người mua
        String planName, // tên gói
        Long expectedAmount, // số tiền dự kiến
        Long paidAmount, // số tiền đã trả
        String bankCode, // ngân hàng
        String responseCode, // mã phản hồi VNPay
        String transactionStatus, // trạng thái giao dịch VNPay
        String status, // trạng thái giao dịch (enum)
        String statusLabel, // nhãn trạng thái giao dịch
        String orderStatus, // trạng thái đơn
        String orderStatusLabel, // nhãn trạng thái đơn
        String failureReason, // lý do thất bại
        String environment, // môi trường (SANDBOX)
        LocalDateTime createdAt, // lúc tạo
        LocalDateTime paidAt // lúc trả
) { // thân record

    public String getAmountText() { // getter amountText
        return PaymentAmountUtil.format(expectedAmount); // định dạng số tiền dự kiến → PaymentAmountUtil.format() dòng 36
    }

    public String getPaidAmountText() { // getter paidAmountText
        return PaymentAmountUtil.format(paidAmount); // định dạng số tiền đã trả → PaymentAmountUtil.format() dòng 36
    }

    public String getCreatedAtText() { // getter createdAtText
        return PaymentDateTimeUtil.display(createdAt); // định dạng lúc tạo → PaymentDateTimeUtil.display() dòng 49
    }

    public String getPaidAtText() { // getter paidAtText
        return PaymentDateTimeUtil.display(paidAt); // định dạng lúc trả → PaymentDateTimeUtil.display() dòng 49
    }
}
