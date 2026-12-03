package com.hottopik.service.exam;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * ===================================================================================
 * ROADMAP SKETCH – CÔNG THỨC DỰNG LỊCH HỌC THEO NGÀY (UC-07, sơ đồ 3.3.3)
 * ===================================================================================
 * Lớp "máy tính" thuần: nhận danh sách dạng câu + số ngày, trả về lịch từng ngày.
 * KHÔNG đọc/ghi CSDL. Mỗi lần học viên mở trang lộ trình, lịch được dựng lại từ đầu bằng lớp này
 * (trong CSDL chỉ lưu tham số + danh sách ô đã học).
 *
 * CÔNG THỨC (ví dụ D = 90 ngày, mốc ôn +2, +7, +14):
 *  1. 5 ngày cuối để thi thử: MINI, MINI, MINI, MINI, FULL → ngày học là 1..D−5 (= 1..85).
 *  2. Mỗi dạng câu học 4 lần: lần đầu (NEW) ở ngày t, ôn (REVIEW) ở t+2, t+7, t+14.
 *  3. Bài mới chỉ đặt ở ngày t ≤ D − 5 − 14 (= 71) để lần ôn cuối vẫn trước 5 ngày thi.
 *  4. Ngày mở bài mới phải KHÔNG trùng mốc ôn của bài mới trước đó → trong mỗi khối 21 ngày
 *     chỉ còn 7 ngày được mở: vị trí 1, 2, 5, 6, 10, 11, 14 (xem legalNewDays()).
 *  5. Chia đều dạng câu vào các ngày được mở: phần nguyên cho mọi ngày, phần dư thêm 1 bài
 *     vào những ngày cuối (xem lessonCounts()). Ít dạng hơn ngày thì mỗi ngày 1 bài, ngày sau để trống.
 *  6. Thứ tự dạng: xen kẽ Nghe – Đọc (xem interleave()).
 *  7. Chia 3 chặng theo tỉ lệ %: Làm quen – Tăng tốc – Nước rút (xem phases()).
 * Ngày không có bài mới và không có bài ôn để trống – học viên tự ôn hoặc tự kiểm tra.
 * Không đủ chỗ → báo lỗi kèm số ngày tối thiểu cần (search()).
 */
public final class RoadmapSketch {

    public static final int TEST_DAYS = 5;  // 5 ngày cuối dành cho thi thử

    private static final String[] TEST_KINDS = {"MINI", "MINI", "MINI", "MINI", "FULL"};  // loại bài của 5 ngày cuối: 4 Mini test + 1 Full test
    private static final String[] TEST_NAMES = {
            "Mini test Đọc", "Mini test Nghe", "Mini test Đọc", "Mini test Nghe", "Full test"
    };
    private static final String[] PHASE_NAMES = {"Làm quen", "Tăng tốc", "Nước rút"};  // tên 3 chặng của lộ trình

    /**
     * Một dạng câu đưa vào lịch: mã, tên, kỹ năng.
     * Kỹ năng được chuẩn hóa: chứa "LIS" hoặc "NGHE" → LISTENING; còn lại → READING.
     */
    public record TypeRef(String code, String name, String skill) {
        public TypeRef(String code, String name) {
            this(code, name, null);
        }

        public TypeRef {
            String raw = skill == null ? "" : skill.toUpperCase(Locale.ROOT);
            if (raw.contains("LIS") || "NGHE".equals(raw)) skill = "LISTENING";
            else if (raw.isBlank() && code != null && code.toUpperCase(Locale.ROOT).contains("LIS")) skill = "LISTENING";
            else skill = "READING";
        }
    }

    /**
     * Một ô bài trong ngày.
     *  kind: NEW (học mới) / REVIEW (ôn) / MINI / FULL (thi thử);
     *  repetition: lần học thứ mấy (1 = học mới, 2..4 = lần ôn) hoặc số thứ tự Mini test.
     */
    public record Slot(String kind, String code, String name, int repetition) {
    }

    /**
     * Lịch của một ngày: ngày thứ mấy (1..D), tuần thứ mấy, thuộc chặng nào, danh sách ô bài.
     */
    public record DayPlan(int day, int week, String phase, List<Slot> slots) {
    }

    /**
     * Một chặng (Làm quen / Tăng tốc / Nước rút) từ ngày fromDay đến toDay.
     */
    public record Phase(String name, int fromDay, int toDay) {
        public int days() {
            return toDay - fromDay + 1;
        }
    }

    /**
     * Kết quả dựng lịch: các chặng, lịch từng ngày, số ô học mới, số ô ôn,
     * số Mini test (4), số Full test (1), số bài ở ngày học mới thường (baseQuota) và số ngày "nặng" (+1 bài).
     */
    public record Result(List<Phase> phases, List<DayPlan> days, int newCount, int reviewCount,
                         int weeklyCount, List<String> unplaced, int miniCount, int fullCount,
                         int baseQuota, int heavyNewDays) {
    }

    private RoadmapSketch() {
    }

    /**
     * Dựng lịch theo số ngày (bản không có tham số baseQuota) – gọi sang hàm build() đầy đủ bên dưới.
     */
    public static Result build(List<TypeRef> types, int totalDays, int[] reviewGaps,
                               int sessionsPerType, int[] phaseSplit) {
        return build(types, totalDays, 0, reviewGaps, sessionsPerType, phaseSplit);
    }

    /**
     * HÀM CHÍNH – dựng lịch.
     *  1. prepare(): kiểm tham số (31..200 ngày, 1..4 lần học/dạng, mốc ôn dương, đủ 3 tỉ lệ chặng),
     *     cắt mốc ôn theo số lần học, xếp dạng xen kẽ Nghe – Đọc.
     *  2. placedOrExplain(): xếp bài vào lịch; không xếp được thì báo lỗi kèm số ngày tối thiểu.
     * @param types           dạng câu của lộ trình
     * @param totalDays       số ngày D (31..200)
     * @param baseQuota       giữ cho lời gọi cũ, công thức KHÔNG dùng
     * @param reviewGaps      mốc ôn, ví dụ {2, 7, 14}
     * @param sessionsPerType số lần học mỗi dạng (1..4); 4 = học mới + 3 lần ôn
     * @param phaseSplit      tỉ lệ % 3 chặng, ví dụ {30, 40, 30}
     */
    public static Result build(List<TypeRef> types, int totalDays, int baseQuota, int[] reviewGaps,
                               int sessionsPerType, int[] phaseSplit) {
        Prepared prepared = prepare(types, totalDays, baseQuota, reviewGaps, sessionsPerType, phaseSplit);
        return placedOrExplain(prepared, sessionsPerType);
    }

    /**
     * Thử xếp lịch. Thành công → trả Result.
     * Thất bại → tìm số ngày nhỏ nhất (31..200) xếp được để báo "Cần ít nhất N ngày";
     * kéo tới 200 ngày vẫn không đủ → báo không thể xếp.
     */
    private static Result placedOrExplain(Prepared prepared, int sessionsPerType) {
        Result result = place(prepared);
        if (result != null) return result;
        int least = search(prepared.ordered, prepared.gaps, sessionsPerType, prepared.phaseSplit);
        if (least < 0) {
            throw new ExamDomainException("Kéo đến 200 ngày vẫn chưa đủ chỗ cho " + sessionsPerType
                    + " lần học mỗi dạng.");
        }
        throw new ExamDomainException("Với " + prepared.totalDays
                + " ngày, mốc ôn chưa kịp trước năm ngày thi. Cần ít nhất " + least + " ngày.");
    }

    /**
     * Số ngày ít nhất để mọi dạng đều có ngày học mới trước hạn ôn – dùng để Content Manager / học viên biết giới hạn dưới.
     */
    public static int minimumDays(List<TypeRef> types, int[] reviewGaps, int sessionsPerType, int[] phaseSplit) {
        Prepared sample = prepare(types, 31, 0, reviewGaps, sessionsPerType, phaseSplit);
        int least = search(sample.ordered, sample.gaps, sessionsPerType, phaseSplit);
        if (least < 0) {
            throw new ExamDomainException("Kéo đến 200 ngày vẫn chưa đủ chỗ cho " + sessionsPerType
                    + " lần học mỗi dạng.");
        }
        return least;
    }

    /**
     * Liệt kê dạng câu chưa ổn: dạng chưa có chỗ (unplaced), hoặc có chỗ nhưng chưa đủ số lần học.
     * Ví dụ: ["Nghe 1 mới có 3/4 lần"]. Danh sách rỗng = lịch đầy đủ.
     */
    public static List<String> incomplete(Result result, int sessions) {
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        java.util.Map<String, String> names = new java.util.LinkedHashMap<>();
        for (DayPlan day : result.days()) {
            for (Slot slot : day.slots()) {
                if (slot.code() == null) continue;
                counts.merge(slot.code(), 1, Integer::sum);
                names.putIfAbsent(slot.code(), slot.name());
            }
        }
        List<String> missing = new ArrayList<>();
        for (String name : result.unplaced()) {
            missing.add(name + " chưa có chỗ");
        }
        for (java.util.Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getValue() < sessions) {
                missing.add(names.get(entry.getKey()) + " mới có " + entry.getValue() + "/" + sessions + " lần");
            }
        }
        return missing;
    }

    /**
     * Chia D ngày thành 3 chặng theo tỉ lệ %.
     * Chặng 1, 2 = D × tỉ lệ / 100 (ít nhất 1 ngày); chặng 3 nhận phần còn lại (ít nhất 1 ngày).
     * Ví dụ D = 90, split = {30, 40, 30}: Làm quen 1–27, Tăng tốc 28–63, Nước rút 64–90.
     */
    static List<Phase> phases(int totalDays, int[] split) {
        int[] lens = new int[3];
        int assigned = 0;
        for (int i = 0; i < 3; i++) {
            lens[i] = i == 2 ? totalDays - assigned : Math.max(1, totalDays * split[i] / 100);
            assigned += lens[i];
        }
        if (lens[2] < 1) {
            int gap = 1 - lens[2];
            lens[0] -= gap;
            lens[2] = 1;
        } else if (assigned != totalDays) {
            lens[2] += totalDays - assigned;
        }
        List<Phase> phases = new ArrayList<>();
        int day = 1;
        for (int i = 0; i < 3; i++) {
            int to = day + lens[i] - 1;
            phases.add(new Phase(PHASE_NAMES[i], day, to));
            day = to + 1;
        }
        return phases;
    }

    /**
     * XẾP BÀI VÀO LỊCH (lõi công thức).
     *  1. studyDays = D − 5; horizon = mốc ôn xa nhất (14).
     *  2. legal = các ngày được mở bài mới trong 1..(studyDays − horizon).
     *  3. lessons = số bài mới cho từng ngày được mở (lessonCounts).
     *  4. Với mỗi bài mới ở ngày t: thêm ô NEW ở t và ô REVIEW ở t + mỗi mốc ôn.
     *  5. Thêm 5 ngày thi thử ở cuối, đếm số ô NEW / REVIEW, gắn tuần và chặng cho từng ngày.
     * @return null nếu không xếp hết dạng (để hàm gọi báo lỗi)
     */
    private static Result place(Prepared prepared) {
        int studyDays = prepared.totalDays - TEST_DAYS;
        List<List<Slot>> grid = new ArrayList<>();
        for (int day = 0; day <= studyDays; day++) grid.add(new ArrayList<>());
        int horizon = horizon(prepared.gaps);
        List<Integer> legal = legalNewDays(studyDays - horizon, prepared.gaps);
        if (legal.isEmpty() && !prepared.ordered.isEmpty()) return null;
        // Chia dạng câu vào các ngày được mở: phần nguyên mọi ngày, phần dư +1 bài ở các ngày cuối
        int[] lessons = lessonCounts(prepared.ordered.size(), legal.size());
        int cursor = 0;
        for (int index = 0; index < legal.size(); index++) {
            int day = legal.get(index);
            for (int placed = 0; placed < lessons[index]; placed++) {
                TypeRef type = prepared.ordered.get(cursor++);
                grid.get(day).add(new Slot("NEW", type.code(), type.name(), 1));
                // Đặt các lần ôn: ngày t + 2, t + 7, t + 14 (repetition 2, 3, 4)
                for (int review = 0; review < prepared.gaps.length; review++) {
                    int at = day + prepared.gaps[review];
                    grid.get(at).add(new Slot("REVIEW", type.code(), type.name(), review + 2));
                }
            }
        }
        if (cursor != prepared.ordered.size()) return null;

        int baseQuota = lessons.length == 0 || prepared.ordered.isEmpty() ? 1 : lessons[0];
        int heavy = 0;
        for (int count : lessons) {
            if (count == baseQuota + 1) heavy++;
        }

        List<Phase> phases = phases(prepared.totalDays, prepared.phaseSplit);
        List<DayPlan> days = new ArrayList<>();
        int news = 0;
        int reviews = 0;
        for (int day = 1; day <= studyDays; day++) {
            List<Slot> slots = grid.get(day);
            for (Slot slot : slots) {
                if ("NEW".equals(slot.kind())) news++;
                else if ("REVIEW".equals(slot.kind())) reviews++;
            }
            days.add(new DayPlan(day, weekOf(day), phaseOf(phases, day), List.copyOf(slots)));
        }
        // 5 ngày cuối: Mini test Đọc, Mini test Nghe, Mini test Đọc, Mini test Nghe, Full test
        for (int i = 0; i < TEST_DAYS; i++) {
            int day = studyDays + 1 + i;
            Slot slot = new Slot(TEST_KINDS[i], null, TEST_NAMES[i], TEST_KINDS[i].equals("FULL") ? 1 : i + 1);
            days.add(new DayPlan(day, weekOf(day), phaseOf(phases, day), List.of(slot)));
        }
        return new Result(phases, days, news, reviews, 0, List.of(), TEST_DAYS - 1, 1, baseQuota, heavy);
    }

    /**
     * Các ngày được mở bài mới: đi từ ngày 1; chọn một ngày thì CHẶN các ngày trùng mốc ôn của nó
     * (ngày + 2, + 7, + 14) để bài mới không rơi vào ngày đã có bài ôn của chính nó; dừng ở lastLegal.
     * Với mốc {2, 7, 14} mỗi khối 21 ngày còn 7 ngày: 1, 2, 5, 6, 10, 11, 14 (rồi 22, 23, 26…).
     */
    static List<Integer> legalNewDays(int lastLegal, int[] gaps) {
        List<Integer> days = new ArrayList<>();
        if (lastLegal < 1) return days;
        boolean[] blocked = new boolean[lastLegal + 1];
        for (int day = 1; day <= lastLegal; day++) {
            if (blocked[day]) continue;
            days.add(day);
            for (int gap : gaps) {
                int at = day + gap;
                if (at >= 1 && at <= lastLegal) blocked[at] = true;
            }
        }
        return days;
    }

    /**
     * Số bài mới cho từng ngày được mở.
     *  - Ít dạng hơn ngày: mỗi ngày đầu 1 bài, các ngày sau 0 bài.
     *  - Nhiều dạng hơn ngày: base = types / days cho mọi ngày, phần dư (types % days) +1 bài ở các ngày CUỐI.
     * Ví dụ 23 dạng, 21 ngày được mở → 19 ngày 1 bài, 2 ngày cuối 2 bài.
     */
    static int[] lessonCounts(int types, int days) {
        int[] counts = new int[days];
        if (types <= 0 || days <= 0) return counts;
        if (types <= days) {
            for (int i = 0; i < types; i++) counts[i] = 1;
            return counts;
        }
        int base = types / days;
        int extra = types % days;
        for (int i = 0; i < days; i++) counts[i] = i >= days - extra ? base + 1 : base;
        return counts;
    }

    /**
     * Thử lần lượt 31, 32, …, 200 ngày; trả số ngày nhỏ nhất xếp được lịch, không có thì −1.
     */
    private static int search(List<TypeRef> ordered, int[] gaps, int sessionsPerType, int[] phaseSplit) {
        for (int days = 31; days <= 200; days++) {
            Prepared prepared = new Prepared(ordered, days, gaps, phaseSplit);
            if (place(prepared) != null) return days;
        }
        return -1;
    }

    /**
     * Kiểm tham số đầu vào rồi chuẩn bị dữ liệu cho place():
     *  - D trong 31..200; 1..4 lần học mỗi dạng; mốc ôn phải dương; phải đủ 3 tỉ lệ chặng.
     *  - Số mốc ôn dùng = số lần học − 1 (học 4 lần → dùng cả 3 mốc 2, 7, 14).
     *  - Dạng câu được xếp xen kẽ Nghe – Đọc bằng interleave().
     */
    private static Prepared prepare(List<TypeRef> types, int totalDays, int baseQuota, int[] reviewGaps,
                                    int sessionsPerType, int[] phaseSplit) {
        if (totalDays < 31 || totalDays > 200) {
            throw new ExamDomainException("Lịch mẫu từ 31 đến 200 ngày.");
        }
        if (baseQuota < 0) {
            throw new ExamDomainException("Sàn mỗi ngày không được âm.");
        }
        if (sessionsPerType < 1 || sessionsPerType > 4) {
            throw new ExamDomainException("Mỗi dạng học từ 1 đến 4 lần.");
        }
        if (reviewGaps == null) {
            throw new ExamDomainException("Cần mốc ôn.");
        }
        for (int gap : reviewGaps) {
            if (gap < 1) throw new ExamDomainException("Mốc ôn phải là số ngày dương.");
        }
        if (phaseSplit == null || phaseSplit.length != 3) {
            throw new ExamDomainException("Cần đủ tỉ lệ ba chặng.");
        }
        int reviewUses = Math.min(Math.max(sessionsPerType - 1, 0), reviewGaps.length);
        int[] gaps = Arrays.copyOf(reviewGaps, reviewUses);
        List<TypeRef> ordered = interleave(types == null ? List.of() : types);
        return new Prepared(ordered, totalDays, gaps, phaseSplit);
    }

    /**
     * Xếp dạng câu xen kẽ: Nghe 1, Đọc 1, Nghe 2, Đọc 2, …
     * Kỹ năng nào hết trước thì kỹ năng còn lại xếp tiếp. Giúp mỗi ngày không dồn toàn một kỹ năng.
     */
    static List<TypeRef> interleave(List<TypeRef> types) {
        List<TypeRef> listening = new ArrayList<>();
        List<TypeRef> reading = new ArrayList<>();
        for (TypeRef type : types) {
            if ("LISTENING".equals(type.skill())) listening.add(type);
            else reading.add(type);
        }
        List<TypeRef> ordered = new ArrayList<>();
        int count = Math.max(listening.size(), reading.size());
        for (int i = 0; i < count; i++) {
            if (i < listening.size()) ordered.add(listening.get(i));
            if (i < reading.size()) ordered.add(reading.get(i));
        }
        return ordered;
    }

    /**
     * Mốc ôn xa nhất (ví dụ 14) – bài mới phải đặt trước D − 5 − horizon.
     */
    private static int horizon(int[] gaps) {
        int horizon = 0;
        for (int gap : gaps) horizon = Math.max(horizon, gap);
        return horizon;
    }

    /**
     * Ngày → tuần: ngày 1–7 là tuần 1, 8–14 là tuần 2, …
     */
    private static int weekOf(int day) {
        return (day - 1) / 7 + 1;
    }

    /**
     * Ngày thuộc chặng nào; ngoài mọi chặng thì coi là chặng cuối.
     */
    private static String phaseOf(List<Phase> phases, int day) {
        for (Phase phase : phases) {
            if (day >= phase.fromDay() && day <= phase.toDay()) return phase.name();
        }
        return phases.get(phases.size() - 1).name();
    }

    /**
     * Dữ liệu đã chuẩn hóa để place() dùng: dạng đã xếp thứ tự, số ngày, mốc ôn đã cắt, tỉ lệ chặng.
     */
    private record Prepared(List<TypeRef> ordered, int totalDays, int[] gaps, int[] phaseSplit) {
    }
}
