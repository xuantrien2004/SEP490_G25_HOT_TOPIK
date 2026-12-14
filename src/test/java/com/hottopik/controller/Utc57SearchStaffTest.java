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
 * UTC57 – Search Internal Staff (AdminController.adminDashboard & filterAdminStaff client-side data attributes).
 */
class Utc57SearchStaffTest extends VinhthTestSupport {

    private List<UserDTO> filterStaffLikeDashboardJs(List<UserDTO> staffUsers, String keyword) {
        String q = keyword == null ? "" : keyword.trim().toLowerCase();
        if (q.isEmpty()) {
            return staffUsers;
        }
        return staffUsers.stream()
                .filter(u -> {
                    String name = u.getFullName() != null ? u.getFullName().toLowerCase() : "";
                    String email = u.getEmail() != null ? u.getEmail().toLowerCase() : "";
                    String username = u.getUsername() != null ? u.getUsername().toLowerCase() : "";
                    String phone = u.getPhone() != null ? u.getPhone().toLowerCase() : "";
                    String id = u.getId() != null ? String.valueOf(u.getId()) : "";
                    return name.contains(q) || email.contains(q) || username.contains(q) || phone.contains(q) || id.contains(q);
                })
                .toList();
    }

    @SuppressWarnings("unchecked")
    private List<UserDTO> loadAdminStaffAndAssertSearchControls(String expectedHtmlSnippet) throws Exception {
        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/dashboard"))
                .andReturn();

        String html = res.getResponse().getContentAsString();
        assertTrue(html.contains("id=\"adminStaffSearch\""));
        assertTrue(html.contains("filterAdminStaff()"));
        if (expectedHtmlSnippet != null) {
            assertTrue(html.contains(expectedHtmlSnippet));
        }
        return (List<UserDTO>) res.getModelAndView().getModel().get("staffUsers");
    }

    @Test
    @DisplayName("UTC57 UTCID01 N: tìm theo Họ tên ('Tran Huu Vinh') → render data-name và khớp đúng nhân sự")
    void UTC57_UTCID01_searchByFullName() throws Exception {
        createDbUser("Tran Huu Vinh", "thoike2304@gmail.com", "Vinh1208@", "MENTOR", "ACTIVE", "012346564");

        List<UserDTO> staff = loadAdminStaffAndAssertSearchControls("data-name=\"tran huu vinh\"");
        List<UserDTO> matched = filterStaffLikeDashboardJs(staff, "Tran Huu Vinh");

        assertEquals(1, matched.size());
        assertEquals("thoike2304@gmail.com", matched.get(0).getEmail());
    }

    @Test
    @DisplayName("UTC57 UTCID02 N: tìm theo Email ('thoike2304@gmail.com') → render data-email và khớp đúng nhân sự")
    void UTC57_UTCID02_searchByEmail() throws Exception {
        createDbUser("Tran Huu Vinh", "thoike2304@gmail.com", "Vinh1208@", "MENTOR", "ACTIVE", "012346564");

        List<UserDTO> staff = loadAdminStaffAndAssertSearchControls("data-email=\"thoike2304@gmail.com\"");
        List<UserDTO> matched = filterStaffLikeDashboardJs(staff, "thoike2304@gmail.com");

        assertEquals(1, matched.size());
        assertEquals("Tran Huu Vinh", matched.get(0).getFullName());
    }

    @Test
    @DisplayName("UTC57 UTCID03 N: tìm theo Username ('vinhth') → render data-username và khớp đúng nhân sự")
    void UTC57_UTCID03_searchByUsername() throws Exception {
        createDbUser("Tran Huu Vinh", "vinhth@hottopik.com", "Vinh1208@", "CONTENT_MANAGER", "ACTIVE", "012346564");

        List<UserDTO> staff = loadAdminStaffAndAssertSearchControls("data-username=\"vinhth\"");
        List<UserDTO> matched = filterStaffLikeDashboardJs(staff, "vinhth");

        assertFalse(matched.isEmpty());
        assertTrue(matched.stream().anyMatch(u -> "vinhth@hottopik.com".equals(u.getEmail())));
    }

    @Test
    @DisplayName("UTC57 UTCID04 N: tìm theo Số điện thoại ('12346564') → render data-phone và khớp đúng nhân sự")
    void UTC57_UTCID04_searchByPhoneNumber() throws Exception {
        addInMemoryStaff(9801L, "Tran Huu Vinh", "thoike2304@gmail.com", "MENTOR", "12346564");

        List<UserDTO> staff = loadAdminStaffAndAssertSearchControls("data-phone=\"12346564\"");
        List<UserDTO> matched = filterStaffLikeDashboardJs(staff, "12346564");

        assertEquals(1, matched.size());
        assertEquals("thoike2304@gmail.com", matched.get(0).getEmail());
    }

    @Test
    @DisplayName("UTC57 UTCID05 A: từ khóa không khớp ('987654321') → không có kết quả phù hợp")
    void UTC57_UTCID05_noMatchingAccountsFound() throws Exception {
        createDbUser("Tran Huu Vinh", "thoike2304@gmail.com", "Vinh1208@", "MENTOR", "ACTIVE", "12346564");

        List<UserDTO> staff = loadAdminStaffAndAssertSearchControls(null);
        List<UserDTO> matched = filterStaffLikeDashboardJs(staff, "987654321");

        assertTrue(matched.isEmpty());
    }

    @Test
    @DisplayName("UTC57 UTCID06 B: từ khóa rỗng → hiển thị toàn bộ danh sách nhân sự")
    void UTC57_UTCID06_emptyKeywordShowsAllStaff() throws Exception {
        List<UserDTO> staff = loadAdminStaffAndAssertSearchControls(null);
        List<UserDTO> matched = filterStaffLikeDashboardJs(staff, "");

        assertEquals(staff.size(), matched.size());
        assertFalse(matched.isEmpty());
    }
}
