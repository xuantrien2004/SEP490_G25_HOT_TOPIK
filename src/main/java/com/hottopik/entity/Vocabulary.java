package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.*; // các class trong gói lombok
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ

// ===== Vocabulary: BẢNG vocabularies (TỪ VỰNG) =====
// Quản lý ở VocabularyService (Content Manager); hiển thị ở LearnerController (flashcard)
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "vocabularies", schema = "dbo") // ánh xạ tới bảng vocabularies
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class Vocabulary { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "topic_id", nullable = false) // cột topic_id, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Integer topicId = 1; // id chủ đề (mặc định 1)

    @Column(name = "level", nullable = false) // cột level, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Short level = 1; // cấp độ TOPIK (mặc định 1)

    @Column(name = "word", length = 100, nullable = false) // cột word, bắt buộc, tối đa 100 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String word; // từ tiếng Hàn

    @Column(name = "romanization", length = 100) // cột romanization, tối đa 100 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String romanization; // phiên âm

    @Column(name = "pos", length = 30) // cột pos, tối đa 30 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String pos; // từ loại

    @Column(name = "meaning_vi", length = 300, nullable = false) // cột meaning_vi, bắt buộc, tối đa 300 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String meaningVi; // nghĩa tiếng Việt

    @Column(name = "definition_ko", length = 500) // cột definition_ko, tối đa 500 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String definitionKo; // tiếng Hàn định nghĩa

    @Column(name = "hanja", length = 20) // cột hanja, tối đa 20 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String hanja; // Hán tự

    @Column(name = "sino_vi", length = 100) // cột sino_vi, tối đa 100 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String sinoVi; // tiếng Việt Hán Việt

    @Column(name = "audio_url", length = 500) // cột audio_url, tối đa 500 ký tự
    private String audioUrl; // đường dẫn audio

    @Column(name = "topic", length = 100) // cột topic, tối đa 100 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String topic; // chủ đề

    @Column(name = "example_kr", length = 500) // cột example_kr, tối đa 500 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String exampleKr; // tiếng Hàn ví dụ

    @Column(name = "example_vi", length = 500) // cột example_vi, tối đa 500 ký tự
    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    private String exampleVi; // tiếng Việt ví dụ

    @Column(name = "status", length = 10, nullable = false) // cột status, bắt buộc, tối đa 10 ký tự
    @Convert(converter = VocabularyStatusConverter.class) // đổi INACTIVE <-> HIDDEN khi ghi / đọc DB
    @Builder.Default // giá trị mặc định khi dùng builder
    private String status = "ACTIVE"; // trạng thái (mặc định "ACTIVE")

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa
}
