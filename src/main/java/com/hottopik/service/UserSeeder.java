// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Entity người dùng
import com.hottopik.entity.User;
// Repository người dùng
import com.hottopik.repository.UserRepository;
// Lombok: tạo biến log
import lombok.extern.slf4j.Slf4j;
// Tham số khởi động ứng dụng
import org.springframework.boot.ApplicationArguments;
// Giao diện chạy code sau khi Spring khởi động xong
import org.springframework.boot.ApplicationRunner;
// Thứ tự chạy giữa các ApplicationRunner
import org.springframework.core.annotation.Order;
// Chạy SQL trực tiếp
import org.springframework.jdbc.core.JdbcTemplate;
// Băm mật khẩu BCrypt
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
// Đánh dấu lớp là Spring Bean
import org.springframework.stereotype.Component;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Thời điểm hiện tại
import java.time.LocalDateTime;
// Kiểu danh sách
import java.util.List;
// Giá trị có thể rỗng
import java.util.Optional;

// Tự động ghi các tài khoản mẫu vào bảng users của CSDL đang dùng mỗi khi ứng dụng khởi động.
// Đảm bảo các tài khoản luôn tồn tại trong DB, trạng thái ACTIVE và mật khẩu chuẩn xác (123456).
@Slf4j
// Spring tự tạo bean
@Component
// Chạy ở thứ tự 5 trong các ApplicationRunner
@Order(5)
public class UserSeeder implements ApplicationRunner { // khai báo class UserSeeder

    // Repository người dùng
    private final UserRepository userRepository;
    // Chạy SQL trực tiếp (tạo subscription VIP)
    private final JdbcTemplate jdbcTemplate;
    // Bộ băm mật khẩu
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    // Record 1 tài khoản mẫu: email, mật khẩu thô, tên hiển thị, vai trò, cấp hiện tại, cấp mục tiêu, có VIP không
    private record SeedUser(String email, String rawPassword, String displayName, String role,
                             Short currentLevel, Short targetLevel, boolean isVip) {} // tiếp câu lệnh của dòng trên

    // Danh sách tài khoản mẫu (1 học viên thường, 1 học viên VIP, Admin, Content, Operation, 2 Giáo viên)
    private static final List<SeedUser> ACCOUNTS = List.of(
            // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
            new SeedUser("learner@hottopik.com", "123456", "Phạm Minh Anh", "STUDENT", (short) 1, (short) 2, false), // tạo mới SeedUser
            new SeedUser("viplearner@hottopik.com", "123456", "Nguyễn Hoàng Nam", "STUDENT", (short) 3, (short) 5, true), // tạo mới SeedUser
            new SeedUser("admin@hottopik.com", "123456", "Vũ Minh Quân", "ADMIN", (short) 6, (short) 6, false), // tạo mới SeedUser
            new SeedUser("content@hottopik.com", "123456", "Lê Thu Hà", "CONTENT_MANAGER", (short) 6, (short) 5, false), // tạo mới SeedUser
            new SeedUser("operation@hottopik.com", "123456", "Trần Quốc Tuấn", "OPERATION_MANAGER", (short) 4, (short) 3, false), // tạo mới SeedUser
            new SeedUser("teacher2@hottopik.com", "123456", "Thầy Park", "MENTOR", (short) 6, (short) 6, false), // tạo mới SeedUser
            new SeedUser("teacher@hottopik.com", "123456", "Cô Mai", "MENTOR", (short) 6, (short) 6, false) // tạo mới SeedUser
    );

    // Constructor: Spring truyền repository + JdbcTemplate vào
    public UserSeeder(UserRepository userRepository, JdbcTemplate jdbcTemplate) {
        this.userRepository = userRepository; // gán userRepository do Spring truyền vào
        this.jdbcTemplate = jdbcTemplate; // gán jdbcTemplate do Spring truyền vào
    }

    // ===== CHẠY KHI ỨNG DỤNG KHỞI ĐỘNG =====
    // Tự động khởi tạo và đồng bộ các tài khoản mẫu vào DB.
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Override
    @Transactional // chạy trong giao dịch DB
    public void run(ApplicationArguments args) { // hàm run: run
        // Duyệt từng tài khoản mẫu
        for (SeedUser seed : ACCOUNTS) {
            try { // bắt lỗi cho khối lệnh bên dưới
                // Tìm tài khoản theo email
                Optional<User> existingUserOpt = userRepository.findByEmail(seed.email()); // → UserRepository.findByEmail() dòng 20
                User user; // khai báo biến user
                if (existingUserOpt.isPresent()) { // nếu existingUserOpt.isPresent()
                    // Đã có -> đặt lại mật khẩu, trạng thái, tên, vai trò, mở khóa
                    user = existingUserOpt.get();
                    user.setPasswordHash(passwordEncoder.encode(seed.rawPassword())); // Băm mật khẩu bằng BCrypt
                    user.setStatus("ACTIVE"); // Kích hoạt sẵn để đăng nhập được ngay
                    // Chỉ đặt tên mẫu khi tên đang trống: không ghi đè tên người dùng đã sửa ở trang hồ sơ
                    if (user.getDisplayName() == null || user.getDisplayName().isBlank()) user.setDisplayName(seed.displayName());
                    user.setRole(seed.role()); // gọi user.setRole()
                    // Chưa xác minh email -> đánh dấu đã xác minh
                    if (user.getEmailVerifiedAt() == null) {
                        user.setEmailVerifiedAt(LocalDateTime.now()); // gọi user.setEmailVerifiedAt()
                    }
                    // Xóa số lần đăng nhập sai và thời hạn khóa
                    user.setFailedLoginCount((short) 0);
                    user.setLockedUntil(null); // gọi user.setLockedUntil()
                    user = userRepository.save(user); // Lưu tài khoản vào bảng users
                } else { // trường hợp còn lại
                    user = User.builder() // Tạo thực thể User mới từ cấu hình mẫu
                            .email(seed.email())
                            .passwordHash(passwordEncoder.encode(seed.rawPassword())) // Băm mật khẩu bằng BCrypt
                            .displayName(seed.displayName())
                            .role(seed.role()) // gọi tiếp role()
                            .status("ACTIVE") // Kích hoạt sẵn để đăng nhập được ngay
                            .currentLevel(seed.currentLevel())
                            .targetLevel(seed.targetLevel()) // gọi tiếp targetLevel()
                            .emailVerifiedAt(LocalDateTime.now()) // gọi tiếp emailVerifiedAt()
                            // Xu ban đầu: VIP 500, thường 50
                            .coinBalance(seed.isVip() ? 500 : 50)
                            // Mục tiêu phút/ngày
                            .dailyGoalMinutes((short) (seed.isVip() ? 45 : 20))
                            // Số ngày đã học
                            .studiedDays(seed.isVip() ? 30 : 5)
                            .failedLoginCount((short) 0) // gọi tiếp failedLoginCount()
                            .build(); // tạo đối tượng
                    user = userRepository.save(user); // Lưu tài khoản vào bảng users
                }

                // Nếu là tài khoản VIP, tự động kích hoạt subscription nếu chưa có
                if (seed.isVip() && user.getId() != null) {
                    try { // bắt lỗi cho khối lệnh bên dưới
                        // Đếm gói ACTIVE của user
                        Integer subCount = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM dbo.subscriptions WHERE user_id = ? AND status = 'ACTIVE'", // tiếp chuỗi của dòng trên
                                Integer.class, user.getId() // tiếp câu lệnh của dòng trên
                        );
                        // Chưa có -> INSERT gói 1 năm
                        if (subCount == null || subCount == 0) {
                            jdbcTemplate.update( // gọi jdbcTemplate.update()
                                    "INSERT INTO dbo.subscriptions (user_id, status, starts_at, ends_at) " // tiếp chuỗi của dòng trên
                                            + "VALUES (?, 'ACTIVE', SYSDATETIME(), DATEADD(year, 1, SYSDATETIME()))", // tiếp biểu thức của dòng trên
                                    user.getId() // tiếp câu lệnh của dòng trên
                            );
                        }
                    } catch (Exception ex) { // nếu gặp lỗi Exception
                        // Lỗi -> chỉ ghi cảnh báo, không chặn khởi động
                        log.warn("Không thể tạo subscription cho VIP user {}: {}", user.getEmail(), ex.getMessage());
                    }
                }
            } catch (Exception e) { // nếu gặp lỗi Exception
                // Lỗi 1 tài khoản -> ghi cảnh báo, tiếp tục tài khoản khác
                log.warn("Không thể seed tài khoản {}: {}", seed.email(), e.getMessage());
            }
        }
    }
}
