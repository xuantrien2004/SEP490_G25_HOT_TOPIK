package com.hottopik.controller;

import com.hottopik.dto.UserDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC60 – Add New Staff Account Successfully (AdminController.createStaff).
 */
class Utc60AddStaffTest extends VinhthTestSupport {

    private void assertCreateStaffSuccess(String fullName, String email, String roleParam, String expectedNormalizedRole)
            throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(adminSession())
                        .param("fullName", fullName)
                        .param("email", email)
                        .param("password", "Vinh1208@")
                        .param("role", roleParam))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        UserDTO created = userService.findByEmail(email).orElseThrow();
        assertEquals(fullName, created.getDisplayName());
        assertEquals(expectedNormalizedRole, created.getRole());
        assertEquals("ACTIVE", created.getStatus());
        assertTrue(userService.getStaffUsers().stream().anyMatch(u -> email.equalsIgnoreCase(u.getEmail())));
    }

    @Test
    @DisplayName("UTC60 UTCID01 N: thêm Teacher (Tran Huu Vinh / vinhthhe176773@fpt.edu.vn) → tạo thành công ROLE_TEACHER")
    void UTC60_UTCID01_addTeacherVinhSuccess() throws Exception {
        assertCreateStaffSuccess("Tran Huu Vinh", "vinhthhe176773@fpt.edu.vn", "MENTOR", "ROLE_TEACHER");
    }

    @Test
    @DisplayName("UTC60 UTCID02 N: thêm Teacher (Pham Duc Thang / tpham0127@gmail.com) → tạo thành công ROLE_TEACHER")
    void UTC60_UTCID02_addTeacherThangSuccess() throws Exception {
        assertCreateStaffSuccess("Pham Duc Thang", "tpham0127@gmail.com", "MENTOR", "ROLE_TEACHER");
    }

    @Test
    @DisplayName("UTC60 UTCID03 N: thêm Administrator mới → tạo thành công ROLE_ADMIN")
    void UTC60_UTCID03_addAdministratorSuccess() throws Exception {
        assertCreateStaffSuccess("Nguyen Admin Moi", "utc60_admin@hottopik.com", "ADMIN", "ROLE_ADMIN");
    }

    @Test
    @DisplayName("UTC60 UTCID04 B: thêm Operation Manager mới → tạo thành công ROLE_OPERATION_MANAGER")
    void UTC60_UTCID04_addOperationManagerSuccess() throws Exception {
        assertCreateStaffSuccess("Le Van Hanh", "utc60_op@hottopik.com", "OPERATION_MANAGER", "ROLE_OPERATION_MANAGER");
    }

    @Test
    @DisplayName("UTC60 UTCID05 B: thêm Content Manager mới → tạo thành công ROLE_CONTENT_MANAGER")
    void UTC60_UTCID05_addContentManagerSuccess() throws Exception {
        assertCreateStaffSuccess("Pham Noi Dung", "utc60_content@hottopik.com", "CONTENT_MANAGER", "ROLE_CONTENT_MANAGER");
    }
}

