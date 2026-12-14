// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO 1 thẻ dạng/nhóm ngữ pháp (id, tên, cấp, số thứ tự, số mẫu, mô tả, đang bật)
import com.hottopik.dto.GrammarTypeDTO;
// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Entity mẫu ngữ pháp (dbo.grammars)
import com.hottopik.entity.Grammar;
// Entity nhóm ngữ pháp (dbo.grammar_groups)
import com.hottopik.entity.GrammarGroup;
// Service audit log
import com.hottopik.service.AdminSystemService;
// Service nội dung chung (đề thử cũ, tóm tắt cấp ngữ pháp)
import com.hottopik.service.ContentManagementService;
// Service nhập/xuất Excel ngữ pháp
import com.hottopik.service.GrammarExcelService;
// Service nhóm ngữ pháp
import com.hottopik.service.GrammarGroupService;
// Service mẫu ngữ pháp
import com.hottopik.service.GrammarService;
// Service báo lỗi câu hỏi (danh sách, giải quyết, từ chối)
import com.hottopik.service.QuestionReportService;
// Service Hán Việt (đếm số gốc)
import com.hottopik.service.HanjaService;
// Service từ vựng (đếm số từ, chủ đề)
import com.hottopik.service.VocabularyService;
// Repository nguồn đề (đếm số nguồn)
import com.hottopik.repository.exam.ExamSourceRepository;
// Service soạn đề (đếm số đề trong thư viện)
import com.hottopik.service.exam.ExamComposerService;
// Service ngân hàng câu hỏi (đếm số câu)
import com.hottopik.service.exam.QuestionBankService;
// Service mẫu câu hỏi (đếm số mẫu)
import com.hottopik.service.exam.QuestionTemplateService;
// Service người dùng (hồ sơ, đổi mật khẩu)
import com.hottopik.service.UserService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Enum trạng thái ngữ pháp (cho ô lọc)
import com.hottopik.util.GrammarStatus;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @RequestMapping, @GetMapping, @PostMapping, @RequestParam, @RequestBody, @ResponseBody
import org.springframework.web.bind.annotation.*;

// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Map có thể thêm phần tử (JSON trả về)
import java.util.HashMap;
// Kiểu danh sách
import java.util.List;
// Kiểu map key-value
import java.util.Map;

// Controller Cổng Content Manager (/content): tổng quan + tab Xử lý Báo lỗi, Kho Ngữ pháp (3 tầng: Cấp -> Nhóm -> Mẫu),
// nhập Excel ngữ pháp, hồ sơ Content Manager.
// RoleSecurityInterceptor chỉ cho Content Manager vào /content/**
@Controller
// Tiền tố URL chung
@RequestMapping("/content")
public class ContentPortalController { // khai báo class ContentPortalController

    // Service nội dung chung
    private final ContentManagementService contentService;
    // Service từ vựng
    private final VocabularyService vocabularyService;
    // Service audit log
    private final AdminSystemService adminSystemService;
    // Service ngân hàng câu hỏi
    private final QuestionBankService questionBank;
    // Service soạn đề
    private final ExamComposerService examComposer;
    // Service người dùng
    private final UserService userService;
    // Service mẫu ngữ pháp
    private final GrammarService grammarService;
    // Service nhóm ngữ pháp
    private final GrammarGroupService grammarGroupService;
    // Service báo lỗi câu hỏi
    private final QuestionReportService questionReportService;
    // Service mẫu câu hỏi
    private final QuestionTemplateService questionTemplates;
    // Repository nguồn đề
    private final ExamSourceRepository examSources;
    // Service Hán Việt
    private final HanjaService hanjaService;
    // Service Excel ngữ pháp
    private final GrammarExcelService grammarExcelService;


    // Constructor: Spring truyền các service/repository vào
    // [Luồng] Constructor: Spring tự tạo bean ContentPortalController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired
    public ContentPortalController(ContentManagementService contentService, // constructor ContentPortalController
                                   VocabularyService vocabularyService, // vocabularyService = service từ vựng
                                   AdminSystemService adminSystemService, // adminSystemService = service admin System
                                   QuestionBankService questionBank, // questionBank = ngân hàng câu hỏi
                                   ExamComposerService examComposer, // examComposer = đề thi Composer
                                   UserService userService, // userService = service người dùng
                                   GrammarService grammarService, // grammarService = service ngữ pháp
                                   GrammarGroupService grammarGroupService, // grammarGroupService = service ngữ pháp nhóm
                                   QuestionReportService questionReportService, // questionReportService = service câu hỏi báo lỗi
                                   QuestionTemplateService questionTemplates, // questionTemplates = câu hỏi Templates
                                   ExamSourceRepository examSources, // examSources = đề thi Sources
                                   HanjaService hanjaService, // hanjaService = service Hán tự
                                   GrammarExcelService grammarExcelService) { // grammarExcelService = service ngữ pháp Excel

        // Gán từng service vào thuộc tính tương ứng
        this.contentService = contentService;
        this.vocabularyService = vocabularyService; // gán vocabularyService do Spring truyền vào
        this.adminSystemService = adminSystemService; // gán adminSystemService do Spring truyền vào
        this.questionBank = questionBank; // gán questionBank do Spring truyền vào
        this.examComposer = examComposer; // gán examComposer do Spring truyền vào
        this.userService = userService; // gán userService do Spring truyền vào
        this.grammarService = grammarService; // gán grammarService do Spring truyền vào
        this.grammarGroupService = grammarGroupService; // gán grammarGroupService do Spring truyền vào
        this.questionReportService = questionReportService; // gán questionReportService do Spring truyền vào
        this.questionTemplates = questionTemplates; // gán questionTemplates do Spring truyền vào
        this.examSources = examSources; // gán examSources do Spring truyền vào
        this.hanjaService = hanjaService; // gán hanjaService do Spring truyền vào
        this.grammarExcelService = grammarExcelService; // gán grammarExcelService do Spring truyền vào

    }

    // ===== TRANG TỔNG QUAN CONTENT MANAGER =====
    // URL: GET /content (sau khi Content Manager đăng nhập); tab "Xử lý Báo lỗi" là /content?tab=reports
    // Nạp các bộ đếm (từ vựng, ngữ pháp, câu hỏi, đề, mẫu, nguồn đề, Hán Việt), danh sách báo lỗi và nhật ký
    // Trả về view content/dashboard.html (bảng báo lỗi + modal thao tác)
    @GetMapping // ← gọi từ: templates/admin/vocabulary.html dòng 48, templates/admin/vocabulary.html dòng 90, templates/admin/vocabulary.html dòng 180, templates/admin/vocabulary.html dòng 187 … (+28)
    public String dashboard(HttpSession session, Model model) { // hàm dashboard: bảng điều khiển (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16

        // Chưa đăng nhập -> chuyển hướng về trang login.
        // Chưa đăng nhập -> trang đăng nhập
        if (currentUser == null) {
            return "redirect:/login"; // chuyển hướng về /login → AuthController.login() dòng 75
        }
        // Không phải Content Manager
        if (!currentUser.isContentManager()) {
            // Operation Manager -> cổng vận hành
            if (currentUser.isOperationManager()) {
                return "redirect:/operation"; // chuyển hướng về /operation → OperationPortalController.dashboard() dòng 75
            }
            // Còn lại -> trang Hôm nay
            return "redirect:/today"; // → LearnerController.today() dòng 119
        }

        // Truyền thông tin người dùng và tiêu đề cho trang tổng quan Content Manager.
        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Cổng Content Manager · HOT TOPIK");
        // Các chỉ số KPI tổng quan: tổng từ vựng, chủ đề, ngữ pháp, câu hỏi (liên kết trực tiếp QuestionBankService).
        // Tổng số từ vựng
        model.addAttribute("totalVocabCount", vocabularyService.getTotalCount()); // → VocabularyService.getTotalCount() dòng 1598
        // Tổng số chủ đề từ vựng
        model.addAttribute("totalTopicCount", vocabularyService.getTotalTopicsCount()); // → VocabularyService.getTotalTopicsCount() dòng 1613
        // Tổng số mẫu ngữ pháp
        model.addAttribute("totalGrammarCount", grammarService.getAllGrammars().size()); // → GrammarService.getAllGrammars() dòng 71
        // Tổng số câu hỏi: QuestionBankService.counts()["total"]; không có service thì dùng số đếm cũ
        model.addAttribute("totalQuestionCount", questionBank != null ? questionBank.counts().getOrDefault("total", 0L) : (contentService != null ? (long) contentService.getTotalQuestionCount() : 0L)); // → QuestionBankService.counts() dòng 366 → ContentManagementService.getTotalQuestionCount() dòng 136
        // Số báo lỗi câu hỏi đang chờ xử lý và tổng số đề thi, template, nguồn đề, gốc Hán tự.
        // Số báo lỗi đang chờ xử lý
        model.addAttribute("pendingReportCount", questionReportService.getPendingCount()); // → QuestionReportService.getPendingCount() dòng 183
        // Tổng số đề = cộng các nhóm trong ExamComposerService.libraryCounts()
        model.addAttribute("totalExamCount", examComposer.libraryCounts().values().stream().mapToLong(Long::longValue).sum()); // → ExamComposerService.libraryCounts() dòng 124
        // Tổng số mẫu câu hỏi
        model.addAttribute("totalTemplateCount", questionTemplates.list(null, null).size()); // → QuestionTemplateService.list() dòng 25
        // Tổng số nguồn đề
        model.addAttribute("totalSourceCount", examSources.count());
        // Tổng số gốc Hán Việt
        model.addAttribute("totalHanjaCount", hanjaService.getTotalRootsCount()); // → HanjaServiceImpl.getTotalRootsCount() dòng 427
        // Danh sách báo lỗi câu hỏi và nhật ký thao tác thời gian thực của Content Manager.
        // Mọi báo lỗi (tab Xử lý Báo lỗi)
        model.addAttribute("reports", questionReportService.getAllReports()); // → QuestionReportService.getAllReports() dòng 169
        // Nhật ký của vai trò Content Manager
        model.addAttribute("auditLogs", adminSystemService.getAuditLogsForRole("ROLE_CONTENT_MANAGER")); // → AdminSystemService.getAuditLogsForRole() dòng 130

        // Trả về template src/main/resources/templates/content/dashboard.html
        return "content/dashboard"; // → templates/content/dashboard.html
    }


    // ===== API: ĐỔI TRẠNG THÁI PHÁT HÀNH ĐỀ THI (CŨ) =====
    // URL: POST /content/exam/toggle-status?testId=...
    @PostMapping("/exam/toggle-status")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleExamStatus( // hàm toggleExamStatus: bật/tắt đề thi trạng thái (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("testId") Long testId, // testId = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Chưa đăng nhập hoặc không phải Content Manager -> từ chối
        if (!canEditContent(currentUser)) { // → ContentPortalController.canEditContent() dòng 618
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Bạn không có quyền thực hiện thao tác này."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }
        // Gọi ContentManagementService.toggleMockTestStatus(): đảo trạng thái phát hành
        boolean ok = contentService.toggleMockTestStatus(testId); // → ContentManagementService.toggleMockTestStatus() dòng 124
        // Thành công -> ghi audit log
        if (ok) {
            adminSystemService.logAction( // gọi adminSystemService.logAction() → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "TOGGLE_EXAM_STATUS", // tiếp chuỗi của dòng trên
                    "EXAM", // tiếp chuỗi của dòng trên
                    "Chuyển trạng thái phát hành đề thi ID #" + testId, // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    "/content/exams/" + testId // tiếp chuỗi của dòng trên
            );
        }
        // Kết quả
        resp.put("success", ok);
        // Thông báo
        resp.put("message", ok ? "Đã thay đổi trạng thái phát hành đề thi!" : "Không tìm thấy đề.");
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ===== API: GIẢI QUYẾT BÁO LỖI (KHÔNG CẦN SỬA CÂU) =====
    // URL: POST /content/report/resolve (modal báo lỗi ở content/dashboard.html; FormData reportId, note)
    // QuestionReportService.resolveReport(): đóng báo lỗi, cộng +5 Xu cho học viên, gửi thông báo
    @PostMapping("/report/resolve") // ← gọi từ: templates/content/dashboard.html dòng 1110
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> resolveReport( // hàm resolveReport: xử lý xong báo lỗi (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("reportId") Long reportId, // reportId = tham số query / form
            @RequestParam(value = "note", required = false) String note, // note = tham số query / form (không bắt buộc)
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Content Manager -> HTTP 403
        if (currentUser == null || !currentUser.isContentManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Gọi QuestionReportService.resolveReport(): false nếu không có báo lỗi
        boolean ok = questionReportService.resolveReport(reportId, note, currentUser.getFullName()); // → QuestionReportService.resolveReport() dòng 193
        // Thành công
        if (ok) {
            // Ghi audit log "Giải quyết báo lỗi"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "RESOLVE_CONTENT_REPORT", // tiếp chuỗi của dòng trên
                    "CONTENT_REPORT", // tiếp chuỗi của dòng trên
                    "Đã rà soát và giải quyết báo lỗi nội dung ID #" + reportId + ", tặng thưởng +5 Xu cho học viên", // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    "/content?tab=reports&reportId=" + reportId // tiếp chuỗi của dòng trên
            );
            // Thành công
            resp.put("success", true);
            resp.put("message", "Đã giải quyết báo cáo và tặng +5 Xu thưởng cho học viên thành công!"); // ghi khoá "message" vào resp
        } else { // trường hợp còn lại
            // Không có báo lỗi
            resp.put("success", false);
            resp.put("message", "Không tìm thấy báo cáo."); // ghi khoá "message" vào resp
        }
        // HTTP 200
        return ResponseEntity.ok(resp);
    }


    // ===== API: NHẬP ĐỀ THỬ (CÁCH CŨ, DỮ LIỆU MẪU) =====
    // URL: POST /content/exam/import (file, examName, questionCount); luồng nhập đề thật nằm ở ContentExamController
    @PostMapping("/exam/import")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> importExam( // hàm importExam: nhập đề thi (trả ResponseEntity<Map<String, Ob…)
            @RequestParam(value = "file", required = false) org.springframework.web.multipart.MultipartFile file, // file = tham số query / form (không bắt buộc)
            @RequestParam(value = "examName", defaultValue = "Đề thi thử mới") String examName, // examName = tham số query / form (mặc định Đề thi thử mới)
            @RequestParam(value = "questionCount", defaultValue = "50") int questionCount, // questionCount = tham số query / form (mặc định 50)
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Không phải Content Manager -> HTTP 403
        if (currentUser == null || !currentUser.isContentManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Từ chối quyền truy cập."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        // Tên file (có file) hoặc tên đề nhập tay
        String fileName = (file != null && !file.isEmpty()) ? file.getOriginalFilename() : examName;
        // Gọi ContentManagementService.importExamsMock(): tạo đề nháp mẫu, trả số câu
        int count = contentService.importExamsMock(fileName, questionCount); // → ContentManagementService.importExamsMock() dòng 130

        // Ghi audit log "Nhập đề"
        adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                currentUser.getFullName(), // gọi currentUser.getFullName()
                currentUser.getRole(), // gọi currentUser.getRole()
                "IMPORT_EXAM", // tiếp chuỗi của dòng trên
                "MOCK_TEST", // tiếp chuỗi của dòng trên
                "Import đề thi mới từ tập tin: " + fileName + " (" + count + " câu hỏi)", // tiếp chuỗi của dòng trên
                "127.0.0.1", // tiếp chuỗi của dòng trên
                "/content/exams" // tiếp chuỗi của dòng trên
        );

        // Thành công
        resp.put("success", true);
        // Số câu
        resp.put("count", count);
        // Thông báo
        resp.put("message", "Đã nhập đề thi thành công (" + count + " câu hỏi được thêm vào hệ thống dạng bản nháp)!");
        // HTTP 200
        return ResponseEntity.ok(resp);
    }

    // ==========================================
    // QUẢN LÝ NGỮ PHÁP (3 TẦNG XEM & CÁC API)
    // ==========================================

    // ===== TRANG KHO NGỮ PHÁP =====
    // URL: GET /content/grammar?level=&groupId=&status=&keyword= (menu "Ngữ pháp" ở cổng Content)
    // Không có level -> thẻ TOPIK 1..6; có level -> các nhóm của cấp; có level + groupId -> các mẫu của nhóm
    // Trả về view content/grammar.html
    @GetMapping("/grammar") // ← gọi từ: templates/admin/vocabulary.html dòng 109, templates/content/dashboard.html dòng 93, templates/content/grammar.html dòng 142, templates/content/grammar.html dòng 198 … (+8)
    public String grammarPage( // hàm grammarPage: ngữ pháp trang (trả String)
            @RequestParam(value = "level", required = false) Integer level, // level = tham số query / form (không bắt buộc)
            @RequestParam(value = "groupId", required = false) Integer groupId, // groupId = tham số query / form (không bắt buộc)
            @RequestParam(value = "status", required = false) String status, // status = tham số query / form (không bắt buộc)
            @RequestParam(value = "keyword", required = false) String keyword, // keyword = tham số query / form (không bắt buộc)
            HttpSession session, // session = phiên đăng nhập (session)
            Model model) { // model = dữ liệu đưa sang view
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (currentUser == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Không phải Content Manager -> trang Hôm nay
        if (!currentUser.isContentManager()) {
            return "redirect:/today"; // chuyển hướng về /today → LearnerController.today() dòng 119
        }

        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Quản lý Kho Ngữ pháp · Content Manager · HOT TOPIK");
        // Họ tên
        model.addAttribute("userName", currentUser.getFullName());
        // Email
        model.addAttribute("userEmail", currentUser.getEmail());
        // Tổng số mẫu ngữ pháp
        model.addAttribute("totalCount", grammarService.getAllGrammars().size()); // → GrammarService.getAllGrammars() dòng 71
        // Tổng số nhóm ngữ pháp
        model.addAttribute("grammarTypeCount", grammarGroupService.getAllGroups().size()); // → GrammarGroupService.getAllGroups() dòng 51

        // Xác định tầng hiển thị khớp giao diện
        if (level == null) {
            // Tầng 1: thẻ cấp
            model.addAttribute("viewMode", "LEVEL_LIST");
            // Gọi ContentManagementService.getGrammarLevelSummaries(): tóm tắt số nhóm/mẫu mỗi cấp
            model.addAttribute("levels", contentService.getGrammarLevelSummaries()); // → ContentManagementService.getGrammarLevelSummaries() dòng 78
        } else if (groupId == null) { // ngược lại, nếu groupId chưa có
            // Tầng 2: danh sách nhóm của cấp
            model.addAttribute("viewMode", "GRAMMAR_TYPE_LIST");
            // Cấp đang xem
            model.addAttribute("currentLevel", level);
            // Tên cấp, vd "TOPIK I · Cấp 2" hoặc "TOPIK II · Cấp 4"
            model.addAttribute("currentLevelName", "TOPIK " + (level <= 2 ? "I · Cấp " + level : "II · Cấp " + level));

            // Đổi từng nhóm của cấp (GrammarGroupService.getGroupsByLevel) thành thẻ GrammarTypeDTO
            List<GrammarTypeDTO> grammarTypes = grammarGroupService.getGroupsByLevel(level.shortValue()).stream().map(g -> // → GrammarGroupService.getGroupsByLevel() dòng 60
                    new GrammarTypeDTO( // tạo mới GrammarTypeDTO
                            // Id nhóm
                            g.getId(),
                            // Tên nhóm
                            g.getNameVi(),
                            // Cấp
                            (int) g.getLevel(),
                            // Số thứ tự nhóm
                            (int) g.getGroupNo(),
                            // Số mẫu trong nhóm
                            grammarService.getGrammarsByGroup(g.getId()).size(), // → GrammarService.getGrammarsByGroup() dòng 153
                            // Mô tả
                            "Nhóm ngữ pháp số " + g.getGroupNo(),
                            // Đang bật (ACTIVE)
                            "ACTIVE".equalsIgnoreCase(g.getStatus())
                    )
            ).collect(java.util.stream.Collectors.toList()); // tiếp câu lệnh của dòng trên

            // Danh sách thẻ nhóm
            model.addAttribute("grammarTypes", grammarTypes);

        } else { // trường hợp còn lại
            // Tầng 3: danh sách mẫu của nhóm
            model.addAttribute("viewMode", "GRAMMAR_LIST");
            // Cấp
            model.addAttribute("currentLevel", level);
            // Nhóm đang chọn
            model.addAttribute("selectedGroupId", groupId);

            // Tìm nhóm theo id trong mọi nhóm
            GrammarGroup group = grammarGroupService.getAllGroups().stream() // → GrammarGroupService.getAllGroups() dòng 51
                    .filter(g -> g.getId().equals(groupId)) // lọc phần tử
                    .findFirst().orElse(null); // lấy phần tử đầu tiên

            // Tên nhóm (không có -> "Chi tiết nhóm")
            model.addAttribute("currentGrammarType", group != null ? group.getNameVi() : "Chi tiết nhóm");
            // Tên cấp
            model.addAttribute("currentLevelName", "TOPIK " + level);

            // Gọi qua service để lấy danh sách kèm theo ví dụ (tránh lỗi Lazy Loading)
            if (status != null && !status.isEmpty()) {
                // Có lọc trạng thái
                model.addAttribute("grammars", grammarService.getGrammarsByGroupIdAndStatusWithExamples(groupId, status)); // → GrammarService.getGrammarsByGroupIdAndStatusWithExamples() dòng 581
            } else { // trường hợp còn lại
                // Không lọc
                model.addAttribute("grammars", grammarService.getGrammarsByGroupIdWithExamples(groupId)); // → GrammarService.getGrammarsByGroupIdWithExamples() dòng 571
            }
        }

        // Giữ lại các giá trị lọc
        model.addAttribute("selectedLevel", level);
        model.addAttribute("selectedStatus", status); // đưa "selectedStatus" sang view
        model.addAttribute("keyword", keyword); // đưa "keyword" sang view
        // Mọi trạng thái cho ô lọc
        model.addAttribute("statuses", GrammarStatus.values());

        // Trả về template src/main/resources/templates/content/grammar.html
        return "content/grammar"; // → templates/content/grammar.html
    }

    // ===== API: THÊM MẪU NGỮ PHÁP =====
    // URL: POST /content/grammar/save (body JSON GrammarForm: mẫu, nghĩa, ví dụ, ghi chú, nhóm, cấp)
    @PostMapping("/grammar/save")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> saveGrammar( // hàm saveGrammar: lưu ngữ pháp (trả ResponseEntity<Map<String, Ob…)
            @RequestBody com.hottopik.dto.GrammarForm form, // form = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Chưa đăng nhập hoặc không phải Content Manager -> từ chối
        if (!canEditContent(currentUser)) { // → ContentPortalController.canEditContent() dòng 618
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Bạn không có quyền thực hiện thao tác này."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi GrammarService.saveGrammar(): INSERT mẫu + ví dụ
            Grammar savedGrammar = grammarService.saveGrammar(form); // → GrammarService.saveGrammar() dòng 173
            // Ghi nhật ký tạo mẫu ngữ pháp mới để hiển thị thời gian thực trên trang tổng quan.
            // Mẫu ngữ pháp cho nhật ký
            String patternInfo = form.getPattern() != null ? form.getPattern() : "Ngữ pháp mới";
            // Nghĩa (hoặc bản dịch)
            String meanInfo = form.getMeaning() != null ? form.getMeaning() : (form.getTranslation() != null ? form.getTranslation() : "");
            // Link mở lại nhóm chứa mẫu: ưu tiên dữ liệu đã lưu, rồi dữ liệu form
            String gUrl = savedGrammar != null && savedGrammar.getGrammarGroup() != null
                    ? "/content/grammar?level=" + savedGrammar.getLevel() + "&groupId=" + savedGrammar.getGrammarGroup().getId() // tiếp biểu thức của dòng trên
                    : (form.getLevel() != null && form.getGroupId() != null // tiếp biểu thức của dòng trên
                        ? "/content/grammar?level=" + form.getLevel() + "&groupId=" + form.getGroupId() // tiếp biểu thức của dòng trên
                        : "/content/grammar"); // tiếp biểu thức của dòng trên
            // Ghi audit log "Thêm ngữ pháp"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "CREATE_GRAMMAR", // tiếp chuỗi của dòng trên
                    "GRAMMAR", // tiếp chuỗi của dòng trên
                    "Thêm mẫu ngữ pháp mới: \"" + patternInfo + "\" (" + meanInfo + ")", // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    gUrl // tiếp câu lệnh của dòng trên
            );
            // Thành công
            resp.put("success", true);
            resp.put("message", "Đã lưu mẫu ngữ pháp thành công!"); // ghi khoá "message" vào resp
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> HTTP 400
            resp.put("success", false);
            resp.put("message", e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

    // ===== API: ẨN / HIỆN 1 MẪU NGỮ PHÁP =====
    // URL: POST /content/grammar/toggle (body JSON {id}); ACTIVE <-> HIDDEN
    @PostMapping("/grammar/toggle") // ← gọi từ: templates/content/grammar.html dòng 1080
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleGrammar( // hàm toggleGrammar: bật/tắt ngữ pháp (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        try { // bắt lỗi cho khối lệnh bên dưới
            // Id mẫu
            Long id = Long.valueOf(payload.get("id").toString());
            // Đọc mẫu
            Grammar grammar = grammarService.getGrammarById(id); // → GrammarService.getGrammarById() dòng 79
            // Trạng thái mới: đang ACTIVE -> HIDDEN, ngược lại -> ACTIVE
            String newStatus = "ACTIVE".equals(grammar.getStatus()) ? "HIDDEN" : "ACTIVE";
            // Gọi GrammarService.updateStatus(): lưu trạng thái mới
            grammarService.updateStatus(id, newStatus); // → GrammarService.updateStatus() dòng 312
            // Ghi nhật ký đổi trạng thái ngữ pháp (ACTIVE/HIDDEN) cho Content Manager.
            // Người thực hiện
            UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
            // Tên người thực hiện
            String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
            // Vai trò
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            // Mẫu ngữ pháp cho nhật ký
            String patternInfo = grammar.getPattern() != null ? grammar.getPattern() : ("ID #" + id);
            // Link mở lại nhóm
            String gUrl = grammar.getGrammarGroup() != null
                    ? "/content/grammar?level=" + grammar.getLevel() + "&groupId=" + grammar.getGrammarGroup().getId() // tiếp biểu thức của dòng trên
                    : "/content/grammar?level=" + grammar.getLevel(); // tiếp biểu thức của dòng trên
            // Ghi audit log "Đổi trạng thái ngữ pháp"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    actorName, // tiếp câu lệnh của dòng trên
                    actorRole, // tiếp câu lệnh của dòng trên
                    "TOGGLE_GRAMMAR", // tiếp chuỗi của dòng trên
                    "GRAMMAR", // tiếp chuỗi của dòng trên
                    "Chuyển trạng thái ngữ pháp \"" + patternInfo + "\" sang " + newStatus, // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    gUrl // tiếp câu lệnh của dòng trên
            );
            // Thành công
            resp.put("success", true);
            // Trạng thái mới
            resp.put("status", newStatus);
            // Thông báo
            resp.put("message", "Đã chuyển trạng thái thành " + newStatus);
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> HTTP 400
            resp.put("success", false);
            resp.put("message", e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

    // ===== API: XÓA 1 NHÓM (DẠNG) NGỮ PHÁP =====
    // URL: POST /content/grammar/delete-type (body JSON {id})
    // Không có nhóm -> 404; còn mẫu bên trong / lỗi ràng buộc -> 409
    @PostMapping("/grammar/delete-type") // ← gọi từ: templates/content/grammar.html dòng 1170
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> deleteGrammarType( // hàm deleteGrammarType: xóa ngữ pháp dạng (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Xóa theo id của đúng thẻ được thao tác; tên có thể trùng giữa các cấp TOPIK.
        Integer id;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Đọc id từ body
            id = Integer.valueOf(String.valueOf(payload.get("id")));
        } catch (NumberFormatException e) { // nếu gặp lỗi NumberFormatException
            // Thiếu/sai id -> HTTP 400
            resp.put("success", false);
            resp.put("message", "Thiếu hoặc sai id dạng/nhóm ngữ pháp."); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi GrammarGroupService.getGroupById(): ném IllegalArgumentException nếu không có
            GrammarGroup group = grammarGroupService.getGroupById(id); // → GrammarGroupService.getGroupById() dòng 244
            // Tên nhóm cho nhật ký
            String groupName = group != null ? group.getNameVi() : ("ID #" + id);
            // Gọi GrammarGroupService.deleteGroup(): xóa nhóm
            grammarGroupService.deleteGroup(id); // → GrammarGroupService.deleteGroup() dòng 173
            // Người thực hiện
            UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
            // Tên người thực hiện
            String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
            // Vai trò
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            // Link mở lại cấp
            String gUrl = group != null ? "/content/grammar?level=" + group.getLevel() : "/content/grammar";
            // Ghi audit log "Xóa nhóm ngữ pháp"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    actorName, // tiếp câu lệnh của dòng trên
                    actorRole, // tiếp câu lệnh của dòng trên
                    "DELETE_GRAMMAR_GROUP", // tiếp chuỗi của dòng trên
                    "GRAMMAR_GROUP", // tiếp chuỗi của dòng trên
                    "Xóa dạng ngữ pháp: \"" + groupName + "\"", // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    gUrl // tiếp câu lệnh của dòng trên
            );
            // Thành công
            resp.put("success", true);
            resp.put("message", "Đã xóa dạng ngữ pháp thành công!"); // ghi khoá "message" vào resp
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Không có nhóm -> HTTP 404
            resp.put("success", false);
            resp.put("message", e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.status(404).body(resp); // trả HTTP 404
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Không xóa được (vd còn mẫu bên trong) -> HTTP 409
            resp.put("success", false);
            resp.put("message", e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.status(409).body(resp); // trả HTTP 409
        }
    }

    // ===== NHẬP EXCEL NGỮ PHÁP: tải file mẫu -> xem trước (kiểm tra từng dòng) -> xác nhận lưu Bản nháp =====

    // Hàm phụ: người dùng có quyền sửa nội dung không (là Content Manager)
    // [Luồng] Gọi từ: ContentPortalController.toggleExamStatus() dòng 200, ContentPortalController.saveGrammar() dòng 451, ContentPortalController.downloadGrammarTemplate() dòng 628, ContentPortalController.previewGrammarImport() dòng 660, ContentPortalController.confirmGrammarImport() dòng 694, ContentPortalController.downloadGlobalGrammarTemplate() dòng 742 … (+6 nơi khác)
    private static boolean canEditContent(UserDTO user) {
        // Có người dùng và là Content Manager
        return user != null && user.isContentManager();
    }

    // ===== TẢI FILE EXCEL MẪU CHO 1 NHÓM =====
    // URL: GET /content/grammar/template?groupId=...
    @GetMapping("/grammar/template") // ← gọi từ: templates/content/grammar.html dòng 1354
    public ResponseEntity<byte[]> downloadGrammarTemplate(@RequestParam("groupId") Integer groupId, HttpSession session) { // hàm downloadGrammarTemplate: tải về ngữ pháp file mẫu (trả ResponseEntity<byte[]>)
        // Không có quyền -> HTTP 403
        if (!canEditContent(AuthHelper.getLoggedInUser(session))) return ResponseEntity.status(403).build(); // → ContentPortalController.canEditContent() dòng 618 → AuthHelper.getLoggedInUser() dòng 16
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi GrammarExcelService.buildTemplate(): tạo file .xlsx mẫu cho nhóm
            byte[] bytes = grammarExcelService.buildTemplate(groupId); // → GrammarExcelService.buildTemplate() dòng 106
            // Header response
            org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
            // Kiểu file Excel .xlsx
            headers.setContentType(org.springframework.http.MediaType.parseMediaType(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")); // tiếp chuỗi của dòng trên
            // Tải về với tên file cố định
            headers.setContentDisposition(org.springframework.http.ContentDisposition.attachment()
                    .filename("HotTopik_Mau_Nhap_Ngu_Phap.xlsx").build()); // gọi tiếp filename()
            // HTTP 200 kèm file
            return ResponseEntity.ok().headers(headers).body(bytes);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Nhóm không hợp lệ -> HTTP 400
            return ResponseEntity.badRequest().build();
        }
    }

    // ===== XEM TRƯỚC NHẬP EXCEL (1 NHÓM) =====
    // URL: POST /content/grammar/import/preview (groupId, file); kiểm tra từng dòng, CHƯA lưu
    @PostMapping("/grammar/import/preview") // ← gọi từ: templates/content/grammar.html dòng 1480
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> previewGrammarImport( // hàm previewGrammarImport: xem trước ngữ pháp nhập (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("groupId") Integer groupId, // groupId = tham số query / form
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file, // file = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Không có quyền -> HTTP 403
        if (!canEditContent(AuthHelper.getLoggedInUser(session))) { // → ContentPortalController.canEditContent() dòng 618 → AuthHelper.getLoggedInUser() dòng 16
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Bạn không có quyền nhập ngữ pháp."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Thành công
            resp.put("success", true);
            // Gọi GrammarExcelService.preview(): đọc file và đánh dấu dòng hợp lệ/lỗi
            resp.put("preview", grammarExcelService.preview(file, groupId)); // → GrammarExcelService.preview() dòng 176
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // File sai định dạng -> HTTP 400
            resp.put("success", false);
            resp.put("message", e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

    // ===== XÁC NHẬN NHẬP EXCEL (1 NHÓM) =====
    // URL: POST /content/grammar/import/confirm?groupId= (body JSON các dòng đã chọn); lưu ở trạng thái DRAFT + audit log
    @PostMapping("/grammar/import/confirm") // ← gọi từ: templates/content/grammar.html dòng 1716
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> confirmGrammarImport( // hàm confirmGrammarImport: xác nhận ngữ pháp nhập (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("groupId") Integer groupId, // groupId = tham số query / form
            @RequestBody List<GrammarExcelService.ImportRow> rows, // rows = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Không có quyền -> HTTP 403
        if (!canEditContent(currentUser)) { // → ContentPortalController.canEditContent() dòng 618
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Bạn không có quyền nhập ngữ pháp."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi GrammarExcelService.confirmImport(): lưu các dòng hợp lệ, trả số đã tạo + danh sách lỗi
            GrammarExcelService.ConfirmResult result = grammarExcelService.confirmImport(groupId, rows); // → GrammarExcelService.confirmImport() dòng 260
            // Có dòng được lưu -> ghi audit log
            if (result.created() > 0) {
                // Nhóm để dựng link
                GrammarGroup g = grammarGroupService.getGroupById(groupId); // → GrammarGroupService.getGroupById() dòng 244
                // Link mở lại nhóm
                String gUrl = g != null ? "/content/grammar?level=" + g.getLevel() + "&groupId=" + groupId : "/content/grammar";
                // Ghi audit log "Nhập Excel ngữ pháp"
                adminSystemService.logAction(currentUser.getFullName(), currentUser.getRole(), // → AdminSystemService.logAction() dòng 157
                        "BULK_CREATE_GRAMMAR", "GRAMMAR", // tiếp chuỗi của dòng trên
                        "Nhập Excel " + result.created() + " mẫu ngữ pháp (Bản nháp) vào nhóm ID #" + groupId, // tiếp chuỗi của dòng trên
                        "127.0.0.1", gUrl); // tiếp chuỗi của dòng trên
            }
            // Thành công khi lưu được ít nhất 1 dòng
            resp.put("success", result.created() > 0);
            // Số dòng đã tạo
            resp.put("created", result.created());
            // Danh sách lỗi
            resp.put("errors", result.errors());
            // Thông báo kết quả
            resp.put("message", result.created() > 0
                    ? "Đã nhập " + result.created() + " mẫu ngữ pháp ở trạng thái Bản nháp!" // tiếp biểu thức của dòng trên
                    + (result.errors().isEmpty() ? "" : " Bỏ qua " + result.errors().size() + " dòng lỗi.") // tiếp biểu thức của dòng trên
                    : "Không lưu được dòng nào."); // tiếp biểu thức của dòng trên
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Lỗi -> HTTP 400
            resp.put("success", false);
            resp.put("message", e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

    // ===== TẢI FILE EXCEL MẪU TỔNG (NHÓM + NGỮ PHÁP, TOPIK 1–6) =====
    // URL: GET /content/grammar/template-global?level=
    @GetMapping("/grammar/template-global") // ← gọi từ: templates/content/grammar.html dòng 1360
    public ResponseEntity<byte[]> downloadGlobalGrammarTemplate( // hàm downloadGlobalGrammarTemplate: tải về Global ngữ pháp file mẫu (trả ResponseEntity<byte[]>)
            @RequestParam(value = "level", required = false) Integer level, // level = tham số query / form (không bắt buộc)
            HttpSession session) { // session = phiên đăng nhập (session)
        // Không có quyền -> HTTP 403
        if (!canEditContent(AuthHelper.getLoggedInUser(session))) return ResponseEntity.status(403).build(); // → ContentPortalController.canEditContent() dòng 618 → AuthHelper.getLoggedInUser() dòng 16
        // Gọi GrammarExcelService.buildGlobalTemplate(): file mẫu gồm cả cột Dạng/Nhóm
        byte[] bytes = grammarExcelService.buildGlobalTemplate(level); // → GrammarExcelService.buildGlobalTemplate() dòng 299
        // Header response
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        // Kiểu file .xlsx
        headers.setContentType(org.springframework.http.MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")); // tiếp chuỗi của dòng trên
        // Tải về với tên file cố định
        headers.setContentDisposition(org.springframework.http.ContentDisposition.attachment()
                .filename("HotTopik_Mau_DangNhom_Va_NguPhap_TOPIK_1_6.xlsx").build()); // gọi tiếp filename()
        // HTTP 200 kèm file
        return ResponseEntity.ok().headers(headers).body(bytes);
    }

    // ===== XEM TRƯỚC NHẬP EXCEL TỔNG =====
    // URL: POST /content/grammar/import/preview-global (level, file); báo nhóm đã có và mẫu trùng
    @PostMapping("/grammar/import/preview-global")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> previewGlobalGrammarImport( // hàm previewGlobalGrammarImport: xem trước Global ngữ pháp nhập (trả ResponseEntity<Map<String, Ob…)
            @RequestParam(value = "level", required = false) Integer level, // level = tham số query / form (không bắt buộc)
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file, // file = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Không có quyền -> HTTP 403
        if (!canEditContent(AuthHelper.getLoggedInUser(session))) { // → ContentPortalController.canEditContent() dòng 618 → AuthHelper.getLoggedInUser() dòng 16
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Bạn không có quyền nhập ngữ pháp."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Thành công
            resp.put("success", true);
            // Gọi GrammarExcelService.previewGlobal()
            resp.put("preview", grammarExcelService.previewGlobal(file, level)); // → GrammarExcelService.previewGlobal() dòng 369
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Lỗi file -> HTTP 400
            resp.put("success", false);
            resp.put("message", e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

    // ===== XÁC NHẬN NHẬP EXCEL TỔNG =====
    // URL: POST /content/grammar/import/confirm-global (body JSON GlobalConfirmRequest)
    // Tạo nhóm mới (hoặc gộp vào nhóm đã có khi đã xác nhận) và lưu mẫu ở trạng thái Bản nháp
    @PostMapping("/grammar/import/confirm-global") // ← gọi từ: templates/content/grammar.html dòng 1684
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> confirmGlobalGrammarImport( // hàm confirmGlobalGrammarImport: xác nhận Global ngữ pháp nhập (trả ResponseEntity<Map<String, Ob…)
            @RequestBody GrammarExcelService.GlobalConfirmRequest request, // request = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Không có quyền -> HTTP 403
        if (!canEditContent(currentUser)) { // → ContentPortalController.canEditContent() dòng 618
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Bạn không có quyền nhập ngữ pháp."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi GrammarExcelService.confirmGlobalImport(): trả số mẫu/nhóm tạo mới, nhóm gộp, mẫu trùng bỏ qua
            GrammarExcelService.GlobalConfirmResult r = grammarExcelService.confirmGlobalImport(request); // → GrammarExcelService.confirmGlobalImport() dòng 509
            // Có tạo gì mới -> ghi audit log
            if (r.createdGrammars() > 0 || r.createdGroups() > 0) {
                adminSystemService.logAction(currentUser.getFullName(), currentUser.getRole(), // gọi adminSystemService.logAction() → AdminSystemService.logAction() dòng 157
                        "BULK_CREATE_GRAMMAR", "GRAMMAR", // tiếp chuỗi của dòng trên
                        "Import Excel Kho ngữ pháp: +" + r.createdGrammars() + " mẫu (Bản nháp), +" // tiếp chuỗi của dòng trên
                                + r.createdGroups() + " Dạng/Nhóm mới, gộp " + r.mergedGroups() // tiếp biểu thức của dòng trên
                                + " Dạng/Nhóm có sẵn, bỏ qua " + r.skippedDuplicates() + " mẫu trùng.", // tiếp biểu thức của dòng trên
                        "127.0.0.1", "/content/grammar"); // tiếp chuỗi của dòng trên
            }
            // Thành công
            resp.put("success", true);
            // Kết quả chi tiết
            resp.put("result", r);
            // Thông báo (chỉ nêu phần có số > 0)
            resp.put("message", "Đã import " + r.createdGrammars() + " mẫu ngữ pháp (Bản nháp)"
                    + (r.createdGroups() > 0 ? ", tạo mới " + r.createdGroups() + " Dạng/Nhóm" : "") // tiếp biểu thức của dòng trên
                    + (r.mergedGroups() > 0 ? ", gộp vào " + r.mergedGroups() + " Dạng/Nhóm đã có" : "") // tiếp biểu thức của dòng trên
                    + (r.skippedDuplicates() > 0 ? " (bỏ qua " + r.skippedDuplicates() + " mẫu đã có/trùng)" : "") + "."); // tiếp biểu thức của dòng trên
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Lỗi (vd cần xác nhận gộp) -> HTTP 400
            resp.put("success", false);
            resp.put("message", e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

    // ===== API: KIỂM TRA TRƯỚC KHI XÓA NHÓM NGỮ PHÁP =====
    // URL: GET /content/grammar/check-delete-type?level=&name=
    @GetMapping("/grammar/check-delete-type")
    @ResponseBody // trả dữ liệu (JSON) thay vì view
    public ResponseEntity<Map<String, Object>> checkDeleteGrammarType( // hàm checkDeleteGrammarType: kiểm tra xóa ngữ pháp dạng (trả ResponseEntity<Map<String, Ob…)
            @RequestParam(required = false) Integer id, // id = tham số query / form (không bắt buộc)
            @RequestParam(required = false) Integer level, // level = tham số query / form (không bắt buộc)
            @RequestParam(required = false) String name, // name = tham số query / form (không bắt buộc)
            HttpSession session) { // session = phiên đăng nhập (session)
        Map<String, Object> resp = new HashMap<>(); // resp = tạo mới HashMap<>
        if (!canEditContent(AuthHelper.getLoggedInUser(session))) { // nếu !canEditContent(AuthHelper.getLoggedInUser(session)) → ContentPortalController.canEditContent() dòng 618 → AuthHelper.getLoggedInUser() dòng 16
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Bạn không có quyền thực hiện thao tác này."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }
        GrammarGroup group = null; // group = null
        try { // bắt lỗi cho khối lệnh bên dưới
            if (id != null) { // nếu id có giá trị
                group = grammarGroupService.getGroupById(id); // cập nhật group → GrammarGroupService.getGroupById() dòng 244
            } else if (level != null && name != null) { // ngược lại, nếu level có giá trị và name có giá trị
                group = grammarGroupService.getGroupsByLevel(level.shortValue()).stream() // cập nhật group → GrammarGroupService.getGroupsByLevel() dòng 60
                        .filter(g -> name.trim().equalsIgnoreCase(g.getNameVi() == null ? "" : g.getNameVi().trim())) // lọc phần tử
                        .findFirst().orElse(null); // lấy phần tử đầu tiên
            }
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            group = null; // cập nhật group
        }
        if (group == null) { // nếu group chưa có
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Không tìm thấy dạng ngữ pháp."); // ghi khoá "message" vào resp
            return ResponseEntity.status(404).body(resp); // trả HTTP 404
        }
        int grammarCount = grammarService.getGrammarsByGroup(group.getId()).size(); // grammarCount = kết quả grammarService.getGrammarsByGroup() → GrammarService.getGrammarsByGroup() dòng 153
        resp.put("success", true); // ghi khoá "success" vào resp
        resp.put("id", group.getId()); // ghi khoá "id" vào resp
        resp.put("typeName", group.getNameVi()); // ghi khoá "typeName" vào resp
        resp.put("grammarCount", grammarCount); // ghi khoá "grammarCount" vào resp
        resp.put("canDelete", grammarCount == 0); // ghi khoá "canDelete" vào resp
        return ResponseEntity.ok(resp); // HTTP 200 kèm dữ liệu
    }

    // ==========================================
    // TRANG HỒ SƠ CONTENT MANAGER
    // ==========================================

    // ===== TRANG HỒ SƠ =====
    // URL: GET /content/profile; kèm 5 dòng nhật ký gần nhất của vai trò Content Manager
    @GetMapping("/profile") // ← gọi từ: templates/admin/vocabulary.html dòng 65, templates/content/dashboard.html dòng 49, templates/content/dashboard.html dòng 904, templates/content/hanja-words.html dòng 44 … (+4)
    public String profilePage(HttpSession session, Model model) { // hàm profilePage: hồ sơ trang (trả String)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (currentUser == null) return "redirect:/login"; // → AuthController.login() dòng 75
        // Không phải Content Manager -> trang Hôm nay
        if (!currentUser.isContentManager()) {
            return "redirect:/today"; // chuyển hướng về /today → LearnerController.today() dòng 119
        }

        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Hồ sơ cá nhân · Content Manager · HOT TOPIK");
        // 5 dòng nhật ký mới nhất của ROLE_CONTENT_MANAGER
        model.addAttribute("recentLogs", adminSystemService.getAuditLogsForRole("ROLE_CONTENT_MANAGER") // → AdminSystemService.getAuditLogsForRole() dòng 130
                .stream().limit(5).collect(java.util.stream.Collectors.toList())); // tạo stream
        // Trả về template src/main/resources/templates/content/profile.html
        return "content/profile"; // → templates/content/profile.html
    }

    // ===== CẬP NHẬT HỒ SƠ (AJAX, JSON) =====
    // URL: POST /content/profile/update (giống AdminController.updateAdminProfile)
    @PostMapping("/profile/update") // ← gọi từ: templates/content/profile.html dòng 448
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateProfile( // hàm updateProfile: cập nhật hồ sơ (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Chưa đăng nhập -> HTTP 401
        if (currentUser == null) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Vui lòng đăng nhập lại!"); // ghi khoá "message" vào resp
            return ResponseEntity.status(401).body(resp); // trả HTTP 401
        }

        // Họ tên
        String fullName = (String) payload.get("fullName");
        // Số điện thoại
        String phone = (String) payload.get("phone");
        // Ảnh đại diện
        String avatar = (String) payload.get("avatar");
        // Giới thiệu
        String bio = (String) payload.get("bio");
        // Chuyên môn
        String specialty = (String) payload.get("specialty");
        // Múi giờ
        String timezone = (String) payload.get("timezone");

        // Họ tên ngoài khoảng 2–40 ký tự -> HTTP 400
        if (fullName == null || fullName.trim().length() < 2 || fullName.trim().length() > 40) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Họ và tên phải từ 2 đến 40 ký tự!"); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Gọi UserService.updateUserProfile(): UPDATE dbo.users
        boolean ok = userService.updateUserProfile(currentUser.getId(), fullName, phone, avatar, bio, specialty, timezone); // → UserService.updateUserProfile() dòng 1052
        // Thành công
        if (ok) {
            // Cập nhật đối tượng session: họ tên
            currentUser.setFullName(fullName.trim());
            // Tên hiển thị
            currentUser.setDisplayName(fullName.trim());
            // Số điện thoại (rỗng -> null)
            if (phone != null) currentUser.setPhone(phone.trim().isEmpty() ? null : phone.trim());
            // Ảnh đại diện
            if (avatar != null) currentUser.setAvatar(avatar.trim().isEmpty() ? null : avatar.trim());
            // Giới thiệu
            if (bio != null) currentUser.setBio(bio.trim().isEmpty() ? null : bio.trim());
            // Chuyên môn
            if (specialty != null) currentUser.setSpecialty(specialty.trim().isEmpty() ? null : specialty.trim());
            // Múi giờ
            if (timezone != null) currentUser.setTimezone(timezone.trim().isEmpty() ? null : timezone.trim());

            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", currentUser);

            // Ghi audit log "Cập nhật hồ sơ"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "UPDATE_PROFILE", // tiếp chuỗi của dòng trên
                    "USER_PROFILE", // tiếp chuỗi của dòng trên
                    "Cập nhật thông tin hồ sơ Content Manager cá nhân", // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    "/content/profile" // tiếp chuỗi của dòng trên
            );

            // Thành công
            resp.put("success", true);
            // Người dùng mới
            resp.put("user", currentUser);
            // Thông báo
            resp.put("message", "Đã cập nhật thông tin hồ sơ thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } else { // trường hợp còn lại
            // Thất bại -> HTTP 400
            resp.put("success", false);
            resp.put("message", "Không thể cập nhật hồ sơ lúc này!"); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

    // ===== XÓA SỐ ĐIỆN THOẠI / KHÔI PHỤC ẢNH ĐẠI DIỆN (AJAX) =====
    // URL: POST /content/profile/clear-field?field=phone|avatar
    @PostMapping("/profile/clear-field") // ← gọi từ: templates/content/profile.html dòng 468, templates/content/profile.html dòng 508
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> clearField( // hàm clearField: xóa trống trường (trả ResponseEntity<Map<String, Ob…)
            @RequestParam("field") String field, // field = tham số query / form
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Chưa đăng nhập -> HTTP 401
        if (currentUser == null) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Vui lòng đăng nhập lại!"); // ghi khoá "message" vào resp
            return ResponseEntity.status(401).body(resp); // trả HTTP 401
        }
        // Xóa số điện thoại
        if ("phone".equalsIgnoreCase(field)) {
            // phone = "" -> service xóa
            userService.updateUserProfile(currentUser.getId(), null, "", null, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Xóa trên session
            currentUser.setPhone(null);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", currentUser);
            // Thành công
            resp.put("success", true);
            resp.put("message", "Đã xóa số điện thoại khỏi hồ sơ!"); // ghi khoá "message" vào resp
            // HTTP 200
            return ResponseEntity.ok(resp);
        // Khôi phục ảnh đại diện
        } else if ("avatar".equalsIgnoreCase(field)) {
            // Ảnh mặc định DiceBear theo email
            String defaultAvatar = "https://api.dicebear.com/7.x/bottts/svg?seed=" + currentUser.getEmail();
            // Lưu vào DB
            userService.updateUserProfile(currentUser.getId(), null, null, defaultAvatar, null, null, null); // → UserService.updateUserProfile() dòng 1052
            // Cập nhật session
            currentUser.setAvatar(defaultAvatar);
            // Ghi lại session
            session.setAttribute("LOGGED_IN_USER", currentUser);
            // Thành công
            resp.put("success", true);
            // Link ảnh mới
            resp.put("avatar", defaultAvatar);
            // Thông báo
            resp.put("message", "Đã khôi phục ảnh đại diện mặc định!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        }
        // Trường không hợp lệ -> HTTP 400
        resp.put("success", false);
        resp.put("message", "Trường thông tin không hợp lệ."); // ghi khoá "message" vào resp
        return ResponseEntity.badRequest().body(resp); // trả HTTP 400
    }

    // ===== ĐỔI MẬT KHẨU (AJAX, JSON) =====
    // URL: POST /content/profile/change-password (body JSON {oldPassword, newPassword})
    @PostMapping("/profile/change-password") // ← gọi từ: templates/content/profile.html dòng 530
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> changePassword( // hàm changePassword: đổi mật khẩu (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> HTTP 401
        if (currentUser == null) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Vui lòng đăng nhập lại!"); // ghi khoá "message" vào resp
            return ResponseEntity.status(401).body(resp); // trả HTTP 401
        }

        // Mật khẩu hiện tại
        String oldPass = (String) payload.get("oldPassword");
        // Mật khẩu mới
        String newPass = (String) payload.get("newPassword");
        // Mật khẩu mới < 6 ký tự -> HTTP 400
        if (newPass == null || newPass.trim().length() < 6) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Mật khẩu mới phải từ 6 ký tự trở lên!"); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }

        // Gọi UserService.changePassword(): so mật khẩu cũ, đúng thì lưu mật khẩu mới
        boolean ok = userService.changePassword(currentUser.getId(), oldPass, newPass); // → UserService.changePassword() dòng 1007
        // Thành công
        if (ok) {
            resp.put("success", true); // ghi khoá "success" vào resp
            resp.put("message", "Đã đổi mật khẩu thành công!"); // ghi khoá "message" vào resp
            // HTTP 200
            return ResponseEntity.ok(resp);
        } else { // trường hợp còn lại
            // Mật khẩu hiện tại sai -> HTTP 400
            resp.put("success", false);
            resp.put("message", "Mật khẩu hiện tại không đúng. Vui lòng kiểm tra lại!"); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

    // ==========================================
    // TỪ CHỐI BÁO LỖI
    // ==========================================

    // ===== API: TỪ CHỐI BÁO LỖI =====
    // URL: POST /content/report/reject (body JSON {reportId, reason}; modal ở tab Xử lý Báo lỗi)
    // QuestionReportService.rejectReport(): đóng báo lỗi (không thưởng Xu) và gửi thông báo giải thích cho học viên
    @PostMapping("/report/reject") // ← gọi từ: templates/content/dashboard.html dòng 1141
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> rejectReport( // hàm rejectReport: từ chối báo lỗi (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Không phải Content Manager -> HTTP 401
        if (currentUser == null || !currentUser.isContentManager()) {
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Chưa đăng nhập hoặc không có quyền."); // ghi khoá "message" vào resp
            return ResponseEntity.status(401).body(resp); // trả HTTP 401
        }
        // Id báo lỗi (thiếu -> null)
        Long reportId = payload.containsKey("reportId") ? Long.valueOf(payload.get("reportId").toString()) : null;
        // Lý do từ chối (thiếu -> "")
        String reason = payload.containsKey("reason") ? payload.get("reason").toString() : "";
        // Có id
        if (reportId != null) {
            // Gọi QuestionReportService.rejectReport()
            boolean ok = questionReportService.rejectReport(reportId, reason, currentUser.getFullName()); // → QuestionReportService.rejectReport() dòng 253
            // Thành công
            if (ok) {
                // Ghi audit log "Từ chối báo lỗi"
                adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                        currentUser.getFullName(), // gọi currentUser.getFullName()
                        currentUser.getRole(), // gọi currentUser.getRole()
                        "REJECT_CONTENT_REPORT", // tiếp chuỗi của dòng trên
                        "CONTENT_REPORT", // tiếp chuỗi của dòng trên
                        "Từ chối báo lỗi #" + reportId + " - Lý do: " + reason, // tiếp chuỗi của dòng trên
                        "127.0.0.1", // tiếp chuỗi của dòng trên
                        "/content?tab=reports&reportId=" + reportId // tiếp chuỗi của dòng trên
                );
                // Thành công
                resp.put("success", true);
                resp.put("message", "Đã từ chối báo lỗi và gửi thông báo giải thích đến học viên!"); // ghi khoá "message" vào resp
                // HTTP 200
                return ResponseEntity.ok(resp);
            }
        }
        // Không có báo lỗi -> HTTP 400
        resp.put("success", false);
        resp.put("message", "Không tìm thấy báo cáo cần từ chối."); // ghi khoá "message" vào resp
        return ResponseEntity.badRequest().body(resp); // trả HTTP 400
    }
    // ===== API: TẠO / SỬA NHÓM NGỮ PHÁP =====
    // URL: POST /content/grammar/group/save (body JSON GrammarGroupForm; id rỗng = tạo mới)
    @PostMapping("/grammar/group/save") // ← gọi từ: templates/content/grammar.html dòng 1200, templates/content/grammar.html dòng 1244
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> saveGrammarGroup( // hàm saveGrammarGroup: lưu ngữ pháp nhóm (trả ResponseEntity<Map<String, Ob…)
            @RequestBody com.hottopik.dto.GrammarGroupForm form, // form = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Chưa đăng nhập hoặc không phải Content Manager -> từ chối
        if (!canEditContent(currentUser)) { // → ContentPortalController.canEditContent() dòng 618
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Bạn không có quyền thực hiện thao tác này."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi GrammarGroupService.saveGroup(): INSERT hoặc UPDATE nhóm
            GrammarGroup saved = grammarGroupService.saveGroup(form); // → GrammarGroupService.saveGroup() dòng 89
            // Ghi audit log "Tạo/Cập nhật nhóm ngữ pháp"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    form.getId() == null ? "CREATE_GRAMMAR_GROUP" : "UPDATE_GRAMMAR_GROUP", // vòng lặp theo chỉ số
                    "GRAMMAR_GROUP", // tiếp chuỗi của dòng trên
                    (form.getId() == null ? "Tạo dạng ngữ pháp mới: \"" : "Cập nhật dạng ngữ pháp: \"") + form.getNameVi() + "\"", // gọi form.getId()
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    "/content/grammar?level=" + saved.getLevel() + "&groupId=" + saved.getId() // tiếp chuỗi của dòng trên
            );
            // Thành công
            resp.put("success", true);
            // Id nhóm
            resp.put("id", saved.getId());
            // Thông báo theo trường hợp
            resp.put("message", form.getId() == null ? "Đã tạo dạng ngữ pháp mới thành công!" : "Đã cập nhật dạng ngữ pháp thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> HTTP 400
            resp.put("success", false);
            resp.put("message", e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

    // ===== API: ẨN / HIỆN 1 NHÓM NGỮ PHÁP =====
    // URL: POST /content/grammar/group/toggle (body JSON {id, active})
    @PostMapping("/grammar/group/toggle") // ← gọi từ: templates/content/grammar.html dòng 1260
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleGrammarGroup( // hàm toggleGrammarGroup: bật/tắt ngữ pháp nhóm (trả ResponseEntity<Map<String, Ob…)
            @RequestBody Map<String, Object> payload, HttpSession session) { // payload = JSON gửi lên trong body
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();
        // Chưa đăng nhập hoặc không phải Content Manager -> từ chối
        if (!canEditContent(AuthHelper.getLoggedInUser(session))) { // → ContentPortalController.canEditContent() dòng 618 → AuthHelper.getLoggedInUser() dòng 16
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Bạn không có quyền thực hiện thao tác này."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Id nhóm
            Integer id = Integer.valueOf(payload.get("id").toString());
            // Trạng thái mong muốn
            boolean active = Boolean.parseBoolean(payload.get("active").toString());
            // Gọi GrammarGroupService.toggleStatus(): lưu trạng thái mới
            GrammarGroup saved = grammarGroupService.toggleStatus(id, active); // → GrammarGroupService.toggleStatus() dòng 150
            // Người thực hiện
            UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
            // Có người dùng -> ghi audit log
            if (currentUser != null) {
                adminSystemService.logAction( // gọi adminSystemService.logAction() → AdminSystemService.logAction() dòng 157
                        currentUser.getFullName(), // gọi currentUser.getFullName()
                        currentUser.getRole(), // gọi currentUser.getRole()
                        "TOGGLE_GRAMMAR_GROUP", // tiếp chuỗi của dòng trên
                        "GRAMMAR_GROUP", // tiếp chuỗi của dòng trên
                        (active ? "Bật" : "Ẩn") + " dạng/nhóm ngữ pháp: \"" + saved.getNameVi() + "\"", // gọi saved.getNameVi()
                        "127.0.0.1", // tiếp chuỗi của dòng trên
                        "/content/grammar?level=" + saved.getLevel() + "&groupId=" + saved.getId() // tiếp chuỗi của dòng trên
                );
            }
            // Thành công
            resp.put("success", true);
            // Id nhóm
            resp.put("id", saved.getId());
            // Trạng thái thật sau khi lưu
            resp.put("active", "ACTIVE".equalsIgnoreCase(saved.getStatus()));
            // Thông báo
            resp.put("message", active ? "Đã bật dạng/nhóm ngữ pháp." : "Đã ẩn dạng/nhóm ngữ pháp.");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> HTTP 400
            resp.put("success", false);
            resp.put("message", e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }
    // ===== API: CẬP NHẬT MẪU NGỮ PHÁP =====
    // URL: POST /content/grammar/update (body JSON GrammarForm); giữ thứ tự và id các ví dụ cũ
    @PostMapping("/grammar/update")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateGrammar( // hàm updateGrammar: cập nhật ngữ pháp (trả ResponseEntity<Map<String, Ob…)
            @RequestBody com.hottopik.dto.GrammarForm form, // form = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // JSON trả về
        Map<String, Object> resp = new HashMap<>();

        // Chưa đăng nhập hoặc không phải Content Manager -> từ chối
        if (!canEditContent(currentUser)) { // → ContentPortalController.canEditContent() dòng 618
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Bạn không có quyền thực hiện thao tác này."); // ghi khoá "message" vào resp
            return ResponseEntity.status(403).body(resp); // trả HTTP 403
        }

        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi GrammarService.updateGrammar(): UPDATE mẫu + ví dụ
            grammarService.updateGrammar(form); // → GrammarService.updateGrammar() dòng 513
            // Mẫu ngữ pháp cho nhật ký
            String patternInfo = form.getPattern() != null ? form.getPattern() : ("ID #" + form.getId());
            // Link mở lại nhóm
            String gUrl = form.getLevel() != null && form.getGroupId() != null
                    ? "/content/grammar?level=" + form.getLevel() + "&groupId=" + form.getGroupId() // tiếp biểu thức của dòng trên
                    : "/content/grammar"; // tiếp biểu thức của dòng trên
            // Ghi audit log "Cập nhật ngữ pháp"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    currentUser.getFullName(), // gọi currentUser.getFullName()
                    currentUser.getRole(), // gọi currentUser.getRole()
                    "UPDATE_GRAMMAR", // tiếp chuỗi của dòng trên
                    "GRAMMAR", // tiếp chuỗi của dòng trên
                    "Cập nhật mẫu ngữ pháp \"" + patternInfo + "\"", // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    gUrl // tiếp câu lệnh của dòng trên
            );
            // Thành công
            resp.put("success", true);
            resp.put("message", "Đã cập nhật mẫu ngữ pháp thành công!"); // ghi khoá "message" vào resp
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> HTTP 400
            resp.put("success", false);
            resp.put("message", "Lỗi cập nhật: " + e.getMessage()); // ghi khoá "message" vào resp
            return ResponseEntity.badRequest().body(resp); // trả HTTP 400
        }
    }

}
