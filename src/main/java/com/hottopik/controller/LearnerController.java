// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Entity từ vựng (bảng dbo.vocabularies)
import com.hottopik.entity.Vocabulary;
// Repository truy vấn bảng dbo.vocabularies
import com.hottopik.repository.VocabularyRepository;
// Service người dùng (cập nhật hồ sơ, đổi mật khẩu)
import com.hottopik.service.UserService;
// Entity lộ trình của học viên (dbo.study_plans)
import com.hottopik.entity.exam.StudyPlan;
// Enum cấp thi TOPIK_I / TOPIK_II
import com.hottopik.entity.exam.Track;
// Service thống kê tiến độ học tập
import com.hottopik.service.ProgressService;
// Lỗi nghiệp vụ phần đề thi/lộ trình
import com.hottopik.service.exam.ExamDomainException;
// Service lộ trình (bảng việc hôm nay)
import com.hottopik.service.exam.LearnerRoadmapService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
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

// Danh sách rỗng (import giữ lại, chưa dùng)
import java.util.Collections;
// Map có thể thêm phần tử (JSON trả về)
import java.util.HashMap;
// Kiểu danh sách
import java.util.List;
// Kiểu map key-value
import java.util.Map;

// Controller các trang cá nhân của học viên: Hôm nay, Tiến độ, Lịch sử, Hồ sơ (cập nhật, đổi mật khẩu),
// Cài đặt, thông báo (đánh dấu đã đọc), trang Xu & đổi quà
@Controller
public class LearnerController { // khai báo class LearnerController

    // Service người dùng
    private final UserService userService;
    // Service lộ trình
    private final LearnerRoadmapService roadmaps;

    // Tiêm service thông báo nếu có (không bắt buộc)
    @Autowired(required = false)
    // Service thông báo chung (đánh dấu đã đọc, đếm chưa đọc)
    private com.hottopik.service.NotificationService notificationService;

    // Tiêm repository từ vựng nếu có
    @Autowired(required = false)
    // Repository từ vựng
    private VocabularyRepository vocabularyRepository;

    // Tiêm service hạn mức nếu có
    @Autowired(required = false)
    // Service hạn mức (lượt luyện tập, chấm AI, gửi giáo viên)
    private com.hottopik.service.LearnerQuotaService quotaService;

    // Tiêm service Xu nếu có
    @Autowired(required = false)
    // Service Xu (số dư, lịch sử, đổi quà)
    private com.hottopik.service.CoinService coinService;

    // Tiêm service đề thi nếu có
    @Autowired(required = false)
    // Service đề thi (lấy danh sách đề Full Mock VIP để mở khóa bằng Xu)
    private com.hottopik.service.exam.LearnerExamService learnerExamService;

    // Tiêm service lưu file nếu có
    @Autowired(required = false)
    // Service lưu file (dùng thư mục <storage>/avatars cho ảnh đại diện)
    private com.hottopik.service.exam.MediaStorageService mediaStorage;

    // Service tiến độ
    private final ProgressService progressService;

    // Constructor: Spring truyền 3 service vào
    // [Luồng] Constructor: Spring tự tạo bean LearnerController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public LearnerController(UserService userService, LearnerRoadmapService roadmaps, ProgressService progressService) {
        // Gán service người dùng
        this.userService = userService;
        // Gán service lộ trình
        this.roadmaps = roadmaps;
        // Gán service tiến độ
        this.progressService = progressService;
    }

    // URL cũ trang chủ học viên: chuyển sang trang Hôm nay
    // [Luồng] URL: GET /trang-chu, GET /learner/home ← trình duyệt gọi trực tiếp (không thấy form/link nào trỏ tới)
    @GetMapping({"/trang-chu", "/learner/home"})
    public String home() { // hàm home: trang chủ (trả String)
        // Sang /hom-nay (hàm today bên dưới)
        return "redirect:/hom-nay"; // → LearnerController.today() dòng 119
    }

    // ===== BẢNG VIỆC HỌC HÔM NAY =====
    // URL: GET /hom-nay (hoặc /today, /dashboard) — sau khi đăng nhập, logo, mục "Hôm nay" trên navbar
    // Lấy/tạo lộ trình rồi dựng bảng hôm nay: bài hôm nay, bài làm bù (quá hạn), thanh tiến độ tuần
    // Trả về view learner/today.html
    @GetMapping({"/hom-nay", "/today", "/dashboard"}) // ← gọi từ: templates/error.html dòng 66, templates/fragments/footer.html dòng 37, templates/fragments/navbar.html dòng 25, templates/fragments/navbar.html dòng 256 … (+7)
    public String today(Model model, HttpSession session) { // hàm today: hôm nay (trả String)
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Nhiệm vụ hôm nay · HOT TOPIK");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "today");

        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Người dùng hiện tại
        model.addAttribute("currentUser", user);
        // Cờ VIP
        model.addAttribute("isVip", user != null && user.isVip());
        // Có service hạn mức
        if (quotaService != null) {
            // Gọi LearnerQuotaService.getPracticeQuota(): số lượt luyện tập còn lại hôm nay
            model.addAttribute("practiceQuota", quotaService.getPracticeQuota(user)); // → LearnerQuotaService.getPracticeQuota() dòng 139
        }

        // Lấy danh sách từ vựng ACTIVE trực tiếp từ CSDL để hiển thị ở trang Hôm nay
        if (vocabularyRepository != null) {
            // Đọc mọi từ vựng rồi lọc trạng thái ACTIVE
            List<Vocabulary> dbVocabs = vocabularyRepository.findAll()
                    .stream() // tạo stream
                    .filter(v -> "ACTIVE".equalsIgnoreCase(v.getStatus())) // lọc phần tử
                    .toList(); // ra danh sách
            // Danh sách từ vựng cho template
            model.addAttribute("vocabularies", dbVocabs);
        }

        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi LearnerRoadmapService.ensure(): lấy/tạo lộ trình theo email và cấp mục tiêu
            StudyPlan plan = roadmaps.ensure(owner(session), trackFor(session)); // → LearnerRoadmapService.ensure() dòng 55 → LearnerController.owner() dòng 874 → LearnerController.trackFor() dòng 847
            // Gọi LearnerRoadmapService.todayBoard(): bài hôm nay, bài làm bù, tiến độ tuần, lời chào theo tên
            model.addAttribute("board", roadmaps.todayBoard(plan, LearnerRoadmapService.givenName(displayName(session)))); // → LearnerRoadmapService.todayBoard() dòng 292 → LearnerRoadmapService.givenName() dòng 503 → LearnerController.displayName() dòng 863
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi (vd chưa có bản chương trình) -> thông báo trên trang
            model.addAttribute("loadError", e.getMessage());
        }
        // Trả về template src/main/resources/templates/learner/today.html
        return "learner/today"; // → templates/learner/today.html
    }

    // ===== PHÂN TÍCH TIẾN ĐỘ HỌC TẬP =====
    // URL: GET /tien-do hoặc /progress (mục "Tiến độ" trên navbar)
    // ProgressService.load() thống kê số câu đã làm, tỉ lệ đúng, chuỗi ngày học, phân bổ kỹ năng
    // từ dbo.exam_attempts, dbo.practice_attempts, dbo.writing_submissions
    // Trả về view progress/index.html
    @GetMapping({"/tien-do", "/progress"}) // ← gọi từ: templates/fragments/navbar.html dòng 57, templates/fragments/navbar.html dòng 286, templates/learner/profile.html dòng 173, templates/progress/history.html dòng 22
    public String progress(Model model, HttpSession session) { // hàm progress: tiến độ (trả String)
        // Tiêu đề tab: chuỗi "Phân tích tiến độ học tập" viết bằng mã Unicode escape
        model.addAttribute("pageTitle", "Ph\u00e2n t\u00edch ti\u1ebfn \u0111\u1ed9 h\u1ecdc t\u1eadp");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "progress");
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Đã đăng nhập mới có số liệu
        if (user != null) {
            // Gọi ProgressService.load(): tổng hợp số liệu tiến độ
            ProgressService.ProgressData pd = progressService.load(user.getId()); // → ProgressService.load() dòng 117
            // Số liệu cho biểu đồ
            model.addAttribute("progressData", pd);
            // Người dùng hiện tại
            model.addAttribute("currentUser", user);
            // Cấp TOPIK mục tiêu (1..6, null nếu chưa đặt): vẽ ngưỡng điểm mục tiêu trên biểu đồ Full Mock
            model.addAttribute("targetLevelNo", levelNumber(user.getTargetLevel())); // → LearnerController.levelNumber() dòng 192
        }
        // Trả về template src/main/resources/templates/progress/index.html
        return "progress/index"; // → templates/progress/index.html
    }


    // Hàm phụ: "TOPIK_4" / "4" -> 4; không hợp lệ hoặc ngoài 1..6 -> null
    // [Luồng] Gọi từ: LearnerController.progress() dòng 183
    private static Integer levelNumber(String level) {
        if (level == null) return null; // chưa đặt mục tiêu
        String digits = level.replaceAll("[^0-9]", ""); // chỉ giữ chữ số
        if (digits.isEmpty() || digits.length() > 1) return null; // không có số hoặc sai định dạng
        int n = Integer.parseInt(digits); // số cấp
        return n >= 1 && n <= 6 ? n : null; // chỉ nhận cấp 1..6
    }

    // ===== LỊCH SỬ LÀM BÀI =====
    // URL: GET /lich-su hoặc /history; dữ liệu do JS trên trang tự tải
    @GetMapping({"/lich-su", "/history"})
    public String history(Model model) { // hàm history: lịch sử (trả String)
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Lịch sử làm bài");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "history");
        // Trả về template src/main/resources/templates/progress/history.html
        return "progress/history"; // → templates/progress/history.html
    }

    // ===== HỒ SƠ CÁ NHÂN HỌC VIÊN =====
    // URL: GET /ho-so hoặc /profile (menu tài khoản)
    @GetMapping({"/ho-so", "/profile"}) // ← gọi từ: templates/fragments/navbar.html dòng 176, templates/fragments/navbar.html dòng 232
    public String profile(Model model, HttpSession session) { // hàm profile: hồ sơ (trả String)
        // Có service Xu -> cập nhật số dư Xu trong session trước khi hiển thị
        if (coinService != null) {
            coinService.syncSessionBalance(session); // gọi coinService.syncSessionBalance() → CoinService.syncSessionBalance() dòng 395
        }
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Có người dùng -> đưa vào model với tên "user"
        if (user != null) {
            model.addAttribute("user", user); // đưa "user" sang view
        }
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Hồ sơ cá nhân");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "profile");
        // Trả về template src/main/resources/templates/learner/profile.html
        return "learner/profile"; // → templates/learner/profile.html
    }

    // ===== CẬP NHẬT HỒ SƠ & MỤC TIÊU HỌC TẬP (AJAX) =====
    // URL: POST /api/user/update-profile (nút "Lưu thay đổi" ở learner/profile.html)
    // Tham số: displayName, phone, avatar, currentLevel, targetLevel, dailyGoalMinutes (không gửi = giữ nguyên)
    // UPDATE dbo.users rồi cập nhật lại session; trả JSON {success, user, displayName, message}
    @PostMapping("/api/user/update-profile") // ← gọi từ: templates/learner/profile.html dòng 413
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> handleUpdateProfile( // hàm handleUpdateProfile: handle cập nhật hồ sơ (trả ResponseEntity<Map<String, Ob…)
            @RequestParam(value = "displayName", required = false) String displayName, // displayName = tham số query / form (không bắt buộc)
            @RequestParam(value = "phone", required = false) String phone, // phone = tham số query / form (không bắt buộc)
            @RequestParam(value = "avatar", required = false) String avatar, // avatar = tham số query / form (không bắt buộc)
            @RequestParam(value = "currentLevel", required = false) String currentLevel, // currentLevel = tham số query / form (không bắt buộc)
            @RequestParam(value = "targetLevel", required = false) String targetLevel, // targetLevel = tham số query / form (không bắt buộc)
            @RequestParam(value = "dailyGoalMinutes", required = false) Integer dailyGoalMinutes, // dailyGoalMinutes = tham số query / form (không bắt buộc)
            HttpSession session) { // session = phiên đăng nhập (session)
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập
        if (user == null) {
            // Thất bại
            resp.put("success", false);
            // Thông báo
            resp.put("message", "Vui lòng đăng nhập lại để thực hiện!");
            // HTTP 401
            return ResponseEntity.status(401).body(resp);
        }

        // Tên mới; không gửi hoặc rỗng -> giữ tên hiện tại
        String name = displayName != null && !displayName.trim().isEmpty() ? displayName.trim() : user.getDisplayName();
        // Tên ngoài khoảng 2–40 ký tự
        if (name.length() < 2 || name.length() > 40) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Tên hiển thị phải từ 2 đến 40 ký tự!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }

        // Số điện thoại mới hoặc giữ cũ
        String phoneVal = phone != null ? phone.trim() : user.getPhone();
        // Số điện thoại phải là 8–15 chữ số (cho phép +, khoảng trắng, dấu chấm, gạch): chặn email bị trình duyệt điền nhầm
        if (phone != null && !phoneVal.isEmpty() && !phoneVal.matches("[+]?[0-9 .-]{8,20}")) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Số điện thoại không hợp lệ (chỉ gồm 8–15 chữ số)!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }
        // Ảnh đại diện mới hoặc giữ cũ
        String avatarVal = avatar != null ? avatar.trim() : user.getAvatar();
        // Trình độ hiện tại mới hoặc giữ cũ
        String curLvl = currentLevel != null ? currentLevel.trim() : user.getCurrentLevel();
        // Trình độ mục tiêu mới hoặc giữ cũ
        String tgtLvl = targetLevel != null ? targetLevel.trim() : user.getTargetLevel();
        // Số phút học/ngày: phải > 0, không thì giữ cũ
        Integer minutes = (dailyGoalMinutes != null && dailyGoalMinutes > 0) ? dailyGoalMinutes : user.getDailyGoalMinutes();

        // Gọi UserService.updateLearnerProfile(): UPDATE dbo.users các trường trên
        boolean ok = userService.updateLearnerProfile(user.getId(), name, phoneVal, avatarVal, curLvl, tgtLvl, minutes); // → UserService.updateLearnerProfile() dòng 1102
        // Lưu thành công
        if (ok) {
            // Cập nhật tên hiển thị trên đối tượng session
            user.setDisplayName(name);
            // Họ tên = tên hiển thị
            user.setFullName(name);
            // Số điện thoại
            user.setPhone(phoneVal);
            // Ảnh đại diện (chỉ khi có gửi)
            if (avatar != null) user.setAvatar(avatarVal);
            // Trình độ hiện tại
            if (curLvl != null) user.setCurrentLevel(curLvl);
            // Trình độ mục tiêu
            if (tgtLvl != null) user.setTargetLevel(tgtLvl);
            // Số phút/ngày
            if (minutes != null) user.setDailyGoalMinutes(minutes);

            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", user);
            // Thành công
            resp.put("success", true);
            // Người dùng mới
            resp.put("user", user);
            // Tên mới để JS đổi tên trên header
            resp.put("displayName", name);
            // Thông báo
            resp.put("message", "Cập nhật hồ sơ học viên thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } else { // trường hợp còn lại
            // Lưu thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Không thể cập nhật thông tin lúc này!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }
    }

    // ===== ĐỔI ẢNH ĐẠI DIỆN (AJAX) =====
    // URL: POST /api/user/avatar (multipart "file"; ô "Đổi ảnh" ở learner/profile.html)
    // Chỉ nhận JPG/PNG/GIF/WEBP thật (kiểm tra chữ ký file) và ≤ 2 MB; lưu <storage>/avatars/<userId>-<thời điểm>.<đuôi>,
    // ghi avatar_url = /api/user/avatar/<tên file> rồi cập nhật session. Trả JSON {success, avatar, message}.
    @PostMapping("/api/user/avatar") // ← gọi từ: templates/admin/profile.html dòng 417, templates/content/profile.html dòng 499, templates/learner/profile.html dòng 492, templates/operation/profile.html dòng 427 … (+1)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> handleUploadAvatar( // hàm handleUploadAvatar: lưu ảnh đại diện mới
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file, // file = ảnh người dùng chọn
            HttpSession session) { // session = phiên đăng nhập (session)
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập
        if (user == null) {
            // Thất bại
            resp.put("success", false);
            // Thông báo
            resp.put("message", "Vui lòng đăng nhập lại!");
            // HTTP 401
            return ResponseEntity.status(401).body(resp);
        }
        // Đuôi file viết thường
        String ext = com.hottopik.service.exam.MediaStorageService.extension(file.getOriginalFilename());
        // Không có file, sai đuôi, quá 2 MB hoặc thiếu service lưu file
        if (mediaStorage == null || file.isEmpty() || !com.hottopik.service.exam.MediaStorageService.isImage(file.getOriginalFilename())
                || file.getSize() > 2L * 1024 * 1024) { // giới hạn 2 MB như giao diện
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Chỉ nhận ảnh JPG/PNG/GIF/WEBP dung lượng tối đa 2 MB!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }
        // Đọc ghi file
        try {
            // Mở luồng đọc ảnh
            try (java.io.InputStream in = file.getInputStream()) {
                // 12 byte đầu để kiểm tra chữ ký ảnh
                byte[] head = in.readNBytes(12);
                // Không phải ảnh thật (vd file khác đổi đuôi)
                if (!com.hottopik.service.exam.MediaStorageService.hasImageSignature(head)) {
                    // Thất bại
                    resp.put("success", false);
                    // Thông báo lỗi
                    resp.put("message", "File không phải ảnh hợp lệ!");
                    // HTTP 400
                    return ResponseEntity.badRequest().body(resp);
                }
            }
            // Tên file mới: <userId>-<thời điểm>.<đuôi> (đổi tên để trình duyệt không dùng ảnh cũ trong cache)
            String filename = user.getId() + "-" + System.currentTimeMillis() + "." + ext;
            // Lưu file vào <storage>/avatars
            try (java.io.InputStream in = file.getInputStream()) {
                // Ghi file
                mediaStorage.storeAvatar(filename, in); // → MediaStorageService.storeAvatar() dòng 98
            }
            // Đường dẫn công khai của ảnh
            String url = AVATAR_URL_PREFIX + filename;
            // Ảnh đã upload trước đó
            String old = user.getAvatar();
            // Ghi avatar_url vào DB
            userService.updateUserProfile(user.getId(), null, null, url, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Xóa file ảnh cũ do người dùng upload (không xóa ảnh mặc định)
            if (old != null && old.startsWith(AVATAR_URL_PREFIX)) {
                // Xóa nếu còn
                java.nio.file.Files.deleteIfExists(mediaStorage.avatarPath(old.substring(AVATAR_URL_PREFIX.length()))); // → MediaStorageService.avatarPath() dòng 89
            }
            // Cập nhật session
            user.setAvatar(url);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", user);
            // Thành công
            resp.put("success", true);
            // Link ảnh mới
            resp.put("avatar", url);
            // Thông báo
            resp.put("message", "Đã cập nhật ảnh đại diện!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (java.io.IOException ex) { // lỗi đọc/ghi file
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Không thể lưu ảnh đại diện lúc này!");
            // HTTP 500
            return ResponseEntity.status(500).body(resp);
        }
    }

    // Tiền tố URL ảnh đại diện đã upload (cũng là dấu hiệu "ảnh tự chọn" trên giao diện)
    private static final String AVATAR_URL_PREFIX = "/api/user/avatar/";

    // ===== PHÁT ẢNH ĐẠI DIỆN =====
    // URL: GET /api/user/avatar/{filename} (thẻ <img> ở navbar và trang hồ sơ); cần đăng nhập
    @GetMapping("/api/user/avatar/{filename:.+}")
    public void avatar(@org.springframework.web.bind.annotation.PathVariable String filename, // filename = tên file ảnh
                       HttpSession session, // session = phiên đăng nhập (session)
                       jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException { // response = ghi ảnh / trả 404
        // Chưa đăng nhập, sai định dạng tên hoặc thiếu service lưu file -> 404
        if (AuthHelper.getLoggedInUser(session) == null || mediaStorage == null // → AuthHelper.getLoggedInUser() dòng 16
                || !filename.matches("\\d+-\\d+\\.(png|jpg|jpeg|gif|webp)")) { // chỉ nhận tên do hệ thống đặt
            // HTTP 404
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND);
            // Dừng
            return;
        }
        // Đường dẫn file
        java.nio.file.Path path = mediaStorage.avatarPath(filename); // → MediaStorageService.avatarPath() dòng 89
        // File không tồn tại
        if (!java.nio.file.Files.isRegularFile(path)) {
            // HTTP 404
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND);
            // Dừng
            return;
        }
        // Ghi ảnh với Content-Type đúng (không kèm charset)
        com.hottopik.service.exam.MediaResponses.play(path, filename, com.hottopik.entity.exam.MediaKind.IMAGE, null, response);
    }

    // ===== XÓA SỐ ĐIỆN THOẠI / KHÔI PHỤC ẢNH ĐẠI DIỆN (AJAX) =====
    // URL: POST /api/user/clear-field?field=phone|avatar
    @PostMapping("/api/user/clear-field") // ← gọi từ: templates/learner/profile.html dòng 442, templates/learner/profile.html dòng 463
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> handleClearField( // hàm handleClearField: handle xóa trống trường (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("field") String field, // field = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập
        if (user == null) {
            // Thất bại
            resp.put("success", false);
            // Thông báo
            resp.put("message", "Vui lòng đăng nhập lại!");
            // HTTP 401
            return ResponseEntity.status(401).body(resp);
        }
        // Xóa số điện thoại
        if ("phone".equalsIgnoreCase(field)) {
            // phone = "" -> service xóa
            userService.updateUserProfile(user.getId(), null, "", null, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Xóa trên session
            user.setPhone(null);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", user);
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã xóa số điện thoại khỏi hồ sơ!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        // Khôi phục ảnh đại diện
        } else if ("avatar".equalsIgnoreCase(field)) {
            // Ảnh mặc định DiceBear theo email
            String defaultAvatar = "https://api.dicebear.com/7.x/bottts/svg?seed=" + user.getEmail();
            // Lưu vào DB
            userService.updateUserProfile(user.getId(), null, null, defaultAvatar, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Cập nhật session
            user.setAvatar(defaultAvatar);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", user);
            // Thành công
            resp.put("success", true);
            // Link ảnh mới
            resp.put("avatar", defaultAvatar);
            // Thông báo
            resp.put("message", "Đã khôi phục ảnh đại diện mặc định!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        }
        // Trường không hợp lệ
        resp.put("success", false);
        // Thông báo lỗi
        resp.put("message", "Trường thông tin không hợp lệ.");
        // HTTP 400
        return ResponseEntity.badRequest().body(resp);
    }

    // ===== ĐỔI MẬT KHẨU HỌC VIÊN (AJAX) =====
    // URL: POST /api/user/change-password (form đổi mật khẩu ở learner/profile.html; gửi oldPassword, newPassword, confirmPassword)
    @PostMapping("/api/user/change-password") // ← gọi từ: templates/learner/profile.html dòng 522
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> handleChangePassword( // hàm handleChangePassword: handle đổi mật khẩu (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("oldPassword") String oldPassword, // oldPassword = tham số query / form
            @RequestParam("newPassword") String newPassword, // newPassword = tham số query / form
            @RequestParam("confirmPassword") String confirmPassword, // confirmPassword = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập
        if (user == null) {
            // Thất bại
            resp.put("success", false);
            // Thông báo
            resp.put("message", "Vui lòng đăng nhập lại để thực hiện!");
            // HTTP 401
            return ResponseEntity.status(401).body(resp);
        }
        // Mật khẩu xác nhận khác mật khẩu mới
        if (!newPassword.equals(confirmPassword)) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Mật khẩu xác nhận không khớp!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }
        // Mật khẩu mới < 6 ký tự
        if (newPassword.length() < 6) {
            // Thất bại
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Mật khẩu mới phải từ 6 ký tự trở lên!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }
        // Gọi UserService.changePassword(): so mật khẩu cũ, đúng thì lưu mật khẩu mới đã mã hóa
        boolean ok = userService.changePassword(user.getId(), oldPassword, newPassword); // → UserService.changePassword() dòng 1007
        // Đổi thành công
        if (ok) {
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đổi mật khẩu thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } else { // trường hợp còn lại
            // Mật khẩu hiện tại sai
            resp.put("success", false);
            // Thông báo lỗi
            resp.put("message", "Mật khẩu hiện tại không đúng. Vui lòng kiểm tra lại!");
            // HTTP 400
            return ResponseEntity.badRequest().body(resp);
        }
    }

    // ===== CÀI ĐẶT TÀI KHOẢN & HỌC TẬP =====
    // URL: GET /cai-dat hoặc /settings
    @GetMapping({"/cai-dat", "/settings"}) // ← gọi từ: templates/fragments/navbar.html dòng 238
    public String settings(Model model) { // hàm settings: cài đặt (trả String)
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Cài đặt tài khoản & học tập");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "settings");
        // Trả về template src/main/resources/templates/learner/settings.html
        return "learner/settings"; // → templates/learner/settings.html
    }

    // ===== ĐÁNH DẤU 1 THÔNG BÁO ĐÃ ĐỌC (AJAX) =====
    // URL: POST /thong-bao/read?id= hoặc /api/notifications/read?id=
    // Trả JSON {success, unreadCount} để cập nhật số trên chuông
    @PostMapping({"/thong-bao/read", "/api/notifications/read"}) // ← gọi từ: templates/learner/notifications.html dòng 238
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> markNotifAsRead( // hàm markNotifAsRead: mark Notif As Read (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("id") Long id, // id = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Chưa đăng nhập
        if (user == null) {
            // Thất bại
            resp.put("success", false);
            // Thông báo
            resp.put("message", "Chưa đăng nhập.");
            // HTTP 401
            return ResponseEntity.status(401).body(resp);
        }

        // Có service thông báo
        if (notificationService != null) {
            // Gọi NotificationService.markAsRead(): đánh dấu thông báo id của người dùng là đã đọc
            notificationService.markAsRead(id, user.getId()); // → NotificationService.markAsRead() dòng 167
            // Gọi NotificationService.getUnreadCount(): số còn chưa đọc
            int remaining = notificationService.getUnreadCount(user); // → NotificationService.getUnreadCount() dòng 160
            // Thành công
            resp.put("success", true);
            // Số chưa đọc
            resp.put("unreadCount", remaining);
            // HTTP 200
            return ResponseEntity.ok(resp);
        }
        // Không có service -> thất bại
        resp.put("success", false);
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== ĐÁNH DẤU TẤT CẢ THÔNG BÁO ĐÃ ĐỌC (AJAX) =====
    // URL: POST /thong-bao/read-all hoặc /api/notifications/read-all (nút "Đánh dấu tất cả đã đọc")
    @PostMapping({"/thong-bao/read-all", "/api/notifications/read-all"}) // ← gọi từ: templates/learner/notifications.html dòng 269
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> markAllNotifsAsRead(HttpSession session) { // hàm markAllNotifsAsRead: mark tất cả Notifs As Read (trả ResponseEntity<Map<String, Ob…)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Chưa đăng nhập
        if (user == null) {
            // Thất bại
            resp.put("success", false);
            // Thông báo
            resp.put("message", "Chưa đăng nhập.");
            // HTTP 401
            return ResponseEntity.status(401).body(resp);
        }

        // Có service thông báo
        if (notificationService != null) {
            // Gọi NotificationService.markAllAsRead(): đánh dấu mọi thông báo của người dùng là đã đọc
            notificationService.markAllAsRead(user.getId(), user); // → NotificationService.markAllAsRead() dòng 176
            // Thành công
            resp.put("success", true);
            // Không còn thông báo chưa đọc
            resp.put("unreadCount", 0);
            // HTTP 200
            return ResponseEntity.ok(resp);
        }
        // Không có service -> thất bại
        resp.put("success", false);
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== SỐ THÔNG BÁO CHƯA ĐỌC (AJAX) =====
    // URL: GET /api/notifications/unread-count; khách hoặc không có service -> 0
    @GetMapping("/api/notifications/unread-count") // ← gọi từ: static/js/app.js dòng 183, templates/learner/notifications.html dòng 317
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getUnreadNotificationCount(HttpSession session) { // hàm getUnreadNotificationCount: lấy Unread thông báo đếm (trả ResponseEntity<Map<String, Ob…)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Khách hoặc không có service
        if (user == null || notificationService == null) {
            // Số = 0
            resp.put("count", 0);
            // HTTP 200
            return ResponseEntity.ok(resp);
        }
        // Gọi NotificationService.getUnreadCount()
        resp.put("count", notificationService.getUnreadCount(user)); // → NotificationService.getUnreadCount() dòng 160
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== TRANG XU & ĐỔI QUÀ =====
    // URL: GET /xu?page=&unlockExamId= hoặc /coins (menu tài khoản / nút Xu trên navbar)
    // Hiện số dư Xu, giá các vật phẩm, hạn mức hiện tại, danh sách đề Full Mock VIP có thể mở khóa, lịch sử giao dịch Xu
    // Trả về view learner/coins.html
    @GetMapping({"/xu", "/coins"}) // ← gọi từ: templates/fragments/navbar.html dòng 71, templates/fragments/navbar.html dòng 234, templates/learner/coins.html dòng 368, templates/learner/coins.html dòng 378 … (+6)
    public String coins(@RequestParam(value = "page", defaultValue = "0") int page, // hàm coins: xu (trả String)
                        @RequestParam(value = "unlockExamId", required = false) Long unlockExamId, // unlockExamId = tham số query / form (không bắt buộc)
                        Model model, // model = dữ liệu đưa sang view
                        HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Có người dùng và service Xu
        if (user != null && coinService != null) {
            // Đồng bộ số dư Xu trong session từ DB
            coinService.syncSessionBalance(session); // → CoinService.syncSessionBalance() dòng 395
            // Đọc lại người dùng sau khi đồng bộ
            user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        }
        // Số dư Xu: ưu tiên đọc trực tiếp từ DB (CoinService.getBalance), không có service thì lấy trên session, khách = 0
        int coinBalance = (user != null && user.getId() != null && coinService != null)
                ? coinService.getBalance(user.getId()) // tiếp biểu thức của dòng trên → CoinService.getBalance() dòng 353
                : (user != null && user.getCoinBalance() != null ? user.getCoinBalance() : 0); // tiếp biểu thức của dòng trên
        // Cờ VIP
        boolean isVip = user != null && user.isVip();

        // Người dùng
        model.addAttribute("user", user);
        // Cờ VIP
        model.addAttribute("isVip", isVip);
        // Số dư Xu
        model.addAttribute("coinBalance", coinBalance);
        // Đề đang muốn mở khóa (khi bấm từ thẻ đề bị khóa ở thư viện đề)
        model.addAttribute("unlockExamId", unlockExamId);

        // Giá Xu của từng vật phẩm (hằng số trong CoinService)
        // +1 lượt luyện tập
        model.addAttribute("costPractice", com.hottopik.service.CoinService.COST_PRACTICE_SLOT);
        // +1 lượt chấm AI
        model.addAttribute("costAiWriting", com.hottopik.service.CoinService.COST_AI_WRITING_SLOT);
        // +1 lượt gửi giáo viên
        model.addAttribute("costMentorReview", com.hottopik.service.CoinService.COST_MENTOR_REVIEW_SLOT);
        // Mở khóa 1 đề Full Mock VIP
        model.addAttribute("costUnlockFullMock", com.hottopik.service.CoinService.COST_UNLOCK_FULL_MOCK);

        // Đã đăng nhập và có service hạn mức -> hiện hạn mức hiện tại
        if (user != null && quotaService != null) {
            // Lượt luyện tập
            model.addAttribute("practiceQuota", quotaService.getPracticeQuota(user)); // → LearnerQuotaService.getPracticeQuota() dòng 139
            // Lượt chấm AI (lấy theo câu 51)
            model.addAttribute("aiWritingQuota", quotaService.getAiWritingQuota(user, 51)); // → LearnerQuotaService.getAiWritingQuota() dòng 187
            // Lượt gửi giáo viên
            model.addAttribute("teacherReviewQuota", quotaService.getTeacherReviewQuota(user)); // → LearnerQuotaService.getTeacherReviewQuota() dòng 241
        }

        // Danh sách đề Full Mock chỉ dành cho VIP mà người dùng Free có thể mở khóa bằng Xu
        List<Map<String, Object>> lockableFullMocks = new java.util.ArrayList<>();
        // Chỉ tính cho người không phải VIP
        if (!isVip && learnerExamService != null) {
            // Gọi LearnerExamService.library(): thư viện đề theo cấp -> loại đề -> thẻ đề
            var lib = learnerExamService.library(user != null ? user.getId() : null, false); // → LearnerExamService.library() dòng 115
            // Duyệt 2 cấp TOPIK I và II
            for (String tr : List.of("I", "II")) {
                // Các đề loại "full" của cấp
                var fullList = lib.getOrDefault(tr, Map.of()).getOrDefault("full", List.of());
                // Duyệt từng thẻ đề
                for (var card : fullList) {
                    // Đề chỉ dành cho VIP
                    if (card.isVipOnly()) {
                        // 1 lựa chọn trong ô chọn đề
                        Map<String, Object> opt = new HashMap<>();
                        // Id đề
                        opt.put("id", card.id());
                        // Tên đề
                        opt.put("title", card.title());
                        // Cấp, vd "TOPIK II"
                        opt.put("track", "TOPIK " + tr);
                        // Thêm vào danh sách
                        lockableFullMocks.add(opt);
                    }
                }
            }
        }
        // Danh sách đề có thể mở khóa
        model.addAttribute("lockableFullMocks", lockableFullMocks);

        // Lịch sử giao dịch Xu: gọi CoinService.getTransactionsPage() 10 dòng/trang; khách -> trang rỗng
        org.springframework.data.domain.Page<com.hottopik.entity.CoinTransaction> historyPage =
                (user != null && user.getId() != null && coinService != null) // tiếp câu lệnh của dòng trên
                        ? coinService.getTransactionsPage(user.getId(), page, 10) // tiếp biểu thức của dòng trên → CoinService.getTransactionsPage() dòng 372
                        : org.springframework.data.domain.Page.empty(); // tiếp biểu thức của dòng trên
        // Lịch sử cho template
        model.addAttribute("historyPage", historyPage);

        // Tiêu đề tab
        model.addAttribute("pageTitle", "Xu của bạn & Đổi quà");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "coins");
        // Trả về template src/main/resources/templates/learner/coins.html
        return "learner/coins"; // → templates/learner/coins.html
    }

    // ===== ĐỔI XU LẤY VẬT PHẨM =====
    // URL: POST /xu/redeem (nút "Đổi" trên từng vật phẩm ở learner/coins.html; gửi item, examId khi mở khóa đề)
    @PostMapping({"/xu/redeem", "/coins/redeem"}) // ← gọi từ: templates/learner/coins.html dòng 106, templates/learner/coins.html dòng 135, templates/learner/coins.html dòng 183, templates/learner/coins.html dòng 219 … (+1)
    public String redeemCoin(@RequestParam("item") String item, // hàm redeemCoin: redeem xu (trả String)
                             @RequestParam(value = "examId", required = false) Long examId, // examId = tham số query / form (không bắt buộc)
                             HttpSession session, // session = phiên đăng nhập (session)
                             org.springframework.web.servlet.mvc.support.RedirectAttributes flash) { // flash = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) {
            return "redirect:/login"; // chuyển hướng về /login → AuthController.login() dòng 75
        }
        // Không có service Xu
        if (coinService == null) {
            // Thông báo lỗi
            flash.addFlashAttribute("coinError", "Hệ thống Xu hiện chưa khả dụng.");
            // Về trang Xu
            return "redirect:/xu"; // → LearnerController.coins() dòng 699
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Chọn hàm đổi theo mã vật phẩm; mỗi hàm kiểm tra đủ Xu, trừ Xu, cộng quyền lợi, ghi giao dịch
            com.hottopik.service.CoinService.RedeemResult result = switch (item) {
                // +1 lượt luyện tập
                case com.hottopik.service.CoinService.ITEM_PRACTICE_SLOT -> coinService.redeemPracticeSlot(user); // → CoinService.redeemPracticeSlot() dòng 225
                // +1 lượt chấm AI
                case com.hottopik.service.CoinService.ITEM_AI_WRITING_SLOT -> coinService.redeemAiWritingSlot(user); // → CoinService.redeemAiWritingSlot() dòng 243
                // +1 lượt gửi giáo viên
                case com.hottopik.service.CoinService.ITEM_MENTOR_REVIEW_SLOT -> coinService.redeemMentorReviewSlot(user); // → CoinService.redeemMentorReviewSlot() dòng 256
                // Mở khóa đề Full Mock examId
                case com.hottopik.service.CoinService.ITEM_UNLOCK_FULL_MOCK -> coinService.redeemFullMockExam(user, examId); // → CoinService.redeemFullMockExam() dòng 273
                // Mã lạ -> lỗi
                default -> throw new IllegalArgumentException("Vật phẩm đổi Xu không hợp lệ.");
            };
            // Đồng bộ số dư Xu mới vào session
            coinService.syncSessionBalance(session); // → CoinService.syncSessionBalance() dòng 395
            // Thông báo thành công từ kết quả đổi
            flash.addFlashAttribute("coinSuccess", result.message());
            // Mở khóa đề thành công -> gửi id đề để trang hiện nút vào làm ngay
            if (com.hottopik.service.CoinService.ITEM_UNLOCK_FULL_MOCK.equals(item) && examId != null) {
                flash.addFlashAttribute("unlockedExamId", examId); // gửi "unlockedExamId" qua redirect
            }
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Không đủ Xu / vật phẩm lạ -> thông báo lỗi
            flash.addFlashAttribute("coinError", e.getMessage());
        }
        // Về trang Xu
        return "redirect:/xu"; // → LearnerController.coins() dòng 699
    }

    // Hàm phụ: chọn cấp thi theo trình độ mục tiêu (cấp 1–2 -> TOPIK I, còn lại -> TOPIK II); giống RoadmapController.trackFor
    // [Luồng] Gọi từ: LearnerController.today() dòng 150
    private static Track trackFor(HttpSession session) {
        // Người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Trình độ mục tiêu viết hoa
        String level = user == null || user.getTargetLevel() == null ? "" : user.getTargetLevel().toUpperCase();
        // Mục tiêu cấp 1 hoặc 2 -> TOPIK I
        if (level.equals("TOPIK_I") || level.equals("TOPIK_1") || level.equals("TOPIK_2")
                || level.endsWith("_1") || level.endsWith("_2")) { // tiếp biểu thức của dòng trên
            return Track.TOPIK_I; // trả Track.TOPIK_I
        }
        // Còn lại -> TOPIK II
        return Track.TOPIK_II;
    }

    // Hàm phụ: họ tên người dùng; không có thì "bạn"
    // [Luồng] Gọi từ: LearnerController.today() dòng 152
    private static String displayName(HttpSession session) {
        // Người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Có họ tên -> dùng
        if (user != null && user.getFullName() != null && !user.getFullName().isBlank()) return user.getFullName();
        // Không có -> "bạn"
        return "bạn";
    }

    // Hàm phụ: khóa chủ lộ trình = email viết thường; không có thì "guest"
    // [Luồng] Gọi từ: LearnerController.today() dòng 150
    private static String owner(HttpSession session) {
        // Người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Có email -> email viết thường
        if (user != null && user.getEmail() != null && !user.getEmail().isBlank()) {
            return user.getEmail().trim().toLowerCase(); // trả kết quả của user.getEmail()
        }
        // Không có -> "guest"
        return "guest";
    }
}
