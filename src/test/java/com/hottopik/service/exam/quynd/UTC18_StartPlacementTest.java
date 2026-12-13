package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.PlacementAttempt;
import com.hottopik.entity.exam.Question;
import com.hottopik.entity.exam.QuestionStatus;
import com.hottopik.repository.exam.PlacementLineRepository;
import com.hottopik.repository.exam.QuestionRepository;
import com.hottopik.service.PlacementService;
import com.hottopik.service.exam.PlacementRules.Paper;
import com.hottopik.service.exam.QuestionTypeCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** UTC18 – PlacementService.start(Long userId, String email, String paperCode): build a placement test for a learner. */
@DisplayName("UTC18 – PlacementService.start")
class UTC18_StartPlacementTest extends QuyndTestSupport {

    @Autowired PlacementService placement;
    @Autowired PlacementLineRepository lines;
    @Autowired QuestionRepository questions;

    @BeforeEach
    void structure() {
        assessmentBank(3);
        placement.save("TOPIK_I", DEFAULT_PLACEMENT);
    }

    /** Keep exactly {@code keep} active ASSESSMENT questions of the type, hide the rest. */
    private void shrinkPool(String typeCode, int keep) {
        List<Question> pool = questions.findAssessmentPool(typeCode);
        for (int i = keep; i < pool.size(); i++) {
            pool.get(i).setStatus(QuestionStatus.HIDDEN);
            questions.save(pool.get(i));
        }
    }

    @Test @DisplayName("UTCID01 N: TOPIK_I → 20 distinct questions, 10 Listening + 10 Reading, no answers yet")
    void UTCID01() {
        PlacementAttempt a = placement.start(9L, "learner@hottopik.com", "TOPIK_I");
        assertNotNull(a.getId());
        assertEquals(20, a.getTotal());
        assertEquals(10, a.getListenTotal());
        assertEquals(10, a.getReadTotal());
        assertEquals(20, new HashSet<>(Arrays.asList(a.getQuestionIds().split(","))).size());
        assertEquals("{}", a.getAnswersJson());
        assertNull(a.getCompletedAt());
    }

    @Test @DisplayName("UTCID02 N: lower-case code with spaces (' topik_i ') is accepted")
    void UTCID02() {
        assertEquals(20, placement.start(9L, "learner@hottopik.com", " topik_i ").getTotal());
    }

    @Test @DisplayName("UTCID03 N: Start pressed twice → two different attempts")
    void UTCID03() {
        PlacementAttempt a = placement.start(9L, "learner@hottopik.com", "TOPIK_I");
        PlacementAttempt b = placement.start(9L, "learner@hottopik.com", "TOPIK_I");
        assertNotEquals(a.getId(), b.getId());
    }

    @Test @DisplayName("UTCID04 B: I-N1 bank has exactly 2 questions (as many as needed) → still created")
    void UTCID04() {
        shrinkPool("I-N1", 2);
        assertEquals(20, placement.start(9L, "learner@hottopik.com", "TOPIK_I").getTotal());
    }

    @Test @DisplayName("UTCID05 A: I-N1 bank has only 1 question")
    void UTCID05() {
        shrinkPool("I-N1", 1);
        String name = QuestionTypeCatalog.byCode("I-N1").orElseThrow().name();
        expectError("Dạng " + name + " cần 2 câu đang kích hoạt trong ngân hàng, hiện có 1.",
                () -> placement.start(9L, "learner@hottopik.com", "TOPIK_I"));
    }

    @Test @DisplayName("UTCID06 A: learner picks paper TOPIK_II")
    void UTCID06() {
        expectError("Chỉ có một bài kiểm tra trình độ.", () -> placement.start(9L, "learner@hottopik.com", "TOPIK_II"));
    }

    @Test @DisplayName("UTCID07 A: blank paper code (\" \")")
    void UTCID07() {
        expectError("Bài kiểm tra không hợp lệ.", () -> placement.start(9L, "learner@hottopik.com", " "));
    }

    @Test @DisplayName("UTCID08 A: paper code null")
    void UTCID08() {
        expectError("Chưa chọn bài kiểm tra.", () -> placement.start(9L, "learner@hottopik.com", null));
    }

    @Test @DisplayName("UTCID09 A: Content Manager has not configured the paper (no rows)")
    void UTCID09() {
        lines.deleteByPaperCode("TOPIK_I");
        lines.flush();
        expectError("Phần Nghe của " + Paper.TOPIK_I.title() + " phải đủ đúng 10 câu. Đang chọn 0 câu.",
                () -> placement.start(9L, "learner@hottopik.com", "TOPIK_I"));
    }
}
