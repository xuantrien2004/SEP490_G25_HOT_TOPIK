package com.hottopik.controller;

import com.hottopik.dto.UserDTO;
import com.hottopik.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC56 – Display Internal Staff List (AdminController.adminDashboard & UserService.getStaffUsers).
 */
class Utc56GetStaffListTest extends VinhthTestSupport {

    @Test
    @DisplayName("UTC56 UTCID01 N: nhiều tài khoản nhân sự → hiển thị đầy đủ ID, họ tên, email, vai trò, SĐT, trạng thái, thao tác")
    void UTC56_UTCID01_multipleStaffAccountsDisplayed() throws Exception {
        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/dashboard"))
                .andExpect(model().attribute("staffUsers", hasSize(greaterThanOrEqualTo(4))))
                .andReturn();

        String html = res.getResponse().getContentAsString();
        assertTrue(html.contains("class=\"admin-staff-row\""));
        assertTrue(html.contains("Đang hoạt động"));
        assertTrue(html.contains("Khóa tài khoản"));
    }

    @Test
    @DisplayName("UTC56 UTCID02 B: không có tài khoản nhân sự nào → staffUsers rỗng và bảng không render dòng nhân sự")
    void UTC56_UTCID02_noStaffAccountsDisplaysEmptyList() throws Exception {
        clearAllStaffAccountsInMemoryAndDb();

        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/dashboard"))
                .andExpect(model().attribute("staffUsers", hasSize(0)))
                .andReturn();

        String html = res.getResponse().getContentAsString();
        assertFalse(html.contains("class=\"admin-staff-row\""));
    }

    @Test
    @DisplayName("UTC56 UTCID03 B: chỉ có 1 tài khoản nhân sự → hiển thị đúng 1 dòng với đủ thông tin")
    void UTC56_UTCID03_oneStaffAccountDisplayed() throws Exception {
        clearAllStaffAccountsInMemoryAndDb();
        User onlyStaff = createDbUser("Trần Hữu Vinh", "vinhth.single@hottopik.com", "Pass@123", "MENTOR", "ACTIVE", "0911223344");

        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andExpect(model().attribute("staffUsers", hasSize(1)))
                .andReturn();

        String html = res.getResponse().getContentAsString();
        assertTrue(html.contains(String.valueOf(onlyStaff.getId())));
        assertTrue(html.contains("Trần Hữu Vinh"));
        assertTrue(html.contains("vinhth.single@hottopik.com"));
        assertTrue(html.contains("btn-toggle-staff-" + onlyStaff.getId()));
    }

    @Test
    @DisplayName("UTC56 UTCID04 N: nhân sự có nhiều vai trò khác nhau → hiển thị đúng badge cho cả 4 vai trò")
    @SuppressWarnings("unchecked")
    void UTC56_UTCID04_staffAccountsWithDifferentRolesDisplayed() throws Exception {
        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andReturn();

        List<UserDTO> staff = (List<UserDTO>) res.getModelAndView().getModel().get("staffUsers");
        assertTrue(staff.stream().anyMatch(UserDTO::isAdmin));
        assertTrue(staff.stream().anyMatch(UserDTO::isContentManager));
        assertTrue(staff.stream().anyMatch(UserDTO::isOperationManager));
        assertTrue(staff.stream().anyMatch(UserDTO::isMentor));

        String html = res.getResponse().getContentAsString();
        assertTrue(html.contains("Administrator"));
        assertTrue(html.contains("Content Manager"));
        assertTrue(html.contains("Operation Manager"));
        assertTrue(html.contains("Giáo viên"));
    }

    @Test
    @DisplayName("UTC56 UTCID05 N: nhân sự có trạng thái ACTIVE và LOCKED → hiển thị đúng badge trạng thái và nút tương ứng")
    void UTC56_UTCID05_staffAccountsWithDifferentStatusesDisplayed() throws Exception {
        createDbUser("Active Mentor", "utc56_active@hottopik.com", "Pass@123", "MENTOR", "ACTIVE", "0901111111");
        createDbUser("Locked Content", "utc56_locked@hottopik.com", "Pass@123", "CONTENT_MANAGER", "LOCKED", "0902222222");

        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andReturn();

        String html = res.getResponse().getContentAsString();
        assertTrue(html.contains("Đang hoạt động"));
        assertTrue(html.contains("Tạm khóa"));
        assertTrue(html.contains("Khóa tài khoản"));
        assertTrue(html.contains("Mở khóa"));
    }
}
