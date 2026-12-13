// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Service lịch sử sửa câu hỏi (bản trước/sau khi sửa, điều chỉnh điểm bù)
import com.hottopik.service.QuestionCorrectionService;
// Service nhập đề, dùng để tìm file media của nguồn đề
import com.hottopik.service.exam.ExamImportService;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Lombok tự sinh constructor cho các thuộc tính final (Spring dùng để tiêm service)
import lombok.RequiredArgsConstructor;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// Các annotation @GetMapping, @PathVariable...
import org.springframework.web.bind.annotation.*;
// HttpStatus (trả 401 khi chưa đăng nhập)
import org.springframework.http.*;
// Ngoại lệ trả về mã HTTP (dùng khi chưa đăng nhập -> 401)
import org.springframework.web.server.ResponseStatusException;
// Path, Files (làm việc với file trên đĩa)
import java.nio.file.*;
// Ngoại lệ đọc file
import java.io.IOException;
// Stream để gộp danh sách đường dẫn media
import java.util.stream.Stream;

// Spring đăng ký lớp này là Controller
@Controller
// Lombok sinh constructor nhận 2 service final bên dưới
@RequiredArgsConstructor
// Controller trang "Câu hỏi đã được sửa": học viên xem câu trước/sau khi Content Manager sửa (từ thông báo báo lỗi)
public class QuestionCorrectionController {
    // Service lịch sử sửa câu hỏi
    private final QuestionCorrectionService corrections;
    // Service nhập đề (tìm file media)
    private final ExamImportService imports;

    // ===== TRANG CHI TIẾT CÂU ĐÃ SỬA =====
    // URL: GET /cau-hoi-da-sua/{id} (link trong thông báo gửi học viên sau khi câu hỏi được sửa)
    // Trả về view report/correction.html: so sánh câu trước và sau khi sửa, kèm điều chỉnh điểm (nếu có)
    @GetMapping("/cau-hoi-da-sua/{id}")
    public String detail(@PathVariable Long id, HttpSession session, Model model) { // hàm detail: chi tiết (trả String)
        // Lấy người dùng đăng nhập; hàm user() bên dưới ném lỗi 401 nếu chưa đăng nhập
        UserDTO user=user(session); // → QuestionCorrectionController.user() dòng 105
        // Gọi QuestionCorrectionService.owned(): lấy bản ghi sửa câu id, chỉ cho phép người liên quan
        // (tham số cuối = true nếu là Content Manager thì được xem mọi bản ghi)
        var r=corrections.owned(id,user.getId(),user.isContentManager()); // → QuestionCorrectionService.owned() dòng 206
        // Bản ghi sửa câu (loại sửa, thời điểm, ghi chú) cho template
        model.addAttribute("revision",r);
        // Đọc JSON nội dung câu TRƯỚC khi sửa (cột before_json) thành đối tượng hiển thị
        model.addAttribute("beforeQuestion",corrections.read(r.getBeforeJson())); // → QuestionCorrectionService.read() dòng 219
        // Đọc JSON nội dung câu SAU khi sửa (cột after_json)
        model.addAttribute("afterQuestion",corrections.read(r.getAfterJson())); // → QuestionCorrectionService.read() dòng 219
        // Gọi QuestionCorrectionService.adjustments(): các lần điều chỉnh điểm của người học do lần sửa này
        model.addAttribute("adjustments",corrections.adjustments(id,user.getId())); // → QuestionCorrectionService.adjustments() dòng 214
        // Người dùng hiện tại; showAnswers = true để template hiện đáp án đúng của cả 2 phiên bản
        model.addAttribute("currentUser",user);model.addAttribute("showAnswers",true);
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle","Câu hỏi đã được sửa · HOT TOPIK");
        // Trả về template src/main/resources/templates/report/correction.html
        return "report/correction"; // → templates/report/correction.html
    }

    // ===== FILE MEDIA CỦA CÂU ĐÃ SỬA =====
    // URL: GET /cau-hoi-da-sua/{id}/media/{filename}
    // Đường dẫn này được QuestionCorrectionService.media() tạo ra cho ảnh/audio trong bản trước/sau
    // Chỉ trả file nếu file đó thật sự thuộc câu hỏi của bản ghi sửa (chống đọc file tùy ý)
    @GetMapping("/cau-hoi-da-sua/{id}/media/{filename:.+}")
    public void media(@PathVariable Long id,@PathVariable String filename, // id = bản ghi sửa câu, filename = tên file media
                      @RequestHeader(value = "Range", required = false) String range, // range = header Range (tua audio), không bắt buộc
                      HttpSession session, jakarta.servlet.http.HttpServletResponse response) throws IOException { // session = phiên đăng nhập; response = nơi ghi file
        // Lấy người dùng đăng nhập (401 nếu chưa đăng nhập)
        UserDTO user=user(session); // → QuestionCorrectionController.user() dòng 105
        // Lấy bản ghi sửa câu, kiểm tra quyền xem như ở hàm detail()
        var r=corrections.owned(id,user.getId(),user.isContentManager()); // → QuestionCorrectionService.owned() dòng 206
        // Phần đuôi URL cần khớp: "/" + tên file đã mã hóa URL (giống cách media() trong service tạo link)
        String suffix="/"+org.springframework.web.util.UriUtils.encodePathSegment(filename,java.nio.charset.StandardCharsets.UTF_8);
        // Duyệt 2 phiên bản câu hỏi: trước khi sửa và sau khi sửa
        for(var q:java.util.List.of(corrections.read(r.getBeforeJson()),corrections.read(r.getAfterJson()))) { // → QuestionCorrectionService.read() dòng 219
            // File có được phép không: đuôi URL phải khớp với ảnh đề, audio, hoặc ảnh của 1 trong các phương án
            boolean allowed=Stream.concat(Stream.of(q.image(),q.audio()),q.options().stream().map(com.hottopik.service.exam.LearnerExamService.Choice::image)).anyMatch(url->url!=null&&url.endsWith(suffix));
            // Không thuộc phiên bản này hoặc câu không có nguồn đề -> xét phiên bản tiếp theo
            if(!allowed||q.sourceId()==null)continue;
            // Gọi ExamImportService.findMedia(): tìm bản ghi dbo.media_assets; không thấy thì xét tiếp
            var asset=imports.findMedia(q.sourceId(),filename);if(asset.isEmpty())continue; // → ExamImportService.findMedia() dòng 3662
            // Gọi ExamImportService.mediaPath(): lấy đường dẫn file trên đĩa; file không tồn tại thì xét tiếp
            Path path=imports.mediaPath(asset.get());if(!Files.exists(path))continue; // → ExamImportService.mediaPath() dòng 3715
            // Gọi MediaResponses.play(): ghi file ra response với Content-Type theo đuôi file (không kèm charset), hỗ trợ Range để tua audio
            com.hottopik.service.exam.MediaResponses.play(path, filename, asset.get().getKind(), range, response);
            // Đã trả file -> dừng
            return;
        }
        // Không phiên bản nào chứa file này -> HTTP 404
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND);
    }

    // Hàm phụ: lấy người dùng từ session (AuthHelper.getLoggedInUser); chưa đăng nhập thì ném lỗi HTTP 401
    // [Luồng] Gọi từ: QuestionCorrectionController.detail() dòng 50, QuestionCorrectionController.media() dòng 79
    private UserDTO user(HttpSession session){UserDTO u=AuthHelper.getLoggedInUser(session);if(u==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);return u;} // → AuthHelper.getLoggedInUser() dòng 16
}
