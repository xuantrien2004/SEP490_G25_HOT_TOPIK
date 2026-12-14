// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO chủ đề từ vựng (tên chủ đề, cấp độ, số từ)
import com.hottopik.dto.TopicDTO;
// DTO từ vựng; có hàm tĩnh formatTopikName() đổi số cấp thành tên "TOPIK 1"...
import com.hottopik.dto.VocabularyDTO;
// Entity mẫu ngữ pháp (bảng dbo.grammars)
import com.hottopik.entity.Grammar;
// Entity nhóm ngữ pháp (bảng dbo.grammar_groups)
import com.hottopik.entity.GrammarGroup;
// Service ngữ pháp
import com.hottopik.service.GrammarService;
// Service nhóm ngữ pháp
import com.hottopik.service.GrammarGroupService;
// Service Hán Việt (gốc Hán tự + từ liên quan)
import com.hottopik.service.HanjaService;
// Service từ vựng (chủ đề, danh sách từ cho học viên)
import com.hottopik.service.VocabularyService;
// Service đẩy sự kiện thời gian thực (SSE) khi Content Manager sửa kho từ vựng
import com.hottopik.service.VocabularySyncService;
// Service Sổ ngữ pháp đã lưu (⭐)
import com.hottopik.service.SavedGrammarService;
// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Lấy biến trên đường dẫn
import org.springframework.web.bind.annotation.PathVariable;
// Ánh xạ request POST
import org.springframework.web.bind.annotation.PostMapping;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Kiểu nội dung
import org.springframework.http.MediaType;
// Response có mã HTTP + header + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// Ánh xạ request GET
import org.springframework.web.bind.annotation.GetMapping;
// Lấy tham số query
import org.springframework.web.bind.annotation.RequestParam;
// Trả dữ liệu thô (JSON/byte) thay vì tên view
import org.springframework.web.bind.annotation.ResponseBody;
// Kênh Server-Sent Events (server đẩy sự kiện xuống trình duyệt)
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// Request servlet (đọc URL)
import jakarta.servlet.http.HttpServletRequest;
// Response servlet (đặt header chống cache)
import jakarta.servlet.http.HttpServletResponse;
// Địa chỉ URL (gọi dịch vụ TTS)
import java.net.URI;
// Mã hóa chuỗi để đặt vào URL
import java.net.URLEncoder;
// HTTP client của Java (gọi dịch vụ phát âm)
import java.net.http.HttpClient;
// Request gửi đi
import java.net.http.HttpRequest;
// Response nhận về
import java.net.http.HttpResponse;
// Bảng mã UTF-8
import java.nio.charset.StandardCharsets;
// Khoảng thời gian (timeout)
import java.time.Duration;
// Kiểu danh sách
import java.util.List;
// Đơn vị thời gian (ngày) cho header cache
import java.util.concurrent.TimeUnit;
// Header Cache-Control
import org.springframework.http.CacheControl;

// Controller phần Lý thuyết của học viên: Từ vựng, Flashcard, Quiz, Sổ từ chưa thuộc, Hán Việt,
// Ngữ pháp (chi tiết, theo nhóm, Sổ ngữ pháp đã lưu), các API JSON, phát âm TTS và kênh đồng bộ SSE
@Controller
public class TheoryController { // khai báo class TheoryController

    // Service Hán Việt
    private final HanjaService hanjaService;
    // Service từ vựng
    private final VocabularyService vocabularyService;
    // Service đồng bộ SSE
    private final VocabularySyncService syncService;
    // Service ngữ pháp
    private final GrammarService grammarService;
    // Service nhóm ngữ pháp
    private final GrammarGroupService grammarGroupService;
    // Service Sổ ngữ pháp
    private final SavedGrammarService savedGrammarService;

    // Constructor: Spring truyền các service vào
    // [Luồng] Constructor: Spring tự tạo bean TheoryController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired
    public TheoryController(HanjaService hanjaService, VocabularyService vocabularyService, GrammarService grammarService, // constructor TheoryController
                            GrammarGroupService grammarGroupService, VocabularySyncService syncService, // grammarGroupService = service ngữ pháp nhóm; syncService = service đồng bộ
                            SavedGrammarService savedGrammarService) { // savedGrammarService = service saved ngữ pháp
        // Gán service Hán Việt
        this.hanjaService = hanjaService;
        // Gán service từ vựng
        this.vocabularyService = vocabularyService;
        // Gán service đồng bộ
        this.syncService = syncService;
        // Gán service ngữ pháp
        this.grammarService = grammarService;
        // Gán service nhóm ngữ pháp
        this.grammarGroupService = grammarGroupService;
        // Gán service Sổ ngữ pháp
        this.savedGrammarService = savedGrammarService;
    }

    // Hàm phụ: id người dùng đang đăng nhập; khách thì null
    // [Luồng] Gọi từ: TheoryController.theory() dòng 152, TheoryController.grammarDetail() dòng 383, TheoryController.grammarListByGroup() dòng 427, TheoryController.savedGrammars() dòng 468, TheoryController.toggleSavedGrammar() dòng 491
    private static Long currentUserId(HttpSession session) {
        // Người dùng từ session
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Trả id hoặc null
        return user != null ? user.getId() : null;
    }

    // Hàm phụ: đặt header cấm trình duyệt cache trang (để Content Manager sửa từ vựng thì học viên tải lại thấy ngay)
    // [Luồng] Gọi từ: TheoryController.theory() dòng 150, TheoryController.vocabulary() dòng 194, TheoryController.flashcard() dòng 244, TheoryController.quiz() dòng 290, TheoryController.unlearnedWords() dòng 334, TheoryController.savedGrammars() dòng 472
    private void setNoCacheHeaders(HttpServletResponse response) {
        // Có response mới đặt header
        if (response != null) {
            // Không cache, không lưu, luôn hỏi lại server
            response.setHeader("Cache-Control", "no-cache, no-store, must-revalidate");
            // Header cũ cho HTTP/1.0
            response.setHeader("Pragma", "no-cache");
            // Hết hạn ngay
            response.setDateHeader("Expires", 0);
        }
    }

    // ===== TRANG LÝ THUYẾT (TAB TỪ VỰNG / NGỮ PHÁP) =====
    // URL: GET /ly-thuyet?tab=vocab|grammar&level=1..6 (menu "Lý thuyết"), /ly-thuyet/ngu-phap mở sẵn tab Ngữ pháp
    // Trả về view theory/index.html: danh sách chủ đề từ vựng hoặc nhóm ngữ pháp theo cấp
    @GetMapping({"/ly-thuyet", "/theory", "/ly-thuyet/ngu-phap"}) // ← gọi từ: templates/fragments/footer.html dòng 45, templates/fragments/navbar.html dòng 52, templates/fragments/navbar.html dòng 280, templates/theory/grammar-list.html dòng 35 … (+13)
    public String theory(@RequestParam(value = "tab", required = false) String tab, // hàm theory: theory (trả String)
                         @RequestParam(value = "level", defaultValue = "1") Short level, // level = tham số query / form (mặc định 1)
                         HttpServletRequest request, // request = request HTTP
                         HttpServletResponse response, // response = response HTTP
                         HttpSession session, // session = phiên đăng nhập (session)
                         Model model) { // model = dữ liệu đưa sang view
        // Cấm cache trang
        setNoCacheHeaders(response); // → TheoryController.setNoCacheHeaders() dòng 127
        // Gọi SavedGrammarService.getSavedGrammars(): đếm số ngữ pháp đã lưu (hiện trên nút "Sổ ngữ pháp")
        model.addAttribute("savedGrammarCount", savedGrammarService.getSavedGrammars(currentUserId(session)).size()); // → SavedGrammarService.getSavedGrammars() dòng 77 → TheoryController.currentUserId() dòng 118
        // Không truyền tab nhưng URL là /ly-thuyet/ngu-phap -> mở tab Ngữ pháp
        if (tab == null && request != null && request.getRequestURI() != null && request.getRequestURI().endsWith("/ngu-phap")) {
            tab = "grammar"; // cập nhật tab
        }
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Lý thuyết · Từ vựng, Ngữ pháp, Hán Việt");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "theory");
        // Tab đang mở; mặc định "vocab"
        model.addAttribute("currentTab", tab != null ? tab : "vocab");
        // Cấp đang chọn
        model.addAttribute("selectedLevel", level);
        // Nạp toàn bộ chủ đề từ vựng đang ACTIVE gom theo 6 cấp TOPIK để render cây/tab chọn chủ đề.
        // Gọi VocabularyService.getAllTopicsGroupedByLevel(): chủ đề từ vựng gom theo cấp
        model.addAttribute("topicsByLevel", vocabularyService.getAllTopicsGroupedByLevel()); // → VocabularyService.getAllTopicsGroupedByLevel() dòng 1672
        // Đang ở tab Ngữ pháp
        if ("grammar".equals(tab != null ? tab : "vocab")) {
            // Gọi GrammarGroupService.getActiveGroupsByLevel(): các nhóm ngữ pháp đang hiển thị của cấp level
            var groups = grammarGroupService.getActiveGroupsByLevel(level); // → GrammarGroupService.getActiveGroupsByLevel() dòng 72
            // Danh sách nhóm ngữ pháp
            model.addAttribute("grammarGroups", groups);
            // Dòng tiêu đề, vd "TOPIK 1 · 12 nhóm ngữ pháp"
            model.addAttribute("categoryTitle", VocabularyDTO.formatTopikName(Integer.valueOf(level)) + " · " + groups.size() + " nhóm ngữ pháp"); // → VocabularyDTO.formatTopikName() dòng 52
        } else { // trường hợp còn lại
            // Lấy danh sách chủ đề từ vựng đang bật của cấp TOPIK đang chọn để hiển thị số lượng chủ đề.
            // Tab Từ vựng: gọi VocabularyService.getTopicsForLearner() lấy chủ đề đang hiển thị của cấp
            var topics = vocabularyService.getTopicsForLearner(level.intValue()); // → VocabularyService.getTopicsForLearner() dòng 1649
            // Dòng tiêu đề, vd "TOPIK 1 · 20 chủ đề"
            model.addAttribute("categoryTitle", VocabularyDTO.formatTopikName(Integer.valueOf(level)) + " · " + topics.size() + " chủ đề"); // → VocabularyDTO.formatTopikName() dòng 52
        }
        // Trả về template src/main/resources/templates/theory/index.html
        return "theory/index"; // → templates/theory/index.html
    }

    // Trang học danh sách từ vựng của học viên theo cấp TOPIK và chủ đề.
    // ===== DANH SÁCH TỪ VỰNG THEO CHỦ ĐỀ =====
    // URL: GET /ly-thuyet/tu-vung?topic=...&level=... (bấm 1 chủ đề ở trang Lý thuyết)
    // Chủ đề không hợp lệ/không truyền thì tự chọn chủ đề đầu tiên của cấp
    @GetMapping({"/ly-thuyet/tu-vung", "/theory/vocabulary"}) // ← gọi từ: templates/theory/flashcard.html dòng 22, templates/theory/quiz.html dòng 22, templates/theory/quiz.html dòng 128, templates/theory/unlearned.html dòng 59 … (+3)
    public String vocabulary(@RequestParam(value = "topic", required = false) String topic, // hàm vocabulary: từ vựng (trả String)
                             @RequestParam(value = "level", required = false, defaultValue = "1") Integer level, // level = tham số query / form (mặc định 1)
                             HttpServletResponse response, // response = response HTTP
                             Model model) { // model = dữ liệu đưa sang view
        // Tắt cache trình duyệt để luôn nhận dữ liệu từ vựng mới nhất khi Content Manager cập nhật.
        // Cấm cache trang
        setNoCacheHeaders(response); // → TheoryController.setNoCacheHeaders() dòng 127
        // Lấy danh sách chủ đề ACTIVE của cấp TOPIK hiện tại cho học viên.
        // Các chủ đề đang hiển thị của cấp level
        List<TopicDTO> levelTopics = vocabularyService.getTopicsForLearner(level); // → VocabularyService.getTopicsForLearner() dòng 1649
        // Chủ đề được yêu cầu (đã cắt khoảng trắng)
        final String requestedTopic = (topic != null) ? topic.trim() : "";
        // Chủ đề sẽ hiển thị
        String activeTopic = null;
        // Nếu không truyền chủ đề (hoặc chủ đề không tồn tại/đã ẩn) -> mặc định chọn chủ đề đầu tiên.
        // Cấp có chủ đề
        if (!levelTopics.isEmpty()) {
            // Không truyền / "daily" / không tồn tại trong cấp -> lấy chủ đề đầu tiên
            if (requestedTopic.isEmpty() || "daily".equalsIgnoreCase(requestedTopic) || levelTopics.stream().noneMatch(t -> t.getName().equalsIgnoreCase(requestedTopic))) {
                activeTopic = levelTopics.get(0).getName(); // cập nhật activeTopic
            } else { // trường hợp còn lại
                // Chủ đề hợp lệ -> dùng luôn
                activeTopic = requestedTopic;
            }
        }

        // Gọi VocabularyService lấy danh sách từ vựng ACTIVE thuộc cấp và chủ đề đang chọn.
        // Gọi VocabularyService.getVocabulariesForLearner(): từ vựng đang hiển thị của chủ đề; không có chủ đề thì danh sách rỗng
        List<VocabularyDTO> vocabList = (activeTopic != null) ? vocabularyService.getVocabulariesForLearner(level, activeTopic) : java.util.Collections.emptyList(); // → VocabularyService.getVocabulariesForLearner() dòng 1629

        // Tiêu đề tab có tên chủ đề
        model.addAttribute("pageTitle", (activeTopic != null ? "Chủ đề: " + activeTopic : VocabularyDTO.formatTopikName(level)) + " · HOT TOPIK"); // → VocabularyDTO.formatTopikName() dòng 52
        // Mục navbar đang sáng
        model.addAttribute("activePage", "theory");
        // Chủ đề đang xem
        model.addAttribute("currentTopic", activeTopic != null ? activeTopic : "");
        // Cấp đang xem
        model.addAttribute("currentLevel", level);
        // Tên cấp, vd "TOPIK 1"
        model.addAttribute("currentLevelName", VocabularyDTO.formatTopikName(level)); // → VocabularyDTO.formatTopikName() dòng 52
        // Danh sách từ vựng
        model.addAttribute("vocabList", vocabList);
        // Các chủ đề của cấp (để chuyển chủ đề nhanh)
        model.addAttribute("levelTopics", levelTopics);
        // Số từ
        model.addAttribute("totalCount", vocabList.size());
        // Trả về template src/main/resources/templates/theory/vocabulary.html
        return "theory/vocabulary"; // → templates/theory/vocabulary.html
    }

    // Trang học từ vựng bằng thẻ ghi nhớ 3D (Flashcard) theo cấp TOPIK và chủ đề.
    // ===== HỌC TỪ VỰNG BẰNG FLASHCARD =====
    // URL: GET /ly-thuyet/the?topic=...&level=... (nút "Flashcard" ở trang từ vựng)
    // Chọn chủ đề giống vocabulary() (không có trường hợp "daily")
    @GetMapping({"/ly-thuyet/the", "/theory/flashcard", "/theory/flashcards"}) // ← gọi từ: templates/theory/quiz.html dòng 116, templates/theory/unlearned.html dòng 227, templates/theory/vocabulary.html dòng 90, templates/theory/vocabulary.html dòng 547
    public String flashcard(@RequestParam(value = "topic", required = false) String topic, // hàm flashcard: thẻ (trả String)
                            @RequestParam(value = "level", required = false, defaultValue = "1") Integer level, // level = tham số query / form (mặc định 1)
                            HttpServletResponse response, // response = response HTTP
                            Model model) { // model = dữ liệu đưa sang view
        // Cấm cache trang
        setNoCacheHeaders(response); // → TheoryController.setNoCacheHeaders() dòng 127
        // Lấy các chủ đề ACTIVE của cấp TOPIK đang học để dựng bộ lọc chuyển chủ đề.
        // Chủ đề của cấp
        List<TopicDTO> levelTopics = vocabularyService.getTopicsForLearner(level); // → VocabularyService.getTopicsForLearner() dòng 1649
        // Chủ đề được yêu cầu
        final String requestedTopic = (topic != null) ? topic.trim() : "";
        // Chủ đề sẽ hiển thị
        String activeTopic = null;
        // Cấp có chủ đề
        if (!levelTopics.isEmpty()) {
            // Không truyền hoặc không tồn tại -> chủ đề đầu tiên
            if (requestedTopic.isEmpty() || levelTopics.stream().noneMatch(t -> t.getName().equalsIgnoreCase(requestedTopic))) {
                activeTopic = levelTopics.get(0).getName(); // cập nhật activeTopic
            } else { // trường hợp còn lại
                // Hợp lệ -> dùng luôn
                activeTopic = requestedTopic;
            }
        }

        // Nạp danh sách từ vựng ACTIVE để hiển thị mặt trước/sau trên Flashcard.
        // Từ vựng của chủ đề (JS trong flashcard.html dựng thẻ lật)
        List<VocabularyDTO> vocabList = (activeTopic != null) ? vocabularyService.getVocabulariesForLearner(level, activeTopic) : java.util.Collections.emptyList(); // → VocabularyService.getVocabulariesForLearner() dòng 1629

        // Tiêu đề tab
        model.addAttribute("pageTitle", "Học từ vựng bằng Flashcards · " + (activeTopic != null ? activeTopic : VocabularyDTO.formatTopikName(level))); // → VocabularyDTO.formatTopikName() dòng 52
        // Mục navbar đang sáng
        model.addAttribute("activePage", "theory");
        // Chủ đề đang học
        model.addAttribute("currentTopic", activeTopic != null ? activeTopic : "");
        // Cấp
        model.addAttribute("currentLevel", level);
        // Tên cấp
        model.addAttribute("currentLevelName", VocabularyDTO.formatTopikName(level)); // → VocabularyDTO.formatTopikName() dòng 52
        // Danh sách từ
        model.addAttribute("vocabList", vocabList);
        // Trả về template src/main/resources/templates/theory/flashcard.html
        return "theory/flashcard"; // → templates/theory/flashcard.html
    }

    // Trang làm bài kiểm tra trắc nghiệm (Quiz) từ vựng theo cấp TOPIK và chủ đề.
    // ===== QUIZ KIỂM TRA TỪ VỰNG =====
    // URL: GET /ly-thuyet/quiz?topic=...&level=... (nút "Quiz" ở trang từ vựng)
    // JS trong quiz.html tự sinh câu hỏi từ vocabList; chế độ ôn "từ chưa thuộc" đọc danh sách trong localStorage
    @GetMapping({"/ly-thuyet/quiz", "/theory/quiz"}) // ← gọi từ: templates/theory/flashcard.html dòng 107, templates/theory/review.html dòng 24, templates/theory/unlearned.html dòng 238, templates/theory/vocabulary.html dòng 98 … (+1)
    public String quiz(@RequestParam(value = "topic", required = false) String topic, // hàm quiz: trắc nghiệm (trả String)
                       @RequestParam(value = "level", required = false, defaultValue = "1") Integer level, // level = tham số query / form (mặc định 1)
                       HttpServletResponse response, // response = response HTTP
                       Model model) { // model = dữ liệu đưa sang view
        // Cấm cache trang
        setNoCacheHeaders(response); // → TheoryController.setNoCacheHeaders() dòng 127
        // Lấy danh sách chủ đề ACTIVE để xác định chủ đề hợp lệ cho bài quiz.
        // Chủ đề của cấp
        List<TopicDTO> levelTopics = vocabularyService.getTopicsForLearner(level); // → VocabularyService.getTopicsForLearner() dòng 1649
        // Chủ đề được yêu cầu
        final String requestedTopic = (topic != null) ? topic.trim() : "";
        // Chủ đề sẽ dùng
        String activeTopic = null;
        // Cấp có chủ đề
        if (!levelTopics.isEmpty()) {
            // Không truyền hoặc không tồn tại -> chủ đề đầu tiên
            if (requestedTopic.isEmpty() || levelTopics.stream().noneMatch(t -> t.getName().equalsIgnoreCase(requestedTopic))) {
                activeTopic = levelTopics.get(0).getName(); // cập nhật activeTopic
            } else { // trường hợp còn lại
                // Hợp lệ -> dùng luôn
                activeTopic = requestedTopic;
            }
        }

        // Nạp bộ từ vựng ACTIVE dùng làm nguồn câu hỏi và đáp án nhiễu cho Quiz.
        // Từ vựng làm nguồn câu hỏi
        List<VocabularyDTO> vocabList = (activeTopic != null) ? vocabularyService.getVocabulariesForLearner(level, activeTopic) : java.util.Collections.emptyList(); // → VocabularyService.getVocabulariesForLearner() dòng 1629

        // Tiêu đề tab
        model.addAttribute("pageTitle", "Quiz kiểm tra từ vựng · " + (activeTopic != null ? activeTopic : VocabularyDTO.formatTopikName(level))); // → VocabularyDTO.formatTopikName() dòng 52
        // Mục navbar đang sáng
        model.addAttribute("activePage", "theory");
        // Chủ đề
        model.addAttribute("currentTopic", activeTopic != null ? activeTopic : "");
        // Cấp
        model.addAttribute("currentLevel", level);
        // Tên cấp
        model.addAttribute("currentLevelName", VocabularyDTO.formatTopikName(level)); // → VocabularyDTO.formatTopikName() dòng 52
        // Danh sách từ
        model.addAttribute("vocabList", vocabList);
        // Trả về template src/main/resources/templates/theory/quiz.html
        return "theory/quiz"; // → templates/theory/quiz.html
    }

    // ===== SỔ TỪ CHƯA THUỘC =====
    // URL: GET /tu-chua-thuoc (menu Lý thuyết)
    // Không có dữ liệu từ server: danh sách nằm trong localStorage "hottopik_unlearned_words" (static/js/vocab-sync.js),
    // từ chỉ bị bỏ khỏi sổ khi học viên trả lời đúng ở Quiz ôn hoặc đánh dấu "Đã nhớ"
    @GetMapping({"/tu-chua-thuoc", "/theory/review", "/theory/unlearned"}) // ← gọi từ: templates/learner/dashboard.html dòng 269, templates/theory/flashcard.html dòng 46, templates/theory/flashcard.html dòng 104, templates/theory/index.html dòng 130 … (+3)
    public String unlearnedWords(HttpServletResponse response, Model model) { // hàm unlearnedWords: unlearned từ (trả String)
        // Cấm cache trang
        setNoCacheHeaders(response); // → TheoryController.setNoCacheHeaders() dòng 127
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Sổ từ chưa thuộc · HOT TOPIK");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "theory");
        // Trả về template src/main/resources/templates/theory/unlearned.html
        return "theory/unlearned"; // → templates/theory/unlearned.html
    }

    // ===== CẦU NỐI HÁN VIỆT =====
    // URL: GET /ly-thuyet/han-viet?tab=learn|guess|learned|mistakes (thẻ "Cầu nối Hán Việt" ở trang Lý thuyết)
    // Trả về view theory/hanja.html: lưới gốc Hán tự, nghĩa Hán Việt, phát âm và 4 tab chức năng
    @GetMapping({"/ly-thuyet/han-viet", "/theory/hanja"}) // ← gọi từ: templates/theory/hanja.html dòng 35, templates/theory/index.html dòng 70, templates/theory/index.html dòng 364, templates/theory/special.html dòng 29
    public String hanja(@RequestParam(value = "tab", required = false) String tab, Model model) { // hàm hanja: Hán tự (trả String)
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Cầu nối Hán Việt · 32 gốc từ");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "theory");
        // Tab đang mở; mặc định "learn"
        model.addAttribute("currentTab", tab != null ? tab : "learn");
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi HanjaService.getActiveHanjaRoots(null): mọi gốc Hán đang hiển thị kèm từ liên quan (dbo.hanja_roots)
            model.addAttribute("hanjaRoots", hanjaService.getActiveHanjaRoots(null)); // → HanjaServiceImpl.getActiveHanjaRoots() dòng 1131
            // Gọi HanjaService.getLearnerStats(): số liệu thống kê hiển thị đầu trang
            model.addAttribute("hanjaStats", hanjaService.getLearnerStats()); // → HanjaServiceImpl.getLearnerStats() dòng 1230
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi đọc dữ liệu -> danh sách rỗng để trang vẫn mở được
            model.addAttribute("hanjaRoots", java.util.Collections.emptyList());
            // Thống kê rỗng
            model.addAttribute("hanjaStats", java.util.Collections.emptyMap());
        }
        // Trả về template src/main/resources/templates/theory/hanja.html
        return "theory/hanja"; // → templates/theory/hanja.html
    }

    // URL cũ "Từ đặc thù" (đã bỏ): chuyển về trang Lý thuyết để link cũ không lỗi
    // [Luồng] URL: GET /ly-thuyet/dac-thu, GET /theory/special ← gọi từ: templates/theory/special.html
    @GetMapping({"/ly-thuyet/dac-thu", "/theory/special"}) // ← gọi từ: templates/theory/special.html dòng 34
    public String special() { // hàm special: special (trả String)
        // Về trang Lý thuyết
        return "redirect:/ly-thuyet"; // → TheoryController.theory() dòng 143
    }

    // ===== CHI TIẾT 1 MẪU NGỮ PHÁP =====
    // URL: GET /theory/grammar?id=... (bấm 1 ngữ pháp trong danh sách theo nhóm)
    // Chỉ hiện ngữ pháp và nhóm đang hiển thị; kèm nút lưu ⭐ và các ngữ pháp cùng nhóm
    @GetMapping("/theory/grammar") // ← gọi từ: templates/practice/mini-test.html dòng 122, templates/theory/grammar.html dòng 157, templates/theory/saved-grammar.html dòng 70
    public String grammarDetail(@RequestParam(value = "id", defaultValue = "1") Long id, HttpSession session, Model model) { // hàm grammarDetail: ngữ pháp chi tiết (trả String)
        // Id người dùng (khách = null)
        Long userId = currentUserId(session); // → TheoryController.currentUserId() dòng 118
        // Đã đăng nhập chưa (khách bấm ⭐ sẽ được nhắc đăng nhập)
        model.addAttribute("isLoggedIn", userId != null);
        // Gọi SavedGrammarService.isSaved(): ngữ pháp này đã được lưu chưa (để tô ⭐)
        model.addAttribute("isSaved", savedGrammarService.isSaved(userId, id)); // → SavedGrammarService.isSaved() dòng 98
        // Tiêu đề tab mặc định
        model.addAttribute("pageTitle", "Chi tiết ngữ pháp");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "theory");
        // Dùng truy vấn JOIN FETCH nhóm + ví dụ: open-in-view=false nên getGrammarById() trả entity lazy
        // làm template (grammarGroup.nameVi, examples) ném LazyInitializationException và sập trang.
        // Gọi GrammarService.getActiveGrammarDetail(): ngữ pháp đang hiển thị (nạp sẵn nhóm + ví dụ); không có thì null
        Grammar grammar = grammarService.getActiveGrammarDetail(id).orElse(null); // → GrammarService.getActiveGrammarDetail() dòng 554
        // Ngữ pháp cho template
        model.addAttribute("grammar", grammar);
        // Không tìm thấy
        if (grammar == null) {
            // Thông báo lỗi trên trang
            model.addAttribute("errorMessage", "Mẫu ngữ pháp này không tồn tại hoặc hiện không khả dụng.");
        } else { // trường hợp còn lại
            // Tiêu đề tab có mẫu ngữ pháp và cấp
            model.addAttribute("pageTitle", grammar.getPattern() + " · Ngữ pháp TOPIK " + grammar.getLevel());
            // Gọi GrammarService.getActiveGrammarsByGroupIdWithExamples(): các ngữ pháp cùng nhóm (bản sao để sửa được)
            List<Grammar> related = new java.util.ArrayList<>(
                    grammarService.getActiveGrammarsByGroupIdWithExamples(grammar.getGrammarGroup().getId())); // gọi grammarService.getActiveGrammarsByGroupIdWithExamples() → GrammarService.getActiveGrammarsByGroupIdWithExamples() dòng 546
            // Bỏ chính ngữ pháp đang xem khỏi danh sách liên quan
            related.removeIf(g -> g.getId().equals(grammar.getId()));
            // Ngữ pháp liên quan
            model.addAttribute("relatedGrammars", related);
        }
        // Trả về template src/main/resources/templates/theory/grammar.html
        return "theory/grammar"; // → templates/theory/grammar.html
    }

    // ===== DANH SÁCH NGỮ PHÁP TRONG 1 NHÓM =====
    // URL: GET /ly-thuyet/ngu-phap-nhom?groupId=... (bấm 1 nhóm ở tab Ngữ pháp)
    // Đánh dấu những ngữ pháp học viên đã lưu
    @GetMapping({"/ly-thuyet/ngu-phap-nhom", "/theory/grammar-list"}) // ← gọi từ: templates/theory/grammar.html dòng 37, templates/theory/grammar.html dòng 170, templates/theory/index.html dòng 151
    public String grammarListByGroup(@RequestParam("groupId") Integer groupId, HttpSession session, Model model) { // hàm grammarListByGroup: ngữ pháp danh sách theo nhóm (trả String)
        // Tiêu đề tab mặc định
        model.addAttribute("pageTitle", "Danh sách ngữ pháp theo nhóm");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "theory");
        // Id người dùng
        Long userId = currentUserId(session); // → TheoryController.currentUserId() dòng 118
        // Đã đăng nhập chưa
        model.addAttribute("isLoggedIn", userId != null);
        // Gọi SavedGrammarService.getSavedGrammarIds(): tập id ngữ pháp đã lưu (để tô ⭐ từng dòng)
        model.addAttribute("savedIds", savedGrammarService.getSavedGrammarIds(userId)); // → SavedGrammarService.getSavedGrammarIds() dòng 88
        // Nhóm không tồn tại hoặc đã bị Content Manager ẩn thì học viên không xem được (kể cả khi gõ thẳng URL).
        GrammarGroup group = null;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi GrammarGroupService.getGroupById(): ném IllegalArgumentException nếu không có
            group = grammarGroupService.getGroupById(groupId); // → GrammarGroupService.getGroupById() dòng 244
        } catch (IllegalArgumentException ignored) { // nếu gặp lỗi IllegalArgumentException
            // Không có nhóm -> group giữ null
        }
        // Không có nhóm hoặc nhóm không ở trạng thái ACTIVE
        if (group == null || !"ACTIVE".equalsIgnoreCase(group.getStatus())) {
            // Danh sách rỗng
            model.addAttribute("grammars", java.util.Collections.emptyList());
            // Thông báo lỗi trên trang
            model.addAttribute("errorMessage", "Nhóm ngữ pháp này không tồn tại hoặc hiện không khả dụng.");
            // Trả về template theory/grammar-list.html
            return "theory/grammar-list"; // → templates/theory/grammar-list.html
        }
        // Nhóm đang xem
        model.addAttribute("group", group);
        // Cấp của nhóm
        model.addAttribute("groupLevel", group.getLevel());
        // Tiêu đề tab có tên nhóm và cấp
        model.addAttribute("pageTitle", group.getNameVi() + " · Ngữ pháp TOPIK " + group.getLevel());
        // Các ngữ pháp đang hiển thị của nhóm, kèm ví dụ
        model.addAttribute("grammars", grammarService.getActiveGrammarsByGroupIdWithExamples(groupId)); // → GrammarService.getActiveGrammarsByGroupIdWithExamples() dòng 546
        // Trả về template src/main/resources/templates/theory/grammar-list.html
        return "theory/grammar-list"; // → templates/theory/grammar-list.html
    }

    // ===== SỔ NGỮ PHÁP: học viên lưu (⭐) mẫu ngữ pháp hay/khó nhớ để ôn lại =====

    // ===== TRANG SỔ NGỮ PHÁP ĐÃ LƯU =====
    // URL: GET /ly-thuyet/ngu-phap-da-luu (nút "Sổ ngữ pháp" ở trang Lý thuyết); cần đăng nhập
    @GetMapping({"/ly-thuyet/ngu-phap-da-luu", "/theory/saved-grammar"}) // ← gọi từ: templates/theory/grammar-list.html dòng 30, templates/theory/grammar.html dòng 31, templates/theory/index.html dòng 136
    public String savedGrammars(HttpSession session, HttpServletResponse response, Model model) { // hàm savedGrammars: saved Grammars (trả String)
        // Id người dùng
        Long userId = currentUserId(session); // → TheoryController.currentUserId() dòng 118
        // Chưa đăng nhập -> trang đăng nhập
        if (userId == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Cấm cache trang (bỏ lưu xong quay lại thấy đúng)
        setNoCacheHeaders(response); // → TheoryController.setNoCacheHeaders() dòng 127
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Ngữ pháp đã lưu · HOT TOPIK");
        // Mục navbar đang sáng
        model.addAttribute("activePage", "theory");
        // Gọi SavedGrammarService.getSavedGrammars(): các ngữ pháp người dùng đã lưu
        model.addAttribute("savedGrammars", savedGrammarService.getSavedGrammars(userId)); // → SavedGrammarService.getSavedGrammars() dòng 77
        // Trả về template src/main/resources/templates/theory/saved-grammar.html
        return "theory/saved-grammar"; // → templates/theory/saved-grammar.html
    }

    // ===== API: LƯU / BỎ LƯU NGỮ PHÁP (AJAX) =====
    // URL: POST /api/theory/grammar/{id}/save (nút ⭐ ở trang chi tiết / danh sách ngữ pháp)
    // Trả JSON {success, saved, message}; chưa đăng nhập thì 401
    @PostMapping("/api/theory/grammar/{id}/save")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<java.util.Map<String, Object>> toggleSavedGrammar(@PathVariable Long id, HttpSession session) { // hàm toggleSavedGrammar: bật/tắt Saved ngữ pháp (trả ResponseEntity<java.util.Map<…)
        // Id người dùng
        Long userId = currentUserId(session); // → TheoryController.currentUserId() dòng 118
        // Chưa đăng nhập
        if (userId == null) {
            // HTTP 401 kèm thông báo
            return ResponseEntity.status(401).body(java.util.Map.of("success", false,
                    "message", "Vui lòng đăng nhập để lưu ngữ pháp.")); // tiếp chuỗi của dòng trên
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi SavedGrammarService.toggle(): chưa lưu thì lưu (INSERT), đã lưu thì bỏ (DELETE); trả trạng thái mới
            boolean saved = savedGrammarService.toggle(userId, id); // → SavedGrammarService.toggle() dòng 48
            // HTTP 200 kèm trạng thái mới và thông báo tương ứng
            return ResponseEntity.ok(java.util.Map.of("success", true, "saved", saved,
                    "message", saved ? "Đã lưu vào Sổ ngữ pháp ⭐" : "Đã bỏ lưu ngữ pháp.")); // tiếp chuỗi của dòng trên
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Ngữ pháp không tồn tại/không hiển thị -> HTTP 400
            return ResponseEntity.badRequest().body(java.util.Map.of("success", false, "message", e.getMessage()));
        } catch (org.springframework.dao.DataIntegrityViolationException e) { // nếu gặp lỗi org.springframework.dao.DataIntegrityViolationExc…
            // Hai request lưu cùng lúc: request kia đã lưu xong, ràng buộc unique chặn bản trùng.
            // -> coi như đã lưu thành công
            return ResponseEntity.ok(java.util.Map.of("success", true, "saved", true, "message", "Đã lưu vào Sổ ngữ pháp ⭐"));
        }
    }

    // ==========================================
    // REST APIs cho AJAX phía người dùng
    // ==========================================

    // API trả về danh sách từ vựng ACTIVE theo level & topic (không cache để đồng bộ real-time).
    // ===== API: TỪ VỰNG CỦA 1 CHỦ ĐỀ (JSON) =====
    // URL: GET /api/theory/vocabularies?level=&topic= (JS ở trang từ vựng/flashcard/quiz tải lại khi nhận sự kiện đồng bộ)
    @GetMapping("/api/theory/vocabularies") // ← gọi từ: templates/theory/flashcard.html dòng 309, templates/theory/unlearned.html dòng 263, templates/theory/vocabulary.html dòng 583
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> getVocabulariesApi(@RequestParam(value = "level", required = false, defaultValue = "1") Integer level, // hàm getVocabulariesApi: lấy Vocabularies Api (trả ResponseEntity<?>)
                                                @RequestParam(value = "topic", required = false) String topic) { // topic = tham số query / form (không bắt buộc)
        // HTTP 200
        return ResponseEntity.ok()
                // Không cache
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                // Không cache (HTTP/1.0)
                .header("Pragma", "no-cache")
                // Gọi VocabularyService.getVocabulariesForLearner()
                .body(vocabularyService.getVocabulariesForLearner(level, topic)); // → VocabularyService.getVocabulariesForLearner() dòng 1629
    }

    // API trả về danh sách chủ đề từ vựng ACTIVE của một cấp TOPIK cho học viên.
    // ===== API: CHỦ ĐỀ CỦA 1 CẤP (JSON) =====
    // URL: GET /api/theory/topics?level=
    @GetMapping("/api/theory/topics") // ← gọi từ: templates/theory/index.html dòng 378, templates/theory/vocabulary.html dòng 595
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> getTopicsApi(@RequestParam(value = "level", required = false, defaultValue = "1") Integer level) { // hàm getTopicsApi: lấy Topics Api (trả ResponseEntity<?>)
        // HTTP 200
        return ResponseEntity.ok()
                // Không cache
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                // Không cache (HTTP/1.0)
                .header("Pragma", "no-cache")
                // Gọi VocabularyService.getTopicsForLearner()
                .body(vocabularyService.getTopicsForLearner(level)); // → VocabularyService.getTopicsForLearner() dòng 1649
    }

    // API trả về toàn bộ chủ đề ACTIVE gom nhóm theo 6 cấp TOPIK (dùng khi trang Lý thuyết tự reload qua SSE).
    // ===== API: MỌI CHỦ ĐỀ GOM THEO CẤP (JSON) =====
    // URL: GET /api/theory/topics/all (JS ở theory/index.html tải lại khi nhận sự kiện đồng bộ)
    @GetMapping("/api/theory/topics/all") // ← gọi từ: templates/theory/index.html dòng 394
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> getAllTopicsGroupedApi() { // hàm getAllTopicsGroupedApi: lấy tất cả Topics Grouped Api (trả ResponseEntity<?>)
        // HTTP 200
        return ResponseEntity.ok()
                // Không cache
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                // Không cache (HTTP/1.0)
                .header("Pragma", "no-cache")
                // Gọi VocabularyService.getAllTopicsGroupedByLevel()
                .body(vocabularyService.getAllTopicsGroupedByLevel()); // → VocabularyService.getAllTopicsGroupedByLevel() dòng 1672
    }

    // ===== API: PHÁT ÂM TIẾNG HÀN (TTS PROXY) =====
    // URL: GET /api/tts?text=... (icon loa trên từ vựng/câu ví dụ; JS speakWord(text) tạo new Audio('/api/tts?text=...'))
    // Server gọi dịch vụ Google Translate TTS rồi trả file MP3 (audio/mpeg) cho trình duyệt phát,
    // không phụ thuộc giọng đọc của hệ điều hành; không truy vấn DB
    @GetMapping(value = "/api/tts", produces = "audio/mpeg")
    // Trả dữ liệu byte thô
    @ResponseBody
    public ResponseEntity<byte[]> getKoreanTts(@RequestParam("text") String text) { // hàm getKoreanTts: lấy Korean Tts (trả ResponseEntity<byte[]>)
        // Thiếu chữ cần đọc -> HTTP 400
        if (text == null || text.trim().isEmpty()) {
            return ResponseEntity.badRequest().build(); // trả HTTP 400
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Mã hóa chữ tiếng Hàn để đặt vào URL
            String encoded = URLEncoder.encode(text.trim(), StandardCharsets.UTF_8);
            // URL dịch vụ TTS: tl=ko (tiếng Hàn)
            String url = "https://translate.google.com/translate_tts?ie=UTF-8&tl=ko&client=tw-ob&q=" + encoded;
            // Tạo HTTP client
            HttpClient client = HttpClient.newBuilder()
                    // Chờ kết nối tối đa 4 giây (chống treo server)
                    .connectTimeout(Duration.ofSeconds(4))
                    // Tự đi theo chuyển hướng
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build(); // tạo đối tượng
            // Tạo request GET
            HttpRequest req = HttpRequest.newBuilder()
                    // Địa chỉ dịch vụ
                    .uri(URI.create(url))
                    // Giả trình duyệt để dịch vụ chấp nhận
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    // Trang gọi
                    .header("Referer", "https://translate.google.com/")
                    // Chờ phản hồi tối đa 6 giây
                    .timeout(Duration.ofSeconds(6))
                    .GET() // gọi tiếp GET()
                    .build(); // tạo đối tượng
            // Gửi request, nhận nội dung dạng mảng byte (file MP3)
            HttpResponse<byte[]> resp = client.send(req, HttpResponse.BodyHandlers.ofByteArray());
            // Thành công và có dữ liệu
            if (resp.statusCode() == 200 && resp.body() != null && resp.body().length > 0) {
                // HTTP 200
                return ResponseEntity.ok()
                        // Cho trình duyệt cache 7 ngày (cùng 1 từ không gọi lại dịch vụ)
                        .cacheControl(CacheControl.maxAge(7, TimeUnit.DAYS))
                        // Kiểu MP3
                        .contentType(MediaType.valueOf("audio/mpeg"))
                        // Nội dung âm thanh
                        .body(resp.body());
            }
        // Lỗi mạng/timeout -> bỏ qua, trả 404 bên dưới
        } catch (Exception ignored) {}
        // Không lấy được âm thanh -> HTTP 404
        return ResponseEntity.notFound().build();
    }

    // Mở kết nối SSE (Server-Sent Events) phía học viên để nhận sự kiện thay đổi từ vựng/chủ đề ngay lập tức.
    // ===== KÊNH ĐỒNG BỘ THỜI GIAN THỰC (SSE) =====
    // URL: GET /api/theory/sync/stream (static/js/vocab-sync.js mở EventSource tới đây)
    // Khi Content Manager sửa kho từ vựng/ngữ pháp, VocabularySyncService đẩy sự kiện để trang học viên tự tải lại dữ liệu
    @GetMapping(value = {"/api/theory/sync/stream", "/api/vocab-sync/stream", "/api/vocabulary/sync/stream"}, produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    // Trả luồng sự kiện
    @ResponseBody
    public SseEmitter syncStreamForLearner() { // hàm syncStreamForLearner: đồng bộ luồng cho học viên (trả SseEmitter)
        // Gọi VocabularySyncService.createEmitter(): tạo và đăng ký kênh SSE; không có service thì kênh rỗng
        return syncService != null ? syncService.createEmitter() : new SseEmitter(); // → VocabularySyncService.createEmitter() dòng 42
    }
}
