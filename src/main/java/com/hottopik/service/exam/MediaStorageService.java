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

    // [Luồng] Constructor: Spring tự tạo bean MediaStorageService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public MediaStorageService(@Value("${hottopik.storage.dir:./data/storage}") String rootDir) { // Constructor: đọc hottopik.storage.dir (mặc định ./data/storage)
        this.root = Paths.get(rootDir).toAbsolutePath().normalize(); // Đường dẫn tuyệt đối đã chuẩn hóa
        try { // bắt lỗi cho khối lệnh bên dưới
            Files.createDirectories(this.root.resolve("temp")); // Tạo sẵn thư mục temp
        } catch (IOException ignored) {} // Lỗi tạo -> bỏ qua
    }

    // Thư mục tạm (tạo nếu chưa có)
    // [Luồng] Gọi từ: MediaStorageService.createTempDirectory() dòng 45, MediaStorageService.createTempFile() dòng 51
    public Path tempDir() throws IOException {
        Path tempBase = root.resolve("temp"); // <root>/temp
        Files.createDirectories(tempBase); // Tạo nếu chưa có
        return tempBase; // Trả đường dẫn
    }

    // Tạo thư mục tạm mới trong temp
    // [Luồng] Gọi từ: ExamImportService.preCheckBulkAudio() dòng 1676
    public Path createTempDirectory(String prefix) throws IOException {
        return Files.createTempDirectory(tempDir(), prefix); // Gọi Files.createTempDirectory → MediaStorageService.tempDir() dòng 36
    }

    // Tạo file tạm mới trong temp
    // [Luồng] Gọi từ: ExamImportService.preCheckExcel() dòng 395, ExamImportService.unzip() dòng 2090
    public Path createTempFile(String prefix, String suffix) throws IOException {
        return Files.createTempFile(tempDir(), prefix, suffix); // Gọi Files.createTempFile → MediaStorageService.tempDir() dòng 36
    }

    // Thư mục của 1 nguồn đề (tạo sẵn media và excel)
    // [Luồng] Gọi từ: MediaStorageService.storeExcel() dòng 74, MediaStorageService.storeMedia() dòng 107, MediaStorageService.resolveMedia() dòng 154
    public Path sourceDir(Long sourceId) throws IOException {
        Path dir = root.resolve("sources").resolve(String.valueOf(sourceId)); // <root>/sources/<id>
        Files.createDirectories(dir.resolve("media")); // Tạo media
        Files.createDirectories(dir.resolve("excel")); // Tạo excel
        return dir; // Trả thư mục
    }

    // Lưu file Excel upload của nguồn đề
    // [Luồng] Gọi từ: MediaStorageService.storeExcel() dòng 67, ExamImportService.uploadExcel() dòng 249, ExamImportService.uploadSkillExcel() dòng 337, ExamImportService.confirmImport() dòng 826
    public Path storeExcel(Long sourceId, MultipartFile file) throws IOException {
        try (InputStream in = file.getInputStream()) { // Mở luồng đọc
            return storeExcel(sourceId, in); // Gọi bản nhận InputStream → MediaStorageService.storeExcel() dòng 65
        }
    }

    // Lưu Excel từ luồng đọc với tên ngẫu nhiên
    // [Luồng] Gọi từ: ExamImportService.uploadExcel() dòng 249, ExamImportService.uploadSkillExcel() dòng 337, ExamImportService.confirmImport() dòng 826
    public Path storeExcel(Long sourceId, InputStream in) throws IOException {
        Path target = sourceDir(sourceId).resolve("excel").resolve(UUID.randomUUID() + ".xlsx"); // <source>/excel/<uuid>.xlsx → MediaStorageService.sourceDir() dòng 56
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
    // [Luồng] Gọi từ: MediaStorageService.storeAvatar() dòng 99, LearnerController.handleUploadAvatar() dòng 403, LearnerController.avatar() dòng 445
    public Path avatarPath(String filename) throws IOException {
        Path dir = avatarDir(); // Thư mục avatars → MediaStorageService.avatarDir() dòng 81
        Path target = dir.resolve(filename).normalize(); // Đường dẫn file
        if (!target.startsWith(dir)) throw new IOException("Tên file không hợp lệ: " + filename); // Chặn thoát thư mục
        return target; // Trả đường dẫn
    }

    // Lưu ảnh đại diện từ luồng đọc vào <root>/avatars/<filename>
    // [Luồng] Gọi từ: LearnerController.handleUploadAvatar() dòng 392
    public Path storeAvatar(String filename, InputStream in) throws IOException {
        Path target = avatarPath(filename); // Đường dẫn đích đã kiểm tra → MediaStorageService.avatarPath() dòng 89
        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING); // Chép dữ liệu
        return target; // Trả đường dẫn
    }

    // Lưu 1 file media (nghe/ảnh) của nguồn đề
    // [Luồng] Gọi từ: ExamImportService.confirmBulkAudio() dòng 1871, ExamImportService.storeOne() dòng 2134, PlacementBankSeeder.copyMedia() dòng 188, PlacementBankSeeder.putMedia() dòng 311, SamplePaperSeeder.put() dòng 325
    public Path storeMedia(Long sourceId, String filename, InputStream in) throws IOException {
        Path dir = sourceDir(sourceId).resolve("media"); // Thư mục media → MediaStorageService.sourceDir() dòng 56
        Path target = dir.resolve(filename).normalize(); // Đường dẫn file đích
        if (!target.startsWith(dir)) throw new IOException("Tên file không hợp lệ: " + filename); // Chặn tên file chứa "../" thoát khỏi thư mục (path traversal)
        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING); // Chép dữ liệu
        return target; // Trả đường dẫn
    }

    // Giá trị lưu DB: đường dẫn tương đối so với thư mục gốc, để đổi máy / đổi thư mục chạy không làm hỏng link file.
    // [Luồng] Gọi từ: ExamImportService.confirmBulkAudio() dòng 1877, ExamImportService.storeOne() dòng 2140, ExamImportService.mediaOf() dòng 3641, ExamImportService.findMedia() dòng 3705, ExamImportService.mediaPath() dòng 3723, PlacementBankSeeder.copyMedia() dòng 194 … (+2 nơi khác)
    public String toStored(Path p) {
        Path abs = p.toAbsolutePath().normalize(); // Đường dẫn tuyệt đối
        return abs.startsWith(root) ? root.relativize(abs).toString().replace('\\', '/') : abs.toString(); // Trong root -> tương đối với dấu "/", ngoài root -> giữ tuyệt đối
    }

    // Đổi giá trị lưu DB -> đường dẫn thật trên đĩa
    // [Luồng] Gọi từ: MediaStorageService.deleteStoredSafe() dòng 144, ExamImportService.parseJobFile() dòng 2362, ExamImportService.mediaPath() dòng 3716, 3733, PlacementBankSeeder.copyMedia() dòng 185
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
    // [Luồng] Gọi từ: ExamImportService.deleteMedia() dòng 2155, ExamImportService.deleteMediaBatch() dòng 2188, ExamImportService.deleteAllMedia() dòng 2221, ExamImportService.deleteMediaByName() dòng 2249
    public void deleteStoredSafe(String stored) {
        if (stored == null || stored.isBlank()) return; // Rỗng -> thôi
        try { // bắt lỗi cho khối lệnh bên dưới
            Path p = resolveStored(stored); // Đường dẫn thật → MediaStorageService.resolveStored() dòng 123
            if (p != null && !p.equals(root) && Files.exists(p)) { // Không phải root và tồn tại
                Files.deleteIfExists(p); // Xóa file
            }
        } catch (Exception ignored) {} // Bỏ qua lỗi
    }

    // Đường dẫn 1 file media (kiểm tra không thoát thư mục)
    // [Luồng] Gọi từ: ExamImportService.deleteMedia() dòng 2158, ExamImportService.deleteMediaBatch() dòng 2191, ExamImportService.deleteMediaByName() dòng 2252, ExamImportService.mediaOf() dòng 3639, ExamImportService.findMedia() dòng 3695, 3697, ExamImportService.mediaPath() dòng 3720
    public Path resolveMedia(Long sourceId, String filename) throws IOException {
        Path dir = sourceDir(sourceId).resolve("media"); // Thư mục media → MediaStorageService.sourceDir() dòng 56
        Path p = dir.resolve(filename).normalize(); // Đường dẫn file
        if (!p.startsWith(dir)) throw new IOException("Đường dẫn không hợp lệ"); // Thoát thư mục -> lỗi
        return p; // Trả đường dẫn
    }

    // Đường dẫn file media không kiểm tra (dùng khi chỉ cần kiểm tra tồn tại)
    // [Luồng] Gọi từ: ExamImportService.mediaPath() dòng 3737
    public Path resolveMediaUnchecked(Long sourceId, String filename) {
        try { // bắt lỗi cho khối lệnh bên dưới
            Path dir = root.resolve("sources").resolve(String.valueOf(sourceId)).resolve("media"); // Thư mục media
            return dir.resolve(filename != null ? filename : "").normalize(); // Ghép tên file
        } catch (Exception e) { // nếu gặp lỗi Exception
            return root; // Lỗi -> root
        }
    }

    // Xóa toàn bộ file trong thư mục media của nguồn đề (giữ thư mục)
    // [Luồng] Gọi từ: ExamImportService.deleteAllMedia() dòng 2223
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
    // [Luồng] Gọi từ: ExamImportService.deleteDraftSource() dòng 3598, 3602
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
    // [Luồng] Gọi từ: ContentExamController.uploadInline() dòng 1082, ExamImportService.uploadExcel() dòng 237, ExamImportService.uploadSkillExcel() dòng 279, ExamImportService.preCheckExcel() dòng 382, ExamImportService.confirmImport() dòng 694, ExamImportService.extractQuestionNumbers() dòng 1438 … (+3 nơi khác)
    public static String baseName(String name) {
        if (name == null) return null; // Null
        String n = name.replace('\\', '/'); // Chuẩn hóa dấu phân cách
        int i = n.lastIndexOf('/'); // Vị trí "/" cuối
        String base = (i >= 0 ? n.substring(i + 1) : n).trim(); // Phần sau "/"
        return base.replaceAll("[?*:\"<>|]", "_").trim(); // Thay ký tự cấm
    }

    // Đuôi file viết thường ("" nếu không có)
    // [Luồng] Gọi từ: MediaStorageService.isAudio() dòng 223, MediaStorageService.isImage() dòng 229, ExamImportService.uploadExcel() dòng 238, ExamImportService.uploadSkillExcel() dòng 280, ExamImportService.preCheckExcel() dòng 383, ExamImportService.preCheckBulkAudio() dòng 1667 … (+4 nơi khác)
    public static String extension(String name) {
        int i = name == null ? -1 : name.lastIndexOf('.'); // Vị trí dấu chấm cuối
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT); // Lấy phần sau dấu chấm
    }

    // Là file nghe (chỉ nhận mp3)?
    // [Luồng] Gọi từ: ContentExamController.uploadInline() dòng 1084, ExamImportService.preCheckBulkAudio() dòng 1729, ExamImportService.uploadMediaForBankEdit() dòng 2066, ExamImportService.storeOne() dòng 2108, ExamImportService.findMedia() dòng 3703
    public static boolean isAudio(String name) {
        return extension(name).equals("mp3"); // So đuôi → MediaStorageService.extension() dòng 215
    }

    // Là file ảnh?
    // [Luồng] Gọi từ: ExamImportService.uploadQuestionImage() dòng 2041, ExamImportService.uploadMediaForBankEdit() dòng 2063, ExamImportService.storeOne() dòng 2114, ExamImportService.validateManual() dòng 2863, QuestionBankService.detail() dòng 128, 131
    public static boolean isImage(String name) {
        return switch (extension(name)) { // Theo đuôi → MediaStorageService.extension() dòng 215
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
        if (startsWith(head, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) return true; // nếu startsWith(head, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> dừng, trả kết quả → MediaStorageService.startsWith() dòng 249
        if (startsWith(head, 0, 0xFF, 0xD8, 0xFF)) return true; // nếu startsWith(head, 0, 0xFF, 0xD8, 0xFF) -> dừng, trả kết quả → MediaStorageService.startsWith() dòng 249
        if (startsWith(head, 0, 'G', 'I', 'F', '8')) return true; // nếu startsWith(head, 0, 'G', 'I', 'F', '8') -> dừng, trả kết quả → MediaStorageService.startsWith() dòng 249
        return startsWith(head, 0, 'R', 'I', 'F', 'F') && startsWith(head, 8, 'W', 'E', 'B', 'P'); // trả startsWith(head, 0, 'R', 'I', 'F', 'F') && starts… → MediaStorageService.startsWith() dòng 249
    }

    // Hàm phụ: so mảng byte data từ vị trí offset với dãy byte mong đợi
    // [Luồng] Gọi từ: MediaStorageService.hasImageSignature() dòng 241, 242, 243 …
    private static boolean startsWith(byte[] data, int offset, int... expected) { // data, offset, expected = dãy byte cần khớp
        if (data.length < offset + expected.length) return false; // nếu data.length < offset + expected.length -> dừng, trả kết quả
        for (int i = 0; i < expected.length; i++) { // vòng lặp theo chỉ số
            if ((data[offset + i] & 0xFF) != expected[i]) return false; // nếu (data[offset + i] & 0xFF) != expected[i] -> dừng, trả kết quả
        }
        return true; // trả true
    }
}
