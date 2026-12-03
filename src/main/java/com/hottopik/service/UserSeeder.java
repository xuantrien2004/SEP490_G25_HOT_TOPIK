package com.hottopik.service;

import com.hottopik.entity.User;
import com.hottopik.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Tự động ghi các tài khoản mẫu vào bảng users của CSDL đang dùng mỗi khi ứng dụng khởi động.
 * Đảm bảo các tài khoản luôn tồn tại trong DB, trạng thái ACTIVE và mật khẩu chuẩn xác (123456).
 */
@Slf4j
@Component
@Order(5)
public class UserSeeder implements ApplicationRunner {

    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private record SeedUser(String email, String rawPassword, String displayName, String role,
                             Short currentLevel, Short targetLevel, boolean isVip) {}

    private static final List<SeedUser> ACCOUNTS = List.of(
            new SeedUser("learner@hottopik.com", "123456", "Phạm Minh Anh", "STUDENT", (short) 1, (short) 2, false),
            new SeedUser("viplearner@hottopik.com", "123456", "Nguyễn Hoàng Nam", "STUDENT", (short) 3, (short) 5, true),
            new SeedUser("admin@hottopik.com", "123456", "Vũ Minh Quân", "ADMIN", (short) 6, (short) 6, false),
            new SeedUser("content@hottopik.com", "123456", "Lê Thu Hà", "CONTENT_MANAGER", (short) 6, (short) 5, false),
            new SeedUser("operation@hottopik.com", "123456", "Trần Quốc Tuấn", "OPERATION_MANAGER", (short) 4, (short) 3, false),
            new SeedUser("teacher2@hottopik.com", "123456", "Thầy Park", "MENTOR", (short) 6, (short) 6, false),
            new SeedUser("teacher@hottopik.com", "123456", "Cô Mai", "MENTOR", (short) 6, (short) 6, false)
    );

    public UserSeeder(UserRepository userRepository, JdbcTemplate jdbcTemplate) {
        this.userRepository = userRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Tự động khởi tạo và đồng bộ các tài khoản mẫu vào DB.
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (SeedUser seed : ACCOUNTS) {
            try {
                Optional<User> existingUserOpt = userRepository.findByEmail(seed.email());
                User user;
                if (existingUserOpt.isPresent()) {
                    user = existingUserOpt.get();
                    user.setPasswordHash(passwordEncoder.encode(seed.rawPassword())); // Băm mật khẩu bằng BCrypt
                    user.setStatus("ACTIVE"); // Kích hoạt sẵn để đăng nhập được ngay
                    user.setDisplayName(seed.displayName());
                    user.setRole(seed.role());
                    if (user.getEmailVerifiedAt() == null) {
                        user.setEmailVerifiedAt(LocalDateTime.now());
                    }
                    user.setFailedLoginCount((short) 0);
                    user.setLockedUntil(null);
                    user = userRepository.save(user); // Lưu tài khoản vào bảng users
                } else {
                    user = User.builder() // Tạo thực thể User mới từ cấu hình mẫu
                            .email(seed.email())
                            .passwordHash(passwordEncoder.encode(seed.rawPassword())) // Băm mật khẩu bằng BCrypt
                            .displayName(seed.displayName())
                            .role(seed.role())
                            .status("ACTIVE") // Kích hoạt sẵn để đăng nhập được ngay
                            .currentLevel(seed.currentLevel())
                            .targetLevel(seed.targetLevel())
                            .emailVerifiedAt(LocalDateTime.now())
                            .coinBalance(seed.isVip() ? 500 : 50)
                            .dailyGoalMinutes((short) (seed.isVip() ? 45 : 20))
                            .studiedDays(seed.isVip() ? 30 : 5)
                            .failedLoginCount((short) 0)
                            .build();
                    user = userRepository.save(user); // Lưu tài khoản vào bảng users
                }

                // Nếu là tài khoản VIP, tự động kích hoạt subscription nếu chưa có
                if (seed.isVip() && user.getId() != null) {
                    try {
                        Integer subCount = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM dbo.subscriptions WHERE user_id = ? AND status = 'ACTIVE'",
                                Integer.class, user.getId()
                        );
                        if (subCount == null || subCount == 0) {
                            jdbcTemplate.update(
                                    "INSERT INTO dbo.subscriptions (user_id, status, starts_at, ends_at) "
                                            + "VALUES (?, 'ACTIVE', SYSDATETIME(), DATEADD(year, 1, SYSDATETIME()))",
                                    user.getId()
                            );
                        }
                    } catch (Exception ex) {
                        log.warn("Không thể tạo subscription cho VIP user {}: {}", user.getEmail(), ex.getMessage());
                    }
                }
            } catch (Exception e) {
                log.warn("Không thể seed tài khoản {}: {}", seed.email(), e.getMessage());
            }
        }
    }
}
