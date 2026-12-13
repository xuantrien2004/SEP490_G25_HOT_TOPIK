package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.Track;
import com.hottopik.repository.exam.StudyPlanRepository;
import com.hottopik.service.exam.LearnerRoadmapService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** UTC26 – LearnerRoadmapService.setDone(String owner, int day, int slot, boolean done): mark / unmark one lesson on the plan. */
@DisplayName("UTC26 – LearnerRoadmapService.setDone")
class UTC26_SetDoneTest extends QuyndTestSupport {

    static final String OWNER = "qa.done@example.com";

    @Autowired LearnerRoadmapService roadmaps;
    @Autowired StudyPlanRepository plans;

    @BeforeEach
    void plan() {
        roadmaps.open(OWNER, Track.TOPIK_I, 90, 20);
    }

    private String doneKeys() {
        return plans.findByOwnerEmail(OWNER).orElseThrow().getDoneKeys();
    }

    @Test @DisplayName("UTCID01 N: mark day 1 slot 0 done → doneKeys = \"1:0\"")
    void UTCID01() {
        assertEquals(List.of("1:0"), roadmaps.setDone(OWNER, 1, 0, true));
        assertEquals("1:0", doneKeys());
    }

    @Test @DisplayName("UTCID02 N: unmark → doneKeys = null")
    void UTCID02() {
        roadmaps.setDone(OWNER, 1, 0, true);
        assertTrue(roadmaps.setDone(OWNER, 1, 0, false).isEmpty());
        assertNull(doneKeys());
    }

    @Test @DisplayName("UTCID03 N: mark the same slot twice → no duplicate")
    void UTCID03() {
        roadmaps.setDone(OWNER, 1, 0, true);
        assertEquals(List.of("1:0"), roadmaps.setDone(OWNER, 1, 0, true));
    }

    @Test @DisplayName("UTCID04 N: mark two different days → both kept")
    void UTCID04() {
        roadmaps.setDone(OWNER, 1, 0, true);
        assertEquals(List.of("1:0", "2:0"), roadmaps.setDone(OWNER, 2, 0, true));
    }

    @Test @DisplayName("UTCID05 B: last day (day 90, Full test slot) → can be marked")
    void UTCID05() {
        assertTrue(roadmaps.setDone(OWNER, 90, 0, true).contains("90:0"));
    }

    @Test @DisplayName("UTCID06 A: day 0")
    void UTCID06() {
        expectError("Không có ngày này trong lộ trình.", () -> roadmaps.setDone(OWNER, 0, 0, true));
    }

    @Test @DisplayName("UTCID07 A: day 91 (after the last day)")
    void UTCID07() {
        expectError("Không có ngày này trong lộ trình.", () -> roadmaps.setDone(OWNER, 91, 0, true));
    }

    @Test @DisplayName("UTCID08 A: slot 99 does not exist on day 1")
    void UTCID08() {
        expectError("Ngày này không có bài ở vị trí đó.", () -> roadmaps.setDone(OWNER, 1, 99, true));
    }

    @Test @DisplayName("UTCID09 A: slot -1")
    void UTCID09() {
        expectError("Ngày này không có bài ở vị trí đó.", () -> roadmaps.setDone(OWNER, 1, -1, true));
    }

    @Test @DisplayName("UTCID10 A: learner has no roadmap")
    void UTCID10() {
        expectError("Bạn chưa có lộ trình.", () -> roadmaps.setDone("nobody@example.com", 1, 0, true));
    }
}
