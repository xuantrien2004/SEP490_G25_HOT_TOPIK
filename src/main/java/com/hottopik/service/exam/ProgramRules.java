package com.hottopik.service.exam; // Gói service/exam

import java.util.ArrayList; // Danh sách động
import java.util.Arrays; // Tiện ích mảng
import java.util.List; // List
import java.util.stream.Collectors; // Gom stream

// Lớp ProgramRules: quy tắc của một bản lộ trình: mốc ôn, ba chặng, số lần học và số câu mỗi bài.
// Dùng bởi ProgramRoadmapService (Content Manager cấu hình bản lộ trình) và ProgramVersionSeeder.
public final class ProgramRules { // Lớp tiện ích tĩnh

    // [Luồng] Constructor private: ProgramRules là lớp tiện ích chỉ có hàm static (gọi thẳng ProgramRules.tênHàm(...)), không tạo đối tượng
    private ProgramRules() { // Không cho tạo đối tượng
    }

    // ===== KIỂM TRA MỐC ÔN ===== raw VD "2,7,14": 1-3 mốc, mỗi mốc 1-60 ngày, tăng dần
    // [Luồng] Gọi từ: ProgramRoadmapService.preview() dòng 110, ProgramRoadmapService.minimumDays() dòng 118, ProgramRoadmapService.saveSettings() dòng 161, ProgramRoadmapService.activateDirectly() dòng 251, ProgramVersionSeeder.migrateLegacyItems() dòng 118
    public static int[] reviews(String raw) {
        int[] n = parse(raw, 1, 3, "Mốc ôn"); // Hàm phụ parse(): tách chuỗi thành mảng số (1-3 số) → ProgramRules.parse() dòng 71
        for (int i = 0; i < n.length; i++) { // Duyệt từng mốc
            if (n[i] < 1 || n[i] > 60) { // Ngoài 1..60
                throw new ExamDomainException("Mỗi mốc ôn từ 1 đến 60 ngày."); // báo lỗi: Mỗi mốc ôn từ 1 đến 60 ngày.
            }
            if (i > 0 && n[i] <= n[i - 1]) { // Không tăng dần
                throw new ExamDomainException("Các mốc ôn phải tăng dần, ví dụ 2, 7, 14."); // báo lỗi: Các mốc ôn phải tăng dần, ví dụ 2, 7, 14.
            }
        }
        return n; // Trả mảng mốc
    }

    // ===== KIỂM TRA TỈ LỆ 3 CHẶNG ===== raw VD "30,40,30": đúng 3 số, mỗi số 1-90, tổng 100
    // [Luồng] Gọi từ: ProgramRoadmapService.preview() dòng 112, ProgramRoadmapService.minimumDays() dòng 119, ProgramRoadmapService.saveSettings() dòng 162, ProgramRoadmapService.activateDirectly() dòng 252, ProgramVersionSeeder.migrateLegacyItems() dòng 119
    public static int[] phases(String raw) {
        int[] n = parse(raw, 3, 3, "Tỉ lệ ba chặng"); // Tách đúng 3 số → ProgramRules.parse() dòng 71
        int sum = 0; // Tổng
        for (int v : n) { // Duyệt
            if (v < 1 || v > 90) { // Ngoài 1..90
                throw new ExamDomainException("Mỗi chặng chiếm từ 1% đến 90%."); // báo lỗi: Mỗi chặng chiếm từ 1% đến 90%.
            }
            sum += v; // Cộng dồn
        }
        if (sum != 100) { // Tổng khác 100
            throw new ExamDomainException("Ba chặng Làm quen, Tăng tốc và Nước rút phải cộng đủ 100%."); // báo lỗi: Ba chặng Làm quen, Tăng tốc và Nước rút phải cộng…
        }
        return n; // Trả mảng
    }

    // ===== KIỂM TRA SỐ LẦN HỌC VÀ SỐ CÂU =====
    // [Luồng] Gọi từ: ProgramRoadmapService.saveSettings() dòng 163, ProgramRoadmapService.activateDirectly() dòng 250
    public static void checkCounts(int sessions, int questions, int[] reviews) {
        if (sessions < 1 || sessions > 4) { // Số lần học mỗi dạng 1-4
            throw new ExamDomainException("Mỗi dạng học từ 1 đến 4 lần."); // báo lỗi: Mỗi dạng học từ 1 đến 4 lần.
        }
        if (questions < 5 || questions > 30) { // Số câu mỗi bài 5-30
            throw new ExamDomainException("Mỗi bài lấy từ 5 đến 30 câu."); // báo lỗi: Mỗi bài lấy từ 5 đến 30 câu.
        }
        int needed = sessions - 1; // Số mốc ôn cần = số lần học - 1
        if (reviews.length < needed) { // Thiếu mốc ôn
            throw new ExamDomainException("Cần ít nhất " + needed + " mốc ôn cho " + sessions + " lần học mỗi dạng."); // báo lỗi: Cần ít nhất
        }
    }

    // Ghép mảng số thành chuỗi "a,b,c" để lưu DB
    // [Luồng] Gọi từ: ProgramRoadmapService.saveSettings() dòng 165, 166
    public static String join(int[] values) {
        return Arrays.stream(values).mapToObj(Integer::toString).collect(Collectors.joining(",")); // Đổi từng số thành chuỗi rồi nối dấu phẩy
    }

    // Hàm phụ: tách chuỗi số (dạng "1,2,3" hoặc JSON "[1,2,3]"), kiểm tra số lượng min..max; label dùng trong thông báo lỗi
    // [Luồng] Gọi từ: ProgramRules.reviews() dòng 19, ProgramRules.phases() dòng 34
    private static int[] parse(String raw, int min, int max, String label) {
        if (raw == null || raw.isBlank()) { // Trống
            throw new ExamDomainException(label + " chưa có số."); // báo lỗi: chưa có số.
        }
        List<Integer> nums = new ArrayList<>(); // Danh sách số
        String values = raw.trim(); // Chuỗi sạch
        // Existing SQL Server versions store these lists as JSON arrays.
        if (values.startsWith("[") && values.endsWith("]")) { // Dạng JSON mảng
            values = values.substring(1, values.length() - 1); // Bỏ dấu []
        }
        for (String part : values.split("[,;\\s]+")) { // Tách theo dấu phẩy, chấm phẩy hoặc khoảng trắng
            if (part.isBlank()) continue; // Bỏ phần rỗng
            try { // bắt lỗi cho khối lệnh bên dưới
                nums.add(Integer.parseInt(part.trim())); // Đổi sang số
            } catch (NumberFormatException e) { // Không phải số
                throw new ExamDomainException(label + " chỉ gồm các số, cách nhau bởi dấu phẩy."); // báo lỗi: chỉ gồm các số, cách nhau bởi dấu phẩy.
            }
        }
        if (nums.size() < min || nums.size() > max) { // Sai số lượng
            throw new ExamDomainException(label + " cần từ " + min + " đến " + max + " số."); // báo lỗi: cần từ
        }
        return nums.stream().mapToInt(Integer::intValue).toArray(); // Trả mảng int
    }
}
