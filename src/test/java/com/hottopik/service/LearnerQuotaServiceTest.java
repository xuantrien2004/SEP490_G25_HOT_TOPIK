package com.hottopik.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hottopik.dto.UserDTO;
import com.hottopik.entity.UserDailyQuota;
import com.hottopik.repository.UserDailyQuotaRepository;
import com.hottopik.repository.WritingSubmissionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LearnerQuotaServiceTest {

    @Mock
    private UserDailyQuotaRepository dailyQuotaRepository;

    @Mock
    private WritingSubmissionRepository writingSubmissionRepository;

    private ObjectMapper json = new ObjectMapper();

    private LearnerQuotaService quotaService;

    @BeforeEach
    void setUp() {
        quotaService = new LearnerQuotaService(dailyQuotaRepository, writingSubmissionRepository, json);
    }

    @Test
    @DisplayName("Học viên Free: Hạn mức luyện tập 3 lần / ngày")
    void testFreePracticeQuota() {
        UserDTO freeUser = new UserDTO();
        freeUser.setId(10L);
        freeUser.setVip(false);

        // Chưa làm lần nào
        when(dailyQuotaRepository.findByUserIdAndUsageDate(eq(10L), any(LocalDate.class)))
                .thenReturn(Optional.empty());

        var quota = quotaService.getPracticeQuota(freeUser);
        assertFalse(quota.isVip());
        assertEquals(3, quota.dailyLimit());
        assertEquals(3, quota.remainingCount());
        assertTrue(quota.canPractice());

        // Đã làm 3 lần -> Bị chặn
        UserDailyQuota usedQuota = new UserDailyQuota(10L, LocalDate.now());
        usedQuota.setPracticeCount(3);
        when(dailyQuotaRepository.findByUserIdAndUsageDate(eq(10L), any(LocalDate.class)))
                .thenReturn(Optional.of(usedQuota));

        var fullQuota = quotaService.getPracticeQuota(freeUser);
        assertEquals(0, fullQuota.remainingCount());
        assertFalse(fullQuota.canPractice());
    }

    @Test
    @DisplayName("Học viên VIP: Luyện tập không giới hạn")
    void testVipPracticeQuota() {
        UserDTO vipUser = new UserDTO();
        vipUser.setId(20L);
        vipUser.setVip(true);

        var quota = quotaService.getPracticeQuota(vipUser);
        assertTrue(quota.isVip());
        assertTrue(quota.canPractice());
        assertEquals(999, quota.remainingCount());
    }

    @Test
    @DisplayName("Học viên Free: AI chỉ chấm câu 51, 52 (2 lần/ngày) và khóa câu 53, 54")
    void testFreeAiWritingQuota() {
        UserDTO freeUser = new UserDTO();
        freeUser.setId(10L);
        freeUser.setVip(false);

        when(dailyQuotaRepository.findByUserIdAndUsageDate(eq(10L), any(LocalDate.class)))
                .thenReturn(Optional.empty());

        // Câu 51: Được phép chấm
        var q51 = quotaService.getAiWritingQuota(freeUser, 51);
        assertTrue(q51.isQuestionAllowed());
        assertTrue(q51.canGrade());
        assertEquals(2, q51.remainingCount());

        // Câu 53: Bị khóa vì không phải VIP
        var q53 = quotaService.getAiWritingQuota(freeUser, 53);
        assertFalse(q53.isQuestionAllowed());
        assertFalse(q53.canGrade());

        // Câu 54: Bị khóa vì không phải VIP
        var q54 = quotaService.getAiWritingQuota(freeUser, 54);
        assertFalse(q54.isQuestionAllowed());
        assertFalse(q54.canGrade());
    }

    @Test
    @DisplayName("Học viên VIP: AI chấm 20 lần/ngày cho mọi câu 51..54")
    void testVipAiWritingQuota() {
        UserDTO vipUser = new UserDTO();
        vipUser.setId(20L);
        vipUser.setVip(true);

        when(dailyQuotaRepository.findByUserIdAndUsageDate(eq(20L), any(LocalDate.class)))
                .thenReturn(Optional.empty());

        var q53 = quotaService.getAiWritingQuota(vipUser, 53);
        assertTrue(q53.isQuestionAllowed());
        assertTrue(q53.canGrade());
        assertEquals(20, q53.dailyLimit());
        assertEquals(20, q53.remainingCount());

        var q54 = quotaService.getAiWritingQuota(vipUser, 54);
        assertTrue(q54.isQuestionAllowed());
        assertTrue(q54.canGrade());
    }

    @Test
    @DisplayName("Học viên Free: Không được gửi bài cho Giáo viên chấm")
    void testFreeTeacherReviewQuota() {
        UserDTO freeUser = new UserDTO();
        freeUser.setId(10L);
        freeUser.setVip(false);

        var quota = quotaService.getTeacherReviewQuota(freeUser);
        assertFalse(quota.canSubmit());
        assertEquals(0, quota.weeklyLimit());
    }

    @Test
    @DisplayName("Học viên VIP: Hạn mức gửi Giáo viên 2 bài / tuần")
    void testVipTeacherReviewQuota() {
        UserDTO vipUser = new UserDTO();
        vipUser.setId(20L);
        vipUser.setVip(true);

        when(writingSubmissionRepository.findByLearnerId(20L)).thenReturn(Collections.emptyList());

        var quota = quotaService.getTeacherReviewQuota(vipUser);
        assertTrue(quota.canSubmit());
        assertEquals(2, quota.weeklyLimit());
        assertEquals(2, quota.remainingCount());
    }
}
