package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.*; // Entity câu hỏi, nhóm, nguồn đề, media, enum...
import com.hottopik.repository.exam.*; // Các repository của gói exam
import com.hottopik.service.PlacementService; // Dịch vụ kiểm tra trình độ
import com.hottopik.service.exam.PlacementRules.Paper; // Enum loại đề kiểm tra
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
import java.awt.Font; // Font vẽ chữ
import java.awt.Graphics2D; // Bút vẽ 2D
import java.awt.image.BufferedImage; // Ảnh trong bộ nhớ
import java.io.ByteArrayInputStream; // Luồng đọc từ mảng byte
import java.io.ByteArrayOutputStream; // Luồng ghi ra mảng byte
import java.io.IOException; // Lỗi đọc/ghi
import java.io.InputStream; // Luồng đọc
import java.io.UncheckedIOException; // Bọc IOException thành lỗi runtime
import java.nio.file.Files; // Tiện ích file
import java.nio.file.Path; // Đường dẫn file
import java.time.LocalDateTime; // Thời điểm hiện tại
import java.util.ArrayList; // Danh sách động
import java.util.Comparator; // So sánh sắp xếp
import java.util.EnumMap; // Map theo enum
import java.util.HashMap; // HashMap
import java.util.LinkedHashMap; // Map giữ thứ tự
import java.util.List; // List
import java.util.Map; // Map

// Lớp PlacementBankSeeder: chỉ chạy ở profile local: chép câu đơn sơ cấp và soạn sẵn một bài kiểm tra trình độ nếu chưa có (dữ liệu demo).
@Component // Spring Bean
@Profile("local") // Chỉ chạy khi spring.profiles.active=local
@Order(40) // Chạy sau các seeder khác
public class PlacementBankSeeder implements ApplicationRunner { // Spring gọi run() khi khởi động

    static final String MARK = "PLACEMENT_BANK"; // Đánh dấu nguồn đề do seeder tạo

    private static final Logger log = LoggerFactory.getLogger(PlacementBankSeeder.class); // Logger

    private final QuestionRepository questions; // Repository câu hỏi
    private final ExamSourceRepository sources; // Repository nguồn đề
    private final QuestionGroupRepository groups; // Repository nhóm câu
    private final MediaAssetRepository media; // Repository file media
    private final MediaStorageService storage; // Dịch vụ lưu file
    private final PlacementLineRepository lines; // Repository dòng cấu trúc đề kiểm tra
    private final PlacementService placement; // Dịch vụ kiểm tra trình độ

    // Constructor: Spring tiêm phụ thuộc
    // [Luồng] Constructor: Spring tự tạo bean PlacementBankSeeder và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public PlacementBankSeeder(QuestionRepository questions, ExamSourceRepository sources,
                               QuestionGroupRepository groups, MediaAssetRepository media, // groups = nhóm; media = media
                               MediaStorageService storage, PlacementLineRepository lines, // storage = lưu trữ; lines = dòng
                               PlacementService placement) { // placement = kiểm tra đầu vào
        this.questions = questions; // Gán
        this.sources = sources; // Gán
        this.groups = groups; // Gán
        this.media = media; // Gán
        this.storage = storage; // Gán
        this.lines = lines; // Gán
        this.placement = placement; // Gán
    }

    // ===== CHẠY KHI KHỞI ĐỘNG =====
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Override
    @Transactional // chạy trong giao dịch DB
    public void run(ApplicationArguments args) { // 1 transaction
        Map<String, List<Question>> donors = new LinkedHashMap<>(); // Mã dạng -> câu có thể chép (câu đơn trong đề mẫu)
        for (Question question : questions.findPlacementDonors()) { // Gọi QuestionRepository.findPlacementDonors() dòng 109
            QuestionTypeDef type = QuestionTypeCatalog.byCode(question.getTypeCode()).orElse(null); // Dạng của câu → QuestionTypeCatalog.byCode() dòng 180
            if (!PlacementRules.singleQuestion(type)) continue; // Không phải dạng 1 câu -> bỏ → PlacementRules.singleQuestion() dòng 73
            donors.computeIfAbsent(type.code(), key -> new ArrayList<>()).add(question); // Gom theo mã dạng
        }
        Paper paper = PlacementRules.learnerPaper(); // Loại đề học viên làm (TOPIK I) → PlacementRules.learnerPaper() dòng 63
        Map<String, Integer> needed = new HashMap<>(PlacementRules.demo(paper)); // Số câu cần theo cấu trúc demo → PlacementRules.demo() dòng 88
        topUp(donors, needed); // Hàm phụ topUp(): bổ sung câu còn thiếu → PlacementBankSeeder.topUp() dòng 93

        if (lines.findByPaperCodeOrderBySortOrderAsc(paper.name()).isEmpty()) { // Chưa có cấu trúc đề → PlacementLineRepository.findByPaperCodeOrderBySortOrderAsc() dòng 12
            placement.save(paper.name(), PlacementRules.demo(paper)); // Gọi PlacementService.save() dòng 115: lưu cấu trúc demo → PlacementRules.demo() dòng 88
            log.info("Đã soạn {}: 10 Nghe + 10 Đọc.", paper.title()); // Ghi log
        }
    }

    // Hàm phụ topUp(): đủ câu demo cho từng dạng. Thiếu thì chép từ đề mẫu, vẫn thiếu thì viết câu tạm.
    // [Luồng] Gọi từ: PlacementBankSeeder.run() dòng 83
    private void topUp(Map<String, List<Question>> donors, Map<String, Integer> needed) {
        Map<String, Integer> have = assessmentCounts(); // Số câu ASSESSMENT đang có theo dạng → PlacementBankSeeder.assessmentCounts() dòng 125
        Map<String, Integer> missing = new LinkedHashMap<>(); // Số câu còn thiếu theo dạng
        for (Map.Entry<String, Integer> entry : needed.entrySet()) { // Duyệt dạng cần
            int gap = entry.getValue() - have.getOrDefault(entry.getKey(), 0); // Thiếu bao nhiêu
            if (gap > 0) missing.put(entry.getKey(), gap); // Ghi nhận
        }
        if (missing.isEmpty()) return; // Đủ rồi

        Map<String, Integer> fromDonors = new LinkedHashMap<>(); // Số câu chép từ đề mẫu
        for (Map.Entry<String, Integer> entry : missing.entrySet()) { // Duyệt dạng thiếu
            int copy = Math.min(entry.getValue(), donors.getOrDefault(entry.getKey(), List.of()).size()); // Số câu chép được
            if (copy > 0) fromDonors.put(entry.getKey(), copy); // Ghi nhận
        }
        if (!fromDonors.isEmpty()) copyBank(donors, fromDonors); // Hàm phụ copyBank(): chép câu → PlacementBankSeeder.copyBank() dòng 144

        questions.flush(); // Ghi DB ngay
        have = assessmentCounts(); // Đếm lại → PlacementBankSeeder.assessmentCounts() dòng 125
        for (String code : missing.keySet()) { // Duyệt dạng thiếu
            int still = needed.get(code) - have.getOrDefault(code, 0); // Còn thiếu
            if (still <= 0) continue; // Đủ -> bỏ
            QuestionTypeDef type = QuestionTypeCatalog.byCode(code).orElseThrow(); // Định nghĩa dạng → QuestionTypeCatalog.byCode() dòng 180
            ExamSource target = sourceFor(type.track()); // Nguồn đề của seeder → PlacementBankSeeder.sourceFor() dòng 135
            ensureDemoMedia(target); // Đảm bảo có file media demo → PlacementBankSeeder.ensureDemoMedia() dòng 298
            int already = have.getOrDefault(code, 0); // Số câu đã có
            for (int i = 0; i < still; i++) synthesize(type, target, already + i); // Tạo câu tạm → PlacementBankSeeder.synthesize() dòng 250
            log.info("Đã thêm {} câu demo tạm cho {}.", still, type.code()); // Ghi log
        }
    }

    // Hàm phụ: đếm câu ASSESSMENT đang ACTIVE theo mã dạng
    // [Luồng] Gọi từ: PlacementBankSeeder.topUp() dòng 94, 110
    private Map<String, Integer> assessmentCounts() {
        Map<String, Integer> have = new HashMap<>(); // Kết quả
        for (Object[] row : questions.countActiveAssessmentByType()) { // Gọi QuestionRepository.countActiveAssessmentByType() dòng 73
            have.put(String.valueOf(row[0]), ((Number) row[1]).intValue()); // [mã dạng, số lượng]
        }
        return have; // Trả map
    }

    // Hàm phụ: nguồn đề của seeder theo track (chưa có thì tạo)
    // [Luồng] Gọi từ: PlacementBankSeeder.topUp() dòng 115
    private ExamSource sourceFor(Track track) {
        for (ExamSource source : sources.findAll()) { // Duyệt nguồn đề
            if (MARK.equals(source.getNote()) && source.getTrack() == track) return source; // Đúng dấu và track
        }
        return newSource(track); // Tạo mới → PlacementBankSeeder.newSource() dòng 166
    }

    // Hàm phụ: chép câu từ đề mẫu sang nguồn đề đánh giá
    // [Luồng] Gọi từ: PlacementBankSeeder.topUp() dòng 107
    private void copyBank(Map<String, List<Question>> donors, Map<String, Integer> needed) {
        Map<Track, ExamSource> bank = new EnumMap<>(Track.class); // Track -> nguồn đề đích
        Map<Track, ExamSource> copiedFrom = new EnumMap<>(Track.class); // Track -> nguồn đề gốc đã chép media
        List<String> codes = needed.keySet().stream() // Mã dạng sắp theo thứ tự catalog
                .sorted(Comparator.comparingInt(code -> QuestionTypeCatalog.byCode(code).map(QuestionTypeDef::sortOrder).orElse(0))) // → QuestionTypeCatalog.byCode() dòng 180
                .toList(); // ra danh sách
        for (String code : codes) { // Duyệt dạng
            List<Question> pool = donors.getOrDefault(code, List.of()); // Câu có thể chép
            int count = Math.min(needed.get(code), pool.size()); // Số câu chép
            for (int i = 0; i < count; i++) { // Chép từng câu
                Question donor = pool.get(i); // Câu gốc
                ExamSource target = bank.computeIfAbsent(donor.getTrack(), this::newSource); // Nguồn đích theo track → PlacementBankSeeder.newSource() dòng 166
                ExamSource origin = donor.getSource(); // Nguồn gốc
                if (origin != null && copiedFrom.putIfAbsent(donor.getTrack(), origin) == null) copyMedia(origin, target); // Chép media 1 lần cho mỗi track → PlacementBankSeeder.copyMedia() dòng 182
                cloneQuestion(donor, target); // Hàm phụ cloneQuestion() → PlacementBankSeeder.cloneQuestion() dòng 204
            }
        }
        log.info("Đã chép câu đơn từ đề mẫu sang ngân hàng đánh giá."); // Ghi log
    }

    // Hàm phụ: tạo nguồn đề đánh giá mới
    // [Luồng] Gọi từ: PlacementBankSeeder.sourceFor() dòng 139, PlacementBankSeeder.copyBank() dòng 155
    private ExamSource newSource(Track track) {
        ExamSource source = new ExamSource(); // Entity mới
        source.setName("Ngân hàng đánh giá · " + track.getLabel()); // Tên
        source.setTrack(track); // Track
        source.setExpectedCount(0); // Số câu dự kiến 0
        source.setAssessment(true); // Dùng cho đánh giá
        source.setCopyrightNote("Câu đơn lấy từ đề mẫu local, dùng cho kiểm tra trình độ."); // Ghi chú bản quyền
        source.setNote(MARK); // Dấu của seeder
        source.setStatus(SourceStatus.ACTIVE); // ACTIVE
        source.setCreatedBy("Hệ thống"); // Người tạo
        source.setActivatedAt(LocalDateTime.now()); // Thời điểm kích hoạt
        return sources.save(source); // Lưu DB
    }

    // Hàm phụ: chép file media từ nguồn này sang nguồn khác
    // [Luồng] Gọi từ: PlacementBankSeeder.copyBank() dòng 157
    private void copyMedia(ExamSource from, ExamSource to) {
        for (MediaAsset asset : media.findBySourceIdOrderByFilenameAsc(from.getId())) { // Duyệt media nguồn gốc → MediaAssetRepository.findBySourceIdOrderByFilenameAsc() dòng 13
            if (media.findBySourceIdAndFilename(to.getId(), asset.getFilename()).isPresent()) continue; // Đã có -> bỏ → MediaAssetRepository.findBySourceIdAndFilename() dòng 16
            Path path = storage.resolveStored(asset.getStoragePath()); // Đường dẫn file gốc → MediaStorageService.resolveStored() dòng 123
            if (!Files.exists(path)) continue; // Không tồn tại -> bỏ
            try (InputStream in = Files.newInputStream(path)) { // Mở file
                Path stored = storage.storeMedia(to.getId(), asset.getFilename(), in); // Lưu sang thư mục đích → MediaStorageService.storeMedia() dòng 106
                MediaAsset copy = new MediaAsset(); // Bản ghi media mới
                copy.setSource(to); // Nguồn đích
                copy.setFilename(asset.getFilename()); // Tên file
                copy.setKind(asset.getKind()); // Loại
                copy.setSizeBytes(asset.getSizeBytes()); // Kích thước
                copy.setStoragePath(storage.toStored(stored)); // Đường dẫn lưu DB → MediaStorageService.toStored() dòng 116
                media.save(copy); // Lưu DB
            } catch (IOException e) { // nếu gặp lỗi IOException
                throw new UncheckedIOException(e); // Lỗi đọc/ghi
            }
        }
    }

    // Hàm phụ: chép 1 câu (kèm nhóm 1 câu) sang nguồn đích, đánh dấu ASSESSMENT
    // [Luồng] Gọi từ: PlacementBankSeeder.copyBank() dòng 158
    private void cloneQuestion(Question donor, ExamSource target) {
        QuestionGroup origin = donor.getGroup(); // Nhóm gốc
        QuestionGroup group = new QuestionGroup(); // Nhóm mới
        group.setSource(target); // Nguồn đích
        group.setTypeCode(donor.getTypeCode()); // Mã dạng
        group.setSkill(donor.getSkill()); // Kỹ năng
        group.setSize(1); // 1 câu
        group.setGroupKey("P-" + donor.getId()); // Khóa nhóm
        if (origin != null) { // Có nhóm gốc -> chép tài nguyên
            group.setPassageKo(origin.getPassageKo()); // Đoạn văn
            group.setScriptKo(origin.getScriptKo()); // Phụ đề
            group.setAudioFile(origin.getAudioFile()); // File nghe
            group.setImageFile(origin.getImageFile()); // Ảnh
        }
        groups.save(group); // Lưu nhóm

        Question copy = new Question(); // Câu mới
        copy.setSource(target); // Nguồn
        copy.setGroup(group); // Nhóm
        copy.setTypeCode(donor.getTypeCode()); // Mã dạng
        copy.setTemplateCode(donor.getTemplateCode()); // Mã khuôn
        copy.setTrack(donor.getTrack()); // Track
        copy.setSkill(donor.getSkill()); // Kỹ năng
        copy.setOriginalNo(donor.getOriginalNo()); // Số câu gốc
        copy.setPromptKo(donor.getPromptKo()); // Câu hỏi
        copy.setOption1(donor.getOption1()); // Lựa chọn 1
        copy.setOption2(donor.getOption2()); // Lựa chọn 2
        copy.setOption3(donor.getOption3()); // Lựa chọn 3
        copy.setOption4(donor.getOption4()); // Lựa chọn 4
        copy.setAnswerIndex(donor.getAnswerIndex()); // Đáp án
        copy.setPurpose(QuestionPurpose.ASSESSMENT); // Dùng cho kiểm tra trình độ
        copy.setStatus(QuestionStatus.ACTIVE); // ACTIVE
        copy.setExplanationVi(donor.getExplanationVi()); // Giải thích
        copy.setContentHash(ExamImportValidator.contentHash( // Gọi ExamImportValidator.contentHash() dòng 649: băm nội dung (thêm id gốc để không trùng)
                donor.getPromptKo() + "\n" + donor.getId(),
                origin == null ? null : origin.getPassageKo(), // cập nhật origin
                origin == null ? null : origin.getScriptKo(), // cập nhật origin
                new String[]{donor.getOption1(), donor.getOption2(), donor.getOption3(), donor.getOption4()})); // gọi donor.getOption1()
        copy.setCode(Codes.temporary()); // Mã tạm → Codes.temporary() dòng 15
        questions.save(copy); // Lưu để có id
        copy.setCode(String.format("E%04d", copy.getId())); // Mã chính thức E0001...
        target.setExpectedCount(target.getExpectedCount() + 1); // Tăng số câu của nguồn
    }

    // Hàm phụ: tạo câu demo tạm cho dạng còn thiếu
    // [Luồng] Gọi từ: PlacementBankSeeder.topUp() dòng 118
    private void synthesize(QuestionTypeDef type, ExamSource target, int index) {
        boolean image = type.imageRequired(); // Dạng cần ảnh?
        QuestionGroup group = new QuestionGroup(); // Nhóm mới
        group.setSource(target); // Nguồn
        group.setTypeCode(type.code()); // Mã dạng
        group.setSkill(type.skill()); // Kỹ năng
        group.setSize(1); // 1 câu
        group.setGroupKey("D-" + type.code() + "-" + index); // Khóa nhóm
        if (type.skill() == Skill.LISTENING) { // Nghe
            group.setAudioFile("nghe.mp3"); // File nghe demo
            group.setScriptKo("가: 안녕하세요. 나: 네, 안녕하세요."); // Phụ đề demo
        } else { // Đọc
            group.setPassageKo("이것은 예시 지문입니다. 학생들이 도서관에서 책을 읽습니다."); // Đoạn văn demo
        }
        groups.save(group); // Lưu nhóm

        String[] options = image // Lựa chọn: ảnh hoặc chữ
                ? new String[]{"a1.png", "a2.png", "a3.png", "a4.png"}
                : new String[]{"네, 맞아요.", "아니요.", "잘 모르겠어요.", "내일 가요."}; // tiếp biểu thức của dòng trên
        int answer = (index % 4) + 1; // Đáp án xoay vòng 1..4
        String prompt = "(Demo) " + type.name() + " · câu " + (index + 1); // Câu hỏi demo
        Question question = new Question(); // Câu mới
        question.setSource(target); // Nguồn
        question.setGroup(group); // Nhóm
        question.setTypeCode(type.code()); // Mã dạng
        question.setTemplateCode(QuestionTemplateCatalog.templateCode(type.code())); // Mã khuôn → QuestionTemplateCatalog.templateCode() dòng 139
        question.setTrack(type.track()); // Track
        question.setSkill(type.skill()); // Kỹ năng
        question.setOriginalNo(type.numbers().get(Math.min(index, type.numbers().size() - 1))); // Số câu gốc trong dải của dạng → QuestionTypeDef.numbers() dòng 52
        question.setPromptKo(prompt); // Câu hỏi
        question.setOption1(options[0]); // Lựa chọn 1
        question.setOption2(options[1]); // Lựa chọn 2
        question.setOption3(options[2]); // Lựa chọn 3
        question.setOption4(options[3]); // Lựa chọn 4
        question.setAnswerIndex(answer); // Đáp án
        question.setPurpose(QuestionPurpose.ASSESSMENT); // ASSESSMENT
        question.setStatus(QuestionStatus.ACTIVE); // ACTIVE
        question.setExplanationVi("Câu demo tạm. Đáp án " + answer + "."); // Giải thích
        question.setContentHash(ExamImportValidator.contentHash(prompt + "\n" + type.code() + "\n" + index, // Băm nội dung → ExamImportValidator.contentHash() dòng 649
                group.getPassageKo(), group.getScriptKo(), options));
        question.setCode(Codes.temporary()); // Mã tạm → Codes.temporary() dòng 15
        questions.save(question); // Lưu
        question.setCode(String.format("E%04d", question.getId())); // Mã chính thức
        target.setExpectedCount(target.getExpectedCount() + 1); // Tăng số câu
    }

    // Hàm phụ: tạo file media demo (1 mp3 + 4 ảnh) cho nguồn đề
    // [Luồng] Gọi từ: PlacementBankSeeder.topUp() dòng 116
    private void ensureDemoMedia(ExamSource source) {
        putMedia(source, "nghe.mp3", MediaKind.AUDIO, mpegFrame()); // File nghe → PlacementBankSeeder.putMedia() dòng 308 → PlacementBankSeeder.mpegFrame() dòng 326
        putMedia(source, "a1.png", MediaKind.IMAGE, png(new Color(196, 60, 50), "1")); // Ảnh 1 → PlacementBankSeeder.putMedia() dòng 308 → PlacementBankSeeder.png() dòng 338
        putMedia(source, "a2.png", MediaKind.IMAGE, png(new Color(40, 90, 170), "2")); // Ảnh 2 → PlacementBankSeeder.putMedia() dòng 308 → PlacementBankSeeder.png() dòng 338
        putMedia(source, "a3.png", MediaKind.IMAGE, png(new Color(46, 125, 80), "3")); // Ảnh 3 → PlacementBankSeeder.putMedia() dòng 308 → PlacementBankSeeder.png() dòng 338
        putMedia(source, "a4.png", MediaKind.IMAGE, png(new Color(210, 130, 40), "4")); // Ảnh 4 → PlacementBankSeeder.putMedia() dòng 308 → PlacementBankSeeder.png() dòng 338
    }

    // Hàm phụ: lưu 1 file media từ mảng byte (bỏ qua nếu đã có)
    // [Luồng] Gọi từ: PlacementBankSeeder.ensureDemoMedia() dòng 299, 300, 301 …
    private void putMedia(ExamSource source, String filename, MediaKind kind, byte[] bytes) {
        if (media.findBySourceIdAndFilename(source.getId(), filename).isPresent()) return; // Đã có → MediaAssetRepository.findBySourceIdAndFilename() dòng 16
        try (InputStream in = new ByteArrayInputStream(bytes)) { // Luồng đọc
            Path stored = storage.storeMedia(source.getId(), filename, in); // Lưu file → MediaStorageService.storeMedia() dòng 106
            MediaAsset asset = new MediaAsset(); // Bản ghi media
            asset.setSource(source); // Nguồn
            asset.setFilename(filename); // Tên
            asset.setKind(kind); // Loại
            asset.setSizeBytes(bytes.length); // Kích thước
            asset.setStoragePath(storage.toStored(stored)); // Đường dẫn → MediaStorageService.toStored() dòng 116
            media.save(asset); // Lưu DB
        } catch (IOException e) { // nếu gặp lỗi IOException
            throw new UncheckedIOException(e); // báo lỗi
        }
    }

    // Hàm phụ: tạo dữ liệu mp3 tối thiểu (4 frame rỗng) để trình duyệt phát được
    // [Luồng] Gọi từ: PlacementBankSeeder.ensureDemoMedia() dòng 299
    private static byte[] mpegFrame() {
        byte[] frame = new byte[417]; // 1 frame 417 byte
        frame[0] = (byte) 0xFF; // Byte đồng bộ
        frame[1] = (byte) 0xFB; // Header MPEG
        frame[2] = (byte) 0x90; // Bitrate/tần số
        byte[] all = new byte[frame.length * 4]; // 4 frame
        for (int i = 0; i < 4; i++) System.arraycopy(frame, 0, all, i * frame.length, frame.length); // Chép frame
        return all; // Trả byte
    }

    // Hàm phụ: vẽ ảnh PNG 80x80 màu nền + chữ số
    // [Luồng] Gọi từ: PlacementBankSeeder.ensureDemoMedia() dòng 300, 301, 302 …
    private static byte[] png(Color color, String label) {
        BufferedImage image = new BufferedImage(80, 80, BufferedImage.TYPE_INT_RGB); // Ảnh mới
        Graphics2D g = image.createGraphics(); // Bút vẽ
        g.setColor(color); // Màu nền
        g.fillRect(0, 0, 80, 80); // Tô nền
        g.setColor(Color.WHITE); // Chữ trắng
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 32)); // Font
        g.drawString(label, 28, 50); // Vẽ chữ
        g.dispose(); // Giải phóng
        try { // bắt lỗi cho khối lệnh bên dưới
            ByteArrayOutputStream out = new ByteArrayOutputStream(); // Bộ đệm
            ImageIO.write(image, "png", out); // Ghi PNG
            return out.toByteArray(); // Trả byte
        } catch (IOException e) { // nếu gặp lỗi IOException
            throw new UncheckedIOException(e); // báo lỗi
        }
    }
}
