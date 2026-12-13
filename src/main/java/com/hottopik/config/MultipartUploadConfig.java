package com.hottopik.config; // gói cấu hình

import jakarta.servlet.MultipartConfigElement; // cấu hình multipart
import org.springframework.beans.factory.annotation.Value; // đọc giá trị cấu hình
import org.springframework.boot.web.servlet.MultipartConfigFactory; // tạo cấu hình multipart
import org.springframework.context.annotation.Bean; // khai báo bean
import org.springframework.context.annotation.Configuration; // class cấu hình
import org.springframework.util.unit.DataSize; // đơn vị dung lượng

import java.io.IOException; // lỗi tạo thư mục
import java.nio.file.Files; // thao tác file
import java.nio.file.Path; // đường dẫn
import java.nio.file.Paths; // tạo đường dẫn

// ===== MultipartUploadConfig: CẤU HÌNH UPLOAD FILE =====
// Áp dụng cho mọi form upload (import Excel đề thi, từ vựng, ảnh, audio...)
// Cấu hình thư mục đệm tạm thời cho multipart upload trên ổ đĩa dự án (thay vì ổ C hệ thống).
// Tránh lỗi 'Failed to parse multipart servlet request' khi ổ đĩa hệ thống đầy hoặc thư mục temp bị xóa.
@Configuration // class cấu hình
public class MultipartUploadConfig { // khai báo class

    @Value("${hottopik.storage.dir:./data/storage}") // thư mục lưu trữ (application.properties, mặc định ./data/storage)
    private String storageDir; // đường dẫn lưu trữ

    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Bean // bean
    public MultipartConfigElement multipartConfigElement() throws IOException { // Spring dùng bean này cho mọi request multipart
        Path tempPath = Paths.get(storageDir, "temp").toAbsolutePath().normalize(); // thư mục temp trong thư mục lưu trữ
        Files.createDirectories(tempPath); // tạo nếu chưa có

        MultipartConfigFactory factory = new MultipartConfigFactory(); // bộ tạo cấu hình
        factory.setLocation(tempPath.toString()); // thư mục đệm
        factory.setMaxFileSize(DataSize.ofMegabytes(300)); // tối đa 300MB / file
        factory.setMaxRequestSize(DataSize.ofMegabytes(400)); // tối đa 400MB / request
        factory.setFileSizeThreshold(DataSize.ofMegabytes(2)); // file > 2MB ghi ra đĩa
        return factory.createMultipartConfig(); // tạo cấu hình
    }
}
