package com.hottopik; // gói gốc của ứng dụng

import org.springframework.boot.SpringApplication; // khởi chạy Spring Boot
import org.springframework.boot.autoconfigure.SpringBootApplication; // annotation cấu hình tự động + quét bean trong com.hottopik
import org.springframework.scheduling.annotation.EnableAsync; // bật @Async (chạy nền, vd chấm AI)
import org.springframework.scheduling.annotation.EnableScheduling; // bật @Scheduled (job hết hạn Premium, đơn hàng...)

// ===== HotTopikApplication: ĐIỂM KHỞI ĐỘNG ỨNG DỤNG =====
@SpringBootApplication // Spring Boot app (quét controller, service, repository, config)
@EnableAsync // cho phép chạy bất đồng bộ
@EnableScheduling // cho phép job định kỳ
public class HotTopikApplication { // class chính

    public static void main(String[] args) { // hàm main (JVM gọi khi chạy app)
        SpringApplication.run(HotTopikApplication.class, args); // khởi động Spring: tạo bean, mở web server, kết nối DB
    }
}