package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.entity.exam.PracticeAttempt; // entity lượt luyện tập (bảng practice_attempts)
import com.hottopik.entity.exam.Question; // entity câu hỏi
import com.hottopik.entity.exam.Track; // cấp thi TOPIK I / II
import com.hottopik.service.PracticeService; // service được kiểm thử
import com.hottopik.service.exam.QuestionTypeCatalog; // danh mục dạng câu NIIED
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị trong báo cáo test
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean

import java.util.*; // List, Map, Set…

import static org.junit.jupiter.api.Assertions.*; // assertEquals, assertThrows…

/**
 * UTC01 – PracticeService.start(Long userId, String email, String typeCode, int questionCount).
 * Excel: sheet "UTC01_startPractice". Mỗi hàm test = 1 cột UTCID trong sheet.
 * Luồng thật: PracticeController.startPractice() → PracticeService.start() → QuestionRepository.findPracticeCandidates() → bảng questions.
 */
class Utc01StartPracticeTest extends TrienlxTestSupport { // kế thừa phần dùng chung (H2 + rollback)

    @Autowired PracticeService practice; // Spring tiêm service luyện tập

    static final long LEARNER = 91001L; // học viên 91001 trong Excel
    static final String EMAIL = "utc91001@hottopik.test"; // email của học viên

    @BeforeEach // chạy trước mỗi case
    void bank() { // dựng ngân hàng câu cho cả sheet
        hideExistingSources(); // ẩn dữ liệu khởi tạo để chỉ dùng câu do test tạo
        bankForType("I-N1", 2); // 2 bản ACTIVE cho mỗi vị trí 1–4 của dạng I-N1 (dạng 1 câu đầu tiên của TOPIK I)
        bankForType("I-N8", 2); // 2 bản ACTIVE cho dạng I-N8 (dạng nhóm đầu tiên: 1 đoạn nghe, 2 câu)
        user(LEARNER, "STUDENT", false); // tạo học viên 91001
    }

    @Test @DisplayName("UTC01 UTCID01 N: dạng 1 câu, questionCount 0 → lượt mới với số câu chuẩn của dạng")
    void UTC01_UTCID01_startSingleTypeWithRequiredCount() {
        PracticeAttempt a = practice.start(LEARNER, EMAIL, "I-N1", 0); // gọi hàm cần test: 0 = lấy số câu chuẩn
        assertNotNull(a.getId()); // đã lưu xuống DB (có id)
        assertNull(a.getCompletedAt()); // chưa nộp
        assertEquals("{}", a.getAnswersJson()); // chưa có đáp án
        assertEquals(QuestionTypeCatalog.byCode("I-N1").orElseThrow().requiredCount(), a.getTotal()); // total = số câu chuẩn (4)
    }

    @Test @DisplayName("UTC01 UTCID02 N: dạng nhóm dùng chung đoạn văn → mỗi nhóm được lấy trọn vẹn")
    void UTC01_UTCID02_groupedTypeKeepsWholeGroups() {
        PracticeAttempt a = practice.start(LEARNER, EMAIL, "I-N8", 0); // bắt đầu dạng nhóm I-N8
        List<Long> ids = Arrays.stream(a.getQuestionIds().split(",")).map(Long::valueOf).toList(); // danh sách id câu của lượt
        Map<Long, Long> groupOf = new HashMap<>(); // id câu → id nhóm
        questions.findAllById(ids).forEach(q -> groupOf.put(q.getId(), q.getGroup().getId())); // tra nhóm của từng câu
        Map<Long, Long> perGroup = new HashMap<>(); // id nhóm → số câu được chọn
        ids.forEach(id -> perGroup.merge(groupOf.get(id), 1L, Long::sum)); // đếm số câu mỗi nhóm
        assertTrue(perGroup.values().stream().allMatch(c -> c == 2), "Mỗi nhóm phải có đủ 2 câu"); // không nhóm nào bị cắt đôi
    }

    @Test @DisplayName("UTC01 UTCID03 N: đang có lượt dở (đã trả lời 1 câu) → lượt mới không trùng câu với lượt dở")
    void UTC01_UTCID03_newAttemptSkipsQuestionsOfUnfinishedAttempt() {
        PracticeAttempt pending = practice.start(LEARNER, EMAIL, "I-N1", 0); // lượt dở thứ nhất
        String firstId = pending.getQuestionIds().split(",")[0]; // id câu đầu tiên
        practice.save(LEARNER, pending.getId(), Map.of(firstId, "1"), List.of(), 5); // lưu 1 đáp án → lượt dở có hoạt động
        PracticeAttempt next = practice.start(LEARNER, EMAIL, "I-N1", 0); // bắt đầu lượt mới
        Set<String> old = new HashSet<>(Arrays.asList(pending.getQuestionIds().split(","))); // câu của lượt dở
        assertTrue(Arrays.stream(next.getQuestionIds().split(",")).noneMatch(old::contains)); // lượt mới không chứa câu nào của lượt dở
    }

    @Test @DisplayName("UTC01 UTCID04 B: đã làm hết câu của dạng (6 lượt đã nộp) → vẫn tạo lượt đủ số câu chuẩn (dùng lại nhóm đã làm)")
    void UTC01_UTCID04_allQuestionsSeenStillCreatesAttempt() {
        for (int i = 0; i < 6; i++) { // nộp 6 lượt để mọi câu đều đã gặp
            PracticeAttempt done = practice.start(LEARNER, EMAIL, "I-N1", 0); // bắt đầu
            practice.submit(LEARNER, done.getId(), Map.of()); // nộp ngay
        }
        PracticeAttempt a = practice.start(LEARNER, EMAIL, "I-N1", 0); // lượt thứ 7
        assertNull(a.getCompletedAt()); // lượt mới chưa nộp
        assertEquals("{}", a.getAnswersJson()); // chưa có đáp án
        assertEquals(4, a.getTotal()); // vẫn đủ 4 câu chuẩn
    }

    @Test @DisplayName("UTC01 UTCID05 A: userId null (khách chưa đăng nhập) → IllegalArgumentException")
    void UTC01_UTCID05_nullUserIsRejected() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> practice.start(null, null, "I-N1", 0)); // gọi với userId null
        assertEquals("Vui lòng đăng nhập để luyện tập.", e.getMessage()); // đúng thông báo của hệ thống
    }

    @Test @DisplayName("UTC01 UTCID06 A: dạng Viết → IllegalArgumentException")
    void UTC01_UTCID06_writingTypeIsRejected() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> practice.start(LEARNER, EMAIL, "II-V1", 0)); // II-V1 = câu 51
        assertEquals("Dạng Viết được làm trong khu vực luyện Viết.", e.getMessage()); // thông báo đúng
    }

    @Test @DisplayName("UTC01 UTCID07 A: mã dạng không có trong catalog → IllegalArgumentException")
    void UTC01_UTCID07_unknownTypeIsRejected() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> practice.start(LEARNER, EMAIL, "I-N99", 0)); // mã không tồn tại
        assertEquals("Dạng câu không hợp lệ: I-N99", e.getMessage()); // thông báo kèm mã
    }

    @Test @DisplayName("UTC01 UTCID08 B: mã dạng rỗng → IllegalArgumentException")
    void UTC01_UTCID08_emptyTypeIsRejected() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> practice.start(LEARNER, EMAIL, "", 0)); // mã rỗng
        assertEquals("Dạng câu không hợp lệ: ", e.getMessage()); // thông báo với mã rỗng
    }

    @Test @DisplayName("UTC01 UTCID09 A: dạng TOPIK II chưa có câu ACTIVE → IllegalStateException")
    void UTC01_UTCID09_typeWithoutActiveQuestions() {
        String code = QuestionTypeCatalog.forTrack(Track.TOPIK_II).get(0).code(); // dạng TOPIK II đầu tiên (chưa nạp câu nào)
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> practice.start(LEARNER, EMAIL, code, 0)); // gọi hàm
        assertTrue(e.getMessage().startsWith("Ngân hàng câu hỏi chưa có câu hỏi đang hoạt động cho dạng")); // đầu thông báo đúng
    }

    @Test @DisplayName("UTC01 UTCID10 B: questionCount 999 (nhiều hơn ngân hàng) → total = số câu ACTIVE của dạng")
    void UTC01_UTCID10_countLargerThanBankTakesAll() {
        PracticeAttempt a = practice.start(LEARNER, EMAIL, "I-N1", 999); // xin 999 câu
        List<Question> pool = questions.findPracticeCandidates(Track.TOPIK_I, com.hottopik.entity.exam.Skill.LISTENING, List.of(1, 2, 3, 4)); // câu ACTIVE của dạng I-N1
        assertEquals(pool.size(), a.getTotal()); // lấy hết 8 câu đang có
    }

    @Test @DisplayName("UTC01 UTCID11 A: chỉ còn 3 câu I-N1 hợp lệ; câu ẩn (HIDDEN), câu thuộc nguồn DRAFT và câu đánh giá đầu vào (ASSESSMENT) không được dùng → IllegalStateException")
    void UTC01_UTCID11_hiddenDraftAndAssessmentQuestionsAreExcluded() {
        List<Question> bank = questions.findPracticeCandidates(Track.TOPIK_I, com.hottopik.entity.exam.Skill.LISTENING, List.of(1, 2, 3, 4)); // 8 câu I-N1 đang hợp lệ
        for (int i = 3; i < bank.size(); i++) { bank.get(i).setStatus(com.hottopik.entity.exam.QuestionStatus.HIDDEN); questions.save(bank.get(i)); } // ẩn hết, chỉ giữ 3 câu
        com.hottopik.entity.exam.ExamSource draft = activeSource(Track.TOPIK_I); // nguồn sẽ chuyển DRAFT
        question(draft, group(draft, "I-N1", com.hottopik.entity.exam.Skill.LISTENING, 1), "I-N1", com.hottopik.entity.exam.Skill.LISTENING, 4, 2, com.hottopik.entity.exam.QuestionPurpose.PRACTICE); // câu vị trí 4 trong nguồn đó
        draft.setStatus(com.hottopik.entity.exam.SourceStatus.DRAFT); // nguồn chưa kích hoạt
        sources.saveAndFlush(draft); // lưu
        com.hottopik.entity.exam.ExamSource active = activeSource(Track.TOPIK_I); // nguồn ACTIVE
        question(active, group(active, "I-N1", com.hottopik.entity.exam.Skill.LISTENING, 1), "I-N1", com.hottopik.entity.exam.Skill.LISTENING, 4, 2, com.hottopik.entity.exam.QuestionPurpose.ASSESSMENT); // câu dành cho bài kiểm tra đầu vào
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> practice.start(LEARNER, EMAIL, "I-N1", 0)); // chỉ 3/4 câu → không đủ bài
        assertEquals("Dạng câu này hiện chưa có bài luyện đầy đủ. Bạn có thể chọn dạng câu khác.", e.getMessage()); // thông báo
    }
}
