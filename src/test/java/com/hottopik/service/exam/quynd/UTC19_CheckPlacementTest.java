package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.PlacementAttempt;
import com.hottopik.entity.exam.Question;
import com.hottopik.repository.exam.QuestionRepository;
import com.hottopik.service.PlacementService;
import com.hottopik.service.PlacementService.CheckResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** UTC19 – PlacementService.check(PlacementAttempt attempt, Long questionId, int selected): check one question and lock the answer. */
@DisplayName("UTC19 – PlacementService.check")
class UTC19_CheckPlacementTest extends QuyndTestSupport {

    @Autowired PlacementService placement;
    @Autowired QuestionRepository questions;

    private PlacementAttempt attempt;
    private Long firstId;
    private int answer;

    @BeforeEach
    void start() {
        assessmentBank(3);
        placement.save("TOPIK_I", DEFAULT_PLACEMENT);
        attempt = placement.start(9L, "learner@hottopik.com", "TOPIK_I");
        firstId = Long.valueOf(attempt.getQuestionIds().split(",")[0]);
        Question q = questions.findById(firstId).orElseThrow();
        answer = q.getAnswerIndex();
    }

    private int wrong() {
        return answer % 4 + 1;
    }

    @Test @DisplayName("UTCID01 N: correct option → correct = true, explanation returned")
    void UTCID01() {
        CheckResult r = placement.check(attempt, firstId, answer);
        assertTrue(r.correct());
        assertEquals(answer, r.answer());
        assertNotNull(r.explanation());
    }

    @Test @DisplayName("UTCID02 N: wrong option → correct = false, correct answer still returned")
    void UTCID02() {
        CheckResult r = placement.check(attempt, firstId, wrong());
        assertFalse(r.correct());
        assertEquals(answer, r.answer());
        assertEquals(wrong(), r.selected());
    }

    @Test @DisplayName("UTCID03 N: re-check with another option → first answer stays locked")
    void UTCID03() {
        placement.check(attempt, firstId, wrong());
        CheckResult again = placement.check(attempt, firstId, answer);
        assertEquals(wrong(), again.selected());
        assertFalse(again.correct());
        assertTrue(attempt.getAnswersJson().contains("\"" + firstId + "\":" + wrong()));
    }

    @Test @DisplayName("UTCID04 B: selected = 1 and selected = 4 (both bounds) accepted")
    void UTCID04() {
        Long second = Long.valueOf(attempt.getQuestionIds().split(",")[1]);
        assertEquals(1, placement.check(attempt, firstId, 1).selected());
        assertEquals(4, placement.check(attempt, second, 4).selected());
    }

    @Test @DisplayName("UTCID05 A: selected = 0 → error, nothing locked")
    void UTCID05() {
        expectError("Đáp án phải từ 1 đến 4.", () -> placement.check(attempt, firstId, 0));
        assertEquals("{}", attempt.getAnswersJson());
    }

    @Test @DisplayName("UTCID06 A: selected = 5")
    void UTCID06() {
        expectError("Đáp án phải từ 1 đến 4.", () -> placement.check(attempt, firstId, 5));
    }

    @Test @DisplayName("UTCID07 A: question is not part of the attempt")
    void UTCID07() {
        expectError("Câu hỏi không thuộc bài kiểm tra này.", () -> placement.check(attempt, -1L, 1));
    }

    @Test @DisplayName("UTCID08 A: questionId = null")
    void UTCID08() {
        expectError("Câu hỏi không thuộc bài kiểm tra này.", () -> placement.check(attempt, null, 1));
    }

    @Test @DisplayName("UTCID09 A: attempt already submitted")
    void UTCID09() {
        placement.submit(attempt, Map.of());
        expectError("Bài đã nộp, không kiểm tra thêm được.", () -> placement.check(attempt, firstId, answer));
    }
}
