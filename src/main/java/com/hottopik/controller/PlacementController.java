// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Entity nguồn đề (bảng dbo.exam_sources)
import com.hottopik.entity.exam.ExamSource;
// Entity lượt làm bài kiểm tra trình độ (bảng dbo.placement_attempts)
import com.hottopik.entity.exam.PlacementAttempt;
// Enum trạng thái nguồn đề (ACTIVE...)
import com.hottopik.entity.exam.SourceStatus;
// Enum cấp thi: TOPIK_I, TOPIK_II
import com.hottopik.entity.exam.Track;
// Repository truy vấn bảng dbo.exam_sources
import com.hottopik.repository.exam.ExamSourceRepository;
// Service bài kiểm tra trình độ: tạo lượt, lấy câu, chấm, kết quả, xem lại
import com.hottopik.service.PlacementService;
// Record kết quả bài kiểm tra (cấp đạt được, điểm...)
import com.hottopik.service.PlacementService.ResultView;
// Service người dùng (lưu cấu hình lộ trình vào tài khoản)
import com.hottopik.service.UserService;
// Lỗi nghiệp vụ (thông báo tiếng Việt cho người dùng)
import com.hottopik.service.exam.ExamDomainException;
// Service nhập đề: tìm file media
import com.hottopik.service.exam.ExamImportService;
// Service lộ trình của học viên (tạo lộ trình sau khi kiểm tra)
import com.hottopik.service.exam.LearnerRoadmapService;
// Quy tắc kiểm tra trình độ: điểm mỗi câu, ngưỡng cấp, số ngày min/max, mục tiêu hợp lệ...
import com.hottopik.service.exam.PlacementRules;
// Enum loại đề kiểm tra (TOPIK_I...) kèm tiêu đề
import com.hottopik.service.exam.PlacementRules.Paper;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Ghi log
import org.slf4j.Logger;
// Tạo logger
import org.slf4j.LoggerFactory;
// Lỗi truy cập DB (thiếu bảng, mất kết nối...)
import org.springframework.dao.DataAccessException;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// Map nhiều giá trị cho 1 khóa (toàn bộ tham số form)
import org.springframework.util.MultiValueMap;
// @GetMapping, @PostMapping, @PathVariable, @RequestParam
import org.springframework.web.bind.annotation.*;
// Gửi thông báo flash sang trang sau redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Ngoại lệ đọc file
import java.io.IOException;
// Làm việc với file
import java.nio.file.Files;
// Đường dẫn file
import java.nio.file.Path;
// Kiểu ngày
import java.time.LocalDate;
// Lỗi khi đọc chuỗi ngày sai định dạng
import java.time.format.DateTimeParseException;
// Tính khoảng cách giữa 2 ngày
import java.time.temporal.ChronoUnit;
// Danh sách có thể thêm phần tử
import java.util.ArrayList;
// Map giữ thứ tự thêm vào
import java.util.LinkedHashMap;
// Kiểu danh sách
import java.util.List;
// Kiểu map key-value
import java.util.Map;
// Kiểu "có thể rỗng"
import java.util.Optional;
// Gom stream thành map
import java.util.stream.Collectors;

// Controller Bài kiểm tra trình độ (placement) và tạo lộ trình từ kết quả:
// giới thiệu -> làm bài 20 câu (10 Nghe + 10 Đọc) -> kết quả -> chọn mục tiêu & thời gian -> sinh lộ trình
// Hoặc học viên tự khai trình độ (/placement/khai) rồi sinh lộ trình
@Controller
public class PlacementController { // khai báo class PlacementController

    // Logger ghi cảnh báo khi DB lỗi
    private static final Logger log = LoggerFactory.getLogger(PlacementController.class);
    // Thông báo khi DB thiếu bảng lưu lượt làm
    static final String DATABASE_NOT_READY = "Chưa mở được bài kiểm tra vì database local thiếu bảng lưu lượt làm. Không phải vì chưa có câu hỏi. Tắt app rồi chạy lại profile local.";

    // Service bài kiểm tra trình độ
    private final PlacementService placement;
    // Service người dùng
    private final UserService users;
    // Service lộ trình
    private final LearnerRoadmapService roadmaps;
    // Service nhập đề (media)
    private final ExamImportService imports;
    // Repository nguồn đề
    private final ExamSourceRepository sources;

    // Constructor: Spring truyền các service/repository vào
    // [Luồng] Constructor: Spring tự tạo bean PlacementController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public PlacementController(PlacementService placement, UserService users, LearnerRoadmapService roadmaps,
                               ExamImportService imports, ExamSourceRepository sources) { // imports = imports; sources = sources
        // Gán service kiểm tra trình độ
        this.placement = placement;
        // Gán service người dùng
        this.users = users;
        // Gán service lộ trình
        this.roadmaps = roadmaps;
        // Gán service nhập đề
        this.imports = imports;
        // Gán repository nguồn đề
        this.sources = sources;
    }

    // ===== TRANG GIỚI THIỆU BÀI KIỂM TRA TRÌNH ĐỘ =====
    // URL: GET /placement (nút "Kiểm tra trình độ" ở màn Onboarding)
    // Trả về view placement/intro.html: tiêu đề đề, số câu, nút "Bắt đầu"
    @GetMapping("/placement") // ← gọi từ: templates/error.html dòng 64, templates/onboarding/index.html dòng 57, templates/topik/index.html dòng 233
    public String intro(HttpSession session, Model model) { // hàm intro: intro (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PlacementRules.learnerPaper(): loại đề dành cho học viên
            Paper chosen = PlacementRules.learnerPaper(); // → PlacementRules.learnerPaper() dòng 63
            // Tiêu đề tab = tên đề
            model.addAttribute("pageTitle", chosen.title()); // → PlacementRules.Paper.title() dòng 41
            // Gọi PlacementService.paper(): thông tin đề (số câu Nghe/Đọc, có đủ câu không)
            model.addAttribute("sheet", placement.paper(chosen.name())); // → PlacementService.paper() dòng 107
            // Người dùng hiện tại
            model.addAttribute("currentUser", user);
            // Trả về template src/main/resources/templates/placement/intro.html
            return "placement/intro"; // → templates/placement/intro.html
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi nghiệp vụ (vd ngân hàng chưa đủ câu)
            // Tiêu đề tab
            model.addAttribute("pageTitle", "Bài kiểm tra trình độ");
            // Thông báo lỗi trên trang
            model.addAttribute("placementError", e.getMessage());
            // Người dùng hiện tại
            model.addAttribute("currentUser", user);
            // Trả về template placement/intro.html (hiện lỗi)
            return "placement/intro"; // → templates/placement/intro.html
        } catch (DataAccessException e) { // nếu gặp lỗi DataAccessException
            // Lỗi DB -> trang giới thiệu kèm thông báo DB (hàm placementDown cuối file)
            return placementDown(model, user, e); // → PlacementController.placementDown() dòng 659
        }
    }

    // ===== BẮT ĐẦU LÀM BÀI KIỂM TRA =====
    // URL: POST /placement/start?paper=... (nút "Bắt đầu" ở placement/intro.html)
    @PostMapping("/placement/start") // ← gọi từ: templates/placement/intro.html dòng 35
    public String start(@RequestParam String paper, HttpSession session, RedirectAttributes flash) { // hàm start: bắt đầu (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PlacementService.start(): chọn câu và tạo lượt làm (INSERT dbo.placement_attempts + các dòng câu hỏi)
            PlacementAttempt attempt = placement.start(user.getId(), user.getEmail(), paper); // → PlacementService.start() dòng 143
            // Sang trang làm bài play()
            return "redirect:/placement/play/" + attempt.getId();
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi nghiệp vụ -> thông báo
            flash.addFlashAttribute("placementError", e.getMessage());
            // Về trang giới thiệu (safe() chuẩn hóa mã đề)
            return "redirect:/placement?paper=" + safe(paper); // → PlacementController.safe() dòng 674
        } catch (DataAccessException e) { // nếu gặp lỗi DataAccessException
            // Ghi log cảnh báo lỗi DB
            log.warn("Không mở được bài kiểm tra trình độ: {}", e.toString());
            // Thông báo lỗi DB (hàm databaseMessage cuối file)
            flash.addFlashAttribute("placementError", databaseMessage(e)); // → PlacementController.databaseMessage() dòng 644
            // Về trang giới thiệu
            return "redirect:/placement"; // → PlacementController.intro() dòng 120
        }
    }

    // ===== TRANG LÀM BÀI KIỂM TRA =====
    // URL: GET /placement/play/{id} (id = mã lượt làm)
    // Trả về view placement/play.html: 20 câu, đồng hồ 20 phút
    @GetMapping("/placement/play/{id}")
    public String play(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes flash) { // hàm play: phát (trả String)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Nạp lượt làm và kiểm tra thuộc người dùng (hàm owned cuối file)
            PlacementAttempt attempt = owned(id, session); // → PlacementController.owned() dòng 629
            // Đã nộp -> sang trang kết quả
            if (attempt.getCompletedAt() != null) return "redirect:/placement/result/" + id;
            // Loại đề từ mã đề lưu trên lượt làm
            Paper paper = Paper.fromCode(attempt.getPaperCode()); // → PlacementRules.Paper.fromCode() dòng 51
            // Tiêu đề tab
            model.addAttribute("pageTitle", paper.title()); // → PlacementRules.Paper.title() dòng 41
            // Lượt làm
            model.addAttribute("attempt", attempt);
            // Loại đề
            model.addAttribute("paper", paper);
            // Gọi PlacementService.questions(): danh sách câu của lượt (QuestionView: đề, audio, ảnh, phương án)
            model.addAttribute("questions", placement.questions(attempt)); // → PlacementService.questions() dòng 235
            // Người dùng hiện tại
            model.addAttribute("currentUser", AuthHelper.getLoggedInUser(session)); // → AuthHelper.getLoggedInUser() dòng 16
            // Thời gian làm bài (phút)
            model.addAttribute("minutes", 20);
            // Trả về template src/main/resources/templates/placement/play.html
            return "placement/play"; // → templates/placement/play.html
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lượt không thuộc người dùng / không tồn tại -> thông báo
            flash.addFlashAttribute("placementError", e.getMessage());
            // Về màn Onboarding
            return "redirect:/onboarding"; // → OnboardingController.onboarding() dòng 20
        } catch (DataAccessException e) { // nếu gặp lỗi DataAccessException
            // Ghi log lỗi DB
            log.warn("Không mở được bài làm trình độ: {}", e.toString());
            // Thông báo lỗi DB
            flash.addFlashAttribute("placementError", databaseMessage(e)); // → PlacementController.databaseMessage() dòng 644
            // Về trang giới thiệu
            return "redirect:/placement"; // → PlacementController.intro() dòng 120
        }
    }

    // Kiểm tra một câu: chấm ở server và khóa đáp án đầu tiên; trang làm bài không chứa đáp án
    @PostMapping("/placement/check/{id}/{questionId}")
    @ResponseBody
    public org.springframework.http.ResponseEntity<Map<String, Object>> check(@PathVariable Long id, @PathVariable Long questionId,
                                                                              @RequestParam int selected, HttpSession session) {
        try {
            PlacementAttempt attempt = owned(id, session);
            PlacementService.CheckResult r = placement.check(attempt, questionId, selected);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("answer", r.answer());
            body.put("correct", r.correct());
            body.put("selected", r.selected());
            body.put("explanation", r.explanation() == null || r.explanation().isBlank()
                    ? "Đáp án chính xác là phương án " + r.answer() + "." : r.explanation());
            body.put("script", r.script() == null ? "" : r.script());
            return org.springframework.http.ResponseEntity.ok(body);
        } catch (ExamDomainException e) {
            return org.springframework.http.ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    // ===== NỘP BÀI KIỂM TRA & TÍNH ĐIỂM =====
    // URL: POST /placement/submit/{id} (nút "Nộp bài" ở placement/play.html; form gửi các cặp answer_{questionId})
    // Mỗi câu đúng 10 điểm, tối đa 200. PlacementRules.suggestedLevel(): < 80 -> cấp 0; 80–139 -> cấp 1; ≥ 140 -> cấp 2.
    // Cấp 0–1 gợi ý TOPIK I, cấp 2 gợi ý TOPIK II
    @PostMapping("/placement/submit/{id}") // ← gọi từ: templates/placement/play.html dòng 42
    public String submit(@PathVariable Long id, @RequestParam MultiValueMap<String, String> form, // hàm submit: gửi (trả String)
                         HttpSession session, RedirectAttributes flash) { // session = phiên đăng nhập (session); flash = thông báo flash qua redirect
        try { // bắt lỗi cho khối lệnh bên dưới
            // Nạp lượt làm của người dùng
            PlacementAttempt attempt = owned(id, session); // → PlacementController.owned() dòng 629
            // Lấy các tham số bắt đầu bằng "answer_" thành map questionId -> đáp án đã chọn ("" nếu bỏ trống)
            Map<String, String> answers = form.entrySet().stream()
                    .filter(entry -> entry.getKey().startsWith("answer_")) // lọc phần tử
                    .collect(Collectors.toMap(entry -> entry.getKey().substring("answer_".length()), // gom kết quả
                            entry -> entry.getValue().isEmpty() ? "" : entry.getValue().get(0))); // gọi entry.getValue()
            // Gọi PlacementService.submit(): chấm từng câu, tính điểm Nghe/Đọc, cấp gợi ý; UPDATE dbo.placement_attempts
            placement.submit(attempt, answers); // → PlacementService.submit() dòng 253
            // Sang trang kết quả
            return "redirect:/placement/result/" + id;
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi -> thông báo
            flash.addFlashAttribute("placementError", e.getMessage());
            // Về màn Onboarding
            return "redirect:/onboarding"; // → OnboardingController.onboarding() dòng 20
        }
    }

    // ===== KẾT QUẢ BÀI KIỂM TRA =====
    // URL: GET /placement/result/{id} hoặc /placement/ket-qua/{id}
    // Trả về view placement/result.html: cấp đạt được, điểm Nghe/Đọc, các lựa chọn lộ trình TOPIK I/II
    @GetMapping({"/placement/result/{id}", "/placement/ket-qua/{id}"}) // ← gọi từ: templates/placement/goal.html dòng 69, templates/placement/goal.html dòng 70, templates/placement/review.html dòng 24, templates/placement/review.html dòng 25
    public String result(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes flash) { // hàm result: kết quả (trả String)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Nạp lượt làm của người dùng
            PlacementAttempt attempt = owned(id, session); // → PlacementController.owned() dòng 629
            // Chưa nộp -> quay lại trang làm bài
            if (attempt.getCompletedAt() == null) return "redirect:/placement/play/" + id;
            // Gọi PlacementService.result(): cấp đạt được, cấp thi gợi ý, mô tả
            ResultView result = placement.result(attempt); // → PlacementService.result() dòng 286
            // Tiêu đề tab
            model.addAttribute("pageTitle", "Kết quả kiểm tra trình độ");
            // Kết quả
            model.addAttribute("result", result);
            // Điểm Nghe = số câu Nghe đúng × điểm mỗi câu
            model.addAttribute("listenPoints", attempt.getListenCorrect() * PlacementRules.POINT);
            // Điểm Đọc = số câu Đọc đúng × điểm mỗi câu
            model.addAttribute("readPoints", attempt.getReadCorrect() * PlacementRules.POINT);
            // Điểm tối đa
            model.addAttribute("maxPoints", PlacementRules.MAX_POINTS);
            // Các thẻ lựa chọn lộ trình (hàm choices bên dưới)
            model.addAttribute("choices", choices(result.level())); // → PlacementController.choices() dòng 565
            // Người dùng hiện tại
            model.addAttribute("currentUser", AuthHelper.getLoggedInUser(session)); // → AuthHelper.getLoggedInUser() dòng 16
            // Trả về template src/main/resources/templates/placement/result.html
            return "placement/result"; // → templates/placement/result.html
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi -> thông báo
            flash.addFlashAttribute("placementError", e.getMessage());
            // Về màn Onboarding
            return "redirect:/onboarding"; // → OnboardingController.onboarding() dòng 20
        }
    }

    // ===== XEM LẠI CHI TIẾT TỪNG CÂU =====
    // URL: GET /placement/result/{id}/chi-tiet (nút "Xem chi tiết" ở trang kết quả)
    // Trả về view placement/review.html: từng câu kèm đáp án đã chọn, đáp án đúng; đếm đúng/sai/bỏ trống
    @GetMapping("/placement/result/{id}/chi-tiet") // ← gọi từ: templates/placement/result.html dòng 41, templates/placement/result.html dòng 42
    public String review(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes flash) { // hàm review: xem xét (trả String)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Nạp lượt làm của người dùng
            PlacementAttempt attempt = owned(id, session); // → PlacementController.owned() dòng 629
            // Chưa nộp -> quay lại trang làm bài
            if (attempt.getCompletedAt() == null) return "redirect:/placement/play/" + id;
            // Gọi PlacementService.review(): danh sách câu kèm kết quả
            List<PlacementService.ReviewItem> items = placement.review(attempt); // → PlacementService.review() dòng 301
            // Số câu đúng
            long right = items.stream().filter(PlacementService.ReviewItem::correct).count();
            // Số câu bỏ trống (không chọn)
            long blank = items.stream().filter(item -> item.selected() == null).count();
            // Tiêu đề tab
            model.addAttribute("pageTitle", "Chi tiết bài kiểm tra trình độ");
            // Lượt làm
            model.addAttribute("attempt", attempt);
            // Danh sách câu
            model.addAttribute("items", items);
            // Số câu đúng
            model.addAttribute("right", right);
            // Số câu sai = tổng - đúng - bỏ trống
            model.addAttribute("wrong", items.size() - right - blank);
            // Số câu bỏ trống
            model.addAttribute("blank", blank);
            // Người dùng hiện tại
            model.addAttribute("currentUser", AuthHelper.getLoggedInUser(session)); // → AuthHelper.getLoggedInUser() dòng 16
            // Trả về template src/main/resources/templates/placement/review.html
            return "placement/review"; // → templates/placement/review.html
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi -> thông báo
            flash.addFlashAttribute("placementError", e.getMessage());
            // Về màn Onboarding
            return "redirect:/onboarding"; // → OnboardingController.onboarding() dòng 20
        }
    }

    // ===== TỰ KHAI TRÌNH ĐỘ (KHÔNG LÀM BÀI KIỂM TRA) =====
    // URL: GET /placement/khai (nút "Mình biết trình độ" ở màn Onboarding)
    // Trả về view placement/declare.html: chọn trình độ hiện tại, mục tiêu, ngày đạt mục tiêu
    @GetMapping("/placement/khai") // ← gọi từ: templates/onboarding/index.html dòng 70
    public String declare(HttpSession session, Model model) { // hàm declare: declare (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Mình biết trình độ");
        // Người dùng hiện tại
        model.addAttribute("currentUser", user);
        // Gọi PlacementRules.levelChoices(): các trình độ để chọn
        model.addAttribute("levelChoices", PlacementRules.levelChoices()); // → PlacementRules.levelChoices() dòng 262
        // Ẩn dòng gợi ý khoảng ngày
        model.addAttribute("hideSpanHint", true);
        // Dữ liệu ô chọn ngày (hàm fillDates bên dưới)
        fillDates(model); // → PlacementController.fillDates() dòng 508
        // Trả về template src/main/resources/templates/placement/declare.html
        return "placement/declare"; // → templates/placement/declare.html
    }

    // ===== CHỌN THỜI GIAN ĐẠT MỤC TIÊU (SAU KẾT QUẢ) =====
    // URL: GET /placement/muc-tieu?attempt=&track=&target=|targetI=|targetII= (chọn thẻ lộ trình ở placement/result.html)
    // Trả về view placement/goal.html
    @GetMapping("/placement/muc-tieu") // ← gọi từ: templates/placement/result.html dòng 49
    public String goal(@RequestParam Long attempt, // hàm goal: mục tiêu (trả String)
                       @RequestParam String track, // track = tham số query / form
                       @RequestParam(required = false) Integer target, // target = tham số query / form (không bắt buộc)
                       @RequestParam(required = false) Integer targetI, // targetI = tham số query / form (không bắt buộc)
                       @RequestParam(required = false) Integer targetII, // targetII = tham số query / form (không bắt buộc)
                       HttpSession session, Model model, RedirectAttributes flash) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; flash = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        try { // bắt lỗi cho khối lệnh bên dưới
            // Nạp lượt làm của người dùng
            PlacementAttempt taken = owned(attempt, session); // → PlacementController.owned() dòng 629
            // Chưa nộp -> quay lại trang làm bài
            if (taken.getCompletedAt() == null) return "redirect:/placement/play/" + attempt;
            // Kết quả bài kiểm tra
            ResultView result = placement.result(taken); // → PlacementService.result() dòng 286
            // Đổi chuỗi cấp thi thành enum (sai thì IllegalArgumentException)
            Track chosen = Track.valueOf(track);
            // Mục tiêu đã chọn (hàm postedTarget bên dưới)
            int chosenTarget = postedTarget(chosen, target, targetI, targetII); // → PlacementController.postedTarget() dòng 554
            // Mục tiêu phải thuộc các mục tiêu hợp lệ của cấp thi (PlacementRules.roadmapTargets)
            if (!PlacementRules.roadmapTargets(chosen).contains(chosenTarget)) { // → PlacementRules.roadmapTargets() dòng 238
                throw new ExamDomainException("Mục tiêu không nằm trong lộ trình đã chọn."); // báo lỗi: Mục tiêu không nằm trong lộ trình đã chọn.
            }
            // Điền dữ liệu trang chọn thời gian (hàm fillGoal bên dưới)
            fillGoal(model, user, result.level(), chosen, chosenTarget, attempt); // → PlacementController.fillGoal() dòng 485
            // Trả về template src/main/resources/templates/placement/goal.html
            return "placement/goal"; // → templates/placement/goal.html
        } catch (ExamDomainException | IllegalArgumentException e) { // nếu gặp lỗi ExamDomainException | IllegalArgumentException
            // Lỗi -> thông báo
            flash.addFlashAttribute("placementError", e.getMessage());
            // Về trang kết quả
            return "redirect:/placement/result/" + attempt;
        }
    }

    // ===== SINH LỘ TRÌNH TỪ KẾT QUẢ KIỂM TRA / TỰ KHAI =====
    // URL: POST /placement/sinh (nút "Bắt đầu lộ trình của tôi" ở placement/goal.html hoặc placement/declare.html)
    // Form: attempt (null nếu tự khai), current, target/targetI/targetII, date (ngày đạt mục tiêu), minutes, track
    // Lưu trình độ hiện tại/mục tiêu vào tài khoản (dbo.users), tạo lộ trình (dbo.study_plans) rồi sang /lo-trinh
    @PostMapping("/placement/sinh") // ← gọi từ: templates/placement/declare.html dòng 34, templates/placement/goal.html dòng 41
    public String build(@RequestParam(required = false) Long attempt, // hàm build: dựng (trả String)
                        @RequestParam int current, // current = tham số query / form
                        @RequestParam(required = false) Integer target, // target = tham số query / form (không bắt buộc)
                        @RequestParam(required = false) Integer targetI, // targetI = tham số query / form (không bắt buộc)
                        @RequestParam(required = false) Integer targetII, // targetII = tham số query / form (không bắt buộc)
                        @RequestParam String date, // date = tham số query / form
                        @RequestParam(defaultValue = "20") int minutes, // minutes = tham số query / form (mặc định 20)
                        @RequestParam(required = false) String track, // track = tham số query / form (không bắt buộc)
                        HttpSession session, RedirectAttributes flash) { // session = phiên đăng nhập (session); flash = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // URL quay lại khi lỗi: tự khai -> /placement/khai; có lượt làm -> trang kết quả
        String back = attempt == null ? "/placement/khai" : "/placement/result/" + attempt;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Mục tiêu đã chọn (hàm chosenTarget bên dưới)
            int goal = chosenTarget(track, target, targetI, targetII); // → PlacementController.chosenTarget() dòng 532
            // Cập nhật URL quay lại: có lượt làm -> trang chọn thời gian với đúng mục tiêu
            back = attempt == null ? "/placement/khai"
                    : "/placement/muc-tieu?attempt=" + attempt + "&track=" + track + "&target=" + goal; // tiếp biểu thức của dòng trên
            // Xác định cấp thi (hàm resolveTrack bên dưới)
            Track chosen = resolveTrack(attempt, current, goal, track, session); // → PlacementController.resolveTrack() dòng 599
            // Các mục tiêu hợp lệ: tự khai -> theo trình độ hiện tại; có lượt làm -> theo cấp thi
            List<Integer> allowed = attempt == null
                    ? PlacementRules.targets(current, chosen) // tiếp biểu thức của dòng trên → PlacementRules.targets() dòng 311
                    : PlacementRules.roadmapTargets(chosen); // tiếp biểu thức của dòng trên → PlacementRules.roadmapTargets() dòng 238
            // Mục tiêu không hợp lệ -> báo lỗi
            if (!allowed.contains(goal)) {
                throw new ExamDomainException(attempt == null // báo lỗi
                        ? "Mục tiêu không khớp trình hiện tại." // tiếp biểu thức của dòng trên
                        : "Mục tiêu không nằm trong lộ trình đã chọn."); // tiếp biểu thức của dòng trên
            }
            // Đọc ngày đạt mục tiêu (yyyy-MM-dd); sai định dạng -> DateTimeParseException
            LocalDate end = LocalDate.parse(date);
            // Số ngày học = từ hôm nay đến ngày đích (tính cả 2 đầu)
            long days = ChronoUnit.DAYS.between(LocalDate.now(), end) + 1;
            // Ngoài khoảng MIN_DAYS–MAX_DAYS (31–200) -> báo lỗi
            if (days < PlacementRules.MIN_DAYS || days > PlacementRules.MAX_DAYS) {
                throw new ExamDomainException("Chọn từ " + PlacementRules.MIN_DAYS + " đến " + PlacementRules.MAX_DAYS // báo lỗi: Chọn từ
                        + " ngày, hoặc một ngày trong khoảng đó."); // tiếp biểu thức của dòng trên
            }
            // Gọi UserService.saveRoadmapSettings(): UPDATE dbo.users (trình độ hiện tại, mục tiêu, phút/ngày, nguồn SELF/PLACEMENT)
            users.saveRoadmapSettings(user.getId(), String.valueOf(current), String.valueOf(goal), minutes, attempt == null ? "SELF" : "PLACEMENT"); // → UserService.saveRoadmapSettings() dòng 1159
            // Cập nhật trình độ hiện tại trên đối tượng session
            user.setCurrentLevel(current == 0 ? "TOPIK_0" : "TOPIK_" + current);
            // Cập nhật mục tiêu trên đối tượng session
            user.setTargetLevel("TOPIK_" + goal);
            // Gọi LearnerRoadmapService.open(): tạo lộ trình theo email, cấp thi, số ngày, phút/ngày
            roadmaps.open(user.getEmail().trim().toLowerCase(), chosen, (int) days, minutes); // → LearnerRoadmapService.open() dòng 79
            // Sang trang Lộ trình
            return "redirect:/lo-trinh"; // → RoadmapController.roadmap() dòng 69
        } catch (DateTimeParseException e) { // nếu gặp lỗi DateTimeParseException
            // Ngày sai/thiếu -> thông báo
            flash.addFlashAttribute("placementError", "Chọn ngày đạt mục tiêu.");
            // Quay lại form
            return "redirect:" + back;
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi nghiệp vụ -> thông báo
            flash.addFlashAttribute("placementError", e.getMessage());
            // Quay lại form
            return "redirect:" + back;
        }
    }

    // ===== FILE MEDIA CỦA CÂU KIỂM TRA (CÔNG KHAI) =====
    // URL: GET /placement/media/{sourceId}/{filename} (thẻ <audio>/<img> ở placement/play.html, review.html và guest/trial.html)
    // Chỉ phục vụ media của nguồn đề đang ACTIVE
    @GetMapping("/placement/media/{sourceId}/{filename:.+}")
    public void media(@PathVariable Long sourceId, @PathVariable String filename, // hàm media: media
                      @RequestHeader(value = "Range", required = false) String range, // range = đọc từ header HTTP (không bắt buộc)
                      jakarta.servlet.http.HttpServletResponse response) throws IOException { // response = response HTTP
        ExamSource source = sources.findById(sourceId).orElse(null); // source = kết quả sources.findById()
        if (source == null || source.getStatus() != SourceStatus.ACTIVE) { // nếu source chưa có hoặc source.getStatus() != SourceStatus.ACTIVE
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND); // gọi response.sendError()
            return; // kết thúc hàm
        }
        Optional<com.hottopik.entity.exam.MediaAsset> asset = imports.findMedia(sourceId, filename); // asset = kết quả imports.findMedia() → ExamImportService.findMedia() dòng 3662
        if (asset.isEmpty()) { // nếu asset rỗng
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND); // gọi response.sendError()
            return; // kết thúc hàm
        }
        Path path = imports.mediaPath(asset.get()); // path = kết quả imports.mediaPath() → ExamImportService.mediaPath() dòng 3715
        if (!Files.exists(path)) { // nếu !Files.exists(path)
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND); // gọi response.sendError()
            return; // kết thúc hàm
        }
        com.hottopik.service.exam.MediaResponses.play(path, filename, asset.get().getKind(), range, response); // gọi asset.get()
    }

    // Hàm phụ: điền dữ liệu trang chọn thời gian đạt mục tiêu (placement/goal.html)
    // [Luồng] Gọi từ: PlacementController.goal() dòng 377
    private void fillGoal(Model model, UserDTO user, int current, Track track, int target, Long attempt) {
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Hoàn thành trong bao lâu");
        // Người dùng hiện tại
        model.addAttribute("currentUser", user);
        // Cấp hiện tại (số)
        model.addAttribute("currentLevel", current);
        // Nhãn cấp hiện tại (PlacementRules.levelLabel)
        model.addAttribute("currentLabel", PlacementRules.levelLabel(current)); // → PlacementRules.levelLabel() dòng 298
        // Cấp thi đã chọn
        model.addAttribute("track", track);
        // Mục tiêu
        model.addAttribute("targetLevel", target);
        // Dòng tóm tắt lựa chọn, vd "Đã chọn lộ trình TOPIK II · mục tiêu TOPIK 4"
        model.addAttribute("choiceChip", "Đã chọn lộ trình " + track.getLabel() + " · mục tiêu " + PlacementRules.levelOption(target)); // → PlacementRules.levelOption() dòng 209
        // Id lượt làm (gửi kèm form /placement/sinh)
        model.addAttribute("attemptId", attempt);
        // Dữ liệu ô chọn ngày
        fillDates(model); // → PlacementController.fillDates() dòng 508
    }

    // Hàm phụ: dữ liệu ô chọn ngày đạt mục tiêu. Mốc tháng là lối tắt; ô số ngày và ô lịch vẫn chọn bất kỳ ngày nào từ 31 đến 200
    // [Luồng] Gọi từ: PlacementController.declare() dòng 342, PlacementController.fillGoal() dòng 503
    private static void fillDates(Model model) {
        // Hôm nay
        LocalDate today = LocalDate.now();
        // Số ngày mặc định
        int days = PlacementRules.defaultSpan(); // → PlacementRules.defaultSpan() dòng 292
        // Số ngày tối thiểu
        model.addAttribute("minDays", PlacementRules.MIN_DAYS);
        // Số ngày tối đa
        model.addAttribute("maxDays", PlacementRules.MAX_DAYS);
        // Số ngày đang chọn
        model.addAttribute("goalDays", days);
        // Ngày đích mặc định
        model.addAttribute("goalDate", today.plusDays(days - 1L));
        // Ngày đích sớm nhất
        model.addAttribute("earliest", today.plusDays(PlacementRules.MIN_DAYS - 1L));
        // Ngày đích muộn nhất
        model.addAttribute("latest", today.plusDays(PlacementRules.MAX_DAYS - 1L));
        // Các mốc tháng
        model.addAttribute("dayMarks", PlacementRules.dayMarks()); // → PlacementRules.dayMarks() dòng 282
    }

    // Hàm phụ: lấy mục tiêu từ form. Ô mục tiêu của cấp thi đang chọn (targetI/targetII) được ưu tiên;
    // không có ô đó thì dùng target gửi thẳng; không có gì -> lỗi "Chưa chọn mục tiêu."
    // [Luồng] Gọi từ: PlacementController.build() dòng 410
    private static int chosenTarget(String track, Integer target, Integer targetI, Integer targetII) {
        // Có cấp thi
        if (track != null && !track.isBlank()) {
            try { // bắt lỗi cho khối lệnh bên dưới
                // Đổi chuỗi thành enum
                Track chosen = Track.valueOf(track);
                // TOPIK I -> ô targetI; TOPIK II -> ô targetII
                Integer fromRow = chosen == Track.TOPIK_I ? targetI : targetII;
                // Có giá trị -> dùng
                if (fromRow != null) return fromRow;
            } catch (IllegalArgumentException ignored) { // nếu gặp lỗi IllegalArgumentException
                // Lộ trình lạ thì rơi xuống mục tiêu gửi thẳng.
            }
        }
        // Không có target -> báo lỗi
        if (target == null) throw new ExamDomainException("Chưa chọn mục tiêu.");
        // Dùng target gửi thẳng
        return target;
    }

    // Hàm phụ: mục tiêu trên URL trang chọn thời gian; target có sẵn thì dùng, không thì ô của cấp thi, cuối cùng là mặc định
    // [Luồng] Gọi từ: PlacementController.goal() dòng 371
    private static int postedTarget(Track track, Integer target, Integer targetI, Integer targetII) {
        // Có target -> dùng
        if (target != null) return target;
        // Ô theo cấp thi
        Integer fromRow = track == Track.TOPIK_I ? targetI : targetII;
        // Không có -> mục tiêu mặc định của cấp thi
        return fromRow == null ? PlacementRules.defaultTarget(track) : fromRow; // → PlacementRules.defaultTarget() dòng 244
    }

    // Hàm phụ: dựng các thẻ lựa chọn lộ trình (TOPIK I / TOPIK II) ở trang kết quả theo cấp đạt được
    // [Luồng] Gọi từ: PlacementController.result() dòng 271
    private static List<Map<String, Object>> choices(int level) {
        // Danh sách thẻ
        List<Map<String, Object>> rows = new ArrayList<>();
        // Duyệt các cấp thi theo thứ tự ưu tiên cho cấp level (PlacementRules.choiceOrder)
        for (Track track : PlacementRules.choiceOrder(level)) { // → PlacementRules.choiceOrder() dòng 250
            // 1 thẻ
            Map<String, Object> row = new LinkedHashMap<>();
            // Cấp thi
            row.put("track", track);
            // Nhãn thẻ
            row.put("label", PlacementRules.choiceLabel(track, level)); // → PlacementRules.choiceLabel() dòng 230
            // Có phải lộ trình được gợi ý không
            row.put("suggested", track == PlacementRules.suggestedTrack(level)); // → PlacementRules.suggestedTrack() dòng 182
            // Mục tiêu mặc định
            row.put("defaultTarget", PlacementRules.defaultTarget(track)); // → PlacementRules.defaultTarget() dòng 244
            // Mô tả mục tiêu mặc định
            row.put("defaultDetail", PlacementRules.levelDetail(PlacementRules.defaultTarget(track))); // → PlacementRules.levelDetail() dòng 216 → PlacementRules.defaultTarget() dòng 244
            // Khoảng cấp của lộ trình
            row.put("span", track == Track.TOPIK_I ? "Cấp 1–2 · sơ cấp" : "Cấp 3–6 · trung cấp và cao cấp");
            // Các mục tiêu chọn được
            row.put("targets", PlacementRules.levelChoices(track)); // → PlacementRules.levelChoices() dòng 272
            // Tên ô form tương ứng (targetI / targetII)
            row.put("field", track == Track.TOPIK_I ? "targetI" : "targetII");
            // Thêm thẻ
            rows.add(row);
        }
        // Trả danh sách thẻ
        return rows;
    }

    // Hàm phụ: xác định cấp thi khi sinh lộ trình
    // Tự khai: mục tiêu phải cao hơn hiện tại; cấp thi suy ra từ mục tiêu và phải khớp cấp gửi lên (nếu có)
    // Có lượt làm: lượt phải thuộc người dùng và phải gửi cấp thi
    // [Luồng] Gọi từ: PlacementController.build() dòng 415
    private Track resolveTrack(Long attempt, int current, int target, String track, HttpSession session) {
        // Trường hợp tự khai
        if (attempt == null) {
            // Mục tiêu không cao hơn hiện tại (trừ khi đã ở cấp 6) -> lỗi
            if (target <= current && current < 6) {
                throw new ExamDomainException("Mục tiêu phải cao hơn trình hiện tại."); // báo lỗi: Mục tiêu phải cao hơn trình hiện tại.
            }
            // Cấp thi suy ra từ mục tiêu (PlacementRules.trackForTarget)
            Track fromLevel = PlacementRules.trackForTarget(target); // → PlacementRules.trackForTarget() dòng 325
            // Không gửi cấp thi -> dùng cấp suy ra
            if (track == null || track.isBlank()) return fromLevel;
            // Cấp thi gửi lên
            Track posted = Track.valueOf(track);
            // Không khớp -> lỗi
            if (posted != fromLevel) {
                throw new ExamDomainException("Mục tiêu không nằm trong lộ trình đã chọn."); // báo lỗi: Mục tiêu không nằm trong lộ trình đã chọn.
            }
            // Khớp -> dùng
            return posted;
        }
        // Có lượt làm: kiểm tra thuộc người dùng (ném lỗi nếu không)
        owned(attempt, session); // → PlacementController.owned() dòng 629
        // Thiếu cấp thi -> lỗi
        if (track == null) throw new ExamDomainException("Chưa chọn lộ trình.");
        // Đổi chuỗi thành enum
        return Track.valueOf(track);
    }

    // Hàm phụ: nạp lượt làm id và kiểm tra thuộc người dùng đang đăng nhập; không thì ném lỗi
    // [Luồng] Gọi từ: PlacementController.play() dòng 187, PlacementController.submit() dòng 230, PlacementController.result() dòng 255, PlacementController.review() dòng 291, PlacementController.goal() dòng 363, PlacementController.resolveTrack() dòng 620
    private PlacementAttempt owned(Long id, HttpSession session) {
        // Gọi PlacementService.require(): lượt làm id; không có thì service ném lỗi
        PlacementAttempt attempt = placement.require(id); // → PlacementService.require() dòng 314
        // Người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập hoặc lượt làm của người khác -> lỗi
        if (user == null || user.getId() == null || attempt.getUserId() == null || !attempt.getUserId().equals(user.getId())) {
            throw new ExamDomainException("Bài kiểm tra này không thuộc tài khoản đang đăng nhập."); // báo lỗi: Bài kiểm tra này không thuộc tài khoản đang đăng …
        }
        // Hợp lệ
        return attempt;
    }

    // Hàm phụ: thông báo lỗi DB dễ hiểu kèm tối đa 160 ký tự chi tiết từ lỗi gốc
    // [Luồng] Gọi từ: PlacementController.start() dòng 174, PlacementController.play() dòng 215, PlacementController.placementDown() dòng 665
    static String databaseMessage(Exception e) {
        // Bắt đầu từ lỗi ngoài cùng
        Throwable root = e;
        // Đi xuống lỗi gốc sâu nhất
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        // Thông điệp lỗi gốc, gộp khoảng trắng
        String detail = root.getMessage() == null ? "" : root.getMessage().replaceAll("\\s+", " ").trim();
        // Cắt còn 160 ký tự
        if (detail.length() > 160) detail = detail.substring(0, 160);
        // Ghép thông báo chung + chi tiết
        return detail.isBlank() ? DATABASE_NOT_READY : DATABASE_NOT_READY + " " + detail;
    }

    // Hàm phụ: hiện trang giới thiệu kèm thông báo lỗi DB
    // [Luồng] Gọi từ: PlacementController.intro() dòng 148
    private String placementDown(Model model, UserDTO user, Exception e) {
        // Ghi log cảnh báo
        log.warn("Không mở được bài kiểm tra trình độ: {}", e.toString());
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Bài kiểm tra trình độ");
        // Thông báo lỗi DB
        model.addAttribute("placementError", databaseMessage(e)); // → PlacementController.databaseMessage() dòng 644
        // Người dùng hiện tại
        model.addAttribute("currentUser", user);
        // Trả về template placement/intro.html
        return "placement/intro";
    }

    // Hàm phụ: chuẩn hóa mã đề trên URL; mã sai -> TOPIK_I
    // [Luồng] Gọi từ: PlacementController.start() dòng 169
    private static String safe(String paper) {
        try { // bắt lỗi cho khối lệnh bên dưới
            // Mã hợp lệ -> tên enum
            return Paper.fromCode(paper).name(); // → PlacementRules.Paper.fromCode() dòng 51
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Mã sai -> TOPIK_I
            return Paper.TOPIK_I.name();
        }
    }
}
