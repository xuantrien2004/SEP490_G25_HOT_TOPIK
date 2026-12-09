package com.hottopik.dto; // gói com.hottopik.dto

import lombok.*; // các class trong gói lombok

import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu List

// ===== HanjaImportResultDTO: KẾT QUẢ IMPORT HÁN TỰ =====
// Tạo ở HanjaServiceImpl; hiển thị ở ContentHanjaController
@Data // Lombok tạo getter / setter / toString / equals
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class HanjaImportResultDTO { // class DTO
    private boolean success; // import thành công
    private String message; // nội dung thông báo
    private int totalRows;               // Tổng số từ trong file excel
    private int duplicateInFileCount;    // Số từ trùng lặp trong file excel
    private int existingInDbCount;       // Số từ đã tồn tại trong hệ thống
    private int successCount;            // Số từ thêm mới thành công
    private int errorCount;              // Số dòng lỗi định dạng

    @Builder.Default // giá trị mặc định khi dùng builder
    private List<String> duplicateInFileDetails = new ArrayList<>(); // Danh sách từ trùng trong file

    @Builder.Default // giá trị mặc định khi dùng builder
    private List<String> existingInDbDetails = new ArrayList<>();    // Danh sách từ đã có trong hệ thống

    @Builder.Default // giá trị mặc định khi dùng builder
    private List<String> errorDetails = new ArrayList<>();           // Chi tiết các lỗi khác (thiếu trường, v.v.)

    @Builder.Default // giá trị mặc định khi dùng builder
    private List<String> successDetails = new ArrayList<>();         // Danh sách từ đã import thành công
}
