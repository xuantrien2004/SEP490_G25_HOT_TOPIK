package com.hottopik.controller;

import com.hottopik.dto.AuditLogDTO;
import com.hottopik.dto.UserDTO;
import com.hottopik.entity.QuestionReport;
import com.hottopik.entity.User;
import com.hottopik.entity.exam.ExamSource;
import com.hottopik.entity.exam.Question;
import com.hottopik.entity.exam.Track;
import com.hottopik.entity.exam.WritingPrompt;
import com.hottopik.repository.QuestionReportRepository;
import com.hottopik.repository.UserRepository;
import com.hottopik.repository.exam.QuestionRepository;
import com.hottopik.repository.exam.WritingPromptRepository;
import com.hottopik.service.AdminSystemService;
import com.hottopik.service.exam.Actor;
import com.hottopik.service.exam.ExamImportService;
import com.hottopik.service.exam.PlacementRules;
import com.hottopik.util.AuthHelper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ContentAuditLogTest {

    @Autowired MockMvc mvc;
    @Autowired AdminSystemService adminSystemService;
    @Autowired ExamImportService importService;
    @Autowired QuestionRepository questions;
    @Autowired WritingPromptRepository writingPrompts;
    @Autowired QuestionReportRepository reportRepository;
    @Autowired UserRepository users;
    @Autowired jakarta.persistence.EntityManager em;

    private MockHttpSession cmSession() {
        UserDTO cm = new UserDTO();
        cm.setId(99001L);
        cm.setFullName("Lê Thu Hà");
        cm.setEmail("cm-audit@hottopik.vn");
        cm.setRole("ROLE_CONTENT_MANAGER");
        cm.setStatus("ACTIVE");
        MockHttpSession s = new MockHttpSession();
        s.setAttribute(AuthHelper.SESSION_KEY, cm);
        return s;
    }

    @Test
    void examSourcePlacementAndReportResolutionRecordAuditLogsWithTargetUrls() throws Exception {
        MockHttpSession session = cmSession();
        Actor cmActor = new Actor("Lê Thu Hà", Actor.ROLE_CONTENT);

        // 1. Nhập đề mới -> lưu log CREATE_EXAM_SOURCE với URL nguồn đề
        ExamSource src = importService.createSource(new ExamImportService.SourceForm(
                "Đề Audit " + UUID.randomUUID(), Track.TOPIK_II, 2026, 99, 10, false, "Bản quyền nội bộ", null), cmActor);
        importService.startManual(src.getId(), cmActor);
        importService.saveCard(src.getId(), new ExamImportService.CardForm(
                null, "TPL2-REA-01", null, null, "지문 내용", null, null,
                List.of("다음 글의 내용과 같은 것을 고르십시오."), List.of("1번"), List.of("2번"),
                List.of("3번"), List.of("4번"), List.of("1"), List.of("Giải thích"),
                null, null, null, null, null, null, List.of(1)), cmActor);
        importService.saveCard(src.getId(), new ExamImportService.CardForm(
                null, "TPL2-WRI-01", null, null, "안내 ㉠ ㉡", null, null,
                List.of("안내 ㉠ ㉡"), null, null, null, null, null, List.of("Đáp án"),
                List.of("가세요"), List.of("오세요"), null, null, null, null, List.of(51)), cmActor);
        importService.activate(src.getId(), cmActor);
        em.flush();
        em.clear();

        List<AuditLogDTO> cmLogsAfterImport = adminSystemService.getAuditLogsForRole("ROLE_CONTENT_MANAGER");
        assertTrue(cmLogsAfterImport.stream().anyMatch(l ->
                "CREATE_EXAM_SOURCE".equals(l.getAction())
                        && ("/content/sources/" + src.getId()).equals(l.getTargetUrl())));
        assertTrue(cmLogsAfterImport.stream().anyMatch(l ->
                "ACTIVATE_EXAM_SOURCE".equals(l.getAction())
                        && l.getTargetUrl() != null));

        // 2. Chỉnh sửa cấu trúc Đề kiểm tra trình độ -> lưu log UPDATE_PLACEMENT
        var placementPost = post("/content/placement").session(session).param("paper", "TOPIK_I");
        for (Map.Entry<String, Integer> entry : PlacementRules.demo(PlacementRules.Paper.TOPIK_I).entrySet()) {
            placementPost.param(entry.getKey(), entry.getValue().toString());
        }
        mvc.perform(placementPost).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/content/placement"));

        List<AuditLogDTO> cmLogsAfterPlacement = adminSystemService.getAuditLogsForRole("ROLE_CONTENT_MANAGER");
        assertTrue(cmLogsAfterPlacement.stream().anyMatch(l ->
                "UPDATE_PLACEMENT".equals(l.getAction())
                        && "PLACEMENT".equals(l.getTargetEntity())
                        && "/content/placement".equals(l.getTargetUrl())));

        // 3. Xử lý báo lỗi MC & Writing -> lưu cả log sửa câu (trỏ đúng câu) và log RESOLVE_CONTENT_REPORT
        Question q = importService.questionsOf(src.getId()).get(0);
        WritingPrompt w = importService.writingOf(src.getId()).get(0);
        User student = users.save(User.builder()
                .email("stu-" + UUID.randomUUID() + "@example.com")
                .passwordHash("test-only")
                .displayName("Học viên")
                .build());

        QuestionReport mcRep = new QuestionReport();
        mcRep.setUserId(student.getId());
        mcRep.setReporterName("Học viên");
        mcRep.setReporterEmail(student.getEmail());
        mcRep.setQuestionId(q.getId());
        mcRep.setQuestionKind("MC");
        mcRep.setQuestionCode(q.getCode());
        mcRep.setQuestionSummary(q.getPromptKo());
        mcRep.setIssueType("Đáp án");
        mcRep.setDetails("Kiểm tra đáp án");
        mcRep.setStatus("OPEN");
        mcRep = reportRepository.saveAndFlush(mcRep);

        mvc.perform(post("/content/questions/{id}", q.getId()).session(session)
                        .param("promptKo", "Câu đã sửa")
                        .param("opt1", "1번").param("opt2", "2번").param("opt3", "3번").param("opt4", "4번")
                        .param("answer", "1")
                        .param("reason", "Cập nhật theo báo lỗi")
                        .param("reportId", mcRep.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/content?tab=reports"));

        QuestionReport wRep = new QuestionReport();
        wRep.setUserId(student.getId());
        wRep.setReporterName("Học viên");
        wRep.setReporterEmail(student.getEmail());
        wRep.setQuestionId(w.getId());
        wRep.setQuestionKind("WRITING");
        wRep.setQuestionCode(w.getCode());
        wRep.setQuestionSummary(w.getPromptKo());
        wRep.setIssueType("Nội dung");
        wRep.setDetails("Sửa đề viết");
        wRep.setStatus("OPEN");
        wRep = reportRepository.saveAndFlush(wRep);

        mvc.perform(post("/content/reports/{id}/writing", wRep.getId()).session(session)
                        .param("promptKo", w.getPromptKo())
                        .param("modelAnswer", w.getModelAnswer())
                        .param("keys1", "가세요")
                        .param("keys2", "오세요")
                        .param("resolutionNote", "Đã sửa câu viết"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/content?tab=reports"));

        List<AuditLogDTO> finalLogs = adminSystemService.getAuditLogsForRole("ROLE_CONTENT_MANAGER");
        final Long mcRepId = mcRep.getId();
        final Long wRepId = wRep.getId();
        assertTrue(finalLogs.stream().anyMatch(l ->
                "UPDATE_QUESTION".equals(l.getAction())
                        && ("/content/questions?q=" + q.getCode() + "&openQuestionId=" + q.getId()).equals(l.getTargetUrl())));
        assertTrue(finalLogs.stream().anyMatch(l ->
                "RESOLVE_CONTENT_REPORT".equals(l.getAction())
                        && ("/content?tab=reports&reportId=" + mcRepId).equals(l.getTargetUrl())));
        assertTrue(finalLogs.stream().anyMatch(l ->
                "UPDATE_WRITING_QUESTION".equals(l.getAction())
                        && ("/content/questions?q=" + w.getCode() + "&openWritingId=" + w.getId()).equals(l.getTargetUrl())));
        assertTrue(finalLogs.stream().anyMatch(l ->
                "RESOLVE_CONTENT_REPORT".equals(l.getAction())
                        && ("/content?tab=reports&reportId=" + wRepId).equals(l.getTargetUrl())));
    }

    @Test
    void auditLogDashboardPaginatesTenPerPageAndOpensExactQuestionRoute() throws Exception {
        MockHttpSession session = cmSession();
        for (int i = 1; i <= 11; i++) {
            adminSystemService.logAction("Lê Thu Hà", "ROLE_CONTENT_MANAGER", "UPDATE_QUESTION", "QUESTION",
                    "Sửa câu E00" + String.format("%02d", i), "127.0.0.1",
                    "/content/questions?q=E00" + String.format("%02d", i) + "&openQuestionId=" + i);
        }

        mvc.perform(get("/content").param("tab", "audit").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("AUDIT_PAGE_SIZE = 10")))
                .andExpect(content().string(containsString("id=\"auditPaginationBar\"")))
                .andExpect(content().string(containsString("navigateLog(")))
                .andExpect(content().string(containsString("display: none;")));

        mvc.perform(get("/content/questions").param("q", "E0001").param("openQuestionId", "1").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("highlightTargetRow")));
    }
}
