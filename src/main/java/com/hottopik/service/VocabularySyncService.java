// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Ghi log
import org.slf4j.Logger;
// Tạo logger
import org.slf4j.LoggerFactory;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Kết nối Server-Sent Events
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// Lỗi gửi dữ liệu
import java.io.IOException;
// Danh sách có thể thêm phần tử
import java.util.ArrayList;
// Map có thể thêm phần tử
import java.util.HashMap;
// Kiểu danh sách
import java.util.List;
// Kiểu map key-value
import java.util.Map;
// Danh sách an toàn đa luồng
import java.util.concurrent.CopyOnWriteArrayList;

// Dịch vụ đồng bộ dữ liệu thời gian thực (Real-time synchronization) cho Từ vựng.
// Quản lý các kết nối Server-Sent Events (SSE) để truyền phát thông báo thay đổi tức thì
// từ Content Manager sang phía Học viên (Learner/Student) và các tab quản trị khác mà không cần F5.
// createEmitter() được gọi từ endpoint SSE; broadcast() được VocabularyService/ContentVocabularyController gọi sau khi lưu
@Service
public class VocabularySyncService { // khai báo class VocabularySyncService

    // Logger
    private static final Logger log = LoggerFactory.getLogger(VocabularySyncService.class);
    private static final long SSE_TIMEOUT = 5 * 60 * 1000L; // 5 phút timeout cho kết nối SSE

    // Các kết nối SSE đang mở
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    // Khởi tạo kết nối SSE mới cho 1 tab/client và tự động gỡ khi đóng hoặc timeout.
    // ===== MỞ 1 KẾT NỐI SSE MỚI =====
    // [Luồng] Gọi từ: ContentVocabularyController.syncStream() dòng 971, TheoryController.syncStreamForLearner() dòng 630
    public SseEmitter createEmitter() {
        // Kết nối với thời hạn 5 phút
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT);

        // Thêm vào danh sách
        emitters.add(emitter);

        // Đăng ký callback dọn dẹp emitter khi kết nối kết thúc, hết hạn hoặc lỗi mạng.
        // Kết thúc / hết hạn / lỗi -> gỡ khỏi danh sách
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter)); // gọi emitter.onTimeout()
        emitter.onError(e -> emitters.remove(emitter)); // gọi emitter.onError()

        // Gửi sự kiện chào mừng ban đầu để client xác nhận đã kết nối luồng đồng bộ.
        try {
            // Dữ liệu chào: trạng thái, thời điểm, số kết nối
            Map<String, Object> welcome = new HashMap<>();
            welcome.put("status", "CONNECTED"); // ghi khoá "status" vào welcome
            welcome.put("timestamp", System.currentTimeMillis()); // ghi khoá "timestamp" vào welcome
            welcome.put("activeClients", emitters.size()); // ghi khoá "activeClients" vào welcome

            // Gửi sự kiện "connected"
            emitter.send(SseEmitter.event()
                    .name("connected") // gọi tiếp name()
                    .data(welcome)); // gọi tiếp data()
        } catch (IOException e) { // nếu gặp lỗi IOException
            // Gửi lỗi -> gỡ kết nối
            emitters.remove(emitter);
        }

        // Trả kết nối cho controller
        return emitter;
    }

    // ===== PHÁT THÔNG BÁO THAY ĐỔI =====
    // Phát đến tất cả người dùng (Content Manager & Students)
    // action: VOCAB_SAVED, VOCAB_TOGGLED, TOPIC_CHANGED, BULK_CREATED, LEVEL_TOGGLED
    // payload: dữ liệu chi tiết đính kèm (id từ vựng, cấp độ, chủ đề, ...)
    // [Luồng] Gọi từ: GrammarGroupService.broadcast() dòng 167, GrammarService.broadcast() dòng 306, VocabularyService.broadcastChange() dòng 87
    public void broadcast(String action, Map<String, Object> payload) {
        // Không có client nào đang mở kết nối SSE -> bỏ qua để tiết kiệm tài nguyên.
        // Không có ai kết nối -> bỏ qua
        if (emitters.isEmpty()) {
            return; // kết thúc hàm
        }

        // Đóng gói tên sự kiện, timestamp và payload gửi xuống cho client.
        // Dữ liệu gửi = payload + action + thời điểm
        Map<String, Object> data = new HashMap<>(payload != null ? payload : Map.of());
        data.put("action", action); // ghi khoá "action" vào data
        data.put("timestamp", System.currentTimeMillis()); // ghi khoá "timestamp" vào data

        // Duyệt toàn bộ emitter đang hoạt động và thu thập các kết nối đã chết để gỡ bỏ.
        // Các kết nối đã chết
        List<SseEmitter> deadEmitters = new ArrayList<>();
        for (SseEmitter emitter : emitters) { // duyệt từng emitter trong emitters
            try { // bắt lỗi cho khối lệnh bên dưới
                // Gửi sự kiện "vocab_sync"
                emitter.send(SseEmitter.event()
                        .name("vocab_sync") // gọi tiếp name()
                        .data(data)); // gọi tiếp data()
            } catch (Exception e) { // nếu gặp lỗi Exception
                // Gửi lỗi -> đánh dấu chết
                deadEmitters.add(emitter);
            }
        }

        // Dọn dẹp các kết nối đã ngắt khỏi danh sách.
        // Gỡ các kết nối chết
        if (!deadEmitters.isEmpty()) {
            emitters.removeAll(deadEmitters); // gọi emitters.removeAll()
            log.debug("Đã gỡ bỏ {} kết nối SSE đã đóng.", deadEmitters.size()); // ghi log
        }
    }

    // ===== SỐ KẾT NỐI ĐANG MỞ =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public int getActiveClientCount() {
        return emitters.size(); // trả kết quả của emitters.size()
    }
}
