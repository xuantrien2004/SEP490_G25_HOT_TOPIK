package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.MediaKind; // Enum loại media (AUDIO/IMAGE)
import jakarta.servlet.http.HttpServletResponse; // Response HTTP của servlet
import org.springframework.http.HttpHeaders; // Tên header HTTP
import org.springframework.http.HttpRange; // Phân tích header Range

import java.io.IOException; // Lỗi đọc/ghi
import java.io.InputStream; // Luồng đọc file
import java.io.OutputStream; // Luồng ghi response
import java.nio.file.Files; // Tiện ích file
import java.nio.file.Path; // Đường dẫn file
import java.util.List; // List

// Lớp MediaResponses: ghi file nghe và ảnh thẳng ra response (hỗ trợ tua audio bằng header Range).
// Không đi qua bộ chuyển Resource của Spring, vì bộ đó gắn ;charset=UTF-8
// vào audio/mpeg và image/png khiến thẻ audio/img không phát được.
// Gọi từ các controller phát media (đề thi, luyện tập, kiểm tra trình độ).
public final class MediaResponses { // Lớp tiện ích tĩnh

    // [Luồng] Constructor private: MediaResponses là lớp tiện ích chỉ có hàm static (gọi thẳng MediaResponses.tênHàm(...)), không tạo đối tượng
    private MediaResponses() { // Không cho tạo đối tượng
    }

    // Kiểu MIME theo đuôi file
    // [Luồng] Gọi từ: MediaResponses.play() dòng 44
    public static String contentType(String filename, MediaKind kind) {
        return switch (MediaStorageService.extension(filename)) { // Gọi MediaStorageService.extension() dòng 215: lấy đuôi file viết thường
            case "mp3" -> "audio/mpeg"; // trường hợp "mp3"
            case "png" -> "image/png"; // trường hợp "png"
            case "jpg", "jpeg" -> "image/jpeg"; // trường hợp "jpg", "jpeg"
            case "webp" -> "image/webp"; // trường hợp "webp"
            case "gif" -> "image/gif"; // trường hợp "gif"
            default -> kind == MediaKind.AUDIO ? "audio/mpeg" : "application/octet-stream"; // Không rõ: audio -> mp3, khác -> nhị phân
        };
    }

    // ===== PHÁT FILE MEDIA =====
    // path: file trên đĩa; rangeHeader: header "Range" của trình duyệt (tua audio); response: nơi ghi dữ liệu
    // [Luồng] Gọi từ: ContentExamController.media() dòng 1388, LearnerExamController.media() dòng 418, PracticeController.media() dòng 818
    public static void play(Path path, String filename, MediaKind kind, String rangeHeader,
                            HttpServletResponse response) throws IOException { // response = response HTTP
        long size = Files.size(path); // Kích thước file
        String type = contentType(filename, kind); // Kiểu MIME → MediaResponses.contentType() dòng 27
        long start = 0; // Byte bắt đầu
        long end = size == 0 ? 0 : size - 1; // Byte kết thúc
        boolean partial = false; // Có trả 1 phần không
        if (rangeHeader != null && rangeHeader.startsWith("bytes=") && size > 0) { // Có header Range hợp lệ
            try {
                List<HttpRange> ranges = HttpRange.parseRanges(rangeHeader); // Phân tích Range
                if (!ranges.isEmpty()) { // Có khoảng
                    HttpRange range = ranges.get(0); // Lấy khoảng đầu
                    start = range.getRangeStart(size); // Byte bắt đầu
                    end = range.getRangeEnd(size); // Byte kết thúc
                    if (start >= size || start > end) { // Khoảng không hợp lệ
                        response.setStatus(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE); // HTTP 416
                        response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + size); // Báo kích thước file
                        response.flushBuffer(); // Gửi response
                        return; // Dừng
                    }
                    partial = true; // Trả 1 phần
                }
            } catch (IllegalArgumentException ignored) { // Range lỗi -> trả cả file
                start = 0; // cập nhật start
                end = size - 1; // cập nhật end
            }
        }
        response.setStatus(partial ? HttpServletResponse.SC_PARTIAL_CONTENT : HttpServletResponse.SC_OK); // HTTP 206 (1 phần) hoặc 200
        response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes"); // Báo hỗ trợ tua
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "inline"); // Hiển thị trong trình duyệt (không tải xuống)
        response.setHeader("X-Content-Type-Options", "nosniff"); // Không cho trình duyệt đoán kiểu
        // Bộ lọc mã hóa ký tự đặt UTF-8 cho mọi response. Nếu để nguyên, audio/mpeg
        // thành audio/mpeg;charset=UTF-8 và trình duyệt không phát.
        response.setCharacterEncoding(null); // Bỏ charset
        response.setContentType(type); // Gán kiểu MIME
        response.setHeader(HttpHeaders.CONTENT_TYPE, type); // Gán lại header Content-Type
        long length = size == 0 ? 0 : end - start + 1; // Số byte gửi
        if (partial) { // Trả 1 phần
            response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + size); // Header Content-Range
        }
        response.setContentLengthLong(length); // Độ dài nội dung
        if (length > 0) { // Có dữ liệu
            try (InputStream in = Files.newInputStream(path); OutputStream out = response.getOutputStream()) { // Mở file và luồng ra
                in.skipNBytes(start); // Bỏ qua tới byte bắt đầu
                byte[] buf = new byte[8192]; // Bộ đệm 8KB
                long remaining = length; // Số byte còn lại
                while (remaining > 0) { // Đọc-ghi đến hết
                    int n = in.read(buf, 0, (int) Math.min(buf.length, remaining)); // Đọc 1 khối
                    if (n < 0) break; // Hết file
                    out.write(buf, 0, n); // Ghi ra response
                    remaining -= n; // Trừ số byte còn lại
                }
            }
        }
        response.flushBuffer(); // Đẩy dữ liệu đi
    }
}
