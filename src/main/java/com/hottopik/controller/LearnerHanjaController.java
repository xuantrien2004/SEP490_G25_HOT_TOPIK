// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO 1 câu hỏi quiz "Đoán nghĩa từ mới" (từ Hán Việt + 4 phương án)
import com.hottopik.dto.HanjaQuizQuestionDTO;
// DTO 1 gốc Hán (chữ Hán, âm Hán Việt, nghĩa, danh sách từ cùng gốc)
import com.hottopik.dto.HanjaRootDTO;
// Service nghiệp vụ Hán Việt (đọc gốc, từ, tạo quiz, thống kê)
import com.hottopik.service.HanjaService;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model (không dùng trực tiếp ở đây nhưng giữ import như bản gốc)
import org.springframework.ui.Model;
// Các annotation @GetMapping, @RequestMapping, @RequestParam, @PathVariable, @ResponseBody
import org.springframework.web.bind.annotation.*;

// Kiểu danh sách
import java.util.List;
// Kiểu map key-value
import java.util.Map;

// Controller API JSON cho trang "Cầu nối Hán Việt" của học viên.
// Trang HTML thật (/ly-thuyet/han-viet, /theory/hanja) do TheoryController.hanja() phục vụ;
// controller này chỉ trả JSON cho JS trong templates/theory/hanja.html gọi bằng fetch()
@Controller
// Mọi URL trong lớp này đều bắt đầu bằng /api/learner/hanja
@RequestMapping("/api/learner/hanja")
public class LearnerHanjaController { // khai báo class LearnerHanjaController

    // Service Hán Việt, tiêm qua constructor
    private final HanjaService hanjaService;

    // Spring tiêm HanjaService vào constructor
    // [Luồng] Constructor: Spring tự tạo bean LearnerHanjaController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired
    public LearnerHanjaController(HanjaService hanjaService) { // constructor LearnerHanjaController
        // Gán service Hán Việt
        this.hanjaService = hanjaService;
    }

    // ===== DANH SÁCH GỐC HÁN ĐANG DÙNG =====
    // URL: GET /api/learner/hanja/roots?query=...
    // Gọi từ: hàm tải danh sách gốc trong theory/hanja.html (fetch '/api/learner/hanja/roots')
    @GetMapping("/roots")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<List<HanjaRootDTO>> getActiveRoots( // hàm getActiveRoots: lấy đang hoạt động Roots (trả ResponseEntity<List<HanjaRoot…)
            @RequestParam(value = "query", required = false) String query) { // query = tham số query / form (không bắt buộc)
        // Gọi HanjaService.getActiveHanjaRoots(): lấy các gốc trạng thái ACTIVE, lọc theo từ khóa nếu có
        List<HanjaRootDTO> roots = hanjaService.getActiveHanjaRoots(query); // → HanjaServiceImpl.getActiveHanjaRoots() dòng 1131
        // Trả HTTP 200 kèm danh sách gốc dạng JSON
        return ResponseEntity.ok(roots);
    }

    // ===== CHI TIẾT 1 GỐC HÁN =====
    // URL: GET /api/learner/hanja/roots/{id}
    // Trả chi tiết gốc kèm các từ liên quan; chỉ trả gốc ACTIVE, gốc không tồn tại hoặc đang nháp trả 404
    @GetMapping("/roots/{id}")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<?> getRootDetail(@PathVariable("id") Integer id) { // hàm getRootDetail: lấy gốc chi tiết (trả ResponseEntity<?>)
        // Gọi HanjaService.getHanjaRootById(): nạp gốc theo id kèm danh sách từ
        HanjaRootDTO dto = hanjaService.getHanjaRootById(id); // → HanjaServiceImpl.getHanjaRootById() dòng 78
        // Không có gốc hoặc gốc chưa ACTIVE thì học viên không được xem
        if (dto == null || !"ACTIVE".equalsIgnoreCase(dto.getStatus())) {
            // Trả HTTP 404
            return ResponseEntity.notFound().build();
        }
        // Trả HTTP 200 kèm chi tiết gốc
        return ResponseEntity.ok(dto);
    }

    // ===== CÂU HỎI QUIZ "ĐOÁN NGHĨA TỪ MỚI" =====
    // URL: GET /api/learner/hanja/quiz?count=10
    // Gọi từ: chế độ "Đoán nghĩa từ mới" trong theory/hanja.html (fetch '/api/learner/hanja/quiz?count=')
    @GetMapping("/quiz") // ← gọi từ: templates/theory/hanja.html dòng 1273
    // Trả JSON
    @ResponseBody
    public ResponseEntity<List<HanjaQuizQuestionDTO>> getQuizQuestions( // hàm getQuizQuestions: lấy trắc nghiệm câu hỏi (trả ResponseEntity<List<HanjaQuiz…)
            @RequestParam(value = "count", defaultValue = "10") int count) { // count = tham số query / form (mặc định 10)
        // Ép số câu yêu cầu vào khoảng 5..30 để tránh request quá lớn hoặc quá nhỏ
        int safeCount = Math.max(5, Math.min(30, count));
        // Gọi HanjaService.getRandomQuizQuestions(): tạo ngẫu nhiên tối đa safeCount câu (có thể ít hơn nếu dữ liệu chưa đủ)
        List<HanjaQuizQuestionDTO> questions = hanjaService.getRandomQuizQuestions(safeCount); // → HanjaServiceImpl.getRandomQuizQuestions() dòng 1146
        // Trả HTTP 200 kèm danh sách câu hỏi
        return ResponseEntity.ok(questions);
    }

    // ===== THỐNG KÊ CHO HEADER TRANG HÁN VIỆT =====
    // URL: GET /api/learner/hanja/stats
    @GetMapping("/stats")
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getStats() { // hàm getStats: lấy thống kê (trả ResponseEntity<Map<String, Ob…)
        // Gọi HanjaService.getLearnerStats(): số gốc, số từ... rồi trả HTTP 200
        return ResponseEntity.ok(hanjaService.getLearnerStats()); // → HanjaServiceImpl.getLearnerStats() dòng 1230
    }
}
