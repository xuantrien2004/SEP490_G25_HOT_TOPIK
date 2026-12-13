package com.hottopik.config; // gói cấu hình

import lombok.extern.slf4j.Slf4j; // Lombok tạo logger
import org.springframework.boot.context.event.ApplicationReadyEvent; // sự kiện app sẵn sàng
import org.springframework.context.event.EventListener; // lắng nghe sự kiện
import org.springframework.core.annotation.Order; // thứ tự listener
import org.springframework.jdbc.core.JdbcTemplate; // chạy SQL
import org.springframework.stereotype.Component; // Spring bean

import javax.sql.DataSource; // nguồn kết nối
import java.sql.Connection; // kết nối JDBC

// ===== SubscriptionSchemaPatch: RÀNG BUỘC DB CHO GÓI HỌC / THANH TOÁN =====
// Spring tự gọi apply() khi app khởi động xong
// Ràng buộc database cho module gói học & thanh toán Sandbox. Chạy SAU khi Hibernate tạo bảng (ddl-auto=update),
// mọi câu lệnh đều idempotent (IF NOT EXISTS) và không xóa dữ liệu / bảng nào.
// Script SQL tương đương để chạy tay: docs/vnpay-sandbox/subscription_constraints.sql
@Slf4j // tạo logger
@Component // Spring bean
public class SubscriptionSchemaPatch { // khai báo class

    private final JdbcTemplate jdbc; // chạy SQL
    private final DataSource dataSource; // nguồn kết nối

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean SubscriptionSchemaPatch và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public SubscriptionSchemaPatch(JdbcTemplate jdbc, DataSource dataSource) { // Spring truyền JdbcTemplate, DataSource
        this.jdbc = jdbc; // gán
        this.dataSource = dataSource; // gán
    }

    // ===== ÁP DỤNG RÀNG BUỘC =====
    // Chạy sau khi ứng dụng khởi động xong: thêm cột còn thiếu, CHECK constraint, filtered unique index, khóa ngoại.
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @EventListener(ApplicationReadyEvent.class) // chạy khi app sẵn sàng
    @Order(1) // chạy trước các listener khác
    public void apply() { // hàm
        boolean sqlServer = isSqlServer(); // SQL Server hay H2 → SubscriptionSchemaPatch.isSqlServer() dòng 137
        // Bảng dbo.subscriptions có sẵn từ trước: bổ sung cột mới (cho phép NULL) nếu Hibernate chưa thêm được.
        String[][] columns = { // [tên cột, kiểu]
                {"plan_id", "BIGINT"}, {"plan_version_id", "BIGINT"}, {"version", "BIGINT"}, // cột gói, phiên bản, version
                {"created_at", sqlServer ? "DATETIME2" : "TIMESTAMP"}, {"updated_at", sqlServer ? "DATETIME2" : "TIMESTAMP"} // ngày tạo / sửa
        };
        for (String[] c : columns) { // duyệt cột
            run(sqlServer // chạy lệnh → SubscriptionSchemaPatch.run() dòng 127
                    ? "IF OBJECT_ID('dbo.subscriptions','U') IS NOT NULL AND COL_LENGTH('dbo.subscriptions','" + c[0] + "') IS NULL " // SQL Server: thêm nếu chưa có
                      + "ALTER TABLE dbo.subscriptions ADD " + c[0] + " " + c[1] + " NULL" // ADD cột
                    : "ALTER TABLE dbo.subscriptions ADD COLUMN IF NOT EXISTS " + c[0] + " " + c[1]); // H2: ADD COLUMN IF NOT EXISTS
        }
        // Cột bổ sung sau cho payment_transactions (ghi nhận kết quả Return URL đã ký).
        for (String col : new String[]{"return_response_code", "return_transaction_status"}) { // 2 cột kết quả Return URL
            run(sqlServer // chạy lệnh → SubscriptionSchemaPatch.run() dòng 127
                    ? "IF OBJECT_ID('dbo.payment_transactions','U') IS NOT NULL AND COL_LENGTH('dbo.payment_transactions','" + col + "') IS NULL " // SQL Server
                      + "ALTER TABLE dbo.payment_transactions ADD " + col + " VARCHAR(10) NULL" // ADD cột
                    : "ALTER TABLE dbo.payment_transactions ADD COLUMN IF NOT EXISTS " + col + " VARCHAR(10)"); // H2
        }
        // Bản ghi Premium cũ chưa có giá trị version (optimistic locking) -> gán 0.
        run("UPDATE dbo.subscriptions SET version = 0 WHERE version IS NULL"); // gán version = 0 → SubscriptionSchemaPatch.run() dòng 127
        // Thêm trạng thái đơn REFUNDED: bỏ CHECK enum cũ (Hibernate sinh khi tạo bảng) chưa có giá trị này.
        dropStaleOrderStatusCheck(sqlServer); // bỏ CHECK trạng thái đơn cũ → SubscriptionSchemaPatch.dropStaleOrderStatusCheck() dòng 101
        if (!sqlServer) return; // H2 thì dừng
        String[] statements = { // danh sách ràng buộc SQL Server
                // CHECK constraints
                check("subscription_plans", "CK_subscription_plans_price", "price >= 0"), // giá >= 0 → SubscriptionSchemaPatch.check() dòng 120
                check("subscription_plans", "CK_subscription_plans_duration", "duration_days IS NULL OR duration_days > 0"), // số ngày > 0 → SubscriptionSchemaPatch.check() dòng 120
                check("subscription_plans", "CK_subscription_plans_premium", "tier <> 'PREMIUM' OR (price > 0 AND duration_days > 0)"), // gói Premium phải có giá và số ngày → SubscriptionSchemaPatch.check() dòng 120
                check("subscription_plan_versions", "CK_plan_versions_price", "price >= 0"), // giá phiên bản >= 0 → SubscriptionSchemaPatch.check() dòng 120
                check("subscription_orders", "CK_subscription_orders_amount", "total_amount >= 0 AND plan_price_snapshot >= 0 AND duration_days_snapshot > 0"), // số tiền đơn hợp lệ → SubscriptionSchemaPatch.check() dòng 120
                check("subscription_orders", "CK_subscription_orders_env", "payment_environment = 'SANDBOX'"), // đơn chỉ SANDBOX → SubscriptionSchemaPatch.check() dòng 120
                check("payment_transactions", "CK_payment_transactions_env", "payment_environment = 'SANDBOX'"), // giao dịch chỉ SANDBOX → SubscriptionSchemaPatch.check() dòng 120
                check("payment_transactions", "CK_payment_transactions_amount", "expected_amount >= 0 AND (paid_amount IS NULL OR paid_amount >= 0)"), // số tiền giao dịch hợp lệ → SubscriptionSchemaPatch.check() dòng 120
                check("plan_price_history", "CK_plan_price_history_price", "new_price >= 0 AND (old_price IS NULL OR old_price >= 0)"), // lịch sử giá hợp lệ → SubscriptionSchemaPatch.check() dòng 120
                // Dữ liệu cũ có thể không thỏa -> WITH NOCHECK: chỉ áp dụng cho dữ liệu mới.
                "IF OBJECT_ID('dbo.subscriptions','U') IS NOT NULL AND OBJECT_ID('dbo.CK_subscriptions_dates','C') IS NULL " // ngày hết hạn > ngày bắt đầu
                        + "ALTER TABLE dbo.subscriptions WITH NOCHECK ADD CONSTRAINT CK_subscriptions_dates CHECK (ends_at IS NULL OR ends_at > starts_at)", // WITH NOCHECK
                // Filtered unique indexes
                "IF OBJECT_ID('dbo.plan_change_requests','U') IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='UQ_plan_change_requests_pending') " // mỗi gói 1 yêu cầu PENDING
                        + "AND NOT EXISTS (SELECT plan_id FROM dbo.plan_change_requests WHERE status='PENDING' GROUP BY plan_id HAVING COUNT(*) > 1) " // chỉ tạo khi không trùng
                        + "CREATE UNIQUE INDEX UQ_plan_change_requests_pending ON dbo.plan_change_requests(plan_id) WHERE status = 'PENDING'", // tạo index
                "IF OBJECT_ID('dbo.payment_transactions','U') IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='UQ_payment_transactions_txn_no') " // mã giao dịch VNPay không trùng
                        + "CREATE UNIQUE INDEX UQ_payment_transactions_txn_no ON dbo.payment_transactions(payment_provider, payment_environment, provider_transaction_no) " // tạo index
                        + "WHERE provider_transaction_no IS NOT NULL", // điều kiện
                "IF OBJECT_ID('dbo.subscription_history','U') IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='UQ_subscription_history_order_grant') " // mỗi đơn chỉ cấp Premium 1 lần
                        + "CREATE UNIQUE INDEX UQ_subscription_history_order_grant ON dbo.subscription_history(order_id) " // tạo index
                        + "WHERE order_id IS NOT NULL AND action_type IN ('ACTIVATED','RENEWED')", // điều kiện
                "IF OBJECT_ID('dbo.subscription_orders','U') IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='UQ_subscription_orders_pending') " // mỗi user 1 đơn chờ cho 1 gói
                        + "AND NOT EXISTS (SELECT user_id FROM dbo.subscription_orders WHERE status='PENDING_PAYMENT' GROUP BY user_id, plan_id HAVING COUNT(*) > 1) " // chỉ tạo khi không trùng
                        + "CREATE UNIQUE INDEX UQ_subscription_orders_pending ON dbo.subscription_orders(user_id, plan_id) WHERE status = 'PENDING_PAYMENT'", // tạo index
                "IF OBJECT_ID('dbo.subscriptions','U') IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='UQ_subscriptions_user_active') " // mỗi user 1 Premium ACTIVE
                        + "AND NOT EXISTS (SELECT user_id FROM dbo.subscriptions WHERE status='ACTIVE' GROUP BY user_id HAVING COUNT(*) > 1) " // chỉ tạo khi không trùng
                        + "CREATE UNIQUE INDEX UQ_subscriptions_user_active ON dbo.subscriptions(user_id) WHERE status = 'ACTIVE'", // tạo index
                // Khóa ngoại tới users (không ON DELETE CASCADE để không mất lịch sử giao dịch)
                "IF OBJECT_ID('dbo.subscription_orders','U') IS NOT NULL AND OBJECT_ID('dbo.FK_subscription_orders_user','F') IS NULL " // FK đơn -> users
                        + "ALTER TABLE dbo.subscription_orders WITH NOCHECK ADD CONSTRAINT FK_subscription_orders_user FOREIGN KEY (user_id) REFERENCES dbo.users(id)" // thêm FK
        };
        for (String sql : statements) run(sql); // chạy từng lệnh → SubscriptionSchemaPatch.run() dòng 127
    }

    // Hàm phụ: bỏ CHECK trạng thái đơn cũ chưa có REFUNDED
    // [Luồng] Gọi từ: SubscriptionSchemaPatch.apply() dòng 60
    private void dropStaleOrderStatusCheck(boolean sqlServer) {
        String sql = sqlServer // SQL tìm tên constraint
                ? "SELECT cc.name FROM sys.check_constraints cc WHERE cc.parent_object_id = OBJECT_ID('dbo.subscription_orders') " // SQL Server
                  + "AND cc.definition LIKE '%PENDING_PAYMENT%' AND cc.definition NOT LIKE '%REFUNDED%'" // điều kiện
                : "SELECT tc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc " // H2
                  + "JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME " // join
                  + "WHERE tc.TABLE_SCHEMA = 'dbo' AND tc.TABLE_NAME = 'subscription_orders' AND tc.CONSTRAINT_TYPE = 'CHECK' " // điều kiện
                  + "AND cc.CHECK_CLAUSE LIKE '%PENDING_PAYMENT%' AND cc.CHECK_CLAUSE NOT LIKE '%REFUNDED%'"; // điều kiện
        try { // thử
            for (String name : jdbc.queryForList(sql, String.class)) { // duyệt tên
                run("ALTER TABLE dbo.subscription_orders DROP CONSTRAINT " + (sqlServer ? "[" + name + "]" : "\"" + name + "\"")); // DROP CONSTRAINT → SubscriptionSchemaPatch.run() dòng 127
            }
        } catch (Exception e) { // lỗi
            log.debug("Bỏ qua kiểm tra CHECK trạng thái đơn hàng: {}", e.getMessage()); // ghi debug
        }
    }

    // Hàm phụ: dựng lệnh thêm CHECK nếu chưa có
    // [Luồng] Gọi từ: SubscriptionSchemaPatch.apply() dòng 64, 65, 66 …
    private static String check(String table, String name, String condition) {
        return "IF OBJECT_ID('dbo." + table + "','U') IS NOT NULL AND OBJECT_ID('dbo." + name + "','C') IS NULL " // điều kiện tồn tại
                + "ALTER TABLE dbo." + table + " ADD CONSTRAINT " + name + " CHECK (" + condition + ")"; // ADD CONSTRAINT
    }

    // Hàm phụ: chạy 1 lệnh, lỗi thì bỏ qua
    // [Luồng] Gọi từ: SubscriptionSchemaPatch.apply() dòng 45, 52, 58 …, SubscriptionSchemaPatch.dropStaleOrderStatusCheck() dòng 111
    private void run(String sql) {
        try { // thử
            jdbc.execute(sql); // thực thi
        } catch (Exception e) { // lỗi
            log.debug("Bỏ qua ràng buộc gói học ({}): {}", sql.length() > 80 ? sql.substring(0, 80) : sql, e.getMessage()); // ghi debug
        }
    }

    // Hàm phụ: DB có phải SQL Server
    // [Luồng] Gọi từ: SubscriptionSchemaPatch.apply() dòng 38
    private boolean isSqlServer() {
        try (Connection c = dataSource.getConnection()) { // mở kết nối
            return c.getMetaData().getDatabaseProductName().toLowerCase().contains("microsoft"); // kiểm tra tên DB
        } catch (Exception e) { // lỗi
            return false; // coi như không
        }
    }
}
