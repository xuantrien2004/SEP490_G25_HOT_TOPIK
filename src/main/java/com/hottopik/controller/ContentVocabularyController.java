package com.hottopik.controller;

import com.hottopik.dto.BulkToggleRequest;
import com.hottopik.dto.TopicDTO;
import com.hottopik.dto.TopikLevelSummaryDTO;
import com.hottopik.dto.UserDTO;
import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import com.hottopik.service.VocabularySyncService;
import com.hottopik.service.AdminSystemService;
import com.hottopik.util.AuthHelper;
import com.hottopik.util.KoreanRomanizer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import jakarta.servlet.http.HttpSession;
import java.util.*;

@Controller
@RequestMapping({"/content/vocabulary", "/admin/vocabulary"})
public class ContentVocabularyController {

    private final VocabularyService vocabularyService;
    private final VocabularySyncService syncService;
    private final AdminSystemService adminSystemService;

    @Autowired
    public ContentVocabularyController(VocabularyService vocabularyService,
                                       VocabularySyncService syncService,
                                       AdminSystemService adminSystemService) {
        this.vocabularyService = vocabularyService;
        this.syncService = syncService;
        this.adminSystemService = adminSystemService;
    }

    @GetMapping
    public String viewVocabularyHierarchy(
            @RequestParam(value = "level", required = false) Integer level,
            @RequestParam(value = "topic", required = false) String topic,
            @RequestParam(value = "query", required = false) String query,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "status", required = false) String status,
            HttpSession session,
            Model model) {

        // Lấy thông tin tài khoản Content Manager đang đăng nhập (fallback mặc định nếu test trực tiếp).
        UserDTO currentUser = com.hottopik.util.AuthHelper.getLoggedInUser(session);
        if (currentUser == null) {
            currentUser = new UserDTO(2L, "content_manager", "content@hottopik.com", "", "Lê Thu Hà", "ROLE_CONTENT_MANAGER", "Content Manager", "ACTIVE", "", "", "TOPIK_6", "TOPIK_5", false, null);
        }

        // Thống kê tổng quan toàn kho từ vựng (tổng số từ, đang bật, đang ẩn, số chủ đề).
        model.addAttribute("totalCount", vocabularyService.getTotalCount());
        model.addAttribute("activeCount", vocabularyService.getActiveCount());
        model.addAttribute("inactiveCount", vocabularyService.getInactiveCount());
        model.addAttribute("topicCount", vocabularyService.getTotalTopicsCount());

        // Truyền thông tin người dùng và tiêu đề trang xuống view.
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("currentRole", "content");
        model.addAttribute("roleTitle", currentUser.getRoleName() != null ? currentUser.getRoleName() : "Content Manager");
        model.addAttribute("userName", currentUser.getFullName());
        model.addAttribute("userEmail", currentUser.getEmail());
        model.addAttribute("pageTitle", "Quản lý Từ vựng · Content Manager · HOT TOPIK");

        // Chế độ 1 (LEVEL_LIST): Chưa chọn cấp độ -> hiển thị 6 thẻ TOPIK 1..6.
        if (level == null || level < 1 || level > 6) {
            model.addAttribute("viewMode", "LEVEL_LIST");
            List<TopikLevelSummaryDTO> summaries = vocabularyService.getTopikLevelSummaries();
            model.addAttribute("levelSummaries", summaries);
            return "admin/vocabulary";
        }

        // Chế độ 2 (TOPIC_LIST): Đã chọn cấp độ nhưng chưa chọn chủ đề -> hiển thị danh sách chủ đề của cấp đó.
        if (topic == null || topic.trim().isEmpty() || "ALL".equalsIgnoreCase(topic.trim())) {
            model.addAttribute("viewMode", "TOPIC_LIST");
            model.addAttribute("currentLevel", level);
            model.addAttribute("currentLevelName", VocabularyDTO.formatTopikName(level));
            List<TopicDTO> topicList = vocabularyService.getTopicsByLevel(level);
            model.addAttribute("topics", topicList);
            return "admin/vocabulary";
        }

        // Chế độ 3 (VOCAB_LIST): Đã chọn cả cấp độ và chủ đề -> lọc và hiển thị danh sách từ vựng.
        model.addAttribute("viewMode", "VOCAB_LIST");
        model.addAttribute("currentLevel", level);
        model.addAttribute("currentLevelName", VocabularyDTO.formatTopikName(level));
        model.addAttribute("currentTopic", topic.trim());

        // Lọc từ vựng theo từ khóa, loại từ, trạng thái và giữ lại giá trị filter trên giao diện.
        List<VocabularyDTO> list = vocabularyService.searchAndFilter(query, level, topic, type, status);
        model.addAttribute("vocabularies", list);
        model.addAttribute("allWordTypes", vocabularyService.getAllWordTypes());
        model.addAttribute("selectedQuery", query != null ? query : "");
        model.addAttribute("selectedType", type != null ? type : "ALL");
        model.addAttribute("selectedStatus", status != null ? status : "ALL");

        return "admin/vocabulary";
    }

    // ==========================================
    // TOPIC CRUD ENDPOINTS
    // ==========================================
    // Đếm số từ trong chủ đề trước khi xóa để cảnh báo người dùng trên modal xác nhận.
    @GetMapping("/topic/check-delete")
    @ResponseBody
    public ResponseEntity<?> checkTopicDelete(
            @RequestParam("level") int level,
            @RequestParam("name") String name) {
        int wordCount = vocabularyService.getWordCountInTopic(level, name);
        return ResponseEntity.ok(Map.of(
                "level", level,
                "name", name,
                "wordCount", wordCount
        ));
    }

    // Tạo chủ đề từ vựng mới theo cấp TOPIK và ghi nhận vào Audit Log.
    @PostMapping("/topic/create")
    @ResponseBody
    public ResponseEntity<?> createTopic(@RequestBody Map<String, Object> body, HttpSession session) {
        try {
            int level = Integer.parseInt(body.get("level").toString());
            String name = body.get("name").toString().trim();
            String desc = body.containsKey("description") && body.get("description") != null ? body.get("description").toString().trim() : "";

            // Không cho phép tạo chủ đề có tên rỗng.
            if (name.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Tên chủ đề không được để trống!"));
            }

            // Lưu chủ đề mới (DB + bộ nhớ) và phát sự kiện SSE.
            TopicDTO topic = vocabularyService.createTopic(level, name, desc);
            // Ghi nhật ký thao tác CREATE_TOPIC cho Content Manager.
            UserDTO currentUser = AuthHelper.getLoggedInUser(session);
            String actorName = currentUser != null ? currentUser.getFullName() : "Lê Thu Hà";
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            adminSystemService.logAction(
                    actorName,
                    actorRole,
                    "CREATE_TOPIC",
                    "VOCABULARY",
                    "Tạo chủ đề từ vựng mới: \"" + name + "\" cho TOPIK " + level,
                    "127.0.0.1"
            );
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Đã tạo chủ đề \"" + name + "\" cho TOPIK " + level + " thành công!",
                    "data", topic
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Dữ liệu không hợp lệ!"));
        }
    }

    // Đổi tên hoặc mô tả chủ đề -> đồng bộ sang các từ vựng thuộc chủ đề đó và ghi Audit Log.
    @PostMapping("/topic/update")
    @ResponseBody
    public ResponseEntity<?> updateTopic(@RequestBody Map<String, Object> body, HttpSession session) {
        try {
            int level = Integer.parseInt(body.get("level").toString());
            String oldName = body.get("oldName").toString().trim();
            String newName = body.get("newName").toString().trim();
            String desc = body.containsKey("description") && body.get("description") != null ? body.get("description").toString().trim() : null;

            if (newName.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Tên mới không được để trống!"));
            }

            TopicDTO updated = vocabularyService.updateTopic(level, oldName, newName, desc);
            // Ghi nhật ký thao tác UPDATE_TOPIC.
            UserDTO currentUser = AuthHelper.getLoggedInUser(session);
            String actorName = currentUser != null ? currentUser.getFullName() : "Lê Thu Hà";
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            adminSystemService.logAction(
                    actorName,
                    actorRole,
                    "UPDATE_TOPIC",
                    "VOCABULARY",
                    "Đổi tên chủ đề từ vựng từ \"" + oldName + "\" thành \"" + newName + "\" (TOPIK " + level + ")",
                    "127.0.0.1"
            );
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Đã đổi tên chủ đề thành \"" + newName + "\" thành công!",
                    "data", updated
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Dữ liệu không hợp lệ!"));
        }
    }

    // Xóa vĩnh viễn chủ đề cùng toàn bộ từ vựng liên quan và ghi Audit Log.
    @PostMapping("/topic/delete")
    @ResponseBody
    public ResponseEntity<?> deleteTopic(@RequestBody Map<String, Object> body, HttpSession session) {
        try {
            int level = Integer.parseInt(body.get("level").toString());
            String name = body.get("name").toString().trim();

            int deletedWords = vocabularyService.deleteTopic(level, name);
            // Ghi nhật ký thao tác DELETE_TOPIC kèm số từ bị xóa.
            UserDTO currentUser = AuthHelper.getLoggedInUser(session);
            String actorName = currentUser != null ? currentUser.getFullName() : "Lê Thu Hà";
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            adminSystemService.logAction(
                    actorName,
                    actorRole,
                    "DELETE_TOPIC",
                    "VOCABULARY",
                    "Xóa chủ đề từ vựng \"" + name + "\" (TOPIK " + level + ") và " + deletedWords + " từ liên quan",
                    "127.0.0.1"
            );
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "deletedWordsCount", deletedWords,
                    "message", "Đã xóa vĩnh viễn chủ đề \"" + name + "\" và " + deletedWords + " từ vựng liên quan!"
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi xóa chủ đề!"));
        }
    }

    // Bật/tắt trạng thái hiển thị của chủ đề (áp dụng cho cả các từ thuộc chủ đề đó).
    @PostMapping("/topic/toggle")
    @ResponseBody
    public ResponseEntity<?> toggleTopic(@RequestBody Map<String, Object> body, HttpSession session) {
        try {
            Object levelObj = body.get("level");
            Object nameObj = body.get("name");
            Object activeObj = body.get("active");
            if (levelObj == null || nameObj == null || activeObj == null) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Thiếu tham số bắt buộc (level, name, active)."));
            }
            int level = Integer.parseInt(levelObj.toString());
            String name = nameObj.toString().trim();
            boolean active = Boolean.parseBoolean(activeObj.toString());

            int affected = vocabularyService.toggleTopicStatus(level, name, active);
            String actionVerb = active ? "bật" : "tắt";
            // Ghi nhật ký thao tác TOGGLE_TOPIC.
            UserDTO currentUser = AuthHelper.getLoggedInUser(session);
            String actorName = currentUser != null ? currentUser.getFullName() : "Lê Thu Hà";
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            adminSystemService.logAction(
                    actorName,
                    actorRole,
                    "TOGGLE_TOPIC",
                    "VOCABULARY",
                    (active ? "Bật" : "Tắt") + " chủ đề từ vựng \"" + name + "\" (TOPIK " + level + ", " + affected + " từ)",
                    "127.0.0.1"
            );
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "newActive", active,
                    "affectedCount", affected,
                    "message", "Đã " + actionVerb + " chủ đề \"" + name + "\" thành công!"
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi đổi trạng thái chủ đề: " + e.getMessage()));
        }
    }

    // Xóa một từ vựng theo ID và ghi nhật ký DELETE_VOCAB.
    @PostMapping("/delete/{id}")
    @ResponseBody
    public ResponseEntity<?> deleteVocabulary(@PathVariable("id") Long id, HttpSession session) {
        try {
            VocabularyDTO existing = vocabularyService.getById(id);
            String wordInfo = existing != null ? "\"" + existing.getWord() + "\"" : ("ID #" + id);
            boolean deleted = vocabularyService.deleteVocabularyById(id);
            if (!deleted) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Không tìm thấy từ vựng có ID " + id));
            }
            UserDTO currentUser = AuthHelper.getLoggedInUser(session);
            String actorName = currentUser != null ? currentUser.getFullName() : "Lê Thu Hà";
            String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
            adminSystemService.logAction(
                    actorName,
                    actorRole,
                    "DELETE_VOCAB",
                    "VOCABULARY",
                    "Xóa từ vựng " + wordInfo + " khỏi hệ thống",
                    "127.0.0.1"
            );
            return ResponseEntity.ok(Map.of("success", true, "message", "Đã xóa từ vựng thành công!"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi xóa từ vựng: " + e.getMessage()));
        }
    }

    // ==========================================
    // VOCABULARY CRUD & BULK ENDPOINTS
    // ==========================================
    // Lấy thông tin chi tiết một từ vựng theo ID để nạp vào modal chỉnh sửa.
    @GetMapping("/{id}")
    @ResponseBody
    public ResponseEntity<?> getVocabularyDetail(@PathVariable("id") Long id) {
        VocabularyDTO dto = vocabularyService.getById(id);
        if (dto == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dto);
    }

    // Thêm mới hoặc cập nhật từ vựng (tự sinh phiên âm, kiểm tra trùng lặp và ghi Audit Log).
    @PostMapping("/save")
    @ResponseBody
    public ResponseEntity<?> saveVocabulary(@RequestBody VocabularyDTO dto, HttpSession session) {
        // Kiểm tra các trường bắt buộc: từ tiếng Hàn, nghĩa tiếng Việt, cấp TOPIK (1..6) và chủ đề.
        if (dto.getWord() == null || dto.getWord().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Vui lòng nhập từ tiếng Hàn."));
        }
        if (dto.getMeaning() == null || dto.getMeaning().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Vui lòng nhập nghĩa tiếng Việt."));
        }
        if (dto.getTopikLevel() == null || dto.getTopikLevel() < 1 || dto.getTopikLevel() > 6) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Cấp TOPIK phải từ 1 đến 6."));
        }
        if (dto.getTopic() == null || dto.getTopic().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Vui lòng chọn hoặc nhập chủ đề."));
        }

        // Nếu người dùng không nhập phiên âm Latinh -> tự động chuyển đổi từ Hangul.
        if (dto.getRomanization() == null || dto.getRomanization().trim().isEmpty()) {
            dto.setRomanization(KoreanRomanizer.romanize(dto.getWord()));
        }

        // Phân biệt tạo mới hay cập nhật dựa vào ID.
        boolean isNew = (dto.getId() == null || dto.getId() <= 0);

        // Chặn trùng lặp: từ trùng 100% tiếng Hàn và cùng loại từ (bỏ qua chính nó khi sửa).
        VocabularyDTO duplicate = vocabularyService.findDuplicate(dto.getId(), dto.getWord(), dto.getWordType());
        if (duplicate != null) {
            String cleanPos = (dto.getWordType() != null && !dto.getWordType().trim().isEmpty()) ? dto.getWordType().trim() : "Danh từ";
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "duplicate", true,
                    "existingId", duplicate.getId(),
                    "message", "Từ vựng \"" + dto.getWord().trim() + "\" với loại từ \"" + cleanPos + "\" đã tồn tại trong hệ thống (TOPIK Cấp " + duplicate.getTopikLevel() + " · Chủ đề " + duplicate.getTopic() + ")! Không thể thêm từ trùng lặp."
            ));
        }

        // Lưu hoặc cập nhật từ vựng xuống DB + bộ nhớ và đồng bộ SSE.
        VocabularyDTO saved;
        try {
            saved = vocabularyService.saveOrUpdate(dto);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "duplicate", true,
                    "message", e.getMessage()
            ));
        }

        // Ghi nhật ký thao tác CREATE_VOCAB hoặc UPDATE_VOCAB.
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        String actorName = currentUser != null ? currentUser.getFullName() : "Lê Thu Hà";
        String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";

        if (isNew) {
            adminSystemService.logAction(
                    actorName,
                    actorRole,
                    "CREATE_VOCAB",
                    "VOCABULARY",
                    "Thêm từ vựng mới: \"" + saved.getWord() + "\" (" + saved.getMeaning() + ") vào " + VocabularyDTO.formatTopikName(saved.getTopikLevel()) + " · Chủ đề: " + saved.getTopic(),
                    "127.0.0.1"
            );
        } else {
            adminSystemService.logAction(
                    actorName,
                    actorRole,
                    "UPDATE_VOCAB",
                    "VOCABULARY",
                    "Cập nhật từ vựng ID #" + saved.getId() + ": \"" + saved.getWord() + "\" (" + saved.getMeaning() + ")",
                    "127.0.0.1"
            );
        }

        String message = isNew ? "Thêm mới từ vựng thành công!" : "Cập nhật từ vựng thành công!";

        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", message,
                "data", saved
        ));
    }

    // Đảo trạng thái ACTIVE <-> INACTIVE của một từ vựng và ghi Audit Log.
    @PostMapping("/toggle/{id}")
    @ResponseBody
    public ResponseEntity<?> toggleWord(@PathVariable("id") Long id, HttpSession session) {
        boolean success = vocabularyService.toggleWordStatus(id);
        if (!success) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Không tìm thấy từ vựng có ID " + id));
        }
        VocabularyDTO updated = vocabularyService.getById(id);
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        String actorName = currentUser != null ? currentUser.getFullName() : "Lê Thu Hà";
        String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";
        adminSystemService.logAction(
                actorName,
                actorRole,
                "TOGGLE_VOCAB",
                "VOCABULARY",
                "Chuyển trạng thái từ vựng \"" + updated.getWord() + "\" sang " + ("ACTIVE".equalsIgnoreCase(updated.getStatus()) ? "Kích hoạt" : "Ẩn"),
                "127.0.0.1"
        );
        return ResponseEntity.ok(Map.of(
                "success", true,
                "newStatus", updated.getStatus(),
                "message", "Đã chuyển trạng thái sang " + ("ACTIVE".equalsIgnoreCase(updated.getStatus()) ? "Kích hoạt" : "Ẩn")
        ));
    }

    // Bật/tắt hàng loạt theo cấp TOPIK (LEVEL) hoặc theo chủ đề (TOPIC / TOPIC_VOCAB).
    @PostMapping("/bulk-toggle")
    @ResponseBody
    public ResponseEntity<?> bulkToggle(@RequestBody BulkToggleRequest request, HttpSession session) {
        if (request == null || request.getType() == null) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Yêu cầu không hợp lệ."));
        }

        int affected = 0;
        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        String actorName = currentUser != null ? currentUser.getFullName() : "Lê Thu Hà";
        String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";

        // Nhánh 1: Bật/tắt toàn bộ chủ đề và từ vựng thuộc một cấp TOPIK.
        if ("LEVEL".equalsIgnoreCase(request.getType())) {
            try {
                int level = Integer.parseInt(request.getTarget());
                affected = vocabularyService.toggleTopikLevelStatus(level, request.isActive());
                String actionVerb = request.isActive() ? "bật" : "tắt";
                adminSystemService.logAction(
                        actorName,
                        actorRole,
                        "BULK_TOGGLE_VOCAB",
                        "VOCABULARY",
                        "Đã " + actionVerb + " toàn bộ chủ đề " + VocabularyDTO.formatTopikName(level) + " (" + affected + " từ)",
                        "127.0.0.1"
                );
                return ResponseEntity.ok(Map.of(
                        "success", true,
                        "newActive", request.isActive(),
                        "affectedCount", affected,
                        "message", "Đã " + actionVerb + " toàn bộ chủ đề " + VocabularyDTO.formatTopikName(level) + " thành công!"
                ));
            } catch (NumberFormatException e) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Cấp TOPIK không hợp lệ."));
            } catch (Exception e) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi đổi trạng thái: " + e.getMessage()));
            }
        // Nhánh 2: Bật/tắt toàn bộ từ vựng thuộc một chủ đề cụ thể (theo level hoặc tất cả level).
        } else if ("TOPIC".equalsIgnoreCase(request.getType()) || "TOPIC_VOCAB".equalsIgnoreCase(request.getType())) {
            try {
                String topicName = request.getTarget();
                Integer level = request.getLevel();
                if (level != null) {
                    affected = vocabularyService.toggleTopicStatus(level, topicName, request.isActive());
                } else {
                    affected = vocabularyService.toggleTopicStatus(topicName, request.isActive());
                }
                String actionVerb = request.isActive() ? "bật" : "tắt";
                adminSystemService.logAction(
                        actorName,
                        actorRole,
                        "BULK_TOGGLE_VOCAB",
                        "VOCABULARY",
                        "Đã " + actionVerb + " toàn bộ từ vựng thuộc chủ đề \"" + topicName + "\" (" + affected + " từ)",
                        "127.0.0.1"
                );
                return ResponseEntity.ok(Map.of(
                        "success", true,
                        "newActive", request.isActive(),
                        "affectedCount", affected,
                        "message", "Đã " + actionVerb + " toàn bộ từ vựng thuộc chủ đề \"" + topicName + "\" thành công!"
                ));
            } catch (Exception e) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Lỗi khi đổi trạng thái: " + e.getMessage()));
            }
        } else {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Loại đối tượng không hỗ trợ: " + request.getType()));
        }
    }

    // Nhập hàng loạt từ vựng (từ Excel), tự động bỏ qua từ trùng và ghi Audit Log số lượng đã thêm.
    @PostMapping("/bulk-create")
    @ResponseBody
    public ResponseEntity<?> bulkCreate(@RequestBody List<VocabularyDTO> list, HttpSession session) {
        if (list == null || list.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Danh sách từ rỗng."));
        }

        int totalInput = list.size();
        List<VocabularyDTO> created = vocabularyService.bulkCreateEntities(list);
        int count = created.size();
        int skipped = totalInput - count;

        UserDTO currentUser = AuthHelper.getLoggedInUser(session);
        String actorName = currentUser != null ? currentUser.getFullName() : "Lê Thu Hà";
        String actorRole = currentUser != null ? currentUser.getRole() : "ROLE_CONTENT_MANAGER";

        // Chỉ ghi log khi có ít nhất 1 từ mới được thêm thành công.
        if (count > 0) {
            adminSystemService.logAction(
                    actorName,
                    actorRole,
                    "BULK_CREATE_VOCAB",
                    "VOCABULARY",
                    "Thêm " + count + " từ vựng mới vào hệ thống",
                    "127.0.0.1"
            );
        }

        // Trả về thông báo kèm số từ bị bỏ qua do trùng lặp (nếu có).
        String msg;
        if (skipped > 0) {
            msg = "Đã nhập thành công " + count + " từ mới! (Đã tự động loại bỏ " + skipped + " từ bị trùng 100% tiếng Hàn & loại từ)";
        } else {
            msg = "Đã tạo thành công " + count + " từ vựng vào hệ thống!";
        }

        return ResponseEntity.ok(Map.of(
                "success", true,
                "count", count,
                "skipped", skipped,
                "data", created,
                "message", msg
        ));
    }

    // Kiểm tra trùng lặp đơn lẻ (AJAX real-time khi nhập từ trên form thêm/sửa).
    @GetMapping("/check-duplicate")
    @ResponseBody
    public ResponseEntity<?> checkDuplicate(
            @RequestParam("word") String word,
            @RequestParam(value = "wordType", required = false, defaultValue = "Danh từ") String wordType,
            @RequestParam(value = "excludeId", required = false) Long excludeId) {
        VocabularyDTO duplicate = vocabularyService.findDuplicate(excludeId, word, wordType);
        if (duplicate != null) {
            return ResponseEntity.ok(Map.of(
                    "duplicate", true,
                    "existingId", duplicate.getId(),
                    "message", "Từ vựng \"" + duplicate.getWord() + "\" (" + duplicate.getWordType() + ") đã tồn tại trong TOPIK " + duplicate.getTopikLevel() + " · Chủ đề " + duplicate.getTopic() + "!"
            ));
        }
        return ResponseEntity.ok(Map.of("duplicate", false));
    }

    // Kiểm tra trùng lặp hàng loạt cho bước xem trước (Preview) khi import file Excel.
    @PostMapping("/check-duplicates-batch")
    @ResponseBody
    public ResponseEntity<?> checkDuplicatesBatch(@RequestBody List<Map<String, Object>> items) {
        if (items == null || items.isEmpty()) {
            return ResponseEntity.ok(Map.of("duplicates", List.of()));
        }
        List<Map<String, Object>> duplicates = new ArrayList<>();
        for (Map<String, Object> item : items) {
            String word = (String) item.get("word");
            String wordType = (String) item.get("wordType");
            Object indexObj = item.get("index");
            int index = indexObj instanceof Number ? ((Number) indexObj).intValue() : -1;

            if (word == null || word.trim().isEmpty()) continue;

            // Chỉ đối chiếu với các từ đang ACTIVE thuộc cấp/chủ đề hợp lệ.
            VocabularyDTO dup = vocabularyService.findActiveImportDuplicate(word, wordType);
            if (dup != null) {
                duplicates.add(Map.of(
                        "index", index,
                        "word", word,
                        "existingId", dup.getId(),
                        "topikLevel", dup.getTopikLevel(),
                        "topic", dup.getTopic() != null ? dup.getTopic() : "",
                        "message", "Đã có trong TOPIK " + dup.getTopikLevel() + " · " + (dup.getTopic() != null ? dup.getTopic() : "")
                ));
            }
        }
        return ResponseEntity.ok(Map.of("duplicates", duplicates));
    }

    // Mở luồng SSE (Server-Sent Events) để đẩy cập nhật từ vựng real-time tới các client đang mở.
    @GetMapping(value = "/sync/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @ResponseBody
    public SseEmitter syncStream() {
        return syncService != null ? syncService.createEmitter() : new SseEmitter();
    }
}
