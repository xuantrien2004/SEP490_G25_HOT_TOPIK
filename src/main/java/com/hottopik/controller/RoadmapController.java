// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Entity bản chương trình lộ trình do Content Manager phát hành (dbo.program_versions)
import com.hottopik.entity.exam.ProgramVersion;
// Entity lộ trình của học viên (dbo.study_plans)
import com.hottopik.entity.exam.StudyPlan;
// Enum cấp thi: TOPIK_I, TOPIK_II
import com.hottopik.entity.exam.Track;
// Lỗi nghiệp vụ (vd chưa có bản chương trình phát hành, số ngày không hợp lệ)
import com.hottopik.service.exam.ExamDomainException;
// Service lộ trình của học viên: tạo, xem, điều chỉnh, đánh dấu hoàn thành, khôi phục nhịp
import com.hottopik.service.exam.LearnerRoadmapService;
// Quy tắc dùng chung với bài kiểm tra trình độ: số ngày tối thiểu/tối đa, mặc định, mốc tháng
import com.hottopik.service.exam.PlacementRules;
// Bản nháp xem trước lộ trình (đếm bài mới, bài ôn, mini test, full test)
import com.hottopik.service.exam.RoadmapSketch;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// Ánh xạ request GET
import org.springframework.web.bind.annotation.GetMapping;
// Ánh xạ request POST
import org.springframework.web.bind.annotation.PostMapping;
// Lấy tham số query/form
import org.springframework.web.bind.annotation.RequestParam;
// Trả JSON thay vì tên view
import org.springframework.web.bind.annotation.ResponseBody;

// Kiểu ngày (không có giờ)
import java.time.LocalDate;
// Định dạng ngày thành chuỗi
import java.time.format.DateTimeFormatter;
// Kiểu map key-value
import java.util.Map;

// Controller Lộ trình học theo ngày của học viên.
// Thứ tự dạng bài lấy từ bản chương trình Content Manager đã phát hành (ContentRoadmapController)
@Controller
public class RoadmapController { // khai báo class RoadmapController

    // Định dạng ngày kết thúc hiển thị, vd "31/12/2026"
    private static final DateTimeFormatter END_LABEL = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // Service lộ trình của học viên
    private final LearnerRoadmapService roadmaps;

    // Constructor: Spring truyền LearnerRoadmapService vào
    // [Luồng] Constructor: Spring tự tạo bean RoadmapController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public RoadmapController(LearnerRoadmapService roadmaps) {
        // Gán service
        this.roadmaps = roadmaps;
    }

    // ===== TRANG LỘ TRÌNH =====
    // URL: GET /lo-trinh hoặc /roadmap (menu "Lộ trình" trên navbar)
    // Lấy hoặc tự sinh lộ trình, dựng lưới bài học theo ngày/tuần/pha, kèm đề xuất "Khôi phục nhịp học" nếu nghỉ ≥ 3 ngày
    // Trả về view roadmap/index.html
    @GetMapping({ "/lo-trinh", "/roadmap" }) // ← gọi từ: templates/fragments/footer.html dòng 39, templates/fragments/navbar.html dòng 30, templates/fragments/navbar.html dòng 262, templates/learner/dashboard.html dòng 65 … (+7)
    public String roadmap(HttpSession session, Model model) { // hàm roadmap: lộ trình (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (currentUser == null) {
            return "redirect:/login"; // chuyển hướng về /login → AuthController.login() dòng 75
        }
        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Cờ VIP (một số ô bài chỉ mở cho VIP)
        model.addAttribute("isVip", currentUser.isVip());
        // Lộ trình của người học
        StudyPlan plan;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi LearnerRoadmapService.ensure(): tìm lộ trình theo email (owner), chưa có thì tạo theo cấp mục tiêu (trackFor)
            plan = roadmaps.ensure(owner(session), trackFor(session)); // → LearnerRoadmapService.ensure() dòng 55 → RoadmapController.owner() dòng 491 → RoadmapController.trackFor() dòng 418
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Không tạo được (vd chưa có bản chương trình phát hành)
            // Tiêu đề tab
            model.addAttribute("pageTitle", "Lộ trình học theo ngày");
            // Mục navbar đang sáng
            model.addAttribute("activePage", "roadmap");
            // Thông báo lỗi hiển thị trên trang
            model.addAttribute("loadError", e.getMessage());
            // Trả về template roadmap/index.html (chỉ hiện lỗi)
            return "roadmap/index"; // → templates/roadmap/index.html
        }
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Lộ trình học theo ngày");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "roadmap");
        // Tên gọi của học viên (LearnerRoadmapService.givenName lấy phần tên từ họ tên đầy đủ)
        model.addAttribute("learnerName", LearnerRoadmapService.givenName(displayName(session))); // → LearnerRoadmapService.givenName() dòng 503 → RoadmapController.displayName() dòng 478
        // Chuỗi "TOPIK 2 → TOPIK 4" (hàm levelPath bên dưới)
        model.addAttribute("levelPath", levelPath(session)); // → RoadmapController.levelPath() dòng 434
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi LearnerRoadmapService.view(): dựng lịch học (ngày, ô bài, tuần, pha, ô đã xong)
            Map<String, Object> schedule = roadmaps.view(plan); // → LearnerRoadmapService.view() dòng 233
            // Lịch học cho template
            model.addAttribute("plan", schedule);
            // Gọi LearnerRoadmapService.rhythmOffer(): nếu nghỉ liên tiếp ≥ 3 ngày thì trả đề xuất khôi phục (banner), không thì null
            model.addAttribute("rhythm", roadmaps.rhythmOffer(plan, schedule)); // → LearnerRoadmapService.rhythmOffer() dòng 154
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi dựng lịch -> hiện thông báo
            model.addAttribute("loadError", e.getMessage());
        }
        // Trả về template src/main/resources/templates/roadmap/index.html
        return "roadmap/index"; // → templates/roadmap/index.html
    }

    // ===== KHÔI PHỤC NHỊP HỌC =====
    // URL: POST /lo-trinh/khoi-phuc-nhip (nút "Khôi phục nhịp học ngay" trên banner ở roadmap/index.html)
    // Dời ngày bắt đầu lộ trình về sau đúng số ngày đã lỡ, giữ nguyên thứ tự dạng bài và nhịp ôn tập
    @PostMapping("/lo-trinh/khoi-phuc-nhip") // ← gọi từ: templates/roadmap/index.html dòng 183
    public String restoreRhythm(HttpSession session) { // hàm restoreRhythm: restore Rhythm (trả String)
        // Chưa đăng nhập -> trang đăng nhập
        if (AuthHelper.getLoggedInUser(session) == null) { // → AuthHelper.getLoggedInUser() dòng 16
            return "redirect:/login"; // chuyển hướng về /login → AuthController.login() dòng 75
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi LearnerRoadmapService.restoreRhythm(): kiểm tra lại điều kiện, UPDATE start_date trong dbo.study_plans
            roadmaps.restoreRhythm(owner(session)); // → LearnerRoadmapService.restoreRhythm() dòng 133 → RoadmapController.owner() dòng 491
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi -> quay về lộ trình kèm thông báo trên URL (tham số loi)
            return "redirect:/lo-trinh?loi=" + url(e.getMessage()); // → RoadmapController.url() dòng 504
        }
        // Tải lại trang lộ trình: ngày bị lỡ đầu tiên thành "Hôm nay", banner biến mất
        return "redirect:/lo-trinh"; // → RoadmapController.roadmap() dòng 69
    }

    // ===== FORM TẠO LỘ TRÌNH CÁ NHÂN =====
    // URL: GET /lo-trinh/tao?track=&days=&minutes=&error= (nút "Tạo lộ trình mới")
    // Trả về view roadmap/create.html kèm bản xem trước lộ trình theo lựa chọn hiện tại
    @GetMapping({ "/lo-trinh/tao", "/roadmap/create" }) // ← gọi từ: templates/learner/today.html dòng 30, templates/roadmap/create.html dòng 60, templates/roadmap/index.html dòng 31
    public String createForm(@RequestParam(defaultValue = "TOPIK_II") String track, // hàm createForm: tạo form (trả String)
            @RequestParam(required = false) Integer days, // days = tham số query / form (không bắt buộc)
            @RequestParam(defaultValue = "20") int minutes, // minutes = tham số query / form (mặc định 20)
            @RequestParam(required = false) String error, // error = tham số query / form (không bắt buộc)
            HttpSession session, Model model) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view
        // Chưa đăng nhập -> trang đăng nhập
        if (AuthHelper.getLoggedInUser(session) == null) { // → AuthHelper.getLoggedInUser() dòng 16
            return "redirect:/login"; // chuyển hướng về /login → AuthController.login() dòng 75
        }
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Tạo lộ trình học cá nhân");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "roadmap");
        // Số phút học mỗi ngày đang chọn
        model.addAttribute("minutes", minutes);
        // Thông báo lỗi (khi create() thất bại và chuyển về đây)
        model.addAttribute("error", error);
        // Số ngày yêu cầu; không truyền thì dùng mặc định PlacementRules.defaultSpan()
        int requested = days == null ? PlacementRules.defaultSpan() : days; // → PlacementRules.defaultSpan() dòng 292
        // Cấp thi đã chọn
        Track chosen;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi LearnerRoadmapService.trackOf(): đổi chuỗi "TOPIK_I"/"TOPIK_II" thành enum
            chosen = LearnerRoadmapService.trackOf(track); // → LearnerRoadmapService.trackOf() dòng 660
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Sai giá trị -> mặc định TOPIK II
            chosen = Track.TOPIK_II;
        }
        // Cấp thi cho form
        model.addAttribute("track", chosen);
        // Gọi LearnerRoadmapService.find(): lộ trình hiện tại (nếu có)
        StudyPlan current = roadmaps.find(owner(session)); // → LearnerRoadmapService.find() dòng 47 → RoadmapController.owner() dòng 491
        // Có lộ trình cũ -> hiện tóm tắt để học viên biết sẽ thay thế
        if (current != null) {
            // Vd "TOPIK II · 90 ngày · bản v3"
            model.addAttribute("current", current.getTrack().getLabel() + " · " + current.getTotalDays()
                    + " ngày · bản " + current.getVersionCode()); // tiếp biểu thức của dòng trên
        }
        // Gọi LearnerRoadmapService.published(): bản chương trình đang phát hành
        ProgramVersion published = roadmaps.published(); // → LearnerRoadmapService.published() dòng 64
        // Chưa có bản phát hành -> không tạo được lộ trình
        if (published == null) {
            // Cờ báo thiếu bản chương trình
            model.addAttribute("missing", true);
            // Trả về form (chỉ hiện thông báo)
            return "roadmap/create"; // → templates/roadmap/create.html
        }
        // Mã bản chương trình
        model.addAttribute("version", published.getVersionCode());
        // Thông tin thanh chọn số ngày và ngày kết thúc, tính từ hôm nay (hàm fillSpan bên dưới)
        fillSpan(model, LocalDate.now(), requested); // → RoadmapController.fillSpan() dòng 362
        // Bản xem trước lộ trình (hàm showPreview bên dưới)
        showPreview(model, chosen, requested, published); // → RoadmapController.showPreview() dòng 392
        // Trả về template src/main/resources/templates/roadmap/create.html
        return "roadmap/create"; // → templates/roadmap/create.html
    }

    // ===== LƯU LỘ TRÌNH MỚI =====
    // URL: POST /lo-trinh (nút "Tạo lộ trình" ở roadmap/create.html; form gửi track, days, minutes)
    @PostMapping({ "/lo-trinh", "/roadmap" }) // ← gọi từ: templates/roadmap/create.html dòng 156
    public String create(@RequestParam String track, // hàm create: tạo (trả String)
            @RequestParam int days, // days = tham số query / form
            @RequestParam int minutes, // minutes = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Chưa đăng nhập -> trang đăng nhập
        if (AuthHelper.getLoggedInUser(session) == null) { // → AuthHelper.getLoggedInUser() dòng 16
            return "redirect:/login"; // chuyển hướng về /login → AuthController.login() dòng 75
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi LearnerRoadmapService.open(): tạo/thay lộ trình (INSERT/UPDATE dbo.study_plans) theo cấp, số ngày, số phút
            roadmaps.open(owner(session), LearnerRoadmapService.trackOf(track), days, minutes); // → LearnerRoadmapService.open() dòng 79 → RoadmapController.owner() dòng 491 → LearnerRoadmapService.trackOf() dòng 660
            // Sang trang lộ trình
            return "redirect:/lo-trinh"; // → RoadmapController.roadmap() dòng 69
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi -> quay lại form, giữ nguyên lựa chọn và kèm thông báo
            return "redirect:/lo-trinh/tao?track=" + track + "&days=" + days + "&minutes=" + minutes // → RoadmapController.createForm() dòng 143
                    + "&error=" + url(e.getMessage()); // tiếp biểu thức của dòng trên → RoadmapController.url() dòng 504
        }
    }

    // ===== ĐÁNH DẤU 1 Ô BÀI ĐÃ XONG / CHƯA XONG (AJAX) =====
    // URL: POST /lo-trinh/tien-do?day=&slot=&done=1|0 (ô tick trên lưới lộ trình)
    // Trả JSON {ok, done} với done = danh sách ô đã hoàn thành sau khi cập nhật
    @PostMapping("/lo-trinh/tien-do")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> mark(@RequestParam int day, // hàm mark: mark (trả ResponseEntity<Map<String, Ob…)
            @RequestParam int slot, // slot = tham số query / form
            @RequestParam(defaultValue = "1") String done, // done = tham số query / form (mặc định 1)
            HttpSession session) { // session = phiên đăng nhập (session)
        // Chưa đăng nhập -> HTTP 401
        if (AuthHelper.getLoggedInUser(session) == null) { // → AuthHelper.getLoggedInUser() dòng 16
            return ResponseEntity.status(401).body(Map.of("ok", false, "message", "Unauthorized")); // trả HTTP 401
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // done khác "0" và khác "false" -> đánh dấu xong; ngược lại bỏ đánh dấu
            boolean finished = !"0".equals(done) && !"false".equalsIgnoreCase(done);
            // Gọi LearnerRoadmapService.setDone(): cập nhật done_keys trong dbo.study_plans; HTTP 200
            return ResponseEntity.ok(Map.of("ok", true,
                    "done", roadmaps.setDone(owner(session), day, slot, finished))); // tiếp chuỗi của dòng trên → LearnerRoadmapService.setDone() dòng 519 → RoadmapController.owner() dòng 491
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Ngày/ô không hợp lệ -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        }
    }

    // ===== FORM ĐIỀU CHỈNH LỘ TRÌNH =====
    // URL: GET /lo-trinh/dieu-chinh?track=&days=&minutes=&error= (nút "Điều chỉnh" ở trang lộ trình)
    // Hiện thông số hiện tại, thông số bản chương trình (nhịp ôn, chia pha...) và bản xem trước theo lựa chọn mới
    @GetMapping({ "/lo-trinh/dieu-chinh", "/roadmap/adjust" }) // ← gọi từ: templates/learner/profile.html dòng 186, templates/learner/profile.html dòng 209, templates/roadmap/adjust.html dòng 58, templates/roadmap/index.html dòng 51
    public String adjustForm(@RequestParam(required = false) String track, // hàm adjustForm: adjust form (trả String)
            @RequestParam(required = false) Integer days, // days = tham số query / form (không bắt buộc)
            @RequestParam(required = false) Integer minutes, // minutes = tham số query / form (không bắt buộc)
            @RequestParam(required = false) String error, // error = tham số query / form (không bắt buộc)
            HttpSession session, Model model) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view
        // Chưa đăng nhập -> trang đăng nhập
        if (AuthHelper.getLoggedInUser(session) == null) { // → AuthHelper.getLoggedInUser() dòng 16
            return "redirect:/login"; // chuyển hướng về /login → AuthController.login() dòng 75
        }
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Điều chỉnh lộ trình học");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "roadmap");
        // Thông báo lỗi (khi adjust() thất bại và chuyển về đây)
        model.addAttribute("error", error);
        try { // bắt lỗi cho khối lệnh bên dưới
            // Lấy (hoặc tạo) lộ trình hiện tại
            StudyPlan plan = roadmaps.ensure(owner(session), trackFor(session)); // → LearnerRoadmapService.ensure() dòng 55 → RoadmapController.owner() dòng 491 → RoadmapController.trackFor() dòng 418
            // Cấp thi đang chọn trên form
            Track chosen;
            try { // bắt lỗi cho khối lệnh bên dưới
                // Không truyền -> giữ cấp của lộ trình; có truyền -> đổi chuỗi thành enum
                chosen = track == null || track.isBlank() ? plan.getTrack() : LearnerRoadmapService.trackOf(track); // → LearnerRoadmapService.trackOf() dòng 660
            } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
                // Sai giá trị -> giữ cấp của lộ trình
                chosen = plan.getTrack();
            }
            // Số ngày: không truyền thì giữ số ngày hiện tại
            int safeDays = days == null ? plan.getTotalDays() : days;
            // Số phút/ngày: không truyền thì giữ hiện tại
            int safeMinutes = minutes == null ? plan.getMinutesPerDay() : minutes;
            // Bản chương trình đang phát hành
            ProgramVersion published = roadmaps.published(); // → LearnerRoadmapService.published() dòng 64
            // Số ngày hiện tại (khối "Lộ trình hiện tại")
            model.addAttribute("planDays", plan.getTotalDays());
            // Số phút hiện tại
            model.addAttribute("planMinutes", plan.getMinutesPerDay());
            // Cấp hiện tại
            model.addAttribute("planTrack", plan.getTrack().getLabel());
            // Mã bản chương trình lộ trình đang dùng
            model.addAttribute("planVersion", plan.getVersionCode());
            // Cấp đang chọn trên form
            model.addAttribute("track", chosen);
            // Số ngày đang chọn
            model.addAttribute("days", safeDays);
            // Số phút đang chọn
            model.addAttribute("minutes", safeMinutes);
            // Chưa có bản phát hành
            if (published == null) {
                // Cờ báo thiếu
                model.addAttribute("missing", true);
                // Trả về form (chỉ hiện thông báo)
                return "roadmap/adjust"; // → templates/roadmap/adjust.html
            }
            // Mã bản phát hành
            model.addAttribute("version", published.getVersionCode());
            // Khoảng cách các lần ôn (vd 1, 3, 7 ngày)
            model.addAttribute("reviewOffsets", published.getReviewOffsets());
            // Tỉ lệ chia các pha
            model.addAttribute("phaseSplit", published.getPhaseSplit());
            // Số buổi mỗi dạng
            model.addAttribute("sessions", published.getSessionsPerType());
            // Số câu mỗi buổi
            model.addAttribute("questions", published.getQuestionsPerSession());
            // Gọi LearnerRoadmapService.typeOrder(): thứ tự dạng bài của cấp đã chọn
            model.addAttribute("typeOrder", roadmaps.typeOrder(chosen)); // → LearnerRoadmapService.typeOrder() dòng 220
            // Thanh chọn số ngày, tính từ ngày bắt đầu lộ trình hiện tại
            fillSpan(model, plan.getStartDate(), safeDays); // → RoadmapController.fillSpan() dòng 362
            // Bản xem trước theo lựa chọn mới
            showPreview(model, chosen, safeDays, published); // → RoadmapController.showPreview() dòng 392
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi -> hiện thông báo
            model.addAttribute("error", e.getMessage());
            // Chưa có dữ liệu thanh chọn ngày thì điền mặc định tính từ hôm nay để form vẫn dùng được
            if (model.getAttribute("goalDays") == null) {
                fillSpan(model, LocalDate.now(), days == null ? PlacementRules.defaultSpan() : days); // gọi hàm fillSpan() → RoadmapController.fillSpan() dòng 362 → PlacementRules.defaultSpan() dòng 292
            }
        }
        // Trả về template src/main/resources/templates/roadmap/adjust.html
        return "roadmap/adjust"; // → templates/roadmap/adjust.html
    }

    // ===== LƯU ĐIỀU CHỈNH LỘ TRÌNH =====
    // URL: POST /lo-trinh/dieu-chinh (nút "Lưu điều chỉnh" ở roadmap/adjust.html; form gửi track, days, minutes)
    // Dựng lại lịch theo số ngày/cấp mới, giữ lại các bài đã hoàn thành nếu còn nằm trong lịch mới
    @PostMapping({ "/lo-trinh/dieu-chinh", "/roadmap/adjust" })
    public String adjust(@RequestParam String track, // hàm adjust: adjust (trả String)
            @RequestParam int days, // days = tham số query / form
            @RequestParam int minutes, // minutes = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Chưa đăng nhập -> trang đăng nhập
        if (AuthHelper.getLoggedInUser(session) == null) { // → AuthHelper.getLoggedInUser() dòng 16
            return "redirect:/login"; // chuyển hướng về /login → AuthController.login() dòng 75
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi LearnerRoadmapService.reshape(): chuẩn hóa số ngày, dựng lại lịch, ánh xạ lại ô đã xong, UPDATE dbo.study_plans
            roadmaps.reshape(owner(session), LearnerRoadmapService.trackOf(track), days, minutes); // → LearnerRoadmapService.reshape() dòng 108 → RoadmapController.owner() dòng 491 → LearnerRoadmapService.trackOf() dòng 660
            // Sang trang lộ trình
            return "redirect:/lo-trinh"; // → RoadmapController.roadmap() dòng 69
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi -> quay lại form điều chỉnh, giữ lựa chọn và kèm thông báo
            return "redirect:/lo-trinh/dieu-chinh?track=" + track + "&days=" + days + "&minutes=" + minutes // → RoadmapController.adjustForm() dòng 253
                    + "&error=" + url(e.getMessage()); // tiếp biểu thức của dòng trên → RoadmapController.url() dòng 504
        }
    }

    // Hàm phụ: điền dữ liệu thanh chọn số ngày (giống bài kiểm tra trình độ): giới hạn, mốc tháng, ngày đích, ngày kết thúc.
    // Ngày tính từ ngày bắt đầu lịch (start)
    // [Luồng] Gọi từ: RoadmapController.createForm() dòng 193, RoadmapController.adjustForm() dòng 320, 328
    private static void fillSpan(Model model, LocalDate start, int days) {
        // 30 ngày được đổi thành 31 (tối thiểu của lộ trình)
        int shown = days == 30 ? 31 : days;
        // Giá trị vô lý -> dùng mặc định
        if (shown < 1 || shown > 400)
            shown = PlacementRules.defaultSpan(); // cập nhật shown → PlacementRules.defaultSpan() dòng 292
        // Số ngày tối thiểu (31)
        model.addAttribute("minDays", PlacementRules.MIN_DAYS);
        // Số ngày tối đa (200)
        model.addAttribute("maxDays", PlacementRules.MAX_DAYS);
        // Số ngày đang chọn
        model.addAttribute("goalDays", shown);
        // Ngày đích = ngày bắt đầu + (số ngày - 1)
        model.addAttribute("goalDate", start.plusDays((long) shown - 1));
        // Ngày đích sớm nhất có thể chọn
        model.addAttribute("earliest", start.plusDays(PlacementRules.MIN_DAYS - 1L));
        // Ngày đích muộn nhất có thể chọn
        model.addAttribute("latest", start.plusDays(PlacementRules.MAX_DAYS - 1L));
        // Các mốc tháng trên thanh trượt
        model.addAttribute("dayMarks", PlacementRules.dayMarks()); // → PlacementRules.dayMarks() dòng 282
        // Ngày bắt đầu dạng chuỗi ISO (JS tính ngày đích khi kéo thanh trượt)
        model.addAttribute("spanStart", start.toString());
        // Bật cập nhật ngày đích ngay khi kéo
        model.addAttribute("liveSpan", true);
        // Ngày kết thúc dạng dd/MM/yyyy
        model.addAttribute("endDate", start.plusDays((long) shown - 1).format(END_LABEL));
    }

    // Hàm phụ: dựng bản xem trước lộ trình (số bài mới/ôn/mini/full) và cảnh báo dạng bài thiếu buổi
    // [Luồng] Gọi từ: RoadmapController.createForm() dòng 195, RoadmapController.adjustForm() dòng 322
    private void showPreview(Model model, Track track, int days, ProgramVersion published) {
        // 30 ngày được đổi thành 31
        int previewDays = days == 30 ? 31 : days;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Ngoài khoảng 31–200 ngày -> báo lỗi
            if (previewDays < PlacementRules.MIN_DAYS || previewDays > PlacementRules.MAX_DAYS) {
                throw new ExamDomainException("Lộ trình từ 31 đến 200 ngày."); // báo lỗi: Lộ trình từ 31 đến 200 ngày.
            }
            // Gọi LearnerRoadmapService.preview(): phác thảo lộ trình theo cấp + số ngày
            RoadmapSketch.Result preview = roadmaps.preview(track, previewDays); // → LearnerRoadmapService.preview() dòng 70
            // Bản xem trước cho template
            model.addAttribute("preview", preview);
            // Gọi RoadmapSketch.incomplete(): các dạng bài không đủ số buổi theo bản chương trình (cảnh báo)
            model.addAttribute("shortfalls", RoadmapSketch.incomplete(preview, published.getSessionsPerType())); // → RoadmapSketch.incomplete() dòng 107
            // Tổng số bài = bài mới + bài ôn + mini test + full test
            model.addAttribute("lessonCount", preview.newCount() + preview.reviewCount()
                    + preview.miniCount() + preview.fullCount()); // tiếp biểu thức của dòng trên
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Chưa có lỗi nào khác thì hiện lỗi này
            if (model.getAttribute("error") == null)
                model.addAttribute("error", e.getMessage()); // đưa "error" sang view (lấy từ e.getMessage())
        }
    }

    // Hàm phụ: chọn cấp thi theo trình độ mục tiêu của người dùng (TOPIK 1–2 -> TOPIK I, còn lại -> TOPIK II)
    // [Luồng] Gọi từ: RoadmapController.roadmap() dòng 84, RoadmapController.adjustForm() dòng 270
    private static Track trackFor(HttpSession session) {
        // Người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Trình độ mục tiêu viết hoa; không có thì chuỗi rỗng
        String level = user == null || user.getTargetLevel() == null ? "" : user.getTargetLevel().toUpperCase();
        // Mục tiêu là cấp 1 hoặc 2 -> TOPIK I
        if (level.equals("TOPIK_I") || level.equals("TOPIK_1") || level.equals("TOPIK_2")
                || level.endsWith("_1") || level.endsWith("_2")) { // tiếp biểu thức của dòng trên
            return Track.TOPIK_I; // trả Track.TOPIK_I
        }
        // Còn lại -> TOPIK II
        return Track.TOPIK_II;
    }

    // Hàm phụ: chuỗi "trình độ hiện tại → mục tiêu" để hiển thị, vd "TOPIK 2 → TOPIK 4"
    // [Luồng] Gọi từ: RoadmapController.roadmap() dòng 103
    private static String levelPath(HttpSession session) {
        // Người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không có -> không hiển thị
        if (user == null)
            return null; // trả null
        // Trình độ hiện tại dạng đẹp
        String from = prettyLevel(user.getCurrentLevel()); // → RoadmapController.prettyLevel() dòng 456
        // Trình độ mục tiêu dạng đẹp
        String to = prettyLevel(user.getTargetLevel()); // → RoadmapController.prettyLevel() dòng 456
        // Có cả 2 và khác nhau -> "from → to"
        if (from != null && to != null && !from.equals(to))
            return from + " → " + to; // trả from + " → " + to
        // Chỉ có mục tiêu
        if (to != null)
            return to; // trả to
        // Chỉ có hiện tại (hoặc null)
        return from;
    }

    // Hàm phụ: đổi mã trình độ như "TOPIK_3" / "topik-3" thành "TOPIK 3"
    // [Luồng] Gọi từ: RoadmapController.levelPath() dòng 441, 443
    private static String prettyLevel(String raw) {
        // Rỗng -> null
        if (raw == null || raw.isBlank())
            return null; // trả null
        // Viết hoa, đổi khoảng trắng và gạch ngang thành gạch dưới
        String value = raw.trim().toUpperCase().replace(' ', '_').replace('-', '_');
        // Bắt đầu bằng "TOPIK_"
        if (value.startsWith("TOPIK_")) {
            // Phần sau "TOPIK_"
            String rest = value.substring("TOPIK_".length());
            // Là 1 chữ số -> "TOPIK n"
            if (rest.matches("[0-9]"))
                return "TOPIK " + rest; // trả "TOPIK " + rest
            // Dạng khác (vd "I", "II") -> cũng ghép "TOPIK ..."
            return "TOPIK " + rest;
        }
        // Không theo mẫu -> giữ nguyên
        return raw.trim();
    }

    // Hàm phụ: tên hiển thị của người dùng; không có thì "bạn"
    // [Luồng] Gọi từ: RoadmapController.roadmap() dòng 101
    private static String displayName(HttpSession session) {
        // Người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Có họ tên -> dùng họ tên
        if (user != null && user.getFullName() != null && !user.getFullName().isBlank()) {
            return user.getFullName(); // trả kết quả của user.getFullName()
        }
        // Không có -> "bạn"
        return "bạn";
    }

    // Hàm phụ: khóa chủ sở hữu lộ trình = email viết thường (cột owner_email của dbo.study_plans); không có thì "guest"
    // [Luồng] Gọi từ: RoadmapController.roadmap() dòng 84, RoadmapController.restoreRhythm() dòng 130, RoadmapController.createForm() dòng 174, RoadmapController.create() dòng 213, RoadmapController.mark() dòng 242, RoadmapController.adjustForm() dòng 270 … (+1 nơi khác)
    private static String owner(HttpSession session) {
        // Người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Có email -> email đã cắt khoảng trắng và viết thường
        if (user != null && user.getEmail() != null && !user.getEmail().isBlank()) {
            return user.getEmail().trim().toLowerCase(); // trả kết quả của user.getEmail()
        }
        // Không có -> "guest"
        return "guest";
    }

    // Hàm phụ: mã hóa chuỗi để đặt vào URL (thông báo lỗi trên redirect)
    // [Luồng] Gọi từ: RoadmapController.restoreRhythm() dòng 133, RoadmapController.create() dòng 219, RoadmapController.adjust() dòng 355
    private static String url(String text) {
        // Mã hóa UTF-8
        return java.net.URLEncoder.encode(text, java.nio.charset.StandardCharsets.UTF_8);
    }
}
