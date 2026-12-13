package com.hottopik.service.subscription; // gói service gói học / thanh toán

// Giá gói đã thay đổi giữa lúc học viên xem và lúc xác nhận mua: hiển thị lại giá mới để xác nhận.
// Ném từ SubscriptionOrderService / PaymentService, SubscriptionController bắt để hiện giá mới
// ===== PriceChangedException: GIÁ GÓI ĐÃ ĐỔI =====
public class PriceChangedException extends RuntimeException { // lỗi runtime

    private final long currentPrice; // giá mới nhất

    // [Luồng] Constructor: được gọi khi code tạo đối tượng bằng new PriceChangedException(...)
    public PriceChangedException(long currentPrice) { // nhận giá mới
        super("Giá gói học vừa được cập nhật. Vui lòng xem lại giá mới trước khi xác nhận thanh toán."); // thông điệp hiển thị cho học viên
        this.currentPrice = currentPrice; // lưu giá mới
    }

    // Giá mới nhất trong database.
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public long getCurrentPrice() { // getter giá mới
        return currentPrice; // trả giá
    }
}
