package com.hottopik.controller;

import com.hottopik.dto.UserDTO;
import com.hottopik.entity.Vocabulary;
import com.hottopik.repository.VocabularyRepository;
import com.hottopik.service.UserService;
import com.hottopik.entity.exam.StudyPlan;
import com.hottopik.entity.exam.Track;
import com.hottopik.service.ProgressService;
import com.hottopik.service.exam.ExamDomainException;
import com.hottopik.service.exam.LearnerRoadmapService;
import com.hottopik.util.AuthHelper;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
public class LearnerController {

    private final UserService userService;
    private final LearnerRoadmapService roadmaps;

    @Autowired(required = false)
    private com.hottopik.service.NotificationService notificationService;

    @Autowired(required = false)
    private VocabularyRepository vocabularyRepository;

    @Autowired(required = false)
    private com.hottopik.service.LearnerQuotaService quotaService;

    @Autowired(required = false)
    private com.hottopik.service.CoinService coinService;

    @Autowired(required = false)
    private com.hottopik.service.exam.LearnerExamService learnerExamService;

    private final ProgressService progressService;

    public LearnerController(UserService userService, LearnerRoadmapService roadmaps, ProgressService progressService) {
        this.userService = userService;
        this.roadmaps = roadmaps;
        this.progressService = progressService;
    }

    @GetMapping({"/trang-chu", "/learner/home"})
    public String home() {
        return "redirect:/hom-nay";
    }

    /* =========================================================================================
     * LUỒNG CHỨC NĂNG: BẢNG VIỆC HỌC HÔM NAY (TODAY DASHBOARD - FUNC_ROAD_01)
     * -----------------------------------------------------------------------------------------
     * 1. THAO TÁC NGƯỜI DÙNG & UI/HTML:
     *    - Học viên đăng nhập thành công hoặc click vào logo / mục "Hôm nay" trên thanh Navbar.
     * 2. HTTP REQUEST & ENDPOINT:
     *    - URL: GET /hom-nay (hoẩn vị /today, /dashboard)
     * 3. CONTROLLER & SERVICE XỬ LÝ:
     *    - Controller: com.hottopik.controller.LearnerController.today()
     *    - Triệu gọi Service:
     *      + com.hottopik.service.exam.LearnerRoadmapService.ensure(owner, track): Lấy hoặc khởi tạo StudyPlan.
     *      + com.hottopik.service.exam.LearnerRoadmapService.todayBoard(plan, learnerName):
     *        * Xác định các bài học trong ngày hiện tại (doneToday, totalToday).
     *        * Quét tìm bài quá hạn chưa làm để đưa vào danh mục "Làm bù" (makeup).
     *        * Dựng thanh tiến độ tuần (weekCells, weekDone, weekTotal, weekLate, weekAhead).
     * 4. TRUY VẤN CSDL:
     *    - Bảng dbo.study_plans (SELECT theo owner_email).
     *    - Bảng dbo.program_versions (SELECT khung chương trình đang học).
     * 5. HIỂN THỊ KẾT QUẢ CHO NGƯỜI DÙNG:
     *    - Trả về View: "learner/today" (src/main/resources/templates/learner/today.html)
     *    - Giao diện hiển thị: Lời chào Bé Ssak theo tên học viên, danh sách thẻ bài học hôm nay,
     *      thẻ bài làm bù (nếu có), thanh tuần N và nút "Vào học ngay".
     * ========================================================================================= */
    @GetMapping({"/hom-nay", "/today", "/dashboard"})
    public String today(Model model, HttpSession session) {
        model.addAttribute("pageTitle", "Nhiệm vụ hôm nay · HOT TOPIK");
        model.addAttribute("activePage", "today");

        UserDTO user = AuthHelper.getLoggedInUser(session);
        model.addAttribute("currentUser", user);
        model.addAttribute("isVip", user != null && user.isVip());
        if (quotaService != null) {
            model.addAttribute("practiceQuota", quotaService.getPracticeQuota(user));
        }

        // Lấy danh sách từ vựng ACTIVE trực tiếp từ CSDL render ra giao diện Học viên
        if (vocabularyRepository != null) {
            List<Vocabulary> dbVocabs = vocabularyRepository.findAll()
                    .stream()
                    .filter(v -> "ACTIVE".equalsIgnoreCase(v.getStatus()))
                    .toList();
            model.addAttribute("vocabularies", dbVocabs);
        }

        try {
            StudyPlan plan = roadmaps.ensure(owner(session), trackFor(session));
            model.addAttribute("board", roadmaps.todayBoard(plan, LearnerRoadmapService.givenName(displayName(session))));
        } catch (ExamDomainException e) {
            model.addAttribute("loadError", e.getMessage());
        }
        return "learner/today";
    }

    /* =========================================================================================
     * LUỒNG CHỨC NĂNG: XEM PHÂN TÍCH TIẾN ĐỘ HỌC TẬP (PROGRESS DASHBOARD - FUNC_ROAD_03)
     * -----------------------------------------------------------------------------------------
     * 1. THAO TÁC NGƯỜI DÙNG & UI/HTML:
     *    - Học viên nhấn vào mục "Tiến độ" trên thanh Navbar.
     * 2. HTTP REQUEST & ENDPOINT:
     *    - URL: GET /tien-do (hoặc /progress)
     * 3. CONTROLLER & SERVICE XỬ LÝ:
     *    - Controller: com.hottopik.controller.LearnerController.progress()
     *    - Lấy thông tin học viên đang đăng nhập qua AuthHelper.getLoggedInUser(session).
     *    - Triệu gọi Service:
     *      + com.hottopik.service.ProgressService.load(userId):
     *        * Thống kê tổng số câu đã làm, tỉ lệ chính xác, chuỗi học tập (streak).
     *        * Phân bổ kỹ năng (Nghe, Đọc, Viết) và radar chart năng lực.
     * 4. TRUY VẤN CSDL:
     *    - SELECT từ dbo.exam_attempts, dbo.practice_attempts, dbo.writing_submissions theo user_id.
     * 5. HIỂN THỊ KẾT QUẢ CHO NGƯỜI DÙNG:
     *    - Trả về View: "progress/index" (src/main/resources/templates/progress/index.html)
     *    - Render biểu đồ phân tích kỹ năng, điểm dự phóng TOPIK và lịch sử hoạt động.
     * ========================================================================================= */
    @GetMapping({"/tien-do", "/progress"})
    public String progress(Model model, HttpSession session) {
        model.addAttribute("pageTitle", "Ph\u00e2n t\u00edch ti\u1ebfn \u0111\u1ed9 h\u1ecdc t\u1eadp");
        model.addAttribute("activePage", "progress");
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user != null) {
            ProgressService.ProgressData pd = progressService.load(user.getId());
            model.addAttribute("progressData", pd);
            model.addAttribute("currentUser", user);
        }
        return "progress/index";
    }


    @GetMapping({"/lich-su", "/history"})
    public String history(Model model) {
        model.addAttribute("pageTitle", "Lịch sử làm bài");
        model.addAttribute("activePage", "history");
        return "progress/history";
    }

    @GetMapping({"/ho-so", "/profile"})
    public String profile(Model model, HttpSession session) {
        if (coinService != null) {
            coinService.syncSessionBalance(session);
        }
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user != null) {
            model.addAttribute("user", user);
        }
        model.addAttribute("pageTitle", "Hồ sơ cá nhân");
        model.addAttribute("activePage", "profile");
        return "learner/profile";
    }

    /* =========================================================================================
     * LUỒNG CHỨC NĂNG: CẬP NHẬT HỒ SƠ CÁ NHÂN & MỤC TIÊU HỌC TẬP (FUNC_USER_02)
     * -----------------------------------------------------------------------------------------
     * 1. THAO TÁC NGƯỜI DÙNG & UI/HTML:
     *    - Học viên vào trang Cá nhân (/ho-so), chỉnh sửa Tên hiển thị, Số điện thoại, Cấp độ mục tiêu,
     *      Thời gian học mục tiêu hàng ngày (phút), rồi bấm nút "Lưu thay đổi".
     * 2. HTTP REQUEST & ENDPOINT:
     *    - URL: POST /api/user/update-profile
     *    - Params: displayName, phone, avatar, currentLevel, targetLevel, dailyGoalMinutes
     * 3. CONTROLLER & SERVICE XỬ LÝ:
     *    - Controller: com.hottopik.controller.LearnerController.handleUpdateProfile()
     *    - Validate định dạng tên hiển thị (2-40 ký tự), cập nhật session người dùng.
     *    - Triệu gọi Service:
     *      + com.hottopik.service.UserService.updateProfile(...)
     * 4. TRUY VẤN CSDL:
     *    - UPDATE dbo.users SET display_name = :name, phone = :phone, target_level = :target,
     *      daily_goal_minutes = :minutes, updated_at = :now WHERE id = :userId
     * 5. HIỂN THỊ KẾT QUẢ CHO NGƯỜI DÙNG:
     *    - Trả về JSON: {"success": true, "message": "Cập nhật hồ sơ thành công!"}
     *    - Giao diện profile hiển thị thông báo thành công xanh lá và cập nhật avatar / tên trên thanh Header.
     * ========================================================================================= */
    @PostMapping("/api/user/update-profile")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> handleUpdateProfile(
            @RequestParam(value = "displayName", required = false) String displayName,
            @RequestParam(value = "phone", required = false) String phone,
            @RequestParam(value = "avatar", required = false) String avatar,
            @RequestParam(value = "currentLevel", required = false) String currentLevel,
            @RequestParam(value = "targetLevel", required = false) String targetLevel,
            @RequestParam(value = "dailyGoalMinutes", required = false) Integer dailyGoalMinutes,
            HttpSession session) {
        Map<String, Object> resp = new HashMap<>();
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null) {
            resp.put("success", false);
            resp.put("message", "Vui lòng đăng nhập lại để thực hiện!");
            return ResponseEntity.status(401).body(resp);
        }

        String name = displayName != null && !displayName.trim().isEmpty() ? displayName.trim() : user.getDisplayName();
        if (name.length() < 2 || name.length() > 40) {
            resp.put("success", false);
            resp.put("message", "Tên hiển thị phải từ 2 đến 40 ký tự!");
            return ResponseEntity.badRequest().body(resp);
        }

        String phoneVal = phone != null ? phone.trim() : user.getPhone();
        String avatarVal = avatar != null ? avatar.trim() : user.getAvatar();
        String curLvl = currentLevel != null ? currentLevel.trim() : user.getCurrentLevel();
        String tgtLvl = targetLevel != null ? targetLevel.trim() : user.getTargetLevel();
        Integer minutes = (dailyGoalMinutes != null && dailyGoalMinutes > 0) ? dailyGoalMinutes : user.getDailyGoalMinutes();

        boolean ok = userService.updateLearnerProfile(user.getId(), name, phoneVal, avatarVal, curLvl, tgtLvl, minutes);
        if (ok) {
            user.setDisplayName(name);
            user.setFullName(name);
            user.setPhone(phoneVal);
            if (avatar != null) user.setAvatar(avatarVal);
            if (curLvl != null) user.setCurrentLevel(curLvl);
            if (tgtLvl != null) user.setTargetLevel(tgtLvl);
            if (minutes != null) user.setDailyGoalMinutes(minutes);

            session.setAttribute("LOGGED_IN_USER", user);
            resp.put("success", true);
            resp.put("user", user);
            resp.put("displayName", name);
            resp.put("message", "Cập nhật hồ sơ học viên thành công!");
            return ResponseEntity.ok(resp);
        } else {
            resp.put("success", false);
            resp.put("message", "Không thể cập nhật thông tin lúc này!");
            return ResponseEntity.badRequest().body(resp);
        }
    }

    @PostMapping("/api/user/clear-field")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> handleClearField(
            @RequestParam("field") String field,
            HttpSession session) {
        Map<String, Object> resp = new HashMap<>();
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null) {
            resp.put("success", false);
            resp.put("message", "Vui lòng đăng nhập lại!");
            return ResponseEntity.status(401).body(resp);
        }
        if ("phone".equalsIgnoreCase(field)) {
            userService.updateUserProfile(user.getId(), null, "", null, null, null, null);
            user.setPhone(null);
            session.setAttribute("LOGGED_IN_USER", user);
            resp.put("success", true);
            resp.put("message", "Đã xóa số điện thoại khỏi hồ sơ!");
            return ResponseEntity.ok(resp);
        } else if ("avatar".equalsIgnoreCase(field)) {
            String defaultAvatar = "https://api.dicebear.com/7.x/bottts/svg?seed=" + user.getEmail();
            userService.updateUserProfile(user.getId(), null, null, defaultAvatar, null, null, null);
            user.setAvatar(defaultAvatar);
            session.setAttribute("LOGGED_IN_USER", user);
            resp.put("success", true);
            resp.put("avatar", defaultAvatar);
            resp.put("message", "Đã khôi phục ảnh đại diện mặc định!");
            return ResponseEntity.ok(resp);
        }
        resp.put("success", false);
        resp.put("message", "Trường thông tin không hợp lệ.");
        return ResponseEntity.badRequest().body(resp);
    }

    @PostMapping("/api/user/change-password")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> handleChangePassword(
            @RequestParam("oldPassword") String oldPassword,
            @RequestParam("newPassword") String newPassword,
            @RequestParam("confirmPassword") String confirmPassword,
            HttpSession session) {
        Map<String, Object> resp = new HashMap<>();
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null) {
            resp.put("success", false);
            resp.put("message", "Vui lòng đăng nhập lại để thực hiện!");
            return ResponseEntity.status(401).body(resp);
        }
        if (!newPassword.equals(confirmPassword)) {
            resp.put("success", false);
            resp.put("message", "Mật khẩu xác nhận không khớp!");
            return ResponseEntity.badRequest().body(resp);
        }
        if (newPassword.length() < 6) {
            resp.put("success", false);
            resp.put("message", "Mật khẩu mới phải từ 6 ký tự trở lên!");
            return ResponseEntity.badRequest().body(resp);
        }
        boolean ok = userService.changePassword(user.getId(), oldPassword, newPassword);
        if (ok) {
            resp.put("success", true);
            resp.put("message", "Đổi mật khẩu thành công!");
            return ResponseEntity.ok(resp);
        } else {
            resp.put("success", false);
            resp.put("message", "Mật khẩu hiện tại không đúng. Vui lòng kiểm tra lại!");
            return ResponseEntity.badRequest().body(resp);
        }
    }

    @GetMapping({"/cai-dat", "/settings"})
    public String settings(Model model) {
        model.addAttribute("pageTitle", "Cài đặt tài khoản & học tập");
        model.addAttribute("activePage", "settings");
        return "learner/settings";
    }

    @PostMapping({"/thong-bao/read", "/api/notifications/read"})
    @ResponseBody
    public ResponseEntity<Map<String, Object>> markNotifAsRead(
            @RequestParam("id") Long id,
            HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();
        if (user == null) {
            resp.put("success", false);
            resp.put("message", "Chưa đăng nhập.");
            return ResponseEntity.status(401).body(resp);
        }

        if (notificationService != null) {
            notificationService.markAsRead(id, user.getId());
            int remaining = notificationService.getUnreadCount(user);
            resp.put("success", true);
            resp.put("unreadCount", remaining);
            return ResponseEntity.ok(resp);
        }
        resp.put("success", false);
        return ResponseEntity.ok(resp);
    }

    @PostMapping({"/thong-bao/read-all", "/api/notifications/read-all"})
    @ResponseBody
    public ResponseEntity<Map<String, Object>> markAllNotifsAsRead(HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();
        if (user == null) {
            resp.put("success", false);
            resp.put("message", "Chưa đăng nhập.");
            return ResponseEntity.status(401).body(resp);
        }

        if (notificationService != null) {
            notificationService.markAllAsRead(user.getId(), user);
            resp.put("success", true);
            resp.put("unreadCount", 0);
            return ResponseEntity.ok(resp);
        }
        resp.put("success", false);
        return ResponseEntity.ok(resp);
    }

    @GetMapping("/api/notifications/unread-count")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getUnreadNotificationCount(HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        Map<String, Object> resp = new HashMap<>();
        if (user == null || notificationService == null) {
            resp.put("count", 0);
            return ResponseEntity.ok(resp);
        }
        resp.put("count", notificationService.getUnreadCount(user));
        return ResponseEntity.ok(resp);
    }

    @GetMapping({"/xu", "/coins"})
    public String coins(@RequestParam(value = "page", defaultValue = "0") int page,
                        @RequestParam(value = "unlockExamId", required = false) Long unlockExamId,
                        Model model,
                        HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user != null && coinService != null) {
            coinService.syncSessionBalance(session);
            user = AuthHelper.getLoggedInUser(session);
        }
        int coinBalance = (user != null && user.getId() != null && coinService != null)
                ? coinService.getBalance(user.getId())
                : (user != null && user.getCoinBalance() != null ? user.getCoinBalance() : 0);
        boolean isVip = user != null && user.isVip();

        model.addAttribute("user", user);
        model.addAttribute("isVip", isVip);
        model.addAttribute("coinBalance", coinBalance);
        model.addAttribute("unlockExamId", unlockExamId);

        model.addAttribute("costPractice", com.hottopik.service.CoinService.COST_PRACTICE_SLOT);
        model.addAttribute("costAiWriting", com.hottopik.service.CoinService.COST_AI_WRITING_SLOT);
        model.addAttribute("costMentorReview", com.hottopik.service.CoinService.COST_MENTOR_REVIEW_SLOT);
        model.addAttribute("costUnlockFullMock", com.hottopik.service.CoinService.COST_UNLOCK_FULL_MOCK);

        if (user != null && quotaService != null) {
            model.addAttribute("practiceQuota", quotaService.getPracticeQuota(user));
            model.addAttribute("aiWritingQuota", quotaService.getAiWritingQuota(user, 51));
            model.addAttribute("teacherReviewQuota", quotaService.getTeacherReviewQuota(user));
        }

        List<Map<String, Object>> lockableFullMocks = new java.util.ArrayList<>();
        if (!isVip && learnerExamService != null) {
            var lib = learnerExamService.library(user != null ? user.getId() : null, false);
            for (String tr : List.of("I", "II")) {
                var fullList = lib.getOrDefault(tr, Map.of()).getOrDefault("full", List.of());
                for (var card : fullList) {
                    if (card.isVipOnly()) {
                        Map<String, Object> opt = new HashMap<>();
                        opt.put("id", card.id());
                        opt.put("title", card.title());
                        opt.put("track", "TOPIK " + tr);
                        lockableFullMocks.add(opt);
                    }
                }
            }
        }
        model.addAttribute("lockableFullMocks", lockableFullMocks);

        org.springframework.data.domain.Page<com.hottopik.entity.CoinTransaction> historyPage =
                (user != null && user.getId() != null && coinService != null)
                        ? coinService.getTransactionsPage(user.getId(), page, 10)
                        : org.springframework.data.domain.Page.empty();
        model.addAttribute("historyPage", historyPage);

        model.addAttribute("pageTitle", "Xu của bạn & Đổi quà");
        model.addAttribute("activePage", "coins");
        return "learner/coins";
    }

    @PostMapping({"/xu/redeem", "/coins/redeem"})
    public String redeemCoin(@RequestParam("item") String item,
                             @RequestParam(value = "examId", required = false) Long examId,
                             HttpSession session,
                             org.springframework.web.servlet.mvc.support.RedirectAttributes flash) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null) {
            return "redirect:/login";
        }
        if (coinService == null) {
            flash.addFlashAttribute("coinError", "Hệ thống Xu hiện chưa khả dụng.");
            return "redirect:/xu";
        }
        try {
            com.hottopik.service.CoinService.RedeemResult result = switch (item) {
                case com.hottopik.service.CoinService.ITEM_PRACTICE_SLOT -> coinService.redeemPracticeSlot(user);
                case com.hottopik.service.CoinService.ITEM_AI_WRITING_SLOT -> coinService.redeemAiWritingSlot(user);
                case com.hottopik.service.CoinService.ITEM_MENTOR_REVIEW_SLOT -> coinService.redeemMentorReviewSlot(user);
                case com.hottopik.service.CoinService.ITEM_UNLOCK_FULL_MOCK -> coinService.redeemFullMockExam(user, examId);
                default -> throw new IllegalArgumentException("Vật phẩm đổi Xu không hợp lệ.");
            };
            coinService.syncSessionBalance(session);
            flash.addFlashAttribute("coinSuccess", result.message());
            if (com.hottopik.service.CoinService.ITEM_UNLOCK_FULL_MOCK.equals(item) && examId != null) {
                flash.addFlashAttribute("unlockedExamId", examId);
            }
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("coinError", e.getMessage());
        }
        return "redirect:/xu";
    }

    private static Track trackFor(HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        String level = user == null || user.getTargetLevel() == null ? "" : user.getTargetLevel().toUpperCase();
        if (level.equals("TOPIK_I") || level.equals("TOPIK_1") || level.equals("TOPIK_2")
                || level.endsWith("_1") || level.endsWith("_2")) {
            return Track.TOPIK_I;
        }
        return Track.TOPIK_II;
    }

    private static String displayName(HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user != null && user.getFullName() != null && !user.getFullName().isBlank()) return user.getFullName();
        return "bạn";
    }

    private static String owner(HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user != null && user.getEmail() != null && !user.getEmail().isBlank()) {
            return user.getEmail().trim().toLowerCase();
        }
        return "guest";
    }
}
