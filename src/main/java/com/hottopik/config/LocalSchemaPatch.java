package com.hottopik.config;

import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.ResultSet;
import java.sql.Types;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.List;
import java.util.ArrayList;

/**
 * Bản vá tự động tương thích CSDL trước khi Hibernate mở Schema:
 * Hỗ trợ SQL Server và H2, tự động nới lỏng các ràng buộc cột cũ (như question_type_id, zone_level...)
 * để module đề thi mới và Seeder hoạt động trơn tru.
 */
@Configuration
public class LocalSchemaPatch {

    @Bean
    HibernatePropertiesCustomizer patchLocalSchemaBeforeHibernate(DataSource dataSource) {
        return properties -> apply(dataSource);
    }

    static void apply(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            DatabaseMetaData meta = connection.getMetaData();
            String dbProduct = meta.getDatabaseProductName().toLowerCase();

            if (dbProduct.contains("microsoft") || dbProduct.contains("sql server")) {
                String[] sqlServerStatements = {
                        "IF OBJECT_ID('dbo.question_reports') IS NOT NULL AND COL_LENGTH('dbo.question_reports', 'question_kind') IS NULL ALTER TABLE dbo.question_reports ADD question_kind VARCHAR(20) NULL",
                        "ALTER TABLE dbo.questions ALTER COLUMN question_type_id INT NULL",
                        "ALTER TABLE dbo.questions ALTER COLUMN zone_level TINYINT NULL",
                        "ALTER TABLE dbo.questions ALTER COLUMN content_html NVARCHAR(MAX) NULL",
                        "ALTER TABLE dbo.questions ALTER COLUMN points TINYINT NULL",
                        "ALTER TABLE dbo.questions ALTER COLUMN times_answered INT NULL",
                        "ALTER TABLE dbo.questions ALTER COLUMN times_correct INT NULL",
                        "ALTER TABLE dbo.question_groups ALTER COLUMN created_at DATETIME2 NULL",
                        "ALTER TABLE dbo.question_groups ALTER COLUMN updated_at DATETIME2 NULL",
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN title NVARCHAR(200) NULL",
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN prompt_html NVARCHAR(MAX) NULL",
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN standard_answer NVARCHAR(MAX) NULL",
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN max_score TINYINT NULL",
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN purpose NVARCHAR(10) NULL",
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN updated_at DATETIME2 NULL",
                        "IF NOT EXISTS (SELECT * FROM sys.tables WHERE name = 'question_reports') CREATE TABLE dbo.question_reports (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, reporter_name NVARCHAR(100) NOT NULL, reporter_email NVARCHAR(255) NOT NULL, question_id BIGINT NULL, question_kind VARCHAR(20) NULL, question_code NVARCHAR(50) NULL, question_summary NVARCHAR(1000) NULL, exam_id BIGINT NULL, exam_title NVARCHAR(255) NULL, question_no INT NULL, issue_type NVARCHAR(100) NOT NULL, details NVARCHAR(2000) NOT NULL, status NVARCHAR(20) NOT NULL DEFAULT 'OPEN', resolution_note NVARCHAR(2000) NULL, rejection_reason NVARCHAR(2000) NULL, reward_coins INT NOT NULL DEFAULT 5, resolved_by NVARCHAR(100) NULL, created_at DATETIME2 NOT NULL DEFAULT GETDATE(), resolved_at DATETIME2 NULL)",
                        "IF NOT EXISTS (SELECT * FROM sys.tables WHERE name = 'user_notifications') CREATE TABLE dbo.user_notifications (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, title NVARCHAR(200) NOT NULL, message NVARCHAR(1000) NOT NULL, type NVARCHAR(50) NULL, link NVARCHAR(500) NULL, is_read BIT NOT NULL DEFAULT 0, created_at DATETIME2 NOT NULL DEFAULT GETDATE())",
                        "IF NOT EXISTS (SELECT * FROM sys.tables WHERE name = 'user_daily_quota') CREATE TABLE dbo.user_daily_quota (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, usage_date DATE NOT NULL, practice_count INT NOT NULL DEFAULT 0, ai_writing_count INT NOT NULL DEFAULT 0, bonus_practice_count INT NOT NULL DEFAULT 0, bonus_ai_writing_count INT NOT NULL DEFAULT 0, bonus_teacher_review_count INT NOT NULL DEFAULT 0, created_at DATETIME2 NOT NULL DEFAULT GETDATE(), updated_at DATETIME2 NOT NULL DEFAULT GETDATE(), CONSTRAINT UQ_user_daily_quota UNIQUE (user_id, usage_date))",
                        "IF OBJECT_ID('dbo.user_daily_quota', 'U') IS NOT NULL AND COL_LENGTH('dbo.user_daily_quota', 'bonus_practice_count') IS NULL ALTER TABLE dbo.user_daily_quota ADD bonus_practice_count INT NOT NULL DEFAULT 0",
                        "IF OBJECT_ID('dbo.user_daily_quota', 'U') IS NOT NULL AND COL_LENGTH('dbo.user_daily_quota', 'bonus_ai_writing_count') IS NULL ALTER TABLE dbo.user_daily_quota ADD bonus_ai_writing_count INT NOT NULL DEFAULT 0",
                        "IF OBJECT_ID('dbo.user_daily_quota', 'U') IS NOT NULL AND COL_LENGTH('dbo.user_daily_quota', 'bonus_teacher_review_count') IS NULL ALTER TABLE dbo.user_daily_quota ADD bonus_teacher_review_count INT NOT NULL DEFAULT 0",
                        "IF OBJECT_ID('dbo.coin_transactions', 'U') IS NULL CREATE TABLE dbo.coin_transactions (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, amount INT NOT NULL, balance_after INT NOT NULL, tx_type VARCHAR(20) NOT NULL, item_code VARCHAR(50) NOT NULL, reference_key VARCHAR(150) NOT NULL, description NVARCHAR(500) NULL, created_at DATETIME2 NOT NULL DEFAULT GETDATE(), CONSTRAINT UQ_coin_transactions_ref UNIQUE (user_id, reference_key))",
                        "IF OBJECT_ID('dbo.user_unlocked_exams', 'U') IS NULL CREATE TABLE dbo.user_unlocked_exams (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, exam_id BIGINT NOT NULL, spent_coins INT NOT NULL DEFAULT 0, unlocked_at DATETIME2 NOT NULL DEFAULT GETDATE(), CONSTRAINT UQ_user_unlocked_exam UNIQUE (user_id, exam_id))",
                        "IF COL_LENGTH('dbo.vocabularies', 'topic') IS NULL ALTER TABLE dbo.vocabularies ADD topic NVARCHAR(100) NULL",
                        "IF COL_LENGTH('dbo.vocabularies', 'example_kr') IS NULL ALTER TABLE dbo.vocabularies ADD example_kr NVARCHAR(500) NULL",
                        "IF COL_LENGTH('dbo.vocabularies', 'example_vi') IS NULL ALTER TABLE dbo.vocabularies ADD example_vi NVARCHAR(500) NULL",
                        "IF OBJECT_ID('dbo.FK_vocabularies_topic_id', 'F') IS NOT NULL ALTER TABLE dbo.vocabularies NOCHECK CONSTRAINT FK_vocabularies_topic_id",
                        "ALTER TABLE dbo.vocabularies ALTER COLUMN topic_id INT NULL",
                        "IF EXISTS (SELECT 1 FROM sys.tables WHERE name = 'vocab_topics') AND NOT EXISTS (SELECT 1 FROM dbo.vocab_topics WHERE id = 1) BEGIN SET IDENTITY_INSERT dbo.vocab_topics ON; INSERT INTO dbo.vocab_topics (id, level, name_vi, name_ko, icon_char, sort_order) VALUES (1, 1, N'Chung', N'일반', N'📚', 1); SET IDENTITY_INSERT dbo.vocab_topics OFF; END",
                        "IF OBJECT_ID('dbo.topics', 'U') IS NULL BEGIN CREATE TABLE dbo.topics (id BIGINT IDENTITY(1,1) PRIMARY KEY, level INT NOT NULL DEFAULT 1, name NVARCHAR(100) NOT NULL, description NVARCHAR(500) NULL, status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE', created_at DATETIME2 NOT NULL DEFAULT GETDATE(), updated_at DATETIME2 NOT NULL DEFAULT GETDATE()); END",
                        // UserRepository.countActiveSubscriptions() đọc bảng này ngay sau khi đăng nhập đúng mật khẩu;
                        // thiếu bảng làm transaction authenticate bị rollback-only và chặn mọi đăng nhập.
                        "IF OBJECT_ID('dbo.subscriptions', 'U') IS NULL CREATE TABLE dbo.subscriptions (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, status VARCHAR(20) NOT NULL CONSTRAINT DF_subscriptions_status DEFAULT 'ACTIVE', starts_at DATETIME2 NOT NULL CONSTRAINT DF_subscriptions_starts_at DEFAULT SYSDATETIME(), ends_at DATETIME2 NULL)",
                        "IF OBJECT_ID('dbo.grammar_groups', 'U') IS NOT NULL AND COL_LENGTH('dbo.grammar_groups', 'status') IS NULL ALTER TABLE dbo.grammar_groups ADD status VARCHAR(10) NOT NULL CONSTRAINT DF_grammar_groups_status DEFAULT 'ACTIVE'",
                        "IF OBJECT_ID('dbo.grammar_groups', 'U') IS NOT NULL ALTER TABLE dbo.grammar_groups ALTER COLUMN name_vi NVARCHAR(100) NOT NULL",
                        // Cột dịch câu ví dụ ngữ pháp từng tạo là nvarchar(100) trong khi form cho phép 500 ký tự (COL_LENGTH tính byte).
                        "IF OBJECT_ID('dbo.grammar_examples', 'U') IS NOT NULL AND COL_LENGTH('dbo.grammar_examples', 'sentence_vi') < 1000 ALTER TABLE dbo.grammar_examples ALTER COLUMN sentence_vi NVARCHAR(500) NOT NULL",
                        // Mỗi học viên 1 đánh giá (ReviewService cập nhật thay vì tạo mới). Chỉ tạo unique index khi bảng
                        // đã hết bản trùng; nếu còn trùng thì bỏ qua để app vẫn khởi động, service vẫn chặn tạo thêm.
                        "IF OBJECT_ID('dbo.reviews', 'U') IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UQ_reviews_user' AND object_id = OBJECT_ID('dbo.reviews')) AND NOT EXISTS (SELECT user_id FROM dbo.reviews GROUP BY user_id HAVING COUNT(*) > 1) CREATE UNIQUE INDEX UQ_reviews_user ON dbo.reviews(user_id)",
                        "IF OBJECT_ID('dbo.audit_logs', 'U') IS NULL CREATE TABLE dbo.audit_logs (id BIGINT IDENTITY(1,1) PRIMARY KEY, actor_name NVARCHAR(150) NOT NULL, actor_role VARCHAR(60) NOT NULL, action VARCHAR(80) NOT NULL, target_entity VARCHAR(80) NOT NULL, details NVARCHAR(1000) NULL, ip_address VARCHAR(64) NULL, target_url NVARCHAR(500) NULL, created_at VARCHAR(30) NOT NULL)",
                        "IF OBJECT_ID('dbo.audit_logs', 'U') IS NOT NULL AND COL_LENGTH('dbo.audit_logs', 'target_url') IS NULL ALTER TABLE dbo.audit_logs ADD target_url NVARCHAR(500) NULL"
                };
                for (String sql : sqlServerStatements) {
                    try {
                        statement.execute(sql);
                    } catch (SQLException ignored) {
                        // Bỏ qua nếu bảng chưa tồn tại hoặc cột đã được sửa
                    }
                }
                upgradeReportUnicodeColumns(meta, statement);
                upgradeVocabularyUnicodeColumns(meta, statement);
            } else {
                String[] h2Statements = {
                        "ALTER TABLE dbo.import_jobs ADD COLUMN IF NOT EXISTS draft_json CLOB",
                        "ALTER TABLE dbo.question_types ADD COLUMN IF NOT EXISTS template_code VARCHAR(20)",
                        "ALTER TABLE dbo.questions ADD COLUMN IF NOT EXISTS template_code VARCHAR(20)",
                        "ALTER TABLE dbo.vocabularies ADD COLUMN IF NOT EXISTS topic VARCHAR(100)",
                        "ALTER TABLE dbo.vocabularies ADD COLUMN IF NOT EXISTS example_kr VARCHAR(500)",
                        "ALTER TABLE dbo.vocabularies ADD COLUMN IF NOT EXISTS example_vi VARCHAR(500)",
                        "CREATE TABLE IF NOT EXISTS dbo.topics (id BIGINT AUTO_INCREMENT PRIMARY KEY, level INT NOT NULL DEFAULT 1, name VARCHAR(100) NOT NULL, description VARCHAR(500), status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE', created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)",
                        "CREATE TABLE IF NOT EXISTS dbo.placement_lines (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, paper_code VARCHAR(20) NOT NULL, type_code VARCHAR(10) NOT NULL, question_count INT NOT NULL, sort_order INT NOT NULL)",
                        "CREATE TABLE IF NOT EXISTS dbo.placement_attempts (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, user_id BIGINT, user_email VARCHAR(200), paper_code VARCHAR(20) NOT NULL, question_ids VARCHAR(2000) NOT NULL, total INT NOT NULL, answers_json VARCHAR(4000) NOT NULL, correct_count INT NOT NULL DEFAULT 0, listen_correct INT NOT NULL DEFAULT 0, listen_total INT NOT NULL DEFAULT 0, read_correct INT NOT NULL DEFAULT 0, read_total INT NOT NULL DEFAULT 0, points INT NOT NULL DEFAULT 0, completed_at TIMESTAMP, started_at TIMESTAMP NOT NULL)",
                        "ALTER TABLE dbo.grammar_groups ADD COLUMN IF NOT EXISTS status VARCHAR(10) DEFAULT 'ACTIVE'",
                        "ALTER TABLE dbo.grammar_examples ALTER COLUMN sentence_vi SET DATA TYPE VARCHAR(500)",
                        // UserRepository.countActiveSubscriptions() đọc bảng này bằng native query ngay sau khi
                        // xác thực mật khẩu đúng; thiếu bảng làm UnexpectedRollbackException chặn mọi đăng nhập.
                        // H2 MODE=MSSQLServer không nhận AUTO_INCREMENT, nên dùng cú pháp IDENTITY chuẩn.
                        "CREATE TABLE IF NOT EXISTS dbo.subscriptions (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, user_id BIGINT NOT NULL, status VARCHAR(20) DEFAULT 'ACTIVE' NOT NULL, starts_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL, ends_at TIMESTAMP)",
                        "CREATE TABLE IF NOT EXISTS dbo.user_daily_quota (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, user_id BIGINT NOT NULL, usage_date DATE NOT NULL, practice_count INT NOT NULL DEFAULT 0, ai_writing_count INT NOT NULL DEFAULT 0, bonus_practice_count INT NOT NULL DEFAULT 0, bonus_ai_writing_count INT NOT NULL DEFAULT 0, bonus_teacher_review_count INT NOT NULL DEFAULT 0, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, CONSTRAINT UQ_user_daily_quota UNIQUE (user_id, usage_date))",
                        "ALTER TABLE dbo.user_daily_quota ADD COLUMN IF NOT EXISTS bonus_practice_count INT NOT NULL DEFAULT 0",
                        "ALTER TABLE dbo.user_daily_quota ADD COLUMN IF NOT EXISTS bonus_ai_writing_count INT NOT NULL DEFAULT 0",
                        "ALTER TABLE dbo.user_daily_quota ADD COLUMN IF NOT EXISTS bonus_teacher_review_count INT NOT NULL DEFAULT 0",
                        "CREATE TABLE IF NOT EXISTS dbo.coin_transactions (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, user_id BIGINT NOT NULL, amount INT NOT NULL, balance_after INT NOT NULL, tx_type VARCHAR(20) NOT NULL, item_code VARCHAR(50) NOT NULL, reference_key VARCHAR(150) NOT NULL, description VARCHAR(500), created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL, CONSTRAINT UQ_coin_transactions_ref UNIQUE (user_id, reference_key))",
                        "CREATE TABLE IF NOT EXISTS dbo.user_unlocked_exams (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, user_id BIGINT NOT NULL, exam_id BIGINT NOT NULL, spent_coins INT NOT NULL DEFAULT 0, unlocked_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL, CONSTRAINT UQ_user_unlocked_exam UNIQUE (user_id, exam_id))",
                        "CREATE TABLE IF NOT EXISTS dbo.audit_logs (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, actor_name VARCHAR(150) NOT NULL, actor_role VARCHAR(60) NOT NULL, action VARCHAR(80) NOT NULL, target_entity VARCHAR(80) NOT NULL, details VARCHAR(1000), ip_address VARCHAR(64), target_url VARCHAR(500), created_at VARCHAR(30) NOT NULL)"
                };
                for (String sql : h2Statements) {
                    try {
                        statement.execute(sql);
                    } catch (SQLException ignored) {}
                }
            }
        } catch (SQLException ignored) {
        }
    }

    private static void upgradeReportUnicodeColumns(DatabaseMetaData meta, Statement statement) {
        // Hibernate does not reliably change existing VARCHAR columns when @Nationalized is added.
        // The SQL Server driver rejects getNString() against those legacy columns.
        Map<String, Set<String>> columns = Map.of(
                "question_reports", Set.of("reporter_name", "reporter_email", "question_code", "question_summary",
                        "exam_title", "issue_type", "details", "original_question_json", "resolved_question_json",
                        "resolution_note", "rejection_reason", "resolved_by"),
                "user_notifications", Set.of("title", "message"));
        for (var table : columns.entrySet()) {
            try {
                List<String> upgrades = new ArrayList<>();
                try (ResultSet fields = meta.getColumns(null, "dbo", table.getKey(), null)) {
                    while (fields.next()) {
                        String name = fields.getString("COLUMN_NAME").toLowerCase(Locale.ROOT);
                        int type = fields.getInt("DATA_TYPE");
                        if (!table.getValue().contains(name)
                                || (type != Types.VARCHAR && type != Types.LONGVARCHAR && type != Types.CHAR)) continue;
                        int length = fields.getInt("COLUMN_SIZE");
                        String size = length <= 0 || length > 4000 ? "MAX" : Integer.toString(length);
                        String nullable = fields.getInt("NULLABLE") == DatabaseMetaData.columnNoNulls ? "NOT NULL" : "NULL";
                        upgrades.add("ALTER TABLE dbo." + table.getKey() + " ALTER COLUMN " + name
                                + " NVARCHAR(" + size + ") " + nullable);
                    }
                }
                for (String sql : upgrades) statement.execute(sql);
            } catch (SQLException e) {
                throw new IllegalStateException("Không thể nâng cấp cột Unicode của dbo." + table.getKey(), e);
            }
        }
    }

    /**
     * Vocabulary was created by an older schema using VARCHAR columns, while the
     * entity now correctly reads Korean/Vietnamese text as nationalized strings.
     * SQL Server's driver rejects getNString() for those legacy VARCHAR columns,
     * so upgrade only the affected existing columns before Hibernate reads them.
     */
    private static void upgradeVocabularyUnicodeColumns(DatabaseMetaData meta, Statement statement) {
        upgradeUnicodeColumns(meta, statement, "vocabularies", Set.of(
                "word", "romanization", "pos", "meaning_vi", "definition_ko",
                "hanja", "sino_vi", "topic", "example_kr", "example_vi"));
        // Topic.name/description là @Nationalized; cột VARCHAR cũ làm getNString() lỗi khi ẩn/hiện chủ đề,
        // khiến transaction bị đánh dấu rollback-only.
        upgradeUnicodeColumns(meta, statement, "topics", Set.of("name", "description"));
    }

    private static void upgradeUnicodeColumns(DatabaseMetaData meta, Statement statement,
                                              String table, Set<String> columns) {
        try (ResultSet fields = meta.getColumns(null, "dbo", table, null)) {
            if (fields == null) return;
            List<String> upgrades = new ArrayList<>();
            while (fields.next()) {
                String name = fields.getString("COLUMN_NAME").toLowerCase(Locale.ROOT);
                int type = fields.getInt("DATA_TYPE");
                if (!columns.contains(name)
                        || (type != Types.VARCHAR && type != Types.LONGVARCHAR && type != Types.CHAR)) continue;
                int length = fields.getInt("COLUMN_SIZE");
                String size = length <= 0 || length > 4000 ? "MAX" : Integer.toString(length);
                String nullable = fields.getInt("NULLABLE") == DatabaseMetaData.columnNoNulls ? "NOT NULL" : "NULL";
                upgrades.add("ALTER TABLE dbo." + table + " ALTER COLUMN " + name
                        + " NVARCHAR(" + size + ") " + nullable);
            }
            for (String sql : upgrades) statement.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Không thể nâng cấp cột Unicode của dbo." + table, e);
        }
    }
}
