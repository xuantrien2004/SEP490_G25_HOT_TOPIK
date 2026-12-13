package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.StudyPlan;
import com.hottopik.entity.exam.Track;
import com.hottopik.repository.exam.StudyPlanRepository;
import com.hottopik.service.exam.LearnerRoadmapService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** UTC25 – LearnerRoadmapService.reshape(String owner, Track track, int days, int minutes): adjust the current roadmap. */
@DisplayName("UTC25 – LearnerRoadmapService.reshape")
class UTC25_ReshapeRoadmapTest extends QuyndTestSupport {

    static final String OWNER = "qa.reshape@example.com";

    @Autowired LearnerRoadmapService roadmaps;
    @Autowired StudyPlanRepository plans;

    private LocalDate start;

    @BeforeEach
    void plan() {
        StudyPlan p = roadmaps.open(OWNER, Track.TOPIK_II, 90, 20);
        p.setStartDate(LocalDate.now().minusDays(2));
        plans.save(p);
        start = p.getStartDate();
        roadmaps.setDone(OWNER, 1, 0, true);
    }

    @Test @DisplayName("UTCID01 N: 90 → 120 days on TOPIK II → done lessons kept, start date unchanged")
    void UTCID01() {
        StudyPlan p = roadmaps.reshape(OWNER, Track.TOPIK_II, 120, 20);
        assertEquals(120, p.getTotalDays());
        assertEquals(start, p.getStartDate());
        assertNotNull(p.getDoneKeys());
        assertTrue(p.getDoneKeys().contains("1:0"));
    }

    @Test @DisplayName("UTCID02 N: only minutes changed, 20 → 45")
    void UTCID02() {
        StudyPlan p = roadmaps.reshape(OWNER, Track.TOPIK_II, 90, 45);
        assertEquals(45, p.getMinutesPerDay());
        assertEquals(90, p.getTotalDays());
        assertTrue(p.getDoneKeys().contains("1:0"));
    }

    @Test @DisplayName("UTCID03 N: TOPIK II → TOPIK I → done TOPIK II lessons are not on the new plan")
    void UTCID03() {
        StudyPlan p = roadmaps.reshape(OWNER, Track.TOPIK_I, 90, 20);
        assertEquals(Track.TOPIK_I, p.getTrack());
        assertNull(p.getDoneKeys());
        assertEquals(start, p.getStartDate());
    }

    @Test @DisplayName("UTCID04 B: shrink to 31 days (minimum); 30 days is rounded up to 31")
    void UTCID04() {
        assertEquals(31, roadmaps.reshape(OWNER, Track.TOPIK_II, 31, 20).getTotalDays());
        assertEquals(31, roadmaps.reshape(OWNER, Track.TOPIK_II, 30, 20).getTotalDays());
    }

    @Test @DisplayName("UTCID05 B: extend to 200 days (maximum)")
    void UTCID05() {
        assertEquals(200, roadmaps.reshape(OWNER, Track.TOPIK_II, 200, 20).getTotalDays());
    }

    @Test @DisplayName("UTCID06 A: learner has no roadmap")
    void UTCID06() {
        expectError("Bạn chưa có lộ trình để điều chỉnh.", () -> roadmaps.reshape("nobody@example.com", Track.TOPIK_II, 90, 20));
    }

    @Test @DisplayName("UTCID07 A: 0 minutes → error, plan unchanged")
    void UTCID07() {
        expectError("Chọn 10, 15, 20, 30, 45 hoặc 60 phút mỗi ngày.", () -> roadmaps.reshape(OWNER, Track.TOPIK_II, 90, 0));
        assertEquals(20, plans.findByOwnerEmail(OWNER).orElseThrow().getMinutesPerDay());
    }

    @Test @DisplayName("UTCID08 A: 29 days")
    void UTCID08() {
        expectError("Lộ trình từ 31 đến 200 ngày.", () -> roadmaps.reshape(OWNER, Track.TOPIK_II, 29, 20));
        assertEquals(90, plans.findByOwnerEmail(OWNER).orElseThrow().getTotalDays());
    }
}
