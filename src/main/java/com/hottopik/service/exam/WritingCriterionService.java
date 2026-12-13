package com.hottopik.service.exam; // gói com.hottopik.service.exam

import com.hottopik.entity.exam.WritingCriterion; // entity tiêu chí chấm Viết
import com.hottopik.repository.exam.WritingCriterionRepository; // truy vấn bảng writing_criteria
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.util.ArrayList; // danh sách động
import java.util.List; // danh sách
import java.util.Objects; // so sánh an toàn null

// ===== WritingCriterionService: QUẢN LÝ TIÊU CHÍ CHẤM KỸ NĂNG VIẾT 51–54 =====
// Gọi từ ContentWritingCriteriaController (thêm / sửa / xóa), AiGradingService (dựng barem trong prompt AI),
// WritingController (trang luyện Viết) và LearnerExamController (khung tiêu chí ở trang Đề thi).
@Service // Spring bean
public class WritingCriterionService { // khai báo class

    // Các giá trị câu hợp lệ: 51..54 và 0 = quy tắc chung cho câu 53–54 (thứ tự hiển thị)
    public static final List<Integer> QUESTION_NOS = List.of(51, 52, 53, 54, 0);

    private final WritingCriterionRepository repo; // truy vấn bảng writing_criteria

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean WritingCriterionService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public WritingCriterionService(WritingCriterionRepository repo) { // Spring truyền repository
        this.repo = repo; // gán repository
    }

    // ===== NHÓM TIÊU CHÍ CỦA 1 CÂU (dùng cho view) =====
    // questionNo: 51..54 hoặc 0; label: nhãn hiển thị; maxScore: điểm tối đa của câu (0 với nhóm chung);
    // scored: tiêu chí tính điểm; notes: mục hướng dẫn / lưu ý; scoredTotal: tổng điểm tối đa các tiêu chí tính điểm
    public record Group(int questionNo, String label, int maxScore,
                        List<WritingCriterion> scored, List<WritingCriterion> notes, int scoredTotal) { // record: tự sinh getter

        // Tổng điểm tiêu chí khớp điểm tối đa của câu? (nhóm chung 53–54 luôn coi là khớp)
        public boolean totalMatches() {
            return questionNo == 0 || scoredTotal == maxScore; // nhóm chung không có điểm
        }

        // Nhóm không có mục nào?
        public boolean isEmpty() {
            return scored.isEmpty() && notes.isEmpty(); // không có tiêu chí và không có hướng dẫn
        }
    }

    // Điểm tối đa của câu theo chuẩn TOPIK II: 51/52 = 10, 53 = 30, 54 = 50, nhóm chung = 0
    // [Luồng] Gọi từ: WritingCriterionService.labelOf() dòng 55, WritingCriterionService.toGroup() dòng 90, WritingCriterionService.apply() dòng 181
    public static int maxScoreOf(int questionNo) {
        return questionNo == 54 ? 50 : questionNo == 53 ? 30 : (questionNo == 51 || questionNo == 52) ? 10 : 0; // theo câu
    }

    // Nhãn hiển thị của câu (vd "Câu 53 · 30 điểm", "Quy tắc chung câu 53–54")
    // [Luồng] Gọi từ: WritingCriterionService.toGroup() dòng 90, ContentWritingCriteriaController.create() dòng 69, ContentWritingCriteriaController.update() dòng 92, ContentWritingCriteriaController.delete() dòng 112
    public static String labelOf(int questionNo) {
        return questionNo == 0 ? "Quy tắc chung câu 53–54" : "Câu " + questionNo + " · " + maxScoreOf(questionNo) + " điểm"; // theo câu → WritingCriterionService.maxScoreOf() dòng 48
    }

    // ===== ĐỌC =====
    // Tất cả nhóm theo thứ tự 51, 52, 53, 54, chung 53–54 (trang quản lý của Content Manager, khung ở trang Đề thi)
    // [Luồng] Gọi từ: ContentWritingCriteriaController.page() dòng 51, LearnerExamController.library() dòng 95
    @Transactional(readOnly = true) // chỉ đọc
    public List<Group> allGroups() {
        List<WritingCriterion> all = repo.findAllByOrderByQuestionNoAscSortOrderAscIdAsc(); // toàn bộ tiêu chí → WritingCriterionRepository.findAllByOrderByQuestionNoAscSortOrderAscIdAsc() dòng 15
        List<Group> groups = new ArrayList<>(); // kết quả
        for (int q : QUESTION_NOS) { // theo thứ tự hiển thị
            groups.add(toGroup(q, all.stream().filter(c -> c.getQuestionNo() == q).toList())); // gom tiêu chí của câu q → WritingCriterionService.toGroup() dòng 86
        }
        return groups; // trả danh sách nhóm
    }

    // Nhóm của 1 câu, kèm nhóm quy tắc chung khi là câu 53/54 (trang luyện Viết, prompt AI)
    // [Luồng] Gọi từ: WritingCriterionService.promptSection() dòng 98, WritingCriterionService.scoredCriteria() dòng 119, PracticeController.preparePractice() dòng 236
    @Transactional(readOnly = true) // chỉ đọc
    public List<Group> groupsForQuestion(int questionNo) {
        List<Integer> nos = questionNo >= 53 ? List.of(questionNo, 0) : List.of(questionNo); // câu 53/54 thêm quy tắc chung
        List<WritingCriterion> rows = repo.findByQuestionNoInOrderByQuestionNoAscSortOrderAscIdAsc(nos); // tiêu chí các câu đó → WritingCriterionRepository.findByQuestionNoInOrderByQuestionNoAscSortOrderAscIdAsc() dòng 19
        List<Group> groups = new ArrayList<>(); // kết quả
        for (int q : nos) { // câu chính trước, quy tắc chung sau
            groups.add(toGroup(q, rows.stream().filter(c -> c.getQuestionNo() == q).toList())); // gom theo câu → WritingCriterionService.toGroup() dòng 86
        }
        return groups; // trả danh sách nhóm
    }

    // Hàm phụ: tách danh sách tiêu chí của 1 câu thành tiêu chí tính điểm / mục hướng dẫn
    // [Luồng] Gọi từ: WritingCriterionService.allGroups() dòng 66, WritingCriterionService.groupsForQuestion() dòng 79
    private Group toGroup(int q, List<WritingCriterion> rows) {
        List<WritingCriterion> scored = rows.stream().filter(WritingCriterion::isScored).toList(); // tiêu chí có điểm
        List<WritingCriterion> notes = rows.stream().filter(c -> !c.isScored()).toList(); // mục hướng dẫn
        int total = scored.stream().mapToInt(WritingCriterion::getMaxScore).sum(); // tổng điểm tối đa
        return new Group(q, labelOf(q), maxScoreOf(q), scored, notes, total); // tạo nhóm → WritingCriterionService.labelOf() dòng 54 → WritingCriterionService.maxScoreOf() dòng 48
    }

    // ===== DỰNG BAREM CHO PROMPT AI =====
    // Gọi từ AiGradingService.buildSystemPrompt(); trả "" nếu câu chưa có tiêu chí nào trong DB
    @Transactional(readOnly = true) // chỉ đọc
    public String promptSection(int questionNo) {
        StringBuilder sb = new StringBuilder(); // bộ dựng chuỗi
        for (Group g : groupsForQuestion(questionNo)) { // câu chính + quy tắc chung (53/54) → WritingCriterionService.groupsForQuestion() dòng 74
            if (g.isEmpty()) continue; // nhóm trống: bỏ qua → WritingCriterionService.Group.isEmpty() dòng 41
            sb.append(g.questionNo() == 0 ? "### QUY TẮC CHUNG CÂU 53–54:\n" // tiêu đề nhóm chung
                    : "### TIÊU CHÍ CHẤM CÂU " + questionNo + " (Tổng " + g.maxScore() + " điểm):\n"); // tiêu đề nhóm câu
            for (WritingCriterion c : g.scored()) { // tiêu chí tính điểm
                sb.append("- [Tính điểm] ").append(c.getTitle()).append(" (tối đa ").append(c.getMaxScore()).append(" điểm):\n"); // tên + điểm
                sb.append(indent(c.getContent())); // mô tả, thụt lề → WritingCriterionService.indent() dòng 124
            }
            for (WritingCriterion c : g.notes()) { // mục hướng dẫn
                sb.append("- [Hướng dẫn] ").append(c.getTitle()).append(":\n"); // tên mục
                sb.append(indent(c.getContent())); // mô tả, thụt lề → WritingCriterionService.indent() dòng 124
            }
            sb.append("\n"); // dòng trống giữa các nhóm
        }
        return sb.toString(); // trả đoạn barem
    }

    // Tiêu chí tính điểm của câu (AiGradingService dùng để dựng mảng criteriaScores); rỗng nếu chưa có
    // [Luồng] Gọi từ: AiGradingService.criteriaSchema() dòng 172, FullMockHistorySeeder.writingResult() dòng 234
    @Transactional(readOnly = true) // chỉ đọc
    public List<WritingCriterion> scoredCriteria(int questionNo) {
        return groupsForQuestion(questionNo).get(0).scored(); // nhóm đầu tiên luôn là câu chính → WritingCriterionService.groupsForQuestion() dòng 74
    }

    // Hàm phụ: thụt lề từng dòng mô tả 2 khoảng trắng để AI đọc rõ cấu trúc
    // [Luồng] Gọi từ: WritingCriterionService.promptSection() dòng 104, 108
    private static String indent(String text) {
        StringBuilder sb = new StringBuilder(); // bộ dựng chuỗi
        for (String line : Objects.toString(text, "").split("\\R")) { // tách theo xuống dòng
            if (!line.isBlank()) sb.append("  ").append(line.trim()).append("\n"); // bỏ dòng trống
        }
        return sb.toString(); // trả chuỗi đã thụt lề
    }

    // ===== GHI (Content Manager) =====
    // Thêm tiêu chí mới; ném ExamDomainException nếu dữ liệu không hợp lệ
    // [Luồng] Gọi từ: ContentWritingCriteriaController.create() dòng 68
    @Transactional // giao dịch ghi
    public WritingCriterion create(int questionNo, String title, String content, Integer maxScore, Integer sortOrder, String actorName) {
        WritingCriterion c = new WritingCriterion(); // tiêu chí mới
        apply(c, questionNo, title, content, maxScore, sortOrder, actorName); // kiểm tra + gán dữ liệu → WritingCriterionService.apply() dòng 169
        return repo.save(c); // INSERT
    }

    // Sửa tiêu chí theo id (giữ nguyên câu áp dụng, không cho chuyển sang câu khác); ném ExamDomainException nếu không tìm thấy / dữ liệu không hợp lệ
    // [Luồng] Gọi từ: ContentWritingCriteriaController.update() dòng 90
    @Transactional // giao dịch ghi
    public WritingCriterion update(Long id, String title, String content, Integer maxScore, Integer sortOrder, String actorName) {
        WritingCriterion c = repo.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy tiêu chí cần sửa.")); // tiêu chí cũ
        apply(c, c.getQuestionNo(), title, content, maxScore, sortOrder, actorName); // kiểm tra + gán dữ liệu, câu áp dụng giữ như cũ → WritingCriterionService.apply() dòng 169
        return repo.save(c); // UPDATE
    }

    // Câu áp dụng của tiêu chí theo id (51 nếu không tìm thấy); controller dùng để quay về đúng tab khi sửa lỗi
    // [Luồng] Gọi từ: ContentWritingCriteriaController.update() dòng 96
    @Transactional(readOnly = true) // chỉ đọc
    public int questionNoOf(Long id) {
        return repo.findById(id).map(WritingCriterion::getQuestionNo).orElse(51); // câu áp dụng hoặc 51
    }

    // Xóa tiêu chí theo id; trả tiêu chí đã xóa (để ghi nhật ký)
    // [Luồng] Gọi từ: ContentWritingCriteriaController.delete() dòng 110
    @Transactional // giao dịch ghi
    public WritingCriterion delete(Long id) {
        WritingCriterion c = repo.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy tiêu chí cần xóa.")); // tiêu chí
        repo.delete(c); // DELETE
        return c; // trả tiêu chí đã xóa
    }

    // Hàm phụ: kiểm tra dữ liệu rồi gán vào entity
    // [Luồng] Gọi từ: WritingCriterionService.create() dòng 138, WritingCriterionService.update() dòng 147
    private void apply(WritingCriterion c, int questionNo, String title, String content, Integer maxScore, Integer sortOrder, String actorName) {
        if (!QUESTION_NOS.contains(questionNo)) throw new ExamDomainException("Câu áp dụng phải là 51, 52, 53, 54 hoặc quy tắc chung 53–54."); // câu sai
        String t = Objects.toString(title, "").trim(); // tên đã trim
        String body = Objects.toString(content, "").trim(); // mô tả đã trim
        if (t.length() < 2 || t.length() > 200) throw new ExamDomainException("Tên tiêu chí phải từ 2 đến 200 ký tự."); // tên sai độ dài
        if (body.isEmpty() || body.length() > 4000) throw new ExamDomainException("Nội dung tiêu chí không được trống và tối đa 4000 ký tự."); // mô tả sai
        Integer score = (maxScore != null && maxScore <= 0) ? null : maxScore; // 0 hoặc âm = mục hướng dẫn
        if (score != null) { // là tiêu chí tính điểm
            if (questionNo == 0) throw new ExamDomainException("Quy tắc chung 53–54 không có điểm; hãy để trống ô điểm tối đa."); // nhóm chung không tính điểm
            int others = repo.findByQuestionNoInOrderByQuestionNoAscSortOrderAscIdAsc(List.of(questionNo)).stream() // tiêu chí cùng câu → WritingCriterionRepository.findByQuestionNoInOrderByQuestionNoAscSortOrderAscIdAsc() dòng 19
                    .filter(x -> x.isScored() && !Objects.equals(x.getId(), c.getId())) // trừ chính nó
                    .mapToInt(WritingCriterion::getMaxScore).sum(); // tổng điểm các tiêu chí khác
            int max = maxScoreOf(questionNo); // điểm tối đa của câu → WritingCriterionService.maxScoreOf() dòng 48
            if (others + score > max) { // vượt điểm tối đa của câu
                throw new ExamDomainException("Tổng điểm các tiêu chí câu " + questionNo + " sẽ là " + (others + score)
                        + ", vượt quá " + max + " điểm của câu."); // báo lỗi
            }
        }
        c.setQuestionNo(questionNo); // câu áp dụng
        c.setTitle(t); // tên
        c.setContent(body); // mô tả
        c.setMaxScore(score); // điểm tối đa (null = hướng dẫn)
        c.setSortOrder(sortOrder != null ? sortOrder : c.getSortOrder()); // thứ tự (không gửi = giữ nguyên / 0)
        c.setUpdatedBy(actorName); // người sửa
    }
}
