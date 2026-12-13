// Gói chứa các Service của hệ thống
package com.hottopik.service;

// DTO ngân sách AI
import com.hottopik.dto.AiBudgetDTO;
// DTO 1 dòng nhật ký (audit log)
import com.hottopik.dto.AuditLogDTO;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Chạy SQL trực tiếp
import org.springframework.jdbc.core.JdbcTemplate;
// Đổi 1 dòng SQL thành đối tượng
import org.springframework.jdbc.core.RowMapper;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;

// Chạy hàm sau khi bean được tạo
import jakarta.annotation.PostConstruct;
// Thời điểm hiện tại
import java.time.LocalDateTime;
// Định dạng ngày giờ
import java.time.format.DateTimeFormatter;
// List, Map, Collections, Locale...
import java.util.*;
// Map an toàn đa luồng
import java.util.concurrent.ConcurrentHashMap;
// Bộ đếm id an toàn đa luồng
import java.util.concurrent.atomic.AtomicLong;
// Gom stream
import java.util.stream.Collectors;

// Service hệ thống của Admin: nhật ký thao tác (dbo.audit_logs), ngân sách AI (trong bộ nhớ).
// logAction() được gần như mọi controller gọi sau mỗi thao tác ghi; getAuditLogs()/getAuditLogsForRole() hiển thị nhật ký
@Service
public class AdminSystemService { // khai báo class AdminSystemService

    // Ngân sách AI theo id (trong bộ nhớ)
    private final Map<Long, AiBudgetDTO> aiBudgets = new ConcurrentHashMap<>();
    // Nhật ký dự phòng trong bộ nhớ (khi không có DB, vd trong test)
    private final List<AuditLogDTO> auditLogs = Collections.synchronizedList(new ArrayList<>());
    // Bộ sinh id cho nhật ký trong bộ nhớ
    private final AtomicLong logIdGen = new AtomicLong(10);
    // Định dạng thời gian "yyyy-MM-dd HH:mm:ss"
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // Chạy SQL trực tiếp (không bắt buộc)
    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate; // jdbc file mẫu

    // Đổi 1 dòng dbo.audit_logs thành AuditLogDTO
    private static final RowMapper<AuditLogDTO> AUDIT_LOG_ROW_MAPPER = (rs, rowNum) -> new AuditLogDTO(
            rs.getLong("id"), // gọi rs.getLong()
            rs.getString("actor_name"), // gọi rs.getString()
            rs.getString("actor_role"), // gọi rs.getString()
            rs.getString("action"), // gọi rs.getString()
            rs.getString("target_entity"), // gọi rs.getString()
            rs.getString("details"), // gọi rs.getString()
            rs.getString("ip_address"), // gọi rs.getString()
            rs.getString("target_url"), // gọi rs.getString()
            rs.getString("created_at") // tiếp câu lệnh của dòng trên
    );

    // ===== KHỞI TẠO DỮ LIỆU MẪU =====
    // Khởi tạo dữ liệu mẫu cho cấu hình ngân sách AI và nhật ký kiểm toán hệ thống.
    // Bảng audit_logs trống -> INSERT 4 dòng mẫu; không có DB -> dùng danh sách trong bộ nhớ
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @PostConstruct
    public void init() { // hàm init: khởi tạo
        // Seed AI Budgets matching SEP490.sql
        aiBudgets.put(1L, new AiBudgetDTO(1L, "OpenAI GPT-4o (Chấm bài viết)", 300.0, 186.5, 80, "NORMAL"));
        aiBudgets.put(2L, new AiBudgetDTO(2L, "Google Gemini 1.5 Pro (Sinh đề)", 150.0, 88.2, 80, "NORMAL")); // gọi aiBudgets.put()
        aiBudgets.put(3L, new AiBudgetDTO(3L, "Azure Text-to-Speech (Audio)", 50.0, 37.4, 85, "WARNING")); // gọi aiBudgets.put()

        // 4 dòng nhật ký mẫu
        List<AuditLogDTO> seeds = List.of(
                new AuditLogDTO(1L, "Vũ Minh Quân", "ROLE_ADMIN", "LOGIN", "AUTH", "Admin đăng nhập từ IP an toàn", "192.168.1.10", null, "2026-10-06 08:30:12"), // tạo mới AuditLogDTO
                new AuditLogDTO(2L, "Lê Thu Hà", "ROLE_CONTENT_MANAGER", "CREATE_VOCAB", "VOCABULARY", "Thêm 8 từ vựng mới vào TOPIK 1", "192.168.1.25", "/content/vocabulary?level=1", "2026-10-06 14:15:40"), // tạo mới AuditLogDTO
                new AuditLogDTO(3L, "Trần Quốc Tuấn", "ROLE_OPERATION_MANAGER", "APPROVE_ORDER", "ORDER", "Xác nhận thanh toán đơn #HT-10088", "192.168.1.30", null, "2026-10-06 16:45:00"), // tạo mới AuditLogDTO
                new AuditLogDTO(4L, "Vũ Minh Quân", "ROLE_ADMIN", "UPDATE_CONFIG", "AI_BUDGET", "Điều chỉnh ngưỡng cảnh báo GPT-4o lên 80%", "192.168.1.10", null, "2026-10-07 09:10:05") // tạo mới AuditLogDTO
        );

        if (jdbcTemplate != null) { // nếu jdbcTemplate có giá trị
            try { // bắt lỗi cho khối lệnh bên dưới
                // Đếm số dòng nhật ký
                Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM dbo.audit_logs", Integer.class);
                // Bảng trống -> INSERT các dòng mẫu
                if (count != null && count == 0) {
                    for (AuditLogDTO s : seeds) { // duyệt từng s trong seeds
                        insertAuditRow(s.getActorName(), s.getActorRole(), s.getAction(), s.getTargetEntity(), // constructor insertAuditRow → AdminSystemService.insertAuditRow() dòng 198
                                s.getDetails(), s.getIpAddress(), s.getTargetUrl(), s.getTimestamp()); // gọi s.getDetails()
                    }
                }
                return; // kết thúc hàm
            } catch (Exception ignored) { // nếu gặp lỗi Exception
                // Fallback to in-memory seed if table is unavailable in lightweight tests
            }
        }
        // Không có DB -> nạp vào bộ nhớ
        auditLogs.addAll(seeds);
    }

    // ===== DANH SÁCH NGÂN SÁCH AI =====
    // [Luồng] Gọi từ: OperationPortalController.dashboard() dòng 116
    public List<AiBudgetDTO> getAiBudgets() {
        return new ArrayList<>(aiBudgets.values()); // trả kết quả của aiBudgets.values()
    }

    // ===== TOÀN BỘ NHẬT KÝ =====
    // Lấy toàn bộ nhật ký hoạt động hệ thống, sắp xếp mới nhất trước (trang Nhật ký của Admin)
    // [Luồng] Gọi từ: AdminSystemService.getAuditLogsForRole() dòng 132, AdminController.adminDashboard() dòng 87
    public List<AuditLogDTO> getAuditLogs() {
        if (jdbcTemplate != null) { // nếu jdbcTemplate có giá trị
            try { // bắt lỗi cho khối lệnh bên dưới
                // SELECT mọi dòng dbo.audit_logs, id giảm dần
                return jdbcTemplate.query(
                        "SELECT id, actor_name, actor_role, action, target_entity, details, ip_address, target_url, created_at FROM dbo.audit_logs ORDER BY id DESC", // tiếp chuỗi của dòng trên
                        AUDIT_LOG_ROW_MAPPER // tiếp câu lệnh của dòng trên
                );
            } catch (Exception ignored) { // nếu gặp lỗi Exception
            }
        }
        List<AuditLogDTO> list = new ArrayList<>(auditLogs); // Sao chép danh sách log để tránh ConcurrentModification
        list.sort((a, b) -> Long.compare(b.getId(), a.getId())); // Sắp xếp ID giảm dần (mới nhất lên đầu)
        return list; // trả list
    }

    // ===== NHẬT KÝ THEO VAI TRÒ =====
    // Lấy nhật ký hoạt động lọc theo vai trò (ROLE_ADMIN xem toàn bộ).
    // Gọi từ trang tổng quan/hồ sơ Content và Operation
    public List<AuditLogDTO> getAuditLogsForRole(String role) {
        if (role == null || role.equals("ROLE_ADMIN")) { // nếu role chưa có hoặc role.equals("ROLE_ADMIN")
            return getAuditLogs(); // Admin xem toàn bộ log → AdminSystemService.getAuditLogs() dòng 111
        }
        // Chuẩn hóa vai trò về dạng ROLE_... (normalizeRole bên dưới)
        String normalizedRole = normalizeRole(role); // → AdminSystemService.normalizeRole() dòng 209
        if (jdbcTemplate != null) { // nếu jdbcTemplate có giá trị
            try { // bắt lỗi cho khối lệnh bên dưới
                // SELECT các dòng có actor_role khớp (không phân biệt hoa thường)
                return jdbcTemplate.query(
                        "SELECT id, actor_name, actor_role, action, target_entity, details, ip_address, target_url, created_at FROM dbo.audit_logs WHERE LOWER(actor_role) = LOWER(?) ORDER BY id DESC", // tiếp chuỗi của dòng trên
                        AUDIT_LOG_ROW_MAPPER, // tiếp câu lệnh của dòng trên
                        normalizedRole // tiếp câu lệnh của dòng trên
                );
            } catch (Exception ignored) { // nếu gặp lỗi Exception
            }
        }
        List<AuditLogDTO> list = auditLogs.stream() // Lọc log theo actorRole tương ứng
                .filter(l -> l.getActorRole() != null && l.getActorRole().equalsIgnoreCase(normalizedRole))
                .collect(Collectors.toList()); // gom kết quả
        list.sort((a, b) -> Long.compare(b.getId(), a.getId())); // Sắp xếp mới nhất trước
        return list; // trả list
    }

    // ===== GHI NHẬT KÝ (KHÔNG KÈM LINK) =====
    // Gọi bản đầy đủ bên dưới với targetUrl = null
    // [Luồng] Gọi từ: AdminController.toggleStaffLock() dòng 141, AdminController.createStaff() dòng 235, AdminController.updateAdminProfile() dòng 358, AdminController.changeAdminPassword() dòng 489, BillingAuditService.log() dòng 35, ContentExamController.updateTemplate() dòng 310 … (+37 nơi khác)
    public void logAction(String actorName, String actorRole, String action, String targetEntity, String details, String ip) {
        logAction(actorName, actorRole, action, targetEntity, details, ip, null); // gọi hàm logAction() → AdminSystemService.logAction() dòng 165
    }

    // ===== GHI NHẬT KÝ (KÈM LINK TỚI ĐỐI TƯỢNG) =====
    // Ghi nhận một bản ghi nhật ký thao tác mới kèm đường dẫn điều hướng chính xác đến nguồn tài nguyên.
    // Các giá trị được cắt theo độ dài cột DB; thiếu thì dùng mặc định
    // [Luồng] Gọi từ: AdminSystemService.logAction() dòng 158, ContentHanjaController.logHanja() dòng 79, ExamComposerService.log() dòng 740, ExamImportService.log() dòng 3806, ProgramRoadmapService.log() dòng 354, QuestionBankService.log() dòng 472
    public void logAction(String actorName, String actorRole, String action, String targetEntity, String details, String ip, String targetUrl) {
        // Tên người thực hiện (≤150, mặc định "Hệ thống")
        String safeActor = (actorName != null && !actorName.isBlank()) ? truncate(actorName.trim(), 150) : "Hệ thống"; // → AdminSystemService.truncate() dòng 222
        // Vai trò chuẩn hóa (≤60)
        String safeRole = truncate(normalizeRole(actorRole), 60); // → AdminSystemService.truncate() dòng 222 → AdminSystemService.normalizeRole() dòng 209
        // Mã hành động (≤80, mặc định UNKNOWN)
        String safeAction = (action != null && !action.isBlank()) ? truncate(action.trim(), 80) : "UNKNOWN"; // → AdminSystemService.truncate() dòng 222
        // Loại đối tượng (≤80, mặc định SYSTEM)
        String safeEntity = (targetEntity != null && !targetEntity.isBlank()) ? truncate(targetEntity.trim(), 80) : "SYSTEM"; // → AdminSystemService.truncate() dòng 222
        // Chi tiết (≤1000)
        String safeDetails = truncate(details, 1000); // → AdminSystemService.truncate() dòng 222
        // IP (≤64, mặc định 127.0.0.1)
        String safeIp = (ip != null && !ip.isBlank()) ? truncate(ip.trim(), 64) : "127.0.0.1"; // → AdminSystemService.truncate() dòng 222
        // Link (≤500)
        String safeUrl = truncate(targetUrl, 500); // → AdminSystemService.truncate() dòng 222
        // Thời điểm hiện tại
        String timestamp = LocalDateTime.now().format(FORMATTER);

        if (jdbcTemplate != null) { // nếu jdbcTemplate có giá trị
            try { // bắt lỗi cho khối lệnh bên dưới
                // INSERT dbo.audit_logs (insertAuditRow bên dưới)
                insertAuditRow(safeActor, safeRole, safeAction, safeEntity, safeDetails, safeIp, safeUrl, timestamp); // → AdminSystemService.insertAuditRow() dòng 198
                return; // kết thúc hàm
            } catch (Exception ignored) { // nếu gặp lỗi Exception
            }
        }
        long id = logIdGen.incrementAndGet(); // Sinh ID tự tăng thread-safe
        AuditLogDTO entry = new AuditLogDTO(id, safeActor, safeRole, safeAction, safeEntity, safeDetails, safeIp, safeUrl, timestamp); // entry = tạo mới AuditLogDTO
        auditLogs.add(0, entry); // Chèn lên đầu danh sách
    }

    // Hàm phụ: INSERT 1 dòng vào dbo.audit_logs
    // [Luồng] Gọi từ: AdminSystemService.init() dòng 89, AdminSystemService.logAction() dòng 186
    private void insertAuditRow(String actorName, String actorRole, String action, String targetEntity,
                                String details, String ipAddress, String targetUrl, String timestamp) { // details = chi tiết; ipAddress = địa chỉ IP; targetUrl = đường dẫn mục tiêu; timestamp = timestamp
        jdbcTemplate.update( // gọi jdbcTemplate.update()
                "INSERT INTO dbo.audit_logs (actor_name, actor_role, action, target_entity, details, ip_address, target_url, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)", // tiếp chuỗi của dòng trên
                actorName, actorRole, action, targetEntity, details, ipAddress, targetUrl, timestamp // tiếp câu lệnh của dòng trên
        );
    }

    // Hàm phụ: chuẩn hóa vai trò: ADMIN -> ROLE_ADMIN, CONTENT_MANAGER -> ROLE_CONTENT_MANAGER,
    // OPERATION_MANAGER -> ROLE_OPERATION_MANAGER; rỗng -> SYSTEM; khác giữ nguyên (viết hoa)
    // [Luồng] Gọi từ: AdminSystemService.getAuditLogsForRole() dòng 135, AdminSystemService.logAction() dòng 169
    private static String normalizeRole(String role) {
        if (role == null || role.isBlank()) return "SYSTEM"; // nếu role chưa có hoặc role trống -> dừng, trả kết quả
        String r = role.trim().toUpperCase(Locale.ROOT); // r = kết quả role.trim()
        return switch (r) { // trả switch (r) {
            case "ADMIN" -> "ROLE_ADMIN"; // trường hợp "ADMIN"
            case "CONTENT_MANAGER" -> "ROLE_CONTENT_MANAGER"; // trường hợp "CONTENT_MANAGER"
            case "OPERATION_MANAGER" -> "ROLE_OPERATION_MANAGER"; // trường hợp "OPERATION_MANAGER"
            default -> r; // các trường hợp khác
        };
    }

    // Hàm phụ: cắt chuỗi tối đa max ký tự
    // [Luồng] Gọi từ: AdminSystemService.logAction() dòng 167, 169, 171 …
    private static String truncate(String val, int max) {
        if (val == null) return null; // nếu val chưa có -> dừng, trả kết quả
        return val.length() <= max ? val : val.substring(0, max); // trả kết quả của val.length()
    }

    // ===== CẬP NHẬT NGÂN SÁCH AI =====
    // Cập nhật hạn mức chi tiêu hàng tháng (USD) và ngưỡng cảnh báo (%) cho một dịch vụ AI.
    // [Luồng] Gọi từ: OperationPortalController.updateAiBudget() dòng 761
    public boolean updateAiBudget(Long id, double limit, int threshold) {
        AiBudgetDTO budget = aiBudgets.get(id); // Tìm cấu hình ngân sách theo ID
        if (budget != null) { // nếu budget có giá trị
            budget.setMonthlyLimitUsd(limit); // Cập nhật hạn mức tháng (USD)
            budget.setAlertThresholdPercent(threshold); // Cập nhật ngưỡng % cảnh báo
            return true; // trả true
        }
        return false; // trả false
    }
}
