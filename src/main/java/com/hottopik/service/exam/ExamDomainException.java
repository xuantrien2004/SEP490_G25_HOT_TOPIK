package com.hottopik.service.exam; // Gói service/exam: nghiệp vụ đề thi, ngân hàng câu hỏi, lộ trình, kiểm tra trình độ

// Lớp ExamDomainException: vi phạm quy tắc nghiệp vụ; thông báo hiển thị thẳng cho người dùng.
// Các service trong gói exam ném lỗi này, controller bắt và hiển thị message (flash message / JSON).
public class ExamDomainException extends RuntimeException { // Kế thừa RuntimeException nên không cần khai báo throws
    // Constructor nhận thông điệp lỗi tiếng Việt
    // [Luồng] Constructor: được gọi khi code tạo đối tượng bằng new ExamDomainException(...)
    public ExamDomainException(String message) {
        super(message); // Truyền thông điệp cho lớp cha
    }
}
