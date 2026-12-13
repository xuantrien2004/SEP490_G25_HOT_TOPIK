package com.hottopik.dto; // gói com.hottopik.dto

import lombok.*; // các class trong gói lombok

import java.time.LocalDateTime; // ngày giờ
import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu List

// ===== HanjaRootDTO: GỐC HÁN TỰ CHO GIAO DIỆN =====
// Dùng ở HanjaServiceImpl, ContentHanjaController, LearnerHanjaController
@Data // Lombok tạo getter / setter / toString / equals
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class HanjaRootDTO { // class DTO
    private Integer id; // id (khoá chính)
    private String hanjaChar;      // Cột chữ Hán (e.g. 學)
    private String sinoVi;         // Âm Hán Việt (e.g. Học)
    private String koReading;      // Tiếng Hàn (âm đọc e.g. 학)
    private String meaningVi;      // Nghĩa gốc (e.g. Học tập, trường học)
    private String audioUrl;       // Âm thanh đọc tiếng Hàn
    private Short sortOrder;       // Thứ tự sắp xếp
    private String status;         // Trạng thái (ACTIVE / DRAFT)
    private LocalDateTime createdAt; // thời điểm tạo
    private LocalDateTime updatedAt; // thời điểm sửa

    @Builder.Default // giá trị mặc định khi dùng builder
    private List<HanjaWordDTO> relatedWords = new ArrayList<>(); // các từ vựng liên quan

    // ===== SỐ TỪ LIÊN QUAN =====
    public int getRelatedWordsCount() { // getter relatedWordsCount
        return relatedWords != null ? relatedWords.size() : 0; // null -> 0
    }
}
