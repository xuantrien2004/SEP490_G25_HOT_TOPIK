package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.*; // Entity lộ trình, khuôn câu, enum...
import com.hottopik.repository.exam.ProgramVersionItemRepository; // Repository mục trong bản lộ trình
import com.hottopik.repository.exam.ProgramVersionRepository; // Repository bản lộ trình
import com.hottopik.repository.exam.QuestionTemplateRepository; // Repository khuôn câu
import com.hottopik.repository.exam.StudyPlanRepository; // Repository kế hoạch học của học viên
import org.springframework.boot.ApplicationArguments; // Tham số khởi động
import org.springframework.boot.ApplicationRunner; // Chạy khi ứng dụng khởi động xong
import org.springframework.core.annotation.Order; // Thứ tự chạy
import org.springframework.stereotype.Component; // Spring Bean
import org.springframework.transaction.annotation.Transactional; // Transaction
import org.springframework.jdbc.core.JdbcTemplate; // Truy vấn SQL trực tiếp
import org.springframework.jdbc.core.ConnectionCallback; // Callback dùng Connection JDBC

import java.time.LocalDateTime; // Thời điểm hiện tại
import java.util.LinkedHashMap; // Map giữ thứ tự
import java.util.List; // List
import java.util.Map; // Map

// Lớp ProgramVersionSeeder: tạo bản lộ trình đầu tiên (v1): mọi dạng Nghe và Đọc theo thứ tự thư viện khuôn. Viết không vào lịch ngày.
// Đồng thời chuyển dữ liệu từ bảng cũ program_version_types sang bảng mới (migrateLegacyItems).
@Component // Spring Bean
@Order(25) // Chạy sau các seeder khuôn/dạng câu (Order 10, 20)
public class ProgramVersionSeeder implements ApplicationRunner { // Spring gọi run() khi khởi động

    private final ProgramVersionRepository programs; // Repository bản lộ trình
    private final ProgramVersionItemRepository items; // Repository mục lộ trình
    private final QuestionTemplateRepository templates; // Repository khuôn
    private final JdbcTemplate jdbc; // JdbcTemplate để đọc bảng cũ
    private final StudyPlanRepository plans; // Repository kế hoạch học

    // Constructor: Spring tiêm phụ thuộc
    // [Luồng] Constructor: Spring tự tạo bean ProgramVersionSeeder và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public ProgramVersionSeeder(ProgramVersionRepository programs, ProgramVersionItemRepository items,
                                QuestionTemplateRepository templates, JdbcTemplate jdbc, StudyPlanRepository plans) { // templates = templates; jdbc = jdbc; plans = các gói
        this.programs = programs; // Gán
        this.items = items; // Gán
        this.templates = templates; // Gán
        this.jdbc = jdbc; // Gán
        this.plans = plans; // Gán
    }

    // ===== CHẠY KHI KHỞI ĐỘNG =====
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Override
    @Transactional // chạy trong giao dịch DB
    public void run(ApplicationArguments args) { // 1 transaction
        migrateLegacyItems(); // Chuyển dữ liệu từ bảng cũ (nếu có) → ProgramVersionSeeder.migrateLegacyItems() dòng 80
        if (programs.count() > 0) return; // Đã có bản lộ trình -> không tạo nữa
        ProgramVersion program = new ProgramVersion(); // Tạo bản lộ trình v1
        program.setVersionCode("v1"); // Mã phiên bản
        program.setStatus(ProgramStatus.PUBLISHED); // Đã phát hành
        program.setNote("Bản khởi tạo. Học viên học Nghe và Đọc theo thứ tự này. Viết luyện ở mục riêng."); // Ghi chú
        program.setReviewOffsets("2,7,14"); // Mốc ôn: sau 2, 7, 14 ngày
        program.setPhaseSplit("40,40,20"); // Tỉ lệ 3 chặng 40/40/20
        program.setSessionsPerType(4); // Mỗi dạng học 4 lần
        program.setQuestionsPerSession(8); // Mỗi bài 8 câu
        program.setWeeklyReviewQuestions(20); // Ôn tập tuần 20 câu
        // System-created versions have no user account to reference.
        program.setCreatedBy(null); // Không có người tạo
        program.setPublishedAt(LocalDateTime.now()); // Thời điểm phát hành
        programs.save(program); // Lưu DB

        int order = 1; // Thứ tự mục
        for (QuestionTemplateCatalog.Seed seed : QuestionTemplateCatalog.all()) { // Duyệt các khuôn theo thứ tự thư viện → QuestionTemplateCatalog.all() dòng 133
            if (seed.skill() == Skill.WRITING) continue; // Bỏ khuôn Viết
            QuestionTemplate template = templates.findByCode(seed.code()).orElse(null); // Lấy khuôn trong DB → QuestionTemplateRepository.findByCode() dòng 16
            if (template == null || !template.isAllowRoadmap()) continue; // Không có hoặc không cho dùng trong lộ trình -> bỏ
            ProgramVersionItem item = new ProgramVersionItem(); // Tạo mục lộ trình
            item.setProgram(program); // Thuộc bản v1
            item.setTemplate(template); // Khuôn của mục
            item.setOrderNo(order++); // Thứ tự
            items.save(item); // Lưu DB
        }
    }

    // Hàm phụ migrateLegacyItems(): giữ thứ tự đã phát hành trong bảng cũ, không lấy cấu hình từ bản nháp hoặc thêm dạng mới.
    // [Luồng] Gọi từ: ProgramVersionSeeder.run() dòng 49
    void migrateLegacyItems() {
        boolean legacy = Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection -> { // Kiểm tra DB còn bảng cũ dbo.program_version_types không (đọc metadata)
            try (var tables = connection.getMetaData().getTables(null, null, null, new String[]{"TABLE"})) { // Lấy danh sách bảng
                while (tables.next()) { // Duyệt bảng
                    if ("dbo".equalsIgnoreCase(tables.getString("TABLE_SCHEM")) // Đúng schema dbo
                            && "program_version_types".equalsIgnoreCase(tables.getString("TABLE_NAME"))) return true;
                }
                return false; // trả false
            }
        }));
        if (!legacy) return; // Không còn bảng cũ -> thôi
        for (ProgramVersion program : programs.findAll()) { // Duyệt các bản lộ trình
            // Một bản đã có cấu hình mới phải được giữ nguyên, kể cả khi CM đã bỏ một số dạng.
            if (!items.findWithTemplate(program.getId()).isEmpty()) continue; // Đã có mục ở bảng mới -> giữ nguyên → ProgramVersionItemRepository.findWithTemplate() dòng 16
            // Đọc mã dạng câu theo thứ tự từ bảng cũ
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT t.code FROM dbo.program_version_types p
                    JOIN dbo.question_types t ON t.id = p.question_type_id
                    WHERE p.program_version_id = ? ORDER BY p.order_no, t.id
                    """, program.getId());
            Map<String, QuestionTemplate> ordered = new LinkedHashMap<>(); // Mã khuôn -> khuôn (giữ thứ tự, không trùng)
            for (Map<String, Object> row : rows) { // Duyệt từng dòng
                String typeCode = row.get("code").toString(); // Mã dạng câu cũ
                String code = QuestionTemplateCatalog.templateCode(typeCode); // Đổi mã dạng -> mã khuôn → QuestionTemplateCatalog.templateCode() dòng 139
                QuestionTemplate template = code == null ? null : templates.findByCode(code).orElse(null); // Lấy khuôn trong DB → QuestionTemplateRepository.findByCode() dòng 16
                if (template == null) throw new IllegalStateException("Không ánh xạ được dạng lộ trình cũ: " + typeCode); // Không ánh xạ được -> lỗi
                if (template.getSkill() != Skill.WRITING) ordered.putIfAbsent(code, template); // Bỏ khuôn Viết
            }
            int order = 1; // Thứ tự
            for (QuestionTemplate template : ordered.values()) { // Ghi các mục mới
                ProgramVersionItem item = new ProgramVersionItem(); // Mục mới
                item.setProgram(program); // Thuộc bản
                item.setTemplate(template); // Khuôn
                item.setOrderNo(order++); // Thứ tự
                items.save(item); // Lưu
            }
            if (ordered.isEmpty()) continue; // Không có mục -> bỏ qua kế hoạch
            for (StudyPlan plan : plans.findByProgramId(program.getId())) { // Cập nhật kế hoạch học của học viên dùng bản này → StudyPlanRepository.findByProgramId() dòng 17
                int[] reviews = ProgramRules.reviews(program.getReviewOffsets()); // Mốc ôn → ProgramRules.reviews() dòng 18
                int[] phases = ProgramRules.phases(program.getPhaseSplit()); // Tỉ lệ chặng → ProgramRules.phases() dòng 33
                RoadmapSketch.Result previous = RoadmapSketch.build(List.of(), plan.getTotalDays(), // Lịch cũ (dựng với danh sách dạng rỗng) → RoadmapSketch.build() dòng 66
                        plan.getItemsPerDay(), reviews, program.getSessionsPerType(), phases);
                List<RoadmapSketch.TypeRef> types = ordered.values().stream() // Danh sách dạng theo track của kế hoạch
                        .filter(t -> t.getTrack() == plan.getTrack())
                        .map(t -> new RoadmapSketch.TypeRef(t.getCode(), t.getName())).toList(); // chuyển đổi từng phần tử
                RoadmapSketch.Result next = RoadmapSketch.build(types, plan.getTotalDays(), plan.getItemsPerDay(), // Lịch mới → RoadmapSketch.build() dòng 66
                        reviews, program.getSessionsPerType(), phases);
                plan.setDoneKeys(LearnerRoadmapService.remapDoneKeys(plan, previous, next)); // Gọi LearnerRoadmapService.remapDoneKeys() dòng 600: giữ tiến độ đã học khi lịch đổi
            }
        }
    }
}
