package com.hottopik.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hottopik.entity.exam.*;
import com.hottopik.repository.exam.PlacementAttemptRepository;
import com.hottopik.repository.exam.PlacementLineRepository;
import com.hottopik.repository.exam.QuestionRepository;
import com.hottopik.service.exam.ExamDomainException;
import com.hottopik.service.exam.PlacementRules;
import com.hottopik.service.exam.PlacementRules.Paper;
import com.hottopik.service.exam.QuestionTypeCatalog;
import com.hottopik.service.exam.QuestionTypeDef;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * ===================================================================================
 * PLACEMENT SERVICE – NGHIỆP VỤ BÀI KIỂM TRA TRÌNH ĐỘ ĐẦU VÀO (UC-06)
 * ===================================================================================
 * Lớp này nằm ở tầng Service: Controller gọi xuống, lớp này gọi Repository để đọc/ghi CSDL.
 * Mọi con số luật (10 câu Nghe + 10 câu Đọc, 10 điểm/câu, ngưỡng 80/140…) KHÔNG viết ở đây
 * mà nằm trong {@link PlacementRules} để một chỗ duy nhất quyết định luật.
 *
 * Các việc lớp này làm (khớp sơ đồ Report 4):
 *  - 3.2.2  editor() / save()  : Content Manager xem và lưu KHUNG ĐỀ (mỗi dạng câu lấy mấy câu).
 *  - 3.2.3  start() / questions(): Học viên bấm "Bắt đầu" → bốc ngẫu nhiên câu → tạo lượt làm bài.
 *  - 3.2.4  submit() / result(): Nộp bài → chấm điểm ở server → quy ra mức gợi ý.
 *  - 3.2.5  review()          : Xem lại từng câu: đã chọn gì, đáp án đúng là gì.
 *
 * Bảng CSDL dùng tới:
 *  - placement_lines    : khung đề (paper_code, type_code, question_count, sort_order).
 *  - placement_attempts : mỗi lượt làm bài của học viên (danh sách id câu, đáp án JSON, điểm…).
 *  - questions          : ngân hàng câu hỏi (chỉ đọc).
 * ===================================================================================
 */
@Service
public class PlacementService {

    /**
     * Gói dữ liệu của MỘT câu hỏi để hiển thị trên trang làm bài / trang xem lại.
     * no = số thứ tự câu (1..20); audio / image = đường dẫn đầy đủ tới file nghe / ảnh;
     * answer = đáp án đúng (1..4) – chỉ dùng ở trang xem lại, trang làm bài không in ra.
     */
    public record QuestionView(Long id, int no, String typeName, String skill, String instruction,
                               String prompt, List<String> options, String passage, String audio, String image,
                               String mediaBase, int answer, String explanation, String script) {
    }

    /** Một dòng trên màn hình cấu hình đề: dạng câu, số câu đang chọn, số câu đang có trong ngân hàng. */
    public record EditorRow(QuestionTypeDef type, int count, int available) {
    }

    /**
     * Toàn bộ màn hình cấu hình của một đề: danh sách dòng Nghe, dòng Đọc, tổng mỗi kỹ năng.
     * ready = true khi tổng Nghe = 10 và tổng Đọc = 10 (đề dùng được cho học viên).
     */
    public record EditorPaper(Paper paper, List<EditorRow> listening, List<EditorRow> reading,
                              int listeningCount, int readingCount, boolean ready) {
    }

    /** Kết quả hiển thị sau khi nộp: dòng điểm, phần trăm, mức gợi ý (0/1/2) và lời khuyên. */
    public record ResultView(PlacementAttempt attempt, Paper paper, String scoreLine, int percent,
                             int level, String levelLabel, String message) {
    }

    /** Một dòng trên trang xem lại: câu hỏi, đáp án học viên đã chọn (null = bỏ trống), đúng hay sai. */
    public record ReviewItem(QuestionView question, Integer selected, boolean correct) {
    }

    /** Bộ đọc/ghi JSON dùng để lưu đáp án dạng {"idCâu": đápÁn} vào cột answers_json. */
    private static final ObjectMapper JSON = new ObjectMapper();

    private final PlacementLineRepository lines;       // bảng placement_lines (khung đề)
    private final PlacementAttemptRepository attempts; // bảng placement_attempts (lượt làm bài)
    private final QuestionRepository questions;        // bảng questions (ngân hàng câu hỏi)

    /** Spring tự truyền 3 repository vào (constructor injection). */
    public PlacementService(PlacementLineRepository lines, PlacementAttemptRepository attempts, QuestionRepository questions) {
        this.lines = lines;
        this.attempts = attempts;
        this.questions = questions;
    }

    /**
     * [3.2.2 – bước 7–11] Dựng dữ liệu cho màn hình cấu hình đề Placement.
     *
     * Cách làm:
     *  1. Đọc khung đề đã lưu → bảng "MÃ_ĐỀ:MÃ_DẠNG → số câu".
     *  2. Đếm trong ngân hàng mỗi dạng đang có bao nhiêu câu dùng được (ACTIVE, thuộc nguồn đề ACTIVE)
     *     → để màn hình hiện cột "có sẵn", tránh cấu hình nhiều hơn số câu đang có.
     *  3. Ghép hai thứ trên bằng sheet() thành EditorPaper.
     *
     * @return danh sách đề (hiện chỉ có 1 đề dành cho học viên: TOPIK I).
     */
    @Transactional(readOnly = true)
    public List<EditorPaper> editor() {
        // (1) Khung đề đã lưu: khóa "TOPIK_I:L_xx" → số câu
        Map<String, Integer> saved = new HashMap<>();
        for (PlacementLine line : lines.findAll()) {
            saved.put(line.getPaperCode() + ":" + line.getTypeCode(), line.getQuestionCount());
        }
        // (2) Số câu đang có trong ngân hàng cho từng dạng (mỗi row = [mã dạng, số câu])
        Map<String, Integer> bank = new HashMap<>();
        for (Object[] row : questions.countActivePlacementPoolByType()) {
            bank.put(String.valueOf(row[0]), ((Number) row[1]).intValue());
        }
        // (3) Ghép lại thành màn hình của đề học viên
        return List.of(sheet(PlacementRules.learnerPaper(), saved, bank));
    }

    /**
     * [3.2.3 – bước 7] Lấy khung đề của MỘT đề theo mã (dùng cho trang giới thiệu bài kiểm tra).
     * Thực chất gọi lại editor() rồi lọc ra đúng đề cần.
     */
    @Transactional(readOnly = true)
    public EditorPaper paper(String paperCode) {
        Paper wanted = Paper.fromCode(paperCode);
        return editor().stream().filter(item -> item.paper() == wanted).findFirst().orElseThrow();
    }

    /**
     * [3.2.2 – bước 18–24] Lưu khung đề Placement do Content Manager cấu hình.
     *
     * Luật (kiểm trong PlacementRules.check):
     *  - Tổng câu Nghe phải = 10, tổng câu Đọc phải = 10.
     *  - Mỗi dạng 0..20 câu, không được âm (ô gõ chữ được Controller đổi thành -1 để bị bắt ở đây).
     *
     * Cách lưu: "xóa hết khung cũ rồi ghi lại khung mới". Hàm có @Transactional nên xóa + ghi
     * là MỘT khối: lỗi giữa chừng thì CSDL tự quay về như cũ (rollback).
     *
     * @param paperCode mã đề (TOPIK_I)
     * @param counts    bảng mã dạng → số câu đọc từ form
     * @throws ExamDomainException nếu vi phạm luật (Controller sẽ hiện thông báo đỏ)
     */
    @Transactional
    public void save(String paperCode, Map<String, Integer> counts) {
        Paper paper = Paper.fromCode(paperCode);
        PlacementRules.check(paper, counts);                               // sai luật → ném lỗi, không lưu gì
        Map<String, Integer> chosen = PlacementRules.normalize(paper, counts); // chỉ giữ dạng hợp lệ của đề
        lines.deleteByPaperCode(paper.name());                             // xóa khung đề cũ
        lines.flush();                                                     // ép lệnh DELETE chạy ngay, tránh trùng khóa khi INSERT
        int order = 0;
        for (QuestionTypeDef type : PlacementRules.allowed(paper)) {
            Integer count = chosen.get(type.code());
            if (count == null || count == 0) continue;                     // dạng 0 câu thì không cần lưu dòng
            PlacementLine line = new PlacementLine();
            line.setPaperCode(paper.name());
            line.setTypeCode(type.code());
            line.setQuestionCount(count);
            line.setSortOrder(order++);                                    // giữ thứ tự dạng câu như danh mục
            lines.save(line);
        }
    }

    /**
     * [3.2.3 – bước 13–28] Học viên bấm "Bắt đầu": bốc câu ngẫu nhiên và tạo một lượt làm bài.
     *
     * Các bước:
     *  1. Chỉ chấp nhận đề dành cho học viên (TOPIK I).
     *  2. Đọc khung đề, kiểm lại luật 10 + 10 (phòng khi khung đề đang lưu bị sai).
     *  3. Với từng dạng: lấy toàn bộ câu dùng được của dạng đó → trộn ngẫu nhiên → lấy N câu đầu.
     *     Kho không đủ N câu → báo lỗi; vì đang trong @Transactional nên CHƯA có gì được lưu.
     *  4. Tạo PlacementAttempt: ai làm, đề nào, danh sách id câu theo thứ tự đã bốc ("12,45,7,…").
     *  5. Lưu vào bảng placement_attempts → CSDL cấp id để Controller chuyển sang /placement/play/{id}.
     *
     * @return lượt làm bài vừa tạo (đã có id)
     */
    @Transactional
    public PlacementAttempt start(Long userId, String email, String paperCode) {
        // (1) Chỉ có một bài kiểm tra cho học viên
        Paper paper = Paper.fromCode(paperCode);
        if (paper != PlacementRules.learnerPaper()) {
            throw new ExamDomainException("Chỉ có một bài kiểm tra trình độ.");
        }
        // (2) Đọc khung đề theo thứ tự và kiểm lại luật 10 Nghe + 10 Đọc
        List<PlacementLine> plan = lines.findByPaperCodeOrderBySortOrderAsc(paper.name());
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (PlacementLine line : plan) counts.put(line.getTypeCode(), line.getQuestionCount());
        PlacementRules.check(paper, counts);

        // (3) Bốc câu cho từng dạng, đồng thời đếm số câu Nghe / Đọc
        List<Question> selected = new ArrayList<>();
        int listen = 0;
        int read = 0;
        for (PlacementLine line : plan) {
            QuestionTypeDef type = QuestionTypeCatalog.byCode(line.getTypeCode())
                    .orElseThrow(() -> new ExamDomainException("Dạng câu không còn trong danh mục."));
            // Kho câu của dạng: câu ACTIVE thuộc nguồn đề ACTIVE
            List<Question> pool = new ArrayList<>(questions.findPlacementPool(type.code()));
            if (pool.size() < line.getQuestionCount()) {
                throw new ExamDomainException("Dạng " + type.name() + " cần " + line.getQuestionCount()
                        + " câu đang kích hoạt trong ngân hàng, hiện có " + pool.size() + ".");
            }
            Collections.shuffle(pool);                                     // trộn ngẫu nhiên
            selected.addAll(pool.subList(0, line.getQuestionCount()));     // lấy N câu đầu sau khi trộn
            if (type.skill() == Skill.LISTENING) listen += line.getQuestionCount();
            else read += line.getQuestionCount();
        }
        // (4) Tạo lượt làm bài
        PlacementAttempt attempt = new PlacementAttempt();
        attempt.setUserId(userId);
        attempt.setUserEmail(email);
        attempt.setPaperCode(paper.name());
        // Lưu danh sách id câu dạng chuỗi "12,45,7" – giữ đúng thứ tự đã bốc để hiển thị 1..20
        attempt.setQuestionIds(selected.stream().map(q -> q.getId().toString()).collect(Collectors.joining(",")));
        attempt.setTotal(selected.size());
        attempt.setListenTotal(listen);
        attempt.setReadTotal(read);
        attempt.setAnswersJson("{}");                                      // chưa có đáp án nào
        // (5) Lưu xuống CSDL
        return attempts.save(attempt);
    }

    /**
     * [3.2.3 – bước 33–36] Lấy 20 câu của lượt làm bài để hiện trong phòng thi.
     * CSDL trả câu về KHÔNG theo thứ tự, nên phải xếp lại đúng thứ tự trong chuỗi questionIds
     * rồi đánh số 1..20 và đổi mỗi câu thành QuestionView.
     */
    @Transactional(readOnly = true)
    public List<QuestionView> questions(PlacementAttempt attempt) {
        // Tải tất cả câu một lần (kèm nhóm câu + file nghe/ảnh), đưa vào bảng id → câu
        Map<Long, Question> byId = load(attempt.getQuestionIds()).stream()
                .collect(Collectors.toMap(Question::getId, q -> q));
        List<QuestionView> views = new ArrayList<>();
        int no = 1;
        // Duyệt theo thứ tự đã bốc, không theo thứ tự CSDL trả về
        for (Long id : parseIds(attempt.getQuestionIds())) {
            Question question = byId.get(id);
            if (question == null) continue;                                // câu đã bị xóa khỏi ngân hàng → bỏ qua
            views.add(view(question, no++));
        }
        return views;
    }

    /**
     * [3.2.4 – bước 13–23] Nộp bài và chấm điểm. Chấm ở SERVER, theo đáp án trong CSDL.
     *
     * Công thức: điểm = số câu đúng × 10 (tối đa 20 câu × 10 = 200).
     *
     * Chống chấm lại: nếu lượt làm đã có completedAt (đã nộp) thì trả nguyên, không chấm lần hai
     * → bấm Nộp 2 lần hay F5 trang không làm đổi điểm.
     *
     * @param submitted bảng "id câu" → "đáp án (1..4)" đọc từ form (Controller đã cắt tiền tố answer_)
     */
    @Transactional
    public PlacementAttempt submit(PlacementAttempt attempt, Map<String, String> submitted) {
        if (attempt.getCompletedAt() != null) return attempt;              // đã nộp rồi → không chấm lại
        // Đáp án đúng lấy từ CSDL, không tin dữ liệu trình duyệt gửi lên
        Map<Long, Question> byId = load(attempt.getQuestionIds()).stream()
                .collect(Collectors.toMap(Question::getId, q -> q));
        Map<String, Integer> answers = new LinkedHashMap<>();              // đáp án học viên chọn, để lưu JSON
        int correct = 0;
        int listenCorrect = 0;
        int readCorrect = 0;
        for (Long id : parseIds(attempt.getQuestionIds())) {
            // parseAnswer chỉ nhận 1..4; giá trị khác (rỗng, chữ, 5…) coi như bỏ trống = null
            Integer selected = parseAnswer(submitted.get(String.valueOf(id)));
            if (selected != null) answers.put(id.toString(), selected);
            Question question = byId.get(id);
            // Bỏ trống hoặc sai → không cộng điểm
            if (question == null || selected == null || question.getAnswerIndex() != selected) continue;
            correct++;
            if (question.getSkill() == Skill.LISTENING) listenCorrect++;
            else if (question.getSkill() == Skill.READING) readCorrect++;
        }
        attempt.setAnswersJson(writeJson(answers));                        // ví dụ {"12":3,"45":1}
        attempt.setCorrectCount(correct);
        attempt.setListenCorrect(listenCorrect);
        attempt.setReadCorrect(readCorrect);
        attempt.setPoints(PlacementRules.points(correct));                 // điểm = đúng × 10
        attempt.setCompletedAt(LocalDateTime.now());                       // đánh dấu đã nộp → "khóa" lượt làm
        return attempts.save(attempt);
    }

    /**
     * [3.2.4 – bước 28–32] Quy điểm ra kết quả để hiển thị.
     * Mức gợi ý (PlacementRules.suggestedLevel): điểm ≥ 140 → mức 2, ≥ 80 → mức 1, còn lại → mức 0.
     * Mức 0–1 gợi ý lộ trình TOPIK I, mức 2 gợi ý TOPIK II.
     */
    @Transactional(readOnly = true)
    public ResultView result(PlacementAttempt attempt) {
        Paper paper = Paper.fromCode(attempt.getPaperCode());
        int level = PlacementRules.suggestedLevel(paper, attempt.getPoints());
        String message = PlacementRules.advice(attempt.getPoints());
        return new ResultView(attempt, paper,
                PlacementRules.scoreLine(attempt.getCorrectCount(), attempt.getTotal(), attempt.getPoints()),
                PlacementRules.percent(attempt.getPoints()),
                level, PlacementRules.levelLabel(level), message);
    }

    /**
     * [3.2.5 – bước 11–14] Dữ liệu trang "Xem chi tiết bài làm".
     * Đọc lại đáp án đã lưu (JSON) + tải lại câu hỏi; KHÔNG chấm lại.
     */
    @Transactional(readOnly = true)
    public List<ReviewItem> review(PlacementAttempt attempt) {
        Map<String, Integer> picked = readAnswers(attempt.getAnswersJson());
        List<ReviewItem> rows = new ArrayList<>();
        for (QuestionView question : questions(attempt)) {
            Integer selected = picked.get(String.valueOf(question.id()));  // null = học viên bỏ trống
            rows.add(new ReviewItem(question, selected, selected != null && selected == question.answer()));
        }
        return rows;
    }

    /** Tìm lượt làm bài theo id; không có → lỗi "Không tìm thấy bài kiểm tra." */
    public PlacementAttempt require(Long id) {
        return attempts.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy bài kiểm tra."));
    }

    /**
     * Ghép khung đề đã lưu + số câu trong ngân hàng thành một màn hình cấu hình.
     * Chia dòng vào cột Nghe / Đọc, cộng tổng mỗi cột, bật ready khi đủ đúng 10 + 10.
     */
    private static EditorPaper sheet(Paper paper, Map<String, Integer> saved, Map<String, Integer> bank) {
        List<EditorRow> listening = new ArrayList<>();
        List<EditorRow> reading = new ArrayList<>();
        int listen = 0;
        int read = 0;
        for (QuestionTypeDef type : PlacementRules.allowed(paper)) {
            int count = saved.getOrDefault(paper.name() + ":" + type.code(), 0);        // số câu đã cấu hình
            EditorRow row = new EditorRow(type, count, bank.getOrDefault(type.code(), 0)); // kèm số câu có sẵn
            if (type.skill() == Skill.LISTENING) {
                listening.add(row);
                listen += count;
            } else if (type.skill() == Skill.READING) {
                reading.add(row);
                read += count;
            }
        }
        boolean ready = listen == PlacementRules.SKILL_QUOTA && read == PlacementRules.SKILL_QUOTA;
        return new EditorPaper(paper, listening, reading, listen, read, ready);
    }

    /**
     * Đổi một entity Question thành QuestionView để đưa ra giao diện.
     * File nghe / ảnh nằm theo nhóm câu (QuestionGroup); đường dẫn được ghép dạng
     * /placement/media/{idNguồnĐề}/{tênFile} để PlacementController.media() trả file.
     */
    private static QuestionView view(Question question, int no) {
        QuestionGroup group = question.getGroup();
        QuestionTypeDef type = QuestionTypeCatalog.byCode(question.getTypeCode()).orElse(null);
        String audio = group == null ? null : group.getAudioFile();
        String image = group == null ? null : group.getImageFile();
        String mediaBase = group != null && group.getSource() != null ? "/placement/media/" + group.getSource().getId() + "/" : null;
        return new QuestionView(question.getId(), no,
                type == null ? question.getTypeCode() : type.name(),
                question.getSkill().getLabel(),
                type == null ? "" : type.instructionKo(),
                question.getPromptKo(),
                question.options(),
                group == null ? null : group.getPassageKo(),
                audio == null || mediaBase == null ? null : mediaBase + audio,
                image == null || mediaBase == null ? null : mediaBase + image,
                mediaBase,
                question.getAnswerIndex(),
                question.getExplanationVi() == null ? "" : question.getExplanationVi(),
                group == null || group.getScriptKo() == null ? "" : group.getScriptKo());
    }

    /** Đọc đáp án trên form: chỉ nhận số 1..4, mọi giá trị khác trả null (coi như bỏ trống). */
    private static Integer parseAnswer(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            int selected = Integer.parseInt(raw);
            return selected >= 1 && selected <= 4 ? selected : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Tải các câu theo chuỗi id "12,45,7" trong một lần truy vấn (kèm nhóm câu và media). */
    private List<Question> load(String raw) {
        List<Long> ids = parseIds(raw);
        if (ids.isEmpty()) return List.of();
        return questions.findWithMediaByIdIn(ids);
    }

    /** Tách chuỗi "12,45,7" thành danh sách số [12, 45, 7]. */
    private static List<Long> parseIds(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split(",")).map(Long::parseLong).toList();
    }

    /** Đọc chuỗi JSON đáp án {"12":3} thành bảng; JSON hỏng thì trả bảng rỗng (không làm sập trang). */
    private static Map<String, Integer> readAnswers(String raw) {
        if (raw == null || raw.isBlank()) return Map.of();
        try {
            Map<?, ?> parsed = JSON.readValue(raw, Map.class);
            Map<String, Integer> answers = new LinkedHashMap<>();
            parsed.forEach((key, value) -> {
                if (value instanceof Number number) answers.put(String.valueOf(key), number.intValue());
            });
            return answers;
        } catch (Exception e) {
            return Map.of();
        }
    }

    /** Ghi một đối tượng thành chuỗi JSON; lỗi thì trả "{}". */
    private static String writeJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }
}
