package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ
import java.util.List; // kiểu List

// ===== Question: BẢNG questions (NGÂN HÀNG CÂU HỎI TRẮC NGHIỆM) =====
// Quản lý ở QuestionBankService; dùng ở ExamComposerService, PracticeService, PlacementService...
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "questions", schema = "dbo", indexes = { // ánh xạ tới bảng questions
        @Index(name = "ix_questions_type", columnList = "type_code,status,purpose"), // chỉ mục trên cột type_code,status,purpose
        @Index(name = "ix_questions_hash", columnList = "content_hash") // chỉ mục trên cột content_hash
}) // kết thúc chỉ mục
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class Question { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    // Mã nghiệp vụ E0001…, gán ngay sau khi có id.
    @Column(unique = true, length = 20) // cấu hình cột, tối đa 20 ký tự, không trùng
    private String code; // mã

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "source_id") // khoá ngoại source_id
    private ExamSource source; // nguồn

    @Column(name = "type_code", nullable = false, length = 10) // cột type_code, bắt buộc, tối đa 10 ký tự
    private String typeCode; // mã loại

    // Mã khuôn nội bộ, ví dụ TPL2-LIS-06. Dài hơn cột type_code nên để riêng.
    @Column(name = "template_code", length = 20) // cột template_code, tối đa 20 ký tự
    private String templateCode; // mã mẫu

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Track track; // track

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Skill skill; // kỹ năng

    @Column(name = "original_no", nullable = false) // cột original_no, bắt buộc
    private int originalNo; // số gốc

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "group_id") // khoá ngoại group_id
    private QuestionGroup group; // nhóm

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "prompt_ko", nullable = false, length = 2000) // cột prompt_ko, bắt buộc, tối đa 2000 ký tự
    private String promptKo; // tiếng Hàn đề bài

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "option_1", nullable = false, length = 1000) // cột option_1, bắt buộc, tối đa 1000 ký tự
    private String option1; // phương án 1

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "option_2", nullable = false, length = 1000) // cột option_2, bắt buộc, tối đa 1000 ký tự
    private String option2; // phương án 2

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "option_3", nullable = false, length = 1000) // cột option_3, bắt buộc, tối đa 1000 ký tự
    private String option3; // phương án 3

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "option_4", nullable = false, length = 1000) // cột option_4, bắt buộc, tối đa 1000 ký tự
    private String option4; // phương án 4

    @Column(name = "answer_index", nullable = false) // cột answer_index, bắt buộc
    private int answerIndex; // chỉ số đáp án đúng

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "explanation_vi", length = 4000) // cột explanation_vi, tối đa 4000 ký tự
    private String explanationVi; // tiếng Việt giải thích

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 12) // cấu hình cột, bắt buộc, tối đa 12 ký tự
    private QuestionPurpose purpose = QuestionPurpose.EXAM; // mục đích (mặc định QuestionPurpose.EXAM)

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private QuestionStatus status = QuestionStatus.ACTIVE; // trạng thái (mặc định QuestionStatus.ACTIVE)

    @Column(name = "cause_hint", length = 5) // cột cause_hint, tối đa 5 ký tự
    private String causeHint; // gợi ý nguyên nhân sai

    @Column(name = "vocab_ids", length = 500) // cột vocab_ids, tối đa 500 ký tự
    private String vocabIds; // id từ vựng liên quan

    @Column(name = "grammar_ids", length = 500) // cột grammar_ids, tối đa 500 ký tự
    private String grammarIds; // các id ngữ pháp

    @Column(name = "stats_attempts", nullable = false) // cột stats_attempts, bắt buộc
    private int statsAttempts; // số lượt làm (thống kê)

    @Column(name = "stats_correct", nullable = false) // cột stats_correct, bắt buộc
    private int statsCorrect; // số lượt đúng (thống kê)

    @Column(name = "content_hash", length = 64) // cột content_hash, tối đa 64 ký tự
    private String contentHash; // băm nội dung

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "hidden_reason", length = 500) // cột hidden_reason, tối đa 500 ký tự
    private String hiddenReason; // lý do ẩn

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa

    // ===== 4 PHƯƠNG ÁN DẠNG DANH SÁCH =====
    public List<String> options() {
        return List.of(text(option1), text(option2), text(option3), text(option4)); // null -> "" → Question.text() dòng 131
    }

    // Hàm phụ: null -> ""
    private static String text(String value) {
        return value == null ? "" : value; // đổi
    }

    // Tỉ lệ đúng (%), null khi chưa có lượt làm.
    // ===== TỈ LỆ LÀM ĐÚNG (%) =====
    public Integer correctRate() {
        if (statsAttempts <= 0) return null; // chưa ai làm -> null
        return Math.round(statsCorrect * 100f / statsAttempts); // đúng / tổng x 100
    }

    // Dễ ≥ 75%, Vừa 45–74%, Khó < 45% (BRD 10.2).
    // ===== ĐỘ KHÓ THEO TỈ LỆ ĐÚNG =====
    public String difficulty() {
        Integer r = correctRate(); // tỉ lệ đúng → Question.correctRate() dòng 137
        if (r == null) return "NONE"; // chưa có dữ liệu
        if (r >= 75) return "EASY"; // >= 75% dễ
        if (r >= 45) return "MEDIUM"; // >= 45% trung bình
        return "HARD"; // còn lại khó
    }

    // ===== TỈ LỆ BẤT THƯỜNG? (< 20% HOẶC > 95%) =====
    public boolean isAbnormal() { // getter abnormal
        Integer r = correctRate(); // tỉ lệ đúng → Question.correctRate() dòng 137
        return r != null && (r < 20 || r > 95); // bất thường thì cảnh báo xem lại câu
    }
}
