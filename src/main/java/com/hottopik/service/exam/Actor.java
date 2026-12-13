package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.dto.UserDTO; // DTO người dùng đăng nhập

// Record Actor: người thực hiện thao tác (tên, vai trò, id), dùng cho nhật ký và kiểm tra quyền trong các service đề thi.
// Controller tạo Actor từ UserDTO trong session (Actor.of(user)) rồi truyền vào service.
public record Actor(String name, String role, Long userId) { // Record: tự sinh constructor, getter name()/role()/userId(), equals, hashCode

    // Constructor phụ không có userId
    // [Luồng] Gọi từ: Actor.of() dòng 21
    public Actor(String name, String role) {
        this(name, role, null); // Gọi constructor chính với userId = null
    }

    public static final String ROLE_CONTENT = "ROLE_CONTENT_MANAGER"; // Mã vai trò Content Manager
    public static final String ROLE_ADMIN = "ROLE_ADMIN"; // Mã vai trò Admin

    // Tạo Actor từ người dùng trong session
    // [Luồng] Gọi từ: ContentExamController.mutate() dòng 149, ContentExamController.sourceDetail() dòng 659, ContentExamController.previewPaper() dòng 788, ContentExamController.preCheckExcel() dòng 886, ContentExamController.confirmImportExcel() dòng 914, ContentExamController.preCheckBulkAudio() dòng 972 … (+4 nơi khác)
    public static Actor of(UserDTO u) {
        return new Actor(u.getFullName(), u.getRole(), u.getId()); // Lấy họ tên, vai trò, id
    }

    // Có phải Content Manager không
    // [Luồng] Gọi từ: ExamComposerService.requireContent() dòng 726, ExamImportService.requireContent() dòng 3791, ProgramRoadmapService.requireContent() dòng 321, QuestionBankService.requireContent() dòng 458, QuestionTemplateService.update() dòng 82
    public boolean isContentManager() {
        return ROLE_CONTENT.equalsIgnoreCase(role); // So vai trò không phân biệt hoa thường
    }

    // Có phải Admin không
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public boolean isAdmin() {
        return ROLE_ADMIN.equalsIgnoreCase(role); // So vai trò
    }
}
