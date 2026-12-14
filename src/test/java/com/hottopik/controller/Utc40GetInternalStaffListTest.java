package com.hottopik.controller;

import com.hottopik.dto.UserDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC40 – Get Internal Staff List (OperationPortalController / UserService.getStaffUsers).
 * Lưu ý: OperationPortalController chỉ nạp learners trên /operation; danh sách nhân sự nội bộ dùng chung UserService.getStaffUsers().
 */
class Utc40GetInternalStaffListTest extends VinhthTestSupport {

    @Test
    @DisplayName("UTC40 UTCID01 N: Operation Manager đăng nhập và tồn tại nhân sự → truy cập /operation OK và getStaffUsers trả danh sách nhân sự")
    void UTC40_UTCID01_operationManagerRetrievesStaffList() throws Exception {
        mvc.perform(get("/operation").session(opManagerSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("operation/dashboard"));

        List<UserDTO> staffList = userService.getStaffUsers();
        assertFalse(staffList.isEmpty());
        assertTrue(staffList.stream().allMatch(u ->
                u.isAdmin() || u.isContentManager() || u.isOperationManager() || u.isMentor()));
    }

    @Test
    @DisplayName("UTC40 UTCID02 A: Student hoặc role không hợp lệ → bị chặn truy cập cổng Operation (/login?unauthorized=1)")
    void UTC40_UTCID02_unauthorizedRoleDenied() throws Exception {
        mvc.perform(get("/operation").session(learnerSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));

        mvc.perform(get("/operation").session(contentManagerSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unauthorized=1"));
    }

    @Test
    @DisplayName("UTC40 UTCID03 B: không có bản ghi nhân sự nào → getStaffUsers trả về danh sách rỗng, không lỗi")
    void UTC40_UTCID03_emptyStaffListReturnedWhenNoStaff() {
        clearAllStaffAccountsInMemoryAndDb();

        List<UserDTO> staffList = userService.getStaffUsers();
        assertNotNull(staffList);
        assertTrue(staffList.isEmpty());
    }
}

