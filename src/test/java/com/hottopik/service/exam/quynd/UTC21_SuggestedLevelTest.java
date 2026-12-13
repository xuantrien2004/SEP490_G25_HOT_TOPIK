package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.Track;
import com.hottopik.service.exam.PlacementRules;
import com.hottopik.service.exam.PlacementRules.Paper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * UTC21 – PlacementRules.suggestedLevel(Paper paper, int scorePoints) and suggestedTrack(int level):
 * convert a placement score into a level and a suggested track. Pure function, no Spring.
 */
@DisplayName("UTC21 – PlacementRules.suggestedLevel")
class UTC21_SuggestedLevelTest {

    private static int level(int points) {
        return PlacementRules.suggestedLevel(Paper.TOPIK_I, points);
    }

    @Test @DisplayName("UTCID01 N: 50 points → level 0 (below level 1), suggests TOPIK I")
    void UTCID01() {
        assertEquals(0, level(50));
        assertEquals(Track.TOPIK_I, PlacementRules.suggestedTrack(level(50)));
    }

    @Test @DisplayName("UTCID02 N: 110 points → level 1, suggests TOPIK I")
    void UTCID02() {
        assertEquals(1, level(110));
        assertEquals(Track.TOPIK_I, PlacementRules.suggestedTrack(level(110)));
    }

    @Test @DisplayName("UTCID03 N: 170 points → level 2, suggests TOPIK II")
    void UTCID03() {
        assertEquals(2, level(170));
        assertEquals(Track.TOPIK_II, PlacementRules.suggestedTrack(level(170)));
    }

    @Test @DisplayName("UTCID04 B: 79 points (just below 80) → level 0")
    void UTCID04() {
        assertEquals(0, level(79));
    }

    @Test @DisplayName("UTCID05 B: 80 points (level 1 threshold) → level 1")
    void UTCID05() {
        assertEquals(1, level(80));
    }

    @Test @DisplayName("UTCID06 B: 139 points (just below 140) → level 1")
    void UTCID06() {
        assertEquals(1, level(139));
    }

    @Test @DisplayName("UTCID07 B: 140 points (level 2 threshold) → level 2")
    void UTCID07() {
        assertEquals(2, level(140));
    }

    @Test @DisplayName("UTCID08 B: 0 and 200 points (both ends of the scale)")
    void UTCID08() {
        assertEquals(0, level(0));
        assertEquals(2, level(200));
    }

    @Test @DisplayName("UTCID09 A: negative score (-10) → level 0, no error")
    void UTCID09() {
        assertEquals(0, level(-10));
    }

    @Test @DisplayName("UTCID10 N: score from correct count: 14 → 140 points → 70% → level 2")
    void UTCID10() {
        int points = PlacementRules.points(14);
        assertEquals(140, points);
        assertEquals(70, PlacementRules.percent(points));
        assertEquals(2, level(points));
    }
}
