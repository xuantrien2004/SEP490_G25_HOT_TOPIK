package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.*; // các class trong gói lombok

// ===== HanjaRootWord: BẢNG LIÊN KẾT GỐC HÁN - TỪ VỰNG =====
// Dùng ở HanjaServiceImpl
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "hanja_root_words", schema = "dbo") // ánh xạ tới bảng hanja_root_words
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class HanjaRootWord { // khai báo entity

    @EmbeddedId // khoá chính ghép (rootId + vocabularyId)
    private HanjaRootWordId id; // id (khoá chính)

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @MapsId("rootId") // lấy rootId của khoá ghép từ quan hệ hanjaRoot
    @JoinColumn(name = "root_id") // khoá ngoại root_id
    private HanjaRoot hanjaRoot; // gốc Hán tự

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @MapsId("vocabularyId") // lấy vocabularyId của khoá ghép từ quan hệ vocabulary
    @JoinColumn(name = "vocabulary_id") // khoá ngoại vocabulary_id
    private Vocabulary vocabulary; // từ vựng

    @Column(name = "hanja_word", length = 20, nullable = false) // cột hanja_word, bắt buộc, tối đa 20 ký tự
    private String hanjaWord; // từ Hán tự
}
