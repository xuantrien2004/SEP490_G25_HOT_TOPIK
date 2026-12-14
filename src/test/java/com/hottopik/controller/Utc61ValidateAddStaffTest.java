package com.hottopik.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC61 – Add Staff Account with Invalid / Valid Information (AdminController.createStaff validation).
 */
class Utc61ValidateAddStaffTest extends VinhthTestSupport {

    @Test
    @DisplayName("UTC61 UTCID01 A: fullName rỗng → HTTP 400 từ chối tạo nhân sự")
    void UTC61_UTCID01_emptyFullNameRejected() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(adminSession())
                        .param("fullName", "")
                        .param("email", "utc61_emptyname@hottopik.com")
                        .param("password", "Vinh1208@")
                        .param("role", "MENTOR"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Họ và tên nhân sự phải từ 2 đến 40 ký tự."));

        assertTrue(userService.findByEmail("utc61_emptyname@hottopik.com").isEmpty());
    }

    @Test
    @DisplayName("UTC61 UTCID02 A: fullName chỉ gồm khoảng trắng → HTTP 400 từ chối tạo nhân sự")
    void UTC61_UTCID02_spacesOnlyFullNameRejected() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(adminSession())
                        .param("fullName", "     ")
                        .param("email", "utc61_spaces@hottopik.com")
                        .param("password", "Vinh1208@")
                        .param("role", "ADMIN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Họ và tên nhân sự phải từ 2 đến 40 ký tự."));

        assertTrue(userService.findByEmail("utc61_spaces@hottopik.com").isEmpty());
    }

    @Test
    @DisplayName("UTC61 UTCID03 N: đủ họ tên, email, mật khẩu, vai trò hợp lệ → tạo nhân sự thành công")
    void UTC61_UTCID03_validStaffInputAccepted() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(adminSession())
                        .param("fullName", "Tran Huu Vinh")
                        .param("email", "vinhthhe176773@fpt.edu.vn")
                        .param("password", "Vinh1208@")
                        .param("role", "OPERATION_MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertTrue(userService.findByEmail("vinhthhe176773@fpt.edu.vn").isPresent());
    }

    @Test
    @DisplayName("UTC61 UTCID04 A: email rỗng → HTTP 400 báo Email không hợp lệ")
    void UTC61_UTCID04_emptyEmailRejected() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(adminSession())
                        .param("fullName", "Tran Huu Vinh")
                        .param("email", "")
                        .param("password", "Vinh1208@")
                        .param("role", "CONTENT_MANAGER"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Email không hợp lệ."));
    }

    @Test
    @DisplayName("UTC61 UTCID05 A: email sai định dạng ('invalid-email') → HTTP 400 báo Email không hợp lệ")
    void UTC61_UTCID05_invalidEmailFormatRejected() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(adminSession())
                        .param("fullName", "Tran Huu Vinh")
                        .param("email", "invalid-email")
                        .param("password", "Vinh1208@")
                        .param("role", "MENTOR"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Email không hợp lệ."));
    }

    @Test
    @DisplayName("UTC61 UTCID06 A: email đã tồn tại trong hệ thống → HTTP 400 báo trùng email")
    void UTC61_UTCID06_duplicateEmailRejected() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(adminSession())
                        .param("fullName", "Tran Huu Vinh")
                        .param("email", "admin@hottopik.vn")
                        .param("password", "Vinh1208@")
                        .param("role", "MENTOR"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Email admin@hottopik.vn đã tồn tại trên hệ thống."));
    }

    @Test
    @DisplayName("UTC61 UTCID07 B: mật khẩu dưới 6 ký tự ('12345') → HTTP 400 báo mật khẩu tối thiểu 6 ký tự")
    void UTC61_UTCID07_shortPasswordRejected() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(adminSession())
                        .param("fullName", "Tran Huu Vinh")
                        .param("email", "utc61_shortpw@hottopik.com")
                        .param("password", "12345")
                        .param("role", "MENTOR"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Mật khẩu ban đầu phải từ 6 ký tự trở lên."));

        assertTrue(userService.findByEmail("utc61_shortpw@hottopik.com").isEmpty());
    }

    @Test
    @DisplayName("UTC61 UTCID08 A: mật khẩu rỗng → HTTP 400 báo mật khẩu tối thiểu 6 ký tự")
    void UTC61_UTCID08_emptyPasswordRejected() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(adminSession())
                        .param("fullName", "Tran Huu Vinh")
                        .param("email", "utc61_emptypw@hottopik.com")
                        .param("password", "")
                        .param("role", "MENTOR"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Mật khẩu ban đầu phải từ 6 ký tự trở lên."));

        assertTrue(userService.findByEmail("utc61_emptypw@hottopik.com").isEmpty());
    }
}

