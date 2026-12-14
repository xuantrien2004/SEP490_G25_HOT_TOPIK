package com.hottopik.controller;

import com.hottopik.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC41 – Temporarily Lock Student Account (OperationPortalController.lockLearner & UserService.lockUserTemporarily).
 */
class Utc41LockStudentAccountTest extends VinhthTestSupport {

    @Test
    @DisplayName("UTC41 UTCID01 N: khóa tạm thời học viên ACTIVE với số ngày và lý do hợp lệ → LOCKED, lưu hạn khóa, lý do & audit log")
    void UTC41_UTCID01_lockActiveStudentTemporarily() throws Exception {
        User student = createDbUser("Học viên UTC41", "utc41_active@test.com", "Pass@123", "STUDENT", "ACTIVE", "0901112233");

        mvc.perform(post("/operation/users/lock")
                        .session(opManagerSession())
                        .param("userId", String.valueOf(student.getId()))
                        .param("lockType", "TEMPORARY")
                        .param("days", "7")
                        .param("reason", "Spam nội dung bình luận"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("LOCKED"))
                .andExpect(jsonPath("$.lockReason").value("Spam nội dung bình luận"))
                .andExpect(jsonPath("$.lockedUntil").isNotEmpty());

        User locked = userRepository.findById(student.getId()).orElseThrow();
        assertEquals("LOCKED", locked.getStatus());
        assertEquals("Spam nội dung bình luận", locked.getLockReason());
        assertNotNull(locked.getLockedUntil());
        assertTrue(adminSystemService.getAuditLogs().stream()
                .anyMatch(l -> "LOCK_LEARNER_TEMP".equals(l.getAction()) && l.getDetails().contains("utc41_active@test.com")));
    }

    @Test
    @DisplayName("UTC41 UTCID02 A: studentId không tồn tại → trả success=false, từ chối thao tác")
    void UTC41_UTCID02_nonExistingStudentRejected() throws Exception {
        mvc.perform(post("/operation/users/lock")
                        .session(opManagerSession())
                        .param("userId", "999999")
                        .param("lockType", "TEMPORARY")
                        .param("days", "7")
                        .param("reason", "Vi phạm quy định"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Không tìm thấy học viên tương ứng."));
    }

    @Test
    @DisplayName("UTC41 UTCID03 B: reason rỗng/chỉ có khoảng trắng → HTTP 400 từ chối yêu cầu")
    void UTC41_UTCID03_emptyReasonRejected() throws Exception {
        User student = createDbUser("Học viên UTC41 Reason", "utc41_emptyreason@test.com", "Pass@123", "STUDENT", "ACTIVE", null);

        mvc.perform(post("/operation/users/lock")
                        .session(opManagerSession())
                        .param("userId", String.valueOf(student.getId()))
                        .param("lockType", "TEMPORARY")
                        .param("days", "7")
                        .param("reason", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Vui lòng nhập lý do khóa tài khoản học viên."));

        User unchanged = userRepository.findById(student.getId()).orElseThrow();
        assertEquals("ACTIVE", unchanged.getStatus());
    }

    @Test
    @DisplayName("UTC41 UTCID04 B: duration <= 0 → hệ thống thực tế mặc định khóa 7 ngày theo logic controller/service")
    void UTC41_UTCID04_nonPositiveDurationDefaultsTo7Days() throws Exception {
        User student = createDbUser("Học viên UTC41 Days", "utc41_days0@test.com", "Pass@123", "STUDENT", "ACTIVE", null);

        mvc.perform(post("/operation/users/lock")
                        .session(opManagerSession())
                        .param("userId", String.valueOf(student.getId()))
                        .param("lockType", "TEMPORARY")
                        .param("days", "0")
                        .param("reason", "Kiểm tra biên duration <= 0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("LOCKED"))
                .andExpect(jsonPath("$.message", containsString("7 ngày")));

        User locked = userRepository.findById(student.getId()).orElseThrow();
        assertEquals("LOCKED", locked.getStatus());
        assertNotNull(locked.getLockedUntil());
    }
}

