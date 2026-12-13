// Gói (package) chứa toàn bộ Controller của hệ thống HOT TOPIK
package com.hottopik.controller;

// DTO người dùng đang đăng nhập (lưu trong HttpSession, đọc qua AuthHelper.getLoggedInUser)
import com.hottopik.dto.UserDTO;
// Toàn bộ entity của phân hệ đề thi: Skill, Track, PracticeAttempt, MediaAsset...
import com.hottopik.entity.exam.*;
// Service xử lý nghiệp vụ Luyện tập theo dạng (bốc câu, lưu, nộp, chấm, kết quả)
import com.hottopik.service.PracticeService;
// Record QuestionView (dữ liệu 1 câu hỏi để hiển thị) khai báo bên trong PracticeService
import com.hottopik.service.PracticeService.QuestionView;
// Record TypeSummary (thống kê 1 dạng câu: số câu có sẵn, số lần làm, điểm cao nhất...) trong PracticeService
import com.hottopik.service.PracticeService.TypeSummary;
// Danh mục chuẩn các dạng câu TOPIK (mã I-N1, II-D3...), tra cứu bằng QuestionTypeCatalog.byCode()
import com.hottopik.service.exam.QuestionTypeCatalog;
// Record định nghĩa 1 dạng câu (mã, kỹ năng, track, các số câu, khối câu dùng chung...)
import com.hottopik.service.exam.QuestionTypeDef;
// Service Lộ trình học: kiểm tra ô bài trong lộ trình và tích "đã xong"
import com.hottopik.service.exam.LearnerRoadmapService;
// Ngoại lệ nghiệp vụ của phân hệ đề thi (thông báo lỗi tiếng Việt cho người dùng)
import com.hottopik.service.exam.ExamDomainException;
// Service nhập đề, ở đây chỉ dùng để tìm file media (findMedia) và lấy đường dẫn file (mediaPath)
import com.hottopik.service.exam.ExamImportService;
// Tiện ích ghi file audio/ảnh ra HTTP response (hỗ trợ Range để tua audio)
import com.hottopik.service.exam.MediaResponses;
// Entity 1 lượt luyện tập (bảng dbo.practice_attempts)
import com.hottopik.entity.exam.PracticeAttempt;
// Entity 1 file media đã tải lên của nguồn đề (bảng dbo.media_assets)
import com.hottopik.entity.exam.MediaAsset;
// Tiện ích đọc người dùng đăng nhập từ HttpSession
import com.hottopik.util.AuthHelper;
// Đối tượng HTTP response (dùng khi trả file media)
import jakarta.servlet.http.HttpServletResponse;
// Phiên đăng nhập của người dùng
import jakarta.servlet.http.HttpSession;
// Đánh dấu lớp là Spring MVC Controller (trả về tên view Thymeleaf)
import org.springframework.stereotype.Controller;
// Model chứa dữ liệu truyền sang template Thymeleaf
import org.springframework.ui.Model;
// Map nhiều giá trị cho 1 key, dùng để nhận toàn bộ field của form (answer_*, flag_*...)
import org.springframework.util.MultiValueMap;
// Các annotation @GetMapping, @PostMapping, @RequestParam, @PathVariable, @ResponseBody...
import org.springframework.web.bind.annotation.*;
// Dùng để gửi thông báo flash (hiện 1 lần) sang trang sau khi redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Ngoại lệ đọc/ghi file
import java.io.IOException;
// Kiểm tra file có tồn tại trên đĩa không
import java.nio.file.Files;
// Đường dẫn file trên đĩa
import java.nio.file.Path;
// Danh sách có thể thêm phần tử
import java.util.ArrayList;
// Kiểu danh sách
import java.util.List;
// Kiểu map key-value
import java.util.Map;
// Kiểu "có thể rỗng" trả về từ các hàm tìm kiếm
import java.util.Optional;
// Bộ gom kết quả stream thành Map/List
import java.util.stream.Collectors;

// Spring quét và đăng ký lớp này là Controller, các hàm bên dưới trả về tên view hoặc "redirect:..."
@Controller
// Controller của phân hệ Luyện tập theo dạng câu (/practice/**, /luyen-tap/**)
public class PracticeController {
    // Service nghiệp vụ luyện tập, được Spring tiêm qua constructor bên dưới
    private final PracticeService practice;
    // Service lộ trình học, dùng để kiểm tra/tích ô bài khi bài luyện mở từ Lộ trình
    private final LearnerRoadmapService roadmaps;
    // Service bài viết, dùng để lấy lịch sử bài Viết và bản nháp ở màn hình Chuẩn bị
    private final com.hottopik.service.WritingSubmissionService writingSubmissions;
    // Service nhập đề, dùng ở hàm media() cuối file để tìm và đọc file audio/ảnh
    private final ExamImportService imports;
    // Service hạn mức (quota): Free tối đa 3 lượt luyện/ngày, VIP không giới hạn
    private final com.hottopik.service.LearnerQuotaService quotaService;

    // Tiêm CoinService nếu bean tồn tại (required = false: không có thì để null, không lỗi khởi động)
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    // Service Xu: dùng sau khi nộp bài để đồng bộ số dư Xu trong session (syncSessionBalance)
    private com.hottopik.service.CoinService coinService;

    // Tiêm service tiêu chí chấm Viết nếu có (không bắt buộc)
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    // Service tiêu chí chấm Viết: khung tiêu chí ở trang chuẩn bị của dạng II-V1..II-V4
    private com.hottopik.service.exam.WritingCriterionService writingCriteria;

    // Bản ghi nhỏ lưu trong session để nhớ bài luyện này mở từ ô nào của Lộ trình (chủ sở hữu, ngày, ô)
    // Được tạo ở startPractice() và đọc lại ở submitPractice() để tích "đã xong" cho đúng ô
    private record RoadmapPractice(String owner, int day, int slot) {}

    // Constructor: Spring tự truyền các service vào (Constructor Injection)
    public PracticeController(PracticeService practice, LearnerRoadmapService roadmaps,
                              com.hottopik.service.WritingSubmissionService writingSubmissions, // writingSubmissions = bài viết Submissions
                              ExamImportService imports, // imports = imports
                              com.hottopik.service.LearnerQuotaService quotaService) { // quotaService = service hạn mức
        // Gán service luyện tập vào thuộc tính của Controller
        this.practice = practice;
        // Gán service lộ trình
        this.roadmaps = roadmaps;
        // Gán service bài viết
        this.writingSubmissions = writingSubmissions;
        // Gán service nhập đề (đọc media)
        this.imports = imports;
        // Gán service hạn mức
        this.quotaService = quotaService;
    }

    // ===== TRANG DANH MỤC LUYỆN TẬP =====
    // URL: GET /luyen-tap hoặc /practice (link "Luyện tập" trên navbar)
    // Trả về view practice/index.html, hiển thị 3 tab Nghe / Đọc / Viết, mỗi tab chia TOPIK I và TOPIK II
    @GetMapping({"/luyen-tap", "/practice"}) // ← gọi từ: templates/fragments/footer.html dòng 41, templates/fragments/navbar.html dòng 35, templates/fragments/navbar.html dòng 268, templates/learner/coins.html dòng 44 … (+11)
    public String practiceIndex(@RequestParam(value = "skill", required = false) String initialSkill, // hàm practiceIndex: luyện tập Index (trả String)
                                  @RequestParam(value = "track", required = false) String initialTrack, // initialTrack = tham số query / form (không bắt buộc)
                                  Model model, HttpSession session) { // model = dữ liệu đưa sang view; session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập từ session (null nếu là khách)
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Lấy id người dùng để thống kê lịch sử làm bài; khách thì null
        Long userId = user == null ? null : user.getId();
        // Lấy email người dùng (PracticeService dùng email để đối chiếu dữ liệu lộ trình); khách thì null
        String email = user == null ? null : user.getEmail();
        // Gọi PracticeService.allSummaries(): trả về thống kê của TẤT CẢ dạng câu (số câu có sẵn, số lần đã làm, điểm cao nhất)
        List<TypeSummary> summaries = practice.allSummaries(userId, email); // → PracticeService.allSummaries() dòng 116

        // Lọc các dạng Nghe của TOPIK I -> đổ vào tab "Nghe", cột TOPIK I
        List<TypeSummary> listeningI = summaries.stream()
                // Giữ dạng có kỹ năng LISTENING và track TOPIK_I (lấy từ QuestionTypeDef qua s.type())
                .filter(s -> s.type().skill() == Skill.LISTENING && s.type().track() == Track.TOPIK_I).toList();
        // Lọc các dạng Nghe của TOPIK II -> tab "Nghe", cột TOPIK II
        List<TypeSummary> listeningII = summaries.stream()
                // Giữ dạng LISTENING thuộc TOPIK_II
                .filter(s -> s.type().skill() == Skill.LISTENING && s.type().track() == Track.TOPIK_II).toList();

        // Lọc các dạng Đọc của TOPIK I -> tab "Đọc", cột TOPIK I
        List<TypeSummary> readingI = summaries.stream()
                // Giữ dạng READING thuộc TOPIK_I
                .filter(s -> s.type().skill() == Skill.READING && s.type().track() == Track.TOPIK_I).toList();
        // Lọc các dạng Đọc của TOPIK II -> tab "Đọc", cột TOPIK II
        List<TypeSummary> readingII = summaries.stream()
                // Giữ dạng READING thuộc TOPIK_II
                .filter(s -> s.type().skill() == Skill.READING && s.type().track() == Track.TOPIK_II).toList();

        // Lọc các dạng Viết (chỉ TOPIK II có Viết, câu 51–54) -> tab "Viết"
        List<TypeSummary> writingII = summaries.stream()
                // Giữ dạng có kỹ năng WRITING
                .filter(s -> s.type().skill() == Skill.WRITING).toList();

        // Tiêu đề tab trình duyệt, được fragments/head.html đọc ra
        model.addAttribute("pageTitle", "Luyện tập theo dạng câu · HOT TOPIK");
        // Đánh dấu mục "Luyện tập" đang sáng trên navbar (fragments/navbar.html)
        model.addAttribute("activePage", "practice");
        // Danh sách dạng Nghe TOPIK I cho practice/index.html render thẻ bài
        model.addAttribute("listeningI", listeningI);
        // Danh sách dạng Nghe TOPIK II
        model.addAttribute("listeningII", listeningII);
        // Danh sách dạng Đọc TOPIK I
        model.addAttribute("readingI", readingI);
        // Danh sách dạng Đọc TOPIK II
        model.addAttribute("readingII", readingII);
        // Danh sách dạng Viết TOPIK II
        model.addAttribute("writingII", writingII);
        // Người dùng hiện tại để template hiện badge VIP / khóa câu 53–54
        model.addAttribute("currentUser", user);
        // Gọi LearnerQuotaService.getPracticeQuota(): số lượt luyện còn lại hôm nay (hiện trên trang)
        model.addAttribute("practiceQuota", quotaService.getPracticeQuota(user)); // → LearnerQuotaService.getPracticeQuota() dòng 139
        // Tab kỹ năng cần mở sẵn khi quay lại từ 1 dạng (vd: ?skill=writing)
        model.addAttribute("initialSkill", initialSkill);
        // Cột track cần mở sẵn (vd: ?track=TOPIK_II)
        model.addAttribute("initialTrack", initialTrack);
        // Trả về template src/main/resources/templates/practice/index.html
        return "practice/index"; // → templates/practice/index.html
    }

    // ===== MÀN HÌNH CHUẨN BỊ BÀI LUYỆN =====
    // URL: GET /practice/prepare?typeCode=...&day=...&slot=...
    // Gọi từ: thẻ dạng bài ở practice/index.html, hoặc ô bài trong Lộ trình / Hôm nay (learner/today.html)
    // Trả về view practice/prepare.html: thông tin dạng, điểm cao nhất, bài làm dở, lịch sử, nút "Bắt đầu"
    @GetMapping({"/practice/prepare", "/luyen-tap/chuan-bi"}) // ← gọi từ: templates/practice/fragments.html dòng 58, templates/practice/play.html dòng 64, templates/writing/history.html dòng 42, templates/writing/index.html dòng 389
    public String preparePractice(@RequestParam("typeCode") String typeCode, // hàm preparePractice: prepare luyện tập (trả String)
                                  @RequestParam(required = false) Integer day, // day = tham số query / form (không bắt buộc)
                                  @RequestParam(required = false) Integer slot, // slot = tham số query / form (không bắt buộc)
                                  Model model, HttpSession session, RedirectAttributes flash) { // model = dữ liệu đưa sang view; session = phiên đăng nhập (session); flash = thông báo flash qua redirect
        // Tra mã dạng (vd "I-N1") trong QuestionTypeCatalog.byCode(); mã sai thì ném lỗi "Dạng câu không hợp lệ"
        QuestionTypeDef type = QuestionTypeCatalog.byCode(typeCode).orElseThrow(() -> new IllegalArgumentException("Dạng câu không hợp lệ: " + typeCode)); // → QuestionTypeCatalog.byCode() dòng 180
        // Lấy người dùng đang đăng nhập từ session
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16

        // Chặn người dùng Free luyện viết câu 53, 54: dạng Viết + số câu đầu tiên > 52 + không phải VIP
        if (type.isWriting() && !type.numbers().isEmpty() && type.numbers().get(0) > 52 && (user == null || !user.isVip())) { // → QuestionTypeDef.isWriting() dòng 46 → QuestionTypeDef.numbers() dòng 52
            // Gửi thông báo lỗi sang trang sau redirect; practice/index.html đọc biến "practiceError" để hiện cảnh báo
            flash.addFlashAttribute("practiceError", "Luyện viết câu " + type.numbers().get(0) + " là quyền lợi dành riêng cho học viên VIP. Vui lòng đăng ký gói VIP để mở khóa!"); // → QuestionTypeDef.numbers() dòng 52
            // Quay về trang Luyện tập, mở sẵn tab Viết TOPIK II (vào lại practiceIndex() ở trên)
            return "redirect:/practice?skill=writing&track=TOPIK_II"; // → PracticeController.practiceIndex() dòng 114
        }
        // Chặn người dùng Free mở bài của Lộ trình từ tuần 2 (ngày > 7)
        if (day != null && day > 7 && (user == null || !user.isVip())) {
            // Thông báo lỗi hiển thị ở trang Lộ trình
            flash.addFlashAttribute("practiceError", "Lộ trình học từ tuần thứ 2 chỉ dành cho học viên VIP. Vui lòng đăng ký gói VIP để mở khóa!");
            // Quay về trang Lộ trình (RoadmapController xử lý /lo-trinh)
            return "redirect:/lo-trinh"; // → RoadmapController.roadmap() dòng 69
        }

        // Id người dùng; nếu chưa đăng nhập dùng tạm 1L (id mặc định của luồng demo cũ)
        if (user == null) return "redirect:/login"; // chưa đăng nhập -> về trang đăng nhập (không ghi lượt làm cho tài khoản khác) → AuthController.login() dòng 75
        Long userId = user.getId();
        // Email người dùng; chưa đăng nhập thì null
        String email = user != null ? user.getEmail() : null;

        // Lấy thống kê của đúng dạng đang mở từ PracticeService.allSummaries()
        TypeSummary summary = practice.allSummaries(userId, email).stream() // → PracticeService.allSummaries() dòng 116
                // Tìm phần tử có mã dạng trùng với dạng đang mở
                .filter(s -> s.type().code().equals(type.code())).findFirst()
                // Nếu chưa có thống kê thì tạo bản rỗng: 0 câu có sẵn, 0 lần làm, chưa có điểm
                .orElse(new TypeSummary(type, 0, 0, null, null));

        // Gọi PracticeService.findPendingAttempt(): tìm lượt làm dở (completed_at IS NULL) của dạng này
        Optional<PracticeAttempt> pendingAttempt = practice.findPendingAttempt(userId, typeCode); // → PracticeService.findPendingAttempt() dòng 556
        // Gọi PracticeService.allHistoryOfType(): lấy toàn bộ lượt đã làm của dạng này để hiện bảng lịch sử
        List<PracticeAttempt> history = practice.allHistoryOfType(userId, typeCode); // → PracticeService.allHistoryOfType() dòng 573

        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Chuẩn bị bài luyện · HOT TOPIK");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "practice");
        // Định nghĩa dạng câu (tên, số câu, hướng dẫn) cho prepare.html hiển thị
        model.addAttribute("type", type);
        // Thống kê dạng (điểm cao nhất, số lần làm)
        model.addAttribute("summary", summary);
        // Dạng Viết: tiêu chí chấm của đúng câu ứng với dạng (II-V1 = câu 51 … II-V4 = câu 54)
        int writingNo = writingQuestionNo(type.code()); // → PracticeController.writingQuestionNo() dòng 823
        if (writingCriteria != null && writingNo > 0) { // dạng Viết và có service tiêu chí
            // Số câu để hiện tiêu đề khung
            model.addAttribute("writingCriteriaNo", writingNo);
            // Nhóm tiêu chí của câu (+ quy tắc chung với câu 53/54)
            model.addAttribute("writingCriteriaGroups", writingCriteria.groupsForQuestion(writingNo)); // → WritingCriterionService.groupsForQuestion() dòng 74
        }
        // Lượt làm dở (null nếu không có); prepare.html hiện banner "Làm tiếp bài dở" khi khác null
        model.addAttribute("pendingAttempt", pendingAttempt.orElse(null));
        // Lịch sử các lượt đã làm
        model.addAttribute("history", history);
        // Hạn mức luyện tập còn lại hôm nay
        model.addAttribute("practiceQuota", quotaService.getPracticeQuota(user)); // → LearnerQuotaService.getPracticeQuota() dòng 139
        // Riêng dạng Viết và đã đăng nhập: lấy thêm lịch sử bài viết của câu này
        if (type.isWriting() && user != null) { // → QuestionTypeDef.isWriting() dòng 46
            // Số câu Viết (51, 52, 53 hoặc 54) lấy từ phần tử đầu của danh sách số câu của dạng
            int questionNo = type.numbers().get(0); // → QuestionTypeDef.numbers() dòng 52
            // Gọi WritingSubmissionService.getSubmissionsByLearner(): mọi bài viết của người học
            List<com.hottopik.dto.WritingSubmissionDTO> submitted = writingSubmissions.getSubmissionsByLearner(user.getId()) // → WritingSubmissionService.getSubmissionsByLearner() dòng 79
                    .stream() // tạo stream
                    // Chỉ giữ bài đúng số câu này, không phải bản nháp, và là bài luyện (không thuộc lượt thi examAttemptId)
                    .filter(s -> s.getQuestionNo() == questionNo
                            && !"draft".equalsIgnoreCase(s.getStatus()) // tiếp biểu thức của dòng trên
                            && s.getExamAttemptId() == null) // tiếp biểu thức của dòng trên
                    .toList(); // ra danh sách
            // Gọi WritingSubmissionService.getDraft(): lấy bản nháp đang viết dở của câu này (nếu có)
            com.hottopik.dto.WritingSubmissionDTO draft = writingSubmissions.getDraft(user.getId(), questionNo); // → WritingSubmissionService.getDraft() dòng 644
            // Tạo danh sách mới có thể thêm phần tử, chép các bài đã nộp vào
            List<com.hottopik.dto.WritingSubmissionDTO> all = new java.util.ArrayList<>(submitted);
            // Có bản nháp thì chèn lên đầu danh sách để người học thấy ngay
            if (draft != null) all.add(0, draft);
            // Danh sách bài viết cho prepare.html hiển thị bảng "Lịch sử bài viết"
            model.addAttribute("writingHistory", all);
        } else { // trường hợp còn lại
            // Không phải dạng Viết hoặc chưa đăng nhập: truyền danh sách rỗng để template không lỗi
            model.addAttribute("writingHistory", List.of());
        }
        // Người dùng hiện tại
        model.addAttribute("currentUser", user);
        // Ngày của Lộ trình (null nếu mở từ trang Luyện tập); prepare.html gửi lại khi bấm "Bắt đầu"
        model.addAttribute("day", day);
        // Ô bài trong ngày của Lộ trình (null nếu không mở từ Lộ trình)
        model.addAttribute("slot", slot);
        // Trả về template src/main/resources/templates/practice/prepare.html
        return "practice/prepare"; // → templates/practice/prepare.html
    }

    // ===== BẮT ĐẦU BÀI LUYỆN (BỐC CÂU HỎI) =====
    // URL: POST /practice/start (form ở practice/prepare.html, nút "Bắt đầu làm bài")
    // Dữ liệu form: typeCode, day, slot, questionCount
    // Kết quả: tạo PracticeAttempt mới rồi chuyển tới /practice/play/{id} (hàm playPractice bên dưới)
    @PostMapping("/practice/start") // ← gọi từ: templates/practice/prepare.html dòng 128
    public String startPractice(@RequestParam("typeCode") String typeCode, // hàm startPractice: luyện tập bắt đầu (trả String)
                                @RequestParam(required = false) Integer day, // day = tham số query / form (không bắt buộc)
                                @RequestParam(required = false) Integer slot, // slot = tham số query / form (không bắt buộc)
                                @RequestParam(required = false, defaultValue = "0") int questionCount, // questionCount = tham số query / form (mặc định 0)
                                HttpSession session, RedirectAttributes flash) { // session = phiên đăng nhập (session); flash = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Id người dùng (chưa đăng nhập dùng tạm 1L)
        if (user == null) return "redirect:/login"; // chưa đăng nhập -> về trang đăng nhập (không ghi lượt làm cho tài khoản khác) → AuthController.login() dòng 75
        Long userId = user.getId();
        // Email người dùng (chưa đăng nhập dùng email mẫu)
        String email = user != null ? user.getEmail() : "learner@hottopik.com";

        // Tra định nghĩa dạng câu; mã sai thì ném lỗi
        QuestionTypeDef type = QuestionTypeCatalog.byCode(typeCode).orElseThrow(() -> new IllegalArgumentException("Dạng câu không hợp lệ: " + typeCode)); // → QuestionTypeCatalog.byCode() dòng 180

        // Chặn người dùng Free luyện viết câu 53, 54 (kiểm tra lại ở server, phòng trường hợp gọi thẳng URL)
        if (type.isWriting() && !type.numbers().isEmpty() && type.numbers().get(0) > 52 && (user == null || !user.isVip())) { // → QuestionTypeDef.isWriting() dòng 46 → QuestionTypeDef.numbers() dòng 52
            // Thông báo lỗi cho trang Luyện tập
            flash.addFlashAttribute("practiceError", "Luyện viết câu " + type.numbers().get(0) + " là quyền lợi dành riêng cho học viên VIP. Vui lòng đăng ký gói VIP để mở khóa!"); // → QuestionTypeDef.numbers() dòng 52
            // Quay về tab Viết TOPIK II
            return "redirect:/practice?skill=writing&track=TOPIK_II"; // → PracticeController.practiceIndex() dòng 114
        }

        // Chặn người dùng Free mở bài Lộ trình từ tuần 2 (ngày > 7)
        if (day != null && day > 7 && (user == null || !user.isVip())) {
            // Thông báo lỗi cho trang Lộ trình
            flash.addFlashAttribute("practiceError", "Lộ trình học từ tuần thứ 2 chỉ dành cho học viên VIP. Vui lòng đăng ký gói VIP để mở khóa!");
            // Quay về trang Lộ trình
            return "redirect:/lo-trinh"; // → RoadmapController.roadmap() dòng 69
        }

        // Gọi LearnerQuotaService.getPracticeQuota(): kiểm tra Free còn lượt luyện hôm nay không (tối đa 3 lượt/ngày)
        var practiceQuota = quotaService.getPracticeQuota(user); // → LearnerQuotaService.getPracticeQuota() dòng 139
        // Hết lượt thì không cho bắt đầu
        if (!practiceQuota.canPractice()) {
            // Lấy câu thông báo do LearnerQuotaService soạn sẵn (vd: "Bạn đã dùng hết 3 lượt...")
            flash.addFlashAttribute("practiceError", practiceQuota.message());
            // Quay lại màn hình Chuẩn bị; nếu mở từ Lộ trình thì giữ lại day/slot trên URL
            return "redirect:/practice/prepare?typeCode=" + typeCode + (day != null ? "&day=" + day + "&slot=" + slot : ""); // → PracticeController.preparePractice() dòng 180
        }

        // Kiểm tra bài mở từ Lộ trình có khớp lộ trình hiện tại không:
        // - day và slot phải cùng có hoặc cùng không có
        // - nếu có day: phải đăng nhập và LearnerRoadmapService.matchesPracticeSlot() xác nhận ô (day, slot) đúng là dạng typeCode
        if ((day == null) != (slot == null) || (day != null && (user == null || user.getEmail() == null
                || !roadmaps.matchesPracticeSlot(user.getEmail(), day, slot, typeCode)))) { // tiếp biểu thức của dòng trên → LearnerRoadmapService.matchesPracticeSlot() dòng 446
            // Báo lỗi: lộ trình đã thay đổi hoặc URL bị sửa tay
            flash.addFlashAttribute("practiceError", "Bài luyện không khớp với lộ trình hiện tại. Hãy chọn lại bài trong lộ trình.");
            // Quay lại màn hình Chuẩn bị (bỏ day/slot)
            return "redirect:/practice/prepare?typeCode=" + typeCode; // → PracticeController.preparePractice() dòng 180
        }
        // Dạng Viết không tạo PracticeAttempt, mà chuyển sang phòng Luyện viết (WritingController)
        if (type.isWriting()) { // → QuestionTypeDef.isWriting() dòng 46
            // Lấy thống kê dạng Viết này để biết ngân hàng có đề Viết nào không
            PracticeService.TypeSummary summary = practice.allSummaries(userId, email).stream() // → PracticeService.allSummaries() dòng 116
                    // Tìm đúng dạng theo mã
                    .filter(s -> s.type().code().equals(typeCode)).findFirst().orElse(null);
            // Không có đề Viết nào đang dùng (available = 0) thì báo lỗi
            if (summary == null || summary.available() == 0) {
                // Thông báo hiện ở màn hình Chuẩn bị
                flash.addFlashAttribute("practiceError", "Dạng câu này hiện chưa có bài luyện. Bạn có thể chọn dạng câu khác.");
                // Quay lại màn hình Chuẩn bị
                return "redirect:/practice/prepare?typeCode=" + typeCode; // → PracticeController.preparePractice() dòng 180
            }
            // Gọi LearnerQuotaService.consumePracticeQuota(): trừ 1 lượt luyện của tài khoản Free
            quotaService.consumePracticeQuota(user); // → LearnerQuotaService.consumePracticeQuota() dòng 169
            // Chuyển sang WritingController.writing() với số câu Viết và yêu cầu mở bài mới (không nạp nháp cũ)
            return "redirect:/writing?question=" + type.numbers().get(0) + "&newAttempt=true"; // → QuestionTypeDef.numbers() dòng 52
        }
        // Dạng trắc nghiệm Nghe/Đọc: tạo lượt luyện mới
        try {
            // Gọi PracticeService.start(): bốc bộ câu hỏi theo dạng, tạo bản ghi PracticeAttempt (INSERT dbo.practice_attempts)
            PracticeAttempt attempt = practice.start(userId, email, typeCode, questionCount); // → PracticeService.start() dòng 170
            // Tạo lượt thành công thì mới trừ 1 lượt luyện
            quotaService.consumePracticeQuota(user); // → LearnerQuotaService.consumePracticeQuota() dòng 169
            // Nếu mở từ Lộ trình: nhớ (email, day, slot) trong session theo khóa ROADMAP_PRACTICE_<attemptId>
            // submitPractice() sẽ đọc khóa này để tích "đã xong" cho ô lộ trình
            if (day != null) session.setAttribute("ROADMAP_PRACTICE_" + attempt.getId(), new RoadmapPractice(email, day, slot));
            // Chuyển tới phòng làm bài: playPractice() bên dưới
            return "redirect:/practice/play/" + attempt.getId();
        } catch (IllegalStateException e) { // nếu gặp lỗi IllegalStateException
            // PracticeService ném IllegalStateException khi không đủ câu để bốc -> hiện lỗi đó
            flash.addFlashAttribute("practiceError", e.getMessage());
            // Quay lại màn hình Chuẩn bị
            return "redirect:/practice/prepare?typeCode=" + typeCode; // → PracticeController.preparePractice() dòng 180
        }
    }

    // ===== LÀM LẠI BÀI LUYỆN (GIỮ NGUYÊN BỘ CÂU) =====
    // URL: GET /practice/retry/{attemptId} (nút "Làm lại" ở practice/result.html)
    // Tạo lượt mới từ lượt cũ của chính người học: giữ nguyên danh sách câu hỏi, không ghi đè kết quả cũ
    @GetMapping("/practice/retry/{attemptId}") // ← gọi từ: templates/practice/prepare.html dòng 262, templates/practice/result.html dòng 102
    public String retryPractice(@PathVariable Long attemptId, HttpSession session, RedirectAttributes flash) { // hàm retryPractice: luyện tập thử lại (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Id người dùng (chưa đăng nhập dùng tạm 1L)
        if (user == null) return "redirect:/login"; // chưa đăng nhập -> về trang đăng nhập (không ghi lượt làm cho tài khoản khác) → AuthController.login() dòng 75
        Long userId = user.getId();
        // Email người dùng (chưa đăng nhập dùng email mẫu)
        String email = user != null ? user.getEmail() : "learner@hottopik.com";

        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PracticeService.retry(): kiểm tra lượt cũ thuộc người học, tạo lượt mới với cùng questionIds
            PracticeAttempt newAttempt = practice.retry(userId, email, attemptId); // → PracticeService.retry() dòng 311
            // Chuyển tới phòng làm bài của lượt mới
            return "redirect:/practice/play/" + newAttempt.getId();
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lượt không tồn tại hoặc không thuộc người học -> báo lỗi
            flash.addFlashAttribute("practiceError", "Không thể làm lại bài này: " + e.getMessage());
            // Quay về trang Luyện tập
            return "redirect:/practice"; // → PracticeController.practiceIndex() dòng 114
        }
    }

    // ===== LUYỆN TIẾP DẠNG NÀY (BỐC BỘ CÂU MỚI) =====
    // URL: GET /practice/next?typeCode=... (nút "Luyện tiếp dạng này" ở practice/result.html)
    // Khác retry: gọi lại startPractice() nên bộ câu được bốc mới, không giữ bộ cũ
    @GetMapping("/practice/next") // ← gọi từ: templates/practice/result.html dòng 112
    public String nextPractice(@RequestParam("typeCode") String typeCode, HttpSession session, RedirectAttributes flash) { // hàm nextPractice: tiếp theo luyện tập (trả String)
        // Gọi startPractice() ở trên, không gắn Lộ trình (day = slot = null) và để service tự chọn số câu (0)
        return startPractice(typeCode, null, null, 0, session, flash); // → PracticeController.startPractice() dòng 283
    }

    // ===== PHÒNG LÀM BÀI LUYỆN =====
    // URL: GET /practice/play/{attemptId} (được redirect tới từ startPractice / retryPractice)
    // Nạp lượt làm của người học; lượt đã nộp thì chuyển thẳng sang trang Kết quả
    // Trả về view practice/play.html, dùng fragment chung fragments/question-player.html để hiển thị câu hỏi
    @GetMapping("/practice/play/{attemptId}") // ← gọi từ: templates/practice/prepare.html dòng 115, templates/practice/prepare.html dòng 269
    public String playPractice(@PathVariable Long attemptId, Model model, HttpSession session, RedirectAttributes flash) { // hàm playPractice: phát luyện tập (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Id người dùng (chưa đăng nhập dùng tạm 1L)
        if (user == null) return "redirect:/login"; // chưa đăng nhập -> về trang đăng nhập (không ghi lượt làm cho tài khoản khác) → AuthController.login() dòng 75
        Long userId = user.getId();

        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PracticeService.result(): nạp lượt làm (kiểm tra thuộc userId) kèm định nghĩa dạng câu
            PracticeService.ResultView result = practice.result(userId, attemptId); // → PracticeService.result() dòng 514
            // Lượt đã nộp (có completed_at) thì không cho làm tiếp, chuyển sang practiceResult()
            if (result.attempt().getCompletedAt() != null) {
                // Chuyển tới trang Kết quả
                return "redirect:/practice/result/" + attemptId;
            }
            // Gọi PracticeService.questions(): nạp các câu hỏi theo questionIds đã lưu trong lượt
            List<QuestionView> questions = practice.questions(result.attempt()); // → PracticeService.questions() dòng 465
            // Không còn câu nào (câu đã bị ẩn/xóa) thì báo lỗi
            if (questions.isEmpty()) {
                // Thông báo lỗi hiện ở trang Luyện tập
                flash.addFlashAttribute("practiceError", "Không tìm thấy câu hỏi trong bài làm này.");
                // Quay về trang Luyện tập
                return "redirect:/practice"; // → PracticeController.practiceIndex() dòng 114
            }
            // Đọc các đáp án đã lưu tạm (cột answers_json) thành Map<questionId, đáp án>, để khôi phục lựa chọn cũ
            Map<String, Integer> savedAnswers = PracticeService.readAnswers(result.attempt().getAnswersJson()); // → PracticeService.readAnswers() dòng 671
            // Số câu trong 1 khối dùng chung (vd dạng 2 câu chung 1 đoạn văn = 2); dạng đơn = 1
            int blockSize = result.type().blocks().isEmpty() ? 1 : result.type().blocks().get(0).size();
            // Danh sách câu đã chuyển sang định dạng chung QuestionPlayerItem cho fragment question-player
            List<com.hottopik.dto.QuestionPlayerItem> playerQuestions = new ArrayList<>();
            // Dạng câu đơn (không dùng chung ngữ liệu): mỗi câu thành 1 item độc lập
            if (!result.type().isGrouped() || blockSize <= 1) {
                // Duyệt từng câu hỏi
                for (QuestionView q : questions) {
                    // Đáp án đã chọn trước đó của câu này (tra theo id câu), có thể null
                    Integer sel = savedAnswers.get(q.id().toString());
                    // Gọi QuestionPlayerItem.practice(): đóng gói câu + kỹ năng + hướng dẫn tiếng Hàn + attemptId + đáp án đã chọn
                    playerQuestions.add(com.hottopik.dto.QuestionPlayerItem.practice(
                            q, result.type().skill(), result.type().learnerInstructionKo(), attemptId, // gọi result.type()
                            // Đáp án đã chọn chuyển thành chuỗi; null nếu chưa chọn; groupKey = null vì câu đơn
                            sel != null ? String.valueOf(sel) : null, null));
                }
            } else { // trường hợp còn lại
                // Dạng câu dùng chung: duyệt theo từng khối blockSize câu
                for (int i = 0; i < questions.size(); i += blockSize) {
                    // Vị trí kết thúc khối (không vượt quá tổng số câu)
                    int toIndex = Math.min(i + blockSize, questions.size());
                    // Các câu thuộc khối hiện tại
                    List<QuestionView> blockSlice = questions.subList(i, toIndex);
                    // Đoạn văn dùng chung: lấy đoạn văn đầu tiên không rỗng trong khối
                    String sharedPassage = blockSlice.stream().map(QuestionView::passage).filter(p -> p != null && !p.isBlank()).findFirst().orElse(null);
                    // File nghe dùng chung: lấy audio đầu tiên không rỗng trong khối
                    String sharedAudio = blockSlice.stream().map(QuestionView::audio).filter(a -> a != null && !a.isBlank()).findFirst().orElse(null);
                    // Ảnh dùng chung: lấy ảnh đầu tiên không rỗng trong khối
                    String sharedImage = blockSlice.stream().map(QuestionView::image).filter(img -> img != null && !img.isBlank()).findFirst().orElse(null);
                    // Khóa nhóm để giao diện biết các câu này cùng 1 khối (vd "grp_block_0")
                    String blockGroupKey = "grp_block_" + (i / blockSize);

                    // Duyệt từng câu trong khối
                    for (QuestionView q : blockSlice) {
                        // Đáp án đã chọn trước đó của câu này
                        Integer sel = savedAnswers.get(q.id().toString());
                        // Tạo bản sao câu hỏi, câu nào thiếu đoạn văn/audio/ảnh thì lấy bản dùng chung của khối
                        // (để mỗi câu trong nhóm đều hiển thị đủ ngữ liệu, học viên không phải cuộn lên)
                        QuestionView enriched = new QuestionView(q.id(), q.no(), q.prompt(), q.options(), q.answer(),
                                // Đoạn văn: dùng của câu nếu có, không thì dùng đoạn văn chung
                                q.explanation(), (q.passage() != null && !q.passage().isBlank()) ? q.passage() : sharedPassage,
                                // Lời thoại giữ nguyên; audio: dùng của câu nếu có, không thì audio chung
                                q.script(), (q.audio() != null && !q.audio().isBlank()) ? q.audio() : sharedAudio,
                                // Ảnh: dùng của câu nếu có, không thì ảnh chung; giữ nguyên mediaBase và số câu gốc
                                (q.image() != null && !q.image().isBlank()) ? q.image() : sharedImage, q.mediaBase(), q.originalNo());
                        // Đóng gói câu đã bổ sung ngữ liệu thành QuestionPlayerItem, gắn khóa nhóm blockGroupKey
                        playerQuestions.add(com.hottopik.dto.QuestionPlayerItem.practice(
                                enriched, result.type().skill(), result.type().learnerInstructionKo(), attemptId, // gọi result.type()
                                // Đáp án đã chọn (chuỗi) và khóa nhóm
                                sel != null ? String.valueOf(sel) : null, blockGroupKey));
                    }
                }
            }

            // Lượt làm (id, thời điểm bắt đầu...) cho play.html
            model.addAttribute("attempt", result.attempt());
            // Định nghĩa dạng câu (tên dạng, kỹ năng)
            model.addAttribute("type", result.type());
            // Danh sách câu gốc (dùng cho phiếu câu hỏi/đếm số câu)
            model.addAttribute("questions", questions);
            // JSON các câu đã bấm "Kiểm tra" (đáp án bị khóa), JS question-player.js dùng để tô màu lại khi tải trang
            model.addAttribute("checkedAnswersJson", result.attempt().getCheckedAnswersJson());
            // JSON các câu đã gắn cờ "Chưa chắc"; null thì dùng mảng rỗng
            model.addAttribute("flagsJson", result.attempt().getFlagsJson() != null ? result.attempt().getFlagsJson() : "[]");
            // Số giây đã làm (để đồng hồ chạy tiếp từ mốc cũ); null thì 0
            model.addAttribute("elapsedSeconds", result.attempt().getElapsedSeconds() != null ? result.attempt().getElapsedSeconds() : 0);
            // Danh sách câu đã đóng gói cho fragment fragments/question-player.html
            model.addAttribute("playerQuestions", playerQuestions);
            // Tiêu đề tab trình duyệt có tên dạng
            model.addAttribute("pageTitle", "Làm bài luyện: " + result.type().name() + " · HOT TOPIK");
            // Mục navbar đang sáng
            model.addAttribute("activePage", "practice");
            // Người dùng hiện tại
            model.addAttribute("currentUser", user);
            // Trả về template src/main/resources/templates/practice/play.html
            return "practice/play"; // → templates/practice/play.html
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lượt không tồn tại hoặc không thuộc người học -> báo lỗi
            flash.addFlashAttribute("practiceError", "Không tìm thấy lượt làm bài: " + e.getMessage());
            // Quay về trang Luyện tập
            return "redirect:/practice"; // → PracticeController.practiceIndex() dòng 114
        }
    }

    // ===== LƯU TẠM BÀI ĐANG LÀM (AUTOSAVE, AJAX) =====
    // URL: POST /practice/save/{attemptId} (JS trong practice/play.html gọi định kỳ và khi rời trang)
    // Trả về JSON: {status: "saved" | "discarded" | "not_found" | "unauthenticated"}
    @PostMapping("/practice/save/{attemptId}") // ← gọi từ: templates/practice/play.html dòng 62
    // Trả dữ liệu JSON thay vì tên view
    @ResponseBody
    public org.springframework.http.ResponseEntity<?> savePractice( // hàm savePractice: lưu luyện tập (trả org.springframework.http.Resp…)
            @PathVariable Long attemptId, // attemptId = lấy từ đường dẫn URL
            @RequestParam(required = false, defaultValue = "false") boolean pause, // pause = tham số query / form (mặc định false)
            @RequestParam MultiValueMap<String, String> form, // form = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập (session hết hạn) thì không lưu
        if (user == null) {
            // Trả HTTP 401 kèm JSON {status: "unauthenticated"}
            return org.springframework.http.ResponseEntity.status(401).body(Map.of("status", "unauthenticated"));
        }
        // Id người dùng để PracticeService kiểm tra quyền sở hữu lượt làm
        Long userId = user.getId();

        // Gom các field form dạng "answer_<questionId>" thành Map<questionId, đáp án>
        Map<String, String> answers = form.entrySet().stream()
                // Chỉ lấy field bắt đầu bằng "answer_" và có giá trị
                .filter(e -> e.getKey().startsWith("answer_") && !e.getValue().isEmpty())
                .collect(Collectors.toMap( // gom kết quả
                        // Key: cắt bỏ tiền tố "answer_" để còn id câu hỏi
                        e -> e.getKey().substring("answer_".length()),
                        // Value: giá trị không rỗng đầu tiên (đáp án 1–4), không có thì chuỗi rỗng
                        e -> e.getValue().stream().filter(v -> v != null && !v.isBlank()).findFirst().orElse("")
                ));
        // Gom các field "flag_<questionId>" = "1" thành danh sách id câu đang gắn cờ "Chưa chắc"
        List<String> flags = form.entrySet().stream()
                // Chỉ lấy field bắt đầu bằng "flag_" có giá trị "1"
                .filter(e -> e.getKey().startsWith("flag_") && !e.getValue().isEmpty() && "1".equals(e.getValue().get(0)))
                // Cắt bỏ tiền tố "flag_" để còn id câu hỏi
                .map(e -> e.getKey().substring("flag_".length()))
                .toList(); // ra danh sách
        // Số giây đã làm bài, mặc định 0
        int elapsedSeconds = 0;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Form có gửi elapsedSeconds thì đọc ra
            if (form.containsKey("elapsedSeconds")) {
                // Chuyển chuỗi thành số nguyên
                elapsedSeconds = Integer.parseInt(form.getFirst("elapsedSeconds"));
            }
        // Giá trị không phải số thì bỏ qua, giữ 0
        } catch (Exception ignored) {}

        // Có phải lần lưu khi tạm dừng không: lấy từ tham số URL ?pause=true hoặc field form "pause"
        boolean isPause = pause || "true".equalsIgnoreCase(form.getFirst("pause"));
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PracticeService.save(): UPDATE answers_json, flags_json, elapsed_seconds của lượt
            PracticeAttempt saved = practice.save(userId, attemptId, answers, flags, elapsedSeconds, isPause); // → PracticeService.save() dòng 350
            // Service trả null khi lượt chưa có hoạt động gì và đã bị dọn bỏ
            if (saved == null) {
                // Báo JS biết lượt đã bị hủy
                return org.springframework.http.ResponseEntity.ok(Map.of("status", "discarded"));
            }
            // Lưu thành công: trả trạng thái và số giây đã lưu
            return org.springframework.http.ResponseEntity.ok(Map.of("status", "saved", "elapsedSeconds", elapsedSeconds));
        } catch (IllegalArgumentException ex) { // nếu gặp lỗi IllegalArgumentException
            // Lượt không tồn tại / không thuộc người học: trả HTTP 422 kèm thông báo
            return org.springframework.http.ResponseEntity.status(422).body(Map.of("status", "not_found", "message", ex.getMessage()));
        }
    }

    // ===== TẠM DỪNG / LƯU VÀ THOÁT =====
    // URL: POST /practice/pause/{attemptId} (nút "Lưu và thoát" trên header của practice/play.html)
    // Lưu đáp án đang chọn dở + số giây, rồi quay về màn hình Chuẩn bị (hiện banner "Làm tiếp bài dở")
    @PostMapping("/practice/pause/{attemptId}")
    public String pausePractice( // hàm pausePractice: pause luyện tập (trả String)
            @PathVariable Long attemptId, // attemptId = lấy từ đường dẫn URL
            @RequestParam MultiValueMap<String, String> form, // form = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Id người dùng (chưa đăng nhập dùng tạm 1L)
        if (user == null) return "redirect:/login"; // chưa đăng nhập -> về trang đăng nhập (không ghi lượt làm cho tài khoản khác) → AuthController.login() dòng 75
        Long userId = user.getId();

        // Gom các field "answer_<questionId>" thành Map<questionId, đáp án> (giống savePractice)
        Map<String, String> answers = form.entrySet().stream()
                // Chỉ lấy field "answer_*" có giá trị
                .filter(e -> e.getKey().startsWith("answer_") && !e.getValue().isEmpty())
                .collect(Collectors.toMap( // gom kết quả
                        // Key: id câu hỏi (bỏ tiền tố "answer_")
                        e -> e.getKey().substring("answer_".length()),
                        // Value: đáp án không rỗng đầu tiên
                        e -> e.getValue().stream().filter(v -> v != null && !v.isBlank()).findFirst().orElse("")
                ));
        // Gom các câu đang gắn cờ "Chưa chắc" (field "flag_<id>" = "1")
        List<String> flags = form.entrySet().stream()
                // Chỉ lấy field "flag_*" có giá trị "1"
                .filter(e -> e.getKey().startsWith("flag_") && !e.getValue().isEmpty() && "1".equals(e.getValue().get(0)))
                // Id câu hỏi (bỏ tiền tố "flag_")
                .map(e -> e.getKey().substring("flag_".length()))
                .toList(); // ra danh sách
        // Số giây đã làm, mặc định 0
        int elapsedSeconds = 0;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Có field elapsedSeconds thì đọc ra
            if (form.containsKey("elapsedSeconds")) {
                // Chuyển chuỗi thành số
                elapsedSeconds = Integer.parseInt(form.getFirst("elapsedSeconds"));
            }
        // Không phải số thì giữ 0
        } catch (Exception ignored) {}

        // Gọi PracticeService.findAttempt(): lấy lượt làm của người học để biết mã dạng câu
        PracticeAttempt existing = practice.findAttempt(userId, attemptId).orElse(null); // → PracticeService.findAttempt() dòng 547
        // Mã dạng dùng để quay lại đúng màn hình Chuẩn bị; không tìm thấy thì chuỗi rỗng
        String typeCode = existing != null ? existing.getTypeCode() : "";

        // Gọi PracticeService.save() với pause = true: lưu answers_json, flags_json, elapsed_seconds
        practice.save(userId, attemptId, answers, flags, elapsedSeconds, true); // → PracticeService.save() dòng 350
        // Quay về preparePractice() của dạng này
        return "redirect:/practice/prepare?typeCode=" + typeCode; // → PracticeController.preparePractice() dòng 180
    }

    // ===== NỘP BÀI LUYỆN & TÍCH Ô LỘ TRÌNH =====
    // URL: POST /practice/submit/{attemptId} (nút "Nộp bài" ở practice/play.html)
    // Dữ liệu form: các cặp answer_<questionId> và elapsedSeconds
    // Kết quả: chấm điểm (PracticeService.submit), tích ô Lộ trình nếu có, rồi chuyển sang /practice/result/{id}
    @PostMapping("/practice/submit/{attemptId}") // ← gọi từ: templates/practice/play.html dòng 45
    public String submitPractice(@PathVariable Long attemptId, @RequestParam MultiValueMap<String, String> form, // hàm submitPractice: gửi luyện tập (trả String)
                                 HttpSession session, RedirectAttributes flash) { // session = phiên đăng nhập (session); flash = thông báo flash qua redirect
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Id người dùng (chưa đăng nhập dùng tạm 1L)
        if (user == null) return "redirect:/login"; // chưa đăng nhập -> về trang đăng nhập (không ghi lượt làm cho tài khoản khác) → AuthController.login() dòng 75
        Long userId = user.getId();

        // Gom các field "answer_<questionId>" thành Map<questionId, đáp án>
        Map<String, String> answers = form.entrySet().stream()
                // Chỉ lấy field "answer_*" có giá trị
                .filter(e -> e.getKey().startsWith("answer_") && !e.getValue().isEmpty())
                .collect(Collectors.toMap( // gom kết quả
                        // Key: id câu hỏi
                        e -> e.getKey().substring("answer_".length()),
                        // Value: đáp án không rỗng đầu tiên
                        e -> e.getValue().stream().filter(v -> v != null && !v.isBlank()).findFirst().orElse("")
                ));
        // Số giây làm bài, mặc định 0
        int elapsedSeconds = 0;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Có field elapsedSeconds thì đọc ra
            if (form.containsKey("elapsedSeconds")) {
                // Chuyển chuỗi thành số
                elapsedSeconds = Integer.parseInt(form.getFirst("elapsedSeconds"));
            }
        // Không phải số thì giữ 0
        } catch (Exception ignored) {}

        // Khóa session do startPractice() tạo khi bài mở từ Lộ trình
        String key = "ROADMAP_PRACTICE_" + attemptId;
        // Đọc thông tin Lộ trình gắn với lượt này; chỉ nhận nếu đúng là của người đang đăng nhập (so email)
        RoadmapPractice linked = (session.getAttribute(key) instanceof RoadmapPractice rp && user != null
                && rp.owner().equals(user.getEmail())) ? rp : null; // tiếp biểu thức của dòng trên
        // Gọi PracticeService.submit(): chấm điểm, ghi completed_at, cộng Xu (tham số cuối: có thuộc Lộ trình không)
        PracticeAttempt attempt = practice.submit(userId, attemptId, answers, elapsedSeconds, linked != null); // → PracticeService.submit() dòng 416
        // Có CoinService và đã đăng nhập thì cập nhật số dư Xu trong session (navbar hiển thị số Xu mới)
        if (coinService != null && user != null) {
            // Gọi CoinService.syncSessionBalance(): đọc lại số dư từ DB và ghi vào session
            coinService.syncSessionBalance(session); // → CoinService.syncSessionBalance() dòng 395
        }
        // Bài mở từ Lộ trình: tích ô bài đã xong
        if (linked != null) {
            try { // bắt lỗi cho khối lệnh bên dưới
                // Kiểm tra lại ô (day, slot) vẫn là đúng dạng câu của lượt vừa nộp (lộ trình có thể đã đổi)
                if (roadmaps.matchesPracticeSlot(linked.owner(), linked.day(), linked.slot(), attempt.getTypeCode())) { // → LearnerRoadmapService.matchesPracticeSlot() dòng 446
                    // Gọi LearnerRoadmapService.setDone(): thêm "day:slot" vào done_keys của dbo.study_plans
                    roadmaps.setDone(linked.owner(), linked.day(), linked.slot(), true); // → LearnerRoadmapService.setDone() dòng 519
                    // Báo trang kết quả hiện nút/nhãn "Quay về lộ trình"
                    flash.addFlashAttribute("roadmapLinked", true);
                }
            } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
                // Lộ trình đã thay đổi nên không tích được ô; bài làm vẫn đã lưu
                flash.addFlashAttribute("practiceError", "Bài làm đã được lưu nhưng lộ trình đã thay đổi. Hãy kiểm tra lại lộ trình.");
            }
            // Xóa khóa khỏi session để không tích trùng lần sau
            session.removeAttribute(key);
        }
        // Chuyển tới trang Kết quả: practiceResult()
        return "redirect:/practice/result/" + attemptId;
    }

    // ===== KIỂM TRA ĐÁP ÁN TỨC THÌ (AJAX) =====
    // URL: POST /practice/check/{attemptId}/{questionId}?selected=1..4
    // Gọi từ: nút "Kiểm tra" trên từng câu, JS src/main/resources/static/js/question-player.js gửi request
    // Trả về JSON QuestionFeedback (đáp án đúng, đúng/sai, giải thích, lời thoại); JS tô màu và mở giải thích
    @PostMapping("/practice/check/{attemptId}/{questionId}")
    // Trả JSON thay vì tên view
    @ResponseBody
    public com.hottopik.dto.QuestionFeedback check(@PathVariable Long attemptId, @PathVariable Long questionId, // hàm check: kiểm tra (trả com.hottopik.dto.QuestionFeed…)
                                                   @RequestParam int selected, HttpSession session) { // selected = tham số query / form
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Gọi PracticeService.check(): khóa lượt làm (chống mở 2 tab), khóa vĩnh viễn lựa chọn đầu tiên
        // vào checked_answers_json, so với answer_index của câu và trả về QuestionFeedback
        return practice.check(user == null ? null : user.getId(), attemptId, questionId, selected); // → PracticeService.check() dòng 485
    }

    // ===== TRANG KẾT QUẢ LUYỆN TẬP =====
    // URL: GET /practice/result/{attemptId} (sau khi nộp bài, hoặc bấm từ bảng lịch sử ở prepare.html)
    // Trả về view practice/result.html: điểm, đúng/sai, danh sách câu cần xem lại, nút Làm lại / Luyện tiếp
    @GetMapping("/practice/result/{attemptId}") // ← gọi từ: templates/practice/prepare.html dòng 257, templates/practice/result.html dòng 369
    public String practiceResult(@PathVariable Long attemptId, Model model, HttpSession session, RedirectAttributes flash) { // hàm practiceResult: luyện tập kết quả (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Id người dùng (chưa đăng nhập dùng tạm 1L)
        if (user == null) return "redirect:/login"; // chưa đăng nhập -> về trang đăng nhập (không ghi lượt làm cho tài khoản khác) → AuthController.login() dòng 75
        Long userId = user.getId();

        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi PracticeService.result(): nạp lượt làm, tính số câu đúng, tỉ lệ, phân loại câu đúng / cần xem lại
            PracticeService.ResultView result = practice.result(userId, attemptId); // → PracticeService.result() dòng 514
            // Lượt chưa nộp thì quay lại phòng làm bài
            if (result.attempt().getCompletedAt() == null) {
                // Chuyển tới playPractice()
                return "redirect:/practice/play/" + attemptId;
            }
            // Toàn bộ dữ liệu kết quả cho practice/result.html
            model.addAttribute("result", result);
            // Đọc JSON các câu được cộng điểm bù (do sửa lỗi câu hỏi) bằng CheckedAnswers.read(), để đánh dấu trên trang
            model.addAttribute("creditedAnswers",com.hottopik.service.exam.CheckedAnswers.read(result.attempt().getCreditedAnswersJson()));
            // Tiêu đề tab trình duyệt có tên dạng
            model.addAttribute("pageTitle", "Kết quả luyện tập: " + result.type().name() + " · HOT TOPIK");
            // Mục navbar đang sáng
            model.addAttribute("activePage", "practice");
            // Người dùng hiện tại
            model.addAttribute("currentUser", user);
            // Trả về template src/main/resources/templates/practice/result.html
            return "practice/result"; // → templates/practice/result.html
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lượt không tồn tại / không thuộc người học -> báo lỗi
            flash.addFlashAttribute("practiceError", "Không tìm thấy kết quả lượt làm bài.");
            // Quay về trang Luyện tập
            return "redirect:/practice"; // → PracticeController.practiceIndex() dòng 114
        }
    }

    // ===== ĐƯỜNG TẮT LUYỆN VIẾT THEO SỐ CÂU =====
    // URL: GET /luyen-tap/viet/{cau} hoặc /practice/writing/{cau}
    // Chuyển thẳng sang phòng Luyện viết của WritingController với câu tương ứng
    @GetMapping({"/luyen-tap/viet/{cau}", "/practice/writing/{cau}"})
    public String practiceWriting(@PathVariable("cau") int cau) { // hàm practiceWriting: bài viết luyện tập (trả String)
        // Chuyển tới WritingController.writing() với ?question=<số câu>
        return "redirect:/writing?question=" + cau; // → WritingController.writing() dòng 79
    }

    // ===== TRANG MINI TEST (TĨNH) =====
    // URL: GET /practice/mini-test?skill=reading|listening
    // Trả về view practice/mini-test.html
    @GetMapping("/practice/mini-test")
    public String miniTest(@RequestParam(value = "skill", defaultValue = "reading") String skill, Model model) { // hàm miniTest: mini đề (trả String)
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Mini Test TOPIK");
        // Mục navbar đang sáng là "Thi thử"
        model.addAttribute("activePage", "exam");
        // Kỹ năng được chọn (mặc định reading)
        model.addAttribute("skill", skill);
        // Trả về template src/main/resources/templates/practice/mini-test.html
        return "practice/mini-test"; // → templates/practice/mini-test.html
    }

    // ===== PHỤC VỤ FILE MEDIA (AUDIO / ẢNH) CHO PHÒNG LUYỆN =====
    // URL: GET /practice/media/{sourceId}/{filename}
    // Gọi từ: thẻ <audio>/<img> trong phòng luyện; đường dẫn này do PracticeService tạo (mediaBase = "/practice/media/<sourceId>/")
    // Ghi thẳng nội dung file vào response (không trả view)
    @GetMapping({"/practice/media/{sourceId}/{filename:.+}", "/practice/media/{sourceId}/**"})
    public void media(@PathVariable Long sourceId, // hàm media: media
                      @PathVariable(required = false) String filename, // filename = lấy từ đường dẫn URL (không bắt buộc)
                      @RequestHeader(value = "Range", required = false) String range, // range = đọc từ header HTTP (không bắt buộc)
                      jakarta.servlet.http.HttpServletRequest request, // request = request HTTP
                      HttpServletResponse response) throws IOException { // response = response HTTP
        // Tên file có dấu "/" (khớp mẫu "/**") thì Spring không gán vào filename -> tự cắt từ URL
        if (filename == null || filename.isBlank()) {
            // Lấy đường dẫn đầy đủ của request
            String uri = request.getRequestURI();
            // Phần tiền tố trước tên file
            String prefix = "/practice/media/" + sourceId + "/";
            // Vị trí tiền tố trong URL
            int idx = uri.indexOf(prefix);
            // Tìm thấy thì phần còn lại sau tiền tố chính là tên file
            if (idx >= 0) filename = uri.substring(idx + prefix.length());
        }
        // Gọi ExamImportService.findMedia(): tìm bản ghi dbo.media_assets theo nguồn đề + tên file (có thử giải mã URL)
        Optional<MediaAsset> asset = imports.findMedia(sourceId, filename); // → ExamImportService.findMedia() dòng 3662
        // Không có bản ghi thì trả HTTP 404
        if (asset.isEmpty()) { response.sendError(HttpServletResponse.SC_NOT_FOUND); return; }
        // Gọi ExamImportService.mediaPath(): đổi bản ghi thành đường dẫn file thật trên đĩa (data/storage/sources/<id>/media/...)
        Path path = imports.mediaPath(asset.get()); // → ExamImportService.mediaPath() dòng 3715
        // File không còn trên đĩa thì trả HTTP 404
        if (!Files.exists(path)) { response.sendError(HttpServletResponse.SC_NOT_FOUND); return; }
        // Gọi MediaResponses.play(): ghi file ra response với Content-Type đúng và hỗ trợ Range (tua audio)
        MediaResponses.play(path, filename, asset.get().getKind(), range, response); // → MediaResponses.play() dòng 41
    }

    // Hàm phụ: mã dạng Viết -> số câu TOPIK II (II-V1 = 51, II-V2 = 52, II-V3 = 53, II-V4 = 54); dạng khác trả 0
    // [Luồng] Gọi từ: PracticeController.preparePractice() dòng 231
    private static int writingQuestionNo(String typeCode) {
        if (typeCode == null) return 0; // không có mã dạng
        return switch (typeCode) { // theo mã dạng
            case "II-V1" -> 51; // câu 51
            case "II-V2" -> 52; // câu 52
            case "II-V3" -> 53; // câu 53
            case "II-V4" -> 54; // câu 54
            default -> 0; // không phải dạng Viết
        };
    }
}
