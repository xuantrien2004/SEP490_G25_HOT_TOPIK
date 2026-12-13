package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.ExamSource;
import com.hottopik.entity.exam.ImportJobStatus;
import com.hottopik.entity.exam.SourceStatus;
import com.hottopik.entity.exam.Track;
import com.hottopik.service.exam.ExamImportService.ActivationResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.*;

/** UTC16 – ExamImportService.activate(Long sourceId, Actor actor): move the manual sheet into the question bank. */
@DisplayName("UTC16 – ExamImportService.activate")
class UTC16_ActivateManualTest extends QuyndTestSupport {


    private ExamSource manual(Track track) {
        ExamSource s = newSource(track);
        imports.startManual(s.getId(), CONTENT);
        return s;
    }

    @Test @DisplayName("UTCID01 N: TOPIK I, 1 valid Reading question → 1 question in bank, source ACTIVE, draft exam created")
    void UTCID01() {
        ExamSource s = manual(Track.TOPIK_I);
        imports.saveCard(s.getId(), readingCard(31), CONTENT);
        ActivationResult r = imports.activate(s.getId(), CONTENT);
        assertEquals(1, r.questionCount());
        assertEquals(0, r.writingCount());
        assertNotNull(r.examId());
        assertEquals(SourceStatus.ACTIVE, imports.getSource(s.getId()).getStatus());
        assertEquals(ImportJobStatus.ACTIVATED, imports.latestJob(s.getId()).orElseThrow().getStatus());
        assertEquals(1, imports.questionsOf(s.getId()).size());
        assertEquals("ACTIVATE_EXAM_SOURCE", lastAudit().getAction());
    }

    @Test @DisplayName("UTCID02 N: TOPIK II, 1 Reading question + 1 Writing 51 prompt → 1 question, 1 writing prompt")
    void UTCID02() {
        ExamSource s = manual(Track.TOPIK_II);
        imports.saveCard(s.getId(), choiceCard(null, "II-D1", 1, "giải thích"), CONTENT);
        imports.saveCard(s.getId(), writing51("안내문: 다음 주 금요일에 ( ㉠ ). 참가를 원하시는 분은 ( ㉡ ).", "신청하시기 바랍니다"), CONTENT);
        ActivationResult r = imports.activate(s.getId(), CONTENT);
        assertEquals(1, r.questionCount());
        assertEquals(1, r.writingCount());
        assertEquals(1, imports.writingOf(s.getId()).size());
    }

    @Test @DisplayName("UTCID03 B: 3 I-D1 questions (slots 31, 32, 33 – the whole type) → 3 questions in bank")
    void UTCID03() {
        ExamSource s = manual(Track.TOPIK_I);
        for (int no : new int[]{31, 32, 33}) imports.saveCard(s.getId(), readingCard(no), CONTENT);
        assertEquals(3, imports.activate(s.getId(), CONTENT).questionCount());
    }

    @Test @DisplayName("UTCID04 A: activate a second time")
    void UTCID04() {
        ExamSource s = manual(Track.TOPIK_I);
        imports.saveCard(s.getId(), readingCard(31), CONTENT);
        imports.activate(s.getId(), CONTENT);
        expectError("Nguồn đề đã được đưa vào ngân hàng. Không thể kích hoạt lần nữa.", () -> imports.activate(s.getId(), CONTENT));
    }

    @Test @DisplayName("UTCID05 A: question without explanation → not activated, source stays DRAFT")
    void UTCID05() {
        ExamSource s = manual(Track.TOPIK_I);
        imports.saveCard(s.getId(), choiceCard(null, "I-D1", 31, ""), CONTENT);
        expectError("Còn lỗi, chưa kích hoạt được (1 lỗi).", () -> imports.activate(s.getId(), CONTENT));
        assertEquals(SourceStatus.DRAFT, imports.getSource(s.getId()).getStatus());
    }

    @Test @DisplayName("UTCID06 A: manual sheet has no questions")
    void UTCID06() {
        ExamSource s = manual(Track.TOPIK_I);
        expectError("Còn lỗi, chưa kích hoạt được (1 lỗi).", () -> imports.activate(s.getId(), CONTENT));
    }

    @Test @DisplayName("UTCID07 A: Writing 51 missing the accepted answer for blank ㉡")
    void UTCID07() {
        ExamSource s = manual(Track.TOPIK_II);
        imports.saveCard(s.getId(), writing51("안내문: 다음 주 금요일에 ( ㉠ ). 참가를 원하시는 분은 ( ㉡ ).", null), CONTENT);
        expectError("Còn lỗi, chưa kích hoạt được (1 lỗi).", () -> imports.activate(s.getId(), CONTENT));
    }

    @Test @DisplayName("UTCID08 A: source has no content (no sheet opened, no Excel uploaded)")
    void UTCID08() {
        ExamSource s = newSource(Track.TOPIK_I);
        expectError("Chưa có nội dung đề. Hãy nhập trên web hoặc tải Excel.", () -> imports.activate(s.getId(), CONTENT));
    }

    @Test @DisplayName("UTCID09 A: Admin activates")
    void UTCID09() {
        ExamSource s = manual(Track.TOPIK_I);
        imports.saveCard(s.getId(), readingCard(31), CONTENT);
        expectError("Chỉ Content Manager được nhập đề.", () -> imports.activate(s.getId(), ADMIN));
    }

    @Test @DisplayName("UTCID10 A: source id does not exist (999999)")
    void UTCID10() {
        expectError("Không tìm thấy nguồn đề #999999.", () -> imports.activate(999999L, CONTENT));
    }
}
