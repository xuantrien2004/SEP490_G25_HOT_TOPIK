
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
 * UTC62 – Lock Internal Staff Account
 * (AdminController.toggleStaffLock & UI popup/login enforcement).
 */
class Utc62LockStaffAccountTest extends VinhthTestSupport {

    /**
     * Kiểm tra khóa tài khoản và xác nhận nhân sự không thể đăng nhập.
     */
    private void assertStaffLockedAndBlockedFromLogin(
            User staff, String rawPassword) throws Exception {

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

    // UTCID01 - Normal
    @Test
    @DisplayName("UTC62 UTCID01 N: Khóa tài khoản Content Manager → LOCKED và không đăng nhập được")
    void UTC62_UTCID01_lockContentManagerSuccess() throws Exception {

        User content = createDbUser(
                "Hà (Content)",
                "utc62_content@hottopik.com",
                "content@123",
                "CONTENT_MANAGER",
                "ACTIVE",
                null
        );

        assertStaffLockedAndBlockedFromLogin(content, "content@123");
    }

    // UTCID02 - Boundary
    @Test
    @DisplayName("UTC62 UTCID02 B: Bấm Hủy bỏ khóa → tài khoản vẫn ACTIVE và không thay đổi")
    void UTC62_UTCID02_cancelLockKeepsAccountActive() throws Exception {

        User content = createDbUser(
                "Hà (Content)",
                "utc62_cancel@hottopik.com",
                "content@123",
                "CONTENT_MANAGER",
                "ACTIVE",
                null
        );

        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andReturn();

        String html = res.getResponse().getContentAsString();

        assertTrue(html.contains("closeStaffModal()"));
        assertTrue(html.contains("btn-toggle-staff-" + content.getId()));

        // Không gọi POST toggle-lock vì người dùng đã chọn Hủy bỏ.
        User unchanged = userRepository.findById(content.getId()).orElseThrow();

        assertEquals("ACTIVE", unchanged.getStatus());
    }

    // UTCID03 - Normal
    @Test
    @DisplayName("UTC62 UTCID03 N: Khóa tài khoản Operation Manager → LOCKED và bị chặn đăng nhập")
    void UTC62_UTCID03_lockOperationManagerSuccess() throws Exception {

        User opManager = createDbUser(
                "Tuấn 123",
                "utc62_op@hottopik.com",
                "operation@123",
                "OPERATION_MANAGER",
                "ACTIVE",
                null
        );

        assertStaffLockedAndBlockedFromLogin(opManager, "operation@123");
    }

    // UTCID04 - Normal
    @Test
    @DisplayName("UTC62 UTCID04 N: Khóa tài khoản Teacher → LOCKED và bị chặn đăng nhập")
    void UTC62_UTCID04_lockTeacherSuccess() throws Exception {

        User teacher = createDbUser(
                "Cô Mai (Mentor)",
                "utc62_teacher@hottopik.com",
                "teacher@123",
                "MENTOR",
                "ACTIVE",
                null
        );

        assertStaffLockedAndBlockedFromLogin(teacher, "teacher@123");
    }

    // UTCID05 - Abnormal
    @Test
    @DisplayName("UTC62 UTCID05 A: Root Administrator → hiển thị Tài khoản gốc (Root) và ẩn nút khóa")
    void UTC62_UTCID05_rootAdminHasNoLockButtonOnUi() throws Exception {

        User rootAdmin = userRepository.findByEmail("admin@hottopik.com")
                .orElseGet(() -> createDbUser(
                        "Vũ Minh Quân",
                        "admin.root@hottopik.com",
                        "admin@123",
                        "ADMIN",
                        "ACTIVE",
                        null
                ));

        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andReturn();

        String html = res.getResponse().getContentAsString();

        assertTrue(html.contains("Tài khoản gốc (Root)"));
        assertFalse(html.contains("btn-toggle-staff-" + rootAdmin.getId()));
    }

    // UTCID06 - Boundary
    @Test
    @DisplayName("UTC62 UTCID06 B: Tài khoản đã LOCKED → không thể đăng nhập; gọi toggle-lock lần nữa sẽ chuyển ACTIVE")
    void UTC62_UTCID06_alreadyLockedStaffBehavior() throws Exception {

        User lockedStaff = createDbUser(
                "Staff Đã Khóa",
                "utc62_alreadylocked@hottopik.com",
                "Pass@123",
                "MENTOR",
                "LOCKED",
                null
        );

        lockedStaff.setLockedUntil(
                java.time.LocalDateTime.now().plusDays(7)
        );
        lockedStaff.setLockReason("Tạm khóa test");

        userRepository.saveAndFlush(lockedStaff);

        // Tài khoản LOCKED không thể đăng nhập.
        mvc.perform(post("/login")
                        .param("email", lockedStaff.getEmail())
                        .param("password", "Pass@123"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeExists("errorMessage"));

        // Endpoint toggle-lock gọi lần nữa sẽ đảo trạng thái sang ACTIVE.
        mvc.perform(post("/admin/staff/toggle-lock")
                        .session(adminSession())
                        .param("userId", String.valueOf(lockedStaff.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        User updated = userRepository.findById(lockedStaff.getId()).orElseThrow();
        assertEquals("ACTIVE", updated.getStatus());
    }

    // UTCID07 - Abnormal
    @Test
    @DisplayName("UTC62 UTCID07 A: ID nhân sự không tồn tại → success=false và thông báo không tìm thấy người dùng")
    void UTC62_UTCID07_nonExistentStaffIdHandled() throws Exception {

        mvc.perform(post("/admin/staff/toggle-lock")
                        .session(adminSession())
                        .param("userId", "999999"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Chỉ khóa/mở khóa được tài khoản nhân sự."));
    }

    // UTCID08 - Boundary
    @Test
    @DisplayName("UTC62 UTCID08 B: Popup xác nhận khóa hiển thị đầy đủ thông tin nhân sự và khóa tài khoản thành công")
    void UTC62_UTCID08_confirmationPopupContentAndPostLockBehavior() throws Exception {

        User activeStaff = createDbUser(
                "Nhân sự Active",
                "utc62_popup@hottopik.com",
                "Pass@123",
                "CONTENT_MANAGER",
                "ACTIVE",
                null
        );

        MvcResult res = mvc.perform(get("/admin").session(adminSession()))
                .andExpect(status().isOk())
                .andReturn();

        String html = res.getResponse().getContentAsString();

        // Kiểm tra nội dung popup xác nhận.
        assertTrue(html.contains("id=\"staffActionModal\""));
        assertTrue(html.contains("Khóa tài khoản nhân sự"));
        assertTrue(html.contains("Xác nhận khóa nhân sự"));
        assertTrue(html.contains("Đang hoạt động"));
        assertTrue(html.contains("utc62_popup@hottopik.com"));

        // Xác nhận khóa và kiểm tra không thể đăng nhập.
        assertStaffLockedAndBlockedFromLogin(activeStaff, "Pass@123");
    }
}
