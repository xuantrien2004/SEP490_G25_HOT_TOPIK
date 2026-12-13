package com.hottopik.service.exam;

import com.hottopik.dto.UserDTO;
import com.hottopik.entity.exam.*;
import com.hottopik.repository.exam.ExamAttemptRepository;
import com.hottopik.repository.exam.ExamRepository;
import com.hottopik.util.AuthHelper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Real service boundaries and detached entities reproduce the supplied template exception.
// Học viên trong các test này là VIP: giới hạn Free (1 Full Mock mỗi cấp) được kiểm tra riêng.
@SpringBootTest(properties = {"spring.jpa.open-in-view=false", "logging.level.org.hibernate.SQL=WARN"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ExamLibraryRegressionTest {
    private static final Actor CM = new Actor("Content Manager", Actor.ROLE_CONTENT);
    private static final AtomicInteger VARIANT = new AtomicInteger(2000);
    @Autowired ExamImportService imports;
    @Autowired ExamComposerService composer;
    @Autowired ExamRepository exams;
    @Autowired ExamAttemptRepository attempts;
    @Autowired LearnerExamService learners;
    @Autowired MockMvc mvc;
    @Autowired PlatformTransactionManager transactions;

    private UserDTO user(long id, String role) {
        UserDTO user = new UserDTO();
        user.setId(id);
        user.setEmail("exam-" + id + "@example.com");
        user.setFullName("Người kiểm thử");
        user.setRole(role);
        user.setVip(true); // các test này kiểm tra lượt làm / mini test, không kiểm tra giới hạn tài khoản Free
        return user;
    }

    private ExamSource source(Track track) {
        return imports.createSource(new ExamImportService.SourceForm("Đề kiểm tra " + UUID.randomUUID(), track,
                2026, null, null, false, "Đề nội bộ", null), CM);
    }

    private Exam full(Track track) throws Exception {
        ExamSource source = source(track);
        SampleExamFactory.Sample sample = SampleExamFactory.full(track, VARIANT.incrementAndGet());
        List<MultipartFile> media = new ArrayList<>();
        for (String name : sample.audioFiles()) media.add(new MockMultipartFile("files", name, "audio/mpeg", SampleExamFactory.fakeMp3()));
        for (String name : sample.imageFiles()) media.add(new MockMultipartFile("files", name, "image/png", SampleExamFactory.fakePng()));
        imports.uploadMedia(source.getId(), media, CM);
        imports.uploadExcel(source.getId(), new MockMultipartFile("file", "de.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", sample.excel()), CM);
        return composer.get(imports.activate(source.getId(), CM).examId());
    }

    private void publish(Exam exam) {
        composer.submitForPublish(exam.getId(), CM);
        assertEquals(ExamStatus.PUBLISHED, composer.get(exam.getId()).getStatus());
    }

    @Test
    void fullAndGeneratedMinisKeepIndependentProgressAndHistory() throws Exception {
        Exam full = full(Track.TOPIK_II);
        publish(full);
        long owner = 819;
        List<Exam> minis = composer.children(full.getId());
        ExamAttempt fullAttempt = learners.start(owner, full.getId(), false, true);
        // Trả lời 1 câu trước khi "Lưu và thoát": lượt chưa làm câu nào sẽ bị xoá thay vì lưu "Đang làm dở"
        String firstKey = learners.play(owner, fullAttempt.getId()).questions().get(0).key();
        learners.save(owner, fullAttempt.getId(), Map.of(firstKey, "1"), true, false);
        for (Exam mini : minis) {
            var card = learners.library(owner, true).get("II").get(mini.getKind().name().toLowerCase(Locale.ROOT))
                    .stream().filter(c -> c.id().equals(mini.getId())).findFirst().orElseThrow();
            assertFalse(card.inProgress(), "Mini must not inherit the full mock attempt");
            assertFalse(card.isDone());
        }
        String html = mvc.perform(get("/de-thi").sessionAttr(AuthHelper.SESSION_KEY, user(owner, "STUDENT")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int dataStart = html.indexOf("const examsData = ") + "const examsData = ".length();
        var browserData = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(html.substring(dataStart, html.indexOf(';', dataStart))).path("II");
        for (Exam child : minis) {
            var browserCard = java.util.stream.StreamSupport.stream(
                            browserData.path(child.getKind().name().toLowerCase(Locale.ROOT)).spliterator(), false)
                    .filter(c -> c.path("id").asLong() == child.getId()).findFirst().orElseThrow();
            assertFalse(browserCard.path("inProgress").asBoolean());
            assertEquals("/exam/" + child.getId() + "/start", browserCard.path("primaryUrl").asText());
        }
        Exam mini = minis.get(0);
        ExamAttempt miniAttempt = learners.start(owner, mini.getId(), false, true);
        assertNotEquals(fullAttempt.getId(), miniAttempt.getId());
        assertEquals(mini.getId(), miniAttempt.getExam().getId());
        learners.save(owner, miniAttempt.getId(), Map.of(), false, true);
        assertEquals(1, learners.result(owner, miniAttempt.getId()).history().size());
        assertTrue(learners.library(owner, true).get("II").get("full").stream()
                .filter(c -> c.id().equals(full.getId())).findFirst().orElseThrow().inProgress());
        assertEquals(fullAttempt.getId(), learners.start(owner, full.getId(), false, true).getId());
        // Full Mock nộp theo từng phần (Nghe → Đọc → Viết): mỗi lần nộp chuyển sang phần kế tiếp cho tới khi hoàn tất
        for (int i = 0; i < 3 && attempts.findById(fullAttempt.getId()).orElseThrow().getCompletedAt() == null; i++)
            learners.save(owner, fullAttempt.getId(), Map.of(), false, true);
        assertEquals(1, learners.result(owner, fullAttempt.getId()).history().size());
        learners.start(owner, mini.getId(), true, true);
        assertFalse(learners.library(owner, true).get("II").get("full").stream()
                .filter(c -> c.id().equals(full.getId())).findFirst().orElseThrow().inProgress());
    }

    @Test
    void fullMockAndItsMinisRenderAfterTheHibernateSessionCloses() throws Exception {
        Exam full = full(Track.TOPIK_II);
        List<Exam> minis = composer.children(full.getId());
        assertEquals(3, minis.size());
        assertTrue(minis.stream().allMatch(e -> e.getStatus() == ExamStatus.DRAFT));
        for (Exam mini : minis) {
            Exam loaded = composer.get(mini.getId());
            assertTrue(MiniTestSelector.fromParent(loaded, composer.get(full.getId()))); // Mini lấy đúng câu của đề gốc
            if (mini.getKind() != ExamKind.WRITING) assertEquals(50, mini.questionCount()); // Mini = toàn bộ phần thi (TOPIK II: 50 câu)
            mvc.perform(get("/content/exams/{id}", mini.getId()).sessionAttr(AuthHelper.SESSION_KEY, user(2, Actor.ROLE_CONTENT)))
                    .andExpect(status().isOk());
        }
        publish(full);
        mvc.perform(get("/content/exams/{id}", full.getId()).sessionAttr(AuthHelper.SESSION_KEY, user(2, Actor.ROLE_CONTENT)))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Mini Test tự sinh")));
        assertEquals(3, composer.children(full.getId()).size());
        assertTrue(composer.children(full.getId()).stream().allMatch(e -> e.getStatus() == ExamStatus.PUBLISHED));
    }

    @Test
    void readingOnlyFullMockPublishesItsFiftyQuestionMiniToTheLearnerLibrary() throws Exception {
        ExamSource source = source(Track.TOPIK_II);
        imports.startManual(source.getId(), CM);
        for (int no = 1; no <= 50; no++) {
            imports.saveCard(source.getId(), new ExamImportService.CardForm(null, "TPL2-REA-01",
                    null, null, "지문 " + source.getId() + " " + no, null, null,
                    List.of("질문 " + no), List.of("가"), List.of("나"), List.of("다"), List.of("라"),
                    List.of("2"), List.of("Giải thích " + no), null, null, null, null, null, null, List.of(no)), CM);
        }
        Exam full = composer.get(imports.activate(source.getId(), CM).examId());
        List<Exam> children = composer.children(full.getId());
        assertEquals(1, children.size());
        Exam mini = children.get(0);
        assertEquals(ExamKind.READING, mini.getKind());
        assertEquals(50, mini.questionCount());
        assertTrue(learners.library(820L, true).get("II").get("reading").stream().noneMatch(c -> c.id().equals(mini.getId())));

        composer.publishDirectly(full.getId(), CM);
        assertEquals(ExamStatus.PUBLISHED, composer.get(mini.getId()).getStatus());
        var library = learners.library(820L, true).get("II");
        assertTrue(library.get("full").stream().anyMatch(c -> c.id().equals(full.getId())));
        var card = library.get("reading").stream().filter(c -> c.id().equals(mini.getId())).findFirst().orElseThrow();
        assertTrue(card.sub().contains("50 câu"));
        assertEquals("/exam/" + mini.getId() + "/start", card.primaryUrl());
        String html = mvc.perform(get("/de-thi").sessionAttr(AuthHelper.SESSION_KEY, user(820L, "STUDENT")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        int dataStart = html.indexOf("const examsData = ") + "const examsData = ".length();
        var browserMinis = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(html.substring(dataStart, html.indexOf(';', dataStart))).path("II").path("reading");
        assertTrue(java.util.stream.StreamSupport.stream(browserMinis.spliterator(), false)
                .anyMatch(c -> c.path("id").asLong() == mini.getId()));
        var attempt = learners.start(820L, mini.getId(), false, true);
        assertEquals(50, learners.play(820L, attempt.getId()).questions().size());
    }

    @Test
    void readingOnlyManualPaperCreatesFullReadingMiniAndBackfillsOnce() {
        ExamSource source = source(Track.TOPIK_I);
        imports.startManual(source.getId(), CM);
        for (int no = 31; no <= 70; no++) {
            imports.saveCard(source.getId(), new ExamImportService.CardForm(null, "TPL1-REA-01",
                    null, null, "지문 " + source.getId() + " " + no, null, null,
                    List.of("질문 " + no), List.of("가"), List.of("나"), List.of("다"), List.of("라"),
                    List.of("2"), List.of("Giải thích " + no), null, null, null, null, null, null, List.of(no)), CM);
        }
        Exam full = composer.get(imports.activate(source.getId(), CM).examId());
        Exam mini = composer.children(full.getId()).get(0);
        assertEquals(ExamKind.READING, mini.getKind());
        assertEquals(40, mini.questionCount()); // Mini Đọc = toàn bộ 40 câu Đọc của đề gốc
        assertEquals(full.getReadingMinutes(), mini.totalMinutes()); // cùng thời gian phần Đọc của đề gốc
        assertTrue(MiniTestSelector.fromParent(composer.get(mini.getId()), composer.get(full.getId()))); // câu lấy đúng từ đề gốc
        assertTrue(learners.library(810L, true).get("I").get("reading").stream().noneMatch(c -> c.id().equals(mini.getId())));
        exams.deleteById(mini.getId()); // Reproduce an older activated source without a generated child.
        composer.synchronizeExistingMinis();
        Exam recovered = composer.children(full.getId()).get(0);
        composer.synchronizeExistingMinis();
        assertEquals(List.of(recovered.getId()), composer.children(full.getId()).stream().map(Exam::getId).toList());
        publish(full);
        assertTrue(learners.library(810L, true).get("I").get("reading").stream().anyMatch(c -> c.id().equals(recovered.getId())));
    }

    @Test
    void learnerCanStartSaveResumeSubmitReviewAndRetryWithPrivatePersistedHistory() throws Exception {
        Exam full = full(Track.TOPIK_I);
        publish(full);
        long owner = 811;
        UserDTO learner = user(owner, "STUDENT");
        mvc.perform(post("/exam/{id}/start", full.getId())).andExpect(redirectedUrl("/login"));
        String redirect = mvc.perform(post("/exam/{id}/start", full.getId()).sessionAttr(AuthHelper.SESSION_KEY, learner))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        long id = Long.parseLong(redirect.substring(redirect.lastIndexOf('/') + 1));
        LearnerExamService.Paper play = learners.play(owner, id);
        assertTrue(play.questions().stream().allMatch(q -> q.answer() == null && q.explanation() == null && q.script() == null));
        mvc.perform(get("/lam-bai/{id}", id).sessionAttr(AuthHelper.SESSION_KEY, learner))
                .andExpect(status().isOk()).andExpect(content().string(not(containsString("Đáp án dựa vào chi tiết"))));
        ExamItem first = full.getItems().get(0);
        String key = "q" + first.getId();
        String correct = Integer.toString(first.getQuestion().getAnswerIndex());
        mvc.perform(post("/exam/attempt/{id}/check/{key}", id, key).sessionAttr(AuthHelper.SESSION_KEY, learner)
                        .param("selected", correct))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.answer").value(first.getQuestion().getAnswerIndex()));
        mvc.perform(post("/exam/attempt/{id}/check/{key}", id, key).sessionAttr(AuthHelper.SESSION_KEY, user(812, "STUDENT"))
                        .param("selected", correct)).andExpect(status().isNotFound());
        mvc.perform(post("/exam/attempt/{id}/check/q999999", id).sessionAttr(AuthHelper.SESSION_KEY, learner)
                        .param("selected", correct)).andExpect(status().isNotFound());
        mvc.perform(post("/exam/attempt/{id}/check/{key}", id, key).sessionAttr(AuthHelper.SESSION_KEY, learner)
                        .param("selected", "5")).andExpect(status().isBadRequest());
        assertEquals(correct, CheckedAnswers.read(attempts.findById(id).orElseThrow().getCheckedAnswersJson()).get(key), "Checking locks the selected answer");
        assertEquals(0, attempts.findById(id).orElseThrow().getCorrect(), "Checking does not finish or grade the attempt");
        mvc.perform(post("/exam/attempt/{id}/save", id).sessionAttr(AuthHelper.SESSION_KEY, learner)
                        .param(key, correct).param("q999999", "1").param("score", "999"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.completed").value(false));
        assertFalse(attempts.findById(id).orElseThrow().getAnswersJson().contains("999"));
        mvc.perform(post("/exam/attempt/{id}/pause", id).sessionAttr(AuthHelper.SESSION_KEY, learner).param(key, correct))
                .andExpect(redirectedUrl("/exam?track=I&kind=full"));
        assertNull(attempts.findById(id).orElseThrow().getLastActiveAt());
        assertTrue(learners.library(owner, true).get("I").get("full").stream().filter(c -> c.id().equals(full.getId())).findFirst().orElseThrow().inProgress());
        assertEquals(id, learners.start(owner, full.getId(), false, true).getId());
        assertEquals(correct, learners.play(owner, id).questions().stream().filter(q -> q.key().equals(key)).findFirst().orElseThrow().selected());
        Map<String, String> answers = full.getItems().stream().collect(Collectors.toMap(i -> "q" + i.getId(), i -> Integer.toString(i.getQuestion().getAnswerIndex())));
        answers.put(key, correct.equals("1") ? "2" : "1");
        learners.save(owner, id, answers, false, true);
        learners.save(owner, id, Map.of(key, correct), false, true); // Repeat submission must not change a result.
        assertEquals(full.getItems().size(), learners.result(owner, id).attempt().getCorrect(), "The checked answer cannot be overwritten by later form data");
        mvc.perform(get("/exam").sessionAttr(AuthHelper.SESSION_KEY, learner))
                .andExpect(status().isOk()).andExpect(content().string(containsString("\"isDone\":true")));
        mvc.perform(get("/ket-qua/{id}", id).sessionAttr(AuthHelper.SESSION_KEY, learner))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Đáp án dựa vào chi tiết")))
                .andExpect(content().string(containsString("Bạn chọn"))).andExpect(content().string(containsString("Lịch sử làm đề này")));
        mvc.perform(get("/ket-qua/{id}", id).sessionAttr(AuthHelper.SESSION_KEY, user(812, "STUDENT"))).andExpect(status().isNotFound());
        mvc.perform(post("/exam/attempt/{id}/save", id).param(key, "1")).andExpect(status().isUnauthorized());
        ExamAttempt retry = learners.start(owner, full.getId(), true, true);
        assertNotEquals(id, retry.getId());
        assertEquals(play.questions().stream().map(LearnerExamService.QuestionView::key).toList(),
                learners.play(owner, retry.getId()).questions().stream().map(LearnerExamService.QuestionView::key).toList());
        assertEquals(1, learners.result(owner, id).history().size());
        mvc.perform(get("/exam").sessionAttr(AuthHelper.SESSION_KEY, learner))
                .andExpect(status().isOk()).andExpect(content().string(not(containsString("ATT-MOCK"))))
                .andExpect(content().string(containsString("Hiện chưa có đề")));
    }

    @Test
    void writingChartsAndAnswersPersistWithoutFakeEssayScoresAndTimersCannotBeExtended() throws Exception {
        Exam full = full(Track.TOPIK_II);
        publish(full);
        long owner = 813;
        Exam writing = composer.children(full.getId()).stream().filter(e -> e.getKind() == ExamKind.WRITING).findFirst().orElseThrow();
        ExamAttempt attempt = learners.start(owner, writing.getId(), false, true);
        LearnerExamService.Paper paper = learners.play(owner, attempt.getId());
        assertEquals(4, paper.writing().size());
        assertFalse(paper.writing().get(2).chart().isEmpty());
        assertTrue(paper.writing().stream().allMatch(q -> q.modelAnswer() == null));
        mvc.perform(get("/lam-bai/{id}", attempt.getId()).sessionAttr(AuthHelper.SESSION_KEY, user(owner, "STUDENT")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("2015")))
                .andExpect(content().string(not(containsString("조사 결과 1인 가구 비율"))));
        String key = paper.writing().get(0).key();
        String text = "㉠: 신청하세요\n㉡: 감사합니다";
        learners.save(owner, attempt.getId(), Map.of(key, text), true, false);
        assertEquals(text, learners.play(owner, attempt.getId()).writing().get(0).selected());
        ExamAttempt running = attempts.findById(attempt.getId()).orElseThrow();
        running.setLastActiveAt(LocalDateTime.now().minusSeconds(30));
        running.setRemainingSeconds(20);
        attempts.saveAndFlush(running);
        learners.save(owner, attempt.getId(), Map.of(key, "Đổi sau khi hết giờ"), false, true);
        LearnerExamService.Paper result = learners.result(owner, attempt.getId());
        assertEquals(0, result.attempt().getRemainingSeconds());
        assertEquals(text, result.writing().get(0).selected());
        assertNotNull(result.writing().get(0).modelAnswer());
        mvc.perform(get("/ket-qua/{id}", attempt.getId()).sessionAttr(AuthHelper.SESSION_KEY, user(owner, "STUDENT")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("신청하세요"))); // trang kết quả hiện bài Viết đã lưu (điểm AI chỉ mang tính tham khảo)
        mvc.perform(get("/exam/media/{source}/{filename}", full.getSource().getId(), "v" + VARIANT.get() + "_L1.mp3")
                        .sessionAttr(AuthHelper.SESSION_KEY, user(owner, "STUDENT"))).andExpect(status().isOk());
    }

    @Test
    void fullSectionMiniIsKeptAndAttemptedMiniKeepsItsQuestionSlots() throws Exception {
        Exam full = full(Track.TOPIK_I);
        publish(full);
        Long miniId = composer.children(full.getId()).stream().filter(e -> e.getKind() == ExamKind.READING)
                .findFirst().orElseThrow().getId();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            Exam legacy = composer.get(miniId);
            legacy.getItems().clear();
            exams.flush();
            for (ExamItem item : composer.get(full.getId()).getItems()) {
                if (item.getSection() == Skill.READING) legacy.getItems().add(new ExamItem(legacy,
                        item.getSection(), item.getNo(), item.getTypeCode(), item.getQuestion()));
            }
            legacy.setReadingMinutes(60);
        });
        assertEquals(40, composer.get(miniId).questionCount());
        composer.synchronizeExistingMinis();
        assertEquals(40, composer.get(miniId).questionCount()); // Mini Đọc đã đúng toàn bộ phần Đọc nên không bị dựng lại
        ExamAttempt attempt = learners.start(814L, miniId, false, true);
        List<String> before = learners.play(814L, attempt.getId()).questions().stream().map(LearnerExamService.QuestionView::key).toList();
        composer.synchronizeExistingMinis();
        assertEquals(before, learners.play(814L, attempt.getId()).questions().stream().map(LearnerExamService.QuestionView::key).toList());
    }

    @Test
    void deletingADraftAlsoRemovesItsGeneratedDraftMinisAndKeepsTheBank() throws Exception {
        Exam full = full(Track.TOPIK_I);
        Long sourceId = full.getSource().getId();
        List<Long> children = composer.children(full.getId()).stream().map(Exam::getId).toList();
        assertEquals(2, children.size());
        composer.deleteDraft(full.getId(), CM);
        assertFalse(exams.existsById(full.getId()));
        assertTrue(children.stream().noneMatch(exams::existsById));
        assertEquals(70, imports.questionsOf(sourceId).size());
    }
}
