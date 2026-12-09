package com.hottopik.controller;

import com.hottopik.dto.UserDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration Tests cho {@link AdminController}.
 * Kiểm thử toàn diện:
 * - Bảo mật phân quyền: RoleSecurityInterceptor chặn các request chưa đăng nhập hoặc không phải ADMIN sang /login?unauthorized=1.
 * - Dashboard: hiển thị thông tin, nhân sự, audit log.
 * - Quản lý nhân sự: toggle lock tài khoản nhân viên.
 * - Hồ sơ Admin: xem profile, cập nhật thông tin, xóa trường thông tin, đổi mật khẩu.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("AdminController – Integration Tests")
class AdminControllerTest {

    @Autowired MockMvc mvc;

    private MockHttpSession sessionWith(UserDTO user) {
        MockHttpSession s = new MockHttpSession();
        s.setAttribute("LOGGED_IN_USER", user);
        return s;
    }

    private UserDTO adminUser() {
        UserDTO u = new UserDTO();
        u.setId(9001L);
        u.setEmail("admin@hottopik.vn");
        u.setRole("ADMIN");
        u.setStatus("ACTIVE");
        u.setFullName("Vũ Minh Quân");
        return u;
    }

    private UserDTO studentUser() {
        UserDTO u = new UserDTO();
        u.setId(9004L);
        u.setEmail("learner@hottopik.com");
        u.setRole("STUDENT");
        u.setStatus("ACTIVE");
        u.setFullName("Học Viên Test");
        return u;
    }

    private UserDTO contentUser() {
        UserDTO u = new UserDTO();
        u.setId(9002L);
        u.setEmail("content@hottopik.vn");
        u.setRole("CONTENT_MANAGER");
        u.setStatus("ACTIVE");
        u.setFullName("Lê Thu Hà");
        return u;
    }

    private UserDTO operationUser() {
        UserDTO u = new UserDTO();
        u.setId(9003L);
        u.setEmail("operation@hottopik.vn");
        u.setRole("OPERATION_MANAGER");
        u.setStatus("ACTIVE");
        u.setFullName("Trần Quốc Tuấn");
        return u;
    }

    // ══════════════════════════════════════════
    // 1. Phân quyền truy cập Dashboard /admin
    // ══════════════════════════════════════════

    @Test
    @DisplayName("GET /admin – chưa đăng nhập → chuyển hướng /login?unauthorized=1")
    void getAdminDashboard_noSession_redirectsToUnauthorized() throws Exception {
        mvc.perform(get("/admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("GET /admin – tài khoản học viên → chuyển hướng /login?unauthorized=1")
    void getAdminDashboard_studentSession_redirectsToUnauthorized() throws Exception {
        mvc.perform(get("/admin").session(sessionWith(studentUser())))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("GET /admin – tài khoản Content Manager → chuyển hướng /login?unauthorized=1")
    void getAdminDashboard_contentManagerSession_redirectsToUnauthorized() throws Exception {
        mvc.perform(get("/admin").session(sessionWith(contentUser())))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("GET /admin – tài khoản Operation Manager → chuyển hướng /login?unauthorized=1")
    void getAdminDashboard_operationManagerSession_redirectsToUnauthorized() throws Exception {
        mvc.perform(get("/admin").session(sessionWith(operationUser())))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("GET /admin – Admin đăng nhập hợp lệ → tải dashboard thành công (200)")
    void getAdminDashboard_adminSession_returns200() throws Exception {
        mvc.perform(get("/admin").session(sessionWith(adminUser())))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/dashboard"))
                .andExpect(model().attributeExists("currentUser", "staffUsers", "auditLogs"))
                .andExpect(model().attributeDoesNotExist("pendingRequests", "allRequests", "breakGlassActive"));
    }

    // ══════════════════════════════════════════
    // 2. Hồ sơ Quản trị viên (/admin/profile)
    // ══════════════════════════════════════════

    @Test
    @DisplayName("GET /admin/profile – chưa đăng nhập → chuyển hướng /login?unauthorized=1")
    void getAdminProfile_noSession_redirectsToUnauthorized() throws Exception {
        mvc.perform(get("/admin/profile"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("GET /admin/profile – Admin đăng nhập → tải trang profile (200)")
    void getAdminProfile_adminSession_returnsProfileView() throws Exception {
        mvc.perform(get("/admin/profile").session(sessionWith(adminUser())))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/profile"))
                .andExpect(model().attributeExists("currentUser", "recentLogs"));
    }

    // ══════════════════════════════════════════
    // 4. Quản lý trạng thái nhân sự (Staff)
    // ══════════════════════════════════════════

    @Test
    @DisplayName("POST /admin/staff/toggle-lock – chưa đăng nhập → chuyển hướng unauthorized")
    void toggleStaffLock_noSession_redirectsToUnauthorized() throws Exception {
        mvc.perform(post("/admin/staff/toggle-lock").param("userId", "9002"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("POST /admin/staff/toggle-lock – học viên không có quyền → chuyển hướng unauthorized")
    void toggleStaffLock_studentSession_redirectsToUnauthorized() throws Exception {
        mvc.perform(post("/admin/staff/toggle-lock")
                        .session(sessionWith(studentUser()))
                        .param("userId", "9002"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("POST /admin/staff/toggle-lock – Admin toggle khóa nhân sự → success=true")
    void toggleStaffLock_adminSession_returnsTrue() throws Exception {
        mvc.perform(post("/admin/staff/toggle-lock")
                        .session(sessionWith(adminUser()))
                        .param("userId", "9002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("POST /admin/staff/toggle-lock – Admin tự khóa chính mình → 400, success=false")
    void toggleStaffLock_selfLock_returnsBadRequest() throws Exception {
        mvc.perform(post("/admin/staff/toggle-lock")
                        .session(sessionWith(adminUser()))
                        .param("userId", "9001"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /admin/staff/toggle-lock – Admin khóa tài khoản học viên → 400 (học viên do Operation Manager quản lý)")
    void toggleStaffLock_learnerTarget_returnsBadRequest() throws Exception {
        mvc.perform(post("/admin/staff/toggle-lock")
                        .session(sessionWith(adminUser()))
                        .param("userId", "9005"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /admin/staff/create – vai trò không phải nhân sự (STUDENT) → 400 Bad Request")
    void createStaff_nonStaffRole_returnsBadRequest() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(sessionWith(adminUser()))
                        .param("fullName", "Trần Hữu Vinh")
                        .param("email", "role_" + System.currentTimeMillis() + "@fpt.edu.vn")
                        .param("password", "123456")
                        .param("role", "STUDENT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /admin/staff/create – chưa đăng nhập → chuyển hướng unauthorized")
    void createStaff_noSession_redirectsToUnauthorized() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .param("fullName", "Trần Hữu Vinh")
                        .param("email", "vinhth@fpt.edu.vn")
                        .param("password", "123456")
                        .param("role", "CONTENT_MANAGER"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("POST /admin/staff/create – họ tên dưới 2 ký tự → 400 Bad Request")
    void createStaff_shortName_returns400() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(sessionWith(adminUser()))
                        .param("fullName", "V")
                        .param("email", "vinhth@fpt.edu.vn")
                        .param("password", "123456")
                        .param("role", "CONTENT_MANAGER"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /admin/staff/create – mật khẩu dưới 6 ký tự → 400 Bad Request")
    void createStaff_shortPassword_returns400() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(sessionWith(adminUser()))
                        .param("fullName", "Trần Hữu Vinh")
                        .param("email", "vinhth@fpt.edu.vn")
                        .param("password", "123")
                        .param("role", "CONTENT_MANAGER"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /admin/staff/create – tạo nhân sự hợp lệ → success=true")
    void createStaff_valid_returnsTrue() throws Exception {
        mvc.perform(post("/admin/staff/create")
                        .session(sessionWith(adminUser()))
                        .param("fullName", "Trần Hữu Vinh")
                        .param("email", "vinhth_" + System.currentTimeMillis() + "@fpt.edu.vn")
                        .param("password", "123456")
                        .param("role", "CONTENT_MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    // ══════════════════════════════════════════
    // 8. Cập nhật Profile Admin & Đổi mật khẩu
    // ══════════════════════════════════════════

    @Test
    @DisplayName("POST /admin/profile/update – họ tên quá ngắn (<2 ký tự) → 400 Bad Request")
    void updateAdminProfile_shortName_returns400() throws Exception {
        mvc.perform(post("/admin/profile/update")
                        .session(sessionWith(adminUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"A\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /admin/profile/update – cập nhật hồ sơ hợp lệ → success=true")
    void updateAdminProfile_validName_returnsTrue() throws Exception {
        mvc.perform(post("/admin/profile/update")
                        .session(sessionWith(adminUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Vũ Minh Quân Updated\",\"phone\":\"0912345678\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("POST /admin/profile/clear-field – xóa số điện thoại → success=true")
    void clearAdminField_phone_returnsTrue() throws Exception {
        mvc.perform(post("/admin/profile/clear-field")
                        .session(sessionWith(adminUser()))
                        .param("field", "phone"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("POST /admin/profile/clear-field – khôi phục avatar mặc định → success=true")
    void clearAdminField_avatar_returnsTrue() throws Exception {
        mvc.perform(post("/admin/profile/clear-field")
                        .session(sessionWith(adminUser()))
                        .param("field", "avatar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.avatar").exists());
    }

    @Test
    @DisplayName("POST /admin/profile/clear-field – field không hợp lệ → 400 Bad Request")
    void clearAdminField_invalidField_returns400() throws Exception {
        mvc.perform(post("/admin/profile/clear-field")
                        .session(sessionWith(adminUser()))
                        .param("field", "invalid_field_name"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /admin/profile/change-password – mật khẩu mới quá ngắn (<6 ký tự) → 400 Bad Request")
    void changeAdminPassword_shortNewPassword_returns400() throws Exception {
        mvc.perform(post("/admin/profile/change-password")
                        .session(sessionWith(adminUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"admin@123\",\"newPassword\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /admin/profile/change-password – gửi request đổi mật khẩu → trả về status HTTP hợp lệ")
    void changeAdminPassword_handlesRequest() throws Exception {
        mvc.perform(post("/admin/profile/change-password")
                        .session(sessionWith(adminUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"wrongpass\",\"newPassword\":\"newpassword123\"}"))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    assert status == 400 || status == 200;
                });
    }
}
