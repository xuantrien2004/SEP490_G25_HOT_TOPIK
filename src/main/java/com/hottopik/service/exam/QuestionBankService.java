package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.*; // Entity câu hỏi, nhóm, đề Viết, enum...
import com.hottopik.repository.exam.ExamItemRepository; // Repository vị trí câu trong đề
import com.hottopik.repository.exam.QuestionRepository; // Repository câu hỏi
import com.hottopik.repository.exam.WritingPromptRepository; // Repository đề Viết
import com.hottopik.service.AdminSystemService; // Dịch vụ nhật ký (audit log)
import jakarta.persistence.criteria.Predicate; // Điều kiện truy vấn động (Criteria API)
import org.springframework.data.domain.Page; // Trang dữ liệu
import org.springframework.data.domain.PageRequest; // Yêu cầu phân trang
import org.springframework.data.domain.Sort; // Sắp xếp
import org.springframework.data.jpa.domain.Specification; // Truy vấn động Spring Data
import org.springframework.stereotype.Service; // Spring Bean
import org.springframework.transaction.annotation.Transactional; // Transaction

import java.util.*; // List, Map...

// Lớp QuestionBankService: ngân hàng câu hỏi (BRD 10.2). Không xoá cứng: chỉ Ẩn / Hiện lại.
// Gọi từ controller trang /content/questions của Content Manager: tìm kiếm, xem chi tiết, sửa câu/câu Viết, ẩn/hiện, đổi mục đích, thao tác hàng loạt.
@Service // Spring Bean
public class QuestionBankService {

    public static final int PAGE_SIZE = 10; // Số câu Nghe/Đọc mỗi trang ở Ngân hàng câu hỏi (≈ 1 màn hình, thống nhất 10/trang với các trang khác)
    public static final int WRITING_PAGE_SIZE = 10; // Số đề Viết mỗi trang ở Ngân hàng câu hỏi (phân trang riêng, tham số wpage)

    public record Filter(Track track, Skill skill, String typeCode, Integer zone, Long sourceId, // Record Filter: bộ lọc tìm kiếm (track, kỹ năng, mã dạng, vùng, nguồn đề, mục đích, độ khó, trạng thái, từ khóa)
                         QuestionPurpose purpose, String difficulty, QuestionStatus status, String q) {
    }

    public record Usage(Long examId, String examName, String status) { // Record Usage: đề thi đang dùng câu (id, tên, trạng thái)
    }

    public record BulkResult(int applied) { // khai báo record BulkResult
    }

    private final QuestionRepository questions; // Repository câu hỏi
    private final WritingPromptRepository writingPrompts; // Repository đề Viết
    private final ExamItemRepository examItems; // Repository vị trí câu trong đề
    private final AdminSystemService audit; // Ghi audit log
    private final com.hottopik.service.QuestionCorrectionService corrections; // Dịch vụ ghi lịch sử sửa câu (để tính lại điểm)
    private final com.hottopik.repository.exam.QuestionGroupRepository groups; // Repository nhóm câu
    private final com.hottopik.repository.exam.MediaAssetRepository media; // Repository media

    // Constructor: Spring tiêm phụ thuộc
    // [Luồng] Constructor: Spring tự tạo bean QuestionBankService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public QuestionBankService(QuestionRepository questions, WritingPromptRepository writingPrompts,
                               ExamItemRepository examItems, AdminSystemService audit, com.hottopik.service.QuestionCorrectionService corrections, com.hottopik.repository.exam.QuestionGroupRepository groups, com.hottopik.repository.exam.MediaAssetRepository media) { // examItems = các mục đề thi; audit = nhật ký; corrections = corrections; groups = nhóm; media = media
        this.questions = questions; // Gán
        this.writingPrompts = writingPrompts; // Gán
        this.examItems = examItems; // Gán
        this.audit = audit; // Gán
        this.corrections = corrections; // Gán
        this.groups=groups; this.media=media; // Gán nhóm và media
    }

    // ===== TÌM KIẾM CÂU HỎI (phân trang) =====
    // [Luồng] Gọi từ: ContentExamController.questions() dòng 1712
    @Transactional(readOnly = true) // Chỉ đọc
    public Page<Question> search(Filter f, int page) {
        Page<Question> result = questions.findAll(spec(f), // Truy vấn theo điều kiện động spec(f) → QuestionBankService.spec() dòng 71
                PageRequest.of(Math.max(page, 0), PAGE_SIZE, Sort.by("id").ascending())); // Trang page, PAGE_SIZE câu, sắp theo id
        result.forEach(q -> { // Nạp sẵn nguồn đề và nhóm (tránh lỗi lazy loading khi render view)
            if (q.getSource() != null) q.getSource().getName(); // Chạm vào nguồn đề
            if (q.getGroup() != null) q.getGroup().getSize(); // Chạm vào nhóm
        });
        return result; // Trả trang kết quả
    }

    // Hàm phụ: dựng điều kiện truy vấn động từ bộ lọc
    // [Luồng] Gọi từ: QuestionBankService.search() dòng 60
    static Specification<Question> spec(Filter f) {
        return (root, query, cb) -> { // Lambda (root: bảng Question, query, cb: CriteriaBuilder)
            List<Predicate> ps = new ArrayList<>(); // Danh sách điều kiện
            if (f.track() != null) ps.add(cb.equal(root.get("track"), f.track())); // Lọc track
            if (f.skill() != null) ps.add(cb.equal(root.get("skill"), f.skill())); // Lọc kỹ năng
            if (f.typeCode() != null && !f.typeCode().isBlank()) { // Có lọc mã dạng
                String code = f.typeCode().trim().toUpperCase(Locale.ROOT); // Mã viết hoa
                if (code.startsWith("TPL")) { // Là mã khuôn TPL
                    List<String> official = QuestionTemplateCatalog.typeCodes(code); // Các mã dạng chuẩn dùng khuôn này → QuestionTemplateCatalog.typeCodes() dòng 145
                    List<Predicate> either = new ArrayList<>(); // Điều kiện "hoặc"
                    either.add(cb.equal(root.get("templateCode"), code)); // Đúng mã khuôn
                    if (!official.isEmpty()) either.add(root.get("typeCode").in(official)); // Hoặc thuộc các mã dạng
                    ps.add(cb.or(either.toArray(Predicate[]::new))); // Gộp OR
                } else { // Là mã dạng chuẩn
                    ps.add(cb.equal(root.get("typeCode"), code)); // Đúng mã dạng
                }
            }
            if (f.sourceId() != null) ps.add(cb.equal(root.get("source").get("id"), f.sourceId())); // Lọc nguồn đề
            if (f.purpose() != null) ps.add(cb.equal(root.get("purpose"), f.purpose())); // Lọc mục đích
            if (f.status() != null) ps.add(cb.equal(root.get("status"), f.status())); // Lọc trạng thái
            if (f.q() != null && !f.q().isBlank()) { // Có từ khóa
                String like = "%" + f.q().trim().toLowerCase(Locale.ROOT) + "%"; // Mẫu LIKE
                ps.add(cb.or( // Tìm trong mã, câu hỏi, 4 lựa chọn, giải thích
                        cb.like(cb.lower(root.get("code")), like),
                        cb.like(cb.lower(root.get("promptKo")), like), // gọi cb.like()
                        cb.like(cb.lower(root.get("option1")), like), // gọi cb.like()
                        cb.like(cb.lower(root.get("option2")), like), // gọi cb.like()
                        cb.like(cb.lower(root.get("option3")), like), // gọi cb.like()
                        cb.like(cb.lower(root.get("option4")), like), // gọi cb.like()
                        cb.like(cb.lower(root.get("explanationVi")), like))); // gọi cb.like()
            }
            return cb.and(ps.toArray(Predicate[]::new)); // Gộp AND tất cả điều kiện
        };
    }

    // ===== CHI TIẾT 1 CÂU (JSON cho modal) =====
    // [Luồng] Gọi từ: ContentExamController.questionDetail() dòng 1759, ContentExamController.updateQuestion() dòng 1849
    @Transactional(readOnly = true) // Chỉ đọc
    public Map<String, Object> detail(Long id) {
        Question q = get(id); // Lấy câu → QuestionBankService.get() dòng 166
        QuestionGroup g = q.getGroup(); // Nhóm của câu
        String mold = displayTemplate(q.getTemplateCode(), q.getTypeCode()); // Mã khuôn hiển thị → QuestionBankService.displayTemplate() dòng 417
        String moldName = templateName(mold); // Tên khuôn → QuestionBankService.templateName() dòng 425
        Map<String, Object> m = new LinkedHashMap<>(); // Map kết quả
        m.put("id", q.getId()); // Id
        m.put("code", q.getCode()); // Mã
        m.put("track", q.getTrack().getLabel()); // Track
        m.put("skill", q.getSkill().getLabel()); // Kỹ năng
        m.put("typeCode", mold); // Mã khuôn
        m.put("typeName", moldName); // Tên khuôn
        m.put("originalNo", q.getOriginalNo()); // Số câu gốc
        m.put("source", q.getSource() != null ? q.getSource().getName() : null); // Tên nguồn đề
        m.put("sourceId", q.getSource() != null ? q.getSource().getId() : null); // Id nguồn đề
        m.put("purpose", q.getPurpose().name()); // Mục đích
        m.put("status", q.getStatus().name()); // Trạng thái
        m.put("hiddenReason", q.getHiddenReason()); // Lý do ẩn
        List<String> opts = q.options(); // 4 lựa chọn → Question.options() dòng 126
        boolean imageChoice = opts.stream().anyMatch(MediaStorageService::isImage) // Lựa chọn là ảnh? → MediaStorageService.isImage() dòng 228
                || QuestionTemplateCatalog.all().stream() // Hoặc khuôn là chọn tranh → QuestionTemplateCatalog.all() dòng 133
                .anyMatch(s -> s.code().equals(mold) && s.displayMode() == DisplayMode.IMAGE_CHOICE);
        List<Boolean> optionImages = opts.stream().map(MediaStorageService::isImage).toList(); // Từng lựa chọn có phải ảnh → MediaStorageService.isImage() dòng 228
        List<String> sourceImages = q.getSource() == null ? List.of() // Danh sách ảnh trong nguồn đề (để chọn khi sửa)
                : media.findBySourceIdOrderByFilenameAsc(q.getSource().getId()).stream() // → MediaAssetRepository.findBySourceIdOrderByFilenameAsc() dòng 13
                .filter(a -> a.getKind() == MediaKind.IMAGE) // lọc phần tử
                .map(MediaAsset::getFilename) // chuyển đổi từng phần tử
                .toList(); // ra danh sách
        m.put("promptKo", q.getPromptKo()); // Câu hỏi
        m.put("options", opts); // Lựa chọn
        m.put("imageChoice", imageChoice); // Có chọn tranh
        m.put("optionImages", optionImages); // Lựa chọn nào là ảnh
        m.put("sourceImages", sourceImages); // Ảnh có sẵn
        m.put("answer", q.getAnswerIndex()); // Đáp án
        m.put("explanationVi", q.getExplanationVi()); // Giải thích
        m.put("causeHint", q.getCauseHint()); // Gợi ý nguyên nhân sai
        m.put("correctRate", q.correctRate()); // Tỉ lệ làm đúng → Question.correctRate() dòng 137
        m.put("attempts", q.getStatsAttempts()); // Số lượt làm
        m.put("groupSize", g == null ? 1 : g.getSize()); // Số câu trong nhóm
        m.put("groupCodes", g == null ? List.of(q.getCode()) : g.getQuestions().stream().map(Question::getCode).toList()); // Mã các câu cùng nhóm
        m.put("scriptKo", g == null ? null : g.getScriptKo()); // Phụ đề
        m.put("passageKo", g == null ? null : g.getPassageKo()); // Đoạn văn
        m.put("audioFile", g == null ? null : g.getAudioFile()); // File nghe
        m.put("imageFile", g == null ? null : g.getImageFile()); // Ảnh
        m.put("usages", usages(id)); // Các đề đang dùng câu → QuestionBankService.usages() dòng 159
        return m; // Trả map
    }

    // ===== ĐỀ THI ĐANG DÙNG CÂU =====
    // [Luồng] Gọi từ: QuestionBankService.detail() dòng 153
    public List<Usage> usages(Long questionId) {
        return examItems.findExamUsages(questionId).stream() // Gọi ExamItemRepository.findExamUsages() dòng 16: [id đề, tên, trạng thái]
                .map(r -> new Usage((Long) r[0], (String) r[1], String.valueOf(r[2]))).distinct().toList(); // Đổi thành Usage, bỏ trùng
    }

    // ===== LẤY 1 CÂU =====
    // [Luồng] Gọi từ: QuestionBankService.detail() dòng 110, QuestionBankService.update() dòng 239, QuestionBankService.setHidden() dòng 300, QuestionBankService.setPurpose() dòng 319
    public Question get(Long id) {
        return questions.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy câu hỏi #" + id + ".")); // Không có -> lỗi
    }

    // ===== CHI TIẾT 1 CÂU VIẾT (JSON cho modal) =====
    // [Luồng] Gọi từ: ContentExamController.writingQuestionDetail() dòng 1775, ContentExamController.updateWritingQuestion() dòng 1792
    @Transactional(readOnly = true) // Chỉ đọc
    public Map<String, Object> writingDetail(Long id) {
        WritingPrompt p = writingPrompts.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy câu Viết.")); // Lấy đề Viết
        Map<String, Object> detail = new LinkedHashMap<>(); // Map kết quả
        detail.put("id", p.getId()); detail.put("code", p.getCode()); detail.put("no", p.getNo()); // Id, mã, số câu
        detail.put("promptKo", p.getPromptKo()); detail.put("keys1", p.getKeys1()); detail.put("keys2", p.getKeys2()); // Đề bài, đáp án ㉠, ㉡
        detail.put("chartJson", p.getChartJson()); detail.put("chartImage", p.getChartImage()); // Biểu đồ JSON, ảnh biểu đồ
        detail.put("modelAnswer", p.getModelAnswer()); detail.put("rubricNote", p.getRubricNote()); // Bài mẫu, tiêu chí chấm
        detail.put("source", p.getSource() == null ? null : p.getSource().getName()); // Tên nguồn đề
        detail.put("sourceId", p.getSource() == null ? null : p.getSource().getId()); // Id nguồn đề
        return detail; // Trả map
    }

    // ===== SỬA CÂU VIẾT =====
    // [Luồng] Gọi từ: ContentExamController.updateWritingQuestion() dòng 1799
    @Transactional // Transaction (JPA tự lưu khi commit)
    public void updateWriting(Long id, WritingPrompt form, Actor actor) {
        requireContent(actor); // Chỉ Content Manager → QuestionBankService.requireContent() dòng 457
        WritingPrompt p = writingPrompts.findForUpdate(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy câu Viết.")); // Khóa dòng để sửa → WritingPromptRepository.findForUpdate() dòng 16
        String[] values = {form.getPromptKo(), form.getKeys1(), form.getKeys2(), form.getChartJson(), form.getChartImage(), form.getModelAnswer(), form.getRubricNote()}; // Các giá trị form
        int[] limits = {4000, 1000, 1000, 2000, 255, 4000, 2000}; // Giới hạn độ dài tương ứng
        for (int i = 0; i < values.length; i++) // Kiểm tra độ dài
            if (values[i] != null && values[i].length() > limits[i]) throw new ExamDomainException("Nội dung vượt quá độ dài cho phép.");
        if (p.getNo() <= 52 && (form.getKeys1() == null || form.getKeys1().isBlank() || form.getKeys2() == null || form.getKeys2().isBlank())) // Câu 51-52 bắt buộc đủ ㉠ và ㉡
            throw new ExamDomainException("Câu 51–52 cần đáp án cho cả hai chỗ trống.");
        if (form.getChartJson() != null && !form.getChartJson().isBlank()) { // Có biểu đồ JSON
            try { // bắt lỗi cho khối lệnh bên dưới
                if (!new com.fasterxml.jackson.databind.ObjectMapper().readTree(form.getChartJson()).isArray()) // Phải là mảng JSON
                    throw new ExamDomainException("Dữ liệu biểu đồ phải là một mảng JSON.");
            } catch (java.io.IOException ex) { throw new ExamDomainException("Dữ liệu biểu đồ không hợp lệ."); } // JSON lỗi
        }
        String image = form.getChartImage() == null || form.getChartImage().isBlank() ? null : form.getChartImage().trim(); // Ảnh biểu đồ mới (trống -> null)
        boolean imageChanged = !Objects.equals(image, p.getChartImage()); // Ảnh có đổi?
        if (imageChanged && image != null && (p.getSource() == null || media.findBySourceIdAndFilename(p.getSource().getId(), image) // Ảnh mới phải có trong nguồn đề → MediaAssetRepository.findBySourceIdAndFilename() dòng 16
                .filter(a -> a.getKind() == MediaKind.IMAGE).isEmpty())) throw new ExamDomainException("Không tìm thấy ảnh trong nguồn đề của câu Viết.");
        var before = corrections.snapshot(p); // Ảnh chụp trạng thái trước khi sửa (cho lịch sử) → QuestionCorrectionService.snapshot() dòng 64
        boolean keysChanged = p.getNo() <= 52 && (!Objects.equals(p.getKeys1(), form.getKeys1()) || !Objects.equals(p.getKeys2(), form.getKeys2())); // Đáp án có đổi?
        p.setPromptKo(Objects.toString(form.getPromptKo(), "").trim()); // Đề bài
        if (p.getNo() <= 52) { p.setKeys1(form.getKeys1()); p.setKeys2(form.getKeys2()); } // Đáp án ㉠, ㉡ (câu 51-52)
        p.setChartImage(image); p.setChartJson(form.getChartJson()); // Ảnh và biểu đồ
        p.setModelAnswer(Objects.toString(form.getModelAnswer(), "").trim()); p.setRubricNote(form.getRubricNote()); // Bài mẫu, tiêu chí
        corrections.recordWriting(p, before, null, imageChanged ? "IMAGE" : keysChanged ? "ANSWER" : "CONTENT", "Content Manager cập nhật câu Viết."); // Gọi QuestionCorrectionService.recordWriting() dòng 91: ghi lịch sử sửa (loại IMAGE/ANSWER/CONTENT)
        log(actor, "UPDATE_WRITING_QUESTION", "Sửa câu Viết " + p.getCode(), // Ghi audit log → QuestionBankService.log() dòng 465
                "/content/questions?q=" + p.getCode() + "&openWritingId=" + p.getId());
    }

    // ===== SỬA CÂU TRẮC NGHIỆM (bản rút gọn) =====
    @Transactional // Transaction
    // Sửa MC dùng chung: bắt buộc CM, đủ 4 phương án khác nhau và đáp án 1..4; đổi đáp án cần lý do ít nhất 5 ký tự.
    // Gán lại nội dung/giải thích, tính contentHash và audit; entity trong transaction được JPA lưu qua dirty checking.
    // [Luồng] Gọi từ: ContentExamController.updateTemplate() dòng 307, ContentExamController.updateQuestion() dòng 1899, QuestionReportService.updateMcAndResolve() dòng 430
    public void update(Long id, String prompt, List<String> options, Integer answer, String explanation, String reason, Actor actor) {
        update(id,prompt,options,answer,explanation,reason,actor,null,"CONTENT","RECALCULATE"); // Gọi bản đầy đủ (loại CONTENT, tính lại điểm) → QuestionBankService.update() dòng 229
    }
    // Bản có reportId (sửa từ báo lỗi), loại sửa và chính sách điểm
    // [Luồng] Gọi từ: QuestionBankService.update() dòng 224
    @Transactional
    public void update(Long id, String prompt, List<String> options, Integer answer, String explanation, String reason, Actor actor, Long reportId, String correctionType, String scorePolicy) { // hàm update: cập nhật
        update(id,prompt,options,answer,explanation,reason,actor,reportId,correctionType,scorePolicy,null); // Gọi bản đầy đủ không đổi nhóm → QuestionBankService.update() dòng 237
    }
    public record GroupChange(String passage,String script,String image,String audio) {} // Record GroupChange: thay đổi tài nguyên nhóm (đoạn văn, phụ đề, ảnh, file nghe)
    // ===== SỬA CÂU TRẮC NGHIỆM (bản đầy đủ) =====
    // reportId: báo lỗi liên quan (nếu có); correctionType: CONTENT/ANSWER/IMAGE/AUDIO; scorePolicy: cách xử lý điểm cũ (VD RECALCULATE)
    // [Luồng] Gọi từ: QuestionBankService.update() dòng 230, ContentExamController.updateQuestion() dòng 1899, QuestionReportService.updateMcAndResolve() dòng 430
    @Transactional // Transaction
    public void update(Long id, String prompt, List<String> options, Integer answer, String explanation, String reason, Actor actor, Long reportId, String correctionType, String scorePolicy, GroupChange groupChange) {
        requireContent(actor); // Chỉ Content Manager → QuestionBankService.requireContent() dòng 457
        Question existing=get(id); // Lấy câu → QuestionBankService.get() dòng 166
        QuestionGroup group=groups.findForUpdate(existing.getGroup().getId()).orElseThrow(); // Khóa nhóm → QuestionGroupRepository.findForUpdate() dòng 12
        List<Question> groupQuestions=group.getQuestions().stream().sorted(Comparator.comparing(Question::getId)).map(q -> questions.findForUpdate(q.getId()).orElseThrow()).toList(); // Khóa các câu cùng nhóm (theo id) → QuestionRepository.findForUpdate() dòng 19
        Question q=groupQuestions.stream().filter(it->id.equals(it.getId())).findFirst().orElseThrow(); // Câu đang sửa
        Map<Long,com.hottopik.service.QuestionReportService.ReportQuestion> originals=new LinkedHashMap<>(); // Id câu -> ảnh chụp trước khi sửa
        groupQuestions.forEach(it->originals.put(it.getId(),corrections.snapshot(it))); // Chụp trạng thái từng câu → QuestionCorrectionService.snapshot() dòng 64
        if(groupChange!=null) { // Có thay đổi tài nguyên nhóm
            String image=groupChange.image()==null?group.getImageFile():groupChange.image().trim(); // Ảnh mới (null = giữ)
            String audio=groupChange.audio()==null?group.getAudioFile():groupChange.audio().trim(); // File nghe mới
            boolean imageChanged=!Objects.toString(image,"").equals(Objects.toString(group.getImageFile(),"")); // Ảnh có đổi?
            boolean audioChanged=!Objects.toString(audio,"").equals(Objects.toString(group.getAudioFile(),"")); // File nghe có đổi?
            if(imageChanged)validateMedia(group,image,MediaKind.IMAGE); // Hàm phụ validateMedia(): file phải có trong nguồn đề → QuestionBankService.validateMedia() dòng 290
            if(audioChanged)validateMedia(group,audio,MediaKind.AUDIO); // Kiểm tra file nghe → QuestionBankService.validateMedia() dòng 290
            if(groupChange.passage()!=null && groupChange.passage().length()>4000 || groupChange.script()!=null && groupChange.script().length()>4000)throw new ExamDomainException("Đoạn văn và phụ đề tối đa 4000 ký tự."); // Đoạn văn / phụ đề tối đa 4000
            if(groupChange.passage()!=null)group.setPassageKo(groupChange.passage().isBlank()?null:groupChange.passage().trim()); // Cập nhật đoạn văn
            if(groupChange.script()!=null)group.setScriptKo(groupChange.script().isBlank()?null:groupChange.script().trim()); // Cập nhật phụ đề
            if(imageChanged)correctionType="IMAGE"; // Đổi ảnh -> loại sửa IMAGE
            if(audioChanged)correctionType="AUDIO"; // Đổi nghe -> loại sửa AUDIO
            group.setImageFile(image==null||image.isBlank()?null:image);group.setAudioFile(audio==null||audio.isBlank()?null:audio); // Gán ảnh và file nghe
        }
        if (prompt == null || prompt.isBlank()) prompt = ""; // Câu hỏi trống -> ""
        if (options == null || options.size() != 4 || options.stream().anyMatch(o -> o == null || o.isBlank())) { // Thiếu lựa chọn
            throw new ExamDomainException("Cần đủ 4 phương án."); // báo lỗi: Cần đủ 4 phương án.
        }
        if (options.stream().map(ExamImportValidator::normalize).distinct().count() < 4) { // Lựa chọn trùng (sau chuẩn hóa) → ExamImportValidator.normalize() dòng 642
            throw new ExamDomainException("Các phương án không được trùng nhau."); // báo lỗi: Các phương án không được trùng nhau.
        }
        if (answer == null || answer < 1 || answer > 4) throw new ExamDomainException("Đáp án phải là 1–4."); // Đáp án ngoài 1..4
        boolean answerChanged = answer != q.getAnswerIndex(); // Đáp án có đổi?
        if (answerChanged && (reason == null || reason.trim().length() < 5)) { // Đổi đáp án mà thiếu lý do
            throw new ExamDomainException("Đổi đáp án cần nhập lý do (ít nhất 5 ký tự)."); // báo lỗi: Đổi đáp án cần nhập lý do (ít nhất 5 ký tự).
        }
        q.setPromptKo(prompt.trim()); // Câu hỏi
        q.setOption1(options.get(0).trim()); // Lựa chọn 1
        q.setOption2(options.get(1).trim()); // Lựa chọn 2
        q.setOption3(options.get(2).trim()); // Lựa chọn 3
        q.setOption4(options.get(3).trim()); // Lựa chọn 4
        q.setAnswerIndex(answer); // Đáp án
        q.setExplanationVi(explanation == null || explanation.isBlank() ? null : explanation.trim()); // Giải thích
        q.setContentHash(ExamImportValidator.contentHash(q.getPromptKo(), q.getGroup().getPassageKo(), // Băm lại nội dung → ExamImportValidator.contentHash() dòng 649
                q.getGroup().getScriptKo(), q.options().toArray(String[]::new))); // → Question.options() dòng 126
        for(Question affected:groupQuestions) { // Cập nhật mọi câu trong nhóm
            affected.setContentHash(ExamImportValidator.contentHash(affected.getPromptKo(), group.getPassageKo(),group.getScriptKo(),affected.options().toArray(String[]::new))); // Băm lại → ExamImportValidator.contentHash() dòng 655 → Question.options() dòng 126
            corrections.record(affected,originals.get(affected.getId()),affected.getId().equals(id)?reportId:null,correctionType,scorePolicy,reason); // Gọi QuestionCorrectionService.record() dòng 85: ghi lịch sử sửa và xử lý điểm
        }
        log(actor, "UPDATE_QUESTION", "Sửa câu " + q.getCode() + (answerChanged ? " (đổi đáp án → " + answer + ": " + reason.trim() + ")" : ""), // Ghi audit log → QuestionBankService.log() dòng 465
                "/content/questions?q=" + q.getCode() + "&openQuestionId=" + q.getId());
    }

    // Hàm phụ: file media phải tồn tại trong nguồn đề và đúng loại
    // [Luồng] Gọi từ: QuestionBankService.update() dòng 250, 251
    private void validateMedia(QuestionGroup group,String filename,MediaKind kind) {
        if(filename==null || filename.isBlank())return; // Trống -> bỏ qua
        if(group.getSource()==null || media.findBySourceIdAndFilename(group.getSource().getId(),filename).filter(a->a.getKind()==kind).isEmpty())throw new ExamDomainException("Không tìm thấy file "+filename+" trong nguồn đề."); // Không có -> lỗi → MediaAssetRepository.findBySourceIdAndFilename() dòng 16
    }

    // ===== ẨN / HIỆN 1 CÂU =====
    // [Luồng] Gọi từ: ContentExamController.questionStatus() dòng 1940
    @Transactional // Transaction
    public void setHidden(Long id, boolean hidden, String reason, Actor actor) {
        requireContent(actor); // Chỉ Content Manager → QuestionBankService.requireContent() dòng 457
        Question q = get(id); // Lấy câu → QuestionBankService.get() dòng 166
        if (hidden) { // Ẩn
            requireReason(reason); // Bắt buộc lý do → QuestionBankService.requireReason() dòng 451
            q.setStatus(QuestionStatus.HIDDEN); // HIDDEN
            q.setHiddenReason(reason.trim()); // Lý do ẩn
        } else { // Hiện lại
            q.setStatus(QuestionStatus.ACTIVE); // ACTIVE
            q.setHiddenReason(null); // Xóa lý do
        }
        log(actor, hidden ? "HIDE_QUESTION" : "SHOW_QUESTION", (hidden ? "Ẩn câu " : "Hiện lại câu ") + q.getCode() // Ghi audit log → QuestionBankService.log() dòng 465
                + (hidden ? " — " + reason.trim() : ""),
                "/content/questions?q=" + q.getCode() + "&openQuestionId=" + q.getId()); // tiếp chuỗi của dòng trên
    }

    // ===== ĐỔI MỤC ĐÍCH CÂU (Luyện tập / Thi) =====
    // [Luồng] Gọi từ: ContentExamController.questionPurpose() dòng 1957
    @Transactional // Transaction
    public void setPurpose(Long id, QuestionPurpose purpose, Actor actor) {
        requireContent(actor); // Chỉ Content Manager → QuestionBankService.requireContent() dòng 457
        Question q = get(id); // Lấy câu → QuestionBankService.get() dòng 166
        if (q.getPurpose() == QuestionPurpose.ASSESSMENT || purpose == QuestionPurpose.ASSESSMENT) { // Câu kiểm tra trình độ không được đổi
            throw new ExamDomainException("Câu dành cho kiểm tra trình độ không chuyển mục đích được."); // báo lỗi: Câu dành cho kiểm tra trình độ không chuyển mục đ…
        }
        q.setPurpose(purpose); // Gán mục đích
        log(actor, "SET_QUESTION_PURPOSE", "Đổi mục đích câu " + q.getCode() + " → " + (purpose == QuestionPurpose.EXAM ? "Thi" : "Luyện"), // Ghi audit log → QuestionBankService.log() dòng 465
                "/content/questions?q=" + q.getCode() + "&openQuestionId=" + q.getId());
    }

    // ===== THAO TÁC HÀNG LOẠT =====
    // action: hide / show / practice / exam
    // [Luồng] Gọi từ: ContentExamController.bulk() dòng 1975
    @Transactional // Transaction
    public BulkResult bulk(List<Long> ids, String action, String reason, Actor actor) {
        requireContent(actor); // Chỉ Content Manager → QuestionBankService.requireContent() dòng 457
        if (ids == null || ids.isEmpty()) throw new ExamDomainException("Chưa chọn câu nào."); // Chưa chọn câu
        List<Question> list = questions.findAllById(ids); // Lấy các câu
        switch (action) { // Theo thao tác
            case "hide" -> { // Ẩn
                requireReason(reason); // Bắt buộc lý do → QuestionBankService.requireReason() dòng 451
                // Content Manager ẩn trực tiếp mọi số lượng câu, không gửi Hộp duyệt Admin.
                list.forEach(q -> { // Ẩn từng câu
                    q.setStatus(QuestionStatus.HIDDEN); // HIDDEN
                    q.setHiddenReason(reason.trim()); // Lý do
                });
            }
            case "show" -> list.forEach(q -> { // Hiện lại
                q.setStatus(QuestionStatus.ACTIVE); // ACTIVE
                q.setHiddenReason(null); // Xóa lý do
            });
            case "practice", "exam" -> { // Đổi mục đích
                QuestionPurpose p = action.equals("practice") ? QuestionPurpose.PRACTICE : QuestionPurpose.EXAM; // Mục đích mới
                list = list.stream().filter(q -> q.getPurpose() != QuestionPurpose.ASSESSMENT).toList(); // Bỏ câu kiểm tra trình độ
                list.forEach(q -> q.setPurpose(p)); // Gán mục đích
            }
            default -> throw new ExamDomainException("Thao tác không hợp lệ."); // Sai thao tác
        }
        String targetUrl = list.size() == 1 // Link trong audit log
                ? "/content/questions?q=" + list.get(0).getCode() + "&openQuestionId=" + list.get(0).getId()
                : "/content/questions"; // tiếp biểu thức của dòng trên
        log(actor, "BULK_" + action.toUpperCase(Locale.ROOT) + "_QUESTIONS", "Thao tác hàng loạt \"" + action + "\" cho " // Ghi audit log → QuestionBankService.log() dòng 465
                + list.size() + " câu" + (reason != null && !reason.isBlank() ? " — " + reason.trim() : ""), targetUrl);
        return new BulkResult(list.size()); // trả kết quả của list.size()
    }

    // ===== THỐNG KÊ (tổng / đang dùng / đang ẩn) =====
    // [Luồng] Gọi từ: ContentExamController.questions() dòng 1724, ContentPortalController.dashboard() dòng 166
    public Map<String, Long> counts() {
        Map<String, Long> m = new LinkedHashMap<>(); // Map
        m.put("total", questions.count()); // Tổng
        m.put("active", questions.countByStatus(QuestionStatus.ACTIVE)); // ACTIVE → QuestionRepository.countByStatus() dòng 54
        m.put("hidden", questions.countByStatus(QuestionStatus.HIDDEN)); // HIDDEN → QuestionRepository.countByStatus() dòng 54
        return m; // Trả map
    }

    // ===== SỐ CÂU ĐANG DÙNG THEO MÃ DẠNG =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public Map<String, Long> activeByType() {
        Map<String, Long> m = new HashMap<>(); // Map
        for (Object[] r : questions.countActiveByType()) m.put((String) r[0], (Long) r[1]); // Gọi QuestionRepository.countActiveByType() dòng 59
        return m; // Trả map
    }

    // Số câu đang dùng theo mã khuôn TPL (gồm cả câu Viết). Câu Excel cũ không có template_code thì quy về dạng đã chốt.
    // [Luồng] Gọi từ: ContentExamController.questionTypes() dòng 187
    public Map<String, Long> activeByTemplate() {
        Map<String, Long> m = new HashMap<>(); // Map
        for (Object[] row : questions.activeTemplateCodes()) { // [mã khuôn, mã dạng] của các câu ACTIVE → QuestionRepository.activeTemplateCodes() dòng 64
            String code = displayTemplate(row[0] == null ? null : row[0].toString(), row[1] == null ? null : row[1].toString()); // Mã khuôn hiển thị → QuestionBankService.displayTemplate() dòng 417
            if (code != null) m.merge(code, 1L, Long::sum); // Cộng 1
        }
        for (WritingPrompt prompt : writingPrompts.findAllByOrderByNoAscIdDesc()) { // Duyệt đề Viết → WritingPromptRepository.findAllByOrderByNoAscIdDesc() dòng 27
            if (prompt.getStatus() != QuestionStatus.ACTIVE) continue; // Bỏ đề không ACTIVE
            String code = writingTemplate(prompt.getNo()); // Mã khuôn theo số câu → QuestionBankService.writingTemplate() dòng 433
            if (code != null) m.merge(code, 1L, Long::sum); // Cộng 1
        }
        return m; // Trả map
    }

    // ===== DANH SÁCH CÂU VIẾT THEO BỘ LỌC =====
    // [Luồng] Gọi từ: ContentExamController.questions() dòng 1718
    public List<WritingPrompt> writings(Filter f) {
        if (f.skill() != null && f.skill() != Skill.WRITING) return List.of(); // Lọc kỹ năng khác Viết -> rỗng
        String needle = f.q() == null ? "" : f.q().trim().toLowerCase(Locale.ROOT); // Từ khóa viết thường
        return writingPrompts.findAllByOrderByNoAscIdDesc().stream() // Tất cả đề Viết → WritingPromptRepository.findAllByOrderByNoAscIdDesc() dòng 27
                .filter(p -> f.track() == null || (p.getSource() != null && p.getSource().getTrack() == f.track())) // Lọc track
                .filter(p -> f.sourceId() == null || (p.getSource() != null && f.sourceId().equals(p.getSource().getId()))) // Lọc nguồn đề
                .filter(p -> f.status() == null || p.getStatus() == f.status()) // Lọc trạng thái
                .filter(p -> f.purpose() == null || f.purpose() == QuestionPurpose.EXAM) // Câu Viết luôn là mục đích Thi
                .filter(p -> matchesWritingTemplate(p, f.typeCode())) // Lọc theo mã dạng/khuôn → QuestionBankService.matchesWritingTemplate() dòng 440
                .filter(p -> needle.isBlank() // Lọc theo từ khóa trong mã hoặc đề bài
                        || (p.getCode() != null && p.getCode().toLowerCase(Locale.ROOT).contains(needle))
                        || (p.getPromptKo() != null && p.getPromptKo().toLowerCase(Locale.ROOT).contains(needle))) // tiếp biểu thức của dòng trên
                .toList(); // ra danh sách
    }

    // Mã khuôn hiển thị: có templateCode thì dùng, không thì đổi từ mã dạng
    // [Luồng] Gọi từ: QuestionBankService.detail() dòng 112, QuestionBankService.activeByTemplate() dòng 387, ExamComposerService.enteredGroups() dòng 313
    public static String displayTemplate(String templateCode, String typeCode) {
        if (templateCode != null && !templateCode.isBlank()) return templateCode; // Có mã khuôn
        String mapped = typeCode == null ? null : QuestionTemplateCatalog.templateCode(typeCode); // Đổi mã dạng -> mã khuôn → QuestionTemplateCatalog.templateCode() dòng 139
        return mapped != null ? mapped : typeCode; // Không đổi được -> giữ mã dạng
    }

    // Tên khuôn theo mã
    // [Luồng] Gọi từ: QuestionBankService.detail() dòng 113, ExamComposerService.enteredGroups() dòng 315, 320
    public static String templateName(String code) {
        if (code == null) return ""; // Null
        return QuestionTemplateCatalog.all().stream() // Tìm trong thư viện khuôn → QuestionTemplateCatalog.all() dòng 133
                .filter(s -> s.code().equals(code)).map(QuestionTemplateCatalog.Seed::name).findFirst().orElse("");
    }

    // Mã khuôn của câu Viết theo số câu (51-54)
    // [Luồng] Gọi từ: QuestionBankService.activeByTemplate() dòng 392, QuestionBankService.matchesWritingTemplate() dòng 443, ContentExamController.questions() dòng 1743, ExamComposerService.enteredGroups() dòng 318
    public static String writingTemplate(int no) {
        return QuestionTypeCatalog.resolve(Track.TOPIK_II, Skill.WRITING, no) // Tra dạng câu Viết TOPIK II → QuestionTypeCatalog.resolve() dòng 205
                .map(t -> QuestionTemplateCatalog.templateCode(t.code())).orElse(null); // Đổi sang mã khuôn → QuestionTemplateCatalog.templateCode() dòng 139
    }

    // Hàm phụ: đề Viết có khớp bộ lọc mã dạng/khuôn không
    // [Luồng] Gọi từ: QuestionBankService.writings() dòng 408
    private static boolean matchesWritingTemplate(WritingPrompt prompt, String typeCode) {
        if (typeCode == null || typeCode.isBlank()) return true; // Không lọc
        String code = typeCode.trim().toUpperCase(Locale.ROOT); // Mã viết hoa
        String mold = writingTemplate(prompt.getNo()); // Khuôn của đề → QuestionBankService.writingTemplate() dòng 433
        if (code.startsWith("TPL")) return code.equals(mold); // Lọc theo mã khuôn
        String mapped = QuestionTemplateCatalog.templateCode(code); // Đổi mã dạng -> khuôn → QuestionTemplateCatalog.templateCode() dòng 139
        return code.equals(mold) || (mapped != null && mapped.equals(mold)); // So khớp
    }

    // Hàm phụ: lý do tối thiểu 5 ký tự
    // [Luồng] Gọi từ: QuestionBankService.setHidden() dòng 302, QuestionBankService.bulk() dòng 338
    private static void requireReason(String reason) {
        if (reason == null || reason.trim().length() < 5) throw new ExamDomainException("Nhập lý do (ít nhất 5 ký tự)."); // Thiếu -> lỗi
    }

    // Hàm phụ: chỉ Content Manager được sửa
    // [Luồng] Gọi từ: QuestionBankService.updateWriting() dòng 189, QuestionBankService.update() dòng 238, QuestionBankService.setHidden() dòng 299, QuestionBankService.setPurpose() dòng 318, QuestionBankService.bulk() dòng 333
    private static void requireContent(Actor actor) {
        if (actor == null || !actor.isContentManager()) { // Không phải CM → Actor.isContentManager() dòng 26
            throw new ExamDomainException("Chỉ Content Manager được sửa ngân hàng câu hỏi."); // báo lỗi: Chỉ Content Manager được sửa ngân hàng câu hỏi.
        }
    }

    // Hàm phụ: ghi audit log không link
    // [Luồng] Gọi từ: QuestionBankService.updateWriting() dòng 214, QuestionBankService.update() dòng 284, QuestionBankService.setHidden() dòng 309, QuestionBankService.setPurpose() dòng 324, QuestionBankService.bulk() dòng 359
    private void log(Actor actor, String action, String details) {
        log(actor, action, details, null); // Gọi bản có link → QuestionBankService.log() dòng 471
    }

    // Hàm phụ: ghi audit log qua AdminSystemService.logAction() (đối tượng "QUESTION")
    // [Luồng] Gọi từ: QuestionBankService.log() dòng 466
    private void log(Actor actor, String action, String details, String targetUrl) {
        audit.logAction(actor.name(), actor.role(), action, "QUESTION", details, "127.0.0.1", targetUrl); // Ghi nhật ký → AdminSystemService.logAction() dòng 165
    }
}
