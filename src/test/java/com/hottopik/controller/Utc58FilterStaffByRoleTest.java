package com.hottopik.controller;

import com.hottopik.dto.UserDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC58 – Filter Staff by Role (AdminController.adminDashboard & #adminStaffRoleFilter).
 */
class Utc58FilterStaffByRoleTest extends VinhthTestSupport {

    private List<UserDTO> filterByRoleLikeDashboardJs(List<UserDTO> staffUsers, String roleFilter) {
        if (roleFilter == null || "ALL".equals(roleFilter)) {
            return staffUsers;
        }
        return staffUsers.stream()
                .filter(u -> roleFilter.equals(u.getRole()))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private List<UserDTO> loadStaffAndVerifyRoleSelect() throws Exception {
        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/dashboard"))
                .andReturn();

        String html = res.getResponse().getContentAsString();
        assertTrue(html.contains("id=\"adminStaffRoleFilter\""));
        assertTrue(html.contains("value=\"ALL\""));
        assertTrue(html.contains("value=\"ROLE_ADMIN\""));
        assertTrue(html.contains("value=\"ROLE_CONTENT_MANAGER\""));
        assertTrue(html.contains("value=\"ROLE_OPERATION_MANAGER\""));
        assertTrue(html.contains("value=\"ROLE_TEACHER\""));

        return (List<UserDTO>) res.getModelAndView().getModel().get("staffUsers");
    }

    @Test
    @DisplayName("UTC58 UTCID01 N: lọc theo Administrator (ROLE_ADMIN) → chỉ trả tài khoản ROLE_ADMIN")
    void UTC58_UTCID01_filterAdministratorRole() throws Exception {
        List<UserDTO> staff = loadStaffAndVerifyRoleSelect();
        List<UserDTO> filtered = filterByRoleLikeDashboardJs(staff, "ROLE_ADMIN");

        assertFalse(filtered.isEmpty());
        assertTrue(filtered.stream().allMatch(u -> "ROLE_ADMIN".equals(u.getRole())));
    }

    @Test
    @DisplayName("UTC58 UTCID02 N: lọc theo Staff / Content Manager (ROLE_CONTENT_MANAGER) → chỉ trả ROLE_CONTENT_MANAGER")
    void UTC58_UTCID02_filterContentManagerRole() throws Exception {
        List<UserDTO> staff = loadStaffAndVerifyRoleSelect();
        List<UserDTO> filtered = filterByRoleLikeDashboardJs(staff, "ROLE_CONTENT_MANAGER");

        assertFalse(filtered.isEmpty());
        assertTrue(filtered.stream().allMatch(u -> "ROLE_CONTENT_MANAGER".equals(u.getRole())));
    }

    @Test
    @DisplayName("UTC58 UTCID03 N: lọc theo Operation Manager (ROLE_OPERATION_MANAGER) → chỉ trả ROLE_OPERATION_MANAGER")
    void UTC58_UTCID03_filterOperationManagerRole() throws Exception {
        List<UserDTO> staff = loadStaffAndVerifyRoleSelect();
        List<UserDTO> filtered = filterByRoleLikeDashboardJs(staff, "ROLE_OPERATION_MANAGER");

        assertFalse(filtered.isEmpty());
        assertTrue(filtered.stream().allMatch(u -> "ROLE_OPERATION_MANAGER".equals(u.getRole())));
    }

    @Test
    @DisplayName("UTC58 UTCID04 B: lọc vai trò không có tài khoản nào khớp → trả danh sách rỗng")
    void UTC58_UTCID04_filterRoleWithNoMatchingAccounts() throws Exception {
        clearAllStaffAccountsInMemoryAndDb();
        createDbUser("Only Teacher", "utc58_teacher@hottopik.com", "Pass@123", "MENTOR", "ACTIVE", "0912000111");

        List<UserDTO> staff = loadStaffAndVerifyRoleSelect();
        List<UserDTO> filtered = filterByRoleLikeDashboardJs(staff, "ROLE_OPERATION_MANAGER");

        assertTrue(filtered.isEmpty());
    }

    @Test
    @DisplayName("UTC58 UTCID05 B: chọn 'All Roles' (ALL) → hiển thị toàn bộ danh sách nhân sự")
    void UTC58_UTCID05_filterAllRolesShowsAllStaff() throws Exception {
        List<UserDTO> staff = loadStaffAndVerifyRoleSelect();
        List<UserDTO> filtered = filterByRoleLikeDashboardJs(staff, "ALL");

        assertEquals(staff.size(), filtered.size());
        assertTrue(filtered.stream().anyMatch(UserDTO::isAdmin));
        assertTrue(filtered.stream().anyMatch(UserDTO::isContentManager));
        assertTrue(filtered.stream().anyMatch(UserDTO::isOperationManager));
        assertTrue(filtered.stream().anyMatch(UserDTO::isMentor));
    }
}

