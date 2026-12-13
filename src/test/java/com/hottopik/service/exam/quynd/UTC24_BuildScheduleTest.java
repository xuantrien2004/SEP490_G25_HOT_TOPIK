package com.hottopik.service.exam.quynd;

import com.hottopik.service.exam.ExamDomainException;
import com.hottopik.service.exam.RoadmapSketch;
import com.hottopik.service.exam.RoadmapSketch.DayPlan;
import com.hottopik.service.exam.RoadmapSketch.Result;
import com.hottopik.service.exam.RoadmapSketch.Slot;
import com.hottopik.service.exam.RoadmapSketch.TypeRef;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * UTC24 – RoadmapSketch.build(List&lt;TypeRef&gt; types, int totalDays, int[] reviewGaps, int sessionsPerType, int[] phaseSplit):
 * lay out the daily schedule (new lessons, reviews at +2/+7/+14, three phases, five final test days). Pure function, no Spring.
 */
@DisplayName("UTC24 – RoadmapSketch.build")
class UTC24_BuildScheduleTest {

    private static final int[] GAPS = {2, 7, 14};
    private static final int[] PHASES = {40, 40, 20};

    private static List<TypeRef> types(int n) {
        List<TypeRef> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            String code = (i % 2 == 1 ? "TPL1-LIS-" : "TPL1-REA-") + String.format("%02d", i);
            list.add(new TypeRef(code, "Dạng " + i));
        }
        return list;
    }

    private static List<String> kinds(Result r, int day) {
        return r.days().get(day - 1).slots().stream().map(Slot::kind).toList();
    }

    @Test @DisplayName("UTCID01 N: 2 types, 31 days → 31 days, each type studied 4 times, no type left out")
    void UTCID01() {
        Result r = RoadmapSketch.build(types(2), 31, GAPS, 4, PHASES);
        assertEquals(31, r.days().size());
        assertEquals(2, r.newCount());
        assertTrue(r.unplaced().isEmpty());
        assertTrue(RoadmapSketch.incomplete(r, 4).isEmpty());
    }

    @Test @DisplayName("UTCID02 N: lesson on day 1 is reviewed on days 3, 8, 15 (+2, +7, +14)")
    void UTCID02() {
        Result r = RoadmapSketch.build(types(2), 31, GAPS, 4, PHASES);
        String first = r.days().get(0).slots().get(0).code();
        for (int day : new int[]{3, 8, 15}) {
            assertTrue(r.days().get(day - 1).slots().stream()
                    .anyMatch(s -> "REVIEW".equals(s.kind()) && first.equals(s.code())), "day " + day);
        }
    }

    @Test @DisplayName("UTCID03 N: last five days are 4 Mini tests then 1 Full test")
    void UTCID03() {
        Result r = RoadmapSketch.build(types(4), 66, GAPS, 4, PHASES);
        assertEquals(List.of("MINI"), kinds(r, 62));
        assertEquals(List.of("MINI"), kinds(r, 65));
        assertEquals(List.of("FULL"), kinds(r, 66));
        assertEquals(4, r.miniCount());
        assertEquals(1, r.fullCount());
    }

    @Test @DisplayName("UTCID04 N: the three phases (warm-up, speed-up, final sprint) cover every day")
    void UTCID04() {
        Result r = RoadmapSketch.build(types(4), 90, GAPS, 4, PHASES);
        assertEquals(List.of("Làm quen", "Tăng tốc", "Nước rút"), r.phases().stream().map(RoadmapSketch.Phase::name).toList());
        assertEquals(90, r.phases().stream().mapToInt(RoadmapSketch.Phase::days).sum());
        assertEquals("Làm quen", r.days().get(0).phase());
    }

    @Test @DisplayName("UTCID05 N: each type appears exactly 4 times (1 new + 3 reviews)")
    void UTCID05() {
        Result r = RoadmapSketch.build(types(6), 90, GAPS, 4, PHASES);
        Map<String, Integer> count = new HashMap<>();
        for (DayPlan d : r.days()) for (Slot s : d.slots()) if (s.code() != null) count.merge(s.code(), 1, Integer::sum);
        assertEquals(6, count.size());
        count.values().forEach(v -> assertEquals(4, v));
    }

    @Test @DisplayName("UTCID06 B: exactly the minimum days from minimumDays → schedule built")
    void UTCID06() {
        List<TypeRef> t = types(17);
        int least = RoadmapSketch.minimumDays(t, GAPS, 4, PHASES);
        Result r = RoadmapSketch.build(t, least, GAPS, 4, PHASES);
        assertEquals(least, r.days().size());
        assertTrue(RoadmapSketch.incomplete(r, 4).isEmpty());
    }

    @Test @DisplayName("UTCID07 B: 200 days (maximum) → schedule built")
    void UTCID07() {
        assertEquals(200, RoadmapSketch.build(types(17), 200, GAPS, 4, PHASES).days().size());
    }

    @Test @DisplayName("UTCID08 A: reviews +2/+7/+30, 31 days → +30 falls into the test days, asks for at least N days")
    void UTCID08() {
        List<TypeRef> t = types(2);
        int[] farGaps = {2, 7, 30};
        int least = RoadmapSketch.minimumDays(t, farGaps, 4, PHASES);
        assertTrue(least > 31, "mốc +30 cần hơn 31 ngày, thực tế " + least);
        ExamDomainException e = assertThrows(ExamDomainException.class,
                () -> RoadmapSketch.build(t, least - 1, farGaps, 4, PHASES));
        assertEquals("Với " + (least - 1) + " ngày, mốc ôn chưa kịp trước năm ngày thi. Cần ít nhất " + least + " ngày.", e.getMessage());
    }

    @Test @DisplayName("UTCID09 N: final sprint phase is at the end, the last test day belongs to it")
    void UTCID09() {
        Result r = RoadmapSketch.build(types(4), 90, GAPS, 4, PHASES);
        assertEquals("Nước rút", r.days().get(89).phase());
        assertEquals("Nước rút", r.phases().get(r.phases().size() - 1).name());
    }

    @Test @DisplayName("UTCID10 B: only 1 type, 31 days → that type is studied 4 times")
    void UTCID10() {
        Result r = RoadmapSketch.build(types(1), 31, GAPS, 4, PHASES);
        assertEquals(1, r.newCount());
        assertTrue(RoadmapSketch.incomplete(r, 4).isEmpty());
    }

    @Test @DisplayName("UTCID11 A: review gap +200 → even 200 days is not enough")
    void UTCID11() {
        ExamDomainException e = assertThrows(ExamDomainException.class,
                () -> RoadmapSketch.build(types(2), 90, new int[]{2, 7, 200}, 4, PHASES));
        assertEquals("Kéo đến 200 ngày vẫn chưa đủ chỗ cho 4 lần học mỗi dạng.", e.getMessage());
    }
}
