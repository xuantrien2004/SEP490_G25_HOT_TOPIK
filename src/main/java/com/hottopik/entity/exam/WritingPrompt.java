package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// Đề Viết 51–54 (W51 văn bản thực dụng, W52 đoạn giải thích, W53 biểu đồ, W54 nghị luận).
// ===== WritingPrompt: BẢNG writing_prompts (ĐỀ VIẾT 51..54) =====
// Dùng ở PracticeService, ExamComposerService, WritingSubmissionService, WritingController
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "writing_prompts", schema = "dbo") // ánh xạ tới bảng writing_prompts
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class WritingPrompt { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(unique = true, length = 20) // cấu hình cột, tối đa 20 ký tự, không trùng
    private String code; // mã

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "source_id") // khoá ngoại source_id
    private ExamSource source; // nguồn

    @Column(name = "question_no", nullable = false) // cột question_no, bắt buộc
    private int no; // số

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "prompt_ko", nullable = false, length = 4000) // cột prompt_ko, bắt buộc, tối đa 4000 ký tự
    private String promptKo; // tiếng Hàn đề bài

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "keys_1", length = 1000) // cột keys_1, tối đa 1000 ký tự
    private String keys1; // đáp án chấp nhận ô (ㄱ)

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "keys_2", length = 1000) // cột keys_2, tối đa 1000 ký tự
    private String keys2; // đáp án chấp nhận ô (ㄴ)

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "chart_json", length = 2000) // cột chart_json, tối đa 2000 ký tự
    private String chartJson; // dữ liệu biểu đồ (câu 53)

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "chart_image", length = 255) // cột chart_image, tối đa 255 ký tự
    private String chartImage; // ảnh biểu đồ

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "model_answer", nullable = false, length = 4000) // cột model_answer, bắt buộc, tối đa 4000 ký tự
    private String modelAnswer; // bài mẫu

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "rubric_note", length = 2000) // cột rubric_note, tối đa 2000 ký tự
    private String rubricNote; // ghi chú tiêu chí chấm

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private QuestionStatus status = QuestionStatus.ACTIVE; // trạng thái (mặc định QuestionStatus.ACTIVE)

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    // ===== MÃ DẠNG CÂU VIẾT =====
    public String typeCode() {
        return "II-V" + (no - 50); // vd câu 53 -> "II-V3"
    }
}
