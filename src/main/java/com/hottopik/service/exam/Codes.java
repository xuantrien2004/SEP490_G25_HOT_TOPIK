package com.hottopik.service.exam; // Gói service/exam

import java.util.UUID; // Sinh chuỗi ngẫu nhiên duy nhất

// Lớp Codes: tiện ích sinh mã tạm cho câu hỏi / đề viết / đề thi (chỉ dùng trong gói exam)
final class Codes { // final: không cho kế thừa

    // [Luồng] Constructor private: Codes là lớp tiện ích chỉ có hàm static (gọi thẳng Codes.tênHàm(...)), không tạo đối tượng
    private Codes() { // Constructor private: không cho tạo đối tượng (lớp tiện ích tĩnh)
    }

    // ===== MÃ TẠM ===== Mã tạm duy nhất trước khi có id (SQL Server chỉ cho một NULL trong cột UNIQUE);
    // ngay sau khi lưu sẽ được thay bằng mã nghiệp vụ E0001 / W0001 / EX0001.
    // [Luồng] Gọi từ: ExamComposerService.newFullMock() dòng 179, ExamImportService.activate() dòng 3384, 3404, ExamImportService.activateCards() dòng 3453, 3500, PlacementBankSeeder.cloneQuestion() dòng 242, PlacementBankSeeder.synthesize() dòng 290, SamplePaperSeeder.seedPaper() dòng 155 … (+3 nơi khác)
    static String temporary() {
        return "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 19); // "T" + 19 ký tự đầu của UUID bỏ dấu gạch
    }
}
