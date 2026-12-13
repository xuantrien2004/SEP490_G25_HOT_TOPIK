package com.hottopik.service.exam; // gói chứa các service nghiệp vụ đề thi / lộ trình

import com.hottopik.entity.exam.ProgramVersion; // entity bản lộ trình (ProgramVersion) do Content Manager phát hành
import com.hottopik.entity.exam.QuestionTemplate; // entity dạng câu hỏi (QuestionTemplate): code, tên, kỹ năng, track
import com.hottopik.entity.exam.StudyPlan; // entity lịch học của từng học viên (bảng StudyPlan)
import com.hottopik.entity.exam.Track; // enum cấp thi TOPIK_I / TOPIK_II
import com.hottopik.repository.exam.QuestionTemplateRepository; // repository đọc danh sách QuestionTemplate
import com.hottopik.repository.exam.StudyPlanRepository; // repository đọc/ghi StudyPlan theo email học viên
import org.springframework.stereotype.Service; // đánh dấu class là Spring bean (@Service)
import org.springframework.transaction.annotation.Transactional; // @Transactional: gom thao tác DB vào 1 giao dịch

import java.time.LocalDate; // ngày hiện tại / ngày bắt đầu lịch
import java.time.format.DateTimeFormatter; // định dạng ngày "dd/MM" để hiển thị
import java.time.temporal.ChronoUnit; // tính số ngày giữa 2 mốc (ChronoUnit.DAYS.between)
import java.util.ArrayList; // danh sách động
import java.util.HashSet; // tập hợp không trùng (key bài đã làm)
import java.util.LinkedHashMap; // Map giữ thứ tự chèn (dữ liệu gửi ra view)
import java.util.List; // kiểu List
import java.util.Map; // kiểu Map
import java.util.Set; // kiểu Set
import java.util.TreeSet; // tập đã sắp xếp (doneKeys theo thứ tự)

// Lịch học của người học, dựng từ bản lộ trình đang phát hành tại lúc tạo.
// Gọi từ RoadmapController (/lo-trinh), LearnerController (trang chủ học viên), PlacementController (sau thi xếp lớp), PracticeController (đánh dấu bài đã làm).
// ===== LearnerRoadmapService: LỊCH HỌC CỦA NGƯỜI HỌC =====
@Service // Spring tạo 1 instance và inject vào các controller trên
public class LearnerRoadmapService { // khai báo class service

    private static final Set<Integer> MINUTES = Set.of(10, 15, 20, 30, 45, 60); // các mức phút/ngày hợp lệ, dùng ở open() và reshape()
    private static final DateTimeFormatter DAY_LABEL = DateTimeFormatter.ofPattern("dd/MM"); // định dạng nhãn ngày "dd/MM", dùng ở view() và rhythmOffer()

    private final StudyPlanRepository plans; // repo StudyPlan (bảng lịch học của học viên)
    private final ProgramRoadmapService programs; // service bản lộ trình: published(), preview(), get(), itemsOf(), minimumDays()
    private final QuestionTemplateRepository templates; // repo QuestionTemplate, dùng trong view() để lấy tên/kỹ năng của dạng

    // ===== CONSTRUCTOR =====
    // Spring tự truyền 3 dependency vào (constructor injection)
    public LearnerRoadmapService(StudyPlanRepository plans, ProgramRoadmapService programs, // nhận repo lịch + service lộ trình
                                 QuestionTemplateRepository templates) { // và repo dạng câu hỏi
        this.plans = plans; // gán repo lịch vào field
        this.programs = programs; // gán service lộ trình vào field
        this.templates = templates; // gán repo dạng câu hỏi vào field
    }

    // ===== TÌM LỊCH CỦA HỌC VIÊN =====
    // Gọi từ RoadmapController; cũng gọi nội bộ ở ensure()
    public StudyPlan find(String owner) { // owner = email học viên lấy từ session
        return plans.findByOwnerEmail(owner).orElse(null); // SELECT StudyPlan theo ownerEmail; không có thì trả null → StudyPlanRepository.findByOwnerEmail() dòng 14
    }

    // ===== ĐẢM BẢO HỌC VIÊN CÓ LỊCH =====
    // Gọi từ LearnerController (trang chủ) và RoadmapController
    // Tạo lịch nếu học viên chưa có. 60 ngày không đủ chỗ thì lấy số ngày ít nhất của công thức.
    @Transactional // chạy trong 1 transaction (có thể ghi DB qua open())
    public StudyPlan ensure(String owner, Track track) { // owner = email, track = cấp thi học viên
        StudyPlan existing = find(owner); // gọi find() phía trên để tìm lịch cũ → LearnerRoadmapService.find() dòng 47
        if (existing != null) return existing; // đã có lịch thì trả luôn, không tạo mới
        int days = Math.max(60, minimumDays(track)); // số ngày = max(60, số ngày tối thiểu của công thức) -> gọi minimumDays() → LearnerRoadmapService.minimumDays() dòng 203
        return open(owner, track, days, 20); // gọi open() tạo lịch mới với 20 phút/ngày mặc định → LearnerRoadmapService.open() dòng 79
    }

    // ===== LẤY BẢN LỘ TRÌNH ĐANG PHÁT HÀNH =====
    // Gọi từ RoadmapController (hiển thị phiên bản / kiểm tra đã có bản phát hành chưa)
    public ProgramVersion published() {
        return programs.published(); // chuyển tiếp sang ProgramRoadmapService.published() dòng 43 (có thể null)
    }

    // ===== XEM TRƯỚC LỊCH (CHƯA LƯU) =====
    // Gọi từ RoadmapController khi học viên chọn số ngày để xem thử lịch
    public RoadmapSketch.Result preview(Track track, int days) {
        ProgramVersion program = requirePublished(); // lấy bản đang phát hành, không có thì ném lỗi (requirePublished bên dưới) → LearnerRoadmapService.requirePublished() dòng 577
        int safeDays = normalizeDays(days); // chuẩn hoá số ngày (31..200) qua normalizeDays() → LearnerRoadmapService.normalizeDays() dòng 630
        return programs.preview(program, track, safeDays); // gọi ProgramRoadmapService.preview() dòng 95 dựng lịch theo công thức RoadmapSketch
    }

    // ===== TẠO / TẠO LẠI LỊCH HỌC =====
    // Gọi từ ensure(), RoadmapController (tạo lịch), PlacementController (sau thi xếp lớp)
    @Transactional // ghi DB trong 1 transaction
    public StudyPlan open(String owner, Track track, int days, int minutes) { // owner = email, track = cấp thi, days = số ngày, minutes = phút/ngày
        if (owner == null || owner.isBlank()) { // không có email học viên
            throw new ExamDomainException("Chưa xác định được tài khoản học viên."); // báo lỗi nghiệp vụ, controller bắt và hiện thông báo
        }
        if (!MINUTES.contains(minutes)) { // phút/ngày không nằm trong MINUTES
            throw new ExamDomainException("Chọn 10, 15, 20, 30, 45 hoặc 60 phút mỗi ngày."); // báo lỗi chọn sai số phút
        }
        ProgramVersion program = requirePublished(); // bản lộ trình đang phát hành (bắt buộc phải có) → LearnerRoadmapService.requirePublished() dòng 577
        int safeDays = normalizeDays(days); // chuẩn hoá số ngày → LearnerRoadmapService.normalizeDays() dòng 630
        int perDay = lessonsFor(program, track, safeDays); // số bài mới/ngày, gọi lessonsFor() (cũng kiểm tra lịch đủ dạng) → LearnerRoadmapService.lessonsFor() dòng 210

        StudyPlan plan = plans.findByOwnerEmail(owner).orElseGet(StudyPlan::new); // lấy lịch cũ nếu có, không thì tạo StudyPlan mới (mỗi học viên 1 lịch) → StudyPlanRepository.findByOwnerEmail() dòng 14
        plan.setOwnerEmail(owner); // lưu email chủ lịch
        plan.setProgramId(program.getId()); // lưu id bản lộ trình dùng để dựng lịch
        plan.setVersionCode(program.getVersionCode()); // lưu mã phiên bản (hiển thị cho học viên)
        plan.setTrack(track); // lưu cấp thi
        plan.setTotalDays(safeDays); // lưu tổng số ngày
        plan.setItemsPerDay(perDay); // lưu số bài mới mỗi ngày
        plan.setMinutesPerDay(minutes); // lưu phút học mỗi ngày
        plan.setStartDate(LocalDate.now()); // ngày bắt đầu = hôm nay
        plan.setDoneKeys(null); // xoá danh sách bài đã làm (lịch mới bắt đầu lại)
        return plans.save(plan); // INSERT/UPDATE StudyPlan và trả về controller
    }

    // ===== ĐIỀU CHỈNH LỊCH (GIỮ TIẾN ĐỘ) =====
    // Gọi từ RoadmapController khi học viên đổi số ngày / phút / cấp thi
    // Người học đổi số ngày, phút hoặc cấp TOPIK.
    // Lịch dựng lại theo bản Content Manager đang phát hành. Bài đã làm mà vẫn còn trên lịch mới được giữ.
    @Transactional // ghi DB trong 1 transaction
    public StudyPlan reshape(String owner, Track track, int days, int minutes) { // tham số giống open() nhưng giữ lại bài đã làm
        if (!MINUTES.contains(minutes)) { // kiểm tra phút/ngày hợp lệ
            throw new ExamDomainException("Chọn 10, 15, 20, 30, 45 hoặc 60 phút mỗi ngày."); // ném lỗi nếu sai
        }
        StudyPlan plan = plans.findByOwnerEmail(owner) // tìm lịch hiện có của học viên → StudyPlanRepository.findByOwnerEmail() dòng 14
                .orElseThrow(() -> new ExamDomainException("Bạn chưa có lộ trình để điều chỉnh.")); // chưa có lịch thì không điều chỉnh được
        ProgramVersion program = requirePublished(); // bản lộ trình đang phát hành → LearnerRoadmapService.requirePublished() dòng 577
        int safeDays = normalizeDays(days); // chuẩn hoá số ngày → LearnerRoadmapService.normalizeDays() dòng 630
        int perDay = lessonsFor(program, track, safeDays); // số bài mới/ngày theo lịch mới (lessonsFor) → LearnerRoadmapService.lessonsFor() dòng 210
        String kept = remapDone(plan, program, track, safeDays); // gọi remapDone(): ánh xạ bài đã làm từ lịch cũ sang vị trí trên lịch mới → LearnerRoadmapService.remapDone() dòng 587
        plan.setProgramId(program.getId()); // cập nhật id bản lộ trình mới
        plan.setVersionCode(program.getVersionCode()); // cập nhật mã phiên bản
        plan.setTrack(track); // cập nhật cấp thi
        plan.setTotalDays(safeDays); // cập nhật tổng số ngày
        plan.setItemsPerDay(perDay); // cập nhật số bài/ngày
        plan.setMinutesPerDay(minutes); // cập nhật phút/ngày
        plan.setDoneKeys(kept); // lưu các key bài đã làm còn giữ được (startDate không đổi)
        return plans.save(plan); // UPDATE StudyPlan
    }

    // ===== KHÔI PHỤC NHỊP HỌC SAU KHI NGHỈ =====
    // Gọi từ RoadmapController khi học viên bấm "Khôi phục nhịp học"
    // Dời ngày bắt đầu để ngày đầu của chuỗi nghỉ trùng hôm nay.
    // Bài đã làm trước chuỗi nghỉ giữ nguyên số ngày trên lịch.
    @Transactional // ghi DB trong 1 transaction
    public StudyPlan restoreRhythm(String owner) { // owner = email học viên
        StudyPlan plan = plans.findByOwnerEmail(owner) // tìm lịch của học viên → StudyPlanRepository.findByOwnerEmail() dòng 14
                .orElseThrow(() -> new ExamDomainException("Bạn chưa có lộ trình để khôi phục nhịp học.")); // chưa có lịch thì báo lỗi
        RhythmOffer offer = rhythmOffer(plan); // gọi rhythmOffer() tính chuỗi ngày nghỉ gần nhất → LearnerRoadmapService.rhythmOffer() dòng 147
        if (offer == null) { // không có chuỗi nghỉ >= 3 ngày
            throw new ExamDomainException("Chưa cần khôi phục nhịp học."); // thì không cần khôi phục
        }
        plan.setStartDate(plan.getStartDate().plusDays(offer.days())); // dời startDate thêm đúng số ngày nghỉ -> lịch lùi lại
        return plans.save(plan); // UPDATE StudyPlan
    }

    // ===== GỢI Ý KHÔI PHỤC NHỊP (bản tự dựng lịch) =====
    // Gọi từ restoreRhythm() phía trên
    // Chuỗi ngày nghỉ sát hôm nay. Hiện gợi ý khi có ít nhất 3 ngày có bài mà chưa làm.
    public RhythmOffer rhythmOffer(StudyPlan plan) {
        return rhythmOffer(plan, view(plan)); // dựng lịch bằng view() rồi gọi bản rhythmOffer(plan, schedule) bên dưới → LearnerRoadmapService.rhythmOffer() dòng 154 → LearnerRoadmapService.view() dòng 233
    }

    // ===== GỢI Ý KHÔI PHỤC NHỊP (dùng lịch đã dựng sẵn) =====
    // Gọi từ RoadmapController (đã có schedule từ view() nên không dựng lại)
    @SuppressWarnings("unchecked") // bỏ cảnh báo ép kiểu List<Map> từ Object
    public RhythmOffer rhythmOffer(StudyPlan plan, Map<String, Object> schedule) { // schedule = Map do view() trả về
        int calendarDay = (int) ChronoUnit.DAYS.between(plan.getStartDate(), LocalDate.now()) + 1; // ngày thứ mấy theo lịch = số ngày từ startDate tới hôm nay + 1
        if (calendarDay <= 1) return null; // mới ngày đầu thì chưa thể nghỉ
        List<Map<String, Object>> days = (List<Map<String, Object>>) schedule.get("days"); // danh sách ngày của lịch (key "days" do view() tạo)
        Set<String> done = new HashSet<>(); // tập key bài đã làm dạng "ngày:vị trí"
        for (Object key : (List<?>) schedule.get("done")) done.add(String.valueOf(key)); // đổ key "done" của view() vào tập

        int missedStudy = 0; // đếm số ngày có bài mà bỏ không làm
        int first = -1; // ngày đầu tiên của chuỗi nghỉ
        int lessons = 0; // tổng số bài trong chuỗi nghỉ
        int lastPlanDay = Math.min(calendarDay - 1, plan.getTotalDays()); // ngày cuối cần xét = hôm qua (không vượt tổng số ngày)
        for (int day = lastPlanDay; day >= 1; day--) { // duyệt lùi từ hôm qua về ngày 1
            List<Map<String, Object>> slots = (List<Map<String, Object>>) days.get(day - 1).get("slots"); // các bài của ngày đó (index day-1)
            if (slots == null || slots.isEmpty()) continue; // ngày không có bài thì bỏ qua (không tính là nghỉ)
            boolean studied = false; // cờ: ngày này đã làm ít nhất 1 bài chưa
            for (int slot = 0; slot < slots.size(); slot++) { // duyệt từng vị trí bài trong ngày
                if (done.contains(day + ":" + slot)) { // key "ngày:vị trí" có trong danh sách đã làm
                    studied = true; // đánh dấu ngày có học
                    break; // thoát vòng vị trí
                }
            }
            if (studied) break; // gặp ngày có học thì chuỗi nghỉ dừng lại
            missedStudy++; // tăng số ngày nghỉ
            first = day; // lùi mốc ngày đầu chuỗi nghỉ
            lessons += slots.size(); // cộng số bài bị bỏ
        }
        if (missedStudy < 3 || first < 1) return null; // nghỉ ít hơn 3 ngày thì không gợi ý

        int span = calendarDay - first; // số ngày cần dời = từ ngày đầu chuỗi nghỉ tới hôm nay
        LocalDate start = plan.getStartDate(); // ngày bắt đầu hiện tại
        LocalDate currentEnd = start.plusDays(plan.getTotalDays() - 1L); // ngày kết thúc hiện tại = start + totalDays - 1
        return new RhythmOffer( // trả record RhythmOffer cho view hiển thị
                span, // số ngày dời
                lessons, // số bài bị dời
                start.plusDays(first - 1L).format(DAY_LABEL), // nhãn ngày bắt đầu nghỉ
                LocalDate.now().minusDays(1).format(DAY_LABEL), // nhãn hôm qua (ngày cuối nghỉ)
                currentEnd.format(DAY_LABEL), // ngày kết thúc lịch hiện tại
                currentEnd.plusDays(span).format(DAY_LABEL)); // ngày kết thúc sau khi dời
    }

    // ===== RECORD RhythmOffer =====
    // Dữ liệu gợi ý khôi phục nhịp, tạo ở rhythmOffer(), đọc ở restoreRhythm() và RoadmapController
    // Số ngày nghỉ, số bài bị dời, và ngày kết thúc trước / sau khi khôi phục.
    public record RhythmOffer(int days, int lessons, String fromLabel, String toLabel, // days = số ngày dời, lessons = số bài, fromLabel/toLabel = khoảng nghỉ
                              String currentEnd, String nextEnd) {} // currentEnd/nextEnd = ngày kết thúc trước/sau khi dời

    // ===== SỐ NGÀY TỐI THIỂU CỦA LỊCH =====
    // Gọi từ ensure() và RoadmapController (giới hạn ô chọn số ngày)
    // Ít ngày nhất mà vẫn còn một ngày học mới trước hạn ôn.
    public int minimumDays(Track track) {
        return programs.minimumDays(requirePublished(), track); // chuyển sang ProgramRoadmapService.minimumDays() dòng 117 với bản đang phát hành → LearnerRoadmapService.requirePublished() dòng 577
    }

    // ===== Hàm phụ: SỐ BÀI MỚI MỖI NGÀY =====
    // Gọi từ open() và reshape()
    // Số bài mới ở các ngày học mới đầu. Lịch dài thì là 1.
    int lessonsFor(ProgramVersion program, Track track, int days) { // package-private để test gọi được
        RoadmapSketch.Result preview = programs.preview(program, track, days); // dựng lịch thử qua ProgramRoadmapService.preview() dòng 95
        if (!RoadmapSketch.incomplete(preview, program.getSessionsPerType()).isEmpty()) { // RoadmapSketch.incomplete() dòng 107: còn dạng nào chưa đủ số buổi không
            throw new ExamDomainException("Với " + days + " ngày, lịch chưa bao hết dạng " + track.getLabel() + "."); // số ngày quá ít, lịch không chứa hết các dạng -> báo lỗi
        }
        return preview.baseQuota(); // baseQuota = số bài mới mỗi ngày của công thức
    }

    // ===== THỨ TỰ CÁC DẠNG TRONG LỘ TRÌNH =====
    // Gọi từ RoadmapController để hiện danh sách dạng theo thứ tự học
    public List<String> typeOrder(Track track) {
        ProgramVersion program = requirePublished(); // bản lộ trình đang phát hành → LearnerRoadmapService.requirePublished() dòng 577
        List<String> names = new ArrayList<>(); // danh sách tên dạng trả về
        for (var item : programs.itemsOf(program.getId())) { // duyệt từng mục (ProgramItem) của bản lộ trình → ProgramRoadmapService.itemsOf() dòng 72
            if (item.getTemplate().getTrack() == track && item.getTemplate().getSkill() != com.hottopik.entity.exam.Skill.WRITING) { // chỉ lấy dạng đúng cấp thi và không phải Viết
                names.add(item.getTemplate().getName()); // thêm tên dạng vào danh sách
            }
        }
        return names; // trả danh sách tên dạng
    }

    // ===== DỰNG DỮ LIỆU LỊCH ĐỂ HIỂN THỊ =====
    // Gọi từ RoadmapController (trang /lo-trinh), todayBoard() và rhythmOffer()
    public Map<String, Object> view(StudyPlan plan) { // plan = lịch đã lưu của học viên
        ProgramVersion program = programOf(plan); // lấy đúng bản lộ trình lúc tạo lịch qua programOf() → LearnerRoadmapService.programOf() dòng 567
        RoadmapSketch.Result schedule = programs.preview(program, plan.getTrack(), plan.getTotalDays()); // dựng lại lịch theo công thức (ngày, pha, bài) qua ProgramRoadmapService.preview() dòng 95
        Map<String, QuestionTemplate> byCode = new LinkedHashMap<>(); // map code dạng -> QuestionTemplate để tra tên/kỹ năng
        for (QuestionTemplate template : templates.findAll()) { // đọc toàn bộ dạng câu hỏi từ DB
            byCode.put(template.getCode(), template); // đưa vào map theo code
        }

        List<Map<String, Object>> phases = new ArrayList<>(); // danh sách các pha (giai đoạn) của lịch
        for (RoadmapSketch.Phase phase : schedule.phases()) { // duyệt từng pha do RoadmapSketch tạo
            Map<String, Object> row = new LinkedHashMap<>(); // 1 dòng pha cho view
            row.put("name", phase.name()); // tên pha
            row.put("from", phase.fromDay()); // từ ngày
            row.put("to", phase.toDay()); // đến ngày
            row.put("days", phase.days()); // số ngày của pha → RoadmapSketch.Phase.days() dòng 50
            phases.add(row); // thêm vào danh sách pha
        }

        List<Map<String, Object>> days = new ArrayList<>(); // danh sách các ngày của lịch
        for (RoadmapSketch.DayPlan day : schedule.days()) { // duyệt từng ngày do RoadmapSketch tạo
            List<Map<String, Object>> slots = new ArrayList<>(); // các bài trong ngày
            for (RoadmapSketch.Slot slot : day.slots()) { // duyệt từng bài (slot) của ngày
                Map<String, Object> item = slotView(slot, program, byCode); // chuyển slot thành Map hiển thị qua slotView() → LearnerRoadmapService.slotView() dòng 541
                item.put("track", plan.getTrack().name()); // gắn cấp thi để practiceHref() dựng link
                item.put("href", practiceHref(item)); // link mở bài luyện / bài thi qua practiceHref() → LearnerRoadmapService.practiceHref() dòng 429
                slots.add(item); // thêm bài vào ngày
            }
            Map<String, Object> row = new LinkedHashMap<>(); // 1 dòng ngày cho view
            row.put("day", day.day()); // số thứ tự ngày
            row.put("week", day.week()); // tuần thứ mấy
            row.put("phase", day.phase()); // thuộc pha nào
            row.put("date", plan.getStartDate().plusDays(day.day() - 1L).format(DAY_LABEL)); // ngày thật = startDate + (day-1), dạng dd/MM
            row.put("slots", slots); // các bài của ngày
            days.add(row); // thêm vào danh sách ngày
        }

        Map<String, Object> view = new LinkedHashMap<>(); // Map tổng trả cho controller / template Thymeleaf
        view.put("track", plan.getTrack().getLabel()); // nhãn cấp thi (TOPIK I / II)
        view.put("version", plan.getVersionCode()); // mã phiên bản lộ trình
        view.put("minutes", plan.getMinutesPerDay()); // phút/ngày
        view.put("itemsPerDay", schedule.baseQuota()); // số bài mới/ngày theo công thức
        view.put("totalDays", plan.getTotalDays()); // tổng số ngày
        view.put("today", todayIndex(plan)); // hôm nay là ngày thứ mấy, gọi todayIndex() → LearnerRoadmapService.todayIndex() dòng 640
        view.put("sessions", program.getSessionsPerType()); // số buổi mỗi dạng (từ bản lộ trình)
        view.put("questions", program.getQuestionsPerSession()); // số câu mỗi buổi
        view.put("phases", phases); // danh sách pha
        view.put("days", days); // danh sách ngày
        view.put("done", new ArrayList<>(doneKeys(plan))); // danh sách key bài đã làm, gọi doneKeys() → LearnerRoadmapService.doneKeys() dòng 649
        view.put("unplaced", schedule.unplaced()); // các dạng không xếp được vào lịch
        view.put("newCount", schedule.newCount()); // số bài mới
        view.put("reviewCount", schedule.reviewCount()); // số bài ôn
        view.put("miniCount", schedule.miniCount()); // số mini test
        view.put("fullCount", schedule.fullCount()); // số full test
        return view; // trả Map cho nơi gọi
    }

    // ===== BẢNG VIỆC HÔM NAY (TRANG CHỦ HỌC VIÊN) =====
    // Gọi từ LearnerController (trang chủ học viên)
    // Việc của đúng ngày hôm nay: bài trong ngày, bài làm bù và tuần đang học.
    public Map<String, Object> todayBoard(StudyPlan plan, String learnerName) { // plan = lịch học, learnerName = tên hiển thị (từ givenName())
        Map<String, Object> schedule = view(plan); // dựng toàn bộ lịch bằng view() → LearnerRoadmapService.view() dòng 233
        int today = (int) schedule.get("today"); // hôm nay là ngày thứ mấy (key "today")
        @SuppressWarnings("unchecked") // bỏ cảnh báo ép kiểu
        List<Map<String, Object>> days = (List<Map<String, Object>>) schedule.get("days"); // danh sách ngày của lịch
        Set<String> done = new java.util.HashSet<>(); // tập key bài đã làm
        for (Object key : (List<?>) schedule.get("done")) done.add(String.valueOf(key)); // đổ key "done" vào tập

        Map<String, Object> todayDay = days.get(today - 1); // dữ liệu ngày hôm nay (index today-1)
        List<Map<String, Object>> lessons = new ArrayList<>(); // danh sách bài hôm nay cho view
        int doneToday = 0; // đếm số bài đã làm hôm nay
        @SuppressWarnings("unchecked") // bỏ cảnh báo ép kiểu
        List<Map<String, Object>> todaySlots = (List<Map<String, Object>>) todayDay.get("slots"); // các bài của hôm nay
        for (int i = 0; i < todaySlots.size(); i++) { // duyệt từng bài hôm nay
            Map<String, Object> slot = todaySlots.get(i); // bài thứ i
            boolean finished = done.contains(today + ":" + i); // đã làm nếu key "today:i" có trong tập
            if (finished) doneToday++; // tăng đếm bài đã làm
            lessons.add(lessonRow(today, i, slot, finished, "Hôm nay")); // tạo dòng bài qua lessonRow() với nhãn "Hôm nay" → LearnerRoadmapService.lessonRow() dòng 410
        }

        Map<String, Object> makeup = null; // bài làm bù đầu tiên (hiện nổi bật)
        int makeupCount = 0; // tổng số bài cần làm bù
        for (Map<String, Object> day : days) { // duyệt các ngày trước hôm nay
            int dayNo = (int) day.get("day"); // số thứ tự ngày
            if (dayNo >= today) break; // tới hôm nay thì dừng
            @SuppressWarnings("unchecked") // bỏ cảnh báo ép kiểu
            List<Map<String, Object>> slots = (List<Map<String, Object>>) day.get("slots"); // các bài của ngày đó
            for (int i = 0; i < slots.size(); i++) { // duyệt từng bài
                if (done.contains(dayNo + ":" + i)) continue; // đã làm thì bỏ qua
                makeupCount++; // chưa làm -> tăng số bài làm bù
                if (makeup == null) makeup = lessonRow(dayNo, i, slots.get(i), false, "Làm bù"); // lấy bài làm bù đầu tiên qua lessonRow() nhãn "Làm bù" → LearnerRoadmapService.lessonRow() dòng 410
            }
        }

        int week = (int) todayDay.get("week"); // tuần đang học (tuần của hôm nay)
        List<Map<String, Object>> weekCells = new ArrayList<>(); // các ô ngày của tuần cho thanh tiến độ
        int weekDone = 0; // số bài đã làm trong tuần
        int weekTotal = 0; // tổng số bài trong tuần
        int weekLate = 0; // số bài trễ (ngày đã qua chưa làm)
        int weekAhead = 0; // số bài của ngày sau hôm nay chưa làm
        for (Map<String, Object> day : days) { // duyệt các ngày
            if ((int) day.get("week") != week) continue; // chỉ lấy ngày thuộc tuần hiện tại
            int dayNo = (int) day.get("day"); // số thứ tự ngày
            @SuppressWarnings("unchecked") // bỏ cảnh báo ép kiểu
            List<Map<String, Object>> slots = (List<Map<String, Object>>) day.get("slots"); // các bài của ngày
            boolean anyOpen = false; // ngày còn bài chưa làm
            boolean anyDone = false; // ngày có bài đã làm
            int finishedOnDay = 0; // số bài đã làm trong ngày
            for (int i = 0; i < slots.size(); i++) { // duyệt từng bài
                weekTotal++; // tăng tổng bài tuần
                boolean finished = done.contains(dayNo + ":" + i); // bài đã làm chưa
                if (finished) { // nếu finished
                    weekDone++; // tăng bài đã làm tuần
                    anyDone = true; // đánh dấu ngày có làm
                    finishedOnDay++; // tăng số bài đã làm trong ngày
                } else { // trường hợp còn lại
                    anyOpen = true; // đánh dấu ngày còn bài
                    if (dayNo < today) weekLate++; // ngày đã qua -> bài trễ
                    else if (dayNo > today) weekAhead++; // ngày sau -> bài trước hạn
                }
            }
            Map<String, Object> cell = new LinkedHashMap<>(); // 1 ô ngày cho view
            cell.put("day", dayNo); // số thứ tự ngày
            cell.put("label", "N" + dayNo); // nhãn "N" + số ngày
            cell.put("done", finishedOnDay); // số bài đã làm
            cell.put("total", slots.size()); // tổng số bài
            String state = "ahead"; // trạng thái mặc định: ngày sắp tới
            if (dayNo == today) state = "today"; // là hôm nay
            else if (slots.isEmpty()) state = "empty"; // ngày không có bài
            else if (!anyOpen && anyDone) state = "done"; // làm hết bài
            else if (dayNo < today && anyOpen) state = "makeup"; // ngày đã qua còn bài -> cần làm bù
            cell.put("state", state); // lưu trạng thái để CSS tô màu
            weekCells.add(cell); // thêm ô vào tuần
        }

        int totalDays = plan.getTotalDays(); // tổng số ngày của lịch
        int studied = 0; // số ngày có học ít nhất 1 bài
        for (Map<String, Object> day : days) { // duyệt mọi ngày
            int dayNo = (int) day.get("day"); // số thứ tự ngày
            @SuppressWarnings("unchecked") // bỏ cảnh báo ép kiểu
            List<Map<String, Object>> slots = (List<Map<String, Object>>) day.get("slots"); // các bài của ngày
            for (int i = 0; i < slots.size(); i++) { // duyệt từng bài
                if (done.contains(dayNo + ":" + i)) { // có bài đã làm
                    studied++; // tăng số ngày có học
                    break; // chỉ cần 1 bài là đủ, thoát vòng
                }
            }
        }
        Map<String, Object> weak = weakest(days, done, today, (int) schedule.get("sessions")); // tìm dạng yếu nhất qua weakest() → LearnerRoadmapService.weakest() dòng 458

        Map<String, Object> board = new LinkedHashMap<>(); // Map trả cho LearnerController -> template trang chủ
        board.put("name", learnerName); // tên học viên
        board.put("track", schedule.get("track")); // nhãn cấp thi
        board.put("day", today); // ngày thứ mấy
        board.put("date", todayDay.get("date")); // nhãn ngày dd/MM
        board.put("week", week); // tuần hiện tại
        board.put("phase", todayDay.get("phase")); // pha hiện tại
        board.put("minutes", plan.getMinutesPerDay()); // phút/ngày
        board.put("lessons", lessons); // danh sách bài hôm nay
        board.put("doneToday", doneToday); // số bài đã làm hôm nay
        board.put("totalToday", lessons.size()); // tổng số bài hôm nay
        board.put("makeup", makeup); // bài làm bù đầu tiên (có thể null)
        board.put("makeupCount", makeupCount); // tổng số bài làm bù
        board.put("weekCells", weekCells); // các ô ngày trong tuần
        board.put("weekDone", weekDone); // số bài đã làm trong tuần
        board.put("weekTotal", weekTotal); // tổng số bài trong tuần
        board.put("weekLate", weekLate); // số bài trễ trong tuần
        board.put("weekAhead", weekAhead); // số bài trước hạn trong tuần
        board.put("daysLeft", Math.max(0, totalDays - today)); // số ngày còn lại
        board.put("percent", totalDays == 0 ? 0 : (today - 1) * 100 / totalDays); // phần trăm tiến độ theo ngày
        board.put("studiedDays", studied); // số ngày có học
        board.put("weak", weak); // dạng yếu nhất (có thể null)
        board.put("totalDays", totalDays); // tổng số ngày
        return board; // trả bảng cho controller
    }

    // ===== Hàm phụ: DÒNG BÀI HỌC CHO VIEW =====
    // Gọi từ todayBoard() (bài hôm nay và bài làm bù)
    private static Map<String, Object> lessonRow(int day, int slot, Map<String, Object> source, // day/slot = vị trí bài, source = Map slot do view() tạo
                                                boolean finished, String action) { // finished = đã làm chưa, action = nhãn nút
        Map<String, Object> row = new LinkedHashMap<>(); // Map 1 dòng bài
        row.put("day", day); // ngày
        row.put("slot", slot); // vị trí trong ngày
        row.put("label", source.get("label")); // nhãn "Bài mới"/"Ôn lần n"/"Mini test"
        row.put("title", source.get("title")); // tiêu đề
        row.put("name", source.get("name")); // tên dạng
        row.put("kind", source.get("kind")); // loại slot NEW/REVIEW/MINI/FULL
        row.put("done", finished); // đã làm chưa
        row.put("action", action); // nhãn hành động
        String href = String.valueOf(source.get("href")); // link gốc do practiceHref() tạo
        if (href.startsWith("/practice/prepare?")) href += "&day=" + day + "&slot=" + slot; // link luyện tập thì gắn thêm day/slot để PracticeController đánh dấu xong
        row.put("href", href); // lưu link
        return row; // trả dòng
    }

    // ===== Hàm phụ: TẠO LINK MỞ BÀI =====
    // Gọi từ view() và weakest()
    private static String practiceHref(Map<String, Object> slot) { // slot = Map bài (kind, track, name, code)
        String kind = String.valueOf(slot.get("kind")); // loại bài
        String track = String.valueOf(slot.get("track")); // cấp thi
        if ("MINI".equals(kind) || "FULL".equals(kind)) { // mini test hoặc full test -> mở trang thi
            String examKind = "FULL".equals(kind) ? "full" // full test -> kind=full
                    : (String.valueOf(slot.get("name")).contains("Đọc") ? "reading" : "listening"); // mini test: tên có "Đọc" thì reading, không thì listening
            return "/exam?track=" + ("TOPIK_I".equals(track) ? "I" : "II") + "&kind=" + examKind; // link tới /exam (LearnerExamController) theo cấp I / II
        }
        List<String> types = QuestionTemplateCatalog.typeCodes(String.valueOf(slot.get("code"))); // lấy mã dạng luyện tập theo code dạng (QuestionTemplateCatalog.typeCodes() dòng 145)
        if (types.isEmpty()) return "/practice?track=" + url(track); // không có mã dạng thì mở trang /practice chung → LearnerRoadmapService.url() dòng 512
        return "/practice/prepare?typeCode=" + url(types.get(0)); // link tới /practice/prepare (PracticeController) với typeCode đầu tiên → LearnerRoadmapService.url() dòng 512
    }

    // ===== KIỂM TRA BÀI LUYỆN KHỚP VỊ TRÍ TRÊN LỊCH =====
    // Gọi từ PracticeController trước khi gọi setDone() sau khi nộp bài luyện
    // Chỉ tính bài luyện cho đúng dạng đang có ở vị trí đó trong lịch hiện tại.
    @Transactional(readOnly = true) // chỉ đọc DB
    public boolean matchesPracticeSlot(String owner, int day, int slot, String typeCode) { // owner = email, day/slot = vị trí trên lịch, typeCode = dạng vừa luyện
        StudyPlan plan = plans.findByOwnerEmail(owner).orElse(null); // tìm lịch của học viên → StudyPlanRepository.findByOwnerEmail() dòng 14
        if (plan == null) return false; // không có lịch thì không khớp
        RoadmapSketch.Result schedule = programs.preview(programOf(plan), plan.getTrack(), plan.getTotalDays()); // dựng lại lịch theo bản đã lưu → ProgramRoadmapService.preview() dòng 95 → LearnerRoadmapService.programOf() dòng 567
        RoadmapSketch.DayPlan dayPlan = schedule.days().stream().filter(d -> d.day() == day).findFirst().orElse(null); // lấy đúng ngày day
        if (dayPlan == null || slot < 0 || slot >= dayPlan.slots().size()) return false; // không có ngày hoặc vị trí ngoài phạm vi -> không khớp
        String code = dayPlan.slots().get(slot).code(); // code dạng ở vị trí đó
        return code != null && code.equals(QuestionTemplateCatalog.templateCode(typeCode)); // khớp nếu code dạng của typeCode trùng code ở vị trí (QuestionTemplateCatalog.templateCode() dòng 139)
    }

    // ===== Hàm phụ: TÌM DẠNG YẾU NHẤT =====
    // Gọi từ todayBoard()
    private static Map<String, Object> weakest(List<Map<String, Object>> days, Set<String> done, // days = lịch từ view(), done = key đã làm
                                              int today, int sessions) { // today = ngày hiện tại, sessions = số buổi mỗi dạng
        Map<String, int[]> counts = new LinkedHashMap<>(); // code dạng -> [số buổi đã làm, số buổi đã tới hạn]
        Map<String, String> titles = new LinkedHashMap<>(); // code dạng -> tiêu đề
        Map<String, String> opens = new LinkedHashMap<>(); // code dạng -> link bài chưa làm đầu tiên
        for (Map<String, Object> day : days) { // duyệt các ngày
            if ((int) day.get("day") > today) break; // chỉ xét tới hôm nay
            @SuppressWarnings("unchecked") // bỏ cảnh báo ép kiểu
            List<Map<String, Object>> slots = (List<Map<String, Object>>) day.get("slots"); // các bài của ngày
            for (int i = 0; i < slots.size(); i++) { // duyệt từng bài
                Map<String, Object> slot = slots.get(i); // bài thứ i
                if (slot.get("code") == null) continue; // mini/full test không có code dạng -> bỏ qua
                String code = String.valueOf(slot.get("code")); // code dạng
                counts.computeIfAbsent(code, k -> new int[2]); // tạo bộ đếm nếu chưa có
                counts.get(code)[1]++; // tăng số buổi đã tới hạn
                if (done.contains(day.get("day") + ":" + i)) counts.get(code)[0]++; // đã làm -> tăng số buổi đã làm
                else opens.putIfAbsent(code, practiceHref(slot)); // chưa làm -> nhớ link bài đầu tiên chưa làm → LearnerRoadmapService.practiceHref() dòng 429
                titles.putIfAbsent(code, String.valueOf(slot.get("title"))); // nhớ tiêu đề dạng
            }
        }
        String chosen = null; // code dạng được chọn
        double worst = 2; // tỉ lệ thấp nhất (bắt đầu = 2 > mọi tỉ lệ)
        for (Map.Entry<String, int[]> entry : counts.entrySet()) { // duyệt từng dạng
            int[] pair = entry.getValue(); // cặp [đã làm, tới hạn]
            if (pair[0] >= sessions) continue; // đã đủ số buổi thì không tính là yếu
            double ratio = pair[1] == 0 ? 1 : (double) pair[0] / pair[1]; // tỉ lệ hoàn thành
            if (chosen == null || ratio < worst) { // thấp hơn tỉ lệ đang giữ
                worst = ratio; // cập nhật tỉ lệ thấp nhất
                chosen = entry.getKey(); // chọn dạng này
            }
        }
        if (chosen == null) return null; // không có dạng yếu
        int[] pair = counts.get(chosen); // cặp số của dạng được chọn
        Map<String, Object> weak = new LinkedHashMap<>(); // Map dạng yếu cho view
        weak.put("title", titles.get(chosen)); // tiêu đề
        weak.put("done", pair[0]); // số buổi đã làm
        weak.put("seen", pair[1]); // số buổi đã tới hạn
        weak.put("sessions", sessions); // tổng số buổi cần
        weak.put("percent", pair[1] == 0 ? 0 : pair[0] * 100 / pair[1]); // phần trăm hoàn thành
        weak.put("href", opens.getOrDefault(chosen, "/lo-trinh")); // link luyện, không có thì về /lo-trinh
        return weak; // trả dạng yếu
    }

    // ===== LẤY TÊN GỌI NGẮN =====
    // Gọi từ LearnerController và RoadmapController để chào học viên
    public static String givenName(String fullName) { // fullName = họ tên đầy đủ của user
        if (fullName == null || fullName.isBlank()) return "bạn"; // chưa có tên thì gọi "bạn"
        String[] parts = fullName.trim().split("\\s+"); // tách họ tên theo khoảng trắng
        if (parts.length >= 3) return parts[parts.length - 2] + " " + parts[parts.length - 1]; // từ 3 chữ trở lên lấy 2 chữ cuối (vd "Thu Hà")
        return parts[parts.length - 1]; // còn lại lấy chữ cuối
    }

    // ===== Hàm phụ: MÃ HOÁ URL =====
    // Gọi từ practiceHref()
    private static String url(String text) {
        return java.net.URLEncoder.encode(text, java.nio.charset.StandardCharsets.UTF_8); // encode chuỗi UTF-8 để đặt vào query string
    }

    // ===== ĐÁNH DẤU BÀI ĐÃ LÀM / CHƯA LÀM =====
    // Gọi từ RoadmapController (bấm tick) và PracticeController (sau khi nộp bài luyện khớp vị trí)
    @Transactional // ghi DB trong 1 transaction
    public List<String> setDone(String owner, int day, int slot, boolean done) { // owner = email, day/slot = vị trí, done = true đánh dấu / false bỏ đánh dấu
        StudyPlan plan = plans.findByOwnerEmail(owner) // tìm lịch của học viên → StudyPlanRepository.findByOwnerEmail() dòng 14
                .orElseThrow(() -> new ExamDomainException("Bạn chưa có lộ trình.")); // chưa có lịch thì báo lỗi
        RoadmapSketch.Result schedule = programs.preview(programOf(plan), plan.getTrack(), plan.getTotalDays()); // dựng lại lịch để kiểm tra vị trí hợp lệ → ProgramRoadmapService.preview() dòng 95 → LearnerRoadmapService.programOf() dòng 567
        RoadmapSketch.DayPlan dayPlan = schedule.days().stream() // tìm ngày day
                .filter(d -> d.day() == day) // lọc đúng số ngày
                .findFirst() // lấy ngày đầu tiên khớp
                .orElseThrow(() -> new ExamDomainException("Không có ngày này trong lộ trình.")); // không có thì báo lỗi
        if (slot < 0 || slot >= dayPlan.slots().size()) { // vị trí ngoài phạm vi
            throw new ExamDomainException("Ngày này không có bài ở vị trí đó."); // báo lỗi
        }
        Set<String> keys = doneKeys(plan); // tập key đã làm hiện tại, gọi doneKeys() → LearnerRoadmapService.doneKeys() dòng 649
        String key = day + ":" + slot; // key "ngày:vị trí"
        if (done) keys.add(key); // đánh dấu -> thêm key
        else keys.remove(key); // bỏ đánh dấu -> xoá key
        plan.setDoneKeys(keys.isEmpty() ? null : String.join(",", keys)); // lưu lại dạng chuỗi "1:0,2:1"; rỗng thì null
        plans.save(plan); // UPDATE StudyPlan
        return new ArrayList<>(keys); // trả danh sách key mới cho controller (trả JSON)
    }

    // ===== Hàm phụ: SLOT -> MAP HIỂN THỊ =====
    // Gọi từ view()
    private Map<String, Object> slotView(RoadmapSketch.Slot slot, ProgramVersion program, // slot = bài trong lịch, program = bản lộ trình
                                         Map<String, QuestionTemplate> byCode) { // byCode = map code -> QuestionTemplate
        Map<String, Object> row = new LinkedHashMap<>(); // Map dòng bài
        row.put("kind", slot.kind()); // loại bài NEW/REVIEW/MINI/FULL
        row.put("code", slot.code()); // code dạng (null với mini/full)
        row.put("repetition", slot.repetition()); // lần ôn thứ mấy
        if ("MINI".equals(slot.kind()) || "FULL".equals(slot.kind())) { // mini test / full test
            row.put("name", slot.name()); // tên bài
            row.put("title", slot.name()); // tiêu đề
            row.put("skill", "FULL".equals(slot.kind()) ? "Thi" : "Mini"); // kỹ năng hiển thị
            row.put("label", "FULL".equals(slot.kind()) ? "Full test" : "Mini test"); // nhãn hiển thị
            return row; // trả luôn, không cần tra dạng
        }
        QuestionTemplate template = slot.code() == null ? null : byCode.get(slot.code()); // tra QuestionTemplate theo code
        String skill = template == null ? "" : template.getSkill().getLabel(); // nhãn kỹ năng (Nghe/Đọc/...)
        String name = template == null || template.getName() == null ? slot.name() : template.getName(); // tên dạng, không có thì dùng tên trong slot
        row.put("name", name); // tên
        row.put("title", name); // tiêu đề
        row.put("skill", skill); // kỹ năng
        row.put("label", "NEW".equals(slot.kind()) ? "Bài mới" : "Ôn lần " + slot.repetition()); // nhãn "Bài mới" hoặc "Ôn lần n"
        row.put("questions", program.getQuestionsPerSession()); // số câu mỗi buổi
        return row; // trả dòng
    }

    // ===== Hàm phụ: BẢN LỘ TRÌNH CỦA LỊCH =====
    // Gọi từ view(), matchesPracticeSlot(), setDone(), remapDone()
    private ProgramVersion programOf(StudyPlan plan) {
        try { // thử lấy bản lộ trình theo id đã lưu
            return programs.get(plan.getProgramId()); // ProgramRoadmapService.get() dòng 66 ném lỗi nếu không còn
        } catch (ExamDomainException e) { // bản đã bị xoá
            throw new ExamDomainException("Bản lộ trình này không còn. Hãy tạo lộ trình mới."); // báo học viên tạo lịch mới
        }
    }

    // ===== Hàm phụ: BẮT BUỘC CÓ BẢN PHÁT HÀNH =====
    // Gọi từ preview(), open(), reshape(), minimumDays(), typeOrder()
    private ProgramVersion requirePublished() {
        ProgramVersion program = programs.published(); // lấy bản đang phát hành → ProgramRoadmapService.published() dòng 43
        if (program == null) { // chưa có bản nào
            throw new ExamDomainException("Content Manager chưa phát hành lộ trình. Học viên chưa tạo được lịch."); // báo lỗi chưa tạo được lịch
        }
        return program; // trả bản đang phát hành
    }

    // ===== Hàm phụ: GIỮ BÀI ĐÃ LÀM KHI ĐỔI LỊCH =====
    // Gọi từ reshape()
    private String remapDone(StudyPlan plan, ProgramVersion nextProgram, Track nextTrack, int nextDays) { // plan = lịch cũ, next* = thông số lịch mới
        RoadmapSketch.Result previous; // lịch cũ dựng lại
        try { // thử dựng lịch cũ
            previous = programs.preview(programOf(plan), plan.getTrack(), plan.getTotalDays()); // dựng theo bản lộ trình cũ → ProgramRoadmapService.preview() dòng 95 → LearnerRoadmapService.programOf() dòng 567
        } catch (ExamDomainException e) { // bản cũ không còn
            return null; // thì không giữ được bài nào
        }
        RoadmapSketch.Result next = programs.preview(nextProgram, nextTrack, nextDays); // dựng lịch mới → ProgramRoadmapService.preview() dòng 95
        return remapDoneKeys(plan, previous, next); // gọi remapDoneKeys() ánh xạ cũ -> mới → LearnerRoadmapService.remapDoneKeys() dòng 600
    }

    // ===== Hàm phụ: ÁNH XẠ KEY BÀI ĐÃ LÀM =====
    // Gọi từ remapDone(); static package-private để test gọi trực tiếp
    static String remapDoneKeys(StudyPlan plan, RoadmapSketch.Result previous, RoadmapSketch.Result next) { // previous = lịch cũ, next = lịch mới
        Set<String> done = doneKeys(plan); // key đã làm trên lịch cũ → LearnerRoadmapService.doneKeys() dòng 649
        Set<String> identities = new java.util.LinkedHashSet<>(); // "danh tính" các bài đã làm (code#lần ôn)
        for (RoadmapSketch.DayPlan day : previous.days()) { // duyệt các ngày lịch cũ
            List<RoadmapSketch.Slot> slots = day.slots(); // các bài của ngày
            for (int i = 0; i < slots.size(); i++) { // duyệt từng bài
                if (done.contains(day.day() + ":" + i)) identities.add(identity(slots.get(i))); // đã làm -> lưu danh tính qua identity() → LearnerRoadmapService.identity() dòng 622
            }
        }
        if (identities.isEmpty()) return null; // không có bài nào đã làm
        List<String> kept = new ArrayList<>(); // key mới được giữ
        for (RoadmapSketch.DayPlan day : next.days()) { // duyệt các ngày lịch mới
            List<RoadmapSketch.Slot> slots = day.slots(); // các bài của ngày
            for (int i = 0; i < slots.size(); i++) { // duyệt từng bài
                if (identities.contains(identity(slots.get(i)))) kept.add(day.day() + ":" + i); // cùng danh tính -> giữ, ghi key theo vị trí mới → LearnerRoadmapService.identity() dòng 622
            }
        }
        return kept.isEmpty() ? null : String.join(",", kept); // trả chuỗi key mới hoặc null
    }

    // ===== Hàm phụ: DANH TÍNH 1 BÀI =====
    // Gọi từ remapDoneKeys()
    private static String identity(RoadmapSketch.Slot slot) {
        if ("MINI".equals(slot.kind())) return "MINI#" + slot.repetition(); // mini test: MINI#lần
        if ("FULL".equals(slot.kind())) return "FULL#" + slot.repetition(); // full test: FULL#lần
        return slot.code() + "#" + slot.repetition(); // bài dạng: code#lần ôn
    }

    // ===== Hàm phụ: CHUẨN HOÁ SỐ NGÀY =====
    // Gọi từ preview(), open(), reshape()
    private static int normalizeDays(int days) {
        if (days == 30) days = 31; // chọn 30 ngày thì đổi thành 31
        if (days < 31 || days > 200) { // ngoài khoảng 31..200
            throw new ExamDomainException("Lộ trình từ 31 đến 200 ngày."); // báo lỗi
        }
        return days; // trả số ngày hợp lệ
    }

    // ===== Hàm phụ: HÔM NAY LÀ NGÀY THỨ MẤY =====
    // Gọi từ view()
    static int todayIndex(StudyPlan plan) {
        long passed = ChronoUnit.DAYS.between(plan.getStartDate(), LocalDate.now()); // số ngày từ startDate tới hôm nay
        int today = (int) passed + 1; // cộng 1 vì ngày đầu là ngày 1
        if (today < 1) return 1; // chưa tới ngày bắt đầu -> ngày 1
        return Math.min(today, plan.getTotalDays()); // không vượt tổng số ngày
    }

    // ===== Hàm phụ: ĐỌC KEY BÀI ĐÃ LÀM =====
    // Gọi từ view(), setDone(), remapDoneKeys()
    private static Set<String> doneKeys(StudyPlan plan) {
        Set<String> keys = new TreeSet<>(); // TreeSet để key có thứ tự
        if (plan.getDoneKeys() == null || plan.getDoneKeys().isBlank()) return keys; // chưa có gì thì trả tập rỗng
        for (String part : plan.getDoneKeys().split(",")) { // tách chuỗi "1:0,2:1" theo dấu phẩy
            if (!part.isBlank()) keys.add(part.trim()); // bỏ phần rỗng, cắt khoảng trắng
        }
        return keys; // trả tập key
    }

    // ===== CHUYỂN CHUỖI SANG Track =====
    // Gọi từ RoadmapController (đọc tham số form track)
    public static Track trackOf(String raw) { // raw = giá trị form
        if ("TOPIK_I".equalsIgnoreCase(raw) || "TOPIK I".equalsIgnoreCase(raw)) return Track.TOPIK_I; // "TOPIK_I" / "TOPIK I" -> TOPIK_I
        if ("TOPIK_II".equalsIgnoreCase(raw) || "TOPIK II".equalsIgnoreCase(raw)) return Track.TOPIK_II; // "TOPIK_II" / "TOPIK II" -> TOPIK_II
        throw new ExamDomainException("Chọn TOPIK I hoặc TOPIK II."); // giá trị khác -> báo lỗi
    }
}
