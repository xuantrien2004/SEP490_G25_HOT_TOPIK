package com.hottopik.config;

import jakarta.servlet.MultipartConfigElement;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Cấu hình thư mục đệm tạm thời cho multipart upload trên ổ đĩa dự án (thay vì ổ C hệ thống).
 * Tránh lỗi 'Failed to parse multipart servlet request' khi ổ đĩa hệ thống đầy hoặc thư mục temp bị xóa.
 */
@Configuration
public class MultipartUploadConfig {

    @Value("${hottopik.storage.dir:./data/storage}")
    private String storageDir;

    @Bean
    public MultipartConfigElement multipartConfigElement() throws IOException {
        Path tempPath = Paths.get(storageDir, "temp").toAbsolutePath().normalize();
        Files.createDirectories(tempPath);

        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setLocation(tempPath.toString());
        factory.setMaxFileSize(DataSize.ofMegabytes(300));
        factory.setMaxRequestSize(DataSize.ofMegabytes(400));
        factory.setFileSizeThreshold(DataSize.ofMegabytes(2));
        return factory.createMultipartConfig();
    }
}
