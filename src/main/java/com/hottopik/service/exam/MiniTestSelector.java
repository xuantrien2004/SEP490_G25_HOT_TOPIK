package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.*; // Entity đề thi, câu hỏi, enum...

import java.util.*; // List, Map, Random...
import java.util.stream.Collectors; // Gom stream

// Lớp MiniTestSelector: chọn câu cho đề mini (mỗi dạng chính thức lấy 1 block hoàn chỉnh, giữ đúng số câu của đề gốc).
// Dùng bởi ExamComposerService khi tạo đề mini từ đề đầy đủ.
final class MiniTestSelector { // Chỉ dùng trong gói exam
    private MiniTestSelector() {} // Không cho tạo đối tượng

    // ===== CHỌN CÂU CHO ĐỀ MINI THEO KỸ NĂNG =====
    static List<ExamItem> select(Exam exam, Skill skill) {
        List<ExamItem> selected = new ArrayList<>(); // Danh sách câu được chọn
        Map<Integer, ExamItem> byNo = exam.getItems().stream().filter(i -> i.getSection() == skill) // Map số câu -> câu của kỹ năng này trong đề gốc
                .collect(Collectors.toMap(ExamItem::getNo, i -> i));
        for (QuestionTypeDef type : QuestionTypeCatalog.forTrackAndSkill(exam.getTrack(), skill)) { // Duyệt từng dạng câu của track + kỹ năng
            List<List<ExamItem>> candidates = type.blocks().stream() // Các block ứng viên
                    .filter(block -> block.stream().allMatch(byNo::containsKey)) // Block mà mọi số câu đều có trong đề gốc
                    .map(block -> block.stream().map(byNo::get).toList()) // Đổi số câu -> ExamItem
                    .filter(MiniTestSelector::completeBlock).toList(); // Chỉ giữ block hoàn chỉnh (hàm phụ completeBlock)
            if (candidates.isEmpty()) return List.of(); // Thiếu dạng nào -> không tạo được đề mini
            selected.addAll(candidates.get(new Random().nextInt(candidates.size()))); // Chọn ngẫu nhiên 1 block
        }
        return selected.stream().sorted(Comparator.comparingInt(ExamItem::getNo)).toList(); // Trả câu sắp theo số câu
    }

    // ===== KIỂM TRA ĐỀ MINI ĐÚNG CẤU TRÚC =====
    static boolean compact(Exam mini) {
        if (mini.getKind() == ExamKind.FULL) return false; // Đề đầy đủ không phải mini
        if (mini.getKind() == ExamKind.WRITING) return mini.hasFullWritingSet(); // Đề mini Viết: phải đủ bộ câu Viết
        Skill skill = Skill.valueOf(mini.getKind().name()); // Kỹ năng theo loại đề
        if (mini.getItems().stream().anyMatch(i -> i.getSection() != skill)) return false; // Có câu khác kỹ năng -> sai
        for (QuestionTypeDef type : QuestionTypeCatalog.forTrackAndSkill(mini.getTrack(), skill)) { // Duyệt từng dạng
            List<ExamItem> items = mini.getItems().stream().filter(i -> type.numbers().contains(i.getNo())) // Câu thuộc dạng này
                    .sorted(Comparator.comparingInt(ExamItem::getNo)).toList();
            if (type.blocks().stream().noneMatch(b -> b.equals(items.stream().map(ExamItem::getNo).toList())) // Không khớp block nào hoặc block không hoàn chỉnh -> sai
                    || !completeBlock(items)) return false;
        }
        return mini.getItems().stream().allMatch(i -> QuestionTypeCatalog.resolve(mini.getTrack(), skill, i.getNo()).isPresent()); // Mọi câu phải thuộc 1 dạng hợp lệ
    }

    // ===== ĐỀ MINI CÓ LẤY TỪ ĐÚNG ĐỀ GỐC KHÔNG =====
    static boolean fromParent(Exam mini, Exam parent) {
        if (mini.getKind() == ExamKind.WRITING) { // Đề mini Viết
            return mini.writingPrompts().stream().map(WritingPrompt::getId).toList() // So danh sách id đề Viết
                    .equals(parent.writingPrompts().stream().map(WritingPrompt::getId).toList());
        }
        return mini.getItems().stream().allMatch(child -> parent.getItems().stream().anyMatch(i -> // Mỗi câu mini phải có câu cùng kỹ năng, cùng số, cùng câu hỏi trong đề gốc
                i.getSection() == child.getSection() && i.getNo() == child.getNo()
                        && i.getQuestion().getId().equals(child.getQuestion().getId()))); // tiếp biểu thức của dòng trên
    }

    // Hàm phụ: block hoàn chỉnh = mọi câu ACTIVE, không phải câu dùng cho kiểm tra trình độ, đủ câu của nhóm, cùng 1 nguồn đề
    private static boolean completeBlock(List<ExamItem> items) {
        if (items.stream().anyMatch(i -> i.getQuestion().getStatus() != QuestionStatus.ACTIVE // Có câu không ACTIVE hoặc là câu ASSESSMENT -> loại
                || i.getQuestion().getPurpose() == QuestionPurpose.ASSESSMENT)) return false;
        Map<Long, List<Question>> groups = items.stream().map(ExamItem::getQuestion) // Gom câu theo nhóm
                .collect(Collectors.groupingBy(q -> q.getGroup().getId()));
        if (groups.values().stream().anyMatch(qs -> qs.size() != qs.get(0).getGroup().getSize())) return false; // Nhóm thiếu câu -> loại
        // Separately entered children may form a block only within the same source paper.
        return items.size() == 1 || items.stream().map(i -> i.getQuestion().getSource()) // 1 câu hoặc tất cả cùng 1 nguồn đề
                .filter(Objects::nonNull).map(ExamSource::getId).distinct().count() == 1;
    }
}
