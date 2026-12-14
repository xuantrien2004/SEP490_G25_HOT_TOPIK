package com.hottopik.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC36 – Display OTP Verification Page (AuthController.verifyOtpPage).
 */
class Utc36ShowVerifyOtpTest extends VinhthTestSupport {

    @Test
    @DisplayName("UTC36 UTCID01 N: email hợp lệ → hiển thị auth/verify-otp và truyền email vào model")
    void UTC36_UTCID01_validEmailDisplaysOtpPage() throws Exception {
        mvc.perform(get("/verify-otp").param("email", "learner@example.com"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/verify-otp"))
                .andExpect(model().attribute("email", "learner@example.com"))
                .andExpect(model().attributeExists("pageTitle"));
    }

    @Test
    @DisplayName("UTC36 UTCID02 A: thiếu tham số email (null) → Spring MVC trả 400 Bad Request, không ném exception chưa xử lý")
    void UTC36_UTCID02_missingEmailHandledByMvc() throws Exception {
        mvc.perform(get("/verify-otp"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("UTC36 UTCID03 B: email rỗng → hiển thị auth/verify-otp với email rỗng, không lỗi")
    void UTC36_UTCID03_emptyEmailHandledGracefully() throws Exception {
        mvc.perform(get("/verify-otp").param("email", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/verify-otp"))
                .andExpect(model().attribute("email", ""));
    }
}

