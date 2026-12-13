// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Enum trạng thái phiên bản lộ trình (DRAFT, PUBLISHED, ARCHIVED...)
import com.hottopik.entity.exam.ProgramStatus;
// Entity 1 phiên bản lộ trình mẫu (bảng dbo.program_versions)
import com.hottopik.entity.exam.ProgramVersion;
// Entity 1 dạng câu nằm trong lộ trình, có thứ tự (bảng dbo.program_version_items)
import com.hottopik.entity.exam.ProgramVersionItem;
// Entity khuôn dạng câu (bảng dbo.question_templates)
import com.hottopik.entity.exam.QuestionTemplate;
// Enum kỹ năng (LISTENING, READING, WRITING)
import com.hottopik.entity.exam.Skill;
// Enum cấp độ thi (TOPIK_I, TOPIK_II)
import com.hottopik.entity.exam.Track;
// Thông tin người thao tác + hằng vai trò
import com.hottopik.service.exam.Actor;
// Ngoại lệ nghiệp vụ có thông báo tiếng Việt
import com.hottopik.service.exam.ExamDomainException;
// Service quản lý phiên bản lộ trình mẫu
import com.hottopik.service.exam.ProgramRoadmapService;
// Bộ dựng lịch mẫu (xem trước lộ trình sẽ rải bài thế nào theo số ngày)
import com.hottopik.service.exam.RoadmapSketch;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Request HTTP (lấy URL hiện tại để quay lại sau đăng nhập)
import jakarta.servlet.http.HttpServletRequest;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// Các annotation @GetMapping, @PostMapping, @RequestMapping, @PathVariable, @RequestParam
import org.springframework.web.bind.annotation.*;
// Gửi thông báo flash sang trang sau redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Danh sách có thể thêm phần tử
import java.util.ArrayList;
// Kiểu danh sách
import java.util.List;

// Controller trang "Lộ trình học" của Content Manager: sắp thứ tự dạng câu và kích hoạt phát hành trực tiếp
@Controller
// Mọi URL trong lớp này bắt đầu bằng /content/roadmap (RoleSecurityInterceptor chỉ cho Content Manager vào)
@RequestMapping("/content/roadmap")
public class ContentRoadmapController { // khai báo class ContentRoadmapController

    // Service phiên bản lộ trình, tiêm qua constructor
    private final ProgramRoadmapService programs;

    // Constructor: Spring truyền ProgramRoadmapService vào
    // [Luồng] Constructor: Spring tự tạo bean ContentRoadmapController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public ContentRoadmapController(ProgramRoadmapService programs) {
        // Gán service lộ trình
        this.programs = programs;
    }

    // Dữ liệu 1 cột của trang soạn: 1 track (TOPIK I hoặc II), các dạng đã xếp trong lộ trình, các khuôn còn thêm được
    public record TrackColumn(Track track, List<ProgramVersionItem> items, List<QuestionTemplate> available) {
    }

    // ===== DANH SÁCH PHIÊN BẢN LỘ TRÌNH =====
    // URL: GET /content/roadmap
    // Trả về view content/roadmap/list.html
    @GetMapping // ← gọi từ: templates/admin/vocabulary.html dòng 162, templates/content/dashboard.html dòng 143, templates/content/dashboard.html dòng 882, templates/content/grammar.html dòng 253 … (+4)
    public String list(HttpSession session, HttpServletRequest request, Model model) { // hàm list: danh sách (trả String)
        // Lấy người dùng có quyền xem (hàm viewer() bên dưới)
        UserDTO user = viewer(session); // → ContentRoadmapController.viewer() dòng 267
        // Không có quyền -> denied() chuyển về /login (nhớ URL) hoặc /today
        if (user == null) return denied(session, request); // → ContentRoadmapController.denied() dòng 278
        // Gắn thuộc tính chung (người dùng, quyền sửa, tiêu đề) - hàm common() bên dưới
        common(model, user, "Lộ trình học"); // → ContentRoadmapController.common() dòng 311
        // Gọi ProgramRoadmapService.list(): mọi phiên bản lộ trình
        model.addAttribute("versions", programs.list()); // → ProgramRoadmapService.list() dòng 37
        // Gọi ProgramRoadmapService.published(): phiên bản đang phát hành (học viên đang học theo)
        model.addAttribute("published", programs.published()); // → ProgramRoadmapService.published() dòng 43
        // Gọi ProgramRoadmapService.openCopy(): bản nháp đang mở (nếu có) để nhắc sửa tiếp thay vì tạo mới
        model.addAttribute("openCopy", programs.openCopy()); // → ProgramRoadmapService.openCopy() dòng 49
        // Gọi ProgramRoadmapService.itemCounts(): số dạng câu trong mỗi phiên bản
        model.addAttribute("itemCounts", programs.itemCounts()); // → ProgramRoadmapService.itemCounts() dòng 56
        // Trả về template src/main/resources/templates/content/roadmap/list.html
        return "content/roadmap/list"; // → templates/content/roadmap/list.html
    }

    // ===== TẠO BẢN NHÁP MỚI =====
    // URL: POST /content/roadmap (nút "Tạo bản nháp" ở list.html)
    @PostMapping // ← gọi từ: templates/content/roadmap/editor.html dòng 53, templates/content/roadmap/list.html dòng 40
    public String createDraft(HttpSession session, RedirectAttributes ra) { // hàm createDraft: tạo Draft (trả String)
        // mutate() kiểm tra quyền Content Manager rồi chạy thao tác; lỗi thì quay về /content/roadmap
        return mutate(session, ra, "/content/roadmap", actor -> { // → ContentRoadmapController.mutate() dòng 331
            // Gọi ProgramRoadmapService.createDraft(): sao chép bản đang phát hành thành bản nháp mới
            ProgramVersion draft = programs.createDraft(actor); // → ProgramRoadmapService.createDraft() dòng 136
            // Thông báo thành công kèm mã phiên bản
            ra.addFlashAttribute("flashOk", "Đã tạo bản nháp " + draft.getVersionCode() + ". Học viên vẫn học theo bản đang phát hành.");
            // Mở trang soạn của bản nháp vừa tạo (editor() bên dưới)
            return "redirect:/content/roadmap/" + draft.getId(); // → ContentRoadmapController.list() dòng 70
        });
    }

    // ===== TRANG SOẠN 1 PHIÊN BẢN LỘ TRÌNH =====
    // URL: GET /content/roadmap/{id}?days=90&perDay=0&track=TOPIK_I
    // days / perDay / track là tham số cho phần "xem trước lịch mẫu"
    // Trả về view content/roadmap/editor.html
    @GetMapping("/{id}") // ← gọi từ: templates/content/roadmap/editor.html dòng 213, templates/content/roadmap/list.html dòng 47, templates/content/roadmap/list.html dòng 70
    public String editor(@PathVariable Long id, // hàm editor: editor (trả String)
                         @RequestParam(defaultValue = "90") int days, // days = tham số query / form (mặc định 90)
                         @RequestParam(defaultValue = "0") int perDay, // perDay = tham số query / form (mặc định 0)
                         @RequestParam(defaultValue = "TOPIK_I") String track, // track = tham số query / form (mặc định TOPIK_I)
                         HttpSession session, HttpServletRequest request, Model model) { // session = phiên đăng nhập (session); request = request HTTP; model = dữ liệu đưa sang view
        // Lấy người dùng có quyền xem
        UserDTO user = viewer(session); // → ContentRoadmapController.viewer() dòng 267
        // Không có quyền -> chuyển hướng
        if (user == null) return denied(session, request); // → ContentRoadmapController.denied() dòng 278
        // Phiên bản lộ trình đang mở
        ProgramVersion program;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ProgramRoadmapService.get(): nạp phiên bản theo id
            program = programs.get(id); // → ProgramRoadmapService.get() dòng 66
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Không tìm thấy -> quay về danh sách
            return "redirect:/content/roadmap"; // → ContentRoadmapController.list() dòng 70
        }
        // Gắn thuộc tính chung, tiêu đề có mã phiên bản
        common(model, user, "Lộ trình " + program.getVersionCode()); // → ContentRoadmapController.common() dòng 311
        // Gọi ProgramRoadmapService.itemsOf(): các dạng câu trong phiên bản, theo thứ tự
        List<ProgramVersionItem> rows = programs.itemsOf(id); // → ProgramRoadmapService.itemsOf() dòng 72
        // Danh sách cột (mỗi track 1 cột)
        List<TrackColumn> columns = new ArrayList<>();
        // Duyệt từng track: TOPIK_I, TOPIK_II
        for (Track value : Track.values()) {
            // Các dạng thuộc track này (dựa vào track của khuôn dạng câu)
            List<ProgramVersionItem> inTrack = rows.stream().filter(i -> i.getTemplate().getTrack() == value).toList();
            // Tạo cột: dạng đã xếp + ProgramRoadmapService.addable() = khuôn còn có thể thêm vào track này
            columns.add(new TrackColumn(value, inTrack, programs.addable(value, rows))); // → ProgramRoadmapService.addable() dòng 79
        }
        // Phiên bản lộ trình cho template
        model.addAttribute("program", program);
        // Hai cột TOPIK I / TOPIK II
        model.addAttribute("columns", columns);
        // Chỉ sửa được khi phiên bản là bản nháp VÀ người dùng là Content Manager
        model.addAttribute("editable", program.getStatus() == ProgramStatus.DRAFT && Actor.ROLE_CONTENT.equalsIgnoreCase(user.getRole()));
        // Track được chọn để xem trước lịch mẫu (mặc định TOPIK I)
        Track previewTrack = "TOPIK_II".equalsIgnoreCase(track) ? Track.TOPIK_II : Track.TOPIK_I;
        // Track đang xem trước
        model.addAttribute("previewTrack", previewTrack);
        // Số ngày của lịch mẫu
        model.addAttribute("days", days);
        // Số bài mỗi ngày của lịch mẫu
        model.addAttribute("perDay", perDay);
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi ProgramRoadmapService.preview(): dựng lịch mẫu (RoadmapSketch) cho track và số ngày đã chọn
            RoadmapSketch.Result preview = programs.preview(program, previewTrack, days); // → ProgramRoadmapService.preview() dòng 95
            // Kết quả lịch mẫu (tổng số buổi, số buổi ôn tuần, mini test...)
            model.addAttribute("preview", preview);
            // Chỉ hiện 21 ngày đầu (3 tuần) trên bảng xem trước
            model.addAttribute("previewDays", preview.days().stream().limit(21).toList());
            // Gọi RoadmapSketch.incomplete(): các dạng chưa có chỗ hoặc chưa đủ số lần học
            model.addAttribute("shortfalls", RoadmapSketch.incomplete(preview, program.getSessionsPerType())); // → RoadmapSketch.incomplete() dòng 107
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Không dựng được lịch (vd số ngày quá ít) -> hiện thông báo lỗi ở khu xem trước
            model.addAttribute("previewError", e.getMessage());
        }
        // Trả về template src/main/resources/templates/content/roadmap/editor.html
        return "content/roadmap/editor"; // → templates/content/roadmap/editor.html
    }

    // ===== LƯU QUY TẮC LỘ TRÌNH =====
    // URL: POST /content/roadmap/{id}/settings (form "Quy tắc" ở editor.html)
    // Dữ liệu: ghi chú, các mốc ôn lại, tỉ lệ chia giai đoạn, số buổi mỗi dạng, số câu mỗi buổi
    @PostMapping("/{id}/settings") // ← gọi từ: templates/content/roadmap/editor.html dòng 63
    public String saveSettings(@PathVariable Long id, // hàm saveSettings: lưu Settings (trả String)
                               @RequestParam(required = false) String note, // note = tham số query / form (không bắt buộc)
                               @RequestParam String reviewOffsets, // reviewOffsets = tham số query / form
                               @RequestParam String phaseSplit, // phaseSplit = tham số query / form
                               @RequestParam int sessions, // sessions = tham số query / form
                               @RequestParam int questions, // questions = tham số query / form
                               HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // mutate() kiểm tra quyền rồi chạy; lỗi thì quay về trang soạn
        return mutate(session, ra, "/content/roadmap/" + id, actor -> { // → ContentRoadmapController.mutate() dòng 331
            // Gọi ProgramRoadmapService.saveSettings(): kiểm tra giá trị hợp lệ (ProgramRules) rồi lưu vào phiên bản
            programs.saveSettings(id, note, reviewOffsets, phaseSplit, sessions, questions, actor); // → ProgramRoadmapService.saveSettings() dòng 158
            // Thông báo thành công
            ra.addFlashAttribute("flashOk", "Đã lưu quy tắc lộ trình.");
            // Quay lại trang soạn
            return "redirect:/content/roadmap/" + id; // → ContentRoadmapController.list() dòng 70
        });
    }

    // ===== ĐỔI THỨ TỰ 1 DẠNG (LÊN/XUỐNG) =====
    // URL: POST /content/roadmap/{id}/items/{itemId}/move?dir=up|down (nút mũi tên ở editor.html)
    @PostMapping("/{id}/items/{itemId}/move") // ← gọi từ: templates/content/roadmap/editor.html dòng 131, templates/content/roadmap/editor.html dòng 144
    public String move(@PathVariable Long id, @PathVariable Long itemId, @RequestParam String dir, // hàm move: move (trả String)
                       @RequestParam(required = false) String track, // track = tham số query / form (không bắt buộc)
                       @RequestParam(required = false) Integer days, // days = tham số query / form (không bắt buộc)
                       @RequestParam(required = false) Integer perDay, // perDay = tham số query / form (không bắt buộc)
                       HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // mutate() kiểm tra quyền; nơi quay lại giữ nguyên bộ lọc xem trước (editorPath)
        return mutate(session, ra, editorPath(id, track, days, perDay), actor -> { // → ContentRoadmapController.mutate() dòng 331 → ContentRoadmapController.editorPath() dòng 298
            // Gọi ProgramRoadmapService.move(): "up" = -1 (lên 1 bậc), còn lại = +1 (xuống 1 bậc)
            programs.move(id, itemId, "up".equals(dir) ? -1 : 1, actor); // → ProgramRoadmapService.move() dòng 176
            // Quay lại trang soạn với bộ lọc cũ
            return "redirect:" + editorPath(id, track, days, perDay); // → ContentRoadmapController.editorPath() dòng 298
        });
    }

    // ===== GỠ 1 DẠNG KHỎI LỘ TRÌNH =====
    // URL: POST /content/roadmap/{id}/items/{itemId}/remove (nút "Gỡ" ở editor.html)
    @PostMapping("/{id}/items/{itemId}/remove") // ← gọi từ: templates/content/roadmap/editor.html dòng 157
    public String remove(@PathVariable Long id, @PathVariable Long itemId, // hàm remove: gỡ (trả String)
                         @RequestParam(required = false) String track, // track = tham số query / form (không bắt buộc)
                         @RequestParam(required = false) Integer days, // days = tham số query / form (không bắt buộc)
                         @RequestParam(required = false) Integer perDay, // perDay = tham số query / form (không bắt buộc)
                         HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // mutate() kiểm tra quyền
        return mutate(session, ra, editorPath(id, track, days, perDay), actor -> { // → ContentRoadmapController.mutate() dòng 331 → ContentRoadmapController.editorPath() dòng 298
            // Gọi ProgramRoadmapService.remove(): xóa dạng khỏi bản nháp và đánh lại thứ tự
            programs.remove(id, itemId, actor); // → ProgramRoadmapService.remove() dòng 199
            // Thông báo thành công
            ra.addFlashAttribute("flashOk", "Đã gỡ dạng khỏi lộ trình.");
            // Quay lại trang soạn với bộ lọc cũ
            return "redirect:" + editorPath(id, track, days, perDay); // → ContentRoadmapController.editorPath() dòng 298
        });
    }

    // ===== THÊM 1 DẠNG VÀO LỘ TRÌNH =====
    // URL: POST /content/roadmap/{id}/items (chọn khuôn ở ô "Thêm dạng" rồi bấm thêm)
    @PostMapping("/{id}/items") // ← gọi từ: templates/content/roadmap/editor.html dòng 172
    public String add(@PathVariable Long id, @RequestParam Long templateId, // hàm add: thêm (trả String)
                      @RequestParam(required = false) String track, // track = tham số query / form (không bắt buộc)
                      @RequestParam(required = false) Integer days, // days = tham số query / form (không bắt buộc)
                      @RequestParam(required = false) Integer perDay, // perDay = tham số query / form (không bắt buộc)
                      HttpSession session, RedirectAttributes ra) { // session = phiên đăng nhập (session); ra = thông báo flash qua redirect
        // mutate() kiểm tra quyền
        return mutate(session, ra, editorPath(id, track, days, perDay), actor -> { // → ContentRoadmapController.mutate() dòng 331 → ContentRoadmapController.editorPath() dòng 298
            // Gọi ProgramRoadmapService.add(): thêm khuôn templateId vào cuối lộ trình của track tương ứng
            programs.add(id, templateId, actor); // → ProgramRoadmapService.add() dòng 210
            // Thông báo thành công
            ra.addFlashAttribute("flashOk", "Đã thêm dạng vào cuối lộ trình của track đó.");
            // Quay lại trang soạn với bộ lọc cũ
            return "redirect:" + editorPath(id, track, days, perDay); // → ContentRoadmapController.editorPath() dòng 298
        });
    }

    // ===== KÍCH HOẠT PHÁT HÀNH LỘ TRÌNH =====
    // URL: POST /content/roadmap/{id}/publish (nút "Kích hoạt" ở editor.html)
    @PostMapping("/{id}/publish") // ← gọi từ: templates/content/roadmap/editor.html dòng 201
    public String publish(@PathVariable Long id, HttpSession session, RedirectAttributes ra) { // hàm publish: publish (trả String)
        // mutate() kiểm tra quyền
        return mutate(session, ra, "/content/roadmap/" + id, actor -> { // → ContentRoadmapController.mutate() dòng 331
            // Gọi ProgramRoadmapService.activateDirectly(): bản nháp thành bản phát hành, bản cũ chuyển lưu trữ
            // (không qua Admin duyệt)
            programs.activateDirectly(id, actor); // → ProgramRoadmapService.activateDirectly() dòng 242
            // Thông báo thành công
            ra.addFlashAttribute("flashOk", "Đã kích hoạt lộ trình mới thành công.");
            // Quay lại trang soạn
            return "redirect:/content/roadmap/" + id; // → ContentRoadmapController.list() dòng 70
        });
    }

    // Hàm phụ: trả người dùng nếu là Content Manager hoặc Admin, ngược lại null
    // (Admin đã bị RoleSecurityInterceptor chặn khỏi /content trước khi tới đây)
    // [Luồng] Gọi từ: ContentRoadmapController.list() dòng 72, ContentRoadmapController.editor() dòng 115
    private static UserDTO viewer(HttpSession session) {
        // Lấy người dùng từ session
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> null
        if (user == null) return null;
        // So vai trò với hằng trong Actor
        return Actor.ROLE_CONTENT.equalsIgnoreCase(user.getRole()) ? user : null;
    }

    // Hàm phụ: nơi chuyển hướng khi không có quyền
    // [Luồng] Gọi từ: ContentRoadmapController.list() dòng 74, ContentRoadmapController.editor() dòng 117
    private static String denied(HttpSession session, HttpServletRequest request) {
        // Chưa đăng nhập: nhớ URL hiện tại để AuthController quay lại sau khi đăng nhập
        if (AuthHelper.getLoggedInUser(session) == null) { // → AuthHelper.getLoggedInUser() dòng 16
            // Đường dẫn đang mở
            String path = request.getRequestURI();
            // Chuỗi tham số query (nếu có)
            String query = request.getQueryString();
            // Ghép query vào đường dẫn
            if (query != null && !query.isBlank()) path = path + "?" + query;
            // Lưu vào session khóa RETURN_AFTER_LOGIN (AuthController đọc sau khi đăng nhập thành công)
            session.setAttribute("RETURN_AFTER_LOGIN", path);
            // Chuyển tới trang đăng nhập
            return "redirect:/login";
        }
        // Đã đăng nhập nhưng sai vai trò -> trang Hôm nay của học viên
        return "redirect:/today";
    }

    // Hàm phụ: tạo đường dẫn trang soạn giữ nguyên bộ lọc lịch mẫu, để sau khi sắp xếp trang không về giá trị mặc định
    // [Luồng] Gọi từ: ContentRoadmapController.move() dòng 202, 206, ContentRoadmapController.remove() dòng 219, 225, ContentRoadmapController.add() dòng 238, 244
    private static String editorPath(Long id, String track, Integer days, Integer perDay) {
        // Track hợp lệ: TOPIK_II nếu đúng chữ, còn lại TOPIK_I
        String chosen = "TOPIK_II".equalsIgnoreCase(track) ? "TOPIK_II" : "TOPIK_I";
        // Số ngày: mặc định 60, ép vào khoảng 31..200
        int safeDays = days == null ? 60 : Math.max(31, Math.min(200, days));
        // Số bài mỗi ngày: mặc định 2, ép vào khoảng 1..4
        int safePerDay = perDay == null ? 2 : Math.max(1, Math.min(4, perDay));
        // Ghép đường dẫn đầy đủ
        return "/content/roadmap/" + id + "?track=" + chosen + "&days=" + safeDays + "&perDay=" + safePerDay;
    }

    // Hàm phụ: gắn các thuộc tính chung của các trang lộ trình
    // [Luồng] Gọi từ: ContentRoadmapController.list() dòng 76, ContentRoadmapController.editor() dòng 128
    private static void common(Model model, UserDTO user, String title) {
        // Người dùng hiện tại cho thanh bên cổng Content
        model.addAttribute("currentUser", user);
        // Chỉ Content Manager được sửa
        model.addAttribute("canEdit", Actor.ROLE_CONTENT.equalsIgnoreCase(user.getRole()));
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", title);
        // Hằng kỹ năng Viết để template so sánh (đánh dấu dạng Viết)
        model.addAttribute("writingSkill", Skill.WRITING);
    }

    // Giao diện hàm 1 phương thức: thao tác cần chạy, nhận người thao tác (Actor), trả về chuỗi redirect
    @FunctionalInterface
    private interface Action { // khai báo interface Action
        // Chạy thao tác
        String run(Actor actor);
    }

    // Hàm phụ dùng chung cho mọi thao tác ghi: kiểm tra quyền, chạy action, bắt lỗi và hiện thông báo
    // [Luồng] Gọi từ: ContentRoadmapController.createDraft() dòng 94, ContentRoadmapController.saveSettings() dòng 183, ContentRoadmapController.move() dòng 202, ContentRoadmapController.remove() dòng 219, ContentRoadmapController.add() dòng 238, ContentRoadmapController.publish() dòng 253
    private String mutate(HttpSession session, RedirectAttributes ra, String fallback, Action action) {
        // Lấy người dùng đăng nhập
        UserDTO user = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập -> trang đăng nhập
        if (user == null) return "redirect:/login";
        // Không phải Content Manager -> không được ghi
        if (!Actor.ROLE_CONTENT.equalsIgnoreCase(user.getRole())) {
            // Thông báo lỗi quyền
            ra.addFlashAttribute("flashError", "Chỉ Content Manager được thực hiện thao tác này.");
            // Quay về trang fallback
            return "redirect:" + fallback;
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Tạo Actor từ người dùng (Actor.of) và chạy thao tác; trả về chuỗi redirect do thao tác quyết định
            return action.run(Actor.of(user)); // → ContentRoadmapController.Action.run() dòng 326 → Actor.of() dòng 20
        } catch (ExamDomainException e) { // nếu gặp lỗi ExamDomainException
            // Lỗi nghiệp vụ -> hiện thông báo tiếng Việt từ service
            ra.addFlashAttribute("flashError", e.getMessage());
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khác -> hiện thông báo chung kèm chi tiết
            ra.addFlashAttribute("flashError", "Có lỗi xảy ra: " + e.getMessage());
        }
        // Có lỗi thì quay về trang fallback
        return "redirect:" + fallback;
    }
}
