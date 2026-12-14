// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO yêu cầu bật/tắt hàng loạt (type = LEVEL/TOPIC, target, level, active)
import com.hottopik.dto.BulkToggleRequest;
// DTO chủ đề từ vựng
import com.hottopik.dto.TopicDTO;
// DTO tóm tắt 1 cấp TOPIK (số chủ đề, số từ)
import com.hottopik.dto.TopikLevelSummaryDTO;
// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// DTO từ vựng
import com.hottopik.dto.VocabularyDTO;
// Service kho từ vựng: đếm, tìm kiếm, CRUD từ và chủ đề, nhập Excel
import com.hottopik.service.VocabularyService;
// Service đẩy sự kiện SSE khi kho từ vựng thay đổi
import com.hottopik.service.VocabularySyncService;
// Service ghi audit log
import com.hottopik.service.AdminSystemService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Tiện ích phiên âm tiếng Hàn sang chữ La-tinh
import com.hottopik.util.KoreanRomanizer;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Kiểu nội dung (luồng SSE)
import org.springframework.http.MediaType;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @RequestMapping, @GetMapping, @PostMapping, @PathVariable, @RequestParam, @RequestBody, @ResponseBody
import org.springframework.web.bind.annotation.*;
// Kênh Server-Sent Events
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// List, Map, ArrayList...
import java.util.*;

// Controller Quản lý Từ vựng của Content Manager: 3 tầng xem (Cấp TOPIK -> Chủ đề -> Từ vựng),
// CRUD chủ đề, CRUD từ, bật/tắt hàng loạt, kiểm tra trùng, nhập Excel, kênh SSE đồng bộ.
// Mọi thao tác ghi đều ghi audit log (AdminSystemService.logAction) kèm link mở lại đúng chỗ
@Controller
// Tiền tố URL: /content/vocabulary (chỉ Content Manager, RoleSecurityInterceptor kiểm tra)
@RequestMapping("/content/vocabulary")
public class ContentVocabularyController { // khai báo class ContentVocabularyController

    // Service kho từ vựng
    private final VocabularyService vocabularyService;
    // Service đồng bộ SSE
    private final VocabularySyncService syncService;
    // Service audit log
    private final AdminSystemService adminSystemService;

    // Constructor: Spring truyền 3 service vào
    // [Luồng] Constructor: Spring tự tạo bean ContentVocabularyController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired
    public ContentVocabularyController(VocabularyService vocabularyService, // constructor ContentVocabularyController
                                       VocabularySyncService syncService, // syncService = service đồng bộ
                                       AdminSystemService adminSystemService) { // adminSystemService = service admin System
        // Gán service kho từ vựng
        this.vocabularyService = vocabularyService;
        // Gán service đồng bộ
        this.syncService = syncService;
        // Gán service audit log
        this.adminSystemService = adminSystemService;
    }

    // ===== TRANG QUẢN LÝ TỪ VỰNG (3 TẦNG) =====
    // URL: GET /content/vocabulary?level=&topic=&query=&type=&status= (menu "Từ vựng" ở cổng Content)
    // Không có level -> thẻ TOPIK 1..6; có level -> danh sách chủ đề; có level + topic -> danh sách từ (lọc được)
    // Trả về view admin/vocabulary.html (dùng chung cho Content)
    @GetMapping // ← gọi từ: templates/admin/vocabulary.html dòng 103, templates/admin/vocabulary.html dòng 240, templates/admin/vocabulary.html dòng 251, templates/admin/vocabulary.html dòng 383 … (+11)
    public String viewVocabularyHierarchy( // hàm viewVocabularyHierarchy: trang từ vựng Hierarchy (trả String)
            @RequestParam(value = "level", required = false) Integer level, // level = tham số query / form (không bắt buộc)
            @RequestParam(value = "topic", required = false) String topic, // topic = tham số query / form (không bắt buộc)
            @RequestParam(value = "query", required = false) String query, // query = tham số query / form (không bắt buộc)
            @RequestParam(value = "type", required = false) String type, // type = tham số query / form (không bắt buộc)
            @RequestParam(value = "status", required = false) String status, // status = tham số query / form (không bắt buộc)
            HttpSession session, // session = phiên đăng nhập (session)
            Model model) { // model = dữ liệu đưa sang view

        // Lấy thông tin tài khoản Content Manager đang đăng nhập (fallback mặc định nếu test trực tiếp).
        // Lấy người dùng đang đăng nhập
        UserDTO currentUser = com.hottopik.util.AuthHelper.getLoggedInUser(session);
        // Chưa đăng nhập (interceptor đã chặn, phòng gọi thẳng) -> về trang đăng nhập
        if (currentUser == null) return "redirect:/login?unauthorized=1"; // → AuthController.login() dòng 75

        // Thống kê tổng quan toàn kho từ vựng (tổng số từ, đang bật, đang ẩn, số chủ đề).
        // Bộ đếm chung ở đầu trang
        // Tổng số từ
        model.addAttribute("totalCount", vocabularyService.getTotalCount()); // → VocabularyService.getTotalCount() dòng 1598
        // Số từ đang hiển thị
        model.addAttribute("activeCount", vocabularyService.getActiveCount()); // → VocabularyService.getActiveCount() dòng 1603
        // Số từ đang ẩn
        model.addAttribute("inactiveCount", vocabularyService.getInactiveCount()); // → VocabularyService.getInactiveCount() dòng 1608
        // Tổng số chủ đề
        model.addAttribute("topicCount", vocabularyService.getTotalTopicsCount()); // → VocabularyService.getTotalTopicsCount() dòng 1613

        // Truyền thông tin người dùng và tiêu đề trang xuống view.
        // Người dùng hiện tại
        model.addAttribute("currentUser", currentUser);
        // Cổng đang dùng (thanh bên menu Content)
        model.addAttribute("currentRole", "content");
        // Tên vai trò
        model.addAttribute("roleTitle", currentUser.getRoleName() != null ? currentUser.getRoleName() : "Content Manager");
        // Họ tên
        model.addAttribute("userName", currentUser.getFullName());
        // Email
        model.addAttribute("userEmail", currentUser.getEmail());
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Quản lý Từ vựng · Content Manager · HOT TOPIK");

        // Chế độ 1 (LEVEL_LIST): Chưa chọn cấp độ -> hiển thị 6 thẻ TOPIK 1..6.
        // Xác định tầng hiển thị:
        // 1. LEVEL_LIST: chưa chọn cấp (hiện thẻ TOPIK 1 đến 6)
        // 2. TOPIC_LIST: đã chọn cấp, chưa chọn chủ đề (hiện danh sách chủ đề của cấp)
        // 3. VOCAB_LIST: đã chọn cả cấp và chủ đề (hiện danh sách từ của chủ đề)
        if (level == null || level < 1 || level > 6) {
            // Tầng 1
            model.addAttribute("viewMode", "LEVEL_LIST");
            // Gọi VocabularyService.getTopikLevelSummaries(): tóm tắt từng cấp
            List<TopikLevelSummaryDTO> summaries = vocabularyService.getTopikLevelSummaries(); // → VocabularyService.getTopikLevelSummaries() dòng 382
            // Danh sách thẻ cấp
            model.addAttribute("levelSummaries", summaries);
            // Trả về template src/main/resources/templates/admin/vocabulary.html
            return "admin/vocabulary"; // → templates/admin/vocabulary.html
        }

        // Chế độ 2 (TOPIC_LIST): Đã chọn cấp độ nhưng chưa chọn chủ đề -> hiển thị danh sách chủ đề của cấp đó.
        // Chưa chọn chủ đề (hoặc chọn "ALL")
        if (topic == null || topic.trim().isEmpty() || "ALL".equalsIgnoreCase(topic.trim())) {
            // Tầng 2
            model.addAttribute("viewMode", "TOPIC_LIST");
            // Cấp đang xem
            model.addAttribute("currentLevel", level);
            // Tên cấp
            model.addAttribute("currentLevelName", VocabularyDTO.formatTopikName(level)); // → VocabularyDTO.formatTopikName() dòng 52
            // Gọi VocabularyService.getTopicsByLevel(): mọi chủ đề của cấp (kể cả đang ẩn)
            List<TopicDTO> topicList = vocabularyService.getTopicsByLevel(level); // → VocabularyService.getTopicsByLevel() dòng 420
            // Danh sách chủ đề
            model.addAttribute("topics", topicList);
            // Trả về template admin/vocabulary.html
            return "admin/vocabulary"; // → templates/admin/vocabulary.html
        }

        // Chế độ 3 (VOCAB_LIST): Đã chọn cả cấp độ và chủ đề -> lọc và hiển thị danh sách từ vựng.
        // Tầng 3: danh sách từ
        model.addAttribute("viewMode", "VOCAB_LIST");
        // Cấp
        model.addAttribute("currentLevel", level);
        // Tên cấp
        model.addAttribute("currentLevelName", VocabularyDTO.formatTopikName(level)); // → VocabularyDTO.formatTopikName() dòng 52
        // Chủ đề
        model.addAttribute("currentTopic", topic.trim());

        // Lọc từ vựng theo từ khóa, loại từ, trạng thái và giữ lại giá trị filter trên giao diện.
        // Gọi VocabularyService.searchAndFilter(): lọc theo từ khóa, cấp, chủ đề, loại từ, trạng thái
        List<VocabularyDTO> list = vocabularyService.searchAndFilter(query, level, topic, type, status); // → VocabularyService.searchAndFilter() dòng 754
        // Danh sách từ
        model.addAttribute("vocabularies", list);
        // Mọi loại từ cho ô lọc
        model.addAttribute("allWordTypes", vocabularyService.getAllWordTypes()); // → VocabularyService.getAllWordTypes() dòng 1592
        // Giữ lại từ khóa
        model.addAttribute("selectedQuery", query != null ? query : "");
        // Giữ lại loại từ
        model.addAttribute("selectedType", type != null ? type : "ALL");
        // Giữ lại trạng thái
        model.addAttribute("selectedStatus", status != null ? status : "ALL");

        // Trả về template admin/vocabulary.html
        return "admin/vocabulary"; // → templates/admin/vocabulary.html
    }

    // ==========================================
    // CÁC API CHỦ ĐỀ (TOPIC)
    // ==========================================

    // Đếm số từ trong chủ đề trước khi xóa để cảnh báo người dùng trên modal xác nhận.
    // ===== API: KIỂM TRA TRƯỚC KHI XÓA CHỦ ĐỀ =====
    // URL: GET /content/vocabulary/topic/check-delete?level=&name= (JS gọi trước khi hiện hộp xác nhận xóa)
    // Trả số từ trong chủ đề để cảnh báo sẽ xóa kèm bao nhiêu từ
    @GetMapping("/topic/check-delete") // ← gọi từ: templates/admin/vocabulary.html dòng 1904
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> checkTopicDelete( // hàm checkTopicDelete: kiểm tra chủ đề xóa (trả ResponseEntity<?>)
            @RequestParam("level") int level, // level = tham số query / form
            @RequestParam("name") String name) { // name = tham số query / form
        // Gọi VocabularyService.getWordCountInTopic(): số từ của chủ đề
        int wordCount = vocabularyService.getWordCountInTopic(level, name); // → VocabularyService.getWordCountInTopic() dòng 564
        // HTTP 200 kèm cấp, tên, số từ
        return ResponseEntity.ok(Map.of(
                "level", level, // tiếp chuỗi của dòng trên
                "name", name, // tiếp chuỗi của dòng trên
                "wordCount", wordCount // tiếp chuỗi của dòng trên
        ));
    }

    // Tạo chủ đề từ vựng mới theo cấp TOPIK và ghi nhận vào Audit Log.
    // ===== API: TẠO CHỦ ĐỀ =====
    // URL: POST /content/vocabulary/topic/create (body JSON {level, name, description})
    @PostMapping("/topic/create") // ← gọi từ: templates/admin/vocabulary.html dòng 1817
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> createTopic(@RequestBody Map<String, Object> body, HttpSession session) { // hàm createTopic: tạo chủ đề (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Cấp TOPIK
            int level = Integer.parseInt(body.get("level").toString());
            // Tên chủ đề
            String name = body.get("name").toString().trim();
            // Mô tả (không bắt buộc)
            String desc = body.containsKey("description") && body.get("description") != null ? body.get("description").toString().trim() : "";

            // Không cho phép tạo chủ đề có tên rỗng.
            // Tên rỗng -> HTTP 400
            if (name.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Tên chủ đề không được để trống!")); // trả HTTP 400
            }

            // Lưu chủ đề mới (DB + bộ nhớ) và phát sự kiện SSE.
            // Gọi VocabularyService.createTopic(): tạo chủ đề (ném IllegalArgumentException nếu trùng)
            TopicDTO topic = vocabularyService.createTopic(level, name, desc); // → VocabularyService.createTopic() dòng 455
            // Ghi nhật ký thao tác CREATE_TOPIC cho Content Manager.
            // Người thực hiện
            UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
            // Tên người thực hiện
            String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
            // Vai trò
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            // Ghi audit log "Tạo chủ đề", link mở chủ đề vừa tạo
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    actorName, // tiếp câu lệnh của dòng trên
                    actorRole, // tiếp câu lệnh của dòng trên
                    "CREATE_TOPIC", // tiếp chuỗi của dòng trên
                    "VOCABULARY", // tiếp chuỗi của dòng trên
                    "Tạo chủ đề từ vựng mới: \"" + name + "\" cho TOPIK " + level, // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    "/content/vocabulary?level=" + level + "&topic=" + java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8) // tiếp chuỗi của dòng trên
            );
            // HTTP 200 kèm thông báo và chủ đề vừa tạo
            return ResponseEntity.ok(Map.of(
                    "success", true, // tiếp chuỗi của dòng trên
                    "message", "Đã tạo chủ đề \"" + name + "\" cho TOPIK " + level + " thành công!", // tiếp chuỗi của dòng trên
                    "data", topic // tiếp chuỗi của dòng trên
            ));
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Lỗi nghiệp vụ (trùng tên) -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", e.getMessage()));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Dữ liệu sai định dạng -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Dữ liệu không hợp lệ!"));
        }
    }

    // Đổi tên hoặc mô tả chủ đề -> đồng bộ sang các từ vựng thuộc chủ đề đó và ghi Audit Log.
    // ===== API: ĐỔI TÊN / SỬA MÔ TẢ CHỦ ĐỀ =====
    // URL: POST /content/vocabulary/topic/update (body JSON {level, oldName, newName, description})
    @PostMapping("/topic/update") // ← gọi từ: templates/admin/vocabulary.html dòng 1860
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> updateTopic(@RequestBody Map<String, Object> body, HttpSession session) { // hàm updateTopic: cập nhật chủ đề (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Cấp
            int level = Integer.parseInt(body.get("level").toString());
            // Tên cũ
            String oldName = body.get("oldName").toString().trim();
            // Tên mới
            String newName = body.get("newName").toString().trim();
            // Mô tả mới (null = giữ nguyên)
            String desc = body.containsKey("description") && body.get("description") != null ? body.get("description").toString().trim() : null;

            // Tên mới rỗng -> HTTP 400
            if (newName.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Tên mới không được để trống!")); // trả HTTP 400
            }

            // Gọi VocabularyService.updateTopic(): đổi tên chủ đề (kéo theo các từ thuộc chủ đề)
            TopicDTO updated = vocabularyService.updateTopic(level, oldName, newName, desc); // → VocabularyService.updateTopic() dòng 485
            // Ghi nhật ký thao tác UPDATE_TOPIC.
            // Người thực hiện
            UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
            // Tên người thực hiện
            String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
            // Vai trò
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            // Ghi audit log "Đổi tên chủ đề"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    actorName, // tiếp câu lệnh của dòng trên
                    actorRole, // tiếp câu lệnh của dòng trên
                    "UPDATE_TOPIC", // tiếp chuỗi của dòng trên
                    "VOCABULARY", // tiếp chuỗi của dòng trên
                    "Đổi tên chủ đề từ vựng từ \"" + oldName + "\" thành \"" + newName + "\" (TOPIK " + level + ")", // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    "/content/vocabulary?level=" + level + "&topic=" + java.net.URLEncoder.encode(newName, java.nio.charset.StandardCharsets.UTF_8) // tiếp chuỗi của dòng trên
            );
            // HTTP 200
            return ResponseEntity.ok(Map.of(
                    "success", true, // tiếp chuỗi của dòng trên
                    "message", "Đã đổi tên chủ đề thành \"" + newName + "\" thành công!", // tiếp chuỗi của dòng trên
                    "data", updated // tiếp chuỗi của dòng trên
            ));
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Lỗi nghiệp vụ -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", e.getMessage()));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Dữ liệu sai -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Dữ liệu không hợp lệ!"));
        }
    }

    // Xóa vĩnh viễn chủ đề cùng toàn bộ từ vựng liên quan và ghi Audit Log.
    // ===== API: XÓA CHỦ ĐỀ (KÈM TỪ VỰNG) =====
    // URL: POST /content/vocabulary/topic/delete (body JSON {level, name})
    @PostMapping("/topic/delete") // ← gọi từ: templates/admin/vocabulary.html dòng 1923
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> deleteTopic(@RequestBody Map<String, Object> body, HttpSession session) { // hàm deleteTopic: xóa chủ đề (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Cấp
            int level = Integer.parseInt(body.get("level").toString());
            // Tên chủ đề
            String name = body.get("name").toString().trim();

            // Gọi VocabularyService.deleteTopic(): xóa chủ đề và các từ thuộc chủ đề; trả số từ đã xóa
            int deletedWords = vocabularyService.deleteTopic(level, name); // → VocabularyService.deleteTopic() dòng 532
            // Ghi nhật ký thao tác DELETE_TOPIC kèm số từ bị xóa.
            // Người thực hiện
            UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
            // Tên người thực hiện
            String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
            // Vai trò
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            // Ghi audit log "Xóa chủ đề"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    actorName, // tiếp câu lệnh của dòng trên
                    actorRole, // tiếp câu lệnh của dòng trên
                    "DELETE_TOPIC", // tiếp chuỗi của dòng trên
                    "VOCABULARY", // tiếp chuỗi của dòng trên
                    "Xóa chủ đề từ vựng \"" + name + "\" (TOPIK " + level + ") và " + deletedWords + " từ liên quan", // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    "/content/vocabulary?level=" + level // tiếp chuỗi của dòng trên
            );
            // HTTP 200 kèm số từ đã xóa
            return ResponseEntity.ok(Map.of(
                    "success", true, // tiếp chuỗi của dòng trên
                    "deletedWordsCount", deletedWords, // tiếp chuỗi của dòng trên
                    "message", "Đã xóa vĩnh viễn chủ đề \"" + name + "\" và " + deletedWords + " từ vựng liên quan!" // tiếp chuỗi của dòng trên
            ));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi xóa chủ đề!"));
        }
    }

    // Bật/tắt trạng thái hiển thị của chủ đề (áp dụng cho cả các từ thuộc chủ đề đó).
    // ===== API: BẬT/TẮT HIỂN THỊ CHỦ ĐỀ =====
    // URL: POST /content/vocabulary/topic/toggle (body JSON {level, name, active})
    @PostMapping("/topic/toggle") // ← gọi từ: templates/admin/vocabulary.html dòng 1767
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> toggleTopic(@RequestBody Map<String, Object> body, HttpSession session) { // hàm toggleTopic: bật/tắt chủ đề (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Cấp (dạng Object để kiểm tra thiếu)
            Object levelObj = body.get("level");
            // Tên chủ đề
            Object nameObj = body.get("name");
            // Trạng thái mong muốn
            Object activeObj = body.get("active");
            // Thiếu tham số -> HTTP 400
            if (levelObj == null || nameObj == null || activeObj == null) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Thiếu tham số bắt buộc (level, name, active).")); // trả HTTP 400
            }
            // Đổi sang số
            int level = Integer.parseInt(levelObj.toString());
            // Tên đã cắt khoảng trắng
            String name = nameObj.toString().trim();
            // true = bật, false = tắt
            boolean active = Boolean.parseBoolean(activeObj.toString());

            // Gọi VocabularyService.toggleTopicStatus(): đổi trạng thái mọi từ của chủ đề; trả số từ bị ảnh hưởng
            int affected = vocabularyService.toggleTopicStatus(level, name, active); // → VocabularyService.toggleTopicStatus() dòng 978
            // Động từ cho thông báo
            String actionVerb = active ? "bật" : "tắt";
            // Ghi nhật ký thao tác TOGGLE_TOPIC.
            // Người thực hiện
            UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
            // Tên người thực hiện
            String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
            // Vai trò
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            // Ghi audit log "Bật/Tắt chủ đề"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    actorName, // tiếp câu lệnh của dòng trên
                    actorRole, // tiếp câu lệnh của dòng trên
                    "TOGGLE_TOPIC", // tiếp chuỗi của dòng trên
                    "VOCABULARY", // tiếp chuỗi của dòng trên
                    (active ? "Bật" : "Tắt") + " chủ đề từ vựng \"" + name + "\" (TOPIK " + level + ", " + affected + " từ)", // tiếp câu lệnh của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    "/content/vocabulary?level=" + level + "&topic=" + java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8) // tiếp chuỗi của dòng trên
            );
            // HTTP 200 kèm trạng thái mới và số từ
            return ResponseEntity.ok(Map.of(
                    "success", true, // tiếp chuỗi của dòng trên
                    "newActive", active, // tiếp chuỗi của dòng trên
                    "affectedCount", affected, // tiếp chuỗi của dòng trên
                    "message", "Đã " + actionVerb + " chủ đề \"" + name + "\" thành công!" // tiếp chuỗi của dòng trên
            ));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi đổi trạng thái chủ đề: " + e.getMessage()));
        }
    }

    // Xóa một từ vựng theo ID và ghi nhật ký DELETE_VOCAB.
    // ===== API: XÓA 1 TỪ VỰNG =====
    // URL: POST /content/vocabulary/delete/{id} (nút "Xóa" trên dòng từ)
    @PostMapping("/delete/{id}")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> deleteVocabulary(@PathVariable("id") Long id, HttpSession session) { // hàm deleteVocabulary: xóa từ vựng (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Đọc từ trước khi xóa để ghi nhật ký
            VocabularyDTO existing = vocabularyService.getById(id); // → VocabularyService.getById() dòng 583
            // Mô tả từ trong nhật ký: "từ" hoặc "ID #id"
            String wordInfo = existing != null ? "\"" + existing.getWord() + "\"" : ("ID #" + id);
            // Gọi VocabularyService.deleteVocabularyById(): false nếu không có từ
            boolean deleted = vocabularyService.deleteVocabularyById(id); // → VocabularyService.deleteVocabularyById() dòng 1559
            // Không tìm thấy -> HTTP 400
            if (!deleted) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Không tìm thấy từ vựng có ID " + id)); // trả HTTP 400
            }
            // Người thực hiện
            UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
            // Tên người thực hiện
            String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
            // Vai trò
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            // Link mở lại chủ đề chứa từ (nếu biết cấp + chủ đề)
            String vUrl = existing != null && existing.getTopikLevel() != null && existing.getTopic() != null
                    ? "/content/vocabulary?level=" + existing.getTopikLevel() + "&topic=" + java.net.URLEncoder.encode(existing.getTopic(), java.nio.charset.StandardCharsets.UTF_8) // tiếp biểu thức của dòng trên
                    : "/content/vocabulary"; // tiếp biểu thức của dòng trên
            // Ghi audit log "Xóa từ vựng"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    actorName, // tiếp câu lệnh của dòng trên
                    actorRole, // tiếp câu lệnh của dòng trên
                    "DELETE_VOCAB", // tiếp chuỗi của dòng trên
                    "VOCABULARY", // tiếp chuỗi của dòng trên
                    "Xóa từ vựng " + wordInfo + " khỏi hệ thống", // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    vUrl // tiếp câu lệnh của dòng trên
            );
            // HTTP 200
            return ResponseEntity.ok(Map.of("success", true, "message", "Đã xóa từ vựng thành công!"));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi xóa từ vựng: " + e.getMessage()));
        }
    }

    // ==========================================
    // CÁC API TỪ VỰNG (CRUD & HÀNG LOẠT)
    // ==========================================

    // Lấy thông tin chi tiết một từ vựng theo ID để nạp vào modal chỉnh sửa.
    // ===== API: CHI TIẾT 1 TỪ =====
    // URL: GET /content/vocabulary/{id} (mở modal sửa từ)
    @GetMapping("/{id}") // ← gọi từ: templates/admin/vocabulary.html dòng 2322, templates/admin/vocabulary.html dòng 2549
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> getVocabularyDetail(@PathVariable("id") Long id) { // hàm getVocabularyDetail: lấy từ vựng chi tiết (trả ResponseEntity<?>)
        // Gọi VocabularyService.getById()
        VocabularyDTO dto = vocabularyService.getById(id); // → VocabularyService.getById() dòng 583
        // Không có -> HTTP 404
        if (dto == null) {
            return ResponseEntity.notFound().build(); // trả HTTP 404
        }
        // HTTP 200 kèm dữ liệu từ
        return ResponseEntity.ok(dto);
    }

    // Thêm mới hoặc cập nhật từ vựng (tự sinh phiên âm, kiểm tra trùng lặp và ghi Audit Log).
    // ===== API: THÊM MỚI / CẬP NHẬT 1 TỪ =====
    // URL: POST /content/vocabulary/save (nút "Lưu" ở modal từ vựng; body JSON VocabularyDTO, id rỗng = thêm mới)
    // Kiểm tra bắt buộc, tự phiên âm nếu thiếu, chặn trùng (cùng chữ Hàn + cùng loại từ), lưu, ghi audit log
    @PostMapping("/save") // ← gọi từ: templates/admin/vocabulary.html dòng 2266
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> saveVocabulary(@RequestBody VocabularyDTO dto, HttpSession session) { // hàm saveVocabulary: lưu từ vựng (trả ResponseEntity<?>)
        // Kiểm tra các trường bắt buộc: từ tiếng Hàn, nghĩa tiếng Việt, cấp TOPIK (1..6) và chủ đề.
        // Thiếu từ tiếng Hàn -> HTTP 400
        if (dto.getWord() == null || dto.getWord().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Vui lòng nhập từ tiếng Hàn.")); // trả HTTP 400
        }
        // Thiếu nghĩa -> HTTP 400
        if (dto.getMeaning() == null || dto.getMeaning().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Vui lòng nhập nghĩa tiếng Việt.")); // trả HTTP 400
        }
        // Cấp ngoài 1–6 -> HTTP 400
        if (dto.getTopikLevel() == null || dto.getTopikLevel() < 1 || dto.getTopikLevel() > 6) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Cấp TOPIK phải từ 1 đến 6.")); // trả HTTP 400
        }
        // Thiếu chủ đề -> HTTP 400
        if (dto.getTopic() == null || dto.getTopic().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Vui lòng chọn hoặc nhập chủ đề.")); // trả HTTP 400
        }

        // Nếu người dùng không nhập phiên âm Latinh -> tự động chuyển đổi từ Hangul.
        // Tự phiên âm nếu chưa nhập
        if (dto.getRomanization() == null || dto.getRomanization().trim().isEmpty()) {
            // Gọi KoreanRomanizer.romanize(): đổi chữ Hàn sang La-tinh
            dto.setRomanization(KoreanRomanizer.romanize(dto.getWord())); // → KoreanRomanizer.romanize() dòng 21
        }

        // Phân biệt tạo mới hay cập nhật dựa vào ID.
        // Thêm mới khi chưa có id (hoặc id ≤ 0)
        boolean isNew = (dto.getId() == null || dto.getId() <= 0);

        // Chặn trùng lặp: từ trùng 100% tiếng Hàn và cùng loại từ (bỏ qua chính nó khi sửa).
        // KIỂM TRA TRÙNG LẶP: trùng 100% tiếng Hàn và cùng loại từ thì báo đã tồn tại và không cho nhập
        // Gọi VocabularyService.findDuplicate(): bỏ qua chính từ đang sửa (dto.getId())
        VocabularyDTO duplicate = vocabularyService.findDuplicate(dto.getId(), dto.getWord(), dto.getWordType()); // → VocabularyService.findDuplicate() dòng 608
        // Có từ trùng
        if (duplicate != null) {
            // Loại từ để hiển thị (mặc định "Danh từ")
            String cleanPos = (dto.getWordType() != null && !dto.getWordType().trim().isEmpty()) ? dto.getWordType().trim() : "Danh từ";
            // HTTP 400 kèm cờ duplicate và id từ đã có
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false, // tiếp chuỗi của dòng trên
                    "duplicate", true, // tiếp chuỗi của dòng trên
                    "existingId", duplicate.getId(), // tiếp chuỗi của dòng trên
                    "message", "Từ vựng \"" + dto.getWord().trim() + "\" với loại từ \"" + cleanPos + "\" đã tồn tại trong hệ thống (TOPIK Cấp " + duplicate.getTopikLevel() + " · Chủ đề " + duplicate.getTopic() + ")! Không thể thêm từ trùng lặp." // tiếp chuỗi của dòng trên
            ));
        }

        // Lưu hoặc cập nhật từ vựng xuống DB + bộ nhớ và đồng bộ SSE.
        // Từ sau khi lưu
        VocabularyDTO saved;
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi VocabularyService.saveOrUpdate(): INSERT hoặc UPDATE dbo.vocabularies
            saved = vocabularyService.saveOrUpdate(dto); // → VocabularyService.saveOrUpdate() dòng 795
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Service phát hiện trùng -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false, // tiếp chuỗi của dòng trên
                    "duplicate", true, // tiếp chuỗi của dòng trên
                    "message", e.getMessage() // tiếp chuỗi của dòng trên
            ));
        }

        // Ghi nhật ký thao tác CREATE_VOCAB hoặc UPDATE_VOCAB.
        // Người thực hiện
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Tên người thực hiện
        String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
        // Vai trò
        String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";

        // Link mở lại đúng chủ đề và tìm sẵn từ vừa lưu
        String savedTopicUrl = "/content/vocabulary?level=" + saved.getTopikLevel()
                + (saved.getTopic() != null ? "&topic=" + java.net.URLEncoder.encode(saved.getTopic(), java.nio.charset.StandardCharsets.UTF_8) : "") // tiếp biểu thức của dòng trên
                + (saved.getWord() != null ? "&query=" + java.net.URLEncoder.encode(saved.getWord(), java.nio.charset.StandardCharsets.UTF_8) : ""); // tiếp biểu thức của dòng trên

        // Thêm mới
        if (isNew) {
            // Ghi audit log "Thêm từ vựng"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    actorName, // tiếp câu lệnh của dòng trên
                    actorRole, // tiếp câu lệnh của dòng trên
                    "CREATE_VOCAB", // tiếp chuỗi của dòng trên
                    "VOCABULARY", // tiếp chuỗi của dòng trên
                    "Thêm từ vựng mới: \"" + saved.getWord() + "\" (" + saved.getMeaning() + ") vào " + VocabularyDTO.formatTopikName(saved.getTopikLevel()) + " · Chủ đề: " + saved.getTopic(), // tiếp chuỗi của dòng trên → VocabularyDTO.formatTopikName() dòng 52
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    savedTopicUrl // tiếp câu lệnh của dòng trên
            );
        } else { // trường hợp còn lại
            // Ghi audit log "Cập nhật từ vựng"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    actorName, // tiếp câu lệnh của dòng trên
                    actorRole, // tiếp câu lệnh của dòng trên
                    "UPDATE_VOCAB", // tiếp chuỗi của dòng trên
                    "VOCABULARY", // tiếp chuỗi của dòng trên
                    "Cập nhật từ vựng ID #" + saved.getId() + ": \"" + saved.getWord() + "\" (" + saved.getMeaning() + ")", // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    savedTopicUrl // tiếp câu lệnh của dòng trên
            );
        }

        // Thông báo theo trường hợp
        String message = isNew ? "Thêm mới từ vựng thành công!" : "Cập nhật từ vựng thành công!";

        // HTTP 200 kèm từ đã lưu
        return ResponseEntity.ok(Map.of(
                "success", true, // tiếp chuỗi của dòng trên
                "message", message, // tiếp chuỗi của dòng trên
                "data", saved // tiếp chuỗi của dòng trên
        ));
    }

    // Đảo trạng thái ACTIVE <-> INACTIVE của một từ vựng và ghi Audit Log.
    // ===== API: BẬT/TẮT HIỂN THỊ 1 TỪ =====
    // URL: POST /content/vocabulary/toggle/{id} (công tắc trên dòng từ)
    @PostMapping("/toggle/{id}")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> toggleWord(@PathVariable("id") Long id, HttpSession session) { // hàm toggleWord: bật/tắt từ (trả ResponseEntity<?>)
        // Gọi VocabularyService.toggleWordStatus(): đảo ACTIVE <-> INACTIVE; false nếu không có từ
        boolean success = vocabularyService.toggleWordStatus(id); // → VocabularyService.toggleWordStatus() dòng 938
        // Không có -> HTTP 400
        if (!success) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Không tìm thấy từ vựng có ID " + id)); // trả HTTP 400
        }
        // Đọc lại từ để biết trạng thái mới
        VocabularyDTO updated = vocabularyService.getById(id); // → VocabularyService.getById() dòng 583
        // Người thực hiện
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Tên người thực hiện
        String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
        // Vai trò
        String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
        // Link mở lại đúng chủ đề + tìm sẵn từ
        String toggleUrl = updated.getTopikLevel() != null
                ? "/content/vocabulary?level=" + updated.getTopikLevel() // tiếp biểu thức của dòng trên
                + (updated.getTopic() != null ? "&topic=" + java.net.URLEncoder.encode(updated.getTopic(), java.nio.charset.StandardCharsets.UTF_8) : "") // tiếp biểu thức của dòng trên
                + (updated.getWord() != null ? "&query=" + java.net.URLEncoder.encode(updated.getWord(), java.nio.charset.StandardCharsets.UTF_8) : "") // tiếp biểu thức của dòng trên
                : "/content/vocabulary"; // tiếp biểu thức của dòng trên
        // Ghi audit log "Đổi trạng thái từ"
        adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                actorName, // tiếp câu lệnh của dòng trên
                actorRole, // tiếp câu lệnh của dòng trên
                "TOGGLE_VOCAB", // tiếp chuỗi của dòng trên
                "VOCABULARY", // tiếp chuỗi của dòng trên
                "Chuyển trạng thái từ vựng \"" + updated.getWord() + "\" sang " + ("ACTIVE".equalsIgnoreCase(updated.getStatus()) ? "Kích hoạt" : "Ẩn"), // tiếp chuỗi của dòng trên
                "127.0.0.1", // tiếp chuỗi của dòng trên
                toggleUrl // tiếp câu lệnh của dòng trên
        );
        // HTTP 200 kèm trạng thái mới
        return ResponseEntity.ok(Map.of(
                "success", true, // tiếp chuỗi của dòng trên
                "newStatus", updated.getStatus(), // tiếp chuỗi của dòng trên
                "message", "Đã chuyển trạng thái sang " + ("ACTIVE".equalsIgnoreCase(updated.getStatus()) ? "Kích hoạt" : "Ẩn") // tiếp chuỗi của dòng trên
        ));
    }

    // Bật/tắt hàng loạt theo cấp TOPIK (LEVEL) hoặc theo chủ đề (TOPIC / TOPIC_VOCAB).
    // ===== API: BẬT/TẮT HÀNG LOẠT =====
    // URL: POST /content/vocabulary/bulk-toggle (body JSON BulkToggleRequest)
    // type = LEVEL: cả 1 cấp TOPIK (target = số cấp); type = TOPIC / TOPIC_VOCAB: cả 1 chủ đề (target = tên chủ đề)
    @PostMapping("/bulk-toggle") // ← gọi từ: templates/admin/vocabulary.html dòng 1661, templates/admin/vocabulary.html dòng 1719
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> bulkToggle(@RequestBody BulkToggleRequest request, HttpSession session) { // hàm bulkToggle: bulk bật/tắt (trả ResponseEntity<?>)
        // Thiếu yêu cầu hoặc loại -> HTTP 400
        if (request == null || request.getType() == null) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Yêu cầu không hợp lệ.")); // trả HTTP 400
        }

        // Số từ bị ảnh hưởng
        int affected = 0;
        // Người thực hiện
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Tên người thực hiện
        String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
        // Vai trò
        String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";

        // Nhánh 1: Bật/tắt toàn bộ chủ đề và từ vựng thuộc một cấp TOPIK.
        // Bật/tắt cả 1 cấp
        if ("LEVEL".equalsIgnoreCase(request.getType())) {
            try { // bắt lỗi cho khối lệnh bên dưới
                // Số cấp lấy từ target
                int level = Integer.parseInt(request.getTarget());
                // Gọi VocabularyService.toggleTopikLevelStatus(): đổi trạng thái mọi từ của cấp
                affected = vocabularyService.toggleTopikLevelStatus(level, request.isActive()); // → VocabularyService.toggleTopikLevelStatus() dòng 1030
                // Động từ cho thông báo
                String actionVerb = request.isActive() ? "bật" : "tắt";
                // Ghi audit log "Bật/tắt hàng loạt"
                adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                        actorName, // tiếp câu lệnh của dòng trên
                        actorRole, // tiếp câu lệnh của dòng trên
                        "BULK_TOGGLE_VOCAB", // tiếp chuỗi của dòng trên
                        "VOCABULARY", // tiếp chuỗi của dòng trên
                        "Đã " + actionVerb + " toàn bộ chủ đề " + VocabularyDTO.formatTopikName(level) + " (" + affected + " từ)", // tiếp chuỗi của dòng trên → VocabularyDTO.formatTopikName() dòng 52
                        "127.0.0.1", // tiếp chuỗi của dòng trên
                        "/content/vocabulary?level=" + level // tiếp chuỗi của dòng trên
                );
                // HTTP 200
                return ResponseEntity.ok(Map.of(
                        "success", true, // tiếp chuỗi của dòng trên
                        "newActive", request.isActive(), // tiếp chuỗi của dòng trên
                        "affectedCount", affected, // tiếp chuỗi của dòng trên
                        "message", "Đã " + actionVerb + " toàn bộ chủ đề " + VocabularyDTO.formatTopikName(level) + " thành công!" // tiếp chuỗi của dòng trên → VocabularyDTO.formatTopikName() dòng 52
                ));
            } catch (NumberFormatException e) { // nếu gặp lỗi NumberFormatException
                // target không phải số -> HTTP 400
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Cấp TOPIK không hợp lệ."));
            } catch (Exception e) { // nếu gặp lỗi Exception
                // Lỗi khác -> HTTP 400
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi đổi trạng thái: " + e.getMessage()));
            }
        // Nhánh 2: Bật/tắt toàn bộ từ vựng thuộc một chủ đề cụ thể (theo level hoặc tất cả level).
        // Bật/tắt cả 1 chủ đề
        } else if ("TOPIC".equalsIgnoreCase(request.getType()) || "TOPIC_VOCAB".equalsIgnoreCase(request.getType())) {
            try { // bắt lỗi cho khối lệnh bên dưới
                // Tên chủ đề
                String topicName = request.getTarget();
                // Cấp (có thể null)
                Integer level = request.getLevel();
                // Có cấp -> chỉ chủ đề trong cấp đó
                if (level != null) {
                    affected = vocabularyService.toggleTopicStatus(level, topicName, request.isActive()); // cập nhật affected → VocabularyService.toggleTopicStatus() dòng 978
                } else { // trường hợp còn lại
                    // Không có cấp -> chủ đề cùng tên ở mọi cấp
                    affected = vocabularyService.toggleTopicStatus(topicName, request.isActive()); // → VocabularyService.toggleTopicStatus() dòng 966
                }
                // Động từ cho thông báo
                String actionVerb = request.isActive() ? "bật" : "tắt";
                // Link mở lại chủ đề
                String bulkTopicUrl = level != null
                        ? "/content/vocabulary?level=" + level + "&topic=" + java.net.URLEncoder.encode(topicName, java.nio.charset.StandardCharsets.UTF_8) // tiếp biểu thức của dòng trên
                        : "/content/vocabulary"; // tiếp biểu thức của dòng trên
                // Ghi audit log
                adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                        actorName, // tiếp câu lệnh của dòng trên
                        actorRole, // tiếp câu lệnh của dòng trên
                        "BULK_TOGGLE_VOCAB", // tiếp chuỗi của dòng trên
                        "VOCABULARY", // tiếp chuỗi của dòng trên
                        "Đã " + actionVerb + " toàn bộ từ vựng thuộc chủ đề \"" + topicName + "\" (" + affected + " từ)", // tiếp chuỗi của dòng trên
                        "127.0.0.1", // tiếp chuỗi của dòng trên
                        bulkTopicUrl // tiếp câu lệnh của dòng trên
                );
                // HTTP 200
                return ResponseEntity.ok(Map.of(
                        "success", true, // tiếp chuỗi của dòng trên
                        "newActive", request.isActive(), // tiếp chuỗi của dòng trên
                        "affectedCount", affected, // tiếp chuỗi của dòng trên
                        "message", "Đã " + actionVerb + " toàn bộ từ vựng thuộc chủ đề \"" + topicName + "\" thành công!" // tiếp chuỗi của dòng trên
                ));
            } catch (Exception e) { // nếu gặp lỗi Exception
                // Lỗi -> HTTP 400
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi đổi trạng thái: " + e.getMessage()));
            }
        } else { // trường hợp còn lại
            // Loại không hỗ trợ -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Loại đối tượng không hỗ trợ: " + request.getType()));
        }
    }

    // Nhập hàng loạt từ vựng (từ Excel), tự động bỏ qua từ trùng và ghi Audit Log số lượng đã thêm.
    // ===== API: THÊM NHIỀU TỪ CÙNG LÚC =====
    // URL: POST /content/vocabulary/bulk-create (body JSON danh sách VocabularyDTO)
    // Service tự bỏ qua từ trùng (cùng chữ Hàn + loại từ); trả số đã tạo và số bị bỏ qua
    @PostMapping("/bulk-create")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> bulkCreate(@RequestBody List<VocabularyDTO> list, HttpSession session) { // hàm bulkCreate: bulk tạo (trả ResponseEntity<?>)
        // Danh sách rỗng -> HTTP 400
        if (list == null || list.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Danh sách từ rỗng.")); // trả HTTP 400
        }

        // Số từ gửi lên
        int totalInput = list.size();
        // Gọi VocabularyService.bulkCreateEntities(): lưu các từ không trùng
        List<VocabularyDTO> created = vocabularyService.bulkCreateEntities(list); // → VocabularyService.bulkCreateEntities() dòng 1082
        // Số từ đã tạo
        int count = created.size();
        // Số từ bị bỏ qua
        int skipped = totalInput - count;

        // Người thực hiện
        UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
        // Tên người thực hiện
        String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
        // Vai trò
        String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";

        // Chỉ ghi log khi có ít nhất 1 từ mới được thêm thành công.
        // Có tạo được từ nào -> ghi nhật ký
        if (count > 0) {
            // Từ đầu tiên (để lấy link chủ đề)
            VocabularyDTO first = created.get(0);
            // Link mở chủ đề của từ đầu tiên
            String bulkUrl = first.getTopikLevel() != null && first.getTopic() != null
                    ? "/content/vocabulary?level=" + first.getTopikLevel() + "&topic=" + java.net.URLEncoder.encode(first.getTopic(), java.nio.charset.StandardCharsets.UTF_8) // tiếp biểu thức của dòng trên
                    : "/content/vocabulary"; // tiếp biểu thức của dòng trên
            // Ghi audit log "Thêm hàng loạt"
            adminSystemService.logAction( // → AdminSystemService.logAction() dòng 157
                    actorName, // tiếp câu lệnh của dòng trên
                    actorRole, // tiếp câu lệnh của dòng trên
                    "BULK_CREATE_VOCAB", // tiếp chuỗi của dòng trên
                    "VOCABULARY", // tiếp chuỗi của dòng trên
                    "Thêm " + count + " từ vựng mới vào hệ thống", // tiếp chuỗi của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    bulkUrl // tiếp câu lệnh của dòng trên
            );
        }

        // Trả về thông báo kèm số từ bị bỏ qua do trùng lặp (nếu có).
        // Thông báo kết quả
        String msg;
        // Có từ bị bỏ qua
        if (skipped > 0) {
            msg = "Đã nhập thành công " + count + " từ mới! (Đã tự động loại bỏ " + skipped + " từ bị trùng 100% tiếng Hàn & loại từ)"; // cập nhật msg
        } else { // trường hợp còn lại
            msg = "Đã tạo thành công " + count + " từ vựng vào hệ thống!"; // cập nhật msg
        }

        // HTTP 200 kèm số liệu và danh sách đã tạo
        return ResponseEntity.ok(Map.of(
                "success", true, // tiếp chuỗi của dòng trên
                "count", count, // tiếp chuỗi của dòng trên
                "skipped", skipped, // tiếp chuỗi của dòng trên
                "data", created, // tiếp chuỗi của dòng trên
                "message", msg // tiếp chuỗi của dòng trên
        ));
    }

    // Kiểm tra trùng lặp đơn lẻ (AJAX real-time khi nhập từ trên form thêm/sửa).
    // ===== API: KIỂM TRA TRÙNG 1 TỪ =====
    // URL: GET /content/vocabulary/check-duplicate?word=&wordType=&excludeId= (JS gọi khi gõ từ trong modal)
    @GetMapping("/check-duplicate") // ← gọi từ: templates/admin/vocabulary.html dòng 2127
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> checkDuplicate( // hàm checkDuplicate: kiểm tra Duplicate (trả ResponseEntity<?>)
            @RequestParam("word") String word, // word = tham số query / form
            @RequestParam(value = "wordType", required = false, defaultValue = "Danh từ") String wordType, // wordType = tham số query / form (mặc định Danh từ)
            @RequestParam(value = "excludeId", required = false) Long excludeId) { // excludeId = tham số query / form (không bắt buộc)
        // Gọi VocabularyService.findDuplicate(): bỏ qua từ excludeId (đang sửa)
        VocabularyDTO duplicate = vocabularyService.findDuplicate(excludeId, word, wordType); // → VocabularyService.findDuplicate() dòng 608
        // Có trùng -> trả thông tin từ đã có
        if (duplicate != null) {
            return ResponseEntity.ok(Map.of( // HTTP 200 kèm dữ liệu
                    "duplicate", true, // tiếp chuỗi của dòng trên
                    "existingId", duplicate.getId(), // tiếp chuỗi của dòng trên
                    "message", "Từ vựng \"" + duplicate.getWord() + "\" (" + duplicate.getWordType() + ") đã tồn tại trong TOPIK " + duplicate.getTopikLevel() + " · Chủ đề " + duplicate.getTopic() + "!" // tiếp chuỗi của dòng trên
            ));
        }
        // Không trùng
        return ResponseEntity.ok(Map.of("duplicate", false));
    }

    // Kiểm tra trùng lặp hàng loạt cho bước xem trước (Preview) khi import file Excel.
    // ===== API: KIỂM TRA TRÙNG CẢ LÔ (KHI NHẬP EXCEL) =====
    // URL: POST /content/vocabulary/check-duplicates-batch (body JSON [{index, word, wordType}...])
    // Trả {duplicates: [...]} gồm các dòng đã có trong kho đang hiển thị
    @PostMapping("/check-duplicates-batch")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> checkDuplicatesBatch(@RequestBody List<Map<String, Object>> items) { // hàm checkDuplicatesBatch: kiểm tra Duplicates Batch (trả ResponseEntity<?>)
        // Rỗng -> danh sách trùng rỗng
        if (items == null || items.isEmpty()) {
            return ResponseEntity.ok(Map.of("duplicates", List.of())); // HTTP 200 kèm dữ liệu
        }
        // Các dòng trùng
        List<Map<String, Object>> duplicates = new ArrayList<>();
        // Duyệt từng dòng
        for (Map<String, Object> item : items) {
            // Từ tiếng Hàn
            String word = (String) item.get("word");
            // Loại từ
            String wordType = (String) item.get("wordType");
            // Số thứ tự dòng trong file
            Object indexObj = item.get("index");
            // Đổi sang int; không phải số -> -1
            int index = indexObj instanceof Number ? ((Number) indexObj).intValue() : -1;

            // Dòng không có từ -> bỏ qua
            if (word == null || word.trim().isEmpty()) continue;

            // Chỉ đối chiếu với các từ đang ACTIVE thuộc cấp/chủ đề hợp lệ.
            // Gọi VocabularyService.findActiveImportDuplicate(): từ đang hiển thị trùng chữ + loại từ
            VocabularyDTO dup = vocabularyService.findActiveImportDuplicate(word, wordType); // → VocabularyService.findActiveImportDuplicate() dòng 669
            // Có trùng -> thêm vào kết quả
            if (dup != null) {
                duplicates.add(Map.of( // gọi duplicates.add()
                        "index", index, // tiếp chuỗi của dòng trên
                        "word", word, // tiếp chuỗi của dòng trên
                        "existingId", dup.getId(), // tiếp chuỗi của dòng trên
                        "topikLevel", dup.getTopikLevel(), // tiếp chuỗi của dòng trên
                        "topic", dup.getTopic() != null ? dup.getTopic() : "", // tiếp chuỗi của dòng trên
                        "message", "Đã có trong TOPIK " + dup.getTopikLevel() + " · " + (dup.getTopic() != null ? dup.getTopic() : "") // tiếp chuỗi của dòng trên
                ));
            }
        }
        // HTTP 200 kèm danh sách trùng
        return ResponseEntity.ok(Map.of("duplicates", duplicates));
    }

    // ===== API: XEM TRƯỚC NHẬP EXCEL (CHỦ ĐỀ + TỪ) =====
    // URL: POST /content/vocabulary/check-import-preview (body JSON các dòng đọc từ file Excel)
    @PostMapping("/check-import-preview")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> checkImportPreview(@RequestBody List<Map<String, Object>> items) { // hàm checkImportPreview: kiểm tra nhập xem trước (trả ResponseEntity<?>)
        // Gọi VocabularyService.checkTopicAndVocabImportPreview(): chủ đề mới/đã có, từ trùng... (chưa lưu)
        return ResponseEntity.ok(vocabularyService.checkTopicAndVocabImportPreview(items)); // → VocabularyService.checkTopicAndVocabImportPreview() dòng 1256
    }

    // ===== API: NHẬP EXCEL KÈM CHỦ ĐỀ =====
    // URL: POST /content/vocabulary/import-with-topics
    // Body JSON: items (các dòng từ), topicDescriptions (mô tả chủ đề mới), confirmMergeExisting, skipExistingTopics
    // Tạo chủ đề mới, gộp vào chủ đề có sẵn (khi đã xác nhận), bỏ qua từ trùng; trả số liệu + thông báo
    @PostMapping("/import-with-topics")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> importWithTopics(@RequestBody Map<String, Object> body, HttpSession session) { // hàm importWithTopics: nhập kèm Topics (trả ResponseEntity<?>)
        try { // bắt lỗi cho khối lệnh bên dưới
            // Danh sách dòng thô (ép kiểu an toàn: không phải List thì rỗng)
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rawItems = body.get("items") instanceof List ? (List<Map<String, Object>>) body.get("items") : List.of(); // rawItems = kết quả body.get()
            // Mô tả của các chủ đề mới (tên -> mô tả)
            @SuppressWarnings("unchecked")
            Map<String, String> topicDescriptions = body.get("topicDescriptions") instanceof Map // topicDescriptions = kết quả body.get()
                    ? (Map<String, String>) body.get("topicDescriptions") : Map.of(); // tiếp biểu thức của dòng trên
            // Người dùng đã xác nhận gộp vào chủ đề có sẵn chưa
            boolean confirmMergeExisting = Boolean.TRUE.equals(body.get("confirmMergeExisting"));
            // Bỏ qua các chủ đề đã có
            boolean skipExistingTopics = Boolean.TRUE.equals(body.get("skipExistingTopics"));

            // Đổi từng dòng thô thành VocabularyDTO
            List<VocabularyDTO> items = new ArrayList<>();
            // Duyệt từng dòng
            for (Map<String, Object> m : rawItems) {
                // DTO mới
                VocabularyDTO dto = new VocabularyDTO();
                // Từ tiếng Hàn
                dto.setWord(m.get("word") != null ? m.get("word").toString() : null);
                // Phiên âm
                dto.setRomanization(m.get("romanization") != null ? m.get("romanization").toString() : null);
                // Nghĩa
                dto.setMeaning(m.get("meaning") != null ? m.get("meaning").toString() : null);
                // Loại từ
                dto.setWordType(m.get("wordType") != null ? m.get("wordType").toString() : null);
                // Cấp: là số thì dùng luôn
                if (m.get("topikLevel") instanceof Number n) dto.setTopikLevel(n.intValue());
                // Là chuỗi -> thử đổi sang số
                else if (m.get("topikLevel") != null) {
                    // Đổi không được -> bỏ qua (cấp null)
                    try { dto.setTopikLevel(Integer.parseInt(m.get("topikLevel").toString())); } catch (NumberFormatException ignored) {}
                }
                // Chủ đề
                dto.setTopic(m.get("topic") != null ? m.get("topic").toString() : null);
                // Ví dụ tiếng Hàn
                dto.setExampleKr(m.get("exampleKr") != null ? m.get("exampleKr").toString() : null);
                // Ví dụ tiếng Việt
                dto.setExampleVi(m.get("exampleVi") != null ? m.get("exampleVi").toString() : null);
                // Thêm vào danh sách
                items.add(dto);
            }

            // Gọi VocabularyService.importTopicsAndVocabularies(): lưu chủ đề + từ; cần xác nhận gộp thì ném IllegalArgumentException
            Map<String, Object> result = vocabularyService.importTopicsAndVocabularies( // → VocabularyService.importTopicsAndVocabularies() dòng 1392
                    items, topicDescriptions, confirmMergeExisting, skipExistingTopics); // tiếp câu lệnh của dòng trên

            // Số từ đã nhập
            int imported = (Integer) result.getOrDefault("importedWordsCount", 0);
            // Số chủ đề mới
            int createdTopics = (Integer) result.getOrDefault("createdTopicsCount", 0);
            // Số chủ đề đã có được gộp
            int mergedTopics = (Integer) result.getOrDefault("mergedTopicsCount", 0);
            // Số từ trùng bị bỏ qua
            int skipped = (Integer) result.getOrDefault("skippedDuplicateCount", 0);

            // Người thực hiện
            UserDTO currentUser = AuthHelper.getLoggedInUser(session); // → AuthHelper.getLoggedInUser() dòng 16
            // Tên người thực hiện
            String actorName = currentUser != null ? currentUser.getFullName() : "Content Manager";
            // Vai trò
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            // Ghi audit log "Nhập Excel kho từ vựng"
            adminSystemService.logAction(actorName, actorRole, "BULK_CREATE_VOCAB", "VOCABULARY", // → AdminSystemService.logAction() dòng 157
                    "Import Excel Kho từ vựng: +" + imported + " từ mới, +" + createdTopics + " chủ đề mới, gộp " // tiếp chuỗi của dòng trên
                            + mergedTopics + " chủ đề có sẵn, bỏ qua " + skipped + " từ trùng.", // tiếp biểu thức của dòng trên
                    "127.0.0.1", // tiếp chuỗi của dòng trên
                    "/content/vocabulary"); // tiếp chuỗi của dòng trên

            // Ghép thông báo kết quả (chỉ nêu phần có số > 0)
            String msg = "Đã import " + imported + " từ vựng"
                    + (createdTopics > 0 ? ", tạo mới " + createdTopics + " chủ đề" : "") // tiếp biểu thức của dòng trên
                    + (mergedTopics > 0 ? ", gộp vào " + mergedTopics + " chủ đề đã có" : "") // tiếp biểu thức của dòng trên
                    + (skipped > 0 ? " (bỏ qua " + skipped + " từ đã có/trùng)" : "") + "."; // tiếp biểu thức của dòng trên
            // Thêm thông báo vào kết quả
            result.put("message", msg);
            // HTTP 200
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Thông báo có chữ "xác nhận" -> JS hiện hộp xác nhận gộp chủ đề rồi gửi lại với confirmMergeExisting = true
            boolean needConfirm = e.getMessage() != null && e.getMessage().contains("xác nhận");
            // HTTP 400 kèm cờ needConfirmation
            return ResponseEntity.badRequest().body(Map.of("success", false, "needConfirmation", needConfirm, "message", e.getMessage()));
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi khác -> HTTP 400
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi import Excel: " + e.getMessage()));
        }
    }

    // Mở luồng SSE (Server-Sent Events) để đẩy cập nhật từ vựng real-time tới các client đang mở.
    // ===== KÊNH ĐỒNG BỘ SSE CHO TRANG QUẢN LÝ =====
    // URL: GET /content/vocabulary/sync/stream (EventSource trên admin/vocabulary.html)
    @GetMapping(value = "/sync/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    // Trả luồng sự kiện
    @ResponseBody
    public SseEmitter syncStream() { // hàm syncStream: đồng bộ luồng (trả SseEmitter)
        // Gọi VocabularySyncService.createEmitter(); không có service thì kênh rỗng
        return syncService != null ? syncService.createEmitter() : new SseEmitter(); // → VocabularySyncService.createEmitter() dòng 42
    }
}
