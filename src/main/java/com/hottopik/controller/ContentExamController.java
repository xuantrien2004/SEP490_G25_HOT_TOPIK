// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Entity/enum của mô-đun đề thi: ExamSource, ImportJob, Question, Exam, Track, Skill, QuestionTemplate...
import com.hottopik.entity.exam.*;
// Service mô-đun đề thi: ExamImportService, ExamComposerService, QuestionBankService, QuestionTypeCatalog...
import com.hottopik.service.exam.*;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Response servlet (ghi file media trực tiếp)
import jakarta.servlet.http.HttpServletResponse;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Trang dữ liệu (phân trang)
import org.springframework.data.domain.Page;
// Header Content-Disposition (tải file)
import org.springframework.http.ContentDisposition;
// Tên các header HTTP
import org.springframework.http.HttpHeaders;
// Mã trạng thái HTTP
import org.springframework.http.HttpStatus;
// Kiểu nội dung (JSON, Excel...)
import org.springframework.http.MediaType;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @RequestMapping, @GetMapping, @PostMapping, @RequestParam, @PathVariable, @ResponseBody, @ExceptionHandler...
import org.springframework.web.bind.annotation.*;
// Lỗi file tải lên quá dung lượng
import org.springframework.web.multipart.MaxUploadSizeExceededException;
// Lỗi multipart chung
import org.springframework.web.multipart.MultipartException;
// File tải lên
import org.springframework.web.multipart.MultipartFile;
// Thông báo flash qua redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Lỗi đọc/ghi file
import java.io.IOException;
// Bảng mã UTF-8
import java.nio.charset.StandardCharsets;
// Kiểm tra file tồn tại
import java.nio.file.Files;
// Đường dẫn file
import java.nio.file.Path;
// List, Map, HashMap, Optional, Locale, Objects...
import java.util.*;

// Controller nhập đề (nguồn đề), thư viện đề, trình soạn khung đề và ngân hàng câu hỏi (/content/...).
// Quyền (BRD 2.1): Content Manager = toàn quyền; Admin = chỉ xem (viewer); vai trò khác không truy cập.
@Controller
// Tiền tố URL chung
@RequestMapping("/content")
public class ContentExamController { // khai báo class ContentExamController

    // Service nhập đề: nguồn đề, tờ đề, thẻ câu, Excel, media, kích hoạt
    private final ExamImportService importService;
    // Service soạn đề: thư viện đề, khung đề, chọn câu, phát hành
    private final ExamComposerService composer;
    // Service ngân hàng câu hỏi: tìm kiếm, sửa, ẩn, đổi mục đích
    private final QuestionBankService bank;
    // Service dạng câu (mẫu câu hỏi)
    private final QuestionTemplateService templates;
    // Service báo lỗi câu hỏi (sửa câu kèm đóng báo lỗi)
    private final com.hottopik.service.QuestionReportService reportService;

    // Service audit log (không bắt buộc: có thể null trong test)
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hottopik.service.AdminSystemService adminSystemService; // service admin System

    // Constructor: Spring truyền các service vào
    // [Luồng] Constructor: Spring tự tạo bean ContentExamController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public ContentExamController(ExamImportService importService, ExamComposerService composer, QuestionBankService bank,
                                 QuestionTemplateService templates, com.hottopik.service.QuestionReportService reportService) { // templates = templates; reportService = service báo lỗi
        // Gán từng service vào thuộc tính tương ứng
        this.importService = importService;
        this.composer = composer; // gán composer do Spring truyền vào
        this.bank = bank; // gán bank do Spring truyền vào
        this.templates = templates; // gán templates do Spring truyền vào
        this.reportService = reportService; // gán reportService do Spring truyền vào
    }

    // ------------------------------------------------------------------ quyền

    // Hàm phụ: trả người dùng nếu được XEM (Content Manager hoặc Admin), ngược lại null
    // [Luồng] Gọi từ: ContentExamController.questionTypes() dòng 172, ContentExamController.templates() dòng 205, ContentExamController.templateDetail() dòng 265, ContentExamController.sources() dòng 358, ContentExamController.newSource() dòng 385, ContentExamController.sourceDetail() dòng 641 … (+12 nơi khác)
    private static UserDTO viewer(HttpSession session) {
        // Lấy người dùng đang đăng nhập
        UserDTO u = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> null
        if (u == null) return null;
        // Vai trò ROLE_CONTENT_MANAGER hoặc ROLE_ADMIN -> trả người dùng, khác -> null
        return Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole()) ? u : null;
    }

    // Hàm phụ: trang chuyển tới khi không có quyền xem (chưa đăng nhập -> /login, còn lại -> /today)
    // [Luồng] Gọi từ: ContentExamController.questionTypes() dòng 174, ContentExamController.templates() dòng 207, ContentExamController.templateDetail() dòng 267, ContentExamController.sources() dòng 360, ContentExamController.newSource() dòng 387, ContentExamController.sourceDetail() dòng 643 … (+4 nơi khác)
    private static String denied(HttpSession session) {
        return AuthHelper.getLoggedInUser(session) == null ? "redirect:/login" : "redirect:/today"; // trả AuthHelper.getLoggedInUser(session) == null ? "re… → AuthHelper.getLoggedInUser() dòng 16
    }

    // Hàm phụ: nạp các thuộc tính dùng chung cho mọi trang của mô-đun đề thi
    // [Luồng] Gọi từ: ContentExamController.questionTypes() dòng 176, ContentExamController.templates() dòng 209, ContentExamController.templateDetail() dòng 279, ContentExamController.sources() dòng 362, ContentExamController.newSource() dòng 389, ContentExamController.sourceDetail() dòng 655 … (+4 nơi khác)
    private static void common(Model model, UserDTO u, String title) {
        // Người dùng hiện tại
        model.addAttribute("currentUser", u);
        // Được sửa không (chỉ Content Manager; Admin chỉ xem)
        model.addAttribute("canEdit", Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole()));
        // Tiêu đề tab
        model.addAttribute("pageTitle", title);
        // Danh sách khung TOPIK I / TOPIK II (ô lọc)
        model.addAttribute("tracks", Track.values());
        // Danh sách kỹ năng Nghe / Đọc / Viết
        model.addAttribute("skills", Skill.values());
        // Danh sách loại đề
        model.addAttribute("kinds", ExamKind.values());
        // Danh sách mục đích câu hỏi
        model.addAttribute("purposes", QuestionPurpose.values());
        // Danh sách trạng thái câu hỏi
        model.addAttribute("questionStatuses", QuestionStatus.values());
    }

    // Giao diện hàm cho 1 thao tác ghi: nhận Actor (người thực hiện) và trả về trang redirect
    @FunctionalInterface
    private interface Action { // khai báo interface Action
        String run(Actor actor) throws Exception; // hàm run (khai báo trong interface)
    }

    // ===== HÀM PHỤ: CHẠY 1 THAO TÁC GHI =====
    // Chỉ Content Manager được ghi; lỗi nghiệp vụ được đưa thành flashError và quay về trang "fallback"
    // [Luồng] Gọi từ: ContentExamController.updateTemplate() dòng 305, ContentExamController.createSource() dòng 408, ContentExamController.startManual() dòng 424, ContentExamController.savePaper() dòng 464, ContentExamController.saveCard() dòng 528, ContentExamController.deleteCard() dòng 618 … (+26 nơi khác)
    private String mutate(HttpSession session, RedirectAttributes ra, String fallback, Action action) {
        // Lấy người dùng đang đăng nhập
        UserDTO u = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (u == null) return "redirect:/login";
        // Không phải Content Manager -> báo lỗi, quay về trang fallback
        if (!Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole())) {
            ra.addFlashAttribute("flashError", "Chỉ Content Manager được thực hiện thao tác này."); // thông báo lỗi sau redirect
            return "redirect:" + fallback; // chuyển hướng về
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Actor.of(u): đổi UserDTO thành Actor (id, tên, vai trò) rồi chạy thao tác
            return action.run(Actor.of(u)); // → ContentExamController.Action.run() dòng 131 → Actor.of() dòng 20
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi nghiệp vụ (service ném ra) -> hiện nguyên văn
            ra.addFlashAttribute("flashError", e.getMessage());
        } catch (IOException e) { // nếu gặp lỗi IOException
            // Lỗi lưu file
            ra.addFlashAttribute("flashError", "Không lưu được file: " + e.getMessage());
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khác
            ra.addFlashAttribute("flashError", "Có lỗi xảy ra: " + e.getMessage());
        }
        // Có lỗi -> quay về trang fallback
        return "redirect:" + fallback;
    }

    // ------------------------------------------------------------------ 42 dạng câu

    // ===== TRANG VỊ TRÍ TRONG ĐỀ CHUẨN (42 DẠNG CÂU) =====
    // URL: GET /content/question-types
    // Trả về view content/exam/types.html
    @GetMapping("/question-types") // ← gọi từ: templates/admin/vocabulary.html dòng 151, templates/content/dashboard.html dòng 132, templates/content/grammar.html dòng 242, templates/content/hanja-words.html dòng 131 … (+3)
    public String questionTypes(HttpSession session, Model model) { // hàm questionTypes: câu hỏi dạng (trả String)
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền -> /login hoặc /today
        if (u == null) return denied(session); // → ContentExamController.denied() dòng 103
        // Thuộc tính chung
        common(model, u, "Vị trí trong đề chuẩn"); // → ContentExamController.common() dòng 109
        // Nhóm dạng câu theo "Khung · Kỹ năng" (giữ thứ tự)
        Map<String, List<QuestionTemplate>> groups = new LinkedHashMap<>();
        // Duyệt mọi dạng câu (QuestionTemplateService.list(null, null))
        for (QuestionTemplate template : templates.list(null, null)) { // → QuestionTemplateService.list() dòng 25
            // Thêm dạng vào nhóm "TOPIK I · Nghe"...
            groups.computeIfAbsent(template.getTrack().getLabel() + " · " + template.getSkill().getLabel(), k -> new ArrayList<>()).add(template);
        }
        // Các nhóm dạng câu
        model.addAttribute("templateGroups", groups);
        // Số câu đang dùng trong ngân hàng theo từng dạng
        model.addAttribute("bankByTemplate", bank.activeByTemplate()); // → QuestionBankService.activeByTemplate() dòng 384
        // Các phần (Nghe/Đọc) của TOPIK I theo danh mục chuẩn
        model.addAttribute("sectionsI", QuestionTypeCatalog.sections(Track.TOPIK_I)); // → QuestionTypeCatalog.sections() dòng 213
        // Các phần (Nghe/Viết/Đọc) của TOPIK II
        model.addAttribute("sectionsII", QuestionTypeCatalog.sections(Track.TOPIK_II)); // → QuestionTypeCatalog.sections() dòng 213
        // Trả về template content/exam/types.html
        return "content/exam/types"; // → templates/content/exam/types.html
    }

    // ===== TRANG DANH SÁCH DẠNG CÂU (PHÂN TRANG 10 DÒNG) =====
    // URL: GET /content/templates?track=&skill=&page=
    // Trả về view content/exam/templates.html
    @GetMapping("/templates") // ← gọi từ: templates/admin/vocabulary.html dòng 144, templates/content/dashboard.html dòng 127, templates/content/exam/template-detail.html dòng 33, templates/content/exam/templates.html dòng 55 … (+10)
    public String templates(@RequestParam(required = false) Track track, // hàm templates: templates (trả String)
                            @RequestParam(required = false) Skill skill, // skill = tham số query / form (không bắt buộc)
                            @RequestParam(defaultValue = "0") int page, // page = tham số query / form (mặc định 0)
                            HttpSession session, Model model) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền
        if (u == null) return denied(session); // → ContentExamController.denied() dòng 103
        // Thuộc tính chung
        common(model, u, "Dạng câu"); // → ContentExamController.common() dòng 109
        // Gọi QuestionTemplateService.list(): dạng câu theo khung/kỹ năng
        List<QuestionTemplate> all = templates.list(track, skill); // → QuestionTemplateService.list() dòng 25
        // 10 dòng mỗi trang
        int size = 10;
        // Tổng số trang (tối thiểu 1)
        int pages = Math.max(1, (all.size() + size - 1) / size);
        // Trang hợp lệ trong khoảng 0..pages-1
        int safe = Math.min(Math.max(page, 0), pages - 1);
        // Vị trí bắt đầu
        int from = all.isEmpty() ? 0 : safe * size;
        // Vị trí kết thúc
        int to = Math.min(from + size, all.size());
        // Các dòng của trang
        model.addAttribute("rows", all.subList(from, to));
        // Trang hiện tại
        model.addAttribute("page", safe);
        // Tổng số trang
        model.addAttribute("pages", pages);
        // Tổng số dòng
        model.addAttribute("totalRows", all.size());
        // Hiển thị "từ dòng"
        model.addAttribute("pageFrom", all.isEmpty() ? 0 : from + 1);
        // Hiển thị "đến dòng"
        model.addAttribute("pageTo", to);
        // Link trang trước (templatePage bên dưới)
        model.addAttribute("prevPage", safe > 0 ? templatePage(track, skill, safe - 1) : null); // → ContentExamController.templatePage() dòng 248
        // Link trang sau
        model.addAttribute("nextPage", safe + 1 < pages ? templatePage(track, skill, safe + 1) : null); // → ContentExamController.templatePage() dòng 248
        // Giữ bộ lọc khung
        model.addAttribute("trackFilter", track);
        // Giữ bộ lọc kỹ năng
        model.addAttribute("skillFilter", skill);
        // Trả về template content/exam/templates.html
        return "content/exam/templates"; // → templates/content/exam/templates.html
    }

    // Hàm phụ: dựng link /content/templates?page=..&track=..&skill=..
    // [Luồng] Gọi từ: ContentExamController.templates() dòng 235, 237
    private static String templatePage(Track track, Skill skill, int page) {
        // Bắt đầu bằng số trang
        StringBuilder link = new StringBuilder("/content/templates?page=").append(page);
        // Thêm khung nếu có
        if (track != null) link.append("&track=").append(track.name());
        // Thêm kỹ năng nếu có
        if (skill != null) link.append("&skill=").append(skill.name());
        // Chuỗi link
        return link.toString();
    }

    // ===== TRANG CHI TIẾT 1 DẠNG CÂU =====
    // URL: GET /content/templates/{code} (bấm 1 dòng ở content/exam/templates.html)
    // Trả về view content/exam/template-detail.html
    @GetMapping("/templates/{code}") // ← gọi từ: templates/content/exam/templates.html dòng 97, templates/content/exam/types.html dòng 88
    public String templateDetail(@PathVariable String code, HttpSession session, Model model, RedirectAttributes ra) { // hàm templateDetail: file mẫu chi tiết (trả String)
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền
        if (u == null) return denied(session); // → ContentExamController.denied() dòng 103
        // Dạng câu
        QuestionTemplate template;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi QuestionTemplateService.get(): ném ExamDomainException nếu không có mã
            template = templates.get(code); // → QuestionTemplateService.get() dòng 35
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Không có -> báo lỗi, về danh sách
            ra.addFlashAttribute("flashError", e.getMessage());
            return "redirect:/content/templates"; // chuyển hướng về /content/templates → ContentExamController.templates() dòng 200
        }
        // Thuộc tính chung (tiêu đề = mã dạng)
        common(model, u, template.getCode()); // → ContentExamController.common() dòng 109
        // Dạng câu
        model.addAttribute("template", template);
        // Các trường nhập của dạng (âm thanh, ảnh, đoạn văn...)
        model.addAttribute("fields", templates.fields(template)); // → QuestionTemplateService.fields() dòng 41
        // Các mã vị trí câu thuộc dạng này
        model.addAttribute("typeCodes", QuestionTemplateCatalog.typeCodes(code)); // → QuestionTemplateCatalog.typeCodes() dòng 145
        // Các trạng thái dạng câu (ô chọn)
        model.addAttribute("statuses", TemplateStatus.values());
        // Trả về template content/exam/template-detail.html
        return "content/exam/template-detail"; // → templates/content/exam/template-detail.html
    }

    // ===== CẬP NHẬT 1 DẠNG CÂU =====
    // URL: POST /content/templates/{code} (form ở template-detail.html)
    // Sửa tên, mô tả, trạng thái, cho phép dùng trong Mini Test / Luyện tập / Lộ trình
    @PostMapping("/templates/{code}") // ← gọi từ: templates/content/exam/template-detail.html dòng 71
    public String updateTemplate(@PathVariable String code, // hàm updateTemplate: cập nhật file mẫu (trả String)
                                 @RequestParam String name, // name = tham số query / form
                                 @RequestParam String description, // description = tham số query / form
                                 @RequestParam TemplateStatus status, // status = tham số query / form
                                 @RequestParam(defaultValue = "false") boolean allowMiniTest, // allowMiniTest = tham số query / form (mặc định false)
                                 @RequestParam(defaultValue = "false") boolean allowPractice, // allowPractice = tham số query / form (mặc định false)
                                 @RequestParam(defaultValue = "false") boolean allowRoadmap, // allowRoadmap = tham số query / form (mặc định false)
                                 HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // mutate(): kiểm tra Content Manager, lỗi -> quay lại trang chi tiết
        return mutate(session, ra, "/content/templates/" + code, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi QuestionTemplateService.update(): lưu thay đổi dạng câu
            templates.update(code, name, description, status, allowMiniTest, allowPractice, allowRoadmap, actor); // → QuestionTemplateService.update() dòng 80
            // Có service audit -> ghi log "Cập nhật dạng câu"
            if (adminSystemService != null) {
                adminSystemService.logAction( // gọi adminSystemService.logAction() → AdminSystemService.logAction() dòng 157
                        actor.name(), // gọi actor.name()
                        actor.role(), // gọi actor.role()
                        "UPDATE_TEMPLATE", // tiếp chuỗi của dòng trên
                        "TEMPLATE", // tiếp chuỗi của dòng trên
                        "Cập nhật dạng câu " + code + " (" + name + ")", // tiếp chuỗi của dòng trên
                        "127.0.0.1", // tiếp chuỗi của dòng trên
                        "/content/templates/" + code // tiếp chuỗi của dòng trên
                );
            }
            // Thông báo thành công
            ra.addFlashAttribute("flashOk", "Đã lưu dạng câu " + code + ". Câu hỏi và đề đã xuất bản không bị viết lại.");
            // Quay lại trang chi tiết
            return "redirect:/content/templates/" + code; // → ContentExamController.templates() dòng 200
        });
    }

    // ------------------------------------------------------------------ nguồn đề + nhập đề

    // Số dòng mỗi trang ở danh sách nguồn đề / thư viện đề
    private static final int LIST_PAGE_SIZE = 10;

    // Hàm phụ: cắt 1 danh sách thành Page (phân trang trong bộ nhớ)
    // [Luồng] Gọi từ: ContentExamController.sources() dòng 364, ContentExamController.library() dòng 1409, ContentExamController.questions() dòng 1718
    private static <T> Page<T> paginate(List<T> items, int page, int size) {
        // Tổng số phần tử
        int total = items == null ? 0 : items.size();
        // Tổng số trang (tối thiểu 1)
        int totalPages = total == 0 ? 1 : (int) Math.ceil((double) total / size);
        // Trang hợp lệ
        int safePage = Math.max(0, Math.min(page, totalPages - 1));
        // Vị trí bắt đầu
        int from = Math.min(safePage * size, total);
        // Vị trí kết thúc
        int to = Math.min(from + size, total);
        // Phần của trang
        List<T> slice = total == 0 ? List.of() : items.subList(from, to);
        // Đóng gói thành PageImpl
        return new org.springframework.data.domain.PageImpl<>(slice,
                org.springframework.data.domain.PageRequest.of(safePage, size), total); // tiếp câu lệnh của dòng trên
    }

    // ===== TRANG DANH SÁCH NGUỒN ĐỀ ("NHẬP ĐỀ MỚI") =====
    // URL: GET /content/sources?page= (menu "Nhập đề" ở cổng Content)
    // Trả về view content/exam/sources.html
    @GetMapping("/sources") // ← gọi từ: templates/admin/vocabulary.html dòng 130, templates/content/dashboard.html dòng 114, templates/content/exam/library.html dòng 107, templates/content/exam/questions.html dòng 163 … (+13)
    public String sources(@RequestParam(defaultValue = "0") int page, HttpSession session, Model model) { // hàm sources: sources (trả String)
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền
        if (u == null) return denied(session); // → ContentExamController.denied() dòng 103
        // Thuộc tính chung
        common(model, u, "Nhập đề mới"); // → ContentExamController.common() dòng 109
        // Gọi ExamImportService.listSources() rồi phân trang 10 dòng
        Page<ExamSource> sourcePage = paginate(importService.listSources(), page, LIST_PAGE_SIZE); // → ContentExamController.paginate() dòng 334 → ExamImportService.listSources() dòng 3610
        // Lần nhập gần nhất của từng nguồn đề trong trang
        Map<Long, ImportJob> jobs = new HashMap<>();
        // ExamImportService.latestJob(): lần nhập mới nhất (nếu có) của nguồn đề
        for (ExamSource s : sourcePage.getContent()) importService.latestJob(s.getId()).ifPresent(j -> jobs.put(s.getId(), j)); // → ExamImportService.latestJob() dòng 3622
        // Các nguồn đề của trang
        model.addAttribute("sources", sourcePage.getContent());
        // Thông tin phân trang
        model.addAttribute("sourcePage", sourcePage);
        // Lần nhập theo id nguồn đề
        model.addAttribute("jobs", jobs);
        // Trả về template content/exam/sources.html
        return "content/exam/sources"; // → templates/content/exam/sources.html
    }

    // ===== TRANG TẠO NGUỒN ĐỀ =====
    // URL: GET /content/sources/new (nút "Tạo nguồn đề mới")
    // Trả về view content/exam/source-new.html
    @GetMapping("/sources/new") // ← gọi từ: templates/content/exam/sources.html dòng 47, templates/content/exam/sources.html dòng 58
    public String newSource(HttpSession session, Model model) { // hàm newSource: nguồn mới (trả String)
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền
        if (u == null) return denied(session); // → ContentExamController.denied() dòng 103
        // Thuộc tính chung
        common(model, u, "Tạo nguồn đề"); // → ContentExamController.common() dòng 109
        // Trả về template content/exam/source-new.html
        return "content/exam/source-new"; // → templates/content/exam/source-new.html
    }

    // ===== TẠO NGUỒN ĐỀ MỚI =====
    // URL: POST /content/sources (form ở content/exam/source-new.html, nút "Lưu nguồn đề")
    // ExamImportService.createSource(): INSERT dbo.exam_sources trạng thái DRAFT
    // Thành công -> /content/sources/{id}; lỗi -> quay lại /content/sources/new (giữ tên và ghi chú bản quyền)
    @PostMapping("/sources") // ← gọi từ: templates/content/exam/source-detail.html dòng 1359, templates/content/exam/source-detail.html dòng 1426, templates/content/exam/source-detail.html dòng 1897, templates/content/exam/source-detail.html dòng 2082 … (+5)
    public String createSource(@RequestParam String name, @RequestParam Track track, // hàm createSource: tạo nguồn đề (trả String)
                               @RequestParam(required = false) Integer year, @RequestParam(required = false) Integer round, // year = tham số query / form (không bắt buộc)
                               @RequestParam(required = false) Integer expectedCount, // expectedCount = tham số query / form (không bắt buộc)
                               @RequestParam(defaultValue = "false") boolean assessment, // assessment = tham số query / form (mặc định false)
                               @RequestParam String copyrightNote, @RequestParam(required = false) String note, // copyrightNote = tham số query / form
                               HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Giữ lại giá trị đã nhập để điền lại form nếu lỗi
        ra.addFlashAttribute("form", Map.of("name", name, "copyrightNote", copyrightNote));
        // mutate(): chỉ Content Manager
        return mutate(session, ra, "/content/sources/new", actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.createSource() với SourceForm (tên, khung, năm, kỳ, số câu dự kiến, dùng đánh giá, bản quyền, ghi chú)
            ExamSource s = importService.createSource(new ExamImportService.SourceForm(name, track, year, round, // → ExamImportService.createSource() dòng 194
                    expectedCount, assessment, copyrightNote, note), actor); // tiếp câu lệnh của dòng trên
            // Thông báo thành công
            ra.addFlashAttribute("flashOk", "Đã tạo bộ đề. Chọn dạng câu rồi điền câu hỏi.");
            // Sang trang chi tiết nguồn đề vừa tạo
            return "redirect:/content/sources/" + s.getId(); // → ContentExamController.sources() dòng 356
        });
    }

    // ===== MỞ TỜ ĐỀ NHẬP TAY =====
    // URL: POST /content/sources/{id}/manual
    @PostMapping("/sources/{id}/manual")
    public String startManual(@PathVariable Long id, HttpSession session, RedirectAttributes ra) { // hàm startManual: thủ công bắt đầu (trả String)
        // mutate(): chỉ Content Manager
        return mutate(session, ra, "/content/sources/" + id, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.startManual(): tạo lần nhập kiểu nhập tay
            importService.startManual(id, actor); // → ExamImportService.startManual() dòng 2501
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã mở tờ đề trống. Chọn dạng câu rồi điền câu.");
            // Quay lại trang chi tiết
            return "redirect:/content/sources/" + id; // → ContentExamController.sources() dòng 356
        });
    }

    // ===== LƯU 1 Ô TRÊN TỜ ĐỀ (KIỂU CŨ THEO SỐ CÂU) =====
    // URL: POST /content/sources/{id}/paper (form tờ đề ở source-detail.html)
    // andNext = true -> lưu xong mở ô kế tiếp
    @PostMapping("/sources/{id}/paper") // ← gọi từ: templates/content/exam/source-detail.html dòng 670
    public String savePaper(@PathVariable Long id, // hàm savePaper: lưu Paper (trả String)
                            @RequestParam(defaultValue = "false") boolean writing, // writing = tham số query / form (mặc định false)
                            @RequestParam(required = false) Skill skill, // skill = tham số query / form (không bắt buộc)
                            @RequestParam int no, // no = tham số query / form
                            @RequestParam(required = false) String prompt, // prompt = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String opt1, // opt1 = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String opt2, // opt2 = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String opt3, // opt3 = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String opt4, // opt4 = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String answer, // answer = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String explanation, // explanation = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String audio, // audio = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String script, // script = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String passage, // passage = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String image, // image = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String keys1, // keys1 = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String keys2, // keys2 = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String chart, // chart = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String modelAnswer, // modelAnswer = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String rubric, // rubric = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) MultipartFile questionImage, // questionImage = tham số query / form (không bắt buộc)
                            @RequestParam(defaultValue = "false") boolean andNext, // andNext = tham số query / form (mặc định false)
                            HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Khóa ô: "WRITING-51" hoặc "LISTENING-3"...
        String key = writing ? "WRITING-" + no : (skill == null ? "WRITING-" + no : skill.name() + "-" + no);
        // mutate(): lỗi -> quay lại đúng ô
        return mutate(session, ra, "/content/sources/" + id + "?slot=" + key + "#paper", actor -> { // → ContentExamController.mutate() dòng 137
            // Có tải ảnh câu hỏi -> ExamImportService.uploadQuestionImage() trả tên file; không thì giữ giá trị chart cũ
            String savedChart = questionImage != null && !questionImage.isEmpty()
                    ? importService.uploadQuestionImage(id, questionImage, actor) : chart; // tiếp biểu thức của dòng trên → ExamImportService.uploadQuestionImage() dòng 2037
            // Gọi ExamImportService.savePaper(): lưu nội dung ô (đề, 4 phương án, đáp án, giải thích, media, khóa chấm...)
            importService.savePaper(id, new ExamImportService.PaperForm(writing, skill, no, prompt, // → ExamImportService.savePaper() dòng 2975
                    opt1, opt2, opt3, opt4, answer, explanation, audio, script, passage, image, // các phương án, đáp án, giải thích, audio, lời thoại, đoạn văn, ảnh
                    keys1, keys2, savedChart, modelAnswer, rubric), actor); // tiếp câu lệnh của dòng trên
            // Ô sẽ mở sau khi lưu (mặc định ô hiện tại)
            String stay = key;
            // "Lưu và sang câu tiếp"
            if (andNext) {
                // Gọi ExamImportService.paper(): danh sách ô của tờ đề
                List<ExamImportService.PaperSlot> slots = importService.paper(id); // → ExamImportService.paper() dòng 2998
                // Tìm ô hiện tại rồi lấy ô kế tiếp
                for (int i = 0; i < slots.size(); i++) {
                    if (slots.get(i).key().equals(key) && i + 1 < slots.size()) { // nếu slots.get(i).key().equals(key) và i + 1 < slots.size()
                        stay = slots.get(i + 1).key(); // cập nhật stay
                        break; // thoát khỏi switch / vòng lặp
                    }
                }
            }
            // Thông báo
            ra.addFlashAttribute("flashOk", andNext
                    ? "Đã lưu. Các câu khác giữ nguyên. Đang mở câu tiếp theo." // tiếp biểu thức của dòng trên
                    : "Đã lưu câu này. Các câu khác giữ nguyên."); // tiếp biểu thức của dòng trên
            // Mở lại tờ đề tại ô cần mở
            return "redirect:/content/sources/" + id + "?slot=" + stay + "#paper"; // → ContentExamController.sources() dòng 356
        });
    }

    // Hàm phụ: đổi mảng tham số request thành List (null -> rỗng)
    // [Luồng] Gọi từ: ContentExamController.saveCard() dòng 530, 532, 534 …
    private static List<String> values(String[] raw) { return raw == null ? List.of() : java.util.Arrays.asList(raw); }

    // ===== LƯU 1 THẺ CÂU (NHẬP TAY THEO DẠNG) =====
    // URL: POST /content/sources/{id}/cards (nút "Lưu câu này" ở source-detail.html)
    // 1 thẻ = 1 dạng câu có thể gồm nhiều câu con (qno), dùng chung audio/ảnh/đoạn văn
    // Ảnh dán/chọn cho đề và 4 phương án được tải lên trước (processOptionImages) rồi mới lưu thẻ
    @PostMapping("/sources/{id}/cards") // ← gọi từ: templates/content/exam/source-detail.html dòng 248, templates/content/exam/source-detail.html dòng 249
    public String saveCard(@PathVariable Long id, // hàm saveCard: lưu thẻ (trả String)
                           @RequestParam(required = false) String skill, // skill = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) String cardId, // cardId = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) String templateCode, // templateCode = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) String typeCode, // typeCode = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) String audio, // audio = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) String image, // image = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) String passage, // passage = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) String script, // script = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) String scriptVi, // scriptVi = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) List<Integer> qno, // qno = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) List<MultipartFile> questionImage, // questionImage = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) List<MultipartFile> opt1Image, // opt1Image = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) List<MultipartFile> opt2Image, // opt2Image = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) List<MultipartFile> opt3Image, // opt3Image = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) List<MultipartFile> opt4Image, // opt4Image = tham số query / form (không bắt buộc)
                           jakarta.servlet.http.HttpServletRequest request, HttpSession session, RedirectAttributes ra) { // request = request HTTP; session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Xác định kỹ năng (resolveSkillHint bên dưới): từ tham số skill, mã vị trí hoặc mã dạng
        Skill resolvedSkill = resolveSkillHint(skill, templateCode, typeCode); // → ContentExamController.resolveSkillHint() dòng 566
        // Câu đầu tiên của thẻ để focus khi quay lại
        Integer focusHint = (qno != null && !qno.isEmpty()) ? qno.get(0) : null;
        // Trang quay lại khi lỗi (entryUrl bên dưới)
        String fallback = entryUrl(id, resolvedSkill, blankToNull(typeCode) != null ? typeCode : templateCode, qno, cardId, focusHint); // → ContentExamController.entryUrl() dòng 2284 → ContentExamController.blankToNull() dòng 2298
        // mutate(): chỉ Content Manager
        return mutate(session, ra, fallback, actor -> { // → ContentExamController.mutate() dòng 137
            // Ảnh đề của từng câu con: file mới tải lên, hoặc giữ tên file cũ (tham số "chart")
            List<String> charts = processOptionImages(id, values(request.getParameterValues("chart")), questionImage, actor); // → ContentExamController.processOptionImages() dòng 588 → ContentExamController.values() dòng 497
            // Ảnh phương án 1 của từng câu con
            List<String> opt1Imgs = processOptionImages(id, values(request.getParameterValues("opt1Img")), opt1Image, actor); // → ContentExamController.processOptionImages() dòng 588 → ContentExamController.values() dòng 497
            // Ảnh phương án 2
            List<String> opt2Imgs = processOptionImages(id, values(request.getParameterValues("opt2Img")), opt2Image, actor); // → ContentExamController.processOptionImages() dòng 588 → ContentExamController.values() dòng 497
            // Ảnh phương án 3
            List<String> opt3Imgs = processOptionImages(id, values(request.getParameterValues("opt3Img")), opt3Image, actor); // → ContentExamController.processOptionImages() dòng 588 → ContentExamController.values() dòng 497
            // Ảnh phương án 4
            List<String> opt4Imgs = processOptionImages(id, values(request.getParameterValues("opt4Img")), opt4Image, actor); // → ContentExamController.processOptionImages() dòng 588 → ContentExamController.values() dòng 497
            // Gọi ExamImportService.saveCard() với CardForm (các trường dùng chung + danh sách theo từng câu con); trả id thẻ
            String saved = importService.saveCard(id, new ExamImportService.CardForm(cardId, templateCode, audio, image, // → ExamImportService.saveCard() dòng 2567
                    passage, script, scriptVi, values(request.getParameterValues("prompt")), values(request.getParameterValues("opt1")), values(request.getParameterValues("opt2")), // hàm values: values (trả scriptVi,) → ContentExamController.values() dòng 497
                    values(request.getParameterValues("opt3")), values(request.getParameterValues("opt4")), values(request.getParameterValues("answer")), values(request.getParameterValues("explanation")), // constructor values → ContentExamController.values() dòng 497
                    values(request.getParameterValues("keys1")), values(request.getParameterValues("keys2")), values(request.getParameterValues("modelAnswer")), values(request.getParameterValues("rubric")), // constructor values → ContentExamController.values() dòng 497
                    charts, // tiếp câu lệnh của dòng trên
                    opt1Imgs, opt2Imgs, opt3Imgs, opt4Imgs,
                    typeCode, qno), actor); // tiếp câu lệnh của dòng trên

            // Đọc lại thẻ vừa lưu (ExamImportService.cards()) để biết kỹ năng và số câu
            ExamImportService.CardView view = importService.cards(id).stream() // → ExamImportService.cards() dòng 2751
                    .filter(c -> c.id().equals(saved)).findFirst().orElse(null); // lọc phần tử
            // Kỹ năng để mở lại: từ thẻ, rồi từ resolvedSkill, mặc định Nghe
            String skillName = view != null && !view.skillName().isBlank() ? view.skillName()
                    : (resolvedSkill != null ? resolvedSkill.name() : Skill.LISTENING.name()); // tiếp biểu thức của dòng trên
            // Câu được focus: câu đầu của thẻ
            Integer focus = view == null || view.nos().isEmpty() ? focusHint : view.nos().get(0);
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã lưu câu này. Các câu khác giữ nguyên.");
            // Mở lại tờ đề ở đúng thẻ vừa lưu
            return "redirect:/content/sources/" + id + "?skill=" + skillName + "&card=" + saved // → ContentExamController.sources() dòng 356
                    + (focus == null ? "" : "&focus=" + focus) + "#paper"; // tiếp biểu thức của dòng trên
        });
    }

    // Hàm phụ: đoán kỹ năng từ tham số skill -> mã vị trí (QuestionTypeCatalog) -> mã dạng (QuestionTemplateCatalog)
    // [Luồng] Gọi từ: ContentExamController.saveCard() dòng 522
    private Skill resolveSkillHint(String skillRaw, String templateCode, String typeCode) {
        // Có tham số skill -> đổi thành enum Skill (sai tên thì bỏ qua)
        if (skillRaw != null && !skillRaw.isBlank()) {
            try { return Skill.valueOf(skillRaw.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException ignored) {} // đổi chuỗi thành enum Skill; sai tên thì bỏ qua (trả null bên dưới)
        }
        // Có mã vị trí -> lấy kỹ năng từ danh mục vị trí câu
        if (typeCode != null && !typeCode.isBlank()) {
            Optional<QuestionTypeDef> def = QuestionTypeCatalog.byCode(typeCode); // def = QuestionTypeCatalog.byCode(typeCode) → QuestionTypeCatalog.byCode() dòng 180
            if (def.isPresent()) return def.get().skill(); // nếu def.isPresent() -> dừng, trả kết quả
        }
        // Có mã dạng -> tìm trong danh mục dạng câu
        if (templateCode != null && !templateCode.isBlank()) {
            for (QuestionTemplateCatalog.Seed s : QuestionTemplateCatalog.all()) { // duyệt từng s trong QuestionTemplateCatalog.all( → QuestionTemplateCatalog.all() dòng 133
                if (s.code().equalsIgnoreCase(templateCode.trim())) return s.skill(); // nếu s.code().equalsIgnoreCase(templateCode.trim()) -> dừng, trả kết quả
            }
        }
        // Không xác định được
        return null;
    }

    // Hàm phụ: với từng câu con, file mới tải lên -> ExamImportService.uploadQuestionImage() lấy tên file; không có file -> giữ tên cũ
    // [Luồng] Gọi từ: ContentExamController.saveCard() dòng 530, 532, 534 …
    private List<String> processOptionImages(Long sourceId, List<String> existingNames, List<MultipartFile> files, Actor actor) throws IOException {
        // Không có file nào -> giữ nguyên danh sách tên cũ
        if (files == null || files.isEmpty()) return existingNames;
        // Kết quả theo thứ tự câu con
        List<String> result = new ArrayList<>();
        // Số phần tử = max(số tên cũ, số file)
        int max = Math.max(existingNames != null ? existingNames.size() : 0, files.size());
        for (int i = 0; i < max; i++) { // vòng lặp theo chỉ số
            // Tên file cũ ở vị trí i
            String existing = (existingNames != null && i < existingNames.size()) ? existingNames.get(i) : "";
            // File mới ở vị trí i
            MultipartFile file = (i < files.size()) ? files.get(i) : null;
            if (file != null && !file.isEmpty()) { // nếu file có giá trị và !file rỗng
                // Có file mới -> lưu vào kho media của nguồn đề, lấy tên file
                result.add(importService.uploadQuestionImage(sourceId, file, actor)); // → ExamImportService.uploadQuestionImage() dòng 2037
            } else { // trường hợp còn lại
                // Không có -> giữ tên cũ
                result.add(existing != null ? existing : "");
            }
        }
        // Danh sách tên ảnh
        return result;
    }

    // ===== XÓA 1 THẺ CÂU =====
    // URL: POST /content/sources/{id}/cards/delete (cardId)
    @PostMapping("/sources/{id}/cards/delete") // ← gọi từ: templates/content/exam/source-detail.html dòng 576
    public String deleteCard(@PathVariable Long id, @RequestParam String cardId, // hàm deleteCard: xóa thẻ (trả String)
                             HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // mutate(): chỉ Content Manager
        return mutate(session, ra, "/content/sources/" + id, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.deleteCard()
            importService.deleteCard(id, cardId, actor); // → ExamImportService.deleteCard() dòng 2736
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã xóa câu. Các câu khác giữ nguyên.");
            // Quay lại tờ đề
            return "redirect:/content/sources/" + id + "#paper"; // → ContentExamController.sources() dòng 356
        });
    }

    // ===== TRANG CHI TIẾT NGUỒN ĐỀ (TỜ ĐỀ, KIỂM TRA, MEDIA, LỊCH SỬ) =====
    // URL: GET /content/sources/{id}?slot=&card=&skill=&type=&nos=&focus=
    // Nhập tay (manual) -> fillManualEntry() dựng lưới ô câu và form thẻ; kiểu cũ -> danh sách ô (slots)
    // Trả về view content/exam/source-detail.html
    @GetMapping("/sources/{id}") // ← gọi từ: templates/content/exam/composer.html dòng 58, templates/content/exam/library.html dòng 147, templates/content/exam/preview.html dòng 35, templates/content/exam/preview.html dòng 50 … (+8)
    public String sourceDetail(@PathVariable Long id, @RequestParam(required = false) String slot, // hàm sourceDetail: nguồn đề chi tiết (trả String)
                               @RequestParam(required = false) String card, // card = tham số query / form (không bắt buộc)
                               @RequestParam(required = false) String skill, // skill = tham số query / form (không bắt buộc)
                               @RequestParam(required = false) String type, // type = tham số query / form (không bắt buộc)
                               @RequestParam(required = false) List<Integer> nos, // nos = tham số query / form (không bắt buộc)
                               @RequestParam(required = false) Integer focus, // focus = tham số query / form (không bắt buộc)
                               HttpSession session, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền
        if (u == null) return denied(session); // → ContentExamController.denied() dòng 103
        // Nguồn đề
        ExamSource s;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ExamImportService.getSource(): ném lỗi nếu không có
            s = importService.getSource(id); // → ExamImportService.getSource() dòng 3616
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Không có -> về danh sách
            ra.addFlashAttribute("flashError", e.getMessage());
            return "redirect:/content/sources"; // chuyển hướng về /content/sources → ContentExamController.sources() dòng 356
        }
        // Thuộc tính chung (tiêu đề = tên nguồn đề)
        common(model, u, s.getName()); // → ContentExamController.common() dòng 109
        // Content Manager mở nguồn đề chưa kích hoạt và chưa có lần nhập -> tự mở tờ đề nhập tay
        if (Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole()) && s.getStatus() != SourceStatus.ACTIVE
                && importService.latestJob(id).isEmpty()) { // tiếp biểu thức của dòng trên → ExamImportService.latestJob() dòng 3622
            importService.startManual(id, Actor.of(u)); // gọi importService.startManual() → ExamImportService.startManual() dòng 2501 → Actor.of() dòng 20
        }
        // Lần nhập mới nhất
        Optional<ImportJob> job = importService.latestJob(id); // → ExamImportService.latestJob() dòng 3622
        // Các lỗi/cảnh báo hiện tại của lần nhập (ExamImportService.currentIssues)
        List<ImportIssue> issues = job.map(importService::currentIssues).orElse(List.of()); // → ExamImportService.currentIssues() dòng 2475
        // File media dùng chung của nguồn đề
        List<MediaAsset> media = importService.sharedMediaOf(id); // → ExamImportService.sharedMediaOf() dòng 3653
        // Nguồn đề
        model.addAttribute("source", s);
        // Lần nhập
        model.addAttribute("job", job.orElse(null));
        // Đã đưa vào ngân hàng chưa (lần nhập ACTIVATED)
        model.addAttribute("bankActivated", job.map(j -> j.getStatus() == ImportJobStatus.ACTIVATED).orElse(false));
        // Mọi vấn đề
        model.addAttribute("issues", issues);
        // Chỉ lỗi chặn
        model.addAttribute("errors", issues.stream().filter(ImportIssue::isError).toList()); // → ImportIssue.isError() dòng 32
        // Chỉ cảnh báo
        model.addAttribute("warnings", issues.stream().filter(i -> !i.isError()).toList());
        // Số lỗi
        model.addAttribute("errorCount", issues.stream().filter(ImportIssue::isError).count()); // → ImportIssue.isError() dòng 32
        // Số cảnh báo
        model.addAttribute("warningCount", issues.stream().filter(i -> !i.isError()).count());
        // File media
        model.addAttribute("media", media);
        // Số file âm thanh
        model.addAttribute("audioCount", media.stream().filter(m -> m.getKind() == MediaKind.AUDIO).count());
        // Số file ảnh
        model.addAttribute("imageCount", media.stream().filter(m -> m.getKind() == MediaKind.IMAGE).count());
        // Lịch sử các lần nhập
        model.addAttribute("history", importService.jobHistory(id)); // → ExamImportService.jobHistory() dòng 3628
        // Số câu của 1 đề đầy đủ theo khung
        model.addAttribute("fullCount", QuestionTypeCatalog.fullExamCount(s.getTrack())); // → QuestionTypeCatalog.fullExamCount() dòng 239
        // Lần nhập là nhập tay không
        boolean manual = job.map(importService::isManual).orElse(false); // → ExamImportService.isManual() dòng 2425
        model.addAttribute("manual", manual); // đưa "manual" sang view
        // Nhập tay -> dựng lưới ô câu + form thẻ
        if (manual) {
            try { // bắt lỗi cho khối lệnh bên dưới
                // fillManualEntry() bên dưới, với danh sách thẻ từ ExamImportService.cards()
                fillManualEntry(model, s, importService.cards(id), card, skill, type, nos, focus, issues); // → ContentExamController.fillManualEntry() dòng 2000 → ExamImportService.cards() dòng 2751
            } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
                // Lỗi -> về danh sách nguồn đề
                ra.addFlashAttribute("flashError", e.getMessage());
                return "redirect:/content/sources"; // chuyển hướng về /content/sources → ContentExamController.sources() dòng 356
            }
        }
        // Danh sách ô tờ đề kiểu cũ (nhập tay thì rỗng)
        List<ExamImportService.PaperSlot> slots = manual ? List.of() : importService.paper(id); // → ExamImportService.paper() dòng 2998
        if (manual) { // nếu manual
            // Không dùng lỗi theo tờ đề
            model.addAttribute("sheetIssues", List.of());
            // Nguồn đề đã kích hoạt -> hiện các câu đã tạo trong ngân hàng và đề nháp sinh từ nguồn này
            if (s.getStatus() == SourceStatus.ACTIVE) {
                model.addAttribute("createdQuestions", importService.questionsOf(id)); // đưa "createdQuestions" sang view (lấy từ importService.questionsOf()) → ExamImportService.questionsOf() dòng 3742
                model.addAttribute("createdWriting", importService.writingOf(id)); // đưa "createdWriting" sang view (lấy từ importService.writingOf()) → ExamImportService.writingOf() dòng 3748
                model.addAttribute("sourceExams", composer.library("DRAFT", null, null).stream() // đưa "sourceExams" sang view (lấy từ composer.library()) → ExamComposerService.library() dòng 107
                        .filter(e -> e.getSource() != null && e.getSource().getId().equals(id)).toList()); // lọc phần tử
            }
            // Trả về template content/exam/source-detail.html
            return "content/exam/source-detail"; // → templates/content/exam/source-detail.html
        }
        // Ô đang sửa: theo tham số slot, nếu không có thì ô đầu tiên chưa điền, rồi ô đầu tiên
        ExamImportService.PaperSlot edit = slots.stream().filter(p -> p.key().equals(slot)).findFirst()
                .orElseGet(() -> slots.stream().filter(p -> !p.filled()).findFirst().orElse(slots.isEmpty() ? null : slots.get(0))); // không có thì tạo giá trị mặc định
        // Vị trí ô đang sửa
        int at = edit == null ? -1 : slots.indexOf(edit);
        // Các ô
        model.addAttribute("slots", slots);
        // Ô đang sửa
        model.addAttribute("editSlot", edit);
        // Vị trí câu chuẩn của ô (Viết luôn thuộc TOPIK II)
        QuestionTypeDef slotType = edit == null || edit.writing()
                ? (edit == null ? null : QuestionTypeCatalog.resolve(Track.TOPIK_II, Skill.WRITING, edit.no()).orElse(null)) // tiếp biểu thức của dòng trên → QuestionTypeCatalog.resolve() dòng 205
                : QuestionTypeCatalog.resolve(s.getTrack(), edit.skill(), edit.no()).orElse(null); // tiếp biểu thức của dòng trên → QuestionTypeCatalog.resolve() dòng 205
        // Hướng dẫn tiếng Hàn của vị trí
        model.addAttribute("slotGuideKo", slotType == null ? "" : slotType.instructionKo());
        // Mã + tên vị trí
        model.addAttribute("slotGuideName", slotType == null ? "" : slotType.code() + " · " + slotType.name());
        // Dòng điểm của vị trí (QuestionPoints.line)
        model.addAttribute("slotGuidePoints", QuestionPoints.line(slotType)); // → QuestionPoints.line() dòng 16
        // Nhãn điểm
        model.addAttribute("slotGuideMark", QuestionPoints.mark(slotType)); // → QuestionPoints.mark() dòng 34
        // Ô trước
        model.addAttribute("prevKey", at > 0 ? slots.get(at - 1).key() : null);
        // Ô sau
        model.addAttribute("nextKey", at >= 0 && at + 1 < slots.size() ? slots.get(at + 1).key() : null);
        // Số ô đã điền
        model.addAttribute("filledSlots", slots.stream().filter(ExamImportService.PaperSlot::filled).count());
        // Lỗi chung của tờ đề (không gắn số câu, hoặc báo thiếu câu)
        model.addAttribute("sheetIssues", issues.stream()
                .filter(i -> i.no() == null || (i.message() != null && i.message().startsWith("Không đủ số câu"))) // lọc phần tử
                .toList()); // ra danh sách
        // Đã kích hoạt -> hiện câu đã tạo và đề nháp sinh từ nguồn này
        if (s.getStatus() == SourceStatus.ACTIVE) {
            model.addAttribute("createdQuestions", importService.questionsOf(id)); // đưa "createdQuestions" sang view (lấy từ importService.questionsOf()) → ExamImportService.questionsOf() dòng 3742
            model.addAttribute("createdWriting", importService.writingOf(id)); // đưa "createdWriting" sang view (lấy từ importService.writingOf()) → ExamImportService.writingOf() dòng 3748
            model.addAttribute("sourceExams", composer.library("DRAFT", null, null).stream() // đưa "sourceExams" sang view (lấy từ composer.library()) → ExamComposerService.library() dòng 107
                    .filter(e -> e.getSource() != null && e.getSource().getId().equals(id)).toList()); // lọc phần tử
        }
        // Trả về template content/exam/source-detail.html
        return "content/exam/source-detail"; // → templates/content/exam/source-detail.html
    }

    // ===== XEM TRƯỚC ĐỀ NHƯ HỌC VIÊN =====
    // URL: GET /content/sources/{id}/preview (nút "Xem đề")
    // Trả về view content/exam/preview.html
    @GetMapping("/sources/{id}/preview") // ← gọi từ: templates/content/exam/source-detail.html dòng 88, templates/content/exam/source-detail.html dòng 139, templates/content/exam/source-detail.html dòng 601
    public String previewPaper(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) { // hàm previewPaper: xem trước Paper (trả String)
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền
        if (u == null) return denied(session); // → ContentExamController.denied() dòng 103
        // Nguồn đề
        ExamSource s;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ExamImportService.getSource()
            s = importService.getSource(id); // → ExamImportService.getSource() dòng 3616
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Không có -> về danh sách
            ra.addFlashAttribute("flashError", e.getMessage());
            return "redirect:/content/sources"; // chuyển hướng về /content/sources → ContentExamController.sources() dòng 356
        }
        // Thuộc tính chung
        common(model, u, "Xem đề · " + s.getName()); // → ContentExamController.common() dòng 109
        // Chưa có lần nhập -> tự mở tờ đề nhập tay (giống sourceDetail)
        if (Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole()) && s.getStatus() != SourceStatus.ACTIVE
                && importService.latestJob(id).isEmpty()) { // tiếp biểu thức của dòng trên → ExamImportService.latestJob() dòng 3622
            importService.startManual(id, Actor.of(u)); // gọi importService.startManual() → ExamImportService.startManual() dòng 2501 → Actor.of() dòng 20
        }
        // Gọi ExamImportService.learnerBais(): các "bài" (nhóm câu) như học viên thấy
        List<ExamImportService.LearnerBai> bais = importService.learnerBais(id); // → ExamImportService.learnerBais() dòng 3039
        // Nguồn đề
        model.addAttribute("source", s);
        // Các bài
        model.addAttribute("bais", bais);
        // Danh sách câu cho trình làm bài (bỏ phần Viết)
        java.util.List<com.hottopik.dto.QuestionPlayerItem> playerQuestions = new java.util.ArrayList<>();
        for (var bai : bais) { // duyệt từng bai trong bais
            // Mỗi câu con của bài trắc nghiệm -> QuestionPlayerItem.preview()
            if (!bai.writing()) for (var ask : bai.asks()) {
                playerQuestions.add(com.hottopik.dto.QuestionPlayerItem.preview(bai, ask, id, playerQuestions.size())); // gọi playerQuestions.add()
            }
        }
        // Câu cho trình làm bài
        model.addAttribute("playerQuestions", playerQuestions);
        // Số bài Nghe
        model.addAttribute("listeningCount", bais.stream().filter(b -> b.skill() == Skill.LISTENING).count());
        // Số bài Đọc
        model.addAttribute("readingCount", bais.stream().filter(b -> b.skill() == Skill.READING).count());
        // Trả về template content/exam/preview.html
        return "content/exam/preview"; // → templates/content/exam/preview.html
    }

    // ===== NẠP ĐỀ TỪ EXCEL (TOÀN BỘ ĐỀ) =====
    // URL: POST /content/sources/{id}/excel (multipart file .xlsx)
    // ExamImportService.uploadExcel(): đọc file (ExamWorkbookParser), kiểm tra (ExamImportValidator), lưu ImportJob kèm lỗi/cảnh báo
    // Quay về /content/sources/{id}#paper với thông báo số câu đã đọc
    @PostMapping("/sources/{id}/excel")
    public String uploadExcel(@PathVariable Long id, @RequestParam("file") MultipartFile file, // hàm uploadExcel: tải lên Excel (trả String)
                              HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Trang chi tiết nguồn đề
        String back = "/content/sources/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.uploadExcel()
            ImportJob job = importService.uploadExcel(id, file, actor); // → ExamImportService.uploadExcel() dòng 233
            if (job.getErrorCount() > 0) { // nếu job.getErrorCount() > 0
                // Còn lỗi chặn -> thông báo dạng info
                ra.addFlashAttribute("flashInfo", "Đã đọc " + job.getMcqRows() + " câu trắc nghiệm, " + job.getWritingRows()
                        + " câu Viết: còn " + job.getErrorCount() + " lỗi cần sửa."); // tiếp biểu thức của dòng trên
            } else { // trường hợp còn lại
                // Không lỗi chặn (có thể có cảnh báo)
                ra.addFlashAttribute("flashOk", "Đã đọc " + job.getMcqRows() + " câu trắc nghiệm, " + job.getWritingRows()
                        + " câu Viết: không có lỗi chặn" + (job.getWarningCount() > 0 ? ", " + job.getWarningCount() + " cảnh báo." : ".")); // tiếp biểu thức của dòng trên
            }
            // Quay lại tờ đề
            return "redirect:" + back + "#paper";
        });
    }

    // ===== NẠP EXCEL CHO 1 KỸ NĂNG =====
    // URL: POST /content/sources/{id}/excel/skill (skill, file)
    @PostMapping("/sources/{id}/excel/skill")
    public String uploadSkillExcel(@PathVariable Long id, @RequestParam Skill skill, // hàm uploadSkillExcel: tải lên kỹ năng Excel (trả String)
                                   @RequestParam("file") MultipartFile file, // file = tham số query / form
                                   HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Trang chi tiết nguồn đề
        String back = "/content/sources/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.uploadSkillExcel(): chỉ thay phần của kỹ năng này
            ImportJob job = importService.uploadSkillExcel(id, skill, file, actor); // → ExamImportService.uploadSkillExcel() dòng 275
            if (job.getErrorCount() > 0) { // nếu job.getErrorCount() > 0
                // Còn lỗi
                ra.addFlashAttribute("flashInfo", "Đã nạp file kỹ năng " + skill.getLabel() + ": hiện có "
                        + job.getMcqRows() + " câu trắc nghiệm, " + job.getWritingRows() // tiếp biểu thức của dòng trên
                        + " câu Viết (còn " + job.getErrorCount() + " lỗi cần sửa)."); // tiếp biểu thức của dòng trên
            } else { // trường hợp còn lại
                // Không lỗi chặn
                ra.addFlashAttribute("flashOk", "Đã nạp file kỹ năng " + skill.getLabel() + ": hiện có "
                        + job.getMcqRows() + " câu trắc nghiệm, " + job.getWritingRows() // tiếp biểu thức của dòng trên
                        + " câu Viết (không có lỗi chặn" + (job.getWarningCount() > 0 ? ", " + job.getWarningCount() + " cảnh báo." : ").")); // tiếp biểu thức của dòng trên
            }
            // Quay lại tờ đề ở đúng kỹ năng
            return "redirect:" + back + "?skill=" + skill.name() + "#paper";
        });
    }

    // ===== API: KIỂM TRA TRƯỚC FILE EXCEL (CHƯA LƯU) =====
    // URL: POST /content/sources/{id}/excel/pre-check (file, skill) -> JSON báo cáo + token để xác nhận
    @PostMapping(value = "/sources/{id}/excel/pre-check", produces = MediaType.APPLICATION_JSON_VALUE)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> preCheckExcel(@PathVariable Long id, // hàm preCheckExcel: pre kiểm tra Excel (trả ResponseEntity<?>)
                                           @RequestParam("file") MultipartFile file, // file = tham số query / form
                                           @RequestParam(value = "skill", required = false) Skill skill, // skill = tham số query / form (không bắt buộc)
                                           HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO u = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải Content Manager -> HTTP 403
        if (u == null || !Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("ok", false, "message", "Bạn không có quyền quản lý nội dung.")); // trả ResponseEntity.status(HttpStatus.FORBIDDEN).body(…
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ExamImportService.preCheckExcel(): đọc + kiểm tra, lưu tạm, trả báo cáo
            ExamImportService.ImportPreCheckReport report = importService.preCheckExcel(id, skill, file, Actor.of(u)); // → ExamImportService.preCheckExcel() dòng 378 → Actor.of() dòng 20
            // HTTP 200 kèm báo cáo
            return ResponseEntity.ok(report);
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi nghiệp vụ -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khác -> HTTP 500
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("ok", false, "message", "Lỗi đọc file: " + e.getMessage()));
        }
    }

    // ===== API: XÁC NHẬN NHẬP EXCEL ĐÃ KIỂM TRA =====
    // URL: POST /content/sources/{id}/excel/confirm (token từ pre-check)
    @PostMapping(value = "/sources/{id}/excel/confirm", produces = MediaType.APPLICATION_JSON_VALUE)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> confirmImportExcel(@PathVariable Long id, // hàm confirmImportExcel: xác nhận nhập Excel (trả ResponseEntity<?>)
                                                @RequestParam("token") String token, // token = tham số query / form
                                                HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO u = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải Content Manager -> HTTP 403
        if (u == null || !Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("ok", false, "message", "Bạn không có quyền quản lý nội dung.")); // trả ResponseEntity.status(HttpStatus.FORBIDDEN).body(…
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ExamImportService.confirmImport(): ghi dữ liệu tạm theo token vào nguồn đề
            ExamImportService.ConfirmResult result = importService.confirmImport(id, token, Actor.of(u)); // → ExamImportService.confirmImport() dòng 680 → Actor.of() dòng 20
            // Kỹ năng đã nhập (null = cả đề)
            Skill skill = result.skill();
            // Tổng số câu đã nhập
            int total = result.totalRows();
            // Nhãn kỹ năng
            String skillLabel = skill != null ? skill.getLabel() : "toàn bộ đề";
            // Thông báo
            String msg = "Đã nhập thành công " + total + " câu (" + skillLabel + ") vào hệ thống.";
            // Trang để JS chuyển tới
            String redirectUrl = "/content/sources/" + id + (skill != null ? ("?skill=" + skill.name()) : "") + "#paper";
            // HTTP 200 kèm kết quả
            return ResponseEntity.ok(Map.of(
                    "ok", true, // tiếp chuỗi của dòng trên
                    "message", msg, // tiếp chuỗi của dòng trên
                    "count", total, // tiếp chuỗi của dòng trên
                    "skill", skill != null ? skill.name() : "", // tiếp chuỗi của dòng trên
                    "redirectUrl", redirectUrl // tiếp chuỗi của dòng trên
            ));
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi nghiệp vụ -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khác -> HTTP 500
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("ok", false, "message", "Lỗi khi nhập đề: " + e.getMessage()));
        }
    }

    // ===== API: HỦY NHẬP EXCEL (XÓA DỮ LIỆU TẠM) =====
    // URL: POST /content/sources/{id}/excel/cancel (token)
    @PostMapping(value = "/sources/{id}/excel/cancel", produces = MediaType.APPLICATION_JSON_VALUE)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> cancelImportExcel(@PathVariable Long id, // hàm cancelImportExcel: cancel nhập Excel (trả ResponseEntity<?>)
                                               @RequestParam("token") String token, // token = tham số query / form
                                               HttpSession session) { // session = phiên đăng nhập (session)
        // Gọi ExamImportService.cancelTempImport(): bỏ dữ liệu tạm theo token
        importService.cancelTempImport(token); // → ExamImportService.cancelTempImport() dòng 1384
        // HTTP 200
        return ResponseEntity.ok(Map.of("ok", true));
    }

    // ===== API: KIỂM TRA TRƯỚC GÓI AUDIO NGHE HÀNG LOẠT =====
    // URL: POST /content/sources/{id}/listening/bulk-audio/pre-check (file)
    @PostMapping(value = "/sources/{id}/listening/bulk-audio/pre-check", produces = MediaType.APPLICATION_JSON_VALUE)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> preCheckBulkAudio(@PathVariable Long id, // hàm preCheckBulkAudio: pre kiểm tra Bulk âm thanh (trả ResponseEntity<?>)
                                               @RequestParam("file") MultipartFile file, // file = tham số query / form
                                               HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO u = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải Content Manager -> HTTP 403
        if (u == null || !Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("ok", false, "message", "Bạn không có quyền quản lý nội dung.")); // trả ResponseEntity.status(HttpStatus.FORBIDDEN).body(…
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ExamImportService.preCheckBulkAudio(): đọc gói, ghép file audio với câu, trả báo cáo + token
            ExamImportService.BulkAudioPreCheckReport report = importService.preCheckBulkAudio(id, file, Actor.of(u)); // → ExamImportService.preCheckBulkAudio() dòng 1660 → Actor.of() dòng 20
            // HTTP 200
            return ResponseEntity.ok(report);
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi nghiệp vụ -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khác -> HTTP 500
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("ok", false, "message", "Lỗi kiểm tra file audio: " + e.getMessage()));
        }
    }

    // ===== API: XÁC NHẬN LƯU GÓI AUDIO NGHE =====
    // URL: POST /content/sources/{id}/listening/bulk-audio/confirm (token)
    @PostMapping(value = "/sources/{id}/listening/bulk-audio/confirm", produces = MediaType.APPLICATION_JSON_VALUE)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> confirmBulkAudio(@PathVariable Long id, // hàm confirmBulkAudio: xác nhận Bulk âm thanh (trả ResponseEntity<?>)
                                              @RequestParam("token") String token, // token = tham số query / form
                                              HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO u = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải Content Manager -> HTTP 403
        if (u == null || !Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("ok", false, "message", "Bạn không có quyền quản lý nội dung.")); // trả ResponseEntity.status(HttpStatus.FORBIDDEN).body(…
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ExamImportService.confirmBulkAudio(): lưu audio vào kho media và gắn vào câu
            ExamImportService.BulkAudioConfirmResult result = importService.confirmBulkAudio(id, token, Actor.of(u)); // → ExamImportService.confirmBulkAudio() dòng 1849 → Actor.of() dòng 20
            // HTTP 200
            return ResponseEntity.ok(result);
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi nghiệp vụ -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khác -> HTTP 500
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("ok", false, "message", "Lỗi khi lưu audio: " + e.getMessage()));
        }
    }

    // ===== API: HỦY GÓI AUDIO NGHE =====
    // URL: POST /content/sources/{id}/listening/bulk-audio/cancel (token)
    @PostMapping(value = "/sources/{id}/listening/bulk-audio/cancel", produces = MediaType.APPLICATION_JSON_VALUE)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> cancelBulkAudio(@PathVariable Long id, // hàm cancelBulkAudio: cancel Bulk âm thanh (trả ResponseEntity<?>)
                                             @RequestParam("token") String token, // token = tham số query / form
                                             HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO u = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải Content Manager -> HTTP 403
        if (u == null || !Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("ok", false, "message", "Bạn không có quyền quản lý nội dung.")); // trả ResponseEntity.status(HttpStatus.FORBIDDEN).body(…
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ExamImportService.cancelBulkAudio(): bỏ dữ liệu tạm
            importService.cancelBulkAudio(token); // → ExamImportService.cancelBulkAudio() dòng 1987
            // HTTP 200
            return ResponseEntity.ok(Map.of("ok", true));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> vẫn HTTP 200 nhưng ok = false
            return ResponseEntity.ok(Map.of("ok", false, "message", e.getMessage()));
        }
    }

    // ===== XỬ LÝ LỖI FILE TẢI LÊN CHO CONTROLLER NÀY =====
    // Spring gọi khi request multipart lỗi (vd vượt 300 MB) -> trả JSON HTTP 400
    @ExceptionHandler(MultipartException.class)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> handleMultipartException(MultipartException ex) { // hàm handleMultipartException: handle Multipart Exception (trả ResponseEntity<?>)
        // Tiền tố thông báo
        String msg = "Không thể xử lý file tải lên: ";
        // Nguyên nhân gốc
        Throwable root = ex.getRootCause();
        if (ex instanceof MaxUploadSizeExceededException || (root != null && root.getMessage() != null && root.getMessage().toLowerCase().contains("size"))) { // nếu ex instanceof MaxUploadSizeExceededException hoặc (root có giá trị và…
            // Vượt dung lượng
            msg = "Kích thước file tải lên vượt quá giới hạn tối đa cho phép (300 MB).";
        } else if (root != null && root.getMessage() != null && !root.getMessage().isBlank()) { // ngược lại, nếu root có giá trị và root.getMessage() có giá trị và !root.getMessage()…
            // Có thông điệp gốc
            msg += root.getMessage();
        } else { // trường hợp còn lại
            // Dùng thông điệp ngoại lệ
            msg += ex.getMessage();
        }
        // HTTP 400
        return ResponseEntity.badRequest().body(Map.of("ok", false, "message", msg));
    }

    // ===== API: TẢI 1 FILE MEDIA LÊN NGAY TRONG FORM (DÁN/CHỌN ẢNH, AUDIO) =====
    // URL: POST /content/sources/{id}/media/inline (files) -> JSON {filename, kind, url}
    @PostMapping(value = "/sources/{id}/media/inline", produces = MediaType.APPLICATION_JSON_VALUE)
    // Trả JSON
    @ResponseBody
    public Map<String, Object> uploadInline(@PathVariable Long id, @RequestParam("files") List<MultipartFile> files, // hàm uploadInline: tải lên Inline (trả Map<String, Object>)
                                            HttpSession session) throws IOException { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO u = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Không phải Content Manager
        if (u == null || !Actor.ROLE_CONTENT.equalsIgnoreCase(u.getRole())) {
            return Map.of("ok", false, "message", "Bạn không có quyền tải file."); // trả Map.of("ok", false, "message", "Bạn không có quyề…
        }
        // Gọi ExamImportService.uploadMedia(): lưu file, trả số file nhận và danh sách bị từ chối
        ExamImportService.MediaUploadReport report = importService.uploadMedia(id, files, Actor.of(u)); // → ExamImportService.uploadMedia() dòng 1997 → Actor.of() dòng 20
        // Không lưu được file nào -> báo lý do
        if (report.stored() < 1) {
            String message = report.rejected().isEmpty() ? "Không nhận được file." : String.join("; ", report.rejected()); // message = kết quả report.rejected()
            return Map.of("ok", false, "message", message); // trả Map.of("ok", false, "message", message)
        }
        // Tên file chuẩn hóa (MediaStorageService.baseName)
        String filename = MediaStorageService.baseName(files.get(0).getOriginalFilename()); // → MediaStorageService.baseName() dòng 205
        // Là audio không
        boolean audio = MediaStorageService.isAudio(filename); // → MediaStorageService.isAudio() dòng 222
        // Link xem file qua endpoint media() bên dưới
        String url = "/content/media/" + id + "/"
                + java.net.URLEncoder.encode(filename, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"); // tiếp biểu thức của dòng trên
        // Kết quả
        return Map.of("ok", true, "filename", filename, "kind", audio ? "AUDIO" : "IMAGE", "url", url);
    }

    // ===== TẢI NHIỀU FILE MEDIA (FORM) =====
    // URL: POST /content/sources/{id}/media (files)
    @PostMapping("/sources/{id}/media")
    public String uploadMedia(@PathVariable Long id, @RequestParam("files") List<MultipartFile> files, // hàm uploadMedia: tải lên media (trả String)
                              HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Trang chi tiết nguồn đề
        String back = "/content/sources/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.uploadMedia()
            ExamImportService.MediaUploadReport r = importService.uploadMedia(id, files, actor); // → ExamImportService.uploadMedia() dòng 1997
            // Thông báo số file đã lưu (+ file bị từ chối)
            ra.addFlashAttribute(r.rejected().isEmpty() ? "flashOk" : "flashInfo", "Đã lưu " + r.stored() + " file."
                    + (r.rejected().isEmpty() ? "" : " Không nhận: " + String.join("; ", r.rejected()))); // tiếp biểu thức của dòng trên
            // Quay lại phần media
            return "redirect:" + back + "#media";
        });
    }

    // ===== XÓA 1 FILE MEDIA =====
    // URL: POST /content/sources/{id}/media/{mediaId}/delete
    @PostMapping("/sources/{id}/media/{mediaId}/delete")
    public String deleteMedia(@PathVariable Long id, @PathVariable Long mediaId, HttpSession session, RedirectAttributes ra) { // hàm deleteMedia: xóa media (trả String)
        // Trang chi tiết nguồn đề
        String back = "/content/sources/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.deleteMedia()
            importService.deleteMedia(id, mediaId, actor); // → ExamImportService.deleteMedia() dòng 2148
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã xoá file.");
            // Quay lại phần công cụ
            return "redirect:" + back + "#tools";
        });
    }

    // ===== XÓA NHIỀU FILE MEDIA ĐÃ CHỌN =====
    // URL: POST /content/sources/{id}/media/delete-batch (mediaIds)
    @PostMapping("/sources/{id}/media/delete-batch") // ← gọi từ: templates/content/exam/source-detail.html dòng 911
    public String deleteMediaBatch(@PathVariable Long id, // hàm deleteMediaBatch: xóa media Batch (trả String)
                                   @RequestParam(value = "mediaIds", required = false) List<Long> mediaIds, // mediaIds = tham số query / form (không bắt buộc)
                                   HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Trang chi tiết nguồn đề
        String back = "/content/sources/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.deleteMediaBatch(): trả số file đã xóa
            int count = importService.deleteMediaBatch(id, mediaIds, actor); // → ExamImportService.deleteMediaBatch() dòng 2178
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã xoá " + count + " file đính kèm.");
            // Quay lại phần công cụ
            return "redirect:" + back + "#tools";
        });
    }

    // ===== XÓA TOÀN BỘ FILE MEDIA =====
    // URL: POST /content/sources/{id}/media/delete-all
    @PostMapping("/sources/{id}/media/delete-all")
    public String deleteAllMedia(@PathVariable Long id, HttpSession session, RedirectAttributes ra) { // hàm deleteAllMedia: xóa tất cả media (trả String)
        // Trang chi tiết nguồn đề
        String back = "/content/sources/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.deleteAllMedia()
            int count = importService.deleteAllMedia(id, actor); // → ExamImportService.deleteAllMedia() dòng 2213
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã xoá toàn bộ " + count + " file đính kèm.");
            // Quay lại phần công cụ
            return "redirect:" + back + "#tools";
        });
    }

    // ===== API: BỎ AUDIO KHỎI 1 THẺ CÂU =====
    // URL: POST /content/sources/{id}/media/clear-card-audio (filename, cardId)
    @PostMapping(value = "/sources/{id}/media/clear-card-audio", produces = MediaType.APPLICATION_JSON_VALUE)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> clearCardAudio(@PathVariable Long id, // hàm clearCardAudio: xóa trống thẻ âm thanh (trả ResponseEntity<?>)
                                            @RequestParam String filename, // filename = tham số query / form
                                            @RequestParam(required = false) String cardId, // cardId = tham số query / form (không bắt buộc)
                                            HttpSession session) { // session = phiên đăng nhập (session)
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền -> HTTP 403
        if (u == null) return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("ok", false));
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ExamImportService.clearCardAudio(): bỏ audio khỏi thẻ; trả true nếu file media cũng bị xóa
            boolean deleted = importService.clearCardAudio(id, cardId, filename, Actor.of(u)); // → ExamImportService.clearCardAudio() dòng 2307 → Actor.of() dòng 20
            // HTTP 200
            return ResponseEntity.ok(Map.of("ok", true, "deletedMedia", deleted));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> ok = false
            return ResponseEntity.ok(Map.of("ok", false, "message", e.getMessage()));
        }
    }

    // ===== KIỂM TRA LẠI NGUỒN ĐỀ =====
    // URL: POST /content/sources/{id}/validate (nút "Kiểm tra lại")
    @PostMapping("/sources/{id}/validate")
    public String revalidate(@PathVariable Long id, HttpSession session, RedirectAttributes ra) { // hàm revalidate: revalidate (trả String)
        // Trang chi tiết nguồn đề
        String back = "/content/sources/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.revalidate(): chạy lại bộ kiểm tra, cập nhật số lỗi/cảnh báo
            ImportJob job = importService.revalidate(id, actor); // → ExamImportService.revalidate() dòng 2351
            // Thông báo kết quả
            ra.addFlashAttribute(job.getErrorCount() > 0 ? "flashInfo" : "flashOk",
                    "Đã kiểm tra lại: " + job.getErrorCount() + " lỗi, " + job.getWarningCount() + " cảnh báo."); // tiếp chuỗi của dòng trên
            // Quay lại phần kiểm tra
            return "redirect:" + back + "#check";
        });
    }

    // ===== KÍCH HOẠT NGUỒN ĐỀ VÀO NGÂN HÀNG CÂU HỎI =====
    // URL: POST /content/sources/{id}/activate (nút "Kích hoạt vào ngân hàng", khi đã 0 lỗi chặn)
    // ExamImportService.activate(): tạo câu trong dbo.questions, đề Viết trong dbo.writing_prompts,
    // đổi nguồn đề sang ACTIVE và tạo đề nháp trong thư viện nếu đủ số câu
    // Có đề -> /content/exams/{examId}; không -> quay lại nguồn đề
    @PostMapping("/sources/{id}/activate") // ← gọi từ: templates/content/exam/source-detail.html dòng 153, templates/content/exam/source-detail.html dòng 615
    public String activate(@PathVariable Long id, HttpSession session, RedirectAttributes ra) { // hàm activate: activate (trả String)
        // Trang chi tiết nguồn đề
        String back = "/content/sources/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.activate(): trả số câu, số đề Viết, id đề (nếu tạo)
            ExamImportService.ActivationResult r = importService.activate(id, actor); // → ExamImportService.activate() dòng 3320
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã đưa " + r.questionCount() + " câu và " + r.writingCount()
                    + " đề Viết vào ngân hàng" + (r.examId() != null ? ". Đề đã mở trong thư viện, kích hoạt để phát hành." : ".")); // tiếp biểu thức của dòng trên
            // Có đề -> mở trình soạn đề; không -> quay lại nguồn đề
            return r.examId() != null ? "redirect:/content/exams/" + r.examId() : "redirect:" + back;
        });
    }

    // ===== ĐỔI TRẠNG THÁI NGUỒN ĐỀ (BẢN NHÁP / ĐÃ KÍCH HOẠT) =====
    // URL: POST /content/sources/{id}/status (status, back)
    // Chuyển sang ACTIVE khi chưa từng kích hoạt -> gọi activate() ở trên
    @PostMapping("/sources/{id}/status") // ← gọi từ: templates/content/exam/source-detail.html dòng 96, templates/content/exam/source-detail.html dòng 112, templates/content/exam/sources.html dòng 125
    public String updateSourceStatus(@PathVariable Long id, @RequestParam SourceStatus status, // hàm updateSourceStatus: cập nhật nguồn đề trạng thái (trả String)
                                     @RequestParam(required = false) String back, // back = tham số query / form (không bắt buộc)
                                     HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Muốn ACTIVE mà lần nhập mới nhất chưa ACTIVATED (hoặc chưa có) -> chạy luồng kích hoạt
        if (status == SourceStatus.ACTIVE
                && importService.latestJob(id).map(j -> j.getStatus() != ImportJobStatus.ACTIVATED).orElse(true)) { // tiếp biểu thức của dòng trên → ExamImportService.latestJob() dòng 3622
            return activate(id, session, ra); // trả activate(id, session, ra) → ContentExamController.activate() dòng 1212
        }
        // Trang quay về (mặc định danh sách nguồn đề)
        String target = (back != null && !back.isBlank()) ? back : "/content/sources";
        // mutate(): chỉ Content Manager
        return mutate(session, ra, target, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.updateSourceStatus()
            importService.updateSourceStatus(id, status, actor); // → ExamImportService.updateSourceStatus() dòng 3755
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã đổi trạng thái nguồn đề thành: "
                    + (status == SourceStatus.ACTIVE ? "Đã kích hoạt" : "Bản nháp")); // tiếp biểu thức của dòng trên
            // Quay về trang trước
            return "redirect:" + target;
        });
    }

    // ===== XÓA NGUỒN ĐỀ NHÁP =====
    // URL: POST /content/sources/{id}/delete
    @PostMapping("/sources/{id}/delete") // ← gọi từ: templates/content/exam/source-detail.html dòng 1068, templates/content/exam/sources.html dòng 153
    public String deleteSource(@PathVariable Long id, HttpSession session, RedirectAttributes ra) { // hàm deleteSource: xóa nguồn đề (trả String)
        // mutate(): chỉ Content Manager
        return mutate(session, ra, "/content/sources/" + id, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamImportService.deleteDraftSource(): chỉ xóa được nguồn đề nháp
            importService.deleteDraftSource(id, actor); // → ExamImportService.deleteDraftSource() dòng 3587
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã xoá nguồn đề nháp.");
            // Về danh sách
            return "redirect:/content/sources"; // → ContentExamController.sources() dòng 356
        });
    }

    // ===== TẢI FILE EXCEL MẪU NHẬP ĐỀ =====
    // URL: GET /content/import-template?track=&skill=
    // Có track + skill -> mẫu 1 kỹ năng; không -> mẫu toàn bộ đề (mặc định TOPIK II)
    @GetMapping("/import-template")
    public ResponseEntity<byte[]> template(@RequestParam(required = false) Track track, // hàm template: mẫu (trả ResponseEntity<byte[]>)
                                           @RequestParam(required = false) Skill skill, // skill = tham số query / form (không bắt buộc)
                                           HttpSession session) throws IOException { // session = phiên đăng nhập (session)
        // Không có quyền xem -> HTTP 403
        if (viewer(session) == null) return ResponseEntity.status(403).build(); // → ContentExamController.viewer() dòng 92
        // Mẫu 1 kỹ năng
        if (track != null && skill != null) {
            // Nhãn kỹ năng trong tên file
            String skillTag = switch (skill) {
                case LISTENING -> "Nghe"; // trường hợp LISTENING
                case READING -> "Doc"; // trường hợp READING
                case WRITING -> "Viet"; // trường hợp WRITING
            };
            // Tên file
            String filename = "HotTopik_Mau_" + track.name() + "_" + skillTag + ".xlsx";
            // HTTP 200 kèm file do ExamTemplateBuilder.buildSkillTemplate() tạo
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment() // gắn header
                            .filename(filename, StandardCharsets.UTF_8).build().toString()) // gọi tiếp filename()
                    .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) // gắn kiểu nội dung
                    .body(ExamTemplateBuilder.buildSkillTemplate(track, skill)); // gắn nội dung response → ExamTemplateBuilder.buildSkillTemplate() dòng 148
        }
        // Khung cho mẫu toàn bộ (mặc định TOPIK II)
        Track t = track != null ? track : Track.TOPIK_II;
        // Tên file
        String filename = "HotTopik_Mau_Toan_Bo_" + t.name() + ".xlsx";
        // HTTP 200 kèm file do ExamTemplateBuilder.buildFullTemplate() tạo
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment() // gắn header
                        .filename(filename, StandardCharsets.UTF_8).build().toString()) // gọi tiếp filename()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) // gắn kiểu nội dung
                .body(ExamTemplateBuilder.buildFullTemplate(t)); // gắn nội dung response → ExamTemplateBuilder.buildFullTemplate() dòng 240
    }

    // ===== TẢI FILE EXCEL MẪU 1 KỸ NĂNG THEO KHUNG CỦA NGUỒN ĐỀ =====
    // URL: GET /content/sources/{id}/template?skill=
    @GetMapping("/sources/{id}/template") // ← gọi từ: templates/content/exam/source-detail.html dòng 197, templates/content/exam/source-detail.html dòng 688
    public ResponseEntity<byte[]> sourceTemplate(@PathVariable Long id, // hàm sourceTemplate: mẫu nguồn (trả ResponseEntity<byte[]>)
                                                 @RequestParam Skill skill, // skill = tham số query / form
                                                 HttpSession session) throws IOException { // session = phiên đăng nhập (session)
        // Không có quyền xem -> HTTP 403
        if (viewer(session) == null) return ResponseEntity.status(403).build(); // → ContentExamController.viewer() dòng 92
        // Nguồn đề (lấy khung TOPIK I/II)
        ExamSource source = importService.getSource(id); // → ExamImportService.getSource() dòng 3616
        // Nhãn kỹ năng trong tên file
        String skillTag = switch (skill) {
            case LISTENING -> "Nghe"; // trường hợp LISTENING
            case READING -> "Doc"; // trường hợp READING
            case WRITING -> "Viet"; // trường hợp WRITING
        };
        // Tên file
        String filename = "HotTopik_Mau_" + source.getTrack().name() + "_" + skillTag + ".xlsx";
        // HTTP 200 kèm file
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment() // gắn header
                        .filename(filename, StandardCharsets.UTF_8).build().toString()) // gọi tiếp filename()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) // gắn kiểu nội dung
                .body(ExamTemplateBuilder.buildSkillTemplate(source.getTrack(), skill)); // gắn nội dung response → ExamTemplateBuilder.buildSkillTemplate() dòng 148
    }

    // ===== TẢI FILE EXCEL MẪU TOÀN BỘ ĐỀ THEO KHUNG CỦA NGUỒN ĐỀ =====
    // URL: GET /content/sources/{id}/template-full
    @GetMapping("/sources/{id}/template-full") // ← gọi từ: templates/content/exam/source-detail.html dòng 142, templates/content/exam/source-detail.html dòng 604
    public ResponseEntity<byte[]> sourceFullTemplate(@PathVariable Long id, // hàm sourceFullTemplate: nguồn đề Full file mẫu (trả ResponseEntity<byte[]>)
                                                     HttpSession session) throws IOException { // session = phiên đăng nhập (session)
        // Không có quyền xem -> HTTP 403
        if (viewer(session) == null) return ResponseEntity.status(403).build(); // → ContentExamController.viewer() dòng 92
        // Nguồn đề
        ExamSource source = importService.getSource(id); // → ExamImportService.getSource() dòng 3616
        // Tên file
        String filename = "HotTopik_Mau_Toan_Bo_" + source.getTrack().name() + ".xlsx";
        // HTTP 200 kèm file
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment() // gắn header
                        .filename(filename, StandardCharsets.UTF_8).build().toString()) // gọi tiếp filename()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) // gắn kiểu nội dung
                .body(ExamTemplateBuilder.buildFullTemplate(source.getTrack())); // gắn nội dung response → ExamTemplateBuilder.buildFullTemplate() dòng 240
    }

    // ===== PHÁT FILE MEDIA (ẢNH / AUDIO) CỦA NGUỒN ĐỀ =====
    // URL: GET /content/media/{sourceId}/{filename} (thẻ <img>/<audio> trong các trang Content); hỗ trợ header Range để tua audio
    @GetMapping({"/media/{sourceId}/{filename:.+}", "/media/{sourceId}/**"}) // ← gọi từ: templates/content/exam/preview.html dòng 78, templates/content/exam/preview.html dòng 101, templates/content/exam/preview.html dòng 108, templates/content/exam/preview.html dòng 115 … (+22)
    public void media(@PathVariable Long sourceId, // hàm media: media
                      @PathVariable(required = false) String filename, // filename = lấy từ đường dẫn URL (không bắt buộc)
                      @RequestHeader(value = "Range", required = false) String range, // range = đọc từ header HTTP (không bắt buộc)
                      jakarta.servlet.http.HttpServletRequest request, // request = request HTTP
                      HttpSession session, HttpServletResponse response) throws IOException { // session = phiên đăng nhập (session); response = response HTTP
        // Không có quyền xem -> HTTP 403
        if (viewer(session) == null) { // → ContentExamController.viewer() dòng 92
            response.sendError(HttpServletResponse.SC_FORBIDDEN); // gọi response.sendError()
            return; // kết thúc hàm
        }
        // Tên file có dấu "/" (khớp mẫu "/**") -> cắt tên file từ URI
        if (filename == null || filename.isBlank()) {
            String uri = request.getRequestURI(); // uri = kết quả request.getRequestURI()
            String prefix = "/content/media/" + sourceId + "/"; // prefix = "/content/media/" + sourceId + "/"
            int idx = uri.indexOf(prefix); // idx = kết quả uri.indexOf()
            if (idx >= 0) { // nếu idx >= 0
                filename = uri.substring(idx + prefix.length()); // cập nhật filename
            }
        }
        // Gọi ExamImportService.findMedia(): bản ghi media theo nguồn đề + tên file
        Optional<MediaAsset> a = importService.findMedia(sourceId, filename); // → ExamImportService.findMedia() dòng 3662
        // Không có -> HTTP 404
        if (a.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND); // gọi response.sendError()
            return; // kết thúc hàm
        }
        // Đường dẫn file trên đĩa
        Path p = importService.mediaPath(a.get()); // → ExamImportService.mediaPath() dòng 3715
        // File không tồn tại -> HTTP 404
        if (!Files.exists(p)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND); // gọi response.sendError()
            return; // kết thúc hàm
        }
        // MediaResponses.play(): ghi file ra response (đúng Content-Type, hỗ trợ Range)
        MediaResponses.play(p, filename, a.get().getKind(), range, response); // → MediaResponses.play() dòng 41
    }

    // ------------------------------------------------------------------ thư viện đề

    // ===== TRANG THƯ VIỆN ĐỀ =====
    // URL: GET /content/exams?tab=PUBLISHED|DRAFT|...&kind=&track=&page= (menu "Thư viện đề")
    // Trả về view content/exam/library.html
    @GetMapping("/exams") // ← gọi từ: templates/admin/vocabulary.html dòng 123, templates/content/dashboard.html dòng 107, templates/content/exam/composer.html dòng 38, templates/content/exam/library.html dòng 43 … (+14)
    public String library(@RequestParam(defaultValue = "PUBLISHED") String tab, // hàm library: library (trả String)
                          @RequestParam(required = false) ExamKind kind, // kind = tham số query / form (không bắt buộc)
                          @RequestParam(required = false) Track track, // track = tham số query / form (không bắt buộc)
                          @RequestParam(defaultValue = "0") int page, // page = tham số query / form (mặc định 0)
                          HttpSession session, Model model) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền
        if (u == null) return denied(session); // → ContentExamController.denied() dòng 103
        // Thuộc tính chung
        common(model, u, "Thư viện đề"); // → ContentExamController.common() dòng 109
        // Gọi ExamComposerService.library() rồi phân trang 10 dòng
        Page<Exam> examPage = paginate(composer.library(tab, kind, track), page, LIST_PAGE_SIZE); // → ContentExamController.paginate() dòng 334 → ExamComposerService.library() dòng 107
        // Tab đang chọn
        model.addAttribute("tab", tab);
        // Loại đề lọc
        model.addAttribute("kind", kind);
        // Khung lọc
        model.addAttribute("track", track);
        // Các đề của trang
        model.addAttribute("exams", examPage.getContent());
        // Thông tin phân trang
        model.addAttribute("examPage", examPage);
        // Số đề theo từng tab
        model.addAttribute("counts", composer.libraryCounts()); // → ExamComposerService.libraryCounts() dòng 124
        // Trả về template content/exam/library.html
        return "content/exam/library"; // → templates/content/exam/library.html
    }

    // ===== TẠO ĐỀ NHÁP TRỐNG =====
    // URL: POST /content/exams (track)
    @PostMapping("/exams") // ← gọi từ: templates/content/exam/library.html dòng 59, templates/content/exam/library.html dòng 62
    public String createExam(@RequestParam Track track, HttpSession session, RedirectAttributes ra) { // hàm createExam: tạo đề thi (trả String)
        // mutate(): chỉ Content Manager
        return mutate(session, ra, "/content/exams", actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamComposerService.createDraft(): tạo đề nháp theo khung
            Exam e = composer.createDraft(track, actor); // → ExamComposerService.createDraft() dòng 148
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã tạo " + e.getName() + " (nháp).");
            // Mở trình soạn đề
            return "redirect:/content/exams/" + e.getId(); // → ContentExamController.library() dòng 1397
        });
    }

    // ===== TRÌNH SOẠN ĐỀ =====
    // URL: GET /content/exams/{id} (bấm 1 đề trong thư viện)
    // Trả về view content/exam/composer.html
    @GetMapping("/exams/{id}") // ← gọi từ: templates/content/exam/composer.html dòng 43, templates/content/exam/composer.html dòng 416, templates/content/exam/library.html dòng 123, templates/content/exam/library.html dòng 129 … (+2)
    public String composerPage(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) { // hàm composerPage: composer trang (trả String)
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền
        if (u == null) return denied(session); // → ContentExamController.denied() dòng 103
        // Khung đề (đề + các vị trí + câu đã chọn)
        ExamComposerService.ExamFrame frame;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ExamComposerService.frame()
            frame = composer.frame(id); // → ExamComposerService.frame() dòng 239
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Không có đề -> về thư viện
            ra.addFlashAttribute("flashError", e.getMessage());
            return "redirect:/content/exams"; // chuyển hướng về /content/exams → ContentExamController.library() dòng 1397
        }
        // Đề
        Exam e = frame.exam();
        // Thuộc tính chung
        common(model, u, e.getName()); // → ContentExamController.common() dòng 109
        // Khung đề
        model.addAttribute("frame", frame);
        // Đề
        model.addAttribute("exam", e);
        // Các Mini Test con sinh từ đề
        model.addAttribute("children", composer.children(id)); // → ExamComposerService.children() dòng 139
        // TOPIK II -> nạp lựa chọn đề Viết cho câu 51..54
        if (e.getTrack() == Track.TOPIK_II) {
            Map<Integer, List<WritingPrompt>> opts = new LinkedHashMap<>(); // opts = tạo mới LinkedHashMap<>
            // ExamComposerService.writingOptions(no): các đề Viết dùng được cho câu no
            for (int no = 51; no <= 54; no++) opts.put(no, composer.writingOptions(no)); // → ExamComposerService.writingOptions() dòng 490
            model.addAttribute("writingOptions", opts); // đưa "writingOptions" sang view
        }
        // 5 câu đầu của đề (sắp theo thứ tự phần rồi số câu) để xem nhanh
        List<Question> preview = e.getItems().stream()
                .sorted(Comparator.comparingInt((ExamItem i) -> sectionOrder(e.getTrack(), i.getSection())).thenComparingInt(ExamItem::getNo)) // sắp xếp → ContentExamController.sectionOrder() dòng 1488
                .limit(5).map(ExamItem::getQuestion).toList(); // giới hạn số lượng
        model.addAttribute("preview", preview); // đưa "preview" sang view
        // Trả về template content/exam/composer.html
        return "content/exam/composer"; // → templates/content/exam/composer.html
    }

    // Hàm phụ: thứ tự của phần kỹ năng trong khung đề (không có -> 9, xếp cuối)
    // [Luồng] Gọi từ: ContentExamController.composerPage() dòng 1479
    private static int sectionOrder(Track track, Skill s) {
        List<QuestionTypeCatalog.Section> secs = QuestionTypeCatalog.sections(track); // secs = QuestionTypeCatalog.sections(track) → QuestionTypeCatalog.sections() dòng 213
        for (int i = 0; i < secs.size(); i++) if (secs.get(i).skill() == s) return i; // vòng lặp theo chỉ số
        return 9; // trả 9
    }

    // ===== TỰ CHỌN CÂU TỪ NGÂN HÀNG =====
    // URL: POST /content/exams/{id}/autofill (type rỗng = cả đề; có type = 1 dạng)
    @PostMapping("/exams/{id}/autofill") // ← gọi từ: templates/content/exam/composer.html dòng 141, templates/content/exam/composer.html dòng 258
    public String autofill(@PathVariable Long id, @RequestParam(required = false) String type, // hàm autofill: autofill (trả String)
                           HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Trình soạn đề
        String back = "/content/exams/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // ExamComposerService.autofillAll() hoặc autofillType(): trả số câu đã chọn
            int n = (type == null || type.isBlank()) ? composer.autofillAll(id, actor) : composer.autofillType(id, type, actor); // → ExamComposerService.autofillAll() dòng 414 → ExamComposerService.autofillType() dòng 403
            // Thông báo (0 câu -> gợi ý nhập thêm đề)
            ra.addFlashAttribute(n > 0 ? "flashOk" : "flashInfo", n > 0 ? "Đã tự chọn " + n + " câu từ ngân hàng."
                    : "Không còn câu phù hợp trong ngân hàng (cùng dạng, đang dùng, chưa dùng trong đề này). Hãy nhập thêm đề."); // tiếp biểu thức của dòng trên
            // Quay lại đúng dạng
            return "redirect:" + back + (type != null && !type.isBlank() ? "#t-" + type : "");
        });
    }

    // ===== BỎ CÂU ĐÃ CHỌN =====
    // URL: POST /content/exams/{id}/clear (type, firstNo: có -> bỏ 1 khối; không -> bỏ cả dạng)
    @PostMapping("/exams/{id}/clear") // ← gọi từ: templates/content/exam/composer.html dòng 266, templates/content/exam/composer.html dòng 302
    public String clear(@PathVariable Long id, @RequestParam String type, @RequestParam(required = false) Integer firstNo, // hàm clear: xóa trống (trả String)
                        HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Trình soạn đề
        String back = "/content/exams/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // ExamComposerService.clearBlock() hoặc clearType()
            if (firstNo != null) composer.clearBlock(id, type, firstNo, actor); // → ExamComposerService.clearBlock() dòng 458
            else composer.clearType(id, type, actor); // trường hợp còn lại → ExamComposerService.clearType() dòng 447
            // Quay lại đúng dạng
            return "redirect:" + back + "#t-" + type;
        });
    }

    // ===== API: CÂU ỨNG VIÊN CHO 1 KHỐI =====
    // URL: GET /content/exams/{id}/candidates?type=&firstNo= (modal "Chọn câu" ở composer.html)
    @GetMapping("/exams/{id}/candidates")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> candidates(@PathVariable Long id, @RequestParam String type, @RequestParam int firstNo, // hàm candidates: candidates (trả ResponseEntity<?>)
                                        HttpSession session) { // session = phiên đăng nhập (session)
        // Không có quyền xem -> HTTP 403
        if (viewer(session) == null) return ResponseEntity.status(403).build(); // → ContentExamController.viewer() dòng 92
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ExamComposerService.candidates(): các nhóm câu phù hợp trong ngân hàng
            return ResponseEntity.ok(composer.candidates(id, type, firstNo)); // → ExamComposerService.candidates() dòng 363
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    // ===== GÁN 1 NHÓM CÂU VÀO KHỐI =====
    // URL: POST /content/exams/{id}/assign (type, firstNo, groupId)
    @PostMapping("/exams/{id}/assign") // ← gọi từ: templates/content/exam/composer.html dòng 475
    public String assign(@PathVariable Long id, @RequestParam String type, @RequestParam int firstNo, // hàm assign: assign (trả String)
                         @RequestParam Long groupId, HttpSession session, RedirectAttributes ra) { // groupId = tham số query / form
        // Trình soạn đề
        String back = "/content/exams/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamComposerService.assignBlock()
            composer.assignBlock(id, type, firstNo, groupId, actor); // → ExamComposerService.assignBlock() dòng 470
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã chọn câu cho " + type + " câu " + firstNo + ".");
            // Quay lại đúng dạng
            return "redirect:" + back + "#t-" + type;
        });
    }

    // ===== LƯU BỘ ĐỀ VIẾT 51–54 =====
    // URL: POST /content/exams/{id}/writing (w51..w54 = id đề Viết)
    @PostMapping("/exams/{id}/writing") // ← gọi từ: templates/content/exam/composer.html dòng 322
    public String writing(@PathVariable Long id, @RequestParam Map<String, String> params, // hàm writing: bài viết (trả String)
                          HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Trình soạn đề
        String back = "/content/exams/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Số câu -> id đề Viết
            Map<Integer, Long> ids = new HashMap<>();
            for (int no = 51; no <= 54; no++) { // vòng lặp theo chỉ số
                // Giá trị ô chọn w51..w54
                String v = params.get("w" + no);
                if (v != null && !v.isBlank()) ids.put(no, Long.valueOf(v)); // nếu v có giá trị và !v trống
            }
            // Gọi ExamComposerService.setWriting()
            composer.setWriting(id, ids, actor); // → ExamComposerService.setWriting() dòng 497
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã lưu bộ đề Viết 51–54.");
            // Quay lại phần Viết
            return "redirect:" + back + "#writing";
        });
    }

    // ===== LƯU TÊN VÀ THỜI GIAN ĐỀ =====
    // URL: POST /content/exams/{id}/settings (name, listeningMinutes, writingMinutes, readingMinutes)
    @PostMapping("/exams/{id}/settings") // ← gọi từ: templates/content/exam/composer.html dòng 364
    public String settings(@PathVariable Long id, @RequestParam(required = false) String name, // hàm settings: cài đặt (trả String)
                           @RequestParam(required = false) Integer listeningMinutes, // listeningMinutes = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) Integer writingMinutes, // writingMinutes = tham số query / form (không bắt buộc)
                           @RequestParam(required = false) Integer readingMinutes, // readingMinutes = tham số query / form (không bắt buộc)
                           HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Trình soạn đề
        String back = "/content/exams/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamComposerService.updateSettings()
            composer.updateSettings(id, name, listeningMinutes, writingMinutes, readingMinutes, actor); // → ExamComposerService.updateSettings() dòng 527
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã lưu tên và thời gian.");
            return "redirect:" + back; // chuyển hướng về
        });
    }

    // ===== PHÁT HÀNH ĐỀ =====
    // URL: POST /content/exams/{id}/submit
    // ExamComposerService.submitForPublish(): kiểm tra đủ câu, phát hành và tự sinh Mini Test
    @PostMapping("/exams/{id}/submit")
    public String submit(@PathVariable Long id, HttpSession session, RedirectAttributes ra) { // hàm submit: gửi (trả String)
        // Trình soạn đề
        String back = "/content/exams/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamComposerService.submitForPublish()
            composer.submitForPublish(id, actor); // → ExamComposerService.submitForPublish() dòng 553
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã phát hành đề. Đề hiện trong Thư viện đề của học viên và hệ thống tự sinh Mini Test.");
            return "redirect:" + back; // chuyển hướng về
        });
    }

    // ===== KÍCH HOẠT PHÁT HÀNH ĐỀ TRỰC TIẾP =====
    // URL: POST /content/exams/{id}/publish
    @PostMapping("/exams/{id}/publish") // ← gọi từ: templates/content/exam/composer.html dòng 72
    public String publishExam(@PathVariable Long id, HttpSession session, RedirectAttributes ra) { // hàm publishExam: publish đề thi (trả String)
        // Trình soạn đề
        String back = "/content/exams/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamComposerService.publishDirectly()
            composer.publishDirectly(id, actor); // → ExamComposerService.publishDirectly() dòng 562
            // Thông báo thành công
            ra.addFlashAttribute("flashOk", "Đã kích hoạt phát hành đề thành công! Đề đã hiện trong Thư viện đề của học viên và hệ thống tự sinh Mini Test.");
            return "redirect:" + back; // chuyển hướng về
        });
    }

    // ===== NHÂN BẢN ĐỀ =====
    // URL: POST /content/exams/{id}/clone
    @PostMapping("/exams/{id}/clone") // ← gọi từ: templates/content/exam/composer.html dòng 80
    public String cloneExam(@PathVariable Long id, HttpSession session, RedirectAttributes ra) { // hàm cloneExam: clone đề thi (trả String)
        // mutate(): chỉ Content Manager
        return mutate(session, ra, "/content/exams/" + id, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamComposerService.cloneExam(): tạo bản sao ở trạng thái nháp
            Exam c = composer.cloneExam(id, actor); // → ExamComposerService.cloneExam() dòng 199
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã nhân bản thành " + c.getName() + " (nháp).");
            // Mở bản sao
            return "redirect:/content/exams/" + c.getId(); // → ContentExamController.library() dòng 1397
        });
    }

    // ===== LƯU TRỮ ĐỀ =====
    // URL: POST /content/exams/{id}/archive (reason); học viên không còn thấy đề và các Mini Test con
    @PostMapping("/exams/{id}/archive") // ← gọi từ: templates/content/exam/composer.html dòng 496
    public String archive(@PathVariable Long id, @RequestParam String reason, HttpSession session, RedirectAttributes ra) { // hàm archive: archive (trả String)
        // Trình soạn đề
        String back = "/content/exams/" + id;
        // mutate(): chỉ Content Manager
        return mutate(session, ra, back, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamComposerService.requestArchive()
            composer.requestArchive(id, reason, actor); // → ExamComposerService.requestArchive() dòng 577
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã lưu trữ đề và các Mini Test con. Học viên không còn thấy đề này.");
            return "redirect:" + back; // chuyển hướng về
        });
    }

    // ===== XÓA ĐỀ NHÁP =====
    // URL: POST /content/exams/{id}/delete
    @PostMapping("/exams/{id}/delete") // ← gọi từ: templates/content/exam/composer.html dòng 89
    public String deleteExam(@PathVariable Long id, HttpSession session, RedirectAttributes ra) { // hàm deleteExam: xóa đề thi (trả String)
        // mutate(): chỉ Content Manager
        return mutate(session, ra, "/content/exams/" + id, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi ExamComposerService.deleteDraft(): chỉ xóa được đề nháp
            composer.deleteDraft(id, actor); // → ExamComposerService.deleteDraft() dòng 224
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã xoá bản nháp.");
            // Về tab Bản nháp
            return "redirect:/content/exams?tab=DRAFT"; // → ContentExamController.library() dòng 1397
        });
    }

    // ------------------------------------------------------------------ ngân hàng câu hỏi

    // ===== TRANG NGÂN HÀNG CÂU HỎI =====
    // URL: GET /content/questions?track=&skill=&type=&source=&purpose=&status=&q=&page= (menu "Ngân hàng câu hỏi")
    // Trả về view content/exam/questions.html
    @GetMapping("/questions") // ← gọi từ: templates/admin/vocabulary.html dòng 137, templates/content/dashboard.html dòng 119, templates/content/dashboard.html dòng 869, templates/content/dashboard.html dòng 907 … (+22)
    public String questions(@RequestParam(required = false) Track track, @RequestParam(required = false) Skill skill, // hàm questions: câu hỏi (trả String)
                            @RequestParam(required = false) String type, @RequestParam(required = false) Integer zone, // type = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) Long source, @RequestParam(required = false) QuestionPurpose purpose, // source = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String difficulty, @RequestParam(required = false) QuestionStatus status, // difficulty = tham số query / form (không bắt buộc)
                            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, // q = tham số query / form (không bắt buộc)
                            @RequestParam(defaultValue = "0") int wpage, // wpage = trang của bảng Đề Viết (phân trang riêng với Nghe/Đọc)
                            HttpSession session, Model model) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view
        // Người dùng được xem
        UserDTO u = viewer(session); // → ContentExamController.viewer() dòng 92
        // Không có quyền
        if (u == null) return denied(session); // → ContentExamController.denied() dòng 103
        // Thuộc tính chung
        common(model, u, "Ngân hàng câu hỏi"); // → ContentExamController.common() dòng 109
        // Bộ lọc (zone, difficulty hiện không dùng -> null)
        QuestionBankService.Filter f = new QuestionBankService.Filter(track, skill, type, null, source, purpose, null, status, q);
        // Gọi QuestionBankService.search(): trang câu trắc nghiệm (kỹ năng Viết -> trang 0)
        Page<Question> result = bank.search(f, skill == Skill.WRITING ? 0 : page); // → QuestionBankService.search() dòng 59
        // Bộ lọc
        model.addAttribute("f", f);
        // Kết quả
        model.addAttribute("result", result);
        // Các câu Viết khớp bộ lọc, chia trang riêng (WRITING_PAGE_SIZE đề / trang)
        Page<WritingPrompt> writingPage = paginate(bank.writings(f), wpage, QuestionBankService.WRITING_PAGE_SIZE); // → ContentExamController.paginate() dòng 334 → QuestionBankService.writings() dòng 400
        // Trang Đề Viết (số trang, tổng số đề)
        model.addAttribute("writingPage", writingPage);
        // Đề Viết của trang hiện tại
        model.addAttribute("writings", writingPage.getContent());
        // Số câu theo trạng thái
        model.addAttribute("counts", bank.counts()); // → QuestionBankService.counts() dòng 366
        // Các nguồn đề (ô lọc)
        model.addAttribute("sources", importService.listSources()); // → ExamImportService.listSources() dòng 3610
        // Các dạng câu (ô lọc)
        model.addAttribute("typeOptions", templates.list(track, skill)); // → QuestionTemplateService.list() dòng 25
        // Mã dạng -> tên dạng
        Map<String, String> typeNames = new HashMap<>();
        // Mã vị trí -> mã dạng
        Map<String, String> templateOfType = new HashMap<>();
        for (QuestionTemplate template : templates.list(null, null)) typeNames.put(template.getCode(), template.getName()); // duyệt từng template trong templates.list(null, null → QuestionTemplateService.list() dòng 25
        // QuestionTemplateCatalog.templateCode(): dạng của từng vị trí câu
        QuestionTypeCatalog.all().forEach(t -> { // → QuestionTypeCatalog.all() dòng 174
            String mold = QuestionTemplateCatalog.templateCode(t.code()); // mold = kết quả t.code() → QuestionTemplateCatalog.templateCode() dòng 139
            if (mold != null) templateOfType.put(t.code(), mold); // nếu mold có giá trị
        });
        model.addAttribute("typeNames", typeNames); // đưa "typeNames" sang view
        model.addAttribute("templateOfType", templateOfType); // đưa "templateOfType" sang view
        // Dạng của câu Viết 51..54
        Map<Integer, String> writingMolds = new HashMap<>();
        for (int n = 51; n <= 54; n++) writingMolds.put(n, QuestionBankService.writingTemplate(n)); // vòng lặp theo chỉ số → QuestionBankService.writingTemplate() dòng 433
        model.addAttribute("writingMolds", writingMolds); // đưa "writingMolds" sang view
        // Trả về template content/exam/questions.html
        return "content/exam/questions"; // → templates/content/exam/questions.html
    }

    // ===== API: CHI TIẾT 1 CÂU TRẮC NGHIỆM =====
    // URL: GET /content/questions/{id}/detail (modal xem/sửa ở questions.html và modal sửa từ báo lỗi)
    @GetMapping("/questions/{id}/detail")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> questionDetail(@PathVariable Long id, HttpSession session) { // hàm questionDetail: câu hỏi chi tiết (trả ResponseEntity<?>)
        // Không có quyền xem -> HTTP 403
        if (viewer(session) == null) return ResponseEntity.status(403).build(); // → ContentExamController.viewer() dòng 92
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi QuestionBankService.detail()
            return ResponseEntity.ok(bank.detail(id)); // → QuestionBankService.detail() dòng 109
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Không có -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    // ===== API: CHI TIẾT 1 CÂU VIẾT =====
    // URL: GET /content/writing-questions/{id}/detail
    @GetMapping("/writing-questions/{id}/detail")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> writingQuestionDetail(@PathVariable Long id, HttpSession session) { // hàm writingQuestionDetail: bài viết câu hỏi chi tiết (trả ResponseEntity<?>)
        // Không có quyền xem -> HTTP 403
        if (viewer(session) == null) return ResponseEntity.status(403).build(); // → ContentExamController.viewer() dòng 92
        // Gọi QuestionBankService.writingDetail(); lỗi -> HTTP 400
        try { return ResponseEntity.ok(bank.writingDetail(id)); } // → QuestionBankService.writingDetail() dòng 173
        catch (ExamDomainException ex) { return ResponseEntity.badRequest().body(Map.of("message", ex.getMessage())); } // nếu gặp lỗi ExamDomainException
    }

    // ===== LƯU CÂU VIẾT (KÈM ẢNH ĐỀ MỚI NẾU CÓ) =====
    // URL: POST /content/writing-questions/{id} (modal câu Viết ở questions.html)
    @PostMapping("/writing-questions/{id}")
    public String updateWritingQuestion(@PathVariable Long id, @ModelAttribute WritingPrompt form, // hàm updateWritingQuestion: cập nhật bài viết câu hỏi (trả String)
                                       @RequestParam(required = false) MultipartFile uploadChartImage, // uploadChartImage = tham số query / form (không bắt buộc)
                                       @RequestParam(required = false) String back, HttpSession session, RedirectAttributes flash) { // back = tham số query / form (không bắt buộc)
        // Trang quay về an toàn (safeBack bên dưới)
        String target = safeBack(back); // → ContentExamController.safeBack() dòng 1984
        // mutate(): chỉ Content Manager
        return mutate(session, flash, target, actor -> { // → ContentExamController.mutate() dòng 137
            // Có ảnh mới -> lưu vào kho media của nguồn đề rồi gán tên file cho form
            if (uploadChartImage != null && !uploadChartImage.isEmpty()) {
                // Nguồn đề của câu Viết
                Long sourceId = (Long) bank.writingDetail(id).get("sourceId"); // → QuestionBankService.writingDetail() dòng 173
                // Không thuộc nguồn đề -> không có kho media
                if (sourceId == null) throw new ExamDomainException("Câu Viết không thuộc nguồn đề có kho media để tải ảnh.");
                // ExamImportService.uploadMediaForBankEdit(): lưu ảnh, trả tên file
                form.setChartImage(importService.uploadMediaForBankEdit(sourceId, uploadChartImage, actor, true)); // → ExamImportService.uploadMediaForBankEdit() dòng 2057
            }
            // Gọi QuestionBankService.updateWriting()
            bank.updateWriting(id, form, actor); // → QuestionBankService.updateWriting() dòng 188
            // Thông báo
            flash.addFlashAttribute("flashOk", "Đã lưu câu Viết.");
            return "redirect:" + target; // chuyển hướng về
        });
    }

    // ===== LƯU CÂU TRẮC NGHIỆM (CÓ THỂ KÈM GIẢI QUYẾT BÁO LỖI) =====
    // URL: POST /content/questions/{id} (modal sửa ở questions.html; hoặc từ tab Xử lý Báo lỗi kèm reportId)
    // Không có reportId -> QuestionBankService.update()
    // Có reportId -> kiểm tra báo lỗi OPEN đúng câu, rồi QuestionReportService.updateMcAndResolve() sửa câu, tính lại điểm,
    // gửi thông báo, đóng báo lỗi (+5 Xu) trong 1 transaction và quay về /content?tab=reports
    @PostMapping("/questions/{id}")
    public String updateQuestion(@PathVariable Long id, @RequestParam String promptKo, // hàm updateQuestion: cập nhật câu hỏi (trả String)
                                 @RequestParam(required = false) String opt1, @RequestParam(required = false) String opt2, // opt1 = tham số query / form (không bắt buộc)
                                 @RequestParam(required = false) String opt3, @RequestParam(required = false) String opt4, // opt3 = tham số query / form (không bắt buộc)
                                 @RequestParam Integer answer, @RequestParam(required = false) String explanationVi, // answer = tham số query / form
                                 @RequestParam(required = false) String reason, @RequestParam(required = false) String back, // reason = tham số query / form (không bắt buộc)
                                 @RequestParam(required = false) Long reportId, // reportId = tham số query / form (không bắt buộc)
                                 @RequestParam(required = false) String resolutionNote, // resolutionNote = tham số query / form (không bắt buộc)
                                 @RequestParam(required = false) String correctionType, // correctionType = tham số query / form (không bắt buộc)
                                 @RequestParam(defaultValue = "RECALCULATE") String scorePolicy, // scorePolicy = tham số query / form (mặc định RECALCULATE)
                                 @RequestParam(required=false) String passageKo, @RequestParam(required=false) String scriptKo, // passageKo = tham số query / form (không bắt buộc)
                                 @RequestParam(required=false) String imageFile, @RequestParam(required=false) String audioFile, // imageFile = tham số query / form (không bắt buộc)
                                 @RequestParam(required=false) MultipartFile uploadImageFile, // uploadImageFile = tham số query / form (không bắt buộc)
                                 @RequestParam(required=false) MultipartFile uploadAudioFile, // uploadAudioFile = tham số query / form (không bắt buộc)
                                 @RequestParam(required=false) MultipartFile uploadOpt1Image, // uploadOpt1Image = tham số query / form (không bắt buộc)
                                 @RequestParam(required=false) MultipartFile uploadOpt2Image, // uploadOpt2Image = tham số query / form (không bắt buộc)
                                 @RequestParam(required=false) MultipartFile uploadOpt3Image, // uploadOpt3Image = tham số query / form (không bắt buộc)
                                 @RequestParam(required=false) MultipartFile uploadOpt4Image, // uploadOpt4Image = tham số query / form (không bắt buộc)
                                 HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Trang quay về an toàn
        String target = safeBack(back); // → ContentExamController.safeBack() dòng 1984
        // mutate(): chỉ Content Manager
        return mutate(session, ra, target, actor -> { // → ContentExamController.mutate() dòng 137
            // Xử lý upload ảnh/audio và ảnh 4 phương án (nếu có file được chọn)
            // Mặc định giữ giá trị cũ từ form
            String resolvedImage = imageFile;
            String resolvedAudio = audioFile; // resolvedAudio = audioFile
            String resolvedOpt1 = opt1; // resolvedOpt1 = opt1
            String resolvedOpt2 = opt2; // resolvedOpt2 = opt2
            String resolvedOpt3 = opt3; // resolvedOpt3 = opt3
            String resolvedOpt4 = opt4; // resolvedOpt4 = opt4
            // Có tải ảnh cho phương án nào không
            boolean optionImageUploaded = (uploadOpt1Image != null && !uploadOpt1Image.isEmpty())
                    || (uploadOpt2Image != null && !uploadOpt2Image.isEmpty()) // tiếp biểu thức của dòng trên
                    || (uploadOpt3Image != null && !uploadOpt3Image.isEmpty()) // tiếp biểu thức của dòng trên
                    || (uploadOpt4Image != null && !uploadOpt4Image.isEmpty()); // tiếp biểu thức của dòng trên
            try { // bắt lỗi cho khối lệnh bên dưới
                // Gọi QuestionBankService.detail() để biết nguồn đề của câu
                var questionDetail = bank.detail(id); // → QuestionBankService.detail() dòng 109
                Long sourceId = questionDetail != null ? (Long) questionDetail.get("sourceId") : null; // sourceId = kết quả questionDetail.get()
                // Có tải ảnh/audio của nhóm câu không
                boolean hasGroupUpload = (uploadImageFile != null && !uploadImageFile.isEmpty())
                        || (uploadAudioFile != null && !uploadAudioFile.isEmpty()); // tiếp biểu thức của dòng trên
                // Có file nhưng câu không thuộc nguồn đề -> không có kho media
                if (sourceId == null && (hasGroupUpload || optionImageUploaded)) {
                    throw new ExamDomainException("Câu hỏi không thuộc nguồn đề có kho media để tải ảnh."); // báo lỗi: Câu hỏi không thuộc nguồn đề có kho media để tải …
                }
                // Lưu từng file mới bằng ExamImportService.uploadMediaForBankEdit() (true = ảnh, false = audio), lấy tên file
                if (sourceId != null) {
                    if (uploadImageFile != null && !uploadImageFile.isEmpty()) { // nếu uploadImageFile có giá trị và !uploadImageFile rỗng
                        resolvedImage = importService.uploadMediaForBankEdit(sourceId, uploadImageFile, actor, true); // cập nhật resolvedImage → ExamImportService.uploadMediaForBankEdit() dòng 2057
                    }
                    if (uploadAudioFile != null && !uploadAudioFile.isEmpty()) { // nếu uploadAudioFile có giá trị và !uploadAudioFile rỗng
                        resolvedAudio = importService.uploadMediaForBankEdit(sourceId, uploadAudioFile, actor, false); // cập nhật resolvedAudio → ExamImportService.uploadMediaForBankEdit() dòng 2057
                    }
                    if (uploadOpt1Image != null && !uploadOpt1Image.isEmpty()) { // nếu uploadOpt1Image có giá trị và !uploadOpt1Image rỗng
                        resolvedOpt1 = importService.uploadMediaForBankEdit(sourceId, uploadOpt1Image, actor, true); // cập nhật resolvedOpt1 → ExamImportService.uploadMediaForBankEdit() dòng 2057
                    }
                    if (uploadOpt2Image != null && !uploadOpt2Image.isEmpty()) { // nếu uploadOpt2Image có giá trị và !uploadOpt2Image rỗng
                        resolvedOpt2 = importService.uploadMediaForBankEdit(sourceId, uploadOpt2Image, actor, true); // cập nhật resolvedOpt2 → ExamImportService.uploadMediaForBankEdit() dòng 2057
                    }
                    if (uploadOpt3Image != null && !uploadOpt3Image.isEmpty()) { // nếu uploadOpt3Image có giá trị và !uploadOpt3Image rỗng
                        resolvedOpt3 = importService.uploadMediaForBankEdit(sourceId, uploadOpt3Image, actor, true); // cập nhật resolvedOpt3 → ExamImportService.uploadMediaForBankEdit() dòng 2057
                    }
                    if (uploadOpt4Image != null && !uploadOpt4Image.isEmpty()) { // nếu uploadOpt4Image có giá trị và !uploadOpt4Image rỗng
                        resolvedOpt4 = importService.uploadMediaForBankEdit(sourceId, uploadOpt4Image, actor, true); // cập nhật resolvedOpt4 → ExamImportService.uploadMediaForBankEdit() dòng 2057
                    }
                }
            } catch (java.io.IOException e) { // nếu gặp lỗi java.io.IOException
                // Lỗi lưu file -> lỗi nghiệp vụ (mutate hiện thông báo)
                throw new ExamDomainException("Không thể upload file: " + e.getMessage());
            }
            // Sửa từ báo lỗi -> kiểm tra báo lỗi hợp lệ
            if (reportId != null) {
                // QuestionReportService.getReportById(): không có -> lỗi
                var report = reportService.getReportById(reportId).orElseThrow(() -> new ExamDomainException("Không tìm thấy báo lỗi.")); // → QuestionReportService.getReportById() dòng 176
                // Báo lỗi phải là câu trắc nghiệm, đúng câu đang sửa, câu còn tồn tại và đang OPEN
                if (reportService.isWriting(report) || !id.equals(report.getQuestionId()) // → QuestionReportService.isWriting() dòng 358
                        || reportService.reportedQuestion(report) == null || !"OPEN".equals(report.getStatus())) { // tiếp biểu thức của dòng trên → QuestionReportService.reportedQuestion() dòng 326
                    throw new ExamDomainException("Báo lỗi không thuộc câu hỏi đang sửa."); // báo lỗi: Báo lỗi không thuộc câu hỏi đang sửa.
                }
            }
            // 4 phương án sau khi xử lý ảnh
            List<String> resolvedOptions = java.util.Arrays.asList(resolvedOpt1, resolvedOpt2, resolvedOpt3, resolvedOpt4);
            // Loại chỉnh sửa: AUTO -> IMAGE nếu có tải ảnh phương án, ngược lại CONTENT
            String resolvedType = (correctionType == null || "AUTO".equals(correctionType))
                    ? (optionImageUploaded ? "IMAGE" : "CONTENT") : correctionType; // tiếp biểu thức của dòng trên
            // Không có báo lỗi -> QuestionBankService.update(): lưu câu + thay đổi nhóm (đoạn văn, script, ảnh, audio)
            if(reportId==null) bank.update(id, promptKo, resolvedOptions, answer, explanationVi, reason, actor, null, resolvedType, scorePolicy,new QuestionBankService.GroupChange(passageKo,scriptKo,resolvedImage,resolvedAudio)); // → QuestionBankService.update() dòng 237
            // Có báo lỗi
            if (reportId != null) {
                // Ghi chú giải quyết (mặc định từ lý do sửa)
                String note = (resolutionNote != null && !resolutionNote.isBlank()) ? resolutionNote : ("Đã chỉnh sửa nội dung câu hỏi: " + (reason != null ? reason : "Cập nhật đáp án"));
                // Gọi QuestionReportService.updateMcAndResolve(): sửa câu + tính lại điểm + đóng báo lỗi + thưởng Xu
                reportService.updateMcAndResolve(id,promptKo,resolvedOptions,answer,explanationVi,reason,actor,reportId,optionImageUploaded && (correctionType == null || "AUTO".equals(correctionType)) ? "IMAGE" : correctionType,scorePolicy,note,new QuestionBankService.GroupChange(passageKo,scriptKo,resolvedImage,resolvedAudio)); // → QuestionReportService.updateMcAndResolve() dòng 424
                // Ghi audit log "Giải quyết báo lỗi"
                if (adminSystemService != null) {
                    adminSystemService.logAction( // gọi adminSystemService.logAction() → AdminSystemService.logAction() dòng 157
                            actor.name(), // gọi actor.name()
                            actor.role(), // gọi actor.role()
                            "RESOLVE_CONTENT_REPORT", // tiếp chuỗi của dòng trên
                            "CONTENT_REPORT", // tiếp chuỗi của dòng trên
                            "Đã chỉnh sửa câu hỏi ID #" + id + " và giải quyết báo lỗi #" + reportId + " (+5 Xu cho học viên)", // tiếp chuỗi của dòng trên
                            "127.0.0.1", // tiếp chuỗi của dòng trên
                            "/content?tab=reports&reportId=" + reportId // tiếp chuỗi của dòng trên
                    );
                }
                // Thông báo
                ra.addFlashAttribute("flashOk", "Đã cập nhật câu hỏi, giải quyết báo lỗi #" + reportId + " và thưởng +5 Xu cho học viên!");
                // Về tab Xử lý Báo lỗi
                return "redirect:/content?tab=reports"; // → ContentPortalController.dashboard() dòng 137
            }
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã lưu câu hỏi.");
            // Về trang trước
            return "redirect:" + target;
        });
    }

    // ===== ẨN / HIỆN 1 CÂU HỎI =====
    // URL: POST /content/questions/{id}/status (hidden, reason)
    @PostMapping("/questions/{id}/status")
    public String questionStatus(@PathVariable Long id, @RequestParam boolean hidden, @RequestParam(required = false) String reason, // hàm questionStatus: trạng thái câu hỏi (trả String)
                                 @RequestParam(required = false) String back, HttpSession session, RedirectAttributes ra) { // back = tham số query / form (không bắt buộc)
        // Trang quay về an toàn
        String target = safeBack(back); // → ContentExamController.safeBack() dòng 1984
        // mutate(): chỉ Content Manager
        return mutate(session, ra, target, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi QuestionBankService.setHidden()
            bank.setHidden(id, hidden, reason, actor); // → QuestionBankService.setHidden() dòng 298
            // Thông báo
            ra.addFlashAttribute("flashOk", hidden ? "Đã ẩn câu hỏi. Kết quả học viên đã làm vẫn giữ nguyên." : "Đã hiện lại câu hỏi.");
            return "redirect:" + target; // chuyển hướng về
        });
    }

    // ===== ĐỔI MỤC ĐÍCH CÂU HỎI =====
    // URL: POST /content/questions/{id}/purpose (purpose)
    @PostMapping("/questions/{id}/purpose")
    public String questionPurpose(@PathVariable Long id, @RequestParam QuestionPurpose purpose, // hàm questionPurpose: mục đích câu hỏi (trả String)
                                  @RequestParam(required = false) String back, HttpSession session, RedirectAttributes ra) { // back = tham số query / form (không bắt buộc)
        // Trang quay về an toàn
        String target = safeBack(back); // → ContentExamController.safeBack() dòng 1984
        // mutate(): chỉ Content Manager
        return mutate(session, ra, target, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi QuestionBankService.setPurpose()
            bank.setPurpose(id, purpose, actor); // → QuestionBankService.setPurpose() dòng 317
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã đổi mục đích câu hỏi.");
            return "redirect:" + target; // chuyển hướng về
        });
    }

    // ===== THAO TÁC HÀNG LOẠT TRÊN CÂU HỎI =====
    // URL: POST /content/questions/bulk (ids, action, reason)
    @PostMapping("/questions/bulk") // ← gọi từ: templates/content/exam/questions.html dòng 135
    public String bulk(@RequestParam(value = "ids", required = false) List<Long> ids, @RequestParam String action, // hàm bulk: bulk (trả String)
                       @RequestParam(required = false) String reason, @RequestParam(required = false) String back, // reason = tham số query / form (không bắt buộc)
                       HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // Trang quay về an toàn
        String target = safeBack(back); // → ContentExamController.safeBack() dòng 1984
        // mutate(): chỉ Content Manager
        return mutate(session, ra, target, actor -> { // → ContentExamController.mutate() dòng 137
            // Gọi QuestionBankService.bulk(): trả số câu đã áp dụng
            QuestionBankService.BulkResult r = bank.bulk(ids, action, reason, actor); // → QuestionBankService.bulk() dòng 332
            // Thông báo
            ra.addFlashAttribute("flashOk", "Đã áp dụng cho " + r.applied() + " câu.");
            return "redirect:" + target; // chuyển hướng về
        });
    }

    // Hàm phụ: chỉ chấp nhận trang quay về nội bộ /content/... (chặn chuyển hướng ra ngoài); mặc định /content/questions
    // [Luồng] Gọi từ: ContentExamController.updateWritingQuestion() dòng 1786, ContentExamController.updateQuestion() dòng 1831, ContentExamController.questionStatus() dòng 1936, ContentExamController.questionPurpose() dòng 1953, ContentExamController.bulk() dòng 1971
    private static String safeBack(String back) {
        return (back != null && back.startsWith("/content/") && !back.contains("//")) ? back : "/content/questions"; // trả kết quả của back.startsWith()
    }

    // Record 1 ô số câu trên lưới nhập tay: số câu, lớp CSS (empty/filled/bad/on/focus), link khi bấm
    public record EntryCell(int no, String css, String href) {}

    // Record 1 dạng câu trong ô chọn dạng: mã, tên, link, đang chọn, phạm vi audio/ảnh/đoạn văn/script,
    // có phương án không, kiểu đáp án, là Viết không, câu hướng dẫn
    public record EntryType(String code, String name, String href, boolean selected, String templateCode,
                            String audioScope, String imageScope, String passageScope, String scriptScope, // audioScope = âm thanh Scope; imageScope = ảnh Scope; passageScope = passage Scope; scriptScope = script Scope
                            boolean choices, String answerType, boolean writing, String help) {} // tiếp câu lệnh của dòng trên

    // ===== HÀM PHỤ: DỰNG MÀN HÌNH NHẬP TAY (LƯỚI Ô CÂU + FORM THẺ) =====
    // Gọi từ sourceDetail() khi lần nhập là nhập tay
    // Xác định kỹ năng, dạng câu, các số câu đang chọn, thẻ đang sửa, rồi nạp mọi thuộc tính cho source-detail.html
    private void fillManualEntry(Model model, ExamSource source, List<ExamImportService.CardView> cards,
                                 String card, String skillRaw, String typeRaw, List<Integer> nos, Integer focus, // card = thẻ; skillRaw = kỹ năng Raw; typeRaw = dạng Raw; nos = nos; focus = focus
                                 List<ImportIssue> issues) { // issues = issues
        // Các thẻ đã có
        model.addAttribute("cards", cards);
        // Không dùng ô kiểu cũ
        model.addAttribute("slots", List.of());
        model.addAttribute("editSlot", null); // đưa "editSlot" sang view
        model.addAttribute("prevKey", null); // đưa "prevKey" sang view
        model.addAttribute("nextKey", null); // đưa "nextKey" sang view
        // Số câu đã nhập = tổng số câu con của các thẻ
        model.addAttribute("filledSlots", cards.stream().mapToInt(ExamImportService.CardView::askCount).sum());
        model.addAttribute("sheetIssues", List.of()); // đưa "sheetIssues" sang view

        // Các phần kỹ năng của khung đề
        List<QuestionTypeCatalog.Section> sections = QuestionTypeCatalog.sections(source.getTrack()); // → QuestionTypeCatalog.sections() dòng 213
        // Kỹ năng theo tham số (không khớp -> Nghe)
        Skill skill = sections.stream().map(QuestionTypeCatalog.Section::skill)
                .filter(s -> s.name().equalsIgnoreCase(skillRaw == null ? "" : skillRaw)) // lọc phần tử
                .findFirst().orElse(Skill.LISTENING); // lấy phần tử đầu tiên
        // Thẻ đang sửa theo tham số card
        ExamImportService.CardView edit = card == null ? null
                : cards.stream().filter(c -> card.equals(c.id())).findFirst().orElse(null); // tiếp biểu thức của dòng trên
        // Có thẻ -> dùng kỹ năng của thẻ
        if (edit != null && !edit.skillName().isBlank()) {
            skill = Skill.valueOf(edit.skillName()); // cập nhật skill
        }
        // Phần kỹ năng (dải số câu)
        QuestionTypeCatalog.Section section = QuestionTypeCatalog.section(source.getTrack(), skill).orElseThrow(); // → QuestionTypeCatalog.section() dòng 227
        // Số câu -> thẻ đang chiếm số câu đó (owners bên dưới)
        Map<Integer, ExamImportService.CardView> byNo = owners(cards, skill); // → ContentExamController.owners() dòng 2273
        // Các dạng câu của khung + kỹ năng
        List<QuestionTemplate> molds = templates.list(source.getTrack(), skill); // → QuestionTemplateService.list() dòng 25
        // Có truyền số câu cụ thể không
        boolean explicitNos = nos != null && !nos.isEmpty();

        // Mã dạng theo tham số type (resolveMold bên dưới)
        String templateCode = resolveMold(typeRaw, molds); // → ContentExamController.resolveMold() dòng 2247
        // Các số câu được chọn
        List<Integer> picked = new ArrayList<>();
        if (edit != null && skill.name().equals(edit.skillName()) && !edit.nos().isEmpty()) { // nếu edit có giá trị và skill.name().equals(edit.skillName()) và !edit.nos…
            // Sửa thẻ -> lấy số câu của thẻ và dạng của thẻ
            picked.addAll(edit.nos());
            if (templateCode == null) templateCode = resolveMold(edit.templateCode(), molds); // nếu templateCode chưa có → ContentExamController.resolveMold() dòng 2247
        } else if (explicitNos) { // ngược lại, nếu explicitNos
            // Có danh sách số câu -> giữ số hợp lệ trong phần, không trùng
            for (Integer n : nos) {
                if (n != null && section.contains(n) && !picked.contains(n)) picked.add(n); // nếu n có giá trị và section.contains(n) và !picked.contains(n) → QuestionTypeCatalog.Section.contains() dòng 20
            }
        }
        // Chưa có dạng -> dạng đầu tiên
        if (templateCode == null && !molds.isEmpty()) templateCode = molds.get(0).getCode();
        // Dạng hiện tại (findMold bên dưới)
        QuestionTemplate current = findMold(molds, templateCode); // → ContentExamController.findMold() dòng 2257

        // Chưa có thẻ mà số câu đã chọn thuộc trọn 1 thẻ có sẵn -> mở thẻ đó
        if (edit == null && !picked.isEmpty()) {
            ExamImportService.CardView owner = byNo.get(picked.get(0)); // owner = kết quả byNo.get()
            if (owner != null && new HashSet<>(owner.nos()).containsAll(picked)) { // nếu owner có giá trị và new HashSet<>(owner.nos()).containsAll(picked)
                edit = owner; // cập nhật edit
                picked = new ArrayList<>(owner.nos().isEmpty() ? picked : owner.nos()); // cập nhật picked
                QuestionTemplate saved = findMold(molds, owner.templateCode()); // saved = kết quả owner.templateCode() → ContentExamController.findMold() dòng 2257
                if (saved != null) current = saved; // nếu saved có giá trị
            }
        }
        // Số câu con tối đa của dạng
        int cap = current == null ? 1 : Math.max(1, current.getChildMax());
        // Số câu con tối thiểu cần chọn
        int need = current == null ? 1 : Math.max(1, Math.min(current.getChildMin(), cap));
        // Chọn quá số tối đa -> cắt bớt
        if (edit == null && picked.size() > cap) picked = new ArrayList<>(picked.subList(0, cap));

        // Dạng 1 câu và chưa chọn gì -> tự chọn ô trống đầu tiên; hết ô trống -> mở thẻ của câu đầu phần
        if (picked.isEmpty() && current != null && cap == 1 && !explicitNos && edit == null) {
            int open = firstFree(section, byNo); // open = firstFree(section, byNo) → ContentExamController.firstFree() dòng 2264
            if (open > 0) { // nếu open > 0
                picked.add(open); // gọi picked.add()
            } else { // trường hợp còn lại
                ExamImportService.CardView owner = byNo.get(section.firstNo()); // owner = kết quả byNo.get()
                if (owner != null) { // nếu owner có giá trị
                    edit = owner; // cập nhật edit
                    picked.addAll(owner.nos().isEmpty() ? List.of(section.firstNo()) : owner.nos()); // gọi picked.addAll()
                    QuestionTemplate saved = findMold(molds, owner.templateCode()); // saved = kết quả owner.templateCode() → ContentExamController.findMold() dòng 2257
                    if (saved != null) current = saved; // nếu saved có giá trị
                }
            }
        }

        // Số câu đã chốt (bất biến, dùng trong lambda)
        final List<Integer> chosenNos = List.copyOf(picked);
        // Dạng đã chốt
        final QuestionTemplate active = current;
        // Dạng dùng chung (nhiều câu con)
        boolean grouped = active != null && active.getChildMax() > 1;
        // Gợi ý chọn thêm ô
        String hint = "";
        if (grouped && chosenNos.size() < need) { // nếu grouped và chosenNos.size() < need
            hint = chosenNos.isEmpty() // cập nhật hint
                    ? "Câu dùng chung. Bấm đủ " + active.getChildMin() // tiếp biểu thức của dòng trên
                    + (active.getChildMax() > active.getChildMin() ? " đến " + active.getChildMax() : "") // tiếp biểu thức của dòng trên
                    + " ô bất kỳ." // tiếp biểu thức của dòng trên
                    : "Câu dùng chung. Chọn thêm " + (need - chosenNos.size()) + " ô. Không cần theo thứ tự."; // tiếp biểu thức của dòng trên
        }
        // Đã đủ số câu để hiện form thẻ
        boolean complete = active != null && !chosenNos.isEmpty()
                && chosenNos.size() >= need && chosenNos.size() <= active.getChildMax(); // tiếp biểu thức của dòng trên
        // Câu được focus (tham số focus nếu thuộc lựa chọn, không thì câu cuối)
        Integer focusNo = focus != null && chosenNos.contains(focus) ? focus
                : (chosenNos.isEmpty() ? null : chosenNos.get(chosenNos.size() - 1)); // tiếp biểu thức của dòng trên

        // Ô chọn dạng câu
        List<EntryType> entryTypes = new ArrayList<>();
        for (QuestionTemplate mold : molds) { // duyệt từng mold trong molds
            // Dạng nhiều câu con
            boolean several = mold.getChildMax() > 1;
            // Câu hướng dẫn
            String help = several
                    ? (mold.getChildMin() == mold.getChildMax() // tiếp biểu thức của dòng trên
                    ? "Câu dùng chung. Bấm đủ " + mold.getChildMin() + " ô bất kỳ." // tiếp biểu thức của dòng trên
                    : "Câu dùng chung. Bấm từ " + mold.getChildMin() + " đến " + mold.getChildMax() + " ô bất kỳ.") // tiếp biểu thức của dòng trên
                    : "Bấm một ô để nhập câu đó."; // tiếp biểu thức của dòng trên
            // Thêm 1 EntryType với thông tin từ dạng câu
            entryTypes.add(new EntryType(mold.getCode(),
                    mold.getCode() + " · " + mold.getName(), // gọi mold.getCode()
                    entryUrl(source.getId(), skill, mold.getCode(), List.of(), null, null), // constructor entryUrl → ContentExamController.entryUrl() dòng 2284
                    active != null && mold.getCode().equals(active.getCode()), // gọi mold.getCode()
                    mold.getCode(), // gọi mold.getCode()
                    mold.getAudioScope().name(), // gọi mold.getAudioScope()
                    mold.getImageScope().name(), // gọi mold.getImageScope()
                    mold.getPassageScope().name(), // gọi mold.getPassageScope()
                    mold.getScriptScope().name(), // gọi mold.getScriptScope()
                    mold.getOptionCount() != null, // gọi mold.getOptionCount()
                    mold.getAnswerType().name(), // gọi mold.getAnswerType()
                    mold.getSkill() == Skill.WRITING, // gọi mold.getSkill()
                    help)); // tiếp câu lệnh của dòng trên
        }

        // Mã dạng đang chọn
        String activeCode = active == null ? "" : active.getCode();
        // Lựa chọn hiện tại là các ô trống (thẻ mới)
        boolean selectionIsNew = chosenNos.stream().noneMatch(byNo::containsKey);
        // Lưới ô số câu của phần kỹ năng
        List<EntryCell> cells = new ArrayList<>();
        for (int n = section.firstNo(); n <= section.lastNo(); n++) { // vòng lặp theo chỉ số
            // Thẻ đang chiếm ô
            ExamImportService.CardView owner = byNo.get(n);
            // Ô đang được chọn
            boolean selected = chosenNos.contains(n);
            // Lớp CSS: trống / đã điền / đã điền nhưng lỗi
            String css = owner == null ? "empty" : (owner.ready() ? "filled" : "filled bad");
            if (selected) css += " on"; // nếu selected
            if (focusNo != null && focusNo == n) css += " focus"; // nếu focusNo có giá trị và focusNo == n
            // Link khi bấm ô
            String href;
            if (owner != null) { // nếu owner có giá trị
                // Ô đã có thẻ -> mở thẻ đó
                String code = blankToNull(owner.templateCode()) == null ? activeCode : owner.templateCode(); // → ContentExamController.blankToNull() dòng 2298
                href = entryUrl(source.getId(), skill, code, owner.nos().isEmpty() ? List.of(n) : owner.nos(), owner.id(), n); // cập nhật href → ContentExamController.entryUrl() dòng 2284
            } else if (grouped && selectionIsNew && !chosenNos.isEmpty() && chosenNos.size() < cap && !selected) { // ngược lại, nếu grouped và selectionIsNew và !chosenNos rỗng và chosenNos.size() < ca…
                // Dạng dùng chung còn thiếu ô -> thêm ô này vào lựa chọn
                List<Integer> next = new ArrayList<>(chosenNos);
                next.add(n); // gọi next.add()
                href = entryUrl(source.getId(), skill, activeCode, next, null, n); // cập nhật href → ContentExamController.entryUrl() dòng 2284
            } else { // trường hợp còn lại
                // Còn lại -> chọn riêng ô này
                href = entryUrl(source.getId(), skill, activeCode, List.of(n), null, n); // → ContentExamController.entryUrl() dòng 2284
            }
            cells.add(new EntryCell(n, css, href)); // gọi cells.add()
        }

        // Nút "Thêm câu": ô trống đầu tiên (hết thì câu đầu phần)
        int addNo = firstFree(section, byNo); // → ContentExamController.firstFree() dòng 2264
        if (addNo <= 0) addNo = section.firstNo(); // nếu addNo <= 0
        ExamImportService.CardView addOwner = byNo.get(addNo); // addOwner = kết quả byNo.get()
        String addHref = addOwner == null // addHref = addOwner == null
                ? entryUrl(source.getId(), skill, activeCode, List.of(addNo), null, addNo) // hàm entryUrl: entry Url (trả ?) → ContentExamController.entryUrl() dòng 2284
                : entryUrl(source.getId(), skill, // tiếp biểu thức của dòng trên → ContentExamController.entryUrl() dòng 2284
                blankToNull(addOwner.templateCode()) == null ? activeCode : addOwner.templateCode(), // constructor blankToNull → ContentExamController.blankToNull() dòng 2298
                addOwner.nos().isEmpty() ? List.of(addNo) : addOwner.nos(), addOwner.id(), addNo); // gọi addOwner.nos()

        // Dữ liệu từng câu con cho form (câu có sẵn trong thẻ, hoặc câu trống)
        List<ExamImportService.AskView> editAsks = new ArrayList<>();
        if (complete) { // nếu complete
            for (int n : chosenNos) { // duyệt từng n trong chosenNos
                ExamImportService.AskView found = edit == null ? null // found = edit == null ? null
                        : edit.asks().stream().filter(a -> Objects.equals(a.no(), n)).findFirst().orElse(null); // tiếp biểu thức của dòng trên
                editAsks.add(found == null ? ExamImportService.AskView.blank().withNo(n) : found.withNo(n)); // gọi editAsks.add() → ExamImportService.AskView.blank() dòng 2546 → ExamImportService.AskView.withNo() dòng 2550
            }
        }
        // Kỹ năng đang nhập
        model.addAttribute("entrySkill", skill);
        // Các tab kỹ năng
        model.addAttribute("entrySections", sections);
        // Ô chọn dạng
        model.addAttribute("entryTypes", entryTypes);
        // Lưới ô
        model.addAttribute("entryCells", cells);
        // Thẻ đang sửa
        model.addAttribute("editCard", edit);
        // Số thứ tự thẻ (1-based) để lọc lỗi theo thẻ
        int cardIndex = edit == null ? -1 : cards.indexOf(edit) + 1;
        // Lỗi của thẻ đang sửa (và đúng câu đang focus nếu có)
        model.addAttribute("currentErrors", issues.stream()
                .filter(i -> i.isError() && "CARD".equals(i.sheet()) && Objects.equals(i.no(), cardIndex)) // lọc phần tử
                .filter(i -> i.questionNo() == null || focusNo == null || Objects.equals(i.questionNo(), focusNo)) // lọc phần tử
                .map(ImportIssue::message).toList()); // chuyển đổi từng phần tử
        // Hiện form thẻ khi đã đủ số câu
        model.addAttribute("showCardForm", complete);
        model.addAttribute("editAsks", editAsks); // đưa "editAsks" sang view
        model.addAttribute("pairHint", hint); // đưa "pairHint" sang view
        model.addAttribute("focusNo", focusNo); // đưa "focusNo" sang view
        model.addAttribute("addHref", addHref); // đưa "addHref" sang view
        // Vị trí câu chuẩn của câu đầu tiên (để hiện hướng dẫn)
        QuestionTypeDef guideType = chosenNos.isEmpty() ? null
                : QuestionTypeCatalog.resolve(source.getTrack(), skill, chosenNos.get(0)).orElse(null); // tiếp biểu thức của dòng trên → QuestionTypeCatalog.resolve() dòng 205
        model.addAttribute("currentTypeCode", guideType == null ? "" : guideType.code()); // đưa "currentTypeCode" sang view (lấy từ guideType.code())
        model.addAttribute("currentTypeName", active == null ? "" : active.getName()); // đưa "currentTypeName" sang view (lấy từ active.getName())
        model.addAttribute("currentTemplate", activeCode); // đưa "currentTemplate" sang view
        // Hướng dẫn tiếng Hàn
        model.addAttribute("guideKo", guideType == null ? "" : guideType.instructionKo());
        // Tên hướng dẫn
        model.addAttribute("guideName", guideType == null
                ? (active == null ? "" : active.getName()) // tiếp biểu thức của dòng trên
                : guideType.code() + " · " + guideType.name()); // tiếp biểu thức của dòng trên
        // Điểm của vị trí
        model.addAttribute("guidePoints", QuestionPoints.line(guideType)); // → QuestionPoints.line() dòng 16
        model.addAttribute("guideMark", QuestionPoints.mark(guideType)); // đưa "guideMark" sang view → QuestionPoints.mark() dòng 34
        // Mô tả tiếng Việt của dạng
        model.addAttribute("guideVi", active == null ? "" : active.getDescription());
        // Cờ kỹ năng cho template
        model.addAttribute("listening", skill == Skill.LISTENING);
        model.addAttribute("reading", skill == Skill.READING); // đưa "reading" sang view
        model.addAttribute("writing", skill == Skill.WRITING); // đưa "writing" sang view
        // Phương án là ảnh
        model.addAttribute("imageChoice", active != null && active.getDisplayMode() == DisplayMode.IMAGE_CHOICE);
        // Có phương án
        model.addAttribute("choices", active != null && active.getOptionCount() != null);
        // Đáp án dạng danh sách khóa chấp nhận
        model.addAttribute("acceptKeys", active != null && active.getAnswerType() == AnswerType.ACCEPT_KEYS);
        // Đáp án tự do
        model.addAttribute("freeText", active != null && active.getAnswerType() == AnswerType.FREE_TEXT);
        // Câu Viết bắt buộc ảnh biểu đồ
        model.addAttribute("chartImage", active != null && active.getSkill() == Skill.WRITING && active.isImageRequired());
    }

    // Hàm phụ: đổi mã nhập vào thành mã dạng có trong danh sách (mã dạng trực tiếp, hoặc mã vị trí -> mã dạng)
    // [Luồng] Gọi từ: ContentExamController.fillManualEntry() dòng 2037, 2043
    private static String resolveMold(String raw, List<QuestionTemplate> molds) {
        if (raw == null || raw.isBlank()) return null; // nếu raw chưa có hoặc raw trống -> dừng, trả kết quả
        String code = raw.trim().toUpperCase(Locale.ROOT); // code = kết quả raw.trim()
        if (findMold(molds, code) != null) return code; // nếu findMold(molds, code) != null -> dừng, trả kết quả → ContentExamController.findMold() dòng 2257
        String mapped = QuestionTemplateCatalog.templateCode(code); // mapped = QuestionTemplateCatalog.templateCode(code) → QuestionTemplateCatalog.templateCode() dòng 139
        return findMold(molds, mapped) == null ? null : mapped; // trả findMold(molds, mapped) == null ? null : mapped → ContentExamController.findMold() dòng 2257
    }

    // Hàm phụ: tìm dạng theo mã (không phân biệt hoa thường)
    // [Luồng] Gọi từ: ContentExamController.fillManualEntry() dòng 2053, 2061, 2082, ContentExamController.resolveMold() dòng 2250, 2252
    private static QuestionTemplate findMold(List<QuestionTemplate> molds, String code) {
        if (code == null || code.isBlank()) return null; // nếu code chưa có hoặc code trống -> dừng, trả kết quả
        return molds.stream().filter(m -> m.getCode().equalsIgnoreCase(code)).findFirst().orElse(null); // trả kết quả của molds.stream()
    }

    // Hàm phụ: số câu trống đầu tiên trong phần (hết -> 0)
    // [Luồng] Gọi từ: ContentExamController.fillManualEntry() dòng 2074, 2171
    private static int firstFree(QuestionTypeCatalog.Section section, Map<Integer, ExamImportService.CardView> byNo) {
        for (int n = section.firstNo(); n <= section.lastNo(); n++) { // vòng lặp theo chỉ số
            if (!byNo.containsKey(n)) return n; // nếu !byNo.containsKey(n) -> dừng, trả kết quả
        }
        return 0; // trả 0
    }

    // Hàm phụ: map số câu -> thẻ chiếm số câu đó (chỉ thẻ cùng kỹ năng)
    // [Luồng] Gọi từ: ContentExamController.fillManualEntry() dòng 2030
    private static Map<Integer, ExamImportService.CardView> owners(List<ExamImportService.CardView> cards, Skill skill) {
        Map<Integer, ExamImportService.CardView> byNo = new HashMap<>(); // byNo = tạo mới HashMap<>
        for (ExamImportService.CardView view : cards) { // duyệt từng view trong cards
            if (!skill.name().equals(view.skillName())) continue; // nếu !skill.name().equals(view.skillName()) -> bỏ qua
            for (Integer n : view.nos()) byNo.put(n, view); // duyệt từng n trong view.nos(
        }
        return byNo; // trả byNo
    }

    // Hàm phụ: dựng link /content/sources/{id}?skill=&type=&nos=..&card=&focus=#paper
    // [Luồng] Gọi từ: ContentExamController.saveCard() dòng 526, ContentExamController.fillManualEntry() dòng 2124, 2157, 2162 …
    private static String entryUrl(Long id, Skill skill, String type, List<Integer> nos, String cardId, Integer focus) {
        StringBuilder sb = new StringBuilder("/content/sources/").append(id); // sb = tạo mới StringBuilder
        // Đã có "?" chưa
        boolean hasQuery = false;
        if (skill != null) { sb.append("?skill=").append(skill.name()); hasQuery = true; } // nếu skill có giá trị
        if (type != null && !type.isBlank()) { sb.append(hasQuery ? "&" : "?").append("type=").append(type); hasQuery = true; } // nếu type có giá trị và !type trống
        if (nos != null) for (Integer n : nos) if (n != null) { sb.append(hasQuery ? "&" : "?").append("nos=").append(n); hasQuery = true; } // nếu nos có giá trị
        if (cardId != null && !cardId.isBlank()) { sb.append(hasQuery ? "&" : "?").append("card=").append(cardId); hasQuery = true; } // nếu cardId có giá trị và !cardId trống
        if (focus != null) { sb.append(hasQuery ? "&" : "?").append("focus=").append(focus); } // nếu focus có giá trị
        return sb.append("#paper").toString(); // trả kết quả của sb.append()
    }

    // Hàm phụ: chuỗi rỗng/khoảng trắng -> null
    // [Luồng] Gọi từ: ContentExamController.saveCard() dòng 526, ContentExamController.fillManualEntry() dòng 2156, 2177
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value; // trả kết quả của value.isBlank()
    }
}
