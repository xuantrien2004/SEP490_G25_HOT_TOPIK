package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.QuestionTypeEntity; // Entity dạng câu (bảng question_types)
import com.hottopik.repository.exam.QuestionTypeRepository; // Repository dạng câu
import org.springframework.boot.ApplicationArguments; // Tham số khởi động ứng dụng
import org.springframework.boot.ApplicationRunner; // Interface chạy code khi ứng dụng khởi động xong
import org.springframework.core.annotation.Order; // Thứ tự chạy giữa các runner
import org.springframework.stereotype.Component; // Spring Bean
import org.springframework.transaction.annotation.Transactional; // Transaction

// Lớp QuestionTypeSeeder: ghi 42 dạng câu vào bảng question_types để các module khác (lộ trình, cẩm nang) JOIN được.
// Dữ liệu lấy từ QuestionTypeCatalog (định nghĩa trong code); chạy mỗi lần khởi động để DB luôn khớp code.
@Component // Spring Bean
@Order(20) // Chạy sau QuestionTemplateSeeder (Order 10)
public class QuestionTypeSeeder implements ApplicationRunner { // Spring gọi run() khi ứng dụng khởi động xong

    private final QuestionTypeRepository repo; // Repository dạng câu

    // Constructor: Spring tiêm repository
    // [Luồng] Constructor: Spring tự tạo bean QuestionTypeSeeder và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public QuestionTypeSeeder(QuestionTypeRepository repo) {
        this.repo = repo; // Gán
    }

    // ===== CHẠY KHI KHỞI ĐỘNG =====
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Override
    @Transactional // chạy trong giao dịch DB
    public void run(ApplicationArguments args) { // Cả vòng lặp trong 1 transaction
        for (QuestionTypeDef d : QuestionTypeCatalog.all()) { // Duyệt mọi dạng câu trong QuestionTypeCatalog → QuestionTypeCatalog.all() dòng 174
            QuestionTypeEntity e = repo.findById(d.code()).orElseGet(QuestionTypeEntity::new); // Tìm bản ghi có sẵn theo mã, không có thì tạo mới
            e.setCode(d.code()); // Mã dạng (VD I-N1, II-R5)
            e.setTrack(d.track()); // TOPIK I / II
            e.setSkill(d.skill()); // Kỹ năng
            e.setName(d.name()); // Tên dạng
            e.setRanges(d.rangeLabel()); // Nhãn dải số câu → QuestionTypeDef.rangeLabel() dòng 64
            e.setZoneMin(d.zoneMin()); // Vị trí nhỏ nhất
            e.setZoneMax(d.zoneMax()); // Vị trí lớn nhất
            e.setRequiredCount(d.requiredCount()); // Số câu cần cho 1 bài luyện → QuestionTypeDef.requiredCount() dòng 27
            e.setInstructionKo(d.instructionKo()); // Hướng dẫn tiếng Hàn
            e.setSortOrder(d.sortOrder()); // Thứ tự hiển thị
            e.setTemplateCode(QuestionTemplateCatalog.templateCode(d.code())); // Mã khuôn câu tương ứng → QuestionTemplateCatalog.templateCode() dòng 139
            repo.save(e); // Lưu (thêm mới hoặc cập nhật)
        }
    }
}
