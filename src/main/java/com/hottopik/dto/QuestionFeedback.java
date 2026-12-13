package com.hottopik.dto; // gói com.hottopik.dto

// ===== QuestionFeedback: KẾT QUẢ KIỂM TRA 1 CÂU (TRẢ VỀ JSON) =====
// Tạo ở PracticeService, LearnerExamService; trả qua PracticeController, LearnerExamController
public record QuestionFeedback(int answer, boolean correct, String explanation, String script, // đáp án đúng, đúng / sai, giải thích, lời thoại
                               String scriptTranslation, Integer selected) { // bản dịch lời thoại, phương án đã chọn
    public QuestionFeedback(int answer, boolean correct, String explanation, String script, String scriptTranslation) { // constructor không có phương án đã chọn
        this(answer, correct, explanation, script, scriptTranslation, null); // gọi constructor đầy đủ với selected = null
    }
}
