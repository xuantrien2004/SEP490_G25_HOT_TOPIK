package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.*; // các class trong gói lombok

import java.io.Serializable; // cho phép tuần tự hoá
import java.util.Objects; // tiện ích so sánh / null

// ===== HanjaRootWordId: KHOÁ CHÍNH GHÉP CỦA HanjaRootWord =====
@Embeddable // kiểu nhúng vào entity khác
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
public class HanjaRootWordId implements Serializable { // kiểu nhúng, tuần tự hoá được

    @Column(name = "root_id") // cột root_id
    private Integer rootId; // id gốc

    @Column(name = "vocabulary_id") // cột vocabulary_id
    private Long vocabularyId; // id từ vựng

    @Override // ghi đè hàm của lớp cha / interface
    // So sánh 2 khoá (JPA cần equals / hashCode đúng)
    public boolean equals(Object o) { // o = đối tượng khác
        if (this == o) return true; // cùng đối tượng
        if (o == null || getClass() != o.getClass()) return false; // khác kiểu
        HanjaRootWordId that = (HanjaRootWordId) o; // ép kiểu
        return Objects.equals(rootId, that.rootId) && Objects.equals(vocabularyId, that.vocabularyId); // so cả 2 thành phần
    }

    @Override // ghi đè hàm của lớp cha / interface
    public int hashCode() { // mã băm
        return Objects.hash(rootId, vocabularyId); // băm theo 2 thành phần
    }
}
