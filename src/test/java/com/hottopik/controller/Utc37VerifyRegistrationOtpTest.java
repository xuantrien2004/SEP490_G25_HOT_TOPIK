package com.hottopik.controller;

import com.hottopik.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * UTC37 – Verify Registration OTP (AuthController.handleVerifyOtp & UserService.verifyRegistrationOtp).
 */
class Utc37VerifyRegistrationOtpTest extends VinhthTestSupport {

    private static final String OTP_ERROR =
            "Mã OTP không chính xác hoặc đã hết hạn (quá 5 phút). Vui lòng thử lại!";

    @Test
    @DisplayName("UTC37 UTCID01 N: OTP đúng và còn hạn → kích hoạt tài khoản ACTIVE và redirect /onboarding")
    void UTC37_UTCID01_validOtpActivatesAccount() throws Exception {
        String email = "utc37_ok@example.com";
        assertTrue(userService.registerStudent("Vinh Learner", email, "Password@123"));
        String otp = currentOtpInStore(email);
        assertNotNull(otp);

        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/verify-otp")
                        .session(session)
                        .param("email", email)
                        .param("otpCode", otp))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/onboarding"));

        assertNotNull(session.getAttribute("LOGGED_IN_USER"));
        User saved = userRepository.findByEmail(email).orElseThrow();
        assertEquals("ACTIVE", saved.getStatus());
        assertNotNull(saved.getEmailVerifiedAt());
    }

    @Test
    @DisplayName("UTC37 UTCID02 A: OTP sai trong thời hạn 5 phút → ở lại auth/verify-otp với errorMessage")
    void UTC37_UTCID02_incorrectOtpRejected() throws Exception {
        String email = "utc37_wrong@example.com";
        assertTrue(userService.registerStudent("Vinh Wrong", email, "Password@123"));

        mvc.perform(post("/verify-otp")
                        .param("email", email)
                        .param("otpCode", "000000"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/verify-otp"))
                .andExpect(model().attribute("email", email))
                .andExpect(model().attribute("errorMessage", OTP_ERROR));

        User saved = userRepository.findByEmail(email).orElseThrow();
        assertEquals("PENDING_VERIFY", saved.getStatus());
    }

    @Test
    @DisplayName("UTC37 UTCID03 B: OTP đã hết hạn (> 5 phút) → từ chối xác thực, ở lại auth/verify-otp")
    void UTC37_UTCID03_expiredOtpRejected() throws Exception {
        String email = "utc37_expired@example.com";
        assertTrue(userService.registerStudent("Vinh Expired", email, "Password@123"));
        String otp = currentOtpInStore(email);
        assertNotNull(otp);

        expireOtp(email, otp);

        mvc.perform(post("/verify-otp")
                        .param("email", email)
                        .param("otpCode", otp))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/verify-otp"))
                .andExpect(model().attribute("errorMessage", OTP_ERROR));

        User saved = userRepository.findByEmail(email).orElseThrow();
        assertEquals("PENDING_VERIFY", saved.getStatus());
    }

    @Test
    @DisplayName("UTC37 UTCID04 B: OTP rỗng → từ chối xác thực, ở lại auth/verify-otp")
    void UTC37_UTCID04_emptyOtpRejected() throws Exception {
        String email = "utc37_empty@example.com";
        assertTrue(userService.registerStudent("Vinh Empty", email, "Password@123"));

        mvc.perform(post("/verify-otp")
                        .param("email", email)
                        .param("otpCode", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/verify-otp"))
                .andExpect(model().attribute("errorMessage", OTP_ERROR));

        User saved = userRepository.findByEmail(email).orElseThrow();
        assertEquals("PENDING_VERIFY", saved.getStatus());
    }

    @Test
    @DisplayName("UTC37 UTCID05 A: dùng OTP cũ sau khi gửi lại (khi token cũ đã hết hiệu lực) → bị từ chối, OTP mới hợp lệ")
    void UTC37_UTCID05_oldOtpAfterResendRejectedAndNewOtpWorks() throws Exception {
        String email = "utc37_old_after_resend@example.com";
        assertTrue(userService.registerStudent("Vinh Resend", email, "Password@123"));
        String oldOtp = currentOtpInStore(email);
        assertNotNull(oldOtp);

        // Lưu ý thực tế code: resendRegistrationOtp ghi đè otpStore trong RAM và tạo AuthToken mới trong DB
        assertTrue(userService.resendRegistrationOtp(email));
        String newOtp = currentOtpInStore(email);
        assertNotNull(newOtp);
        if (oldOtp.equals(newOtp)) {
            assertTrue(userService.resendRegistrationOtp(email));
            newOtp = currentOtpInStore(email);
        }
        markDbOtpUsed(email, oldOtp);

        // OTP cũ không còn hiệu lực ở cả otpStore lẫn DB token
        mvc.perform(post("/verify-otp")
                        .param("email", email)
                        .param("otpCode", oldOtp))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/verify-otp"))
                .andExpect(model().attribute("errorMessage", OTP_ERROR));

        // OTP mới kích hoạt thành công
        mvc.perform(post("/verify-otp")
                        .param("email", email)
                        .param("otpCode", newOtp))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/onboarding"));
    }
}

