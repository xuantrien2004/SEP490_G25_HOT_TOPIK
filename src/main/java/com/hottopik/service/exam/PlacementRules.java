package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.Skill; // Enum kỹ năng
import com.hottopik.entity.exam.Track; // Enum TOPIK I/II

import java.util.ArrayList; // Danh sách động
import java.util.LinkedHashMap; // Map giữ thứ tự
import java.util.List; // List
import java.util.Map; // Map

// Lớp PlacementRules: quy tắc đề kiểm tra trình độ: 10 câu Nghe + 10 câu Đọc, mỗi câu 10 điểm.
// Chỉ nhận dạng một câu cho một audio hoặc một đoạn ngắn.
// Ngoài ra chứa các hàm gợi ý cấp/track/mục tiêu cho trang kết quả và trang chọn lộ trình. Dùng bởi PlacementService, PlacementController, LearnerRoadmapService.
public final class PlacementRules { // Lớp tiện ích tĩnh

    public static final int SKILL_QUOTA = 10; // Mỗi kỹ năng 10 câu
    public static final int POINT = 10; // Mỗi câu 10 điểm
    public static final int MAX_POINTS = SKILL_QUOTA * 2 * POINT; // Điểm tối đa = 10 x 2 x 10 = 200
    public static final int MIN_DAYS = 31; // Lộ trình tối thiểu 31 ngày
    public static final int MAX_DAYS = 200; // Lộ trình tối đa 200 ngày

    public enum Paper { // Loại đề kiểm tra
        TOPIK_I(Track.TOPIK_I, "Bài kiểm tra trình độ"), // Đề theo TOPIK I
        TOPIK_II(Track.TOPIK_II, "Bài kiểm tra trình độ"); // Đề theo TOPIK II

        private final Track track; // Track của đề
        private final String title; // Tiêu đề

        // Constructor của enum
        Paper(Track track, String title) {
            this.track = track; // Gán track
            this.title = title; // Gán tiêu đề
        }

        // Getter track
        public Track track() {
            return track; // trả track
        }

        // Getter tiêu đề
        public String title() {
            return title; // trả title
        }

        // Tổng số câu = 20
        public int questions() {
            return SKILL_QUOTA * 2; // trả SKILL_QUOTA * 2
        }

        // Đổi mã chuỗi -> Paper
        public static Paper fromCode(String code) {
            if (code == null) throw new ExamDomainException("Chưa chọn bài kiểm tra."); // Thiếu mã
            try {
                return Paper.valueOf(code.trim().toUpperCase()); // Tra enum theo tên viết hoa
            } catch (IllegalArgumentException e) { // Sai mã
                throw new ExamDomainException("Bài kiểm tra không hợp lệ."); // báo lỗi: Bài kiểm tra không hợp lệ.
            }
        }
    }

    // Học viên chỉ làm một bài (TOPIK I). Câu lấy từ các dạng một câu sơ cấp.
    // [Luồng] Gọi từ: PlacementBankSeeder.run() dòng 81, PlacementController.intro() dòng 127, PlacementService.editor() dòng 101, PlacementService.start() dòng 146
    public static Paper learnerPaper() {
        return Paper.TOPIK_I; // trả Paper.TOPIK_I
    }

    // [Luồng] Constructor private: PlacementRules là lớp tiện ích chỉ có hàm static (gọi thẳng PlacementRules.tênHàm(...)), không tạo đối tượng
    private PlacementRules() { // Không cho tạo đối tượng
    }

    // Dạng được dùng cho kiểm tra trình độ: không phải Viết và không phải dạng nhóm
    // [Luồng] Gọi từ: PlacementRules.allowed() dòng 81, PlacementBankSeeder.run() dòng 78
    public static boolean singleQuestion(QuestionTypeDef type) {
        return type != null && !type.isWriting() && !type.isGrouped(); // Kiểm tra → QuestionTypeDef.isWriting() dòng 46 → QuestionTypeDef.isGrouped() dòng 40
    }

    // Các dạng được phép cho 1 loại đề
    // [Luồng] Gọi từ: PlacementRules.normalize() dòng 149, PlacementService.save() dòng 126, PlacementService.sheet() dòng 325
    public static List<QuestionTypeDef> allowed(Paper paper) {
        return QuestionTypeCatalog.all().stream() // Duyệt mọi dạng → QuestionTypeCatalog.all() dòng 174
                .filter(PlacementRules::singleQuestion) // Chỉ dạng 1 câu → PlacementRules.singleQuestion() dòng 73
                .filter(type -> type.track() == paper.track()) // Đúng track → PlacementRules.Paper.track() dòng 36
                .toList();
    }

    // Cấu trúc demo: 10 Nghe + 10 Đọc, bám các dạng một câu của đề chuẩn (mã dạng -> số câu).
    // [Luồng] Gọi từ: PlacementBankSeeder.run() dòng 82, 86
    public static Map<String, Integer> demo(Paper paper) {
        Map<String, Integer> counts = new LinkedHashMap<>(); // Map giữ thứ tự
        if (paper == Paper.TOPIK_I) { // Đề TOPIK I: 5 dạng Nghe + 5 dạng Đọc, mỗi dạng 2 câu
            counts.put("I-N1", 2); // gọi counts.put()
            counts.put("I-N2", 2); // gọi counts.put()
            counts.put("I-N3", 2); // gọi counts.put()
            counts.put("I-N4", 2); // gọi counts.put()
            counts.put("I-N6", 2); // gọi counts.put()
            counts.put("I-D1", 2); // gọi counts.put()
            counts.put("I-D2", 2); // gọi counts.put()
            counts.put("I-D3", 2); // gọi counts.put()
            counts.put("I-D4", 2); // gọi counts.put()
            counts.put("I-D5", 2); // gọi counts.put()
        } else { // Đề TOPIK II
            counts.put("II-N1", 2); // gọi counts.put()
            counts.put("II-N2", 2); // gọi counts.put()
            counts.put("II-N3", 2); // gọi counts.put()
            counts.put("II-N4", 2); // gọi counts.put()
            counts.put("II-N5", 2); // gọi counts.put()
            counts.put("II-D1", 2); // gọi counts.put()
            counts.put("II-D2", 2); // gọi counts.put()
            counts.put("II-D3", 2); // gọi counts.put()
            counts.put("II-D4", 2); // gọi counts.put()
            counts.put("II-D5", 2); // gọi counts.put()
        }
        return counts; // Trả cấu trúc
    }

    // Kho câu có đủ cho cấu trúc không (mỗi dạng: số câu có sẵn >= số câu cần)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public static boolean covered(Map<String, Integer> plan, Map<String, Integer> available) {
        for (Map.Entry<String, Integer> entry : plan.entrySet()) { // Duyệt từng dạng
            if (available.getOrDefault(entry.getKey(), 0) < entry.getValue()) return false; // Thiếu -> false
        }
        return true; // Đủ
    }

    // Kiểm tra cấu trúc do Content Manager chọn: phải đúng 10 Nghe và 10 Đọc
    // [Luồng] Gọi từ: PlacementService.save() dòng 118, PlacementService.start() dòng 154
    public static void check(Paper paper, Map<String, Integer> counts) {
        Map<String, Integer> chosen = normalize(paper, counts); // Chuẩn hóa và kiểm tra từng dạng → PlacementRules.normalize() dòng 146
        int listening = 0; // Tổng câu Nghe
        int reading = 0; // Tổng câu Đọc
        for (Map.Entry<String, Integer> entry : chosen.entrySet()) { // Duyệt
            QuestionTypeDef type = QuestionTypeCatalog.byCode(entry.getKey()).orElseThrow(); // Định nghĩa dạng → QuestionTypeCatalog.byCode() dòng 180
            if (type.skill() == Skill.LISTENING) listening += entry.getValue(); // Cộng vào Nghe
            else reading += entry.getValue(); // Cộng vào Đọc
        }
        if (listening != SKILL_QUOTA) { // Nghe khác 10
            throw new ExamDomainException("Phần Nghe của " + paper.title() + " phải đủ đúng 10 câu. Đang chọn " + listening + " câu."); // báo lỗi: Phần Nghe của → PlacementRules.Paper.title() dòng 41
        }
        if (reading != SKILL_QUOTA) { // Đọc khác 10
            throw new ExamDomainException("Phần Đọc của " + paper.title() + " phải đủ đúng 10 câu. Đang chọn " + reading + " câu."); // báo lỗi: Phần Đọc của → PlacementRules.Paper.title() dòng 41
        }
    }

    // Chuẩn hóa cấu trúc: chỉ giữ dạng được phép, số câu 0..20, bỏ dạng 0 câu
    // [Luồng] Gọi từ: PlacementRules.check() dòng 128, PlacementService.save() dòng 120
    public static Map<String, Integer> normalize(Paper paper, Map<String, Integer> counts) {
        Map<String, Integer> chosen = new LinkedHashMap<>(); // Kết quả
        if (counts == null) return chosen; // Null -> rỗng
        for (QuestionTypeDef type : allowed(paper)) { // Duyệt dạng được phép → PlacementRules.allowed() dòng 79
            Integer raw = counts.get(type.code()); // Số câu đã chọn
            int count = raw == null ? 0 : raw; // Null -> 0
            if (count < 0 || count > paper.questions()) { // Ngoài khoảng -> lỗi → PlacementRules.Paper.questions() dòng 46
                throw new ExamDomainException("Số câu của dạng " + type.name() + " phải từ 0 đến " + paper.questions() + "."); // báo lỗi: Số câu của dạng → PlacementRules.Paper.questions() dòng 46
            }
            if (count > 0) chosen.put(type.code(), count); // Giữ dạng > 0 câu
        }
        return chosen; // Trả kết quả
    }

    // Số câu đúng -> điểm
    // [Luồng] Gọi từ: PlacementService.submit() dòng 278
    public static int points(int correct) {
        return Math.max(0, correct) * POINT; // Đúng x 10 (không âm)
    }

    // Điểm -> phần trăm
    // [Luồng] Gọi từ: PlacementRules.scoreLine() dòng 306, PlacementService.result() dòng 294
    public static int percent(int scorePoints) {
        return Math.max(0, scorePoints) * 100 / MAX_POINTS; // Điểm x 100 / 200
    }

    // Dưới 80 là 0, từ 80 đến 139 là 1, từ 140 là 2. Điểm chỉ để khuyên.
    // [Luồng] Gọi từ: PlacementRules.advice() dòng 189, PlacementService.result() dòng 289
    public static int suggestedLevel(Paper paper, int scorePoints) {
        if (scorePoints >= 140) return 2; // >= 140 -> mức 2
        if (scorePoints >= 80) return 1; // >= 80 -> mức 1
        return 0; // Còn lại mức 0
    }

    // Mức 0 và 1 gợi ý lộ trình TOPIK I. Mức 2 gợi ý lộ trình TOPIK II.
    // [Luồng] Gọi từ: PlacementRules.advice() dòng 189, PlacementRules.choiceLabel() dòng 231, PlacementRules.choiceOrder() dòng 251, PlacementController.choices() dòng 577
    public static Track suggestedTrack(int level) {
        return level >= 2 ? Track.TOPIK_II : Track.TOPIK_I; // So mức
    }

    // Câu khuyên hiển thị ở trang kết quả
    // [Luồng] Gọi từ: PlacementService.result() dòng 291
    public static String advice(int scorePoints) {
        Track track = suggestedTrack(suggestedLevel(Paper.TOPIK_I, scorePoints)); // Track gợi ý theo điểm → PlacementRules.suggestedTrack() dòng 182 → PlacementRules.suggestedLevel() dòng 174
        return "Hệ thống gợi ý lộ trình " + track.getLabel(); // Ghép câu
    }

    // Tên ngắn để người học phân biệt cấp 1–6 khi chọn mục tiêu.
    // [Luồng] Gọi từ: PlacementRules.levelOption() dòng 210
    public static String levelName(int level) {
        return switch (level) { // Theo cấp
            case 1 -> "Sơ cấp 1"; // trường hợp 1
            case 2 -> "Sơ cấp 2"; // trường hợp 2
            case 3 -> "Trung cấp 1"; // trường hợp 3
            case 4 -> "Trung cấp 2"; // trường hợp 4
            case 5 -> "Cao cấp 1"; // trường hợp 5
            case 6 -> "Cao cấp 2"; // trường hợp 6
            default -> ""; // các trường hợp khác
        };
    }

    // Nhãn lựa chọn cấp, VD "TOPIK 3 · Trung cấp 1"
    // [Luồng] Gọi từ: PlacementRules.levelChoices() dòng 265, PlacementController.fillGoal() dòng 499
    public static String levelOption(int level) {
        String name = levelName(level); // Tên cấp → PlacementRules.levelName() dòng 195
        return name.isEmpty() ? "TOPIK " + level : "TOPIK " + level + " · " + name; // Ghép nhãn
    }

    // Việc người đạt cấp đó làm được, một dòng, để chọn mục tiêu.
    // [Luồng] Gọi từ: PlacementRules.levelChoices() dòng 265, PlacementController.choices() dòng 581
    public static String levelDetail(int level) {
        return switch (level) { // Theo cấp
            case 1 -> "Chào hỏi, mua bán, giới thiệu bản thân"; // trường hợp 1
            case 2 -> "Sinh hoạt hàng ngày: gọi điện, nhờ vả"; // trường hợp 2
            case 3 -> "Đọc đoạn văn quen, dùng dịch vụ công"; // trường hợp 3
            case 4 -> "Tin tức và chủ đề xã hội thông thường"; // trường hợp 4
            case 5 -> "Công việc, nghiên cứu, chủ đề chưa quen"; // trường hợp 5
            case 6 -> "Diễn đạt chính xác, gần như thành thạo"; // trường hợp 6
            default -> ""; // các trường hợp khác
        };
    }

    // Nhãn gợi ý cho từng track trên trang chọn lộ trình
    // [Luồng] Gọi từ: PlacementController.choices() dòng 575
    public static String choiceLabel(Track track, int level) {
        if (track == suggestedTrack(level)) return "Nên chọn"; // Đúng track gợi ý → PlacementRules.suggestedTrack() dòng 182
        if (level >= 2 && track == Track.TOPIK_I) return "Học lại"; // Đã đạt mức 2 mà chọn TOPIK I
        return "Vượt trình độ"; // Còn lại
    }

    // Dropdown của lộ trình: TOPIK I là cấp 1–2, TOPIK II là cấp 3–6.
    // [Luồng] Gọi từ: PlacementRules.levelChoices() dòng 273, PlacementController.goal() dòng 373, PlacementController.build() dòng 419
    public static List<Integer> roadmapTargets(Track track) {
        return track == Track.TOPIK_I ? List.of(1, 2) : List.of(3, 4, 5, 6); // Danh sách cấp theo track
    }

    // Mục tiêu mặc định của track
    // [Luồng] Gọi từ: PlacementController.postedTarget() dòng 560, PlacementController.choices() dòng 579, 581
    public static int defaultTarget(Track track) {
        return track == Track.TOPIK_I ? 2 : 3; // TOPIK I -> 2, TOPIK II -> 3
    }

    // Thứ tự hiển thị 2 track (track gợi ý trước)
    // [Luồng] Gọi từ: PlacementController.choices() dòng 569
    public static List<Track> choiceOrder(int level) {
        Track suggested = suggestedTrack(level); // Track gợi ý → PlacementRules.suggestedTrack() dòng 182
        Track other = suggested == Track.TOPIK_I ? Track.TOPIK_II : Track.TOPIK_I; // Track còn lại
        return List.of(suggested, other); // Trả danh sách
    }

    // Record 1 lựa chọn cấp (cấp, nhãn, mô tả)
    public record LevelChoice(int level, String option, String detail) {
    }

    // Danh sách 6 cấp để chọn
    // [Luồng] Gọi từ: PlacementRules.levelChoices() dòng 273, PlacementController.declare() dòng 338
    public static List<LevelChoice> levelChoices() {
        List<LevelChoice> rows = new ArrayList<>(); // Kết quả
        for (int level = 1; level <= 6; level++) { // Duyệt cấp 1..6
            rows.add(new LevelChoice(level, levelOption(level), levelDetail(level))); // Tạo lựa chọn → PlacementRules.levelOption() dòng 209 → PlacementRules.levelDetail() dòng 216
        }
        return rows; // Trả danh sách
    }

    // Các cấp lựa chọn thuộc 1 track
    // [Luồng] Gọi từ: PlacementController.choices() dòng 585
    public static List<LevelChoice> levelChoices(Track track) {
        return levelChoices().stream().filter(item -> roadmapTargets(track).contains(item.level())).toList(); // Lọc theo roadmapTargets → PlacementRules.levelChoices() dòng 262 → PlacementRules.roadmapTargets() dòng 238
    }

    // Mốc gợi ý số ngày. 1 tháng lấy 31 ngày vì lịch nhận từ 31 đến 200.
    public record DayMark(int days, String label) {
    }

    // Các mốc số ngày gợi ý
    // [Luồng] Gọi từ: PlacementController.fillDates() dòng 526, RoadmapController.fillSpan() dòng 381
    public static List<DayMark> dayMarks() {
        return List.of( // trả List.of(
                new DayMark(31, "1 tháng"), // tạo mới DayMark
                new DayMark(60, "2 tháng"), // tạo mới DayMark
                new DayMark(90, "3 tháng"), // tạo mới DayMark
                new DayMark(180, "6 tháng")); // tạo mới DayMark
    }

    // Số ngày mặc định
    // [Luồng] Gọi từ: PlacementController.fillDates() dòng 512, RoadmapController.createForm() dòng 161, RoadmapController.adjustForm() dòng 328, RoadmapController.fillSpan() dòng 367
    public static int defaultSpan() {
        return 90; // 90 ngày
    }

    // Nhãn cấp hiển thị
    // [Luồng] Gọi từ: PlacementController.fillGoal() dòng 493, PlacementService.result() dòng 295
    public static String levelLabel(int level) {
        return level <= 0 ? "Chưa đạt cấp 1" : "TOPIK " + level; // <= 0 -> chưa đạt cấp 1
    }

    // Dòng tóm tắt điểm
    // [Luồng] Gọi từ: PlacementService.result() dòng 293
    public static String scoreLine(int correct, int total, int scorePoints) {
        return "Bạn đúng " + correct + "/" + total + " câu → " + scorePoints + "/" + MAX_POINTS // Ghép câu
                + " điểm (" + percent(scorePoints) + "%)."; // → PlacementRules.percent() dòng 168
    }

    // Mục tiêu được chọn sau khi đã biết trình hiện tại, trong đúng track.
    // [Luồng] Gọi từ: PlacementController.build() dòng 418
    public static List<Integer> targets(int current, Track track) {
        int low = track == Track.TOPIK_I ? 1 : 3; // Cấp thấp nhất của track
        int high = track == Track.TOPIK_I ? 2 : 6; // Cấp cao nhất của track
        int start = Math.max(low, current <= 0 ? low : current); // Bắt đầu từ cấp hiện tại (không thấp hơn cấp thấp nhất)
        List<Integer> levels = new ArrayList<>(); // Kết quả
        for (int level = start; level <= high; level++) { // Duyệt
            if (level > current || (current >= high && level == high)) levels.add(level); // Lấy cấp cao hơn hiện tại (hoặc cấp cao nhất nếu đã đạt)
        }
        if (levels.isEmpty()) levels.add(high); // Rỗng -> cấp cao nhất
        return levels; // Trả danh sách
    }

    // Track của mục tiêu: 1-2 -> TOPIK I, 3-6 -> TOPIK II
    // [Luồng] Gọi từ: PlacementController.resolveTrack() dòng 607
    public static Track trackForTarget(int target) {
        if (target < 1 || target > 6) throw new ExamDomainException("Mục tiêu phải từ TOPIK 1 đến TOPIK 6."); // Ngoài 1..6 -> lỗi
        return target <= 2 ? Track.TOPIK_I : Track.TOPIK_II; // Chọn track
    }
}
