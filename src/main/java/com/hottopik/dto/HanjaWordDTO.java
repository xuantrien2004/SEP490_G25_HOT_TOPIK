package com.hottopik.dto; // gói com.hottopik.dto

import lombok.*; // các class trong gói lombok

// ===== HanjaWordDTO: 1 TỪ VỰNG THUỘC GỐC HÁN =====
// Dùng ở HanjaServiceImpl, ContentHanjaController
@Data // Lombok tạo getter / setter / toString / equals
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class HanjaWordDTO { // class DTO
    private Long vocabularyId; // id từ vựng
    private String hanjaWord;     // Chữ Hán (e.g. 學校, 大學)
    private String word;          // Tiếng Hàn (e.g. 학교, 대학)
    private String sinoVi;        // Âm Hán Việt (e.g. học hiệu, đại học)
    private String meaningVi;     // Nghĩa (e.g. trường học, trường đại học)
    private String audioUrl;      // Âm thanh đọc tiếng Hàn
    private String status;        // ACTIVE / DRAFT
}
