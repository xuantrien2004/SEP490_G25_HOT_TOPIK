package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.ProgramStatus;
import com.hottopik.entity.exam.ProgramVersion;
import com.hottopik.entity.exam.StudyPlan;
import com.hottopik.entity.exam.Track;
import com.hottopik.repository.exam.ProgramVersionRepository;
import com.hottopik.repository.exam.StudyPlanRepository;
import com.hottopik.service.exam.LearnerRoadmapService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** UTC23 – LearnerRoadmapService.open(String owner, Track track, int days, int minutes): create (or recreate) the roadmap. */
@DisplayName("UTC23 – LearnerRoadmapService.open")
class UTC23_OpenRoadmapTest extends QuyndTestSupport {

    static final String OWNER = "qa.roadmap@example.com";

    @Autowired LearnerRoadmapService roadmaps;
    @Autowired StudyPlanRepository plans;
    @Autowired ProgramVersionRepository programs;

    @Test @DisplayName("UTCID01 N: TOPIK I, 90 days, 20 minutes → plan starts today on the published version")
    void UTCID01() {
        StudyPlan p = roadmaps.open(OWNER, Track.TOPIK_I, 90, 20);
        assertEquals(Track.TOPIK_I, p.getTrack());
        assertEquals(90, p.getTotalDays());
        assertEquals(20, p.getMinutesPerDay());
        assertEquals(LocalDate.now(), p.getStartDate());
        assertEquals(roadmaps.published().getVersionCode(), p.getVersionCode());
        assertNull(p.getDoneKeys());
        assertEquals(roadmaps.preview(Track.TOPIK_I, 90).baseQuota(), p.getItemsPerDay());
    }

    @Test @DisplayName("UTCID02 N: recreate → still one plan, now TOPIK II, old progress cleared")
    void UTCID02() {
        roadmaps.open(OWNER, Track.TOPIK_I, 90, 20);
        roadmaps.setDone(OWNER, 1, 0, true);
        StudyPlan p = roadmaps.open(OWNER, Track.TOPIK_II, 120, 30);
        assertEquals(Track.TOPIK_II, p.getTrack());
        assertEquals(120, p.getTotalDays());
        assertNull(p.getDoneKeys());
        assertEquals(1, plans.findAll().stream().filter(x -> OWNER.equals(x.getOwnerEmail())).count());
    }

    @Test @DisplayName("UTCID03 B: 31 days (minimum); 30 days is rounded up to 31")
    void UTCID03() {
        assertEquals(31, roadmaps.open(OWNER, Track.TOPIK_I, 31, 20).getTotalDays());
        assertEquals(31, roadmaps.open(OWNER, Track.TOPIK_I, 30, 20).getTotalDays());
    }

    @Test @DisplayName("UTCID04 B: 200 days (maximum)")
    void UTCID04() {
        assertEquals(200, roadmaps.open(OWNER, Track.TOPIK_II, 200, 20).getTotalDays());
    }

    @Test @DisplayName("UTCID05 B: 10 and 60 minutes (both bounds)")
    void UTCID05() {
        assertEquals(10, roadmaps.open(OWNER, Track.TOPIK_I, 90, 10).getMinutesPerDay());
        assertEquals(60, roadmaps.open(OWNER, Track.TOPIK_I, 90, 60).getMinutesPerDay());
    }

    @Test @DisplayName("UTCID06 A: 29 days")
    void UTCID06() {
        expectError("Lộ trình từ 31 đến 200 ngày.", () -> roadmaps.open(OWNER, Track.TOPIK_I, 29, 20));
        assertTrue(plans.findByOwnerEmail(OWNER).isEmpty());
    }

    @Test @DisplayName("UTCID07 A: 201 days")
    void UTCID07() {
        expectError("Lộ trình từ 31 đến 200 ngày.", () -> roadmaps.open(OWNER, Track.TOPIK_I, 201, 20));
    }

    @Test @DisplayName("UTCID08 A: 25 minutes (not one of 10, 15, 20, 30, 45, 60)")
    void UTCID08() {
        expectError("Chọn 10, 15, 20, 30, 45 hoặc 60 phút mỗi ngày.", () -> roadmaps.open(OWNER, Track.TOPIK_I, 90, 25));
    }

    @Test @DisplayName("UTCID09 A: learner unknown (blank owner)")
    void UTCID09() {
        expectError("Chưa xác định được tài khoản học viên.", () -> roadmaps.open(" ", Track.TOPIK_I, 90, 20));
    }

    @Test @DisplayName("UTCID10 A: Content Manager has not published any roadmap version")
    void UTCID10() {
        for (ProgramVersion v : programs.findByStatus(ProgramStatus.PUBLISHED)) {
            v.setStatus(ProgramStatus.ARCHIVED);
            programs.save(v);
        }
        expectError("Content Manager chưa phát hành lộ trình. Học viên chưa tạo được lịch.",
                () -> roadmaps.open(OWNER, Track.TOPIK_I, 90, 20));
    }
}
