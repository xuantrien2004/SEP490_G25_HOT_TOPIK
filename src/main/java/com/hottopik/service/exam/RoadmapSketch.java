package com.hottopik.service.exam; // Gói service/exam

import java.util.ArrayList; // Danh sách động
import java.util.Arrays; // Tiện ích mảng
import java.util.List; // List
import java.util.Locale; // Locale

// Lớp RoadmapSketch: công thức chung để sinh lịch học (dùng bởi LearnerRoadmapService, ProgramRoadmapService, ProgramVersionSeeder).
// Số ngày đã chọn là D. Năm ngày cuối là mini test và full test, nên cửa sổ học là W = D − 5.
// Bài mới chỉ mở ở các ngày không trùng mốc ôn của một bài mới đã chọn. Với mốc +2, +7, +14
// thì mỗi khối 21 ngày có bảy ngày: vị trí 1, 2, 5, 6, 10, 11 và 14. Ngày đó còn phải
// nhỏ hơn hoặc bằng D − 5 − mốc ôn xa nhất, để lần ôn cuối cùng nằm trước năm ngày thi.
// Hệ số là số dạng chia số ngày được mở. Phần nguyên là số bài ở các ngày học mới đầu.
// Phần dư thêm một bài vào từng ngày học mới cuối. Hết dạng thì những ngày được phép còn lại để trống.
// Ngày không có bài mới và không có bài ôn để trống, người học tự ôn hoặc tự kiểm tra.
// Không dời mốc ôn, không giữ ô ôn tuần, không rải mini test vào ngày trống.
public final class RoadmapSketch { // Lớp tiện ích tĩnh

    public static final int TEST_DAYS = 5; // 5 ngày thi cuối

    private static final String[] TEST_KINDS = {"MINI", "MINI", "MINI", "MINI", "FULL"}; // Loại bài của 5 ngày thi
    private static final String[] TEST_NAMES = { // Tên bài của 5 ngày thi
            "Mini test Đọc", "Mini test Nghe", "Mini test Đọc", "Mini test Nghe", "Full test" // tiếp chuỗi của dòng trên
    };
    private static final String[] PHASE_NAMES = {"Làm quen", "Tăng tốc", "Nước rút"}; // Tên 3 chặng

    public record TypeRef(String code, String name, String skill) { // Record TypeRef: 1 dạng câu trong lịch (mã, tên, kỹ năng)
        // Constructor không có kỹ năng
        public TypeRef(String code, String name) {
            this(code, name, null); // Gọi constructor chính với skill = null
        }

        // Constructor rút gọn: chuẩn hóa kỹ năng về LISTENING/READING
        public TypeRef {
            String raw = skill == null ? "" : skill.toUpperCase(Locale.ROOT); // Kỹ năng viết hoa
            if (raw.contains("LIS") || "NGHE".equals(raw)) skill = "LISTENING"; // Có "LIS" hoặc "NGHE" -> Nghe
            else if (raw.isBlank() && code != null && code.toUpperCase(Locale.ROOT).contains("LIS")) skill = "LISTENING"; // Không có kỹ năng mà mã chứa "LIS" -> Nghe
            else skill = "READING"; // Còn lại -> Đọc
        }
    }

    public record Slot(String kind, String code, String name, int repetition) { // Record Slot: 1 ô bài trong ngày (NEW / REVIEW / MINI / FULL, mã dạng, tên, lần thứ mấy)
    }

    public record DayPlan(int day, int week, String phase, List<Slot> slots) { // Record DayPlan: kế hoạch 1 ngày (ngày, tuần, chặng, các ô)
    }

    public record Phase(String name, int fromDay, int toDay) { // Record Phase: 1 chặng (tên, từ ngày, đến ngày)
        // Số ngày của chặng
        public int days() {
            return toDay - fromDay + 1; // đến - từ + 1
        }
    }

    public record Result(List<Phase> phases, List<DayPlan> days, int newCount, int reviewCount, // Record Result: kết quả lịch (chặng, ngày, số bài mới, số bài ôn, dạng chưa xếp, số mini/full, số bài mỗi ngày cơ bản, số ngày thêm 1 bài)
                         List<String> unplaced, int miniCount, int fullCount,
                         int baseQuota, int heavyNewDays) { // baseQuota = base hạn mức; heavyNewDays = heavy mới Days
    }

    // [Luồng] Constructor private: RoadmapSketch là lớp tiện ích chỉ có hàm static (gọi thẳng RoadmapSketch.tênHàm(...)), không tạo đối tượng
    private RoadmapSketch() { // Không cho tạo đối tượng
    }

    // ===== SINH LỊCH ===== Lịch theo số ngày. Số bài mỗi ngày học mới do số dạng và các ngày được mở quyết định.
    // [Luồng] Gọi từ: ProgramRoadmapService.preview() dòng 110, ProgramVersionSeeder.migrateLegacyItems() dòng 120, 125
    public static Result build(List<TypeRef> types, int totalDays, int[] reviewGaps,
                               int sessionsPerType, int[] phaseSplit) { // Gọi bản đầy đủ với baseQuota = 0
        return build(types, totalDays, 0, reviewGaps, sessionsPerType, phaseSplit); // trả build(types, totalDays, 0, reviewGaps, sessionsPe… → RoadmapSketch.build() dòng 73
    }

    // Bản đầy đủ: tham số baseQuota giữ cho lời gọi cũ. Công thức không dùng sàn này.
    // [Luồng] Gọi từ: RoadmapSketch.build() dòng 68
    public static Result build(List<TypeRef> types, int totalDays, int baseQuota, int[] reviewGaps,
                               int sessionsPerType, int[] phaseSplit) { // Kiểm tra đầu vào và chuẩn bị dữ liệu
        Prepared prepared = prepare(types, totalDays, baseQuota, reviewGaps, sessionsPerType, phaseSplit); // Xếp lịch, không được thì báo số ngày cần → RoadmapSketch.prepare() dòng 249
        return placedOrExplain(prepared, sessionsPerType); // trả placedOrExplain(prepared, sessionsPerType) → RoadmapSketch.placedOrExplain() dòng 81
    }
// Hàm phụ: xếp lịch; không được thì tìm số ngày tối thiểu và ném lỗi giải thích

    // [Luồng] Gọi từ: RoadmapSketch.build() dòng 76
    private static Result placedOrExplain(Prepared prepared, int sessionsPerType) { // Thử xếp
        Result result = place(prepared); // Được -> trả → RoadmapSketch.place() dòng 157
        if (result != null) return result; // Tìm số ngày ít nhất xếp được
        int least = search(prepared.ordered, prepared.gaps, sessionsPerType, prepared.phaseSplit); // Không tìm thấy trong 31..200 → RoadmapSketch.search() dòng 239
        if (least < 0) { // nếu least < 0
            throw new ExamDomainException("Kéo đến 200 ngày vẫn chưa đủ chỗ cho " + sessionsPerType // báo lỗi: Kéo đến 200 ngày vẫn chưa đủ chỗ cho
                    + " lần học mỗi dạng."); // tiếp biểu thức của dòng trên
        } // Báo số ngày cần
        throw new ExamDomainException("Với " + prepared.totalDays // báo lỗi: Với
                + " ngày, mốc ôn chưa kịp trước năm ngày thi. Cần ít nhất " + least + " ngày."); // tiếp biểu thức của dòng trên
    }

    // Số ngày ít nhất mà vẫn còn một ngày học mới trước hạn ôn.
    // [Luồng] Gọi từ: ProgramRoadmapService.minimumDays() dòng 118
    public static int minimumDays(List<TypeRef> types, int[] reviewGaps, int sessionsPerType, int[] phaseSplit) { // Chuẩn bị với 31 ngày
        Prepared sample = prepare(types, 31, 0, reviewGaps, sessionsPerType, phaseSplit); // Tìm số ngày nhỏ nhất → RoadmapSketch.prepare() dòng 249
        int least = search(sample.ordered, sample.gaps, sessionsPerType, phaseSplit); // Không có → RoadmapSketch.search() dòng 239
        if (least < 0) { // nếu least < 0
            throw new ExamDomainException("Kéo đến 200 ngày vẫn chưa đủ chỗ cho " + sessionsPerType // báo lỗi: Kéo đến 200 ngày vẫn chưa đủ chỗ cho
                    + " lần học mỗi dạng."); // tiếp biểu thức của dòng trên
        } // Trả số ngày
        return least; // trả least
    }
// Dạng chưa có chỗ, hoặc đã có bài nhưng chưa đủ số lần học.
    // Dạng chưa có chỗ, hoặc đã có bài nhưng chưa đủ số lần học.
    // [Luồng] Gọi từ: ContentRoadmapController.editor() dòng 162, LearnerRoadmapService.lessonsFor() dòng 212, RoadmapController.showPreview() dòng 405
    public static List<String> incomplete(Result result, int sessions) { // Mã dạng -> số lần xuất hiện
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>(); // Mã dạng -> tên
        java.util.Map<String, String> names = new java.util.LinkedHashMap<>(); // Duyệt ngày
        for (DayPlan day : result.days()) { // Duyệt ô
            for (Slot slot : day.slots()) { // Bỏ ô thi
                if (slot.code() == null) continue; // Đếm
                counts.merge(slot.code(), 1, Integer::sum); // Ghi tên
                names.putIfAbsent(slot.code(), slot.name()); // gọi names.putIfAbsent()
            }
        } // Danh sách thiếu
        List<String> missing = new ArrayList<>(); // Dạng chưa được xếp
        for (String name : result.unplaced()) { // duyệt từng name trong result.unplaced(
            missing.add(name + " chưa có chỗ"); // gọi missing.add()
        } // Dạng chưa đủ số lần
        for (java.util.Map.Entry<String, Integer> entry : counts.entrySet()) { // Thiếu lần
            if (entry.getValue() < sessions) { // nếu entry.getValue() < sessions
                missing.add(names.get(entry.getKey()) + " mới có " + entry.getValue() + "/" + sessions + " lần"); // gọi missing.add()
            }
        } // Trả danh sách
        return missing; // trả missing
    }
// Chia số ngày thành 3 chặng theo tỉ lệ phần trăm

    // [Luồng] Gọi từ: RoadmapSketch.place() dòng 185
    static List<Phase> phases(int totalDays, int[] split) { // Độ dài 3 chặng
        int[] lens = new int[3]; // Tổng đã chia
        int assigned = 0; // Duyệt 3 chặng
        for (int i = 0; i < 3; i++) { // Chặng cuối lấy phần còn lại; 2 chặng đầu theo % (ít nhất 1 ngày)
            lens[i] = i == 2 ? totalDays - assigned : Math.max(1, totalDays * split[i] / 100); // Cộng dồn
            assigned += lens[i]; // cập nhật assigned
        } // Chặng cuối < 1 ngày
        if (lens[2] < 1) { // Thiếu bao nhiêu
            int gap = 1 - lens[2]; // Bớt ở chặng đầu
            lens[0] -= gap; // Chặng cuối 1 ngày
            lens[2] = 1; // cập nhật lens[2]
        } else if (assigned != totalDays) { // Tổng chưa khớp
            lens[2] += totalDays - assigned; // Bù vào chặng cuối
        }
        List<Phase> phases = new ArrayList<>(); // Danh sách chặng
        int day = 1; // Ngày bắt đầu
        for (int i = 0; i < 3; i++) { // Duyệt
            int to = day + lens[i] - 1; // Ngày kết thúc
            phases.add(new Phase(PHASE_NAMES[i], day, to)); // Tạo chặng
            day = to + 1; // Chặng sau bắt đầu
        }
        return phases; // Trả danh sách
    }
// Hàm phụ: xếp bài mới và bài ôn vào lưới ngày; trả null nếu không đủ chỗ

    // [Luồng] Gọi từ: RoadmapSketch.placedOrExplain() dòng 82, RoadmapSketch.search() dòng 242
    private static Result place(Prepared prepared) { // Số ngày học (trừ 5 ngày thi)
        int studyDays = prepared.totalDays - TEST_DAYS; // Lưới: ngày -> các ô
        List<List<Slot>> grid = new ArrayList<>(); // Tạo ô rỗng cho mỗi ngày
        for (int day = 0; day <= studyDays; day++) grid.add(new ArrayList<>()); // Mốc ôn xa nhất
        int horizon = horizon(prepared.gaps); // Ngày được mở bài mới (đảm bảo lần ôn cuối trước ngày thi) → RoadmapSketch.horizon() dòng 295
        List<Integer> legal = legalNewDays(studyDays - horizon, prepared.gaps); // Có dạng mà không có ngày -> null → RoadmapSketch.legalNewDays() dòng 207
        if (legal.isEmpty() && !prepared.ordered.isEmpty()) return null; // Số bài mới mỗi ngày được mở
        int[] lessons = lessonCounts(prepared.ordered.size(), legal.size()); // Con trỏ dạng tiếp theo → RoadmapSketch.lessonCounts() dòng 224
        int cursor = 0; // Duyệt ngày được mở
        for (int index = 0; index < legal.size(); index++) { // Ngày
            int day = legal.get(index); // Đặt số bài của ngày
            for (int placed = 0; placed < lessons[index]; placed++) { // Lấy dạng tiếp theo
                TypeRef type = prepared.ordered.get(cursor++); // Ô bài mới (lần 1)
                grid.get(day).add(new Slot("NEW", type.code(), type.name(), 1)); // Đặt các lần ôn
                for (int review = 0; review < prepared.gaps.length; review++) { // Ngày ôn = ngày học + mốc
                    int at = day + prepared.gaps[review]; // Ô ôn (lần 2, 3, 4)
                    grid.get(at).add(new Slot("REVIEW", type.code(), type.name(), review + 2)); // gọi grid.get()
                }
            }
        } // Chưa xếp hết dạng -> null
        if (cursor != prepared.ordered.size()) return null; // nếu cursor != prepared.ordered.size() -> dừng, trả kết quả
 // Số bài cơ bản mỗi ngày
        int baseQuota = lessons.length == 0 || prepared.ordered.isEmpty() ? 1 : lessons[0]; // Số ngày có thêm 1 bài
        int heavy = 0; // Đếm
        for (int count : lessons) { // duyệt từng count trong lessons
            if (count == baseQuota + 1) heavy++; // nếu count == baseQuota + 1
        } // Chia chặng
 // Danh sách ngày
        List<Phase> phases = phases(prepared.totalDays, prepared.phaseSplit); // Đếm bài mới → RoadmapSketch.phases() dòng 131
        List<DayPlan> days = new ArrayList<>(); // Đếm bài ôn
        int news = 0; // Duyệt ngày học
        int reviews = 0; // Ô của ngày
        for (int day = 1; day <= studyDays; day++) { // Đếm
            List<Slot> slots = grid.get(day); // Bài mới
            for (Slot slot : slots) { // Bài ôn
                if ("NEW".equals(slot.kind())) news++; // nếu "NEW".equals(slot.kind())
                else if ("REVIEW".equals(slot.kind())) reviews++; // Thêm DayPlan
            }
            days.add(new DayPlan(day, weekOf(day), phaseOf(phases, day), List.copyOf(slots))); // 5 ngày thi cuối → RoadmapSketch.weekOf() dòng 303 → RoadmapSketch.phaseOf() dòng 309
        } // Ngày
        for (int i = 0; i < TEST_DAYS; i++) { // Ô mini/full
            int day = studyDays + 1 + i; // Thêm DayPlan
            Slot slot = new Slot(TEST_KINDS[i], null, TEST_NAMES[i], TEST_KINDS[i].equals("FULL") ? 1 : i + 1); // slot = tạo mới Slot
            days.add(new DayPlan(day, weekOf(day), phaseOf(phases, day), List.of(slot))); // Trả kết quả (4 mini + 1 full) → RoadmapSketch.weekOf() dòng 303 → RoadmapSketch.phaseOf() dòng 309
        }
        return new Result(phases, days, news, reviews, List.of(), TEST_DAYS - 1, 1, baseQuota, heavy); // trả new Result(phases, days, news, reviews, List.of()…
    }
// Ngày được mở bài mới: đi từ ngày 1, bỏ ngày trùng mốc ôn của một ngày đã chọn, dừng trước hạn.
    // Ngày được mở bài mới: đi từ ngày 1, bỏ ngày trùng mốc ôn của một ngày đã chọn, dừng trước hạn.
    // [Luồng] Gọi từ: RoadmapSketch.place() dòng 162
    static List<Integer> legalNewDays(int lastLegal, int[] gaps) { // Kết quả
        List<Integer> days = new ArrayList<>(); // Không có ngày
        if (lastLegal < 1) return days; // Ngày bị chặn
        boolean[] blocked = new boolean[lastLegal + 1]; // Duyệt ngày
        for (int day = 1; day <= lastLegal; day++) { // Bị chặn -> bỏ
            if (blocked[day]) continue; // Chọn ngày
            days.add(day); // Chặn các ngày ôn của ngày này
            for (int gap : gaps) { // Ngày ôn
                int at = day + gap; // Đánh dấu chặn
                if (at >= 1 && at <= lastLegal) blocked[at] = true; // nếu at >= 1 và at <= lastLegal
            }
        } // Trả danh sách
        return days; // trả days
    }
// Phần nguyên ở các ngày đầu, phần dư mỗi bài một ngày ở cuối. Hết dạng thì ngày sau để 0.
    // Phần nguyên ở các ngày đầu, phần dư mỗi bài một ngày ở cuối. Hết dạng thì ngày sau để 0.
    // [Luồng] Gọi từ: RoadmapSketch.place() dòng 164
    static int[] lessonCounts(int types, int days) { // Mảng số bài
        int[] counts = new int[days]; // Không có dạng hoặc ngày
        if (types <= 0 || days <= 0) return counts; // Ít dạng hơn ngày
        if (types <= days) { // Mỗi ngày đầu 1 bài
            for (int i = 0; i < types; i++) counts[i] = 1; // vòng lặp theo chỉ số
            return counts; // trả counts
        } // Phần nguyên
        int base = types / days; // Phần dư
        int extra = types % days; // Các ngày cuối thêm 1 bài
        for (int i = 0; i < days; i++) counts[i] = i >= days - extra ? base + 1 : base; // Trả mảng
        return counts; // trả counts
    }
// Hàm phụ: tìm số ngày nhỏ nhất (31..200) xếp được lịch, không có trả -1

    // [Luồng] Gọi từ: RoadmapSketch.placedOrExplain() dòng 84, RoadmapSketch.minimumDays() dòng 97
    private static int search(List<TypeRef> ordered, int[] gaps, int sessionsPerType, int[] phaseSplit) { // Thử từng số ngày
        for (int days = 31; days <= 200; days++) { // Chuẩn bị
            Prepared prepared = new Prepared(ordered, days, gaps, phaseSplit); // Xếp được -> trả
            if (place(prepared) != null) return days; // nếu place(prepared) != null -> dừng, trả kết quả → RoadmapSketch.place() dòng 157
        } // Không có
        return -1; // trả -1
    }
// Hàm phụ: kiểm tra đầu vào và chuẩn bị dữ liệu xếp lịch

    // [Luồng] Gọi từ: RoadmapSketch.build() dòng 75, RoadmapSketch.minimumDays() dòng 96
    private static Prepared prepare(List<TypeRef> types, int totalDays, int baseQuota, int[] reviewGaps,
                                    int sessionsPerType, int[] phaseSplit) { // Ngoài 31..200
        if (totalDays < 31 || totalDays > 200) { // nếu totalDays < 31 hoặc totalDays > 200
            throw new ExamDomainException("Lịch mẫu từ 31 đến 200 ngày."); // báo lỗi: Lịch mẫu từ 31 đến 200 ngày.
        } // Sàn âm
        if (baseQuota < 0) { // nếu baseQuota < 0
            throw new ExamDomainException("Sàn mỗi ngày không được âm."); // báo lỗi: Sàn mỗi ngày không được âm.
        } // Số lần học sai
        if (sessionsPerType < 1 || sessionsPerType > 4) { // nếu sessionsPerType < 1 hoặc sessionsPerType > 4
            throw new ExamDomainException("Mỗi dạng học từ 1 đến 4 lần."); // báo lỗi: Mỗi dạng học từ 1 đến 4 lần.
        } // Thiếu mốc ôn
        if (reviewGaps == null) { // nếu reviewGaps chưa có
            throw new ExamDomainException("Cần mốc ôn."); // báo lỗi: Cần mốc ôn.
        } // Duyệt mốc
        for (int gap : reviewGaps) { // Mốc <= 0
            if (gap < 1) throw new ExamDomainException("Mốc ôn phải là số ngày dương."); // nếu gap < 1 -> báo lỗi
        } // Thiếu tỉ lệ chặng
        if (phaseSplit == null || phaseSplit.length != 3) { // nếu phaseSplit chưa có hoặc phaseSplit.length != 3
            throw new ExamDomainException("Cần đủ tỉ lệ ba chặng."); // báo lỗi: Cần đủ tỉ lệ ba chặng.
        } // Số mốc ôn dùng = số lần học - 1
        int reviewUses = Math.min(Math.max(sessionsPerType - 1, 0), reviewGaps.length); // Lấy đúng số mốc
        int[] gaps = Arrays.copyOf(reviewGaps, reviewUses); // Xen kẽ Nghe/Đọc
        List<TypeRef> ordered = interleave(types == null ? List.of() : types); // Trả dữ liệu đã chuẩn bị → RoadmapSketch.interleave() dòng 277
        return new Prepared(ordered, totalDays, gaps, phaseSplit); // trả new Prepared(ordered, totalDays, gaps, phaseSplit)
    }
// Nghe rồi Đọc theo thứ tự trong từng kỹ năng (xen kẽ). Đọc còn lại xếp tiếp khi Nghe đã hết.
    // Nghe rồi Đọc theo thứ tự trong từng kỹ năng. Đọc còn lại xếp tiếp khi Nghe đã hết.
    // [Luồng] Gọi từ: RoadmapSketch.prepare() dòng 271
    static List<TypeRef> interleave(List<TypeRef> types) { // Danh sách Nghe
        List<TypeRef> listening = new ArrayList<>(); // Danh sách Đọc
        List<TypeRef> reading = new ArrayList<>(); // Phân loại
        for (TypeRef type : types) { // Nghe
            if ("LISTENING".equals(type.skill())) listening.add(type); // Đọc
            else reading.add(type);
        } // Kết quả
        List<TypeRef> ordered = new ArrayList<>(); // Số vòng
        int count = Math.max(listening.size(), reading.size()); // Xen kẽ
        for (int i = 0; i < count; i++) { // Lấy 1 Nghe
            if (i < listening.size()) ordered.add(listening.get(i)); // Lấy 1 Đọc
            if (i < reading.size()) ordered.add(reading.get(i)); // nếu i < reading.size()
        } // Trả danh sách
        return ordered; // trả ordered
    }
// Hàm phụ: mốc ôn xa nhất

    // [Luồng] Gọi từ: RoadmapSketch.place() dòng 161
    private static int horizon(int[] gaps) {
        int horizon = 0; // Lấy max
        for (int gap : gaps) horizon = Math.max(horizon, gap); // duyệt từng gap trong gaps
        return horizon; // trả horizon
    }
// Hàm phụ: số tuần của ngày

    // [Luồng] Gọi từ: RoadmapSketch.place() dòng 195, 200
    private static int weekOf(int day) { // (ngày - 1) / 7 + 1
        return (day - 1) / 7 + 1; // trả (day - 1) / 7 + 1
    }
// Hàm phụ: tên chặng của ngày

    // [Luồng] Gọi từ: RoadmapSketch.place() dòng 195, 200
    private static String phaseOf(List<Phase> phases, int day) { // Duyệt chặng
        for (Phase phase : phases) { // Ngày thuộc chặng
            if (day >= phase.fromDay() && day <= phase.toDay()) return phase.name(); // nếu day >= phase.fromDay() và day <= phase.toDay() -> dừng, trả kết quả
        } // Mặc định chặng cuối
        return phases.get(phases.size() - 1).name(); // trả kết quả của phases.get()
    }
// Record nội bộ: dữ liệu đã chuẩn bị cho việc xếp lịch

    private record Prepared(List<TypeRef> ordered, int totalDays, int[] gaps, int[] phaseSplit) {
    }
}
