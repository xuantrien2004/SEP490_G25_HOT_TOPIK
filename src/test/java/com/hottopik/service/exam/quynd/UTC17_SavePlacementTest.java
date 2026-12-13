package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.PlacementLine;
import com.hottopik.repository.exam.PlacementLineRepository;
import com.hottopik.service.PlacementService;
import com.hottopik.service.exam.PlacementRules.Paper;
import com.hottopik.service.exam.QuestionTypeCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** UTC17 – PlacementService.save(String paperCode, Map&lt;String,Integer&gt; counts): Content Manager configures the placement paper. */
@DisplayName("UTC17 – PlacementService.save")
class UTC17_SavePlacementTest extends QuyndTestSupport {

    @Autowired PlacementService placement;
    @Autowired PlacementLineRepository lines;

    private final String title = Paper.TOPIK_I.title();

    @BeforeEach
    void baseline() {
        placement.save("TOPIK_I", DEFAULT_PLACEMENT);
    }

    private List<PlacementLine> saved() {
        return lines.findByPaperCodeOrderBySortOrderAsc("TOPIK_I");
    }

    private static Map<String, Integer> with(Map<String, Integer> base, String code, int count) {
        Map<String, Integer> m = new HashMap<>(base);
        m.put(code, count);
        return m;
    }

    @Test @DisplayName("UTCID01 N: 2 per type (10 Listening + 10 Reading) → 10 rows saved, 20 questions in total")
    void UTCID01() {
        assertEquals(10, saved().size());
        assertEquals(20, saved().stream().mapToInt(PlacementLine::getQuestionCount).sum());
    }

    @Test @DisplayName("UTCID02 N: I-N1 = 10, I-D1 = 10 → only 2 rows, old configuration replaced")
    void UTCID02() {
        placement.save("TOPIK_I", Map.of("I-N1", 10, "I-D1", 10));
        assertEquals(List.of("I-N1", "I-D1"), saved().stream().map(PlacementLine::getTypeCode).toList());
    }

    @Test @DisplayName("UTCID03 B: a type with 0 questions is not saved as a row")
    void UTCID03() {
        Map<String, Integer> m = new HashMap<>(Map.of("I-N1", 10, "I-D1", 10));
        m.put("I-N2", 0);
        m.put("I-D2", 0);
        placement.save("TOPIK_I", m);
        assertEquals(2, saved().size());
    }

    @Test @DisplayName("UTCID04 B: I-N1 = 20 (per-type maximum) → passes the type check, blocked because Listening 20 ≠ 10")
    void UTCID04() {
        expectError("Phần Nghe của " + title + " phải đủ đúng 10 câu. Đang chọn 20 câu.",
                () -> placement.save("TOPIK_I", Map.of("I-N1", 20)));
    }

    @Test @DisplayName("UTCID05 A: Listening only 9 → error, old configuration kept")
    void UTCID05() {
        expectError("Phần Nghe của " + title + " phải đủ đúng 10 câu. Đang chọn 9 câu.",
                () -> placement.save("TOPIK_I", with(DEFAULT_PLACEMENT, "I-N1", 1)));
        assertEquals(10, saved().size());
    }

    @Test @DisplayName("UTCID06 A: Reading 11")
    void UTCID06() {
        expectError("Phần Đọc của " + title + " phải đủ đúng 10 câu. Đang chọn 11 câu.",
                () -> placement.save("TOPIK_I", with(DEFAULT_PLACEMENT, "I-D1", 3)));
    }

    @Test @DisplayName("UTCID07 A: one type with 21 (above the maximum of 20)")
    void UTCID07() {
        String name = QuestionTypeCatalog.byCode("I-N1").orElseThrow().name();
        expectError("Số câu của dạng " + name + " phải từ 0 đến 20.",
                () -> placement.save("TOPIK_I", with(DEFAULT_PLACEMENT, "I-N1", 21)));
    }

    @Test @DisplayName("UTCID08 A: negative count (-1)")
    void UTCID08() {
        String name = QuestionTypeCatalog.byCode("I-N1").orElseThrow().name();
        expectError("Số câu của dạng " + name + " phải từ 0 đến 20.",
                () -> placement.save("TOPIK_I", with(DEFAULT_PLACEMENT, "I-N1", -1)));
    }

    @Test @DisplayName("UTCID09 A: invalid paper code (TOPIK_X)")
    void UTCID09() {
        expectError("Bài kiểm tra không hợp lệ.", () -> placement.save("TOPIK_X", DEFAULT_PLACEMENT));
    }

    @Test @DisplayName("UTCID10 A: paper code null")
    void UTCID10() {
        expectError("Chưa chọn bài kiểm tra.", () -> placement.save(null, DEFAULT_PLACEMENT));
    }

    @Test @DisplayName("UTCID11 A: counts = null → treated as 0 Listening")
    void UTCID11() {
        expectError("Phần Nghe của " + title + " phải đủ đúng 10 câu. Đang chọn 0 câu.", () -> placement.save("TOPIK_I", null));
    }
}
