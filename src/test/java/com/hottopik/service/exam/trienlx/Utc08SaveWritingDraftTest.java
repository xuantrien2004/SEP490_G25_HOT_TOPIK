package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.WritingSubmissionDTO; // bài Viết / bản nháp
import com.hottopik.entity.exam.QuestionStatus; // trạng thái đề
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.web.server.ResponseStatusException; // lỗi HTTP 401

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC08 – WritingSubmissionService.saveDraft(UserDTO user, Long promptId, String answer, int durationSeconds).
 * Excel: sheet "UTC08_saveWritingDraft".
 * Luồng thật: JS tự lưu ở writing/practice.html → fetch POST /writing/draft → WritingController.saveDraft()
 * → WritingSubmissionService.saveDraft() → bảng writing_submissions (status "draft").
 */
class Utc08SaveWritingDraftTest extends WritingTestSupport { // dùng học viên miễn phí + đề 51–54 của WritingTestSupport

    @Test @DisplayName("UTC08 UTCID01 N: câu 53, bài có khoảng trắng đầu/cuối, 60 s → lưu nháp, đã cắt khoảng trắng, tối đa 30")
    void UTC08_UTCID01_saveDraft() {
        WritingSubmissionDTO d = writing.saveDraft(free, p53.getId(), "  " + ESSAY + "  ", 60); // gọi hàm
        assertEquals("draft", d.getStatus()); // trạng thái nháp
        assertEquals("Đang làm dở", d.getDueDeadline()); // nhãn hiển thị
        assertEquals(ESSAY, d.getStudentAnswer()); // đã trim
        assertEquals(30, d.getMaxScore()); // câu 53 tối đa 30
        assertEquals(60, d.getDurationSeconds()); // thời gian làm
    }

    @Test @DisplayName("UTC08 UTCID02 N: đã có nháp câu 53 → lưu lại dùng đúng nháp cũ (cùng id), nội dung được thay")
    void UTC08_UTCID02_updateExistingDraft() {
        WritingSubmissionDTO first = writing.saveDraft(free, p53.getId(), ESSAY, 30); // nháp lần 1
        WritingSubmissionDTO second = writing.saveDraft(free, p53.getId(), ESSAY + " 추가", 90); // nháp lần 2
        assertEquals(first.getId(), second.getId()); // cùng 1 dòng
        assertEquals(ESSAY + " 추가", second.getStudentAnswer()); // nội dung mới
    }

    @Test @DisplayName("UTC08 UTCID03 B: bài chỉ có khoảng trắng → không lưu, trả null")
    void UTC08_UTCID03_blankIsNotSaved() {
        assertNull(writing.saveDraft(free, p53.getId(), "   ", 10)); // trả null
    }

    @Test @DisplayName("UTC08 UTCID04 B: câu 51 chỉ có ký hiệu '㉠ ㉡' → không lưu, trả null")
    void UTC08_UTCID04_markersOnlyIsNotSaved() {
        assertNull(writing.saveDraft(free, p51.getId(), "㉠ ㉡", 10)); // trả null
    }

    @Test @DisplayName("UTC08 UTCID05 A: nội dung trùng bài đã nộp (beacon gửi muộn) → không tạo nháp, trả null")
    void UTC08_UTCID05_sameAsSubmittedIsIgnored() {
        writing.submit(free, p53.getId(), ESSAY, false); // nộp bài luyện tập câu 53
        assertNull(writing.saveDraft(free, p53.getId(), ESSAY, 10)); // lưu nháp trùng nội dung → null
    }

    @Test @DisplayName("UTC08 UTCID06 B: nháp đã có 125 s, lần lưu sau gửi 0 s → thời gian giữ 125")
    void UTC08_UTCID06_zeroDurationKeepsPrevious() {
        writing.saveDraft(free, p53.getId(), ESSAY, 125); // nháp 125 s
        assertEquals(125, writing.saveDraft(free, p53.getId(), ESSAY + " 2", 0).getDurationSeconds()); // vẫn 125
    }

    @Test @DisplayName("UTC08 UTCID07 A: user null (chưa đăng nhập) → HTTP 401")
    void UTC08_UTCID07_guestIsUnauthorized() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> writing.saveDraft(null, p53.getId(), ESSAY, 10)); // gọi hàm
        assertEquals(401, e.getStatusCode().value()); // 401
    }

    @Test @DisplayName("UTC08 UTCID08 A: đề đang HIDDEN → IllegalArgumentException 'Đề viết không còn khả dụng.'")
    void UTC08_UTCID08_hiddenPromptIsRejected() {
        p54.setStatus(QuestionStatus.HIDDEN); // ẩn đề 54
        prompts.saveAndFlush(p54); // lưu
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> writing.saveDraft(free, p54.getId(), ESSAY, 10)); // gọi hàm
        assertEquals("Đề viết không còn khả dụng.", e.getMessage()); // thông báo có dấu như trong code
    }

    @Test @DisplayName("UTC08 UTCID09 N: lưu nháp câu 53 rồi câu 54 → 2 nháp khác nhau (mỗi đề 1 nháp)")
    void UTC08_UTCID09_onePerPrompt() {
        WritingSubmissionDTO d53 = writing.saveDraft(free, p53.getId(), ESSAY, 10); // nháp 53
        WritingSubmissionDTO d54 = writing.saveDraft(free, p54.getId(), ESSAY, 10); // nháp 54
        assertNotEquals(d53.getId(), d54.getId()); // 2 dòng khác nhau
    }

    @Test @DisplayName("UTC08 UTCID10 N: nộp bài câu 53 → nháp của câu 53 bị xoá")
    void UTC08_UTCID10_draftRemovedAfterSubmit() {
        writing.saveDraft(free, p53.getId(), ESSAY, 10); // có nháp
        writing.submit(free, p53.getId(), ESSAY + " 최종", false); // nộp bài
        assertNull(writing.getDraft(free.getId(), 53)); // không còn nháp
    }
}
