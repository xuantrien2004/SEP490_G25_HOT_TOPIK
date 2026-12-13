package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.QuestionTemplate; // Entity khuôn câu hỏi
import com.hottopik.entity.exam.TemplateStatus; // Enum trạng thái khuôn
import com.hottopik.repository.exam.QuestionTemplateRepository; // Repository khuôn
import org.springframework.boot.ApplicationArguments; // Tham số khởi động
import org.springframework.boot.ApplicationRunner; // Chạy khi ứng dụng khởi động xong
import org.springframework.core.annotation.Order; // Thứ tự chạy
import org.springframework.stereotype.Component; // Spring Bean
import org.springframework.transaction.annotation.Transactional; // Transaction

// Lớp QuestionTemplateSeeder: seed khuôn hệ thống từ QuestionTemplateCatalog. Chạy lại không tạo trùng và không đè bản admin đã sửa.
@Component // Spring Bean
@Order(10) // Chạy trước QuestionTypeSeeder
public class QuestionTemplateSeeder implements ApplicationRunner { // Spring gọi run() khi khởi động

    private final QuestionTemplateRepository templates; // Repository khuôn

    // Constructor: Spring tiêm repository
    // [Luồng] Constructor: Spring tự tạo bean QuestionTemplateSeeder và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public QuestionTemplateSeeder(QuestionTemplateRepository templates) {
        this.templates = templates; // Gán
    }

    // ===== CHẠY KHI KHỞI ĐỘNG =====
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Override
    @Transactional // chạy trong giao dịch DB
    public void run(ApplicationArguments args) { // 1 transaction
        for (QuestionTemplateCatalog.Seed seed : QuestionTemplateCatalog.all()) { // Duyệt khuôn định nghĩa trong code → QuestionTemplateCatalog.all() dòng 133
            QuestionTemplate row = templates.findByCode(seed.code()).orElse(null); // Tìm khuôn đã có theo mã → QuestionTemplateRepository.findByCode() dòng 16
            if (row != null && row.isCustomized()) continue; // Đã bị sửa tay -> giữ nguyên
            if (row == null) { // Chưa có -> tạo mới
                row = new QuestionTemplate(); // Entity mới
                row.setCode(seed.code()); // Mã khuôn
                row.setCreatedBy("Hệ thống"); // Người tạo
                row.setSystemOwned(true); // Khuôn hệ thống
                row.setCustomized(false); // Chưa sửa tay
                row.setVersion(1); // Phiên bản 1
            }
            apply(row, seed); // Hàm phụ apply(): chép cấu hình từ seed vào entity → QuestionTemplateSeeder.apply() dòng 49
            row.setUpdatedBy("Hệ thống"); // Người cập nhật
            templates.save(row); // Lưu DB
        }
    }

    // Hàm phụ: chép toàn bộ cấu hình khuôn (dạng hiển thị, tài nguyên, số lựa chọn, cách chấm...) từ seed vào entity
    // [Luồng] Gọi từ: QuestionTemplateSeeder.run() dòng 41
    static void apply(QuestionTemplate row, QuestionTemplateCatalog.Seed seed) {
        row.setName(seed.name()); // Tên
        row.setDescription(seed.description()); // Mô tả
        row.setTrack(seed.track()); // TOPIK I/II
        row.setSkill(seed.skill()); // Kỹ năng
        row.setZoneMin(seed.zoneMin()); // Vị trí nhỏ nhất
        row.setZoneMax(seed.zoneMax()); // Vị trí lớn nhất
        row.setTags(seed.tags()); // Thẻ
        row.setDisplayMode(seed.displayMode()); // Cách hiển thị
        row.setAnswerType(seed.answerType()); // Kiểu đáp án
        row.setPromptRequired(true); // Bắt buộc đề bài
        row.setAudioScope(seed.audioScope()); // Phạm vi file nghe (câu/nhóm/không)
        row.setAudioRequired(seed.audioRequired()); // Bắt buộc file nghe?
        row.setImageScope(seed.imageScope()); // Phạm vi ảnh
        row.setImageRequired(seed.imageRequired()); // Bắt buộc ảnh?
        row.setPassageScope(seed.passageScope()); // Phạm vi đoạn văn
        row.setPassageRequired(seed.passageRequired()); // Bắt buộc đoạn văn?
        row.setScriptScope(seed.scriptScope()); // Phạm vi phụ đề
        row.setOptionCount(seed.optionCount()); // Số lựa chọn
        row.setChildMin(seed.childMin()); // Số câu con tối thiểu
        row.setChildMax(seed.childMax()); // Số câu con tối đa
        row.setGrading(seed.grading()); // Cách chấm
        row.setDefaultPoints(null); // Không ghi đè điểm
        row.setMinChars(seed.minChars()); // Số chữ tối thiểu (Viết)
        row.setMaxChars(seed.maxChars()); // Số chữ tối đa (Viết)
        row.setRubric(seed.rubric()); // Tiêu chí chấm
        row.setAllowMiniTest(true); // Cho phép dùng trong đề mini
        row.setAllowPractice(true); // Cho phép dùng trong luyện tập
        row.setAllowRoadmap(true); // Cho phép dùng trong lộ trình
        row.setStatus(TemplateStatus.ACTIVE); // Trạng thái ACTIVE
        row.setSystemOwned(true); // Khuôn hệ thống
    }
}
