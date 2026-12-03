package com.hottopik.service;

import com.hottopik.dto.AiBudgetDTO;
import com.hottopik.dto.AuditLogDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Service
public class AdminSystemService {

    private final Map<Long, AiBudgetDTO> aiBudgets = new ConcurrentHashMap<>();
    private final List<AuditLogDTO> auditLogs = Collections.synchronizedList(new ArrayList<>());
    private final AtomicBoolean breakGlassMode = new AtomicBoolean(false);
    private final AtomicLong logIdGen = new AtomicLong(10);
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    private static final RowMapper<AuditLogDTO> AUDIT_LOG_ROW_MAPPER = (rs, rowNum) -> new AuditLogDTO(
            rs.getLong("id"),
            rs.getString("actor_name"),
            rs.getString("actor_role"),
            rs.getString("action"),
            rs.getString("target_entity"),
            rs.getString("details"),
            rs.getString("ip_address"),
            rs.getString("target_url"),
            rs.getString("created_at")
    );

    /**
     * Khởi tạo dữ liệu mẫu cho cấu hình ngân sách AI và nhật ký kiểm toán hệ thống.
     */
    @PostConstruct
    public void init() {
        // Seed AI Budgets matching SEP490.sql
        aiBudgets.put(1L, new AiBudgetDTO(1L, "OpenAI GPT-4o (Chấm bài viết)", 300.0, 186.5, 80, "NORMAL"));
        aiBudgets.put(2L, new AiBudgetDTO(2L, "Google Gemini 1.5 Pro (Sinh đề)", 150.0, 88.2, 80, "NORMAL"));
        aiBudgets.put(3L, new AiBudgetDTO(3L, "Azure Text-to-Speech (Audio)", 50.0, 37.4, 85, "WARNING"));

        List<AuditLogDTO> seeds = List.of(
                new AuditLogDTO(1L, "Vũ Minh Quân", "ROLE_ADMIN", "LOGIN", "AUTH", "Admin đăng nhập từ IP an toàn", "192.168.1.10", null, "2026-10-06 08:30:12"),
                new AuditLogDTO(2L, "Lê Thu Hà", "ROLE_CONTENT_MANAGER", "CREATE_VOCAB", "VOCABULARY", "Thêm 8 từ vựng mới vào TOPIK 1", "192.168.1.25", "/content/vocabulary?level=1", "2026-10-06 14:15:40"),
                new AuditLogDTO(3L, "Trần Quốc Tuấn", "ROLE_OPERATION_MANAGER", "APPROVE_ORDER", "ORDER", "Xác nhận thanh toán đơn #HT-10088", "192.168.1.30", null, "2026-10-06 16:45:00"),
                new AuditLogDTO(4L, "Vũ Minh Quân", "ROLE_ADMIN", "UPDATE_CONFIG", "AI_BUDGET", "Điều chỉnh ngưỡng cảnh báo GPT-4o lên 80%", "192.168.1.10", null, "2026-10-07 09:10:05")
        );

        if (jdbcTemplate != null) {
            try {
                Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM dbo.audit_logs", Integer.class);
                if (count != null && count == 0) {
                    for (AuditLogDTO s : seeds) {
                        insertAuditRow(s.getActorName(), s.getActorRole(), s.getAction(), s.getTargetEntity(),
                                s.getDetails(), s.getIpAddress(), s.getTargetUrl(), s.getTimestamp());
                    }
                }
                return;
            } catch (Exception ignored) {
                // Fallback to in-memory seed if table is unavailable in lightweight tests
            }
        }
        auditLogs.addAll(seeds);
    }

    /**
     * Lấy danh sách cấu hình ngân sách các dịch vụ AI.
     */
    public List<AiBudgetDTO> getAiBudgets() {
        return new ArrayList<>(aiBudgets.values());
    }

    /**
     * Lấy toàn bộ nhật ký hoạt động hệ thống, sắp xếp mới nhất trước.
     */
    public List<AuditLogDTO> getAuditLogs() {
        if (jdbcTemplate != null) {
            try {
                return jdbcTemplate.query(
                        "SELECT id, actor_name, actor_role, action, target_entity, details, ip_address, target_url, created_at FROM dbo.audit_logs ORDER BY id DESC",
                        AUDIT_LOG_ROW_MAPPER
                );
            } catch (Exception ignored) {
            }
        }
        List<AuditLogDTO> list = new ArrayList<>(auditLogs); // Sao chép danh sách log để tránh ConcurrentModification
        list.sort((a, b) -> Long.compare(b.getId(), a.getId())); // Sắp xếp ID giảm dần (mới nhất lên đầu)
        return list;
    }

    /**
     * Lấy nhật ký hoạt động lọc theo vai trò (ROLE_ADMIN xem toàn bộ).
     */
    public List<AuditLogDTO> getAuditLogsForRole(String role) {
        if (role == null || role.equals("ROLE_ADMIN")) {
            return getAuditLogs(); // Admin xem toàn bộ log
        }
        String normalizedRole = normalizeRole(role);
        if (jdbcTemplate != null) {
            try {
                return jdbcTemplate.query(
                        "SELECT id, actor_name, actor_role, action, target_entity, details, ip_address, target_url, created_at FROM dbo.audit_logs WHERE LOWER(actor_role) = LOWER(?) ORDER BY id DESC",
                        AUDIT_LOG_ROW_MAPPER,
                        normalizedRole
                );
            } catch (Exception ignored) {
            }
        }
        List<AuditLogDTO> list = auditLogs.stream() // Lọc log theo actorRole tương ứng
                .filter(l -> l.getActorRole() != null && l.getActorRole().equalsIgnoreCase(normalizedRole))
                .collect(Collectors.toList());
        list.sort((a, b) -> Long.compare(b.getId(), a.getId())); // Sắp xếp mới nhất trước
        return list;
    }

    /**
     * Ghi nhận một bản ghi nhật ký thao tác mới vào đầu danh sách.
     */
    public void logAction(String actorName, String actorRole, String action, String targetEntity, String details, String ip) {
        logAction(actorName, actorRole, action, targetEntity, details, ip, null);
    }

    /**
     * Ghi nhận một bản ghi nhật ký thao tác mới kèm đường dẫn điều hướng chính xác đến nguồn tài nguyên.
     */
    public void logAction(String actorName, String actorRole, String action, String targetEntity, String details, String ip, String targetUrl) {
        String safeActor = (actorName != null && !actorName.isBlank()) ? truncate(actorName.trim(), 150) : "Hệ thống";
        String safeRole = truncate(normalizeRole(actorRole), 60);
        String safeAction = (action != null && !action.isBlank()) ? truncate(action.trim(), 80) : "UNKNOWN";
        String safeEntity = (targetEntity != null && !targetEntity.isBlank()) ? truncate(targetEntity.trim(), 80) : "SYSTEM";
        String safeDetails = truncate(details, 1000);
        String safeIp = (ip != null && !ip.isBlank()) ? truncate(ip.trim(), 64) : "127.0.0.1";
        String safeUrl = truncate(targetUrl, 500);
        String timestamp = LocalDateTime.now().format(FORMATTER);

        if (jdbcTemplate != null) {
            try {
                insertAuditRow(safeActor, safeRole, safeAction, safeEntity, safeDetails, safeIp, safeUrl, timestamp);
                return;
            } catch (Exception ignored) {
            }
        }
        long id = logIdGen.incrementAndGet(); // Sinh ID tự tăng thread-safe
        AuditLogDTO entry = new AuditLogDTO(id, safeActor, safeRole, safeAction, safeEntity, safeDetails, safeIp, safeUrl, timestamp);
        auditLogs.add(0, entry); // Chèn lên đầu danh sách
    }

    private void insertAuditRow(String actorName, String actorRole, String action, String targetEntity,
                                String details, String ipAddress, String targetUrl, String timestamp) {
        jdbcTemplate.update(
                "INSERT INTO dbo.audit_logs (actor_name, actor_role, action, target_entity, details, ip_address, target_url, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                actorName, actorRole, action, targetEntity, details, ipAddress, targetUrl, timestamp
        );
    }

    private static String normalizeRole(String role) {
        if (role == null || role.isBlank()) return "SYSTEM";
        String r = role.trim().toUpperCase(Locale.ROOT);
        return switch (r) {
            case "ADMIN" -> "ROLE_ADMIN";
            case "CONTENT_MANAGER" -> "ROLE_CONTENT_MANAGER";
            case "OPERATION_MANAGER" -> "ROLE_OPERATION_MANAGER";
            default -> r;
        };
    }

    private static String truncate(String val, int max) {
        if (val == null) return null;
        return val.length() <= max ? val : val.substring(0, max);
    }

    /**
     * Cập nhật hạn mức chi tiêu hàng tháng (USD) và ngưỡng cảnh báo (%) cho một dịch vụ AI.
     */
    public boolean updateAiBudget(Long id, double limit, int threshold) {
        AiBudgetDTO budget = aiBudgets.get(id); // Tìm cấu hình ngân sách theo ID
        if (budget != null) {
            budget.setMonthlyLimitUsd(limit); // Cập nhật hạn mức tháng (USD)
            budget.setAlertThresholdPercent(threshold); // Cập nhật ngưỡng % cảnh báo
            return true;
        }
        return false;
    }

    /**
     * Kiểm tra chế độ khẩn cấp Break-glass có đang kích hoạt hay không.
     */
    public boolean isBreakGlassActive() {
        return breakGlassMode.get(); // Đọc cờ trạng thái AtomicBoolean
    }

    /**
     * Bật/tắt chế độ khẩn cấp Break-glass và ghi nhật ký bảo mật.
     */
    public boolean toggleBreakGlass(String reason) {
        boolean current = breakGlassMode.get(); // Lấy trạng thái hiện tại
        breakGlassMode.set(!current); // Đảo trạng thái bật <-> tắt
        logAction("Vũ Minh Quân", "ROLE_ADMIN", "BREAK_GLASS", "SYSTEM_SECURITY",
                (!current ? "KÍCH HOẠT" : "TẮT") + " chế độ khẩn cấp Break-glass. Lý do: " + (reason != null ? reason : "Kiểm tra bảo mật"), "127.0.0.1"); // Ghi audit log
        return breakGlassMode.get();
    }
}
