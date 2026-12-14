
package com.hottopik.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC55 – Verify Administrator Access to Account Management Dashboard
 * (AdminController.adminDashboard).
 */
class Utc55GetAdminDashboardTest extends VinhthTestSupport {

    /**
     * UTCID01 - Normal
     * Administrator truy cập Dashboard thành công.
     */
    @Test
    @DisplayName("UTC55 UTCID01 N: Administrator đăng nhập hợp lệ → hiển thị admin/dashboard với đầy đủ dữ liệu")
    void UTC55_UTCID01_adminLoadsDashboard() throws Exception {

        mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/dashboard"))
                .andExpect(model().attributeExists(
                        "currentUser",
                        "pageTitle",
                        "staffUsers",
                        "auditLogs"
                ));
    }

    /**
     * UTCID02 - Abnormal
     * Staff (Content Manager, Operation Manager, Teacher)
     * không được phép truy cập Admin Dashboard.
     */
    @Test
    @DisplayName("UTC55 UTCID02 A: Staff (Content/Operation/Teacher) truy cập /admin → bị từ chối quyền")
    void UTC55_UTCID02_staffRoleAccessDenied() throws Exception {

        mvc.perform(get("/admin").session(contentManagerSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));

        mvc.perform(get("/admin").session(opManagerSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));

        mvc.perform(get("/admin").session(teacherSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    /**
     * UTCID03 - Abnormal
     * Customer không được phép truy cập Admin Dashboard.
     */
    @Test
    @DisplayName("UTC55 UTCID03 A: Customer truy cập /admin → bị từ chối quyền")
    void UTC55_UTCID03_customerRoleAccessDenied() throws Exception {

        mvc.perform(get("/admin").session(learnerSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    /**
     * UTCID04 - Abnormal
     * Guest chưa đăng nhập truy cập Admin Dashboard.
     */
    @Test
    @DisplayName("UTC55 UTCID04 A: Guest / chưa đăng nhập truy cập /admin → redirect login")
    void UTC55_UTCID04_guestUnauthenticatedRedirectsToLogin() throws Exception {

        mvc.perform(get("/admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    /**
     * UTCID05 - Boundary
     * Session tồn tại nhưng không có LOGGED_IN_USER.
     */
    @Test
    @DisplayName("UTC55 UTCID05 B: Session không có LOGGED_IN_USER → xử lý an toàn và redirect login")
    void UTC55_UTCID05_nullUserInSessionRedirectsToLogin() throws Exception {

        MockHttpSession emptySession = new MockHttpSession();

        mvc.perform(get("/admin").session(emptySession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }
}
