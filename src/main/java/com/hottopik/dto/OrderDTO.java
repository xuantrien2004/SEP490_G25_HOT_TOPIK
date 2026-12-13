package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá

// DTO thông tin đơn hàng mua gói VIP và trạng thái xử lý/hoàn tiền (Admin & Operation).
// ===== OrderDTO: ĐƠN HÀNG CHO TRANG OPERATION =====
// Tạo ở OperationService; hiển thị ở OperationPortalController
public class OrderDTO implements Serializable { // class DTO
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private Long id; // id (khoá chính)
    private String orderCode; // mã đơn
    private String customerName; // tên khách
    private String customerEmail; // email khách
    private String packageName; // tên gói
    private double amount; // số tiền
    private String paymentMethod; // phương thức thanh toán
    private String status; // Trạng thái đơn VNPay: PENDING_PAYMENT, PAID, FAILED, CANCELLED, EXPIRED, REQUIRES_REVIEW, REFUNDED
    private String statusLabel; // nhãn trạng thái
    private String createdAt; // thời điểm tạo
    private String refundReason; // lý do hoàn tiền
    private String refundedAt; // lúc hoàn tiền
    private String refundedBy; // bởi hoàn tiền

    public OrderDTO() {} // constructor rỗng (JPA / Spring cần)

    public OrderDTO(Long id, String orderCode, String customerName, String customerEmail, // constructor
                    String packageName, double amount, String paymentMethod, // gói, số tiền, phương thức
                    String status, String createdAt) { // trạng thái, lúc tạo
        this.id = id; // gán id
        this.orderCode = orderCode; // gán orderCode
        this.customerName = customerName; // gán customerName
        this.customerEmail = customerEmail; // gán customerEmail
        this.packageName = packageName; // gán packageName
        this.amount = amount; // gán amount
        this.paymentMethod = paymentMethod; // gán paymentMethod
        this.status = status; // gán status
        this.createdAt = createdAt; // gán createdAt
    }

    public Long getId() { return id; } // getter id
    public void setId(Long id) { this.id = id; } // setter id

    public String getOrderCode() { return orderCode; } // getter orderCode
    public void setOrderCode(String orderCode) { this.orderCode = orderCode; } // setter orderCode

    public String getCustomerName() { return customerName; } // getter customerName
    public void setCustomerName(String customerName) { this.customerName = customerName; } // setter customerName

    public String getCustomerEmail() { return customerEmail; } // getter customerEmail
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; } // setter customerEmail

    public String getPackageName() { return packageName; } // getter packageName
    public void setPackageName(String packageName) { this.packageName = packageName; } // setter packageName

    public double getAmount() { return amount; } // getter amount
    public void setAmount(double amount) { this.amount = amount; } // setter amount

    public String getStatusLabel() { return statusLabel != null ? statusLabel : status; } // getter statusLabel
    public void setStatusLabel(String statusLabel) { this.statusLabel = statusLabel; } // setter statusLabel

    public String getPaymentMethod() { return paymentMethod; } // getter paymentMethod
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; } // setter paymentMethod

    public String getStatus() { return status; } // getter status
    public void setStatus(String status) { this.status = status; } // setter status

    public String getCreatedAt() { return createdAt; } // getter createdAt
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; } // setter createdAt

    public String getRefundReason() { return refundReason; } // getter refundReason
    public void setRefundReason(String refundReason) { this.refundReason = refundReason; } // setter refundReason

    public String getRefundedAt() { return refundedAt; } // getter refundedAt
    public void setRefundedAt(String refundedAt) { this.refundedAt = refundedAt; } // setter refundedAt

    public String getRefundedBy() { return refundedBy; } // getter refundedBy
    public void setRefundedBy(String refundedBy) { this.refundedBy = refundedBy; } // setter refundedBy
}
