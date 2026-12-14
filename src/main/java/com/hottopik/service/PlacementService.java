// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Đọc/ghi JSON
import com.fasterxml.jackson.databind.ObjectMapper;
// Entity đề thi: PlacementAttempt, PlacementLine, Question, QuestionGroup, Skill, Track, SourceStatus...
import com.hottopik.entity.exam.*;
// Repository lượt kiểm tra trình độ (dbo.placement_attempts)
import com.hottopik.repository.exam.PlacementAttemptRepository;
// Repository cấu hình số câu mỗi dạng (dbo.placement_lines)
import com.hottopik.repository.exam.PlacementLineRepository;
// Repository câu hỏi
import com.hottopik.repository.exam.QuestionRepository;
// Lỗi nghiệp vụ đề thi
import com.hottopik.service.exam.ExamDomainException;
// Quy tắc bài kiểm tra trình độ (số câu, quy điểm, gợi ý cấp)
import com.hottopik.service.exam.PlacementRules;
// Loại bài kiểm tra
import com.hottopik.service.exam.PlacementRules.Paper;
// Danh mục vị trí câu chuẩn
import com.hottopik.service.exam.QuestionTypeCatalog;
// Định nghĩa 1 vị trí câu
import com.hottopik.service.exam.QuestionTypeDef;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Ngày giờ
import java.time.LocalDateTime;
// List, Map, Set, Collections, TreeMap...
import java.util.*;
// Gom stream
import java.util.stream.Collectors;

// Service bài kiểm tra trình độ (Placement): Content Manager cấu hình số câu mỗi dạng,
// học viên làm bài (chọn ngẫu nhiên từ ngân hàng), chấm, gợi ý cấp; và 8 câu Làm thử cố định cho Guest.
// Dùng bởi PlacementController, ContentPlacementController, HomeController (trang Làm thử)
@Service
public class PlacementService { // khai báo class PlacementService

    // 1 câu hiển thị: id, số thứ tự, tên dạng, kỹ năng, hướng dẫn, đề, 4 phương án, đoạn văn, link audio/ảnh,
    // gốc link media, đáp án, giải thích, script
    public record QuestionView(Long id, int no, String typeName, String skill, String instruction,
                               String prompt, List<String> options, String passage, String audio, String image, // prompt = đề bài; options = lựa chọn; passage = đoạn văn; audio = âm thanh; image = ảnh
                               String mediaBase, int answer, String explanation, String script) { // mediaBase = media Base; answer = đáp án; explanation = giải thích; script = lời thoại
    }

    // 1 dòng ở màn cấu hình: dạng, số câu đã chọn, số câu đang có trong ngân hàng
    public record EditorRow(QuestionTypeDef type, int count, int available) {
    }

    // Màn cấu hình 1 bài: các dòng Nghe/Đọc, tổng mỗi kỹ năng, đủ chưa
    public record EditorPaper(Paper paper, List<EditorRow> listening, List<EditorRow> reading,
                              int listeningCount, int readingCount, boolean ready) { // listeningCount = số lượng nghe; readingCount = số lượng đọc; ready = ready
    }

    // Kết quả: lượt làm, bài, dòng điểm, %, cấp gợi ý, nhãn cấp, lời khuyên
    public record ResultView(PlacementAttempt attempt, Paper paper, String scoreLine, int percent,
                             int level, String levelLabel, String message) { // level = cấp TOPIK; levelLabel = cấp Label; message = nội dung
    }

    // Kết quả bấm Kiểm tra một câu; selected là đáp án đã khóa (lần kiểm tra đầu tiên)
    public record CheckResult(int answer, boolean correct, String explanation, String script, int selected) {
    }

    // 1 dòng xem lại: câu, đáp án đã chọn, đúng không
    public record ReviewItem(QuestionView question, Integer selected, boolean correct) {
    }

    // Bộ đọc/ghi JSON
    private static final ObjectMapper JSON = new ObjectMapper();

    // Repository cấu hình dòng
    private final PlacementLineRepository lines;
    // Repository lượt làm
    private final PlacementAttemptRepository attempts;
    // Repository câu hỏi
    private final QuestionRepository questions;

    // Constructor: Spring truyền repository vào
    // [Luồng] Constructor: Spring tự tạo bean PlacementService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public PlacementService(PlacementLineRepository lines, PlacementAttemptRepository attempts, QuestionRepository questions) {
        this.lines = lines; // gán lines do Spring truyền vào
        this.attempts = attempts; // gán attempts do Spring truyền vào
        this.questions = questions; // gán questions do Spring truyền vào
    }

    // ===== MÀN CẤU HÌNH (CONTENT MANAGER) =====
    // Đọc số câu đã lưu cho từng dạng + số câu sẵn có trong ngân hàng, dựng EditorPaper
    // [Luồng] Gọi từ: PlacementService.paper() dòng 109, ContentPlacementController.editor() dòng 80
    @Transactional(readOnly = true)
    public List<EditorPaper> editor() { // hàm editor: editor (trả List<EditorPaper>)
        // "PAPER:TYPE" -> số câu đã lưu
        Map<String, Integer> saved = new HashMap<>();
        for (PlacementLine line : lines.findAll()) { // duyệt từng line trong lines.findAll(
            saved.put(line.getPaperCode() + ":" + line.getTypeCode(), line.getQuestionCount()); // gọi saved.put()
        }
        // Mã dạng -> số câu đang dùng được trong ngân hàng
        Map<String, Integer> bank = new HashMap<>();
        for (Object[] row : questions.countActivePlacementPoolByType()) { // duyệt từng row trong questions.countActivePlacementPoolByTyp… → QuestionRepository.countActivePlacementPoolByType() dòng 89
            bank.put(String.valueOf(row[0]), ((Number) row[1]).intValue()); // gọi bank.put()
        }
        // Chỉ có 1 bài cho học viên (sheet bên dưới)
        return List.of(sheet(PlacementRules.learnerPaper(), saved, bank)); // → PlacementService.sheet() dòng 320 → PlacementRules.learnerPaper() dòng 63
    }

    // ===== MÀN CẤU HÌNH CỦA 1 BÀI =====
    // [Luồng] Gọi từ: PlacementController.intro() dòng 131
    @Transactional(readOnly = true)
    public EditorPaper paper(String paperCode) { // hàm paper: đề (trả EditorPaper)
        Paper wanted = Paper.fromCode(paperCode); // wanted = Paper.fromCode(paperCode) → PlacementRules.Paper.fromCode() dòng 51
        return editor().stream().filter(item -> item.paper() == wanted).findFirst().orElseThrow(); // trả kết quả của item.paper() → PlacementService.editor() dòng 89
    }

    // ===== LƯU CẤU HÌNH SỐ CÂU =====
    // Gọi từ ContentPlacementController; kiểm tra (PlacementRules.check), xóa dòng cũ, lưu dòng mới (bỏ dạng 0 câu)
    @Transactional
    public void save(String paperCode, Map<String, Integer> counts) { // hàm save: lưu
        Paper paper = Paper.fromCode(paperCode); // paper = Paper.fromCode(paperCode) → PlacementRules.Paper.fromCode() dòng 51
        // Kiểm tra tổng số câu mỗi kỹ năng đúng quy định
        PlacementRules.check(paper, counts); // → PlacementRules.check() dòng 127
        // Chuẩn hóa số câu
        Map<String, Integer> chosen = PlacementRules.normalize(paper, counts); // → PlacementRules.normalize() dòng 146
        // Xóa cấu hình cũ
        lines.deleteByPaperCode(paper.name()); // → PlacementLineRepository.deleteByPaperCode() dòng 15
        lines.flush(); // gọi lines.flush()
        // Thứ tự dòng
        int order = 0;
        for (QuestionTypeDef type : PlacementRules.allowed(paper)) { // duyệt từng type trong PlacementRules.allowed(paper → PlacementRules.allowed() dòng 79
            Integer count = chosen.get(type.code()); // count = kết quả chosen.get()
            if (count == null || count == 0) continue; // nếu count chưa có hoặc count == 0 -> bỏ qua
            // INSERT 1 dòng
            PlacementLine line = new PlacementLine();
            line.setPaperCode(paper.name()); // gọi line.setPaperCode()
            line.setTypeCode(type.code()); // gọi line.setTypeCode()
            line.setQuestionCount(count); // gọi line.setQuestionCount()
            line.setSortOrder(order++); // gọi line.setSortOrder()
            lines.save(line); // gọi lines.save()
        }
    }

    // ===== BẮT ĐẦU 1 LƯỢT KIỂM TRA =====
    // Mỗi dạng lấy ngẫu nhiên đúng số câu đã cấu hình từ ngân hàng; lưu lượt làm với danh sách id câu
    // [Luồng] Gọi từ: PlacementController.start() dòng 162
    @Transactional
    public PlacementAttempt start(Long userId, String email, String paperCode) { // hàm start: bắt đầu (trả PlacementAttempt)
        Paper paper = Paper.fromCode(paperCode); // paper = Paper.fromCode(paperCode) → PlacementRules.Paper.fromCode() dòng 51
        // Chỉ có 1 bài cho học viên
        if (paper != PlacementRules.learnerPaper()) { // → PlacementRules.learnerPaper() dòng 63
            throw new ExamDomainException("Chỉ có một bài kiểm tra trình độ."); // báo lỗi: Chỉ có một bài kiểm tra trình độ.
        }
        // Cấu hình hiện tại
        List<PlacementLine> plan = lines.findByPaperCodeOrderBySortOrderAsc(paper.name()); // → PlacementLineRepository.findByPaperCodeOrderBySortOrderAsc() dòng 12
        Map<String, Integer> counts = new LinkedHashMap<>(); // counts = tạo mới LinkedHashMap<>
        for (PlacementLine line : plan) counts.put(line.getTypeCode(), line.getQuestionCount()); // duyệt từng line trong plan
        // Cấu hình phải hợp lệ
        PlacementRules.check(paper, counts); // → PlacementRules.check() dòng 127

        // Các câu được chọn, số câu Nghe / Đọc
        List<Question> selected = new ArrayList<>();
        int listen = 0; // listen = 0
        int read = 0; // read = 0
        for (PlacementLine line : plan) { // duyệt từng line trong plan
            // Dạng câu
            QuestionTypeDef type = QuestionTypeCatalog.byCode(line.getTypeCode()) // → QuestionTypeCatalog.byCode() dòng 180
                    .orElseThrow(() -> new ExamDomainException("Dạng câu không còn trong danh mục.")); // không có thì báo lỗi
            // Kho câu của dạng
            List<Question> pool = new ArrayList<>(questions.findPlacementPool(type.code())); // → QuestionRepository.findPlacementPool() dòng 96
            // Không đủ câu -> lỗi
            if (pool.size() < line.getQuestionCount()) {
                throw new ExamDomainException("Dạng " + type.name() + " cần " + line.getQuestionCount() // báo lỗi: Dạng
                        + " câu đang kích hoạt trong ngân hàng, hiện có " + pool.size() + "."); // tiếp biểu thức của dòng trên
            }
            // Xáo trộn rồi lấy n câu đầu
            Collections.shuffle(pool);
            selected.addAll(pool.subList(0, line.getQuestionCount())); // gọi selected.addAll()
            if (type.skill() == Skill.LISTENING) listen += line.getQuestionCount(); // nếu type.skill() == Skill.LISTENING
            else read += line.getQuestionCount(); // trường hợp còn lại
        }
        // Lượt làm mới
        PlacementAttempt attempt = new PlacementAttempt();
        attempt.setUserId(userId); // gọi attempt.setUserId()
        attempt.setUserEmail(email); // gọi attempt.setUserEmail()
        attempt.setPaperCode(paper.name()); // gọi attempt.setPaperCode()
        // Danh sách id câu "1,2,3"
        attempt.setQuestionIds(selected.stream().map(q -> q.getId().toString()).collect(Collectors.joining(",")));
        attempt.setTotal(selected.size()); // gọi attempt.setTotal()
        attempt.setListenTotal(listen); // gọi attempt.setListenTotal()
        attempt.setReadTotal(read); // gọi attempt.setReadTotal()
        attempt.setAnswersJson("{}"); // gọi attempt.setAnswersJson()
        return attempts.save(attempt); // trả kết quả của attempts.save()
    }

    // Các câu cố định của trang Làm thử cho Guest (theo thứ tự hiển thị): 4 câu Nghe đầu tiên (câu 1–4, dạng I-N1)
    // rồi 4 câu Đọc đầu tiên (câu 31–34, dạng I-D1, I-D2) của TOPIK I.
    private static final List<Map.Entry<Skill, Integer>> TRIAL_SLOTS = List.of(
            Map.entry(Skill.LISTENING, 1), Map.entry(Skill.LISTENING, 2), Map.entry(Skill.LISTENING, 3), Map.entry(Skill.LISTENING, 4), // tiếp câu lệnh của dòng trên
            Map.entry(Skill.READING, 31), Map.entry(Skill.READING, 32), Map.entry(Skill.READING, 33), Map.entry(Skill.READING, 34)); // tiếp câu lệnh của dòng trên

    // ===== 8 CÂU LÀM THỬ CHO GUEST =====
    // Bộ 8 câu Làm thử cố định, không ngẫu nhiên: lấy đúng các ô TRIAL_SLOTS của nguồn đề TOPIK I đã kích hoạt
    // có id nhỏ nhất còn đủ cả 8 câu đang dùng. Mọi Guest, mọi lần mở trang đều nhận đúng 8 câu này.
    // Gọi từ HomeController (trang /lam-thu)
    @Transactional(readOnly = true)
    public List<QuestionView> trialQuestions() { // hàm trialQuestions: làm thử câu hỏi (trả List<QuestionView>)
        // Id nguồn đề (sắp tăng dần) -> (ô -> câu)
        Map<Long, Map<Map.Entry<Skill, Integer>, Question>> bySource = new TreeMap<>();
        // Các mã dạng cần đọc (kỹ năng, mã dạng) từ 8 ô
        Set<Map.Entry<Skill, String>> types = new LinkedHashSet<>();
        for (Map.Entry<Skill, Integer> slot : TRIAL_SLOTS) { // duyệt từng slot trong TRIAL_SLOTS
            QuestionTypeCatalog.resolve(Track.TOPIK_I, slot.getKey(), slot.getValue()) // tiếp câu lệnh của dòng trên → QuestionTypeCatalog.resolve() dòng 205
                    .ifPresent(t -> types.add(Map.entry(slot.getKey(), t.code()))); // có thì xử lý
        }
        // Đọc các câu ACTIVE của từng dạng, xếp vào ô theo số câu gốc và nguồn đề ACTIVE
        for (Map.Entry<Skill, String> type : types) {
            for (Question q : questions.findByTrackAndSkillAndTypeCodeAndStatus(Track.TOPIK_I, type.getKey(), type.getValue(), QuestionStatus.ACTIVE)) { // duyệt từng q trong questions.findByTrackAndSkillAndTypeCod… → QuestionRepository.findByTrackAndSkillAndTypeCodeAndStatus() dòng 30
                Map.Entry<Skill, Integer> slot = Map.entry(q.getSkill(), q.getOriginalNo()); // slot = kết quả q.getSkill()
                if (!TRIAL_SLOTS.contains(slot) || q.getSource() == null // nếu !TRIAL_SLOTS.contains(slot) hoặc q.getSource() chưa có
                        || q.getSource().getStatus() != SourceStatus.ACTIVE) continue; // tiếp biểu thức của dòng trên
                bySource.computeIfAbsent(q.getSource().getId(), k -> new HashMap<>()).putIfAbsent(slot, q); // gọi bySource.computeIfAbsent()
            }
        }
        // Nguồn đề đầu tiên có đủ cả 8 ô -> dựng 8 QuestionView theo thứ tự ô
        for (Map<Map.Entry<Skill, Integer>, Question> set : bySource.values()) {
            if (set.size() == TRIAL_SLOTS.size()) { // nếu set.size() == TRIAL_SLOTS.size()
                List<QuestionView> out = new ArrayList<>(); // out = tạo mới ArrayList<>
                for (Map.Entry<Skill, Integer> slot : TRIAL_SLOTS) out.add(view(set.get(slot), slot.getValue())); // duyệt từng slot trong TRIAL_SLOTS → PlacementService.view() dòng 342
                return out; // trả out
            }
        }
        // Không có nguồn đề nào đủ
        return List.of();
    }

    // ===== CÁC CÂU CỦA 1 LƯỢT (ĐÚNG THỨ TỰ ĐÃ CHỌN) =====
    // [Luồng] Gọi từ: PlacementService.review() dòng 305, PlacementController.play() dòng 199
    @Transactional(readOnly = true)
    public List<QuestionView> questions(PlacementAttempt attempt) { // hàm questions: câu hỏi (trả List<QuestionView>)
        // Đọc câu (kèm media) theo id
        Map<Long, Question> byId = load(attempt.getQuestionIds()).stream() // → PlacementService.load() dòng 380
                .collect(Collectors.toMap(Question::getId, q -> q)); // gom kết quả
        List<QuestionView> views = new ArrayList<>(); // views = tạo mới ArrayList<>
        int no = 1; // no = 1
        for (Long id : parseIds(attempt.getQuestionIds())) { // duyệt từng id trong parseIds(attempt.getQuestionIds( → PlacementService.parseIds() dòng 388
            Question question = byId.get(id); // question = kết quả byId.get()
            if (question == null) continue; // nếu question chưa có -> bỏ qua
            views.add(view(question, no++)); // gọi views.add() → PlacementService.view() dòng 342
        }
        return views; // trả views
    }

    // ===== KIỂM TRA MỘT CÂU Ở SERVER =====
    // Đáp án đầu tiên được khóa trong answersJson; bấm lại không đổi được, khi nộp câu đã kiểm tra tính theo đáp án đã khóa
    @Transactional
    public CheckResult check(PlacementAttempt attempt, Long questionId, int selected) {
        if (attempt.getCompletedAt() != null) throw new ExamDomainException("Bài đã nộp, không kiểm tra thêm được.");
        if (questionId == null || !parseIds(attempt.getQuestionIds()).contains(questionId)) {
            throw new ExamDomainException("Câu hỏi không thuộc bài kiểm tra này.");
        }
        if (selected < 1 || selected > 4) throw new ExamDomainException("Đáp án phải từ 1 đến 4.");
        Map<String, Integer> locked = new LinkedHashMap<>(readAnswers(attempt.getAnswersJson()));
        locked.putIfAbsent(String.valueOf(questionId), selected); // chỉ lưu lần đầu
        int chosen = locked.get(String.valueOf(questionId));
        attempt.setAnswersJson(writeJson(locked));
        attempts.save(attempt);
        Question question = load(String.valueOf(questionId)).stream().findFirst()
                .orElseThrow(() -> new ExamDomainException("Không tìm thấy câu hỏi."));
        QuestionView view = view(question, 0);
        return new CheckResult(view.answer(), view.answer() == chosen, view.explanation(), view.script(), chosen);
    }

    // ===== NỘP BÀI VÀ CHẤM =====
    // submitted: id câu -> đáp án "1".."4"; đếm đúng tổng / Nghe / Đọc, quy điểm (PlacementRules.points)
    // [Luồng] Gọi từ: PlacementController.submit() dòng 237
    @Transactional
    public PlacementAttempt submit(PlacementAttempt attempt, Map<String, String> submitted) { // hàm submit: gửi (trả PlacementAttempt)
        // Đã nộp -> trả nguyên
        if (attempt.getCompletedAt() != null) return attempt;
        if (submitted == null) submitted = Map.of();
        Map<String, Integer> locked = readAnswers(attempt.getAnswersJson()); // đáp án đã khóa khi Kiểm tra
        Map<Long, Question> byId = load(attempt.getQuestionIds()).stream() // byId = kết quả attempt.getQuestionIds() → PlacementService.load() dòng 380
                .collect(Collectors.toMap(Question::getId, q -> q)); // gom kết quả
        // Đáp án đã chọn để lưu JSON
        Map<String, Integer> answers = new LinkedHashMap<>();
        int correct = 0; // correct = 0
        int listenCorrect = 0; // listenCorrect = 0
        int readCorrect = 0; // readCorrect = 0
        for (Long id : parseIds(attempt.getQuestionIds())) { // duyệt từng id trong parseIds(attempt.getQuestionIds( → PlacementService.parseIds() dòng 388
            Integer selected = locked.containsKey(String.valueOf(id)) // câu đã Kiểm tra -> dùng đáp án đã khóa
                    ? locked.get(String.valueOf(id))
                    : parseAnswer(submitted.get(String.valueOf(id)));
            if (selected != null) answers.put(id.toString(), selected); // nếu selected có giá trị
            Question question = byId.get(id); // question = kết quả byId.get()
            // Sai / bỏ trống -> bỏ qua
            if (question == null || selected == null || question.getAnswerIndex() != selected) continue;
            correct++; // cập nhật correct
            if (question.getSkill() == Skill.LISTENING) listenCorrect++; // nếu question.getSkill() == Skill.LISTENING
            else if (question.getSkill() == Skill.READING) readCorrect++; // ngược lại, nếu question.getSkill() == Skill.READING
        }
        // Lưu kết quả
        attempt.setAnswersJson(writeJson(answers)); // → PlacementService.writeJson() dòng 411
        attempt.setCorrectCount(correct); // gọi attempt.setCorrectCount()
        attempt.setListenCorrect(listenCorrect); // gọi attempt.setListenCorrect()
        attempt.setReadCorrect(readCorrect); // gọi attempt.setReadCorrect()
        attempt.setPoints(PlacementRules.points(correct)); // gọi attempt.setPoints() → PlacementRules.points() dòng 162
        attempt.setCompletedAt(LocalDateTime.now()); // gọi attempt.setCompletedAt()
        return attempts.save(attempt); // trả kết quả của attempts.save()
    }

    // ===== KẾT QUẢ (CẤP GỢI Ý + LỜI KHUYÊN) =====
    // [Luồng] Gọi từ: PlacementController.result() dòng 259, PlacementController.goal() dòng 367
    @Transactional(readOnly = true)
    public ResultView result(PlacementAttempt attempt) { // hàm result: kết quả (trả ResultView)
        Paper paper = Paper.fromCode(attempt.getPaperCode()); // paper = kết quả attempt.getPaperCode() → PlacementRules.Paper.fromCode() dòng 51
        // Cấp gợi ý theo điểm
        int level = PlacementRules.suggestedLevel(paper, attempt.getPoints()); // → PlacementRules.suggestedLevel() dòng 174
        // Lời khuyên theo điểm
        String message = PlacementRules.advice(attempt.getPoints()); // → PlacementRules.advice() dòng 188
        return new ResultView(attempt, paper, // trả new ResultView(attempt, paper,
                PlacementRules.scoreLine(attempt.getCorrectCount(), attempt.getTotal(), attempt.getPoints()), // gọi attempt.getCorrectCount() → PlacementRules.scoreLine() dòng 304
                PlacementRules.percent(attempt.getPoints()), // gọi attempt.getPoints() → PlacementRules.percent() dòng 168
                level, PlacementRules.levelLabel(level), message); // tiếp câu lệnh của dòng trên → PlacementRules.levelLabel() dòng 298
    }

    // ===== XEM LẠI TỪNG CÂU =====
    // [Luồng] Gọi từ: PlacementController.review() dòng 295
    @Transactional(readOnly = true)
    public List<ReviewItem> review(PlacementAttempt attempt) { // hàm review: xem xét (trả List<ReviewItem>)
        // Đáp án đã chọn
        Map<String, Integer> picked = readAnswers(attempt.getAnswersJson()); // → PlacementService.readAnswers() dòng 395
        List<ReviewItem> rows = new ArrayList<>(); // rows = tạo mới ArrayList<>
        for (QuestionView question : questions(attempt)) { // duyệt từng question trong questions(attempt → PlacementService.questions() dòng 235
            Integer selected = picked.get(String.valueOf(question.id())); // selected = kết quả picked.get()
            rows.add(new ReviewItem(question, selected, selected != null && selected == question.answer())); // gọi rows.add()
        }
        return rows; // trả rows
    }

    // ===== ĐỌC 1 LƯỢT THEO ID (KHÔNG CÓ -> LỖI) =====
    // [Luồng] Gọi từ: PlacementController.owned() dòng 631
    public PlacementAttempt require(Long id) {
        return attempts.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy bài kiểm tra.")); // trả kết quả của attempts.findById()
    }

    // Hàm phụ: dựng EditorPaper: mỗi dạng được phép -> dòng (số đã chọn, số sẵn có); đủ khi Nghe = Đọc = SKILL_QUOTA
    // [Luồng] Gọi từ: PlacementService.editor() dòng 101
    private static EditorPaper sheet(Paper paper, Map<String, Integer> saved, Map<String, Integer> bank) {
        List<EditorRow> listening = new ArrayList<>(); // listening = tạo mới ArrayList<>
        List<EditorRow> reading = new ArrayList<>(); // reading = tạo mới ArrayList<>
        int listen = 0; // listen = 0
        int read = 0; // read = 0
        for (QuestionTypeDef type : PlacementRules.allowed(paper)) { // duyệt từng type trong PlacementRules.allowed(paper → PlacementRules.allowed() dòng 79
            int count = saved.getOrDefault(paper.name() + ":" + type.code(), 0); // count = kết quả saved.getOrDefault()
            EditorRow row = new EditorRow(type, count, bank.getOrDefault(type.code(), 0)); // row = tạo mới EditorRow
            if (type.skill() == Skill.LISTENING) { // nếu type.skill() == Skill.LISTENING
                listening.add(row); // gọi listening.add()
                listen += count; // cập nhật listen
            } else if (type.skill() == Skill.READING) { // ngược lại, nếu type.skill() == Skill.READING
                reading.add(row); // gọi reading.add()
                read += count; // cập nhật read
            }
        }
        boolean ready = listen == PlacementRules.SKILL_QUOTA && read == PlacementRules.SKILL_QUOTA; // ready = listen == PlacementRules.SKILL_QUOTA && read == P…
        return new EditorPaper(paper, listening, reading, listen, read, ready); // trả new EditorPaper(paper, listening, reading, listen…
    }

    // Hàm phụ: câu hỏi -> QuestionView; audio/ảnh dùng link /placement/media/{id nguồn đề}/{tên file}
    // [Luồng] Gọi từ: PlacementService.trialQuestions() dòng 224, PlacementService.questions() dòng 244
    private static QuestionView view(Question question, int no) {
        // Nhóm câu (chứa đoạn văn, audio, ảnh, script)
        QuestionGroup group = question.getGroup();
        // Dạng câu
        QuestionTypeDef type = QuestionTypeCatalog.byCode(question.getTypeCode()).orElse(null); // → QuestionTypeCatalog.byCode() dòng 180
        String audio = group == null ? null : group.getAudioFile(); // audio = kết quả group.getAudioFile()
        String image = group == null ? null : group.getImageFile(); // image = kết quả group.getImageFile()
        // Gốc link media
        String mediaBase = group != null && group.getSource() != null ? "/placement/media/" + group.getSource().getId() + "/" : null;
        return new QuestionView(question.getId(), no, // trả kết quả của question.getId()
                type == null ? question.getTypeCode() : type.name(), // cập nhật type
                question.getSkill().getLabel(), // gọi question.getSkill()
                type == null ? "" : type.instructionKo(), // cập nhật type
                question.getPromptKo(), // gọi question.getPromptKo()
                question.options(), // gọi question.options() → Question.options() dòng 126
                group == null ? null : group.getPassageKo(), // cập nhật group
                audio == null || mediaBase == null ? null : mediaBase + audio, // cập nhật audio
                image == null || mediaBase == null ? null : mediaBase + image, // cập nhật image
                mediaBase, // tiếp câu lệnh của dòng trên
                question.getAnswerIndex(), // gọi question.getAnswerIndex()
                question.getExplanationVi() == null ? "" : question.getExplanationVi(), // gọi question.getExplanationVi()
                group == null || group.getScriptKo() == null ? "" : group.getScriptKo()); // cập nhật group
    }

    // Hàm phụ: "1".."4" -> số; khác -> null
    // [Luồng] Gọi từ: PlacementService.submit() dòng 264
    private static Integer parseAnswer(String raw) {
        if (raw == null || raw.isBlank()) return null; // nếu raw chưa có hoặc raw trống -> dừng, trả kết quả
        try { // bắt lỗi cho khối lệnh bên dưới
            int selected = Integer.parseInt(raw); // selected = Integer.parseInt(raw)
            return selected >= 1 && selected <= 4 ? selected : null; // trả selected >= 1 && selected <= 4 ? selected : null
        } catch (NumberFormatException e) { // nếu gặp lỗi NumberFormatException
            return null; // trả null
        }
    }

    // Hàm phụ: đọc các câu (kèm media) theo chuỗi id
    // [Luồng] Gọi từ: PlacementService.questions() dòng 237, PlacementService.submit() dòng 256
    private List<Question> load(String raw) {
        List<Long> ids = parseIds(raw); // ids = parseIds(raw) → PlacementService.parseIds() dòng 388
        if (ids.isEmpty()) return List.of(); // nếu ids rỗng -> dừng, trả kết quả
        return questions.findWithMediaByIdIn(ids); // trả kết quả của questions.findWithMediaByIdIn() → QuestionRepository.findWithMediaByIdIn() dòng 101
    }

    // Hàm phụ: "1,2,3" -> [1, 2, 3]
    // [Luồng] Gọi từ: PlacementService.questions() dòng 241, PlacementService.submit() dòng 263, PlacementService.load() dòng 381
    private static List<Long> parseIds(String raw) {
        if (raw == null || raw.isBlank()) return List.of(); // nếu raw chưa có hoặc raw trống -> dừng, trả kết quả
        return Arrays.stream(raw.split(",")).map(Long::parseLong).toList(); // trả kết quả của raw.split()
    }

    // Hàm phụ: JSON {"id": số} -> Map; lỗi -> rỗng
    // [Luồng] Gọi từ: PlacementService.review() dòng 303
    private static Map<String, Integer> readAnswers(String raw) {
        if (raw == null || raw.isBlank()) return Map.of(); // nếu raw chưa có hoặc raw trống -> dừng, trả kết quả
        try { // bắt lỗi cho khối lệnh bên dưới
            Map<?, ?> parsed = JSON.readValue(raw, Map.class); // parsed = JSON.readValue(raw, Map.class)
            Map<String, Integer> answers = new LinkedHashMap<>(); // answers = tạo mới LinkedHashMap<>
            parsed.forEach((key, value) -> { // gọi parsed.forEach()
                if (value instanceof Number number) answers.put(String.valueOf(key), number.intValue()); // nếu value instanceof Number number
            });
            return answers; // trả answers
        } catch (Exception e) { // nếu gặp lỗi Exception
            return Map.of(); // trả Map.of()
        }
    }

    // Hàm phụ: đối tượng -> JSON (lỗi -> "{}")
    // [Luồng] Gọi từ: PlacementService.submit() dòng 274
    private static String writeJson(Object value) {
        try { // bắt lỗi cho khối lệnh bên dưới
            return JSON.writeValueAsString(value); // trả JSON.writeValueAsString(value)
        } catch (Exception e) { // nếu gặp lỗi Exception
            return "{}"; // trả "{}"
        }
    }
}
