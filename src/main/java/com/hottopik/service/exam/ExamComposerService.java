package com.hottopik.service.exam; // gói service đề thi

import com.hottopik.entity.exam.*; // entity đề thi: Exam, ExamItem, Question, WritingPrompt, ExamKind, ExamStatus, Track, Skill...
import com.hottopik.repository.exam.ExamRepository; // repo bảng Exam
import com.hottopik.repository.exam.ExamAttemptRepository; // repo lượt làm bài (kiểm tra đề đã có người làm chưa)
import com.hottopik.repository.exam.QuestionRepository; // repo ngân hàng câu trắc nghiệm
import com.hottopik.repository.exam.WritingPromptRepository; // repo đề Viết 51–54
import com.hottopik.service.AdminSystemService; // service ghi audit log
import org.springframework.boot.context.event.ApplicationReadyEvent; // sự kiện ứng dụng khởi động xong
import org.springframework.context.event.EventListener; // đánh dấu hàm lắng nghe sự kiện
import org.springframework.stereotype.Service; // đánh dấu Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.time.LocalDateTime; // thời điểm phát hành
import java.util.*; // List, Map, Set, Optional, Random, Comparator...
import java.util.stream.Collectors; // gom stream

// Thư viện đề, trình soạn khung đề và tự sinh Mini Test khi phát hành (BRD 9).
// Gọi từ ContentExamController (/content/exams/**), ContentPortalController (đếm đề), ExamImportService (tạo đề từ file)
// ===== ExamComposerService: THƯ VIỆN ĐỀ + SOẠN KHUNG ĐỀ =====
@Service // Spring bean
public class ExamComposerService { // khai báo class

    // ------------------------------------------------------------------ view models

    // ===== RECORD SlotView: 1 Ô CÂU TRONG KHUNG ĐỀ =====
    public record SlotView(int no, Question question) { // no = số câu, question = câu đã gán (null nếu trống)
    }

    // ===== RECORD BlockView: 1 KHỐI CÂU (1 hoặc nhiều câu dùng chung bài) =====
    public record BlockView(List<Integer> numbers, List<SlotView> slots) { // numbers = các số câu, slots = các ô
        public int firstNo() { // số câu đầu khối
            return numbers.get(0); // phần tử đầu
        }

        public boolean isFilled() { // khối đã đủ câu
            return slots.stream().allMatch(s -> s.question() != null); // mọi ô có câu
        }

        public boolean isEmpty() { // khối còn trống hoàn toàn
            return slots.stream().allMatch(s -> s.question() == null); // mọi ô trống
        }

        public String label() { // nhãn hiển thị
            return numbers.size() == 1 ? "Câu " + numbers.get(0) : "Câu " + numbers.get(0) + "–" + numbers.get(numbers.size() - 1); // "Câu 5" hoặc "Câu 19–20"
        }
    }

    // ===== RECORD TypeRow: 1 DẠNG CÂU TRONG KHUNG ĐỀ =====
    public record TypeRow(QuestionTypeDef type, int filled, List<BlockView> blocks, int bankAvailable) { // type = định nghĩa dạng, filled = số câu đã gán, blocks = các khối, bankAvailable = số câu trong ngân hàng
        public int required() { // số câu dạng này cần
            return type.requiredCount(); // lấy từ QuestionTypeDef → QuestionTypeDef.requiredCount() dòng 27
        }

        public boolean isComplete() { // dạng đã đủ câu
            return filled == type.requiredCount(); // so số đã gán với số cần → QuestionTypeDef.requiredCount() dòng 27
        }
    }

    // ===== RECORD FrameCheck: KẾT QUẢ KIỂM TRA KHUNG ĐỀ =====
    public record FrameCheck(List<String> missingTypes, List<String> hiddenQuestions, boolean writingRequired, // dạng thiếu câu, câu đang bị ẩn, có bắt buộc phần Viết
                             boolean writingOk) { // phần Viết đã hợp lệ chưa
        public boolean isOk() { // khung đề hợp lệ để phát hành
            return missingTypes.isEmpty() && hiddenQuestions.isEmpty() && (!writingRequired || writingOk); // không thiếu, không câu ẩn, Viết (nếu cần) đã đủ
        }
    }

    // ===== RECORD EnteredGroup: NHÓM CÂU CỦA ĐỀ NHẬP TAY =====
    public record EnteredGroup(String templateCode, String name, String skillLabel, String share, String refs) { // mã dạng, tên dạng, kỹ năng, kiểu dùng chung, danh sách câu
    }

    // ===== RECORD ExamFrame: DỮ LIỆU TRANG SOẠN ĐỀ =====
    public record ExamFrame(Exam exam, List<TypeRow> rows, int filled, int required, FrameCheck check, // exam, các dòng dạng, số câu đã gán, số cần, kết quả kiểm tra
                            boolean enteredPaper, List<EnteredGroup> entered) { // có phải đề nhập tay không, các nhóm câu nhập tay
    }

    // ===== RECORD Candidate: NHÓM CÂU ỨNG VIÊN CHO 1 KHỐI =====
    public record Candidate(Long groupId, List<String> codes, String sourceName, String preview, String purpose, // id nhóm, mã các câu, tên nguồn, trích đoạn, mục đích
                            int size) { // số câu trong nhóm
    }

    // ------------------------------------------------------------------

    private final ExamRepository exams; // repo Exam
    private final ExamAttemptRepository attempts; // repo lượt làm bài
    private final QuestionRepository questions; // repo câu hỏi
    private final WritingPromptRepository writingPrompts; // repo đề Viết
    private final AdminSystemService audit; // service audit log
    private final Random random = new Random(); // bộ sinh ngẫu nhiên để tự điền câu

    // ===== CONSTRUCTOR =====
    // Spring tự inject các repository / service
    public ExamComposerService(ExamRepository exams, ExamAttemptRepository attempts, QuestionRepository questions, // nhận repo đề, lượt làm, câu hỏi
                               WritingPromptRepository writingPrompts,
                               AdminSystemService audit) { // service audit
        this.exams = exams; // gán repo đề
        this.attempts = attempts; // gán repo lượt làm
        this.questions = questions; // gán repo câu hỏi
        this.writingPrompts = writingPrompts; // gán repo đề Viết
        this.audit = audit; // gán service audit
    }

    // ------------------------------------------------------------------ thư viện đề

    // ===== DANH SÁCH ĐỀ THEO TAB =====
    // Gọi từ ContentExamController (trang /content/exams) và libraryCounts()
    public List<Exam> library(String tab, ExamKind kind, Track track) { // tab = PUBLISHED/DRAFT/ARCHIVED, kind = loại đề, track = cấp thi (null = tất cả)
        return exams.findAllForLibrary().stream() // đọc mọi đề (kèm dữ liệu cần cho thư viện) → ExamRepository.findAllForLibrary() dòng 29
                .filter(e -> kind == null || e.getKind() == kind) // lọc theo loại đề
                .filter(e -> track == null || e.getTrack() == track) // lọc theo cấp thi
                .filter(e -> switch (tab == null ? "PUBLISHED" : tab) { // lọc theo tab (mặc định PUBLISHED)
                    case "DRAFT" -> e.getStatus() == ExamStatus.DRAFT // tab Nháp: đề DRAFT
                            || (e.getStatus() == ExamStatus.PENDING_APPROVAL && "PUBLISH".equals(e.getPendingAction())); // hoặc đề đang chờ duyệt phát hành (dữ liệu cũ)
                    case "ARCHIVED" -> e.getStatus() == ExamStatus.ARCHIVED; // tab Lưu trữ: đề ARCHIVED
                    default -> e.getStatus() == ExamStatus.PUBLISHED // tab Phát hành: đề PUBLISHED
                            || (e.getStatus() == ExamStatus.PENDING_APPROVAL && "ARCHIVE".equals(e.getPendingAction())); // hoặc đang chờ duyệt lưu trữ (dữ liệu cũ)
                })
                .sorted(Comparator.comparing(Exam::getTrack).thenComparing(Exam::getKind).thenComparing(Exam::getSeqNo)) // sắp theo cấp thi, loại đề, số thứ tự
                .toList(); // trả danh sách
    }

    // ===== ĐẾM SỐ ĐỀ MỖI TAB =====
    // Gọi từ ContentExamController và ContentPortalController (dashboard)
    public Map<String, Long> libraryCounts() {
        Map<String, Long> m = new LinkedHashMap<>(); // map tab -> số đề
        for (String tab : List.of("PUBLISHED", "DRAFT", "ARCHIVED")) m.put(tab, (long) library(tab, null, null).size()); // mỗi tab gọi library() rồi lấy size → ExamComposerService.library() dòng 107
        return m; // trả map
    }

    // ===== LẤY 1 ĐỀ THEO ID =====
    // Gọi nội bộ (frame, cloneExam, candidates, editable...)
    // [Luồng] Gọi từ: ExamComposerService.cloneExam() dòng 201, ExamComposerService.frame() dòng 240, ExamComposerService.candidates() dòng 364, ExamComposerService.requestArchive() dòng 579, ExamComposerService.synchronizeExistingMinis() dòng 631, ExamComposerService.editable() dòng 702
    public Exam get(Long id) {
        return exams.findForComposerById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy đề #" + id + ".")); // SELECT đề kèm câu; không có thì báo lỗi → ExamRepository.findForComposerById() dòng 38
    }

    // ===== CÁC MINI TEST CON CỦA 1 ĐỀ =====
    // Gọi từ ContentExamController (trang chi tiết đề)
    public List<Exam> children(Long id) {
        return exams.findByParentId(id); // SELECT đề có parentId = id → ExamRepository.findByParentId() dòng 48
    }

    // ------------------------------------------------------------------ tạo đề

    // ===== TẠO ĐỀ NHÁP TRỐNG =====
    // Gọi từ ContentExamController khi CM bấm "Tạo đề"
    @Transactional // giao dịch DB
    public Exam createDraft(Track track, Actor actor) { // track = cấp thi, actor = người thao tác (Content Manager)
        requireContent(actor); // chỉ Content Manager (requireContent) → ExamComposerService.requireContent() dòng 725
        Exam e = newFullMock(track, actor); // dựng đề Full Mock rỗng qua newFullMock() → ExamComposerService.newFullMock() dòng 176
        exams.save(e); // INSERT để có id
        e.setCode(String.format("EX%04d", e.getId())); // mã đề = EX + id 4 chữ số
        log(actor, "CREATE_EXAM", "Tạo bản nháp " + e.getName(), "/content/exams/" + e.getId()); // ghi audit log qua log() → ExamComposerService.log() dòng 739
        return e; // trả đề cho controller redirect tới trang soạn
    }

    // ===== TẠO ĐỀ TỪ NGUỒN ĐỀ VỪA NHẬP =====
    // Gọi từ ExamImportService sau khi nhập file đề đầy đủ
    @Transactional // giao dịch DB
    public Exam createFullMockFromSource(ExamSource source, List<Question> created, List<WritingPrompt> writing, Actor actor) { // source = nguồn đề, created = câu vừa tạo, writing = đề Viết vừa tạo
        Exam e = newFullMock(source.getTrack(), actor); // dựng đề Full Mock rỗng → ExamComposerService.newFullMock() dòng 176
        e.setSource(source); // gắn nguồn đề
        exams.save(e); // INSERT
        e.setCode(String.format("EX%04d", e.getId())); // đặt mã đề EX####
        for (Question q : created) { // duyệt câu vừa tạo
            e.getItems().add(new ExamItem(e, q.getSkill(), q.getOriginalNo(), q.getTypeCode(), q)); // gán câu vào đúng vị trí (kỹ năng + số câu gốc)
        }
        for (WritingPrompt p : writing) setWritingSlot(e, p); // gán đề Viết 51–54 qua setWritingSlot() → ExamComposerService.setWritingSlot() dòng 513
        synchronizeMinis(e); // sinh / cập nhật Mini Test con qua synchronizeMinis() → ExamComposerService.synchronizeMinis() dòng 636
        log(actor, "CREATE_EXAM", "Tạo " + e.getName() + " (nháp) từ nguồn đề \"" + source.getName() + "\" theo đúng thứ tự câu của file", "/content/exams/" + e.getId()); // ghi audit log → ExamComposerService.log() dòng 739
        return e; // trả đề
    }

    // ===== Hàm phụ: DỰNG ĐỀ FULL MOCK RỖNG =====
    // Gọi từ createDraft(), createFullMockFromSource(), cloneExam()
    private Exam newFullMock(Track track, Actor actor) {
        Exam e = new Exam(); // đối tượng đề mới
        int seq = exams.maxSeqNo(track, ExamKind.FULL) + 1; // số thứ tự = số lớn nhất hiện có + 1 → ExamRepository.maxSeqNo() dòng 56
        e.setCode(Codes.temporary()); // mã tạm (Codes.temporary) trước khi có id → Codes.temporary() dòng 15
        e.setTrack(track); // cấp thi
        e.setKind(ExamKind.FULL); // loại Full Mock
        e.setSeqNo(seq); // số thứ tự
        e.setName("Full Mock " + track.getLabel() + " · Đề " + seq); // tên mặc định "Full Mock TOPIK II · Đề n"
        e.setStatus(ExamStatus.DRAFT); // trạng thái Nháp
        for (QuestionTypeCatalog.Section s : QuestionTypeCatalog.sections(track)) { // duyệt các phần thi chuẩn của cấp thi → QuestionTypeCatalog.sections() dòng 213
            switch (s.skill()) { // theo kỹ năng
                case LISTENING -> e.setListeningMinutes(s.minutes()); // phút phần Nghe
                case READING -> e.setReadingMinutes(s.minutes()); // phút phần Đọc
                case WRITING -> e.setWritingMinutes(s.minutes()); // phút phần Viết
            }
        }
        e.setCreatedBy(actor.name()); // người tạo
        return e; // trả đề (chưa lưu)
    }

    // ===== NHÂN BẢN ĐỀ =====
    // Gọi từ ContentExamController (nút Nhân bản)
    @Transactional // giao dịch DB
    public Exam cloneExam(Long id, Actor actor) { // id = đề gốc
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam src = get(id); // lấy đề gốc → ExamComposerService.get() dòng 133
        if (src.getKind() != ExamKind.FULL) throw new ExamDomainException("Chỉ nhân bản được Full Mock; Mini Test tự sinh khi phát hành."); // chỉ nhân bản Full Mock
        Exam copy = newFullMock(src.getTrack(), actor); // dựng đề mới cùng cấp thi → ExamComposerService.newFullMock() dòng 176
        copy.setSource(src.getSource()); // cùng nguồn đề
        copy.setListeningMinutes(src.getListeningMinutes()); // chép phút Nghe
        copy.setReadingMinutes(src.getReadingMinutes()); // chép phút Đọc
        copy.setWritingMinutes(src.getWritingMinutes()); // chép phút Viết
        exams.save(copy); // INSERT để có id
        copy.setCode(String.format("EX%04d", copy.getId())); // đặt mã đề
        for (ExamItem it : src.getItems()) { // duyệt câu của đề gốc
            copy.getItems().add(new ExamItem(copy, it.getSection(), it.getNo(), it.getTypeCode(), it.getQuestion())); // chép vị trí + câu sang đề mới
        }
        copy.setWriting51(src.getWriting51()); // chép đề Viết 51
        copy.setWriting52(src.getWriting52()); // chép đề Viết 52
        copy.setWriting53(src.getWriting53()); // chép đề Viết 53
        copy.setWriting54(src.getWriting54()); // chép đề Viết 54
        log(actor, "CLONE_EXAM", "Nhân bản " + src.getName() + " → " + copy.getName() + " (nháp)", "/content/exams/" + copy.getId()); // ghi audit log → ExamComposerService.log() dòng 739
        return copy; // trả bản sao (nháp)
    }

    // ===== XOÁ ĐỀ NHÁP =====
    // Gọi từ ContentExamController
    @Transactional // giao dịch DB
    public void deleteDraft(Long id, Actor actor) {
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam e = editable(id); // lấy đề và kiểm tra còn sửa được qua editable() → ExamComposerService.editable() dòng 701
        if (e.getPublishedAt() != null) throw new ExamDomainException("Đề đã từng phát hành, chỉ lưu trữ được."); // đề đã từng phát hành thì không xoá, chỉ lưu trữ
        exams.deleteAll(exams.findByParentId(id)); // xoá các Mini Test con → ExamRepository.findByParentId() dòng 48
        exams.flush(); // đẩy lệnh xoá xuống DB trước
        exams.delete(e); // xoá đề
        log(actor, "DELETE_EXAM", "Xoá bản nháp " + e.getName(), "/content/exams?tab=DRAFT"); // ghi audit log → ExamComposerService.log() dòng 739
    }

    // ------------------------------------------------------------------ trình soạn khung đề

    // ===== DỰNG TRANG SOẠN KHUNG ĐỀ =====
    // Gọi từ ContentExamController (trang /content/exams/{id}), publishDirectly(), publish()
    @Transactional(readOnly = true) // chỉ đọc
    public ExamFrame frame(Long id) { // id = đề cần soạn
        Exam e = get(id); // lấy đề → ExamComposerService.get() dòng 133
        Map<String, Question> bySlot = new HashMap<>(); // map "kỹ năng#số câu" -> câu đã gán
        for (ExamItem it : e.getItems()) bySlot.put(it.getSection() + "#" + it.getNo(), it.getQuestion()); // đổ các ExamItem vào map

        Map<String, Long> available = new HashMap<>(); // số câu ACTIVE trong ngân hàng theo dạng
        for (Object[] row : questions.countActiveByType()) available.put((String) row[0], (Long) row[1]); // query countActiveByType trả [mã dạng, số câu] → QuestionRepository.countActiveByType() dòng 59

        List<TypeRow> rows = new ArrayList<>(); // các dòng dạng
        int filled = 0; // tổng câu đã gán
        int required = 0; // tổng câu cần
        for (QuestionTypeDef t : QuestionTypeCatalog.mcqTypes(e.getTrack())) { // duyệt các dạng trắc nghiệm của cấp thi → QuestionTypeCatalog.mcqTypes() dòng 193
            if (!sectionIncluded(e, t.skill())) continue; // bỏ dạng không thuộc loại đề (Mini chỉ có 1 kỹ năng) → ExamComposerService.sectionIncluded() dòng 339
            List<BlockView> blocks = new ArrayList<>(); // các khối của dạng
            int f = 0; // số câu đã gán của dạng
            for (List<Integer> b : t.blocks()) { // duyệt từng khối
                List<SlotView> slots = new ArrayList<>(); // các ô của khối
                for (int n : b) { // duyệt số câu
                    Question q = bySlot.get(t.skill() + "#" + n); // câu đã gán ở vị trí này
                    if (q != null) { // có câu
                        q.getCode(); // chạm vào code để nạp lazy trong transaction
                        f++; // tăng đếm
                    }
                    slots.add(new SlotView(n, q)); // thêm ô
                }
                blocks.add(new BlockView(b, slots)); // thêm khối
            }
            filled += f; // cộng vào tổng đã gán
            required += t.requiredCount(); // cộng vào tổng cần → QuestionTypeDef.requiredCount() dòng 27
            rows.add(new TypeRow(t, f, blocks, available.getOrDefault(t.code(), 0L).intValue())); // thêm dòng dạng kèm số câu có trong ngân hàng
        }
        e.writingPrompts().forEach(WritingPrompt::getCode); // nạp lazy các đề Viết → Exam.writingPrompts() dòng 120
        boolean entered = enteredPaper(e); // có phải đề nhập tay không (enteredPaper) → ExamComposerService.enteredPaper() dòng 282
        List<EnteredGroup> groups = entered ? enteredGroups(e) : List.of(); // đề nhập tay thì dựng nhóm câu qua enteredGroups() → ExamComposerService.enteredGroups() dòng 305
        FrameCheck verdict = entered ? checkEntered(e) : check(e, rows); // kiểm tra khung: đề nhập tay dùng checkEntered(), đề chuẩn dùng check() → ExamComposerService.checkEntered() dòng 293 → ExamComposerService.check() dòng 350
        int shownFilled = entered ? e.getItems().size() : filled; // số câu đã gán hiển thị
        int shownRequired = entered ? e.getItems().size() : required; // số câu cần hiển thị
        return new ExamFrame(e, rows, shownFilled, shownRequired, verdict, entered, groups); // trả ExamFrame cho controller / template
    }

    // ===== Hàm phụ: ĐỀ NHẬP TAY? =====
    // Gọi từ frame()
    // Đề dựng từ tờ nhập tay: mã dạng là TPL, không bắt đủ 70 hoặc 104 ô chuẩn.
    private static boolean enteredPaper(Exam e) {
        boolean templated = e.getItems().stream().anyMatch(i -> { // có câu nào mang mã template (TPL)
            String code = i.getQuestion().getTemplateCode(); // mã template của câu
            return code != null && !code.isBlank(); // có mã
        });
        if (templated) return true; // có thì là đề nhập tay
        return e.getItems().isEmpty() && !e.writingPrompts().isEmpty() && e.getSource() != null; // hoặc đề chỉ có phần Viết và có nguồn đề → Exam.writingPrompts() dòng 120
    }

    // ===== Hàm phụ: KIỂM TRA ĐỀ NHẬP TAY =====
    // Gọi từ frame()
    private static FrameCheck checkEntered(Exam e) {
        List<String> missing = e.getItems().isEmpty() && e.writingPrompts().isEmpty() // không có câu nào → Exam.writingPrompts() dòng 120
                ? List.of("Chưa có câu nào") : List.of(); // thì báo thiếu
        List<String> hidden = new ArrayList<>(); // danh sách câu bị ẩn
        e.getItems().stream().map(ExamItem::getQuestion) // lấy câu của đề
                .filter(q -> q.getStatus() != QuestionStatus.ACTIVE).map(Question::getCode).sorted().forEach(hidden::add); // câu không ACTIVE -> thêm mã vào danh sách ẩn
        e.writingPrompts().stream().filter(p -> p.getStatus() != QuestionStatus.ACTIVE).map(WritingPrompt::getCode).forEach(hidden::add); // đề Viết không ACTIVE cũng thêm vào → Exam.writingPrompts() dòng 120
        return new FrameCheck(missing, hidden, false, true); // đề nhập tay không bắt buộc đủ phần Viết
    }

    // ===== Hàm phụ: GOM NHÓM CÂU CỦA ĐỀ NHẬP TAY =====
    // Gọi từ frame()
    private static List<EnteredGroup> enteredGroups(Exam e) {
        List<EnteredGroup> out = new ArrayList<>(); // kết quả
        Map<Long, List<Question>> byGroup = new LinkedHashMap<>(); // id nhóm -> các câu
        e.getItems().stream() // duyệt câu của đề
                .sorted(Comparator.comparingInt(ExamItem::getNo)) // theo thứ tự số câu
                .forEach(it -> byGroup.computeIfAbsent(it.getQuestion().getGroup().getId(), k -> new ArrayList<>()).add(it.getQuestion())); // gom theo nhóm câu (QuestionGroup)
        for (List<Question> qs : byGroup.values()) { // duyệt từng nhóm
            Question head = qs.get(0); // câu đầu nhóm
            String code = QuestionBankService.displayTemplate(head.getTemplateCode(), head.getTypeCode()); // mã template hiển thị (QuestionBankService.displayTemplate) → QuestionBankService.displayTemplate() dòng 417
            String refs = qs.stream().map(q -> "câu " + q.getOriginalNo() + " · " + q.getCode()).collect(Collectors.joining(", ")); // chuỗi "câu n · mã câu"
            out.add(new EnteredGroup(code, QuestionBankService.templateName(code), head.getSkill().getLabel(), shareLabel(code, head.getSkill()), refs)); // thêm dòng nhóm: tên dạng, kỹ năng, kiểu dùng chung → QuestionBankService.templateName() dòng 425 → ExamComposerService.shareLabel() dòng 327
        }
        for (WritingPrompt prompt : e.writingPrompts()) { // duyệt đề Viết → Exam.writingPrompts() dòng 120
            String code = QuestionBankService.writingTemplate(prompt.getNo()); // mã template của câu Viết → QuestionBankService.writingTemplate() dòng 433
            String label = code == null ? "Viết" : code; // nhãn
            out.add(new EnteredGroup(label, QuestionBankService.templateName(code), Skill.WRITING.getLabel(), "1 câu", // thêm dòng Viết → QuestionBankService.templateName() dòng 425
                    "câu " + prompt.getNo() + " · " + prompt.getCode())); // kèm số câu và mã
        }
        return out; // trả danh sách
    }

    // Hàm phụ: nhãn kiểu dùng chung của template. Gọi từ enteredGroups()
    private static String shareLabel(String templateCode, Skill skill) {
        return QuestionTemplateCatalog.all().stream() // tìm trong QuestionTemplateCatalog → QuestionTemplateCatalog.all() dòng 133
                .filter(s -> s.code().equals(templateCode)) // đúng mã
                .findFirst() // lấy phần tử đầu
                .map(s -> s.childMax() > 1 // template nhiều câu
                        ? (s.skill() == Skill.LISTENING ? "1 đoạn nghe, nhiều câu" // Nghe: 1 đoạn nghe nhiều câu
                        : s.skill() == Skill.READING ? "1 đoạn văn, nhiều câu" : "nhiều câu") // Đọc: 1 đoạn văn nhiều câu
                        : "1 câu") // template 1 câu
                .orElse(skill == Skill.LISTENING ? "1 câu" : "1 câu"); // không tìm thấy -> "1 câu"
    }

    // Hàm phụ: kỹ năng có thuộc loại đề không. Gọi từ frame(), autofillAll()
    private static boolean sectionIncluded(Exam e, Skill skill) {
        return switch (e.getKind()) { // theo loại đề
            case FULL -> true; // Full Mock có mọi kỹ năng
            case LISTENING -> skill == Skill.LISTENING; // Mini Nghe
            case READING -> skill == Skill.READING; // Mini Đọc
            case WRITING -> skill == Skill.WRITING; // Mini Viết
        };
    }

    // ===== Hàm phụ: KIỂM TRA KHUNG ĐỀ CHUẨN =====
    // Gọi từ frame()
    private FrameCheck check(Exam e, List<TypeRow> rows) {
        List<String> missing = rows.stream().filter(r -> !r.isComplete()) // các dạng chưa đủ câu
                .map(r -> r.type().code() + " (thiếu " + (r.required() - r.filled()) + ")").toList(); // nhãn "mã (thiếu n)"
        List<String> hidden = e.getItems().stream().map(ExamItem::getQuestion) // câu đã gán nhưng không còn ACTIVE
                .filter(q -> q.getStatus() != QuestionStatus.ACTIVE).map(Question::getCode).sorted().toList(); // lấy mã, sắp xếp
        boolean writingRequired = e.getTrack() == Track.TOPIK_II && (e.getKind() == ExamKind.FULL || e.getKind() == ExamKind.WRITING); // TOPIK II Full / Mini Viết bắt buộc có phần Viết
        boolean writingOk = e.hasFullWritingSet() && e.writingPrompts().stream().allMatch(p -> p.getStatus() == QuestionStatus.ACTIVE); // đủ 4 đề Viết và đều ACTIVE → Exam.hasFullWritingSet() dòng 130 → Exam.writingPrompts() dòng 120
        return new FrameCheck(missing, hidden, writingRequired, writingOk); // trả kết quả
    }

    // ===== NHÓM CÂU ỨNG VIÊN CHO 1 KHỐI =====
    // Gọi từ ContentExamController khi CM mở hộp chọn câu
    @Transactional(readOnly = true) // chỉ đọc
    public List<Candidate> candidates(Long examId, String typeCode, int firstNo) { // examId = đề, typeCode = dạng, firstNo = câu đầu khối
        Exam e = get(examId); // lấy đề → ExamComposerService.get() dòng 133
        QuestionTypeDef t = typeOf(e, typeCode); // kiểm tra dạng thuộc đề qua typeOf() → ExamComposerService.typeOf() dòng 713
        List<Integer> block = t.blockOf(firstNo); // khối chứa firstNo → QuestionTypeDef.blockOf() dòng 58
        if (block.isEmpty()) throw new ExamDomainException("Câu " + firstNo + " không thuộc dạng " + typeCode + "."); // không có khối -> lỗi
        Set<Long> used = usedGroupIds(e); // các nhóm câu đã dùng trong đề → ExamComposerService.usedGroupIds() dòng 396
        return candidateGroups(t, block.size(), used).stream().map(qs -> { // lấy nhóm phù hợp qua candidateGroups() rồi chuyển sang Candidate → ExamComposerService.candidateGroups() dòng 383
            Question head = qs.get(0); // câu đầu nhóm
            String preview = Optional.ofNullable(head.getGroup().getPassageKo()) // trích đoạn: đoạn văn
                    .or(() -> Optional.ofNullable(head.getGroup().getScriptKo())).orElse(head.getPromptKo()); // hoặc lời thoại, hoặc đề bài
            return new Candidate(head.getGroup().getId(), qs.stream().map(Question::getCode).toList(), // id nhóm + mã các câu
                    head.getSource() != null ? head.getSource().getName() : "Biên soạn", // tên nguồn đề hoặc "Biên soạn"
                    preview.length() > 140 ? preview.substring(0, 140) + "…" : preview, // cắt trích đoạn 140 ký tự
                    head.getPurpose().name(), qs.size()); // mục đích + số câu
        }).toList(); // ra danh sách
    }

    // ===== Hàm phụ: LỌC NHÓM CÂU PHÙ HỢP =====
    // Gọi từ candidates(), fillType(), assignBlock()
    // Nhóm câu (trọn group) phù hợp một block: cùng dạng, đúng kích thước, mọi câu ACTIVE, không dành cho đánh giá.
    private List<List<Question>> candidateGroups(QuestionTypeDef t, int size, Set<Long> usedGroups) { // t = dạng, size = số câu của khối, usedGroups = nhóm đã dùng
        Map<Long, List<Question>> byGroup = questions.findByTypeCodeAndStatus(t.code(), QuestionStatus.ACTIVE).stream() // SELECT câu ACTIVE của dạng → QuestionRepository.findByTypeCodeAndStatus() dòng 23
                .filter(q -> q.getPurpose() != QuestionPurpose.ASSESSMENT) // bỏ câu dành cho đánh giá (ASSESSMENT)
                .collect(Collectors.groupingBy(q -> q.getGroup().getId(), LinkedHashMap::new, Collectors.toList())); // gom theo nhóm câu
        return byGroup.entrySet().stream() // duyệt các nhóm
                .filter(en -> !usedGroups.contains(en.getKey())) // bỏ nhóm đã dùng
                .map(Map.Entry::getValue) // lấy danh sách câu
                .filter(qs -> qs.size() == size && qs.get(0).getGroup().getSize() == size) // đúng số câu của khối
                .map(qs -> qs.stream().sorted(Comparator.comparingInt(Question::getOriginalNo)).toList()) // sắp câu theo số câu gốc
                .toList(); // trả danh sách nhóm
    }

    // Hàm phụ: id các nhóm câu đã dùng trong đề. Gọi từ candidates(), fillType(), assignBlock()
    private static Set<Long> usedGroupIds(Exam e) {
        return e.getItems().stream().map(i -> i.getQuestion().getGroup().getId()).collect(Collectors.toSet()); // map câu -> id nhóm -> Set
    }

    // ===== TỰ ĐIỀN 1 DẠNG =====
    // Gọi từ ContentExamController (nút Tự chọn của 1 dạng)
    @Transactional // giao dịch DB
    public int autofillType(Long examId, String typeCode, Actor actor) {
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam e = editable(examId); // đề phải còn sửa được → ExamComposerService.editable() dòng 701
        int added = fillType(e, typeOf(e, typeCode)); // tự điền qua fillType() → ExamComposerService.fillType() dòng 427 → ExamComposerService.typeOf() dòng 713
        log(actor, "AUTOFILL_EXAM_TYPE", e.getName() + ": tự chọn " + added + " câu dạng " + typeCode, "/content/exams/" + e.getId() + "#t-" + typeCode); // ghi audit log → ExamComposerService.log() dòng 739
        return added; // trả số câu đã thêm
    }

    // ===== TỰ ĐIỀN TẤT CẢ DẠNG CÒN THIẾU =====
    // Gọi từ ContentExamController (nút Tự điền)
    @Transactional // giao dịch DB
    public int autofillAll(Long examId, Actor actor) {
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam e = editable(examId); // đề còn sửa được → ExamComposerService.editable() dòng 701
        int added = 0; // tổng số câu thêm
        for (QuestionTypeDef t : QuestionTypeCatalog.mcqTypes(e.getTrack())) { // duyệt các dạng trắc nghiệm → QuestionTypeCatalog.mcqTypes() dòng 193
            if (sectionIncluded(e, t.skill())) added += fillType(e, t); // dạng thuộc loại đề thì gọi fillType() → ExamComposerService.sectionIncluded() dòng 339 → ExamComposerService.fillType() dòng 427
        }
        log(actor, "AUTOFILL_EXAM", e.getName() + ": tự điền " + added + " câu cho các dạng còn thiếu", "/content/exams/" + e.getId()); // ghi audit log → ExamComposerService.log() dòng 739
        return added; // trả số câu đã thêm
    }

    // ===== Hàm phụ: TỰ ĐIỀN CÁC KHỐI TRỐNG CỦA 1 DẠNG =====
    // Gọi từ autofillType(), autofillAll()
    private int fillType(Exam e, QuestionTypeDef t) {
        Set<String> filledSlots = e.getItems().stream().map(i -> i.getSection() + "#" + i.getNo()).collect(Collectors.toSet()); // các vị trí đã có câu
        int added = 0; // đếm câu thêm
        for (List<Integer> block : t.blocks()) { // duyệt khối của dạng
            boolean anyFilled = block.stream().anyMatch(n -> filledSlots.contains(t.skill() + "#" + n)); // khối đã có câu nào chưa
            if (anyFilled) continue; // có rồi thì bỏ qua
            List<List<Question>> pool = new ArrayList<>(candidateGroups(t, block.size(), usedGroupIds(e))); // các nhóm phù hợp chưa dùng → ExamComposerService.candidateGroups() dòng 383 → ExamComposerService.usedGroupIds() dòng 396
            if (pool.isEmpty()) continue; // không có nhóm thì bỏ qua
            List<Question> pick = pool.get(random.nextInt(pool.size())); // chọn ngẫu nhiên 1 nhóm
            for (int i = 0; i < block.size(); i++) { // duyệt từng số câu trong khối
                e.getItems().add(new ExamItem(e, t.skill(), block.get(i), t.code(), pick.get(i))); // gán câu thứ i của nhóm vào vị trí
                added++; // tăng đếm
            }
        }
        return added; // trả số câu đã thêm
    }

    // ===== XOÁ CÁC CÂU CỦA 1 DẠNG =====
    // Gọi từ ContentExamController
    @Transactional // giao dịch DB
    public void clearType(Long examId, String typeCode, Actor actor) {
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam e = editable(examId); // đề còn sửa được → ExamComposerService.editable() dòng 701
        QuestionTypeDef t = typeOf(e, typeCode); // định nghĩa dạng → ExamComposerService.typeOf() dòng 713
        e.getItems().removeIf(i -> i.getSection() == t.skill() && t.numbers().contains(i.getNo())); // xoá ExamItem thuộc kỹ năng + số câu của dạng (orphanRemoval) → QuestionTypeDef.numbers() dòng 52
        log(actor, "CLEAR_EXAM_TYPE", e.getName() + ": xoá các câu dạng " + typeCode, "/content/exams/" + e.getId() + "#t-" + typeCode); // ghi audit log → ExamComposerService.log() dòng 739
    }

    // ===== XOÁ CÂU CỦA 1 KHỐI =====
    // Gọi từ ContentExamController
    @Transactional // giao dịch DB
    public void clearBlock(Long examId, String typeCode, int firstNo, Actor actor) {
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam e = editable(examId); // đề còn sửa được → ExamComposerService.editable() dòng 701
        QuestionTypeDef t = typeOf(e, typeCode); // định nghĩa dạng → ExamComposerService.typeOf() dòng 713
        List<Integer> block = t.blockOf(firstNo); // khối chứa firstNo → QuestionTypeDef.blockOf() dòng 58
        e.getItems().removeIf(i -> i.getSection() == t.skill() && block.contains(i.getNo())); // xoá ExamItem của khối
    }

    // ===== GÁN NHÓM CÂU VÀO KHỐI (CHỌN TAY) =====
    // Gọi từ ContentExamController khi CM chọn 1 ứng viên trong hộp chọn câu
    // Chọn tay: gán trọn một group vào block (thay câu cũ nếu có).
    @Transactional // giao dịch DB
    public void assignBlock(Long examId, String typeCode, int firstNo, Long groupId, Actor actor) { // groupId = nhóm câu được chọn
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam e = editable(examId); // đề còn sửa được → ExamComposerService.editable() dòng 701
        QuestionTypeDef t = typeOf(e, typeCode); // định nghĩa dạng → ExamComposerService.typeOf() dòng 713
        List<Integer> block = t.blockOf(firstNo); // khối chứa firstNo → QuestionTypeDef.blockOf() dòng 58
        if (block.isEmpty()) throw new ExamDomainException("Câu " + firstNo + " không thuộc dạng " + typeCode + "."); // không có khối -> lỗi
        e.getItems().removeIf(i -> i.getSection() == t.skill() && block.contains(i.getNo())); // xoá câu cũ của khối
        List<Question> pick = candidateGroups(t, block.size(), usedGroupIds(e)).stream() // lọc lại các nhóm phù hợp → ExamComposerService.candidateGroups() dòng 383 → ExamComposerService.usedGroupIds() dòng 396
                .filter(qs -> qs.get(0).getGroup().getId().equals(groupId)).findFirst() // tìm đúng nhóm được chọn
                .orElseThrow(() -> new ExamDomainException("Nhóm câu này không dùng được cho " + typeCode // không hợp lệ -> báo lỗi
                        + " câu " + block.get(0) + " (sai dạng, sai số câu, đã bị ẩn hoặc đã dùng trong đề).")); // liệt kê lý do có thể
        for (int i = 0; i < block.size(); i++) { // duyệt vị trí trong khối
            e.getItems().add(new ExamItem(e, t.skill(), block.get(i), t.code(), pick.get(i))); // gán câu vào vị trí
        }
        log(actor, "ASSIGN_EXAM_SLOT", e.getName() + ": chọn " + pick.stream().map(Question::getCode).collect(Collectors.joining(", ")) // ghi audit log → ExamComposerService.log() dòng 733
                + " cho " + typeCode + " câu " + block.get(0), "/content/exams/" + e.getId() + "#t-" + typeCode); // kèm dạng và câu đầu khối
    }

    // ===== DANH SÁCH ĐỀ VIẾT CHO 1 CÂU =====
    // Gọi từ ContentExamController (ô chọn đề Viết 51–54)
    public List<WritingPrompt> writingOptions(int no) {
        return writingPrompts.findByNoAndStatusOrderByIdDesc(no, QuestionStatus.ACTIVE); // SELECT đề Viết ACTIVE theo số câu, mới nhất trước → WritingPromptRepository.findByNoAndStatusOrderByIdDesc() dòng 19
    }

    // ===== CHỌN BỘ ĐỀ VIẾT 51–54 =====
    // Gọi từ ContentExamController
    @Transactional // giao dịch DB
    public void setWriting(Long examId, Map<Integer, Long> promptIds, Actor actor) { // promptIds = số câu -> id đề Viết
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam e = editable(examId); // đề còn sửa được → ExamComposerService.editable() dòng 701
        if (e.getTrack() != Track.TOPIK_II) throw new ExamDomainException("TOPIK I không có phần Viết."); // TOPIK I không có Viết
        for (int no = 51; no <= 54; no++) { // duyệt câu 51..54
            Long id = promptIds.get(no); // id đề Viết được chọn
            if (id == null) continue; // không chọn thì bỏ qua
            WritingPrompt p = writingPrompts.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy đề Viết.")); // SELECT đề Viết
            if (p.getNo() != no) throw new ExamDomainException("Đề " + p.getCode() + " là câu " + p.getNo() + ", không dùng cho câu " + no + "."); // sai số câu -> lỗi
            if (p.getStatus() != QuestionStatus.ACTIVE) throw new ExamDomainException("Đề Viết " + p.getCode() + " đang bị ẩn."); // đề đang ẩn -> lỗi
            setWritingSlot(e, p); // gán vào đề qua setWritingSlot() → ExamComposerService.setWritingSlot() dòng 513
        }
        log(actor, "SET_EXAM_WRITING", e.getName() + ": chọn bộ đề Viết 51–54", "/content/exams/" + e.getId() + "#writing"); // ghi audit log → ExamComposerService.log() dòng 739
    }

    // Hàm phụ: gán đề Viết vào đúng cột writing51..54. Gọi từ createFullMockFromSource(), setWriting()
    private static void setWritingSlot(Exam e, WritingPrompt p) {
        switch (p.getNo()) { // theo số câu
            case 51 -> e.setWriting51(p); // câu 51
            case 52 -> e.setWriting52(p); // câu 52
            case 53 -> e.setWriting53(p); // câu 53
            case 54 -> e.setWriting54(p); // câu 54
            default -> { // số khác: bỏ qua
            }
        }
    }

    // ===== CẬP NHẬT TÊN / THỜI GIAN ĐỀ =====
    // Gọi từ ContentExamController (form cài đặt đề)
    @Transactional // giao dịch DB
    public void updateSettings(Long examId, String name, Integer listening, Integer writing, Integer reading, Actor actor) { // name = tên mới, listening/writing/reading = số phút
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam e = editable(examId); // đề còn sửa được → ExamComposerService.editable() dòng 701
        if (name != null && !name.isBlank()) { // có nhập tên
            if (name.trim().length() > 200) throw new ExamDomainException("Tên đề tối đa 200 ký tự."); // tối đa 200 ký tự
            e.setName(name.trim()); // đặt tên
        }
        if (listening != null) e.setListeningMinutes(minutes(listening)); // phút Nghe (kiểm tra qua minutes()) → ExamComposerService.minutes() dòng 542
        if (reading != null) e.setReadingMinutes(minutes(reading)); // phút Đọc → ExamComposerService.minutes() dòng 542
        if (writing != null && e.getTrack() == Track.TOPIK_II) e.setWritingMinutes(minutes(writing)); // phút Viết (chỉ TOPIK II) → ExamComposerService.minutes() dòng 542
        log(actor, "UPDATE_EXAM", e.getName() + ": cập nhật tên/thời gian (Nghe " + e.getListeningMinutes() // ghi audit log → ExamComposerService.log() dòng 733
                + "′, Viết " + e.getWritingMinutes() + "′, Đọc " + e.getReadingMinutes() + "′)", "/content/exams/" + e.getId()); // kèm số phút từng phần
    }

    // Hàm phụ: kiểm tra số phút 5..240. Gọi từ updateSettings()
    private static int minutes(int v) {
        if (v < 5 || v > 240) throw new ExamDomainException("Thời gian mỗi phần từ 5 đến 240 phút."); // ngoài khoảng thì lỗi
        return v; // trả số phút
    }

    // ------------------------------------------------------------------ duyệt, phát hành, lưu trữ

    // ===== GỬI PHÁT HÀNH (ROUTE CŨ) =====
    // Gọi từ ContentExamController (route /submit)
    // Giữ cho route cũ /submit: Content Manager phát hành trực tiếp, không gửi Hộp duyệt Admin.
    @Transactional // giao dịch DB
    public void submitForPublish(Long examId, Actor actor) {
        publishDirectly(examId, actor); // chuyển sang publishDirectly() → ExamComposerService.publishDirectly() dòng 562
    }

    // ===== PHÁT HÀNH ĐỀ TRỰC TIẾP =====
    // Gọi từ ContentExamController (nút Phát hành) và submitForPublish()
    // Content Manager tu kich hoat de (khong can Admin duyet).
    // Chi ap dung cho Full Mock; kiem tra khung de truoc khi phat hanh.
    @Transactional // giao dịch DB
    public void publishDirectly(Long examId, Actor actor) {
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam e = editable(examId); // đề còn sửa được (Nháp) → ExamComposerService.editable() dòng 701
        if (e.getKind() != ExamKind.FULL) throw new ExamDomainException("Chỉ Full Mock mới được kích hoạt phát hành."); // chỉ Full Mock
        ExamFrame f = frame(examId); // dựng khung đề qua frame() → ExamComposerService.frame() dòng 239
        if (!f.check().isOk()) { // khung chưa hợp lệ
            throw new ExamDomainException("Khung đề chưa đạt, chưa kích hoạt được. Xem mục Kiểm tra khung đề."); // báo lỗi
        }
        publish(e, actor); // phát hành qua publish() (sinh Mini Test) → ExamComposerService.publish() dòng 609
        log(actor, "CM_PUBLISH_EXAM", "Content Manager kích hoạt phát hành " + e.getName(), "/content/exams/" + e.getId()); // ghi audit log → ExamComposerService.log() dòng 739
    }

    // ===== LƯU TRỮ ĐỀ =====
    // Gọi từ ContentExamController (nút Lưu trữ)
    @Transactional // giao dịch DB
    public void requestArchive(Long examId, String reason, Actor actor) { // reason = lý do lưu trữ
        requireContent(actor); // chỉ Content Manager → ExamComposerService.requireContent() dòng 725
        Exam e = get(examId); // lấy đề → ExamComposerService.get() dòng 133
        if (e.getKind() != ExamKind.FULL || e.isAuto()) { // Mini Test tự sinh không lưu trữ riêng
            throw new ExamDomainException("Mini Test tự sinh không lưu trữ riêng được; hãy lưu trữ Full Mock gốc."); // báo lỗi
        }
        if (e.getStatus() != ExamStatus.PUBLISHED) throw new ExamDomainException("Chỉ lưu trữ được đề đang phát hành."); // chỉ đề đang phát hành
        if (reason == null || reason.trim().length() < 5) throw new ExamDomainException("Nhập lý do lưu trữ (ít nhất 5 ký tự)."); // lý do ít nhất 5 ký tự
        // Content Manager lưu trữ trực tiếp (không chờ Admin duyệt); các Mini Test con lưu trữ theo.
        archive(e, actor); // lưu trữ qua archive() (kèm Mini Test con) → ExamComposerService.archive() dòng 691
        log(actor, "CM_ARCHIVE_EXAM", "Content Manager lưu trữ " + e.getName() + " — " + reason.trim(), "/content/exams/" + e.getId()); // ghi audit log → ExamComposerService.log() dòng 739
    }

    // ===== GIẢI PHÓNG ĐỀ "CHỜ DUYỆT" CÒN SÓT KHI KHỞI ĐỘNG =====
    // Luồng Admin duyệt đã bỏ: đề còn kẹt ở PENDING_APPROVAL (dữ liệu cũ) được đưa về trạng thái trước khi gửi.
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @EventListener(ApplicationReadyEvent.class) // chạy khi app sẵn sàng
    @Transactional // giao dịch DB
    public void releaseLegacyPendingExams() {
        for (Exam e : exams.findAllByOrderByIdDesc()) { // duyệt mọi đề → ExamRepository.findAllByOrderByIdDesc() dòng 22
            if (e.getStatus() != ExamStatus.PENDING_APPROVAL) continue; // chỉ xét đề đang chờ duyệt
            boolean wasPublish = "PUBLISH".equals(e.getPendingAction()); // trước đó là yêu cầu phát hành
            e.setStatus(wasPublish ? ExamStatus.DRAFT : ExamStatus.PUBLISHED); // về Nháp hoặc Phát hành
            e.setPendingAction(null); // xoá hành động chờ
            e.setApprovalRequestId(null); // xoá id yêu cầu
            audit.logAction("Hệ thống", "SYSTEM", "RELEASE_EXAM_APPROVAL", "EXAM", // ghi audit log hệ thống → AdminSystemService.logAction() dòng 157
                    e.getName() + ": luồng duyệt cũ đã bỏ, đưa về " + e.getStatus().getLabel(), "127.0.0.1"); // kèm trạng thái mới
        }
    }

    // ===== Hàm phụ: PHÁT HÀNH ĐỀ =====
    // Gọi từ publishDirectly()
    private void publish(Exam e, Actor admin) {
        FrameCheck check = frame(e.getId()).check(); // kiểm tra lại khung đề → ExamComposerService.frame() dòng 239
        if (!check.isOk()) { // không hợp lệ → ExamComposerService.FrameCheck.isOk() dòng 63
            throw new ExamDomainException("Khung đề không còn hợp lệ (có câu bị ẩn hoặc thiếu), chưa phát hành được."); // báo lỗi
        }
        e.setStatus(ExamStatus.PUBLISHED); // trạng thái Phát hành
        e.setPublishedAt(LocalDateTime.now()); // thời điểm phát hành
        List<String> created = synchronizeMinis(e); // sinh / cập nhật Mini Test con qua synchronizeMinis() → ExamComposerService.synchronizeMinis() dòng 636
        log(admin, "PUBLISH_EXAM", "Phát hành " + e.getName()); // ghi audit log phát hành → ExamComposerService.log() dòng 733
        log(admin, "AUTO_MINI_TEST", "Tự sinh Mini Test từ " + e.getName() + ": " + String.join(", ", created)); // ghi audit log sinh Mini Test → ExamComposerService.log() dòng 733
    }

    // ===== ĐỒNG BỘ MINI TEST KHI KHỞI ĐỘNG =====
    // Spring tự gọi khi app khởi động: bổ sung / sửa Mini Test con, không đụng Mini đã có người làm
    // Recover missing/oversized automatic minis for existing papers without changing an attempted paper.
    @EventListener(ApplicationReadyEvent.class) // chạy khi app sẵn sàng
    @Transactional // giao dịch DB
    public void synchronizeExistingMinis() {
        List<Long> ids = exams.findAllByOrderByIdDesc().stream() // id các Full Mock → ExamRepository.findAllByOrderByIdDesc() dòng 22
                .filter(e -> e.getKind() == ExamKind.FULL // loại Full
                        && (e.getStatus() == ExamStatus.DRAFT || e.getStatus() == ExamStatus.PUBLISHED)) // đang Nháp hoặc Phát hành
                .map(Exam::getId).toList(); // lấy id
        for (Long id : ids) synchronizeMinis(get(id)); // đồng bộ từng đề qua synchronizeMinis() → ExamComposerService.synchronizeMinis() dòng 636 → ExamComposerService.get() dòng 133
    }

    // ===== Hàm phụ: SINH / CẬP NHẬT MINI TEST CON =====
    // Gọi từ createFullMockFromSource(), publish(), synchronizeExistingMinis()
    private List<String> synchronizeMinis(Exam e) {
        List<String> created = new ArrayList<>(); // tên các Mini đã tạo / cập nhật
        Map<ExamKind, Exam> children = exams.findByParentId(e.getId()).stream() // Mini con hiện có theo loại → ExamRepository.findByParentId() dòng 48
                .collect(Collectors.toMap(Exam::getKind, c -> c)); // map loại -> đề con
        for (QuestionTypeCatalog.Section s : QuestionTypeCatalog.sections(e.getTrack())) { // duyệt các phần thi của cấp thi → QuestionTypeCatalog.sections() dòng 213
            ExamKind kind = ExamKind.valueOf(s.skill().name()); // loại Mini = kỹ năng
            List<ExamItem> selected = kind == ExamKind.WRITING ? List.of() // câu của phần (Viết không có câu trắc nghiệm)
                    : e.getItems().stream().filter(i -> i.getSection() == s.skill()) // lọc câu đúng kỹ năng
                            .sorted(Comparator.comparingInt(ExamItem::getNo)).toList(); // sắp theo số câu
            if (kind == ExamKind.WRITING) { // Mini Viết
                if (!e.hasFullWritingSet() || e.writingPrompts().stream().anyMatch(p -> p.getStatus() != QuestionStatus.ACTIVE)) continue; // chưa đủ 4 đề Viết ACTIVE thì bỏ qua → Exam.hasFullWritingSet() dòng 130 → Exam.writingPrompts() dòng 120
            } else if (selected.isEmpty()) continue; // Mini Nghe/Đọc không có câu thì bỏ qua
            Exam mini = children.get(kind); // Mini hiện có
            boolean fresh = mini == null; // chưa có thì tạo mới
            if (fresh) mini = new Exam(); // tạo đề mới
            boolean rebuild = fresh || (!attempts.existsByExamId(mini.getId()) && (kind == ExamKind.WRITING // dựng lại nếu mới, hoặc chưa ai làm và dữ liệu lệch → ExamAttemptRepository.existsByExamId() dòng 32
                    ? (!MiniTestSelector.compact(mini) || !MiniTestSelector.fromParent(mini, e)) // Viết: kiểm tra qua MiniTestSelector.compact() dòng 33/fromParent() → MiniTestSelector.fromParent() dòng 49
                    : (mini.getItems().stream().filter(i -> i.getSection() == s.skill()).count() != selected.size() // Nghe/Đọc: số câu lệch
                        || !MiniTestSelector.fromParent(mini, e)))); // hoặc câu không lấy từ đề cha → MiniTestSelector.fromParent() dòng 49
            mini.setKind(kind); // loại Mini
            mini.setTrack(e.getTrack()); // cấp thi
            mini.setParent(e); // đề cha
            mini.setAuto(true); // đánh dấu tự sinh
            mini.setSource(e.getSource()); // nguồn đề
            mini.setSeqNo(e.getSeqNo()); // số thứ tự theo đề cha
            mini.setName("Mini " + s.skill().getLabel() + " " + e.getTrack().getLabel() + " · Đề " + e.getSeqNo()); // tên "Mini Nghe TOPIK II · Đề n"
            mini.setCode(e.getCode() + "-" + s.skill().name().charAt(0)); // mã = mã cha + chữ cái kỹ năng
            mini.setStatus(e.getStatus()); // trạng thái theo đề cha
            mini.setPublishedAt(e.getPublishedAt()); // thời điểm phát hành theo đề cha
            mini.setCreatedBy("Hệ thống"); // người tạo = Hệ thống
            if (rebuild && kind == ExamKind.WRITING) { // dựng lại Mini Viết
                mini.setWriting51(e.getWriting51()); // chép đề 51
                mini.setWriting52(e.getWriting52()); // chép đề 52
                mini.setWriting53(e.getWriting53()); // chép đề 53
                mini.setWriting54(e.getWriting54()); // chép đề 54
                mini.setWritingMinutes(e.getWritingMinutes()); // chép phút Viết
            } else if (rebuild) { // dựng lại Mini Nghe/Đọc
                if (!fresh) { // Mini cũ
                    mini.getItems().clear(); // xoá câu cũ
                    exams.flush(); // đẩy lệnh xoá xuống DB
                }
                for (ExamItem it : selected) mini.getItems().add(new ExamItem(mini, it.getSection(), it.getNo(), it.getTypeCode(), it.getQuestion())); // chép câu của phần sang Mini
                int parentMinutes = s.skill() == Skill.LISTENING ? e.getListeningMinutes() : e.getReadingMinutes(); // phút của phần ở đề cha
                int minutes = Math.max(5, (int) Math.ceil((double) parentMinutes * selected.size() / s.count())); // phút Mini theo tỉ lệ số câu (tối thiểu 5) → QuestionTypeCatalog.Section.count() dòng 15
                if (kind == ExamKind.LISTENING) mini.setListeningMinutes(minutes); // Mini Nghe
                else mini.setReadingMinutes(minutes); // Mini Đọc
            }
            exams.save(mini); // INSERT/UPDATE Mini
            created.add(mini.getName()); // ghi tên
        }
        return created; // trả danh sách tên
    }

    // ===== Hàm phụ: LƯU TRỮ ĐỀ + MINI CON =====
    // Gọi từ requestArchive()
    private void archive(Exam e, Actor admin) {
        e.setStatus(ExamStatus.ARCHIVED); // trạng thái Lưu trữ
        for (Exam c : exams.findByParentId(e.getId())) c.setStatus(ExamStatus.ARCHIVED); // Mini con cũng lưu trữ → ExamRepository.findByParentId() dòng 48
        log(admin, "ARCHIVE_EXAM", "Lưu trữ " + e.getName() + " và các Mini Test con"); // ghi audit log → ExamComposerService.log() dòng 733
    }

    // ------------------------------------------------------------------ helpers

    // ===== Hàm phụ: LẤY ĐỀ CÒN SỬA ĐƯỢC =====
    // Gọi từ deleteDraft, autofill*, clear*, assignBlock, setWriting, updateSettings, publishDirectly
    private Exam editable(Long id) {
        Exam e = get(id); // lấy đề → ExamComposerService.get() dòng 133
        if (!e.isEditable()) { // đề không ở trạng thái sửa được
            throw new ExamDomainException(e.getStatus() == ExamStatus.PENDING_APPROVAL // báo lỗi tuỳ trạng thái
                    ? "Đề đang chờ duyệt, không sửa được." // đang chờ duyệt
                    : "Đề đã phát hành bị khoá danh sách câu và thời gian; muốn đổi thì Nhân bản rồi soạn đề mới."); // đã phát hành
        }
        return e; // trả đề
    }

    // ===== Hàm phụ: ĐỊNH NGHĨA DẠNG THUỘC ĐỀ =====
    // Gọi từ candidates, autofillType, clear*, assignBlock
    private static QuestionTypeDef typeOf(Exam e, String code) {
        QuestionTypeDef t = QuestionTypeCatalog.byCode(code) // tra dạng theo mã → QuestionTypeCatalog.byCode() dòng 180
                .orElseThrow(() -> new ExamDomainException("Không có dạng " + code + ".")); // không có -> lỗi
        if (t.track() != e.getTrack() || t.isWriting()) { // khác cấp thi hoặc là dạng Viết → QuestionTypeDef.isWriting() dòng 46
            throw new ExamDomainException("Dạng " + code + " không thuộc phần trắc nghiệm " + e.getTrack().getLabel() + "."); // báo lỗi
        }
        return t; // trả dạng
    }

    // ===== Hàm phụ: CHỈ CONTENT MANAGER =====
    // Gọi đầu mọi hàm ghi
    // [Luồng] Gọi từ: ExamComposerService.createDraft() dòng 149, ExamComposerService.cloneExam() dòng 200, ExamComposerService.deleteDraft() dòng 225, ExamComposerService.autofillType() dòng 404, ExamComposerService.autofillAll() dòng 415, ExamComposerService.clearType() dòng 448 … (+6 nơi khác)
    private static void requireContent(Actor actor) {
        if (actor == null || !actor.isContentManager()) { // actor rỗng hoặc không phải CM (Actor.isContentManager) → Actor.isContentManager() dòng 26
            throw new ExamDomainException("Chỉ Content Manager được soạn đề."); // báo lỗi
        }
    }

    // Hàm phụ: ghi audit log không có link
    // [Luồng] Gọi từ: ExamComposerService.assignBlock() dòng 484, ExamComposerService.updateSettings() dòng 537, ExamComposerService.publish() dòng 617, 618, ExamComposerService.archive() dòng 694
    private void log(Actor actor, String action, String details) {
        log(actor, action, details, null); // gọi bản có targetUrl = null → ExamComposerService.log() dòng 739
    }

    // Hàm phụ: ghi audit log qua AdminSystemService.logAction()
    // [Luồng] Gọi từ: ExamComposerService.createDraft() dòng 153, ExamComposerService.createFullMockFromSource() dòng 170, ExamComposerService.cloneExam() dòng 217, ExamComposerService.deleteDraft() dòng 231, ExamComposerService.autofillType() dòng 407, ExamComposerService.autofillAll() dòng 421 … (+5 nơi khác)
    private void log(Actor actor, String action, String details, String targetUrl) {
        audit.logAction(actor.name(), actor.role(), action, "EXAM", details, "127.0.0.1", targetUrl); // lưu tên, vai trò, hành động, loại EXAM, chi tiết, IP, link → AdminSystemService.logAction() dòng 165
    }
}



