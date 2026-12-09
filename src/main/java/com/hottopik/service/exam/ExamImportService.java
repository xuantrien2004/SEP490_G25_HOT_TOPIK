package com.hottopik.service.exam; // gói service đề thi

import com.fasterxml.jackson.annotation.JsonAutoDetect; // Jackson: cho phép đọc/ghi field private (lưu bản nháp)
import com.fasterxml.jackson.annotation.PropertyAccessor; // Jackson: loại accessor (FIELD)
import com.fasterxml.jackson.core.type.TypeReference; // kiểu generic cho Jackson
import com.fasterxml.jackson.databind.ObjectMapper; // Jackson: chuyển object <-> JSON
import com.hottopik.entity.exam.*; // entity đề: ExamSource, ImportJob, MediaAsset, Question, QuestionGroup, WritingPrompt, Track, Skill...
import com.hottopik.repository.exam.*; // các repository của gói exam
import com.hottopik.service.AdminSystemService; // service audit log
import com.hottopik.service.exam.ParsedWorkbook.QuestionRow; // 1 dòng câu trắc nghiệm của ParsedWorkbook
import com.hottopik.service.exam.ParsedWorkbook.WritingRow; // 1 dòng câu Viết của ParsedWorkbook
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB
import org.springframework.transaction.support.TransactionSynchronization; // callback sau khi transaction commit / rollback
import org.springframework.transaction.support.TransactionSynchronizationManager; // đăng ký callback cho transaction hiện tại
import org.springframework.web.multipart.MultipartFile; // file upload từ form

import java.io.ByteArrayInputStream; // đọc mảng byte như stream
import java.io.IOException; // lỗi đọc/ghi file
import java.io.InputStream; // luồng đọc file
import java.nio.charset.StandardCharsets; // mã hoá UTF-8
import java.nio.file.Files; // thao tác file trên ổ đĩa
import java.nio.file.Path; // đường dẫn file
import java.nio.file.StandardCopyOption; // tuỳ chọn ghi đè khi copy
import java.time.LocalDateTime; // thời điểm tạo / hết hạn
import java.util.*; // List, Map, Set, Optional, Comparator...
import java.util.concurrent.ConcurrentHashMap; // map an toàn đa luồng (bộ nhớ tạm import)
import java.util.stream.Collectors; // gom stream
import java.util.zip.ZipEntry; // 1 file trong zip
import java.util.zip.ZipInputStream; // đọc file zip

// Nhập đề mới bằng Excel theo 4 bước (BRD 8.1): 1) tạo nguồn đề, 2) tải Excel / âm thanh / ảnh, 3) kiểm tra lỗi, 4) kích hoạt vào ngân hàng.
// Gọi chủ yếu từ ContentExamController (/content/sources/**); findMedia()/mediaPath() còn được Learner/Practice/Placement/Writing/QuestionReport/QuestionCorrection controller dùng để phát file media.
// ===== ExamImportService: NHẬP ĐỀ THI =====
@Service // Spring bean
public class ExamImportService { // khai báo class

    // ===== RECORD SourceForm: FORM TẠO NGUỒN ĐỀ =====
    public record SourceForm(String name, Track track, Integer year, Integer round, Integer expectedCount, // tên, cấp thi, năm, kỳ thi, số câu dự kiến
                             boolean assessment, String copyrightNote, String note) { // nguồn dành cho đánh giá, ghi chú bản quyền, ghi chú
    }

    // ===== RECORD MediaUploadReport: KẾT QUẢ TẢI MEDIA =====
    public record MediaUploadReport(int stored, List<String> rejected) { // stored = số file đã lưu, rejected = file bị từ chối kèm lý do
    }

    // ===== RECORD ActivationResult: KẾT QUẢ KÍCH HOẠT =====
    public record ActivationResult(int questionCount, int writingCount, Long examId) { // số câu trắc nghiệm, số câu Viết, id đề Full Mock (nếu có)
    }

    // ===== RECORD ConfirmResult: KẾT QUẢ XÁC NHẬN NHẬP EXCEL =====
    public record ConfirmResult(ImportJob job, Skill skill, int totalRows) { // job nhập, kỹ năng, tổng số dòng
    }

    // ===== RECORD ImportPreCheckReport: BÁO CÁO KIỂM TRA TRƯỚC KHI NHẬP EXCEL =====
    public record ImportPreCheckReport(
            boolean ok, // không có lỗi chặn
            String token, // token để bấm "Xác nhận nhập"
            String fileName, // tên file
            String track, // cấp thi
            String skill, // kỹ năng
            int totalRows, // tổng số dòng
            int validRows, // số dòng hợp lệ
            int errorRows, // số dòng lỗi
            int duplicateRows, // số dòng trùng
            int warningRows, // số dòng có cảnh báo
            List<PreCheckIssue> issues // danh sách vấn đề
    ) {
    }

    // ===== RECORD PreCheckIssue: 1 VẤN ĐỀ TRONG BÁO CÁO =====
    public record PreCheckIssue(
            String sheet, // sheet
            Integer row, // dòng Excel
            String skill, // kỹ năng
            Integer no, // số câu
            String severity, // ERROR / WARNING
            String issueType, // loại vấn đề
            String message // thông điệp
    ) {
    }

    // ===== RECORD TempImportEntry: FILE EXCEL TẠM CHỜ XÁC NHẬN =====
    public record TempImportEntry(
            Path filePath, // đường dẫn file tạm
            String originalFilename, // tên file gốc
            Long sourceId, // nguồn đề
            Skill skill, // kỹ năng
            LocalDateTime createdAt, // thời điểm tạo (hết hạn sau 30 phút)
            Set<String> validQuestionKeys, // các câu trắc nghiệm hợp lệ được nhập
            Set<Integer> validWritingNos // các câu Viết hợp lệ được nhập
    ) {
        public TempImportEntry(Path filePath, String originalFilename, Long sourceId, Skill skill, LocalDateTime createdAt) { // constructor phụ không có danh sách câu hợp lệ
            this(filePath, originalFilename, sourceId, skill, createdAt, Set.of(), Set.of()); // gọi constructor chính với tập rỗng
        }
    }

    // ===== RECORD BulkAudioPreCheckReport: BÁO CÁO KIỂM TRA FILE ZIP ÂM THANH =====
    public record BulkAudioPreCheckReport(
            boolean ok, // không có lỗi chặn
            String token, // token xác nhận
            String zipFileName, // tên file zip
            String track, // cấp thi
            int totalExpected, // số câu Nghe cần file
            int validCount, // số file hợp lệ
            int missingCount, // số câu thiếu file
            int errorCount, // số lỗi
            List<Integer> missingQuestions, // các câu thiếu file
            List<BulkAudioMatch> matches, // các file khớp câu
            List<BulkAudioIssue> issues // các vấn đề
    ) {
    }

    // ===== RECORD BulkAudioMatch: 1 FILE ÂM THANH KHỚP CÂU =====
    public record BulkAudioMatch(
            String filename, // tên file
            List<Integer> questionNos, // các số câu đọc từ tên file
            String questionLabel, // nhãn câu
            long sizeBytes, // dung lượng byte
            String sizeFormatted // dung lượng dạng chữ
    ) {
    }

    // ===== RECORD BulkAudioIssue: 1 VẤN ĐỀ CỦA FILE ÂM THANH =====
    public record BulkAudioIssue(
            String filename, // tên file
            List<Integer> questionNos, // các số câu
            String severity, // ERROR / WARNING
            String message // thông điệp
    ) {
    }

    // ===== RECORD BulkAudioConfirmResult: KẾT QUẢ XÁC NHẬN ZIP ÂM THANH =====
    public record BulkAudioConfirmResult(
            int totalFiles, // số file
            int updatedQuestions, // số câu được gắn file
            String message, // thông báo
            String redirectUrl // link quay về
    ) {
    }

    // ===== RECORD TempBulkAudioEntry: ZIP ÂM THANH TẠM CHỜ XÁC NHẬN =====
    public record TempBulkAudioEntry(
            String token, // token
            Path tempDir, // thư mục giải nén tạm
            String originalFilename, // tên file gốc
            Long sourceId, // nguồn đề
            Track track, // cấp thi
            Map<Integer, String> validFiles, // số câu -> file hợp lệ
            LocalDateTime createdAt // thời điểm tạo
    ) {
    }

    private static final ObjectMapper JSON = new ObjectMapper(); // Jackson đọc/ghi JSON chung
    private static final ObjectMapper DRAFT_JSON = new ObjectMapper() // Jackson ghi bản nháp ParsedWorkbook
            .setVisibility(PropertyAccessor.FIELD, JsonAutoDetect.Visibility.ANY); // đọc/ghi trực tiếp field (ParsedWorkbook dùng field public không getter)
    static final String MANUAL_PATH = "manual"; // giá trị filePath đánh dấu job nhập trên web (không phải file Excel)

    private final ExamSourceRepository sources; // repo nguồn đề
    private final ImportJobRepository jobs; // repo lần nhập (ImportJob)
    private final MediaAssetRepository media; // repo file media
    private final QuestionRepository questions; // repo câu trắc nghiệm
    private final QuestionGroupRepository groups; // repo nhóm câu
    private final WritingPromptRepository writingPrompts; // repo đề Viết
    private final MediaStorageService storage; // service lưu file lên ổ đĩa
    private final ExamComposerService composer; // service soạn đề (tạo Full Mock sau khi kích hoạt)
    private final AdminSystemService audit; // service audit log
    private final QuestionTemplateRepository templateRepo; // repo template dạng câu

    // ===== CONSTRUCTOR =====
    // Spring tự inject các repository / service
    public ExamImportService(ExamSourceRepository sources, ImportJobRepository jobs, MediaAssetRepository media, // repo nguồn đề, lần nhập, media
                             QuestionRepository questions, QuestionGroupRepository groups, // repo câu hỏi, nhóm câu
                             WritingPromptRepository writingPrompts, MediaStorageService storage, // repo đề Viết, service lưu file
                             ExamComposerService composer, AdminSystemService audit, // service soạn đề, audit
                             QuestionTemplateRepository templateRepo) { // repo template
        this.sources = sources; // gán repo nguồn đề
        this.jobs = jobs; // gán repo lần nhập
        this.media = media; // gán repo media
        this.questions = questions; // gán repo câu hỏi
        this.groups = groups; // gán repo nhóm câu
        this.writingPrompts = writingPrompts; // gán repo đề Viết
        this.storage = storage; // gán service lưu file
        this.composer = composer; // gán service soạn đề
        this.audit = audit; // gán service audit
        this.templateRepo = templateRepo; // gán repo template
    }

    // ------------------------------------------------------------------ Bước 1: tạo nguồn đề

    // ===== BƯỚC 1: TẠO NGUỒN ĐỀ =====
    // Gọi từ ContentExamController (form tạo nguồn đề)
    @Transactional // giao dịch DB
    public ExamSource createSource(SourceForm f, Actor actor) { // f = dữ liệu form, actor = Content Manager
        requireContent(actor); // chỉ Content Manager (requireContent)
        String name = trim(f.name()); // tên đã trim
        if (name == null || name.length() < 3 || name.length() > 200) { // độ dài tên 3..200
            throw new ExamDomainException("Tên nguồn đề dài từ 3 đến 200 ký tự."); // báo lỗi
        }
        if (f.track() == null) throw new ExamDomainException("Chọn track TOPIK I hoặc TOPIK II."); // bắt buộc chọn cấp thi
        int full = QuestionTypeCatalog.fullExamCount(f.track()); // số câu của đề đầy đủ theo cấp thi
        int expected = f.expectedCount() == null ? full : f.expectedCount(); // số câu dự kiến (mặc định = đề đầy đủ)
        if (expected < 1 || expected > full) { // ngoài khoảng hợp lệ
            throw new ExamDomainException("Số câu dự kiến của " + f.track().getLabel() + " từ 1 đến " + full + "."); // báo lỗi
        }
        if (f.year() != null && (f.year() < 1997 || f.year() > 2100)) { // năm ngoài 1997..2100
            throw new ExamDomainException("Năm không hợp lệ."); // báo lỗi
        }
        String copyright = trim(f.copyrightNote()); // ghi chú bản quyền
        if (copyright == null || copyright.length() < 5) { // bắt buộc, ít nhất 5 ký tự
            throw new ExamDomainException("Ghi chú bản quyền là bắt buộc (nguồn, quyền sử dụng), ít nhất 5 ký tự."); // báo lỗi
        }
        ExamSource s = new ExamSource(); // entity nguồn đề mới
        s.setName(name); // tên
        s.setTrack(f.track()); // cấp thi
        s.setYear(f.year()); // năm
        s.setRound(f.round()); // kỳ thi
        s.setExpectedCount(expected); // số câu dự kiến
        s.setAssessment(f.assessment()); // cờ nguồn đánh giá
        s.setCopyrightNote(copyright); // ghi chú bản quyền
        s.setNote(trim(f.note())); // ghi chú
        s.setCreatedBy(actor.name()); // người tạo
        sources.save(s); // INSERT ExamSource
        log(actor, "CREATE_EXAM_SOURCE", "Tạo nguồn đề #" + s.getId() + " \"" + name + "\" (" + f.track().getLabel() + ", " + expected + " câu)", "/content/sources/" + s.getId()); // ghi audit log
        return s; // trả nguồn đề, controller redirect tới /content/sources/{id}
    }

    // ------------------------------------------------------------------ Bước 2: tải Excel và âm thanh

    // ===== BƯỚC 2: TẢI FILE EXCEL ĐẦY ĐỦ =====
    // Gọi từ ContentExamController (upload file .xlsx cả đề)
    @Transactional // giao dịch DB
    public ImportJob uploadExcel(Long sourceId, MultipartFile file, Actor actor) throws IOException { // sourceId = nguồn đề, file = file .xlsx
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề phải còn Nháp (draftSource)
        if (file == null || file.isEmpty()) throw new ExamDomainException("Chọn file Excel (.xlsx)."); // chưa chọn file
        String name = MediaStorageService.baseName(file.getOriginalFilename()); // tên file an toàn (MediaStorageService.baseName)
        if (!"xlsx".equals(MediaStorageService.extension(name))) { // đuôi phải là xlsx
            throw new ExamDomainException("Chỉ nhận file .xlsx theo mẫu."); // báo lỗi
        }
        if (file.getSize() > MediaStorageService.MAX_EXCEL_BYTES) { // quá 10 MB
            throw new ExamDomainException("File Excel tối đa 10 MB."); // báo lỗi
        }
        Optional<ImportJob> prevJobOpt = jobs.findFirstBySourceIdOrderByIdDesc(sourceId); // lần nhập gần nhất
        ParsedWorkbook prevWb = prevJobOpt.map(this::workbookOf).orElse(null); // bản nháp của lần trước (workbookOf)
        prevJobOpt.ifPresent(prev -> { // lần trước
            if (prev.getStatus() != ImportJobStatus.ACTIVATED) prev.setStatus(ImportJobStatus.SUPERSEDED); // chưa kích hoạt thì đánh dấu bị thay thế
        });
        Path path = storage.storeExcel(sourceId, file); // lưu file Excel lên ổ đĩa

        ParsedWorkbook incoming; // dữ liệu đọc từ file
        try (InputStream in = Files.newInputStream(path)) { // mở file vừa lưu
            incoming = ExamWorkbookParser.parse(in, source.getTrack()); // đọc qua ExamWorkbookParser.parse()
        }
        preserveMediaFromPreviousDraft(prevWb, incoming); // giữ lại media đã gắn ở bản trước
        autoMatchAudioFromMediaAssets(source, incoming); // tự gắn file nghe đã tải theo số câu
        syncManualCards(source, incoming, null); // dựng lại thẻ nhập tay từ dữ liệu file

        ImportJob job = new ImportJob(); // lần nhập mới
        job.setSource(source); // nguồn đề
        job.setFileName(name); // tên file
        job.setFilePath(MANUAL_PATH); // Luôn giữ form nhập đề mặc định
        job.setCreatedBy(actor.name()); // người tạo
        jobs.save(job); // INSERT ImportJob
        storeDraft(job, incoming); // lưu bản nháp JSON (storeDraft)
        runValidation(job); // kiểm tra lỗi và lưu số lỗi / cảnh báo (runValidation)
        log(actor, "UPLOAD_EXAM_EXCEL", "Tải file " + name + " cho nguồn đề #" + sourceId // ghi audit log
                + " → " + job.getErrorCount() + " lỗi, " + job.getWarningCount() + " cảnh báo", "/content/sources/" + sourceId + "#paper"); // kèm số lỗi, cảnh báo
        return job; // trả job cho controller
    }

    // ===== BƯỚC 2: TẢI EXCEL CỦA 1 KỸ NĂNG =====
    // Gọi từ ContentExamController (upload riêng Nghe / Đọc / Viết)
    @Transactional // giao dịch DB
    public ImportJob uploadSkillExcel(Long sourceId, Skill skill, MultipartFile file, Actor actor) throws IOException { // skill = kỹ năng cần thay
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        if (file == null || file.isEmpty()) throw new ExamDomainException("Chọn file Excel (.xlsx)."); // chưa chọn file
        String name = MediaStorageService.baseName(file.getOriginalFilename()); // tên file an toàn
        if (!"xlsx".equals(MediaStorageService.extension(name))) { // phải là .xlsx
            throw new ExamDomainException("Chỉ nhận file .xlsx theo mẫu."); // báo lỗi
        }
        if (file.getSize() > MediaStorageService.MAX_EXCEL_BYTES) { // quá 10 MB
            throw new ExamDomainException("File Excel tối đa 10 MB."); // báo lỗi
        }
        if (source.getTrack() == Track.TOPIK_I && skill == Skill.WRITING) { // TOPIK I không có Viết
            throw new ExamDomainException("TOPIK I không có kỹ năng Viết."); // báo lỗi
        }

        Optional<ImportJob> prevJobOpt = jobs.findFirstBySourceIdOrderByIdDesc(sourceId); // lần nhập gần nhất
        ParsedWorkbook currentWb; // bản nháp hiện tại
        if (prevJobOpt.isPresent()) { // đã có lần nhập
            currentWb = workbookOf(prevJobOpt.get()); // lấy bản nháp
        } else { // trường hợp còn lại
            currentWb = new ParsedWorkbook(); // chưa có thì tạo rỗng
        }

        ParsedWorkbook incoming; // dữ liệu kỹ năng mới
        try (InputStream in = file.getInputStream()) { // mở file upload
            incoming = ExamWorkbookParser.parseSkill(in, source.getTrack(), skill); // đọc qua ExamWorkbookParser.parseSkill()
        }

        if (incoming.issues.stream().anyMatch(ImportIssue::isError)) { // có lỗi đọc file
            ImportIssue firstErr = incoming.issues.stream().filter(ImportIssue::isError).findFirst().get(); // lấy lỗi đầu tiên
            throw new ExamDomainException("Lỗi đọc file: " + firstErr.message()); // báo lỗi ngay
        }

        if (skill == Skill.WRITING) { // kỹ năng Viết
            for (ParsedWorkbook.WritingRow inW : incoming.writings) { // duyệt câu Viết mới
                ParsedWorkbook.WritingRow ex = currentWb.writings.stream() // câu Viết cũ cùng số
                        .filter(w -> Objects.equals(w.no, inW.no)) // lọc theo số câu
                        .findFirst().orElse(null); // lấy câu đầu
                if (ex != null && blank(inW.chartJson) && !blank(ex.chartJson)) { // câu mới không có biểu đồ mà câu cũ có
                    inW.chartJson = ex.chartJson; // giữ biểu đồ cũ
                }
            }
            currentWb.writings.clear(); // xoá câu Viết cũ
            currentWb.writings.addAll(incoming.writings); // thay bằng câu mới
            currentWb.hasWritingSheet = true; // đánh dấu có phần Viết
        } else { // trường hợp còn lại
            for (ParsedWorkbook.QuestionRow inQ : incoming.questions) { // kỹ năng Nghe / Đọc
                ParsedWorkbook.QuestionRow ex = currentWb.questions.stream() // câu cũ cùng kỹ năng + số câu
                        .filter(q -> q.skill == skill && Objects.equals(q.no, inQ.no)) // lọc
                        .findFirst().orElse(null); // lấy câu đầu
                if (ex != null) { // có câu cũ
                    if (blank(inQ.audioFile) && !blank(ex.audioFile)) inQ.audioFile = ex.audioFile; // giữ file nghe cũ nếu file mới trống
                    if (blank(inQ.imageFile) && !blank(ex.imageFile)) inQ.imageFile = ex.imageFile; // giữ ảnh cũ nếu file mới trống
                }
            }
            currentWb.questions.removeIf(q -> q.skill == skill); // xoá câu cũ của kỹ năng
            currentWb.questions.addAll(incoming.questions); // thêm câu mới
            currentWb.questions.sort(Comparator.comparingInt(q -> (q.no == null ? 0 : q.no))); // sắp theo số câu
        }
        autoMatchAudioFromMediaAssets(source, currentWb); // tự gắn file nghe
        syncManualCards(source, currentWb, skill); // dựng lại thẻ nhập tay của kỹ năng

        Path path = storage.storeExcel(sourceId, file); // lưu file Excel
        prevJobOpt.ifPresent(prev -> { // lần nhập trước
            if (prev.getStatus() != ImportJobStatus.ACTIVATED) prev.setStatus(ImportJobStatus.SUPERSEDED); // chưa kích hoạt thì bị thay thế
        });

        ImportJob job = new ImportJob(); // lần nhập mới
        job.setSource(source); // nguồn đề
        job.setFileName(name); // tên file
        job.setFilePath(MANUAL_PATH); // Luôn giữ form nhập đề mặc định
        job.setCreatedBy(actor.name()); // người tạo
        jobs.save(job); // INSERT ImportJob

        storeDraft(job, currentWb); // lưu bản nháp
        runValidation(job); // kiểm tra lỗi

        log(actor, "UPLOAD_SKILL_EXCEL", "Tải file " + name + " cho kỹ năng " + skill.getLabel() + " nguồn đề #" + sourceId // ghi audit log
                + " → " + job.getErrorCount() + " lỗi, " + job.getWarningCount() + " cảnh báo", "/content/sources/" + sourceId + "?skill=" + skill.name() + "#paper"); // kèm số lỗi, cảnh báo
        return job; // trả job
    }

    // Bộ nhớ tạm: token -> file Excel đã kiểm tra trước, chờ CM bấm "Xác nhận nhập" (hết hạn 30 phút)
    private final Map<String, TempImportEntry> tempImports = new ConcurrentHashMap<>(); // map an toàn đa luồng

    // ===== Hàm phụ: DỌN FILE EXCEL TẠM QUÁ HẠN =====
    // Gọi từ preCheckExcel()
    private void cleanExpiredTempImports() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(30); // mốc 30 phút trước
        tempImports.entrySet().removeIf(entry -> { // duyệt và xoá các mục quá hạn
            if (entry.getValue().createdAt().isBefore(cutoff)) { // tạo trước mốc
                try { // thử xoá file tạm
                    Files.deleteIfExists(entry.getValue().filePath()); // xoá file trên ổ đĩa
                } catch (Exception ignored) { // lỗi xoá thì bỏ qua
                }
                return true; // xoá khỏi map
            }
            return false; // giữ lại
        });
    }

    // ===== KIỂM TRA TRƯỚC FILE EXCEL (CHƯA NHẬP) =====
    // Gọi từ ContentExamController: hiện báo cáo lỗi/trùng, trả token để bấm xác nhận
    public ImportPreCheckReport preCheckExcel(Long sourceId, Skill skill, MultipartFile file, Actor actor) throws IOException { // skill = null nghĩa là file cả đề
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        if (file == null || file.isEmpty()) throw new ExamDomainException("Chọn file Excel (.xlsx)."); // chưa chọn file
        String name = MediaStorageService.baseName(file.getOriginalFilename()); // tên file an toàn
        if (!"xlsx".equals(MediaStorageService.extension(name))) { // phải là .xlsx
            throw new ExamDomainException("Chỉ nhận file .xlsx theo mẫu."); // báo lỗi
        }
        if (file.getSize() > MediaStorageService.MAX_EXCEL_BYTES) { // quá 10 MB
            throw new ExamDomainException("File Excel tối đa 10 MB."); // báo lỗi
        }
        if (source.getTrack() == Track.TOPIK_I && skill == Skill.WRITING) { // TOPIK I không có Viết
            throw new ExamDomainException("TOPIK I không có kỹ năng Viết."); // báo lỗi
        }

        cleanExpiredTempImports(); // dọn file tạm quá hạn

        Path tempPath = storage.createTempFile("ht-precheck-" + sourceId + "-", ".xlsx"); // tạo file tạm qua MediaStorageService.createTempFile()
        try (InputStream in = file.getInputStream()) { // mở file upload
            Files.copy(in, tempPath, StandardCopyOption.REPLACE_EXISTING); // chép vào file tạm
        }

        ParsedWorkbook wb; // dữ liệu đọc được
        int totalRows; // tổng số dòng
        if (skill != null) { // file của 1 kỹ năng
            try (InputStream in = Files.newInputStream(tempPath)) { // mở file tạm
                wb = ExamWorkbookParser.parseSkill(in, source.getTrack(), skill); // đọc qua ExamWorkbookParser.parseSkill()
            }
            totalRows = skill == Skill.WRITING ? wb.writings.size() : wb.questions.size(); // số dòng của kỹ năng
        } else { // trường hợp còn lại
            try (InputStream in = Files.newInputStream(tempPath)) { // file cả đề
                wb = ExamWorkbookParser.parse(in, source.getTrack()); // đọc qua ExamWorkbookParser.parse()
            }
            totalRows = wb.questions.size() + wb.writings.size(); // tổng câu trắc nghiệm + Viết
        }

        // Bảo tồn media từ bản nháp hiện tại và tự động khớp audio từ MediaAsset đã tải lên
        Optional<ImportJob> existingJobOpt = jobs.findFirstBySourceIdOrderByIdDesc(sourceId); // bản nháp hiện có
        if (existingJobOpt.isPresent()) { // có bản nháp
            preserveMediaFromPreviousDraft(workbookOf(existingJobOpt.get()), wb); // giữ media đã gắn
        }
        autoMatchAudioFromMediaAssets(source, wb); // tự gắn file nghe

        ParsedWorkbook existingSystemWb = getExistingSystemWorkbook(sourceId); // dữ liệu đã có trên hệ thống (để báo trùng)
        ExamImportValidator.Context ctx = new ExamImportValidator.Context( // dựng Context cho validator
                source.getTrack(), // cấp thi
                skill == null, // file cả đề thì kiểm tra cấu trúc đầy đủ
                source.isAssessment(), // cờ nguồn đánh giá
                mediaSizes(sourceId), // media đã tải (mediaSizes)
                hashes -> existingHashLookup(sourceId, hashes), // hàm tra hash câu đã có trong ngân hàng
                existingSystemWb // dữ liệu hệ thống
        );

        ExamImportValidator.Result validationResult = ExamImportValidator.validate(wb, ctx); // chạy ExamImportValidator.validate()

        List<PreCheckIssue> preCheckIssues = new ArrayList<>(); // danh sách vấn đề cho báo cáo
        Set<String> errorQuestions = new HashSet<>(); // các câu có lỗi
        Set<String> duplicateQuestions = new HashSet<>(); // các câu bị trùng

        for (ImportIssue issue : validationResult.issues()) { // duyệt từng vấn đề
            String severity = issue.isError() ? "ERROR" : "WARNING"; // mức độ
            String issueType; // loại vấn đề
            String msg = issue.message() != null ? issue.message() : ""; // thông điệp
            String slot = (issue.skill() != null ? issue.skill() : issue.sheet()) + "#" + (issue.no() != null ? issue.no() : ("R" + issue.row())); // khoá câu "kỹ năng#số câu" (hoặc sheet#R<dòng>)

            if (msg.contains("Trùng") || msg.contains("đã có trên hệ thống") || msg.contains("đã tồn tại")) { // thông điệp về trùng
                issueType = "DUPLICATE"; // loại trùng
                duplicateQuestions.add(slot); // ghi câu trùng
            } else if (msg.contains("Thiếu") || msg.contains("bắt buộc") || msg.contains("chưa có") || msg.contains("cần")) { // thông điệp thiếu thông tin
                issueType = "MISSING_INFO"; // loại thiếu
            } else if (msg.contains("không hợp lệ") || msg.contains("ngoài phạm vi") || msg.contains("phải là") || msg.contains("không đúng")) { // thông điệp sai giá trị
                issueType = "INVALID"; // loại không hợp lệ
            } else {
                issueType = "OTHER"; // loại khác
            }

            if (issue.isError()) { // là lỗi
                errorQuestions.add(slot); // ghi câu lỗi
            }

            preCheckIssues.add(new PreCheckIssue( // thêm vào báo cáo
                    issue.sheet(), // sheet
                    issue.row(), // dòng
                    issue.skill(), // kỹ năng
                    issue.no(), // số câu
                    severity, // mức độ
                    issueType, // loại
                    msg // thông điệp
            ));
        }

        Set<String> validQuestionKeys = new LinkedHashSet<>(); // các câu trắc nghiệm hợp lệ sẽ được nhập
        Set<Integer> validWritingNos = new LinkedHashSet<>(); // các câu Viết hợp lệ sẽ được nhập

        for (ParsedWorkbook.QuestionRow q : wb.questions) { // duyệt câu trắc nghiệm
            boolean hasError = validationResult.issues().stream() // câu có lỗi không
                    .filter(ImportIssue::isError) // chỉ lỗi
                    .anyMatch(i -> issueMatchesQuestion(i, q)); // khớp câu qua issueMatchesQuestion()
            boolean hasDup = validationResult.issues().stream() // câu có bị trùng không
                    .filter(i -> { // lọc vấn đề trùng
                        String m = i.message() != null ? i.message() : ""; // thông điệp
                        return m.contains("Trùng") || m.contains("đã có trên hệ thống") || m.contains("đã tồn tại"); // chứa chữ "Trùng" / "đã có trên hệ thống"
                    })
                    .anyMatch(i -> issueMatchesQuestion(i, q)); // khớp câu

            if (!hasError && !hasDup && q.no != null && q.skill != null) { // không lỗi, không trùng
                validQuestionKeys.add(q.skill.name() + "#" + q.no); // thêm vào danh sách hợp lệ
            }
        }

        for (ParsedWorkbook.WritingRow w : wb.writings) { // duyệt câu Viết
            boolean hasError = validationResult.issues().stream() // câu có lỗi
                    .filter(ImportIssue::isError) // chỉ lỗi
                    .anyMatch(i -> issueMatchesWriting(i, w)); // khớp qua issueMatchesWriting()
            boolean hasDup = validationResult.issues().stream() // câu bị trùng
                    .filter(i -> { // lọc vấn đề trùng
                        String m = i.message() != null ? i.message() : ""; // thông điệp
                        return m.contains("Trùng") || m.contains("đã có trên hệ thống") || m.contains("đã tồn tại"); // chứa chữ trùng
                    })
                    .anyMatch(i -> issueMatchesWriting(i, w)); // khớp câu

            if (!hasError && !hasDup && w.no != null) { // không lỗi, không trùng
                validWritingNos.add(w.no); // thêm số câu
            }
        }

        int validRows = skill == Skill.WRITING ? validWritingNos.size() // số dòng hợp lệ
                : (skill != null ? validQuestionKeys.size() : (validQuestionKeys.size() + validWritingNos.size())); // theo kỹ năng / cả đề
        int errorRows = errorQuestions.size(); // số dòng lỗi
        int duplicateRows = duplicateQuestions.size(); // số dòng trùng
        int warningRows = (int) validationResult.warningCount(); // số cảnh báo

        String token = UUID.randomUUID().toString(); // token ngẫu nhiên
        tempImports.put(token, new TempImportEntry(tempPath, file.getOriginalFilename(), sourceId, skill, LocalDateTime.now(), validQuestionKeys, validWritingNos)); // lưu file tạm + danh sách câu hợp lệ vào bộ nhớ

        return new ImportPreCheckReport( // trả báo cáo cho controller (JSON / trang xác nhận)
                true, // ok
                token, // token
                file.getOriginalFilename(), // tên file
                source.getTrack().getLabel(), // cấp thi
                skill != null ? skill.getLabel() : "Toàn bộ đề", // kỹ năng
                totalRows, // tổng dòng
                validRows, // hợp lệ
                errorRows, // lỗi
                duplicateRows, // trùng
                warningRows, // cảnh báo
                preCheckIssues // chi tiết
        );
    }

    // ===== DỮ LIỆU ĐÃ CÓ CỦA NGUỒN ĐỀ (ĐỂ SO TRÙNG) =====
    // Gọi từ preCheckExcel() và hàm validate()
    public ParsedWorkbook getExistingSystemWorkbook(Long sourceId) {
        if (sourceId == null) return null; // không có nguồn
        Optional<ImportJob> jobOpt = jobs.findFirstBySourceIdOrderByIdDesc(sourceId); // lần nhập gần nhất
        ParsedWorkbook wb = null; // bản nháp
        if (jobOpt.isPresent()) { // có lần nhập
            try { // thử đọc bản nháp
                wb = workbookOf(jobOpt.get()); // workbookOf()
            } catch (Exception ignored) {} // lỗi thì bỏ qua
        }
        if (wb == null) { // chưa có bản nháp
            wb = new ParsedWorkbook(); // tạo rỗng
        }

        // Nếu có manualCards (được đồng bộ từ lần import trước hoặc sửa qua giao diện web),
        // đồng bộ dữ liệu sang questions/writings để đối chiếu chính xác
        if (!wb.manualCards.isEmpty()) { // có thẻ nhập tay
            populateQuestionsFromCards(wb, sourceId); // chép dữ liệu thẻ sang questions/writings
        }

        // Dự phòng: nếu chưa có draft nhưng đã kích hoạt câu hỏi trong CSDL
        if (wb.questions.isEmpty() && wb.writings.isEmpty()) { // bản nháp rỗng
            List<Question> dbQuestions = questionsOf(sourceId); // lấy câu đã kích hoạt trong DB (questionsOf)
            if (dbQuestions != null && !dbQuestions.isEmpty()) { // có câu
                for (Question q : dbQuestions) { // duyệt câu
                    ParsedWorkbook.QuestionRow qr = new ParsedWorkbook.QuestionRow(); // tạo dòng câu
                    qr.skill = q.getSkill(); // kỹ năng
                    qr.no = q.getOriginalNo(); // số câu gốc
                    qr.typeCode = q.getTypeCode(); // mã dạng
                    qr.resolvedType = q.getTypeCode(); // mã dạng đã xác nhận
                    qr.promptKo = q.getPromptKo(); // đề
                    if (q.getGroup() != null) { // có nhóm câu
                        qr.passageKo = q.getGroup().getPassageKo(); // đoạn văn
                        qr.scriptKo = q.getGroup().getScriptKo(); // lời thoại
                        qr.audioFile = q.getGroup().getAudioFile(); // file nghe
                        qr.imageFile = q.getGroup().getImageFile(); // ảnh
                    }
                    qr.options = new String[]{ // 4 phương án
                            q.getOption1() != null ? q.getOption1() : "", // phương án 1
                            q.getOption2() != null ? q.getOption2() : "", // phương án 2
                            q.getOption3() != null ? q.getOption3() : "", // phương án 3
                            q.getOption4() != null ? q.getOption4() : "" // phương án 4
                    };
                    qr.answer = q.getAnswerIndex(); // đáp án
                    qr.explanationVi = q.getExplanationVi(); // giải thích
                    wb.questions.add(qr); // thêm vào bản nháp
                }
            }
            List<WritingPrompt> dbWritings = writingOf(sourceId); // đề Viết đã kích hoạt (writingOf)
            if (dbWritings != null && !dbWritings.isEmpty()) { // có đề Viết
                for (WritingPrompt wp : dbWritings) { // duyệt
                    ParsedWorkbook.WritingRow wr = new ParsedWorkbook.WritingRow(); // tạo dòng Viết
                    wr.no = wp.getNo(); // số câu
                    wr.promptKo = wp.getPromptKo(); // đề
                    wr.keys1 = wp.getKeys1(); // đáp án ㉠
                    wr.keys2 = wp.getKeys2(); // đáp án ㉡
                    wr.modelAnswer = wp.getModelAnswer(); // bài mẫu
                    wr.rubricNote = wp.getRubricNote(); // tiêu chí chấm
                    wb.writings.add(wr); // thêm vào bản nháp
                }
            }
        }

        if (wb.questions.isEmpty() && wb.writings.isEmpty()) { // không có dữ liệu nào
            return null; // trả null
        }
        return wb; // trả dữ liệu hệ thống
    }

    // ===== Hàm phụ: CHÉP DỮ LIỆU THẺ NHẬP TAY SANG questions / writings =====
    // Gọi từ getExistingSystemWorkbook()
    private void populateQuestionsFromCards(ParsedWorkbook wb, Long sourceId) {
        Map<String, ParsedWorkbook.QuestionRow> qMap = new HashMap<>(); // map vị trí -> câu trắc nghiệm
        for (ParsedWorkbook.QuestionRow q : wb.questions) { // duyệt câu
            if (q.skill != null && q.no != null) { // có kỹ năng + số câu
                qMap.put(q.skill.name() + "#" + q.no, q); // lưu theo vị trí
            }
        }
        Map<Integer, ParsedWorkbook.WritingRow> wMap = new HashMap<>(); // map số câu -> câu Viết
        for (ParsedWorkbook.WritingRow w : wb.writings) { // duyệt câu Viết
            if (w.no != null) { // có số câu
                wMap.put(w.no, w); // lưu
            }
        }

        for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt từng thẻ nhập tay
            QuestionTemplate template = blank(card.templateCode) ? null : templateRepo.findByCode(card.templateCode).orElse(null); // template của thẻ (QuestionTemplateRepository.findByCode)
            Skill skill = template != null ? template.getSkill() : null; // kỹ năng theo template
            if (skill == null && !blank(card.typeCode)) { // chưa có thì suy từ mã dạng
                skill = QuestionTypeCatalog.byCode(card.typeCode).map(QuestionTypeDef::skill).orElse(null); // tra QuestionTypeCatalog
            }

            if (skill == Skill.WRITING) { // thẻ Viết
                for (ParsedWorkbook.ManualAsk ask : card.asks) { // duyệt từng câu của thẻ
                    if (ask.no == null) continue; // thiếu số câu thì bỏ
                    ParsedWorkbook.WritingRow w = wMap.computeIfAbsent(ask.no, n -> { // lấy / tạo dòng Viết theo số câu
                        ParsedWorkbook.WritingRow newW = new ParsedWorkbook.WritingRow(); // tạo mới
                        newW.no = n; // số câu
                        wb.writings.add(newW); // thêm vào bản nháp
                        return newW; // trả dòng mới
                    });
                    w.promptKo = ask.promptKo; // đề
                    w.passageKo = card.passageKo; // đoạn văn
                    w.keys1 = ask.keys1; // đáp án ㉠
                    w.keys2 = ask.keys2; // đáp án ㉡
                    w.modelAnswer = ask.modelAnswer; // bài mẫu
                    w.rubricNote = ask.rubricNote; // tiêu chí chấm
                }
            } else { // thẻ trắc nghiệm
                for (ParsedWorkbook.ManualAsk ask : card.asks) { // duyệt từng câu của thẻ
                    if (ask.no == null) continue; // thiếu số câu thì bỏ
                    Skill resolvedSkill = skill; // kỹ năng của câu
                    if (resolvedSkill == null) { // chưa biết kỹ năng
                        for (ParsedWorkbook.QuestionRow existingQ : wb.questions) { // tìm câu cùng số trong bản nháp
                            if (existingQ.no != null && existingQ.no.equals(ask.no)) { // trùng số câu
                                resolvedSkill = existingQ.skill; // lấy kỹ năng của câu đó
                                break; // dừng
                            }
                        }
                    }
                    if (resolvedSkill == null) resolvedSkill = Skill.READING; // vẫn chưa có thì mặc định Đọc

                    String key = resolvedSkill.name() + "#" + ask.no; // khoá vị trí
                    final Skill fSkill = resolvedSkill; // biến final cho lambda
                    ParsedWorkbook.QuestionRow q = qMap.computeIfAbsent(key, k -> { // lấy / tạo dòng câu
                        ParsedWorkbook.QuestionRow newQ = new ParsedWorkbook.QuestionRow(); // tạo mới
                        newQ.skill = fSkill; // kỹ năng
                        newQ.no = ask.no; // số câu
                        wb.questions.add(newQ); // thêm vào bản nháp
                        return newQ; // trả dòng mới
                    });
                    q.typeCode = card.typeCode; // mã dạng
                    q.resolvedType = card.typeCode; // mã dạng xác nhận
                    q.promptKo = ask.promptKo; // đề
                    q.passageKo = card.passageKo; // đoạn văn
                    q.scriptKo = card.scriptKo; // lời thoại
                    q.audioFile = card.audioFile; // file nghe
                    q.imageFile = card.imageFile; // ảnh
                    if (ask.options != null && ask.options.length == 4) { // đủ 4 phương án
                        q.options = ask.options.clone(); // chép phương án
                    }
                    q.answer = ask.answer; // đáp án
                    q.explanationVi = ask.explanationVi; // giải thích
                }
            }
        }
    }

    // ===== XÁC NHẬN NHẬP FILE EXCEL ĐÃ KIỂM TRA TRƯỚC =====
    // Gọi từ ContentExamController khi CM bấm "Xác nhận nhập" trên báo cáo của preCheckExcel()
    @Transactional // giao dịch DB
    public ConfirmResult confirmImport(Long sourceId, String token, Actor actor) throws IOException { // token = mã do preCheckExcel() trả
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        TempImportEntry entry = tempImports.remove(token); // lấy và xoá mục tạm theo token
        if (entry == null || !entry.sourceId().equals(sourceId)) { // không có hoặc sai nguồn đề
            throw new ExamDomainException("Phiên nhập Excel đã hết hạn hoặc không hợp lệ. Vui lòng chọn lại file."); // báo hết hạn
        }

        Path tempPath = entry.filePath(); // file tạm
        if (!Files.exists(tempPath)) { // file đã bị xoá
            throw new ExamDomainException("File tạm không tồn tại. Vui lòng tải lại file."); // báo lỗi
        }

        try { // luôn xoá file tạm ở finally
            String name = MediaStorageService.baseName(entry.originalFilename()); // tên file an toàn
            Skill skill = entry.skill(); // kỹ năng (null = cả đề)

            Optional<ImportJob> prevJobOpt = jobs.findFirstBySourceIdOrderByIdDesc(sourceId); // lần nhập gần nhất
            ParsedWorkbook currentWb; // bản nháp hiện tại
            if (prevJobOpt.isPresent()) { // đã có
                currentWb = workbookOf(prevJobOpt.get()); // lấy bản nháp
            } else { // trường hợp còn lại
                currentWb = new ParsedWorkbook(); // tạo rỗng
            }

            ParsedWorkbook incoming; // dữ liệu mới
            int importedCount = 0; // số câu được nhập
            if (skill != null) { // file 1 kỹ năng
                try (InputStream in = Files.newInputStream(tempPath)) { // mở file tạm
                    incoming = ExamWorkbookParser.parseSkill(in, source.getTrack(), skill); // đọc qua parseSkill()
                }

                if (incoming.issues.stream().anyMatch(ImportIssue::isError)) { // có lỗi đọc file
                    ImportIssue firstErr = incoming.issues.stream().filter(ImportIssue::isError).findFirst().get(); // lỗi đầu tiên
                    throw new ExamDomainException("Lỗi đọc file: " + firstErr.message()); // báo lỗi
                }

                if (skill == Skill.WRITING) { // kỹ năng Viết
                    if (entry.validWritingNos() != null) { // có danh sách câu hợp lệ
                        incoming.writings.removeIf(w -> w.no == null || !entry.validWritingNos().contains(w.no)); // chỉ giữ câu Viết hợp lệ
                    }
                    if (incoming.writings.isEmpty()) { // không còn câu nào
                        throw new ExamDomainException("Không có câu hỏi hợp lệ nào để nhập vào hệ thống."); // báo lỗi
                    }
                    for (ParsedWorkbook.WritingRow w : incoming.writings) { // duyệt câu Viết mới
                        ParsedWorkbook.WritingRow existing = currentWb.writings.stream() // câu cũ cùng số
                                .filter(ex -> Objects.equals(ex.no, w.no)) // lọc
                                .findFirst().orElse(null); // lấy đầu
                        if (existing != null) { // có câu cũ
                            if (blank(w.chartJson) && !blank(existing.chartJson)) { // câu mới không có biểu đồ
                                w.chartJson = existing.chartJson; // giữ biểu đồ cũ
                            }
                            currentWb.writings.remove(existing); // xoá câu cũ
                        }
                        currentWb.writings.add(w); // thêm câu mới
                    }
                    currentWb.writings.sort(Comparator.comparingInt(w -> (w.no == null ? 0 : w.no))); // sắp theo số câu
                    currentWb.hasWritingSheet = true; // đánh dấu có phần Viết
                    importedCount = incoming.writings.size(); // số câu nhập
                } else { // trường hợp còn lại
                    if (entry.validQuestionKeys() != null) { // có danh sách câu hợp lệ
                        incoming.questions.removeIf(q -> q.no == null || !entry.validQuestionKeys().contains((q.skill != null ? q.skill.name() : skill.name()) + "#" + q.no)); // chỉ giữ câu trắc nghiệm hợp lệ
                    }
                    if (incoming.questions.isEmpty()) { // không còn câu nào
                        throw new ExamDomainException("Không có câu hỏi hợp lệ nào để nhập vào hệ thống."); // báo lỗi
                    }
                    for (ParsedWorkbook.QuestionRow q : incoming.questions) { // duyệt câu mới
                        ParsedWorkbook.QuestionRow existing = currentWb.questions.stream() // câu cũ cùng vị trí
                                .filter(ex -> ex.skill == skill && Objects.equals(ex.no, q.no)) // lọc
                                .findFirst().orElse(null); // lấy đầu
                        if (existing != null) { // có câu cũ
                            if (blank(q.audioFile) && !blank(existing.audioFile)) { // câu mới thiếu file nghe
                                q.audioFile = existing.audioFile; // giữ file nghe cũ
                            }
                            if (blank(q.imageFile) && !blank(existing.imageFile)) { // câu mới thiếu ảnh
                                q.imageFile = existing.imageFile; // giữ ảnh cũ
                            }
                            currentWb.questions.remove(existing); // xoá câu cũ
                        }
                        currentWb.questions.add(q); // thêm câu mới
                    }
                    currentWb.questions.sort(Comparator.comparingInt(q -> (q.no == null ? 0 : q.no))); // sắp theo số câu
                    importedCount = incoming.questions.size(); // số câu nhập
                }
                autoMatchAudioFromMediaAssets(source, currentWb); // tự gắn file nghe
                syncManualCards(source, currentWb, skill); // dựng lại thẻ nhập tay của kỹ năng
            } else { // trường hợp còn lại
                try (InputStream in = Files.newInputStream(tempPath)) { // file cả đề
                    incoming = ExamWorkbookParser.parse(in, source.getTrack()); // đọc qua parse()
                }

                if (incoming.issues.stream().anyMatch(ImportIssue::isError)) { // có lỗi đọc file
                    ImportIssue firstErr = incoming.issues.stream().filter(ImportIssue::isError).findFirst().get(); // lỗi đầu tiên
                    throw new ExamDomainException("Lỗi đọc file: " + firstErr.message()); // báo lỗi
                }

                if (entry.validQuestionKeys() != null) { // có danh sách câu hợp lệ
                    incoming.questions.removeIf(q -> q.no == null || q.skill == null || !entry.validQuestionKeys().contains(q.skill.name() + "#" + q.no)); // chỉ giữ câu trắc nghiệm hợp lệ
                }
                if (entry.validWritingNos() != null) { // có danh sách câu Viết hợp lệ
                    incoming.writings.removeIf(w -> w.no == null || !entry.validWritingNos().contains(w.no)); // chỉ giữ câu Viết hợp lệ
                }
                if (incoming.questions.isEmpty() && incoming.writings.isEmpty()) { // không còn gì
                    throw new ExamDomainException("Không có câu hỏi hợp lệ nào để nhập vào hệ thống."); // báo lỗi
                }

                for (ParsedWorkbook.QuestionRow q : incoming.questions) { // duyệt câu trắc nghiệm mới
                    ParsedWorkbook.QuestionRow existing = currentWb.questions.stream() // câu cũ cùng vị trí
                            .filter(ex -> ex.skill == q.skill && Objects.equals(ex.no, q.no)) // lọc
                            .findFirst().orElse(null); // lấy đầu
                    if (existing != null) { // có câu cũ
                        if ((blank(q.audioFile) || isImagePlaceholder(q.audioFile)) && !blank(existing.audioFile)) { // câu mới thiếu file nghe (hoặc chỉ ghi "có ảnh")
                            q.audioFile = existing.audioFile; // giữ file nghe cũ
                        }
                        if ((blank(q.imageFile) || isImagePlaceholder(q.imageFile)) && !blank(existing.imageFile) && !isImagePlaceholder(existing.imageFile)) { // câu mới thiếu ảnh thật
                            q.imageFile = existing.imageFile; // giữ ảnh cũ
                        }
                        currentWb.questions.remove(existing); // xoá câu cũ
                    }
                    currentWb.questions.add(q); // thêm câu mới
                }
                currentWb.questions.sort(Comparator.comparingInt(q -> (q.no == null ? 0 : q.no))); // sắp theo số câu

                for (ParsedWorkbook.WritingRow w : incoming.writings) { // duyệt câu Viết mới
                    ParsedWorkbook.WritingRow existing = currentWb.writings.stream() // câu cũ cùng số
                            .filter(ex -> Objects.equals(ex.no, w.no)) // lọc
                            .findFirst().orElse(null); // lấy đầu
                    if (existing != null) { // có câu cũ
                        if ((blank(w.chartJson) || isImagePlaceholder(w.chartJson)) && !blank(existing.chartJson)) { // câu mới thiếu biểu đồ
                            w.chartJson = existing.chartJson; // giữ biểu đồ cũ
                        }
                        currentWb.writings.remove(existing); // xoá câu cũ
                    }
                    currentWb.writings.add(w); // thêm câu mới
                }
                currentWb.writings.sort(Comparator.comparingInt(w -> (w.no == null ? 0 : w.no))); // sắp theo số câu
                if (!incoming.writings.isEmpty()) { // có câu Viết
                    currentWb.hasWritingSheet = true; // đánh dấu có phần Viết
                }
                importedCount = incoming.questions.size() + incoming.writings.size(); // số câu nhập
                autoMatchAudioFromMediaAssets(source, currentWb); // tự gắn file nghe
                syncManualCards(source, currentWb, null); // dựng lại toàn bộ thẻ nhập tay
            }

            Path storedPath; // đường dẫn file Excel lưu lâu dài
            try (InputStream in = Files.newInputStream(tempPath)) { // mở file tạm
                storedPath = storage.storeExcel(sourceId, in); // lưu vào thư mục của nguồn đề
            }
            prevJobOpt.ifPresent(prev -> { // lần nhập trước
                if (prev.getStatus() != ImportJobStatus.ACTIVATED) prev.setStatus(ImportJobStatus.SUPERSEDED); // chưa kích hoạt thì bị thay thế
            });

            ImportJob job = new ImportJob(); // lần nhập mới
            job.setSource(source); // nguồn đề
            job.setFileName(name); // tên file
            job.setFilePath(MANUAL_PATH); // Giữ nguyên form nhập đề mặc định
            job.setCreatedBy(actor.name()); // người tạo
            jobs.save(job); // INSERT ImportJob

            storeDraft(job, currentWb); // lưu bản nháp JSON
            runValidation(job); // kiểm tra lỗi

            int totalRows = job.getMcqRows() + job.getWritingRows(); // tổng số dòng
            String logSkill = skill != null ? (" kỹ năng " + skill.getLabel()) : " toàn bộ đề"; // nhãn kỹ năng cho log
            log(actor, "CONFIRM_EXCEL_IMPORT", "Xác nhận nạp file " + name + logSkill + " nguồn đề #" + sourceId // ghi audit log
                    + " → " + job.getErrorCount() + " lỗi, " + job.getWarningCount() + " cảnh báo (đã import " + importedCount + " câu hợp lệ)", // kèm số lỗi, cảnh báo, số câu nhập
                    "/content/sources/" + sourceId + (skill != null ? "?skill=" + skill.name() : "") + "#paper"); // link quay về
            return new ConfirmResult(job, skill, importedCount > 0 ? importedCount : totalRows); // trả kết quả cho controller
        } finally { // luôn chạy
            try { // thử xoá file tạm
                Files.deleteIfExists(tempPath); // xoá
            } catch (Exception ignored) { // lỗi thì bỏ qua
            }
        }
    }

    // ===== Hàm phụ: VẤN ĐỀ CÓ THUỘC CÂU TRẮC NGHIỆM NÀY KHÔNG =====
    // Gọi từ preCheckExcel()
    private static boolean issueMatchesQuestion(ImportIssue issue, ParsedWorkbook.QuestionRow q) {
        if (issue == null || q == null) return false; // thiếu dữ liệu
        if ("MEDIA".equalsIgnoreCase(issue.sheet()) || "FILE".equalsIgnoreCase(issue.sheet())) return false; // vấn đề cấp file / media không thuộc câu nào

        // Nếu issue có kỹ năng mà khác kỹ năng của câu hỏi trắc nghiệm thì không khớp
        if (issue.skill() != null && q.skill != null && !issue.skill().equalsIgnoreCase(q.skill.name())) { // khác kỹ năng
            return false; // không khớp
        }

        // Nếu issue thuộc sheet câu hỏi khác (ví dụ: issue ở sheet NGHE mà câu ở sheet DOC, hoặc issue ở sheet VIET)
        if (issue.sheet() != null) { // có tên sheet
            String sheet = issue.sheet().trim().toUpperCase(Locale.ROOT); // tên sheet viết hoa
            if ("VIET".equals(sheet) || "VIẾT".equals(sheet) || "WRITING".equals(sheet)) { // sheet Viết
                return false; // không khớp câu trắc nghiệm
            }
            if (q.skill == Skill.LISTENING && ("DOC".equals(sheet) || "ĐỌC".equals(sheet) || "READING".equals(sheet))) { // câu Nghe mà vấn đề ở sheet Đọc
                return false; // không khớp
            }
            if (q.skill == Skill.READING && ("NGHE".equals(sheet) || "LISTENING".equals(sheet))) { // câu Đọc mà vấn đề ở sheet Nghe
                return false; // không khớp
            }
        }

        // Khớp theo số thứ tự câu hỏi (ưu tiên chính xác nhất)
        if (issue.no() != null && q.no != null && Objects.equals(issue.no(), q.no)) { // cùng số câu
            if (issue.skill() != null && q.skill != null) { // có kỹ năng cả hai bên
                return issue.skill().equalsIgnoreCase(q.skill.name()); // khớp nếu cùng kỹ năng
            }
            return true; // khớp
        }

        // Chỉ khớp theo số dòng nếu cùng kỹ năng/sheet và issue không ghi rõ số câu
        if (issue.row() != null && issue.row() > 0 && q.row > 0 && issue.row() == q.row) { // cùng số dòng Excel
            if (issue.skill() != null && q.skill != null) { // có kỹ năng cả hai bên
                return issue.skill().equalsIgnoreCase(q.skill.name()); // khớp nếu cùng kỹ năng
            }
            return issue.no() == null; // chỉ khớp khi vấn đề không ghi số câu
        }

        return false; // không khớp
    }

    // ===== Hàm phụ: VẤN ĐỀ CÓ THUỘC CÂU VIẾT NÀY KHÔNG =====
    // Gọi từ preCheckExcel()
    private static boolean issueMatchesWriting(ImportIssue issue, ParsedWorkbook.WritingRow w) {
        if (issue == null || w == null) return false; // thiếu dữ liệu
        if ("MEDIA".equalsIgnoreCase(issue.sheet()) || "FILE".equalsIgnoreCase(issue.sheet())) return false; // vấn đề cấp file / media

        // Câu Viết chỉ khớp với issue thuộc WRITING
        if (issue.skill() != null && !"WRITING".equalsIgnoreCase(issue.skill())) { // kỹ năng khác WRITING
            return false; // không khớp
        }

        if (issue.sheet() != null) { // có tên sheet
            String sheet = issue.sheet().trim().toUpperCase(Locale.ROOT); // viết hoa
            if (!"VIET".equals(sheet) && !"VIẾT".equals(sheet) && !"WRITING".equals(sheet) // không phải sheet Viết
                    && !ParsedWorkbook.SHEET_QUESTIONS.equals(sheet)) { // và không phải sheet QUESTIONS
                return false; // không khớp
            }
        }

        // Khớp theo số thứ tự câu hỏi viết (51-54)
        if (issue.no() != null && w.no != null && Objects.equals(issue.no(), w.no)) { // cùng số câu
            return true; // khớp
        }

        // Khớp theo số dòng nếu issue thuộc sheet Viết và không có số câu
        if (issue.row() != null && issue.row() > 0 && w.row > 0 && issue.row() == w.row) { // cùng số dòng
            if (issue.skill() != null) { // có kỹ năng
                return "WRITING".equalsIgnoreCase(issue.skill()); // khớp nếu là WRITING
            }
            if (issue.sheet() != null) { // có tên sheet
                String sheet = issue.sheet().trim().toUpperCase(Locale.ROOT); // viết hoa
                return "VIET".equals(sheet) || "VIẾT".equals(sheet) || "WRITING".equals(sheet); // khớp nếu là sheet Viết
            }
            return issue.no() == null; // chỉ khớp khi không ghi số câu
        }

        return false; // không khớp
    }

    // ===== Ô GHI "CÓ ẢNH" THAY VÌ TÊN FILE? =====
    // Dùng khắp class (bỏ giá trị giả trong cột ảnh / phương án)
    public static boolean isImagePlaceholder(String val) {
        if (val == null) return false; // null không phải
        String clean = val.trim().toLowerCase(Locale.ROOT); // chữ thường đã trim
        if (clean.isEmpty()) return false; // rỗng không phải
        if (clean.startsWith("[") && clean.endsWith("]")) clean = clean.substring(1, clean.length() - 1).trim(); // bỏ ngoặc vuông
        if (clean.startsWith("(") && clean.endsWith(")")) clean = clean.substring(1, clean.length() - 1).trim(); // bỏ ngoặc tròn
        if (clean.endsWith(".png") || clean.endsWith(".jpg") || clean.endsWith(".jpeg") // có đuôi file thật
                || clean.endsWith(".gif") || clean.endsWith(".webp") || clean.endsWith(".mp3")) { // ảnh / mp3
            return false; // là tên file, không phải placeholder
        }
        return clean.equals("có hình ảnh") || clean.equals("co hinh anh") // các chữ "có hình ảnh"
                || clean.equals("có ảnh") || clean.equals("co anh") // "có ảnh"
                || clean.equals("hình ảnh") || clean.equals("hinh anh") // "hình ảnh"
                || clean.equals("ảnh") || clean.equals("anh") // "ảnh"
                || clean.equals("có") || clean.equals("co") // "có"
                || clean.equals("yes") || clean.equals("true") // yes / true
                || clean.equals("x") || clean.equals("v") // x / v
                || clean.contains("hình ảnh") || clean.contains("hinh anh") // chứa "hình ảnh"
                || clean.contains("có ảnh") || clean.contains("co anh"); // chứa "có ảnh"
    }

    // ===== LẤY TÊN FILE ẢNH HỢP LỆ =====
    // Trả null nếu ô ảnh chỉ là placeholder hoặc không có đuôi ảnh
    public static String cleanImage(String val) {
        if (val == null) return null; // null
        String trimmed = val.trim(); // trim
        if (trimmed.isEmpty() || isImagePlaceholder(trimmed)) { // rỗng hoặc placeholder
            return null; // không có ảnh
        }
        String lower = trimmed.toLowerCase(Locale.ROOT); // chữ thường
        boolean hasExt = lower.endsWith(".jpg") || lower.endsWith(".jpeg") // có đuôi ảnh
                || lower.endsWith(".png") || lower.endsWith(".gif") || lower.endsWith(".webp"); // jpg/jpeg/png/gif/webp
        if (!hasExt) { // không có đuôi ảnh
            return null; // không coi là ảnh
        }
        return trimmed; // trả tên file
    }

    // ===== LÀM SẠCH CHỮ PHƯƠNG ÁN =====
    // Phương án chỉ ghi "có ảnh" thì thành rỗng
    public static String cleanOptionText(String val) {
        if (val == null) return ""; // null -> rỗng
        String trimmed = val.trim(); // trim
        if (isImagePlaceholder(trimmed)) { // là placeholder
            return ""; // rỗng
        }
        return trimmed; // trả chữ
    }

    // ===== LÀM SẠCH ĐỀ BÀI =====
    // Đề chỉ ghi "có ảnh" thì thành rỗng
    public static String cleanPromptText(String val) {
        if (val == null) return ""; // null -> rỗng
        String trimmed = val.trim(); // trim
        if (isImagePlaceholder(trimmed)) { // là placeholder
            return ""; // rỗng
        }
        return trimmed; // trả chữ
    }

    // ===== DỰNG LẠI THẺ NHẬP TAY TỪ DỮ LIỆU EXCEL =====
    // Gọi từ uploadExcel(), uploadSkillExcel(), confirmImport(): chuyển questions/writings thành manualCards để sửa trên web
    public void syncManualCards(ExamSource source, ParsedWorkbook wb, Skill targetSkill) { // targetSkill = null nghĩa là mọi kỹ năng
        if (wb == null) return; // không có dữ liệu
        Track track = source.getTrack(); // cấp thi

        List<Skill> skillsToUpdate = targetSkill != null // các kỹ năng cần dựng lại
                ? List.of(targetSkill) // chỉ kỹ năng được chọn
                : (track == Track.TOPIK_II ? List.of(Skill.LISTENING, Skill.READING, Skill.WRITING) : List.of(Skill.LISTENING, Skill.READING)); // TOPIK II có Viết, TOPIK I chỉ Nghe + Đọc

        Map<Integer, String> audioAssetMap = (skillsToUpdate.contains(Skill.LISTENING)) // số câu Nghe -> file nghe đã tải (buildAudioMapFromMediaAssets)
                ? buildAudioMapFromMediaAssets(source) // chỉ dựng khi có cập nhật phần Nghe
                : Map.of(); // không thì rỗng

        // Trích xuất ảnh từ manualCards hiện có trước khi xóa để bảo tồn khi sync (phân tách theo skill#no)
        Map<String, String> prevCardImages = new HashMap<>(); // "kỹ năng#số câu" -> ảnh đã gắn ở thẻ cũ
        for (ParsedWorkbook.ManualCard c : wb.manualCards) { // duyệt thẻ cũ
            QuestionTemplate t = blank(c.templateCode) ? null : templateRepo.findByCode(c.templateCode).orElse(null); // template của thẻ
            Skill cardSkill = t != null ? t.getSkill() : null; // kỹ năng theo template
            if (cardSkill == null && !blank(c.typeCode)) { // chưa có thì suy từ mã dạng
                QuestionTypeDef td = QuestionTypeCatalog.byCode(c.typeCode).orElse(null); // tra dạng
                if (td != null) cardSkill = td.skill(); // lấy kỹ năng
            }
            for (ParsedWorkbook.ManualAsk a : c.asks) { // duyệt câu của thẻ
                if (a.no != null) { // có số câu
                    Skill s = cardSkill; // kỹ năng
                    if (s == null && a.no >= 51 && a.no <= 54) s = Skill.WRITING; // câu 51–54 là Viết
                    String key = (s != null ? s.name() : "") + "#" + a.no; // khoá
                    String img = !blank(a.chart) ? a.chart : c.imageFile; // ảnh biểu đồ của câu hoặc ảnh của thẻ
                    if (!blank(img) && !isImagePlaceholder(img) && !img.trim().startsWith("[")) { // là tên file ảnh thật
                        prevCardImages.put(key, img.trim()); // lưu lại
                    }
                }
            }
        }

        // 1. Xóa các card cũ thuộc các kỹ năng cần cập nhật
        for (Skill sk : skillsToUpdate) { // duyệt kỹ năng cần cập nhật
            wb.manualCards.removeIf(c -> { // xoá thẻ cũ thuộc kỹ năng
                QuestionTemplate t = blank(c.templateCode) ? null : templateRepo.findByCode(c.templateCode).orElse(null); // template của thẻ
                if (t != null) return t.getSkill() == sk; // xác định kỹ năng theo template
                QuestionTypeDef td = blank(c.typeCode) ? null : QuestionTypeCatalog.byCode(c.typeCode).orElse(null); // hoặc theo mã dạng
                if (td != null) return td.skill() == sk; // so kỹ năng
                if (!c.asks.isEmpty() && c.asks.get(0).no != null) { // hoặc theo số câu đầu
                    int no = c.asks.get(0).no; // số câu đầu
                    return QuestionTypeCatalog.section(track, sk).map(s -> s.contains(no)).orElse(false); // số câu nằm trong phần thi của kỹ năng
                }
                return false; // không xác định được thì giữ
            });
        }

        // 2. Chuyển đổi các câu trắc nghiệm (Nghe, Đọc) sang ManualCard
        for (Skill sk : skillsToUpdate) { // duyệt kỹ năng
            if (sk == Skill.WRITING) continue; // Viết xử lý ở bước 3

            List<ParsedWorkbook.QuestionRow> skillQuestions = wb.questions.stream() // câu của kỹ năng
                    .filter(q -> q.skill == sk && q.no != null) // có số câu
                    .sorted(Comparator.comparingInt(q -> q.no)) // sắp theo số câu
                    .toList(); // danh sách
            if (skillQuestions.isEmpty()) continue; // không có câu thì bỏ

            // Gom nhóm câu tự động: 2 hoặc 3 câu dùng chung đoạn văn (Đọc) hoặc 2 câu dùng chung phụ đề/audio (Nghe)
            // hoặc theo cột dạng (type_code / type_name) hoặc group_id
            List<List<ParsedWorkbook.QuestionRow>> groups = groupQuestionsIntoCards(track, sk, skillQuestions); // gom câu thành nhóm qua groupQuestionsIntoCards()
            for (List<ParsedWorkbook.QuestionRow> groupQs : groups) { // duyệt từng nhóm
                if (groupQs.isEmpty()) continue; // nhóm rỗng thì bỏ
                ParsedWorkbook.QuestionRow headQ = groupQs.get(0); // câu đầu nhóm
                QuestionTypeDef type = resolveQuestionType(track, sk, headQ); // dạng của câu đầu (resolveQuestionType)
                String typeCode = type != null ? type.code() : headQ.typeCode; // mã dạng

                // Tìm tài nguyên dùng chung trong toàn bộ nhóm
                String sharedAudio = null; // file nghe chung
                String sharedScript = null; // lời thoại chung
                String sharedPassage = null; // đoạn văn chung
                String sharedImage = null; // ảnh chung

                for (ParsedWorkbook.QuestionRow q : groupQs) { // duyệt câu trong nhóm
                    if (sharedAudio == null && !blank(q.audioFile) && !isImagePlaceholder(q.audioFile)) { // file nghe thật đầu tiên
                        sharedAudio = q.audioFile.trim(); // lấy
                    }
                    if (sharedScript == null && !blank(q.scriptKo)) { // lời thoại đầu tiên
                        sharedScript = cleanPromptText(q.scriptKo); // làm sạch
                    }
                    if (sharedPassage == null && !blank(q.passageKo)) { // đoạn văn đầu tiên
                        sharedPassage = cleanPromptText(q.passageKo); // làm sạch
                    }
                    if (sharedImage == null && !blank(q.imageFile) && !isImagePlaceholder(q.imageFile)) { // ảnh thật đầu tiên
                        sharedImage = cleanImage(q.imageFile); // làm sạch
                    }
                    if (sharedImage == null && q.no != null && prevCardImages.containsKey(sk.name() + "#" + q.no)) { // chưa có ảnh: lấy ảnh của thẻ cũ
                        sharedImage = prevCardImages.get(sk.name() + "#" + q.no); // lấy
                    }
                }

                // Nếu là bài Nghe mà chưa có sharedAudio, tự động khớp từ tệp đính kèm đã tải lên
                if (sharedAudio == null && sk == Skill.LISTENING && !audioAssetMap.isEmpty()) { // Nghe chưa có file nghe và đã tải file
                    for (ParsedWorkbook.QuestionRow q : groupQs) { // duyệt câu
                        if (q.no != null && audioAssetMap.containsKey(q.no)) { // có file khớp số câu
                            sharedAudio = audioAssetMap.get(q.no); // dùng file đó
                            break; // dừng
                        }
                    }
                }

                // Cập nhật ngược lại cho các QuestionRow trong nhóm để đồng bộ dữ liệu
                for (ParsedWorkbook.QuestionRow q : groupQs) { // duyệt câu trong nhóm
                    if (blank(q.audioFile) && sharedAudio != null) q.audioFile = sharedAudio; // điền file nghe
                    if (blank(q.scriptKo) && sharedScript != null) q.scriptKo = sharedScript; // điền lời thoại
                    if (blank(q.passageKo) && sharedPassage != null) q.passageKo = sharedPassage; // điền đoạn văn
                    if (blank(q.imageFile) && sharedImage != null) q.imageFile = sharedImage; // điền ảnh
                    if (typeCode != null) { // có mã dạng
                        q.typeCode = typeCode; // gán mã dạng
                        q.resolvedType = typeCode; // mã dạng xác nhận
                    }
                }

                // Nếu typeCode chưa xác định được nhưng nhóm có 2 hoặc 3 câu:
                if (typeCode == null) { // chưa có mã dạng
                    if (sk == Skill.READING) { // phần Đọc
                        if (groupQs.size() >= 3) { // nhóm 3 câu
                            typeCode = (track == Track.TOPIK_I) ? "I-D10" : "II-D12"; // dạng 3 câu mặc định
                        } else if (groupQs.size() == 2) { // nhóm 2 câu
                            typeCode = (track == Track.TOPIK_I) ? "I-D6" : "II-D7"; // dạng 2 câu mặc định
                        }
                    } else if (sk == Skill.LISTENING && groupQs.size() >= 2) { // Nghe nhóm 2 câu
                        typeCode = (track == Track.TOPIK_I) ? "I-N8" : "II-N6"; // dạng 2 câu mặc định
                    }
                }

                String tplCode = typeCode != null ? QuestionTemplateCatalog.templateCode(typeCode) : null; // mã template theo mã dạng (QuestionTemplateCatalog.templateCode)
                if (tplCode == null) { // không có template
                    List<QuestionTemplate> moldList = templateRepo.findByTrackAndSkillOrderByCodeAsc(track, sk); // lấy template đầu tiên của cấp + kỹ năng
                    if (!moldList.isEmpty()) tplCode = moldList.get(0).getCode(); // dùng template đó
                }

                ParsedWorkbook.ManualCard card = new ParsedWorkbook.ManualCard(); // thẻ nhập tay mới
                card.id = "card-" + sk.name().toLowerCase(Locale.ROOT) + "-" + headQ.no; // id thẻ "card-listening-5"
                card.templateCode = tplCode; // mã template
                card.typeCode = typeCode; // mã dạng
                card.audioFile = emptyToNull(sharedAudio); // file nghe chung
                card.scriptKo = emptyToNull(sharedScript); // lời thoại chung
                card.passageKo = emptyToNull(sharedPassage); // đoạn văn chung
                card.imageFile = emptyToNull(sharedImage); // ảnh chung

                for (ParsedWorkbook.QuestionRow q : groupQs) { // duyệt câu trong nhóm
                    q.groupId = card.id; // gán groupId = id thẻ
                    ParsedWorkbook.ManualAsk ask = new ParsedWorkbook.ManualAsk(); // câu hỏi của thẻ
                    ask.no = q.no; // số câu
                    ask.promptKo = emptyToNull(cleanPromptText(q.promptKo)); // đề đã làm sạch
                    ask.options = new String[]{ // 4 phương án
                            cleanOptionText(q.options != null && q.options.length > 0 ? q.options[0] : ""), // phương án 1
                            cleanOptionText(q.options != null && q.options.length > 1 ? q.options[1] : ""), // phương án 2
                            cleanOptionText(q.options != null && q.options.length > 2 ? q.options[2] : ""), // phương án 3
                            cleanOptionText(q.options != null && q.options.length > 3 ? q.options[3] : "") // phương án 4
                    };
                    ask.answer = q.answer; // đáp án
                    ask.answerRaw = q.answerRaw != null ? q.answerRaw : (q.answer != null ? String.valueOf(q.answer) : ""); // đáp án gốc
                    ask.explanationVi = emptyToNull(q.explanationVi); // giải thích
                    String askImg = cleanImage(q.imageFile); // ảnh của câu
                    if (askImg == null && q.no != null) askImg = prevCardImages.get(sk.name() + "#" + q.no); // không có thì lấy ảnh thẻ cũ
                    ask.chart = emptyToNull(askImg); // gán ảnh câu
                    ask.optImgs = new String[4]; // ảnh phương án (chưa có)
                    card.asks.add(ask); // thêm câu vào thẻ
                }
                wb.manualCards.add(card); // thêm thẻ vào bản nháp
            }
        }

        // 3. Chuyển đổi các câu Viết (51-54) sang ManualCard
        if (skillsToUpdate.contains(Skill.WRITING)) { // có cập nhật phần Viết
            for (ParsedWorkbook.WritingRow w : wb.writings) { // duyệt câu Viết
                if (w.no == null) continue; // thiếu số câu thì bỏ
                QuestionTypeDef type = QuestionTypeCatalog.resolve(track, Skill.WRITING, w.no).orElse(null); // dạng theo số câu
                String typeCode = type != null ? type.code() : ("II-V" + (w.no - 50)); // mã dạng (mặc định II-V1..V4)
                String tplCode = QuestionTemplateCatalog.templateCode(typeCode); // mã template
                if (tplCode == null) tplCode = "TPL2-WRI-" + String.format("%02d", w.no - 50); // mặc định TPL2-WRI-01..04

                ParsedWorkbook.ManualCard card = new ParsedWorkbook.ManualCard(); // thẻ Viết mới
                card.id = "card-writing-" + w.no; // id "card-writing-51"
                card.templateCode = tplCode; // mã template
                card.typeCode = typeCode; // mã dạng
                card.passageKo = emptyToNull(cleanPromptText(w.passageKo)); // đoạn văn

                ParsedWorkbook.ManualAsk ask = new ParsedWorkbook.ManualAsk(); // câu của thẻ
                ask.no = w.no; // số câu
                ask.promptKo = emptyToNull(cleanPromptText(w.promptKo)); // đề
                ask.keys1 = emptyToNull(w.keys1); // đáp án ㉠
                ask.keys2 = emptyToNull(w.keys2); // đáp án ㉡
                ask.modelAnswer = emptyToNull(w.modelAnswer); // bài mẫu
                ask.rubricNote = emptyToNull(w.rubricNote); // tiêu chí chấm
                String chart = w.chartJson != null && w.chartJson.trim().startsWith("[") // chart_json dạng JSON thì giữ nguyên
                        ? w.chartJson.trim() : cleanImage(w.chartJson); // còn lại là ảnh biểu đồ
                if (chart == null && prevCardImages.containsKey("WRITING#" + w.no)) chart = prevCardImages.get("WRITING#" + w.no); // không có thì lấy từ thẻ cũ
                ask.chart = emptyToNull(chart); // gán
                card.asks.add(ask); // thêm câu vào thẻ

                wb.manualCards.add(card); // thêm thẻ
            }
        }

        // 4. Sắp xếp thứ tự các card theo thứ tự hiển thị chuẩn của đề
        List<QuestionTypeCatalog.Section> sections = QuestionTypeCatalog.sections(track); // các phần thi chuẩn
        wb.manualCards.sort(Comparator.comparingInt((ParsedWorkbook.ManualCard c) -> { // sắp thẻ
            if (c.asks.isEmpty() || c.asks.get(0).no == null) return 999; // thẻ không có câu xếp cuối
            int firstNo = c.asks.get(0).no; // số câu đầu
            for (int i = 0; i < sections.size(); i++) { // duyệt phần thi
                if (sections.get(i).contains(firstNo)) { // câu thuộc phần thứ i
                    return i * 1000 + firstNo; // thứ tự = phần * 1000 + số câu
                }
            }
            return firstNo; // không thuộc phần nào
        }));
    }

    // ===== Hàm phụ: XÁC ĐỊNH DẠNG CỦA 1 CÂU =====
    // Gọi từ syncManualCards(), groupQuestionsIntoCards()
    private QuestionTypeDef resolveQuestionType(Track track, Skill sk, ParsedWorkbook.QuestionRow q) {
        if (q == null) return null; // không có câu
        QuestionTypeDef type = null; // kết quả
        if (!blank(q.typeCode)) { // có mã dạng
            type = QuestionTypeCatalog.byCode(q.typeCode).orElse(null); // tra đúng mã
            if (type == null) { // không thấy
                type = QuestionTypeCatalog.forTrackAndSkill(track, sk).stream() // tìm trong dạng của cấp + kỹ năng
                        .filter(t -> t.name().equalsIgnoreCase(q.typeCode.trim()) // trùng tên
                                || t.code().equalsIgnoreCase(q.typeCode.trim()) // hoặc trùng mã
                                || t.name().toLowerCase(Locale.ROOT).contains(q.typeCode.trim().toLowerCase(Locale.ROOT))) // hoặc tên chứa chuỗi nhập
                        .findFirst().orElse(null); // lấy đầu
            }
        }
        if (type == null && q.no != null) { // vẫn chưa có
            type = QuestionTypeCatalog.resolve(track, sk, q.no).orElse(null); // suy theo số câu chuẩn
        }
        return type; // trả dạng
    }

    // Hàm phụ: chuẩn hoá ngữ liệu để so sánh (gộp khoảng trắng, chữ thường)
    private static String normalizeStimulus(String s) {
        if (s == null) return ""; // null -> rỗng
        return s.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT); // chuẩn hoá
    }

    // ===== Hàm phụ: GOM CÂU THÀNH NHÓM (THẺ) =====
    // Gọi từ syncManualCards(): theo group_id, khối chuẩn TOPIK, hoặc ngữ liệu dùng chung
    private List<List<ParsedWorkbook.QuestionRow>> groupQuestionsIntoCards(
            Track track, Skill sk, List<ParsedWorkbook.QuestionRow> skillQuestions) { // cấp thi, kỹ năng, câu đã sắp
        List<List<ParsedWorkbook.QuestionRow>> result = new ArrayList<>(); // kết quả
        if (skillQuestions == null || skillQuestions.isEmpty()) return result; // không có câu

        int n = skillQuestions.size(); // tổng số câu
        int i = 0; // con trỏ
        while (i < n) { // duyệt tới hết
            ParsedWorkbook.QuestionRow q0 = skillQuestions.get(i); // câu đầu nhóm
            QuestionTypeDef type0 = resolveQuestionType(track, sk, q0); // dạng câu đầu

            int groupSize = 1; // kích thước nhóm
            int maxAllowed = (sk == Skill.READING) ? 3 : 2; // tối đa Đọc 3, Nghe 2

            // 1. Kiểm tra theo group_id rõ ràng nếu có
            if (!blank(q0.groupId)) { // có group_id
                int j = i + 1; // câu kế
                while (j < n && (j - i) < maxAllowed) { // còn chỗ
                    ParsedWorkbook.QuestionRow qNext = skillQuestions.get(j); // câu kế tiếp
                    if (!blank(qNext.groupId) && qNext.groupId.trim().equalsIgnoreCase(q0.groupId.trim())) { // cùng group_id
                        j++; // tính vào nhóm
                    } else { // trường hợp còn lại
                        break; // dừng
                    }
                }
                if (j - i > 1) { // có hơn 1 câu
                    groupSize = j - i; // kích thước nhóm
                }
            }

            // 2. Kiểm tra theo block chuẩn TOPIK nếu q0.no thuộc block chuẩn
            if (groupSize == 1 && type0 != null && q0.no != null) { // chưa gom và biết dạng
                List<Integer> block = type0.blockOf(q0.no); // khối chuẩn chứa câu
                if (block != null && block.size() > 1 && block.get(0).equals(q0.no)) { // khối nhiều câu và câu này là câu đầu khối
                    int expectedSize = Math.min(block.size(), maxAllowed); // kích thước mong đợi
                    int j = i + 1; // câu kế
                    while (j < n && (j - i) < expectedSize) { // còn chỗ
                        ParsedWorkbook.QuestionRow qNext = skillQuestions.get(j); // câu kế tiếp
                        if (qNext.no != null && block.contains(qNext.no)) { // thuộc khối
                            j++; // tính vào nhóm
                        } else { // trường hợp còn lại
                            break; // dừng
                        }
                    }
                    if (j - i > 1) { // có hơn 1 câu
                        groupSize = j - i; // kích thước nhóm
                    }
                }
            }

            // 3. Kiểm tra theo Cột Dạng (type_code / type_name) và Ngữ liệu dùng chung (passage_ko / script_ko / audio_file)
            if (groupSize == 1) { // vẫn chưa gom
                boolean isGroupedType = (type0 != null && type0.isGrouped()); // dạng câu đầu là dạng nhóm
                String code0 = type0 != null ? type0.code() : (q0.typeCode != null ? q0.typeCode : ""); // mã dạng câu đầu

                if (i + 1 < n) { // còn câu sau
                    ParsedWorkbook.QuestionRow q1 = skillQuestions.get(i + 1); // câu sau
                    QuestionTypeDef type1 = resolveQuestionType(track, sk, q1); // dạng câu sau
                    String code1 = type1 != null ? type1.code() : (q1.typeCode != null ? q1.typeCode : ""); // mã dạng câu sau

                    boolean sameTypeOrBlank = isGroupedType && (blank(code1) || code1.equalsIgnoreCase(code0)); // cùng dạng nhóm (hoặc câu sau chưa ghi dạng)

                    boolean stimulusShared = false; // ngữ liệu dùng chung
                    if (sk == Skill.READING) { // Đọc
                        String pass0 = normalizeStimulus(q0.passageKo); // đoạn văn câu đầu
                        String pass1 = normalizeStimulus(q1.passageKo); // đoạn văn câu sau
                        boolean samePassage = !pass0.isEmpty() && pass0.equals(pass1); // trùng đoạn văn
                        boolean q1PassageBlank = !pass0.isEmpty() && pass1.isEmpty(); // câu sau bỏ trống đoạn văn
                        stimulusShared = samePassage || (sameTypeOrBlank && q1PassageBlank); // dùng chung
                    } else if (sk == Skill.LISTENING) { // Nghe
                        String sc0 = normalizeStimulus(q0.scriptKo); // lời thoại câu đầu
                        String sc1 = normalizeStimulus(q1.scriptKo); // lời thoại câu sau
                        boolean sameScript = !sc0.isEmpty() && sc0.equals(sc1); // trùng lời thoại
                        boolean q1ScriptBlank = !sc0.isEmpty() && sc1.isEmpty(); // câu sau bỏ trống lời thoại

                        String au0 = q0.audioFile != null ? q0.audioFile.trim() : ""; // file nghe câu đầu
                        String au1 = q1.audioFile != null ? q1.audioFile.trim() : ""; // file nghe câu sau
                        boolean sameAudio = !au0.isEmpty() && au0.equalsIgnoreCase(au1); // trùng file nghe
                        boolean q1AudioBlank = !au0.isEmpty() && au1.isEmpty(); // câu sau bỏ trống file nghe

                        stimulusShared = sameScript || sameAudio || (sameTypeOrBlank && (q1ScriptBlank || q1AudioBlank)); // dùng chung
                    }

                    if (sameTypeOrBlank || stimulusShared) { // cùng dạng hoặc dùng chung ngữ liệu
                        int potentialSize = 2; // tạm là nhóm 2 câu

                        // Nếu là Đọc (Reading) và có thể là 3 câu (dạng II-D12 hoặc 3 câu cùng đoạn văn)
                        if (sk == Skill.READING && i + 2 < n) { // Đọc và còn câu thứ 3
                            ParsedWorkbook.QuestionRow q2 = skillQuestions.get(i + 2); // câu thứ 3
                            QuestionTypeDef type2 = resolveQuestionType(track, sk, q2); // dạng câu 3
                            String code2 = type2 != null ? type2.code() : (q2.typeCode != null ? q2.typeCode : ""); // mã dạng câu 3
                            boolean q2SameTypeOrBlank = isGroupedType && (blank(code2) || code2.equalsIgnoreCase(code0)); // cùng dạng hoặc trống

                            String pass0 = normalizeStimulus(q0.passageKo); // đoạn văn câu đầu
                            String pass2 = normalizeStimulus(q2.passageKo); // đoạn văn câu 3
                            boolean samePassage2 = !pass0.isEmpty() && pass0.equals(pass2); // trùng đoạn văn
                            boolean q2PassageBlank = !pass0.isEmpty() && pass2.isEmpty(); // câu 3 bỏ trống đoạn văn

                            boolean stimulusShared2 = samePassage2 || (q2SameTypeOrBlank && q2PassageBlank); // dùng chung

                            if (("II-D12".equalsIgnoreCase(code0) && (q2SameTypeOrBlank || stimulusShared2)) // dạng II-D12 (3 câu)
                                    || (samePassage2 && !pass0.isEmpty())) { // hoặc 3 câu cùng đoạn văn
                                potentialSize = 3; // nhóm 3 câu
                            }
                        }

                        groupSize = potentialSize; // kích thước nhóm
                    }
                }
            }

            List<ParsedWorkbook.QuestionRow> group = new ArrayList<>(); // danh sách câu của nhóm
            for (int k = 0; k < groupSize && (i + k) < n; k++) { // lấy groupSize câu
                group.add(skillQuestions.get(i + k)); // thêm câu
            }
            result.add(group); // thêm nhóm
            i += group.size(); // nhảy qua nhóm
        }
        return result; // trả các nhóm
    }

    // ===== HUỶ FILE EXCEL TẠM =====
    // Gọi từ ContentExamController (nút Huỷ trên báo cáo kiểm tra)
    public void cancelTempImport(String token) {
        TempImportEntry entry = tempImports.remove(token); // lấy và xoá mục tạm
        if (entry != null) { // có mục
            try { // thử xoá file
                Files.deleteIfExists(entry.filePath()); // xoá
            } catch (Exception ignored) { // lỗi thì bỏ qua
            }
        }
    }

    // Bộ nhớ tạm: token -> file zip âm thanh đã giải nén, chờ CM xác nhận (hết hạn 30 phút)
    private final Map<String, TempBulkAudioEntry> tempAudioBatches = new ConcurrentHashMap<>(); // map an toàn đa luồng

    // ===== Hàm phụ: DỌN ZIP ÂM THANH TẠM QUÁ HẠN =====
    // Gọi từ preCheckBulkAudio()
    private void cleanExpiredTempAudioBatches() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(30); // mốc 30 phút trước
        tempAudioBatches.entrySet().removeIf(entry -> { // duyệt và xoá mục quá hạn
            if (entry.getValue().createdAt().isBefore(cutoff)) { // tạo trước mốc
                try { // thử xoá thư mục
                    deleteDirectoryRecursively(entry.getValue().tempDir()); // xoá thư mục giải nén
                } catch (Exception ignored) {} // lỗi thì bỏ qua
                return true; // xoá khỏi map
            }
            return false; // giữ lại
        });
    }

    // Hàm phụ: xoá thư mục và mọi file bên trong
    private static void deleteDirectoryRecursively(Path dir) {
        if (dir == null || !Files.exists(dir)) return; // không có thư mục
        try (var stream = Files.walk(dir)) { // duyệt mọi file con
            stream.sorted(Comparator.reverseOrder()) // xoá file sâu nhất trước
                    .forEach(p -> { // từng đường dẫn
                        try { // thử xoá
                            Files.deleteIfExists(p); // xoá
                        } catch (IOException ignored) {} // lỗi thì bỏ qua
                    });
        } catch (IOException ignored) {} // lỗi duyệt thì bỏ qua
    }

    // ===== ĐỊNH DẠNG DUNG LƯỢNG (B / KB / MB) =====
    // Gọi từ preCheckBulkAudio() để hiện dung lượng file
    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B"; // dưới 1 KB
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0); // dưới 1 MB
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0)); // còn lại tính MB
    }

    // ===== ĐỌC SỐ CÂU TỪ TÊN FILE NGHE =====
    // Gọi từ buildAudioMapFromMediaAssets(), preCheckBulkAudio(), ExamImportValidator.findMatchingAudio()
    public static List<Integer> extractQuestionNumbers(String filename) {
        if (filename == null || filename.isBlank()) return List.of(); // tên rỗng
        String name = MediaStorageService.baseName(filename); // bỏ đường dẫn
        if (name.toLowerCase(Locale.ROOT).endsWith(".mp3")) { // có đuôi .mp3
            name = name.substring(0, name.length() - 4); // bỏ đuôi
        }
        name = name.trim().toLowerCase(Locale.ROOT); // chữ thường
        if (name.isEmpty()) return List.of(); // rỗng

        // 1. Dải câu hỏi nối bằng dấu gạch ngang hoặc ngã: e.g. 21-22, 21~22, 21 - 22, cau_21-22, q21-22
        java.util.regex.Matcher rm = java.util.regex.Pattern.compile("(?:^|[^0-9])0*(\\d{1,2})\\s*[-~]\\s*0*(\\d{1,2})(?:[^0-9]|$)").matcher(name); // regex dải câu "21-22"
        if (rm.find()) { // có khớp
            try { // thử đổi số
                int start = Integer.parseInt(rm.group(1)); // câu đầu
                int end = Integer.parseInt(rm.group(2)); // câu cuối
                if (start > 0 && end >= start && (end - start) <= 10) { // dải hợp lệ (tối đa 10 câu)
                    List<Integer> list = new ArrayList<>(); // danh sách
                    for (int i = start; i <= end; i++) list.add(i); // thêm từng câu
                    return list; // trả dải câu
                }
            } catch (NumberFormatException ignored) {} // số lỗi thì bỏ
        }

        // 2. Liệt kê các câu dùng chung phân cách bởi phẩy, và, chấm: e.g. "21, 22", "21,22", "21 & 22", "cau 21, 22", "21. 22"
        java.util.regex.Matcher enumMatcher = java.util.regex.Pattern.compile("0*(\\d{1,2})(?:\\s*[,&.]\\s*0*(\\d{1,2}))+").matcher(name); // regex liệt kê "21, 22"
        if (enumMatcher.find()) { // có khớp
            java.util.regex.Matcher numMatcher = java.util.regex.Pattern.compile("0*(\\d{1,2})").matcher(enumMatcher.group()); // tách từng số
            List<Integer> list = new ArrayList<>(); // danh sách
            while (numMatcher.find()) { // duyệt số
                try { // thử đổi
                    int n = Integer.parseInt(numMatcher.group(1)); // số câu
                    if (n > 0 && !list.contains(n)) list.add(n); // thêm nếu chưa có
                } catch (NumberFormatException ignored) {} // lỗi thì bỏ
            }
            if (!list.isEmpty()) return list; // có số thì trả
        }

        // 3. Hai câu liên tiếp phân cách bởi gạch dưới hoặc khoảng trắng: e.g. "21_22", "21 22", "cau_21_22"
        java.util.regex.Matcher pairMatcher = java.util.regex.Pattern.compile("(?:^|[^0-9])0*(\\d{1,2})[_\\s]+0*(\\d{1,2})(?:[^0-9]|$)").matcher(name); // regex cặp "21_22"
        if (pairMatcher.find()) { // có khớp
            try { // thử đổi
                int a = Integer.parseInt(pairMatcher.group(1)); // câu đầu
                int b = Integer.parseInt(pairMatcher.group(2)); // câu sau
                if (a > 0 && b > a && (b - a) <= 5) { // hợp lệ (tối đa cách 5)
                    List<Integer> list = new ArrayList<>(); // danh sách
                    for (int i = a; i <= b; i++) list.add(i); // thêm từng câu
                    return list; // trả
                }
            } catch (NumberFormatException ignored) {} // lỗi thì bỏ
        }

        // 4. Một câu duy nhất: e.g. 01, 14, cau_04, cau14, q-02, audio_15
        java.util.regex.Matcher sm = java.util.regex.Pattern.compile("^(?:.*?(?:cau|câu|q|question|bai|bài|_|-|\\s|^))?0*(\\d{1,2})(?:[^0-9].*)?$").matcher(name); // regex 1 câu "cau_04"
        if (sm.matches()) { // khớp cả chuỗi
            try { // thử đổi
                int n = Integer.parseInt(sm.group(1)); // số câu
                if (n > 0) return List.of(n); // trả 1 câu
            } catch (NumberFormatException ignored) {} // lỗi thì bỏ
        }

        // 5. Dự phòng: tìm số 1-2 chữ số trong tên file
        java.util.regex.Matcher anyNum = java.util.regex.Pattern.compile("(?:^|[^0-9])0*(\\d{1,2})(?:[^0-9]|$)").matcher(name); // regex số bất kỳ
        if (anyNum.find()) { // có khớp
            try { // thử đổi
                int n = Integer.parseInt(anyNum.group(1)); // số câu
                if (n > 0) return List.of(n); // trả 1 câu
            } catch (NumberFormatException ignored) {} // lỗi thì bỏ
        }

        return List.of(); // không đọc được số câu
    }

    // Lấy số câu đầu tiên trong tên file (null nếu không có)
    public static Integer extractQuestionNumber(String filename) {
        List<Integer> list = extractQuestionNumbers(filename); // gọi extractQuestionNumbers()
        return list.isEmpty() ? null : list.get(0); // phần tử đầu
    }

    // ===== MAP SỐ CÂU NGHE -> FILE NGHE ĐÃ TẢI =====
    // Gọi từ syncManualCards(), autoMatchAudioFromMediaAssets()
    public Map<Integer, String> buildAudioMapFromMediaAssets(ExamSource source) {
        if (source == null || source.getId() == null || media == null) return Map.of(); // thiếu dữ liệu
        List<MediaAsset> audioAssets = media.findBySourceIdOrderByFilenameAsc(source.getId()).stream() // các file media của nguồn đề
                .filter(m -> m.getKind() == MediaKind.AUDIO) // chỉ file âm thanh
                .toList(); // danh sách
        if (audioAssets.isEmpty()) return Map.of(); // không có file

        Map<Integer, String> questionToAudioMap = new HashMap<>(); // map kết quả
        for (MediaAsset a : audioAssets) { // duyệt file
            String filename = a.getFilename(); // tên file
            List<Integer> qNos = extractQuestionNumbers(filename); // số câu đọc từ tên file
            for (int no : qNos) { // duyệt số câu
                questionToAudioMap.putIfAbsent(no, filename); // gán file cho câu (giữ file đầu tiên)
            }
        }

        int maxListening = source.getTrack() == Track.TOPIK_I ? 30 : 50; // số câu Nghe tối đa: TOPIK I 30, TOPIK II 50
        for (int i = 1; i <= maxListening; i++) { // duyệt câu Nghe
            if (questionToAudioMap.containsKey(i)) { // câu có file
                String fn = questionToAudioMap.get(i); // tên file
                QuestionTypeDef type = QuestionTypeCatalog.resolve(source.getTrack(), Skill.LISTENING, i).orElse(null); // dạng của câu
                if (type != null) { // có dạng
                    List<Integer> block = type.blockOf(i); // khối chứa câu
                    if (block != null && block.size() > 1 && block.get(0) == i) { // câu là đầu khối nhiều câu
                        for (int other : block) { // duyệt các câu trong khối
                            questionToAudioMap.putIfAbsent(other, fn); // dùng chung file nghe
                        }
                    }
                }
            }
        }
        return questionToAudioMap; // trả map
    }

    // ===== TỰ GẮN FILE NGHE ĐÃ TẢI VÀO CÂU =====
    // Gọi từ uploadExcel(), uploadSkillExcel(), preCheckExcel(), confirmImport()
    public void autoMatchAudioFromMediaAssets(ExamSource source, ParsedWorkbook wb) {
        if (source == null || wb == null) return; // thiếu dữ liệu
        Map<Integer, String> audioMap = buildAudioMapFromMediaAssets(source); // map số câu -> file
        if (audioMap.isEmpty()) return; // không có file

        for (ParsedWorkbook.QuestionRow q : wb.questions) { // duyệt câu trắc nghiệm
            if (q.skill == Skill.LISTENING && q.no != null) { // câu Nghe có số câu
                if (blank(q.audioFile) || isImagePlaceholder(q.audioFile)) { // chưa có file nghe
                    String matched = audioMap.get(q.no); // file khớp số câu
                    if (matched != null) { // có
                        q.audioFile = matched; // gắn
                    }
                }
            }
        }

        for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt thẻ nhập tay
            QuestionTemplate t = blank(card.templateCode) ? null : (templateRepo != null ? templateRepo.findByCode(card.templateCode).orElse(null) : null); // template của thẻ
            boolean isListening = (t != null && t.getSkill() == Skill.LISTENING); // thẻ Nghe theo template
            if (!isListening && !card.asks.isEmpty() && card.asks.get(0).no != null) { // chưa biết thì xét số câu đầu
                isListening = QuestionTypeCatalog.section(source.getTrack(), Skill.LISTENING) // số câu nằm trong phần Nghe
                        .map(s -> s.contains(card.asks.get(0).no)).orElse(false); // kiểm tra
            }
            if (isListening && blank(card.audioFile)) { // thẻ Nghe chưa có file
                for (ParsedWorkbook.ManualAsk ask : card.asks) { // duyệt câu của thẻ
                    if (ask.no != null && audioMap.containsKey(ask.no)) { // có file khớp
                        card.audioFile = audioMap.get(ask.no); // gắn cho thẻ
                        break; // dừng
                    }
                }
            }
        }
    }

    // ===== Hàm phụ: GIỮ MEDIA CỦA BẢN NHÁP CŨ KHI NHẬP FILE MỚI =====
    // Gọi từ uploadExcel(), preCheckExcel()
    private void preserveMediaFromPreviousDraft(ParsedWorkbook currentWb, ParsedWorkbook incoming) { // currentWb = bản nháp cũ, incoming = dữ liệu file mới
        if (currentWb == null || incoming == null) return; // thiếu dữ liệu
        Map<String, ParsedWorkbook.QuestionRow> existingMap = currentWb.questions.stream() // map vị trí -> câu cũ
                .filter(q -> q.skill != null && q.no != null) // có kỹ năng + số câu
                .collect(Collectors.toMap(q -> q.skill.name() + "#" + q.no, q -> q, (a, b) -> a)); // khoá vị trí

        // Trích xuất ảnh và audio từ manualCards của draft hiện tại (phân tách theo skill#no)
        Map<String, String> cardImageMap = new HashMap<>(); // vị trí -> ảnh của thẻ cũ
        Map<String, String> cardAudioMap = new HashMap<>(); // vị trí -> file nghe của thẻ cũ
        for (ParsedWorkbook.ManualCard c : currentWb.manualCards) { // duyệt thẻ cũ
            QuestionTemplate t = blank(c.templateCode) ? null : (templateRepo != null ? templateRepo.findByCode(c.templateCode).orElse(null) : null); // template của thẻ
            Skill cardSkill = t != null ? t.getSkill() : null; // kỹ năng theo template
            if (cardSkill == null && !blank(c.typeCode)) { // chưa có thì suy từ mã dạng
                QuestionTypeDef td = QuestionTypeCatalog.byCode(c.typeCode).orElse(null); // tra dạng
                if (td != null) cardSkill = td.skill(); // kỹ năng
            }
            for (ParsedWorkbook.ManualAsk a : c.asks) { // duyệt câu của thẻ
                if (a.no != null) { // có số câu
                    Skill s = cardSkill; // kỹ năng
                    if (s == null && a.no >= 51 && a.no <= 54) s = Skill.WRITING; // câu 51–54 là Viết
                    String key = (s != null ? s.name() : "") + "#" + a.no; // khoá
                    String img = !blank(a.chart) ? a.chart : c.imageFile; // ảnh câu hoặc ảnh thẻ
                    if (!blank(img) && !isImagePlaceholder(img) && !img.trim().startsWith("[")) { // là ảnh thật
                        cardImageMap.put(key, img.trim()); // lưu
                    }
                    if (!blank(c.audioFile)) { // thẻ có file nghe
                        cardAudioMap.put(key, c.audioFile.trim()); // lưu
                    }
                }
            }
        }

        for (ParsedWorkbook.QuestionRow inQ : incoming.questions) { // duyệt câu mới
            if (inQ.skill == null || inQ.no == null) continue; // thiếu thông tin thì bỏ
            String key = inQ.skill.name() + "#" + inQ.no; // khoá vị trí
            ParsedWorkbook.QuestionRow ex = existingMap.get(key); // câu cũ
            if (ex != null) { // có câu cũ
                if ((blank(inQ.audioFile) || isImagePlaceholder(inQ.audioFile)) && !blank(ex.audioFile)) { // câu mới thiếu file nghe
                    inQ.audioFile = ex.audioFile; // giữ file nghe cũ
                }
                if ((blank(inQ.imageFile) || isImagePlaceholder(inQ.imageFile)) && !blank(ex.imageFile) && !isImagePlaceholder(ex.imageFile)) { // câu mới thiếu ảnh
                    inQ.imageFile = ex.imageFile; // giữ ảnh cũ
                }
            }
            if ((blank(inQ.imageFile) || isImagePlaceholder(inQ.imageFile)) && cardImageMap.containsKey(key)) { // vẫn thiếu ảnh mà thẻ cũ có
                inQ.imageFile = cardImageMap.get(key); // lấy ảnh thẻ
            }
            if ((blank(inQ.audioFile) || isImagePlaceholder(inQ.audioFile)) && cardAudioMap.containsKey(key)) { // vẫn thiếu file nghe mà thẻ cũ có
                inQ.audioFile = cardAudioMap.get(key); // lấy file nghe thẻ
            }
        }
        Map<Integer, ParsedWorkbook.WritingRow> existingWritingMap = currentWb.writings.stream() // map số câu -> câu Viết cũ
                .filter(w -> w.no != null) // có số câu
                .collect(Collectors.toMap(w -> w.no, w -> w, (a, b) -> a)); // khoá số câu
        for (ParsedWorkbook.WritingRow inW : incoming.writings) { // duyệt câu Viết mới
            if (inW.no == null) continue; // thiếu số câu thì bỏ
            ParsedWorkbook.WritingRow ex = existingWritingMap.get(inW.no); // câu cũ
            if (ex != null) { // có câu cũ
                if ((blank(inW.chartJson) || isImagePlaceholder(inW.chartJson)) && !blank(ex.chartJson)) { // câu mới thiếu biểu đồ
                    inW.chartJson = ex.chartJson; // giữ biểu đồ cũ
                }
            }
            String wKey = "WRITING#" + inW.no; // khoá thẻ Viết
            if ((blank(inW.chartJson) || isImagePlaceholder(inW.chartJson)) && cardImageMap.containsKey(wKey)) { // vẫn thiếu mà thẻ cũ có ảnh
                inW.chartJson = cardImageMap.get(wKey); // lấy ảnh thẻ
            }
        }
    }

    // ===== KIỂM TRA TRƯỚC FILE ZIP ÂM THANH NGHE =====
    // Gọi từ ContentExamController: giải nén vào thư mục tạm, đọc số câu từ tên file, trả báo cáo + token
    public BulkAudioPreCheckReport preCheckBulkAudio(Long sourceId, MultipartFile file, Actor actor) throws IOException { // file = file .zip
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        if (file == null || file.isEmpty()) { // chưa chọn file
            throw new ExamDomainException("Vui lòng chọn file nén .zip chứa các file audio .mp3."); // báo lỗi
        }
        String originalName = MediaStorageService.baseName(file.getOriginalFilename()); // tên file an toàn
        if (!"zip".equalsIgnoreCase(MediaStorageService.extension(originalName))) { // phải là .zip
            throw new ExamDomainException("Chỉ nhận file nén định dạng .zip."); // báo lỗi
        }
        if (file.getSize() > MediaStorageService.MAX_ZIP_BYTES) { // quá 300 MB
            throw new ExamDomainException("File .zip tối đa 300 MB."); // báo lỗi
        }

        cleanExpiredTempAudioBatches(); // dọn zip tạm quá hạn

        Path tempDir = storage.createTempDirectory("ht-bulk-audio-" + sourceId + "-"); // thư mục tạm
        List<BulkAudioIssue> issues = new ArrayList<>(); // danh sách vấn đề
        Map<String, Path> extractedFiles = new LinkedHashMap<>(); // tên file -> đường dẫn đã giải nén

        byte[] zipBytes = file.getBytes(); // đọc toàn bộ zip vào bộ nhớ
        java.nio.charset.Charset[] charsets = new java.nio.charset.Charset[]{ // các bảng mã thử lần lượt (tên file tiếng Hàn)
                StandardCharsets.UTF_8, // UTF-8
                java.nio.charset.Charset.forName("MS949"), // MS949 (Windows tiếng Hàn)
                StandardCharsets.ISO_8859_1 // ISO-8859-1
        };
        for (java.nio.charset.Charset cs : charsets) { // thử từng bảng mã
            try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zipBytes), cs)) { // mở zip với bảng mã
                ZipEntry entry; // mục trong zip
                extractedFiles.clear(); // xoá kết quả lần thử trước
                issues.clear(); // xoá vấn đề lần thử trước
                while ((entry = zin.getNextEntry()) != null) { // duyệt từng mục
                    if (entry.isDirectory()) continue; // bỏ thư mục
                    String entryName = entry.getName(); // đường dẫn trong zip
                    String base = MediaStorageService.baseName(entryName); // tên file
                    if (base.isEmpty() || base.startsWith(".") || entryName.startsWith("__MACOSX") // bỏ file ẩn / file rác của macOS
                            || "Thumbs.db".equalsIgnoreCase(base) || "desktop.ini".equalsIgnoreCase(base)) { // và Windows
                        continue; // bỏ qua
                    }
                    Path dest = tempDir.resolve(base).normalize(); // đích giải nén
                    if (!dest.startsWith(tempDir)) { // chặn zip slip (thoát khỏi thư mục tạm)
                        issues.add(new BulkAudioIssue(base, null, "ERROR", "Đường dẫn file trong zip không an toàn (zip slip).")); // báo lỗi
                        continue; // bỏ qua
                    }
                    Files.copy(zin, dest, StandardCopyOption.REPLACE_EXISTING); // ghi file
                    extractedFiles.put(base, dest); // lưu đường dẫn
                }
                if (!extractedFiles.isEmpty()) { // giải nén được file
                    break; // dừng thử bảng mã
                }
            } catch (Exception ignored) { // lỗi bảng mã
                // Thử charset kế tiếp
            }
        }

        if (extractedFiles.isEmpty()) { // không có file nào
            deleteDirectoryRecursively(tempDir); // xoá thư mục tạm
            throw new ExamDomainException("File .zip không chứa file nào hoặc chỉ chứa thư mục rỗng."); // báo lỗi
        }

        int maxListening = source.getTrack() == Track.TOPIK_I ? 30 : 50; // số câu Nghe tối đa
        Map<Integer, String> validFiles = new TreeMap<>(); // số câu -> file hợp lệ (sắp theo số câu)
        List<BulkAudioMatch> matches = new ArrayList<>(); // các file khớp câu

        for (Map.Entry<String, Path> item : extractedFiles.entrySet()) { // duyệt file đã giải nén
            String filename = item.getKey(); // tên file
            Path path = item.getValue(); // đường dẫn
            long size = Files.size(path); // dung lượng

            if (!MediaStorageService.isAudio(filename)) { // không phải file âm thanh
                issues.add(new BulkAudioIssue(filename, null, "ERROR", // báo lỗi
                        "File '" + filename + "' không phải file âm thanh .mp3 hợp lệ (bỏ qua file này).")); // bỏ file này
                continue; // bỏ qua
            }

            if (size > MediaStorageService.MAX_AUDIO_BYTES) { // quá 15 MB
                issues.add(new BulkAudioIssue(filename, null, "ERROR", // báo lỗi
                        "File '" + filename + "' vượt quá kích thước cho phép 15 MB (" + formatBytes(size) + ").")); // kèm dung lượng
                continue; // bỏ qua
            }

            List<Integer> qNos = extractQuestionNumbers(filename); // số câu đọc từ tên file
            if (qNos.isEmpty()) { // không đọc được
                issues.add(new BulkAudioIssue(filename, null, "ERROR", // báo lỗi
                        "File '" + filename + "' không chứa số thứ tự câu hỏi hợp lệ (Ví dụ: 01.mp3, 21, 22.mp3, cau_14.mp3).")); // kèm ví dụ tên đúng
                continue; // bỏ qua
            }

            // Kiểm tra từng câu trong danh sách xem có nằm ngoài phạm vi đề không
            boolean outOfRange = false; // cờ ngoài phạm vi
            for (int qNo : qNos) { // duyệt số câu
                if (qNo < 1 || qNo > maxListening) { // ngoài 1..maxListening
                    issues.add(new BulkAudioIssue(filename, qNos, "ERROR", // báo lỗi
                            "File '" + filename + "' chứa câu số " + qNo + " nằm ngoài phạm vi kỹ năng Nghe của " // kèm số câu
                                    + source.getTrack().getLabel() + " (Câu 1 đến Câu " + maxListening + ").")); // và phạm vi
                    outOfRange = true; // đánh dấu
                    break; // dừng
                }
            }
            if (outOfRange) continue; // ngoài phạm vi thì bỏ file

            // Kiểm tra trùng lặp với file đã nhận diện trước đó
            boolean hasDuplicate = false; // cờ trùng
            for (int qNo : qNos) { // duyệt số câu
                if (validFiles.containsKey(qNo)) { // câu đã có file khác
                    String existing = validFiles.get(qNo); // file đã có
                    issues.add(new BulkAudioIssue(filename, qNos, "ERROR", // báo lỗi trùng
                            "Trùng số câu " + qNo + ": file '" + filename + "' bị trùng câu hỏi với file '" + existing + "'.")); // kèm 2 tên file
                    hasDuplicate = true; // đánh dấu
                    break; // dừng
                }
            }
            if (hasDuplicate) continue; // trùng thì bỏ file

            for (int qNo : qNos) { // duyệt số câu
                validFiles.put(qNo, filename); // ghi file cho câu
            }

            String qLabel = qNos.size() == 1 // nhãn câu
                    ? ("Câu " + qNos.get(0)) // 1 câu
                    : ("Câu " + qNos.stream().map(String::valueOf).collect(Collectors.joining(", "))); // nhiều câu
            matches.add(new BulkAudioMatch(filename, qNos, qLabel, size, formatBytes(size))); // thêm vào danh sách khớp
        }

        // Tự động mở rộng cho các bài nghe dùng chung (cặp câu như 21-22, 23-24...) nếu đặt tên đại diện câu đầu và các câu sau chưa có file
        for (BulkAudioMatch match : new ArrayList<>(matches)) { // duyệt bản sao danh sách khớp
            if (match.questionNos().size() == 1) { // file chỉ cho 1 câu
                int singleNo = match.questionNos().get(0); // số câu
                QuestionTypeDef type = QuestionTypeCatalog.resolve(source.getTrack(), Skill.LISTENING, singleNo).orElse(null); // dạng của câu
                if (type != null) { // có dạng
                    List<Integer> block = type.blockOf(singleNo); // khối chứa câu
                    if (block != null && block.size() > 1 && block.get(0) == singleNo) { // câu là đầu khối nhiều câu
                        boolean othersFree = true; // các câu còn lại chưa có file
                        for (int other : block) { // duyệt khối
                            if (other != singleNo && validFiles.containsKey(other)) { // câu khác đã có file
                                othersFree = false; // không mở rộng
                                break; // dừng
                            }
                        }
                        if (othersFree) { // được mở rộng
                            for (int other : block) { // duyệt khối
                                validFiles.put(other, match.filename()); // gán file cho cả khối
                            }
                            String newLabel = "Câu " + block.stream().map(String::valueOf).collect(Collectors.joining(", ")); // nhãn mới
                            matches.remove(match); // bỏ dòng cũ
                            matches.add(new BulkAudioMatch(match.filename(), block, newLabel, match.sizeBytes(), match.sizeFormatted())); // thêm dòng mới cho cả khối
                        }
                    }
                }
            }
        }

        List<Integer> missingQuestions = new ArrayList<>(); // các câu chưa có file
        for (int i = 1; i <= maxListening; i++) { // duyệt câu Nghe
            if (!validFiles.containsKey(i)) { // chưa có file
                missingQuestions.add(i); // thêm
            }
        }

        if (!missingQuestions.isEmpty()) { // có câu thiếu
            String missingListStr = missingQuestions.stream().map(n -> "Câu " + n).collect(Collectors.joining(", ")); // chuỗi liệt kê
            issues.add(new BulkAudioIssue(null, null, "WARNING", // cảnh báo
                    "Đề thi còn " + missingQuestions.size() + " câu chưa có audio: " + missingListStr + ".")); // kèm số câu thiếu
        }

        int errorCount = (int) issues.stream().filter(i -> "ERROR".equals(i.severity())).count(); // số lỗi
        boolean ok = errorCount == 0 && missingQuestions.isEmpty(); // ok khi không lỗi và đủ file

        String token = UUID.randomUUID().toString(); // token ngẫu nhiên
        tempAudioBatches.put(token, new TempBulkAudioEntry(token, tempDir, originalName, sourceId, source.getTrack(), validFiles, LocalDateTime.now())); // lưu mục tạm vào bộ nhớ

        return new BulkAudioPreCheckReport( // trả báo cáo
                ok, // ok
                token, // token
                originalName, // tên zip
                source.getTrack().getLabel(), // cấp thi
                maxListening, // số câu cần
                validFiles.size(), // số file hợp lệ
                missingQuestions.size(), // số câu thiếu
                errorCount, // số lỗi
                missingQuestions, // câu thiếu
                matches, // file khớp
                issues // vấn đề
        );
    }

    // ===== XÁC NHẬN NHẬP ZIP ÂM THANH =====
    // Gọi từ ContentExamController khi CM bấm xác nhận trên báo cáo của preCheckBulkAudio()
    @Transactional // giao dịch DB
    public BulkAudioConfirmResult confirmBulkAudio(Long sourceId, String token, Actor actor) throws IOException { // token = mã do preCheckBulkAudio() trả
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        TempBulkAudioEntry entry = tempAudioBatches.remove(token); // lấy và xoá mục tạm
        if (entry == null) { // không có
            throw new ExamDomainException("Phiên tải audio đã hết hạn hoặc không tồn tại. Vui lòng chọn lại file .zip."); // báo hết hạn
        }
        Path tempDir = entry.tempDir(); // thư mục tạm
        Map<Integer, String> validFiles = entry.validFiles(); // số câu -> file
        if (validFiles.isEmpty()) { // không có file hợp lệ
            deleteDirectoryRecursively(tempDir); // xoá thư mục tạm
            throw new ExamDomainException("Không có file audio hợp lệ nào để nạp."); // báo lỗi
        }

        try { // luôn xoá thư mục tạm ở finally
            int storedCount = 0; // số file đã lưu
            for (Map.Entry<Integer, String> e : validFiles.entrySet()) { // duyệt file hợp lệ
                String filename = e.getValue(); // tên file
                Path filePath = tempDir.resolve(filename); // đường dẫn tạm
                if (!Files.exists(filePath)) continue; // không còn file thì bỏ
                long size = Files.size(filePath); // dung lượng
                try (InputStream in = Files.newInputStream(filePath)) { // mở file
                    Path p = storage.storeMedia(sourceId, filename, in); // lưu vào thư mục media của nguồn đề
                    MediaAsset asset = media.findBySourceIdAndFilename(sourceId, filename).orElseGet(MediaAsset::new); // bản ghi media cũ cùng tên hoặc tạo mới
                    asset.setSource(source); // nguồn đề
                    asset.setFilename(filename); // tên file
                    asset.setKind(MediaKind.AUDIO); // loại âm thanh
                    asset.setSizeBytes(size); // dung lượng
                    asset.setStoragePath(storage.toStored(p)); // đường dẫn lưu
                    media.save(asset); // INSERT/UPDATE MediaAsset
                    storedCount++; // tăng đếm
                }
            }

            Optional<ImportJob> jobOpt = latestJob(sourceId); // lần nhập gần nhất
            ImportJob job = jobOpt.orElseGet(() -> startManual(sourceId, actor)); // chưa có thì tạo bản nhập tay trống (startManual)
            ParsedWorkbook wb = workbookOf(job); // bản nháp

            // Cập nhật vào manualCards
            for (Map.Entry<Integer, String> e : validFiles.entrySet()) { // duyệt câu -> file
                int qNo = e.getKey(); // số câu
                String filename = e.getValue(); // tên file
                boolean cardFound = false; // cờ tìm thấy thẻ
                for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt thẻ
                    if (card.asks.stream().anyMatch(a -> a.no != null && a.no == qNo)) { // thẻ có câu này
                        card.audioFile = filename; // gắn file nghe
                        cardFound = true; // đánh dấu
                        break; // dừng
                    }
                }
                if (!cardFound) { // chưa có thẻ
                    QuestionTypeDef type = QuestionTypeCatalog.resolve(source.getTrack(), Skill.LISTENING, qNo).orElse(null); // dạng của câu
                    List<Integer> block = type != null ? type.blockOf(qNo) : List.of(qNo); // khối chứa câu
                    int headNo = (block != null && !block.isEmpty()) ? block.get(0) : qNo; // câu đầu khối

                    ParsedWorkbook.ManualCard blockCard = null; // thẻ chứa câu khác trong khối
                    for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt thẻ
                        if (card.asks.stream().anyMatch(a -> a.no != null && block.contains(a.no))) { // thẻ có câu thuộc khối
                            blockCard = card; // lấy thẻ
                            break; // dừng
                        }
                    }

                    if (blockCard != null) { // có thẻ của khối
                        blockCard.audioFile = filename; // gắn file nghe
                        if (blockCard.asks.stream().noneMatch(a -> a.no != null && a.no == qNo)) { // thẻ chưa có câu này
                            ParsedWorkbook.ManualAsk ask = new ParsedWorkbook.ManualAsk(); // tạo câu
                            ask.no = qNo; // số câu
                            blockCard.asks.add(ask); // thêm vào thẻ
                        }
                    } else { // chưa có thẻ nào
                        String typeCode = type != null ? type.code() : ("I-N" + headNo); // mã dạng
                        String tplCode = QuestionTemplateCatalog.templateCode(typeCode); // mã template
                        if (tplCode == null) { // không có template
                            List<QuestionTemplate> moldList = templateRepo.findByTrackAndSkillOrderByCodeAsc(source.getTrack(), Skill.LISTENING); // lấy template đầu của cấp + Nghe
                            if (!moldList.isEmpty()) tplCode = moldList.get(0).getCode(); // dùng template đó
                        }
                        ParsedWorkbook.ManualCard card = new ParsedWorkbook.ManualCard(); // thẻ mới
                        card.id = "card-listening-" + headNo; // id thẻ
                        card.templateCode = tplCode; // template
                        card.typeCode = typeCode; // mã dạng
                        card.audioFile = filename; // file nghe
                        ParsedWorkbook.ManualAsk ask = new ParsedWorkbook.ManualAsk(); // câu mới
                        ask.no = qNo; // số câu
                        card.asks.add(ask); // thêm câu
                        wb.manualCards.add(card); // thêm thẻ
                    }
                }

                // Đồng bộ vào wb.questions
                Optional<ParsedWorkbook.QuestionRow> qRow = wb.questions.stream() // dòng câu trong bản nháp
                        .filter(q -> q.skill == Skill.LISTENING && q.no != null && q.no == qNo) // câu Nghe cùng số
                        .findFirst(); // lấy đầu
                if (qRow.isPresent()) { // có dòng
                    qRow.get().audioFile = filename; // gắn file nghe
                } else { // trường hợp còn lại
                    ParsedWorkbook.QuestionRow newQ = new ParsedWorkbook.QuestionRow(); // tạo dòng mới
                    newQ.skill = Skill.LISTENING; // kỹ năng Nghe
                    newQ.no = qNo; // số câu
                    newQ.audioFile = filename; // file nghe
                    newQ.typeCode = QuestionTypeCatalog.resolve(source.getTrack(), Skill.LISTENING, qNo).map(QuestionTypeDef::code).orElse(null); // mã dạng
                    wb.questions.add(newQ); // thêm vào bản nháp
                }
            }

            // Sắp xếp thứ tự các card
            List<QuestionTypeCatalog.Section> sections = QuestionTypeCatalog.sections(source.getTrack()); // phần thi chuẩn
            wb.manualCards.sort(Comparator.comparingInt((ParsedWorkbook.ManualCard c) -> { // sắp thẻ
                if (c.asks.isEmpty() || c.asks.get(0).no == null) return 999; // thẻ trống xếp cuối
                int firstNo = c.asks.get(0).no; // số câu đầu
                for (int i = 0; i < sections.size(); i++) { // duyệt phần thi
                    if (sections.get(i).contains(firstNo)) { // thuộc phần thứ i
                        return i * 1000 + firstNo; // thứ tự
                    }
                }
                return firstNo; // không thuộc phần nào
            }));
            wb.questions.sort(Comparator.comparingInt(q -> (q.no == null ? 0 : q.no))); // sắp câu theo số câu

            job.setFilePath(MANUAL_PATH); // đánh dấu job nhập trên web
            storeDraft(job, wb); // lưu bản nháp
            runValidation(job); // kiểm tra lỗi

            log(actor, "BULK_UPLOAD_AUDIO", "Upload thành công " + storedCount + " file audio .mp3 từ file " // ghi audit log
                    + entry.originalFilename() + " cho kỹ năng Nghe nguồn đề #" + sourceId, // kèm tên zip
                    "/content/sources/" + sourceId + "?skill=LISTENING#paper"); // link

            String redirectUrl = "/content/sources/" + sourceId + "?skill=LISTENING#paper"; // link quay về
            return new BulkAudioConfirmResult(storedCount, validFiles.size(), // trả kết quả
                    "Đã tải lên và gán thành công " + validFiles.size() + " file audio vào các câu kỹ năng Nghe.", // thông báo
                    redirectUrl);
        } finally { // luôn chạy
            deleteDirectoryRecursively(tempDir); // xoá thư mục tạm
        }
    }

    // ===== HUỶ ZIP ÂM THANH TẠM =====
    // Gọi từ ContentExamController (nút Huỷ)
    public void cancelBulkAudio(String token) {
        TempBulkAudioEntry entry = tempAudioBatches.remove(token); // lấy và xoá mục tạm
        if (entry != null) { // có mục
            deleteDirectoryRecursively(entry.tempDir()); // xoá thư mục tạm
        }
    }

    // ===== TẢI FILE ÂM THANH / ẢNH (KHO DÙNG CHUNG CỦA NGUỒN ĐỀ) =====
    // Gọi từ ContentExamController (tab tệp đính kèm)
    @Transactional // giao dịch DB
    public MediaUploadReport uploadMedia(Long sourceId, List<MultipartFile> files, Actor actor) throws IOException { // files = các file mp3 / ảnh / zip
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        int stored = 0; // số file đã lưu
        List<String> rejected = new ArrayList<>(); // file bị từ chối kèm lý do
        for (MultipartFile f : files == null ? List.<MultipartFile>of() : files) { // duyệt từng file
            if (f == null || f.isEmpty()) continue; // bỏ file rỗng
            String name = MediaStorageService.baseName(f.getOriginalFilename()); // tên file an toàn
            if ("zip".equals(MediaStorageService.extension(name))) { // file zip
                if (f.getSize() > MediaStorageService.MAX_ZIP_BYTES) { // quá 300 MB
                    rejected.add(name + ": file zip tối đa 300 MB"); // từ chối
                    continue; // bỏ qua
                }
                stored += unzip(source, f, rejected); // giải nén và lưu từng file qua unzip()
            } else { // trường hợp còn lại
                try (InputStream in = f.getInputStream()) { // file đơn
                    if (storeOne(source, name, f.getSize(), in, rejected)) stored++; // lưu qua storeOne()
                }
            }
        }
        jobs.findFirstBySourceIdOrderByIdDesc(sourceId) // lần nhập gần nhất
                .filter(j -> j.getStatus() != ImportJobStatus.SUPERSEDED && j.getStatus() != ImportJobStatus.ACTIVATED) // chưa bị thay thế / chưa kích hoạt
                .ifPresent(job -> { // cập nhật bản nháp
                    ParsedWorkbook wb = workbookOf(job); // bản nháp
                    autoMatchAudioFromMediaAssets(source, wb); // tự gắn file nghe vừa tải
                    syncManualCards(source, wb, null); // dựng lại thẻ
                    storeDraft(job, wb); // lưu bản nháp
                    jobs.save(job); // UPDATE job
                    runValidation(job); // kiểm tra lại lỗi
                });
        log(actor, "UPLOAD_EXAM_MEDIA", "Tải " + stored + " file âm thanh/ảnh cho nguồn đề #" + sourceId // ghi audit log
                + (rejected.isEmpty() ? "" : ", từ chối " + rejected.size() + " file"), // kèm số file từ chối
                "/content/sources/" + sourceId + "#media"); // link
        return new MediaUploadReport(stored, rejected); // trả báo cáo
    }

    // ===== TẢI ẢNH CHO 1 CÂU (THẺ NHẬP TAY) =====
    // Gọi từ ContentExamController (ô ảnh trong thẻ / dán ảnh)
    // Tên riêng cho mỗi lần tải: hai câu dùng ảnh cùng tên gốc không ghi đè ảnh của nhau.
    @Transactional // giao dịch DB
    public String uploadQuestionImage(Long sourceId, MultipartFile file, Actor actor) throws IOException { // trả tên file đã lưu
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        if (file == null || file.isEmpty()) throw new ExamDomainException("Chưa chọn ảnh."); // chưa chọn ảnh
        if (!MediaStorageService.isImage(file.getOriginalFilename())) // không phải ảnh
            throw new ExamDomainException("Chỉ nhận ảnh PNG, JPG, JPEG, WEBP hoặc GIF."); // báo lỗi
        String filename = "question-" + UUID.randomUUID() + "." + MediaStorageService.extension(file.getOriginalFilename()); // tên file ngẫu nhiên "question-<uuid>.<đuôi>"
        List<String> rejected = new ArrayList<>(); // lý do từ chối
        try (InputStream in = file.getInputStream()) { // mở file
            if (!storeOne(source, filename, file.getSize(), in, rejected)) // lưu qua storeOne()
                throw new ExamDomainException(String.join("; ", rejected)); // lỗi thì báo lý do
        }
        return filename; // trả tên file để gắn vào thẻ
    }

    // ===== TẢI ẢNH / ÂM THANH KHI SỬA CÂU TRONG NGÂN HÀNG =====
    // Gọi từ ContentExamController (màn sửa câu trong ngân hàng)
    // Upload ảnh hoặc audio cho câu hỏi trong Ngân hàng câu hỏi.
    // Khác với uploadQuestionImage, method này cho phép cả nguồn đề đã ACTIVE.
    @Transactional // giao dịch DB
    public String uploadMediaForBankEdit(Long sourceId, MultipartFile file, Actor actor, boolean isImage) throws IOException { // isImage = true ảnh / false âm thanh
        requireContent(actor); // chỉ Content Manager
        ExamSource source = getSource(sourceId); // KHÔNG dùng draftSource — cho phép ACTIVE
        if (file == null || file.isEmpty()) // chưa chọn file
            throw new ExamDomainException("Chưa chọn file."); // báo lỗi
        if (isImage) { // ảnh
            if (!MediaStorageService.isImage(file.getOriginalFilename())) // không phải ảnh
                throw new ExamDomainException("Chỉ nhận ảnh PNG, JPG, JPEG, WEBP hoặc GIF."); // báo lỗi
        } else { // âm thanh
            if (!MediaStorageService.isAudio(file.getOriginalFilename())) // không phải mp3
                throw new ExamDomainException("Chỉ nhận file audio MP3."); // báo lỗi
        }
        String ext = MediaStorageService.extension(file.getOriginalFilename()); // đuôi file
        String prefix = isImage ? "question-" : "audio-"; // tiền tố tên
        String filename = prefix + UUID.randomUUID() + "." + ext; // tên file ngẫu nhiên
        List<String> rejected = new ArrayList<>(); // lý do từ chối
        try (InputStream in = file.getInputStream()) { // mở file
            if (!storeOne(source, filename, file.getSize(), in, rejected)) // lưu qua storeOne()
                throw new ExamDomainException(String.join("; ", rejected)); // lỗi thì báo
        }
        return filename; // trả tên file
    }

    // ===== Hàm phụ: GIẢI NÉN ZIP VÀ LƯU TỪNG FILE =====
    // Gọi từ uploadMedia()
    private int unzip(ExamSource source, MultipartFile zip, List<String> rejected) throws IOException {
        int stored = 0; // số file đã lưu
        try (ZipInputStream zin = new ZipInputStream(zip.getInputStream())) { // mở zip
            ZipEntry e; // mục trong zip
            while ((e = zin.getNextEntry()) != null) { // duyệt mục
                if (e.isDirectory()) continue; // bỏ thư mục
                String name = MediaStorageService.baseName(e.getName()); // tên file
                if (name.isEmpty() || name.startsWith(".") || e.getName().startsWith("__MACOSX")) continue; // bỏ file ẩn / rác macOS
                Path tmp = storage.createTempFile("ht-zip-", ".bin"); // file tạm
                try { // luôn xoá file tạm
                    long size = Files.copy(zin, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING); // chép ra file tạm, lấy dung lượng
                    try (InputStream in = Files.newInputStream(tmp)) { // mở file tạm
                        if (storeOne(source, name, size, in, rejected)) stored++; // lưu qua storeOne()
                    }
                } finally { // luôn chạy
                    Files.deleteIfExists(tmp); // xoá file tạm
                }
            }
        }
        return stored; // trả số file đã lưu
    }

    // ===== Hàm phụ: LƯU 1 FILE MEDIA =====
    // Gọi từ uploadMedia(), unzip(), uploadQuestionImage(), uploadMediaForBankEdit()
    private boolean storeOne(ExamSource source, String name, long size, InputStream in, List<String> rejected) throws IOException { // trả true nếu lưu được, false thì ghi lý do vào rejected
        MediaKind kind; // loại media
        if (MediaStorageService.isAudio(name)) { // file âm thanh
            if (size > MediaStorageService.MAX_AUDIO_BYTES) { // quá 15 MB
                rejected.add(name + ": mỗi file mp3 tối đa 15 MB"); // từ chối
                return false; // không lưu
            }
            kind = MediaKind.AUDIO; // loại âm thanh
        } else if (MediaStorageService.isImage(name)) { // file ảnh
            if (size > MediaStorageService.MAX_IMAGE_BYTES) { // quá 5 MB
                rejected.add(name + ": mỗi file ảnh tối đa 5 MB"); // từ chối
                return false; // không lưu
            }
            kind = MediaKind.IMAGE; // loại ảnh
            // Kiểm tra nội dung thật của ảnh (không tin đuôi file / Content-Type trình duyệt gửi): MediaStorageService.hasImageSignature()
            java.io.BufferedInputStream buffered = new java.io.BufferedInputStream(in); // bọc stream để đọc thử phần đầu rồi quay lại
            buffered.mark(16); // đánh dấu vị trí đầu file
            byte[] head = buffered.readNBytes(12); // đọc 12 byte đầu
            buffered.reset(); // quay lại đầu file để lưu đủ nội dung
            if (!MediaStorageService.hasImageSignature(head)) { // nếu !MediaStorageService.hasImageSignature(head)
                rejected.add(name + ": nội dung không phải ảnh PNG, JPG, WEBP hoặc GIF hợp lệ"); // gọi rejected.add()
                return false; // trả false
            }
            in = buffered; // lưu tiếp bằng stream đã bọc
        } else { // loại khác
            rejected.add(name + ": chỉ nhận .mp3, ảnh (.png/.jpg/.webp) hoặc .zip"); // từ chối
            return false; // không lưu
        }
        Path p = storage.storeMedia(source.getId(), name, in); // ghi file vào thư mục media của nguồn đề (MediaStorageService.storeMedia)
        MediaAsset asset = media.findBySourceIdAndFilename(source.getId(), name).orElseGet(MediaAsset::new); // bản ghi cũ cùng tên hoặc tạo mới
        asset.setSource(source); // nguồn đề
        asset.setFilename(name); // tên file
        asset.setKind(kind); // loại
        asset.setSizeBytes(size); // dung lượng
        asset.setStoragePath(storage.toStored(p)); // đường dẫn lưu
        media.save(asset); // INSERT/UPDATE MediaAsset
        return true; // đã lưu
    }

    // ===== XOÁ 1 FILE MEDIA =====
    // Gọi từ ContentExamController
    @Transactional // giao dịch DB
    public void deleteMedia(Long sourceId, Long mediaId, Actor actor) {
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        MediaAsset a = media.findById(mediaId).filter(m -> m.getSource().getId().equals(sourceId)) // file phải thuộc nguồn đề
                .orElseThrow(() -> new ExamDomainException("Không tìm thấy file.")); // không có thì lỗi
        String filename = a.getFilename(); // tên file
        media.delete(a); // DELETE MediaAsset
        storage.deleteStoredSafe(a.getStoragePath()); // xoá file trên ổ đĩa
        if (filename != null) { // có tên file
            try { // thử xoá thêm theo tên
                Files.deleteIfExists(storage.resolveMedia(sourceId, filename)); // xoá
            } catch (Exception ignored) {} // lỗi thì bỏ qua
            unlinkMediaFromCards(sourceId, filename); // gỡ file khỏi các thẻ / câu qua unlinkMediaFromCards()
        }
        jobs.findFirstBySourceIdOrderByIdDesc(sourceId) // lần nhập gần nhất
                .filter(j -> j.getStatus() != ImportJobStatus.SUPERSEDED && j.getStatus() != ImportJobStatus.ACTIVATED) // chưa bị thay thế / kích hoạt
                .ifPresent(job -> { // cập nhật bản nháp
                    ParsedWorkbook wb = workbookOf(job); // bản nháp
                    autoMatchAudioFromMediaAssets(source, wb); // tự gắn file nghe
                    syncManualCards(source, wb, null); // dựng lại thẻ
                    storeDraft(job, wb); // lưu bản nháp
                    jobs.save(job); // UPDATE job
                    runValidation(job); // kiểm tra lại
                });
        log(actor, "DELETE_MEDIA", "Xoá file " + filename + " của nguồn đề #" + sourceId, "/content/sources/" + sourceId + "#tools"); // ghi audit log
    }

    // ===== XOÁ NHIỀU FILE MEDIA =====
    // Gọi từ ContentExamController
    @Transactional // giao dịch DB
    public int deleteMediaBatch(Long sourceId, List<Long> mediaIds, Actor actor) {
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        if (mediaIds == null || mediaIds.isEmpty()) return 0; // không chọn file nào
        List<MediaAsset> assets = media.findAllById(mediaIds).stream() // các file đã chọn
                .filter(m -> m.getSource().getId().equals(sourceId)) // chỉ file của nguồn đề này
                .toList(); // danh sách
        for (MediaAsset a : assets) { // duyệt file
            String filename = a.getFilename(); // tên file
            media.delete(a); // DELETE MediaAsset
            storage.deleteStoredSafe(a.getStoragePath()); // xoá file trên ổ đĩa
            if (filename != null) { // có tên file
                try { // thử xoá theo tên
                    Files.deleteIfExists(storage.resolveMedia(sourceId, filename)); // xoá
                } catch (Exception ignored) {} // lỗi thì bỏ qua
                unlinkMediaFromCards(sourceId, filename); // gỡ khỏi thẻ / câu
            }
        }
        jobs.findFirstBySourceIdOrderByIdDesc(sourceId) // lần nhập gần nhất
                .filter(j -> j.getStatus() != ImportJobStatus.SUPERSEDED && j.getStatus() != ImportJobStatus.ACTIVATED) // chưa bị thay thế / kích hoạt
                .ifPresent(job -> { // cập nhật bản nháp
                    ParsedWorkbook wb = workbookOf(job); // bản nháp
                    autoMatchAudioFromMediaAssets(source, wb); // tự gắn file nghe
                    syncManualCards(source, wb, null); // dựng lại thẻ
                    storeDraft(job, wb); // lưu bản nháp
                    jobs.save(job); // UPDATE job
                    runValidation(job); // kiểm tra lại
                });
        log(actor, "DELETE_MEDIA_BATCH", "Xoá " + assets.size() + " file đính kèm nguồn đề #" + sourceId, "/content/sources/" + sourceId + "#tools"); // ghi audit log
        return assets.size(); // trả số file đã xoá
    }

    // ===== XOÁ TOÀN BỘ MEDIA CỦA NGUỒN ĐỀ =====
    // Gọi từ ContentExamController
    @Transactional // giao dịch DB
    public int deleteAllMedia(Long sourceId, Actor actor) {
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        List<MediaAsset> all = media.findBySourceIdOrderByFilenameAsc(sourceId); // mọi file
        int count = all.size(); // số file
        for (MediaAsset a : all) { // duyệt
            unlinkMediaFromCards(sourceId, a.getFilename()); // gỡ khỏi thẻ / câu
            media.delete(a); // DELETE MediaAsset
            storage.deleteStoredSafe(a.getStoragePath()); // xoá file
        }
        storage.deleteMediaFolder(sourceId); // xoá cả thư mục media
        jobs.findFirstBySourceIdOrderByIdDesc(sourceId) // lần nhập gần nhất
                .filter(j -> j.getStatus() != ImportJobStatus.SUPERSEDED && j.getStatus() != ImportJobStatus.ACTIVATED) // chưa bị thay thế / kích hoạt
                .ifPresent(job -> { // cập nhật bản nháp
                    ParsedWorkbook wb = workbookOf(job); // bản nháp
                    autoMatchAudioFromMediaAssets(source, wb); // tự gắn file nghe
                    syncManualCards(source, wb, null); // dựng lại thẻ
                    storeDraft(job, wb); // lưu bản nháp
                    jobs.save(job); // UPDATE job
                    runValidation(job); // kiểm tra lại
                });
        log(actor, "DELETE_ALL_MEDIA", "Xoá toàn bộ " + count + " file đính kèm nguồn đề #" + sourceId, "/content/sources/" + sourceId + "#tools"); // ghi audit log
        return count; // trả số file
    }

    // ===== Hàm phụ: XOÁ MEDIA THEO TÊN =====
    // Gọi từ clearCardAudio()
    @Transactional // giao dịch DB
    public void deleteMediaByName(Long sourceId, String filename) {
        if (filename == null || filename.isBlank()) return; // không có tên
        Optional<MediaAsset> assetOpt = findMedia(sourceId, filename); // tìm file qua findMedia()
        if (assetOpt.isPresent()) { // có
            MediaAsset a = assetOpt.get(); // bản ghi
            if (a.getId() != null) { // là bản ghi trong DB
                media.delete(a); // DELETE
            }
            storage.deleteStoredSafe(a.getStoragePath()); // xoá file trên ổ đĩa
        }
        try { // thử xoá theo tên
            Files.deleteIfExists(storage.resolveMedia(sourceId, filename)); // xoá
        } catch (Exception ignored) {} // lỗi thì bỏ qua
    }

    // ===== GỠ FILE KHỎI THẺ / CÂU TRONG BẢN NHÁP =====
    // Gọi từ deleteMedia(), deleteMediaBatch(), deleteAllMedia()
    public void unlinkMediaFromCards(Long sourceId, String filename) {
        if (filename == null || filename.isBlank()) return; // không có tên
        latestJob(sourceId).ifPresent(job -> { // lần nhập gần nhất
            try { // lỗi thì bỏ qua
                ParsedWorkbook wb = workbookOf(job); // bản nháp
                boolean changed = false; // cờ có thay đổi
                for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt thẻ
                    if (filename.equalsIgnoreCase(card.audioFile)) { // thẻ dùng file nghe này
                        card.audioFile = null; // gỡ
                        changed = true; // đánh dấu
                    }
                    if (filename.equalsIgnoreCase(card.imageFile)) { // thẻ dùng ảnh này
                        card.imageFile = null; // gỡ
                        changed = true; // đánh dấu
                    }
                    for (ParsedWorkbook.ManualAsk ask : card.asks) { // duyệt câu của thẻ
                        if (filename.equalsIgnoreCase(ask.chart)) { // câu dùng ảnh này
                            ask.chart = null; // gỡ
                            changed = true; // đánh dấu
                        }
                    }
                }
                for (ParsedWorkbook.QuestionRow q : wb.questions) { // duyệt câu trắc nghiệm
                    if (filename.equalsIgnoreCase(q.audioFile)) { // dùng file nghe này
                        q.audioFile = null; // gỡ
                        changed = true; // đánh dấu
                    }
                    if (filename.equalsIgnoreCase(q.imageFile)) { // dùng ảnh này
                        q.imageFile = null; // gỡ
                        changed = true; // đánh dấu
                    }
                }
                for (ParsedWorkbook.WritingRow w : wb.writings) { // duyệt câu Viết
                    if (filename.equalsIgnoreCase(w.chartJson)) { // dùng ảnh biểu đồ này
                        w.chartJson = null; // gỡ
                        changed = true; // đánh dấu
                    }
                }
                if (changed) { // có thay đổi
                    storeDraft(job, wb); // lưu bản nháp
                    jobs.save(job); // UPDATE job
                }
            } catch (Exception ignored) {} // lỗi thì bỏ qua
        });
    }

    // ===== GỠ FILE NGHE KHỎI 1 THẺ =====
    // Gọi từ ContentExamController (nút xoá audio trên thẻ)
    @Transactional // giao dịch DB
    public boolean clearCardAudio(Long sourceId, String cardId, String filename, Actor actor) { // cardId = thẻ, filename = file nghe; trả true nếu file đã bị xoá hẳn
        requireContent(actor); // chỉ Content Manager
        draftSource(sourceId); // nguồn đề còn Nháp
        ImportJob job = manualJob(sourceId); // lần nhập trên web (manualJob)
        ParsedWorkbook wb = workbookOf(job); // bản nháp
        boolean changed = false; // cờ thay đổi
        if (cardId != null && !cardId.isBlank()) { // có id thẻ
            for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt thẻ
                if (cardId.equals(card.id)) { // đúng thẻ
                    card.audioFile = null; // gỡ file nghe
                    changed = true; // đánh dấu
                }
            }
        }
        if (filename != null && !filename.isBlank()) { // có tên file
            for (ParsedWorkbook.QuestionRow q : wb.questions) { // duyệt câu trắc nghiệm
                if (filename.equalsIgnoreCase(q.audioFile)) { // dùng file này
                    q.audioFile = null; // gỡ
                    changed = true; // đánh dấu
                }
            }
        }
        boolean deletedMedia = false; // cờ đã xoá media
        if (filename != null && !filename.isBlank()) { // có tên file
            boolean stillUsed = wb.manualCards.stream() // còn thẻ nào dùng file không
                    .anyMatch(c -> filename.equalsIgnoreCase(c.audioFile)); // so tên
            if (!stillUsed) { // không còn dùng
                deleteMediaByName(sourceId, filename); // xoá file qua deleteMediaByName()
                deletedMedia = true; // đánh dấu
            }
        }
        if (changed) { // có thay đổi
            storeDraft(job, wb); // lưu bản nháp
            jobs.save(job); // UPDATE job
            runValidation(job); // kiểm tra lại
        }
        return deletedMedia; // trả kết quả
    }

    // ------------------------------------------------------------------ Bước 3: kiểm tra lỗi

    // ===== BƯỚC 3: KIỂM TRA LẠI LỖI =====
    // Gọi từ ContentExamController (nút "Kiểm tra lại")
    @Transactional // giao dịch DB
    public ImportJob revalidate(Long sourceId, Actor actor) {
        requireContent(actor); // chỉ Content Manager
        draftSource(sourceId); // nguồn đề còn Nháp
        ImportJob job = latestJob(sourceId).orElseThrow(() -> new ExamDomainException("Chưa tải file Excel.")); // lần nhập gần nhất, chưa có thì báo lỗi
        runValidation(job); // chạy lại kiểm tra qua runValidation()
        return job; // trả job
    }

    // Hàm phụ: đọc lại file Excel đã lưu của job (job nhập trên web thì trả bản rỗng). Gọi từ workbookOf()
    private ParsedWorkbook parseJobFile(ImportJob job) {
        if (MANUAL_PATH.equals(job.getFilePath())) return new ParsedWorkbook(); // job nhập trên web không có file
        try (InputStream in = Files.newInputStream(storage.resolveStored(job.getFilePath()))) { // mở file đã lưu
            return ExamWorkbookParser.parse(in, job.getSource().getTrack()); // đọc qua ExamWorkbookParser.parse()
        } catch (IOException e) { // không mở được file
            ParsedWorkbook wb = new ParsedWorkbook(); // bản rỗng
            wb.issues.add(ImportIssue.error("FILE", null, null, null, "Không mở được file đã tải, hãy tải lại.")); // kèm lỗi
            return wb; // trả
        }
    }

    // ===== Hàm phụ: LẤY BẢN NHÁP CỦA JOB =====
    // Gọi khắp class (mọi thao tác đọc/sửa bản nháp)
    // Bản đang sửa trên web. Lần đầu lấy từ Excel (nếu có), các lần sau giữ phần đã sửa.
    private ParsedWorkbook workbookOf(ImportJob job) {
        if (job.getDraftJson() != null && !job.getDraftJson().isBlank()) { // đã có bản nháp JSON
            try { // thử đọc
                return DRAFT_JSON.readValue(job.getDraftJson(), ParsedWorkbook.class); // JSON -> ParsedWorkbook
            } catch (Exception e) { // JSON hỏng
                throw new ExamDomainException("Không đọc được bản đề đã lưu. Tải lại file Excel để lấy lại nội dung, chưa ghi đè."); // báo lỗi, không ghi đè
            }
        }
        ParsedWorkbook wb = parseJobFile(job); // chưa có: đọc từ file Excel
        List<ImportIssue> kept = new ArrayList<>(wb.issues); // giữ lỗi đọc file
        storeDraft(job, wb); // lưu thành bản nháp (storeDraft xoá issues)
        wb.issues.addAll(kept); // trả lại lỗi đọc file
        return wb; // trả bản nháp
    }

    // Hàm phụ: lưu bản nháp ParsedWorkbook thành JSON vào ImportJob.draftJson
    private void storeDraft(ImportJob job, ParsedWorkbook wb) {
        wb.issues.clear(); // không lưu danh sách lỗi
        try { // thử ghi
            job.setDraftJson(DRAFT_JSON.writeValueAsString(wb)); // ParsedWorkbook -> JSON
        } catch (Exception e) { // lỗi ghi
            throw new ExamDomainException("Không lưu được bản nháp."); // báo lỗi
        }
    }

    // Hàm phụ: tên file media (chữ thường) -> dung lượng. Dùng cho ExamImportValidator.Context
    private Map<String, Long> mediaSizes(Long sourceId) {
        return media.findBySourceIdOrderByFilenameAsc(sourceId).stream() // các file của nguồn đề
                .collect(Collectors.toMap(m -> ExamImportValidator.key(m.getFilename()), MediaAsset::getSizeBytes, (a, b) -> a)); // khoá qua ExamImportValidator.key()
    }

    // Hàm phụ: tra hash nội dung câu đã có trong ngân hàng (ở nguồn đề khác)
    private Map<String, String> existingHashLookup(Long sourceId, Set<String> hashes) {
        return questions.findByContentHashIn(hashes).stream() // SELECT câu theo danh sách hash
                .filter(q -> q.getSource() == null || !q.getSource().getId().equals(sourceId)) // bỏ câu thuộc chính nguồn đề này
                .collect(Collectors.toMap(Question::getContentHash, Question::getCode, (a, b) -> a)); // hash -> mã câu
    }

    // Hàm phụ: chạy ExamImportValidator cho job nhập Excel. Gọi từ runValidation()
    private ExamImportValidator.Result validate(ExamSource source, ParsedWorkbook wb) {
        ExamImportValidator.Context ctx = new ExamImportValidator.Context(source.getTrack(), source.isFullExam(), // dựng Context: cấp thi, đề đầy đủ
                source.isAssessment(), mediaSizes(source.getId()), hashes -> existingHashLookup(source.getId(), hashes)); // cờ đánh giá, media, hàm tra hash
        return ExamImportValidator.validate(wb, ctx); // chạy kiểm tra
    }

    // ===== JOB CÓ PHẢI NHẬP TRÊN WEB (THẺ) KHÔNG =====
    // Gọi từ runValidation(), currentIssues(), cards() và trang nguồn đề
    public boolean isManual(ImportJob job) {
        if (job == null) return false; // không có job
        if (MANUAL_PATH.equals(job.getFilePath())) return true; // filePath = "manual"
        try { // thử đọc bản nháp
            ParsedWorkbook wb = workbookOf(job); // bản nháp
            return wb != null && !wb.manualCards.isEmpty(); // có thẻ nhập tay
        } catch (Exception e) { // lỗi đọc
            return false; // coi như không
        }
    }

    // ===== CHẠY KIỂM TRA VÀ LƯU KẾT QUẢ VÀO JOB =====
    // Gọi sau mọi thao tác sửa (upload, saveCard, deleteCard, media...)
    void runValidation(ImportJob job) {
        ParsedWorkbook wb = workbookOf(job); // bản nháp
        if (isManual(job)) { // job nhập trên web
            applyManualResult(job, wb, validateManual(job.getSource(), wb)); // kiểm tra theo thẻ (validateManual) rồi lưu (applyManualResult)
            return; // dừng
        }
        ExamImportValidator.Result r = validate(job.getSource(), wb); // job Excel: chạy ExamImportValidator
        job.setMcqRows(wb.questions.size()); // số câu trắc nghiệm
        job.setWritingRows(wb.writings.size()); // số câu Viết
        job.setErrorCount((int) r.errorCount()); // số lỗi
        job.setWarningCount((int) r.warningCount()); // số cảnh báo
        try { // thử ghi danh sách lỗi
            job.setIssuesJson(JSON.writeValueAsString(r.issues())); // lưu JSON
        } catch (Exception e) { // lỗi ghi
            job.setIssuesJson("[]"); // rỗng
        }
        job.setStatus(r.errorCount() > 0 ? ImportJobStatus.HAS_ERRORS : ImportJobStatus.VALID); // trạng thái: có lỗi / hợp lệ
        job.setValidatedAt(LocalDateTime.now()); // thời điểm kiểm tra
        jobs.save(job); // UPDATE ImportJob
    }

    // ===== ĐỌC DANH SÁCH LỖI ĐÃ LƯU CỦA JOB =====
    public List<ImportIssue> issues(ImportJob job) {
        if (job == null || job.getIssuesJson() == null) return List.of(); // không có
        try { // thử đọc
            return JSON.readValue(job.getIssuesJson(), new TypeReference<List<ImportIssue>>() { // JSON -> List<ImportIssue>
            });
        } catch (Exception e) { // lỗi đọc
            return List.of(); // rỗng
        }
    }

    // ===== LỖI HIỆN TẠI CỦA JOB (KHÔNG LƯU) =====
    // Gọi từ cards() và trang nguồn đề
    // Validate manual drafts for display without persisting or changing their lifecycle.
    public List<ImportIssue> currentIssues(ImportJob job) {
        if (job != null && isManual(job)) { // job nhập trên web
            return validateManual(getSource(job.getSource().getId()), workbookOf(job)); // kiểm tra trực tiếp theo thẻ
        }
        return issues(job); // job Excel: dùng lỗi đã lưu
    }

    // ===== RECORD PaperForm: FORM SỬA 1 CÂU TRÊN TỜ ĐỀ (luồng cũ) =====
    public record PaperForm(boolean writing, Skill skill, int no, String prompt, // là câu Viết, kỹ năng, số câu, đề
                            String opt1, String opt2, String opt3, String opt4, String answer, // 4 phương án, đáp án
                            String explanation, String audio, String script, String passage, String image, // giải thích, file nghe, lời thoại, đoạn văn, ảnh
                            String keys1, String keys2, String chart, String modelAnswer, String rubric) { // đáp án ㉠/㉡, biểu đồ, bài mẫu, tiêu chí
    }

    // ===== RECORD PaperSlot: 1 Ô CÂU TRÊN TỜ ĐỀ =====
    public record PaperSlot(String key, Skill skill, int no, String typeCode, String typeName, boolean writing, // khoá, kỹ năng, số câu, dạng, tên dạng, là câu Viết
                            boolean filled, String prompt, String opt1, String opt2, String opt3, String opt4, // đã nhập, đề, 4 phương án
                            String answer, String explanation, String audio, String script, String passage, String image, // đáp án, giải thích, file nghe, lời thoại, đoạn văn, ảnh
                            String keys1, String keys2, String chart, String modelAnswer, String rubric, // đáp án ㉠/㉡, biểu đồ, bài mẫu, tiêu chí
                            List<String> problems) { // các vấn đề còn thiếu
    }

    // ===== BẮT ĐẦU NHẬP ĐỀ TRÊN WEB =====
    // Gọi từ ContentExamController và confirmBulkAudio()
    // Tạo bản đề trống để nhập từng câu trên web, không cần Excel.
    @Transactional // giao dịch DB
    public ImportJob startManual(Long sourceId, Actor actor) {
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        Optional<ImportJob> current = latestJob(sourceId); // lần nhập gần nhất
        if (current.isPresent() && current.get().getStatus() != ImportJobStatus.SUPERSEDED // còn dùng được
                && current.get().getStatus() != ImportJobStatus.ACTIVATED) { // (chưa bị thay thế / kích hoạt)
            return current.get(); // trả lại job đó
        }
        ImportJob job = new ImportJob(); // job mới
        job.setSource(source); // nguồn đề
        job.setFileName("Nhập trên web"); // tên hiển thị
        job.setFilePath(MANUAL_PATH); // đánh dấu nhập trên web
        job.setCreatedBy(actor.name()); // người tạo
        ParsedWorkbook blank = new ParsedWorkbook(); // bản nháp trống
        blank.hasWritingSheet = source.getTrack() == Track.TOPIK_II; // TOPIK II có phần Viết
        storeDraft(job, blank); // lưu bản nháp
        jobs.save(job); // INSERT ImportJob
        runValidation(job); // kiểm tra
        log(actor, "MANUAL_EXAM_DRAFT", "Tạo bản nhập tay cho nguồn đề #" + sourceId, "/content/sources/" + sourceId); // ghi audit log
        return job; // trả job
    }

    // ===== RECORD CardForm: FORM LƯU 1 THẺ (1 BÀI) =====
    // Mỗi List là giá trị của từng câu trong bài (cùng chỉ số)
    public record CardForm(String cardId, String templateCode, String audio, String image, String passage, String script, // id thẻ, mã template, file nghe, ảnh, đoạn văn, lời thoại
                           String scriptVi, List<String> prompt, List<String> opt1, List<String> opt2, List<String> opt3, // lời thoại tiếng Việt, đề, phương án 1..3
                           List<String> opt4, List<String> answer, List<String> explanation, List<String> keys1, // phương án 4, đáp án, giải thích, đáp án ㉠
                           List<String> keys2, List<String> modelAnswer, List<String> rubric, List<String> chart, // đáp án ㉡, bài mẫu, tiêu chí, biểu đồ
                           List<String> opt1Img, List<String> opt2Img, List<String> opt3Img, List<String> opt4Img, // ảnh của từng phương án
                           String typeCode, List<Integer> qno) { // mã dạng, số câu trên lưới
        public CardForm(String cardId, String templateCode, String audio, String image, String passage, String script, // constructor phụ không có ảnh phương án
                        String scriptVi, List<String> prompt, List<String> opt1, List<String> opt2, List<String> opt3, // lời thoại Việt, đề, phương án
                        List<String> opt4, List<String> answer, List<String> explanation, List<String> keys1, // phương án 4, đáp án, giải thích, ㉠
                        List<String> keys2, List<String> modelAnswer, List<String> rubric, List<String> chart, // ㉡, bài mẫu, tiêu chí, biểu đồ
                        String typeCode, List<Integer> qno) { // mã dạng, số câu
            this(cardId, templateCode, audio, image, passage, script, scriptVi, prompt, opt1, opt2, opt3, opt4, // gọi constructor chính
                    answer, explanation, keys1, keys2, modelAnswer, rubric, chart, null, null, null, null, typeCode, qno); // ảnh phương án = null
        }
    }

    // ===== RECORD AskView: 1 CÂU TRONG THẺ (HIỂN THỊ) =====
    public record AskView(String prompt, String opt1, String opt2, String opt3, String opt4, String answer, // đề, 4 phương án, đáp án
                          String explanation, String keys1, String keys2, String modelAnswer, String rubric, String chart, // giải thích, ㉠, ㉡, bài mẫu, tiêu chí, biểu đồ
                          String opt1Img, String opt2Img, String opt3Img, String opt4Img, // ảnh phương án
                          Integer no) { // số câu
        public static AskView blank() { // câu trống mặc định
            return new AskView("", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", null); // mọi ô rỗng
        }

        public AskView withNo(Integer no) { // bản sao với số câu khác
            return new AskView(prompt, opt1, opt2, opt3, opt4, answer, explanation, keys1, keys2, modelAnswer, rubric, chart, opt1Img, opt2Img, opt3Img, opt4Img, no); // giữ nguyên các ô khác
        }
    }

    // ===== RECORD CardView: 1 THẺ (HIỂN THỊ TRÊN TỜ ĐỀ) =====
    public record CardView(String id, String templateCode, String templateName, String skillLabel, int askCount, // id, mã template, tên template, kỹ năng, số câu
                           boolean ready, String audio, String image, String passage, String script, String scriptVi, // đã đủ dữ liệu, file nghe, ảnh, đoạn văn, lời thoại
                           List<AskView> asks, List<String> problems, String typeCode, String skillName, // các câu, vấn đề, mã dạng, tên kỹ năng
                           List<Integer> nos) { // các số câu
    }

    // ===== LƯU 1 THẺ (BÀI) =====
    // Gọi từ ContentExamController (nút Lưu trong form thẻ)
    // Lưu một bài theo khuôn. Thay đúng bài đang sửa, không đụng các bài khác.
    // Ô trống được ghi đè, vì đây là form của cả bài chứ không phải một ô Excel.
    @Transactional // giao dịch DB
    public String saveCard(Long sourceId, CardForm form, Actor actor) { // form = dữ liệu thẻ; trả id thẻ
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        ImportJob job = manualJob(sourceId); // job nhập trên web (manualJob)
        String typeCode = emptyToNull(form.typeCode()); // mã dạng
        String templateCode = emptyToNull(form.templateCode()); // mã template
        if (templateCode == null && typeCode != null) templateCode = QuestionTemplateCatalog.templateCode(typeCode); // chưa có template thì suy từ dạng
        if (templateCode == null) throw new ExamDomainException("Chọn dạng câu trước khi lưu."); // vẫn không có -> lỗi
        final String moldCode = templateCode; // biến final cho lambda
        QuestionTemplate template = templateRepo.findByCode(moldCode) // tra template
                .orElseThrow(() -> new ExamDomainException("Không có dạng câu " + moldCode + ".")); // không có -> lỗi
        if (template.getTrack() != source.getTrack()) { // template khác cấp thi
            throw new ExamDomainException("Khuôn " + templateCode + " không thuộc " + source.getTrack().getLabel() + "."); // báo lỗi
        }
        if (template.getStatus() != TemplateStatus.ACTIVE) { // template không ACTIVE
            throw new ExamDomainException("Khuôn " + templateCode + " đang không dùng."); // báo lỗi
        }
        int count = askCount(form); // số câu trong form (askCount)
        QuestionTypeDef chosen = typeCode == null ? null : QuestionTypeCatalog.byCode(typeCode).orElse(null); // dạng được chọn
        List<Integer> numbers = form.qno() == null ? List.of() : form.qno().stream().filter(Objects::nonNull).toList(); // các số câu trên lưới
        if (chosen != null) { // có chọn dạng
            if (chosen.track() != source.getTrack() || chosen.skill() != template.getSkill()) { // dạng khác cấp / kỹ năng
                throw new ExamDomainException("Dạng " + chosen.code() + " không thuộc phần đang nhập."); // báo lỗi
            }
            if (numbers.size() != count) throw new ExamDomainException("Mỗi câu cần một ô số trên lưới."); // số ô phải bằng số câu
            List<Integer> block = chosen.blockOf(numbers.get(0)); // khối chuẩn của câu đầu
            if (block.isEmpty() || !new HashSet<>(block).equals(new HashSet<>(numbers))) { // các ô chọn phải đúng khối
                throw new ExamDomainException(chosen.isGrouped() // báo lỗi
                        ? "Câu dùng chung phải chọn đủ các ô " + block + "." // dạng nhóm: chọn đủ khối
                        : "Ô " + numbers.get(0) + " không thuộc dạng " + chosen.code() + "."); // dạng 1 câu: ô không thuộc dạng
            }
        } else if (count < template.getChildMin() || count > template.getChildMax()) { // không chọn dạng: số câu ngoài giới hạn template
            throw new ExamDomainException(template.getChildMax() == 1 // báo lỗi
                    ? "Dạng này là một câu. Hãy chọn một ô trên lưới." // template 1 câu
                    : "Dạng " + template.getCode() + " nhập " + template.childLabel() + "."); // template nhiều câu
        } else if (!numbers.isEmpty() && (numbers.size() != count || new HashSet<>(numbers).size() != numbers.size())) { // số ô không khớp hoặc trùng
            throw new ExamDomainException("Mỗi câu cần một ô số riêng."); // báo lỗi
        } else if (!numbers.isEmpty()) { // có ô số
            QuestionTypeCatalog.section(source.getTrack(), template.getSkill()).ifPresent(section -> { // lấy phần thi của kỹ năng
                if (numbers.stream().anyMatch(n -> !section.contains(n))) { // có ô ngoài phần thi
                    throw new ExamDomainException("Ô số không thuộc phần " + template.getSkill().getLabel() + "."); // báo lỗi
                }
            });
        }
        ParsedWorkbook wb = workbookOf(job); // bản nháp
        ParsedWorkbook.ManualCard card; // thẻ cần lưu
        String cardId = emptyToNull(form.cardId()); // id thẻ (null = thẻ mới)
        if (cardId != null) { // sửa thẻ cũ
            card = wb.manualCards.stream().filter(c -> cardId.equals(c.id)).findFirst() // tìm thẻ
                    .orElseThrow(() -> new ExamDomainException("Không còn bài này trên tờ đề.")); // không còn -> lỗi
        } else {
            card = new ParsedWorkbook.ManualCard(); // thẻ mới
            card.id = nextCardId(wb); // id mới (nextCardId)
            wb.manualCards.add(card); // thêm vào bản nháp
        }
        if (!numbers.isEmpty()) { // có ô số
            Set<Integer> incoming = new HashSet<>(numbers); // tập ô số mới
            for (ParsedWorkbook.ManualCard other : wb.manualCards) { // duyệt các thẻ khác
                if (other.id != null && other.id.equals(card.id)) continue; // bỏ chính thẻ này
                QuestionTemplate otherTemplate = blank(other.templateCode) ? null : templateRepo.findByCode(other.templateCode).orElse(null); // template thẻ kia
                if (otherTemplate == null || otherTemplate.getSkill() != template.getSkill()) continue; // khác kỹ năng thì bỏ
                for (ParsedWorkbook.ManualAsk otherAsk : other.asks) { // duyệt câu thẻ kia
                    if (otherAsk.no != null && incoming.contains(otherAsk.no)) { // trùng ô số
                        throw new ExamDomainException("Câu " + otherAsk.no + " đã có nội dung. Bấm ô đó để sửa."); // báo lỗi đã có nội dung
                    }
                }
            }
        }
        String oldAudio = card.audioFile; // file nghe cũ
        card.templateCode = template.getCode(); // mã template
        card.typeCode = chosen == null ? null : chosen.code(); // mã dạng
        card.audioFile = emptyToNull(form.audio()); // file nghe mới
        if (oldAudio != null && !oldAudio.equalsIgnoreCase(card.audioFile)) { // đổi file nghe
            boolean stillUsed = wb.manualCards.stream() // file cũ còn thẻ khác dùng không
                    .anyMatch(c -> c != card && oldAudio.equalsIgnoreCase(c.audioFile)); // so tên
            if (!stillUsed) { // không còn ai dùng
                deleteMediaByName(sourceId, oldAudio); // xoá file cũ
                for (ParsedWorkbook.QuestionRow q : wb.questions) { // duyệt câu trắc nghiệm
                    if (oldAudio.equalsIgnoreCase(q.audioFile)) { // dùng file cũ
                        q.audioFile = null; // gỡ
                    }
                }
            }
        }
        card.imageFile = emptyToNull(form.image()); // ảnh chung
        card.passageKo = emptyToNull(form.passage()); // đoạn văn
        card.scriptKo = emptyToNull(form.script()); // lời thoại
        card.scriptVi = emptyToNull(form.scriptVi()); // lời thoại tiếng Việt
        card.asks.clear(); // xoá câu cũ của thẻ
        for (int i = 0; i < count; i++) { // duyệt từng câu trong form
            ParsedWorkbook.ManualAsk ask = new ParsedWorkbook.ManualAsk(); // câu mới
            ask.promptKo = emptyToNull(at(form.prompt(), i)); // đề
            ask.options = new String[]{ // 4 phương án
                    nz(emptyToNull(at(form.opt1(), i))), nz(emptyToNull(at(form.opt2(), i))), // phương án 1, 2
                    nz(emptyToNull(at(form.opt3(), i))), nz(emptyToNull(at(form.opt4(), i))) // phương án 3, 4
            };
            String answer = emptyToNull(at(form.answer(), i)); // đáp án
            ask.answerRaw = answer; // đáp án gốc
            ask.answer = parseChoice(answer); // đáp án số 1..4 (parseChoice)
            ask.explanationVi = emptyToNull(at(form.explanation(), i)); // giải thích
            ask.keys1 = emptyToNull(at(form.keys1(), i)); // đáp án ㉠
            ask.keys2 = emptyToNull(at(form.keys2(), i)); // đáp án ㉡
            ask.modelAnswer = emptyToNull(at(form.modelAnswer(), i)); // bài mẫu
            ask.rubricNote = emptyToNull(at(form.rubric(), i)); // tiêu chí
            ask.chart = emptyToNull(at(form.chart(), i)); // biểu đồ / ảnh câu
            if (ask.optImgs == null) ask.optImgs = new String[4]; // mảng ảnh phương án
            ask.optImgs[0] = emptyToNull(at(form.opt1Img(), i)); // ảnh phương án 1
            ask.optImgs[1] = emptyToNull(at(form.opt2Img(), i)); // ảnh phương án 2
            ask.optImgs[2] = emptyToNull(at(form.opt3Img(), i)); // ảnh phương án 3
            ask.optImgs[3] = emptyToNull(at(form.opt4Img(), i)); // ảnh phương án 4
            ask.no = form.qno() == null || i >= form.qno().size() ? null : form.qno().get(i); // số câu trên lưới
            card.asks.add(ask); // thêm vào thẻ
        }
        if (card.asks.size() == 1) { // thẻ 1 câu
            String c = card.asks.get(0).chart != null ? card.asks.get(0).chart.trim() : null; // ảnh của câu
            if (c != null && !c.startsWith("[")) { // là tên file ảnh
                card.imageFile = c; // dùng làm ảnh thẻ
            } else { // trường hợp còn lại
                card.imageFile = null; // không có ảnh
            }
        } else { // thẻ nhiều câu
            String firstAskImg = card.asks.stream() // ảnh đầu tiên trong các câu
                    .map(a -> a.chart != null ? a.chart.trim() : null) // lấy ảnh
                    .filter(c -> !blank(c) && !c.startsWith("[")) // là tên file
                    .findFirst().orElse(null); // đầu tiên
            if (firstAskImg != null && (blank(card.imageFile) || card.imageFile.startsWith("["))) { // thẻ chưa có ảnh
                card.imageFile = firstAskImg; // dùng ảnh câu
            } else if (card.imageFile != null && card.imageFile.startsWith("[")) { // ảnh thẻ là JSON biểu đồ
                card.imageFile = null; // bỏ
            }
        }
        // Đồng bộ ngược lại vào wb.questions và wb.writings để các luồng khác (validate, activate, re-import) có đầy đủ ảnh và audio
        for (ParsedWorkbook.ManualAsk ask : card.asks) { // duyệt câu của thẻ
            if (ask.no != null) { // có số câu
                String img = !blank(ask.chart) ? ask.chart : card.imageFile; // ảnh câu hoặc ảnh thẻ
                for (ParsedWorkbook.QuestionRow q : wb.questions) { // duyệt câu trắc nghiệm
                    if (q.skill == template.getSkill() && Objects.equals(q.no, ask.no)) { // cùng kỹ năng + số câu
                        if (!blank(img) && !img.trim().startsWith("[")) { // là tên file ảnh
                            q.imageFile = img.trim(); // gắn ảnh
                        } else { // trường hợp còn lại
                            q.imageFile = null; // bỏ ảnh
                        }
                        if (card.audioFile != null) { // thẻ có file nghe
                            q.audioFile = card.audioFile; // gắn file nghe
                        }
                    }
                }
                for (ParsedWorkbook.WritingRow w : wb.writings) { // duyệt câu Viết
                    if (Objects.equals(w.no, ask.no)) { // cùng số câu
                        if (!blank(img)) { // có ảnh
                            w.chartJson = img.trim(); // gắn ảnh biểu đồ
                        } else { // trường hợp còn lại
                            w.chartJson = null; // bỏ
                        }
                    }
                }
            }
        }
        storeDraft(job, wb); // lưu bản nháp
        jobs.save(job); // UPDATE job
        runValidation(job); // kiểm tra
        log(actor, "EDIT_EXAM_DRAFT", "Lưu bài " + card.id + " khuôn " + template.getCode() + " của nguồn đề #" + sourceId, // ghi audit log
                "/content/sources/" + sourceId + "?skill=" + template.getSkill().name() + "&card=" + card.id + "#paper"); // link
        return card.id; // trả id thẻ
    }

    // ===== XOÁ 1 THẺ =====
    // Gọi từ ContentExamController
    @Transactional // giao dịch DB
    public void deleteCard(Long sourceId, String cardId, Actor actor) {
        requireContent(actor); // chỉ Content Manager
        draftSource(sourceId); // nguồn đề còn Nháp
        ImportJob job = manualJob(sourceId); // job nhập trên web
        ParsedWorkbook wb = workbookOf(job); // bản nháp
        boolean removed = wb.manualCards.removeIf(c -> cardId != null && cardId.equals(c.id)); // xoá thẻ theo id
        if (!removed) throw new ExamDomainException("Không còn bài này trên tờ đề."); // không có -> lỗi
        storeDraft(job, wb); // lưu bản nháp
        jobs.save(job); // UPDATE job
        runValidation(job); // kiểm tra
        log(actor, "EDIT_EXAM_DRAFT", "Xóa bài " + cardId + " của nguồn đề #" + sourceId, "/content/sources/" + sourceId + "#paper"); // ghi audit log
    }

    // ===== DANH SÁCH THẺ ĐỂ HIỂN THỊ TỜ ĐỀ =====
    // Gọi từ ContentExamController (trang /content/sources/{id})
    public List<CardView> cards(Long sourceId) {
        Optional<ImportJob> job = latestJob(sourceId); // lần nhập gần nhất
        if (job.isEmpty() || !isManual(job.get())) return List.of(); // không phải nhập trên web thì rỗng
        ParsedWorkbook wb = workbookOf(job.get()); // bản nháp
        List<ImportIssue> found = currentIssues(job.get()); // lỗi hiện tại
        List<CardView> out = new ArrayList<>(); // kết quả
        int index = 0; // số thứ tự thẻ
        for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt thẻ
            index++; // tăng
            int at = index; // biến final cho lambda
            QuestionTemplate template = blank(card.templateCode) ? null : templateRepo.findByCode(card.templateCode).orElse(null); // template của thẻ
            List<String> problems = found.stream() // lỗi của thẻ này
                    .filter(i -> i.isError() && "CARD".equals(i.sheet()) && Objects.equals(i.no(), at)) // lỗi nhóm CARD đúng số thứ tự thẻ
                    .map(ImportIssue::message) // lấy thông điệp
                    .toList(); // danh sách
            List<AskView> asks = new ArrayList<>(); // các câu hiển thị
            for (ParsedWorkbook.ManualAsk ask : card.asks) asks.add(toView(ask)); // chuyển từng câu qua toView()
            List<Integer> nos = card.asks.stream().map(a -> a.no).filter(Objects::nonNull).toList(); // các số câu
            out.add(new CardView(card.id, nz(card.templateCode), // dựng CardView
                    template == null ? "Chưa chọn dạng" : template.getName(), // tên template
                    template == null ? "" : template.getSkill().getLabel(), // nhãn kỹ năng
                    card.asks.size(), problems.isEmpty() && !card.asks.isEmpty(), // số câu, đã đủ dữ liệu chưa
                    nz(card.audioFile), nz(card.imageFile), nz(card.passageKo), nz(card.scriptKo), nz(card.scriptVi), // file nghe, ảnh, đoạn văn, lời thoại
                    asks, problems, nz(card.typeCode), // câu, lỗi, mã dạng
                    template == null ? "" : template.getSkill().name(), nos)); // tên kỹ năng, số câu
        }
        return out; // trả cho controller -> template trang nguồn đề
    }

    // Hàm phụ: job nhập trên web của nguồn đề (job Excel thì báo lỗi). Gọi từ clearCardAudio, saveCard, deleteCard
    private ImportJob manualJob(Long sourceId) {
        ImportJob job = latestJob(sourceId).orElseThrow(() -> new ExamDomainException("Chưa có tờ đề. Hãy mở trang nhập.")); // lần nhập gần nhất
        if (!isManual(job)) { // không phải nhập trên web
            throw new ExamDomainException("Bộ đề này đang theo file Excel. Tờ nhập tay không ghi đè file đó."); // báo lỗi
        }
        return job; // trả job
    }

    // ===== Hàm phụ: KIỂM TRA CÁC THẺ NHẬP TAY =====
    // Gọi từ runValidation(), currentIssues()
    private List<ImportIssue> validateManual(ExamSource source, ParsedWorkbook wb) {
        List<ImportIssue> issues = new ArrayList<>(); // danh sách lỗi
        if (wb.manualCards.isEmpty()) { // chưa có thẻ nào
            issues.add(ImportIssue.error("CARD", null, null, null, "Chưa có câu nào. Chọn dạng câu, rồi bấm số câu trên lưới.")); // báo lỗi
            return issues; // dừng
        }
        Map<String, Long> sizes = media.findBySourceIdOrderByFilenameAsc(source.getId()).stream() // tên file media -> dung lượng
                .collect(Collectors.toMap(m -> ExamImportValidator.key(m.getFilename()), MediaAsset::getSizeBytes, (a, b) -> a)); // khoá chuẩn hoá
        int index = 0; // số thứ tự thẻ
        for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt thẻ
            index++; // tăng
            QuestionTemplate template = blank(card.templateCode) ? null : templateRepo.findByCode(card.templateCode).orElse(null); // template của thẻ
            String skill = template == null ? null : template.getSkill().name(); // tên kỹ năng
            if (template == null || template.getTrack() != source.getTrack()) { // chưa có template hoặc khác cấp thi
                issues.add(ImportIssue.error("CARD", index, skill, index, // báo lỗi
                        "Bài " + index + " chưa chọn khuôn của " + source.getTrack().getLabel() + ".")); // chưa chọn khuôn
                continue; // bỏ qua thẻ
            }
            if (template.getStatus() != TemplateStatus.ACTIVE) { // template không ACTIVE
                issues.add(ImportIssue.error("CARD", index, skill, index, "Khuôn " + template.getCode() + " đang không dùng.")); // báo lỗi
            }
            int cap = template.getChildMax() > 1 ? 8 : 1; // số câu tối đa của thẻ
            if (card.asks.isEmpty()) { // chưa có câu
                issues.add(ImportIssue.error("CARD", index, skill, index, "Bài " + index + " chưa có câu hỏi.")); // báo lỗi
            } else if (card.asks.size() > cap) { // quá số câu
                issues.add(ImportIssue.error("CARD", index, skill, index, "Bài " + index + " tối đa " + cap + " câu.")); // báo lỗi
            } else if (template.getChildMax() > 1 && card.asks.size() < template.getChildMin()) { // ít hơn gợi ý
                issues.add(ImportIssue.warning("CARD", index, skill, index, // cảnh báo
                        "Khuôn gợi ý từ " + template.getChildMin() + " câu. Đang có " + card.asks.size() // kèm số câu
                                + ". Số câu không cố định, vẫn lưu được."));
            }
            if (template.isAudioRequired() && blank(card.audioFile)) { // template bắt buộc file nghe mà thiếu
                issues.add(ImportIssue.error("CARD", index, skill, index, "Bài " + index + " thiếu file nghe dùng chung.")); // báo lỗi
            } else if (!blank(card.audioFile) && !sizes.containsKey(ExamImportValidator.key(card.audioFile))) { // có ghi file nghe nhưng chưa tải
                issues.add(ImportIssue.error("CARD", index, skill, index, "Chưa tải file nghe " + card.audioFile + ".")); // báo lỗi
            }
            if (template.getImageScope() == ResourceScope.GROUP && !blank(card.imageFile) // ảnh dùng chung có ghi nhưng
                    && !sizes.containsKey(ExamImportValidator.key(card.imageFile))) { // chưa tải
                issues.add(ImportIssue.error("CARD", index, skill, index, "Chưa tải ảnh " + card.imageFile + ".")); // báo lỗi
            }
            if (template.getSkill() != Skill.WRITING && template.isPassageRequired() && blank(card.passageKo)) { // bắt buộc đoạn văn mà thiếu

                issues.add(ImportIssue.error("CARD", index, skill, index, "Bài " + index + " thiếu đoạn văn dùng chung.")); // báo lỗi
            }
            if (template.getSkill() == Skill.LISTENING) { // thẻ Nghe
                if (blank(card.scriptKo)) { // thiếu lời thoại Hàn
                    issues.add(ImportIssue.error("CARD", index, skill, index, "Bài " + index + " thiếu lời thoại tiếng Hàn.")); // báo lỗi
                }
                if (blank(card.scriptVi)) { // thiếu bản dịch
                    issues.add(ImportIssue.warning("CARD", index, skill, index, "Bài " + index + " chưa có bản dịch lời thoại.")); // cảnh báo
                }
            }
            int askNo = 0; // số thứ tự câu trong thẻ
            for (ParsedWorkbook.ManualAsk ask : card.asks) { // duyệt câu
                askNo++; // tăng
                String where = "Bài " + index + ", câu " + askNo; // vị trí để báo lỗi
                boolean writing = template.getSkill() == Skill.WRITING; // thẻ Viết
                int writingNo = ask.no != null ? ask.no : officialWritingNo(template); // số câu Viết (51..54)
                boolean choice = template.getOptionCount() != null; // template có phương án
                if (!writing && !choice && template.isPromptRequired() && blank(ask.promptKo)) { // bắt buộc đề mà thiếu
                    issues.add(ImportIssue.error("CARD", index, skill, index, where + " thiếu câu hỏi.").forQuestion(ask.no)); // báo lỗi
                }
                if (!writing && choice) { // câu trắc nghiệm
                    String[] options = ask.options == null ? new String[4] : ask.options; // phương án
                    boolean pictures = template.getImageScope() == ResourceScope.OPTIONS; // template phương án bằng ảnh
                    for (int i = 0; i < 4; i++) { // duyệt 4 phương án
                        String option = i < options.length ? options[i] : null; // phương án chữ
                        if (blank(option) && ask.optImgs != null && !blank(at(ask.optImgs, i))) { // chữ trống mà có ảnh
                            option = at(ask.optImgs, i); // dùng ảnh
                        }
                        if (blank(option)) { // vẫn trống
                            issues.add(ImportIssue.error("CARD", index, skill, index, where + " thiếu phương án " + (i + 1) + ".").forQuestion(ask.no)); // báo lỗi
                        } else if (pictures && !MediaStorageService.isImage(option)) { // phương án phải là ảnh
                            issues.add(ImportIssue.error("CARD", index, skill, index, // báo lỗi
                                    where + " phương án " + (i + 1) + " phải là file ảnh đã tải.").forQuestion(ask.no)); // kèm vị trí
                        } else if (pictures && !sizes.containsKey(ExamImportValidator.key(option))) { // ảnh chưa tải
                            issues.add(ImportIssue.error("CARD", index, skill, index, // báo lỗi
                                    where + " chưa tải ảnh phương án " + option + ".").forQuestion(ask.no)); // kèm tên file
                        }
                    }
                    if (ask.answer == null) { // chưa chọn đáp án
                        issues.add(ImportIssue.error("CARD", index, skill, index, where + " chưa chọn đáp án đúng.").forQuestion(ask.no)); // báo lỗi
                    }
                    if (blank(ask.explanationVi)) { // thiếu giải thích
                        issues.add(ImportIssue.error("CARD", index, skill, index, where + " thiếu giải thích.").forQuestion(ask.no)); // báo lỗi
                    }
                }
                // Form Viết lấy cấu trúc theo số câu, kể cả khi khuôn cũ còn cấu hình ACCEPT_KEYS cho 53/54.
                boolean needsKeys = writing ? writingNo == 51 || writingNo == 52 // câu 51–52 cần đáp án ㉠/㉡
                        : template.getAnswerType() == AnswerType.ACCEPT_KEYS; // hoặc template dạng ACCEPT_KEYS
                if (needsKeys && (blank(ask.keys1) || blank(ask.keys2))) { // thiếu đáp án
                    issues.add(ImportIssue.error("CARD", index, skill, index, where + " thiếu đáp án chấp nhận cho cả hai chỗ trống.").forQuestion(ask.no)); // báo lỗi
                }
                if (template.getSkill() == Skill.WRITING && !blank(ask.chart) // câu Viết có ảnh
                        && !ask.chart.trim().startsWith("[") && !sizes.containsKey(ExamImportValidator.key(ask.chart))) { // là tên file mà chưa tải
                    issues.add(ImportIssue.error("CARD", index, skill, index, where + " chưa tải ảnh " + ask.chart + ".").forQuestion(ask.no)); // báo lỗi
                }
            }
        }
        return issues; // trả danh sách lỗi
    }

    // ===== Hàm phụ: LƯU KẾT QUẢ KIỂM TRA THẺ VÀO JOB =====
    // Gọi từ runValidation()
    private void applyManualResult(ImportJob job, ParsedWorkbook wb, List<ImportIssue> issues) {
        int mcq = 0; // số câu trắc nghiệm
        int writing = 0; // số câu Viết
        for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt thẻ
            QuestionTemplate template = blank(card.templateCode) ? null : templateRepo.findByCode(card.templateCode).orElse(null); // template
            if (template != null && template.getSkill() == Skill.WRITING) writing += card.asks.size(); // thẻ Viết
            else mcq += card.asks.size(); // thẻ trắc nghiệm
        }
        job.setMcqRows(mcq); // lưu số câu trắc nghiệm
        job.setWritingRows(writing); // lưu số câu Viết
        long errors = issues.stream().filter(ImportIssue::isError).count(); // số lỗi
        job.setErrorCount((int) errors); // lưu số lỗi
        job.setWarningCount((int) (issues.size() - errors)); // lưu số cảnh báo
        try { // thử ghi lỗi
            job.setIssuesJson(JSON.writeValueAsString(issues)); // lưu JSON
        } catch (Exception e) { // lỗi ghi
            job.setIssuesJson("[]"); // rỗng
        }
        job.setStatus(errors > 0 ? ImportJobStatus.HAS_ERRORS : ImportJobStatus.VALID); // trạng thái
        job.setValidatedAt(LocalDateTime.now()); // thời điểm kiểm tra
        jobs.save(job); // UPDATE ImportJob
    }

    // Hàm phụ: ManualAsk -> AskView để hiển thị. Gọi từ cards()
    private static AskView toView(ParsedWorkbook.ManualAsk ask) {
        String[] options = ask.options == null ? new String[4] : ask.options; // phương án
        String[] imgs = ask.optImgs == null ? new String[4] : ask.optImgs; // ảnh phương án
        return new AskView(nz(ask.promptKo), nz(at(options, 0)), nz(at(options, 1)), nz(at(options, 2)), nz(at(options, 3)), // đề, 4 phương án
                ask.answer == null ? nz(ask.answerRaw) : String.valueOf(ask.answer), // đáp án
                nz(ask.explanationVi), nz(ask.keys1), nz(ask.keys2), nz(ask.modelAnswer), nz(ask.rubricNote), nz(ask.chart), // giải thích, ㉠, ㉡, bài mẫu, tiêu chí, ảnh
                nz(at(imgs, 0)), nz(at(imgs, 1)), nz(at(imgs, 2)), nz(at(imgs, 3)), // ảnh phương án
                ask.no); // số câu
    }

    // Hàm phụ: số câu trong form thẻ. Gọi từ saveCard()
    private static int askCount(CardForm form) {
        if (form.qno() != null && !form.qno().isEmpty()) { // có danh sách số câu
            return (int) form.qno().stream().filter(java.util.Objects::nonNull).count(); // đếm số câu khác null
        }
        int n = 0; // không có: lấy độ dài lớn nhất của các cột
        n = Math.max(n, len(form.prompt())); // theo đề
        n = Math.max(n, len(form.opt1())); // theo phương án 1
        n = Math.max(n, len(form.answer())); // theo đáp án
        n = Math.max(n, len(form.keys1())); // theo đáp án ㉠
        n = Math.max(n, len(form.modelAnswer())); // theo bài mẫu
        return Math.max(n, 1); // tối thiểu 1
    }

    // Hàm phụ: độ dài list (null = 0)
    private static int len(List<String> values) {
        return values == null ? 0 : values.size(); // kích thước
    }

    // Hàm phụ: phần tử thứ index của list (ngoài phạm vi = null)
    private static String at(List<String> values, int index) {
        if (values == null || index < 0 || index >= values.size()) return null; // ngoài phạm vi
        return values.get(index); // phần tử
    }

    // Hàm phụ: phần tử thứ index của mảng
    private static String at(String[] values, int index) {
        if (values == null || index < 0 || index >= values.length) return null; // ngoài phạm vi
        return values[index]; // phần tử
    }

    // Hàm phụ: sinh id thẻ mới "b<n>". Gọi từ saveCard()
    private static String nextCardId(ParsedWorkbook wb) {
        Set<String> ids = wb.manualCards.stream().map(c -> c.id).collect(Collectors.toSet()); // các id đang có
        int n = wb.manualCards.size() + 1; // bắt đầu từ số thẻ + 1
        while (ids.contains("b" + n)) n++; // tránh trùng
        return "b" + n; // trả id
    }

    // ===== SỬA 1 CÂU TRÊN TỜ ĐỀ (LUỒNG CŨ) =====
    // Gọi từ ContentExamController
    // Sửa một câu bất kỳ trên bản nháp. Có lỗi vẫn lưu được.
    @Transactional // giao dịch DB
    public void savePaper(Long sourceId, PaperForm form, Actor actor) {
        requireContent(actor); // chỉ Content Manager
        ExamSource source = draftSource(sourceId); // nguồn đề còn Nháp
        ImportJob job = latestJob(sourceId).orElseThrow(() -> new ExamDomainException("Chưa có bản đề. Hãy bấm Nhập trên web hoặc tải Excel.")); // lần nhập gần nhất
        ParsedWorkbook wb = workbookOf(job); // bản nháp
        if (form.writing()) { // câu Viết
            upsertWriting(wb, form); // cập nhật qua upsertWriting()
        } else { // trường hợp còn lại
            if (form.skill() == null || form.skill() == Skill.WRITING) { // phải là Nghe hoặc Đọc
                throw new ExamDomainException("Chọn phần Nghe hoặc Đọc."); // báo lỗi
            }
            upsertQuestion(source.getTrack(), wb, form); // cập nhật qua upsertQuestion()
        }
        storeDraft(job, wb); // lưu bản nháp
        jobs.save(job); // UPDATE job
        runValidation(job); // kiểm tra
        log(actor, "EDIT_EXAM_DRAFT", "Sửa " + (form.writing() ? "Viết " : form.skill().getLabel() + " ") + form.no() // ghi audit log
                + " của nguồn đề #" + sourceId, // kèm nguồn đề
                "/content/sources/" + sourceId + "?slot=" + (form.writing() ? "WRITING-" + form.no() : form.skill().name() + "-" + form.no()) + "#paper"); // link
    }

    // ===== TỜ ĐỀ THEO Ô CÂU CHUẨN (LUỒNG CŨ) =====
    // Gọi từ ContentExamController và learnerBais()
    public List<PaperSlot> paper(Long sourceId) {
        ExamSource source = getSource(sourceId); // nguồn đề
        Optional<ImportJob> job = latestJob(sourceId); // lần nhập gần nhất
        if (job.isEmpty()) return List.of(); // chưa có
        ParsedWorkbook wb = workbookOf(job.get()); // bản nháp
        Map<String, List<String>> problems = new HashMap<>(); // "kỹ năng-số câu" -> lỗi
        for (ImportIssue issue : issues(job.get())) { // duyệt lỗi đã lưu
            if (issue.no() == null || issue.skill() == null) continue; // không gắn câu thì bỏ
            if (issue.message() != null && issue.message().startsWith("Không đủ số câu")) continue; // bỏ lỗi "không đủ số câu"
            problems.computeIfAbsent(issue.skill() + "-" + issue.no(), k -> new ArrayList<>()).add(issue.message()); // gom theo ô
        }
        List<PaperSlot> slots = new ArrayList<>(); // các ô
        for (QuestionTypeCatalog.Section section : QuestionTypeCatalog.sections(source.getTrack())) { // duyệt phần thi
            if (section.skill() == Skill.WRITING) { // phần Viết
                for (int no = 51; no <= 54; no++) slots.add(writingSlot(wb, no, problems.get("WRITING-" + no))); // ô 51..54 qua writingSlot()
            } else {
                for (int no = section.firstNo(); no <= section.lastNo(); no++) { // Nghe / Đọc
                    QuestionTypeDef type = QuestionTypeCatalog.resolve(source.getTrack(), section.skill(), no).orElseThrow(); // dạng của câu
                    slots.add(questionSlot(wb, type, no, problems.get(section.skill().name() + "-" + no))); // ô câu qua questionSlot()
                }
            }
        }
        return slots; // trả các ô
    }

    // ===== RECORD LearnerAsk: 1 CÂU TRÊN MÀN XEM TRƯỚC NHƯ HỌC VIÊN =====
    public record LearnerAsk(int no, String prompt, String opt1, String opt2, String opt3, String opt4, // số câu, đề, 4 phương án
                             String answer, String explanation, String image) { // đáp án, giải thích, ảnh
    }

    // ===== RECORD LearnerBai =====
    // Một bài trên màn học viên: hướng dẫn dạng, nguyên liệu chung, rồi các câu của bài.
    public record LearnerBai(String key, Skill skill, String typeCode, String typeName, String instructionKo, // khoá, kỹ năng, mã dạng, tên dạng, hướng dẫn
                             String pointsLine, boolean showGuide, boolean writing, // dòng điểm, có hiện hướng dẫn, là bài Viết
                             String audio, String image, String passage, String script, String scriptVi, // file nghe, ảnh, đoạn văn, lời thoại, bản dịch
                             List<LearnerAsk> asks) { // các câu
    }

    // ===== XEM TRƯỚC ĐỀ NHƯ HỌC VIÊN =====
    // Gọi từ ContentExamController (màn xem trước)
    // Ghép các câu cùng một đoạn nghe hoặc đoạn văn thành một bài. Bỏ bài chưa nhập.
    public List<LearnerBai> learnerBais(Long sourceId) {
        ExamSource source = getSource(sourceId); // nguồn đề
        Optional<ImportJob> job = latestJob(sourceId); // lần nhập gần nhất
        if (job.isPresent()) { // có
            ParsedWorkbook wb = workbookOf(job.get()); // bản nháp
            if (!wb.manualCards.isEmpty()) return baisFromCards(wb); // có thẻ thì dựng từ thẻ (baisFromCards)
        }
        List<PaperSlot> slots = paper(sourceId); // không có thẻ: dựng từ ô câu (paper)
        List<LearnerBai> out = new ArrayList<>(); // kết quả
        String lastType = ""; // dạng của bài trước (để ẩn hướng dẫn lặp)
        Set<String> seen = new HashSet<>(); // các bài đã thêm
        for (PaperSlot slot : slots) { // duyệt ô
            if (slot.writing()) { // câu Viết
                if (!slot.filled() || !seen.add(slot.key())) continue; // chưa nhập hoặc đã thêm thì bỏ
                boolean guide = !slot.typeCode().equals(lastType); // hiện hướng dẫn khi đổi dạng
                lastType = slot.typeCode(); // nhớ dạng
                String explain = joinNonBlank(slot.modelAnswer(), slot.rubric()); // giải thích = bài mẫu + tiêu chí
                out.add(new LearnerBai(slot.key(), Skill.WRITING, slot.typeCode(), slot.typeName(), // thêm bài Viết
                        instructionOf(source.getTrack(), Skill.WRITING, slot.no()), // hướng dẫn dạng
                        "Phần Viết · 4 câu · 100 điểm", guide, true, // dòng điểm
                        "", slot.chart().startsWith("[") ? "" : slot.chart(), slot.passage(), "", "", // ảnh biểu đồ, đoạn văn
                        List.of(new LearnerAsk(slot.no(), slot.prompt(), "", "", "", "", "", explain, slot.chart())))); // 1 câu
                continue; // sang ô kế
            }
            QuestionTypeDef type = QuestionTypeCatalog.resolve(source.getTrack(), slot.skill(), slot.no()).orElse(null); // dạng của câu
            if (type == null) continue; // không có dạng thì bỏ
            List<Integer> block = type.blockOf(slot.no()); // khối câu
            if (block.isEmpty()) block = List.of(slot.no()); // không có khối thì 1 câu
            String key = slot.skill().name() + "-" + block.get(0); // khoá bài
            if (!seen.add(key)) continue; // đã thêm thì bỏ
            List<PaperSlot> members = new ArrayList<>(); // các ô trong khối
            for (int n : block) { // duyệt khối
                slots.stream().filter(s -> s.skill() == slot.skill() && s.no() == n).findFirst().ifPresent(members::add); // tìm ô tương ứng
            }
            String audio = firstText(members, PaperSlot::audio); // file nghe đầu tiên
            String image = firstText(members, PaperSlot::image); // ảnh đầu tiên
            String passage = firstText(members, PaperSlot::passage); // đoạn văn đầu tiên
            String script = firstText(members, PaperSlot::script); // lời thoại đầu tiên
            if (members.stream().noneMatch(PaperSlot::filled) && audio.isEmpty() && passage.isEmpty() && image.isEmpty()) { // khối hoàn toàn trống
                continue; // bỏ
            }
            boolean guide = !type.code().equals(lastType); // hiện hướng dẫn khi đổi dạng
            lastType = type.code(); // nhớ dạng
            int count = QuestionTypeCatalog.section(source.getTrack(), slot.skill()).map(QuestionTypeCatalog.Section::count).orElse(0); // số câu của phần
            String points = "Phần " + slot.skill().getLabel() + " · " + count + " câu · 100 điểm"; // dòng điểm
            List<LearnerAsk> asks = members.stream() // các câu
                    .map(s -> new LearnerAsk(s.no(), s.prompt(), s.opt1(), s.opt2(), s.opt3(), s.opt4(), s.answer(), s.explanation(), s.chart())) // chuyển ô -> LearnerAsk
                    .toList(); // danh sách
            out.add(new LearnerBai(key, slot.skill(), type.code(), type.name(), type.instructionKo(), points, guide, false, // thêm bài
                    audio, image, passage, script, "", asks)); // nguyên liệu chung
        }
        return out; // trả danh sách bài
    }

    // ===== Hàm phụ: DỰNG BÀI XEM TRƯỚC TỪ THẺ =====
    // Gọi từ learnerBais()
    private List<LearnerBai> baisFromCards(ParsedWorkbook wb) {
        List<LearnerBai> out = new ArrayList<>(); // kết quả
        String lastCode = ""; // template của thẻ trước
        int running = 0; // đếm số câu chạy
        for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt thẻ
            QuestionTemplate template = blank(card.templateCode) ? null : templateRepo.findByCode(card.templateCode).orElse(null); // template
            Skill skill = template == null ? Skill.READING : template.getSkill(); // kỹ năng
            boolean writing = skill == Skill.WRITING; // là Viết
            String image = nz(card.imageFile); // ảnh thẻ
            if (card.asks.size() == 1 && !blank(card.asks.get(0).chart)) { // thẻ 1 câu có ảnh riêng
                String chart = card.asks.get(0).chart.trim(); // ảnh câu
                if (!chart.startsWith("[")) { // là tên file
                    image = chart; // dùng ảnh câu
                }
            }
            List<LearnerAsk> asks = new ArrayList<>(); // các câu
            for (ParsedWorkbook.ManualAsk ask : card.asks) { // duyệt câu
                running++; // tăng số câu chạy
                String[] options = ask.options == null ? new String[4] : ask.options; // phương án
                String[] optImgs = ask.optImgs == null ? new String[4] : ask.optImgs; // ảnh phương án
                String opt1 = !blank(at(options, 0)) ? at(options, 0) : nz(at(optImgs, 0)); // phương án 1 (chữ hoặc ảnh)
                String opt2 = !blank(at(options, 1)) ? at(options, 1) : nz(at(optImgs, 1)); // phương án 2
                String opt3 = !blank(at(options, 2)) ? at(options, 2) : nz(at(optImgs, 2)); // phương án 3
                String opt4 = !blank(at(options, 3)) ? at(options, 3) : nz(at(optImgs, 3)); // phương án 4
                String answer = ask.answer == null ? nz(ask.answerRaw) : String.valueOf(ask.answer); // đáp án
                String explain = writing // giải thích
                        ? joinNonBlank(ask.explanationVi, joinNonBlank(ask.modelAnswer, ask.rubricNote)) // Viết: giải thích + bài mẫu + tiêu chí
                        : nz(ask.explanationVi); // trắc nghiệm: giải thích
                String askChart = blank(ask.chart) ? "" : ask.chart.trim(); // ảnh câu
                String askImg = !askChart.startsWith("[") && !askChart.isEmpty() ? askChart : image; // ảnh câu hoặc ảnh thẻ
                asks.add(new LearnerAsk(writing && ask.no != null ? ask.no : running, nz(ask.promptKo), opt1, opt2, // thêm câu (Viết dùng số câu thật)
                        opt3, opt4, answer, explain, askImg)); // phương án, đáp án, giải thích, ảnh
            }
            if (asks.isEmpty()) continue; // thẻ trống thì bỏ
            String code = template == null ? nz(card.templateCode) : template.getCode(); // mã template
            boolean guide = !code.equals(lastCode); // hiện hướng dẫn khi đổi template
            lastCode = code; // nhớ template
            String points = "Phần " + skill.getLabel() + " · " + asks.size() + " câu trong bài này"; // dòng điểm
            out.add(new LearnerBai(card.id, skill, code, template == null ? "Bài" : template.getName(), // thêm bài
                    template == null ? "" : template.getDescription(), points, guide, writing, // mô tả template, dòng điểm
                    nz(card.audioFile), image, nz(card.passageKo), nz(card.scriptKo), nz(card.scriptVi), asks)); // nguyên liệu chung
        }
        return out; // trả danh sách
    }

    // Hàm phụ: hướng dẫn tiếng Hàn của dạng theo số câu
    private static String instructionOf(Track track, Skill skill, int no) {
        return QuestionTypeCatalog.resolve(track, skill, no).map(QuestionTypeDef::instructionKo).orElse(""); // tra QuestionTypeCatalog
    }

    // Hàm phụ: giá trị không trống đầu tiên trong các ô
    private static String firstText(List<PaperSlot> members, java.util.function.Function<PaperSlot, String> field) {
        for (PaperSlot slot : members) { // duyệt ô
            if (!blank(field.apply(slot))) return field.apply(slot); // có giá trị thì trả
        }
        return ""; // không có
    }

    // Hàm phụ: nối 2 chuỗi bằng xuống dòng, bỏ chuỗi trống
    private static String joinNonBlank(String a, String b) {
        if (blank(a)) return blank(b) ? "" : b; // a trống
        if (blank(b)) return a; // b trống
        return a + "\n" + b; // nối
    }

    // Hàm phụ: dựng PaperSlot của câu trắc nghiệm. Gọi từ paper()
    private static PaperSlot questionSlot(ParsedWorkbook wb, QuestionTypeDef type, int no, List<String> problems) {
        QuestionRow row = wb.questions.stream() // dòng câu trong bản nháp
                .filter(q -> q.skill == type.skill() && Objects.equals(q.no, no)).findFirst().orElse(null); // đúng kỹ năng + số câu
        String[] opts = row == null || row.options == null ? new String[4] : row.options; // phương án
        boolean filled = row != null; // đã nhập
        return new PaperSlot(type.skill().name() + "-" + no, type.skill(), no, type.code(), type.name(), false, filled, // khoá, kỹ năng, số câu, dạng
                row == null ? "" : nz(row.promptKo), // đề
                nz(opts.length > 0 ? opts[0] : null), nz(opts.length > 1 ? opts[1] : null), // phương án 1, 2
                nz(opts.length > 2 ? opts[2] : null), nz(opts.length > 3 ? opts[3] : null), // phương án 3, 4
                row == null || row.answer == null ? nz(row == null ? null : row.answerRaw) : String.valueOf(row.answer), // đáp án
                row == null ? "" : nz(row.explanationVi), // giải thích
                shared(wb, type, no, r -> r.audioFile), shared(wb, type, no, r -> r.scriptKo), // file nghe, lời thoại dùng chung (shared)
                shared(wb, type, no, r -> r.passageKo), shared(wb, type, no, r -> r.imageFile), // đoạn văn, ảnh dùng chung
                "", "", "", "", "", // các ô Viết rỗng
                problems == null ? List.of() : problems); // lỗi
    }

    // Hàm phụ: dựng PaperSlot của câu Viết. Gọi từ paper()
    private static PaperSlot writingSlot(ParsedWorkbook wb, int no, List<String> problems) {
        WritingRow row = wb.writings.stream().filter(w -> Objects.equals(w.no, no)).findFirst().orElse(null); // dòng Viết
        QuestionTypeDef type = QuestionTypeCatalog.resolve(Track.TOPIK_II, Skill.WRITING, no).orElse(null); // dạng Viết
        boolean filled = row != null; // đã nhập
        return new PaperSlot("WRITING-" + no, Skill.WRITING, no, // khoá, kỹ năng, số câu
                type == null ? "" : type.code(), type == null ? "Viết" : type.name(), true, filled, // dạng, tên dạng
                row == null ? "" : nz(row.promptKo), "", "", "", "", "", // đề, phương án rỗng
                "", "", "", row == null ? "" : nz(row.passageKo), "", // đoạn văn
                row == null ? "" : nz(row.keys1), row == null ? "" : nz(row.keys2), // ㉠, ㉡
                row == null ? "" : nz(row.chartJson), row == null ? "" : nz(row.modelAnswer), // biểu đồ, bài mẫu
                row == null ? "" : nz(row.rubricNote), // tiêu chí
                problems == null ? List.of() : problems); // lỗi
    }

    // Hàm phụ: thêm / sửa câu trắc nghiệm theo PaperForm. Gọi từ savePaper()
    private static void upsertQuestion(Track track, ParsedWorkbook wb, PaperForm form) {
        QuestionRow row = wb.questions.stream() // tìm dòng câu
                .filter(q -> q.skill == form.skill() && Objects.equals(q.no, form.no())).findFirst().orElseGet(() -> { // không có thì tạo
                    QuestionRow created = new QuestionRow(); // dòng mới
                    created.skill = form.skill(); // kỹ năng
                    created.no = form.no(); // số câu
                    created.noRaw = String.valueOf(form.no()); // số câu gốc
                    created.options = new String[4]; // 4 phương án rỗng
                    wb.questions.add(created); // thêm vào bản nháp
                    return created; // trả dòng mới
                });
        row.skill = form.skill(); // kỹ năng
        row.skillRaw = form.skill().name(); // chuỗi kỹ năng
        row.no = form.no(); // số câu
        row.noRaw = String.valueOf(form.no()); // số câu gốc
        row.promptKo = keep(row.promptKo, form.prompt()); // đề (ô trống giữ cũ - keep)
        row.options[0] = keep(row.options[0], form.opt1()); // phương án 1
        row.options[1] = keep(row.options[1], form.opt2()); // phương án 2
        row.options[2] = keep(row.options[2], form.opt3()); // phương án 3
        row.options[3] = keep(row.options[3], form.opt4()); // phương án 4
        String answer = emptyToNull(form.answer()); // đáp án
        if (answer != null) { // có nhập
            row.answerRaw = answer; // đáp án gốc
            row.answer = parseChoice(answer); // đáp án số
        }
        String explanation = emptyToNull(form.explanation()); // giải thích
        if (explanation != null) row.explanationVi = explanation; // có nhập thì ghi
        row.audioFile = keep(row.audioFile, form.audio()); // file nghe
        row.scriptKo = keep(row.scriptKo, form.script()); // lời thoại
        row.passageKo = keep(row.passageKo, form.passage()); // đoạn văn
        row.imageFile = emptyToNull(form.image()); // ảnh
        QuestionTypeCatalog.resolve(track, form.skill(), form.no()).ifPresent(type -> { // dạng của câu
            List<Integer> block = type.blockOf(form.no()); // khối
            if (block.size() > 1 && (row.groupId == null || row.groupId.isBlank())) { // khối nhiều câu chưa có nhóm
                row.groupId = (form.skill() == Skill.LISTENING ? "L" : "R") + block.get(0); // đặt nhóm
            }
        });
    }

    // Hàm phụ: thêm / sửa câu Viết theo PaperForm. Gọi từ savePaper()
    private static void upsertWriting(ParsedWorkbook wb, PaperForm form) {
        WritingRow row = wb.writings.stream().filter(w -> Objects.equals(w.no, form.no())).findFirst().orElseGet(() -> { // tìm hoặc tạo dòng Viết
            WritingRow created = new WritingRow(); // dòng mới
            created.no = form.no(); // số câu
            created.noRaw = String.valueOf(form.no()); // số câu gốc
            wb.writings.add(created); // thêm
            return created; // trả
        });
        row.no = form.no(); // số câu
        row.noRaw = String.valueOf(form.no()); // số câu gốc
        row.promptKo = keep(row.promptKo, form.prompt()); // đề
        row.passageKo = keep(row.passageKo, form.passage()); // đoạn văn
        row.keys1 = keep(row.keys1, form.keys1()); // ㉠
        row.keys2 = keep(row.keys2, form.keys2()); // ㉡
        row.chartJson = emptyToNull(form.chart()); // biểu đồ
        row.modelAnswer = keep(row.modelAnswer, form.modelAnswer()); // bài mẫu
        String rubric = emptyToNull(form.rubric()); // tiêu chí
        if (rubric != null) row.rubricNote = rubric; // có nhập thì ghi
        wb.hasWritingSheet = true; // đánh dấu có phần Viết
    }

    // Hàm phụ: chuỗi trống -> null, còn lại trim
    private static String emptyToNull(String s) {
        if (s == null) return null; // null
        String t = s.trim(); // trim
        return t.isEmpty() ? null : t; // rỗng -> null
    }

    // Hàm phụ: đáp án "1..4" hoặc "A..D" -> số 1..4
    private static Integer parseChoice(String raw) {
        if (raw == null) return null; // null
        String s = raw.trim().toUpperCase(Locale.ROOT); // trim + viết hoa
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2); // bỏ ".0"
        return switch (s) { // đổi
            case "1", "A" -> 1; // 1 / A
            case "2", "B" -> 2; // 2 / B
            case "3", "C" -> 3; // 3 / C
            case "4", "D" -> 4; // 4 / D
            default -> null; // khác -> null
        };
    }

    // Hàm phụ: giữ giá trị cũ nếu ô gửi lên trống
    // Ô trống khi lưu không xóa nội dung đã có từ Excel. Chỉ ghi đè khi người dùng nhập giá trị mới.
    private static String keep(String current, String submitted) {
        String next = emptyToNull(submitted); // giá trị mới
        return next != null ? next : current; // có thì dùng, không thì giữ cũ
    }

    // Hàm phụ: giá trị dùng chung đầu tiên trong khối câu. Gọi từ questionSlot()
    private static String shared(ParsedWorkbook wb, QuestionTypeDef type, int no, java.util.function.Function<QuestionRow, String> field) {
        List<Integer> block = type.blockOf(no); // khối
        if (block.isEmpty()) block = List.of(no); // không có khối thì 1 câu
        for (int n : block) { // duyệt câu trong khối
            for (QuestionRow row : wb.questions) { // duyệt dòng
                if (row.skill == type.skill() && Objects.equals(row.no, n) && !blank(field.apply(row))) { // đúng câu và có giá trị
                    return field.apply(row); // trả
                }
            }
        }
        return ""; // không có
    }

    // Hàm phụ: chuỗi null hoặc toàn khoảng trắng
    private static boolean blank(String s) {
        return s == null || s.isBlank(); // kiểm tra
    }

    // Hàm phụ: null -> ""
    private static String nz(String s) {
        return s == null ? "" : s; // đổi
    }

    // ------------------------------------------------------------------ Bước 4: kích hoạt

    // ===== BƯỚC 4: KÍCH HOẠT NGUỒN ĐỀ (ĐƯA CÂU VÀO NGÂN HÀNG) =====
    // Gọi từ ContentExamController (nút Kích hoạt) và updateSourceStatus()
    @Transactional // giao dịch DB
    public ActivationResult activate(Long sourceId, Actor actor) {
        requireContent(actor); // chỉ Content Manager
        ExamSource source = getSource(sourceId); // nguồn đề
        ImportJob job = latestJob(sourceId).orElseThrow(() -> new ExamDomainException("Chưa có nội dung đề. Hãy nhập trên web hoặc tải Excel.")); // lần nhập gần nhất, chưa có thì lỗi
        if (job.getStatus() == ImportJobStatus.ACTIVATED) { // đã kích hoạt rồi
            throw new ExamDomainException("Nguồn đề đã được đưa vào ngân hàng. Không thể kích hoạt lần nữa."); // báo lỗi
        }
        ParsedWorkbook wb = workbookOf(job); // bản nháp
        if (isManual(job)) { // job nhập trên web (thẻ)
            List<ImportIssue> manualIssues = validateManual(source, wb); // kiểm tra thẻ
            applyManualResult(job, wb, manualIssues); // lưu kết quả kiểm tra
            long manualErrors = manualIssues.stream().filter(ImportIssue::isError).count(); // số lỗi
            if (manualErrors > 0) { // còn lỗi
                throw new ExamDomainException("Còn lỗi, chưa kích hoạt được (" + manualErrors + " lỗi)."); // không cho kích hoạt
            }
            return activateCards(source, job, wb, actor); // kích hoạt theo thẻ qua activateCards()
        }
        ExamImportValidator.Result r = validate(source, wb); // job Excel: chạy validator
        if (r.errorCount() > 0) { // còn lỗi
            runValidation(job); // lưu kết quả kiểm tra
            throw new ExamDomainException("Còn lỗi, chưa kích hoạt được (" + r.errorCount() + " lỗi)."); // không cho kích hoạt
        }

        List<QuestionRow> rows = new ArrayList<>(wb.questions.stream().filter(q -> q.resolvedType != null).toList()); // các câu đã xác định dạng
        List<QuestionTypeCatalog.Section> order = QuestionTypeCatalog.sections(source.getTrack()); // thứ tự phần thi chuẩn
        rows.sort(Comparator.comparingInt((QuestionRow q) -> order.indexOf(QuestionTypeCatalog.section(source.getTrack(), q.skill).orElseThrow())) // sắp theo phần thi
                .thenComparingInt(q -> q.no)); // rồi theo số câu

        Map<String, QuestionGroup> blockGroups = new HashMap<>(); // khoá khối -> nhóm câu đã tạo
        List<Question> created = new ArrayList<>(); // câu đã tạo
        for (QuestionRow row : rows) { // duyệt câu
            QuestionTypeDef type = QuestionTypeCatalog.byCode(row.resolvedType).orElseThrow(); // dạng của câu
            List<Integer> block = type.blockOf(row.no); // khối chứa câu
            String blockKey; // khoá khối
            if (block != null && !block.isEmpty()) { // có khối chuẩn
                blockKey = row.skill + "#" + block.get(0); // khoá theo câu đầu khối
            } else if (!blank(row.groupId)) { // có group_id
                blockKey = row.skill + "#G#" + row.groupId.trim(); // khoá theo group_id
            } else { // câu đơn
                blockKey = row.skill + "#" + row.no; // khoá theo số câu
            }
            QuestionGroup group = blockGroups.computeIfAbsent(blockKey, k -> createGroup(source, type, block, rows, row)); // lấy / tạo nhóm câu (QuestionGroup) qua createGroup()

            Question q = new Question(); // câu mới cho ngân hàng
            q.setSource(source); // nguồn đề
            q.setTypeCode(type.code()); // mã dạng
            q.setTrack(source.getTrack()); // cấp thi
            q.setSkill(row.skill); // kỹ năng
            q.setOriginalNo(row.no); // số câu gốc
            q.setGroup(group); // nhóm câu
            q.setPromptKo(nz(row.promptKo)); // đề
            q.setOption1(row.options[0]); // phương án 1
            q.setOption2(row.options[1]); // phương án 2
            q.setOption3(row.options[2]); // phương án 3
            q.setOption4(row.options[3]); // phương án 4
            q.setAnswerIndex(row.answer); // đáp án
            q.setExplanationVi(row.explanationVi); // giải thích
            q.setPurpose(source.isAssessment() ? QuestionPurpose.ASSESSMENT // mục đích: nguồn đánh giá -> ASSESSMENT
                    : row.purpose != null ? QuestionPurpose.valueOf(row.purpose) : QuestionPurpose.EXAM); // còn lại theo cột purpose, mặc định EXAM
            q.setStatus(QuestionStatus.ACTIVE); // ACTIVE
            q.setCauseHint(row.causeHint == null ? null : row.causeHint.toLowerCase(Locale.ROOT)); // gợi ý nguyên nhân sai
            q.setVocabIds(row.vocabIds); // id từ vựng
            q.setGrammarIds(row.grammarIds); // id ngữ pháp
            q.setContentHash(ExamImportValidator.contentHash(row)); // hash nội dung (ExamImportValidator.contentHash)
            q.setCode(Codes.temporary()); // mã tạm
            questions.save(q); // INSERT Question
            q.setCode(String.format("E%04d", q.getId())); // mã chính thức E####
            created.add(q); // thêm vào danh sách
        }

        List<WritingPrompt> createdWriting = new ArrayList<>(); // đề Viết đã tạo
        if (source.getTrack() == Track.TOPIK_II) { // chỉ TOPIK II
            for (WritingRow w : wb.writings.stream().sorted(Comparator.comparingInt(x -> x.no)).toList()) { // duyệt câu Viết theo số câu
                WritingPrompt p = new WritingPrompt(); // đề Viết mới
                p.setSource(source); // nguồn đề
                p.setNo(w.no); // số câu
                p.setPromptKo(joinNonBlank(w.passageKo, w.promptKo)); // đề = đoạn văn + đề bài
                p.setKeys1(w.keys1); // đáp án ㉠
                p.setKeys2(w.keys2); // đáp án ㉡
                if (w.chartJson != null && w.chartJson.trim().startsWith("[")) p.setChartJson(w.chartJson.trim()); // chart_json dạng JSON
                else p.setChartImage(w.chartJson); // còn lại là tên ảnh biểu đồ
                p.setModelAnswer(nz(w.modelAnswer)); // bài mẫu
                p.setRubricNote(w.rubricNote); // tiêu chí
                p.setStatus(QuestionStatus.ACTIVE); // ACTIVE
                p.setCode(Codes.temporary()); // mã tạm
                writingPrompts.save(p); // INSERT WritingPrompt
                p.setCode(String.format("W%04d", p.getId())); // mã chính thức W####
                createdWriting.add(p); // thêm vào danh sách
            }
        }

        source.setStatus(SourceStatus.ACTIVE); // nguồn đề -> ACTIVE
        source.setActivatedAt(LocalDateTime.now()); // thời điểm kích hoạt
        job.setStatus(ImportJobStatus.ACTIVATED); // job -> ACTIVATED

        Long examId = null; // id đề Full Mock (nếu có)
        if (source.isFullExam() && !source.isAssessment()) { // đề đầy đủ và không phải nguồn đánh giá
            examId = composer.createFullMockFromSource(source, created, createdWriting, actor).getId(); // tạo Full Mock nháp qua ExamComposerService.createFullMockFromSource()
        }
        log(actor, "ACTIVATE_EXAM_SOURCE", "Kích hoạt nguồn đề #" + source.getId() + " \"" + source.getName() + "\": " + created.size() // ghi audit log
                + " câu trắc nghiệm, " + createdWriting.size() + " đề Viết" + (examId != null ? ", tạo Full Mock nháp #" + examId : ""), // kèm số câu, id đề
                examId != null ? "/content/exams/" + examId : "/content/sources/" + source.getId()); // link
        return new ActivationResult(created.size(), createdWriting.size(), examId); // trả kết quả
    }

    // ===== Hàm phụ: KÍCH HOẠT THEO THẺ =====
    // Gọi từ activate()
    // Đưa các bài nhập theo khuôn vào ngân hàng. Không tạo Full Mock, không kiểm số câu chuẩn.
    private ActivationResult activateCards(ExamSource source, ImportJob job, ParsedWorkbook wb, Actor actor) {
        List<Question> created = new ArrayList<>(); // câu đã tạo
        List<WritingPrompt> createdWriting = new ArrayList<>(); // đề Viết đã tạo
        Map<Skill, Integer> nextNo = new EnumMap<>(Skill.class); // số câu tự tăng theo kỹ năng (khi thẻ không ghi số câu)
        int writingSeq = 0; // đếm thẻ Viết
        for (ParsedWorkbook.ManualCard card : wb.manualCards) { // duyệt thẻ
            QuestionTemplate template = templateRepo.findByCode(card.templateCode).orElseThrow(); // template của thẻ
            if (template.getSkill() == Skill.WRITING) { // thẻ Viết
                writingSeq++; // tăng đếm
                for (ParsedWorkbook.ManualAsk ask : card.asks) { // duyệt câu
                    WritingPrompt prompt = new WritingPrompt(); // đề Viết mới
                    prompt.setSource(source); // nguồn đề
                    int official = officialWritingNo(template); // số câu chuẩn của template (51..54)
                    prompt.setNo(ask.no != null ? ask.no : (official > 0 ? official : 50 + writingSeq)); // số câu
                    prompt.setPromptKo(joinNonBlank(card.passageKo, ask.promptKo)); // đề = đoạn văn + đề bài
                    prompt.setKeys1(ask.keys1); // đáp án ㉠
                    prompt.setKeys2(ask.keys2); // đáp án ㉡
                    String chart = !blank(ask.chart) ? ask.chart : card.imageFile; // ảnh câu hoặc ảnh thẻ
                    if (chart != null && chart.trim().startsWith("[")) prompt.setChartJson(chart.trim()); // JSON biểu đồ
                    else prompt.setChartImage(emptyToNull(chart)); // tên ảnh biểu đồ
                    String model = emptyToNull(ask.modelAnswer); // bài mẫu
                    if (model == null) model = joinNonBlank(ask.keys1, ask.keys2); // không có thì ghép đáp án
                    prompt.setModelAnswer(nz(model)); // lưu bài mẫu
                    prompt.setRubricNote(ask.rubricNote); // tiêu chí
                    prompt.setStatus(QuestionStatus.ACTIVE); // ACTIVE
                    prompt.setCode(Codes.temporary()); // mã tạm
                    writingPrompts.save(prompt); // INSERT WritingPrompt
                    prompt.setCode(String.format("W%04d", prompt.getId())); // mã W####
                    createdWriting.add(prompt); // thêm vào danh sách
                }
                continue; // sang thẻ kế
            }
            String typeCode = !blank(card.typeCode) ? card.typeCode : structureCode(template); // mã dạng (của thẻ hoặc suy từ template)
            QuestionGroup group = new QuestionGroup(); // nhóm câu mới
            group.setSource(source); // nguồn đề
            group.setTypeCode(typeCode); // mã dạng
            group.setSkill(template.getSkill()); // kỹ năng
            group.setSize(card.asks.size()); // số câu
            group.setGroupKey(card.id); // khoá nhóm = id thẻ
            group.setScriptKo(card.scriptKo); // lời thoại
            group.setScriptVi(card.scriptVi); // bản dịch
            group.setPassageKo(card.passageKo); // đoạn văn
            group.setAudioFile(card.audioFile); // file nghe
            String groupImg = template.getImageScope() == ResourceScope.OPTIONS ? null : card.imageFile; // ảnh nhóm (template ảnh phương án thì không)
            if (blank(groupImg)) { // chưa có ảnh
                groupImg = card.asks.stream() // lấy ảnh câu đầu tiên
                        .map(a -> a.chart != null ? a.chart.trim() : null) // ảnh câu
                        .filter(c -> !blank(c) && !c.startsWith("[")) // là tên file
                        .findFirst().orElse(null); // đầu tiên
            }
            group.setImageFile(groupImg); // ảnh nhóm
            groups.save(group); // INSERT QuestionGroup
            for (ParsedWorkbook.ManualAsk ask : card.asks) { // duyệt câu
                int no = ask.no != null ? ask.no : nextNo.merge(template.getSkill(), 1, Integer::sum); // số câu (tự tăng nếu không ghi)
                Question question = new Question(); // câu mới
                question.setSource(source); // nguồn đề
                question.setTypeCode(typeCode); // mã dạng
                question.setTemplateCode(template.getCode()); // mã template
                question.setTrack(source.getTrack()); // cấp thi
                question.setSkill(template.getSkill()); // kỹ năng
                question.setOriginalNo(no); // số câu
                question.setGroup(group); // nhóm
                question.setPromptKo(nz(ask.promptKo)); // đề
                question.setOption1(optionAt(ask, 0)); // phương án 1 (optionAt)
                question.setOption2(optionAt(ask, 1)); // phương án 2
                question.setOption3(optionAt(ask, 2)); // phương án 3
                question.setOption4(optionAt(ask, 3)); // phương án 4
                question.setAnswerIndex(ask.answer == null ? 1 : ask.answer); // đáp án (mặc định 1)
                question.setExplanationVi(ask.explanationVi); // giải thích
                question.setPurpose(source.isAssessment() ? QuestionPurpose.ASSESSMENT : QuestionPurpose.EXAM); // mục đích
                question.setStatus(QuestionStatus.ACTIVE); // ACTIVE
                question.setContentHash(ExamImportValidator.contentHash(ask.promptKo, card.passageKo, card.scriptKo, ask.options)); // hash nội dung
                question.setCode(Codes.temporary()); // mã tạm
                questions.save(question); // INSERT Question
                question.setCode(String.format("E%04d", question.getId())); // mã E####
                created.add(question); // thêm vào danh sách
            }
        }
        if (created.isEmpty() && createdWriting.isEmpty()) { // không có câu nào
            throw new ExamDomainException("Chưa có câu nào để đưa vào ngân hàng."); // báo lỗi
        }
        source.setStatus(SourceStatus.ACTIVE); // nguồn đề -> ACTIVE
        source.setActivatedAt(LocalDateTime.now()); // thời điểm kích hoạt
        job.setStatus(ImportJobStatus.ACTIVATED); // job -> ACTIVATED
        Exam exam = composer.createFullMockFromSource(source, created, createdWriting, actor); // tạo đề trong thư viện qua ExamComposerService.createFullMockFromSource()
        exam.setName(source.getName()); // tên đề = tên nguồn đề
        log(actor, "ACTIVATE_EXAM_SOURCE", "Kích hoạt nguồn đề #" + source.getId() + " \"" + source.getName() + "\": " + created.size() // ghi audit log
                + " câu trắc nghiệm, " + createdWriting.size() + " đề Viết, mở trong thư viện đề", // kèm số câu
                "/content/exams/" + exam.getId()); // link tới đề
        return new ActivationResult(created.size(), createdWriting.size(), exam.getId()); // trả kết quả
    }

    // Hàm phụ: mã dạng của template (tối đa 10 ký tự)
    private static String structureCode(QuestionTemplate template) {
        List<String> codes = QuestionTemplateCatalog.typeCodes(template.getCode()); // các mã dạng gắn với template
        String code = codes.isEmpty() ? "CUSTOM" : codes.get(0); // không có thì CUSTOM
        return code.length() > 10 ? code.substring(0, 10) : code; // cắt 10 ký tự
    }

    // Hàm phụ: số câu Viết chuẩn của template (II-V1 -> 51), không có thì 0
    private static int officialWritingNo(QuestionTemplate template) {
        List<String> codes = QuestionTemplateCatalog.typeCodes(template.getCode()); // mã dạng của template
        if (codes.isEmpty()) return 0; // không có
        String code = codes.get(0); // mã đầu
        if (code.startsWith("II-V") && code.length() == 5) { // dạng "II-V<n>"
            int digit = Character.digit(code.charAt(4), 10); // chữ số cuối
            return digit < 0 ? 0 : 50 + digit; // 50 + n
        }
        return 0; // không phải dạng Viết chuẩn
    }

    // Hàm phụ: phương án thứ index (chữ, không có thì ảnh, không có thì "-")
    private static String optionAt(ParsedWorkbook.ManualAsk ask, int index) {
        String value = at(ask.options, index); // chữ
        if (blank(value) && ask.optImgs != null) { // trống mà có ảnh
            String img = at(ask.optImgs, index); // ảnh
            if (!blank(img)) return img; // có ảnh thì trả
        }
        return blank(value) ? "-" : value; // trống -> "-"
    }

    // ===== Hàm phụ: TẠO NHÓM CÂU (QuestionGroup) KHI KÍCH HOẠT EXCEL =====
    // Gọi từ activate()
    private QuestionGroup createGroup(ExamSource source, QuestionTypeDef type, List<Integer> block, List<QuestionRow> rows, QuestionRow currentRow) {
        List<QuestionRow> members; // các câu thuộc nhóm
        if (block != null && !block.isEmpty()) { // có khối chuẩn
            members = rows.stream() // lấy câu trong khối
                    .filter(r -> r.skill == type.skill() && block.contains(r.no)).toList(); // cùng kỹ năng
        } else if (!blank(currentRow.groupId)) { // có group_id
            members = rows.stream() // lấy câu cùng group_id
                    .filter(r -> r.skill == currentRow.skill && currentRow.groupId.equalsIgnoreCase(r.groupId)).toList(); // cùng kỹ năng
        } else { // câu đơn
            members = List.of(currentRow); // chỉ câu hiện tại
        }
        QuestionGroup g = new QuestionGroup(); // nhóm mới
        g.setSource(source); // nguồn đề
        g.setTypeCode(type.code()); // mã dạng
        g.setSkill(type.skill()); // kỹ năng
        g.setSize(members.size()); // số câu
        g.setGroupKey(first(members, r -> r.groupId)); // khoá nhóm
        g.setScriptKo(first(members, r -> r.scriptKo)); // lời thoại đầu tiên
        g.setPassageKo(first(members, r -> r.passageKo)); // đoạn văn đầu tiên
        g.setAudioFile(first(members, r -> r.audioFile)); // file nghe đầu tiên
        g.setImageFile(first(members, r -> r.imageFile)); // ảnh đầu tiên
        return groups.save(g); // INSERT QuestionGroup
    }

    // Hàm phụ: giá trị không trống đầu tiên của các câu
    private static String first(List<QuestionRow> rows, java.util.function.Function<QuestionRow, String> f) {
        return rows.stream().map(f).filter(v -> v != null && !v.isBlank()).findFirst().orElse(null); // lọc và lấy đầu
    }

    // ===== XOÁ NGUỒN ĐỀ NHÁP =====
    // Gọi từ ContentExamController
    @Transactional // giao dịch DB
    public void deleteDraftSource(Long sourceId, Actor actor) {
        requireContent(actor); // chỉ Content Manager
        ExamSource s = draftSource(sourceId); // nguồn đề còn Nháp
        jobs.deleteAll(jobs.findBySourceIdOrderByIdDesc(sourceId)); // xoá các lần nhập
        media.deleteAll(media.findBySourceIdOrderByFilenameAsc(sourceId)); // xoá bản ghi media
        sources.delete(s); // xoá nguồn đề
        log(actor, "DELETE_EXAM_SOURCE", "Xoá nguồn đề nháp \"" + s.getName() + "\"", "/content/sources"); // ghi audit log
        if (TransactionSynchronizationManager.isSynchronizationActive()) { // đang trong transaction
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() { // đăng ký callback sau commit
                @Override // ghi đè
                public void afterCommit() { // chạy sau khi commit thành công
                    storage.deleteSourceDir(sourceId); // xoá thư mục file trên ổ đĩa
                }
            });
        } else { // không có transaction
            storage.deleteSourceDir(sourceId); // xoá ngay
        }
    }

    // ------------------------------------------------------------------ đọc

    // ===== DANH SÁCH NGUỒN ĐỀ =====
    // Gọi từ ContentExamController (/content/sources)
    public List<ExamSource> listSources() {
        return sources.findAllByOrderByIdDesc(); // mới nhất trước
    }

    // ===== LẤY 1 NGUỒN ĐỀ =====
    public ExamSource getSource(Long id) {
        return sources.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy nguồn đề #" + id + ".")); // không có thì lỗi
    }

    // ===== LẦN NHẬP GẦN NHẤT =====
    public Optional<ImportJob> latestJob(Long sourceId) {
        return jobs.findFirstBySourceIdOrderByIdDesc(sourceId); // SELECT job mới nhất
    }

    // ===== LỊCH SỬ CÁC LẦN NHẬP =====
    public List<ImportJob> jobHistory(Long sourceId) {
        return jobs.findBySourceIdOrderByIdDesc(sourceId); // mới nhất trước
    }

    // ===== DANH SÁCH MEDIA CỦA NGUỒN ĐỀ =====
    // Gọi từ sharedMediaOf(); tự sửa storagePath bị hỏng ký tự '?'
    public List<MediaAsset> mediaOf(Long sourceId) {
        List<MediaAsset> list = media.findBySourceIdOrderByFilenameAsc(sourceId); // các file
        for (MediaAsset a : list) { // duyệt
            if (a.getStoragePath() != null && a.getStoragePath().contains("?")) { // đường dẫn lưu bị hỏng
                try { // thử sửa
                    Path real = storage.resolveMedia(sourceId, a.getFilename()); // đường dẫn thật theo tên file
                    if (Files.exists(real)) { // file có thật
                        a.setStoragePath(storage.toStored(real)); // cập nhật đường dẫn
                        media.save(a); // UPDATE
                    }
                } catch (Exception ignored) {} // lỗi thì bỏ qua
            }
        }
        return list; // trả danh sách
    }

    // ===== MEDIA DÙNG CHUNG (BỎ ẢNH RIÊNG CỦA TỪNG CÂU) =====
    // Gọi từ ContentExamController (tab tệp đính kèm)
    // Ảnh tải riêng bởi uploadQuestionImage không thuộc kho file dùng chung, kể cả bản ảnh đã thay thế.
    public List<MediaAsset> sharedMediaOf(Long sourceId) {
        return mediaOf(sourceId).stream() // danh sách media
                .filter(asset -> !(asset.getKind() == MediaKind.IMAGE && asset.getFilename().matches( // bỏ ảnh có tên "question-<uuid>"
                        "question-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(?i:png|jpg|jpeg|webp|gif)"))) // regex tên ảnh riêng
                .toList(); // danh sách
    }

    // ===== TÌM FILE MEDIA THEO TÊN =====
    // Gọi từ deleteMediaByName() và các controller phát file media (Learner/Practice/Placement/Writing/...)
    public Optional<MediaAsset> findMedia(Long sourceId, String filename) {
        if (filename == null || filename.isBlank()) return Optional.empty(); // không có tên
        String raw = filename.trim(); // tên đã trim
        Optional<MediaAsset> a = media.findBySourceIdAndFilename(sourceId, raw); // tìm đúng tên
        if (a.isPresent()) return a; // có thì trả

        // Thử URL decode nếu tên file bị percent-encode (ví dụ: %20, %2C, tiếng Hàn)
        String decoded = null; // tên đã decode
        try { // thử decode
            decoded = java.net.URLDecoder.decode(raw, java.nio.charset.StandardCharsets.UTF_8).trim(); // decode URL
            if (!decoded.equals(raw)) { // khác tên gốc
                a = media.findBySourceIdAndFilename(sourceId, decoded); // tìm theo tên đã decode
                if (a.isPresent()) return a; // có thì trả
            }
        } catch (Exception ignored) {} // lỗi thì bỏ qua

        // Thử tìm trong danh sách media của nguồn đề theo tên không phân biệt hoa thường hoặc sau khi decode
        List<MediaAsset> list = media.findBySourceIdOrderByFilenameAsc(sourceId); // mọi file của nguồn đề
        for (MediaAsset m : list) { // duyệt
            if (m.getFilename() != null) { // có tên
                if (m.getFilename().equalsIgnoreCase(raw)) return Optional.of(m); // trùng không phân biệt hoa thường
                if (decoded != null && m.getFilename().equalsIgnoreCase(decoded)) return Optional.of(m); // trùng với tên đã decode
                try { // thử decode tên trong DB
                    String decM = java.net.URLDecoder.decode(m.getFilename(), java.nio.charset.StandardCharsets.UTF_8).trim(); // decode
                    if (decM.equalsIgnoreCase(raw) || (decoded != null && decM.equalsIgnoreCase(decoded))) { // so khớp
                        return Optional.of(m); // trả
                    }
                } catch (Exception ignored) {} // lỗi thì bỏ qua
            }
        }

        // Dự phòng: nếu file thực tế có trên đĩa nhưng chưa có bản ghi DB
        try { // thử tìm file trên ổ đĩa
            Path p = storage.resolveMedia(sourceId, raw); // đường dẫn theo tên gốc
            if (!Files.exists(p) && decoded != null) { // không có thì thử tên đã decode
                p = storage.resolveMedia(sourceId, decoded); // đường dẫn theo tên decode
            }
            if (Files.exists(p)) { // file có thật
                MediaAsset fallback = new MediaAsset(); // tạo MediaAsset tạm (không lưu DB)
                fallback.setSource(sources.findById(sourceId).orElse(null)); // nguồn đề
                fallback.setFilename(p.getFileName().toString()); // tên file
                fallback.setKind(MediaStorageService.isAudio(fallback.getFilename()) ? MediaKind.AUDIO : MediaKind.IMAGE); // loại theo đuôi
                fallback.setSizeBytes(Files.size(p)); // dung lượng
                fallback.setStoragePath(storage.toStored(p)); // đường dẫn
                return Optional.of(fallback); // trả
            }
        } catch (Exception ignored) {} // lỗi thì bỏ qua

        return Optional.empty(); // không tìm thấy
    }

    // ===== ĐƯỜNG DẪN THẬT CỦA FILE MEDIA =====
    // Gọi từ các controller phát file media (trả file cho trình duyệt)
    public Path mediaPath(MediaAsset a) {
        if (a == null) return storage.resolveStored(""); // không có thì đường dẫn gốc
        // 1. Ưu tiên tìm file theo filename thực tế trên đĩa (tránh lỗi nếu storagePath bị hỏng ký tự '?')
        if (a.getSource() != null && a.getFilename() != null && !a.getFilename().isBlank()) { // có nguồn đề và tên file
            try { // thử
                Path p = storage.resolveMedia(a.getSource().getId(), a.getFilename()); // đường dẫn theo tên
                if (Files.exists(p)) { // file có thật
                    if (a.getStoragePath() != null && a.getStoragePath().contains("?")) { // storagePath bị hỏng
                        a.setStoragePath(storage.toStored(p)); // sửa lại
                        media.save(a); // UPDATE
                    }
                    return p; // trả đường dẫn
                }
            } catch (Exception ignored) {} // lỗi thì bỏ qua
        }
        // 2. Thử đường dẫn storagePath đã lưu nếu không chứa '?'
        if (a.getStoragePath() != null && !a.getStoragePath().isBlank() && !a.getStoragePath().contains("?")) { // storagePath hợp lệ
            try { // thử
                Path p = storage.resolveStored(a.getStoragePath()); // đường dẫn đã lưu
                if (Files.exists(p)) return p; // có thật thì trả
            } catch (Exception ignored) {} // lỗi thì bỏ qua
        }
        return storage.resolveMediaUnchecked(a.getSource() != null ? a.getSource().getId() : 0L, a.getFilename()); // dự phòng: đường dẫn theo tên, không kiểm tra
    }

    // ===== CÂU TRẮC NGHIỆM ĐÃ KÍCH HOẠT CỦA NGUỒN ĐỀ =====
    // Gọi từ ContentExamController và getExistingSystemWorkbook()
    public List<Question> questionsOf(Long sourceId) {
        return questions.findBySourceIdOrderBySkillAscOriginalNoAsc(sourceId); // SELECT theo nguồn đề, kỹ năng, số câu
    }

    // ===== ĐỀ VIẾT ĐÃ KÍCH HOẠT CỦA NGUỒN ĐỀ =====
    // Gọi từ ContentExamController và getExistingSystemWorkbook()
    public List<WritingPrompt> writingOf(Long sourceId) {
        return writingPrompts.findBySourceIdOrderByNoAsc(sourceId); // SELECT theo nguồn đề, số câu
    }

    // ===== ĐỔI TRẠNG THÁI NGUỒN ĐỀ =====
    // Gọi từ ContentExamController
    @Transactional // giao dịch DB
    public void updateSourceStatus(Long sourceId, SourceStatus newStatus, Actor actor) { // newStatus = trạng thái mới
        requireContent(actor); // chỉ Content Manager
        ExamSource source = getSource(sourceId); // nguồn đề
        ImportJob job = latestJob(sourceId).orElse(null); // lần nhập gần nhất
        if (newStatus == SourceStatus.DRAFT && job != null && job.getStatus() == ImportJobStatus.ACTIVATED) { // đã kích hoạt mà muốn về Nháp
            throw new ExamDomainException("Nguồn đề đã vào ngân hàng. Hãy sửa từng câu trong Ngân hàng câu hỏi."); // báo lỗi
        }
        if (newStatus == SourceStatus.ACTIVE) { // chuyển sang ACTIVE
            if (job == null || job.getStatus() != ImportJobStatus.ACTIVATED) { // chưa kích hoạt
                activate(sourceId, actor); // kích hoạt qua activate()
                return; // dừng
            }
        }
        source.setStatus(newStatus); // đặt trạng thái
        if (newStatus == SourceStatus.ACTIVE && source.getActivatedAt() == null) { // ACTIVE lần đầu
            source.setActivatedAt(LocalDateTime.now()); // ghi thời điểm
        }
        sources.save(source); // UPDATE ExamSource
        log(actor, "UPDATE_STATUS", "Cập nhật trạng thái nguồn đề #" + source.getId() + " " + source.getName() + " thành " + newStatus, "/content/sources/" + source.getId()); // ghi audit log
    }

    // ------------------------------------------------------------------ helpers

    // Hàm phụ: nguồn đề phải còn Nháp (mới được sửa file). Gọi khắp class
    private ExamSource draftSource(Long id) {
        ExamSource s = getSource(id); // lấy nguồn đề
        if (s.getStatus() != SourceStatus.DRAFT) { // không phải Nháp
            throw new ExamDomainException("Nguồn đề đã kích hoạt, không thay file được nữa. Sửa từng câu trong Ngân hàng câu hỏi."); // báo lỗi
        }
        return s; // trả nguồn đề
    }

    // Hàm phụ: chỉ Content Manager. Gọi đầu mọi hàm ghi
    private static void requireContent(Actor actor) {
        if (actor == null || !actor.isContentManager()) { // không phải CM (Actor.isContentManager)
            throw new ExamDomainException("Chỉ Content Manager được nhập đề."); // báo lỗi
        }
    }

    // Hàm phụ: ghi audit log không có link
    private void log(Actor actor, String action, String details) {
        log(actor, action, details, null); // gọi bản có targetUrl = null
    }

    // Hàm phụ: ghi audit log qua AdminSystemService.logAction() với loại EXAM_SOURCE
    private void log(Actor actor, String action, String details, String targetUrl) {
        if (audit != null) { // có service audit
            audit.logAction(actor.name(), actor.role(), action, "EXAM_SOURCE", details, "127.0.0.1", targetUrl); // ghi log
        }
    }

    // Hàm phụ: trim, chuỗi rỗng -> null
    private static String trim(String s) {
        if (s == null) return null; // null
        String t = s.trim(); // trim
        return t.isEmpty() ? null : t; // rỗng -> null
    }
}
