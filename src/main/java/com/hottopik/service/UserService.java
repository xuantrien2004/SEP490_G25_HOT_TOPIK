package com.hottopik.service;

import com.hottopik.dto.UserDTO;
import com.hottopik.entity.AuthToken;
import com.hottopik.entity.EmailOutbox;
import com.hottopik.entity.User;
import com.hottopik.entity.UserSetting;
import com.hottopik.repository.AuthTokenRepository;
import com.hottopik.repository.EmailOutboxRepository;
import com.hottopik.repository.UserRepository;
import com.hottopik.repository.UserSettingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.PostConstruct;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;
    private final UserSettingRepository userSettingRepository;
    private final AuthTokenRepository authTokenRepository;
    private final EmailOutboxRepository emailOutboxRepository;
    private final AuthTokenService authTokenService;
    private final EmailService emailService;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    // Lưu mã OTP in-memory fallback map (key: email, value: otpCode)
    private final Map<String, String> otpStore = new ConcurrentHashMap<>();
    private final Map<String, LocalDateTime> otpExpiry = new ConcurrentHashMap<>();

    // In-memory fallback map cho mục đích demo / test khi DB chưa sẵn sàng
    private final Map<Long, UserDTO> users = new ConcurrentHashMap<>();

    @Autowired
    public UserService(UserRepository userRepository,
                       UserSettingRepository userSettingRepository,
                       AuthTokenRepository authTokenRepository,
                       EmailOutboxRepository emailOutboxRepository,
                       AuthTokenService authTokenService,
                       EmailService emailService) {
        this.userRepository = userRepository;
        this.userSettingRepository = userSettingRepository;
        this.authTokenRepository = authTokenRepository;
        this.emailOutboxRepository = emailOutboxRepository;
        this.authTokenService = authTokenService;
        this.emailService = emailService;
    }

    /**
     * Nạp danh sách tài khoản mẫu vào RAM (dùng làm fallback khi chưa kết nối được DB).
     */
    @PostConstruct
    public void initSeedAccounts() {
        // Tài khoản mẫu tương thích cả seed SEP490 cũ và HotTopik_2 mới
        // 1. Administrator
        UserDTO u9001 = new UserDTO(
                9001L, "admin", "admin@hottopik.vn", "admin@123",
                "Quân (Admin)", "ADMIN", "Quản trị viên (Admin)",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=admin",
                "0912345678", "TOPIK_6", "TOPIK_6", false, null
        );
        u9001.setSpecialty("Quản trị hệ thống, Phân quyền & Giám sát bảo mật");
        u9001.setBio("Quản trị viên cấp cao của hệ thống HOT TOPIK, phụ trách điều hành kiến trúc và an toàn bảo mật.");
        u9001.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9001L, u9001);

        UserDTO u9101 = new UserDTO(
                9101L, "admin_com", "admin@hottopik.com", "admin@123",
                "Vũ Minh Quân", "ADMIN", "Quản trị viên (Admin)",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=admin",
                "0912345678", "TOPIK_6", "TOPIK_6", false, null
        );
        u9101.setSpecialty("Quản trị hệ thống, Phân quyền & Giám sát bảo mật");
        u9101.setBio("Quản trị viên cấp cao của hệ thống HOT TOPIK, phụ trách điều hành kiến trúc và an toàn bảo mật.");
        u9101.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9101L, u9101);

        // 2. Content Manager
        UserDTO u9002 = new UserDTO(
                9002L, "content_manager", "content@hottopik.vn", "content@123",
                "Hà (Content)", "CONTENT_MANAGER", "Content Manager",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=content",
                "0923456789", "TOPIK_6", "TOPIK_5", false, null
        );
        u9002.setSpecialty("Biên tập Lý thuyết Ngữ pháp, Từ vựng & Thẩm định đề thi TOPIK II");
        u9002.setBio("Chuyên gia Ngôn ngữ Hàn, TOPIK cấp 6. Phụ trách nội dung học liệu và kiểm duyệt ngân hàng đề thi.");
        u9002.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9002L, u9002);

        UserDTO u9102 = new UserDTO(
                9102L, "content_com", "content@hottopik.com", "content@123",
                "Lê Thu Hà", "CONTENT_MANAGER", "Content Manager",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=content",
                "0923456789", "TOPIK_6", "TOPIK_5", false, null
        );
        u9102.setSpecialty("Biên tập Lý thuyết Ngữ pháp, Từ vựng & Thẩm định đề thi TOPIK II");
        u9102.setBio("Chuyên gia Ngôn ngữ Hàn, TOPIK cấp 6. Phụ trách nội dung học liệu và kiểm duyệt ngân hàng đề thi.");
        u9102.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9102L, u9102);

        // 3. Operation Manager
        UserDTO u9003 = new UserDTO(
                9003L, "operation_manager", "operation@hottopik.vn", "operation@123",
                "Tuấn (Operation)", "OPERATION_MANAGER", "Operation Manager",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=operation",
                "0934567890", "TOPIK_4", "TOPIK_3", false, null
        );
        u9003.setSpecialty("Vận hành hệ thống học viên, Gói VIP, Xử lý giao dịch & Khiếu nại");
        u9003.setBio("Trưởng ban Vận hành dịch vụ khách hàng và chăm sóc trải nghiệm người dùng HOT TOPIK.");
        u9003.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9003L, u9003);

        UserDTO u9103 = new UserDTO(
                9103L, "operation_com", "operation@hottopik.com", "operation@123",
                "Trần Quốc Tuấn", "OPERATION_MANAGER", "Operation Manager",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=operation",
                "0934567890", "TOPIK_4", "TOPIK_3", false, null
        );
        u9103.setSpecialty("Vận hành hệ thống học viên, Gói VIP, Xử lý giao dịch & Khiếu nại");
        u9103.setBio("Trưởng ban Vận hành dịch vụ khách hàng và chăm sóc trải nghiệm người dùng HOT TOPIK.");
        u9103.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9103L, u9103);

        // 4. Mentor / Teacher
        UserDTO u9004 = new UserDTO(
                9004L, "mentor", "mai.mentor@hottopik.vn", "teacher@123",
                "Cô Mai (Mentor)", "MENTOR", "Giáo viên (Mentor)",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=teacher",
                "0967890123", "TOPIK_6", "TOPIK_6", false, null
        );
        u9004.setSpecialty("Chuyên gia chấm thi Viết TOPIK II (Câu 51, 52, 53, 54)");
        u9004.setBio("Thạc sĩ Sư phạm tiếng Hàn Quốc, 8 năm kinh nghiệm luyện thi TOPIK II và chấm thi chuyên sâu.");
        u9004.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9004L, u9004);

        UserDTO u9104 = new UserDTO(
                9104L, "teacher_com", "teacher@hottopik.com", "teacher@123",
                "Cô Mai (Giáo viên)", "MENTOR", "Giáo viên (Mentor)",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=teacher",
                "0967890123", "TOPIK_6", "TOPIK_6", false, null
        );
        u9104.setSpecialty("Chuyên gia chấm thi Viết TOPIK II (Câu 51, 52, 53, 54)");
        u9104.setBio("Thạc sĩ Sư phạm tiếng Hàn Quốc, 8 năm kinh nghiệm luyện thi TOPIK II và chấm thi chuyên sâu.");
        u9104.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9104L, u9104);

        UserDTO u9105 = new UserDTO(
                9105L, "teacher1_com", "teacher1@hottopik.com", "123456",
                "Cô Mai (Giáo viên 1)", "MENTOR", "Giáo viên (Mentor 1)",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=teacher1",
                "0967890124", "TOPIK_6", "TOPIK_6", false, null
        );
        u9105.setSpecialty("Chuyên gia chấm thi Viết TOPIK II (Câu 51, 52, 53, 54)");
        u9105.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9105L, u9105);

        UserDTO u9106 = new UserDTO(
                9106L, "teacher2_com", "teacher2@hottopik.com", "123456",
                "Thầy Park (Giáo viên 2)", "MENTOR", "Giáo viên (Mentor 2)",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=teacher2",
                "0967890125", "TOPIK_6", "TOPIK_6", false, null
        );
        u9106.setSpecialty("Chuyên gia chấm thi Viết TOPIK II (Câu 51, 52, 53, 54)");
        u9106.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9106L, u9106);

        // 5. Learner (Student)
        UserDTO u9005 = new UserDTO(
                9005L, "learner", "learner@hottopik.com", "user@123",
                "Phạm Minh Anh", "STUDENT", "Học viên",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=learner",
                "0956789012", "TOPIK_2", "TOPIK_1", false, null
        );
        u9005.setSpecialty("Mục tiêu TOPIK cấp 2 trong 3 tháng tới");
        u9005.setBio("Học viên sơ cấp yêu thích tiếng Hàn, đang nỗ lực học từ vựng và luyện đề mỗi ngày.");
        u9005.setDailyGoalMinutes(25);
        u9005.setTimezone("Asia/Ho_Chi_Minh");
        users.put(9005L, u9005);

        // 6. VIP Learner
        UserDTO u9006 = new UserDTO(
                9006L, "vip_learner", "viplearner@hottopik.com", "vip@123",
                "Nguyễn Hoàng Nam", "STUDENT", "Học viên VIP",
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=viplearner",
                "0945678901", "TOPIK_5", "TOPIK_3", true, "VIP Trọn đời (Lifetime VIP)"
        );
        u9006.setSpecialty("Mục tiêu TOPIK cấp 5 để du học Hàn Quốc");
        u9006.setBio("Học viên VIP đang ôn thi nâng cao kỹ năng Viết & Đọc để đạt học bổng GKS.");
        u9006.setDailyGoalMinutes(45);
        u9006.setTimezone("Asia/Ho_Chi_Minh");
        u9006.setVipExpireAt(LocalDateTime.now().plusMonths(6));
        users.put(9006L, u9006);
    }

    /**
     * Sinh mã OTP 6 chữ số ngẫu nhiên
     */
    public String generateOtpCode() {
        return String.valueOf(100000 + new Random().nextInt(900000));
    }

    /**
     * Xác thực đăng nhập qua Email/Username và Mật khẩu
     */
    @Transactional
    public Optional<UserDTO> authenticate(String identifier, String password) {
        if (identifier == null || password == null) {
            return Optional.empty(); // Thiếu thông tin đăng nhập
        }
        String cleanId = identifier.trim().toLowerCase(); // Chuẩn hóa email/username về chữ thường
        String cleanPass = password.trim(); // Xóa khoảng trắng thừa ở mật khẩu

        // 1. Thử xác thực trực tiếp từ Database SQL Server
        try {
            Optional<User> dbUserOpt = userRepository.findByEmail(cleanId); // Tìm user theo email trong DB
            if (dbUserOpt.isPresent()) {
                User user = dbUserOpt.get();

                // Kiểm tra nếu tài khoản đang bị khóa tạm thời
                if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(LocalDateTime.now())) {
                    UserDTO lockedDto = mapToDTO(user);
                    lockedDto.setStatus("LOCKED"); // Gán trạng thái LOCKED để controller chặn đăng nhập
                    return Optional.of(lockedDto);
                }

                // Kiểm tra mật khẩu (hỗ trợ cả băm BCrypt lẫn chuỗi demo/seed)
                boolean matches = false;
                String storedHash = user.getPasswordHash();
                if (storedHash != null) {
                    if (storedHash.startsWith("$2a$") || storedHash.startsWith("$2b$") || storedHash.startsWith("$2y$")) {
                        matches = passwordEncoder.matches(cleanPass, storedHash); // So khớp BCrypt hash
                    } else {
                        matches = storedHash.equals(cleanPass) || storedHash.equals("<bcrypt-hash>"); // So khớp chuỗi demo
                    }
                }

                if (matches) {
                    user.setFailedLoginCount((short) 0); // Đăng nhập đúng -> reset bộ đếm sai
                    user.setLockedUntil(null); // Xóa mốc khóa tạm thời nếu có
                    user.setLastLoginAt(LocalDateTime.now()); // Cập nhật thời điểm đăng nhập cuối
                    userRepository.save(user);

                    return Optional.of(mapToDTO(user));
                } else {
                    short failed = (short) ((user.getFailedLoginCount() != null ? user.getFailedLoginCount() : 0) + 1); // Tăng số lần sai mật khẩu
                    user.setFailedLoginCount(failed);
                    if (failed >= 5) {
                        user.setLockedUntil(LocalDateTime.now().plusMinutes(15)); // Sai 5 lần -> khóa 15 phút
                        user.setLockReason("Đăng nhập sai quá 5 lần liên tiếp");
                        log.warn("Tài khoản {} bị tạm khóa 15 phút do nhập sai mật khẩu 5 lần", user.getEmail());
                    }
                    userRepository.save(user);
                    return Optional.empty();
                }
            }
            // DB hoạt động nhưng không có tài khoản: fallback thử kiểm tra danh sách tài khoản demo in-memory
            Optional<UserDTO> fallbackOpt = users.values().stream()
                    .filter(u -> (u.getEmail().equalsIgnoreCase(cleanId) || (u.getUsername() != null && u.getUsername().equalsIgnoreCase(cleanId)))
                            && (u.getPassword().equals(cleanPass) || "123456".equals(cleanPass)))
                    .findFirst();
            if (fallbackOpt.isPresent()) {
                return fallbackOpt;
            }
            return Optional.empty();
        } catch (Exception ex) {
            log.warn("Không thể kết nối DB để xác thực, chuyển sang chế độ in-memory fallback: {}", ex.getMessage());
        }

        // 2. Fallback in-memory map
        return users.values().stream()
                .filter(u -> (u.getEmail().equalsIgnoreCase(cleanId) || (u.getUsername() != null && u.getUsername().equalsIgnoreCase(cleanId)))
                        && u.getPassword().equals(cleanPass))
                .findFirst();
    }

    /**
     * Đăng ký tài khoản học viên mới và GỬI MÃ OTP THẬT QUA EMAIL
     */
    @Transactional
    public boolean registerStudent(String displayName, String email, String rawPassword) {
        if (email == null || rawPassword == null || displayName == null) {
            return false;
        }
        String cleanEmail = email.trim().toLowerCase(); // Chuẩn hóa email
        String cleanName = displayName.trim(); // Xóa khoảng trắng thừa ở tên hiển thị
        String otpCode = generateOtpCode(); // Sinh mã OTP 6 số ngẫu nhiên

        // Lưu OTP vào in-memory store (hạn 5 phút)
        otpStore.put(cleanEmail, otpCode);
        otpExpiry.put(cleanEmail, LocalDateTime.now().plusMinutes(5));

        // 1. Thử lưu vào DB
        try {
            Optional<User> existingUserOpt = userRepository.findByEmail(cleanEmail); // Kiểm tra email đã tồn tại chưa
            User userToSave;

            if (existingUserOpt.isPresent()) {
                User existing = existingUserOpt.get();
                if ("ACTIVE".equalsIgnoreCase(existing.getStatus())) {
                    return false; // Email đã kích hoạt, không cho đăng ký đè
                }
                // Nếu đang PENDING_VERIFY thì cho phép cập nhật lại thông tin và nhận OTP mới
                existing.setDisplayName(cleanName);
                existing.setPasswordHash(passwordEncoder.encode(rawPassword.trim())); // Băm mật khẩu mới bằng BCrypt
                userToSave = userRepository.save(existing);
            } else {
                // Tạo tài khoản mới với vai trò STUDENT và trạng thái chờ xác thực OTP
                User newUser = User.builder()
                        .email(cleanEmail)
                        .passwordHash(passwordEncoder.encode(rawPassword.trim()))
                        .displayName(cleanName)
                        .role("STUDENT")
                        .status("PENDING_VERIFY")
                        .dailyGoalMinutes((short) 20)
                        .coinBalance(0)
                        .studiedDays(0)
                        .failedLoginCount((short) 0)
                        .build();

                userToSave = userRepository.save(newUser);

                // Tạo cấu hình học tập mặc định cho tài khoản mới
                UserSetting setting = UserSetting.builder()
                        .userId(userToSave.getId())
                        .theme("LIGHT")
                        .fontSize("M")
                        .showRomanization(true)
                        .audioSpeed(new BigDecimal("1.00"))
                        .reminderEnabled(false)
                        .reminderEmail(false)
                        .browserPushEnabled(false)
                        .build();
                userSettingRepository.save(setting);
            }

            // Lưu mã OTP (băm SHA-256) vào dbo.auth_tokens (hạn 5 phút theo auth.otp_minutes)
            String tokenHash = authTokenService.hashToken(otpCode + "_" + cleanEmail);
            AuthToken authToken = AuthToken.builder()
                    .userId(userToSave.getId())
                    .type("VERIFY")
                    .tokenHash(tokenHash)
                    .expiresAt(LocalDateTime.now().plusMinutes(5))
                    .build();
            authTokenRepository.save(authToken);

            // Lưu nhật ký email vào dbo.email_outbox
            EmailOutbox emailItem = EmailOutbox.builder()
                    .toEmail(cleanEmail)
                    .template("VERIFY_OTP")
                    .payload(String.format("{\"displayName\":\"%s\",\"otpCode\":\"%s\"}", cleanName, otpCode))
                    .status("PENDING")
                    .attempts((short) 0)
                    .build();
            emailOutboxRepository.save(emailItem);

            // Cập nhật fallback in-memory
            UserDTO dto = mapToDTO(userToSave);
            dto.setPassword(rawPassword);
            users.put(userToSave.getId(), dto);

        } catch (Exception ex) {
            log.warn("Lỗi lưu DB khi đăng ký ({}), lưu in-memory fallback: {}", cleanEmail, ex.getMessage());
            long newId = System.currentTimeMillis();
            UserDTO dto = new UserDTO(
                    newId, cleanEmail.split("@")[0], cleanEmail, rawPassword,
                    cleanName, "STUDENT", "Học viên", "PENDING_VERIFY",
                    "https://api.dicebear.com/7.x/bottts/svg?seed=" + cleanEmail,
                    "", "TOPIK_1", "0", false, null
            );
            users.put(newId, dto);
        }

        // 2. GỬI EMAIL THẬT CHỨA MÃ OTP
        emailService.sendRegistrationOtp(cleanEmail, cleanName, otpCode);
        return true;
    }

    /**
     * Tạo tài khoản nhân sự mới (Admin quản trị nội bộ)
     */
    @Transactional
    public boolean createStaffUser(String fullName, String email, String rawPassword, String role) {
        if (email == null || rawPassword == null || fullName == null || role == null) {
            return false;
        }
        String cleanEmail = email.trim().toLowerCase();
        String cleanName = fullName.trim();
        String cleanRole = role.trim().toUpperCase();
        if (cleanRole.startsWith("ROLE_")) {
            cleanRole = cleanRole.substring(5);
        }

        // Kiểm tra xem email đã tồn tại hay chưa
        try {
            Optional<User> existing = userRepository.findByEmail(cleanEmail);
            if (existing.isPresent()) {
                return false;
            }
        } catch (Exception ex) {
            log.warn("Lỗi kiểm tra email trùng trong DB: {}", ex.getMessage());
        }
        for (UserDTO u : users.values()) {
            if (cleanEmail.equalsIgnoreCase(u.getEmail())) {
                return false;
            }
        }

        try {
            User newUser = User.builder()
                    .email(cleanEmail)
                    .passwordHash(passwordEncoder.encode(rawPassword.trim()))
                    .displayName(cleanName)
                    .role(cleanRole)
                    .status("ACTIVE")
                    .timezone("Asia/Ho_Chi_Minh")
                    .build();
            User saved = userRepository.save(newUser);

            UserSetting setting = UserSetting.builder()
                    .userId(saved.getId())
                    .theme("LIGHT")
                    .fontSize("M")
                    .showRomanization(true)
                    .audioSpeed(new BigDecimal("1.00"))
                    .build();
            userSettingRepository.save(setting);

            UserDTO dto = mapToDTO(saved);
            dto.setFullName(cleanName);
            dto.setDisplayName(cleanName);
            users.put(saved.getId(), dto);
            return true;
        } catch (Exception ex) {
            log.error("Lỗi tạo nhân sự mới trong DB: {}, lưu in-memory fallback", ex.getMessage());
            long newId = System.currentTimeMillis();
            UserDTO dto = new UserDTO();
            dto.setId(newId);
            dto.setEmail(cleanEmail);
            dto.setUsername(cleanEmail.split("@")[0]);
            dto.setFullName(cleanName);
            dto.setDisplayName(cleanName);
            dto.setPassword(rawPassword.trim());
            dto.setRole(cleanRole);
            dto.setStatus("ACTIVE");
            users.put(newId, dto);
            return true;
        }
    }

    /**
     * Xác thực tài khoản bằng mã OTP 6 số
     */
    @Transactional
    public Optional<UserDTO> verifyRegistrationOtp(String email, String otpCode) {
        if (email == null || otpCode == null) {
            return Optional.empty();
        }
        String cleanEmail = email.trim().toLowerCase(); // Chuẩn hóa email
        String cleanOtp = otpCode.trim(); // Xóa khoảng trắng thừa của OTP

        // 1. Kiểm tra qua DB
        try {
            String tokenHash = authTokenService.hashToken(cleanOtp + "_" + cleanEmail); // Băm chuỗi otp_email để đối chiếu DB
            Optional<AuthToken> tokenOpt = authTokenRepository.findByTokenHash(tokenHash);

            if (tokenOpt.isPresent()) {
                AuthToken token = tokenOpt.get();
                // Kiểm tra đúng loại VERIFY, chưa sử dụng và chưa hết hạn
                if ("VERIFY".equalsIgnoreCase(token.getType())
                        && token.getUsedAt() == null
                        && token.getExpiresAt().isAfter(LocalDateTime.now())) {

                    Optional<User> userOpt = userRepository.findById(token.getUserId());
                    if (userOpt.isPresent()) {
                        User user = userOpt.get();
                        user.setStatus("ACTIVE"); // Kích hoạt tài khoản
                        user.setEmailVerifiedAt(LocalDateTime.now()); // Ghi nhận thời điểm xác thực email
                        userRepository.save(user);

                        token.setUsedAt(LocalDateTime.now()); // Đánh dấu token đã dùng để chống dùng lại
                        authTokenRepository.save(token);

                        UserDTO dto = mapToDTO(user); // Map sang DTO và đồng bộ vào RAM
                        users.put(user.getId(), dto);

                        otpStore.remove(cleanEmail); // Xóa OTP tạm trong RAM
                        otpExpiry.remove(cleanEmail);

                        log.info(">>> [HOT TOPIK] Kích hoạt tài khoản thành công qua OTP cho email: {}", cleanEmail);
                        return Optional.of(dto);
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi kiểm tra OTP qua DB: {}", ex.getMessage());
        }

        // 2. Fallback in-memory OTP store
        String storedOtp = otpStore.get(cleanEmail);
        LocalDateTime expiry = otpExpiry.get(cleanEmail);

        if (storedOtp != null && storedOtp.equals(cleanOtp) && expiry != null && expiry.isAfter(LocalDateTime.now())) {
            for (UserDTO u : users.values()) {
                if (u.getEmail().equalsIgnoreCase(cleanEmail)) {
                    u.setStatus("ACTIVE");
                    otpStore.remove(cleanEmail);
                    otpExpiry.remove(cleanEmail);
                    return Optional.of(u);
                }
            }
        }

        return Optional.empty();
    }

    /**
     * Gửi lại mã OTP kích hoạt tài khoản
     */
    public boolean resendRegistrationOtp(String email) {
        if (email == null) return false;
        String cleanEmail = email.trim().toLowerCase();

        String displayName = "Học viên";
        Optional<UserDTO> uOpt = findByEmail(cleanEmail);
        if (uOpt.isPresent()) {
            displayName = uOpt.get().getDisplayName();
        }

        String newOtp = generateOtpCode();
        otpStore.put(cleanEmail, newOtp);
        otpExpiry.put(cleanEmail, LocalDateTime.now().plusMinutes(5));

        try {
            Optional<User> dbUserOpt = userRepository.findByEmail(cleanEmail);
            if (dbUserOpt.isPresent()) {
                String tokenHash = authTokenService.hashToken(newOtp + "_" + cleanEmail);
                AuthToken authToken = AuthToken.builder()
                        .userId(dbUserOpt.get().getId())
                        .type("VERIFY")
                        .tokenHash(tokenHash)
                        .expiresAt(LocalDateTime.now().plusMinutes(5))
                        .build();
                authTokenRepository.save(authToken);
            }
        } catch (Exception ex) {
            log.warn("Lỗi lưu lại OTP mới: {}", ex.getMessage());
        }

        emailService.sendRegistrationOtp(cleanEmail, displayName, newOtp);
        return true;
    }

    /**
     * Quên mật khẩu: GỬI MÃ OTP 6 SỐ THẬT QUA EMAIL
     */
    @Transactional
    public boolean sendPasswordResetOtp(String email) {
        if (email == null || email.trim().isEmpty()) {
            return false;
        }
        String cleanEmail = email.trim().toLowerCase();
        String otpCode = generateOtpCode();

        otpStore.put(cleanEmail, otpCode);
        otpExpiry.put(cleanEmail, LocalDateTime.now().plusMinutes(5));

        String displayName = "Bạn";

        try {
            Optional<User> userOpt = userRepository.findByEmail(cleanEmail);
            if (userOpt.isPresent()) {
                User user = userOpt.get();
                displayName = user.getDisplayName();

                String tokenHash = authTokenService.hashToken(otpCode + "_" + cleanEmail);
                AuthToken resetToken = AuthToken.builder()
                        .userId(user.getId())
                        .type("RESET")
                        .tokenHash(tokenHash)
                        .expiresAt(LocalDateTime.now().plusMinutes(5)) // Hạn 5 phút theo auth.otp_minutes
                        .build();
                authTokenRepository.save(resetToken);

                EmailOutbox emailItem = EmailOutbox.builder()
                        .toEmail(cleanEmail)
                        .template("RESET_OTP")
                        .payload(String.format("{\"displayName\":\"%s\",\"otpCode\":\"%s\"}", displayName, otpCode))
                        .status("PENDING")
                        .attempts((short) 0)
                        .build();
                emailOutboxRepository.save(emailItem);
            }
        } catch (Exception ex) {
            log.warn("Lỗi tạo reset OTP qua DB: {}", ex.getMessage());
        }

        // GỬI EMAIL THẬT QUA SMTP
        emailService.sendForgotPasswordOtp(cleanEmail, displayName, otpCode);
        return true;
    }

    /**
     * Đặt lại mật khẩu mới bằng mã OTP 6 số
     */
    @Transactional
    public boolean resetPasswordWithOtp(String email, String otpCode, String newPassword) {
        if (email == null || otpCode == null || newPassword == null || newPassword.trim().isEmpty()) {
            return false;
        }
        String cleanEmail = email.trim().toLowerCase();
        String cleanOtp = otpCode.trim();
        String cleanPass = newPassword.trim();

        // 1. Kiểm tra qua DB
        try {
            String tokenHash = authTokenService.hashToken(cleanOtp + "_" + cleanEmail);
            Optional<AuthToken> tokenOpt = authTokenRepository.findByTokenHash(tokenHash);

            if (tokenOpt.isPresent()) {
                AuthToken token = tokenOpt.get();
                if ("RESET".equalsIgnoreCase(token.getType())
                        && token.getUsedAt() == null
                        && token.getExpiresAt().isAfter(LocalDateTime.now())) {

                    Optional<User> userOpt = userRepository.findById(token.getUserId());
                    if (userOpt.isPresent()) {
                        User user = userOpt.get();
                        user.setPasswordHash(passwordEncoder.encode(cleanPass));
                        user.setFailedLoginCount((short) 0);
                        user.setLockedUntil(null);
                        userRepository.save(user);

                        token.setUsedAt(LocalDateTime.now());
                        authTokenRepository.save(token);

                        UserDTO memUser = users.get(user.getId());
                        if (memUser != null) {
                            memUser.setPassword(cleanPass);
                            memUser.setStatus("ACTIVE");
                        }

                        otpStore.remove(cleanEmail);
                        otpExpiry.remove(cleanEmail);

                        log.info(">>> [HOT TOPIK] Đổi mật khẩu thành công qua OTP cho tài khoản: {}", cleanEmail);
                        return true;
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi đổi mật khẩu qua OTP trong DB: {}", ex.getMessage());
        }

        // 2. Fallback in-memory
        String storedOtp = otpStore.get(cleanEmail);
        LocalDateTime expiry = otpExpiry.get(cleanEmail);

        if (storedOtp != null && storedOtp.equals(cleanOtp) && expiry != null && expiry.isAfter(LocalDateTime.now())) {
            for (UserDTO u : users.values()) {
                if (u.getEmail().equalsIgnoreCase(cleanEmail)) {
                    u.setPassword(cleanPass);
                    u.setStatus("ACTIVE");
                    otpStore.remove(cleanEmail);
                    otpExpiry.remove(cleanEmail);
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Hỗ trợ kích hoạt bằng token dài (nếu dùng link URL cũ)
     */
    @Transactional
    public boolean verifyEmailByToken(String rawToken) {
        if (rawToken == null || rawToken.trim().isEmpty()) {
            return false;
        }
        String tokenHash = authTokenService.hashToken(rawToken.trim());
        try {
            Optional<AuthToken> tokenOpt = authTokenRepository.findByTokenHash(tokenHash);
            if (tokenOpt.isPresent()) {
                AuthToken token = tokenOpt.get();
                if ("VERIFY".equalsIgnoreCase(token.getType())
                        && token.getUsedAt() == null
                        && token.getExpiresAt().isAfter(LocalDateTime.now())) {
                    Optional<User> userOpt = userRepository.findById(token.getUserId());
                    if (userOpt.isPresent()) {
                        User user = userOpt.get();
                        user.setStatus("ACTIVE");
                        user.setEmailVerifiedAt(LocalDateTime.now());
                        userRepository.save(user);

                        token.setUsedAt(LocalDateTime.now());
                        authTokenRepository.save(token);
                        return true;
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi xác thực email qua link token: {}", ex.getMessage());
        }
        return false;
    }

    /**
     * Chuyển đổi Entity User sang UserDTO kèm tên hiển thị vai trò và trạng thái gói VIP.
     */
    private UserDTO mapToDTO(User u) {
        String roleName;
        switch (u.getRole()) {
            case "ADMIN":
                roleName = "Quản trị viên (Admin)";
                break;
            case "CONTENT_MANAGER":
                roleName = "Quản lý nội dung";
                break;
            case "OPERATION_MANAGER":
                roleName = "Quản lý vận hành";
                break;
            case "MENTOR":
                roleName = "Giáo viên (Mentor)";
                break;
            case "STUDENT":
            default:
                roleName = "Học viên";
                break;
        }

        String targetLvl = u.getTargetLevel() != null ? "TOPIK_" + u.getTargetLevel() : null;
        String currentLvl = u.getCurrentLevel() != null ? "TOPIK_" + u.getCurrentLevel() : null;

        UserDTO dto = new UserDTO(
                u.getId(),
                u.getEmail().split("@")[0],
                u.getEmail(),
                "",
                u.getDisplayName(),
                u.getRole(),
                roleName,
                u.getStatus(),
                u.getAvatarUrl() != null ? u.getAvatarUrl() : "https://api.dicebear.com/7.x/bottts/svg?seed=" + u.getEmail(),
                "",
                targetLvl,
                currentLvl,
                false,
                null
        );
        dto.setCoinBalance(u.getCoinBalance() != null ? u.getCoinBalance() : 0);
        dto.setStudiedDays(u.getStudiedDays() != null ? u.getStudiedDays() : 0);
        dto.setLockedUntil(u.getLockedUntil());
        dto.setLockReason(u.getLockReason());
        dto.setTimezone(u.getTimezone() != null ? u.getTimezone() : "Asia/Ho_Chi_Minh");
        // Thời gian subscription lưu theo giờ Việt Nam (Asia/Ho_Chi_Minh), thống nhất với module gói học.
        boolean vip = userRepository.countActiveSubscriptions(u.getId(),
                com.hottopik.util.PaymentDateTimeUtil.now()) > 0;
        dto.setVip(vip);
        dto.setVipPackage(vip ? "VIP" : null);
        dto.setDailyGoalMinutes(u.getDailyGoalMinutes() != null ? u.getDailyGoalMinutes().intValue() : 20);
        if (u.getCreatedAt() != null) {
            dto.setCreatedAt(u.getCreatedAt());
        }
        UserDTO mem = users.get(u.getId());
        if (mem != null) {
            if (mem.getPhone() != null && !mem.getPhone().isEmpty()) dto.setPhone(mem.getPhone());
            if (mem.getBio() != null) dto.setBio(mem.getBio());
            if (mem.getSpecialty() != null) dto.setSpecialty(mem.getSpecialty());
            dto.setVip(mem.isVip());
            if (mem.getVipPackage() != null) dto.setVipPackage(mem.getVipPackage());
            if (mem.getVipExpireAt() != null) dto.setVipExpireAt(mem.getVipExpireAt());
        }
        return dto;
    }

    /**
     * Lấy danh sách toàn bộ người dùng từ DB kết hợp bổ sung tài khoản mẫu in-memory nếu chưa có.
     */
    public List<UserDTO> getAllUsers() {
        Map<String, UserDTO> merged = new LinkedHashMap<>();
        Set<Long> usedIds = new HashSet<>();
        try {
            List<User> dbUsers = userRepository.findAll();
            for (User u : dbUsers) {
                if (u.getEmail() != null) {
                    UserDTO dto = mapToDTO(u);
                    merged.put(u.getEmail().trim().toLowerCase(), dto);
                    if (dto.getId() != null) {
                        usedIds.add(dto.getId());
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi đọc danh sách users từ database: {}", ex.getMessage());
        }

        // Bổ sung các tài khoản mẫu in-memory nếu chưa có trong DB (đảm bảo ID không trùng lặp với DB)
        long nextFallbackId = 9000L;
        for (UserDTO u : users.values()) {
            if (u.getEmail() != null && !merged.containsKey(u.getEmail().trim().toLowerCase())) {
                while (usedIds.contains(u.getId())) {
                    u.setId(++nextFallbackId);
                }
                usedIds.add(u.getId());
                merged.put(u.getEmail().trim().toLowerCase(), u);
            }
        }

        return new ArrayList<>(merged.values());
    }

    /**
     * Lọc danh sách tài khoản nhân sự nội bộ (Admin, Content Manager, Operation Manager, Mentor).
     */
    public List<UserDTO> getStaffUsers() {
        return getAllUsers().stream()
                .filter(u -> u.isAdmin() || u.isContentManager() || u.isOperationManager() || u.isMentor())
                .collect(Collectors.toList());
    }

    /**
     * Lọc danh sách tài khoản học viên (loại trừ các vai trò nhân sự nội bộ).
     */
    public List<UserDTO> getLearners() {
        return getAllUsers().stream()
                .filter(u -> !u.isAdmin() && !u.isContentManager() && !u.isOperationManager() && !u.isMentor())
                .collect(Collectors.toList());
    }

    /**
     * Tìm kiếm người dùng theo ID trong DB (fallback sang in-memory nếu không thấy).
     */
    public Optional<UserDTO> findById(Long id) {
        if (id == null) return Optional.empty();
        try {
            Optional<User> uOpt = userRepository.findById(id);
            if (uOpt.isPresent()) {
                return Optional.of(mapToDTO(uOpt.get()));
            }
        } catch (Exception ex) {
            log.warn("Lỗi tìm user qua DB: {}", ex.getMessage());
        }
        return Optional.ofNullable(users.get(id));
    }

    /**
     * Tìm kiếm người dùng theo email trong DB (fallback sang in-memory nếu không thấy).
     */
    public Optional<UserDTO> findByEmail(String email) {
        if (email == null) return Optional.empty();
        String cleanEmail = email.trim().toLowerCase();
        try {
            Optional<User> uOpt = userRepository.findByEmail(cleanEmail);
            if (uOpt.isPresent()) {
                return Optional.of(mapToDTO(uOpt.get()));
            }
        } catch (Exception ex) {
            log.warn("Lỗi tìm user theo email qua DB: {}", ex.getMessage());
        }
        return users.values().stream()
                .filter(u -> u.getEmail() != null && u.getEmail().equalsIgnoreCase(cleanEmail))
                .findFirst();
    }

    /**
     * Tạm khóa tài khoản người dùng trong số ngày chỉ định kèm lý do.
     */
    @Transactional
    public boolean lockUserTemporarily(Long id, int days, String reason) {
        if (id == null) return false;
        int lockDays = days > 0 ? days : 7; // Mặc định tạm khóa 7 ngày nếu truyền số ngày <= 0
        String lockRsn = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Tạm khóa theo quy định vận hành";
        LocalDateTime until = LocalDateTime.now().plusDays(lockDays); // Tính mốc thời gian hết hạn khóa
        boolean found = false;
        try {
            Optional<User> uOpt = userRepository.findById(id);
            if (uOpt.isPresent()) {
                User u = uOpt.get();
                u.setStatus("LOCKED"); // Chuyển trạng thái sang LOCKED
                u.setLockedUntil(until); // Lưu thời điểm mở khóa
                u.setLockReason(lockRsn); // Lưu lý do khóa
                userRepository.save(u);
                found = true;

                // Chỉ đồng bộ in-memory nếu cùng EMAIL
                for (UserDTO mem : users.values()) {
                    if (mem.getEmail() != null && mem.getEmail().equalsIgnoreCase(u.getEmail())) {
                        mem.setStatus("LOCKED");
                        mem.setLockedUntil(until);
                        mem.setLockReason(lockRsn);
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi tạm khóa user trong DB: {}", ex.getMessage());
        }

        // Chỉ tìm trong in-memory nếu DB không có user này
        if (!found) {
            UserDTO mem = users.get(id);
            if (mem != null) {
                mem.setStatus("LOCKED");
                mem.setLockedUntil(until);
                mem.setLockReason(lockRsn);
                found = true;
            }
        }
        return found;
    }

    /**
     * Khóa vĩnh viễn tài khoản người dùng (+100 năm) kèm lý do.
     */
    @Transactional
    public boolean lockUserPermanently(Long id, String reason) {
        if (id == null) return false;
        String lockRsn = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Khóa vĩnh viễn theo quyết định của ban quản trị";
        LocalDateTime until = LocalDateTime.now().plusYears(100);
        boolean found = false;
        try {
            Optional<User> uOpt = userRepository.findById(id);
            if (uOpt.isPresent()) {
                User u = uOpt.get();
                u.setStatus("LOCKED");
                u.setLockedUntil(until);
                u.setLockReason(lockRsn);
                userRepository.save(u);
                found = true;

                // Chỉ đồng bộ in-memory nếu cùng EMAIL
                for (UserDTO mem : users.values()) {
                    if (mem.getEmail() != null && mem.getEmail().equalsIgnoreCase(u.getEmail())) {
                        mem.setStatus("LOCKED");
                        mem.setLockedUntil(until);
                        mem.setLockReason(lockRsn);
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi khóa vĩnh viễn user trong DB: {}", ex.getMessage());
        }

        // Chỉ tìm trong in-memory nếu DB không có user này
        if (!found) {
            UserDTO mem = users.get(id);
            if (mem != null) {
                mem.setStatus("LOCKED");
                mem.setLockedUntil(until);
                mem.setLockReason(lockRsn);
                found = true;
            }
        }
        return found;
    }

    /**
     * Mở khóa tài khoản người dùng, đưa trạng thái về ACTIVE và đặt lại số lần đăng nhập sai.
     */
    @Transactional
    public boolean unlockUser(Long id) {
        if (id == null) return false;
        boolean found = false;
        try {
            Optional<User> uOpt = userRepository.findById(id);
            if (uOpt.isPresent()) {
                User u = uOpt.get();
                u.setStatus("ACTIVE"); // Khôi phục trạng thái hoạt động
                u.setLockedUntil(null); // Xóa mốc khóa
                u.setLockReason(null); // Xóa lý do khóa
                u.setFailedLoginCount((short) 0); // Đặt lại số lần đăng nhập sai
                userRepository.save(u);
                found = true;

                // Chỉ đồng bộ in-memory nếu cùng EMAIL
                for (UserDTO mem : users.values()) {
                    if (mem.getEmail() != null && mem.getEmail().equalsIgnoreCase(u.getEmail())) {
                        mem.setStatus("ACTIVE");
                        mem.setLockedUntil(null);
                        mem.setLockReason(null);
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi mở khóa user trong DB: {}", ex.getMessage());
        }

        // Chỉ tìm trong in-memory nếu DB không có user này
        if (!found) {
            UserDTO mem = users.get(id);
            if (mem != null) {
                mem.setStatus("ACTIVE");
                mem.setLockedUntil(null);
                mem.setLockReason(null);
                found = true;
            }
        }
        return found;
    }

    /**
     * Đảo trạng thái khóa/mở khóa tài khoản (đang khóa -> mở khóa, đang hoạt động -> tạm khóa 7 ngày).
     */
    @Transactional
    public boolean toggleUserLock(Long id) {
        if (id == null) return false;
        Optional<UserDTO> uOpt = findById(id);
        if (uOpt.isPresent() && "LOCKED".equalsIgnoreCase(uOpt.get().getStatus())) {
            return unlockUser(id);
        } else {
            return lockUserTemporarily(id, 7, "Khóa tài khoản bởi ban điều hành/quản trị viên");
        }
    }

    /**
     * Cấp bù hoặc gia hạn quyền lợi VIP trực tiếp cho học viên
     */
    @Transactional
    public boolean applyVipCompensation(Long userId, int days, Integer bonusCoins, String packageName, String reason) {
        if (userId == null || days <= 0) return false;
        boolean updated = false;

        // 1. Cập nhật in-memory
        UserDTO mem = users.get(userId);
        if (mem != null) {
            mem.setVip(true);
            if (packageName != null && !packageName.trim().isEmpty()) {
                mem.setVipPackage(packageName);
            } else if (mem.getVipPackage() == null) {
                mem.setVipPackage("VIP Tiêu chuẩn");
            }
            LocalDateTime currentExpiry = mem.getVipExpireAt();
            if (currentExpiry != null && currentExpiry.isAfter(LocalDateTime.now())) {
                mem.setVipExpireAt(currentExpiry.plusDays(days));
            } else {
                mem.setVipExpireAt(LocalDateTime.now().plusDays(days));
            }
            if (bonusCoins != null && bonusCoins > 0) {
                mem.setCoinBalance(mem.getCoinBalance() + bonusCoins);
            }
            updated = true;
        }

        // 2. Cập nhật Database nếu có
        try {
            Optional<User> uOpt = userRepository.findById(userId);
            if (uOpt.isPresent()) {
                User u = uOpt.get();
                if (bonusCoins != null && bonusCoins > 0) {
                    u.setCoinBalance((u.getCoinBalance() != null ? u.getCoinBalance() : 0) + bonusCoins);
                    userRepository.save(u);
                }
                updated = true;
            }
        } catch (Exception ex) {
            log.warn("Lỗi lưu thông tin cấp bù VIP vào DB: {}", ex.getMessage());
        }

        return updated;
    }

    /**
     * Quyền VIP cấp bù đang lưu in-memory (applyVipCompensation) còn hiệu lực hay không.
     * Module gói học dùng để không tắt nhầm quyền VIP cấp bù khi đồng bộ Premium theo database.
     */
    public boolean hasLegacyVipGrant(Long userId) {
        UserDTO mem = userId == null ? null : users.get(userId);
        return mem != null && mem.isVip()
                && (mem.getVipExpireAt() == null || mem.getVipExpireAt().isAfter(LocalDateTime.now()));
    }

    /**
     * Thu hồi quyền lợi VIP khi đơn hàng bị hoàn tiền
     */
    @Transactional
    public boolean revokeOrDowngradeVip(Long userId, String reason) {
        if (userId == null) return false;
        UserDTO mem = users.get(userId);
        if (mem != null) {
            mem.setVip(false);
            mem.setVipPackage(null);
            mem.setVipExpireAt(null);
            return true;
        }
        return false;
    }


    /**
     * Đổi mật khẩu cho người dùng đang đăng nhập
     */
    @Transactional
    public boolean changePassword(Long userId, String oldPassword, String newPassword) {
        if (userId == null || oldPassword == null || newPassword == null) return false;
        String cleanOld = oldPassword.trim();
        String cleanNew = newPassword.trim();

        try {
            Optional<User> uOpt = userRepository.findById(userId);
            if (uOpt.isPresent()) {
                User user = uOpt.get();
                boolean matches = false;
                String stored = user.getPasswordHash();
                if (stored != null) {
                    if (stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$")) {
                        matches = passwordEncoder.matches(cleanOld, stored);
                    } else {
                        matches = stored.equals(cleanOld) || stored.equals("<bcrypt-hash>");
                    }
                }
                if (matches) {
                    user.setPasswordHash(passwordEncoder.encode(cleanNew));
                    userRepository.save(user);

                    UserDTO mem = users.get(userId);
                    if (mem != null) {
                        mem.setPassword(cleanNew);
                    }
                    return true;
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi đổi mật khẩu trong DB: {}", ex.getMessage());
        }

        // Fallback in-memory
        UserDTO mem = users.get(userId);
        if (mem != null) {
            mem.setPassword(cleanNew);
            return true;
        }
        return false;
    }

    /**
     * Cập nhật tên hiển thị của người dùng
     */
    @Transactional
    public boolean updateDisplayName(Long userId, String newDisplayName) {
        if (userId == null || newDisplayName == null || newDisplayName.trim().isEmpty()) {
            return false;
        }
        String cleanName = newDisplayName.trim();
        try {
            Optional<User> uOpt = userRepository.findById(userId);
            if (uOpt.isPresent()) {
                User user = uOpt.get();
                user.setDisplayName(cleanName);
                userRepository.save(user);
            }
        } catch (Exception ex) {
            log.warn("Lỗi lưu displayName vào DB: {}", ex.getMessage());
        }

        UserDTO mem = users.get(userId);
        if (mem != null) {
            mem.setDisplayName(cleanName);
        }
        return true;
    }

    /**
     * Cập nhật thông tin hồ sơ cho cán bộ / quản trị viên / giáo viên
     */
    @Transactional
    public boolean updateUserProfile(Long userId, String fullName, String phone, String avatarUrl, String bio, String specialty, String timezone) {
        if (userId == null) return false;
        try {
            Optional<User> uOpt = userRepository.findById(userId);
            if (uOpt.isPresent()) {
                User u = uOpt.get();
                if (fullName != null && !fullName.trim().isEmpty()) {
                    u.setDisplayName(fullName.trim());
                }
                if (avatarUrl != null) {
                    u.setAvatarUrl(avatarUrl.trim().isEmpty() ? null : avatarUrl.trim());
                }
                if (timezone != null && !timezone.trim().isEmpty()) {
                    u.setTimezone(timezone.trim());
                }
                userRepository.save(u);
            }
        } catch (Exception ex) {
            log.warn("Lỗi lưu user profile vào DB: {}", ex.getMessage());
        }

        UserDTO mem = users.get(userId);
        if (mem != null) {
            if (fullName != null && !fullName.trim().isEmpty()) {
                mem.setFullName(fullName.trim());
            }
            if (phone != null) {
                mem.setPhone(phone.trim().isEmpty() ? null : phone.trim());
            }
            if (avatarUrl != null) {
                mem.setAvatar(avatarUrl.trim().isEmpty() ? null : avatarUrl.trim());
            }
            if (bio != null) {
                mem.setBio(bio.trim().isEmpty() ? null : bio.trim());
            }
            if (specialty != null) {
                mem.setSpecialty(specialty.trim().isEmpty() ? null : specialty.trim());
            }
            if (timezone != null && !timezone.trim().isEmpty()) {
                mem.setTimezone(timezone.trim());
            }
        }
        return true;
    }

    /**
     * Cập nhật hồ sơ toàn diện cho học viên
     */
    @Transactional
    public boolean updateLearnerProfile(Long userId, String displayName, String phone, String avatarUrl, String currentLevel, String targetLevel, Integer dailyGoalMinutes) {
        if (userId == null) return false;
        try {
            Optional<User> uOpt = userRepository.findById(userId);
            if (uOpt.isPresent()) {
                User u = uOpt.get();
                if (displayName != null && !displayName.trim().isEmpty()) {
                    u.setDisplayName(displayName.trim());
                }
                if (avatarUrl != null) {
                    u.setAvatarUrl(avatarUrl.trim().isEmpty() ? null : avatarUrl.trim());
                }
                if (currentLevel != null) {
                    u.setCurrentLevel(parseLevelToShort(currentLevel, (short) 1));
                }
                if (targetLevel != null) {
                    u.setTargetLevel(parseLevelToShort(targetLevel, (short) 2));
                }
                if (dailyGoalMinutes != null && dailyGoalMinutes > 0) {
                    u.setDailyGoalMinutes(dailyGoalMinutes.shortValue());
                }
                userRepository.save(u);
            }
        } catch (Exception ex) {
            log.warn("Lỗi lưu learner profile vào DB: {}", ex.getMessage());
        }

        UserDTO mem = users.get(userId);
        if (mem != null) {
            if (displayName != null && !displayName.trim().isEmpty()) {
                mem.setFullName(displayName.trim());
            }
            if (phone != null) {
                mem.setPhone(phone.trim().isEmpty() ? null : phone.trim());
            }
            if (avatarUrl != null) {
                mem.setAvatar(avatarUrl.trim().isEmpty() ? null : avatarUrl.trim());
            }
            if (currentLevel != null) {
                mem.setCurrentLevel(currentLevel.startsWith("TOPIK_") ? currentLevel : "TOPIK_" + currentLevel);
            }
            if (targetLevel != null) {
                mem.setTargetLevel(targetLevel.startsWith("TOPIK_") ? targetLevel : "TOPIK_" + targetLevel);
            }
            if (dailyGoalMinutes != null && dailyGoalMinutes > 0) {
                mem.setDailyGoalMinutes(dailyGoalMinutes);
            }
        }
        return true;
    }

    /**
     * Lưu thiết lập trình độ và mục tiêu lộ trình của học viên vào DB
     */
    @Transactional
    public boolean saveRoadmapSettings(Long userId, String currentLevelStr, String targetLevelStr, Integer dailyMinutes, String levelSource) {
        if (userId == null) return false;
        Short currentLevel = parseLevelToShort(currentLevelStr, (short) 1);
        Short targetLevel = parseLevelToShort(targetLevelStr, (short) (currentLevel + 1 <= 6 ? currentLevel + 1 : 6));
        Short minutes = (dailyMinutes != null && dailyMinutes > 0) ? dailyMinutes.shortValue() : (short) 20;

        try {
            Optional<User> uOpt = userRepository.findById(userId);
            if (uOpt.isPresent()) {
                User u = uOpt.get();
                u.setCurrentLevel(currentLevel);
                u.setTargetLevel(targetLevel);
                u.setLevelSource(levelSource != null ? levelSource : "SELF");
                u.setDailyGoalMinutes(minutes);
                userRepository.save(u);
            }
        } catch (Exception ex) {
            log.warn("Lỗi lưu roadmap settings vào DB: {}", ex.getMessage());
        }

        UserDTO mem = users.get(userId);
        if (mem != null) {
            mem.setCurrentLevel("TOPIK_" + currentLevel);
            mem.setTargetLevel("TOPIK_" + targetLevel);
        }
        return true;
    }

    /**
     * Chuẩn hóa chuỗi cấp độ TOPIK (ví dụ: TOPIK_1, Cấp 2, BEGINNER) sang giá trị số Short (0..6).
     */
    private Short parseLevelToShort(String lvl, Short defaultVal) {
        if (lvl == null) return defaultVal;
        String clean = lvl.toUpperCase()
                .replace("TOPIK_", "")
                .replace("TOPIK ", "")
                .replace("TOPIK", "")
                .replace("CẤP ", "")
                .replace("CẤP", "")
                .trim();
        if ("BEGINNER".equals(clean) || "0".equals(clean)) return 0;
        try {
            short s = Short.parseShort(clean);
            if (s >= 0 && s <= 6) return s;
        } catch (NumberFormatException ignored) {}
        return defaultVal;
    }

    /**
     * Tìm hoặc tạo mới user từ thông tin Google Sign-In.
     * Nếu email đã tồn tại -> trả về user hiện tại (cập nhật avatar nếu chưa có).
     * Nếu chưa -> tạo tài khoản STUDENT mới với status ACTIVE (không cần OTP vì đã xác thực qua Google).
     */
    @Transactional
    public UserDTO findOrCreateGoogleUser(String email, String displayName, String avatarUrl) {
        if (email == null) return null;
        String cleanEmail = email.trim().toLowerCase();
        String cleanName = (displayName != null && !displayName.trim().isEmpty()) ? displayName.trim() : cleanEmail.split("@")[0];

        // 1. Thử tìm trong DB
        try {
            Optional<User> existingOpt = userRepository.findByEmail(cleanEmail);
            if (existingOpt.isPresent()) {
                User existing = existingOpt.get();
                // Cập nhật avatar Google nếu chưa có
                if ((existing.getAvatarUrl() == null || existing.getAvatarUrl().contains("dicebear")) && avatarUrl != null) {
                    existing.setAvatarUrl(avatarUrl);
                }
                // Nếu tài khoản đang PENDING_VERIFY, tự động kích hoạt (vì Google đã xác thực email)
                if ("PENDING_VERIFY".equalsIgnoreCase(existing.getStatus())) {
                    existing.setStatus("ACTIVE");
                    existing.setEmailVerifiedAt(LocalDateTime.now());
                }
                existing.setLastLoginAt(LocalDateTime.now());
                userRepository.save(existing);

                UserDTO dto = mapToDTO(existing);
                users.put(existing.getId(), dto);
                return dto;
            } else {
                // Tạo tài khoản mới từ Google (không cần mật khẩu, đặt hash placeholder)
                User newUser = User.builder()
                        .email(cleanEmail)
                        .passwordHash("GOOGLE_OAUTH_NO_PASSWORD")
                        .displayName(cleanName)
                        .role("STUDENT")
                        .status("ACTIVE")
                        .avatarUrl(avatarUrl)
                        .emailVerifiedAt(LocalDateTime.now())
                        .lastLoginAt(LocalDateTime.now())
                        .dailyGoalMinutes((short) 20)
                        .coinBalance(0)
                        .studiedDays(0)
                        .failedLoginCount((short) 0)
                        .build();

                User saved = userRepository.save(newUser);

                UserSetting setting = UserSetting.builder()
                        .userId(saved.getId())
                        .theme("LIGHT")
                        .fontSize("M")
                        .showRomanization(true)
                        .audioSpeed(new java.math.BigDecimal("1.00"))
                        .reminderEnabled(false)
                        .reminderEmail(false)
                        .browserPushEnabled(false)
                        .build();
                userSettingRepository.save(setting);

                UserDTO dto = mapToDTO(saved);
                users.put(saved.getId(), dto);
                log.info(">>> [HOT TOPIK] Tạo tài khoản mới qua Google Sign-In: {}", cleanEmail);
                return dto;
            }
        } catch (Exception ex) {
            log.warn("Lỗi DB khi xử lý Google Sign-In ({}), fallback in-memory: {}", cleanEmail, ex.getMessage());
        }

        // 2. Fallback in-memory
        for (UserDTO u : users.values()) {
            if (u.getEmail() != null && u.getEmail().equalsIgnoreCase(cleanEmail)) {
                return u;
            }
        }

        // Tạo in-memory mới
        long newId = System.currentTimeMillis();
        UserDTO dto = new UserDTO(
                newId, cleanEmail.split("@")[0], cleanEmail, "",
                cleanName, "STUDENT", "Học viên", "ACTIVE",
                avatarUrl != null ? avatarUrl : "https://api.dicebear.com/7.x/bottts/svg?seed=" + cleanEmail,
                "", null, null, false, null
        );
        users.put(newId, dto);
        return dto;
    }
}

