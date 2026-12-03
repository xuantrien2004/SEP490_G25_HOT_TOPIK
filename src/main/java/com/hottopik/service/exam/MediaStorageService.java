package com.hottopik.service.exam;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.Locale;
import java.util.UUID;

/**
 * ===================================================================================
 * MEDIA STORAGE SERVICE – LƯU FILE CỦA NGUỒN ĐỀ XUỐNG ĐĨA (UC-26, sơ đồ 3.8.6 / 3.8.9)
 * ===================================================================================
 * Thư mục gốc cấu hình bằng hottopik.storage.dir (mặc định ./data/storage). Cấu trúc:
 *   {gốc}/sources/{idNguồnĐề}/excel/  : file Excel đã tải (tên ngẫu nhiên UUID.xlsx)
 *   {gốc}/sources/{idNguồnĐề}/media/  : file nghe .mp3 và ảnh của câu hỏi
 *   {gốc}/temp/                       : file tạm (giải nén zip, kiểm trước khi nhập)
 * CSDL chỉ lưu đường dẫn TƯƠNG ĐỐI so với thư mục gốc (toStored) để đổi máy không hỏng link.
 * Lên production chỉ cần thay lớp này bằng bản object storage (S3/MinIO), phần còn lại giữ nguyên.
 *
 * Giới hạn dung lượng: Excel ≤ 10 MB, mp3 ≤ 15 MB, ảnh ≤ 5 MB, file zip ≤ 300 MB.
 */
@Service
public class MediaStorageService {

    public static final long MAX_EXCEL_BYTES = 10L * 1024 * 1024;  // Excel tối đa 10 MB
    public static final long MAX_AUDIO_BYTES = 15L * 1024 * 1024;  // mỗi file mp3 tối đa 15 MB
    public static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;  // mỗi file ảnh tối đa 5 MB
    public static final long MAX_ZIP_BYTES = 300L * 1024 * 1024;  // file zip tối đa 300 MB

    private final Path root;  // thư mục gốc (đường dẫn tuyệt đối)

    /**
     * Đọc thư mục gốc từ cấu hình và tạo sẵn thư mục temp.
     */
    public MediaStorageService(@Value("${hottopik.storage.dir:./data/storage}") String rootDir) {
        this.root = Paths.get(rootDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.root.resolve("temp"));
        } catch (IOException ignored) {}
    }

    /**
     * Thư mục file tạm {gốc}/temp (tạo nếu chưa có).
     */
    public Path tempDir() throws IOException {
        Path tempBase = root.resolve("temp");
        Files.createDirectories(tempBase);
        return tempBase;
    }

    /**
     * Tạo một thư mục tạm mới trong {gốc}/temp.
     */
    public Path createTempDirectory(String prefix) throws IOException {
        return Files.createTempDirectory(tempDir(), prefix);
    }

    /**
     * Tạo một file tạm mới trong {gốc}/temp (ví dụ khi giải nén từng file trong zip).
     */
    public Path createTempFile(String prefix, String suffix) throws IOException {
        return Files.createTempFile(tempDir(), prefix, suffix);
    }

    /**
     * Thư mục của một nguồn đề {gốc}/sources/{id}, tạo sẵn hai thư mục con media và excel.
     */
    public Path sourceDir(Long sourceId) throws IOException {
        Path dir = root.resolve("sources").resolve(String.valueOf(sourceId));
        Files.createDirectories(dir.resolve("media"));
        Files.createDirectories(dir.resolve("excel"));
        return dir;
    }

    /**
     * Lưu file Excel vừa tải lên vào thư mục excel của nguồn đề.
     */
    public Path storeExcel(Long sourceId, MultipartFile file) throws IOException {
        try (InputStream in = file.getInputStream()) {
            return storeExcel(sourceId, in);
        }
    }

    /**
     * Ghi Excel với tên ngẫu nhiên UUID.xlsx (tránh trùng tên, tránh tên file độc hại).
     */
    public Path storeExcel(Long sourceId, InputStream in) throws IOException {
        Path target = sourceDir(sourceId).resolve("excel").resolve(UUID.randomUUID() + ".xlsx");
        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        return target;
    }

    /**
     * [3.8.6 bước 11–12] Ghi file nghe / ảnh vào thư mục media của nguồn đề (trùng tên thì ghi đè).
     * Chống "path traversal": sau khi ghép đường dẫn, file phải còn nằm TRONG thư mục media
     * (tên như "../../x.mp3" sẽ bị từ chối).
     */
    public Path storeMedia(Long sourceId, String filename, InputStream in) throws IOException {
        Path dir = sourceDir(sourceId).resolve("media");
        Path target = dir.resolve(filename).normalize();
        if (!target.startsWith(dir)) throw new IOException("Tên file không hợp lệ: " + filename);
        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        return target;
    }

    /**
     * Giá trị lưu CSDL: đường dẫn tương đối so với thư mục gốc (dùng "/"), để đổi máy / đổi thư mục chạy không làm hỏng link file.
     */
    public String toStored(Path p) {
        Path abs = p.toAbsolutePath().normalize();
        return abs.startsWith(root) ? root.relativize(abs).toString().replace('\\', '/') : abs.toString();
    }

    /**
     * Đổi giá trị lưu trong CSDL về đường dẫn thật trên đĩa.
     * Đường dẫn tương đối → ghép với thư mục gốc. Bản ghi cũ lưu đường dẫn tuyệt đối mà file không còn →
     * thử lấy phần sau "/sources/" ghép với thư mục gốc hiện tại. Chuỗi hỏng → trả thư mục gốc.
     */
    public Path resolveStored(String stored) {
        if (stored == null || stored.isBlank()) return root;
        try {
            Path p = Paths.get(stored);
            if (!p.isAbsolute()) return root.resolve(p).normalize();
            if (Files.exists(p)) return p;
            // Bản ghi cũ lưu đường dẫn tuyệt đối: thử lấy phần sau "sources/" dưới thư mục gốc hiện tại.
            String s = stored.replace('\\', '/');
            int i = s.lastIndexOf("/sources/");
            return i >= 0 ? root.resolve(s.substring(i + 1)).normalize() : p;
        } catch (Exception e) {
            // Tránh lỗi ném InvalidPathException khi chuỗi chứa ký tự bất hợp pháp trên Windows (ví dụ: '?')
            return root;
        }
    }

    /**
     * Xóa file theo giá trị lưu CSDL; lỗi thì bỏ qua (không bao giờ xóa thư mục gốc).
     */
    public void deleteStoredSafe(String stored) {
        if (stored == null || stored.isBlank()) return;
        try {
            Path p = resolveStored(stored);
            if (p != null && !p.equals(root) && Files.exists(p)) {
                Files.deleteIfExists(p);
            }
        } catch (Exception ignored) {}
    }

    /**
     * Đường dẫn file media của nguồn đề, có kiểm không thoát ra ngoài thư mục media.
     */
    public Path resolveMedia(Long sourceId, String filename) throws IOException {
        Path dir = sourceDir(sourceId).resolve("media");
        Path p = dir.resolve(filename).normalize();
        if (!p.startsWith(dir)) throw new IOException("Đường dẫn không hợp lệ");
        return p;
    }

    /**
     * Như resolveMedia nhưng không tạo thư mục và không ném lỗi (dùng khi chỉ cần kiểm file có tồn tại).
     */
    public Path resolveMediaUnchecked(Long sourceId, String filename) {
        try {
            Path dir = root.resolve("sources").resolve(String.valueOf(sourceId)).resolve("media");
            return dir.resolve(filename != null ? filename : "").normalize();
        } catch (Exception e) {
            return root;
        }
    }

    /**
     * Xóa mọi file trong thư mục media của nguồn đề (giữ lại thư mục).
     */
    public void deleteMediaFolder(Long sourceId) {
        Path dir = root.resolve("sources").resolve(String.valueOf(sourceId)).resolve("media");
        if (!Files.exists(dir)) return;
        try (var walk = Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(f -> {
                if (!f.equals(dir)) {
                    try { Files.deleteIfExists(f); } catch (Exception ignored) {}
                }
            });
        } catch (Exception ignored) {}
    }

    /**
     * Xóa cả thư mục của nguồn đề (khi xóa nguồn đề nháp). File đang bị khóa trên Windows thì bỏ qua.
     */
    public void deleteSourceDir(Long sourceId) {
        Path dir = root.resolve("sources").resolve(String.valueOf(sourceId));
        if (!Files.exists(dir)) return;
        try (var walk = Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(f -> {
                try {
                    Files.deleteIfExists(f);
                } catch (IOException ignored) {
                    // file đang bị khoá (Windows): bỏ qua, không ảnh hưởng dữ liệu
                }
            });
        } catch (IOException ignored) {
            // thư mục đã bị xoá giữa chừng
        }
    }

    /**
     * Chỉ giữ tên file, bỏ phần thư mục (file nằm trong zip có dạng "nghe/cau1.mp3"); thay ký tự cấm ?*:"<>| bằng "_".
     */
    public static String baseName(String name) {
        if (name == null) return null;
        String n = name.replace('\\', '/');
        int i = n.lastIndexOf('/');
        String base = (i >= 0 ? n.substring(i + 1) : n).trim();
        return base.replaceAll("[?*:\"<>|]", "_").trim();
    }

    /**
     * Đuôi file viết thường, ví dụ "MP3" → "mp3"; không có đuôi → "".
     */
    public static String extension(String name) {
        int i = name == null ? -1 : name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * File nghe: chỉ nhận .mp3.
     */
    public static boolean isAudio(String name) {
        return extension(name).equals("mp3");
    }

    /**
     * File ảnh: .png, .jpg, .jpeg, .webp, .gif.
     */
    public static boolean isImage(String name) {
        return switch (extension(name)) {
            case "png", "jpg", "jpeg", "webp", "gif" -> true;
            default -> false;
        };
    }
}
