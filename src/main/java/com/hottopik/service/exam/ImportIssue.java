package com.hottopik.service.exam; // Gói service/exam

import com.fasterxml.jackson.annotation.JsonIgnoreProperties; // Bỏ qua trường lạ khi đọc JSON (client gửi lại danh sách lỗi)

// Record ImportIssue: một dòng trong bảng "Kiểm tra lỗi" của bước 3 nhập đề (ExamImportService/ExamImportValidator tạo ra).
@JsonIgnoreProperties(ignoreUnknown = true) // Cho phép JSON có trường thừa
public record ImportIssue(Level level, String sheet, Integer row, String skill, Integer no, String message, // level: lỗi/cảnh báo; sheet, row: vị trí trong Excel; skill, no: kỹ năng và số câu; message: nội dung
                          Integer questionNo) { // questionNo: số câu đã gán (sau khi xử lý)

    public enum Level { ERROR, WARNING } // Mức độ: ERROR chặn lưu, WARNING chỉ cảnh báo

    // Tạo lỗi (ERROR)
    // [Luồng] Gọi từ: ExamImportService.parseJobFile() dòng 2366, ExamImportService.validateManual() dòng 2794, 2805, 2810 …, ExamImportValidator.validateQuestions() dòng 85, 89, 92 …, ExamImportValidator.validateRowContent() dòng 159, 164, 171 …, ExamImportValidator.validateGroups() dòng 219, 225, 234, ExamImportValidator.validateStimulus() dòng 273, 287, 293 … (+6 nơi khác)
    public static ImportIssue error(String sheet, Integer row, String skill, Integer no, String message) {
        return new ImportIssue(Level.ERROR, sheet, row, skill, no, message, null); // questionNo = null
    }

    // Tạo cảnh báo (WARNING)
    // [Luồng] Gọi từ: ExamImportService.validateManual() dòng 2818, 2840, ExamImportValidator.validateRowContent() dòng 180, 189, ExamImportValidator.validateStimulus() dòng 270, 279, 281, ExamImportValidator.warnDuplicateContent() dòng 330, 334, 352 …, ExamImportValidator.checkDuplicateWithExistingSystem() dòng 417, 420, 423 …, ExamImportValidator.validateWriting() dòng 537, 569, 574 … (+1 nơi khác)
    public static ImportIssue warning(String sheet, Integer row, String skill, Integer no, String message) {
        return new ImportIssue(Level.WARNING, sheet, row, skill, no, message, null); // questionNo = null
    }

    // Bản sao có gắn số câu
    // [Luồng] Gọi từ: ExamImportService.validateManual() dòng 2851, 2862, 2872 …
    public ImportIssue forQuestion(Integer questionNo) {
        return new ImportIssue(level, sheet, row, skill, no, message, questionNo); // Giữ nguyên các trường khác
    }

    // Là lỗi chặn?
    // [Luồng] Gọi từ: ContentExamController.sourceDetail() dòng 676, 680, ExamImportService.uploadSkillExcel() dòng 303, 304, ExamImportService.preCheckExcel() dòng 438, 454, 474 …, ExamImportService.confirmImport() dòng 712, 713, 771 …, ExamImportService.applyManualResult() dòng 2905, ExamImportService.activate() dòng 3331 … (+1 nơi khác)
    public boolean isError() {
        return level == Level.ERROR; // So mức độ
    }

    // Nhãn câu hiển thị, VD "Nghe 5", "Đọc 32"
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public String questionLabel() {
        if (no == null) return "—"; // Không có số câu
        if (skill == null) return "Câu " + no; // Không có kỹ năng
        String s = switch (skill) { // Đổi mã kỹ năng sang tiếng Việt
            case "LISTENING" -> "Nghe"; // trường hợp "LISTENING"
            case "READING" -> "Đọc"; // trường hợp "READING"
            case "WRITING" -> "Viết"; // trường hợp "WRITING"
            default -> skill; // các trường hợp khác
        };
        return s + " " + no; // Ghép nhãn
    }
}
