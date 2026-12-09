package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.Skill; // Enum kỹ năng

import java.util.ArrayList; // Danh sách động
import java.util.List; // List

// Lớp ParsedWorkbook: dữ liệu đã đọc từ file Excel nhập đề (hoặc từ form nhập tay) trước khi kiểm tra và lưu.
// ExamWorkbookParser tạo ra; ExamImportValidator kiểm tra; ExamImportService lưu.
public class ParsedWorkbook {

    public static final String SHEET_QUESTIONS = "QUESTIONS"; // Tên sheet câu Nghe/Đọc
    public static final String SHEET_WRITING = "WRITING"; // Tên sheet câu Viết

    // Một dòng câu Nghe/Đọc trong sheet QUESTIONS
    public static class QuestionRow {
        public int row; // Số dòng Excel
        public Integer no; // Số câu
        public String noRaw; // Số câu dạng thô (để báo lỗi)
        public Skill skill; // Kỹ năng
        public String skillRaw; // Kỹ năng thô
        public String typeCode; // Mã dạng
        public String groupId; // Mã nhóm (các câu dùng chung ngữ liệu)
        public String audioFile; // Tên file nghe
        public String scriptKo; // Phụ đề tiếng Hàn
        public String passageKo; // Đoạn văn tiếng Hàn
        public String imageFile; // Tên file ảnh
        public String promptKo; // Câu hỏi
        public String[] options = new String[4]; // 4 lựa chọn
        public String answerRaw; // Đáp án thô
        public Integer answer; // Đáp án 1-4
        public String explanationVi; // Giải thích tiếng Việt
        public String causeHint; // Gợi ý nguyên nhân sai
        public String vocabIds; // Id từ vựng liên quan
        public String grammarIds; // Id ngữ pháp liên quan
        public String purpose; // Mục đích câu (luyện tập / kiểm tra trình độ)

        // Gán sau khi kiểm tra: mã dạng tra theo (track, kỹ năng, số câu).
        public String resolvedType;
    }

    // Một dòng câu Viết trong sheet WRITING
    public static class WritingRow {
        public int row; // Số dòng Excel
        public Integer no; // Số câu (51-54)
        public String noRaw; // Số câu thô
        public String typeCode; // Mã dạng
        public String promptKo; // Đề bài
        public String passageKo; // Đoạn văn
        public String keys1; // Đáp án chỗ trống ㉠
        public String keys2; // Đáp án chỗ trống ㉡
        public String chartJson; // Dữ liệu biểu đồ JSON
        public String modelAnswer; // Bài mẫu
        public String rubricNote; // Ghi chú chấm
    }

    // Lớp ManualAsk: một câu trong bài nhập tay (chọn khuôn, tài nguyên dùng chung, rồi một hoặc nhiều câu).
    public static class ManualAsk {
        public String promptKo; // Câu hỏi
        public String[] options = new String[4]; // 4 lựa chọn
        // Tên file ảnh cho từng phương án (tương ứng với options[0..3]).
        public String[] optImgs = new String[4];
        public String answerRaw; // Đáp án thô
        public Integer answer; // Đáp án 1-4
        public String explanationVi; // Giải thích
        public String keys1; // Đáp án ㉠
        public String keys2; // Đáp án ㉡
        public String modelAnswer; // Bài mẫu
        public String rubricNote; // Ghi chú chấm
        public String chart; // Biểu đồ
        // Số câu trên đề, trong phần Nghe, Đọc hoặc Viết.
        public Integer no;
    }

    // Một thẻ bài nhập tay: tài nguyên dùng chung + danh sách câu
    public static class ManualCard {
        public String id; // Id thẻ phía client
        public String templateCode; // Mã khuôn
        // Dạng câu đang chọn, ví dụ I-N8.
        public String typeCode;
        public String audioFile; // File nghe dùng chung
        public String imageFile; // Ảnh dùng chung
        public String passageKo; // Đoạn văn dùng chung
        public String scriptKo; // Phụ đề tiếng Hàn
        public String scriptVi; // Phụ đề tiếng Việt
        public final List<ManualAsk> asks = new ArrayList<>(); // Các câu trong bài
    }

    public final List<QuestionRow> questions = new ArrayList<>(); // Các câu Nghe/Đọc đã đọc
    public final List<WritingRow> writings = new ArrayList<>(); // Các câu Viết đã đọc
    public final List<ManualCard> manualCards = new ArrayList<>(); // Các thẻ nhập tay
    public final List<ImportIssue> issues = new ArrayList<>(); // Lỗi/cảnh báo phát hiện
    public boolean hasWritingSheet; // File có sheet WRITING không
}
