package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.entity.subscription.PaymentCallbackLog; // entity nhật ký callback thanh toán
import com.hottopik.repository.subscription.PaymentCallbackLogRepository; // repo nhật ký callback
import com.hottopik.util.PaymentDateTimeUtil; // lấy thời điểm hiện tại theo múi giờ thanh toán
import com.hottopik.util.VNPaySignatureUtil; // hàm băm / ký VNPay
import lombok.extern.slf4j.Slf4j; // Lombok tạo logger
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Propagation; // kiểu lan truyền transaction
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.util.Map; // kiểu Map
import java.util.TreeMap; // Map sắp theo key (băm ổn định)

// Ghi nhật ký callback trong transaction riêng để log vẫn còn khi xử lý chính bị rollback.
// Gọi từ PaymentService khi nhận Return URL / IPN / QueryDR
// ===== PaymentCallbackLogService: NHẬT KÝ CALLBACK VNPAY =====
@Slf4j // tạo logger
@Service // Spring bean
public class PaymentCallbackLogService { // khai báo class

    private final PaymentCallbackLogRepository repository; // repo nhật ký

    public PaymentCallbackLogService(PaymentCallbackLogRepository repository) { // Spring truyền repo
        this.repository = repository; // gán
    }

    // ===== GHI NHẬN CALLBACK MỚI =====
    // Ghi nhận một callback vừa nhận (Return / IPN / QUERY), chỉ lưu hash của dữ liệu; trả id log.
    @Transactional(propagation = Propagation.REQUIRES_NEW) // transaction riêng (không bị rollback theo xử lý chính)
    public Long received(String type, Map<String, String> params) { // type = RETURN / IPN / QUERY, params = tham số VNPay gửi
        try { // lỗi ghi log không chặn xử lý
            PaymentCallbackLog entry = new PaymentCallbackLog(); // bản ghi mới
            entry.setCallbackType(type); // loại callback
            String txnRef = params.get("vnp_TxnRef"); // mã đơn hàng
            String txnNo = params.get("vnp_TransactionNo"); // mã giao dịch VNPay
            entry.setOrderCode(cut(txnRef, 40)); // lưu mã đơn (cắt 40 ký tự)
            entry.setProviderTransactionNo(cut(txnNo, 40)); // lưu mã giao dịch
            entry.setEventKey(cut(txnRef + "|" + txnNo + "|" + params.get("vnp_ResponseCode") + "|" + params.get("vnp_TransactionStatus"), 120)); // khoá sự kiện để phát hiện gửi trùng
            entry.setPayloadHash(VNPaySignatureUtil.sha256(new TreeMap<>(params).toString())); // chỉ lưu hash của toàn bộ tham số
            entry.setProcessingStatus("RECEIVED"); // trạng thái RECEIVED
            return repository.save(entry).getId(); // INSERT và trả id
        } catch (Exception e) { // lỗi
            log.warn("Không ghi được callback log: {}", e.getMessage()); // cảnh báo
            return null; // không có id
        }
    }

    // ===== CẬP NHẬT KẾT QUẢ XỬ LÝ CALLBACK =====
    // Cập nhật kết quả xử lý của callback (PROCESSED, DUPLICATE, INVALID_SIGNATURE, ...).
    @Transactional(propagation = Propagation.REQUIRES_NEW) // transaction riêng
    public void finish(Long logId, String status, String error) { // logId = id từ received()
        if (logId == null) return; // không có id
        try { // lỗi không chặn
            repository.findById(logId).ifPresent(entry -> { // tìm bản ghi
                entry.setProcessingStatus(status); // trạng thái xử lý
                entry.setErrorMessage(cut(error, 500)); // lỗi (cắt 500 ký tự)
                entry.setProcessedAt(PaymentDateTimeUtil.now()); // thời điểm xử lý
                repository.save(entry); // UPDATE
            });
        } catch (Exception e) { // lỗi
            log.warn("Không cập nhật được callback log: {}", e.getMessage()); // cảnh báo
        }
    }

    // Hàm phụ: cắt chuỗi tối đa max ký tự
    private static String cut(String s, int max) {
        if (s == null) return null; // null
        return s.length() <= max ? s : s.substring(0, max); // cắt
    }
}
