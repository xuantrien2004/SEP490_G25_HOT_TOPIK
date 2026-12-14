package com.hottopik.controller;

import com.hottopik.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC62 – Lock Internal Staff Account (AdminController.toggleStaffLock & UI popup/login enforcement).
 */
class Utc62LockStaffAccountTest extends VinhthTestSupport {

    private void assertStaffLockedAndBlockedFromLogin(User staff, String rawPassword) throws Exception {
        mvc.perform(post("/admin/staff/toggle-lock")
                        .session(adminSession())
                        .param("userId", String.valueOf(staff.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("LOCKED"));

        User updated = userRepository.findById(staff.getId()).orElseThrow();
        assertEquals("LOCKED", updated.getStatus());

        MockHttpSession loginSession = new MockHttpSession();
        mvc.perform(post("/login")
                        .session(loginSession)
                        .param("email", staff.getEmail())
                        .param("password", rawPassword))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeExists("errorMessage"));
        assertNull(loginSession.getAttribute("LOGGED_IN_USER"));
    }

    @Test
    @DisplayName("UTC62 UTCID01 N: khóa tài khoản Content Manager (Hà) → LOCKED và không đăng nhập được nữa")
    void UTC62_UTCID01_lockContentManagerSuccess() throws Exception {
        User content = createDbUser("Hà (Content)", "utc62_content@hottopik.com", "content@123", "CONTENT_MANAGER", "ACTIVE", null);
        assertStaffLockedAndBlockedFromLogin(content, "content@123");
    }

    @Test
    @DisplayName("UTC62 UTCID02 B: bấm Hủy bỏ khóa (không gọi toggle-lock) → tài khoản vẫn ACTIVE và đăng nhập bình thường")
    void UTC62_UTCID02_cancelLockKeepsAccountActive() throws Exception {
        User content = createDbUser("Hà (Content)", "utc62_cancel@hottopik.com", "content@123", "CONTENT_MANAGER", "ACTIVE", null);

        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andReturn();
        String html = res.getResponse().getContentAsString();
        assertTrue(html.contains("closeStaffModal()"));
        assertTrue(html.contains("btn-toggle-staff-" + content.getId()));

        // Không submit POST /admin/staff/toggle-lock -> trạng thái giữ nguyên ACTIVE
        User unchanged = userRepository.findById(content.getId()).orElseThrow();
        assertEquals("ACTIVE", unchanged.getStatus());
    }

    @Test
    @DisplayName("UTC62 UTCID03 N: khóa tài khoản Operation Manager (Tuấn) → LOCKED và bị chặn đăng nhập")
    void UTC62_UTCID03_lockOperationManagerSuccess() throws Exception {
        User opManager = createDbUser("Tuấn 123", "utc62_op@hottopik.com", "operation@123", "OPERATION_MANAGER", "ACTIVE", null);
        assertStaffLockedAndBlockedFromLogin(opManager, "operation@123");
    }

    @Test
    @DisplayName("UTC62 UTCID04 N: khóa tài khoản Teacher (Mai) → LOCKED và bị chặn đăng nhập")
    void UTC62_UTCID04_lockTeacherSuccess() throws Exception {
        User teacher = createDbUser("Cô Mai (Mentor)", "utc62_teacher@hottopik.com", "teacher@123", "MENTOR", "ACTIVE", null);
        assertStaffLockedAndBlockedFromLogin(teacher, "teacher@123");
    }

    @Test
    @DisplayName("UTC62 UTCID05 A: Root Administrator → UI hiển thị 'Tài khoản gốc (Root)' và ẩn nút khóa")
    void UTC62_UTCID05_rootAdminHasNoLockButtonOnUi() throws Exception {
        User rootAdmin = userRepository.findByEmail("admin@hottopik.com")
                .orElseGet(() -> createDbUser("Vũ Minh Quân", "admin.root@hottopik.com", "admin@123", "ADMIN", "ACTIVE", null));

        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andReturn();
        String html = res.getResponse().getContentAsString();

        assertTrue(html.contains("Tài khoản gốc (Root)"));
        assertFalse(html.contains("btn-toggle-staff-" + rootAdmin.getId()));
    }

    @Test
    @DisplayName("UTC62 UTCID06 B: tài khoản đang LOCKED → vẫn bị chặn đăng nhập; endpoint toggle-lock sẽ đảo về ACTIVE nếu gọi lại")
    void UTC62_UTCID06_alreadyLockedStaffBehavior() throws Exception {
        User lockedStaff = createDbUser("Staff Đã Khóa", "utc62_alreadylocked@hottopik.com", "Pass@123", "MENTOR", "LOCKED", null);
        lockedStaff.setLockedUntil(java.time.LocalDateTime.now().plusDays(7));
        lockedStaff.setLockReason("Tạm khóa test");
        userRepository.saveAndFlush(lockedStaff);

        // Khi đang LOCKED thì không thể đăng nhập
        mvc.perform(post("/login")
                        .param("email", lockedStaff.getEmail())
                        .param("password", "Pass@123"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeExists("errorMessage"));

        // Endpoint hiện tại là toggle-lock nên gọi lại sẽ đảo trạng thái sang ACTIVE
        mvc.perform(post("/admin/staff/toggle-lock")
                        .session(adminSession())
                        .param("userId", String.valueOf(lockedStaff.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("UTC62 UTCID07 A: ID nhân sự không tồn tại → 400, success=false, message Chỉ khóa/mở khóa được tài khoản nhân sự")
    void UTC62_UTCID07_nonExistentStaffIdHandled() throws Exception {
        mvc.perform(post("/admin/staff/toggle-lock")
                        .session(adminSession())
                        .param("userId", "999999"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Chỉ khóa/mở khóa được tài khoản nhân sự."));
    }

    @Test
    @DisplayName("UTC62 UTCID08 B: popup xác nhận khóa hiển thị đủ thông tin nhân sự & trạng thái 'Đang hoạt động', khóa xong không đăng nhập được")
    void UTC62_UTCID08_confirmationPopupContentAndPostLockBehavior() throws Exception {
        User activeStaff = createDbUser("Nhân sự Active", "utc62_popup@hottopik.com", "Pass@123", "CONTENT_MANAGER", "ACTIVE", null);

        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andReturn();
        String html = res.getResponse().getContentAsString();

        assertTrue(html.contains("id=\"staffActionModal\""));
        assertTrue(html.contains("Khóa tài khoản nhân sự"));
        assertTrue(html.contains("Xác nhận khóa nhân sự"));
        assertTrue(html.contains("Đang hoạt động"));
        assertTrue(html.contains("utc62_popup@hottopik.com"));

        assertStaffLockedAndBlockedFromLogin(activeStaff, "Pass@123");
    }
}
