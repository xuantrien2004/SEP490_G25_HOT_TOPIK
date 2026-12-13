package com.hottopik.service.exam.quynd;

import com.hottopik.entity.exam.ExamSource;
import com.hottopik.entity.exam.QuestionTemplate;
import com.hottopik.entity.exam.TemplateStatus;
import com.hottopik.entity.exam.Track;
import com.hottopik.repository.exam.QuestionTemplateRepository;
import com.hottopik.service.exam.ExamImportService.CardForm;
import com.hottopik.service.exam.ExamImportService.CardView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** UTC14 – ExamImportService.saveCard(Long sourceId, CardForm form, Actor actor): save one card on the manual sheet. */
@DisplayName("UTC14 – ExamImportService.saveCard")
class UTC14_SaveCardTest extends QuyndTestSupport {

    @Autowired QuestionTemplateRepository templates;

    private ExamSource manual(Track track) {
        ExamSource s = newSource(track);
        imports.startManual(s.getId(), CONTENT);
        return s;
    }

    private static CardForm grouped(List<Integer> nos) {
        List<String> two = nos.size() == 2 ? List.of("x", "y") : List.of("x");
        return new CardForm(null, null, "shared.mp3", null, null, "대본", "bản dịch", two, two, two, two, two,
                nos.size() == 2 ? List.of("1", "2") : List.of("1"), two, null, null, null, null, null, "II-N6", nos);
    }

    @Test @DisplayName("UTCID01 N: Reading I-D1 in slot 31 → saved as card b1, ready")
    void UTCID01() {
        ExamSource s = manual(Track.TOPIK_I);
        String id = imports.saveCard(s.getId(), readingCard(31), CONTENT);
        assertEquals("b1", id);
        List<CardView> cards = imports.cards(s.getId());
        assertEquals(1, cards.size());
        assertEquals(List.of(31), cards.get(0).nos());
        assertTrue(cards.get(0).ready());
        assertEquals("EDIT_EXAM_DRAFT", lastAudit().getAction());
        assertTrue(lastAudit().getDetails().contains("Lưu bài b1"));
    }

    @Test @DisplayName("UTCID02 N: edit card b1 (cardId sent) → no new card")
    void UTCID02() {
        ExamSource s = manual(Track.TOPIK_I);
        imports.saveCard(s.getId(), readingCard(31), CONTENT);
        String id = imports.saveCard(s.getId(), choiceCard("b1", "I-D1", 31, "giải thích đã sửa"), CONTENT);
        assertEquals("b1", id);
        assertEquals(1, imports.cards(s.getId()).size());
        assertEquals("giải thích đã sửa", imports.cards(s.getId()).get(0).asks().get(0).explanation());
    }

    @Test @DisplayName("UTCID03 N: shared Listening II-N6 with both slots 21–22 → 2 questions saved")
    void UTCID03() {
        ExamSource s = manual(Track.TOPIK_II);
        imports.saveCard(s.getId(), grouped(List.of(21, 22)), CONTENT);
        assertEquals(2, imports.cards(s.getId()).get(0).askCount());
    }

    @Test @DisplayName("UTCID04 N: missing explanation → still saved, card not ready")
    void UTCID04() {
        ExamSource s = manual(Track.TOPIK_I);
        imports.saveCard(s.getId(), choiceCard(null, "I-D1", 32, ""), CONTENT);
        CardView card = imports.cards(s.getId()).get(0);
        assertFalse(card.ready());
    }

    @Test @DisplayName("UTCID05 A: no question type (no typeCode, no templateCode)")
    void UTCID05() {
        ExamSource s = manual(Track.TOPIK_I);
        expectError("Chọn dạng câu trước khi lưu.", () -> imports.saveCard(s.getId(), choiceCard(null, null, 31, "gt"), CONTENT));
    }

    @Test @DisplayName("UTCID06 A: type II-N6 (TOPIK II) on a TOPIK I source")
    void UTCID06() {
        ExamSource s = manual(Track.TOPIK_I);
        expectError("Khuôn TPL2-LIS-06 không thuộc " + Track.TOPIK_I.getLabel() + ".",
                () -> imports.saveCard(s.getId(), grouped(List.of(21, 22)), CONTENT));
    }

    @Test @DisplayName("UTCID07 A: shared II-N6 card with only slot 21")
    void UTCID07() {
        ExamSource s = manual(Track.TOPIK_II);
        expectError("Câu dùng chung phải chọn đủ các ô [21, 22].",
                () -> imports.saveCard(s.getId(), grouped(List.of(21)), CONTENT));
    }

    @Test @DisplayName("UTCID08 A: type I-D1 placed in slot 40")
    void UTCID08() {
        ExamSource s = manual(Track.TOPIK_I);
        expectError("Ô 40 không thuộc dạng I-D1.", () -> imports.saveCard(s.getId(), readingCard(40), CONTENT));
    }

    @Test @DisplayName("UTCID09 A: slot 31 already used → error, sheet still has 1 card")
    void UTCID09() {
        ExamSource s = manual(Track.TOPIK_I);
        imports.saveCard(s.getId(), readingCard(31), CONTENT);
        expectError("Câu 31 đã có nội dung. Bấm ô đó để sửa.", () -> imports.saveCard(s.getId(), readingCard(31), CONTENT));
        assertEquals(1, imports.cards(s.getId()).size());
    }

    @Test @DisplayName("UTCID10 A: template of the type is inactive")
    void UTCID10() {
        ExamSource s = manual(Track.TOPIK_I);
        QuestionTemplate t = templates.findByCode("TPL1-REA-01").orElseThrow();
        t.setStatus(TemplateStatus.INACTIVE);
        templates.save(t);
        expectError("Khuôn TPL1-REA-01 đang không dùng.", () -> imports.saveCard(s.getId(), readingCard(31), CONTENT));
    }

    @Test @DisplayName("UTCID11 A: edit a card that is not on the sheet (cardId b9)")
    void UTCID11() {
        ExamSource s = manual(Track.TOPIK_I);
        expectError("Không còn bài này trên tờ đề.", () -> imports.saveCard(s.getId(), choiceCard("b9", "I-D1", 31, "gt"), CONTENT));
    }

    @Test @DisplayName("UTCID12 A: manual sheet not opened yet")
    void UTCID12() {
        ExamSource s = newSource(Track.TOPIK_I);
        expectError("Chưa có tờ đề. Hãy mở trang nhập.", () -> imports.saveCard(s.getId(), readingCard(31), CONTENT));
    }
}
