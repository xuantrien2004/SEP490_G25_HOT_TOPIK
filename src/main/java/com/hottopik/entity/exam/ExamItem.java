package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter

// Một ô câu trong đề: (phần, số câu) → câu hỏi trong ngân hàng. Khoá khi đề đã phát hành.
// ===== ExamItem: BẢNG exam_items (1 CÂU TRẮC NGHIỆM TRONG ĐỀ) =====
// Tạo ở ExamComposerService khi soạn đề
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "exam_items", schema = "dbo", // ánh xạ tới bảng exam_items
        uniqueConstraints = @UniqueConstraint(name = "uq_exam_item_slot", columnNames = {"exam_id", "section", "item_no"})) // (đề, phần, số câu) không trùng
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class ExamItem { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "exam_id") // khoá ngoại exam_id
    private Exam exam; // đề thi

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Skill section; // phần

    @Column(name = "item_no", nullable = false) // cột item_no, bắt buộc
    private int no; // số

    @Column(name = "type_code", nullable = false, length = 10) // cột type_code, bắt buộc, tối đa 10 ký tự
    private String typeCode; // mã loại

    @ManyToOne(fetch = FetchType.LAZY, optional = false) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới), bắt buộc
    @JoinColumn(name = "question_id") // khoá ngoại question_id
    private Question question; // câu hỏi

    // ===== CONSTRUCTOR =====
    public ExamItem(Exam exam, Skill section, int no, String typeCode, Question question) { // đề, phần (Nghe / Đọc), số câu, dạng câu, câu hỏi
        this.exam = exam; // gán exam
        this.section = section; // gán section
        this.no = no; // gán no
        this.typeCode = typeCode; // gán typeCode
        this.question = question; // gán question
    }
}
