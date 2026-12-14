package com.hottopik.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC38 – Resend Registration OTP (AuthController.resendVerifyOtp & UserService.resendRegistrationOtp).
 */
class Utc38ResendRegistrationOtpTest extends VinhthTestSupport {

    @Test
    @DisplayName("UTC38 UTCID01 N: email hợp lệ → sinh OTP mới và redirect /verify-otp kèm flash successMessage")
    void UTC38_UTCID01_validEmailResendsOtpAndRedirects() throws Exception {
        String email = "utc38_ok@example.com";
        assertTrue(userService.registerStudent("Vinh Resend", email, "Password@123"));

        mvc.perform(get("/resend-verify-otp").param("email", email))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/verify-otp?email=*"))
                .andExpect(flash().attributeExists("successMessage"));

        String latestOtp = currentOtpInStore(email);
        assertNotNull(latestOtp);
        assertTrue(latestOtp.matches("\\d{6}"));
    }

    @Test
    @DisplayName("UTC38 UTCID02 A: email null hoặc không hợp lệ → resendRegistrationOtp(null) trả false; request thiếu email trả 400")
    void UTC38_UTCID02_invalidOrMissingEmailHandled() throws Exception {
        assertFalse(userService.resendRegistrationOtp(null));

        mvc.perform(get("/resend-verify-otp"))
                .andExpect(status().isBadRequest());

        // Email không đúng định dạng vẫn được controller xử lý an toàn không ném exception
        mvc.perform(get("/resend-verify-otp").param("email", "invalid-email"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/verify-otp?email=invalid-email"));
    }

    @Test
    @DisplayName("UTC38 UTCID03 B: email rỗng → xử lý an toàn không văng exception")
    void UTC38_UTCID03_emptyEmailHandled() throws Exception {
        mvc.perform(get("/resend-verify-otp").param("email", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/verify-otp?email="));
    }

    @Test
    @DisplayName("UTC38 UTCID04 B: gửi lại OTP thay thế OTP cũ trong otpStore và lưu AuthToken mới xác thực được")
    void UTC38_UTCID04_newOtpReplacesOldOtpInStore() throws Exception {
        String email = "utc38_replace@example.com";
        assertTrue(userService.registerStudent("Vinh Replace", email, "Password@123"));
        String firstOtp = currentOtpInStore(email);
        assertNotNull(firstOtp);

        mvc.perform(get("/resend-verify-otp").param("email", email))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        String secondOtp = currentOtpInStore(email);
        assertNotNull(secondOtp);
        assertTrue(secondOtp.matches("\\d{6}"));
        assertTrue(authTokenRepository.findByTokenHash(authTokenService.hashToken(secondOtp + "_" + email)).isPresent());
    }
}

