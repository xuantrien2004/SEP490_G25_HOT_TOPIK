package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.PlacementAttempt;
import com.hottopik.entity.exam.Question;
import com.hottopik.entity.exam.Skill;
import com.hottopik.repository.exam.QuestionRepository;
import com.hottopik.service.PlacementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** UTC20 – PlacementService.submit(PlacementAttempt attempt, Map&lt;String,String&gt; submitted): score the placement test. */
@DisplayName("UTC20 – PlacementService.submit")
class UTC20_SubmitPlacementTest extends QuyndTestSupport {

    @Autowired PlacementService placement;
    @Autowired QuestionRepository questions;

    private PlacementAttempt attempt;
    private final List<Question> listen = new ArrayList<>();
    private final List<Question> read = new ArrayList<>();

    @BeforeEach
    void start() {
        assessmentBank(3);
        placement.save("TOPIK_I", DEFAULT_PLACEMENT);
        attempt = placement.start(9L, "learner@hottopik.com", "TOPIK_I");
        for (String id : attempt.getQuestionIds().split(",")) {
            Question q = questions.findById(Long.valueOf(id)).orElseThrow();
            (q.getSkill() == Skill.LISTENING ? listen : read).add(q);
        }
    }

    /** {@code l} Listening and {@code r} Reading answers correct; the rest wrong. */
    private Map<String, String> answers(int l, int r) {
        Map<String, String> form = new HashMap<>();
        for (int i = 0; i < listen.size(); i++) put(form, listen.get(i), i < l);
        for (int i = 0; i < read.size(); i++) put(form, read.get(i), i < r);
        return form;
    }

    private static void put(Map<String, String> form, Question q, boolean right) {
        form.put(q.getId().toString(), String.valueOf(right ? q.getAnswerIndex() : q.getAnswerIndex() % 4 + 1));
    }

    @Test @DisplayName("UTCID01 N: all 20 correct → 200 points, Listening 10, Reading 10, submitted")
    void UTCID01() {
        PlacementAttempt done = placement.submit(attempt, answers(10, 10));
        assertEquals(20, done.getCorrectCount());
        assertEquals(200, done.getPoints());
        assertEquals(10, done.getListenCorrect());
        assertEquals(10, done.getReadCorrect());
        assertNotNull(done.getCompletedAt());
    }

    @Test @DisplayName("UTCID02 N: 4 Listening + 3 Reading correct → 70 points")
    void UTCID02() {
        PlacementAttempt done = placement.submit(attempt, answers(4, 3));
        assertEquals(7, done.getCorrectCount());
        assertEquals(70, done.getPoints());
        assertEquals(4, done.getListenCorrect());
        assertEquals(3, done.getReadCorrect());
    }

    @Test @DisplayName("UTCID03 N: a checked (wrong) question is scored by the locked answer even if the form sends the right one")
    void UTCID03() {
        Question q = listen.get(0);
        placement.check(attempt, q.getId(), q.getAnswerIndex() % 4 + 1);
        PlacementAttempt done = placement.submit(attempt, answers(10, 10));
        assertEquals(19, done.getCorrectCount());
        assertEquals(9, done.getListenCorrect());
    }

    @Test @DisplayName("UTCID04 B: all 20 blank → 0 points, empty answersJson")
    void UTCID04() {
        PlacementAttempt done = placement.submit(attempt, Map.of());
        assertEquals(0, done.getCorrectCount());
        assertEquals(0, done.getPoints());
        assertEquals("{}", done.getAnswersJson());
    }

    @Test @DisplayName("UTCID05 B: 14 correct → 140 points (level 2 threshold)")
    void UTCID05() {
        assertEquals(140, placement.submit(attempt, answers(7, 7)).getPoints());
    }

    @Test @DisplayName("UTCID06 A: invalid values ('0', '5', 'abc') ignored as blank")
    void UTCID06() {
        Map<String, String> form = new HashMap<>();
        form.put(listen.get(0).getId().toString(), "0");
        form.put(listen.get(1).getId().toString(), "5");
        form.put(read.get(0).getId().toString(), "abc");
        PlacementAttempt done = placement.submit(attempt, form);
        assertEquals(0, done.getCorrectCount());
        assertEquals("{}", done.getAnswersJson());
    }

    @Test @DisplayName("UTCID07 A: submit a second time → first result kept")
    void UTCID07() {
        placement.submit(attempt, answers(1, 1));
        PlacementAttempt again = placement.submit(attempt, answers(10, 10));
        assertEquals(2, again.getCorrectCount());
        assertEquals(20, again.getPoints());
    }

    @Test @DisplayName("UTCID08 A: submitted = null → treated as blank, 0 points, submitted")
    void UTCID08() {
        PlacementAttempt done = placement.submit(attempt, null);
        assertEquals(0, done.getPoints());
        assertNotNull(done.getCompletedAt());
    }
}
