package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.PaymentCallbackLog; // entity PaymentCallbackLog
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List

// ===== PaymentCallbackLogRepository: NHẬT KÝ CALLBACK VNPAY =====
// Dùng ở PaymentCallbackLogService, BillingPageSupport
public interface PaymentCallbackLogRepository extends JpaRepository<PaymentCallbackLog, Long> { // kế thừa CRUD sẵn

    // [Luồng] Gọi từ: BillingPageSupport.transactionDetail() dòng 121
    List<PaymentCallbackLog> findTop20ByOrderCodeOrderByReceivedAtDesc(String orderCode); // 20 callback mới nhất của 1 đơn
}
