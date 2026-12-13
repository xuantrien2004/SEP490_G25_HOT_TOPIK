package com.hottopik.config; // gói cấu hình

import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer; // hook chạy trước khi Hibernate khởi tạo
import org.springframework.context.annotation.Bean; // khai báo bean
import org.springframework.context.annotation.Configuration; // class cấu hình Spring

import javax.sql.DataSource; // nguồn kết nối DB
import java.sql.Connection; // kết nối JDBC
import java.sql.DatabaseMetaData; // thông tin DB (tên, cột...)
import java.sql.SQLException; // lỗi SQL
import java.sql.Statement; // câu lệnh SQL
import java.sql.ResultSet; // kết quả truy vấn
import java.sql.Types; // kiểu cột JDBC
import java.util.Map; // kiểu Map
import java.util.Set; // kiểu Set
import java.util.Locale; // viết thường không phụ thuộc vùng
import java.util.List; // kiểu List
import java.util.ArrayList; // ArrayList

// ===== LocalSchemaPatch: VÁ SCHEMA DB TRƯỚC KHI HIBERNATE CHẠY =====
// Spring tự gọi khi khởi động (qua HibernatePropertiesCustomizer); mọi lệnh đều bỏ qua nếu lỗi
// Bản vá tự động tương thích CSDL trước khi Hibernate mở Schema:
// Hỗ trợ SQL Server và H2, tự động nới lỏng các ràng buộc cột cũ (như question_type_id, zone_level...)
// để module đề thi mới và Seeder hoạt động trơn tru.
@Configuration // class cấu hình
public class LocalSchemaPatch { // khai báo class

    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Bean // bean
    HibernatePropertiesCustomizer patchLocalSchemaBeforeHibernate(DataSource dataSource) { // Spring truyền DataSource; chạy trước khi Hibernate đọc schema
        return properties -> apply(dataSource); // gọi apply() → LocalSchemaPatch.apply() dòng 36
    }

    // ===== ÁP DỤNG BẢN VÁ =====
    // [Luồng] Gọi từ: LocalSchemaPatch.patchLocalSchemaBeforeHibernate() dòng 31
    static void apply(DataSource dataSource) { // dataSource = kết nối DB
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) { // mở kết nối + statement
            DatabaseMetaData meta = connection.getMetaData(); // thông tin DB
            String dbProduct = meta.getDatabaseProductName().toLowerCase(); // tên DB (SQL Server / H2)

            if (dbProduct.contains("microsoft") || dbProduct.contains("sql server")) { // SQL Server
                String[] sqlServerStatements = { // danh sách lệnh SQL Server
                        "IF OBJECT_ID('dbo.question_reports') IS NOT NULL AND COL_LENGTH('dbo.question_reports', 'question_kind') IS NULL ALTER TABLE dbo.question_reports ADD question_kind VARCHAR(20) NULL", // thêm cột question_kind cho báo lỗi câu hỏi
                        "ALTER TABLE dbo.questions ALTER COLUMN question_type_id INT NULL", // cho phép NULL các cột cũ của questions
                        "ALTER TABLE dbo.questions ALTER COLUMN zone_level TINYINT NULL",
                        "ALTER TABLE dbo.questions ALTER COLUMN content_html NVARCHAR(MAX) NULL", // tiếp chuỗi của dòng trên
                        "ALTER TABLE dbo.questions ALTER COLUMN points TINYINT NULL", // tiếp chuỗi của dòng trên
                        "ALTER TABLE dbo.questions ALTER COLUMN times_answered INT NULL", // tiếp chuỗi của dòng trên
                        "ALTER TABLE dbo.questions ALTER COLUMN times_correct INT NULL", // tiếp chuỗi của dòng trên
                        "ALTER TABLE dbo.question_groups ALTER COLUMN created_at DATETIME2 NULL", // cho phép NULL ngày tạo nhóm câu hỏi
                        "ALTER TABLE dbo.question_groups ALTER COLUMN updated_at DATETIME2 NULL",
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN title NVARCHAR(200) NULL", // cho phép NULL các cột cũ của đề Viết
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN prompt_html NVARCHAR(MAX) NULL",
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN standard_answer NVARCHAR(MAX) NULL", // tiếp chuỗi của dòng trên
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN max_score TINYINT NULL", // tiếp chuỗi của dòng trên
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN purpose NVARCHAR(10) NULL", // tiếp chuỗi của dòng trên
                        "ALTER TABLE dbo.writing_prompts ALTER COLUMN updated_at DATETIME2 NULL", // tiếp chuỗi của dòng trên
                        "IF NOT EXISTS (SELECT * FROM sys.tables WHERE name = 'question_reports') CREATE TABLE dbo.question_reports (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, reporter_name NVARCHAR(100) NOT NULL, reporter_email NVARCHAR(255) NOT NULL, question_id BIGINT NULL, question_kind VARCHAR(20) NULL, question_code NVARCHAR(50) NULL, question_summary NVARCHAR(1000) NULL, exam_id BIGINT NULL, exam_title NVARCHAR(255) NULL, question_no INT NULL, issue_type NVARCHAR(100) NOT NULL, details NVARCHAR(2000) NOT NULL, status NVARCHAR(20) NOT NULL DEFAULT 'OPEN', resolution_note NVARCHAR(2000) NULL, rejection_reason NVARCHAR(2000) NULL, reward_coins INT NOT NULL DEFAULT 5, resolved_by NVARCHAR(100) NULL, created_at DATETIME2 NOT NULL DEFAULT GETDATE(), resolved_at DATETIME2 NULL)", // tạo bảng báo lỗi câu hỏi nếu chưa có
                        "IF NOT EXISTS (SELECT * FROM sys.tables WHERE name = 'user_notifications') CREATE TABLE dbo.user_notifications (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, title NVARCHAR(200) NOT NULL, message NVARCHAR(1000) NOT NULL, type NVARCHAR(50) NULL, link NVARCHAR(500) NULL, is_read BIT NOT NULL DEFAULT 0, created_at DATETIME2 NOT NULL DEFAULT GETDATE())", // tạo bảng thông báo in-app
                        "IF NOT EXISTS (SELECT * FROM sys.tables WHERE name = 'user_daily_quota') CREATE TABLE dbo.user_daily_quota (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, usage_date DATE NOT NULL, practice_count INT NOT NULL DEFAULT 0, ai_writing_count INT NOT NULL DEFAULT 0, bonus_practice_count INT NOT NULL DEFAULT 0, bonus_ai_writing_count INT NOT NULL DEFAULT 0, bonus_teacher_review_count INT NOT NULL DEFAULT 0, created_at DATETIME2 NOT NULL DEFAULT GETDATE(), updated_at DATETIME2 NOT NULL DEFAULT GETDATE(), CONSTRAINT UQ_user_daily_quota UNIQUE (user_id, usage_date))", // tạo bảng hạn mức theo ngày
                        "IF OBJECT_ID('dbo.user_daily_quota', 'U') IS NOT NULL AND COL_LENGTH('dbo.user_daily_quota', 'bonus_practice_count') IS NULL ALTER TABLE dbo.user_daily_quota ADD bonus_practice_count INT NOT NULL DEFAULT 0", // thêm cột lượt bonus luyện tập
                        "IF OBJECT_ID('dbo.user_daily_quota', 'U') IS NOT NULL AND COL_LENGTH('dbo.user_daily_quota', 'bonus_ai_writing_count') IS NULL ALTER TABLE dbo.user_daily_quota ADD bonus_ai_writing_count INT NOT NULL DEFAULT 0", // thêm cột lượt bonus AI Viết
                        "IF OBJECT_ID('dbo.user_daily_quota', 'U') IS NOT NULL AND COL_LENGTH('dbo.user_daily_quota', 'bonus_teacher_review_count') IS NULL ALTER TABLE dbo.user_daily_quota ADD bonus_teacher_review_count INT NOT NULL DEFAULT 0", // thêm cột lượt bonus giáo viên chấm
                        "IF OBJECT_ID('dbo.coin_transactions', 'U') IS NULL CREATE TABLE dbo.coin_transactions (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, amount INT NOT NULL, balance_after INT NOT NULL, tx_type VARCHAR(20) NOT NULL, item_code VARCHAR(50) NOT NULL, reference_key VARCHAR(150) NOT NULL, description NVARCHAR(500) NULL, created_at DATETIME2 NOT NULL DEFAULT GETDATE(), CONSTRAINT UQ_coin_transactions_ref UNIQUE (user_id, reference_key))", // tạo bảng giao dịch xu
                        "IF OBJECT_ID('dbo.user_unlocked_exams', 'U') IS NULL CREATE TABLE dbo.user_unlocked_exams (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, exam_id BIGINT NOT NULL, spent_coins INT NOT NULL DEFAULT 0, unlocked_at DATETIME2 NOT NULL DEFAULT GETDATE(), CONSTRAINT UQ_user_unlocked_exam UNIQUE (user_id, exam_id))", // tạo bảng đề đã mở khoá bằng xu
                        "IF COL_LENGTH('dbo.vocabularies', 'topic') IS NULL ALTER TABLE dbo.vocabularies ADD topic NVARCHAR(100) NULL", // thêm cột chủ đề cho từ vựng
                        "IF COL_LENGTH('dbo.vocabularies', 'example_kr') IS NULL ALTER TABLE dbo.vocabularies ADD example_kr NVARCHAR(500) NULL", // thêm cột ví dụ tiếng Hàn
                        "IF COL_LENGTH('dbo.vocabularies', 'example_vi') IS NULL ALTER TABLE dbo.vocabularies ADD example_vi NVARCHAR(500) NULL", // thêm cột ví dụ tiếng Việt
                        "IF OBJECT_ID('dbo.FK_vocabularies_topic_id', 'F') IS NOT NULL ALTER TABLE dbo.vocabularies NOCHECK CONSTRAINT FK_vocabularies_topic_id", // tắt FK chủ đề cũ của từ vựng
                        "ALTER TABLE dbo.vocabularies ALTER COLUMN topic_id INT NULL", // cho phép NULL topic_id
                        "IF EXISTS (SELECT 1 FROM sys.tables WHERE name = 'vocab_topics') AND NOT EXISTS (SELECT 1 FROM dbo.vocab_topics WHERE id = 1) BEGIN SET IDENTITY_INSERT dbo.vocab_topics ON; INSERT INTO dbo.vocab_topics (id, level, name_vi, name_ko, icon_char, sort_order) VALUES (1, 1, N'Chung', N'일반', N'📚', 1); SET IDENTITY_INSERT dbo.vocab_topics OFF; END", // tạo chủ đề mặc định id = 1
                        "IF OBJECT_ID('dbo.topics', 'U') IS NULL BEGIN CREATE TABLE dbo.topics (id BIGINT IDENTITY(1,1) PRIMARY KEY, level INT NOT NULL DEFAULT 1, name NVARCHAR(100) NOT NULL, description NVARCHAR(500) NULL, status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE', created_at DATETIME2 NOT NULL DEFAULT GETDATE(), updated_at DATETIME2 NOT NULL DEFAULT GETDATE()); END", // tạo bảng topics
                        // UserRepository.countActiveSubscriptions() đọc bảng này ngay sau khi đăng nhập đúng mật khẩu;
                        // thiếu bảng làm transaction authenticate bị rollback-only và chặn mọi đăng nhập.
                        "IF OBJECT_ID('dbo.subscriptions', 'U') IS NULL CREATE TABLE dbo.subscriptions (id BIGINT IDENTITY(1,1) PRIMARY KEY, user_id BIGINT NOT NULL, status VARCHAR(20) NOT NULL CONSTRAINT DF_subscriptions_status DEFAULT 'ACTIVE', starts_at DATETIME2 NOT NULL CONSTRAINT DF_subscriptions_starts_at DEFAULT SYSDATETIME(), ends_at DATETIME2 NULL)", // tạo bảng subscriptions tối thiểu
                        "IF OBJECT_ID('dbo.grammar_groups', 'U') IS NOT NULL AND COL_LENGTH('dbo.grammar_groups', 'status') IS NULL ALTER TABLE dbo.grammar_groups ADD status VARCHAR(10) NOT NULL CONSTRAINT DF_grammar_groups_status DEFAULT 'ACTIVE'", // thêm cột trạng thái nhóm ngữ pháp
                        "IF OBJECT_ID('dbo.grammar_groups', 'U') IS NOT NULL ALTER TABLE dbo.grammar_groups ALTER COLUMN name_vi NVARCHAR(100) NOT NULL", // đổi tên nhóm ngữ pháp sang NVARCHAR
                        // Cột dịch câu ví dụ ngữ pháp từng tạo là nvarchar(100) trong khi form cho phép 500 ký tự (COL_LENGTH tính byte).
                        "IF OBJECT_ID('dbo.grammar_examples', 'U') IS NOT NULL AND COL_LENGTH('dbo.grammar_examples', 'sentence_vi') < 1000 ALTER TABLE dbo.grammar_examples ALTER COLUMN sentence_vi NVARCHAR(500) NOT NULL", // nới cột dịch câu ví dụ ngữ pháp lên 500
                        // Mỗi học viên 1 đánh giá (ReviewService cập nhật thay vì tạo mới). Chỉ tạo unique index khi bảng
                        // đã hết bản trùng; nếu còn trùng thì bỏ qua để app vẫn khởi động, service vẫn chặn tạo thêm.
                        "IF OBJECT_ID('dbo.reviews', 'U') IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UQ_reviews_user' AND object_id = OBJECT_ID('dbo.reviews')) AND NOT EXISTS (SELECT user_id FROM dbo.reviews GROUP BY user_id HAVING COUNT(*) > 1) CREATE UNIQUE INDEX UQ_reviews_user ON dbo.reviews(user_id)", // unique index 1 đánh giá / học viên
                        "IF OBJECT_ID('dbo.audit_logs', 'U') IS NULL CREATE TABLE dbo.audit_logs (id BIGINT IDENTITY(1,1) PRIMARY KEY, actor_name NVARCHAR(150) NOT NULL, actor_role VARCHAR(60) NOT NULL, action VARCHAR(80) NOT NULL, target_entity VARCHAR(80) NOT NULL, details NVARCHAR(1000) NULL, ip_address VARCHAR(64) NULL, target_url NVARCHAR(500) NULL, created_at VARCHAR(30) NOT NULL)", // tạo bảng audit log
                        "IF OBJECT_ID('dbo.audit_logs', 'U') IS NOT NULL AND COL_LENGTH('dbo.audit_logs', 'target_url') IS NULL ALTER TABLE dbo.audit_logs ADD target_url NVARCHAR(500) NULL" // thêm cột target_url cho audit log
                };
                for (String sql : sqlServerStatements) { // chạy từng lệnh
                    try { // thử
                        statement.execute(sql); // thực thi
                    } catch (SQLException ignored) { // lỗi
                        // Bỏ qua nếu bảng chưa tồn tại hoặc cột đã được sửa
                    }
                }
                upgradeReportUnicodeColumns(meta, statement); // đổi cột báo lỗi / thông báo sang Unicode → LocalSchemaPatch.upgradeReportUnicodeColumns() dòng 132
                upgradeVocabularyUnicodeColumns(meta, statement); // đổi cột từ vựng / chủ đề sang Unicode → LocalSchemaPatch.upgradeVocabularyUnicodeColumns() dòng 170
            } else { // H2 (test / dự phòng)
                String[] h2Statements = { // danh sách lệnh H2
                        "ALTER TABLE dbo.import_jobs ADD COLUMN IF NOT EXISTS draft_json CLOB", // cột draft_json cho import đề
                        "ALTER TABLE dbo.question_types ADD COLUMN IF NOT EXISTS template_code VARCHAR(20)", // cột template_code
                        "ALTER TABLE dbo.questions ADD COLUMN IF NOT EXISTS template_code VARCHAR(20)", // cột template_code cho câu hỏi
                        "ALTER TABLE dbo.vocabularies ADD COLUMN IF NOT EXISTS topic VARCHAR(100)", // cột chủ đề từ vựng
                        "ALTER TABLE dbo.vocabularies ADD COLUMN IF NOT EXISTS example_kr VARCHAR(500)", // ví dụ tiếng Hàn
                        "ALTER TABLE dbo.vocabularies ADD COLUMN IF NOT EXISTS example_vi VARCHAR(500)", // ví dụ tiếng Việt
                        "CREATE TABLE IF NOT EXISTS dbo.topics (id BIGINT AUTO_INCREMENT PRIMARY KEY, level INT NOT NULL DEFAULT 1, name VARCHAR(100) NOT NULL, description VARCHAR(500), status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE', created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)", // bảng topics
                        "CREATE TABLE IF NOT EXISTS dbo.placement_lines (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, paper_code VARCHAR(20) NOT NULL, type_code VARCHAR(10) NOT NULL, question_count INT NOT NULL, sort_order INT NOT NULL)", // bảng cấu hình đề kiểm tra đầu vào
                        "CREATE TABLE IF NOT EXISTS dbo.placement_attempts (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, user_id BIGINT, user_email VARCHAR(200), paper_code VARCHAR(20) NOT NULL, question_ids VARCHAR(2000) NOT NULL, total INT NOT NULL, answers_json VARCHAR(4000) NOT NULL, correct_count INT NOT NULL DEFAULT 0, listen_correct INT NOT NULL DEFAULT 0, listen_total INT NOT NULL DEFAULT 0, read_correct INT NOT NULL DEFAULT 0, read_total INT NOT NULL DEFAULT 0, points INT NOT NULL DEFAULT 0, completed_at TIMESTAMP, started_at TIMESTAMP NOT NULL)", // bảng lượt làm kiểm tra đầu vào
                        "ALTER TABLE dbo.grammar_groups ADD COLUMN IF NOT EXISTS status VARCHAR(10) DEFAULT 'ACTIVE'", // cột trạng thái nhóm ngữ pháp
                        "ALTER TABLE dbo.grammar_examples ALTER COLUMN sentence_vi SET DATA TYPE VARCHAR(500)", // nới cột dịch câu ví dụ
                        // UserRepository.countActiveSubscriptions() đọc bảng này bằng native query ngay sau khi
                        // xác thực mật khẩu đúng; thiếu bảng làm UnexpectedRollbackException chặn mọi đăng nhập.
                        // H2 MODE=MSSQLServer không nhận AUTO_INCREMENT, nên dùng cú pháp IDENTITY chuẩn.
                        "CREATE TABLE IF NOT EXISTS dbo.subscriptions (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, user_id BIGINT NOT NULL, status VARCHAR(20) DEFAULT 'ACTIVE' NOT NULL, starts_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL, ends_at TIMESTAMP)", // bảng subscriptions
                        "CREATE TABLE IF NOT EXISTS dbo.user_daily_quota (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, user_id BIGINT NOT NULL, usage_date DATE NOT NULL, practice_count INT NOT NULL DEFAULT 0, ai_writing_count INT NOT NULL DEFAULT 0, bonus_practice_count INT NOT NULL DEFAULT 0, bonus_ai_writing_count INT NOT NULL DEFAULT 0, bonus_teacher_review_count INT NOT NULL DEFAULT 0, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, CONSTRAINT UQ_user_daily_quota UNIQUE (user_id, usage_date))", // bảng hạn mức theo ngày
                        "ALTER TABLE dbo.user_daily_quota ADD COLUMN IF NOT EXISTS bonus_practice_count INT NOT NULL DEFAULT 0", // cột bonus luyện tập
                        "ALTER TABLE dbo.user_daily_quota ADD COLUMN IF NOT EXISTS bonus_ai_writing_count INT NOT NULL DEFAULT 0", // cột bonus AI Viết
                        "ALTER TABLE dbo.user_daily_quota ADD COLUMN IF NOT EXISTS bonus_teacher_review_count INT NOT NULL DEFAULT 0", // cột bonus giáo viên chấm
                        "CREATE TABLE IF NOT EXISTS dbo.coin_transactions (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, user_id BIGINT NOT NULL, amount INT NOT NULL, balance_after INT NOT NULL, tx_type VARCHAR(20) NOT NULL, item_code VARCHAR(50) NOT NULL, reference_key VARCHAR(150) NOT NULL, description VARCHAR(500), created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL, CONSTRAINT UQ_coin_transactions_ref UNIQUE (user_id, reference_key))", // bảng giao dịch xu
                        "CREATE TABLE IF NOT EXISTS dbo.user_unlocked_exams (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, user_id BIGINT NOT NULL, exam_id BIGINT NOT NULL, spent_coins INT NOT NULL DEFAULT 0, unlocked_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL, CONSTRAINT UQ_user_unlocked_exam UNIQUE (user_id, exam_id))", // bảng đề đã mở khoá
                        "CREATE TABLE IF NOT EXISTS dbo.audit_logs (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, actor_name VARCHAR(150) NOT NULL, actor_role VARCHAR(60) NOT NULL, action VARCHAR(80) NOT NULL, target_entity VARCHAR(80) NOT NULL, details VARCHAR(1000), ip_address VARCHAR(64), target_url VARCHAR(500), created_at VARCHAR(30) NOT NULL)" // bảng audit log
                };
                for (String sql : h2Statements) { // chạy từng lệnh
                    try { // thử
                        statement.execute(sql); // thực thi
                    } catch (SQLException ignored) {} // lỗi -> bỏ qua
                }
            }
        } catch (SQLException ignored) { // không kết nối được DB -> bỏ qua
        }
    }

    // ===== Hàm phụ: ĐỔI CỘT VARCHAR CŨ SANG NVARCHAR (BÁO LỖI, THÔNG BÁO) =====
    // [Luồng] Gọi từ: LocalSchemaPatch.apply() dòng 93
    private static void upgradeReportUnicodeColumns(DatabaseMetaData meta, Statement statement) { // meta = thông tin DB, statement = câu lệnh
        // Hibernate does not reliably change existing VARCHAR columns when @Nationalized is added.
        // The SQL Server driver rejects getNString() against those legacy columns.
        Map<String, Set<String>> columns = Map.of( // bảng -> các cột cần đổi
                "question_reports", Set.of("reporter_name", "reporter_email", "question_code", "question_summary", // cột bảng báo lỗi câu hỏi
                        "exam_title", "issue_type", "details", "original_question_json", "resolved_question_json", // tiếp
                        "resolution_note", "rejection_reason", "resolved_by"), // tiếp
                "user_notifications", Set.of("title", "message")); // cột bảng thông báo
        for (var table : columns.entrySet()) { // duyệt bảng
            try { // thử
                List<String> upgrades = new ArrayList<>(); // danh sách lệnh đổi
                try (ResultSet fields = meta.getColumns(null, "dbo", table.getKey(), null)) { // đọc các cột của bảng
                    while (fields.next()) { // duyệt cột
                        String name = fields.getString("COLUMN_NAME").toLowerCase(Locale.ROOT); // tên cột
                        int type = fields.getInt("DATA_TYPE"); // kiểu cột
                        if (!table.getValue().contains(name) // không nằm trong danh sách
                                || (type != Types.VARCHAR && type != Types.LONGVARCHAR && type != Types.CHAR)) continue; // hoặc không phải VARCHAR -> bỏ qua
                        int length = fields.getInt("COLUMN_SIZE"); // độ dài
                        String size = length <= 0 || length > 4000 ? "MAX" : Integer.toString(length); // > 4000 -> MAX
                        String nullable = fields.getInt("NULLABLE") == DatabaseMetaData.columnNoNulls ? "NOT NULL" : "NULL"; // giữ NULL / NOT NULL
                        upgrades.add("ALTER TABLE dbo." + table.getKey() + " ALTER COLUMN " + name // lệnh ALTER COLUMN
                                + " NVARCHAR(" + size + ") " + nullable); // sang NVARCHAR
                    }
                }
                for (String sql : upgrades) statement.execute(sql); // chạy các lệnh
            } catch (SQLException e) { // lỗi
                throw new IllegalStateException("Không thể nâng cấp cột Unicode của dbo." + table.getKey(), e); // báo lỗi (dừng khởi động)
            }
        }
    }

    // ===== Hàm phụ: ĐỔI CỘT TỪ VỰNG / CHỦ ĐỀ SANG NVARCHAR =====
    // (Bảng vocabularies cũ dùng VARCHAR; driver SQL Server không đọc được getNString() trên cột đó.)
    // Vocabulary was created by an older schema using VARCHAR columns, while the
    // entity now correctly reads Korean/Vietnamese text as nationalized strings.
    // SQL Server's driver rejects getNString() for those legacy VARCHAR columns,
    // so upgrade only the affected existing columns before Hibernate reads them.
    // [Luồng] Gọi từ: LocalSchemaPatch.apply() dòng 94
    private static void upgradeVocabularyUnicodeColumns(DatabaseMetaData meta, Statement statement) { // meta, statement
        upgradeUnicodeColumns(meta, statement, "vocabularies", Set.of( // cột của vocabularies → LocalSchemaPatch.upgradeUnicodeColumns() dòng 181
                "word", "romanization", "pos", "meaning_vi", "definition_ko", // tiếp
                "hanja", "sino_vi", "topic", "example_kr", "example_vi")); // tiếp
        // Topic.name/description là @Nationalized; cột VARCHAR cũ làm getNString() lỗi khi ẩn/hiện chủ đề,
        // khiến transaction bị đánh dấu rollback-only.
        upgradeUnicodeColumns(meta, statement, "topics", Set.of("name", "description")); // cột của topics → LocalSchemaPatch.upgradeUnicodeColumns() dòng 181
    }

    // Hàm phụ: đổi các cột VARCHAR của 1 bảng sang NVARCHAR
    // [Luồng] Gọi từ: LocalSchemaPatch.upgradeVocabularyUnicodeColumns() dòng 171, 176
    private static void upgradeUnicodeColumns(DatabaseMetaData meta, Statement statement, // meta, statement
                                              String table, Set<String> columns) { // table = bảng, columns = các cột cần đổi
        try (ResultSet fields = meta.getColumns(null, "dbo", table, null)) { // đọc cột
            if (fields == null) return; // không có
            List<String> upgrades = new ArrayList<>(); // danh sách lệnh
            while (fields.next()) { // duyệt cột
                String name = fields.getString("COLUMN_NAME").toLowerCase(Locale.ROOT); // tên cột
                int type = fields.getInt("DATA_TYPE"); // kiểu
                if (!columns.contains(name) // không cần đổi
                        || (type != Types.VARCHAR && type != Types.LONGVARCHAR && type != Types.CHAR)) continue; // bỏ qua
                int length = fields.getInt("COLUMN_SIZE"); // độ dài
                String size = length <= 0 || length > 4000 ? "MAX" : Integer.toString(length); // > 4000 -> MAX
                String nullable = fields.getInt("NULLABLE") == DatabaseMetaData.columnNoNulls ? "NOT NULL" : "NULL"; // NULL / NOT NULL
                upgrades.add("ALTER TABLE dbo." + table + " ALTER COLUMN " + name // lệnh ALTER
                        + " NVARCHAR(" + size + ") " + nullable); // sang NVARCHAR
            }
            for (String sql : upgrades) statement.execute(sql); // chạy lệnh
        } catch (SQLException e) { // lỗi
            throw new IllegalStateException("Không thể nâng cấp cột Unicode của dbo." + table, e); // báo lỗi
        }
    }
}
