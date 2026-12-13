// Gói chứa các Service của hệ thống
package com.hottopik.service;

// DTO thông báo
import com.hottopik.dto.NotificationDTO;
// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Chạy hàm sau khi bean được tạo
import jakarta.annotation.PostConstruct;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;

// Thời điểm hiện tại
import java.time.LocalDateTime;
// Định dạng ngày giờ
import java.time.format.DateTimeFormatter;
// List, Map, Set, Collections, Comparator...
import java.util.*;
// Map an toàn đa luồng
import java.util.concurrent.ConcurrentHashMap;
// Bộ đếm id an toàn đa luồng
import java.util.concurrent.atomic.AtomicLong;
// Gom stream
import java.util.stream.Collectors;

// Service thông báo lưu trong bộ nhớ: thông báo chung (theo đối tượng ALL/VIP/FREE/TOPIK_I/TOPIK_II)
// và thông báo cá nhân, kèm trạng thái đã đọc theo từng người.
// Dùng bởi các controller hiển thị chuông thông báo và OperationPortalController (gửi thông báo)
@Service
public class NotificationService { // khai báo class NotificationService

    // Các thông báo theo id
    private final Map<Long, NotificationDTO> notifications = new ConcurrentHashMap<>();
    // Lưu trạng thái đã đọc của từng user cho từng thông báo: Key = "userId_notifId"
    private final Set<String> readReceipts = Collections.synchronizedSet(new HashSet<>());
    // Bộ sinh id (bắt đầu từ 100)
    private final AtomicLong idGen = new AtomicLong(100);
    // Định dạng thời gian
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    // Chạy 1 lần sau khi tạo bean: nạp các thông báo mẫu
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @PostConstruct
    public void init() { // hàm init: khởi tạo
        // Thông báo hệ thống ban đầu (ALL)
        createBroadcastNotification( // → NotificationService.createBroadcastNotification() dòng 189
                "Cập nhật kho từ vựng TOPIK 1-6 chuẩn mới", // tiếp chuỗi của dòng trên
                "Hệ thống vừa cập nhật 800+ từ vựng bám sát đề thi thật tháng 10/2026. Hãy mở phần Luyện tập để thử sức ngay!", // tiếp chuỗi của dòng trên
                "ALL", "ANNOUNCEMENT", "📢", "/luyen-tap", "2026-10-06 09:00" // tiếp chuỗi của dòng trên
        );

        // Thông báo ưu đãi VIP (ALL)
        createBroadcastNotification( // → NotificationService.createBroadcastNotification() dòng 189
                "Ưu đãi gói VIP Mùa thi - Giảm ngay 20%", // tiếp chuỗi của dòng trên
                "Giảm ngay 20% khi nâng cấp gói VIP 3 tháng cho tất cả học viên trong tuần này.", // tiếp chuỗi của dòng trên
                "ALL", "PROMO", "🎁", "/vip", "2026-10-07 08:30" // tiếp chuỗi của dòng trên
        );

        // Thông báo đặc quyền VIP (VIP)
        createBroadcastNotification( // → NotificationService.createBroadcastNotification() dòng 189
                "Đặc quyền VIP: Lộ trình cá nhân hóa cùng AI Bé Ssak", // tiếp chuỗi của dòng trên
                "Học viên VIP được mở khóa tính năng tự động tối ưu hóa lộ trình ôn thi theo điểm yếu từng kỹ năng.", // tiếp chuỗi của dòng trên
                "VIP", "VIP", "👑", "/lo-trinh", "2026-10-07 14:00" // tiếp chuỗi của dòng trên
        );

        // Thông báo học tập mẫu
        NotificationDTO n1 = new NotificationDTO(
                1L, null, null, // id thông báo mẫu, chưa gắn user / email
                "Nhắc học hôm nay · Duy trì chuỗi ngày liên tục", // tiếp chuỗi của dòng trên
                "Bạn còn 1 bài ôn Nghe trong Lộ trình hôm nay để hoàn thành mục tiêu 20 phút. Cùng cố lên nhé!", // tiếp chuỗi của dòng trên
                "STUDY", "⏰", "/hom-nay", false, "2026-10-08 10:00", "ALL" // tiếp chuỗi của dòng trên
        );
        notifications.put(1L, n1); // gọi notifications.put()

        // Thông báo mẫu: AI đã chấm bài viết
        NotificationDTO n2 = new NotificationDTO(
                2L, null, null, // id thông báo mẫu, chưa gắn user / email
                "AI đã chấm xong bài viết Câu 53 (+8 điểm)", // tiếp chuỗi của dòng trên
                "Bài viết biểu đồ số 4 đã được AI chấm phân tích chi tiết tiêu chí từ vựng và ngữ pháp. Bấm để xem nhận xét.", // tiếp chuỗi của dòng trên
                "WRITING", "✍️", "/bai-cham", false, "2026-10-08 14:15", "ALL" // tiếp chuỗi của dòng trên
        );
        notifications.put(2L, n2); // gọi notifications.put()

        // Thông báo mẫu: báo lỗi được xác nhận (đã đọc)
        NotificationDTO n3 = new NotificationDTO(
                3L, null, null, // id thông báo mẫu, chưa gắn user / email
                "Báo lỗi câu hỏi đã được xác nhận · +20 Xu", // tiếp chuỗi của dòng trên
                "Đội ngũ ban điều hành đã tiếp nhận và chỉnh sửa giải thích câu hỏi bạn đóng góp. Đã cộng 20 Xu vào tài khoản.", // tiếp chuỗi của dòng trên
                "SYSTEM", "🪙", "/xu", true, "2026-10-05 18:30", "ALL" // tiếp chuỗi của dòng trên
        );
        notifications.put(3L, n3); // gọi notifications.put()
    }

    // ===== THÔNG BÁO CỦA 1 NGƯỜI DÙNG =====
    // Gồm thông báo đích danh + thông báo chung khớp đối tượng; kèm trạng thái đã đọc riêng; mới nhất trước
    // [Luồng] Gọi từ: NotificationService.getUnreadCount() dòng 162, NotificationService.markAllAsRead() dòng 179
    public List<NotificationDTO> getNotificationsForUser(UserDTO user) {
        // Chưa đăng nhập -> rỗng
        if (user == null) {
            return Collections.emptyList(); // trả Collections.emptyList()
        }

        // Kết quả
        List<NotificationDTO> list = new ArrayList<>();
        // Id người dùng
        Long uid = user.getId();
        // Có VIP không
        boolean isVip = user.isVip();
        // Cấp mục tiêu (để khớp TOPIK_I / TOPIK_II)
        String track = user.getTargetLevel() != null ? user.getTargetLevel().toUpperCase() : "";

        for (NotificationDTO n : notifications.values()) { // duyệt từng n trong notifications.values(
            // Thông báo có dành cho người dùng này không
            boolean match = false;

            // Nếu thông báo gửi đích danh cho user
            if (n.getUserId() != null && n.getUserId().equals(uid)) {
                match = true; // cập nhật match
            } else if (n.getUserId() == null) { // ngược lại, nếu n.getUserId() chưa có
                // Broadcast thông báo
                String aud = n.getTargetAudience() != null ? n.getTargetAudience().toUpperCase() : "ALL";
                if ("ALL".equals(aud)) { // nếu "ALL".equals(aud)
                    // Mọi người
                    match = true;
                } else if ("VIP".equals(aud) || "VIP_ONLY".equals(aud)) { // ngược lại, nếu "VIP".equals(aud) hoặc "VIP_ONLY".equals(aud)
                    // Chỉ VIP
                    match = isVip;
                } else if ("FREE".equals(aud) || "FREE_ONLY".equals(aud)) { // ngược lại, nếu "FREE".equals(aud) hoặc "FREE_ONLY".equals(aud)
                    // Chỉ tài khoản thường
                    match = !isVip;
                } else if ("TOPIK_I".equals(aud)) { // ngược lại, nếu "TOPIK_I".equals(aud)
                    // Mục tiêu cấp 1–2
                    match = track.contains("1") || track.contains("2") || track.contains("I");
                } else if ("TOPIK_II".equals(aud)) { // ngược lại, nếu "TOPIK_II".equals(aud)
                    // Mục tiêu cấp 3–6
                    match = track.contains("3") || track.contains("4") || track.contains("5") || track.contains("6") || track.contains("II");
                }
            }

            if (match) { // nếu match
                // Clone DTO và áp dụng trạng thái đã đọc cá nhân của user
                NotificationDTO userNotif = cloneDto(n); // → NotificationService.cloneDto() dòng 230
                String receiptKey = uid + "_" + n.getId(); // receiptKey = kết quả n.getId()
                if (readReceipts.contains(receiptKey) || n.isRead()) { // nếu readReceipts.contains(receiptKey) hoặc n.isRead()
                    userNotif.setRead(true); // gọi userNotif.setRead()
                } else { // trường hợp còn lại
                    userNotif.setRead(false); // gọi userNotif.setRead()
                }
                list.add(userNotif); // gọi list.add()
            }
        }

        // Sắp id giảm dần (mới nhất trước)
        list.sort(Comparator.comparing(NotificationDTO::getId).reversed());
        return list; // trả list
    }

    // ===== SỐ THÔNG BÁO CHƯA ĐỌC =====
    // [Luồng] Gọi từ: LearnerController.markNotifAsRead() dòng 620, LearnerController.getUnreadNotificationCount() dòng 689
    public int getUnreadCount(UserDTO user) {
        if (user == null) return 0; // nếu user chưa có -> dừng, trả kết quả
        return (int) getNotificationsForUser(user).stream().filter(n -> !n.isRead()).count(); // trả kết quả của n.isRead() → NotificationService.getNotificationsForUser() dòng 97
    }

    // ===== ĐÁNH DẤU 1 THÔNG BÁO ĐÃ ĐỌC =====
    // [Luồng] Gọi từ: LearnerController.markNotifAsRead() dòng 618
    public boolean markAsRead(Long notifId, Long userId) {
        if (notifId == null || userId == null) return false; // nếu notifId chưa có hoặc userId chưa có -> dừng, trả kết quả
        // Thêm khóa "userId_notifId"
        readReceipts.add(userId + "_" + notifId);
        return true; // trả true
    }

    // ===== ĐÁNH DẤU TẤT CẢ ĐÃ ĐỌC =====
    // [Luồng] Gọi từ: LearnerController.markAllNotifsAsRead() dòng 657
    public boolean markAllAsRead(Long userId, UserDTO user) {
        if (userId == null) return false; // nếu userId chưa có -> dừng, trả kết quả
        // Mọi thông báo của người dùng
        List<NotificationDTO> userNotifs = getNotificationsForUser(user); // → NotificationService.getNotificationsForUser() dòng 97
        for (NotificationDTO n : userNotifs) { // duyệt từng n trong userNotifs
            readReceipts.add(userId + "_" + n.getId()); // gọi readReceipts.add()
        }
        return true; // trả true
    }

    // ===== TẠO THÔNG BÁO CHUNG =====
    // audience: ALL/VIP/FREE/TOPIK_I/TOPIK_II; giá trị null dùng mặc định
    // [Luồng] Gọi từ: NotificationService.init() dòng 46, 53, 60, OperationService.sendAnnouncement() dòng 356
    public NotificationDTO createBroadcastNotification(String title, String content, String audience,
                                                       String category, String icon, String linkUrl, String sentAt) { // category = category; icon = biểu tượng; linkUrl = đường dẫn đường dẫn; sentAt = lúc gửi
        // Id mới
        long id = idGen.incrementAndGet();
        NotificationDTO dto = new NotificationDTO( // dto = tạo mới NotificationDTO
                id, null, null, title, content,
                category != null ? category : "ANNOUNCEMENT", // tiếp câu lệnh của dòng trên
                icon != null ? icon : "📢", // tiếp câu lệnh của dòng trên
                linkUrl != null ? linkUrl : "/thong-bao", // tiếp câu lệnh của dòng trên
                false, // tiếp câu lệnh của dòng trên
                sentAt != null ? sentAt : LocalDateTime.now().format(FORMATTER), // tiếp câu lệnh của dòng trên
                audience != null ? audience : "ALL" // tiếp câu lệnh của dòng trên
        );
        // Lưu vào bộ nhớ
        notifications.put(id, dto);
        return dto; // trả dto
    }

    // ===== TẠO THÔNG BÁO CÁ NHÂN =====
    // Gửi cho đúng 1 người dùng (đối tượng SPECIFIC)
    // [Luồng] Gọi từ: OperationService.compensateVip() dòng 302, OperationService.sendAnnouncement() dòng 351
    public NotificationDTO createPersonalNotification(Long userId, String userEmail, String title,
                                                      String content, String category, String icon, String linkUrl) { // content = nội dung; category = category; icon = biểu tượng; linkUrl = đường dẫn đường dẫn
        // Id mới
        long id = idGen.incrementAndGet();
        NotificationDTO dto = new NotificationDTO( // dto = tạo mới NotificationDTO
                id, userId, userEmail, title, content,
                category != null ? category : "SYSTEM", // tiếp câu lệnh của dòng trên
                icon != null ? icon : "🔔", // tiếp câu lệnh của dòng trên
                linkUrl != null ? linkUrl : "/thong-bao", // tiếp câu lệnh của dòng trên
                false, // tiếp câu lệnh của dòng trên
                LocalDateTime.now().format(FORMATTER), // tiếp câu lệnh của dòng trên
                "SPECIFIC" // tiếp chuỗi của dòng trên
        );
        // Lưu vào bộ nhớ
        notifications.put(id, dto);
        return dto; // trả dto
    }

    // Hàm phụ: sao chép DTO (để đặt trạng thái đã đọc riêng mà không đổi bản gốc)
    // [Luồng] Gọi từ: NotificationService.getNotificationsForUser() dòng 142
    private NotificationDTO cloneDto(NotificationDTO src) {
        return new NotificationDTO( // trả new NotificationDTO(
                src.getId(), src.getUserId(), src.getUserEmail(), // gọi src.getId()
                src.getTitle(), src.getContent(), src.getCategory(), // gọi src.getTitle()
                src.getIcon(), src.getLinkUrl(), src.isRead(), // gọi src.getIcon()
                src.getCreatedAt(), src.getTargetAudience() // tiếp câu lệnh của dòng trên
        );
    }
}
