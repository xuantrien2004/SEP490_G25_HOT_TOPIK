package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.Skill; // Enum kỹ năng (LISTENING/READING/WRITING)
import com.hottopik.entity.exam.Track; // Enum TOPIK I/II

// Lớp QuestionPoints: điểm in trên đề chuẩn. TOPIK II nghe và đọc là 2 điểm mỗi câu.
// TOPIK I đổi điểm trong cùng một dạng, nên chỉ ghi mức đề đang dùng.
public final class QuestionPoints { // Lớp tiện ích tĩnh

    // [Luồng] Constructor private: QuestionPoints là lớp tiện ích chỉ có hàm static (gọi thẳng QuestionPoints.tênHàm(...)), không tạo đối tượng
    private QuestionPoints() { // Không cho tạo đối tượng
    }

    // Dòng mô tả điểm tiếng Việt cho 1 dạng câu (hiển thị ở trang làm bài / ngân hàng câu)
    // [Luồng] Gọi từ: ContentExamController.sourceDetail() dòng 740, ContentExamController.fillManualEntry() dòng 2225
    public static String line(QuestionTypeDef type) {
        if (type == null) return ""; // Không có dạng
        return switch (type.code()) { // Theo mã dạng
            case "II-V1", "II-V2" -> "10 điểm · mỗi chỗ trống 5 điểm"; // Câu 51-52
            case "II-V3" -> "30 điểm · bài 200–300 chữ"; // Câu 53
            case "II-V4" -> "50 điểm · bài 600–700 chữ"; // Câu 54
            case "I-N5" -> "Mỗi câu 4 điểm"; // Dạng TOPIK I nghe 4 điểm
            case "I-N6", "I-N7" -> "Mỗi câu 3 điểm"; // Dạng TOPIK I nghe 3 điểm
            default -> { // Còn lại
                if (type.track() == Track.TOPIK_II && type.skill() != Skill.WRITING) yield "Mỗi câu 2 điểm"; // TOPIK II nghe/đọc
                if (type.skill() == Skill.LISTENING) yield "Mỗi câu 3 hoặc 4 điểm trên đề chuẩn"; // TOPIK I nghe
                yield "Mỗi câu 2 hoặc 3 điểm trên đề chuẩn"; // TOPIK I đọc
            }
        };
    }

    // Hậu tố in cạnh hướng dẫn tiếng Hàn, ví dụ 각 2점. Rỗng khi điểm không cố định.
    // [Luồng] Gọi từ: ContentExamController.sourceDetail() dòng 742, ContentExamController.fillManualEntry() dòng 2226
    public static String mark(QuestionTypeDef type) {
        if (type == null) return ""; // Không có dạng
        return switch (type.code()) { // Theo mã dạng
            case "II-V1", "II-V2" -> "10점"; // trường hợp "II-V1", "II-V2"
            case "II-V3" -> "30점"; // trường hợp "II-V3"
            case "II-V4" -> "50점"; // trường hợp "II-V4"
            case "I-N5" -> "각 4점"; // trường hợp "I-N5"
            case "I-N6", "I-N7" -> "각 3점"; // trường hợp "I-N6", "I-N7"
            default -> type.track() == Track.TOPIK_II && type.skill() != Skill.WRITING ? "각 2점" : ""; // TOPIK II nghe/đọc: 2 điểm mỗi câu, còn lại rỗng
        };
    }
}
