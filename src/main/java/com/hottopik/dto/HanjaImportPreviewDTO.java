package com.hottopik.dto; // gói com.hottopik.dto

import lombok.*; // các class trong gói lombok

import java.io.Serializable; // cho phép tuần tự hoá
import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu List

// ===== HanjaImportPreviewDTO: KẾT QUẢ XEM TRƯỚC FILE IMPORT HÁN TỰ =====
// Tạo ở HanjaServiceImpl; hiển thị ở ContentHanjaController trước khi xác nhận import
@Data // Lombok tạo getter / setter / toString / equals
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class HanjaImportPreviewDTO implements Serializable { // class DTO
    private boolean success; // đọc file thành công
    private String message; // nội dung thông báo
    private int totalRows; // tổng số dòng
    private int validCount; // số dòng hợp lệ
    private int duplicateInFileCount; // số dòng trùng trong file
    private int existingInDbCount; // số dòng đã có trong DB
    private int errorCount; // số lượng lỗi

    @Builder.Default // giá trị mặc định khi dùng builder
    private List<ValidRowDetail> validRows = new ArrayList<>(); // các dòng hợp lệ

    @Builder.Default // giá trị mặc định khi dùng builder
    private List<DuplicateInFileDetail> duplicateInFileRows = new ArrayList<>(); // các dòng trùng trong file

    @Builder.Default // giá trị mặc định khi dùng builder
    private List<ExistingInDbDetail> existingInDbRows = new ArrayList<>(); // các dòng đã có trong DB

    @Builder.Default // giá trị mặc định khi dùng builder
    private List<ErrorRowDetail> errorRows = new ArrayList<>(); // các dòng lỗi

    @Data // Lombok tạo getter / setter / toString / equals
    @NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
    @AllArgsConstructor // Lombok tạo constructor đủ tham số
    @Builder // Lombok tạo builder (X.builder()...build())
    // ===== 1 DÒNG HỢP LỆ =====
    public static class ValidRowDetail implements Serializable { // class con
        private int rowIndex; // số dòng trong file
        private String hanjaChar; // ký tự Hán tự
        private String sinoVi; // tiếng Việt Hán Việt
        private String koReading; // đọc tiếng Hàn
        private String audioUrl; // đường dẫn audio
        private int relatedWordsCount; // số từ liên quan
        private HanjaRootDTO rootDto; // dữ liệu gốc Hán sẽ tạo
    }

    @Data // Lombok tạo getter / setter / toString / equals
    @NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
    @AllArgsConstructor // Lombok tạo constructor đủ tham số
    @Builder // Lombok tạo builder (X.builder()...build())
    // ===== 1 DÒNG TRÙNG TRONG FILE =====
    public static class DuplicateInFileDetail implements Serializable { // class con
        private int rowIndex; // số dòng
        private String hanjaChar; // ký tự Hán tự
        private String sinoVi; // tiếng Việt Hán Việt
        private String koReading; // đọc tiếng Hàn
        private int originalRowIndex; // dòng gốc bị trùng
        private String originalSinoVi; // tiếng Việt Hán Việt gốc
        private String originalKoReading; // đọc tiếng Hàn gốc
    }

    @Data // Lombok tạo getter / setter / toString / equals
    @NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
    @AllArgsConstructor // Lombok tạo constructor đủ tham số
    @Builder // Lombok tạo builder (X.builder()...build())
    // ===== 1 DÒNG ĐÃ CÓ TRONG DB =====
    public static class ExistingInDbDetail implements Serializable { // class con
        private int rowIndex; // số dòng
        // Dữ liệu từ file Excel
        private String fileHanjaChar; // ký tự Hán tự tệp
        private String fileSinoVi; // tiếng Việt Hán Việt tệp
        private String fileKoReading; // đọc tiếng Hàn tệp

        // Dữ liệu nguồn trong hệ thống CSDL để đối chiếu
        private Integer dbId; // id trong DB
        private String dbHanjaChar; // chữ Hán trong DB
        private String dbSinoVi; // âm Hán Việt trong DB
        private String dbKoReading; // âm Hàn trong DB
        private String dbMeaningVi; // nghĩa trong DB
        private String dbStatus; // trạng thái trong DB
        private int dbRelatedWordsCount; // số từ liên quan trong DB
        private String dbCreatedAt; // ngày tạo trong DB
    }

    @Data // Lombok tạo getter / setter / toString / equals
    @NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
    @AllArgsConstructor // Lombok tạo constructor đủ tham số
    @Builder // Lombok tạo builder (X.builder()...build())
    // ===== 1 DÒNG LỖI =====
    public static class ErrorRowDetail implements Serializable { // class con
        private int rowIndex; // số dòng
        private String hanjaChar; // ký tự Hán tự
        private String sinoVi; // tiếng Việt Hán Việt
        private String koReading; // đọc tiếng Hàn
        private String errorMessage; // nội dung lỗi
    }
}
