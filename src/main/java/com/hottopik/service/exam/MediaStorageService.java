package com.hottopik.service.exam; // Gói service/exam

import org.springframework.beans.factory.annotation.Value; // Đọc cấu hình từ application.properties
import org.springframework.stereotype.Service; // Spring Bean
import org.springframework.web.multipart.MultipartFile; // File upload

import java.io.IOException; // Lỗi đọc/ghi
import java.io.InputStream; // Luồng đọc
import java.nio.file.*; // Path, Paths, Files, StandardCopyOption
import java.util.Locale; // Locale (viết thường)
import java.util.UUID; // Sinh tên file ngẫu nhiên

// Lớp MediaStorageService: lưu file của nguồn đề lên đĩa (thư mục cấu hình hottopik.storage.dir).
// Khi lên production chỉ cần thay lớp này bằng bản object storage (S3/MinIO), phần còn lại giữ nguyên.
// Cấu trúc: <root>/sources/<sourceId>/media (nghe, ảnh) và /excel (file đề); <root>/temp (file tạm). Dùng bởi ExamImportService, QuestionBankService, controller phát media.
@Service // Spring Bean
public class MediaStorageService {

    public static final long MAX_EXCEL_BYTES = 10L * 1024 * 1024; // Excel tối đa 10MB
    public static final long MAX_AUDIO_BYTES = 15L * 1024 * 1024; // File nghe tối đa 15MB
    public static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024; // Ảnh tối đa 5MB
    public static final long MAX_ZIP_BYTES = 300L * 1024 * 1024; // File zip tối đa 300MB

    private final Path root; // Thư mục gốc lưu trữ

    public MediaStorageService(@Value("${hottopik.storage.dir:./data/storage}") String rootDir) { // Constructor: đọc hottopik.storage.dir (mặc định ./data/storage)
        this.root = Paths.get(rootDir).toAbsolutePath().normalize(); // Đường dẫn tuyệt đối đã chuẩn hóa
        try { // bắt lỗi cho khối lệnh bên dưới
            Files.createDirectories(this.root.resolve("temp")); // Tạo sẵn thư mục temp
        } catch (IOException ignored) {} // Lỗi tạo -> bỏ qua
    }

    // Thư mục tạm (tạo nếu chưa có)
    public Path tempDir() throws IOException {
        Path tempBase = root.resolve("temp"); // <root>/temp
        Files.createDirectories(tempBase); // Tạo nếu chưa có
        return tempBase; // Trả đường dẫn
    }

    // Tạo thư mục tạm mới trong temp
    public Path createTempDirectory(String prefix) throws IOException {
        return Files.createTempDirectory(tempDir(), prefix); // Gọi Files.createTempDirectory
    }

    // Tạo file tạm mới trong temp
    public Path createTempFile(String prefix, String suffix) throws IOException {
        return Files.createTempFile(tempDir(), prefix, suffix); // Gọi Files.createTempFile
    }

    // Thư mục của 1 nguồn đề (tạo sẵn media và excel)
    public Path sourceDir(Long sourceId) throws IOException {
        Path dir = root.resolve("sources").resolve(String.valueOf(sourceId)); // <root>/sources/<id>
        Files.createDirectories(dir.resolve("media")); // Tạo media
        Files.createDirectories(dir.resolve("excel")); // Tạo excel
        return dir; // Trả thư mục
    }

    // Lưu file Excel upload của nguồn đề
    public Path storeExcel(Long sourceId, MultipartFile file) throws IOException {
        try (InputStream in = file.getInputStream()) { // Mở luồng đọc
            return storeExcel(sourceId, in); // Gọi bản nhận InputStream
        }
    }

    // Lưu Excel từ luồng đọc với tên ngẫu nhiên
    public Path storeExcel(Long sourceId, InputStream in) throws IOException {
        Path target = sourceDir(sourceId).resolve("excel").resolve(UUID.randomUUID() + ".xlsx"); // <source>/excel/<uuid>.xlsx
        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING); // Chép dữ liệu (ghi đè nếu trùng)
        return target; // Trả đường dẫn
    }

    // ===== ẢNH ĐẠI DIỆN NGƯỜI DÙNG =====
    // Thư mục <root>/avatars (tạo nếu chưa có). Gọi từ LearnerController khi upload / phát ảnh đại diện.
    public Path avatarDir() throws IOException {
        Path dir = root.resolve("avatars"); // <root>/avatars
        Files.createDirectories(dir); // Tạo nếu chưa có
        return dir; // Trả thư mục
    }

    // Đường dẫn file ảnh đại diện theo tên; ném lỗi nếu tên chứa "../" thoát khỏi thư mục avatars
    public Path avatarPath(String filename) throws IOException {
        Path dir = avatarDir(); // Thư mục avatars
        Path target = dir.resolve(filename).normalize(); // Đường dẫn file
        if (!target.startsWith(dir)) throw new IOException("Tên file không hợp lệ: " + filename); // Chặn thoát thư mục
        return target; // Trả đường dẫn
    }

    // Lưu ảnh đại diện từ luồng đọc vào <root>/avatars/<filename>
    public Path storeAvatar(String filename, InputStream in) throws IOException {
        Path target = avatarPath(filename); // Đường dẫn đích đã kiểm tra
        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING); // Chép dữ liệu
        return target; // Trả đường dẫn
    }

    // Lưu 1 file media (nghe/ảnh) của nguồn đề
    public Path storeMedia(Long sourceId, String filename, InputStream in) throws IOException {
        Path dir = sourceDir(sourceId).resolve("media"); // Thư mục media
        Path target = dir.resolve(filename).normalize(); // Đường dẫn file đích
        if (!target.startsWith(dir)) throw new IOException("Tên file không hợp lệ: " + filename); // Chặn tên file chứa "../" thoát khỏi thư mục (path traversal)
        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING); // Chép dữ liệu
        return target; // Trả đường dẫn
    }

    // Giá trị lưu DB: đường dẫn tương đối so với thư mục gốc, để đổi máy / đổi thư mục chạy không làm hỏng link file.
    public String toStored(Path p) {
        Path abs = p.toAbsolutePath().normalize(); // Đường dẫn tuyệt đối
        return abs.startsWith(root) ? root.relativize(abs).toString().replace('\\', '/') : abs.toString(); // Trong root -> tương đối với dấu "/", ngoài root -> giữ tuyệt đối
    }

    // Đổi giá trị lưu DB -> đường dẫn thật trên đĩa
    public Path resolveStored(String stored) {
        if (stored == null || stored.isBlank()) return root; // Rỗng -> root
        try { // bắt lỗi cho khối lệnh bên dưới
            Path p = Paths.get(stored); // Đọc đường dẫn
            if (!p.isAbsolute()) return root.resolve(p).normalize(); // Tương đối -> ghép với root
            if (Files.exists(p)) return p; // Tuyệt đối và tồn tại -> dùng luôn
            // Bản ghi cũ lưu đường dẫn tuyệt đối: thử lấy phần sau "sources/" dưới thư mục gốc hiện tại.
            String s = stored.replace('\\', '/'); // Chuẩn hóa dấu phân cách
            int i = s.lastIndexOf("/sources/"); // Vị trí "/sources/"
            return i >= 0 ? root.resolve(s.substring(i + 1)).normalize() : p; // Có -> ghép phần sau với root hiện tại
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Tránh lỗi ném InvalidPathException khi chuỗi chứa ký tự bất hợp pháp trên Windows (ví dụ: '?')
            return root;
        }
    }

    // Xóa file theo giá trị lưu DB (bỏ qua lỗi)
    public void deleteStoredSafe(String stored) {
        if (stored == null || stored.isBlank()) return; // Rỗng -> thôi
        try { // bắt lỗi cho khối lệnh bên dưới
            Path p = resolveStored(stored); // Đường dẫn thật
            if (p != null && !p.equals(root) && Files.exists(p)) { // Không phải root và tồn tại
                Files.deleteIfExists(p); // Xóa file
            }
        } catch (Exception ignored) {} // Bỏ qua lỗi
    }

    // Đường dẫn 1 file media (kiểm tra không thoát thư mục)
    public Path resolveMedia(Long sourceId, String filename) throws IOException {
        Path dir = sourceDir(sourceId).resolve("media"); // Thư mục media
        Path p = dir.resolve(filename).normalize(); // Đường dẫn file
        if (!p.startsWith(dir)) throw new IOException("Đường dẫn không hợp lệ"); // Thoát thư mục -> lỗi
        return p; // Trả đường dẫn
    }

    // Đường dẫn file media không kiểm tra (dùng khi chỉ cần kiểm tra tồn tại)
    public Path resolveMediaUnchecked(Long sourceId, String filename) {
        try { // bắt lỗi cho khối lệnh bên dưới
            Path dir = root.resolve("sources").resolve(String.valueOf(sourceId)).resolve("media"); // Thư mục media
            return dir.resolve(filename != null ? filename : "").normalize(); // Ghép tên file
        } catch (Exception e) { // nếu gặp lỗi Exception
            return root; // Lỗi -> root
        }
    }

    // Xóa toàn bộ file trong thư mục media của nguồn đề (giữ thư mục)
    public void deleteMediaFolder(Long sourceId) {
        Path dir = root.resolve("sources").resolve(String.valueOf(sourceId)).resolve("media"); // Thư mục media
        if (!Files.exists(dir)) return; // Không có -> thôi
        try (var walk = Files.walk(dir)) { // Duyệt cây thư mục
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(f -> { // Sắp ngược để xóa file trước thư mục
                if (!f.equals(dir)) { // Không xóa chính thư mục media
                    try { Files.deleteIfExists(f); } catch (Exception ignored) {} // Xóa, bỏ qua lỗi
                }
            });
        } catch (Exception ignored) {} // Bỏ qua lỗi
    }

    // Xóa toàn bộ thư mục của nguồn đề
    public void deleteSourceDir(Long sourceId) {
        Path dir = root.resolve("sources").resolve(String.valueOf(sourceId)); // Thư mục nguồn
        if (!Files.exists(dir)) return; // Không có -> thôi
        try (var walk = Files.walk(dir)) { // Duyệt cây
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(f -> { // Sắp ngược
                try { // bắt lỗi cho khối lệnh bên dưới
                    Files.deleteIfExists(f); // Xóa
                } catch (IOException ignored) { // nếu gặp lỗi IOException
                    // file đang bị khoá (Windows): bỏ qua, không ảnh hưởng dữ liệu
                }
            });
        } catch (IOException ignored) { // nếu gặp lỗi IOException
            // thư mục đã bị xoá giữa chừng
        }
    }

    // Bỏ đường dẫn thư mục (file trong zip), chỉ giữ tên file và thay ký tự cấm trên Windows bằng "_".
    public static String baseName(String name) {
        if (name == null) return null; // Null
        String n = name.replace('\\', '/'); // Chuẩn hóa dấu phân cách
        int i = n.lastIndexOf('/'); // Vị trí "/" cuối
        String base = (i >= 0 ? n.substring(i + 1) : n).trim(); // Phần sau "/"
        return base.replaceAll("[?*:\"<>|]", "_").trim(); // Thay ký tự cấm
    }

    // Đuôi file viết thường ("" nếu không có)
    public static String extension(String name) {
        int i = name == null ? -1 : name.lastIndexOf('.'); // Vị trí dấu chấm cuối
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT); // Lấy phần sau dấu chấm
    }

    // Là file nghe (chỉ nhận mp3)?
    public static boolean isAudio(String name) {
        return extension(name).equals("mp3"); // So đuôi
    }

    // Là file ảnh?
    public static boolean isImage(String name) {
        return switch (extension(name)) { // Theo đuôi
            case "png", "jpg", "jpeg", "webp", "gif" -> true; // Các đuôi ảnh hợp lệ
            default -> false;
        };
    }

    // ===== KIỂM TRA CHỮ KÝ FILE ẢNH (MAGIC BYTES) =====
    // Gọi từ ExamImportService.storeOne() trước khi lưu ảnh: đọc 12 byte đầu của file,
    // chỉ nhận PNG (89 50 4E 47...), JPEG (FF D8 FF), GIF ("GIF8") hoặc WEBP ("RIFF....WEBP").
    // Chặn file giả đuôi ảnh (vd HTML/SVG/script đổi tên thành .png).
    public static boolean hasImageSignature(byte[] head) { // head = các byte đầu file; trả true nếu đúng chữ ký ảnh
        if (head == null) return false; // nếu head chưa có -> dừng, trả kết quả
        if (startsWith(head, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) return true; // nếu startsWith(head, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> dừng, trả kết quả
        if (startsWith(head, 0, 0xFF, 0xD8, 0xFF)) return true; // nếu startsWith(head, 0, 0xFF, 0xD8, 0xFF) -> dừng, trả kết quả
        if (startsWith(head, 0, 'G', 'I', 'F', '8')) return true; // nếu startsWith(head, 0, 'G', 'I', 'F', '8') -> dừng, trả kết quả
        return startsWith(head, 0, 'R', 'I', 'F', 'F') && startsWith(head, 8, 'W', 'E', 'B', 'P'); // trả startsWith(head, 0, 'R', 'I', 'F', 'F') && starts…
    }

    // Hàm phụ: so mảng byte data từ vị trí offset với dãy byte mong đợi
    private static boolean startsWith(byte[] data, int offset, int... expected) { // data, offset, expected = dãy byte cần khớp
        if (data.length < offset + expected.length) return false; // nếu data.length < offset + expected.length -> dừng, trả kết quả
        for (int i = 0; i < expected.length; i++) { // vòng lặp theo chỉ số
            if ((data[offset + i] & 0xFF) != expected[i]) return false; // nếu (data[offset + i] & 0xFF) != expected[i] -> dừng, trả kết quả
        }
        return true; // trả true
    }
}
