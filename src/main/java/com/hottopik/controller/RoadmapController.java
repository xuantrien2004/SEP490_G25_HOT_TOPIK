package com.hottopik.controller;

import com.hottopik.dto.UserDTO;
import com.hottopik.entity.exam.ProgramVersion;
import com.hottopik.entity.exam.StudyPlan;
import com.hottopik.entity.exam.Track;
import com.hottopik.service.exam.ExamDomainException;
import com.hottopik.service.exam.LearnerRoadmapService;
import com.hottopik.service.exam.PlacementRules;
import com.hottopik.service.exam.RoadmapSketch;
import com.hottopik.util.AuthHelper;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * ===================================================================================
 * ROADMAP CONTROLLER – CÁC TRANG LỘ TRÌNH CỦA HỌC VIÊN (UC-07, UC-08, UC-09, UC-11)
 * ===================================================================================
 * Thứ tự dạng câu lấy từ bản lộ trình Content Manager đã phát hành; lịch dựng bằng LearnerRoadmapService.
 * Bản đồ URL → hàm → sơ đồ Report 4:
 *  - GET  /lo-trinh                  → roadmap()       : xem toàn cảnh lịch + banner khôi phục nhịp (3.3.2, 3.3.6)
 *  - POST /lo-trinh/khoi-phuc-nhip   → restoreRhythm() : dời lịch sau chuỗi nghỉ                     (3.3.6)
 *  - GET  /lo-trinh/tao              → createForm()    : trang tạo lộ trình (xem trước lịch)
 *  - POST /lo-trinh                  → create()        : tạo lịch từ trang tạo lộ trình
 *  - POST /lo-trinh/tien-do          → mark()          : tích / bỏ tích ô bài bằng AJAX, trả JSON    (3.3.5)
 *  - GET  /lo-trinh/dieu-chinh       → adjustForm()    : trang điều chỉnh (xem trước lịch mới)       (3.3.4)
 *  - POST /lo-trinh/dieu-chinh       → adjust()        : lưu điều chỉnh, giữ tiến độ                 (3.3.4)
 * Mọi hàm đều kiểm đăng nhập; email (chữ thường) là khóa để tìm lịch của học viên – xem owner().
 */
@Controller
public class RoadmapController {

    private static final DateTimeFormatter END_LABEL = DateTimeFormatter.ofPattern("dd/MM/yyyy");  // định dạng ngày kết thúc, ví dụ 28/02/2027

    private final LearnerRoadmapService roadmaps;  // nghiệp vụ lịch học của học viên

    public RoadmapController(LearnerRoadmapService roadmaps) {
        this.roadmaps = roadmaps;
    }

    /*
     * =============================================================================
     * ============
     * LUỒNG CHỨC NĂNG: XEM TOÀN CẢNH LỘ TRÌNH HỌC TẬP (ROADMAP VIEW - FUNC_ROAD_02)
     * -----------------------------------------------------------------------------
     * ------------
     * 1. THAO TÁC NGƯỜI DÙNG & UI/HTML:
     * - Học viên click vào menu "Lộ trình" trên thanh Navbar chính
     * (fragments/navbar.html).
     * 2. HTTP REQUEST & ENDPOINT:
     * - URL: GET /lo-trinh (hoặc /roadmap)
     * 3. CONTROLLER & SERVICE XỬ LÝ:
     * - Controller: com.hottopik.controller.RoadmapController.roadmap()
     * - Triệu gọi Service:
     * + com.hottopik.service.exam.LearnerRoadmapService.ensure(): Lấy hoặc sinh lộ
     * trình mặc định.
     * + com.hottopik.service.exam.LearnerRoadmapService.view(plan): Dựng toàn bộ
     * lưới bài học theo ngày,
     * phân chia thành các tuần (week strip), các pha (phases) và danh sách ô đã
     * hoàn thành (doneKeys).
     * + com.hottopik.service.exam.LearnerRoadmapService.rhythmOffer(plan,
     * schedule):
     * Kiểm tra nếu học viên nghỉ học liên tiếp >= 3 ngày thì tạo đề xuất Khôi phục
     * nhịp học.
     * 4. TRUY VẤN CSDL:
     * - Bảng dbo.study_plans (SELECT theo owner_email).
     * - Bảng dbo.program_versions (SELECT bản chương trình đang phát hành).
     * 5. HIỂN THỊ KẾT QUẢ CHO NGƯỜI DÙNG:
     * - Trả về View: "roadmap/index"
     * (src/main/resources/templates/roadmap/index.html)
     * - Giao diện hiển thị: Lưới học tập toàn bộ N ngày, huy hiệu Bài mới / Ôn lần
     * 1-3,
     * nếu có gián đoạn >= 3 ngày sẽ hiển thị Banner nổi bật:
     * "Bạn đã nghỉ X ngày. Khôi phục nhịp học ngay?".
     * =============================================================================
     * ============
     */
    @GetMapping({ "/lo-trinh", "/roadmap" })
    public String roadmap(HttpSession session, Model model) {
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        if (currentUser == null) {
            return "redirect:/login";
        }
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("isVip", currentUser.isVip());
        StudyPlan plan;
        try {
            // Lấy lịch của học viên; chưa có thì tự tạo lịch mặc định (60 ngày, track theo mục tiêu trong hồ sơ)
            plan = roadmaps.ensure(owner(session), trackFor(session));
        } catch (ExamDomainException e) {
            model.addAttribute("pageTitle", "Lộ trình học theo ngày");
            model.addAttribute("activePage", "roadmap");
            model.addAttribute("loadError", e.getMessage());
            return "roadmap/index";
        }
        model.addAttribute("pageTitle", "Lộ trình học theo ngày");
        model.addAttribute("activePage", "roadmap");
        model.addAttribute("learnerName", LearnerRoadmapService.givenName(displayName(session)));
        model.addAttribute("levelPath", levelPath(session));
        try {
            // Dựng lại lịch D ngày từ tham số đã lưu (không đọc lịch từ CSDL)
            Map<String, Object> schedule = roadmaps.view(plan);
            model.addAttribute("plan", schedule);
            model.addAttribute("rhythm", roadmaps.rhythmOffer(plan, schedule));  // null nếu chưa nghỉ ≥ 3 ngày có bài → không hiện banner
        } catch (ExamDomainException e) {
            model.addAttribute("loadError", e.getMessage());
        }
        return "roadmap/index";
    }

    /*
     * =============================================================================
     * ============
     * LUỒNG CHỨC NĂNG: KHÔI PHỤC NHỊP HỌC KHI NGHỈ DÀI NGÀY (RESTORE RHYTHM -
     * FUNC_ROAD_03)
     * -----------------------------------------------------------------------------
     * ------------
     * 1. THAO TÁC NGƯỜI DÙNG & UI/HTML:
     * - Xuất hiện banner đề xuất trên trang Lộ trình (roadmap/index.html).
     * - Học viên bấm nút: <button type="submit" class="btn-ssak-primary">Khôi phục
     * nhịp học ngay</button>.
     * 2. HTTP REQUEST & ENDPOINT:
     * - URL: POST /lo-trinh/khoi-phuc-nhip
     * 3. CONTROLLER & SERVICE XỬ LÝ:
     * - Controller: com.hottopik.controller.RoadmapController.restoreRhythm()
     * - Triệu gọi Service:
     * com.hottopik.service.exam.LearnerRoadmapService.restoreRhythm(owner):
     * + Kiểm tra lại điều kiện missedStudy >= 3.
     * + Tính khoảng thời gian bị lỡ: span = calendarDay - first.
     * + Tịnh tiến ngày bắt đầu:
     * plan.setStartDate(plan.getStartDate().plusDays(offer.days())).
     * + Giữ nguyên 100% thứ tự các dạng bài và khoảng cách lặp lại ngắt quãng 4
     * lần/dạng (sessionsPerType = 4).
     * 4. TRUY VẤN CSDL:
     * - Bảng dbo.study_plans (UPDATE start_date mới).
     * 5. HIỂN THỊ KẾT QUẢ CHO NGƯỜI DÙNG:
     * - Controller trả về: redirect:/lo-trinh
     * - Lộ trình tải lại với ngày bị lỡ đầu tiên được dời thành ngày "Hôm nay",
     * banner nhắc nhở biến mất.
     * =============================================================================
     * ============
     */
    @PostMapping("/lo-trinh/khoi-phuc-nhip")
    public String restoreRhythm(HttpSession session) {
        if (AuthHelper.getLoggedInUser(session) == null) {
            return "redirect:/login";
        }
        try {
            // Dời ngày bắt đầu N ngày; lỗi thì quay lại trang lộ trình kèm câu báo trên URL (?loi=…)
            roadmaps.restoreRhythm(owner(session));
        } catch (ExamDomainException e) {
            return "redirect:/lo-trinh?loi=" + url(e.getMessage());
        }
        return "redirect:/lo-trinh";
    }

    /**
     * Trang tạo lộ trình (không qua bài kiểm tra): chọn track, số ngày, phút/ngày và xem trước lịch.
     *  - Track lạ → mặc định TOPIK II; số ngày bỏ trống → 90.
     *  - Đang có lịch → hiện dòng "lịch hiện tại" để học viên biết sẽ bị thay.
     *  - Chưa có bản lộ trình phát hành → hiện thông báo thiếu (missing).
     */
    @GetMapping({ "/lo-trinh/tao", "/roadmap/create" })
    public String createForm(@RequestParam(defaultValue = "TOPIK_II") String track,
            @RequestParam(required = false) Integer days,
            @RequestParam(defaultValue = "20") int minutes,
            @RequestParam(required = false) String error,
            HttpSession session, Model model) {
        if (AuthHelper.getLoggedInUser(session) == null) {
            return "redirect:/login";
        }
        model.addAttribute("pageTitle", "Tạo lộ trình học cá nhân");
        model.addAttribute("activePage", "roadmap");
        model.addAttribute("minutes", minutes);
        model.addAttribute("error", error);
        int requested = days == null ? PlacementRules.defaultSpan() : days;
        Track chosen;
        try {
            chosen = LearnerRoadmapService.trackOf(track);
        } catch (ExamDomainException e) {
            chosen = Track.TOPIK_II;
        }
        model.addAttribute("track", chosen);
        StudyPlan current = roadmaps.find(owner(session));
        if (current != null) {
            model.addAttribute("current", current.getTrack().getLabel() + " · " + current.getTotalDays()
                    + " ngày · bản " + current.getVersionCode());
        }
        ProgramVersion published = roadmaps.published();
        if (published == null) {
            model.addAttribute("missing", true);
            return "roadmap/create";
        }
        model.addAttribute("version", published.getVersionCode());
        fillSpan(model, LocalDate.now(), requested);
        showPreview(model, chosen, requested, published);
        return "roadmap/create";
    }

    /**
     * Tạo lịch từ trang tạo lộ trình: gọi roadmaps.open(); lỗi → quay lại trang tạo, giữ lựa chọn và hiện câu báo.
     */
    @PostMapping({ "/lo-trinh", "/roadmap" })
    public String create(@RequestParam String track,
            @RequestParam int days,
            @RequestParam int minutes,
            HttpSession session) {
        if (AuthHelper.getLoggedInUser(session) == null) {
            return "redirect:/login";
        }
        try {
            roadmaps.open(owner(session), LearnerRoadmapService.trackOf(track), days, minutes);
            return "redirect:/lo-trinh";
        } catch (ExamDomainException e) {
            return "redirect:/lo-trinh/tao?track=" + track + "&days=" + days + "&minutes=" + minutes
                    + "&error=" + url(e.getMessage());
        }
    }

    /**
     * [3.3.5 bước 1–18] TÍCH / BỎ TÍCH MỘT Ô BÀI – JavaScript gọi ngầm (AJAX), không tải lại trang.
     *  - Chưa đăng nhập → HTTP 401 {ok:false}.
     *  - done = "0" hoặc "false" → bỏ tích; giá trị khác → tích.
     *  - Thành công → HTTP 200 {ok:true, done:[danh sách ô đã học]}; JavaScript tô lại các ô.
     *  - Lỗi nghiệp vụ (ô không tồn tại, chưa có lịch) → HTTP 400 {ok:false, message}.
     */
    @PostMapping("/lo-trinh/tien-do")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> mark(@RequestParam int day,
            @RequestParam int slot,
            @RequestParam(defaultValue = "1") String done,
            HttpSession session) {
        if (AuthHelper.getLoggedInUser(session) == null) {
            return ResponseEntity.status(401).body(Map.of("ok", false, "message", "Unauthorized"));
        }
        try {
            boolean finished = !"0".equals(done) && !"false".equalsIgnoreCase(done);
            return ResponseEntity.ok(Map.of("ok", true,
                    "done", roadmaps.setDone(owner(session), day, slot, finished)));
        } catch (ExamDomainException e) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        }
    }

    /**
     * [3.3.4 chặng 1] Trang điều chỉnh lộ trình: hiện tham số hiện tại của lịch và XEM TRƯỚC lịch mới
     * theo lựa chọn trên URL (track, days, minutes). Ngày kết thúc tính từ ngày bắt đầu CŨ của lịch
     * (điều chỉnh không đổi ngày bắt đầu). Kèm tham số bản phát hành: mốc ôn, tỉ lệ chặng, thứ tự dạng.
     */
    @GetMapping({ "/lo-trinh/dieu-chinh", "/roadmap/adjust" })
    public String adjustForm(@RequestParam(required = false) String track,
            @RequestParam(required = false) Integer days,
            @RequestParam(required = false) Integer minutes,
            @RequestParam(required = false) String error,
            HttpSession session, Model model) {
        if (AuthHelper.getLoggedInUser(session) == null) {
            return "redirect:/login";
        }
        model.addAttribute("pageTitle", "Điều chỉnh lộ trình học");
        model.addAttribute("activePage", "roadmap");
        model.addAttribute("error", error);
        try {
            StudyPlan plan = roadmaps.ensure(owner(session), trackFor(session));
            Track chosen;
            try {
                chosen = track == null || track.isBlank() ? plan.getTrack() : LearnerRoadmapService.trackOf(track);
            } catch (ExamDomainException e) {
                chosen = plan.getTrack();
            }
            int safeDays = days == null ? plan.getTotalDays() : days;
            int safeMinutes = minutes == null ? plan.getMinutesPerDay() : minutes;
            ProgramVersion published = roadmaps.published();
            model.addAttribute("planDays", plan.getTotalDays());
            model.addAttribute("planMinutes", plan.getMinutesPerDay());
            model.addAttribute("planTrack", plan.getTrack().getLabel());
            model.addAttribute("planVersion", plan.getVersionCode());
            model.addAttribute("track", chosen);
            model.addAttribute("days", safeDays);
            model.addAttribute("minutes", safeMinutes);
            if (published == null) {
                model.addAttribute("missing", true);
                return "roadmap/adjust";
            }
            model.addAttribute("version", published.getVersionCode());
            model.addAttribute("reviewOffsets", published.getReviewOffsets());
            model.addAttribute("phaseSplit", published.getPhaseSplit());
            model.addAttribute("sessions", published.getSessionsPerType());
            model.addAttribute("questions", published.getQuestionsPerSession());
            model.addAttribute("typeOrder", roadmaps.typeOrder(chosen));
            fillSpan(model, plan.getStartDate(), safeDays);
            showPreview(model, chosen, safeDays, published);
        } catch (ExamDomainException e) {
            model.addAttribute("error", e.getMessage());
            if (model.getAttribute("goalDays") == null) {
                fillSpan(model, LocalDate.now(), days == null ? PlacementRules.defaultSpan() : days);
            }
        }
        return "roadmap/adjust";
    }

    /*
     * =============================================================================
     * ============
     * LUỒNG CHỨC NĂNG: ĐIỀU CHỈNH SỐ NGÀY & MỤC TIÊU LỘ TRÌNH (RESHAPE ROADMAP -
     * FUNC_ROAD_04)
     * -----------------------------------------------------------------------------
     * ------------
     * 1. THAO TÁC NGƯỜI DÙNG & UI/HTML:
     * - Học viên vào trang Điều chỉnh lộ trình
     * (src/main/resources/templates/roadmap/adjust.html).
     * - Kéo thanh slider số ngày (31 đến 200 ngày), chọn phút học (10..60 phút),
     * chọn TOPIK I hoặc II.
     * - Bấm nút "Lưu thay đổi lộ trình": <button type="submit"
     * class="btn-ssak-primary">Lưu điều chỉnh</button>.
     * 2. HTTP REQUEST & ENDPOINT:
     * - URL: POST /lo-trinh/dieu-chinh (Form Data: track, days, minutes)
     * 3. CONTROLLER & SERVICE XỬ LÝ:
     * - Controller: com.hottopik.controller.RoadmapController.adjust()
     * - Triệu gọi Service:
     * com.hottopik.service.exam.LearnerRoadmapService.reshape(owner, track, days,
     * minutes):
     * + Chuẩn hóa số ngày (normalizeDays từ 31 đến 200).
     * + Dựng lại cấu trúc phân bổ bài học theo bản chương trình phát hành.
     * + Gọi remapDone: Giữ lại những bài học mà học viên đã hoàn thành trong quá
     * khứ nếu còn nằm trong lịch mới.
     * + Cập nhật các trường: track, totalDays, itemsPerDay, minutesPerDay,
     * doneKeys.
     * 4. TRUY VẤN CSDL:
     * - Bảng dbo.study_plans (UPDATE track, total_days, items_per_day,
     * minutes_per_day, done_keys).
     * 5. HIỂN THỊ KẾT QUẢ CHO NGƯỜI DÙNG:
     * - Controller trả về: redirect:/lo-trinh
     * - Màn hình Lộ trình tải lại với khung ngày học mới và thanh tiến độ được tính
     * toán lại theo số ngày mới.
     * =============================================================================
     * ============
     */
    @PostMapping({ "/lo-trinh/dieu-chinh", "/roadmap/adjust" })
    public String adjust(@RequestParam String track,
            @RequestParam int days,
            @RequestParam int minutes,
            HttpSession session) {
        if (AuthHelper.getLoggedInUser(session) == null) {
            return "redirect:/login";
        }
        try {
            // Dựng lại lịch theo tham số mới, giữ ô đã học (remapDone), giữ ngày bắt đầu
            roadmaps.reshape(owner(session), LearnerRoadmapService.trackOf(track), days, minutes);
            return "redirect:/lo-trinh";
        } catch (ExamDomainException e) {
            return "redirect:/lo-trinh/dieu-chinh?track=" + track + "&days=" + days + "&minutes=" + minutes
                    + "&error=" + url(e.getMessage());
        }
    }

    /**
     * Trang "Nhìn lại tuần học" (chỉ hiển thị, chưa có dữ liệu riêng).
     */
    @GetMapping({"/lo-trinh/nhin-lai-tuan", "/roadmap/retrospective"})

    public String retrospective(HttpSession session, Model model) {
        if (AuthHelper.getLoggedInUser(session) == null) {
            return "redirect:/login";
        }
        model.addAttribute("pageTitle", "Nhìn lại tuần học");
        model.addAttribute("activePage", "roadmap");
        return "roadmap/retrospective";
    }

    /**
     * Dữ liệu ô chọn số ngày (dùng chung giao diện với bài kiểm tra trình độ). Ngày tính từ ngày bắt đầu lịch.
     *  - 30 ngày hiển thị thành 31; số ngày vô lý (< 1 hoặc > 400) → 90.
     *  - Ngày kết thúc = ngày bắt đầu + (số ngày − 1).
     */
    private static void fillSpan(Model model, LocalDate start, int days) {
        int shown = days == 30 ? 31 : days;
        if (shown < 1 || shown > 400)
            shown = PlacementRules.defaultSpan();
        model.addAttribute("minDays", PlacementRules.MIN_DAYS);
        model.addAttribute("maxDays", PlacementRules.MAX_DAYS);
        model.addAttribute("goalDays", shown);
        model.addAttribute("goalDate", start.plusDays((long) shown - 1));
        model.addAttribute("earliest", start.plusDays(PlacementRules.MIN_DAYS - 1L));
        model.addAttribute("latest", start.plusDays(PlacementRules.MAX_DAYS - 1L));
        model.addAttribute("dayMarks", PlacementRules.dayMarks());
        model.addAttribute("spanStart", start.toString());
        model.addAttribute("liveSpan", true);
        model.addAttribute("endDate", start.plusDays((long) shown - 1).format(END_LABEL));
    }

    /**
     * Dựng thử lịch để xem trước (chưa lưu): đưa ra lịch, danh sách dạng chưa đủ lần học (shortfalls)
     * và tổng số buổi = học mới + ôn + Mini test + Full test. Lỗi → hiện câu báo trên trang.
     */
    private void showPreview(Model model, Track track, int days, ProgramVersion published) {
        int previewDays = days == 30 ? 31 : days;
        try {
            if (previewDays < PlacementRules.MIN_DAYS || previewDays > PlacementRules.MAX_DAYS) {
                throw new ExamDomainException("Lộ trình từ 31 đến 200 ngày.");
            }
            RoadmapSketch.Result preview = roadmaps.preview(track, previewDays);
            model.addAttribute("preview", preview);
            model.addAttribute("shortfalls", RoadmapSketch.incomplete(preview, published.getSessionsPerType()));
            model.addAttribute("lessonCount", preview.newCount() + preview.reviewCount()
                    + preview.miniCount() + preview.fullCount());
        } catch (ExamDomainException e) {
            if (model.getAttribute("error") == null)
                model.addAttribute("error", e.getMessage());
        }
    }

    /**
     * Đoán track từ mục tiêu trong hồ sơ: mục tiêu cấp 1–2 → TOPIK I, còn lại → TOPIK II.
     */
    private static Track trackFor(HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        String level = user == null || user.getTargetLevel() == null ? "" : user.getTargetLevel().toUpperCase();
        if (level.equals("TOPIK_I") || level.equals("TOPIK_1") || level.equals("TOPIK_2")
                || level.endsWith("_1") || level.endsWith("_2")) {
            return Track.TOPIK_I;
        }
        return Track.TOPIK_II;
    }

    /**
     * Dòng "TOPIK 1 → TOPIK 3" (trình hiện tại → mục tiêu) hiện trên đầu trang lộ trình.
     */
    private static String levelPath(HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null)
            return null;
        String from = prettyLevel(user.getCurrentLevel());
        String to = prettyLevel(user.getTargetLevel());
        if (from != null && to != null && !from.equals(to))
            return from + " → " + to;
        if (to != null)
            return to;
        return from;
    }

    /**
     * Đổi "TOPIK_3" / "topik-3" thành "TOPIK 3" để hiển thị.
     */
    private static String prettyLevel(String raw) {
        if (raw == null || raw.isBlank())
            return null;
        String value = raw.trim().toUpperCase().replace(' ', '_').replace('-', '_');
        if (value.startsWith("TOPIK_")) {
            String rest = value.substring("TOPIK_".length());
            if (rest.matches("[0-9]"))
                return "TOPIK " + rest;
            return "TOPIK " + rest;
        }
        return raw.trim();
    }

    /**
     * Họ tên người đang đăng nhập; không có → "bạn".
     */
    private static String displayName(HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user != null && user.getFullName() != null && !user.getFullName().isBlank()) {
            return user.getFullName();
        }
        return "bạn";
    }

    /**
     * Khóa tìm lịch: email người đang đăng nhập, cắt khoảng trắng, chữ thường; không có → "guest".
     */
    private static String owner(HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user != null && user.getEmail() != null && !user.getEmail().isBlank()) {
            return user.getEmail().trim().toLowerCase();
        }
        return "guest";
    }

    /**
     * Mã hóa câu báo lỗi để ghép vào URL redirect.
     */
    private static String url(String text) {
        return java.net.URLEncoder.encode(text, java.nio.charset.StandardCharsets.UTF_8);
    }
}
