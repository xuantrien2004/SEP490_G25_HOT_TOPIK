package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.Track;
import com.hottopik.service.exam.ExamDomainException;
import com.hottopik.service.exam.PlacementRules;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * UTC22 – PlacementRules.targets(int current, Track track) and trackForTarget(int target):
 * target levels a learner may pick for the current level and track. Pure function, no Spring.
 */
@DisplayName("UTC22 – PlacementRules.targets")
class UTC22_TargetsTest {

    @Test @DisplayName("UTCID01 N: no level (0), TOPIK I → targets 1, 2")
    void UTCID01() {
        assertEquals(List.of(1, 2), PlacementRules.targets(0, Track.TOPIK_I));
    }

    @Test @DisplayName("UTCID02 N: level 1, TOPIK I → only target 2")
    void UTCID02() {
        assertEquals(List.of(2), PlacementRules.targets(1, Track.TOPIK_I));
    }

    @Test @DisplayName("UTCID03 N: level 2, TOPIK II → targets 3, 4, 5, 6")
    void UTCID03() {
        assertEquals(List.of(3, 4, 5, 6), PlacementRules.targets(2, Track.TOPIK_II));
    }

    @Test @DisplayName("UTCID04 N: level 4, TOPIK II → targets 5, 6")
    void UTCID04() {
        assertEquals(List.of(5, 6), PlacementRules.targets(4, Track.TOPIK_II));
    }

    @Test @DisplayName("UTCID05 B: already at the top of TOPIK I (2) → target 2 kept")
    void UTCID05() {
        assertEquals(List.of(2), PlacementRules.targets(2, Track.TOPIK_I));
    }

    @Test @DisplayName("UTCID06 B: already at level 6 → target 6 kept")
    void UTCID06() {
        assertEquals(List.of(6), PlacementRules.targets(6, Track.TOPIK_II));
    }

    @Test @DisplayName("UTCID07 A: negative level (-1), TOPIK I → treated as no level: 1, 2")
    void UTCID07() {
        assertEquals(List.of(1, 2), PlacementRules.targets(-1, Track.TOPIK_I));
    }

    @Test @DisplayName("UTCID08 N: trackForTarget: targets 1, 2 → TOPIK I; 3, 6 → TOPIK II")
    void UTCID08() {
        assertEquals(Track.TOPIK_I, PlacementRules.trackForTarget(1));
        assertEquals(Track.TOPIK_I, PlacementRules.trackForTarget(2));
        assertEquals(Track.TOPIK_II, PlacementRules.trackForTarget(3));
        assertEquals(Track.TOPIK_II, PlacementRules.trackForTarget(6));
    }

    @Test @DisplayName("UTCID09 A: trackForTarget(0)")
    void UTCID09() {
        ExamDomainException e = assertThrows(ExamDomainException.class, () -> PlacementRules.trackForTarget(0));
        assertEquals("Mục tiêu phải từ TOPIK 1 đến TOPIK 6.", e.getMessage());
    }

    @Test @DisplayName("UTCID10 A: trackForTarget(7)")
    void UTCID10() {
        ExamDomainException e = assertThrows(ExamDomainException.class, () -> PlacementRules.trackForTarget(7));
        assertEquals("Mục tiêu phải từ TOPIK 1 đến TOPIK 6.", e.getMessage());
    }
}
