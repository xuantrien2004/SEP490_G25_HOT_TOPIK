// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO kết quả nhập Excel 1 bước (số dòng thành công, lỗi)
import com.hottopik.dto.HanjaImportResultDTO;
// DTO 1 chữ Hán (gốc Hán Việt) kèm từ liên quan
import com.hottopik.dto.HanjaRootDTO;
// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Service ghi audit log
import com.hottopik.service.AdminSystemService;
// Service Kho từ Hán Việt: CRUD chữ Hán, từ liên quan, nhập/xuất Excel
import com.hottopik.service.HanjaService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Header HTTP (tải file Excel)
import org.springframework.http.HttpHeaders;
// Mã trạng thái HTTP
import org.springframework.http.HttpStatus;
// Kiểu nội dung
import org.springframework.http.MediaType;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @RequestMapping, @GetMapping, @PostMapping, @PutMapping, @DeleteMapping, @PathVariable, @RequestParam, @RequestBody, @ResponseBody
import org.springframework.web.bind.annotation.*;
// File tải lên (Excel)
import org.springframework.web.multipart.MultipartFile;

// Map có thể thêm phần tử (dùng làm JSON trả về)
import java.util.HashMap;
// Kiểu danh sách
import java.util.List;
// Kiểu map key-value
import java.util.Map;

// Controller Kho từ Hán Việt của Content Manager (thuộc "Quản lý Lý thuyết")
// Gồm trang quản lý + các API JSON mà JS trên content/hanja.html và content/hanja-words.html gọi
@Controller
// Tiền tố URL: /content/hanja (chỉ Content Manager, RoleSecurityInterceptor kiểm tra)
@RequestMapping("/content/hanja")
public class ContentHanjaController { // khai báo class ContentHanjaController

    // Service Kho từ Hán Việt
    private final HanjaService hanjaService;

    // Tiêm service nhật ký nếu có (không bắt buộc)
    @Autowired(required = false)
    // Service ghi audit log
    private AdminSystemService adminSystemService;

    // Constructor: Spring truyền HanjaService vào
    // [Luồng] Constructor: Spring tự tạo bean ContentHanjaController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired
    public ContentHanjaController(HanjaService hanjaService) { // constructor ContentHanjaController
        // Gán service
        this.hanjaService = hanjaService;
    }

    // Hàm phụ: ghi 1 dòng audit log cho thao tác Hán Việt (đối tượng "HANJA"), kèm link targetUrl để mở lại đúng chỗ
    // [Luồng] Gọi từ: ContentHanjaController.createRoot() dòng 179, ContentHanjaController.updateRoot() dòng 222, ContentHanjaController.deleteRoot() dòng 267, ContentHanjaController.toggleRootStatus() dòng 342, ContentHanjaController.createWord() dòng 386, ContentHanjaController.updateWord() dòng 424 … (+4 nơi khác)
    private void logHanja(HttpSession session, String action, String details, String targetUrl) {
        // Không có service nhật ký -> bỏ qua
        if (adminSystemService == null) return;
        // Người thực hiện lấy từ session (có thể null)
        UserDTO u = session != null ? AuthHelper.getLoggedInUser(session) : null; // → AuthHelper.getLoggedInUser() dòng 16
        // Tên người thực hiện; không có thì ghi "Content Manager"
        String actorName = u != null && u.getFullName() != null ? u.getFullName() : "Content Manager";
        // Vai trò; không có thì ghi ROLE_CONTENT_MANAGER
        String actorRole = u != null && u.getRole() != null ? u.getRole() : "ROLE_CONTENT_MANAGER";
        // Gọi AdminSystemService.logAction(): INSERT 1 dòng audit log
        adminSystemService.logAction(actorName, actorRole, action, "HANJA", details, "127.0.0.1", targetUrl); // → AdminSystemService.logAction() dòng 165
    }

    // ===== TRANG KHO TỪ HÁN VIỆT =====
    // URL: GET /content/hanja?query=...&status=... (menu "Kho từ Hán Việt" ở cổng Content)
    // Trả về view content/hanja.html: bộ đếm + danh sách chữ Hán (tìm kiếm, lọc trạng thái)
    @GetMapping // ← gọi từ: templates/admin/vocabulary.html dòng 115, templates/content/dashboard.html dòng 98, templates/content/dashboard.html dòng 894, templates/content/grammar.html dòng 206 … (+5)
    public String viewHanjaManagement( // hàm viewHanjaManagement: trang Hán tự Management (trả String)
            @RequestParam(value = "query", required = false) String query, // query = tham số query / form (không bắt buộc)
            @RequestParam(value = "status", required = false) String status, // status = tham số query / form (không bắt buộc)
            HttpSession session, // session = phiên đăng nhập (session)
            Model model) { // model = dữ liệu đưa sang view

        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập (interceptor đã chặn, phòng gọi thẳng) -> về trang đăng nhập
        if (currentUser == null) return "redirect:/login?unauthorized=1"; // → AuthController.login() dòng 75

        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Cổng đang dùng (thanh bên hiện menu Content)
        model.addAttribute("currentRole", "content");
        // Tên vai trò hiển thị
        model.addAttribute("roleTitle", currentUser.getRoleName() != null ? currentUser.getRoleName() : "Content Manager");
        // Họ tên trên thanh bên
        model.addAttribute("userName", currentUser.getFullName());
        // Email trên thanh bên
        model.addAttribute("userEmail", currentUser.getEmail());
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Kho từ Hán Việt · Quản lý Lý thuyết · HOT TOPIK");

        // Bộ đếm ở đầu trang
        // Tổng số chữ Hán
        model.addAttribute("totalRootsCount", hanjaService.getTotalRootsCount()); // → HanjaServiceImpl.getTotalRootsCount() dòng 427
        // Số chữ Hán đang hiển thị (ACTIVE)
        model.addAttribute("activeRootsCount", hanjaService.getActiveRootsCount()); // → HanjaServiceImpl.getActiveRootsCount() dòng 434
        // Số chữ Hán bản nháp (DRAFT)
        model.addAttribute("draftRootsCount", hanjaService.getDraftRootsCount()); // → HanjaServiceImpl.getDraftRootsCount() dòng 441
        // Tổng số từ liên quan
        model.addAttribute("totalRelatedWordsCount", hanjaService.getTotalRelatedWordsCount()); // → HanjaServiceImpl.getTotalRelatedWordsCount() dòng 448

        // Danh sách ban đầu
        // Gọi HanjaService.getAllHanjaRoots(): lọc theo từ khóa + trạng thái
        List<HanjaRootDTO> roots = hanjaService.getAllHanjaRoots(query, status); // → HanjaServiceImpl.getAllHanjaRoots() dòng 65
        // Danh sách chữ Hán cho bảng
        model.addAttribute("hanjaRoots", roots);
        // Giữ lại từ khóa đang tìm
        model.addAttribute("currentQuery", query != null ? query : "");
        // Giữ lại trạng thái đang lọc
        model.addAttribute("currentStatus", status != null ? status : "");

        // Trả về template src/main/resources/templates/content/hanja.html
        return "content/hanja"; // → templates/content/hanja.html
    }

    // ===== API: DANH SÁCH CHỮ HÁN (JSON) =====
    // URL: GET /content/hanja/api/list?query=&status= (JS ở content/hanja.html gọi khi tìm kiếm/lọc không tải lại trang)
    @GetMapping("/api/list")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<List<HanjaRootDTO>> listRoots( // hàm listRoots: danh sách Roots (trả ResponseEntity<List<HanjaRoot…)
            @RequestParam(value = "query", required = false) String query, // query = tham số query / form (không bắt buộc)
            @RequestParam(value = "status", required = false) String status) { // status = tham số query / form (không bắt buộc)
        // Gọi HanjaService.getAllHanjaRoots() và trả HTTP 200
        return ResponseEntity.ok(hanjaService.getAllHanjaRoots(query, status)); // → HanjaServiceImpl.getAllHanjaRoots() dòng 65
    }

    // ===== API: CHI TIẾT 1 CHỮ HÁN (JSON) =====
    // URL: GET /content/hanja/api/{id} (mở modal sửa chữ Hán)
    @GetMapping("/api/{id}") // ← gọi từ: templates/content/hanja-words.html dòng 987, templates/content/hanja-words.html dòng 1082, templates/content/hanja-words.html dòng 1208, templates/content/hanja.html dòng 1439 … (+2)
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> getRootDetail(@PathVariable("id") Integer id) { // hàm getRootDetail: lấy gốc chi tiết (trả ResponseEntity<?>)
        // Gọi HanjaService.getHanjaRootById(): chữ Hán kèm từ liên quan; null nếu không có
        HanjaRootDTO dto = hanjaService.getHanjaRootById(id); // → HanjaServiceImpl.getHanjaRootById() dòng 78
        // Không tìm thấy
        if (dto == null) {
            // JSON lỗi
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo
            err.put("message", "Không tìm thấy từ Hán Việt có ID: " + id);
            // HTTP 404
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(err);
        }
        // HTTP 200 kèm dữ liệu chữ Hán
        return ResponseEntity.ok(dto);
    }

    // ===== API: THÊM CHỮ HÁN THỦ CÔNG =====
    // URL: POST /content/hanja/api/create (form "Thêm chữ Hán" ở content/hanja.html, body JSON)
    @PostMapping("/api/create") // ← gọi từ: templates/content/hanja.html dòng 1543
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> createRoot(@RequestBody HanjaRootDTO dto, HttpSession session) { // hàm createRoot: tạo gốc (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi HanjaService.createHanjaRoot(): kiểm tra trùng/thiếu dữ liệu rồi INSERT chữ Hán
            HanjaRootDTO created = hanjaService.createHanjaRoot(dto); // → HanjaServiceImpl.createHanjaRoot() dòng 88
            // Ghi audit log "Thêm chữ Hán", link tới trang từ liên quan của chữ vừa tạo
            logHanja(session, "CREATE_HANJA", "Thêm chữ Hán mới: " + created.getHanjaChar() + " (" + created.getSinoVi() + ")", // → ContentHanjaController.logHanja() dòng 69
                    "/content/hanja/" + created.getId() + "/words"); // tiếp chuỗi của dòng trên
            // JSON trả về
            Map<String, Object> resp = new HashMap<>();
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Thêm từ Hán Việt '" + created.getHanjaChar() + "' thành công!");
            // Dữ liệu chữ Hán vừa tạo để JS thêm vào bảng
            resp.put("data", created);
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Lỗi dữ liệu (trùng, thiếu trường)
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo của service
            err.put("message", e.getMessage());
            // HTTP 400
            return ResponseEntity.badRequest().body(err);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khác
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo kèm chi tiết lỗi
            err.put("message", "Lỗi tạo từ: " + e.getMessage());
            // HTTP 500
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err);
        }
    }

    // ===== API: CẬP NHẬT CHỮ HÁN =====
    // URL: PUT /content/hanja/api/{id} (nút "Lưu" ở modal sửa, body JSON)
    @PutMapping("/api/{id}")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> updateRoot(@PathVariable("id") Integer id, @RequestBody HanjaRootDTO dto, HttpSession session) { // hàm updateRoot: cập nhật gốc (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi HanjaService.updateHanjaRoot(): UPDATE chữ Hán id
            HanjaRootDTO updated = hanjaService.updateHanjaRoot(id, dto); // → HanjaServiceImpl.updateHanjaRoot() dòng 128
            // Ghi audit log "Cập nhật chữ Hán"
            logHanja(session, "UPDATE_HANJA", "Cập nhật chữ Hán: " + updated.getHanjaChar() + " (" + updated.getSinoVi() + ")", // → ContentHanjaController.logHanja() dòng 69
                    "/content/hanja/" + updated.getId() + "/words"); // tiếp chuỗi của dòng trên
            // JSON trả về
            Map<String, Object> resp = new HashMap<>();
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Cập nhật từ Hán Việt '" + updated.getHanjaChar() + "' thành công!");
            // Dữ liệu sau khi sửa
            resp.put("data", updated);
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Lỗi dữ liệu
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo của service
            err.put("message", e.getMessage());
            // HTTP 400
            return ResponseEntity.badRequest().body(err);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khác
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo kèm chi tiết
            err.put("message", "Lỗi cập nhật: " + e.getMessage());
            // HTTP 500
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err);
        }
    }

    // ===== API: XÓA CHỮ HÁN =====
    // URL: DELETE /content/hanja/api/{id} (nút "Xóa" trên dòng chữ Hán)
    @DeleteMapping("/api/{id}") // ← gọi từ: templates/content/hanja-words.html dòng 1276, templates/content/hanja.html dòng 1754
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> deleteRoot(@PathVariable("id") Integer id, HttpSession session) { // hàm deleteRoot: xóa gốc (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Đọc chữ Hán trước khi xóa để ghi tên vào nhật ký
            HanjaRootDTO existing = hanjaService.getHanjaRootById(id); // → HanjaServiceImpl.getHanjaRootById() dòng 78
            // Gọi HanjaService.deleteHanjaRoot(): xóa chữ Hán id
            hanjaService.deleteHanjaRoot(id); // → HanjaServiceImpl.deleteHanjaRoot() dòng 178
            // Ghi audit log "Xóa chữ Hán" (không đọc được tên thì ghi "ID #<id>")
            logHanja(session, "DELETE_HANJA", "Xóa chữ Hán: " + (existing != null ? existing.getHanjaChar() : ("ID #" + id)), // → ContentHanjaController.logHanja() dòng 69
                    "/content/hanja"); // tiếp chuỗi của dòng trên
            // JSON trả về
            Map<String, Object> resp = new HashMap<>();
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã xóa từ Hán Việt thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khi xóa
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo kèm chi tiết
            err.put("message", "Lỗi xóa từ: " + e.getMessage());
            // HTTP 400
            return ResponseEntity.badRequest().body(err);
        }
    }

    // ===== TRANG TỪ LIÊN QUAN CỦA 1 CHỮ HÁN =====
    // URL: GET /content/hanja/{id}/words (bấm vào 1 chữ Hán trong bảng)
    // Trả về view content/hanja-words.html
    @GetMapping("/{id}/words")
    public String viewHanjaWords( // hàm viewHanjaWords: trang Hán tự từ (trả String)
            @PathVariable("id") Integer id, // id = lấy từ đường dẫn URL
            HttpSession session, // session = phiên đăng nhập (session)
            Model model) { // model = dữ liệu đưa sang view

        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Chưa đăng nhập (interceptor đã chặn, phòng gọi thẳng) -> về trang đăng nhập
        if (currentUser == null) return "redirect:/login?unauthorized=1"; // → AuthController.login() dòng 75

        // Đọc chữ Hán id
        HanjaRootDTO root = hanjaService.getHanjaRootById(id); // → HanjaServiceImpl.getHanjaRootById() dòng 78
        // Không có -> về trang Kho từ Hán Việt
        if (root == null) {
            return "redirect:/content/hanja"; // chuyển hướng về /content/hanja → ContentHanjaController.viewHanjaManagement() dòng 86
        }

        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Cổng đang dùng
        model.addAttribute("currentRole", "content");
        // Tên vai trò
        model.addAttribute("roleTitle", currentUser.getRoleName() != null ? currentUser.getRoleName() : "Content Manager");
        // Họ tên
        model.addAttribute("userName", currentUser.getFullName());
        // Email
        model.addAttribute("userEmail", currentUser.getEmail());
        // Tiêu đề tab có chữ Hán + âm Hán Việt
        model.addAttribute("pageTitle", "Từ liên quan: " + root.getHanjaChar() + " (" + root.getSinoVi() + ") · HOT TOPIK");

        // Chữ Hán đang xem
        model.addAttribute("root", root);
        // Gọi HanjaService.getWordsByRootId(): các từ vựng chứa chữ Hán này
        model.addAttribute("words", hanjaService.getWordsByRootId(id)); // → HanjaServiceImpl.getWordsByRootId() dòng 190

        // Trả về template src/main/resources/templates/content/hanja-words.html
        return "content/hanja-words"; // → templates/content/hanja-words.html
    }

    // ===== API: ĐỔI TRẠNG THÁI CHỮ HÁN (ACTIVE <-> DRAFT) =====
    // URL: POST /content/hanja/api/{id}/toggle (công tắc trạng thái trên dòng chữ Hán)
    @PostMapping("/api/{id}/toggle")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> toggleRootStatus(@PathVariable("id") Integer id, HttpSession session) { // hàm toggleRootStatus: bật/tắt gốc trạng thái (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi HanjaService.toggleRootStatus(): đảo trạng thái
            HanjaRootDTO updated = hanjaService.toggleRootStatus(id); // → HanjaServiceImpl.toggleRootStatus() dòng 162
            // Ghi audit log kèm trạng thái mới
            logHanja(session, "TOGGLE_HANJA", "Đổi trạng thái chữ Hán " + updated.getHanjaChar() + " → " + updated.getStatus(), // → ContentHanjaController.logHanja() dòng 69
                    "/content/hanja/" + updated.getId() + "/words"); // tiếp chuỗi của dòng trên
            // JSON trả về
            Map<String, Object> resp = new HashMap<>();
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã cập nhật trạng thái thành công!");
            // Dữ liệu sau khi đổi
            resp.put("data", updated);
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo lỗi
            err.put("message", e.getMessage());
            // HTTP 400
            return ResponseEntity.badRequest().body(err);
        }
    }

    // ===== API: DANH SÁCH TỪ LIÊN QUAN CỦA 1 CHỮ HÁN (JSON) =====
    // URL: GET /content/hanja/api/{id}/words (JS ở content/hanja-words.html tải lại bảng)
    @GetMapping("/api/{id}/words")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<List<com.hottopik.dto.HanjaWordDTO>> getWordsForRoot(@PathVariable("id") Integer id) { // hàm getWordsForRoot: lấy từ cho gốc (trả ResponseEntity<List<com.hotto…)
        // Gọi HanjaService.getWordsByRootId() và trả HTTP 200
        return ResponseEntity.ok(hanjaService.getWordsByRootId(id)); // → HanjaServiceImpl.getWordsByRootId() dòng 190
    }

    // ===== API: THÊM TỪ LIÊN QUAN =====
    // URL: POST /content/hanja/api/{id}/words (form "Thêm từ" ở content/hanja-words.html, body JSON)
    @PostMapping("/api/{id}/words")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> createWord(@PathVariable("id") Integer id, @RequestBody com.hottopik.dto.HanjaWordDTO dto, HttpSession session) { // hàm createWord: tạo từ (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi HanjaService.createWord(): thêm từ liên quan cho chữ Hán id
            com.hottopik.dto.HanjaWordDTO created = hanjaService.createWord(id, dto); // → HanjaServiceImpl.createWord() dòng 214
            // Ghi audit log "Thêm từ liên quan"
            logHanja(session, "CREATE_HANJA_WORD", "Thêm từ liên quan Hán Việt: " + created.getWord() + " (chữ Hán #" + id + ")", // → ContentHanjaController.logHanja() dòng 69
                    "/content/hanja/" + id + "/words"); // tiếp chuỗi của dòng trên
            // JSON trả về
            Map<String, Object> resp = new HashMap<>();
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Thêm từ liên quan thành công!");
            // Từ vừa tạo
            resp.put("data", created);
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo lỗi
            err.put("message", e.getMessage());
            // HTTP 400
            return ResponseEntity.badRequest().body(err);
        }
    }

    // ===== API: CẬP NHẬT TỪ LIÊN QUAN =====
    // URL: PUT /content/hanja/api/{id}/words/{vocabId} (nút "Lưu" ở modal sửa từ, body JSON)
    @PutMapping("/api/{id}/words/{vocabId}")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> updateWord( // hàm updateWord: cập nhật từ (trả ResponseEntity<?>)
            @PathVariable("id") Integer id, // id = lấy từ đường dẫn URL
            @PathVariable("vocabId") Long vocabId, // vocabId = lấy từ đường dẫn URL
            @RequestBody com.hottopik.dto.HanjaWordDTO dto, // dto = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi HanjaService.updateWord(): UPDATE từ vocabId
            com.hottopik.dto.HanjaWordDTO updated = hanjaService.updateWord(vocabId, dto); // → HanjaServiceImpl.updateWord() dòng 279
            // Ghi audit log "Cập nhật từ liên quan"
            logHanja(session, "UPDATE_HANJA_WORD", "Cập nhật từ liên quan Hán Việt: " + updated.getWord() + " (chữ Hán #" + id + ")", // → ContentHanjaController.logHanja() dòng 69
                    "/content/hanja/" + id + "/words"); // tiếp chuỗi của dòng trên
            // JSON trả về
            Map<String, Object> resp = new HashMap<>();
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Cập nhật từ liên quan thành công!");
            // Dữ liệu sau khi sửa
            resp.put("data", updated);
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo lỗi
            err.put("message", e.getMessage());
            // HTTP 400
            return ResponseEntity.badRequest().body(err);
        }
    }

    // ===== API: XÓA TỪ LIÊN QUAN KHỎI CHỮ HÁN =====
    // URL: DELETE /content/hanja/api/{id}/words/{vocabId}
    @DeleteMapping("/api/{id}/words/{vocabId}")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> deleteWord( // hàm deleteWord: xóa từ (trả ResponseEntity<?>)
            @PathVariable("id") Integer id, // id = lấy từ đường dẫn URL
            @PathVariable("vocabId") Long vocabId, // vocabId = lấy từ đường dẫn URL
            HttpSession session) { // session = phiên đăng nhập (session)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi HanjaService.deleteWord(): gỡ từ vocabId khỏi chữ Hán id
            hanjaService.deleteWord(id, vocabId); // → HanjaServiceImpl.deleteWord() dòng 313
            // Ghi audit log "Xóa từ liên quan"
            logHanja(session, "DELETE_HANJA_WORD", "Xóa từ liên quan ID #" + vocabId + " khỏi chữ Hán #" + id, // → ContentHanjaController.logHanja() dòng 69
                    "/content/hanja/" + id + "/words"); // tiếp chuỗi của dòng trên
            // JSON trả về
            Map<String, Object> resp = new HashMap<>();
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã xóa từ liên quan thành công!");
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo lỗi
            err.put("message", e.getMessage());
            // HTTP 400
            return ResponseEntity.badRequest().body(err);
        }
    }

    // ===== API: ĐỔI TRẠNG THÁI TỪ LIÊN QUAN (ACTIVE <-> DRAFT) =====
    // URL: POST /content/hanja/api/{id}/words/{vocabId}/toggle
    @PostMapping("/api/{id}/words/{vocabId}/toggle")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> toggleWordStatus( // hàm toggleWordStatus: bật/tắt từ trạng thái (trả ResponseEntity<?>)
            @PathVariable("id") Integer id, // id = lấy từ đường dẫn URL
            @PathVariable("vocabId") Long vocabId, // vocabId = lấy từ đường dẫn URL
            HttpSession session) { // session = phiên đăng nhập (session)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi HanjaService.toggleWordStatus(): đảo trạng thái từ vocabId
            com.hottopik.dto.HanjaWordDTO updated = hanjaService.toggleWordStatus(vocabId); // → HanjaServiceImpl.toggleWordStatus() dòng 321
            // Ghi audit log kèm trạng thái mới
            logHanja(session, "TOGGLE_HANJA_WORD", "Đổi trạng thái từ liên quan " + updated.getWord() + " → " + updated.getStatus(), // → ContentHanjaController.logHanja() dòng 69
                    "/content/hanja/" + id + "/words"); // tiếp chuỗi của dòng trên
            // JSON trả về
            Map<String, Object> resp = new HashMap<>();
            // Thành công
            resp.put("success", true);
            // Thông báo
            resp.put("message", "Đã đổi trạng thái từ liên quan thành công!");
            // Dữ liệu sau khi đổi
            resp.put("data", updated);
            // HTTP 200
            return ResponseEntity.ok(resp);
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi
            Map<String, Object> err = new HashMap<>();
            // Thất bại
            err.put("success", false);
            // Thông báo lỗi
            err.put("message", e.getMessage());
            // HTTP 400
            return ResponseEntity.badRequest().body(err);
        }
    }

    // ===== TẢI FILE EXCEL MẪU =====
    // URL: GET /content/hanja/template (nút "Tải file mẫu" ở hộp thoại nhập Excel)
    @GetMapping("/template") // ← gọi từ: templates/content/hanja.html dòng 287, templates/content/hanja.html dòng 1332
    public ResponseEntity<byte[]> downloadExcelTemplate() { // hàm downloadExcelTemplate: tải về Excel file mẫu (trả ResponseEntity<byte[]>)
        // Gọi HanjaService.exportTemplateExcel(): tạo file .xlsx mẫu (dòng tiêu đề + ví dụ)
        byte[] excelBytes = hanjaService.exportTemplateExcel(); // → HanjaServiceImpl.exportTemplateExcel() dòng 455
        // Header của response
        HttpHeaders headers = new HttpHeaders();
        // Kiểu nội dung file Excel .xlsx
        headers.setContentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        // Yêu cầu trình duyệt tải về với tên file cố định
        headers.setContentDispositionFormData("attachment", "Mau_Kho_Tu_Han_Viet.xlsx");
        // Không cache file
        headers.setCacheControl("must-revalidate, post-check=0, pre-check=0");
        // HTTP 200 kèm nội dung file
        return new ResponseEntity<>(excelBytes, headers, HttpStatus.OK);
    }

    // ===== NHẬP EXCEL 1 BƯỚC (CÁCH CŨ) =====
    // URL: POST /content/hanja/import (gửi file, lưu ngay các dòng hợp lệ, bỏ qua dòng trùng/đã có)
    @PostMapping("/import")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<HanjaImportResultDTO> importExcel(@RequestParam("file") MultipartFile file, HttpSession session) { // hàm importExcel: nhập Excel (trả ResponseEntity<HanjaImportRes…)
        // Gọi HanjaService.importExcel(): đọc file, kiểm tra trùng, lưu các dòng hợp lệ
        HanjaImportResultDTO result = hanjaService.importExcel(file); // → HanjaServiceImpl.importExcel() dòng 544
        // Có dòng lưu thành công -> ghi audit log kèm số lượng
        if (result != null && result.getSuccessCount() > 0) {
            logHanja(session, "BULK_CREATE_HANJA", "Import Excel Kho từ Hán Việt: +" + result.getSuccessCount() + " chữ Hán", "/content/hanja"); // gọi result.getSuccessCount() → ContentHanjaController.logHanja() dòng 69
        }
        // HTTP 200 kèm kết quả (số thành công, danh sách lỗi)
        return ResponseEntity.ok(result);
    }

    // ===== NHẬP EXCEL BƯỚC 1: XEM TRƯỚC =====
    // URL: POST /content/hanja/import/preview (chọn file ở hộp thoại nhập Excel)
    // Phân tích file, đánh dấu dòng hợp lệ/trùng/lỗi, CHƯA lưu gì vào DB
    @PostMapping("/import/preview") // ← gọi từ: templates/content/hanja.html dòng 1922
    // Trả JSON
    @ResponseBody
    public ResponseEntity<com.hottopik.dto.HanjaImportPreviewDTO> previewImport(@RequestParam("file") MultipartFile file) { // hàm previewImport: xem trước nhập (trả ResponseEntity<com.hottopik.d…)
        // Gọi HanjaService.previewImportExcel(): đọc và kiểm tra từng dòng
        com.hottopik.dto.HanjaImportPreviewDTO preview = hanjaService.previewImportExcel(file); // → HanjaServiceImpl.previewImportExcel() dòng 709
        // HTTP 200 kèm kết quả xem trước để JS hiện bảng cho người dùng chọn
        return ResponseEntity.ok(preview);
    }

    // ===== NHẬP EXCEL BƯỚC 2: XÁC NHẬN LƯU =====
    // URL: POST /content/hanja/import/confirm (nút "Xác nhận nhập" sau bước xem trước, body JSON là các chữ Hán đã chọn)
    @PostMapping("/import/confirm") // ← gọi từ: templates/content/hanja.html dòng 2137
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> confirmImport(@RequestBody List<HanjaRootDTO> rootsToSave, HttpSession session) { // hàm confirmImport: xác nhận nhập (trả ResponseEntity<Map<String, Ob…)
        // Gọi HanjaService.confirmImport(): lưu các chữ Hán đã chọn vào DB, trả số lượng đã lưu
        Map<String, Object> result = hanjaService.confirmImport(rootsToSave); // → HanjaServiceImpl.confirmImport() dòng 900
        // Ghi audit log kèm số chữ Hán gửi lên
        logHanja(session, "BULK_CREATE_HANJA", "Xác nhận import Excel Kho từ Hán Việt (" + (rootsToSave != null ? rootsToSave.size() : 0) + " chữ Hán)", "/content/hanja"); // → ContentHanjaController.logHanja() dòng 69
        // HTTP 200 kèm kết quả
        return ResponseEntity.ok(result);
    }
}
