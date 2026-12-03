package com.hottopik.service.exam;

import com.hottopik.entity.exam.ProgramVersion;
import com.hottopik.entity.exam.QuestionTemplate;
import com.hottopik.entity.exam.StudyPlan;
import com.hottopik.entity.exam.Track;
import com.hottopik.repository.exam.QuestionTemplateRepository;
import com.hottopik.repository.exam.StudyPlanRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * ===================================================================================
 * LEARNER ROADMAP SERVICE – LỊCH HỌC CÁ NHÂN CỦA TỪNG HỌC VIÊN (UC-07, UC-08, UC-09, UC-11)
 * ===================================================================================
 * Mỗi học viên có MỘT StudyPlan (bảng study_plans, khóa duy nhất là email). StudyPlan chỉ lưu THAM SỐ:
 *  bản lộ trình (programId, versionCode), track, số ngày, phút/ngày, ngày bắt đầu, và doneKeys
 *  (danh sách ô đã học dạng "ngày:ô", ví dụ "1:0,2:0,5:1").
 * Lịch từng ngày KHÔNG lưu trong CSDL: mỗi lần cần, lịch được DỰNG LẠI từ bản lộ trình bằng
 *  programs.preview() → RoadmapSketch. Nhờ vậy cùng tham số luôn ra cùng một lịch.
 *
 * Bản đồ hàm → sơ đồ Report 4:
 *  - open()          : tạo lịch mới                            (3.2.6 / 3.2.7 bước 19–27)
 *  - view()          : dựng dữ liệu trang lộ trình              (3.3.2, 3.3.3)
 *  - todayBoard()    : bảng việc hôm nay                        (3.3.2)
 *  - setDone()       : tích / bỏ tích một ô bài                 (3.3.5)
 *  - rhythmOffer()   : phát hiện chuỗi nghỉ ≥ 3 ngày            (3.3.6 chặng 1)
 *  - restoreRhythm() : dời ngày bắt đầu để học tiếp             (3.3.6 chặng 2)
 *  - reshape()       : đổi số ngày / phút / track, giữ tiến độ  (3.3.4)
 */
@Service
public class LearnerRoadmapService {

    private static final Set<Integer> MINUTES = Set.of(10, 15, 20, 30, 45, 60);  // số phút/ngày được chọn
    private static final DateTimeFormatter DAY_LABEL = DateTimeFormatter.ofPattern("dd/MM");  // định dạng ngày hiển thị, ví dụ 05/12

    private final StudyPlanRepository plans;  // bảng study_plans
    private final ProgramRoadmapService programs;  // bản lộ trình đã phát hành + dựng lịch
    private final QuestionTemplateRepository templates;  // tên / kỹ năng của dạng câu để hiển thị

    public LearnerRoadmapService(StudyPlanRepository plans, ProgramRoadmapService programs,
                                 QuestionTemplateRepository templates) {
        this.plans = plans;
        this.programs = programs;
        this.templates = templates;
    }

    /**
     * Lịch của học viên theo email; chưa có thì null.
     */
    public StudyPlan find(String owner) {
        return plans.findByOwnerEmail(owner).orElse(null);
    }

    /**
     * Tạo lịch nếu học viên chưa có: lấy 60 ngày, hoặc số ngày tối thiểu của công thức nếu 60 ngày không đủ chỗ; 20 phút/ngày.
     */
    @Transactional
    public StudyPlan ensure(String owner, Track track) {
        StudyPlan existing = find(owner);
        if (existing != null) return existing;
        int days = Math.max(60, minimumDays(track));
        return open(owner, track, days, 20);
    }

    /**
     * Bản lộ trình đang phát hành (có thể null).
     */
    public ProgramVersion published() {
        return programs.published();
    }

    /**
     * Xem trước lịch theo bản đang phát hành với số ngày cho trước (chưa lưu gì).
     */
    public RoadmapSketch.Result preview(Track track, int days) {
        ProgramVersion program = requirePublished();
        int safeDays = normalizeDays(days);
        return programs.preview(program, track, safeDays);
    }

    /**
     * [3.2.6 / 3.2.7 bước 19–27] TẠO (hoặc GHI ĐÈ) LỊCH HỌC.
     *  1. Kiểm: có email; phút/ngày thuộc {10, 15, 20, 30, 45, 60}.
     *  2. Bắt buộc có bản lộ trình đã phát hành (requirePublished).
     *  3. normalizeDays(): 30 → 31, ngoài 31..200 → lỗi.
     *  4. lessonsFor(): dựng thử lịch, còn dạng chưa đủ số lần học → lỗi "lịch chưa bao hết dạng".
     *  5. Tìm lịch cũ theo email (mỗi học viên MỘT lịch), chưa có thì tạo mới; ghi tham số,
     *     ngày bắt đầu = hôm nay, xóa tiến độ cũ (doneKeys = null), rồi lưu.
     */
    @Transactional
    public StudyPlan open(String owner, Track track, int days, int minutes) {
        if (owner == null || owner.isBlank()) {
            throw new ExamDomainException("Chưa xác định được tài khoản học viên.");
        }
        if (!MINUTES.contains(minutes)) {
            throw new ExamDomainException("Chọn 10, 15, 20, 30, 45 hoặc 60 phút mỗi ngày.");
        }
        ProgramVersion program = requirePublished();
        int safeDays = normalizeDays(days);
        int perDay = lessonsFor(program, track, safeDays);

        // Mỗi email chỉ có một lịch: có rồi thì ghi đè, chưa có thì tạo mới
        StudyPlan plan = plans.findByOwnerEmail(owner).orElseGet(StudyPlan::new);
        plan.setOwnerEmail(owner);
        plan.setProgramId(program.getId());
        plan.setVersionCode(program.getVersionCode());
        plan.setTrack(track);
        plan.setTotalDays(safeDays);
        plan.setItemsPerDay(perDay);
        plan.setMinutesPerDay(minutes);
        plan.setStartDate(LocalDate.now());
        plan.setDoneKeys(null);  // lịch mới → xóa hết ô đã học
        return plans.save(plan);
    }

    /**
     * [3.3.4] ĐIỀU CHỈNH LỘ TRÌNH: học viên đổi số ngày, phút/ngày hoặc track.
     * Lịch dựng lại theo bản đang phát hành; ngày bắt đầu GIỮ NGUYÊN.
     * Tiến độ được giữ bằng remapDone(): bài đã học mà vẫn còn trên lịch mới thì vẫn tính là đã học.
     */
    @Transactional
    public StudyPlan reshape(String owner, Track track, int days, int minutes) {
        if (!MINUTES.contains(minutes)) {
            throw new ExamDomainException("Chọn 10, 15, 20, 30, 45 hoặc 60 phút mỗi ngày.");
        }
        StudyPlan plan = plans.findByOwnerEmail(owner)
                .orElseThrow(() -> new ExamDomainException("Bạn chưa có lộ trình để điều chỉnh."));
        ProgramVersion program = requirePublished();
        int safeDays = normalizeDays(days);
        int perDay = lessonsFor(program, track, safeDays);
        // Chuyển ô đã học từ lịch cũ sang vị trí mới trên lịch mới (theo "mã dạng#lần học")
        String kept = remapDone(plan, program, track, safeDays);
        plan.setProgramId(program.getId());
        plan.setVersionCode(program.getVersionCode());
        plan.setTrack(track);
        plan.setTotalDays(safeDays);
        plan.setItemsPerDay(perDay);
        plan.setMinutesPerDay(minutes);
        plan.setDoneKeys(kept);
        return plans.save(plan);
    }

    /**
     * [3.3.6 chặng 2] KHÔI PHỤC NHỊP HỌC sau chuỗi nghỉ.
     * Dời ngày bắt đầu thêm N ngày (N = offer.days()) để ngày đầu tiên bị bỏ trùng với hôm nay.
     * Bài đã học trước chuỗi nghỉ giữ nguyên số ngày trên lịch; ngày kết thúc lùi thêm N ngày.
     * Không có chuỗi nghỉ đủ dài → "Chưa cần khôi phục nhịp học."
     */
    @Transactional
    public StudyPlan restoreRhythm(String owner) {
        StudyPlan plan = plans.findByOwnerEmail(owner)
                .orElseThrow(() -> new ExamDomainException("Bạn chưa có lộ trình để khôi phục nhịp học."));
        RhythmOffer offer = rhythmOffer(plan);
        if (offer == null) {
            throw new ExamDomainException("Chưa cần khôi phục nhịp học.");
        }
        plan.setStartDate(plan.getStartDate().plusDays(offer.days()));  // dời ngày bắt đầu N ngày
        return plans.save(plan);
    }

    /**
     * Kiểm có cần gợi ý khôi phục nhịp không (tự dựng lịch rồi gọi hàm bên dưới).
     */
    public RhythmOffer rhythmOffer(StudyPlan plan) {
        return rhythmOffer(plan, view(plan));
    }

    /**
     * [3.3.6 chặng 1] PHÁT HIỆN CHUỖI NGHỈ sát hôm nay.
     *  - calendarDay = (hôm nay − ngày bắt đầu) + 1  (hôm nay là ngày thứ mấy của lịch).
     *  - Đi LÙI từ hôm qua (calendarDay − 1) về ngày 1; bỏ qua ngày trống (không có bài).
     *  - Gặp ngày có bài mà chưa tích ô nào → đếm missedStudy++, nhớ first = ngày đó, cộng số bài bị dời.
     *  - Gặp ngày đã học ít nhất một ô → dừng.
     *  - missedStudy ≥ 3 → trả gợi ý, số ngày dời N = calendarDay − first.
     * Ví dụ: bắt đầu 01/12, hôm nay 10/12 → calendarDay = 10; ngày 6–9 có bài mà bỏ (4 ngày),
     * ngày 5 đã học → first = 6, N = 10 − 6 = 4 → dời lịch 4 ngày.
     * @return null nếu chưa cần khôi phục
     */
    @SuppressWarnings("unchecked")
    public RhythmOffer rhythmOffer(StudyPlan plan, Map<String, Object> schedule) {
        // Hôm nay là ngày thứ mấy của lịch (ngày bắt đầu = ngày 1)
        int calendarDay = (int) ChronoUnit.DAYS.between(plan.getStartDate(), LocalDate.now()) + 1;
        if (calendarDay <= 1) return null;
        List<Map<String, Object>> days = (List<Map<String, Object>>) schedule.get("days");
        Set<String> done = new HashSet<>();
        for (Object key : (List<?>) schedule.get("done")) done.add(String.valueOf(key));

        int missedStudy = 0;
        int first = -1;
        int lessons = 0;
        int lastPlanDay = Math.min(calendarDay - 1, plan.getTotalDays());
        // Đi lùi từ hôm qua: đếm các ngày có bài liên tiếp mà chưa học ô nào
        for (int day = lastPlanDay; day >= 1; day--) {
            List<Map<String, Object>> slots = (List<Map<String, Object>>) days.get(day - 1).get("slots");
            if (slots == null || slots.isEmpty()) continue;
            boolean studied = false;
            for (int slot = 0; slot < slots.size(); slot++) {
                if (done.contains(day + ":" + slot)) {
                    studied = true;
                    break;
                }
            }
            if (studied) break;
            missedStudy++;
            first = day;
            lessons += slots.size();
        }
        if (missedStudy < 3 || first < 1) return null;  // nghỉ dưới 3 ngày có bài → chưa gợi ý

        int span = calendarDay - first;  // N = số ngày cần dời
        LocalDate start = plan.getStartDate();
        LocalDate currentEnd = start.plusDays(plan.getTotalDays() - 1L);
        return new RhythmOffer(
                span,
                lessons,
                start.plusDays(first - 1L).format(DAY_LABEL),
                LocalDate.now().minusDays(1).format(DAY_LABEL),
                currentEnd.format(DAY_LABEL),
                currentEnd.plusDays(span).format(DAY_LABEL));
    }

    /**
     * Gợi ý khôi phục: số ngày dời (N), số bài bị dời, khoảng ngày đã nghỉ (từ – đến), ngày kết thúc hiện tại và sau khi dời.
     */
    public record RhythmOffer(int days, int lessons, String fromLabel, String toLabel,
                              String currentEnd, String nextEnd) {}

    /**
     * Số ngày ít nhất mà mọi dạng vẫn có ngày học mới trước hạn ôn (theo bản đang phát hành).
     */
    public int minimumDays(Track track) {
        return programs.minimumDays(requirePublished(), track);
    }

    /**
     * Dựng thử lịch để kiểm đủ chỗ: còn dạng chưa có chỗ hoặc chưa đủ số lần học → lỗi
     * "Với N ngày, lịch chưa bao hết dạng…". Đủ → trả số bài mới ở ngày học mới thường (lịch dài thường là 1).
     */
    int lessonsFor(ProgramVersion program, Track track, int days) {
        RoadmapSketch.Result preview = programs.preview(program, track, days);
        if (!RoadmapSketch.incomplete(preview, program.getSessionsPerType()).isEmpty()) {
            throw new ExamDomainException("Với " + days + " ngày, lịch chưa bao hết dạng " + track.getLabel() + ".");
        }
        return preview.baseQuota();
    }

    /**
     * Tên các dạng câu của track theo thứ tự trong bản lộ trình (bỏ dạng Viết) – hiện ở trang tạo / điều chỉnh lộ trình.
     */
    public List<String> typeOrder(Track track) {
        ProgramVersion program = requirePublished();
        List<String> names = new ArrayList<>();
        for (var item : programs.itemsOf(program.getId())) {
            if (item.getTemplate().getTrack() == track && item.getTemplate().getSkill() != com.hottopik.entity.exam.Skill.WRITING) {
                names.add(item.getTemplate().getName());
            }
        }
        return names;
    }

    /**
     * [3.3.2 / 3.3.3] DỰNG DỮ LIỆU TRANG LỘ TRÌNH.
     *  1. programOf(plan): lấy đúng bản lộ trình lúc tạo lịch (không phải bản mới nhất).
     *  2. programs.preview(): dựng lại lịch D ngày từ tham số đã lưu.
     *  3. Mỗi ô bài đổi thành Map để giao diện dùng (slotView) + link luyện tập (practiceHref).
     *  4. Mỗi ngày gắn ngày thật = ngày bắt đầu + (ngày − 1), ví dụ ngày 3 của lịch bắt đầu 01/12 là 03/12.
     *  5. Kèm thông tin chung: hôm nay là ngày mấy, danh sách ô đã học, số ô học mới / ôn / thi thử.
     */
    public Map<String, Object> view(StudyPlan plan) {
        ProgramVersion program = programOf(plan);
        RoadmapSketch.Result schedule = programs.preview(program, plan.getTrack(), plan.getTotalDays());
        Map<String, QuestionTemplate> byCode = new LinkedHashMap<>();
        for (QuestionTemplate template : templates.findAll()) {
            byCode.put(template.getCode(), template);
        }

        List<Map<String, Object>> phases = new ArrayList<>();
        for (RoadmapSketch.Phase phase : schedule.phases()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", phase.name());
            row.put("from", phase.fromDay());
            row.put("to", phase.toDay());
            row.put("days", phase.days());
            phases.add(row);
        }

        List<Map<String, Object>> days = new ArrayList<>();
        for (RoadmapSketch.DayPlan day : schedule.days()) {
            List<Map<String, Object>> slots = new ArrayList<>();
            for (RoadmapSketch.Slot slot : day.slots()) {
                Map<String, Object> item = slotView(slot, day.week(), program, byCode);
                item.put("track", plan.getTrack().name());
                item.put("href", practiceHref(item));
                slots.add(item);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("day", day.day());
            row.put("week", day.week());
            row.put("phase", day.phase());
            row.put("date", plan.getStartDate().plusDays(day.day() - 1L).format(DAY_LABEL));
            row.put("slots", slots);
            days.add(row);
        }

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("track", plan.getTrack().getLabel());
        view.put("version", plan.getVersionCode());
        view.put("minutes", plan.getMinutesPerDay());
        view.put("itemsPerDay", schedule.baseQuota());
        view.put("totalDays", plan.getTotalDays());
        view.put("today", todayIndex(plan));
        view.put("sessions", program.getSessionsPerType());
        view.put("questions", program.getQuestionsPerSession());
        view.put("weeklyQuestions", program.getWeeklyReviewQuestions());
        view.put("phases", phases);
        view.put("days", days);
        view.put("done", new ArrayList<>(doneKeys(plan)));
        view.put("unplaced", schedule.unplaced());
        view.put("newCount", schedule.newCount());
        view.put("reviewCount", schedule.reviewCount());
        view.put("weeklyCount", schedule.weeklyCount());
        view.put("miniCount", schedule.miniCount());
        view.put("fullCount", schedule.fullCount());
        return view;
    }

    /**
     * [3.3.2] BẢNG VIỆC HÔM NAY (trang Today):
     *  - lessons   : các bài của hôm nay và đã tích chưa.
     *  - makeup    : bài đầu tiên của những ngày trước còn chưa làm (làm bù) + tổng số bài nợ.
     *  - weekCells : trạng thái từng ngày trong tuần (today / done / makeup / empty / ahead).
     *  - percent   : tiến độ theo ngày = (hôm nay − 1) × 100 / tổng số ngày.
     *  - weak      : dạng câu yếu nhất (tỉ lệ đã làm / đã gặp thấp nhất) để gợi ý luyện thêm.
     */
    public Map<String, Object> todayBoard(StudyPlan plan, String learnerName) {
        Map<String, Object> schedule = view(plan);
        int today = (int) schedule.get("today");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> days = (List<Map<String, Object>>) schedule.get("days");
        Set<String> done = new java.util.HashSet<>();
        for (Object key : (List<?>) schedule.get("done")) done.add(String.valueOf(key));

        Map<String, Object> todayDay = days.get(today - 1);
        List<Map<String, Object>> lessons = new ArrayList<>();
        int doneToday = 0;
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> todaySlots = (List<Map<String, Object>>) todayDay.get("slots");
        for (int i = 0; i < todaySlots.size(); i++) {
            Map<String, Object> slot = todaySlots.get(i);
            boolean finished = done.contains(today + ":" + i);
            if (finished) doneToday++;
            lessons.add(lessonRow(today, i, slot, finished, "Hôm nay"));
        }

        // Làm bù: duyệt các ngày trước hôm nay, ô nào chưa tích là bài nợ
        Map<String, Object> makeup = null;
        int makeupCount = 0;
        for (Map<String, Object> day : days) {
            int dayNo = (int) day.get("day");
            if (dayNo >= today) break;
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> slots = (List<Map<String, Object>>) day.get("slots");
            for (int i = 0; i < slots.size(); i++) {
                if (done.contains(dayNo + ":" + i)) continue;
                makeupCount++;
                if (makeup == null) makeup = lessonRow(dayNo, i, slots.get(i), false, "Làm bù");
            }
        }

        // Tuần hiện tại: đếm ô đã xong / trễ / làm trước và trạng thái từng ngày
        int week = (int) todayDay.get("week");
        Map<String, Object> weekly = null;
        List<Map<String, Object>> weekCells = new ArrayList<>();
        int weekDone = 0;
        int weekTotal = 0;
        int weekLate = 0;
        int weekAhead = 0;
        for (Map<String, Object> day : days) {
            if ((int) day.get("week") != week) continue;
            int dayNo = (int) day.get("day");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> slots = (List<Map<String, Object>>) day.get("slots");
            boolean weeklyDay = false;
            boolean anyOpen = false;
            boolean anyDone = false;
            int finishedOnDay = 0;
            for (int i = 0; i < slots.size(); i++) {
                weekTotal++;
                Map<String, Object> slot = slots.get(i);
                boolean finished = done.contains(dayNo + ":" + i);
                if ("WEEKLY".equals(slot.get("kind"))) weeklyDay = true;
                if (finished) {
                    weekDone++;
                    anyDone = true;
                    finishedOnDay++;
                } else {
                    anyOpen = true;
                    if (dayNo < today) weekLate++;
                    else if (dayNo > today) weekAhead++;
                }
                if (weekly == null && "WEEKLY".equals(slot.get("kind")) && dayNo != today) {
                    weekly = lessonRow(dayNo, i, slot, finished, finished ? "Đã xong" : "Làm trước");
                }
            }
            Map<String, Object> cell = new LinkedHashMap<>();
            cell.put("day", dayNo);
            cell.put("label", "N" + dayNo);
            cell.put("done", finishedOnDay);
            cell.put("total", slots.size());
            String state = "ahead";
            if (dayNo == today) state = "today";
            else if (weeklyDay && anyOpen) state = "weekly";
            else if (slots.isEmpty()) state = "empty";
            else if (!anyOpen && anyDone) state = "done";
            else if (dayNo < today && anyOpen) state = "makeup";
            cell.put("state", state);
            weekCells.add(cell);
        }

        int totalDays = plan.getTotalDays();
        int studied = 0;
        for (Map<String, Object> day : days) {
            int dayNo = (int) day.get("day");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> slots = (List<Map<String, Object>>) day.get("slots");
            for (int i = 0; i < slots.size(); i++) {
                if (done.contains(dayNo + ":" + i)) {
                    studied++;
                    break;
                }
            }
        }
        Map<String, Object> weak = weakest(days, done, today, (int) schedule.get("sessions"));

        Map<String, Object> board = new LinkedHashMap<>();
        board.put("name", learnerName);
        board.put("track", schedule.get("track"));
        board.put("day", today);
        board.put("date", todayDay.get("date"));
        board.put("week", week);
        board.put("phase", todayDay.get("phase"));
        board.put("minutes", plan.getMinutesPerDay());
        board.put("lessons", lessons);
        board.put("doneToday", doneToday);
        board.put("totalToday", lessons.size());
        board.put("makeup", makeup);
        board.put("makeupCount", makeupCount);
        board.put("weekly", weekly);
        board.put("weekCells", weekCells);
        board.put("weekDone", weekDone);
        board.put("weekTotal", weekTotal);
        board.put("weekLate", weekLate);
        board.put("weekAhead", weekAhead);
        board.put("daysLeft", Math.max(0, totalDays - today));
        board.put("percent", totalDays == 0 ? 0 : (today - 1) * 100 / totalDays);  // % tiến độ theo ngày
        board.put("studiedDays", studied);
        board.put("weak", weak);
        board.put("totalDays", totalDays);
        return board;
    }

    /**
     * Một dòng bài trên bảng hôm nay. Link luyện tập gắn thêm &day=..&slot=.. để khi nộp bài thì tự tích đúng ô trên lịch.
     */
    private static Map<String, Object> lessonRow(int day, int slot, Map<String, Object> source,
                                                boolean finished, String action) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("day", day);
        row.put("slot", slot);
        row.put("label", source.get("label"));
        row.put("title", source.get("title"));
        row.put("name", source.get("name"));
        row.put("kind", source.get("kind"));
        row.put("done", finished);
        row.put("action", action);
        String href = String.valueOf(source.get("href"));
        if (href.startsWith("/practice/prepare?")) href += "&day=" + day + "&slot=" + slot;
        row.put("href", href);
        return row;
    }

    /**
     * Link mở bài luyện của một ô:
     *  - MINI / FULL → trang thi thử /exam (Mini Đọc / Mini Nghe / Full theo tên ô).
     *  - Ô học / ôn  → /practice/prepare?typeCode=… của dạng câu tương ứng; không tìm được dạng thì về /practice.
     */
    private static String practiceHref(Map<String, Object> slot) {
        String kind = String.valueOf(slot.get("kind"));
        String track = String.valueOf(slot.get("track"));
        if ("MINI".equals(kind) || "FULL".equals(kind)) {
            String examKind = "FULL".equals(kind) ? "full"
                    : (String.valueOf(slot.get("name")).contains("Đọc") ? "reading" : "listening");
            return "/exam?track=" + ("TOPIK_I".equals(track) ? "I" : "II") + "&kind=" + examKind;
        }
        List<String> types = QuestionTemplateCatalog.typeCodes(String.valueOf(slot.get("code")));
        if (types.isEmpty()) return "/practice?track=" + url(track);
        return "/practice/prepare?typeCode=" + url(types.get(0));
    }

    /**
     * Kiểm bài luyện vừa nộp có đúng dạng câu đang nằm ở ô (day, slot) của lịch hiện tại không – đúng thì PracticeController mới tự tích ô.
     */
    @Transactional(readOnly = true)
    public boolean matchesPracticeSlot(String owner, int day, int slot, String typeCode) {
        StudyPlan plan = plans.findByOwnerEmail(owner).orElse(null);
        if (plan == null) return false;
        RoadmapSketch.Result schedule = programs.preview(programOf(plan), plan.getTrack(), plan.getTotalDays());
        RoadmapSketch.DayPlan dayPlan = schedule.days().stream().filter(d -> d.day() == day).findFirst().orElse(null);
        if (dayPlan == null || slot < 0 || slot >= dayPlan.slots().size()) return false;
        String code = dayPlan.slots().get(slot).code();
        return code != null && code.equals(QuestionTemplateCatalog.templateCode(typeCode));
    }

    /**
     * Tìm dạng câu yếu nhất tới hôm nay: với mỗi dạng đếm [số ô đã làm, số ô đã gặp];
     * bỏ dạng đã học đủ số lần; chọn dạng có tỉ lệ đã làm / đã gặp thấp nhất.
     */
    private static Map<String, Object> weakest(List<Map<String, Object>> days, Set<String> done,
                                              int today, int sessions) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, String> titles = new LinkedHashMap<>();
        Map<String, String> opens = new LinkedHashMap<>();
        for (Map<String, Object> day : days) {
            if ((int) day.get("day") > today) break;
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> slots = (List<Map<String, Object>>) day.get("slots");
            for (int i = 0; i < slots.size(); i++) {
                Map<String, Object> slot = slots.get(i);
                if (slot.get("code") == null) continue;
                String code = String.valueOf(slot.get("code"));
                counts.computeIfAbsent(code, k -> new int[2]);
                counts.get(code)[1]++;
                if (done.contains(day.get("day") + ":" + i)) counts.get(code)[0]++;
                else opens.putIfAbsent(code, practiceHref(slot));
                titles.putIfAbsent(code, String.valueOf(slot.get("title")));
            }
        }
        String chosen = null;
        double worst = 2;
        for (Map.Entry<String, int[]> entry : counts.entrySet()) {
            int[] pair = entry.getValue();
            if (pair[0] >= sessions) continue;
            double ratio = pair[1] == 0 ? 1 : (double) pair[0] / pair[1];
            if (chosen == null || ratio < worst) {
                worst = ratio;
                chosen = entry.getKey();
            }
        }
        if (chosen == null) return null;
        int[] pair = counts.get(chosen);
        Map<String, Object> weak = new LinkedHashMap<>();
        weak.put("title", titles.get(chosen));
        weak.put("done", pair[0]);
        weak.put("seen", pair[1]);
        weak.put("sessions", sessions);
        weak.put("percent", pair[1] == 0 ? 0 : pair[0] * 100 / pair[1]);
        weak.put("href", opens.getOrDefault(chosen, "/lo-trinh"));
        return weak;
    }

    /**
     * Tên gọi thân mật: lấy 2 chữ cuối nếu họ tên ≥ 3 chữ (ví dụ "Nguyễn Đức Quý" → "Đức Quý"), không có tên → "bạn".
     */
    public static String givenName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "bạn";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length >= 3) return parts[parts.length - 2] + " " + parts[parts.length - 1];
        return parts[parts.length - 1];
    }

    /**
     * Mã hóa chuỗi để ghép vào URL.
     */
    private static String url(String text) {
        return java.net.URLEncoder.encode(text, java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * [3.3.5 bước 5–17] TÍCH / BỎ TÍCH MỘT Ô BÀI.
     *  1. Đọc lịch theo email; không có → "Bạn chưa có lộ trình."
     *  2. Dựng lại lịch để kiểm ô có thật: ngày phải tồn tại, vị trí ô phải < số ô của ngày (chặn gửi số bừa).
     *  3. Thêm hoặc xóa khóa "ngày:ô" trong tập ô đã học (TreeSet – tự sắp xếp, không trùng).
     *  4. Ghép lại thành chuỗi "1:0,2:0,5:1" (tập rỗng → null) và lưu.
     * Lưu ý: đọc lịch không khóa dòng – hai lần tích cùng lúc thì lần lưu sau thắng.
     * @return danh sách ô đã học mới để giao diện tô lại
     */
    @Transactional
    public List<String> setDone(String owner, int day, int slot, boolean done) {
        StudyPlan plan = plans.findByOwnerEmail(owner)
                .orElseThrow(() -> new ExamDomainException("Bạn chưa có lộ trình."));
        RoadmapSketch.Result schedule = programs.preview(programOf(plan), plan.getTrack(), plan.getTotalDays());
        RoadmapSketch.DayPlan dayPlan = schedule.days().stream()
                .filter(d -> d.day() == day)
                .findFirst()
                .orElseThrow(() -> new ExamDomainException("Không có ngày này trong lộ trình."));
        if (slot < 0 || slot >= dayPlan.slots().size()) {
            throw new ExamDomainException("Ngày này không có bài ở vị trí đó.");
        }
        Set<String> keys = doneKeys(plan);
        String key = day + ":" + slot;
        if (done) keys.add(key);
        else keys.remove(key);
        plan.setDoneKeys(keys.isEmpty() ? null : String.join(",", keys));
        plans.save(plan);
        return new ArrayList<>(keys);
    }

    /**
     * Đổi một ô của RoadmapSketch thành Map hiển thị: tên, kỹ năng, nhãn ("Bài mới" / "Ôn lần 2..4" /
     * "Mini test" / "Full test"), số câu mỗi bài.
     */
    private Map<String, Object> slotView(RoadmapSketch.Slot slot, int week, ProgramVersion program,
                                         Map<String, QuestionTemplate> byCode) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kind", slot.kind());
        row.put("code", slot.code());
        row.put("repetition", slot.repetition());
        if ("WEEKLY".equals(slot.kind())) {
            row.put("name", "Ôn tuần " + week);
            row.put("title", "Ôn tuần " + week);
            row.put("skill", "Ôn");
            row.put("label", "Ôn tuần");
            row.put("questions", program.getWeeklyReviewQuestions());
            return row;
        }
        if ("MINI".equals(slot.kind()) || "FULL".equals(slot.kind())) {
            row.put("name", slot.name());
            row.put("title", slot.name());
            row.put("skill", "FULL".equals(slot.kind()) ? "Thi" : "Mini");
            row.put("label", "FULL".equals(slot.kind()) ? "Full test" : "Mini test");
            return row;
        }
        QuestionTemplate template = slot.code() == null ? null : byCode.get(slot.code());
        String skill = template == null ? "" : template.getSkill().getLabel();
        String name = template == null || template.getName() == null ? slot.name() : template.getName();
        row.put("name", name);
        row.put("title", name);
        row.put("skill", skill);
        row.put("label", "NEW".equals(slot.kind()) ? "Bài mới" : "Ôn lần " + slot.repetition());
        row.put("questions", program.getQuestionsPerSession());
        return row;
    }

    /**
     * Bản lộ trình mà lịch này được tạo từ (theo programId đã lưu); bản đã bị xóa → yêu cầu tạo lộ trình mới.
     */
    private ProgramVersion programOf(StudyPlan plan) {
        try {
            return programs.get(plan.getProgramId());
        } catch (ExamDomainException e) {
            throw new ExamDomainException("Bản lộ trình này không còn. Hãy tạo lộ trình mới.");
        }
    }

    /**
     * Bản đang phát hành; chưa có → "Content Manager chưa phát hành lộ trình. Học viên chưa tạo được lịch."
     */
    private ProgramVersion requirePublished() {
        ProgramVersion program = programs.published();
        if (program == null) {
            throw new ExamDomainException("Content Manager chưa phát hành lộ trình. Học viên chưa tạo được lịch.");
        }
        return program;
    }

    /**
     * Dựng lịch cũ và lịch mới rồi chuyển ô đã học sang lịch mới (remapDoneKeys). Lịch cũ không dựng được → bỏ tiến độ.
     */
    private String remapDone(StudyPlan plan, ProgramVersion nextProgram, Track nextTrack, int nextDays) {
        RoadmapSketch.Result previous;
        try {
            previous = programs.preview(programOf(plan), plan.getTrack(), plan.getTotalDays());
        } catch (ExamDomainException e) {
            return null;
        }
        RoadmapSketch.Result next = programs.preview(nextProgram, nextTrack, nextDays);
        return remapDoneKeys(plan, previous, next);
    }

    /**
     * GIỮ TIẾN ĐỘ khi lịch thay đổi.
     *  1. Trên lịch cũ: mỗi ô đã học đổi thành "danh tính" không phụ thuộc vị trí, ví dụ "TPL1-LIS-01#2" (dạng Nghe 1, lần học 2).
     *  2. Trên lịch mới: ô nào có cùng danh tính thì đánh dấu đã học ở vị trí mới ("ngày:ô" mới).
     * Ví dụ: ôn lần 2 của dạng TPL1-LIS-01 ở ngày 3 lịch cũ → nằm ở ngày 5 lịch mới → khóa "3:0" thành "5:1".
     */
    static String remapDoneKeys(StudyPlan plan, RoadmapSketch.Result previous, RoadmapSketch.Result next) {
        Set<String> done = doneKeys(plan);
        Set<String> identities = new java.util.LinkedHashSet<>();
        for (RoadmapSketch.DayPlan day : previous.days()) {
            List<RoadmapSketch.Slot> slots = day.slots();
            for (int i = 0; i < slots.size(); i++) {
                if (done.contains(day.day() + ":" + i)) identities.add(identity(day.day(), slots.get(i)));
            }
        }
        if (identities.isEmpty()) return null;
        List<String> kept = new ArrayList<>();
        for (RoadmapSketch.DayPlan day : next.days()) {
            List<RoadmapSketch.Slot> slots = day.slots();
            for (int i = 0; i < slots.size(); i++) {
                if (identities.contains(identity(day.day(), slots.get(i)))) kept.add(day.day() + ":" + i);
            }
        }
        return kept.isEmpty() ? null : String.join(",", kept);
    }

    /**
     * Danh tính của một ô: "mãDạng#lầnHọc" cho bài học / ôn, "MINI#n" / "FULL#n" cho thi thử.
     */
    private static String identity(int day, RoadmapSketch.Slot slot) {
        if ("WEEKLY".equals(slot.kind())) return "W:" + day;
        if ("MINI".equals(slot.kind())) return "MINI#" + slot.repetition();
        if ("FULL".equals(slot.kind())) return "FULL#" + slot.repetition();
        return slot.code() + "#" + slot.repetition();
    }

    /**
     * Chuẩn hóa số ngày: 30 → 31 (một tháng lấy 31 ngày); ngoài 31..200 → lỗi.
     */
    private static int normalizeDays(int days) {
        if (days == 30) days = 31;
        if (days < 31 || days > 200) {
            throw new ExamDomainException("Lộ trình từ 31 đến 200 ngày.");
        }
        return days;
    }

    /**
     * Hôm nay là ngày thứ mấy của lịch = (hôm nay − ngày bắt đầu) + 1, giới hạn trong 1..tổng số ngày.
     */
    static int todayIndex(StudyPlan plan) {
        long passed = ChronoUnit.DAYS.between(plan.getStartDate(), LocalDate.now());
        int today = (int) passed + 1;
        if (today < 1) return 1;
        return Math.min(today, plan.getTotalDays());
    }

    /**
     * Đọc chuỗi "1:0,2:0,5:1" trong CSDL thành tập ô đã học (TreeSet).
     */
    private static Set<String> doneKeys(StudyPlan plan) {
        Set<String> keys = new TreeSet<>();
        if (plan.getDoneKeys() == null || plan.getDoneKeys().isBlank()) return keys;
        for (String part : plan.getDoneKeys().split(",")) {
            if (!part.isBlank()) keys.add(part.trim());
        }
        return keys;
    }

    /**
     * Đổi chuỗi "TOPIK_I" / "TOPIK I" / "TOPIK_II" / "TOPIK II" thành enum Track; khác → lỗi.
     */
    public static Track trackOf(String raw) {
        if ("TOPIK_I".equalsIgnoreCase(raw) || "TOPIK I".equalsIgnoreCase(raw)) return Track.TOPIK_I;
        if ("TOPIK_II".equalsIgnoreCase(raw) || "TOPIK II".equalsIgnoreCase(raw)) return Track.TOPIK_II;
        throw new ExamDomainException("Chọn TOPIK I hoặc TOPIK II.");
    }
}
