package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.dto.UserDTO; // DTO user đang đăng nhập (lấy từ session)

// Người thực hiện thao tác (lấy từ session phía server, không tin dữ liệu frontend gửi lên).
// Tạo ở SubscriptionController, OperationSubscriptionController, OperationService; truyền vào các service subscription để ghi audit log
// ===== BillingActor: NGƯỜI THỰC HIỆN THAO TÁC THANH TOÁN / GÓI HỌC =====
public record BillingActor(Long id, String name, String role) { // id, tên hiển thị, vai trò

    public static final BillingActor VNPAY_IPN = new BillingActor(null, "VNPay Sandbox (IPN)", "SYSTEM"); // người thực hiện khi VNPay gọi IPN về server
    public static final BillingActor SYSTEM = new BillingActor(null, "Hệ thống", "SYSTEM"); // người thực hiện là hệ thống (job tự động, seed)

    // ===== TẠO TỪ USER ĐĂNG NHẬP =====
    // Tạo người thực hiện từ tài khoản đang đăng nhập.
    // [Luồng] Gọi từ: OperationService.directRefundOrder() dòng 243, OperationService.compensateVip() dòng 274, OperationSubscriptionController.create() dòng 149, OperationSubscriptionController.update() dòng 232, OperationSubscriptionController.actor() dòng 458, SubscriptionController.confirmCheckout() dòng 259
    public static BillingActor of(UserDTO user) { // user = UserDTO trong session
        String name = user.getFullName() != null && !user.getFullName().isBlank() ? user.getFullName() : user.getEmail(); // tên = họ tên, không có thì email
        return new BillingActor(user.getId(), name, user.getRole()); // tạo BillingActor
    }
}
