package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.*; // Entity đề, câu hỏi, nguồn đề, enum...
import com.hottopik.repository.exam.*; // Các repository của gói exam
import org.slf4j.Logger; // Ghi log
import org.slf4j.LoggerFactory; // Tạo logger
import org.springframework.boot.ApplicationArguments; // Tham số khởi động
import org.springframework.boot.ApplicationRunner; // Chạy khi khởi động
import org.springframework.context.annotation.Profile; // Chỉ chạy với profile chỉ định
import org.springframework.core.annotation.Order; // Thứ tự chạy
import org.springframework.stereotype.Component; // Spring Bean

import org.springframework.transaction.annotation.Transactional; // Transaction

import javax.imageio.ImageIO; // Ghi ảnh PNG
import java.awt.Color; // Màu
import java.awt.Font; // Font
import java.awt.Graphics2D; // Bút vẽ
import java.awt.image.BufferedImage; // Ảnh trong bộ nhớ
import java.io.ByteArrayInputStream; // Luồng đọc từ byte
import java.io.ByteArrayOutputStream; // Luồng ghi ra byte
import java.io.IOException; // Lỗi đọc/ghi
import java.io.UncheckedIOException; // Lỗi runtime bọc IOException
import java.nio.file.Path; // Đường dẫn file
import java.time.LocalDateTime; // Thời điểm
import java.util.ArrayList; // Danh sách động
import java.util.List; // List

// Lớp SamplePaperSeeder: bốn đề mẫu cho profile local: mỗi dạng TOPIK I và TOPIK II xuất hiện trong đúng hai đề.
// Đề mẫu 1 đã phát hành (kèm Mini Test của phần có câu). Đề mẫu 2 để nháp.
// Chạy lại không tạo trùng (dữ liệu demo).
@Component // Spring Bean
@Profile("local") // Chỉ chạy khi profile local
@Order(30) // Chạy trước PlacementBankSeeder
public class SamplePaperSeeder implements ApplicationRunner { // Spring gọi run() khi khởi động

    static final String MARK = "SAMPLE_PAPERS"; // Dấu nhận biết nguồn đề mẫu

    private static final Logger log = LoggerFactory.getLogger(SamplePaperSeeder.class); // Logger

    private final ExamSourceRepository sources; // Repository nguồn đề
    private final ExamRepository exams; // Repository đề thi
    private final QuestionRepository questions; // Repository câu hỏi
    private final QuestionGroupRepository groups; // Repository nhóm câu
    private final WritingPromptRepository writings; // Repository đề Viết
    private final MediaAssetRepository media; // Repository media
    private final MediaStorageService storage; // Dịch vụ lưu file

    // Constructor: Spring tiêm phụ thuộc
    // [Luồng] Constructor: Spring tự tạo bean SamplePaperSeeder và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public SamplePaperSeeder(ExamSourceRepository sources, ExamRepository exams, QuestionRepository questions,
                              QuestionGroupRepository groups, WritingPromptRepository writings, // groups = nhóm; writings = writings
                              MediaAssetRepository media, MediaStorageService storage) { // media = media; storage = lưu trữ
        this.sources = sources; // Gán
        this.exams = exams; // Gán
        this.questions = questions; // Gán
        this.groups = groups; // Gán
        this.writings = writings; // Gán
        this.media = media; // Gán
        this.storage = storage; // Gán
    }

    // Record Slot: một dạng trong một đề mẫu, kèm số câu đã gán trong phần thi.
    record Slot(String templateCode, Skill skill, List<Integer> numbers) {
    }

    // Hàm phụ: phân bố số câu cho từng khuôn của 1 track trong đề mẫu số paper (đề 1 lấy số câu con tối thiểu, đề 2 tối đa)
    // [Luồng] Gọi từ: SamplePaperSeeder.seedPaper() dòng 125
    static List<Slot> plan(Track track, int paper) {
        int listen = 1; // Số câu Nghe tiếp theo
        int read = track == Track.TOPIK_I ? 31 : 1; // Số câu Đọc tiếp theo (TOPIK I bắt đầu 31)
        List<Slot> slots = new ArrayList<>(); // Kết quả
        for (QuestionTemplateCatalog.Seed seed : QuestionTemplateCatalog.all()) { // Duyệt khuôn → QuestionTemplateCatalog.all() dòng 133
            if (seed.track() != track) continue; // Khác track -> bỏ
            if (seed.skill() == Skill.WRITING) { // Khuôn Viết
                int no = 50 + Integer.parseInt(seed.code().substring(seed.code().length() - 2)); // Số câu = 50 + 2 số cuối mã (VD WRI-03 -> 53)
                slots.add(checked(track, seed, List.of(no))); // Thêm slot → SamplePaperSeeder.checked() dòng 93
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            int count = paper == 1 ? seed.childMin() : seed.childMax(); // Số câu của khuôn
            int start = seed.skill() == Skill.LISTENING ? listen : read; // Số bắt đầu theo kỹ năng
            List<Integer> nos = new ArrayList<>(); // Danh sách số câu
            for (int i = 0; i < count; i++) nos.add(start + i); // Thêm số liên tiếp
            if (seed.skill() == Skill.LISTENING) listen += count; // Tăng con trỏ Nghe
            else read += count; // Tăng con trỏ Đọc
            slots.add(checked(track, seed, nos)); // Thêm slot → SamplePaperSeeder.checked() dòng 93
        }
        return List.copyOf(slots); // Trả danh sách
    }

    // Hàm phụ: kiểm tra số câu nằm trong phần thi rồi tạo Slot
    // [Luồng] Gọi từ: SamplePaperSeeder.plan() dòng 77, 86
    private static Slot checked(Track track, QuestionTemplateCatalog.Seed seed, List<Integer> nos) {
        QuestionTypeCatalog.Section section = QuestionTypeCatalog.section(track, seed.skill()) // Phần thi của kỹ năng → QuestionTypeCatalog.section() dòng 227
                .orElseThrow(() -> new IllegalStateException("Không có phần " + seed.skill() + " của " + track));
        for (int no : nos) { // Duyệt số câu
            if (no < section.firstNo() || no > section.lastNo()) { // Ngoài phạm vi -> lỗi
                throw new IllegalStateException(seed.code() + " rơi vào câu " + no + ", ngoài " + section.firstNo() + "–" + section.lastNo()); // báo lỗi: rơi vào câu
            }
        }
        return new Slot(seed.code(), seed.skill(), List.copyOf(nos)); // Tạo slot
    }

    // ===== CHẠY KHI KHỞI ĐỘNG =====
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Override
    @Transactional // 1 transaction
    public void run(ApplicationArguments args) {
        boolean already = sources.findAll().stream().anyMatch(s -> MARK.equals(s.getNote())); // Đã có đề mẫu?
        if (already) { // Có -> bỏ qua
            log.info("Đề mẫu đã có ({}), bỏ qua.", MARK); // Ghi log
            return;
        }
        for (Track track : Track.values()) { // Mỗi track
            for (int paper = 1; paper <= 2; paper++) { // 2 đề
                seedPaper(track, paper, paper == 1); // Đề 1 phát hành, đề 2 nháp → SamplePaperSeeder.seedPaper() dòng 124
            }
        }
        log.info("Đã thêm 4 đề mẫu. Mỗi dạng TOPIK I và TOPIK II có trong Đề mẫu 1 (đã phát hành) và Đề mẫu 2 (nháp)."); // Ghi log
    }

    // Hàm phụ: tạo 1 đề mẫu (nguồn đề + câu + đề thi, đề 1 thì phát hành kèm mini)
    // [Luồng] Gọi từ: SamplePaperSeeder.run() dòng 116
    private void seedPaper(Track track, int paper, boolean publish) {
        List<Slot> slots = plan(track, paper); // Phân bố câu → SamplePaperSeeder.plan() dòng 69
        int count = slots.stream().mapToInt(s -> s.numbers().size()).sum(); // Tổng số câu
        ExamSource source = new ExamSource(); // Nguồn đề mới
        source.setName(track.getLabel() + " · Đề mẫu " + paper); // Tên
        source.setTrack(track); // Track
        source.setExpectedCount(count); // Số câu dự kiến
        source.setAssessment(false); // Không phải đề đánh giá
        source.setCopyrightNote("Đề mẫu nội bộ, dùng để xem ngân hàng và thư viện."); // Ghi chú bản quyền
        source.setNote(MARK); // Dấu đề mẫu
        source.setStatus(SourceStatus.ACTIVE); // ACTIVE
        source.setCreatedBy("Hệ thống"); // Người tạo
        source.setActivatedAt(LocalDateTime.now()); // Thời điểm kích hoạt
        sources.save(source); // Lưu DB
        storeMedia(source); // Hàm phụ storeMedia(): file media demo → SamplePaperSeeder.storeMedia() dòng 311

        List<Question> created = new ArrayList<>(); // Câu Nghe/Đọc đã tạo
        List<WritingPrompt> createdWriting = new ArrayList<>(); // Đề Viết đã tạo
        for (Slot slot : slots) { // Duyệt slot
            QuestionTemplateCatalog.Seed seed = QuestionTemplateCatalog.all().stream() // Tìm khuôn theo mã → QuestionTemplateCatalog.all() dòng 133
                    .filter(s -> s.code().equals(slot.templateCode()))
                    .findFirst() // lấy phần tử đầu tiên
                    .orElseThrow(); // không có thì báo lỗi
            if (seed.skill() == Skill.WRITING) { // Khuôn Viết
                createdWriting.add(writing(source, seed, paper, slot.numbers().get(0))); // Hàm phụ writing(): tạo đề Viết → SamplePaperSeeder.writing() dòng 286
            } else { // trường hợp còn lại
                created.addAll(questions(source, seed, paper, slot.numbers())); // Hàm phụ questions(): tạo nhóm + câu → SamplePaperSeeder.questions() dòng 237
            }
        }

        Exam exam = new Exam(); // Đề thi mới
        exam.setCode(Codes.temporary()); // Mã tạm → Codes.temporary() dòng 15
        exam.setName(source.getName()); // Tên
        exam.setTrack(track); // Track
        exam.setKind(ExamKind.FULL); // Đề đầy đủ
        exam.setSeqNo(exams.maxSeqNo(track, ExamKind.FULL) + 1); // Số thứ tự tiếp theo → ExamRepository.maxSeqNo() dòng 56
        exam.setSource(source); // Nguồn
        exam.setCreatedBy("Hệ thống"); // Người tạo
        for (QuestionTypeCatalog.Section section : QuestionTypeCatalog.sections(track)) { // Thời gian từng phần theo catalog → QuestionTypeCatalog.sections() dòng 213
            switch (section.skill()) { // xét theo giá trị section.skill()
                case LISTENING -> exam.setListeningMinutes(section.minutes()); // Phút Nghe
                case READING -> exam.setReadingMinutes(section.minutes()); // Phút Đọc
                case WRITING -> exam.setWritingMinutes(section.minutes()); // Phút Viết
            }
        }
        if (publish) { // Phát hành
            exam.setStatus(ExamStatus.PUBLISHED); // PUBLISHED
            exam.setPublishedAt(LocalDateTime.now()); // Thời điểm
        } else { // trường hợp còn lại
            exam.setStatus(ExamStatus.DRAFT); // Nháp
        }
        exams.save(exam); // Lưu để có id
        exam.setCode(String.format("EX%04d", exam.getId())); // Mã chính thức EX0001...
        for (Question q : created) { // Gắn câu vào đề
            exam.getItems().add(new ExamItem(exam, q.getSkill(), q.getOriginalNo(), q.getTypeCode(), q)); // Tạo ExamItem (phần, số câu, dạng, câu)
        }
        for (WritingPrompt p : createdWriting) { // Gắn đề Viết
            switch (p.getNo()) { // xét theo giá trị p.getNo()
                case 51 -> exam.setWriting51(p); // Câu 51
                case 52 -> exam.setWriting52(p); // Câu 52
                case 53 -> exam.setWriting53(p); // Câu 53
                case 54 -> exam.setWriting54(p); // Câu 54
                default -> throw new IllegalStateException("Đề Viết không thuộc 51–54: " + p.getNo()); // các trường hợp khác
            }
        }
        exams.save(exam); // Lưu
        if (publish) publishMinis(exam); // Đề 1 -> tạo các đề mini → SamplePaperSeeder.publishMinis() dòng 195
    }

    // Hàm phụ: tạo đề mini cho từng phần có câu của đề gốc
    // [Luồng] Gọi từ: SamplePaperSeeder.seedPaper() dòng 190
    private void publishMinis(Exam parent) {
        for (QuestionTypeCatalog.Section section : QuestionTypeCatalog.sections(parent.getTrack())) { // Duyệt phần thi → QuestionTypeCatalog.sections() dòng 213
            ExamKind kind = ExamKind.valueOf(section.skill().name()); // Loại mini theo kỹ năng
            if (kind == ExamKind.WRITING && parent.writingPrompts().isEmpty()) continue; // Viết mà không có đề Viết -> bỏ → Exam.writingPrompts() dòng 120
            if (kind != ExamKind.WRITING && parent.getItems().stream().noneMatch(it -> it.getSection() == section.skill())) { // Phần không có câu -> bỏ
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            Exam mini = new Exam(); // Đề mini mới
            mini.setCode(Codes.temporary()); // Mã tạm → Codes.temporary() dòng 15
            mini.setKind(kind); // Loại
            mini.setTrack(parent.getTrack()); // Track
            mini.setParent(parent); // Đề gốc
            mini.setAuto(true); // Tự sinh
            mini.setSource(parent.getSource()); // Nguồn
            mini.setSeqNo(parent.getSeqNo()); // Số thứ tự
            mini.setName("Mini " + section.skill().getLabel() + " " + parent.getTrack().getLabel() + " · Đề " + parent.getSeqNo()); // Tên
            mini.setStatus(ExamStatus.PUBLISHED); // Phát hành
            mini.setPublishedAt(parent.getPublishedAt()); // Thời điểm
            mini.setListeningMinutes(parent.getListeningMinutes()); // Phút Nghe
            mini.setReadingMinutes(parent.getReadingMinutes()); // Phút Đọc
            mini.setWritingMinutes(parent.getWritingMinutes()); // Phút Viết
            mini.setCreatedBy("Hệ thống"); // Người tạo
            exams.save(mini); // Lưu để có id
            mini.setCode(parent.getCode() + "-" + section.skill().name().charAt(0)); // Mã = mã gốc + chữ đầu kỹ năng
            if (kind == ExamKind.WRITING) { // Mini Viết: dùng lại đề Viết
                mini.setWriting51(parent.getWriting51()); // gọi mini.setWriting51()
                mini.setWriting52(parent.getWriting52()); // gọi mini.setWriting52()
                mini.setWriting53(parent.getWriting53()); // gọi mini.setWriting53()
                mini.setWriting54(parent.getWriting54()); // gọi mini.setWriting54()
            } else { // Mini Nghe/Đọc: chép câu của phần
                for (ExamItem it : parent.getItems()) { // Duyệt câu gốc
                    if (it.getSection() == section.skill()) { // Cùng phần
                        mini.getItems().add(new ExamItem(mini, it.getSection(), it.getNo(), it.getTypeCode(), it.getQuestion())); // Thêm ExamItem
                    }
                }
            }
            exams.save(mini); // Lưu
        }
    }

    // Hàm phụ: tạo 1 nhóm và các câu Nghe/Đọc demo cho 1 khuôn
    // [Luồng] Gọi từ: SamplePaperSeeder.seedPaper() dòng 150
    private List<Question> questions(ExamSource source, QuestionTemplateCatalog.Seed seed, int paper, List<Integer> nos) {
        String typeCode = typeCode(seed.code()); // Mã dạng của khuôn → SamplePaperSeeder.typeCode() dòng 340
        QuestionGroup group = new QuestionGroup(); // Nhóm mới
        group.setSource(source); // Nguồn
        group.setTypeCode(typeCode); // Mã dạng
        group.setSkill(seed.skill()); // Kỹ năng
        group.setSize(nos.size()); // Số câu trong nhóm
        group.setGroupKey("S" + paper + "-" + seed.code()); // Khóa nhóm
        if (seed.skill() == Skill.LISTENING) { // Nghe
            group.setAudioFile("nghe.mp3"); // File nghe
            group.setScriptKo("가: 샘플 " + paper + " " + seed.code() + " 입니다. 나: 네, 알겠습니다."); // Phụ đề
        }
        if (seed.skill() == Skill.READING) { // Đọc
            group.setPassageKo("샘플 " + paper + ". " + seed.code() + ". 학생들이 도서관에서 책을 읽습니다."); // Đoạn văn
            if (seed.imageScope() == ResourceScope.GROUP) group.setImageFile("bieu-do.png"); // Khuôn có ảnh ở nhóm
        }
        groups.save(group); // Lưu nhóm
        List<Question> saved = new ArrayList<>(); // Câu đã lưu
        String[] options = options(seed); // Lựa chọn theo cách hiển thị → SamplePaperSeeder.options() dòng 348
        for (int no : nos) { // Mỗi số câu 1 câu hỏi
            int answer = (no % 4) + 1; // Đáp án xoay vòng
            Question q = new Question(); // Câu mới
            q.setSource(source); // Nguồn
            q.setTypeCode(typeCode); // Mã dạng
            q.setTemplateCode(seed.code()); // Mã khuôn
            q.setTrack(source.getTrack()); // Track
            q.setSkill(seed.skill()); // Kỹ năng
            q.setOriginalNo(no); // Số câu gốc
            q.setGroup(group); // Nhóm
            q.setPromptKo("(Đề mẫu " + paper + ") " + seed.name() + " — câu " + no); // Câu hỏi
            q.setOption1(options[0]); // Lựa chọn 1
            q.setOption2(options[1]); // Lựa chọn 2
            q.setOption3(options[2]); // Lựa chọn 3
            q.setOption4(options[3]); // Lựa chọn 4
            q.setAnswerIndex(answer); // Đáp án
            q.setExplanationVi("Đề mẫu " + paper + " · " + seed.code() + " · " + seed.name() + ". Đáp án " + answer + "."); // Giải thích
            q.setPurpose(QuestionPurpose.EXAM); // Dùng trong đề thi
            q.setStatus(QuestionStatus.ACTIVE); // ACTIVE
            q.setContentHash(ExamImportValidator.contentHash(q.getPromptKo(), group.getPassageKo(), group.getScriptKo(), options)); // Băm nội dung chống trùng → ExamImportValidator.contentHash() dòng 655
            q.setCode(Codes.temporary()); // Mã tạm → Codes.temporary() dòng 15
            questions.save(q); // Lưu
            q.setCode(String.format("E%04d", q.getId())); // Mã chính thức
            saved.add(q); // Thêm vào kết quả
        }
        return saved; // Trả danh sách
    }

    // Hàm phụ: tạo 1 đề Viết demo
    // [Luồng] Gọi từ: SamplePaperSeeder.seedPaper() dòng 148
    private WritingPrompt writing(ExamSource source, QuestionTemplateCatalog.Seed seed, int paper, int no) {
        WritingPrompt p = new WritingPrompt(); // Đề Viết mới
        p.setSource(source); // Nguồn
        p.setNo(no); // Số câu
        p.setPromptKo("(Đề mẫu " + paper + ") " + seed.name() + " — câu " + no); // Đề bài
        if (seed.answerType() == AnswerType.ACCEPT_KEYS) { // Câu 51/52: đáp án chấp nhận
            p.setKeys1("오후에 만나요"); // ㉠
            p.setKeys2("도서관 앞에서"); // ㉡
            p.setModelAnswer("오후에 만나요. 도서관 앞에서."); // Bài mẫu
        } else {
            p.setModelAnswer(no == 53 // Câu 53/54: bài mẫu
                    ? "도서관 이용자가 계속 늘고 있습니다."
                    : "한국어 공부는 매일 조금씩 하는 것이 좋습니다."); // tiếp biểu thức của dòng trên
        }
        if ("TPL2-WRI-03".equals(seed.code())) p.setChartImage("bieu-do.png"); // Câu 53 có biểu đồ
        p.setRubricNote(seed.rubric()); // Tiêu chí chấm
        p.setStatus(QuestionStatus.ACTIVE); // ACTIVE
        p.setCode(Codes.temporary()); // Mã tạm → Codes.temporary() dòng 15
        writings.save(p); // Lưu
        p.setCode(String.format("W%04d", p.getId())); // Mã chính thức W0001...
        return p; // Trả đề
    }

    // Hàm phụ: lưu bộ file media demo cho nguồn đề
    // [Luồng] Gọi từ: SamplePaperSeeder.seedPaper() dòng 138
    private void storeMedia(ExamSource source) {
        byte[] mp3 = mpegFrame(); // Dữ liệu mp3 → SamplePaperSeeder.mpegFrame() dòng 363
        put(source, "nghe.mp3", MediaKind.AUDIO, mp3); // File nghe → SamplePaperSeeder.put() dòng 323
        put(source, "a1.png", MediaKind.IMAGE, png(new Color(196, 60, 50), "1")); // Ảnh 1 → SamplePaperSeeder.put() dòng 323 → SamplePaperSeeder.png() dòng 375
        put(source, "a2.png", MediaKind.IMAGE, png(new Color(40, 90, 170), "2")); // Ảnh 2 → SamplePaperSeeder.put() dòng 323 → SamplePaperSeeder.png() dòng 375
        put(source, "a3.png", MediaKind.IMAGE, png(new Color(46, 125, 80), "3")); // Ảnh 3 → SamplePaperSeeder.put() dòng 323 → SamplePaperSeeder.png() dòng 375
        put(source, "a4.png", MediaKind.IMAGE, png(new Color(210, 130, 40), "4")); // Ảnh 4 → SamplePaperSeeder.put() dòng 323 → SamplePaperSeeder.png() dòng 375
        put(source, "bieu-do.png", MediaKind.IMAGE, chartPng()); // Ảnh biểu đồ → SamplePaperSeeder.put() dòng 323 → SamplePaperSeeder.chartPng() dòng 389
    }

    // Hàm phụ: lưu 1 file media và bản ghi MediaAsset
    // [Luồng] Gọi từ: SamplePaperSeeder.storeMedia() dòng 313, 314, 315 …
    private void put(ExamSource source, String filename, MediaKind kind, byte[] bytes) {
        try { // bắt lỗi cho khối lệnh bên dưới
            Path path = storage.storeMedia(source.getId(), filename, new ByteArrayInputStream(bytes)); // Ghi file → MediaStorageService.storeMedia() dòng 106
            MediaAsset asset = new MediaAsset(); // Bản ghi
            asset.setSource(source); // Nguồn
            asset.setFilename(filename); // Tên
            asset.setKind(kind); // Loại
            asset.setSizeBytes(bytes.length); // Kích thước
            asset.setStoragePath(storage.toStored(path)); // Đường dẫn → MediaStorageService.toStored() dòng 116
            media.save(asset); // Lưu DB
        } catch (IOException e) { // Lỗi
            throw new UncheckedIOException(e); // báo lỗi
        }
    }

    // Hàm phụ: mã dạng đầu tiên của khuôn (tối đa 10 ký tự)
    // [Luồng] Gọi từ: SamplePaperSeeder.questions() dòng 238
    private static String typeCode(String template) {
        List<String> codes = QuestionTemplateCatalog.typeCodes(template); // Các mã dạng → QuestionTemplateCatalog.typeCodes() dòng 145
        String code = codes.isEmpty() ? "CUSTOM" : codes.get(0); // Không có -> CUSTOM
        return code.length() > 10 ? code.substring(0, 10) : code; // Cắt 10 ký tự
    }

    // Hàm phụ: 4 lựa chọn demo theo cách hiển thị
    // [Luồng] Gọi từ: SamplePaperSeeder.questions() dòng 255
    private static String[] options(QuestionTemplateCatalog.Seed seed) {
        if (seed.displayMode() == DisplayMode.IMAGE_CHOICE) { // Chọn tranh
            return new String[]{"a1.png", "a2.png", "a3.png", "a4.png"}; // trả new String[]{"a1.png", "a2.png", "a3.png", "a4.pn…
        }
        if (seed.displayMode() == DisplayMode.ORDERING) { // Sắp xếp
            return new String[]{"가-나-다-라", "나-가-다-라", "다-가-나-라", "라-다-나-가"}; // trả new String[]{"가-나-다-라", "나-가-다-라", "다-가-나-라", "라-…
        }
        if (seed.displayMode() == DisplayMode.INSERT) { // Chèn câu
            return new String[]{"(가)", "(나)", "(다)", "(라)"}; // trả new String[]{"(가)", "(나)", "(다)", "(라)"}
        }
        return new String[]{"네, 맞아요.", "아니요.", "잘 모르겠어요.", "내일 가요."}; // Mặc định
    }

    // Hàm phụ mpegFrame(): một khung MPEG-1 Layer III để trình duyệt nhận ra file nghe.
    // [Luồng] Gọi từ: SamplePaperSeeder.storeMedia() dòng 312
    private static byte[] mpegFrame() {
        byte[] frame = new byte[417]; // 1 frame
        frame[0] = (byte) 0xFF; // Byte đồng bộ
        frame[1] = (byte) 0xFB; // Header
        frame[2] = (byte) 0x90; // Bitrate
        byte[] all = new byte[frame.length * 4]; // 4 frame
        for (int i = 0; i < 4; i++) System.arraycopy(frame, 0, all, i * frame.length, frame.length); // Chép
        return all; // Trả byte
    }

    // Hàm phụ: ảnh 80x80 màu nền + chữ số
    // [Luồng] Gọi từ: SamplePaperSeeder.storeMedia() dòng 314, 315, 316 …
    private static byte[] png(Color color, String label) {
        BufferedImage image = new BufferedImage(80, 80, BufferedImage.TYPE_INT_RGB); // Ảnh
        Graphics2D g = image.createGraphics(); // Bút vẽ
        g.setColor(color); // Màu nền
        g.fillRect(0, 0, 80, 80); // Tô
        g.setColor(Color.WHITE); // Chữ trắng
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 28)); // Font
        g.drawString(label, 28, 50); // Vẽ chữ
        g.dispose(); // Giải phóng
        return writePng(image); // Ghi PNG → SamplePaperSeeder.writePng() dòng 406
    }

    // Hàm phụ: ảnh biểu đồ cột demo 160x90
    // [Luồng] Gọi từ: SamplePaperSeeder.storeMedia() dòng 318
    private static byte[] chartPng() {
        BufferedImage image = new BufferedImage(160, 90, BufferedImage.TYPE_INT_RGB); // Ảnh
        Graphics2D g = image.createGraphics(); // Bút vẽ
        g.setColor(Color.WHITE); // Nền trắng
        g.fillRect(0, 0, 160, 90); // Tô
        int[] heights = {30, 50, 70}; // Chiều cao 3 cột
        Color[] colors = {new Color(40, 90, 170), new Color(46, 125, 80), new Color(196, 60, 50)}; // Màu 3 cột
        for (int i = 0; i < heights.length; i++) { // Vẽ từng cột
            g.setColor(colors[i]); // Màu
            g.fillRect(20 + i * 45, 80 - heights[i], 28, heights[i]); // Vẽ cột
        }
        g.dispose(); // Giải phóng
        return writePng(image); // Ghi PNG → SamplePaperSeeder.writePng() dòng 406
    }

    // Hàm phụ: ảnh -> mảng byte PNG
    // [Luồng] Gọi từ: SamplePaperSeeder.png() dòng 384, SamplePaperSeeder.chartPng() dòng 401
    private static byte[] writePng(BufferedImage image) {
        try { // bắt lỗi cho khối lệnh bên dưới
            ByteArrayOutputStream out = new ByteArrayOutputStream(); // Bộ đệm
            if (!ImageIO.write(image, "png", out)) throw new IOException("Không ghi được PNG."); // Ghi PNG
            return out.toByteArray(); // Trả byte
        } catch (IOException e) { // Lỗi
            throw new UncheckedIOException(e); // báo lỗi
        }
    }
}
