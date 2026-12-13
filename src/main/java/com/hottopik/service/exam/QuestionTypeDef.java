package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.Skill; // Enum kỹ năng
import com.hottopik.entity.exam.Track; // Enum TOPIK I/II

import java.util.List; // List

// Record QuestionTypeDef: một dạng câu trong đề thật (BRD 11.3). Định nghĩa trong QuestionTypeCatalog.
// blocks: mỗi block là một nhóm số câu dùng chung một đoạn nghe/đoạn văn.
// Dạng 1 câu/bài có mọi block kích thước 1.
public record QuestionTypeDef(
        String code, // Mã dạng (VD I-N1)
        Track track, // TOPIK I/II
        Skill skill, // Kỹ năng
        String name, // Tên dạng
        int zoneMin, // Vị trí nhỏ nhất
        int zoneMax, // Vị trí lớn nhất
        String instructionKo, // Hướng dẫn tiếng Hàn in trên đề
        List<List<Integer>> blocks, // Các block số câu
        boolean passageRequired, // Bắt buộc đoạn văn?
        boolean imageRequired, // Bắt buộc ảnh?
        int sortOrder // Thứ tự hiển thị
) {

    // Số câu cần cho 1 bài luyện: blocks quy định các cụm dùng chung ngữ liệu; số câu bài luyện là tổng số vị trí trong các cụm, không phải kích thước kho.
    // [Luồng] Gọi từ: ExamComposerService.frame() dòng 267, ExamComposerService.TypeRow.required() dòng 52, ExamComposerService.TypeRow.isComplete() dòng 56, ExamImportValidator.validateStructure() dòng 523, ExamTemplateBuilder.buildSkillTemplate() dòng 223, ExamTemplateBuilder.buildFullTemplate() dòng 312 … (+3 nơi khác)
    public int requiredCount() {
        return blocks.stream().mapToInt(List::size).sum(); // Cộng kích thước các block
    }

    // Hướng dẫn tiếng Hàn cho học viên (bỏ phần "[1~4]" chỉ số câu)
    // [Luồng] Gọi từ: PracticeController.playPractice() dòng 450, 485
    public String learnerInstructionKo() {
        return instructionKo == null ? null // Null -> null
                : instructionKo.replaceAll("\\[\\s*\\d+\\s*[~–-]\\s*\\d+\\s*\\]\\s*", "").trim(); // Regex xóa "[a~b]"
    }

    // Dạng có block nhiều câu (dùng chung ngữ liệu)?
    // [Luồng] Gọi từ: QuestionTypeDef.groupLabel() dòng 94, ExamImportService.groupQuestionsIntoCards() dòng 1313, ExamImportService.saveCard() dòng 2594, ExamWorkbookParser.propagateSharedResources() dòng 521, PlacementRules.singleQuestion() dòng 74
    public boolean isGrouped() {
        return blocks.stream().anyMatch(b -> b.size() > 1); // Có block > 1 câu
    }

    // Là dạng Viết?
    // [Luồng] Gọi từ: ExamComposerService.typeOf() dòng 716, PlacementRules.singleQuestion() dòng 74, PracticeController.preparePractice() dòng 190, 245, PracticeController.startPractice() dòng 300, 336, PracticeService.start() dòng 177
    public boolean isWriting() {
        return skill == Skill.WRITING; // So kỹ năng
    }

    // Tất cả số câu của dạng (đã sắp xếp)
    // [Luồng] Gọi từ: QuestionTypeDef.rangeLabel() dòng 65, ExamComposerService.clearType() dòng 451, ExamImportValidator.validateStructure() dòng 519, MiniTestSelector.compact() dòng 39, PlacementBankSeeder.synthesize() dòng 278, PracticeController.preparePractice() dòng 190, 192, 247 … (+2 nơi khác)
    public List<Integer> numbers() {
        return blocks.stream().flatMap(List::stream).sorted().toList(); // Gộp các block rồi sắp
    }

    // Block chứa số câu no
    // [Luồng] Gọi từ: ExamComposerService.candidates() dòng 366, ExamComposerService.clearBlock() dòng 462, ExamComposerService.assignBlock() dòng 474, ExamImportService.groupQuestionsIntoCards() dòng 1293, ExamImportService.buildAudioMapFromMediaAssets() dòng 1539, ExamImportService.preCheckBulkAudio() dòng 1790 … (+5 nơi khác)
    public List<Integer> blockOf(int no) {
        return blocks.stream().filter(b -> b.contains(no)).findFirst().orElse(List.of()); // Tìm block chứa no, không có -> rỗng
    }

    // Nhãn dải số câu, VD "1–4, 7"
    // [Luồng] Gọi từ: ExamImportValidator.validateStructure() dòng 524, ExamTemplateBuilder.buildSkillTemplate() dòng 221, ExamTemplateBuilder.buildFullTemplate() dòng 310, ProgressService.buildTypeStats() dòng 301, QuestionTypeSeeder.run() dòng 36
    public String rangeLabel() {
        List<Integer> nums = numbers(); // Số câu đã sắp → QuestionTypeDef.numbers() dòng 52
        StringBuilder sb = new StringBuilder(); // Bộ dựng chuỗi
        int start = nums.get(0); // Đầu dải
        int prev = start; // Cuối dải hiện tại
        for (int i = 1; i <= nums.size(); i++) { // Duyệt (thêm 1 vòng để đóng dải cuối)
            Integer cur = i < nums.size() ? nums.get(i) : null; // Số tiếp theo
            if (cur != null && cur == prev + 1) { // Liên tiếp -> nối dải
                prev = cur; // cập nhật prev
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            if (sb.length() > 0) sb.append(", "); // Ngăn cách các dải
            sb.append(start == prev ? String.valueOf(start) : start + "–" + prev); // Ghi dải "a" hoặc "a–b"
            if (cur != null) { // Bắt đầu dải mới
                start = cur; // cập nhật start
                prev = cur; // cập nhật prev
            }
        }
        return sb.toString(); // Trả chuỗi
    }

    // Nhãn vùng vị trí, VD "1–4"
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public String zoneLabel() {
        return zoneMin == zoneMax ? String.valueOf(zoneMin) : zoneMin + "–" + zoneMax; // 1 số hoặc "min–max"
    }

    // Nhãn kiểu nhóm câu
    // [Luồng] Gọi từ: ExamTemplateBuilder.buildSkillTemplate() dòng 224, ExamTemplateBuilder.buildFullTemplate() dòng 313
    public String groupLabel() {
        if (!isGrouped()) return "1 câu"; // 1 câu → QuestionTypeDef.isGrouped() dòng 40
        if (skill == Skill.LISTENING) return "1 đoạn nghe, nhiều câu"; // Nghe
        if (skill == Skill.READING) return "1 đoạn văn, nhiều câu"; // Đọc
        return "nhiều câu";
    }
}
