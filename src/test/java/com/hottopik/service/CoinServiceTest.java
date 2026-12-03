package com.hottopik.service;

import com.hottopik.dto.UserDTO;
import com.hottopik.entity.CoinTransaction;
import com.hottopik.entity.User;
import com.hottopik.entity.exam.*;
import com.hottopik.repository.CoinTransactionRepository;
import com.hottopik.repository.UserRepository;
import com.hottopik.repository.UserUnlockedExamRepository;
import com.hottopik.repository.exam.ExamRepository;
import com.hottopik.repository.exam.QuestionGroupRepository;
import com.hottopik.repository.exam.QuestionRepository;
import com.hottopik.service.exam.ExamDomainException;
import com.hottopik.service.exam.LearnerExamService;
import com.hottopik.util.AuthHelper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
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
class CoinServiceTest {

    @Autowired CoinService coinService;
    @Autowired LearnerQuotaService quotaService;
    @Autowired LearnerExamService examService;
    @Autowired UserRepository userRepository;
    @Autowired CoinTransactionRepository transactionRepository;
    @Autowired UserUnlockedExamRepository unlockedExamRepository;
    @Autowired ExamRepository examRepository;
    @Autowired QuestionGroupRepository groupRepository;
    @Autowired QuestionRepository questionRepository;
    @Autowired MockMvc mvc;

    private User createLearner(int initialCoins, String role) {
        User u = User.builder()
                .email("coin-" + UUID.randomUUID().toString().substring(0, 8) + "@hottopik.vn")
                .passwordHash("hash")
                .displayName("Học viên Xu")
                .role(role)
                .status("ACTIVE")
                .coinBalance(initialCoins)
                .build();
        return userRepository.saveAndFlush(u);
    }

    private UserDTO toDto(User u, boolean vip) {
        UserDTO dto = new UserDTO();
        dto.setId(u.getId());
        dto.setEmail(u.getEmail());
        dto.setFullName(u.getDisplayName());
        dto.setDisplayName(u.getDisplayName());
        dto.setRole("STUDENT");
        dto.setStatus("ACTIVE");
        dto.setVip(vip);
        dto.setCoinBalance(u.getCoinBalance());
        return dto;
    }

    private Exam createPublishedFullExam(Track track, String name, int seqNo) {
        QuestionGroup group = new QuestionGroup();
        group.setTypeCode("RD1");
        group.setSkill(Skill.READING);
        group.setGroupKey("G-" + seqNo + "-" + UUID.randomUUID().toString().substring(0, 5));
        group = groupRepository.saveAndFlush(group);

        Question q = new Question();
        q.setCode("QT" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        q.setTypeCode("RD1");
        q.setTrack(track);
        q.setSkill(Skill.READING);
        q.setOriginalNo(1);
        q.setGroup(group);
        q.setPromptKo("Câu đọc test " + seqNo);
        q.setOption1("A");
        q.setOption2("B");
        q.setOption3("C");
        q.setOption4("D");
        q.setAnswerIndex(1);
        q.setStatus(QuestionStatus.ACTIVE);
        q.setPurpose(QuestionPurpose.EXAM);
        q = questionRepository.saveAndFlush(q);

        Exam exam = new Exam();
        exam.setName(name);
        exam.setCode("EX" + UUID.randomUUID().toString().replace("-", "").substring(0, 10));
        exam.setTrack(track);
        exam.setKind(ExamKind.FULL);
        exam.setSeqNo(seqNo);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setListeningMinutes(40);
        exam.setReadingMinutes(60);
        exam.setWritingMinutes(0);
        exam.getItems().add(new ExamItem(exam, Skill.READING, 1, "RD1", q));
        return examRepository.saveAndFlush(exam);
    }

    @Test
    void earnCoins_idempotencyAndAntiFarmThresholdsAndCaps() {
        User u = createLearner(0, "STUDENT");

        // Daily active +5 Xu once/day
        assertEquals(5, coinService.earnDailyActiveReward(u.getId()));
        assertEquals(0, coinService.earnDailyActiveReward(u.getId()));

        // Practice < 50% answered -> 0 Xu
        assertEquals(0, coinService.earnPracticeReward(u.getId(), 101L, false, 1, 4));
        // Practice >= 50%: +2 free, +3 roadmap; max 5 per day
        assertEquals(2, coinService.earnPracticeReward(u.getId(), 102L, false, 2, 4));
        assertEquals(0, coinService.earnPracticeReward(u.getId(), 102L, false, 2, 4)); // duplicate attemptId
        assertEquals(3, coinService.earnPracticeReward(u.getId(), 103L, true, 4, 4));
        assertEquals(2, coinService.earnPracticeReward(u.getId(), 104L, false, 3, 4));
        assertEquals(2, coinService.earnPracticeReward(u.getId(), 105L, false, 3, 4));
        assertEquals(3, coinService.earnPracticeReward(u.getId(), 106L, true, 3, 4));
        assertEquals(0, coinService.earnPracticeReward(u.getId(), 107L, true, 4, 4)); // cap 5 reached

        // Daily writing +5 Xu once/day
        assertEquals(5, coinService.earnWritingDailyReward(u.getId()));
        assertEquals(0, coinService.earnWritingDailyReward(u.getId()));

        // Report +5 Xu once/reportId
        assertEquals(5, coinService.earnReportReward(u.getId(), 55L, "E0055"));
        assertEquals(0, coinService.earnReportReward(u.getId(), 55L, "E0055"));

        // Exam < 30% -> 0 Xu; FULL >= 30% -> +25 Xu once/exam
        Exam full = createPublishedFullExam(Track.TOPIK_I, "Full Test Reward", 99);
        assertEquals(0, coinService.earnExamReward(u.getId(), full, 0, 10));
        assertEquals(25, coinService.earnExamReward(u.getId(), full, 3, 10));
        assertEquals(0, coinService.earnExamReward(u.getId(), full, 10, 10));

        // Total = 5 + (2 + 3 + 2 + 2 + 3) + 5 + 5 + 25 = 52 Xu
        assertEquals(52, coinService.getBalance(u.getId()));
    }

    @Test
    void freeUserRedemptions_practiceAiAndFullMockUnlock() {
        User free = createLearner(250, "STUDENT");
        UserDTO dto = toDto(free, false);

        Exam firstFull = createPublishedFullExam(Track.TOPIK_I, "Full Mock Free Mac Dinh", 1);
        Exam secondFull = createPublishedFullExam(Track.TOPIK_I, "Full Mock Khoa VIP", 2);
        Long defaultFreeId = examService.getFreeMockExamId(Track.TOPIK_I);
        Long lockTargetId = firstFull.getId().equals(defaultFreeId) ? secondFull.getId() : firstFull.getId();

        // Before unlock: lockTargetId is blocked for Free user
        assertThrows(ExamDomainException.class, () -> examService.start(free.getId(), lockTargetId, false, false));

        // Redeem +1 practice slot (-20 Xu) -> quota increases 3 -> 4
        var pRes = coinService.redeemPracticeSlot(dto);
        assertEquals(230, pRes.newBalance());
        assertEquals(4, quotaService.getPracticeQuota(dto).dailyLimit());

        // Redeem +1 AI writing slot (-35 Xu) -> quota increases 2 -> 3
        var aiRes = coinService.redeemAiWritingSlot(dto);
        assertEquals(195, aiRes.newBalance());
        assertEquals(3, quotaService.getAiWritingQuota(dto, 51).dailyLimit());

        // Free user cannot redeem Mentor review
        assertThrows(IllegalArgumentException.class, () -> coinService.redeemMentorReviewSlot(dto));

        // Unlock locked Full Mock (-150 Xu)
        var unlockRes = coinService.redeemFullMockExam(dto, lockTargetId);
        assertEquals(45, unlockRes.newBalance());
        assertTrue(unlockedExamRepository.existsByUserIdAndExamId(free.getId(), lockTargetId));

        // Unlocked exam is now startable and marked unlocked in library
        ExamAttempt started = examService.start(free.getId(), lockTargetId, false, false);
        assertNotNull(started.getId());
        Map<String, Map<String, List<LearnerExamService.Card>>> lib = examService.library(free.getId(), false);
        LearnerExamService.Card unlockedCard = lib.get("I").get("full").stream()
                .filter(c -> c.id().equals(lockTargetId)).findFirst().orElseThrow();
        assertFalse(unlockedCard.isVipOnly());

        // Not enough coins for another AI slot (45 >= 35 succeeds, then 10 < 35 fails)
        assertEquals(10, coinService.redeemAiWritingSlot(dto).newBalance());
        assertThrows(IllegalArgumentException.class, () -> coinService.redeemAiWritingSlot(dto));
        assertEquals(10, coinService.getBalance(free.getId()));
    }

    @Test
    void vipUserRedemptions_mentorAndAiAllowed_practiceAndFullMockBlocked() {
        User vip = createLearner(150, "STUDENT");
        UserDTO dto = toDto(vip, true);

        var mentorRes = coinService.redeemMentorReviewSlot(dto);
        assertEquals(50, mentorRes.newBalance());
        assertEquals(3, quotaService.getTeacherReviewQuota(dto).weeklyLimit());

        var aiRes = coinService.redeemAiWritingSlot(dto);
        assertEquals(15, aiRes.newBalance());
        assertEquals(21, quotaService.getAiWritingQuota(dto, 53).dailyLimit());

        assertThrows(IllegalArgumentException.class, () -> coinService.redeemPracticeSlot(dto));
        assertThrows(IllegalArgumentException.class, () -> coinService.redeemFullMockExam(dto, 1L));
    }

    @Test
    void coinsPagePaginationAndRedeemEndpointAndProfileSync() throws Exception {
        User u = createLearner(0, "STUDENT");
        // Seed 12 distinct transactions (each >= 5 Xu -> balance = 60)
        for (int i = 1; i <= 12; i++) {
            coinService.earnReportReward(u.getId(), 1000L + i, "Q" + i);
        }
        assertEquals(60, coinService.getBalance(u.getId()));

        UserDTO dto = toDto(u, false);
        dto.setCoinBalance(0); // stale session balance before /xu sync
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(AuthHelper.SESSION_KEY, dto);

        Page<CoinTransaction> page0 = coinService.getTransactionsPage(u.getId(), 0, 10);
        Page<CoinTransaction> page1 = coinService.getTransactionsPage(u.getId(), 1, 10);
        assertEquals(10, page0.getContent().size());
        assertEquals(2, page1.getContent().size());
        assertEquals(2, page0.getTotalPages());

        // GET /xu syncs session & displays page 0
        mvc.perform(get("/xu").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("learner/coins"))
                .andExpect(model().attribute("coinBalance", 60))
                .andExpect(content().string(containsString("Q12")));

        // GET /xu?page=1 shows remaining 2 oldest rows
        mvc.perform(get("/xu").param("page", "1").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Q1")));

        // POST /xu/redeem deducts 20 Xu -> 40 Xu and syncs session
        mvc.perform(post("/xu/redeem").param("item", CoinService.ITEM_PRACTICE_SLOT).session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/xu"))
                .andExpect(flash().attributeExists("coinSuccess"));

        assertEquals(40, ((UserDTO) session.getAttribute(AuthHelper.SESSION_KEY)).getCoinBalance());

        // GET /ho-so renders real 40 Xu instead of static 145 Xu
        mvc.perform(get("/ho-so").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("40 Xu")));
    }
}
