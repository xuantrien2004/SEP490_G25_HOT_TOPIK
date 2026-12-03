package com.hottopik.service.exam;

import com.hottopik.entity.exam.Skill;
import com.hottopik.entity.exam.Track;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ===================================================================================
 * PLACEMENT RULES – NƠI GIỮ MỌI "CON SỐ LUẬT" CỦA BÀI KIỂM TRA TRÌNH ĐỘ (UC-06, BR-01, BR-02)
 * ===================================================================================
 * Lớp tiện ích (chỉ có hàm static, không tạo đối tượng). Service và Controller đều hỏi lớp này
 * thay vì tự viết số, nên muốn đổi luật chỉ cần sửa ở đây.
 *
 * Luật chính:
 *  - Đề có 10 câu Nghe + 10 câu Đọc (SKILL_QUOTA = 10), mỗi câu đúng 10 điểm (POINT) → tối đa 200.
 *  - Mỗi dạng câu trong khung đề được 0..20 câu.
 *  - Chỉ nhận dạng "một câu" (không phải dạng Viết, không phải dạng nhóm nhiều câu chung 1 audio/đoạn văn).
 *  - Mức gợi ý: điểm ≥ 140 → mức 2; ≥ 80 → mức 1; còn lại → mức 0.
 *  - Mức 0–1 gợi ý lộ trình TOPIK I (mục tiêu cấp 1–2); mức 2 gợi ý TOPIK II (mục tiêu cấp 3–6).
 *  - Số ngày lộ trình: 31..200 ngày (MIN_DAYS, MAX_DAYS).
 */
public final class PlacementRules {

    public static final int SKILL_QUOTA = 10;  // số câu mỗi kỹ năng (Nghe = 10, Đọc = 10)
    public static final int POINT = 10;  // điểm cho mỗi câu đúng
    public static final int MAX_POINTS = SKILL_QUOTA * 2 * POINT;  // điểm tối đa = 10 × 2 × 10 = 200
    public static final int MIN_DAYS = 31;  // lộ trình ngắn nhất 31 ngày
    public static final int MAX_DAYS = 200;  // lộ trình dài nhất 200 ngày

    /**
     * Loại đề kiểm tra. Mỗi đề gắn với một track (TOPIK I / TOPIK II).
     * Hiện học viên chỉ làm đề TOPIK_I (xem learnerPaper()); TOPIK_II giữ lại cho mở rộng.
     */
    public enum Paper {
        TOPIK_I(Track.TOPIK_I, "Bài kiểm tra trình độ"),
        TOPIK_II(Track.TOPIK_II, "Bài kiểm tra trình độ");

        private final Track track;
        private final String title;

        Paper(Track track, String title) {
            this.track = track;
            this.title = title;
        }

        public Track track() {
            return track;
        }

        public String title() {
            return title;
        }

        /**
         * Tổng số câu của đề = 10 × 2 = 20 (cũng là số câu tối đa cho một dạng).
         */
        public int questions() {
            return SKILL_QUOTA * 2;
        }

        /**
         * Đổi chuỗi mã đề gửi từ form ("topik_i", " TOPIK_I ") thành enum Paper.
         * Mã rỗng → "Chưa chọn bài kiểm tra."; mã lạ → "Bài kiểm tra không hợp lệ." (ExamDomainException).
         */
        public static Paper fromCode(String code) {
            if (code == null) throw new ExamDomainException("Chưa chọn bài kiểm tra.");
            try {
                return Paper.valueOf(code.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new ExamDomainException("Bài kiểm tra không hợp lệ.");
            }
        }
    }

    /**
     * Đề dành cho học viên: chỉ có MỘT đề là TOPIK_I (câu lấy từ các dạng một câu sơ cấp).
     */
    public static Paper learnerPaper() {
        return Paper.TOPIK_I;
    }

    private PlacementRules() {
    }

    /**
     * Dạng câu có được dùng trong bài kiểm tra trình độ không:
     * phải là dạng một câu – không phải dạng Viết, không phải dạng nhóm (nhiều câu dùng chung một audio/đoạn văn).
     */
    public static boolean singleQuestion(QuestionTypeDef type) {
        return type != null && !type.isWriting() && !type.isGrouped();
    }

    /**
     * Danh sách dạng câu được phép cho một đề: dạng một câu + cùng track với đề. Thứ tự theo danh mục QuestionTypeCatalog.
     */
    public static List<QuestionTypeDef> allowed(Paper paper) {
        return QuestionTypeCatalog.all().stream()
                .filter(PlacementRules::singleQuestion)
                .filter(type -> type.track() == paper.track())
                .toList();
    }

    /**
     * Khung đề mẫu (dùng khi seed dữ liệu demo): 5 dạng Nghe × 2 câu + 5 dạng Đọc × 2 câu = 10 + 10.
     */
    public static Map<String, Integer> demo(Paper paper) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        if (paper == Paper.TOPIK_I) {
            counts.put("I-N1", 2);
            counts.put("I-N2", 2);
            counts.put("I-N3", 2);
            counts.put("I-N4", 2);
            counts.put("I-N6", 2);
            counts.put("I-D1", 2);
            counts.put("I-D2", 2);
            counts.put("I-D3", 2);
            counts.put("I-D4", 2);
            counts.put("I-D5", 2);
        } else {
            counts.put("II-N1", 2);
            counts.put("II-N2", 2);
            counts.put("II-N3", 2);
            counts.put("II-N4", 2);
            counts.put("II-N5", 2);
            counts.put("II-D1", 2);
            counts.put("II-D2", 2);
            counts.put("II-D3", 2);
            counts.put("II-D4", 2);
            counts.put("II-D5", 2);
        }
        return counts;
    }

    /**
     * Kiểm ngân hàng có đủ câu cho khung đề không: mỗi dạng phải có số câu sẵn có ≥ số câu cần.
     */
    public static boolean covered(Map<String, Integer> plan, Map<String, Integer> available) {
        for (Map.Entry<String, Integer> entry : plan.entrySet()) {
            if (available.getOrDefault(entry.getKey(), 0) < entry.getValue()) return false;
        }
        return true;
    }

    /**
     * [3.2.2 bước 19–20] KIỂM TRA LUẬT KHUNG ĐỀ: tổng Nghe phải = 10, tổng Đọc phải = 10.
     * Trước đó gọi normalize() để chặn số câu âm hoặc > 20 ở từng dạng.
     * Sai luật → ném ExamDomainException với câu báo cụ thể "Đang chọn N câu" để Content Manager sửa.
     */
    public static void check(Paper paper, Map<String, Integer> counts) {
        Map<String, Integer> chosen = normalize(paper, counts);
        int listening = 0;
        int reading = 0;
        for (Map.Entry<String, Integer> entry : chosen.entrySet()) {
            QuestionTypeDef type = QuestionTypeCatalog.byCode(entry.getKey()).orElseThrow();
            if (type.skill() == Skill.LISTENING) listening += entry.getValue();
            else reading += entry.getValue();
        }
        // Sai số câu Nghe hoặc Đọc → báo lỗi, không cho lưu / không cho bắt đầu làm bài
        if (listening != SKILL_QUOTA) {
            throw new ExamDomainException("Phần Nghe của " + paper.title() + " phải đủ đúng 10 câu. Đang chọn " + listening + " câu.");
        }
        if (reading != SKILL_QUOTA) {
            throw new ExamDomainException("Phần Đọc của " + paper.title() + " phải đủ đúng 10 câu. Đang chọn " + reading + " câu.");
        }
    }

    /**
     * Làm sạch dữ liệu form: chỉ giữ dạng câu hợp lệ của đề, bỏ dạng có 0 câu.
     * Mỗi dạng phải trong khoảng 0..20; ô gõ chữ (Controller đổi thành -1) sẽ bị bắt ở đây.
     * @return bảng mã dạng → số câu (> 0), giữ đúng thứ tự danh mục
     */
    public static Map<String, Integer> normalize(Paper paper, Map<String, Integer> counts) {
        Map<String, Integer> chosen = new LinkedHashMap<>();
        if (counts == null) return chosen;
        for (QuestionTypeDef type : allowed(paper)) {
            Integer raw = counts.get(type.code());
            int count = raw == null ? 0 : raw;
            if (count < 0 || count > paper.questions()) {
                throw new ExamDomainException("Số câu của dạng " + type.name() + " phải từ 0 đến " + paper.questions() + ".");
            }
            if (count > 0) chosen.put(type.code(), count);
        }
        return chosen;
    }

    /**
     * Công thức điểm: số câu đúng × 10. Ví dụ đúng 14 câu → 140 điểm.
     */
    public static int points(int correct) {
        return Math.max(0, correct) * POINT;
    }

    /**
     * Phần trăm điểm trên 200. Ví dụ 140 điểm → 140 × 100 / 200 = 70%.
     */
    public static int percent(int scorePoints) {
        return Math.max(0, scorePoints) * 100 / MAX_POINTS;
    }

    /**
     * Quy điểm ra MỨC GỢI Ý (chỉ để khuyên, học viên vẫn tự chọn được lộ trình):
     *  - điểm ≥ 140 → mức 2
     *  - 80 ≤ điểm < 140 → mức 1
     *  - điểm < 80 → mức 0
     */
    public static int suggestedLevel(Paper paper, int scorePoints) {
        if (scorePoints >= 140) return 2;
        if (scorePoints >= 80) return 1;
        return 0;
    }

    /**
     * Mức 0 và 1 gợi ý lộ trình TOPIK I; mức 2 gợi ý lộ trình TOPIK II.
     */
    public static Track suggestedTrack(int level) {
        return level >= 2 ? Track.TOPIK_II : Track.TOPIK_I;
    }

    /**
     * Câu khuyên hiện trên trang kết quả, ví dụ "Hệ thống gợi ý lộ trình TOPIK I".
     */
    public static String advice(int scorePoints) {
        Track track = suggestedTrack(suggestedLevel(Paper.TOPIK_I, scorePoints));
        return "Hệ thống gợi ý lộ trình " + track.getLabel();
    }

    /**
     * Tên ngắn của từng cấp TOPIK (1–2 Sơ cấp, 3–4 Trung cấp, 5–6 Cao cấp) để người học phân biệt khi chọn mục tiêu.
     */
    public static String levelName(int level) {
        return switch (level) {
            case 1 -> "Sơ cấp 1";
            case 2 -> "Sơ cấp 2";
            case 3 -> "Trung cấp 1";
            case 4 -> "Trung cấp 2";
            case 5 -> "Cao cấp 1";
            case 6 -> "Cao cấp 2";
            default -> "";
        };
    }

    /**
     * Nhãn trong ô chọn cấp, ví dụ "TOPIK 3 · Trung cấp 1".
     */
    public static String levelOption(int level) {
        String name = levelName(level);
        return name.isEmpty() ? "TOPIK " + level : "TOPIK " + level + " · " + name;
    }

    /**
     * Một dòng mô tả người đạt cấp đó làm được gì – hiện dưới ô chọn mục tiêu.
     */
    public static String levelDetail(int level) {
        return switch (level) {
            case 1 -> "Chào hỏi, mua bán, giới thiệu bản thân";
            case 2 -> "Sinh hoạt hàng ngày: gọi điện, nhờ vả";
            case 3 -> "Đọc đoạn văn quen, dùng dịch vụ công";
            case 4 -> "Tin tức và chủ đề xã hội thông thường";
            case 5 -> "Công việc, nghiên cứu, chủ đề chưa quen";
            case 6 -> "Diễn đạt chính xác, gần như thành thạo";
            default -> "";
        };
    }

    /**
     * Nhãn trên thẻ lộ trình ở trang kết quả:
     *  - "Nên chọn" nếu đúng lộ trình được gợi ý;
     *  - "Học lại" nếu đã ở mức 2 mà chọn TOPIK I;
     *  - "Vượt trình độ" cho trường hợp còn lại.
     */
    public static String choiceLabel(Track track, int level) {
        if (track == suggestedTrack(level)) return "Nên chọn";
        if (level >= 2 && track == Track.TOPIK_I) return "Học lại";
        return "Vượt trình độ";
    }

    /**
     * Danh sách cấp mục tiêu của từng lộ trình: TOPIK I → {1, 2}; TOPIK II → {3, 4, 5, 6}.
     */
    public static List<Integer> roadmapTargets(Track track) {
        return track == Track.TOPIK_I ? List.of(1, 2) : List.of(3, 4, 5, 6);
    }

    /**
     * Mục tiêu chọn sẵn: TOPIK I → cấp 2, TOPIK II → cấp 3.
     */
    public static int defaultTarget(Track track) {
        return track == Track.TOPIK_I ? 2 : 3;
    }

    /**
     * Thứ tự hai thẻ lộ trình trên trang kết quả: thẻ được gợi ý đứng trước.
     */
    public static List<Track> choiceOrder(int level) {
        Track suggested = suggestedTrack(level);
        Track other = suggested == Track.TOPIK_I ? Track.TOPIK_II : Track.TOPIK_I;
        return List.of(suggested, other);
    }

    /**
     * Một lựa chọn cấp (1..6) kèm nhãn và mô tả – dùng cho ô chọn trên giao diện.
     */
    public record LevelChoice(int level, String option, String detail) {
    }

    /**
     * Toàn bộ 6 cấp TOPIK cho trang tự khai trình độ (3.2.7).
     */
    public static List<LevelChoice> levelChoices() {
        List<LevelChoice> rows = new ArrayList<>();
        for (int level = 1; level <= 6; level++) {
            rows.add(new LevelChoice(level, levelOption(level), levelDetail(level)));
        }
        return rows;
    }

    /**
     * Chỉ các cấp thuộc một lộ trình (lọc theo roadmapTargets).
     */
    public static List<LevelChoice> levelChoices(Track track) {
        return levelChoices().stream().filter(item -> roadmapTargets(track).contains(item.level())).toList();
    }

    /**
     * Mốc thời gian gợi ý trên trang chọn thời gian. 1 tháng lấy 31 ngày vì lịch chỉ nhận 31..200 ngày.
     */
    public record DayMark(int days, String label) {
    }

    /**
     * Các nút chọn nhanh: 1 tháng (31), 2 tháng (60), 3 tháng (90), 6 tháng (180).
     */
    public static List<DayMark> dayMarks() {
        return List.of(
                new DayMark(31, "1 tháng"),
                new DayMark(60, "2 tháng"),
                new DayMark(90, "3 tháng"),
                new DayMark(180, "6 tháng"));
    }

    /**
     * Số ngày chọn sẵn khi mở trang: 90 ngày.
     */
    public static int defaultSpan() {
        return 90;
    }

    /**
     * Nhãn mức: 0 → "Chưa đạt cấp 1", còn lại "TOPIK n".
     */
    public static String levelLabel(int level) {
        return level <= 0 ? "Chưa đạt cấp 1" : "TOPIK " + level;
    }

    /**
     * Dòng điểm trên trang kết quả, ví dụ "Bạn đúng 14/20 câu → 140/200 điểm (70%)."
     */
    public static String scoreLine(int correct, int total, int scorePoints) {
        return "Bạn đúng " + correct + "/" + total + " câu → " + scorePoints + "/" + MAX_POINTS
                + " điểm (" + percent(scorePoints) + "%).";
    }

    /**
     * [3.2.7 – lớp kiểm tra 4] Danh sách cấp mục tiêu hợp lệ khi đã biết trình hiện tại, trong đúng track.
     * Quy tắc: mục tiêu phải CAO HƠN trình hiện tại; nếu đã ở cấp cao nhất của track thì chỉ còn chính cấp đó.
     * Ví dụ: current = 3, TOPIK II → [4, 5, 6]; current = 0, TOPIK I → [1, 2]; current = 6, TOPIK II → [6].
     */
    public static List<Integer> targets(int current, Track track) {
        int low = track == Track.TOPIK_I ? 1 : 3;
        int high = track == Track.TOPIK_I ? 2 : 6;
        int start = Math.max(low, current <= 0 ? low : current);
        List<Integer> levels = new ArrayList<>();
        for (int level = start; level <= high; level++) {
            if (level > current || (current >= high && level == high)) levels.add(level);
        }
        if (levels.isEmpty()) levels.add(high);
        return levels;
    }

    /**
     * [3.2.7 – lớp kiểm tra 2] Suy lộ trình từ cấp mục tiêu: 1–2 → TOPIK I, 3–6 → TOPIK II.
     * Ngoài 1..6 → lỗi "Mục tiêu phải từ TOPIK 1 đến TOPIK 6."
     */
    public static Track trackForTarget(int target) {
        if (target < 1 || target > 6) throw new ExamDomainException("Mục tiêu phải từ TOPIK 1 đến TOPIK 6.");
        return target <= 2 ? Track.TOPIK_I : Track.TOPIK_II;
    }
}
