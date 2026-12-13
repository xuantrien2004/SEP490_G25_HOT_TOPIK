package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.*; // Entity bản lộ trình, khuôn, enum...
import com.hottopik.repository.exam.ProgramVersionItemRepository; // Repository mục lộ trình
import com.hottopik.repository.exam.ProgramVersionRepository; // Repository bản lộ trình
import com.hottopik.repository.exam.QuestionTemplateRepository; // Repository khuôn
import com.hottopik.service.AdminSystemService; // Dịch vụ nhật ký hệ thống (audit log)
import org.springframework.stereotype.Service; // Spring Bean
import org.springframework.transaction.annotation.Transactional; // Transaction

import java.time.LocalDateTime; // Thời điểm hiện tại
import java.util.*; // List, Map, Set...

// Lớp ProgramRoadmapService: bản lộ trình Content Manager phát hành: thứ tự dạng Nghe và Đọc, mốc ôn, ba chặng.
// Gọi từ ContentRoadmapController (/content/roadmap...) và LearnerRoadmapService (lấy bản đang phát hành).
@Service // Spring Bean
public class ProgramRoadmapService {

    private final ProgramVersionRepository programs; // Repository bản lộ trình
    private final ProgramVersionItemRepository items; // Repository mục lộ trình
    private final QuestionTemplateRepository templates; // Repository khuôn
    private final AdminSystemService audit; // Ghi nhật ký

    // Constructor: Spring tiêm phụ thuộc
    public ProgramRoadmapService(ProgramVersionRepository programs, ProgramVersionItemRepository items,
                                 QuestionTemplateRepository templates, // templates = templates
                                 AdminSystemService audit) { // audit = nhật ký
        this.programs = programs; // Gán
        this.items = items; // Gán
        this.templates = templates; // Gán
        this.audit = audit; // Gán
    }

    // ===== DANH SÁCH BẢN LỘ TRÌNH (mới nhất trước) =====
    public List<ProgramVersion> list() {
        return programs.findAllByOrderByIdDesc(); // Truy vấn theo id giảm dần
    }

    // ===== BẢN ĐANG PHÁT HÀNH =====
    public ProgramVersion published() {
        return programs.findFirstByStatusOrderByIdDesc(ProgramStatus.PUBLISHED).orElse(null); // Bản PUBLISHED mới nhất (null nếu chưa có)
    }

    // ===== BẢN NHÁP ĐANG MỞ =====
    public ProgramVersion openCopy() {
        return programs.findFirstByStatusInOrderByIdDesc(List.of(ProgramStatus.DRAFT, ProgramStatus.PENDING_APPROVAL)) // Bản DRAFT/PENDING_APPROVAL mới nhất
                .orElse(null);
    }

    // ===== SỐ DẠNG TRONG TỪNG BẢN =====
    public Map<Long, Long> itemCounts() {
        Map<Long, Long> counts = new HashMap<>(); // Id bản -> số mục
        for (Object[] row : items.countByProgram()) { // Gọi ProgramVersionItemRepository.countByProgram(): [id bản, số mục]
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue()); // Ghi vào map
        }
        return counts; // Trả map
    }

    // ===== LẤY 1 BẢN THEO ID =====
    public ProgramVersion get(Long id) {
        return programs.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy bản lộ trình.")); // Không có -> lỗi
    }

    // ===== CÁC MỤC CỦA 1 BẢN (kèm khuôn) =====
    public List<ProgramVersionItem> itemsOf(Long programId) {
        return items.findWithTemplate(programId); // Truy vấn JOIN FETCH khuôn
    }

    // ===== DẠNG CÓ THỂ THÊM VÀO LỘ TRÌNH =====
    // Khuôn cùng track, không phải Viết, cho phép lộ trình, ACTIVE, chưa có trong bản; sắp theo thứ tự thư viện
    public List<QuestionTemplate> addable(Track track, List<ProgramVersionItem> current) {
        Set<Long> used = new HashSet<>(); // Id khuôn đã dùng
        for (ProgramVersionItem item : current) { // Duyệt mục hiện có
            if (item.getTemplate().getTrack() == track) used.add(item.getTemplate().getId()); // Cùng track -> ghi nhận
        }
        Map<String, Integer> rank = catalogRank(); // Mã khuôn -> thứ tự trong thư viện
        return templates.findAll().stream() // Tất cả khuôn
                .filter(t -> t.getTrack() == track && t.getSkill() != Skill.WRITING && t.isAllowRoadmap()) // Đúng track, không Viết, cho phép lộ trình
                .filter(t -> t.getStatus() == TemplateStatus.ACTIVE) // Đang ACTIVE
                .filter(t -> !used.contains(t.getId())) // Chưa dùng
                .sorted(Comparator.comparingInt(t -> rank.getOrDefault(t.getCode(), 1000))) // Sắp theo thứ tự thư viện
                .toList();
    }

    // ===== XEM TRƯỚC LỊCH (mặc định 2 bài/ngày) =====
    public RoadmapSketch.Result preview(ProgramVersion program, Track track, int days) {
        return preview(program, track, days, 2); // Gọi bản đầy đủ
    }

    // ===== XEM TRƯỚC LỊCH CỦA 1 TRACK =====
    public RoadmapSketch.Result preview(ProgramVersion program, Track track, int days, int perDay) {
        List<RoadmapSketch.TypeRef> types = itemsOf(program.getId()).stream() // Dạng của track theo thứ tự
                .filter(i -> i.getTemplate().getTrack() == track)
                .map(i -> new RoadmapSketch.TypeRef(i.getTemplate().getCode(), i.getTemplate().getName())) // chuyển đổi từng phần tử
                .toList(); // ra danh sách
        if (types.isEmpty()) { // Không có dạng
            throw new ExamDomainException("Bản lộ trình " + program.getVersionCode() + " chưa có dạng câu " // báo lỗi: Bản lộ trình
                    + track.getLabel() + ". Vui lòng liên hệ quản lý nội dung để kiểm tra bản đã phát hành."); // tiếp biểu thức của dòng trên
        }
        return RoadmapSketch.build(types, days, perDay, ProgramRules.reviews(program.getReviewOffsets()), // Gọi RoadmapSketch.build() với mốc ôn và tỉ lệ chặng của bản

                program.getSessionsPerType(), ProgramRules.phases(program.getPhaseSplit()));
    }

    // ===== SỐ NGÀY TỐI THIỂU CHO 1 TRACK =====
    public int minimumDays(ProgramVersion program, Track track) {
        return RoadmapSketch.minimumDays(typesOf(program, track), ProgramRules.reviews(program.getReviewOffsets()), // Gọi RoadmapSketch.minimumDays()
                program.getSessionsPerType(), ProgramRules.phases(program.getPhaseSplit()));
    }

    // Hàm phụ: các dạng (không Viết) của 1 track trong bản, kèm kỹ năng
    private List<RoadmapSketch.TypeRef> typesOf(ProgramVersion program, Track track) {
        return itemsOf(program.getId()).stream() // Mục của bản
                .filter(i -> i.getTemplate().getTrack() == track) // Đúng track
                .filter(i -> i.getTemplate().getSkill() != Skill.WRITING) // Không phải Viết
                .map(i -> new RoadmapSketch.TypeRef(i.getTemplate().getCode(), i.getTemplate().getName(), // Chuyển sang TypeRef
                        i.getTemplate().getSkill().name()))
                .toList(); // ra danh sách
    }

    // ===== TẠO BẢN NHÁP TỪ BẢN ĐANG PHÁT HÀNH =====
    @Transactional // Transaction
    public ProgramVersion createDraft(Actor actor) {
        requireContent(actor); // Hàm phụ requireContent(): chỉ Content Manager
        if (programs.existsByStatusIn(List.of(ProgramStatus.DRAFT, ProgramStatus.PENDING_APPROVAL))) { // Đã có bản nháp
            throw new ExamDomainException("Đã có một bản nháp hoặc bản đang chờ duyệt. Hãy sửa bản đó trước."); // báo lỗi: Đã có một bản nháp hoặc bản đang chờ duyệt. Hãy s…
        }
        ProgramVersion src = programs.findFirstByStatusOrderByIdDesc(ProgramStatus.PUBLISHED) // Bản đang phát hành
                .orElseThrow(() -> new ExamDomainException("Chưa có bản đang phát hành để nhân ra bản nháp."));
        ProgramVersion copy = copyOf(src, actor.userId()); // Hàm phụ copyOf(): chép cấu hình sang bản mới
        for (ProgramVersionItem item : itemsOf(src.getId())) { // Chép từng mục
            ProgramVersionItem row = new ProgramVersionItem(); // Mục mới
            row.setProgram(copy); // Thuộc bản nháp
            row.setTemplate(item.getTemplate()); // Khuôn
            row.setOrderNo(item.getOrderNo()); // Thứ tự
            items.save(row); // Lưu
        }
        log(actor, "CREATE_PROGRAM_DRAFT", "Tạo bản nháp " + copy.getVersionCode() + " từ " + src.getVersionCode(), "/content/roadmap/" + copy.getId()); // Hàm phụ log(): ghi audit log
        return copy; // Trả bản nháp
    }

    // ===== LƯU CẤU HÌNH BẢN NHÁP =====
    @Transactional // Transaction (JPA tự lưu khi commit)
    public void saveSettings(Long id, String note, String reviewOffsets, String phaseSplit,
                             int sessions, int questions, Actor actor) { // sessions = sessions; questions = câu hỏi; actor = người thực hiện
        ProgramVersion program = editable(id, actor); // Hàm phụ editable(): kiểm tra quyền và bản phải là nháp
        int[] reviews = ProgramRules.reviews(reviewOffsets); // Kiểm tra mốc ôn
        int[] phases = ProgramRules.phases(phaseSplit); // Kiểm tra tỉ lệ chặng
        ProgramRules.checkCounts(sessions, questions, reviews); // Kiểm tra số lần học, số câu
        program.setNote(blankToNull(note)); // Ghi chú
        program.setReviewOffsets(ProgramRules.join(reviews)); // Mốc ôn dạng chuỗi
        program.setPhaseSplit(ProgramRules.join(phases)); // Tỉ lệ chặng
        program.setSessionsPerType(sessions); // Số lần học mỗi dạng
        program.setQuestionsPerSession(questions); // Số câu mỗi bài
        log(actor, "UPDATE_PROGRAM", program.getVersionCode() + ": mốc ôn " + program.getReviewOffsets() // Ghi audit log
                + ", chặng " + program.getPhaseSplit() + ", " + sessions + " lần/dạng, " + questions + " câu/bài", "/content/roadmap/" + program.getId());
    }

    // ===== ĐỔI THỨ TỰ 1 DẠNG (lên/xuống 1 bậc trong cùng track) =====
    @Transactional // Transaction
    public void move(Long programId, Long itemId, int delta, Actor actor) {
        editable(programId, actor); // Kiểm tra quyền và bản nháp
        if (delta != -1 && delta != 1) return; // Chỉ nhận -1 hoặc 1
        List<ProgramVersionItem> all = itemsOf(programId); // Mục của bản
        ProgramVersionItem item = findItem(all, itemId); // Mục cần đổi
        Track track = item.getTemplate().getTrack(); // Track của mục
        List<ProgramVersionItem> column = all.stream() // Các mục cùng track theo thứ tự
                .filter(i -> i.getTemplate().getTrack() == track)
                .sorted(Comparator.comparingInt(ProgramVersionItem::getOrderNo)) // sắp xếp
                .toList(); // ra danh sách
        int index = column.indexOf(item); // Vị trí hiện tại
        int target = index + delta; // Vị trí đích
        if (index < 0 || target < 0 || target >= column.size()) return; // Ra ngoài -> thôi
        ProgramVersionItem neighbor = column.get(target); // Mục láng giềng
        int order = item.getOrderNo(); // Thứ tự cũ
        item.setOrderNo(neighbor.getOrderNo()); // Hoán đổi thứ tự
        neighbor.setOrderNo(order); // Hoán đổi
        log(actor, "MOVE_PROGRAM_ITEM", item.getTemplate().getCode() + (delta < 0 ? " lên" : " xuống"), "/content/roadmap/" + programId); // Ghi audit log
    }

    // ===== GỠ 1 DẠNG KHỎI BẢN NHÁP =====
    @Transactional // Transaction
    public void remove(Long programId, Long itemId, Actor actor) {
        editable(programId, actor); // Kiểm tra
        ProgramVersionItem item = findItem(itemsOf(programId), itemId); // Tìm mục
        String code = item.getTemplate().getCode(); // Mã khuôn
        items.delete(item); // Xóa DB
        log(actor, "REMOVE_PROGRAM_ITEM", "Gỡ " + code + " khỏi lộ trình", "/content/roadmap/" + programId); // Ghi audit log
    }

    // ===== THÊM 1 DẠNG VÀO BẢN NHÁP =====
    @Transactional // Transaction
    public void add(Long programId, Long templateId, Actor actor) {
        ProgramVersion program = editable(programId, actor); // Kiểm tra quyền
        QuestionTemplate template = templates.findById(templateId) // Lấy khuôn
                .orElseThrow(() -> new ExamDomainException("Không tìm thấy dạng câu."));
        if (template.getSkill() == Skill.WRITING || !template.isAllowRoadmap()) { // Viết hoặc không cho dùng lộ trình
            throw new ExamDomainException("Dạng Viết không xếp vào lịch học theo ngày."); // báo lỗi: Dạng Viết không xếp vào lịch học theo ngày.
        }
        if (template.getStatus() != TemplateStatus.ACTIVE) { // Khuôn không ACTIVE
            throw new ExamDomainException("Chỉ thêm được dạng đang dùng."); // báo lỗi: Chỉ thêm được dạng đang dùng.
        }
        List<ProgramVersionItem> current = itemsOf(programId); // Mục hiện có
        boolean exists = current.stream().anyMatch(i -> i.getTemplate().getId().equals(templateId)); // Đã có khuôn này?
        if (exists) throw new ExamDomainException("Dạng này đã có trong lộ trình."); // Trùng -> lỗi
        int next = current.stream().mapToInt(ProgramVersionItem::getOrderNo).max().orElse(0) + 1; // Thứ tự cuối + 1
        ProgramVersionItem row = new ProgramVersionItem(); // Mục mới
        row.setProgram(program); // Thuộc bản
        row.setTemplate(template); // Khuôn
        row.setOrderNo(next); // Thứ tự
        items.save(row); // Lưu DB
        log(actor, "ADD_PROGRAM_ITEM", "Thêm " + template.getCode() + " vào " + program.getVersionCode(), "/content/roadmap/" + program.getId()); // Ghi audit log
    }

    // ===== GỬI PHÁT HÀNH ===== (đã bỏ luồng Admin duyệt: kích hoạt trực tiếp)
    @Transactional // Transaction
    public void submitForPublish(Long id, Actor actor) {
        activateDirectly(id, actor); // Gọi activateDirectly()
    }

    // ===== CONTENT MANAGER KÍCH HOẠT PHÁT HÀNH TRỰC TIẾP =====
    @Transactional // Transaction
    public void activateDirectly(Long id, Actor actor) {
        ProgramVersion program = editable(id, actor); // Kiểm tra quyền và bản nháp
        List<ProgramVersionItem> rows = itemsOf(id); // Mục của bản
        if (rows.isEmpty()) throw new ExamDomainException("Lộ trình chưa có dạng nào."); // Không có mục
        for (Track track : Track.values()) { // Mỗi track phải có ít nhất 1 dạng Nghe/Đọc
            boolean any = rows.stream().anyMatch(i -> i.getTemplate().getTrack() == track && i.getTemplate().getSkill() != Skill.WRITING); // Có dạng?
            if (!any) throw new ExamDomainException(track.getLabel() + " chưa có dạng nào trong lộ trình."); // Thiếu -> lỗi
        }
        ProgramRules.checkCounts(program.getSessionsPerType(), program.getQuestionsPerSession(), // Kiểm tra số lần học, số câu, mốc ôn
                ProgramRules.reviews(program.getReviewOffsets()));
        ProgramRules.phases(program.getPhaseSplit()); // Kiểm tra tỉ lệ chặng

        for (ProgramVersion other : programs.findByStatus(ProgramStatus.PUBLISHED)) { // Các bản đang phát hành khác
            if (!other.getId().equals(program.getId())) other.setStatus(ProgramStatus.ARCHIVED); // -> lưu trữ (ARCHIVED)
        }
        program.setStatus(ProgramStatus.PUBLISHED); // Bản này -> PUBLISHED
        program.setPublishedAt(LocalDateTime.now()); // Thời điểm phát hành
        program.setPendingAction(null); // Xóa dấu chờ duyệt
        program.setApprovalRequestId(null); // Xóa id yêu cầu duyệt
        programs.save(program); // Lưu DB
        log(actor, "PUBLISH_PROGRAM", "Content Manager kích hoạt phát hành " + program.getVersionCode(), "/content/roadmap/" + program.getId()); // Ghi audit log
    }

    // Hàm phụ: tạo bản nháp mới chép cấu hình từ bản nguồn
    private ProgramVersion copyOf(ProgramVersion src, Long creatorId) {
        ProgramVersion copy = new ProgramVersion(); // Bản mới
        copy.setVersionCode(nextCode()); // Mã phiên bản tiếp theo
        copy.setNote(src.getNote()); // Ghi chú
        copy.setStatus(ProgramStatus.DRAFT); // DRAFT
        copy.setReviewOffsets(src.getReviewOffsets()); // Mốc ôn
        copy.setWeeklyReviewQuestions(src.getWeeklyReviewQuestions()); // Số câu ôn tuần
        copy.setPhaseSplit(src.getPhaseSplit()); // Tỉ lệ chặng
        copy.setSessionsPerType(src.getSessionsPerType()); // Số lần học
        copy.setQuestionsPerSession(src.getQuestionsPerSession()); // Số câu mỗi bài
        copy.setCreatedBy(creatorId); // Người tạo
        return programs.save(copy); // Lưu DB
    }

    // Hàm phụ: mã phiên bản tiếp theo ("v" + số lớn nhất + 1)
    private String nextCode() {
        int max = 0; // Số lớn nhất
        for (ProgramVersion program : programs.findAll()) { // Duyệt các bản
            String code = program.getVersionCode(); // Mã
            if (code != null && code.matches("v\\d+")) { // Dạng "v<số>"
                max = Math.max(max, Integer.parseInt(code.substring(1))); // Cập nhật số lớn nhất
            }
        }
        return "v" + (max + 1); // Trả mã mới
    }

    // Hàm phụ: kiểm tra quyền + lấy bản; bản chờ duyệt cũ được đưa về nháp; chỉ cho sửa bản nháp
    private ProgramVersion editable(Long id, Actor actor) {
        requireContent(actor); // Chỉ Content Manager
        ProgramVersion program = get(id); // Lấy bản
        if (program.getStatus() == ProgramStatus.PENDING_APPROVAL) { // Bản đang chờ duyệt (dữ liệu cũ)
            // Đã bỏ luồng Admin duyệt: bản "chờ duyệt" cũ được đưa về nháp để Content Manager sửa / kích hoạt trực tiếp.
            program.setStatus(ProgramStatus.DRAFT); // Về nháp
            program.setPendingAction(null); // Xóa dấu chờ
            program.setApprovalRequestId(null); // Xóa id yêu cầu
        }
        if (program.getStatus() != ProgramStatus.DRAFT) { // Không phải nháp
            throw new ExamDomainException("Chỉ sửa được bản nháp. Hãy tạo bản nháp từ bản đang phát hành."); // báo lỗi: Chỉ sửa được bản nháp. Hãy tạo bản nháp từ bản đa…
        }
        return program; // Trả bản
    }

    // Hàm phụ: tìm mục theo id
    private static ProgramVersionItem findItem(List<ProgramVersionItem> rows, Long itemId) {
        return rows.stream().filter(i -> i.getId().equals(itemId)).findFirst() // Tìm
                .orElseThrow(() -> new ExamDomainException("Không tìm thấy dạng trong lộ trình."));
    }
// Hàm phụ: chỉ Content Manager được sửa lộ trình

    private static void requireContent(Actor actor) {
        if (actor == null || !actor.isContentManager()) { // Không phải Content Manager
            throw new ExamDomainException("Chỉ Content Manager được sửa lộ trình."); // báo lỗi: Chỉ Content Manager được sửa lộ trình.
        }
    }

    // Hàm phụ: chuỗi rỗng -> null
    private static String blankToNull(String value) {
        if (value == null) return null; // Null
        String trimmed = value.trim(); // Cắt khoảng trắng
        return trimmed.isEmpty() ? null : trimmed; // Rỗng -> null
    }

    // Hàm phụ: mã khuôn -> thứ tự trong thư viện
    private static Map<String, Integer> catalogRank() {
        Map<String, Integer> rank = new HashMap<>(); // Kết quả
        int index = 0; // Chỉ số
        for (QuestionTemplateCatalog.Seed seed : QuestionTemplateCatalog.all()) { // Duyệt thư viện
            rank.put(seed.code(), index++); // Ghi thứ tự
        }
        return rank; // Trả map
    }

    // Hàm phụ: ghi audit log không có link
    private void log(Actor actor, String action, String details) {
        log(actor, action, details, null); // Gọi bản có link
    }

    // Hàm phụ: ghi audit log qua AdminSystemService.logAction() (đối tượng "PROGRAM")
    private void log(Actor actor, String action, String details, String targetUrl) {
        audit.logAction(actor.name(), actor.role(), action, "PROGRAM", details, "127.0.0.1", targetUrl); // Ghi nhật ký
    }
}
