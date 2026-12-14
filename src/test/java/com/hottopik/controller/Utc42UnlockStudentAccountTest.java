package com.hottopik.controller;

import com.hottopik.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC42 – Unlock Student Account (OperationPortalController.unlockLearner & UserService.unlockUser).
 */
class Utc42UnlockStudentAccountTest extends VinhthTestSupport {

    @Test
    @DisplayName("UTC42 UTCID01 N: mở khóa học viên đang LOCKED → chuyển về ACTIVE, trả thông báo thành công & ghi audit log")
    void UTC42_UTCID01_unlockLockedStudentSucceeds() throws Exception {
        User student = createDbUser("Học viên Bị Khóa", "utc42_locked@test.com", "Pass@123", "STUDENT", "LOCKED", null);
        student.setLockedUntil(LocalDateTime.now().plusDays(5));
        student.setLockReason("Tạm khóa test");
        userRepository.saveAndFlush(student);

        mvc.perform(post("/operation/users/unlock")
                        .session(opManagerSession())
                        .param("userId", String.valueOf(student.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.message").value("Đã mở khóa tài khoản học viên utc42_locked@test.com thành công!"));

        User unlocked = userRepository.findById(student.getId()).orElseThrow();
        assertEquals("ACTIVE", unlocked.getStatus());
        assertNull(unlocked.getLockedUntil());
        assertNull(unlocked.getLockReason());
        assertTrue(adminSystemService.getAuditLogs().stream()
                .anyMatch(l -> "UNLOCK_LEARNER".equals(l.getAction()) && l.getDetails().contains("utc42_locked@test.com")));
    }

    @Test
    @DisplayName("UTC42 UTCID02 A: studentId không tồn tại → trả success=false, từ chối mở khóa")
    void UTC42_UTCID02_nonExistingStudentRejected() throws Exception {
        mvc.perform(post("/operation/users/unlock")
                        .session(opManagerSession())
                        .param("userId", "999999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Không tìm thấy học viên."));
    }

    @Test
    @DisplayName("UTC42 UTCID03 B: học viên đang ACTIVE → controller/service hiện tại vẫn trả success=true và giữ trạng thái ACTIVE")
    void UTC42_UTCID03_alreadyActiveStudentHandledGracefully() throws Exception {
        User student = createDbUser("Học viên Active", "utc42_active@test.com", "Pass@123", "STUDENT", "ACTIVE", null);

        mvc.perform(post("/operation/users/unlock")
                        .session(opManagerSession())
                        .param("userId", String.valueOf(student.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        User unchanged = userRepository.findById(student.getId()).orElseThrow();
        assertEquals("ACTIVE", unchanged.getStatus());
    }
}

