package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu List

// Phần dẫn (đoạn nghe / đoạn văn / ảnh) của một hoặc nhiều câu.
// Câu 1 câu/bài cũng có group riêng kích thước 1, nhờ vậy soạn đề luôn lấy trọn group.
// ===== QuestionGroup: BẢNG question_groups (NHÓM CÂU CHUNG ĐOẠN VĂN / ĐOẠN NGHE) =====
// Dùng ở QuestionBankService, ExamImportService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "question_groups", schema = "dbo") // ánh xạ tới bảng question_groups
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class QuestionGroup { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "source_id") // khoá ngoại source_id
    private ExamSource source; // nguồn

    @Column(name = "group_key", length = 50) // cột group_key, tối đa 50 ký tự
    private String groupKey; // khoá nhóm

    @Column(name = "type_code", nullable = false, length = 10) // cột type_code, bắt buộc, tối đa 10 ký tự
    private String typeCode; // mã loại

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Skill skill; // kỹ năng

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "script_ko", length = 4000) // cột script_ko, tối đa 4000 ký tự
    private String scriptKo; // tiếng Hàn lời thoại

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "script_vi", length = 4000) // cột script_vi, tối đa 4000 ký tự
    private String scriptVi; // tiếng Việt lời thoại

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "passage_ko", length = 4000) // cột passage_ko, tối đa 4000 ký tự
    private String passageKo; // tiếng Hàn đoạn văn

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "audio_file", length = 255) // cột audio_file, tối đa 255 ký tự
    private String audioFile; // tệp âm thanh

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "image_file", length = 255) // cột image_file, tối đa 255 ký tự
    private String imageFile; // tệp ảnh

    @Column(nullable = false) // cấu hình cột, bắt buộc
    private int size; // kích thước

    @OneToMany(mappedBy = "group") // quan hệ một-nhiều, phía ngược của trường group
    @OrderBy("originalNo ASC") // sắp câu theo số câu gốc
    private List<Question> questions = new ArrayList<>(); // câu hỏi (mặc định new ArrayList<>())
}
