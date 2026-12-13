package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.StudyPlan;
import com.hottopik.entity.exam.Track;
import com.hottopik.repository.exam.StudyPlanRepository;
import com.hottopik.service.exam.LearnerRoadmapService;
import com.hottopik.service.exam.LearnerRoadmapService.RhythmOffer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** UTC27 – LearnerRoadmapService.restoreRhythm(String owner): restore the study rhythm after at least 3 missed study days. */
@DisplayName("UTC27 – LearnerRoadmapService.restoreRhythm")
class UTC27_RestoreRhythmTest extends QuyndTestSupport {

    static final String OWNER = "qa.rhythm@example.com";

    @Autowired LearnerRoadmapService roadmaps;
    @Autowired StudyPlanRepository plans;

    /** 90-day TOPIK I plan that started {@code daysAgo} days ago. */
    private StudyPlan startedDaysAgo(int daysAgo) {
        StudyPlan p = roadmaps.open(OWNER, Track.TOPIK_I, 90, 20);
        p.setStartDate(LocalDate.now().minusDays(daysAgo));
        return plans.save(p);
    }

    @Test @DisplayName("UTCID01 N: started 10 days ago, nothing done → start date moved by the missed days")
    void UTCID01() {
        StudyPlan p = startedDaysAgo(10);
        LocalDate before = p.getStartDate();
        RhythmOffer offer = roadmaps.rhythmOffer(p);
        assertNotNull(offer);
        assertTrue(offer.days() >= 3);
        StudyPlan after = roadmaps.restoreRhythm(OWNER);
        assertEquals(before.plusDays(offer.days()), after.getStartDate());
    }

    @Test @DisplayName("UTCID02 N: after restoring → no reminder, progress kept")
    void UTCID02() {
        startedDaysAgo(10);
        roadmaps.setDone(OWNER, 1, 0, true);
        StudyPlan p = plans.findByOwnerEmail(OWNER).orElseThrow();
        assertNotNull(roadmaps.rhythmOffer(p), "học ngày 1 rồi nghỉ 9 ngày phải có lời nhắc");
        StudyPlan after = roadmaps.restoreRhythm(OWNER);
        assertEquals("1:0", after.getDoneKeys());
        assertNull(roadmaps.rhythmOffer(after));
    }

    @Test @DisplayName("UTCID03 N: reminder shows the moved lessons and the end date moves by the missed days")
    void UTCID03() {
        StudyPlan p = startedDaysAgo(10);
        RhythmOffer offer = roadmaps.rhythmOffer(p);
        assertTrue(offer.lessons() > 0);
        LocalDate end = p.getStartDate().plusDays(p.getTotalDays() - 1L);
        assertEquals(end.plusDays(offer.days()).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM")), offer.nextEnd());
    }

    @Test @DisplayName("UTCID04 B: plan starts today → nothing to restore")
    void UTCID04() {
        startedDaysAgo(0);
        expectError("Chưa cần khôi phục nhịp học.", () -> roadmaps.restoreRhythm(OWNER));
    }

    @Test @DisplayName("UTCID05 B: 2 missed days (just below 3) → nothing to restore")
    void UTCID05() {
        startedDaysAgo(2);
        expectError("Chưa cần khôi phục nhịp học.", () -> roadmaps.restoreRhythm(OWNER));
    }

    @Test @DisplayName("UTCID06 N: studied every day until yesterday → nothing to restore")
    void UTCID06() {
        startedDaysAgo(5);
        for (int day = 1; day <= 5; day++) roadmaps.setDone(OWNER, day, 0, true);
        expectError("Chưa cần khôi phục nhịp học.", () -> roadmaps.restoreRhythm(OWNER));
    }

    @Test @DisplayName("UTCID07 A: learner has no roadmap")
    void UTCID07() {
        expectError("Bạn chưa có lộ trình để khôi phục nhịp học.", () -> roadmaps.restoreRhythm("nobody@example.com"));
    }

    @Test @DisplayName("UTCID08 B: exactly 3 missed days (threshold) → restored, day 1 becomes today")
    void UTCID08() {
        startedDaysAgo(3);
        StudyPlan after = roadmaps.restoreRhythm(OWNER);
        assertEquals(LocalDate.now(), after.getStartDate());
    }
}
