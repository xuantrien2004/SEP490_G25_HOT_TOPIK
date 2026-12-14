package com.hottopik.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC59 – Open Add New Staff Form (AdminController.adminDashboard & #newStaffModal).
 */
class Utc59GetAddStaffFormTest extends VinhthTestSupport {

    @Test
    @DisplayName("UTC59 UTCID01 N: Administrator mở trang quản trị → render đầy đủ modal Thêm nhân sự mới và các trường nhập + vai trò")
    void UTC59_UTCID01_adminSeesAddStaffModalAndFields() throws Exception {
        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/dashboard"))
                .andReturn();

        String html = res.getResponse().getContentAsString();
        assertTrue(html.contains("openNewStaffModal()"));
        assertTrue(html.contains("id=\"newStaffModal\""));
        assertTrue(html.contains("id=\"newStaffForm\""));
        assertTrue(html.contains("id=\"staffFullName\""));
        assertTrue(html.contains("id=\"staffEmail\""));
        assertTrue(html.contains("id=\"staffPassword\""));
        assertTrue(html.contains("id=\"staffRole\""));
        assertTrue(html.contains("value=\"CONTENT_MANAGER\""));
        assertTrue(html.contains("value=\"OPERATION_MANAGER\""));
        assertTrue(html.contains("value=\"MENTOR\""));
        assertTrue(html.contains("value=\"ADMIN\""));
    }

    @Test
    @DisplayName("UTC59 UTCID02 A: Teacher (Mentor) truy cập form thêm nhân sự → bị chặn (/login?unauthorized=1)")
    void UTC59_UTCID02_teacherAccessDenied() throws Exception {
        mvc.perform(get("/admin").session(teacherSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("UTC59 UTCID03 A: Operation Manager truy cập form thêm nhân sự → bị chặn (/login?unauthorized=1)")
    void UTC59_UTCID03_operationManagerAccessDenied() throws Exception {
        mvc.perform(get("/admin").session(opManagerSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("UTC59 UTCID04 A: Student / chưa đăng nhập truy cập form thêm nhân sự → bị chặn (/login?unauthorized=1)")
    void UTC59_UTCID04_learnerOrGuestAccessDenied() throws Exception {
        mvc.perform(get("/admin").session(learnerSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));

        mvc.perform(get("/admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }
}

