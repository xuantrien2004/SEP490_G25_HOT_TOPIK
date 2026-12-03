package com.hottopik.controller;

import com.hottopik.dto.UserDTO;
import com.hottopik.entity.exam.ExamSource;
import com.hottopik.entity.exam.MediaKind;
import com.hottopik.entity.exam.PlacementAttempt;
import com.hottopik.entity.exam.SourceStatus;
import com.hottopik.entity.exam.Track;
import com.hottopik.repository.exam.ExamSourceRepository;
import com.hottopik.service.PlacementService;
import com.hottopik.service.PlacementService.ResultView;
import com.hottopik.service.UserService;
import com.hottopik.service.exam.ExamDomainException;
import com.hottopik.service.exam.ExamImportService;
import com.hottopik.service.exam.LearnerRoadmapService;
import com.hottopik.service.exam.PlacementRules;
import com.hottopik.service.exam.PlacementRules.Paper;
import com.hottopik.util.AuthHelper;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataAccessException;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * ===================================================================================
 * PLACEMENT CONTROLLER – HỌC VIÊN LÀM BÀI KIỂM TRA TRÌNH ĐỘ VÀ TẠO LỘ TRÌNH (UC-06 → UC-07)
 * ===================================================================================
 * Bản đồ URL → hàm → sơ đồ Report 4:
 *  - GET  /placement                     → intro()   : trang giới thiệu bài kiểm tra        (3.2.3 chặng 1)
 *  - POST /placement/start               → start()   : bốc câu, tạo lượt làm bài            (3.2.3 chặng 2)
 *  - GET  /placement/play/{id}           → play()    : phòng làm bài 20 phút                (3.2.3 chặng 3)
 *  - POST /placement/submit/{id}         → submit()  : nộp bài, chấm điểm                    (3.2.4 chặng 1)
 *  - GET  /placement/result/{id}         → result()  : trang kết quả + 2 thẻ lộ trình        (3.2.4 chặng 2)
 *  - GET  /placement/result/{id}/chi-tiet→ review()  : xem lại từng câu                      (3.2.5)
 *  - GET  /placement/muc-tieu            → goal()    : chọn thời gian sau khi chọn mục tiêu  (3.2.6 chặng 1)
 *  - GET  /placement/khai                → declare() : tự khai trình độ, không làm bài       (3.2.7 chặng 1)
 *  - POST /placement/sinh                → build()   : tạo lộ trình (dùng chung cho 3.2.6 và 3.2.7)
 *  - GET  /placement/media/{id}/{file}   → media()   : trả file nghe / ảnh của câu hỏi
 *
 * Nguyên tắc chung:
 *  - Mọi trang đều kiểm đăng nhập bằng AuthHelper.getLoggedInUser(session); chưa đăng nhập → /login.
 *  - Mọi trang có {id} lượt làm bài đều qua owned(): lượt làm phải của chính người đang đăng nhập
 *    (chặn xem / nộp bài của người khác bằng cách đổi số trên URL).
 *  - Lỗi nghiệp vụ là ExamDomainException: bắt lại, đưa câu báo vào "placementError" rồi chuyển trang.
 */
@Controller
public class PlacementController {

    private static final Logger log = LoggerFactory.getLogger(PlacementController.class);
    static final String DATABASE_NOT_READY = "Chưa mở được bài kiểm tra vì database local thiếu bảng lưu lượt làm. Không phải vì chưa có câu hỏi. Tắt app rồi chạy lại profile local.";  // câu báo khi CSDL local thiếu bảng

    private final PlacementService placement;  // nghiệp vụ bài kiểm tra (bốc câu, chấm điểm)
    private final UserService users;  // lưu trình độ / mục tiêu vào hồ sơ người dùng
    private final LearnerRoadmapService roadmaps;  // tạo lịch học StudyPlan
    private final ExamImportService imports;  // tìm file media của câu hỏi
    private final ExamSourceRepository sources;  // đọc nguồn đề để kiểm nguồn còn ACTIVE

    public PlacementController(PlacementService placement, UserService users, LearnerRoadmapService roadmaps,
                               ExamImportService imports, ExamSourceRepository sources) {
        this.placement = placement;
        this.users = users;
        this.roadmaps = roadmaps;
        this.imports = imports;
        this.sources = sources;
    }

    /**
     * [3.2.3 bước 1–8] Trang giới thiệu bài kiểm tra: hiện cấu trúc đề (10 Nghe + 10 Đọc).
     * Lấy khung đề qua placement.paper(); khung đề chưa đủ thì trang vẫn mở và hiện lỗi.
     * @return placement/intro.html
     */
    @GetMapping("/placement")
    public String intro(HttpSession session, Model model) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null) return "redirect:/login";
        try {
            Paper chosen = PlacementRules.learnerPaper();
            model.addAttribute("pageTitle", chosen.title());
            model.addAttribute("sheet", placement.paper(chosen.name()));
            model.addAttribute("currentUser", user);
            return "placement/intro";
        } catch (ExamDomainException e) {
            model.addAttribute("pageTitle", "Bài kiểm tra trình độ");
            model.addAttribute("placementError", e.getMessage());
            model.addAttribute("currentUser", user);
            return "placement/intro";
        } catch (DataAccessException e) {
            return placementDown(model, user, e);
        }
    }

    /**
     * [3.2.3 bước 9–29] Học viên bấm "Bắt đầu".
     * Gọi placement.start() để bốc câu ngẫu nhiên và lưu PlacementAttempt, rồi chuyển sang phòng làm bài.
     * Lỗi (thiếu câu trong ngân hàng, khung đề sai) → quay về trang giới thiệu kèm câu báo lỗi.
     */
    @PostMapping("/placement/start")
    public String start(@RequestParam String paper, HttpSession session, RedirectAttributes flash) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null) return "redirect:/login";
        try {
            PlacementAttempt attempt = placement.start(user.getId(), user.getEmail(), paper);
            return "redirect:/placement/play/" + attempt.getId();
        } catch (ExamDomainException e) {
            flash.addFlashAttribute("placementError", e.getMessage());
            return "redirect:/placement?paper=" + safe(paper);
        } catch (DataAccessException e) {
            log.warn("Không mở được bài kiểm tra trình độ: {}", e.toString());
            flash.addFlashAttribute("placementError", databaseMessage(e));
            return "redirect:/placement";
        }
    }

    /**
     * [3.2.3 bước 30–37] Phòng làm bài.
     *  - owned(): lượt làm phải của mình.
     *  - Bài đã nộp → không cho làm lại, chuyển sang trang kết quả.
     *  - Lấy 20 câu theo đúng thứ tự đã bốc (placement.questions) và đặt đồng hồ 20 phút.
     */
    @GetMapping("/placement/play/{id}")
    public String play(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes flash) {
        try {
            PlacementAttempt attempt = owned(id, session);
            if (attempt.getCompletedAt() != null) return "redirect:/placement/result/" + id;
            Paper paper = Paper.fromCode(attempt.getPaperCode());
            model.addAttribute("pageTitle", paper.title());
            model.addAttribute("attempt", attempt);
            model.addAttribute("paper", paper);
            model.addAttribute("questions", placement.questions(attempt));
            model.addAttribute("currentUser", AuthHelper.getLoggedInUser(session));
            model.addAttribute("minutes", 20);
            return "placement/play";
        } catch (ExamDomainException e) {
            flash.addFlashAttribute("placementError", e.getMessage());
            return "redirect:/onboarding";
        } catch (DataAccessException e) {
            log.warn("Không mở được bài làm trình độ: {}", e.toString());
            flash.addFlashAttribute("placementError", databaseMessage(e));
            return "redirect:/placement";
        }
    }

    /* =========================================================================================
     * LUỒNG CHỨC NĂNG: NỘP BÀI KIỂM TRA ĐẦU VÀO & TÍNH ĐIỂM (SUBMIT PLACEMENT - FUNC_PLACE_03)
     * -----------------------------------------------------------------------------------------
     * 1. THAO TÁC NGƯỜI DÙNG & UI/HTML:
     *    - Học viên làm xong 20 câu trắc nghiệm (10 Nghe + 10 Đọc) tại placement/play.html.
     *    - Bấm nút "Nộp bài kiểm tra": <button type="submit" class="btn-ssak-primary">Nộp bài</button>.
     *    - Form POST gửi danh sách các cặp answer_{questionId}.
     * 2. HTTP REQUEST & ENDPOINT:
     *    - URL: POST /placement/submit/{id}
     * 3. CONTROLLER & SERVICE XỬ LÝ:
     *    - Controller: com.hottopik.controller.PlacementController.submit()
     *    - Triệu gọi Service: com.hottopik.service.PlacementService.submit(attempt, answers):
     *      + Chấm điểm 20 câu (Mỗi câu đúng = 10 điểm, tổng 200 điểm).
     *      + Áp dụng quy tắc com.hottopik.service.exam.PlacementRules.suggestedLevel():
     *        * < 80 điểm: Cấp 0 (Chưa đạt Cấp 1).
     *        * 80 - 139 điểm: Cấp 1 (Sơ cấp 1).
     *        * >= 140 điểm: Cấp 2 (Sơ cấp 2).
     *      + Gợi ý phân luồng: Cấp 0-1 gợi ý TOPIK I; Cấp 2 gợi ý TOPIK II.
     * 4. TRUY VẤN CSDL:
     *    - Bảng dbo.placement_attempts (UPDATE answers_json, correct_count, listen_correct, read_correct, points, completed_at).
     *    - Bảng dbo.questions chỉ ĐỌC để lấy đáp án đúng. Mức gợi ý không lưu, được tính lại mỗi lần mở trang kết quả.
     * 5. HIỂN THỊ KẾT QUẢ CHO NGƯỜI DÙNG:
     *    - Controller trả về: redirect:/placement/result/{id}
     *    - Giao diện kết quả (placement/result.html) hiển thị: Cấp độ đạt được, điểm Nghe/Đọc và nút "Tạo lộ trình học".
     * ========================================================================================= */
    @PostMapping("/placement/submit/{id}")
    public String submit(@PathVariable Long id, @RequestParam MultiValueMap<String, String> form,
                         HttpSession session, RedirectAttributes flash) {
        try {
            PlacementAttempt attempt = owned(id, session);
            // Chỉ giữ các ô "answer_<idCâu>" và cắt tiền tố → bảng idCâu → đáp án (1..4)
            Map<String, String> answers = form.entrySet().stream()
                    .filter(entry -> entry.getKey().startsWith("answer_"))
                    .collect(Collectors.toMap(entry -> entry.getKey().substring("answer_".length()),
                            entry -> entry.getValue().isEmpty() ? "" : entry.getValue().get(0)));
            placement.submit(attempt, answers);  // chấm ở server: điểm = số câu đúng × 10
            return "redirect:/placement/result/" + id;
        } catch (ExamDomainException e) {
            flash.addFlashAttribute("placementError", e.getMessage());
            return "redirect:/onboarding";
        }
    }

    /**
     * [3.2.4 bước 25–34] Trang kết quả.
     *  - Chưa nộp mà mở trang này → đẩy về phòng làm bài.
     *  - placement.result(): mức gợi ý (≥140 → 2, ≥80 → 1, còn lại 0) + lời khuyên.
     *  - choices(): 2 thẻ lộ trình TOPIK I / TOPIK II, thẻ được gợi ý xếp trước.
     *  - listenPoints / readPoints = số câu đúng mỗi kỹ năng × 10.
     */
    @GetMapping({"/placement/result/{id}", "/placement/ket-qua/{id}"})
    public String result(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes flash) {
        try {
            PlacementAttempt attempt = owned(id, session);
            if (attempt.getCompletedAt() == null) return "redirect:/placement/play/" + id;
            ResultView result = placement.result(attempt);
            model.addAttribute("pageTitle", "Kết quả kiểm tra trình độ");
            model.addAttribute("result", result);
            model.addAttribute("listenPoints", attempt.getListenCorrect() * PlacementRules.POINT);
            model.addAttribute("readPoints", attempt.getReadCorrect() * PlacementRules.POINT);
            model.addAttribute("maxPoints", PlacementRules.MAX_POINTS);
            model.addAttribute("choices", choices(result.level()));
            model.addAttribute("currentUser", AuthHelper.getLoggedInUser(session));
            return "placement/result";
        } catch (ExamDomainException e) {
            flash.addFlashAttribute("placementError", e.getMessage());
            return "redirect:/onboarding";
        }
    }

    /**
     * [3.2.5 bước 1–18] Xem lại chi tiết bài làm.
     * Đếm: đúng = số ReviewItem correct; bỏ trống = selected null; sai = tổng − đúng − bỏ trống.
     */
    @GetMapping("/placement/result/{id}/chi-tiet")
    public String review(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes flash) {
        try {
            PlacementAttempt attempt = owned(id, session);
            if (attempt.getCompletedAt() == null) return "redirect:/placement/play/" + id;
            List<PlacementService.ReviewItem> items = placement.review(attempt);
            long right = items.stream().filter(PlacementService.ReviewItem::correct).count();
            long blank = items.stream().filter(item -> item.selected() == null).count();
            model.addAttribute("pageTitle", "Chi tiết bài kiểm tra trình độ");
            model.addAttribute("attempt", attempt);
            model.addAttribute("items", items);
            model.addAttribute("right", right);
            model.addAttribute("wrong", items.size() - right - blank);
            model.addAttribute("blank", blank);
            model.addAttribute("currentUser", AuthHelper.getLoggedInUser(session));
            return "placement/review";
        } catch (ExamDomainException e) {
            flash.addFlashAttribute("placementError", e.getMessage());
            return "redirect:/onboarding";
        }
    }

    /**
     * [3.2.7 bước 1–7] Trang "Mình biết trình độ": học viên tự chọn trình hiện tại (0–6),
     * mục tiêu và ngày hoàn thành mà không cần làm bài. Form gửi về build() KHÔNG kèm attempt.
     */
    @GetMapping("/placement/khai")
    public String declare(HttpSession session, Model model) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null) return "redirect:/login";
        model.addAttribute("pageTitle", "Mình biết trình độ");
        model.addAttribute("currentUser", user);
        model.addAttribute("levelChoices", PlacementRules.levelChoices());
        model.addAttribute("hideSpanHint", true);
        fillDates(model);
        return "placement/declare";
    }

    /**
     * [3.2.6 bước 1–8] Học viên chọn thẻ lộ trình + mục tiêu ở trang kết quả → sang trang chọn thời gian.
     * Kiểm: lượt làm của mình và đã nộp; mục tiêu phải nằm trong lộ trình (TOPIK I → 1–2, TOPIK II → 3–6).
     * Sai → về trang kết quả kèm lỗi. Đúng → trang placement/goal.html (mốc 1/2/3/6 tháng, ô số ngày, ô lịch).
     */
    @GetMapping("/placement/muc-tieu")
    public String goal(@RequestParam Long attempt,
                       @RequestParam String track,
                       @RequestParam(required = false) Integer target,
                       @RequestParam(required = false) Integer targetI,
                       @RequestParam(required = false) Integer targetII,
                       HttpSession session, Model model, RedirectAttributes flash) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null) return "redirect:/login";
        try {
            PlacementAttempt taken = owned(attempt, session);
            if (taken.getCompletedAt() == null) return "redirect:/placement/play/" + attempt;
            ResultView result = placement.result(taken);
            Track chosen = Track.valueOf(track);
            int chosenTarget = postedTarget(chosen, target, targetI, targetII);
            if (!PlacementRules.roadmapTargets(chosen).contains(chosenTarget)) {
                throw new ExamDomainException("Mục tiêu không nằm trong lộ trình đã chọn.");
            }
            fillGoal(model, user, result.level(), chosen, chosenTarget, attempt);
            return "placement/goal";
        } catch (ExamDomainException | IllegalArgumentException e) {
            flash.addFlashAttribute("placementError", e.getMessage());
            return "redirect:/placement/result/" + attempt;
        }
    }

    /* =========================================================================================
     * LUỒNG CHỨC NĂNG: TẠO LỘ TRÌNH TỪ KẾT QUẢ ĐẦU VÀO (CREATE ROADMAP FROM PLACEMENT - FUNC_PLACE_04)
     * -----------------------------------------------------------------------------------------
     * 1. THAO TÁC NGƯỜI DÙNG & UI/HTML:
     *    - Học viên xem kết quả kiểm tra hoặc màn tự khai báo (placement/goal.html hoặc placement/declare.html).
     *    - Chọn mục tiêu (TOPIK 1..6), chọn ngày thi / số ngày ôn (31 đến 200 ngày), chọn phút/ngày (10..60).
     *    - Bấm nút "Bắt đầu lộ trình của tôi": <button type="submit" class="btn-ssak-primary">Bắt đầu học</button>.
     * 2. HTTP REQUEST & ENDPOINT:
     *    - URL: POST /placement/sinh (Form Data: current, target, date, minutes, track)
     * 3. CONTROLLER & SERVICE XỬ LÝ:
     *    - Controller: com.hottopik.controller.PlacementController.build()
     *    - Triệu gọi Service:
     *      + com.hottopik.service.UserService.saveRoadmapSettings(): Lưu cấu hình mục tiêu vào tài khoản.
     *      + com.hottopik.service.exam.LearnerRoadmapService.open(email, track, days, minutes):
     *        * Khởi tạo StudyPlan cho học viên với track và số ngày được chọn.
     *        * Phân bổ bài học theo chương trình đào tạo đang phát hành của Content Manager.
     * 4. TRUY VẤN CSDL:
     *    - Bảng dbo.users (UPDATE current_level, target_level).
     *    - Bảng dbo.study_plans (INSERT/UPDATE track, total_days, items_per_day, minutes_per_day, start_date = now).
     * 5. HIỂN THỊ KẾT QUẢ CHO NGƯỜI DÙNG:
     *    - Controller trả về: redirect:/lo-trinh
     *    - Trình duyệt đưa học viên đến thẳng trang Lộ trình cá nhân hóa (src/main/resources/templates/roadmap/index.html)
     *      để bắt đầu ngày học đầu tiên.
     * ========================================================================================= */
    /**
     * [3.2.6 bước 9–28 và 3.2.7 bước 8–28] TẠO LỘ TRÌNH – một hàm dùng chung cho 2 luồng:
     *  - Có attempt  → đi từ bài kiểm tra (3.2.6), nguồn trình độ = PLACEMENT.
     *  - attempt null → học viên tự khai (3.2.7), nguồn trình độ = SELF.
     *
     * Các bước:
     *  1. chosenTarget(): lấy mục tiêu từ ô của thẻ lộ trình đang chọn (targetI / targetII).
     *  2. resolveTrack(): xác định lộ trình và kiểm tra hợp lệ (luồng tự khai có thêm 3 lớp kiểm).
     *  3. Mục tiêu phải nằm trong danh sách cho phép (targets() khi tự khai, roadmapTargets() khi có bài thi).
     *  4. Số ngày = (ngày đạt mục tiêu − hôm nay) + 1, phải trong 31..200.
     *     Ví dụ hôm nay 01/12, chọn 30/01 → 60 + 1 = 61 ngày.
     *  5. users.saveRoadmapSettings(): lưu trình hiện tại, mục tiêu, phút/ngày, nguồn vào bảng users.
     *  6. roadmaps.open(): tạo / ghi đè StudyPlan của học viên (bảng study_plans).
     *  7. Thành công → /lo-trinh. Lỗi → quay lại trang trước (back) kèm câu báo.
     * Lưu ý: hàm không có @Transactional chung, nên nếu bước 6 lỗi thì bước 5 đã ghi rồi.
     */
    @PostMapping("/placement/sinh")
    public String build(@RequestParam(required = false) Long attempt,
                        @RequestParam int current,
                        @RequestParam(required = false) Integer target,
                        @RequestParam(required = false) Integer targetI,
                        @RequestParam(required = false) Integer targetII,
                        @RequestParam String date,
                        @RequestParam(defaultValue = "20") int minutes,
                        @RequestParam(required = false) String track,
                        HttpSession session, RedirectAttributes flash) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null) return "redirect:/login";
        String back = attempt == null ? "/placement/khai" : "/placement/result/" + attempt;
        try {
            // (1) Mục tiêu theo thẻ lộ trình đang chọn
            int goal = chosenTarget(track, target, targetI, targetII);
            back = attempt == null ? "/placement/khai"
                    : "/placement/muc-tieu?attempt=" + attempt + "&track=" + track + "&target=" + goal;
            // (2) Lộ trình TOPIK I / II + kiểm tra hợp lệ
            Track chosen = resolveTrack(attempt, current, goal, track, session);
            // (3) Danh sách mục tiêu được phép: tự khai → phải cao hơn trình hiện tại; có bài thi → theo lộ trình
            List<Integer> allowed = attempt == null
                    ? PlacementRules.targets(current, chosen)
                    : PlacementRules.roadmapTargets(chosen);
            if (!allowed.contains(goal)) {
                throw new ExamDomainException(attempt == null
                        ? "Mục tiêu không khớp trình hiện tại."
                        : "Mục tiêu không nằm trong lộ trình đã chọn.");
            }
            // (4) Đổi ngày đạt mục tiêu thành số ngày, tính cả hôm nay và ngày cuối (+1); ngày sai định dạng → DateTimeParseException
            LocalDate end = LocalDate.parse(date);
            long days = ChronoUnit.DAYS.between(LocalDate.now(), end) + 1;
            if (days < PlacementRules.MIN_DAYS || days > PlacementRules.MAX_DAYS) {
                throw new ExamDomainException("Chọn từ " + PlacementRules.MIN_DAYS + " đến " + PlacementRules.MAX_DAYS
                        + " ngày, hoặc một ngày trong khoảng đó.");
            }
            // (5) Lưu hồ sơ: trình hiện tại, mục tiêu, phút/ngày, nguồn SELF / PLACEMENT
            users.saveRoadmapSettings(user.getId(), String.valueOf(current), String.valueOf(goal), minutes, attempt == null ? "SELF" : "PLACEMENT");
            // Cập nhật luôn bản UserDTO trong session để thanh menu hiện mục tiêu mới mà không cần đăng nhập lại
            user.setCurrentLevel(current == 0 ? "TOPIK_0" : "TOPIK_" + current);
            user.setTargetLevel("TOPIK_" + goal);
            // (6) Tạo lịch học: kiểm phút/ngày, cần bản lộ trình đã phát hành, lịch phải đủ chỗ cho mọi dạng câu
            roadmaps.open(user.getEmail().trim().toLowerCase(), chosen, (int) days, minutes);
            return "redirect:/lo-trinh";
        } catch (DateTimeParseException e) {
            flash.addFlashAttribute("placementError", "Chọn ngày đạt mục tiêu.");
            return "redirect:" + back;
        } catch (ExamDomainException e) {
            flash.addFlashAttribute("placementError", e.getMessage());
            return "redirect:" + back;
        }
    }

    /**
     * Trả file nghe / ảnh cho câu hỏi Placement (đường dẫn do PlacementService.view() ghép).
     * Chỉ trả file của nguồn đề đang ACTIVE; không có nguồn / không có file → 404.
     * Kiểu nội dung đoán theo đuôi file; không đoán được thì audio → audio/mpeg.
     */
    @GetMapping("/placement/media/{sourceId}/{filename:.+}")
    public ResponseEntity<Resource> media(@PathVariable Long sourceId, @PathVariable String filename) throws IOException {
        ExamSource source = sources.findById(sourceId).orElse(null);
        if (source == null || source.getStatus() != SourceStatus.ACTIVE) {
            return ResponseEntity.notFound().build();
        }
        Optional<com.hottopik.entity.exam.MediaAsset> asset = imports.findMedia(sourceId, filename);
        if (asset.isEmpty()) return ResponseEntity.notFound().build();
        Path path = imports.mediaPath(asset.get());
        if (!Files.exists(path)) return ResponseEntity.notFound().build();
        String type = Optional.ofNullable(Files.probeContentType(path))
                .orElse(asset.get().getKind() == MediaKind.AUDIO ? "audio/mpeg" : "application/octet-stream");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(type)).body(new FileSystemResource(path));
    }

    /**
     * Đưa dữ liệu ra trang chọn thời gian (placement/goal.html): trình hiện tại, lộ trình, mục tiêu, dòng "Đã chọn…" và các mốc ngày.
     */
    private void fillGoal(Model model, UserDTO user, int current, Track track, int target, Long attempt) {
        model.addAttribute("pageTitle", "Hoàn thành trong bao lâu");
        model.addAttribute("currentUser", user);
        model.addAttribute("currentLevel", current);
        model.addAttribute("currentLabel", PlacementRules.levelLabel(current));
        model.addAttribute("track", track);
        model.addAttribute("targetLevel", target);
        model.addAttribute("choiceChip", "Đã chọn lộ trình " + track.getLabel() + " · mục tiêu " + PlacementRules.levelOption(target));
        model.addAttribute("attemptId", attempt);
        fillDates(model);
    }

    /**
     * Các giá trị cho ô chọn ngày. Mốc tháng chỉ là lối tắt; ô số ngày và ô lịch vẫn chọn bất kỳ ngày nào từ 31 đến 200.
     *  - goalDate = hôm nay + (90 − 1) ngày (mặc định 90 ngày, tính cả hôm nay)
     *  - earliest = hôm nay + 30, latest = hôm nay + 199
     */
    private static void fillDates(Model model) {
        LocalDate today = LocalDate.now();
        int days = PlacementRules.defaultSpan();
        model.addAttribute("minDays", PlacementRules.MIN_DAYS);
        model.addAttribute("maxDays", PlacementRules.MAX_DAYS);
        model.addAttribute("goalDays", days);
        model.addAttribute("goalDate", today.plusDays(days - 1L));
        model.addAttribute("earliest", today.plusDays(PlacementRules.MIN_DAYS - 1L));
        model.addAttribute("latest", today.plusDays(PlacementRules.MAX_DAYS - 1L));
        model.addAttribute("dayMarks", PlacementRules.dayMarks());
    }

    /**
     * Mỗi thẻ lộ trình có ô mục tiêu riêng (targetI cho TOPIK I, targetII cho TOPIK II).
     * Ô của lộ trình đang chọn được ưu tiên; không có thì dùng ô "target" gửi thẳng; vẫn không có → "Chưa chọn mục tiêu."
     */
    private static int chosenTarget(String track, Integer target, Integer targetI, Integer targetII) {
        if (track != null && !track.isBlank()) {
            try {
                Track chosen = Track.valueOf(track);
                Integer fromRow = chosen == Track.TOPIK_I ? targetI : targetII;
                if (fromRow != null) return fromRow;
            } catch (IllegalArgumentException ignored) {
                // Lộ trình lạ thì rơi xuống mục tiêu gửi thẳng.
            }
        }
        if (target == null) throw new ExamDomainException("Chưa chọn mục tiêu.");
        return target;
    }

    /**
     * Giống chosenTarget() nhưng dùng cho trang goal(): thiếu mục tiêu thì lấy mục tiêu mặc định của lộ trình (TOPIK I → 2, TOPIK II → 3).
     */
    private static int postedTarget(Track track, Integer target, Integer targetI, Integer targetII) {
        if (target != null) return target;
        Integer fromRow = track == Track.TOPIK_I ? targetI : targetII;
        return fromRow == null ? PlacementRules.defaultTarget(track) : fromRow;
    }

    /**
     * Dữ liệu 2 thẻ lộ trình trên trang kết quả: nhãn ("Nên chọn" / "Học lại" / "Vượt trình độ"), cờ gợi ý, mục tiêu mặc định, danh sách cấp chọn được, tên ô form.
     */
    private static List<Map<String, Object>> choices(int level) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Track track : PlacementRules.choiceOrder(level)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("track", track);
            row.put("label", PlacementRules.choiceLabel(track, level));
            row.put("suggested", track == PlacementRules.suggestedTrack(level));
            row.put("defaultTarget", PlacementRules.defaultTarget(track));
            row.put("defaultDetail", PlacementRules.levelDetail(PlacementRules.defaultTarget(track)));
            row.put("span", track == Track.TOPIK_I ? "Cấp 1–2 · sơ cấp" : "Cấp 3–6 · trung cấp và cao cấp");
            row.put("targets", PlacementRules.levelChoices(track));
            row.put("field", track == Track.TOPIK_I ? "targetI" : "targetII");
            rows.add(row);
        }
        return rows;
    }

    /**
     * Xác định lộ trình khi tạo lịch.
     * Nhánh TỰ KHAI (attempt null) – 3.2.7 có 4 lớp kiểm tra, 3 lớp nằm ở đây:
     *  - Lớp 1: mục tiêu phải cao hơn trình hiện tại (trừ khi đã ở cấp 6).
     *  - Lớp 2: suy lộ trình từ mục tiêu (trackForTarget: 1–2 → TOPIK I, 3–6 → TOPIK II).
     *  - Lớp 3: lộ trình gửi lên phải trùng lộ trình suy ra (chặn chọn TOPIK I mà mục tiêu cấp 4).
     *  (Lớp 4 – mục tiêu thuộc targets(current, track) – nằm trong build().)
     * Nhánh CÓ BÀI THI: kiểm lượt làm là của mình, bắt buộc đã chọn lộ trình.
     */
    private Track resolveTrack(Long attempt, int current, int target, String track, HttpSession session) {
        if (attempt == null) {
            if (target <= current && current < 6) {
                throw new ExamDomainException("Mục tiêu phải cao hơn trình hiện tại.");
            }
            Track fromLevel = PlacementRules.trackForTarget(target);
            if (track == null || track.isBlank()) return fromLevel;
            Track posted = Track.valueOf(track);
            if (posted != fromLevel) {
                throw new ExamDomainException("Mục tiêu không nằm trong lộ trình đã chọn.");
            }
            return posted;
        }
        owned(attempt, session);
        if (track == null) throw new ExamDomainException("Chưa chọn lộ trình.");
        return Track.valueOf(track);
    }

    /**
     * Tìm lượt làm bài và kiểm CHỦ SỞ HỮU: userId của lượt làm phải trùng người đang đăng nhập.
     * Không trùng → "Bài kiểm tra này không thuộc tài khoản đang đăng nhập." (chặn đổi số id trên URL để xem bài người khác).
     */
    private PlacementAttempt owned(Long id, HttpSession session) {
        PlacementAttempt attempt = placement.require(id);
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null || user.getId() == null || attempt.getUserId() == null || !attempt.getUserId().equals(user.getId())) {
            throw new ExamDomainException("Bài kiểm tra này không thuộc tài khoản đang đăng nhập.");
        }
        return attempt;
    }

    /**
     * Câu báo khi CSDL lỗi: lấy lỗi gốc sâu nhất, cắt còn 160 ký tự, ghép sau DATABASE_NOT_READY.
     */
    static String databaseMessage(Exception e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        String detail = root.getMessage() == null ? "" : root.getMessage().replaceAll("\\s+", " ").trim();
        if (detail.length() > 160) detail = detail.substring(0, 160);
        return detail.isBlank() ? DATABASE_NOT_READY : DATABASE_NOT_READY + " " + detail;
    }

    /**
     * Khi CSDL chưa sẵn sàng: ghi log cảnh báo và vẫn trả trang giới thiệu kèm câu báo lỗi (không văng trang lỗi 500).
     */
    private String placementDown(Model model, UserDTO user, Exception e) {
        log.warn("Không mở được bài kiểm tra trình độ: {}", e.toString());
        model.addAttribute("pageTitle", "Bài kiểm tra trình độ");
        model.addAttribute("placementError", databaseMessage(e));
        model.addAttribute("currentUser", user);
        return "placement/intro";
    }

    /**
     * Mã đề an toàn để ghép vào URL redirect: mã lạ thì dùng TOPIK_I.
     */
    private static String safe(String paper) {
        try {
            return Paper.fromCode(paper).name();
        } catch (ExamDomainException e) {
            return Paper.TOPIK_I.name();
        }
    }
}
