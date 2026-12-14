package com.hottopik.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hottopik.dto.UserDTO;
import com.hottopik.entity.AuthToken;
import com.hottopik.entity.User;
import com.hottopik.repository.AuthTokenRepository;
import com.hottopik.repository.UserRepository;
import com.hottopik.service.AdminSystemService;
import com.hottopik.service.ApprovalService;
import com.hottopik.service.AuthTokenService;
import com.hottopik.service.OperationService;
import com.hottopik.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Lớp nền dùng chung cho toàn bộ bộ test UTC36–UTC42 và UTC55–UTC62 của VinhTH.
 * Chạy trên Spring Boot Test + MockMvc + H2 (profile test) với rollback sau mỗi test case
 * và khôi phục trạng thái in-memory trong UserService để đảm bảo các test độc lập hoàn toàn.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public abstract class VinhthTestSupport {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected UserService userService;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected AuthTokenRepository authTokenRepository;

    @Autowired
    protected AuthTokenService authTokenService;

    @Autowired
    protected AdminSystemService adminSystemService;

    @Autowired
    protected OperationService operationService;

    @Autowired
    protected ApprovalService approvalService;

    protected final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    protected ObjectMapper objectMapper;

    /**
     * Khôi phục dữ liệu fallback trong RAM của UserService sau mỗi test method
     * để tránh rò rỉ dữ liệu giữa các UTCID.
     */
    @AfterEach
    void resetInMemoryUserServiceState() {
        Map<?, ?> usersMap = (Map<?, ?>) ReflectionTestUtils.getField(userService, "users");
        if (usersMap != null) {
            usersMap.clear();
        }
        Map<?, ?> otpStore = (Map<?, ?>) ReflectionTestUtils.getField(userService, "otpStore");
        if (otpStore != null) {
            otpStore.clear();
        }
        Map<?, ?> otpExpiry = (Map<?, ?>) ReflectionTestUtils.getField(userService, "otpExpiry");
        if (otpExpiry != null) {
            otpExpiry.clear();
        }
        userService.initSeedAccounts();
    }

    protected MockHttpSession sessionWith(UserDTO user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("LOGGED_IN_USER", user);
        return session;
    }

    protected UserDTO dtoUser(Long id, String role, String fullName, String email) {
        String roleName = switch (role.toUpperCase()) {
            case "ADMIN" -> "Quản trị viên (Admin)";
            case "OPERATION_MANAGER" -> "Operation Manager";
            case "CONTENT_MANAGER" -> "Content Manager";
            case "MENTOR", "TEACHER" -> "Giáo viên (Mentor)";
            default -> "Học viên";
        };
        return new UserDTO(
                id,
                email != null && email.contains("@") ? email.substring(0, email.indexOf('@')) : "user",
                email,
                "Test@123",
                fullName,
                role,
                roleName,
                "ACTIVE",
                null,
                "0912345678",
                "TOPIK_6",
                "TOPIK_5",
                false,
                null
        );
    }

    protected MockHttpSession adminSession() {
        return sessionWith(dtoUser(9001L, "ADMIN", "Vũ Minh Quân", "admin@hottopik.vn"));
    }

    protected MockHttpSession opManagerSession() {
        return sessionWith(dtoUser(9003L, "OPERATION_MANAGER", "Trần Quốc Tuấn", "operation@hottopik.vn"));
    }

    protected MockHttpSession contentManagerSession() {
        return sessionWith(dtoUser(9002L, "CONTENT_MANAGER", "Lê Thu Hà", "content@hottopik.vn"));
    }

    protected MockHttpSession teacherSession() {
        return sessionWith(dtoUser(9004L, "MENTOR", "Cô Mai (Mentor)", "mai.mentor@hottopik.vn"));
    }

    protected MockHttpSession learnerSession() {
        return sessionWith(dtoUser(9005L, "STUDENT", "Học viên Test", "learner@hottopik.vn"));
    }

    protected User createDbUser(String fullName, String email, String rawPassword, String role, String status, String phone) {
        String cleanEmail = email.trim().toLowerCase();
        User user = User.builder()
                .email(cleanEmail)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .displayName(fullName)
                .role(role)
                .status(status)
                .timezone("Asia/Ho_Chi_Minh")
                .build();
        return userRepository.saveAndFlush(user);
    }

    @SuppressWarnings("unchecked")
    protected UserDTO addInMemoryStaff(Long id, String fullName, String email, String role, String phone) {
        UserDTO dto = dtoUser(id, role, fullName, email);
        dto.setPhone(phone);
        Map<Long, UserDTO> usersMap = (Map<Long, UserDTO>) ReflectionTestUtils.getField(userService, "users");
        if (usersMap != null) {
            usersMap.put(id, dto);
        }
        return dto;
    }

    @SuppressWarnings("unchecked")
    protected String currentOtpInStore(String email) {
        Map<String, String> otpStore = (Map<String, String>) ReflectionTestUtils.getField(userService, "otpStore");
        if (otpStore == null || email == null) {
            return null;
        }
        return otpStore.get(email.trim().toLowerCase());
    }

    @SuppressWarnings("unchecked")
    protected void expireOtp(String email, String otp) {
        String cleanEmail = email.trim().toLowerCase();
        Map<String, LocalDateTime> otpExpiry =
                (Map<String, LocalDateTime>) ReflectionTestUtils.getField(userService, "otpExpiry");
        if (otpExpiry != null) {
            otpExpiry.put(cleanEmail, LocalDateTime.now().minusMinutes(10));
        }
        String tokenHash = authTokenService.hashToken(otp + "_" + cleanEmail);
        authTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            token.setExpiresAt(LocalDateTime.now().minusMinutes(10));
            authTokenRepository.saveAndFlush(token);
        });
    }

    /**
     * Thu hồi token DB của mã OTP cũ (nếu có) để mô phỏng chính xác trạng thái OTP cũ hết hiệu lực.
     */
    protected void markDbOtpUsed(String email, String otp) {
        String cleanEmail = email.trim().toLowerCase();
        String tokenHash = authTokenService.hashToken(otp + "_" + cleanEmail);
        authTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            token.setUsedAt(LocalDateTime.now());
            authTokenRepository.saveAndFlush(token);
        });
    }

    @SuppressWarnings("unchecked")
    protected void clearAllStaffAccountsInMemoryAndDb() {
        List<User> staffDb = userRepository.findAll().stream()
                .filter(u -> "ADMIN".equalsIgnoreCase(u.getRole())
                        || "CONTENT_MANAGER".equalsIgnoreCase(u.getRole())
                        || "OPERATION_MANAGER".equalsIgnoreCase(u.getRole())
                        || "MENTOR".equalsIgnoreCase(u.getRole()))
                .toList();
        userRepository.deleteAll(staffDb);
        userRepository.flush();

        Map<Long, UserDTO> usersMap = (Map<Long, UserDTO>) ReflectionTestUtils.getField(userService, "users");
        if (usersMap != null) {
            Iterator<Map.Entry<Long, UserDTO>> it = usersMap.entrySet().iterator();
            while (it.hasNext()) {
                UserDTO u = it.next().getValue();
                if (u.isAdmin() || u.isContentManager() || u.isOperationManager() || u.isMentor()) {
                    it.remove();
                }
            }
        }
    }
}
