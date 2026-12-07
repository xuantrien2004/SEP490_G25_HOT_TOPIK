package com.hottopik.service.exam;

import com.hottopik.dto.ApprovalRequestDTO;
import com.hottopik.entity.exam.*;
import com.hottopik.repository.exam.ProgramVersionItemRepository;
import com.hottopik.repository.exam.ProgramVersionRepository;
import com.hottopik.repository.exam.QuestionTemplateRepository;
import com.hottopik.service.AdminSystemService;
import com.hottopik.service.ApprovalDecidedEvent;
import com.hottopik.service.ApprovalService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * ===================================================================================
 * PROGRAM ROADMAP SERVICE – "BẢN LỘ TRÌNH" DO CONTENT MANAGER PHÁT HÀNH (khung chung cho mọi học viên)
 * ===================================================================================
 * Một bản lộ trình (ProgramVersion, mã v1, v2, …) gồm:
 *  - danh sách dạng câu Nghe / Đọc theo thứ tự cho từng track (bảng program_version_items),
 *  - mốc ôn (ví dụ "2,7,14"), số lần học mỗi dạng, số câu mỗi bài, tỉ lệ 3 chặng (ví dụ "30,40,30").
 * Vòng đời: DRAFT (nháp) → PUBLISHED (đang phát hành, chỉ có MỘT bản) → ARCHIVED (bản cũ).
 * Lịch của từng học viên (StudyPlan) luôn được dựng từ bản lộ trình này qua preview().
 *
 * Hai nhóm hàm:
 *  - Dựng lịch:  preview(), minimumDays()  → gọi RoadmapSketch (công thức lịch).
 *  - Sửa bản lộ trình (chỉ Content Manager, chỉ bản DRAFT): createDraft, saveSettings, move, remove, add,
 *    activateDirectly (phát hành). Mọi thao tác đều ghi nhật ký qua AdminSystemService.
 */
@Service
public class ProgramRoadmapService {

    public static final String APPROVAL_TARGET = "PROGRAM";  // loại đối tượng trong yêu cầu duyệt
    public static final String REQ_PUBLISH = "PUBLISH_PROGRAM";  // loại yêu cầu: phát hành bản lộ trình

    private final ProgramVersionRepository programs;
    private final ProgramVersionItemRepository items;
    private final QuestionTemplateRepository templates;
    private final ApprovalService approvals;
    private final AdminSystemService audit;

    public ProgramRoadmapService(ProgramVersionRepository programs, ProgramVersionItemRepository items,
                                 QuestionTemplateRepository templates, ApprovalService approvals,
                                 AdminSystemService audit) {
        this.programs = programs;
        this.items = items;
        this.templates = templates;
        this.approvals = approvals;
        this.audit = audit;
    }

    /**
     * Mọi bản lộ trình, bản mới nhất trước (màn hình danh sách của Content Manager).
     */
    public List<ProgramVersion> list() {
        return programs.findAllByOrderByIdDesc();
    }

    /**
     * Bản đang phát hành (PUBLISHED) mới nhất; chưa có thì null. Học viên chỉ tạo được lịch khi có bản này.
     */
    public ProgramVersion published() {
        return programs.findFirstByStatusOrderByIdDesc(ProgramStatus.PUBLISHED).orElse(null);
    }

    /**
     * Bản nháp hoặc bản đang chờ duyệt (nếu có) – mỗi lúc chỉ được có một bản đang sửa.
     */
    public ProgramVersion openCopy() {
        return programs.findFirstByStatusInOrderByIdDesc(List.of(ProgramStatus.DRAFT, ProgramStatus.PENDING_APPROVAL))
                .orElse(null);
    }

    /**
     * Số dạng câu của từng bản lộ trình: id bản → số dạng.
     */
    public Map<Long, Long> itemCounts() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : items.countByProgram()) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return counts;
    }

    /**
     * Tìm bản lộ trình theo id; không có → "Không tìm thấy bản lộ trình."
     */
    public ProgramVersion get(Long id) {
        return programs.findById(id).orElseThrow(() -> new ExamDomainException("Không tìm thấy bản lộ trình."));
    }

    /**
     * Danh sách dạng câu của một bản lộ trình (kèm thông tin khuôn câu QuestionTemplate).
     */
    public List<ProgramVersionItem> itemsOf(Long programId) {
        return items.findWithTemplate(programId);
    }

    /**
     * Dạng câu còn thêm được vào lộ trình của một track:
     * cùng track, không phải Viết, cho phép dùng trong lộ trình, đang ACTIVE, chưa có trong bản; xếp theo thứ tự danh mục.
     */
    public List<QuestionTemplate> addable(Track track, List<ProgramVersionItem> current) {
        Set<Long> used = new HashSet<>();
        for (ProgramVersionItem item : current) {
            if (item.getTemplate().getTrack() == track) used.add(item.getTemplate().getId());
        }
        Map<String, Integer> rank = catalogRank();
        return templates.findAll().stream()
                .filter(t -> t.getTrack() == track && t.getSkill() != Skill.WRITING && t.isAllowRoadmap())
                .filter(t -> t.getStatus() == TemplateStatus.ACTIVE)
                .filter(t -> !used.contains(t.getId()))
                .sorted(Comparator.comparingInt(t -> rank.getOrDefault(t.getCode(), 1000)))
                .toList();
    }

    /**
     * Dựng lịch với số bài mặc định 2/ngày (tham số này công thức hiện không dùng).
     */
    public RoadmapSketch.Result preview(ProgramVersion program, Track track, int days) {
        return preview(program, track, days, 2);
    }

    /**
     * [3.3.3 bước 19–24] DỰNG LỊCH CHO MỘT TRACK từ bản lộ trình.
     *  1. Lấy dạng câu của bản lộ trình thuộc đúng track (TOPIK I / II), giữ thứ tự Content Manager sắp.
     *     (Dạng Viết không có ở đây vì add() đã chặn từ lúc thêm.)
     *  2. Không có dạng nào → báo lỗi, yêu cầu liên hệ quản lý nội dung.
     *  3. Gọi RoadmapSketch.build() với mốc ôn, số lần học mỗi dạng, tỉ lệ 3 chặng của bản lộ trình.
     * Lưu ý: ở đây TypeRef tạo không kèm kỹ năng, nên kỹ năng được đoán từ mã dạng (mã như "TPL1-LIS-02" có "LIS" → Nghe).
     */
    public RoadmapSketch.Result preview(ProgramVersion program, Track track, int days, int perDay) {
        List<RoadmapSketch.TypeRef> types = itemsOf(program.getId()).stream()
                .filter(i -> i.getTemplate().getTrack() == track)
                .map(i -> new RoadmapSketch.TypeRef(i.getTemplate().getCode(), i.getTemplate().getName()))
                .toList();
        if (types.isEmpty()) {
            throw new ExamDomainException("Bản lộ trình " + program.getVersionCode() + " chưa có dạng câu "
                    + track.getLabel() + ". Vui lòng liên hệ quản lý nội dung để kiểm tra bản đã phát hành.");
        }
        return RoadmapSketch.build(types, days, perDay, ProgramRules.reviews(program.getReviewOffsets()),

                program.getSessionsPerType(), ProgramRules.phases(program.getPhaseSplit()));
    }

    /**
     * Số ngày tối thiểu để lịch của track này đủ chỗ cho mọi dạng (RoadmapSketch.minimumDays).
     */
    public int minimumDays(ProgramVersion program, Track track) {
        return RoadmapSketch.minimumDays(typesOf(program, track), ProgramRules.reviews(program.getReviewOffsets()),
                program.getSessionsPerType(), ProgramRules.phases(program.getPhaseSplit()));
    }

    /**
     * Dạng câu của track (bỏ dạng Viết) kèm kỹ năng thật – dùng cho minimumDays().
     */
    private List<RoadmapSketch.TypeRef> typesOf(ProgramVersion program, Track track) {
        return itemsOf(program.getId()).stream()
                .filter(i -> i.getTemplate().getTrack() == track)
                .filter(i -> i.getTemplate().getSkill() != Skill.WRITING)
                .map(i -> new RoadmapSketch.TypeRef(i.getTemplate().getCode(), i.getTemplate().getName(),
                        i.getTemplate().getSkill().name()))
                .toList();
    }

    /**
     * Tạo bản nháp mới bằng cách nhân bản bản đang phát hành (cả tham số lẫn danh sách dạng).
     * Chặn nếu đã có một bản nháp / bản chờ duyệt, hoặc chưa có bản phát hành nào.
     */
    @Transactional
    public ProgramVersion createDraft(Actor actor) {
        requireContent(actor);
        if (programs.existsByStatusIn(List.of(ProgramStatus.DRAFT, ProgramStatus.PENDING_APPROVAL))) {
            throw new ExamDomainException("Đã có một bản nháp hoặc bản đang chờ duyệt. Hãy sửa bản đó trước.");
        }
        ProgramVersion src = programs.findFirstByStatusOrderByIdDesc(ProgramStatus.PUBLISHED)
                .orElseThrow(() -> new ExamDomainException("Chưa có bản đang phát hành để nhân ra bản nháp."));
        ProgramVersion copy = copyOf(src, actor.userId());
        for (ProgramVersionItem item : itemsOf(src.getId())) {
            ProgramVersionItem row = new ProgramVersionItem();
            row.setProgram(copy);
            row.setTemplate(item.getTemplate());
            row.setOrderNo(item.getOrderNo());
            items.save(row);
        }
        log(actor, "CREATE_PROGRAM_DRAFT", "Tạo bản nháp " + copy.getVersionCode() + " từ " + src.getVersionCode(), "/content/roadmap/" + copy.getId());
        return copy;
    }

    /**
     * Lưu tham số bản nháp: ghi chú, mốc ôn, tỉ lệ chặng, số lần học mỗi dạng, số câu mỗi bài, số câu ôn tuần.
     * ProgramRules kiểm định dạng và giới hạn trước khi lưu.
     */
    @Transactional
    public void saveSettings(Long id, String note, String reviewOffsets, String phaseSplit,
                             int sessions, int questions, int weekly, Actor actor) {
        ProgramVersion program = editable(id, actor);
        int[] reviews = ProgramRules.reviews(reviewOffsets);
        int[] phases = ProgramRules.phases(phaseSplit);
        ProgramRules.checkCounts(sessions, questions, weekly, reviews);
        program.setNote(blankToNull(note));
        program.setReviewOffsets(ProgramRules.join(reviews));
        program.setPhaseSplit(ProgramRules.join(phases));
        program.setSessionsPerType(sessions);
        program.setQuestionsPerSession(questions);
        program.setWeeklyReviewQuestions(weekly);
        log(actor, "UPDATE_PROGRAM", program.getVersionCode() + ": mốc ôn " + program.getReviewOffsets()
                + ", chặng " + program.getPhaseSplit() + ", " + sessions + " lần/dạng, " + questions + " câu/bài", "/content/roadmap/" + program.getId());
    }

    /**
     * Đổi thứ tự một dạng câu trong cột của track: delta −1 = lên, +1 = xuống (đổi orderNo với dạng kề bên).
     */
    @Transactional
    public void move(Long programId, Long itemId, int delta, Actor actor) {
        editable(programId, actor);
        if (delta != -1 && delta != 1) return;
        List<ProgramVersionItem> all = itemsOf(programId);
        ProgramVersionItem item = findItem(all, itemId);
        Track track = item.getTemplate().getTrack();
        List<ProgramVersionItem> column = all.stream()
                .filter(i -> i.getTemplate().getTrack() == track)
                .sorted(Comparator.comparingInt(ProgramVersionItem::getOrderNo))
                .toList();
        int index = column.indexOf(item);
        int target = index + delta;
        if (index < 0 || target < 0 || target >= column.size()) return;
        ProgramVersionItem neighbor = column.get(target);
        int order = item.getOrderNo();
        item.setOrderNo(neighbor.getOrderNo());
        neighbor.setOrderNo(order);
        log(actor, "MOVE_PROGRAM_ITEM", item.getTemplate().getCode() + (delta < 0 ? " lên" : " xuống"), "/content/roadmap/" + programId);
    }

    /**
     * Gỡ một dạng câu khỏi bản nháp.
     */
    @Transactional
    public void remove(Long programId, Long itemId, Actor actor) {
        editable(programId, actor);
        ProgramVersionItem item = findItem(itemsOf(programId), itemId);
        String code = item.getTemplate().getCode();
        items.delete(item);
        log(actor, "REMOVE_PROGRAM_ITEM", "Gỡ " + code + " khỏi lộ trình", "/content/roadmap/" + programId);
    }

    /**
     * Thêm một dạng câu vào cuối bản nháp.
     * Chặn: dạng Viết hoặc dạng không cho dùng trong lộ trình, dạng không ACTIVE, dạng đã có.
     */
    @Transactional
    public void add(Long programId, Long templateId, Actor actor) {
        ProgramVersion program = editable(programId, actor);
        QuestionTemplate template = templates.findById(templateId)
                .orElseThrow(() -> new ExamDomainException("Không tìm thấy dạng câu."));
        if (template.getSkill() == Skill.WRITING || !template.isAllowRoadmap()) {
            throw new ExamDomainException("Dạng Viết không xếp vào lịch học theo ngày.");
        }
        if (template.getStatus() != TemplateStatus.ACTIVE) {
            throw new ExamDomainException("Chỉ thêm được dạng đang dùng.");
        }
        List<ProgramVersionItem> current = itemsOf(programId);
        boolean exists = current.stream().anyMatch(i -> i.getTemplate().getId().equals(templateId));
        if (exists) throw new ExamDomainException("Dạng này đã có trong lộ trình.");
        int next = current.stream().mapToInt(ProgramVersionItem::getOrderNo).max().orElse(0) + 1;
        ProgramVersionItem row = new ProgramVersionItem();
        row.setProgram(program);
        row.setTemplate(template);
        row.setOrderNo(next);
        items.save(row);
        log(actor, "ADD_PROGRAM_ITEM", "Thêm " + template.getCode() + " vào " + program.getVersionCode(), "/content/roadmap/" + program.getId());
    }

    /**
     * Nút "Phát hành": hiện phát hành thẳng (không qua Admin duyệt) – gọi activateDirectly().
     */
    @Transactional
    public void submitForPublish(Long id, Actor actor) {
        activateDirectly(id, actor);
    }

    /**
     * Phát hành bản nháp.
     * Kiểm: có ít nhất một dạng; mỗi track (TOPIK I, TOPIK II) đều có dạng; tham số hợp lệ.
     * Bản đang phát hành cũ → ARCHIVED; bản này → PUBLISHED. Lịch học viên dựng lại theo bản mới ở lần mở trang tiếp theo.
     */
    @Transactional
    public void activateDirectly(Long id, Actor actor) {
        ProgramVersion program = editable(id, actor);
        List<ProgramVersionItem> rows = itemsOf(id);
        if (rows.isEmpty()) throw new ExamDomainException("Lộ trình chưa có dạng nào.");
        for (Track track : Track.values()) {
            boolean any = rows.stream().anyMatch(i -> i.getTemplate().getTrack() == track && i.getTemplate().getSkill() != Skill.WRITING);
            if (!any) throw new ExamDomainException(track.getLabel() + " chưa có dạng nào trong lộ trình.");
        }
        ProgramRules.checkCounts(program.getSessionsPerType(), program.getQuestionsPerSession(),
                program.getWeeklyReviewQuestions(), ProgramRules.reviews(program.getReviewOffsets()));
        ProgramRules.phases(program.getPhaseSplit());

        for (ProgramVersion other : programs.findByStatus(ProgramStatus.PUBLISHED)) {
            if (!other.getId().equals(program.getId())) other.setStatus(ProgramStatus.ARCHIVED);
        }
        program.setStatus(ProgramStatus.PUBLISHED);
        program.setPublishedAt(LocalDateTime.now());
        program.setPendingAction(null);
        program.setApprovalRequestId(null);
        programs.save(program);
        log(actor, "PUBLISH_PROGRAM", "Content Manager kích hoạt phát hành " + program.getVersionCode(), "/content/roadmap/" + program.getId());
    }

    /**
     * Nhận kết quả Admin duyệt (luồng duyệt cũ): từ chối → bản trở lại DRAFT; đồng ý → phát hành, lưu trữ bản cũ.
     * Chỉ xử lý yêu cầu có loại PROGRAM.
     */
    @EventListener
    @Transactional
    public void onApprovalDecided(ApprovalDecidedEvent ev) {
        ApprovalRequestDTO req = ev.request();
        if (!APPROVAL_TARGET.equals(req.getTargetType()) || req.getTargetId() == null) return;
        ProgramVersion program = get(req.getTargetId());
        if (program.getStatus() != ProgramStatus.PENDING_APPROVAL) {
            throw new ExamDomainException("Bản " + program.getVersionCode() + " không còn chờ duyệt.");
        }
        Actor admin = new Actor(ev.decidedBy() == null ? "Admin" : ev.decidedBy(), Actor.ROLE_ADMIN);
        program.setPendingAction(null);
        program.setApprovalRequestId(null);
        if (!ev.approved()) {
            program.setStatus(ProgramStatus.DRAFT);
            log(admin, "REJECT_PROGRAM_PUBLISH", "Từ chối phát hành " + program.getVersionCode()
                    + (ev.note() != null ? " — " + ev.note() : ""));
            return;
        }
        for (ProgramVersion other : programs.findByStatus(ProgramStatus.PUBLISHED)) {
            if (!other.getId().equals(program.getId())) other.setStatus(ProgramStatus.ARCHIVED);
        }
        program.setStatus(ProgramStatus.PUBLISHED);
        program.setPublishedAt(LocalDateTime.now());
        log(admin, "PUBLISH_PROGRAM", "Phát hành " + program.getVersionCode());
    }

    /**
     * Tạo bản ProgramVersion mới (DRAFT, mã kế tiếp) chép tham số của bản nguồn.
     */
    private ProgramVersion copyOf(ProgramVersion src, Long creatorId) {
        ProgramVersion copy = new ProgramVersion();
        copy.setVersionCode(nextCode());
        copy.setNote(src.getNote());
        copy.setStatus(ProgramStatus.DRAFT);
        copy.setReviewOffsets(src.getReviewOffsets());
        copy.setWeeklyReviewQuestions(src.getWeeklyReviewQuestions());
        copy.setPhaseSplit(src.getPhaseSplit());
        copy.setSessionsPerType(src.getSessionsPerType());
        copy.setQuestionsPerSession(src.getQuestionsPerSession());
        copy.setCreatedBy(creatorId);
        return programs.save(copy);
    }

    /**
     * Mã bản tiếp theo: tìm số lớn nhất trong các mã "vN" rồi +1 (v1, v2, v3…).
     */
    private String nextCode() {
        int max = 0;
        for (ProgramVersion program : programs.findAll()) {
            String code = program.getVersionCode();
            if (code != null && code.matches("v\\d+")) {
                max = Math.max(max, Integer.parseInt(code.substring(1)));
            }
        }
        return "v" + (max + 1);
    }

    /**
     * Kiểm được sửa: người làm là Content Manager và bản đang là DRAFT (bản chờ duyệt / phát hành / lưu trữ thì không sửa được).
     */
    private ProgramVersion editable(Long id, Actor actor) {
        requireContent(actor);
        ProgramVersion program = get(id);
        if (program.getStatus() == ProgramStatus.PENDING_APPROVAL) {
            // Đã bỏ luồng Admin duyệt: bản "chờ duyệt" cũ được đưa về nháp để Content Manager sửa / kích hoạt trực tiếp.
            program.setStatus(ProgramStatus.DRAFT);
            program.setPendingAction(null);
            program.setApprovalRequestId(null);
        }
        if (program.getStatus() != ProgramStatus.DRAFT) {
            throw new ExamDomainException("Chỉ sửa được bản nháp. Hãy tạo bản nháp từ bản đang phát hành.");
        }
        return program;
    }

    /**
     * Tìm một dòng dạng câu theo id trong danh sách; không có → lỗi.
     */
    private static ProgramVersionItem findItem(List<ProgramVersionItem> rows, Long itemId) {
        return rows.stream().filter(i -> i.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> new ExamDomainException("Không tìm thấy dạng trong lộ trình."));
    }

    /**
     * Chỉ Content Manager được sửa lộ trình (Admin chỉ xem và duyệt).
     */
    private static void requireContent(Actor actor) {
        if (actor == null || !actor.isContentManager()) {
            throw new ExamDomainException("Chỉ Content Manager được sửa lộ trình (Admin chỉ xem và duyệt).");
        }
    }

    /**
     * Chuỗi rỗng / toàn khoảng trắng → null.
     */
    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Thứ tự chuẩn của các khuôn câu trong danh mục: mã → vị trí (để sắp xếp danh sách dạng thêm được).
     */
    private static Map<String, Integer> catalogRank() {
        Map<String, Integer> rank = new HashMap<>();
        int index = 0;
        for (QuestionTemplateCatalog.Seed seed : QuestionTemplateCatalog.all()) {
            rank.put(seed.code(), index++);
        }
        return rank;
    }

    /**
     * Ghi nhật ký thao tác không kèm đường dẫn.
     */
    private void log(Actor actor, String action, String details) {
        log(actor, action, details, null);
    }

    /**
     * Ghi nhật ký thao tác (đối tượng PROGRAM) kèm đường dẫn tới bản lộ trình.
     */
    private void log(Actor actor, String action, String details, String targetUrl) {
        audit.logAction(actor.name(), actor.role(), action, "PROGRAM", details, "127.0.0.1", targetUrl);
    }
}
