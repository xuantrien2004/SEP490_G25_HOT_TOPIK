package com.hottopik.service.exam; // Gói service/exam

import com.fasterxml.jackson.annotation.JsonIgnoreProperties; // Bỏ qua trường lạ khi đọc JSON (client gửi lại danh sách lỗi)

// Record ImportIssue: một dòng trong bảng "Kiểm tra lỗi" của bước 3 nhập đề (ExamImportService/ExamImportValidator tạo ra).
@JsonIgnoreProperties(ignoreUnknown = true) // Cho phép JSON có trường thừa
public record ImportIssue(Level level, String sheet, Integer row, String skill, Integer no, String message, // level: lỗi/cảnh báo; sheet, row: vị trí trong Excel; skill, no: kỹ năng và số câu; message: nội dung
                          Integer questionNo) { // questionNo: số câu đã gán (sau khi xử lý)

    public enum Level { ERROR, WARNING } // Mức độ: ERROR chặn lưu, WARNING chỉ cảnh báo

    // Tạo lỗi (ERROR)
    public static ImportIssue error(String sheet, Integer row, String skill, Integer no, String message) {
        return new ImportIssue(Level.ERROR, sheet, row, skill, no, message, null); // questionNo = null
    }

    // Tạo cảnh báo (WARNING)
    public static ImportIssue warning(String sheet, Integer row, String skill, Integer no, String message) {
        return new ImportIssue(Level.WARNING, sheet, row, skill, no, message, null); // questionNo = null
    }

    // Bản sao có gắn số câu
    public ImportIssue forQuestion(Integer questionNo) {
        return new ImportIssue(level, sheet, row, skill, no, message, questionNo); // Giữ nguyên các trường khác
    }

    // Là lỗi chặn?
    public boolean isError() {
        return level == Level.ERROR; // So mức độ
    }

    // Nhãn câu hiển thị, VD "Nghe 5", "Đọc 32"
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
