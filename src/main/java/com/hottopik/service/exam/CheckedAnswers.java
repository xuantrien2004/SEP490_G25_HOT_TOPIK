package com.hottopik.service.exam; // Gói service/exam

import com.fasterxml.jackson.core.type.TypeReference; // Kiểu generic cho Jackson đọc Map
import com.fasterxml.jackson.databind.ObjectMapper; // Jackson đọc/ghi JSON
import java.util.*; // Map, LinkedHashMap

// Lớp CheckedAnswers: lựa chọn đã kiểm tra phải được giữ tại server để tải lại hay autosave không đổi đáp án.
// Lưu dạng JSON {"số câu": "lựa chọn"} trong cột của lượt làm bài; dùng bởi LearnerExamService / PracticeService.
public final class CheckedAnswers { // final: lớp tiện ích tĩnh
    private static final ObjectMapper JSON = new ObjectMapper(); // ObjectMapper dùng chung
    private CheckedAnswers() {} // Không cho tạo đối tượng
    // Đọc chuỗi JSON -> Map (rỗng nếu chưa có)
    public static Map<String,String> read(String value) {
        if(value == null || value.isBlank()) return new LinkedHashMap<>(); // Chưa có dữ liệu -> Map rỗng
        try { return JSON.readValue(value, new TypeReference<LinkedHashMap<String,String>>() {}); } // Parse JSON giữ thứ tự
        catch(Exception ex) { throw new IllegalStateException("Không đọc được lựa chọn đã lưu.",ex); } // JSON lỗi -> báo lỗi
    }
    // Ghi Map -> chuỗi JSON để lưu DB
    public static String write(Map<?,?> value) {
        try { return JSON.writeValueAsString(value); } // Chuyển thành JSON
        catch(Exception ex) { throw new IllegalStateException(ex); } // Lỗi ghi -> báo lỗi
    }
}
