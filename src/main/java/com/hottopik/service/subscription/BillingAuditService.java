package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.service.AdminSystemService; // service audit log chung của hệ thống
import lombok.extern.slf4j.Slf4j; // Lombok tạo logger "log"
import org.springframework.stereotype.Service; // Spring bean

// ===== BillingAuditService: GHI AUDIT LOG CHO GÓI HỌC / THANH TOÁN =====
// Gọi từ các service subscription (đơn hàng, thanh toán, gói học, phê duyệt giá)
// Ghi Audit Log bằng AdminSystemService hiện có (tab Audit Log của Admin/Operation đọc từ đây).
// Không ghi Hash Secret hay dữ liệu thanh toán nhạy cảm.
@Slf4j // tạo logger
@Service // Spring bean
public class BillingAuditService { // khai báo class

    private final AdminSystemService adminSystemService; // service audit log

    // [Luồng] Constructor: Spring tự tạo bean BillingAuditService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public BillingAuditService(AdminSystemService adminSystemService) { // Spring truyền AdminSystemService
        this.adminSystemService = adminSystemService; // gán
    }

    // ===== GHI 1 DÒNG AUDIT LOG =====
    // Ghi một dòng Audit Log (người thực hiện, hành động, đối tượng, giá trị cũ / mới, mô tả).
    // [Luồng] Gọi từ: PaymentService.confirmFromSignedReturn() dòng 225, PaymentService.reconcile() dòng 292, PaymentService.applyResult() dòng 337, 354, 366 …, PaymentService.markAmountMismatch() dòng 402, PaymentService.doCancel() dòng 548, PaymentService.expireOrder() dòng 602 … (+9 nơi khác)
    public void log(BillingActor actor, String action, String targetType, Object targetId, // actor = người làm, action = mã hành động, targetType/targetId = đối tượng
                    String oldValue, String newValue, String description) { // giá trị cũ / mới, mô tả
        StringBuilder details = new StringBuilder(); // chuỗi chi tiết
        if (description != null) details.append(description); // mô tả
        details.append(" [actorId=").append(actor.id() == null ? "-" : actor.id()) // id người làm
                .append(", target=").append(targetType).append('#').append(targetId == null ? "-" : targetId); // đối tượng "LOẠI#id"
        if (oldValue != null) details.append(", old=").append(oldValue); // giá trị cũ
        if (newValue != null) details.append(", new=").append(newValue); // giá trị mới
        details.append(']'); // đóng ngoặc
        try { // thử ghi
            adminSystemService.logAction(actor.name(), actor.role(), action, targetType, details.toString(), "server"); // ghi qua AdminSystemService.logAction() dòng 157
        } catch (Exception e) { // lỗi ghi log
            // Audit log không được làm hỏng nghiệp vụ chính.
            log.warn("Không ghi được audit log {}: {}", action, e.getMessage()); // chỉ cảnh báo
        }
    }
}
