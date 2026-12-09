package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ

// Khuôn câu hỏi: cách hiển thị, tài nguyên và cách chấm. Không chứa nội dung một câu trong một đề.
// Mã TPL là mã nội bộ, không phải mã của đơn vị tổ chức thi.
// ===== QuestionTemplate: BẢNG question_templates (MẪU CÂU HỎI / DẠNG ĐỀ) =====
// Quản lý ở QuestionTemplateService; dùng ở ExamImportService, ProgramRoadmapService, LearnerRoadmapService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "question_templates", schema = "dbo", // ánh xạ tới bảng question_templates
        uniqueConstraints = @UniqueConstraint(name = "uq_question_templates_code", columnNames = "code"), // mã mẫu không trùng
        indexes = @Index(name = "ix_question_templates_track", columnList = "track,skill,status")) // chỉ mục track + kỹ năng + trạng thái
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class QuestionTemplate { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(nullable = false, length = 20) // cấu hình cột, bắt buộc, tối đa 20 ký tự
    private String code; // mã

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, length = 200) // cấu hình cột, bắt buộc, tối đa 200 ký tự
    private String name; // tên

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, length = 1000) // cấu hình cột, bắt buộc, tối đa 1000 ký tự
    private String description; // mô tả

    @Column(nullable = false) // cấu hình cột, bắt buộc
    private int version = 1; // phiên bản (khoá lạc quan) (mặc định 1)

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private TemplateStatus status = TemplateStatus.ACTIVE; // trạng thái (mặc định TemplateStatus.ACTIVE)

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Track track; // track

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Skill skill; // kỹ năng

    @Column(name = "zone_min", nullable = false) // cột zone_min, bắt buộc
    private int zoneMin; // tối thiểu vùng

    @Column(name = "zone_max", nullable = false) // cột zone_max, bắt buộc
    private int zoneMax; // tối đa vùng

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(length = 200) // cấu hình cột, tối đa 200 ký tự
    private String tags; // nhãn

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(name = "display_mode", nullable = false, length = 20) // cột display_mode, bắt buộc, tối đa 20 ký tự
    private DisplayMode displayMode; // cách hiển thị

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(name = "answer_type", nullable = false, length = 20) // cột answer_type, bắt buộc, tối đa 20 ký tự
    private AnswerType answerType; // loại đáp án

    @Column(name = "prompt_required", nullable = false) // cột prompt_required, bắt buộc
    private boolean promptRequired = true; // bắt buộc có đề bài

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(name = "audio_scope", nullable = false, length = 10) // cột audio_scope, bắt buộc, tối đa 10 ký tự
    private ResourceScope audioScope = ResourceScope.NONE; // audio đặt ở đâu

    @Column(name = "audio_required", nullable = false) // cột audio_required, bắt buộc
    private boolean audioRequired; // bắt buộc có audio

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(name = "image_scope", nullable = false, length = 10) // cột image_scope, bắt buộc, tối đa 10 ký tự
    private ResourceScope imageScope = ResourceScope.NONE; // ảnh đặt ở đâu

    @Column(name = "image_required", nullable = false) // cột image_required, bắt buộc
    private boolean imageRequired; // bắt buộc có ảnh

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(name = "passage_scope", nullable = false, length = 10) // cột passage_scope, bắt buộc, tối đa 10 ký tự
    private ResourceScope passageScope = ResourceScope.NONE; // đoạn văn đặt ở đâu

    @Column(name = "passage_required", nullable = false) // cột passage_required, bắt buộc
    private boolean passageRequired; // bắt buộc có đoạn văn

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(name = "script_scope", nullable = false, length = 10) // cột script_scope, bắt buộc, tối đa 10 ký tự
    private ResourceScope scriptScope = ResourceScope.NONE; // lời thoại đặt ở đâu

    @Column(name = "option_count") // cột option_count
    private Integer optionCount; // số lượng lựa chọn

    @Column(name = "child_min", nullable = false) // cột child_min, bắt buộc
    private int childMin = 1; // số câu con tối thiểu

    @Column(name = "child_max", nullable = false) // cột child_max, bắt buộc
    private int childMax = 1; // số câu con tối đa

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 12) // cấu hình cột, bắt buộc, tối đa 12 ký tự
    private GradingMode grading = GradingMode.AUTO; // cách chấm

    // Null: điểm lấy theo vị trí trong đề, khuôn không áp điểm mặc định.
    @Column(name = "default_points") // cột default_points
    private Integer defaultPoints; // điểm mặc định

    @Column(name = "min_chars") // cột min_chars
    private Integer minChars; // số ký tự tối thiểu (câu Viết)

    @Column(name = "max_chars") // cột max_chars
    private Integer maxChars; // số ký tự tối đa (câu Viết)

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(length = 1000) // cấu hình cột, tối đa 1000 ký tự
    private String rubric; // tiêu chí chấm

    @Column(name = "allow_mini_test", nullable = false) // cột allow_mini_test, bắt buộc
    private boolean allowMiniTest = true; // được dùng cho đề mini

    @Column(name = "allow_practice", nullable = false) // cột allow_practice, bắt buộc
    private boolean allowPractice = true; // được dùng cho luyện tập

    @Column(name = "allow_roadmap", nullable = false) // cột allow_roadmap, bắt buộc
    private boolean allowRoadmap = true; // được dùng cho lộ trình

    @Column(name = "system_owned", nullable = false) // cột system_owned, bắt buộc
    private boolean systemOwned = true; // mẫu hệ thống

    // Admin đã sửa. Seed khởi động không ghi đè bản này.
    @Column(nullable = false) // cấu hình cột, bắt buộc
    private boolean customized; // đã chỉnh sửa so với mặc định

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "created_by", length = 120) // cột created_by, tối đa 120 ký tự
    private String createdBy; // người tạo

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "updated_by", length = 120) // cột updated_by, tối đa 120 ký tự
    private String updatedBy; // người sửa

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa

    // ===== NHÓM NHIỀU CÂU CON? =====
    public boolean allowsSeveralChildren() {
        return childMax > 1; // tối đa > 1
    }

    // ===== NHÃN SỐ CÂU CON =====
    public String childLabel() {
        if (childMax <= 1) return "1 câu"; // 1 câu
        if (skill == Skill.LISTENING) return "1 đoạn nghe, nhiều câu"; // nhóm nghe
        if (skill == Skill.READING) return "1 đoạn văn, nhiều câu"; // nhóm đọc
        return "nhiều câu"; // còn lại
    }
}
