package com.hottopik.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC39 – Load Operation Manager Dashboard (OperationPortalController.dashboard).
 */
class Utc39LoadDashboardTest extends VinhthTestSupport {

    @Test
    @DisplayName("UTC39 UTCID01 N: Operation Manager đăng nhập hợp lệ → hiển thị dashboard với đủ dữ liệu quản trị")
    void UTC39_UTCID01_operationManagerLoadsDashboard() throws Exception {
        mvc.perform(get("/operation").session(opManagerSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("operation/dashboard"))
                .andExpect(model().attributeExists(
                        "currentUser",
                        "pageTitle",
                        "learners",
                        "orders",
                        "packagePrices",
                        "compensationHistory",
                        "reviews",
                        "announcements",
                        "aiBudgets",
                        "auditLogs"
                ));
    }

    @Test
    @DisplayName("UTC39 UTCID02 A: chưa đăng nhập truy cập /operation → redirect về trang /login")
    void UTC39_UTCID02_unauthenticatedRedirectsToLogin() throws Exception {
        mvc.perform(get("/operation"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("UTC39 UTCID03 A: người dùng vai trò khác (Student, Content Manager, Teacher) → bị từ chối quyền truy cập")
    void UTC39_UTCID03_otherRolesAccessDenied() throws Exception {
        mvc.perform(get("/operation").session(learnerSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));

        mvc.perform(get("/operation").session(contentManagerSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));

        mvc.perform(get("/operation").session(teacherSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }
}

