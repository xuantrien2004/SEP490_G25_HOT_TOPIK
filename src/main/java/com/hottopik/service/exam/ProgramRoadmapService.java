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
    // [Luồng] Constructor: Spring tự tạo bean ProgramRoadmapService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public ProgramRoadmapService(ProgramVersionRepository programs, ProgramVersionItemRepository items,
                                 QuestionTemplateRepository templates, // templates = templates
                                 AdminSystemService audit) { // audit = nhật ký
        this.programs = programs; // Gán
        this.items = items; // Gán
        this.templates = templates; // Gán
        this.audit = audit; // Gán
    }

    // ===== DANH SÁCH BẢN LỘ TRÌNH (mới nhất trước) =====
    // [Luồng] Gọi từ: ContentRoadmapController.list() dòng 78
    public List<ProgramVersion> list() {
        return programs.findAllByOrderByIdDesc(); // Truy vấn theo id giảm dần → ProgramVersionRepository.findAllByOrderByIdDesc() dòng 16
    }

    // ===== BẢN ĐANG PHÁT HÀNH =====
    // [Luồng] Gọi từ: ContentRoadmapController.list() dòng 80, LearnerRoadmapService.published() dòng 65, LearnerRoadmapService.requirePublished() dòng 578
    public ProgramVersion published() {
        return programs.findFirstByStatusOrderByIdDesc(ProgramStatus.PUBLISHED).orElse(null); // Bản PUBLISHED mới nhất (null nếu chưa có) → ProgramVersionRepository.findFirstByStatusOrderByIdDesc() dòng 19
    }

    // ===== BẢN NHÁP ĐANG MỞ =====
    // [Luồng] Gọi từ: ContentRoadmapController.list() dòng 82
    public ProgramVersion openCopy() {
        return programs.findFirstByStatusInOrderByIdDesc(List.of(ProgramStatus.DRAFT, ProgramStatus.PENDING_APPROVAL)) // Bản DRAFT/PENDING_APPROVAL mới nhất → ProgramVersionRepository.findFirstByStatusInOrderByIdDesc() dòng 22
                .orElse(null);
    }

    // ===== SỐ DẠNG TRONG TỪNG BẢN =====
    // [Luồng] Gọi từ: ContentRoadmapController.list() dòng 84
    public Map<Long, Long> itemCounts() {
        Map<Long, Long> counts = new HashMap<>(); // Id bản -> số mục
        for (Object[] row : items.countByProgram()) { // Gọi ProgramVersionItemRepository.countByProgram() dòng 21: [id bản, số mục]
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue()); // Ghi vào map
        }
        return counts; // Trả map
    }

    // ===== LẤY 1 BẢN THEO ID =====
    // [Luồng] Gọi từ: ProgramRoadmapService.editable() dòng 298, ContentRoadmapController.editor() dòng 122, LearnerRoadmapService.programOf() dòng 569
    public ProgramVersion get(Long id) {
        return programs.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy bản lộ trình.")); // Không có -> lỗi
    }

    // ===== CÁC MỤC CỦA 1 BẢN (kèm khuôn) =====
    // [Luồng] Gọi từ: ProgramRoadmapService.preview() dòng 102, ProgramRoadmapService.typesOf() dòng 125, ProgramRoadmapService.createDraft() dòng 144, ProgramRoadmapService.move() dòng 179, ProgramRoadmapService.remove() dòng 201, ProgramRoadmapService.add() dòng 220 … (+3 nơi khác)
    public List<ProgramVersionItem> itemsOf(Long programId) {
        return items.findWithTemplate(programId); // Truy vấn JOIN FETCH khuôn → ProgramVersionItemRepository.findWithTemplate() dòng 16
    }

    // ===== DẠNG CÓ THỂ THÊM VÀO LỘ TRÌNH =====
    // Khuôn cùng track, không phải Viết, cho phép lộ trình, ACTIVE, chưa có trong bản; sắp theo thứ tự thư viện
    // [Luồng] Gọi từ: ContentRoadmapController.editor() dòng 138
    public List<QuestionTemplate> addable(Track track, List<ProgramVersionItem> current) {
        Set<Long> used = new HashSet<>(); // Id khuôn đã dùng
        for (ProgramVersionItem item : current) { // Duyệt mục hiện có
            if (item.getTemplate().getTrack() == track) used.add(item.getTemplate().getId()); // Cùng track -> ghi nhận
        }
        Map<String, Integer> rank = catalogRank(); // Mã khuôn -> thứ tự trong thư viện → ProgramRoadmapService.catalogRank() dòng 336
        return templates.findAll().stream() // Tất cả khuôn
                .filter(t -> t.getTrack() == track && t.getSkill() != Skill.WRITING && t.isAllowRoadmap()) // Đúng track, không Viết, cho phép lộ trình
                .filter(t -> t.getStatus() == TemplateStatus.ACTIVE) // Đang ACTIVE
                .filter(t -> !used.contains(t.getId())) // Chưa dùng
                .sorted(Comparator.comparingInt(t -> rank.getOrDefault(t.getCode(), 1000))) // Sắp theo thứ tự thư viện
                .toList();
    }

    // ===== XEM TRƯỚC LỊCH (mặc định 2 bài/ngày) =====
    // [Luồng] Gọi từ: ContentRoadmapController.editor() dòng 156, LearnerRoadmapService.preview() dòng 73, LearnerRoadmapService.lessonsFor() dòng 211, LearnerRoadmapService.view() dòng 235, LearnerRoadmapService.matchesPracticeSlot() dòng 449, LearnerRoadmapService.setDone() dòng 522 … (+1 nơi khác)
    public RoadmapSketch.Result preview(ProgramVersion program, Track track, int days) {
        return preview(program, track, days, 2); // Gọi bản đầy đủ → ProgramRoadmapService.preview() dòng 101
    }

    // ===== XEM TRƯỚC LỊCH CỦA 1 TRACK =====
    // [Luồng] Gọi từ: ProgramRoadmapService.preview() dòng 96
    public RoadmapSketch.Result preview(ProgramVersion program, Track track, int days, int perDay) {
        List<RoadmapSketch.TypeRef> types = itemsOf(program.getId()).stream() // Dạng của track theo thứ tự → ProgramRoadmapService.itemsOf() dòng 72
                .filter(i -> i.getTemplate().getTrack() == track)
                .map(i -> new RoadmapSketch.TypeRef(i.getTemplate().getCode(), i.getTemplate().getName())) // chuyển đổi từng phần tử
                .toList(); // ra danh sách
        if (types.isEmpty()) { // Không có dạng
            throw new ExamDomainException("Bản lộ trình " + program.getVersionCode() + " chưa có dạng câu " // báo lỗi: Bản lộ trình
                    + track.getLabel() + ". Vui lòng liên hệ quản lý nội dung để kiểm tra bản đã phát hành."); // tiếp biểu thức của dòng trên
        }
        return RoadmapSketch.build(types, days, perDay, ProgramRules.reviews(program.getReviewOffsets()), // Gọi RoadmapSketch.build() dòng 66 với mốc ôn và tỉ lệ chặng của bản → ProgramRules.reviews() dòng 18

                program.getSessionsPerType(), ProgramRules.phases(program.getPhaseSplit())); // → ProgramRules.phases() dòng 33
    }

    // ===== SỐ NGÀY TỐI THIỂU CHO 1 TRACK =====
    // [Luồng] Gọi từ: LearnerRoadmapService.minimumDays() dòng 204
    public int minimumDays(ProgramVersion program, Track track) {
        return RoadmapSketch.minimumDays(typesOf(program, track), ProgramRules.reviews(program.getReviewOffsets()), // Gọi RoadmapSketch.minimumDays() dòng 95 → ProgramRoadmapService.typesOf() dòng 124 → ProgramRules.reviews() dòng 18
                program.getSessionsPerType(), ProgramRules.phases(program.getPhaseSplit())); // → ProgramRules.phases() dòng 33
    }

    // Hàm phụ: các dạng (không Viết) của 1 track trong bản, kèm kỹ năng
    // [Luồng] Gọi từ: ProgramRoadmapService.minimumDays() dòng 118
    private List<RoadmapSketch.TypeRef> typesOf(ProgramVersion program, Track track) {
        return itemsOf(program.getId()).stream() // Mục của bản → ProgramRoadmapService.itemsOf() dòng 72
                .filter(i -> i.getTemplate().getTrack() == track) // Đúng track
                .filter(i -> i.getTemplate().getSkill() != Skill.WRITING) // Không phải Viết
                .map(i -> new RoadmapSketch.TypeRef(i.getTemplate().getCode(), i.getTemplate().getName(), // Chuyển sang TypeRef
                        i.getTemplate().getSkill().name()))
                .toList(); // ra danh sách
    }

    // ===== TẠO BẢN NHÁP TỪ BẢN ĐANG PHÁT HÀNH =====
    // [Luồng] Gọi từ: ContentRoadmapController.createDraft() dòng 96
    @Transactional // Transaction
    public ProgramVersion createDraft(Actor actor) {
        requireContent(actor); // Hàm phụ requireContent(): chỉ Content Manager → ProgramRoadmapService.requireContent() dòng 320
        if (programs.existsByStatusIn(List.of(ProgramStatus.DRAFT, ProgramStatus.PENDING_APPROVAL))) { // Đã có bản nháp → ProgramVersionRepository.existsByStatusIn() dòng 25
            throw new ExamDomainException("Đã có một bản nháp hoặc bản đang chờ duyệt. Hãy sửa bản đó trước."); // báo lỗi: Đã có một bản nháp hoặc bản đang chờ duyệt. Hãy s…
        }
        ProgramVersion src = programs.findFirstByStatusOrderByIdDesc(ProgramStatus.PUBLISHED) // Bản đang phát hành → ProgramVersionRepository.findFirstByStatusOrderByIdDesc() dòng 19
                .orElseThrow(() -> new ExamDomainException("Chưa có bản đang phát hành để nhân ra bản nháp."));
        ProgramVersion copy = copyOf(src, actor.userId()); // Hàm phụ copyOf(): chép cấu hình sang bản mới → ProgramRoadmapService.copyOf() dòng 267
        for (ProgramVersionItem item : itemsOf(src.getId())) { // Chép từng mục → ProgramRoadmapService.itemsOf() dòng 72
            ProgramVersionItem row = new ProgramVersionItem(); // Mục mới
            row.setProgram(copy); // Thuộc bản nháp
            row.setTemplate(item.getTemplate()); // Khuôn
            row.setOrderNo(item.getOrderNo()); // Thứ tự
            items.save(row); // Lưu
        }
        log(actor, "CREATE_PROGRAM_DRAFT", "Tạo bản nháp " + copy.getVersionCode() + " từ " + src.getVersionCode(), "/content/roadmap/" + copy.getId()); // Hàm phụ log(): ghi audit log → ProgramRoadmapService.log() dòng 353
        return copy; // Trả bản nháp
    }

    // ===== LƯU CẤU HÌNH BẢN NHÁP =====
    // [Luồng] Gọi từ: ContentRoadmapController.saveSettings() dòng 185
    @Transactional // Transaction (JPA tự lưu khi commit)
    public void saveSettings(Long id, String note, String reviewOffsets, String phaseSplit,
                             int sessions, int questions, Actor actor) { // sessions = sessions; questions = câu hỏi; actor = người thực hiện
        ProgramVersion program = editable(id, actor); // Hàm phụ editable(): kiểm tra quyền và bản phải là nháp → ProgramRoadmapService.editable() dòng 296
        int[] reviews = ProgramRules.reviews(reviewOffsets); // Kiểm tra mốc ôn → ProgramRules.reviews() dòng 18
        int[] phases = ProgramRules.phases(phaseSplit); // Kiểm tra tỉ lệ chặng → ProgramRules.phases() dòng 33
        ProgramRules.checkCounts(sessions, questions, reviews); // Kiểm tra số lần học, số câu → ProgramRules.checkCounts() dòng 50
        program.setNote(blankToNull(note)); // Ghi chú → ProgramRoadmapService.blankToNull() dòng 328
        program.setReviewOffsets(ProgramRules.join(reviews)); // Mốc ôn dạng chuỗi → ProgramRules.join() dòng 65
        program.setPhaseSplit(ProgramRules.join(phases)); // Tỉ lệ chặng → ProgramRules.join() dòng 65
        program.setSessionsPerType(sessions); // Số lần học mỗi dạng
        program.setQuestionsPerSession(questions); // Số câu mỗi bài
        log(actor, "UPDATE_PROGRAM", program.getVersionCode() + ": mốc ôn " + program.getReviewOffsets() // Ghi audit log → ProgramRoadmapService.log() dòng 347
                + ", chặng " + program.getPhaseSplit() + ", " + sessions + " lần/dạng, " + questions + " câu/bài", "/content/roadmap/" + program.getId());
    }

    // ===== ĐỔI THỨ TỰ 1 DẠNG (lên/xuống 1 bậc trong cùng track) =====
    // [Luồng] Gọi từ: ContentRoadmapController.move() dòng 204
    @Transactional // Transaction
    public void move(Long programId, Long itemId, int delta, Actor actor) {
        editable(programId, actor); // Kiểm tra quyền và bản nháp → ProgramRoadmapService.editable() dòng 296
        if (delta != -1 && delta != 1) return; // Chỉ nhận -1 hoặc 1
        List<ProgramVersionItem> all = itemsOf(programId); // Mục của bản → ProgramRoadmapService.itemsOf() dòng 72
        ProgramVersionItem item = findItem(all, itemId); // Mục cần đổi → ProgramRoadmapService.findItem() dòng 313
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
        log(actor, "MOVE_PROGRAM_ITEM", item.getTemplate().getCode() + (delta < 0 ? " lên" : " xuống"), "/content/roadmap/" + programId); // Ghi audit log → ProgramRoadmapService.log() dòng 353
    }

    // ===== GỠ 1 DẠNG KHỎI BẢN NHÁP =====
    // [Luồng] Gọi từ: ContentRoadmapController.remove() dòng 221
    @Transactional // Transaction
    public void remove(Long programId, Long itemId, Actor actor) {
        editable(programId, actor); // Kiểm tra → ProgramRoadmapService.editable() dòng 296
        ProgramVersionItem item = findItem(itemsOf(programId), itemId); // Tìm mục → ProgramRoadmapService.findItem() dòng 313 → ProgramRoadmapService.itemsOf() dòng 72
        String code = item.getTemplate().getCode(); // Mã khuôn
        items.delete(item); // Xóa DB
        log(actor, "REMOVE_PROGRAM_ITEM", "Gỡ " + code + " khỏi lộ trình", "/content/roadmap/" + programId); // Ghi audit log → ProgramRoadmapService.log() dòng 353
    }

    // ===== THÊM 1 DẠNG VÀO BẢN NHÁP =====
    // [Luồng] Gọi từ: ContentRoadmapController.add() dòng 240
    @Transactional // Transaction
    public void add(Long programId, Long templateId, Actor actor) {
        ProgramVersion program = editable(programId, actor); // Kiểm tra quyền → ProgramRoadmapService.editable() dòng 296
        QuestionTemplate template = templates.findById(templateId) // Lấy khuôn
                .orElseThrow(() -> new ExamDomainException("Không tìm thấy dạng câu."));
        if (template.getSkill() == Skill.WRITING || !template.isAllowRoadmap()) { // Viết hoặc không cho dùng lộ trình
            throw new ExamDomainException("Dạng Viết không xếp vào lịch học theo ngày."); // báo lỗi: Dạng Viết không xếp vào lịch học theo ngày.
        }
        if (template.getStatus() != TemplateStatus.ACTIVE) { // Khuôn không ACTIVE
            throw new ExamDomainException("Chỉ thêm được dạng đang dùng."); // báo lỗi: Chỉ thêm được dạng đang dùng.
        }
        List<ProgramVersionItem> current = itemsOf(programId); // Mục hiện có → ProgramRoadmapService.itemsOf() dòng 72
        boolean exists = current.stream().anyMatch(i -> i.getTemplate().getId().equals(templateId)); // Đã có khuôn này?
        if (exists) throw new ExamDomainException("Dạng này đã có trong lộ trình."); // Trùng -> lỗi
        int next = current.stream().mapToInt(ProgramVersionItem::getOrderNo).max().orElse(0) + 1; // Thứ tự cuối + 1
        ProgramVersionItem row = new ProgramVersionItem(); // Mục mới
        row.setProgram(program); // Thuộc bản
        row.setTemplate(template); // Khuôn
        row.setOrderNo(next); // Thứ tự
        items.save(row); // Lưu DB
        log(actor, "ADD_PROGRAM_ITEM", "Thêm " + template.getCode() + " vào " + program.getVersionCode(), "/content/roadmap/" + program.getId()); // Ghi audit log → ProgramRoadmapService.log() dòng 353
    }

    // ===== GỬI PHÁT HÀNH ===== (đã bỏ luồng Admin duyệt: kích hoạt trực tiếp)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional // Transaction
    public void submitForPublish(Long id, Actor actor) {
        activateDirectly(id, actor); // Gọi activateDirectly() → ProgramRoadmapService.activateDirectly() dòng 242
    }

    // ===== CONTENT MANAGER KÍCH HOẠT PHÁT HÀNH TRỰC TIẾP =====
    // [Luồng] Gọi từ: ProgramRoadmapService.submitForPublish() dòng 236, ContentRoadmapController.publish() dòng 256
    @Transactional // Transaction
    public void activateDirectly(Long id, Actor actor) {
        ProgramVersion program = editable(id, actor); // Kiểm tra quyền và bản nháp → ProgramRoadmapService.editable() dòng 296
        List<ProgramVersionItem> rows = itemsOf(id); // Mục của bản → ProgramRoadmapService.itemsOf() dòng 72
        if (rows.isEmpty()) throw new ExamDomainException("Lộ trình chưa có dạng nào."); // Không có mục
        for (Track track : Track.values()) { // Mỗi track phải có ít nhất 1 dạng Nghe/Đọc
            boolean any = rows.stream().anyMatch(i -> i.getTemplate().getTrack() == track && i.getTemplate().getSkill() != Skill.WRITING); // Có dạng?
            if (!any) throw new ExamDomainException(track.getLabel() + " chưa có dạng nào trong lộ trình."); // Thiếu -> lỗi
        }
        ProgramRules.checkCounts(program.getSessionsPerType(), program.getQuestionsPerSession(), // Kiểm tra số lần học, số câu, mốc ôn → ProgramRules.checkCounts() dòng 50
                ProgramRules.reviews(program.getReviewOffsets())); // → ProgramRules.reviews() dòng 18
        ProgramRules.phases(program.getPhaseSplit()); // Kiểm tra tỉ lệ chặng → ProgramRules.phases() dòng 33

        for (ProgramVersion other : programs.findByStatus(ProgramStatus.PUBLISHED)) { // Các bản đang phát hành khác → ProgramVersionRepository.findByStatus() dòng 28
            if (!other.getId().equals(program.getId())) other.setStatus(ProgramStatus.ARCHIVED); // -> lưu trữ (ARCHIVED)
        }
        program.setStatus(ProgramStatus.PUBLISHED); // Bản này -> PUBLISHED
        program.setPublishedAt(LocalDateTime.now()); // Thời điểm phát hành
        program.setPendingAction(null); // Xóa dấu chờ duyệt
        program.setApprovalRequestId(null); // Xóa id yêu cầu duyệt
        programs.save(program); // Lưu DB
        log(actor, "PUBLISH_PROGRAM", "Content Manager kích hoạt phát hành " + program.getVersionCode(), "/content/roadmap/" + program.getId()); // Ghi audit log → ProgramRoadmapService.log() dòng 353
    }

    // Hàm phụ: tạo bản nháp mới chép cấu hình từ bản nguồn
    // [Luồng] Gọi từ: ProgramRoadmapService.createDraft() dòng 143
    private ProgramVersion copyOf(ProgramVersion src, Long creatorId) {
        ProgramVersion copy = new ProgramVersion(); // Bản mới
        copy.setVersionCode(nextCode()); // Mã phiên bản tiếp theo → ProgramRoadmapService.nextCode() dòng 283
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
    // [Luồng] Gọi từ: ProgramRoadmapService.copyOf() dòng 269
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
    // [Luồng] Gọi từ: ProgramRoadmapService.saveSettings() dòng 160, ProgramRoadmapService.move() dòng 177, ProgramRoadmapService.remove() dòng 200, ProgramRoadmapService.add() dòng 211, ProgramRoadmapService.activateDirectly() dòng 243
    private ProgramVersion editable(Long id, Actor actor) {
        requireContent(actor); // Chỉ Content Manager → ProgramRoadmapService.requireContent() dòng 320
        ProgramVersion program = get(id); // Lấy bản → ProgramRoadmapService.get() dòng 66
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
    // [Luồng] Gọi từ: ProgramRoadmapService.move() dòng 180, ProgramRoadmapService.remove() dòng 201
    private static ProgramVersionItem findItem(List<ProgramVersionItem> rows, Long itemId) {
        return rows.stream().filter(i -> i.getId().equals(itemId)).findFirst() // Tìm
                .orElseThrow(() -> new ExamDomainException("Không tìm thấy dạng trong lộ trình."));
    }
// Hàm phụ: chỉ Content Manager được sửa lộ trình

    // [Luồng] Gọi từ: ProgramRoadmapService.createDraft() dòng 137, ProgramRoadmapService.editable() dòng 297
    private static void requireContent(Actor actor) {
        if (actor == null || !actor.isContentManager()) { // Không phải Content Manager → Actor.isContentManager() dòng 26
            throw new ExamDomainException("Chỉ Content Manager được sửa lộ trình."); // báo lỗi: Chỉ Content Manager được sửa lộ trình.
        }
    }

    // Hàm phụ: chuỗi rỗng -> null
    // [Luồng] Gọi từ: ProgramRoadmapService.saveSettings() dòng 164
    private static String blankToNull(String value) {
        if (value == null) return null; // Null
        String trimmed = value.trim(); // Cắt khoảng trắng
        return trimmed.isEmpty() ? null : trimmed; // Rỗng -> null
    }

    // Hàm phụ: mã khuôn -> thứ tự trong thư viện
    // [Luồng] Gọi từ: ProgramRoadmapService.addable() dòng 84
    private static Map<String, Integer> catalogRank() {
        Map<String, Integer> rank = new HashMap<>(); // Kết quả
        int index = 0; // Chỉ số
        for (QuestionTemplateCatalog.Seed seed : QuestionTemplateCatalog.all()) { // Duyệt thư viện → QuestionTemplateCatalog.all() dòng 133
            rank.put(seed.code(), index++); // Ghi thứ tự
        }
        return rank; // Trả map
    }

    // Hàm phụ: ghi audit log không có link
    // [Luồng] Gọi từ: ProgramRoadmapService.saveSettings() dòng 169
    private void log(Actor actor, String action, String details) {
        log(actor, action, details, null); // Gọi bản có link → ProgramRoadmapService.log() dòng 353
    }

    // Hàm phụ: ghi audit log qua AdminSystemService.logAction() (đối tượng "PROGRAM")
    // [Luồng] Gọi từ: ProgramRoadmapService.createDraft() dòng 151, ProgramRoadmapService.move() dòng 193, ProgramRoadmapService.remove() dòng 204, ProgramRoadmapService.add() dòng 229, ProgramRoadmapService.activateDirectly() dòng 262, ProgramRoadmapService.log() dòng 348
    private void log(Actor actor, String action, String details, String targetUrl) {
        audit.logAction(actor.name(), actor.role(), action, "PROGRAM", details, "127.0.0.1", targetUrl); // Ghi nhật ký → AdminSystemService.logAction() dòng 165
    }
}
