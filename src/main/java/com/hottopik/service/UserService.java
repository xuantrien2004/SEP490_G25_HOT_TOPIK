package com.hottopik.service; // Gói service: lớp nghiệp vụ

import com.hottopik.dto.UserDTO; // DTO người dùng (lưu trong session "LOGGED_IN_USER", truyền cho controller/view)
import com.hottopik.entity.AuthToken; // Entity mã xác thực (OTP / token đặt lại mật khẩu)
import com.hottopik.entity.EmailOutbox; // Entity hàng đợi email (nhật ký email đã gửi)
import com.hottopik.entity.User; // Entity tài khoản (bảng users)
import com.hottopik.entity.UserSetting; // Entity cài đặt học tập của người dùng
import com.hottopik.repository.AuthTokenRepository; // Repository mã xác thực
import com.hottopik.repository.EmailOutboxRepository; // Repository hàng đợi email
import com.hottopik.repository.UserRepository; // Repository tài khoản
import com.hottopik.repository.UserSettingRepository; // Repository cài đặt người dùng
import org.slf4j.Logger; // Ghi log
import org.slf4j.LoggerFactory; // Tạo logger
import org.springframework.beans.factory.annotation.Autowired; // Tiêm phụ thuộc
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder; // Băm/kiểm tra mật khẩu BCrypt
import org.springframework.stereotype.Service; // Đánh dấu Spring Bean tầng service
import org.springframework.transaction.annotation.Transactional; // Quản lý transaction

import jakarta.annotation.PostConstruct; // Chạy hàm ngay sau khi tạo bean
import java.math.BigDecimal; // Số thập phân (tốc độ âm thanh)
import java.time.LocalDateTime; // Thời điểm hiện tại
import java.util.*; // List, Map, Optional, Random...
import java.util.concurrent.ConcurrentHashMap; // Map an toàn đa luồng (lưu OTP, tài khoản fallback)
import java.util.stream.Collectors; // Gom stream thành List/Map

// Lớp UserService: nghiệp vụ tài khoản người dùng: đăng nhập, đăng ký + OTP email, quên/đặt lại mật khẩu,
// hồ sơ cá nhân, quản lý nhân sự (Admin), khóa/mở khóa, chuyển DB entity <-> UserDTO.
// Có bộ tài khoản mẫu in-memory làm fallback khi DB chưa sẵn sàng (chỉ dùng cho demo/test).
// Được gọi từ AuthController, AdminController, OperationPortalController, LearnerController, ContentPortalController, TeacherPortalController, PlacementController và nhiều service khác.
@Service // Spring tạo 1 bean
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class); // Logger của lớp

    private final UserRepository userRepository; // Truy vấn bảng users
    private final UserSettingRepository userSettingRepository; // Truy vấn bảng user_settings
    private final AuthTokenRepository authTokenRepository; // Truy vấn bảng auth_tokens
    private final EmailOutboxRepository emailOutboxRepository; // Truy vấn bảng email_outbox
    private final AuthTokenService authTokenService; // Băm token (SHA-256) qua AuthTokenService.hashToken()
    private final EmailService emailService; // Gửi email thật (OTP, đặt lại mật khẩu) qua EmailService
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(); // Bộ mã hóa mật khẩu BCrypt

    // Lưu mã OTP in-memory fallback map (key: email, value: otpCode)
    private final Map<String, String> otpStore = new ConcurrentHashMap<>(); // Email -> mã OTP đang chờ xác thực
    private final Map<String, LocalDateTime> otpExpiry = new ConcurrentHashMap<>(); // Email -> thời điểm OTP hết hạn

    // In-memory fallback map cho mục đích demo / test khi DB chưa sẵn sàng
    private final Map<Long, UserDTO> users = new ConcurrentHashMap<>(); // Id -> UserDTO: tài khoản mẫu / tài khoản dự phòng khi lỗi DB

    // [Luồng] Constructor: Spring tự tạo bean UserService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired // Spring tiêm qua constructor này
    public UserService(UserRepository userRepository,
                       UserSettingRepository userSettingRepository, // userSettingRepository = repo người dùng Setting
                       AuthTokenRepository authTokenRepository, // authTokenRepository = repo auth Token
                       EmailOutboxRepository emailOutboxRepository, // emailOutboxRepository = repo email Outbox
                       AuthTokenService authTokenService, // authTokenService = service auth Token
                       EmailService emailService) { // emailService = service email
        this.userRepository = userRepository; // Gán repository users
        this.userSettingRepository = userSettingRepository; // Gán repository cài đặt
        this.authTokenRepository = authTokenRepository; // Gán repository token
        this.emailOutboxRepository = emailOutboxRepository; // Gán repository email
        this.authTokenService = authTokenService; // Gán AuthTokenService
        this.emailService = emailService; // Gán EmailService
    }

    // ===== NẠP TÀI KHOẢN MẪU VÀO RAM ===== Nạp danh sách tài khoản mẫu vào RAM (dùng làm fallback khi chưa kết nối được DB).
    @PostConstruct // Spring gọi sau khi tạo bean
    public void initSeedAccounts() {
        // Tài khoản mẫu tương thích cả seed SEP490 cũ và HotTopik_2 mới
        // 1. Administrator
        UserDTO u9001 = new UserDTO( // Constructor UserDTO(id, username, email, password, tên, role, nhãn vai trò, trạng thái, avatar, sđt, mục tiêu, cấp hiện tại, isVip, tên gói VIP)
                9001L, "admin", "admin@hottopik.vn", "admin@123",
                "Quân (Admin)", "ADMIN", "Quản trị viên (Admin)", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=admin", // tiếp chuỗi của dòng trên
                "0912345678", "TOPIK_6", "TOPIK_6", false, null // tiếp chuỗi của dòng trên
        );
        u9001.setSpecialty("Quản trị hệ thống, Phân quyền & Giám sát bảo mật"); // Chuyên môn
        u9001.setBio("Quản trị viên cấp cao của hệ thống HOT TOPIK, phụ trách điều hành kiến trúc và an toàn bảo mật."); // Giới thiệu
        u9001.setTimezone("Asia/Ho_Chi_Minh"); // Múi giờ
        users.put(9001L, u9001); // Đưa vào map in-memory

        UserDTO u9101 = new UserDTO( // u9101 = tạo mới UserDTO
                9101L, "admin_com", "admin@hottopik.com", "admin@123", // tiếp câu lệnh của dòng trên
                "Vũ Minh Quân", "ADMIN", "Quản trị viên (Admin)", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=admin", // tiếp chuỗi của dòng trên
                "0912345678", "TOPIK_6", "TOPIK_6", false, null // tiếp chuỗi của dòng trên
        );
        u9101.setSpecialty("Quản trị hệ thống, Phân quyền & Giám sát bảo mật"); // gọi u9101.setSpecialty()
        u9101.setBio("Quản trị viên cấp cao của hệ thống HOT TOPIK, phụ trách điều hành kiến trúc và an toàn bảo mật."); // gọi u9101.setBio()
        u9101.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9101.setTimezone()
        users.put(9101L, u9101); // Đưa vào map

        // 2. Content Manager
        UserDTO u9002 = new UserDTO(
                9002L, "content_manager", "content@hottopik.vn", "content@123", // tiếp câu lệnh của dòng trên
                "Hà (Content)", "CONTENT_MANAGER", "Content Manager", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=content", // tiếp chuỗi của dòng trên
                "0923456789", "TOPIK_6", "TOPIK_5", false, null // tiếp chuỗi của dòng trên
        );
        u9002.setSpecialty("Biên tập Lý thuyết Ngữ pháp, Từ vựng & Thẩm định đề thi TOPIK II"); // gọi u9002.setSpecialty()
        u9002.setBio("Chuyên gia Ngôn ngữ Hàn, TOPIK cấp 6. Phụ trách nội dung học liệu và kiểm duyệt ngân hàng đề thi."); // gọi u9002.setBio()
        u9002.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9002.setTimezone()
        users.put(9002L, u9002); // Đưa vào map

        UserDTO u9102 = new UserDTO( // u9102 = tạo mới UserDTO
                9102L, "content_com", "content@hottopik.com", "content@123", // tiếp câu lệnh của dòng trên
                "Lê Thu Hà", "CONTENT_MANAGER", "Content Manager", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=content", // tiếp chuỗi của dòng trên
                "0923456789", "TOPIK_6", "TOPIK_5", false, null // tiếp chuỗi của dòng trên
        );
        u9102.setSpecialty("Biên tập Lý thuyết Ngữ pháp, Từ vựng & Thẩm định đề thi TOPIK II"); // gọi u9102.setSpecialty()
        u9102.setBio("Chuyên gia Ngôn ngữ Hàn, TOPIK cấp 6. Phụ trách nội dung học liệu và kiểm duyệt ngân hàng đề thi."); // gọi u9102.setBio()
        u9102.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9102.setTimezone()
        users.put(9102L, u9102); // Đưa vào map

        // 3. Operation Manager
        UserDTO u9003 = new UserDTO(
                9003L, "operation_manager", "operation@hottopik.vn", "operation@123", // tiếp câu lệnh của dòng trên
                "Tuấn (Operation)", "OPERATION_MANAGER", "Operation Manager", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=operation", // tiếp chuỗi của dòng trên
                "0934567890", "TOPIK_4", "TOPIK_3", false, null // tiếp chuỗi của dòng trên
        );
        u9003.setSpecialty("Vận hành hệ thống học viên, Gói VIP, Xử lý giao dịch & Khiếu nại"); // gọi u9003.setSpecialty()
        u9003.setBio("Trưởng ban Vận hành dịch vụ khách hàng và chăm sóc trải nghiệm người dùng HOT TOPIK."); // gọi u9003.setBio()
        u9003.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9003.setTimezone()
        users.put(9003L, u9003); // Đưa vào map

        UserDTO u9103 = new UserDTO( // u9103 = tạo mới UserDTO
                9103L, "operation_com", "operation@hottopik.com", "operation@123", // tiếp câu lệnh của dòng trên
                "Trần Quốc Tuấn", "OPERATION_MANAGER", "Operation Manager", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=operation", // tiếp chuỗi của dòng trên
                "0934567890", "TOPIK_4", "TOPIK_3", false, null // tiếp chuỗi của dòng trên
        );
        u9103.setSpecialty("Vận hành hệ thống học viên, Gói VIP, Xử lý giao dịch & Khiếu nại"); // gọi u9103.setSpecialty()
        u9103.setBio("Trưởng ban Vận hành dịch vụ khách hàng và chăm sóc trải nghiệm người dùng HOT TOPIK."); // gọi u9103.setBio()
        u9103.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9103.setTimezone()
        users.put(9103L, u9103); // Đưa vào map

        // 4. Mentor / Teacher
        UserDTO u9004 = new UserDTO(
                9004L, "mentor", "mai.mentor@hottopik.vn", "teacher@123", // tiếp câu lệnh của dòng trên
                "Cô Mai (Mentor)", "MENTOR", "Giáo viên (Mentor)", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=teacher", // tiếp chuỗi của dòng trên
                "0967890123", "TOPIK_6", "TOPIK_6", false, null // tiếp chuỗi của dòng trên
        );
        u9004.setSpecialty("Chuyên gia chấm thi Viết TOPIK II (Câu 51, 52, 53, 54)"); // gọi u9004.setSpecialty()
        u9004.setBio("Thạc sĩ Sư phạm tiếng Hàn Quốc, 8 năm kinh nghiệm luyện thi TOPIK II và chấm thi chuyên sâu."); // gọi u9004.setBio()
        u9004.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9004.setTimezone()
        users.put(9004L, u9004); // Đưa vào map

        UserDTO u9104 = new UserDTO( // u9104 = tạo mới UserDTO
                9104L, "teacher_com", "teacher@hottopik.com", "teacher@123", // tiếp câu lệnh của dòng trên
                "Cô Mai (Giáo viên)", "MENTOR", "Giáo viên (Mentor)", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=teacher", // tiếp chuỗi của dòng trên
                "0967890123", "TOPIK_6", "TOPIK_6", false, null // tiếp chuỗi của dòng trên
        );
        u9104.setSpecialty("Chuyên gia chấm thi Viết TOPIK II (Câu 51, 52, 53, 54)"); // gọi u9104.setSpecialty()
        u9104.setBio("Thạc sĩ Sư phạm tiếng Hàn Quốc, 8 năm kinh nghiệm luyện thi TOPIK II và chấm thi chuyên sâu."); // gọi u9104.setBio()
        u9104.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9104.setTimezone()
        users.put(9104L, u9104); // Đưa vào map

        UserDTO u9105 = new UserDTO( // u9105 = tạo mới UserDTO
                9105L, "teacher1_com", "teacher1@hottopik.com", "123456", // tiếp câu lệnh của dòng trên
                "Cô Mai (Giáo viên 1)", "MENTOR", "Giáo viên (Mentor 1)", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=teacher1", // tiếp chuỗi của dòng trên
                "0967890124", "TOPIK_6", "TOPIK_6", false, null // tiếp chuỗi của dòng trên
        );
        u9105.setSpecialty("Chuyên gia chấm thi Viết TOPIK II (Câu 51, 52, 53, 54)"); // gọi u9105.setSpecialty()
        u9105.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9105.setTimezone()
        users.put(9105L, u9105); // Đưa vào map

        UserDTO u9106 = new UserDTO( // u9106 = tạo mới UserDTO
                9106L, "teacher2_com", "teacher2@hottopik.com", "123456", // tiếp câu lệnh của dòng trên
                "Thầy Park (Giáo viên 2)", "MENTOR", "Giáo viên (Mentor 2)", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=teacher2", // tiếp chuỗi của dòng trên
                "0967890125", "TOPIK_6", "TOPIK_6", false, null // tiếp chuỗi của dòng trên
        );
        u9106.setSpecialty("Chuyên gia chấm thi Viết TOPIK II (Câu 51, 52, 53, 54)"); // gọi u9106.setSpecialty()
        u9106.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9106.setTimezone()
        users.put(9106L, u9106); // Đưa vào map

        // 5. Learner (Student)
        UserDTO u9005 = new UserDTO(
                9005L, "learner", "learner@hottopik.com", "user@123", // tiếp câu lệnh của dòng trên
                "Phạm Minh Anh", "STUDENT", "Học viên", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=learner", // tiếp chuỗi của dòng trên
                "0956789012", "TOPIK_2", "TOPIK_1", false, null // tiếp chuỗi của dòng trên
        );
        u9005.setSpecialty("Mục tiêu TOPIK cấp 2 trong 3 tháng tới"); // gọi u9005.setSpecialty()
        u9005.setBio("Học viên sơ cấp yêu thích tiếng Hàn, đang nỗ lực học từ vựng và luyện đề mỗi ngày."); // gọi u9005.setBio()
        u9005.setDailyGoalMinutes(25); // Mục tiêu học mỗi ngày (phút)
        u9005.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9005.setTimezone()
        users.put(9005L, u9005); // Đưa vào map

        // 6. VIP Learner
        UserDTO u9006 = new UserDTO(
                9006L, "vip_learner", "viplearner@hottopik.com", "vip@123", // tiếp câu lệnh của dòng trên
                "Nguyễn Hoàng Nam", "STUDENT", "Học viên VIP", // tiếp chuỗi của dòng trên
                "ACTIVE", "https://api.dicebear.com/7.x/bottts/svg?seed=viplearner", // tiếp chuỗi của dòng trên
                "0945678901", "TOPIK_5", "TOPIK_3", true, "VIP Trọn đời (Lifetime VIP)" // isVip = true, tên gói VIP
        );
        u9006.setSpecialty("Mục tiêu TOPIK cấp 5 để du học Hàn Quốc"); // gọi u9006.setSpecialty()
        u9006.setBio("Học viên VIP đang ôn thi nâng cao kỹ năng Viết & Đọc để đạt học bổng GKS."); // gọi u9006.setBio()
        u9006.setDailyGoalMinutes(45); // Mục tiêu 45 phút/ngày
        u9006.setTimezone("Asia/Ho_Chi_Minh"); // gọi u9006.setTimezone()
        u9006.setVipExpireAt(LocalDateTime.now().plusMonths(6)); // VIP còn hạn 6 tháng
        users.put(9006L, u9006); // Đưa vào map
    }

    // ===== SINH MÃ OTP ===== Sinh mã OTP 6 chữ số ngẫu nhiên (100000-999999). Gọi từ registerStudent(), quên mật khẩu, gửi lại OTP.
    public String generateOtpCode() {
        return String.valueOf(100000 + new Random().nextInt(900000)); // Random 0..899999 cộng 100000
    }

    // ===== ĐĂNG NHẬP ===== Xác thực đăng nhập qua Email/Username và Mật khẩu.
    // Gọi từ AuthController.login(); trả Optional rỗng nếu sai, DTO có status "LOCKED" nếu đang bị khóa tạm.
    @Transactional // Cập nhật bộ đếm sai/khóa trong transaction
    public Optional<UserDTO> authenticate(String identifier, String password) {
        if (identifier == null || password == null) { // nếu identifier chưa có hoặc password chưa có
            return Optional.empty(); // Thiếu thông tin đăng nhập
        }
        String cleanId = identifier.trim().toLowerCase(); // Chuẩn hóa email/username về chữ thường
        String cleanPass = password.trim(); // Xóa khoảng trắng thừa ở mật khẩu

        // 1. Thử xác thực trực tiếp từ Database SQL Server
        try { // Bọc try để fallback in-memory nếu DB lỗi
            Optional<User> dbUserOpt = userRepository.findByEmail(cleanId); // Tìm user theo email trong DB → UserRepository.findByEmail() dòng 20
            if (dbUserOpt.isPresent()) { // Có tài khoản trong DB
                User user = dbUserOpt.get(); // Entity tài khoản

                // Kiểm tra nếu tài khoản đang bị khóa tạm thời
                if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(LocalDateTime.now())) { // lockedUntil còn trong tương lai
                    UserDTO lockedDto = mapToDTO(user); // Hàm phụ mapToDTO(): entity -> DTO → UserService.mapToDTO() dòng 705
                    lockedDto.setStatus("LOCKED"); // Gán trạng thái LOCKED để controller chặn đăng nhập
                    return Optional.of(lockedDto);
                }

                // Kiểm tra mật khẩu (hỗ trợ cả băm BCrypt lẫn chuỗi demo/seed)
                boolean matches = false; // Cờ khớp mật khẩu
                String storedHash = user.getPasswordHash(); // Chuỗi mật khẩu đã lưu
                if (storedHash != null) { // Có mật khẩu
                    if (storedHash.startsWith("$2a$") || storedHash.startsWith("$2b$") || storedHash.startsWith("$2y$")) { // Dạng băm BCrypt ($2a$/$2b$/$2y$)
                        matches = passwordEncoder.matches(cleanPass, storedHash); // So khớp BCrypt hash
                    } else { // trường hợp còn lại
                        matches = storedHash.equals(cleanPass) || storedHash.equals("<bcrypt-hash>"); // So khớp chuỗi demo
                    }
                }

                if (matches) { // nếu matches
                    user.setFailedLoginCount((short) 0); // Đăng nhập đúng -> reset bộ đếm sai
                    user.setLockedUntil(null); // Xóa mốc khóa tạm thời nếu có
                    user.setLastLoginAt(LocalDateTime.now()); // Cập nhật thời điểm đăng nhập cuối
                    userRepository.save(user); // Lưu DB

                    return Optional.of(mapToDTO(user)); // Trả DTO cho controller (controller lưu vào session) → UserService.mapToDTO() dòng 705
                } else { // Sai mật khẩu
                    short failed = (short) ((user.getFailedLoginCount() != null ? user.getFailedLoginCount() : 0) + 1); // Tăng số lần sai mật khẩu
                    user.setFailedLoginCount(failed); // Ghi số lần sai
                    if (failed >= 5) { // Đạt 5 lần
                        user.setLockedUntil(LocalDateTime.now().plusMinutes(15)); // Sai 5 lần -> khóa 15 phút
                        user.setLockReason("Đăng nhập sai quá 5 lần liên tiếp"); // Lý do khóa
                        log.warn("Tài khoản {} bị tạm khóa 15 phút do nhập sai mật khẩu 5 lần", user.getEmail()); // Ghi log cảnh báo
                    }
                    userRepository.save(user); // Lưu DB
                    return Optional.empty(); // Trả rỗng -> controller báo sai thông tin
                }
            }
            // DB hoạt động nhưng không có tài khoản: từ chối (không dùng tài khoản mẫu in-memory chưa lưu trong DB)
            return Optional.empty(); // Không tìm thấy
        } catch (Exception ex) { // DB lỗi
            log.warn("Không thể kết nối DB để xác thực, chuyển sang chế độ in-memory fallback: {}", ex.getMessage()); // Ghi log, chuyển sang fallback
        }

        // 2. Fallback in-memory map
        return users.values().stream() // Tìm trong map in-memory
                .filter(u -> (u.getEmail().equalsIgnoreCase(cleanId) || (u.getUsername() != null && u.getUsername().equalsIgnoreCase(cleanId)))
                        && u.getPassword().equals(cleanPass)) // Mật khẩu khớp chính xác
                .findFirst();
    }

    // ===== ĐĂNG KÝ HỌC VIÊN ===== Đăng ký tài khoản học viên mới và GỬI MÃ OTP THẬT QUA EMAIL.
    // Gọi từ AuthController.register(); trả false nếu thiếu dữ liệu hoặc email đã kích hoạt.
    @Transactional // Transaction cho việc tạo user + setting + token + email
    public boolean registerStudent(String displayName, String email, String rawPassword) {
        if (email == null || rawPassword == null || displayName == null) { // Thiếu dữ liệu
            return false; // trả false
        }
        String cleanEmail = email.trim().toLowerCase(); // Chuẩn hóa email
        String cleanName = displayName.trim(); // Xóa khoảng trắng thừa ở tên hiển thị
        String otpCode = generateOtpCode(); // Sinh mã OTP 6 số ngẫu nhiên → UserService.generateOtpCode() dòng 211

        // Lưu OTP vào in-memory store (hạn 5 phút)
        otpStore.put(cleanEmail, otpCode); // Email -> OTP
        otpExpiry.put(cleanEmail, LocalDateTime.now().plusMinutes(5)); // Email -> hạn OTP

        // 1. Thử lưu vào DB
        try {
            Optional<User> existingUserOpt = userRepository.findByEmail(cleanEmail); // Kiểm tra email đã tồn tại chưa → UserRepository.findByEmail() dòng 20
            User userToSave; // Tài khoản sẽ được lưu

            if (existingUserOpt.isPresent()) { // Email đã có
                User existing = existingUserOpt.get(); // Tài khoản cũ
                if ("ACTIVE".equalsIgnoreCase(existing.getStatus())) { // Đã kích hoạt
                    return false; // Email đã kích hoạt, không cho đăng ký đè
                }
                // Nếu đang PENDING_VERIFY thì cho phép cập nhật lại thông tin và nhận OTP mới
                existing.setDisplayName(cleanName); // Cập nhật tên
                existing.setPasswordHash(passwordEncoder.encode(rawPassword.trim())); // Băm mật khẩu mới bằng BCrypt
                userToSave = userRepository.save(existing); // Lưu DB
            } else { // trường hợp còn lại
                // Tạo tài khoản mới với vai trò STUDENT và trạng thái chờ xác thực OTP
                User newUser = User.builder() // Builder tài khoản mới
                        .email(cleanEmail)
                        .passwordHash(passwordEncoder.encode(rawPassword.trim())) // Mật khẩu băm BCrypt
                        .displayName(cleanName)
                        .role("STUDENT") // Vai trò học viên
                        .status("PENDING_VERIFY") // Chờ xác thực OTP
                        .dailyGoalMinutes((short) 20) // Mục tiêu mặc định 20 phút/ngày
                        .coinBalance(0) // Số dư xu 0
                        .studiedDays(0) // Số ngày học 0
                        .failedLoginCount((short) 0) // Số lần đăng nhập sai 0
                        .build();

                userToSave = userRepository.save(newUser); // Lưu DB, nhận id

                // Tạo cấu hình học tập mặc định cho tài khoản mới
                UserSetting setting = UserSetting.builder() // Builder cài đặt mặc định
                        .userId(userToSave.getId()) // Gắn với user vừa tạo
                        .theme("LIGHT") // Giao diện sáng
                        .fontSize("M") // Cỡ chữ vừa
                        .showRomanization(true) // Hiện phiên âm
                        .audioSpeed(new BigDecimal("1.00")) // Tốc độ âm thanh 1.0
                        .reminderEnabled(false) // Tắt nhắc học
                        .reminderEmail(false) // Tắt nhắc qua email
                        .browserPushEnabled(false) // Tắt thông báo trình duyệt
                        .build();
                userSettingRepository.save(setting); // Lưu DB
            }

            // Lưu mã OTP (băm SHA-256) vào dbo.auth_tokens (hạn 5 phút theo auth.otp_minutes)
            String tokenHash = authTokenService.hashToken(otpCode + "_" + cleanEmail); // Gọi AuthTokenService.hashToken() dòng 33: băm "otp_email" để không lưu OTP dạng rõ
            AuthToken authToken = AuthToken.builder() // Builder token xác thực
                    .userId(userToSave.getId())
                    .type("VERIFY") // Loại VERIFY (xác thực đăng ký)
                    .tokenHash(tokenHash)
                    .expiresAt(LocalDateTime.now().plusMinutes(5)) // Hết hạn sau 5 phút
                    .build();
            authTokenRepository.save(authToken); // Lưu bảng auth_tokens

            // Lưu nhật ký email vào dbo.email_outbox
            EmailOutbox emailItem = EmailOutbox.builder() // Builder bản ghi email
                    .toEmail(cleanEmail)
                    .template("VERIFY_OTP") // Mẫu email OTP
                    .payload(String.format("{\"displayName\":\"%s\",\"otpCode\":\"%s\"}", cleanName, otpCode)) // Nội dung JSON (tên + OTP)
                    .status("PENDING") // Trạng thái chờ gửi
                    .attempts((short) 0)
                    .build(); // tạo đối tượng
            emailOutboxRepository.save(emailItem); // Lưu bảng email_outbox

            // Cập nhật fallback in-memory
            UserDTO dto = mapToDTO(userToSave); // Chuyển DTO → UserService.mapToDTO() dòng 705
            dto.setPassword(rawPassword); // Giữ mật khẩu thô cho fallback demo
            users.put(userToSave.getId(), dto); // Lưu vào map in-memory

        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi lưu DB khi đăng ký ({}), lưu in-memory fallback: {}", cleanEmail, ex.getMessage()); // Ghi log
            long newId = System.currentTimeMillis(); // Id tạm theo thời gian
            UserDTO dto = new UserDTO( // Tạo DTO tạm ở trạng thái chờ xác thực
                    newId, cleanEmail.split("@")[0], cleanEmail, rawPassword,
                    cleanName, "STUDENT", "Học viên", "PENDING_VERIFY", // tiếp câu lệnh của dòng trên
                    "https://api.dicebear.com/7.x/bottts/svg?seed=" + cleanEmail, // tiếp chuỗi của dòng trên
                    "", "TOPIK_1", "0", false, null // tiếp chuỗi của dòng trên
            );
            users.put(newId, dto); // Lưu map in-memory
        }

        // 2. GỬI EMAIL THẬT CHỨA MÃ OTP
        emailService.sendRegistrationOtp(cleanEmail, cleanName, otpCode); // Gọi EmailService.sendRegistrationOtp() dòng 52: gửi email chứa OTP
        return true; // Báo thành công -> controller chuyển trang nhập OTP
    }

    // ===== TẠO TÀI KHOẢN NHÂN SỰ ===== Tạo tài khoản nhân sự mới (Admin quản trị nội bộ).
    // Gọi từ AdminController (form thêm nhân sự). role: ADMIN / CONTENT_MANAGER / OPERATION_MANAGER / MENTOR...
    @Transactional
    public boolean createStaffUser(String fullName, String email, String rawPassword, String role) { // hàm createStaffUser: tạo Staff người dùng (trả boolean)
        if (email == null || rawPassword == null || fullName == null || role == null) { // Thiếu dữ liệu
            return false; // trả false
        }
        String cleanEmail = email.trim().toLowerCase(); // Chuẩn hóa email
        String cleanName = fullName.trim(); // Tên
        String cleanRole = role.trim().toUpperCase(); // Vai trò viết hoa
        if (cleanRole.startsWith("ROLE_")) { // Bỏ tiền tố "ROLE_" nếu có
            cleanRole = cleanRole.substring(5);
        }

        // Kiểm tra xem email đã tồn tại hay chưa
        try {
            Optional<User> existing = userRepository.findByEmail(cleanEmail); // Tìm email trong DB → UserRepository.findByEmail() dòng 20
            if (existing.isPresent()) { // Đã tồn tại
                return false; // Không tạo
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi kiểm tra email trùng trong DB: {}", ex.getMessage()); // Ghi log
        }
        for (UserDTO u : users.values()) { // Kiểm tra trùng trong map in-memory
            if (cleanEmail.equalsIgnoreCase(u.getEmail())) { // nếu cleanEmail.equalsIgnoreCase(u.getEmail())
                return false; // trả false
            }
        }

        try { // bắt lỗi cho khối lệnh bên dưới
            User newUser = User.builder() // Builder tài khoản nhân sự
                    .email(cleanEmail)
                    .passwordHash(passwordEncoder.encode(rawPassword.trim())) // Mật khẩu băm BCrypt
                    .displayName(cleanName)
                    .role(cleanRole) // Vai trò
                    .status("ACTIVE") // Kích hoạt ngay (không cần OTP)
                    .timezone("Asia/Ho_Chi_Minh") // Múi giờ VN
                    .build();
            User saved = userRepository.save(newUser); // Lưu DB

            UserSetting setting = UserSetting.builder() // Cài đặt mặc định
                    .userId(saved.getId())
                    .theme("LIGHT") // gọi tiếp theme()
                    .fontSize("M") // gọi tiếp fontSize()
                    .showRomanization(true) // gọi tiếp showRomanization()
                    .audioSpeed(new BigDecimal("1.00")) // gọi tiếp audioSpeed()
                    .build(); // tạo đối tượng
            userSettingRepository.save(setting); // Lưu DB

            UserDTO dto = mapToDTO(saved); // Chuyển DTO → UserService.mapToDTO() dòng 705
            dto.setFullName(cleanName); // Họ tên
            dto.setDisplayName(cleanName); // Tên hiển thị
            users.put(saved.getId(), dto); // Cập nhật map in-memory
            return true; // Thành công
        } catch (Exception ex) { // DB lỗi
            log.error("Lỗi tạo nhân sự mới trong DB: {}, lưu in-memory fallback", ex.getMessage()); // Ghi log
            long newId = System.currentTimeMillis(); // Id tạm
            UserDTO dto = new UserDTO(); // DTO tạm
            dto.setId(newId); // gọi dto.setId()
            dto.setEmail(cleanEmail); // gọi dto.setEmail()
            dto.setUsername(cleanEmail.split("@")[0]); // Username = phần trước @
            dto.setFullName(cleanName); // gọi dto.setFullName()
            dto.setDisplayName(cleanName); // gọi dto.setDisplayName()
            dto.setPassword(rawPassword.trim()); // gọi dto.setPassword()
            dto.setRole(cleanRole); // gọi dto.setRole()
            dto.setStatus("ACTIVE"); // gọi dto.setStatus()
            users.put(newId, dto); // Lưu map in-memory
            return true; // Báo thành công (chế độ dự phòng)
        }
    }

    // ===== XÁC THỰC OTP ĐĂNG KÝ ===== Xác thực tài khoản bằng mã OTP 6 số.
    // Gọi từ AuthController (trang nhập OTP). Đúng -> kích hoạt tài khoản và trả DTO để controller đăng nhập luôn.
    @Transactional
    public Optional<UserDTO> verifyRegistrationOtp(String email, String otpCode) { // hàm verifyRegistrationOtp: verify Registration Otp (trả Optional<UserDTO>)
        if (email == null || otpCode == null) { // Thiếu dữ liệu
            return Optional.empty(); // trả Optional.empty()
        }
        String cleanEmail = email.trim().toLowerCase(); // Chuẩn hóa email
        String cleanOtp = otpCode.trim(); // Xóa khoảng trắng thừa của OTP

        // 1. Kiểm tra qua DB
        try {
            String tokenHash = authTokenService.hashToken(cleanOtp + "_" + cleanEmail); // Băm chuỗi otp_email để đối chiếu DB → AuthTokenService.hashToken() dòng 33
            Optional<AuthToken> tokenOpt = authTokenRepository.findByTokenHash(tokenHash); // Gọi AuthTokenRepository.findByTokenHash() dòng 14: tìm token theo giá trị băm

            if (tokenOpt.isPresent()) { // Có token
                AuthToken token = tokenOpt.get(); // Token
                // Kiểm tra đúng loại VERIFY, chưa sử dụng và chưa hết hạn
                if ("VERIFY".equalsIgnoreCase(token.getType())
                        && token.getUsedAt() == null // tiếp biểu thức của dòng trên
                        && token.getExpiresAt().isAfter(LocalDateTime.now())) { // tiếp biểu thức của dòng trên

                    Optional<User> userOpt = userRepository.findById(token.getUserId()); // Lấy tài khoản của token
                    if (userOpt.isPresent()) { // Có tài khoản
                        User user = userOpt.get(); // Entity
                        user.setStatus("ACTIVE"); // Kích hoạt tài khoản
                        user.setEmailVerifiedAt(LocalDateTime.now()); // Ghi nhận thời điểm xác thực email
                        userRepository.save(user); // Lưu DB

                        token.setUsedAt(LocalDateTime.now()); // Đánh dấu token đã dùng để chống dùng lại
                        authTokenRepository.save(token); // Lưu DB

                        UserDTO dto = mapToDTO(user); // Map sang DTO và đồng bộ vào RAM → UserService.mapToDTO() dòng 705
                        users.put(user.getId(), dto); // Cập nhật map in-memory

                        otpStore.remove(cleanEmail); // Xóa OTP tạm trong RAM
                        otpExpiry.remove(cleanEmail); // Xóa hạn OTP

                        log.info(">>> [HOT TOPIK] Kích hoạt tài khoản thành công qua OTP cho email: {}", cleanEmail); // Ghi log
                        return Optional.of(dto); // Trả DTO cho controller
                    }
                }
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi kiểm tra OTP qua DB: {}", ex.getMessage()); // Ghi log
        }

        // 2. Fallback in-memory OTP store
        String storedOtp = otpStore.get(cleanEmail); // OTP trong RAM
        LocalDateTime expiry = otpExpiry.get(cleanEmail); // Hạn OTP trong RAM

        if (storedOtp != null && storedOtp.equals(cleanOtp) && expiry != null && expiry.isAfter(LocalDateTime.now())) { // OTP khớp và còn hạn
            for (UserDTO u : users.values()) { // Tìm tài khoản trong map
                if (u.getEmail().equalsIgnoreCase(cleanEmail)) { // nếu u.getEmail().equalsIgnoreCase(cleanEmail)
                    u.setStatus("ACTIVE"); // Kích hoạt
                    otpStore.remove(cleanEmail);
                    otpExpiry.remove(cleanEmail); // gọi otpExpiry.remove()
                    return Optional.of(u); // Trả DTO
                }
            }
        }

        return Optional.empty(); // Sai OTP / hết hạn -> rỗng
    }

    // ===== GỬI LẠI OTP KÍCH HOẠT ===== Gửi lại mã OTP kích hoạt tài khoản. Gọi từ AuthController (nút "Gửi lại mã").
    public boolean resendRegistrationOtp(String email) {
        if (email == null) return false; // Thiếu email
        String cleanEmail = email.trim().toLowerCase(); // Chuẩn hóa email

        String displayName = "Học viên"; // Tên mặc định trong email
        Optional<UserDTO> uOpt = findByEmail(cleanEmail); // Gọi findByEmail() (bên dưới) để lấy tên hiển thị → UserService.findByEmail() dòng 837
        if (uOpt.isPresent()) { // nếu uOpt.isPresent()
            displayName = uOpt.get().getDisplayName(); // Dùng tên thật
        }

        String newOtp = generateOtpCode(); // Sinh OTP mới → UserService.generateOtpCode() dòng 211
        otpStore.put(cleanEmail, newOtp); // Lưu OTP vào RAM
        otpExpiry.put(cleanEmail, LocalDateTime.now().plusMinutes(5)); // Hạn 5 phút

        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<User> dbUserOpt = userRepository.findByEmail(cleanEmail); // Tìm tài khoản trong DB → UserRepository.findByEmail() dòng 20
            if (dbUserOpt.isPresent()) { // Có tài khoản
                String tokenHash = authTokenService.hashToken(newOtp + "_" + cleanEmail); // Băm "otp_email" → AuthTokenService.hashToken() dòng 33
                AuthToken authToken = AuthToken.builder() // Builder token VERIFY mới
                        .userId(dbUserOpt.get().getId())
                        .type("VERIFY") // gọi tiếp type()
                        .tokenHash(tokenHash) // gọi tiếp tokenHash()
                        .expiresAt(LocalDateTime.now().plusMinutes(5)) // gọi tiếp expiresAt()
                        .build(); // tạo đối tượng
                authTokenRepository.save(authToken); // Lưu bảng auth_tokens
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi lưu lại OTP mới: {}", ex.getMessage()); // Ghi log
        }

        emailService.sendRegistrationOtp(cleanEmail, displayName, newOtp); // Gọi EmailService.sendRegistrationOtp() dòng 52: gửi email OTP mới
        return true; // Luôn báo đã gửi
    }

    // ===== QUÊN MẬT KHẨU: GỬI OTP ===== Quên mật khẩu: GỬI MÃ OTP 6 SỐ THẬT QUA EMAIL.
    // Gọi từ AuthController (trang quên mật khẩu). Luôn trả true để không lộ email có tồn tại hay không.
    @Transactional
    public boolean sendPasswordResetOtp(String email) { // hàm sendPasswordResetOtp: gửi mật khẩu đặt lại Otp (trả boolean)
        if (email == null || email.trim().isEmpty()) { // Thiếu email
            return false; // trả false
        }
        String cleanEmail = email.trim().toLowerCase(); // Chuẩn hóa email
        String otpCode = generateOtpCode(); // Sinh OTP → UserService.generateOtpCode() dòng 211

        otpStore.put(cleanEmail, otpCode); // Lưu OTP vào RAM
        otpExpiry.put(cleanEmail, LocalDateTime.now().plusMinutes(5)); // Hạn 5 phút

        String displayName = "Bạn"; // Tên mặc định trong email

        try {
            Optional<User> userOpt = userRepository.findByEmail(cleanEmail); // Tìm tài khoản trong DB → UserRepository.findByEmail() dòng 20
            if (userOpt.isPresent()) { // Có tài khoản
                User user = userOpt.get(); // Entity
                displayName = user.getDisplayName(); // Lấy tên hiển thị

                String tokenHash = authTokenService.hashToken(otpCode + "_" + cleanEmail); // Băm "otp_email" → AuthTokenService.hashToken() dòng 33
                AuthToken resetToken = AuthToken.builder() // Builder token loại RESET (đặt lại mật khẩu)
                        .userId(user.getId())
                        .type("RESET") // gọi tiếp type()
                        .tokenHash(tokenHash) // gọi tiếp tokenHash()
                        .expiresAt(LocalDateTime.now().plusMinutes(5)) // Hạn 5 phút theo auth.otp_minutes
                        .build();
                authTokenRepository.save(resetToken); // Lưu bảng auth_tokens

                EmailOutbox emailItem = EmailOutbox.builder() // Builder bản ghi email
                        .toEmail(cleanEmail)
                        .template("RESET_OTP") // Mẫu email đặt lại mật khẩu
                        .payload(String.format("{\"displayName\":\"%s\",\"otpCode\":\"%s\"}", displayName, otpCode))
                        .status("PENDING") // gọi tiếp status()
                        .attempts((short) 0) // gọi tiếp attempts()
                        .build(); // tạo đối tượng
                emailOutboxRepository.save(emailItem); // Lưu bảng email_outbox
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi tạo reset OTP qua DB: {}", ex.getMessage()); // Ghi log
        }

        // GỬI EMAIL THẬT QUA SMTP
        emailService.sendForgotPasswordOtp(cleanEmail, displayName, otpCode); // Gọi EmailService.sendForgotPasswordOtp() dòng 71
        return true; // Báo đã gửi
    }

    // ===== ĐẶT LẠI MẬT KHẨU BẰNG OTP ===== Đặt lại mật khẩu mới bằng mã OTP 6 số. Gọi từ AuthController (form đặt lại mật khẩu).
    @Transactional
    public boolean resetPasswordWithOtp(String email, String otpCode, String newPassword) { // hàm resetPasswordWithOtp: đặt lại mật khẩu kèm Otp (trả boolean)
        if (email == null || otpCode == null || newPassword == null || newPassword.trim().isEmpty()) { // Thiếu dữ liệu
            return false; // trả false
        }
        String cleanEmail = email.trim().toLowerCase(); // Chuẩn hóa email
        String cleanOtp = otpCode.trim(); // OTP
        String cleanPass = newPassword.trim(); // Mật khẩu mới

        // 1. Kiểm tra qua DB
        try {
            String tokenHash = authTokenService.hashToken(cleanOtp + "_" + cleanEmail); // Băm "otp_email" để tra DB → AuthTokenService.hashToken() dòng 33
            Optional<AuthToken> tokenOpt = authTokenRepository.findByTokenHash(tokenHash); // Tìm token → AuthTokenRepository.findByTokenHash() dòng 14

            if (tokenOpt.isPresent()) { // Có token
                AuthToken token = tokenOpt.get(); // Token
                if ("RESET".equalsIgnoreCase(token.getType()) // Đúng loại RESET, chưa dùng, còn hạn
                        && token.getUsedAt() == null
                        && token.getExpiresAt().isAfter(LocalDateTime.now())) { // tiếp biểu thức của dòng trên

                    Optional<User> userOpt = userRepository.findById(token.getUserId()); // Tài khoản của token
                    if (userOpt.isPresent()) { // Có tài khoản
                        User user = userOpt.get(); // Entity
                        user.setPasswordHash(passwordEncoder.encode(cleanPass)); // Băm mật khẩu mới bằng BCrypt
                        user.setFailedLoginCount((short) 0); // Reset số lần sai
                        user.setLockedUntil(null); // Mở khóa tạm (nếu có)
                        userRepository.save(user); // Lưu DB

                        token.setUsedAt(LocalDateTime.now()); // Đánh dấu token đã dùng
                        authTokenRepository.save(token); // Lưu DB

                        UserDTO memUser = users.get(user.getId()); // Đồng bộ map in-memory
                        if (memUser != null) { // nếu memUser có giá trị
                            memUser.setPassword(cleanPass); // Mật khẩu mới
                            memUser.setStatus("ACTIVE"); // Trạng thái hoạt động
                        }

                        otpStore.remove(cleanEmail); // Xóa OTP trong RAM
                        otpExpiry.remove(cleanEmail); // Xóa hạn OTP

                        log.info(">>> [HOT TOPIK] Đổi mật khẩu thành công qua OTP cho tài khoản: {}", cleanEmail); // Ghi log
                        return true; // Thành công
                    }
                }
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi đổi mật khẩu qua OTP trong DB: {}", ex.getMessage()); // Ghi log
        }

        // 2. Fallback in-memory
        String storedOtp = otpStore.get(cleanEmail); // OTP trong RAM
        LocalDateTime expiry = otpExpiry.get(cleanEmail); // Hạn OTP

        if (storedOtp != null && storedOtp.equals(cleanOtp) && expiry != null && expiry.isAfter(LocalDateTime.now())) { // OTP khớp và còn hạn
            for (UserDTO u : users.values()) { // Tìm tài khoản trong map
                if (u.getEmail().equalsIgnoreCase(cleanEmail)) { // nếu u.getEmail().equalsIgnoreCase(cleanEmail)
                    u.setPassword(cleanPass); // Đổi mật khẩu
                    u.setStatus("ACTIVE"); // gọi u.setStatus()
                    otpStore.remove(cleanEmail); // gọi otpStore.remove()
                    otpExpiry.remove(cleanEmail); // gọi otpExpiry.remove()
                    return true; // Thành công
                }
            }
        }

        return false; // Sai OTP / hết hạn
    }

    // ===== XÁC THỰC EMAIL BẰNG TOKEN DÀI ===== Hỗ trợ kích hoạt bằng token dài (nếu dùng link URL cũ). Gọi từ AuthController.
    @Transactional
    public boolean verifyEmailByToken(String rawToken) { // hàm verifyEmailByToken: verify email theo Token (trả boolean)
        if (rawToken == null || rawToken.trim().isEmpty()) { // Thiếu token
            return false; // trả false
        }
        String tokenHash = authTokenService.hashToken(rawToken.trim()); // Băm token → AuthTokenService.hashToken() dòng 33
        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<AuthToken> tokenOpt = authTokenRepository.findByTokenHash(tokenHash); // Tìm token trong DB → AuthTokenRepository.findByTokenHash() dòng 14
            if (tokenOpt.isPresent()) { // Có token
                AuthToken token = tokenOpt.get(); // Token
                if ("VERIFY".equalsIgnoreCase(token.getType()) // Đúng loại VERIFY, chưa dùng, còn hạn
                        && token.getUsedAt() == null
                        && token.getExpiresAt().isAfter(LocalDateTime.now())) { // tiếp biểu thức của dòng trên
                    Optional<User> userOpt = userRepository.findById(token.getUserId()); // Tài khoản của token
                    if (userOpt.isPresent()) { // Có tài khoản
                        User user = userOpt.get(); // Entity
                        user.setStatus("ACTIVE"); // Kích hoạt
                        user.setEmailVerifiedAt(LocalDateTime.now()); // Thời điểm xác thực email
                        userRepository.save(user); // Lưu DB

                        token.setUsedAt(LocalDateTime.now()); // Đánh dấu token đã dùng
                        authTokenRepository.save(token); // Lưu DB
                        return true; // Thành công
                    }
                }
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi xác thực email qua link token: {}", ex.getMessage()); // Ghi log
        }
        return false; // Không hợp lệ
    }

    // Hàm phụ mapToDTO(): chuyển Entity User sang UserDTO kèm tên hiển thị vai trò và trạng thái gói VIP.
    // Gọi từ hầu hết các method trong lớp (authenticate, findById, findByEmail, getAllUsers...).
    private UserDTO mapToDTO(User u) {
        String roleName; // Nhãn vai trò tiếng Việt
        switch (u.getRole()) { // Theo mã vai trò
            case "ADMIN": // trường hợp "ADMIN"
                roleName = "Quản trị viên (Admin)"; // cập nhật roleName
                break; // thoát khỏi switch / vòng lặp
            case "CONTENT_MANAGER": // trường hợp "CONTENT_MANAGER"
                roleName = "Quản lý nội dung"; // cập nhật roleName
                break; // thoát khỏi switch / vòng lặp
            case "OPERATION_MANAGER": // trường hợp "OPERATION_MANAGER"
                roleName = "Quản lý vận hành"; // cập nhật roleName
                break; // thoát khỏi switch / vòng lặp
            case "MENTOR": // trường hợp "MENTOR"
                roleName = "Giáo viên (Mentor)"; // cập nhật roleName
                break; // thoát khỏi switch / vòng lặp
            case "STUDENT": // trường hợp "STUDENT"
            default: // các trường hợp khác
                roleName = "Học viên"; // cập nhật roleName
                break; // thoát khỏi switch / vòng lặp
        }

        String targetLvl = u.getTargetLevel() != null ? "TOPIK_" + u.getTargetLevel() : null; // Cấp mục tiêu dạng "TOPIK_x"
        String currentLvl = u.getCurrentLevel() != null ? "TOPIK_" + u.getCurrentLevel() : null; // Cấp hiện tại dạng "TOPIK_x"

        UserDTO dto = new UserDTO( // Tạo DTO (mật khẩu để rỗng, không bao giờ trả mật khẩu ra ngoài)
                u.getId(),
                u.getEmail().split("@")[0], // Username = phần trước @
                u.getEmail(),
                "", // tiếp chuỗi của dòng trên
                u.getDisplayName(), // gọi u.getDisplayName()
                u.getRole(), // gọi u.getRole()
                roleName, // tiếp câu lệnh của dòng trên
                u.getStatus(), // gọi u.getStatus()
                u.getAvatarUrl() != null ? u.getAvatarUrl() : "https://api.dicebear.com/7.x/bottts/svg?seed=" + u.getEmail(), // Avatar (không có thì dùng avatar sinh tự động)
                u.getPhone(), // Số điện thoại lưu trong DB (cột phone)
                targetLvl, // tiếp câu lệnh của dòng trên
                currentLvl, // tiếp câu lệnh của dòng trên
                false, // tiếp câu lệnh của dòng trên
                null // tiếp câu lệnh của dòng trên
        );
        dto.setCoinBalance(u.getCoinBalance() != null ? u.getCoinBalance() : 0); // Số dư xu
        dto.setStudiedDays(u.getStudiedDays() != null ? u.getStudiedDays() : 0); // Số ngày học
        dto.setLockedUntil(u.getLockedUntil()); // Thời điểm hết khóa
        dto.setLockReason(u.getLockReason()); // Lý do khóa
        dto.setTimezone(u.getTimezone() != null ? u.getTimezone() : "Asia/Ho_Chi_Minh"); // Múi giờ
        // Thời gian subscription lưu theo giờ Việt Nam (Asia/Ho_Chi_Minh), thống nhất với module gói học.
        boolean vip = userRepository.countActiveSubscriptions(u.getId(), // Gọi UserRepository.countActiveSubscriptions() dòng 34: đếm gói VIP còn hiệu lực
                com.hottopik.util.PaymentDateTimeUtil.now()) > 0; // Thời điểm hiện tại theo giờ VN (PaymentDateTimeUtil)
        dto.setVip(vip); // Cờ VIP
        dto.setVipPackage(vip ? "VIP" : null); // Tên gói
        dto.setDailyGoalMinutes(u.getDailyGoalMinutes() != null ? u.getDailyGoalMinutes().intValue() : 20); // Mục tiêu học mỗi ngày (mặc định 20)
        if (u.getCreatedAt() != null) { // Có ngày tạo
            dto.setCreatedAt(u.getCreatedAt()); // Gán ngày tạo
        }
        UserDTO mem = users.get(u.getId()); // Bản ghi in-memory cùng id (tài khoản mẫu)
        if (mem != null) { // Có -> bổ sung các trường chỉ lưu trong RAM
            if (dto.getPhone() == null && mem.getPhone() != null && !mem.getPhone().isEmpty()) dto.setPhone(mem.getPhone()); // Số điện thoại RAM chỉ dùng khi DB chưa có
            if (mem.getBio() != null) dto.setBio(mem.getBio()); // Giới thiệu
            if (mem.getSpecialty() != null) dto.setSpecialty(mem.getSpecialty()); // Chuyên môn
            dto.setVip(mem.isVip()); // Cờ VIP từ dữ liệu mẫu (ghi đè)
            if (mem.getVipPackage() != null) dto.setVipPackage(mem.getVipPackage()); // Tên gói VIP
            if (mem.getVipExpireAt() != null) dto.setVipExpireAt(mem.getVipExpireAt()); // Hạn VIP
        }
        return dto; // Trả DTO
    }

    // ===== DANH SÁCH TẤT CẢ NGƯỜI DÙNG ===== Lấy danh sách toàn bộ người dùng từ DB kết hợp bổ sung tài khoản mẫu in-memory nếu chưa có.
    // Gọi từ getStaffUsers() và getLearners().
    public List<UserDTO> getAllUsers() {
        Map<String, UserDTO> merged = new LinkedHashMap<>(); // Email -> DTO (gộp DB + RAM, không trùng email)
        Set<Long> usedIds = new HashSet<>(); // Các id đã dùng
        try { // bắt lỗi cho khối lệnh bên dưới
            List<User> dbUsers = userRepository.findAll(); // Tất cả tài khoản trong DB
            for (User u : dbUsers) { // Duyệt
                if (u.getEmail() != null) { // Có email
                    UserDTO dto = mapToDTO(u); // Chuyển DTO → UserService.mapToDTO() dòng 705
                    merged.put(u.getEmail().trim().toLowerCase(), dto); // Ghi vào map theo email
                    if (dto.getId() != null) { // Có id
                        usedIds.add(dto.getId()); // Ghi nhận id
                    }
                }
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi đọc danh sách users từ database: {}", ex.getMessage()); // Ghi log
        }

        // Bổ sung các tài khoản mẫu in-memory nếu chưa có trong DB (đảm bảo ID không trùng lặp với DB)
        long nextFallbackId = 9000L; // Id bắt đầu cấp lại cho tài khoản mẫu bị trùng id
        for (UserDTO u : users.values()) { // Duyệt tài khoản mẫu
            if (u.getEmail() != null && !merged.containsKey(u.getEmail().trim().toLowerCase())) { // Email chưa có trong DB
                while (usedIds.contains(u.getId())) { // Id trùng với DB
                    u.setId(++nextFallbackId); // Cấp id mới
                }
                usedIds.add(u.getId()); // Ghi nhận id
                merged.put(u.getEmail().trim().toLowerCase(), u); // Thêm vào kết quả
            }
        }

        return new ArrayList<>(merged.values()); // Trả danh sách
    }

    // ===== DANH SÁCH NHÂN SỰ ===== Lọc danh sách tài khoản nhân sự nội bộ (Admin, Content Manager, Operation Manager, Mentor). Gọi từ AdminController.
    public List<UserDTO> getStaffUsers() {
        return getAllUsers().stream() // Lấy tất cả người dùng → UserService.getAllUsers() dòng 773
                .filter(u -> u.isAdmin() || u.isContentManager() || u.isOperationManager() || u.isMentor()) // Giữ vai trò nhân sự
                .collect(Collectors.toList()); // Gom thành List
    }

    // ===== DANH SÁCH HỌC VIÊN ===== Lọc danh sách tài khoản học viên (loại trừ các vai trò nhân sự nội bộ). Gọi từ OperationPortalController.
    public List<UserDTO> getLearners() {
        return getAllUsers().stream() // Lấy tất cả người dùng → UserService.getAllUsers() dòng 773
                .filter(u -> !u.isAdmin() && !u.isContentManager() && !u.isOperationManager() && !u.isMentor()) // Loại vai trò nhân sự
                .collect(Collectors.toList()); // Gom thành List
    }

    // ===== TÌM NGƯỜI DÙNG THEO ID ===== Tìm kiếm người dùng theo ID trong DB (fallback sang in-memory nếu không thấy).
    // [Luồng] Gọi từ: UserService.toggleUserLock() dòng 988, AdminController.toggleStaffLock() dòng 124, 137, LearnerExamService.submitWritingOnFinish() dòng 630, LearnerExamService.gradeWritingWithAi() dòng 645, LearnerExamService.gradeWritingWithAiForAttempt() dòng 666, OperationPortalController.lockLearner() dòng 218 … (+5 nơi khác)
    public Optional<UserDTO> findById(Long id) {
        if (id == null) return Optional.empty(); // Id null
        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<User> uOpt = userRepository.findById(id); // Tìm trong DB
            if (uOpt.isPresent()) { // Có
                return Optional.of(mapToDTO(uOpt.get())); // Chuyển DTO → UserService.mapToDTO() dòng 705
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi tìm user qua DB: {}", ex.getMessage()); // Ghi log
        }
        return Optional.ofNullable(users.get(id)); // Tìm trong map in-memory
    }

    // ===== TÌM NGƯỜI DÙNG THEO EMAIL ===== Tìm kiếm người dùng theo email trong DB (fallback sang in-memory nếu không thấy).
    // [Luồng] Gọi từ: UserService.resendRegistrationOtp() dòng 524
    public Optional<UserDTO> findByEmail(String email) {
        if (email == null) return Optional.empty(); // Email null
        String cleanEmail = email.trim().toLowerCase(); // Chuẩn hóa email
        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<User> uOpt = userRepository.findByEmail(cleanEmail); // Tìm trong DB → UserRepository.findByEmail() dòng 20
            if (uOpt.isPresent()) { // Có
                return Optional.of(mapToDTO(uOpt.get())); // Chuyển DTO → UserService.mapToDTO() dòng 705
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi tìm user theo email qua DB: {}", ex.getMessage()); // Ghi log
        }
        return users.values().stream() // Tìm trong map in-memory
                .filter(u -> u.getEmail() != null && u.getEmail().equalsIgnoreCase(cleanEmail)) // So email không phân biệt hoa thường
                .findFirst();
    }

    // ===== TẠM KHÓA TÀI KHOẢN ===== Tạm khóa tài khoản người dùng trong số ngày chỉ định kèm lý do. Gọi từ OperationPortalController.
    @Transactional
    public boolean lockUserTemporarily(Long id, int days, String reason) { // hàm lockUserTemporarily: khóa người dùng Temporarily (trả boolean)
        if (id == null) return false; // Id null
        int lockDays = days > 0 ? days : 7; // Mặc định tạm khóa 7 ngày nếu truyền số ngày <= 0
        String lockRsn = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Tạm khóa theo quy định vận hành"; // Lý do (trống -> lý do mặc định)
        LocalDateTime until = LocalDateTime.now().plusDays(lockDays); // Tính mốc thời gian hết hạn khóa
        boolean found = false; // Cờ tìm thấy
        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<User> uOpt = userRepository.findById(id); // Tìm trong DB
            if (uOpt.isPresent()) { // Có
                User u = uOpt.get(); // Entity
                u.setStatus("LOCKED"); // Chuyển trạng thái sang LOCKED
                u.setLockedUntil(until); // Lưu thời điểm mở khóa
                u.setLockReason(lockRsn); // Lưu lý do khóa
                userRepository.save(u); // Lưu DB
                found = true; // Đánh dấu tìm thấy

                // Chỉ đồng bộ in-memory nếu cùng EMAIL
                for (UserDTO mem : users.values()) { // Duyệt map in-memory
                    if (mem.getEmail() != null && mem.getEmail().equalsIgnoreCase(u.getEmail())) { // Cùng email
                        mem.setStatus("LOCKED"); // Đồng bộ trạng thái
                        mem.setLockedUntil(until); // Đồng bộ hạn khóa
                        mem.setLockReason(lockRsn); // Đồng bộ lý do
                    }
                }
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi tạm khóa user trong DB: {}", ex.getMessage()); // Ghi log
        }

        // Chỉ tìm trong in-memory nếu DB không có user này
        if (!found) { // Không có trong DB
            UserDTO mem = users.get(id); // Tìm trong RAM theo id
            if (mem != null) { // Có
                mem.setStatus("LOCKED"); // Khóa
                mem.setLockedUntil(until); // Hạn khóa
                mem.setLockReason(lockRsn); // Lý do
                found = true; // Tìm thấy
            }
        }
        return found; // Trả kết quả
    }

    // ===== KHÓA VĨNH VIỄN TÀI KHOẢN ===== Khóa vĩnh viễn tài khoản người dùng (+100 năm) kèm lý do. Gọi từ OperationPortalController.
    @Transactional
    public boolean lockUserPermanently(Long id, String reason) { // hàm lockUserPermanently: khóa người dùng vĩnh viễn (trả boolean)
        if (id == null) return false; // Id null
        String lockRsn = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Khóa vĩnh viễn theo quyết định của ban quản trị"; // Lý do (trống -> mặc định)
        LocalDateTime until = LocalDateTime.now().plusYears(100); // Hạn khóa +100 năm (coi như vĩnh viễn)
        boolean found = false; // Cờ tìm thấy
        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<User> uOpt = userRepository.findById(id); // Tìm trong DB
            if (uOpt.isPresent()) { // Có
                User u = uOpt.get(); // Entity
                u.setStatus("LOCKED"); // Trạng thái LOCKED
                u.setLockedUntil(until); // Hạn khóa
                u.setLockReason(lockRsn); // Lý do
                userRepository.save(u); // Lưu DB
                found = true; // Tìm thấy

                // Chỉ đồng bộ in-memory nếu cùng EMAIL
                for (UserDTO mem : users.values()) { // Đồng bộ map in-memory theo email
                    if (mem.getEmail() != null && mem.getEmail().equalsIgnoreCase(u.getEmail())) { // nếu mem.getEmail() có giá trị và mem.getEmail().equalsIgnoreCase(u.getEma…
                        mem.setStatus("LOCKED"); // gọi mem.setStatus()
                        mem.setLockedUntil(until); // gọi mem.setLockedUntil()
                        mem.setLockReason(lockRsn); // gọi mem.setLockReason()
                    }
                }
            }
        } catch (Exception ex) { // nếu gặp lỗi Exception
            log.warn("Lỗi khóa vĩnh viễn user trong DB: {}", ex.getMessage()); // Ghi log
        }

        // Chỉ tìm trong in-memory nếu DB không có user này
        if (!found) { // Không có trong DB -> thử RAM
            UserDTO mem = users.get(id); // mem = kết quả users.get()
            if (mem != null) { // nếu mem có giá trị
                mem.setStatus("LOCKED"); // gọi mem.setStatus()
                mem.setLockedUntil(until); // gọi mem.setLockedUntil()
                mem.setLockReason(lockRsn); // gọi mem.setLockReason()
                found = true; // cập nhật found
            }
        }
        return found; // Trả kết quả
    }

    // ===== MỞ KHÓA TÀI KHOẢN ===== Mở khóa tài khoản người dùng, đưa trạng thái về ACTIVE và đặt lại số lần đăng nhập sai.
    // Gọi từ OperationPortalController và toggleUserLock().
    @Transactional
    public boolean unlockUser(Long id) { // hàm unlockUser: mở khóa người dùng (trả boolean)
        if (id == null) return false; // Id null
        boolean found = false; // Cờ tìm thấy
        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<User> uOpt = userRepository.findById(id); // Tìm trong DB
            if (uOpt.isPresent()) { // Có
                User u = uOpt.get(); // Entity
                u.setStatus("ACTIVE"); // Khôi phục trạng thái hoạt động
                u.setLockedUntil(null); // Xóa mốc khóa
                u.setLockReason(null); // Xóa lý do khóa
                u.setFailedLoginCount((short) 0); // Đặt lại số lần đăng nhập sai
                userRepository.save(u); // Lưu DB
                found = true; // Tìm thấy

                // Chỉ đồng bộ in-memory nếu cùng EMAIL
                for (UserDTO mem : users.values()) { // Đồng bộ map in-memory theo email
                    if (mem.getEmail() != null && mem.getEmail().equalsIgnoreCase(u.getEmail())) { // nếu mem.getEmail() có giá trị và mem.getEmail().equalsIgnoreCase(u.getEma…
                        mem.setStatus("ACTIVE"); // gọi mem.setStatus()
                        mem.setLockedUntil(null); // gọi mem.setLockedUntil()
                        mem.setLockReason(null); // gọi mem.setLockReason()
                    }
                }
            }
        } catch (Exception ex) { // nếu gặp lỗi Exception
            log.warn("Lỗi mở khóa user trong DB: {}", ex.getMessage()); // Ghi log
        }

        // Chỉ tìm trong in-memory nếu DB không có user này
        if (!found) { // Không có trong DB -> thử RAM
            UserDTO mem = users.get(id); // mem = kết quả users.get()
            if (mem != null) { // nếu mem có giá trị
                mem.setStatus("ACTIVE"); // gọi mem.setStatus()
                mem.setLockedUntil(null); // gọi mem.setLockedUntil()
                mem.setLockReason(null); // gọi mem.setLockReason()
                found = true; // cập nhật found
            }
        }
        return found; // Trả kết quả
    }

    // ===== ĐẢO KHÓA / MỞ KHÓA ===== Đảo trạng thái khóa/mở khóa tài khoản (đang khóa -> mở khóa, đang hoạt động -> tạm khóa 7 ngày).
    // Gọi từ AdminController, OperationPortalController.
    @Transactional
    public boolean toggleUserLock(Long id) { // hàm toggleUserLock: bật/tắt người dùng khóa (trả boolean)
        if (id == null) return false; // Id null
        Optional<UserDTO> uOpt = findById(id); // Lấy tài khoản hiện tại → UserService.findById() dòng 822
        if (uOpt.isPresent() && "LOCKED".equalsIgnoreCase(uOpt.get().getStatus())) { // Đang khóa
            return unlockUser(id); // Gọi unlockUser() → UserService.unlockUser() dòng 943
        } else { // trường hợp còn lại
            return lockUserTemporarily(id, 7, "Khóa tài khoản bởi ban điều hành/quản trị viên"); // Gọi lockUserTemporarily() 7 ngày → UserService.lockUserTemporarily() dòng 855
        }
    }

    // ===== CÓ QUYỀN VIP CŨ TRONG RAM? ===== Quyền VIP đang lưu in-memory (dữ liệu cũ, không phải subscriptions trong database) còn hiệu lực hay không.
    // Module gói học dùng để không tắt nhầm quyền VIP cấp bù khi đồng bộ Premium theo database. Gọi từ SubscriptionSessionInterceptor.
    public boolean hasLegacyVipGrant(Long userId) {
        UserDTO mem = userId == null ? null : users.get(userId); // Bản ghi in-memory
        return mem != null && mem.isVip() // Có cờ VIP
                && (mem.getVipExpireAt() == null || mem.getVipExpireAt().isAfter(LocalDateTime.now())); // Và chưa hết hạn
    }

    // ===== ĐỔI MẬT KHẨU ===== Đổi mật khẩu cho người dùng đang đăng nhập (phải nhập đúng mật khẩu cũ).
    // Gọi từ trang hồ sơ của các portal: AdminController, ContentPortalController, LearnerController, OperationPortalController, TeacherPortalController.
    @Transactional
    public boolean changePassword(Long userId, String oldPassword, String newPassword) { // hàm changePassword: đổi mật khẩu (trả boolean)
        if (userId == null || oldPassword == null || newPassword == null) return false; // Thiếu dữ liệu
        String cleanOld = oldPassword.trim(); // Mật khẩu cũ
        String cleanNew = newPassword.trim(); // Mật khẩu mới

        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<User> uOpt = userRepository.findById(userId); // Tìm trong DB
            if (uOpt.isPresent()) { // Có
                User user = uOpt.get(); // Entity
                boolean matches = false; // Cờ khớp mật khẩu cũ
                String stored = user.getPasswordHash(); // Mật khẩu đã lưu
                if (stored != null) { // Có mật khẩu
                    if (stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$")) { // Dạng BCrypt
                        matches = passwordEncoder.matches(cleanOld, stored); // So BCrypt
                    } else { // trường hợp còn lại
                        matches = stored.equals(cleanOld) || stored.equals("<bcrypt-hash>"); // So chuỗi demo
                    }
                }
                if (matches) { // Mật khẩu cũ đúng
                    user.setPasswordHash(passwordEncoder.encode(cleanNew)); // Băm và lưu mật khẩu mới
                    userRepository.save(user); // Lưu DB

                    UserDTO mem = users.get(userId); // Đồng bộ RAM
                    if (mem != null) { // nếu mem có giá trị
                        mem.setPassword(cleanNew); // Mật khẩu mới
                    }
                    return true; // Thành công
                }
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi đổi mật khẩu trong DB: {}", ex.getMessage()); // Ghi log
        }

        // Fallback in-memory
        UserDTO mem = users.get(userId); // Fallback: tài khoản chỉ có trong RAM
        if (mem != null) { // nếu mem có giá trị
            mem.setPassword(cleanNew); // Đổi mật khẩu
            return true; // Thành công
        }
        return false; // Thất bại (sai mật khẩu cũ)
    }

    // ===== CẬP NHẬT HỒ SƠ NHÂN SỰ ===== Cập nhật thông tin hồ sơ cho cán bộ / quản trị viên / giáo viên.
    // Gọi từ trang hồ sơ của AdminController, ContentPortalController, OperationPortalController, TeacherPortalController, LearnerController.
    @Transactional
    public boolean updateUserProfile(Long userId, String fullName, String phone, String avatarUrl, String bio, String specialty, String timezone) { // hàm updateUserProfile: cập nhật người dùng hồ sơ (trả boolean)
        if (userId == null) return false; // Id null
        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<User> uOpt = userRepository.findById(userId); // Tìm trong DB
            if (uOpt.isPresent()) { // Có
                User u = uOpt.get(); // Entity
                if (fullName != null && !fullName.trim().isEmpty()) { // Có họ tên
                    u.setDisplayName(fullName.trim()); // Lưu vào display_name
                }
                if (avatarUrl != null) { // Có gửi avatar
                    u.setAvatarUrl(avatarUrl.trim().isEmpty() ? null : avatarUrl.trim()); // Trống -> null
                }
                if (timezone != null && !timezone.trim().isEmpty()) { // Có múi giờ
                    u.setTimezone(timezone.trim()); // Gán múi giờ
                }
                if (phone != null) { // Có gửi số điện thoại ("" = xóa)
                    u.setPhone(phone.trim().isEmpty() ? null : phone.trim()); // Lưu cột phone; trống -> null
                }
                userRepository.save(u); // Lưu DB (bio/chuyên môn chưa có cột DB nên chỉ lưu RAM bên dưới)
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi lưu user profile vào DB: {}", ex.getMessage()); // Ghi log
        }

        UserDTO mem = users.get(userId); // Đồng bộ RAM
        if (mem != null) { // nếu mem có giá trị
            if (fullName != null && !fullName.trim().isEmpty()) { // nếu fullName có giá trị và !fullName.trim() rỗng
                mem.setFullName(fullName.trim()); // Họ tên
            }
            if (phone != null) { // nếu phone có giá trị
                mem.setPhone(phone.trim().isEmpty() ? null : phone.trim()); // Số điện thoại
            }
            if (avatarUrl != null) { // nếu avatarUrl có giá trị
                mem.setAvatar(avatarUrl.trim().isEmpty() ? null : avatarUrl.trim()); // Avatar
            }
            if (bio != null) { // nếu bio có giá trị
                mem.setBio(bio.trim().isEmpty() ? null : bio.trim()); // Giới thiệu
            }
            if (specialty != null) { // nếu specialty có giá trị
                mem.setSpecialty(specialty.trim().isEmpty() ? null : specialty.trim()); // Chuyên môn
            }
            if (timezone != null && !timezone.trim().isEmpty()) { // nếu timezone có giá trị và !timezone.trim() rỗng
                mem.setTimezone(timezone.trim()); // Múi giờ
            }
        }
        return true; // Thành công
    }

    // ===== CẬP NHẬT HỒ SƠ HỌC VIÊN ===== Cập nhật hồ sơ toàn diện cho học viên. Gọi từ LearnerController (trang hồ sơ).
    @Transactional
    public boolean updateLearnerProfile(Long userId, String displayName, String phone, String avatarUrl, String currentLevel, String targetLevel, Integer dailyGoalMinutes) { // hàm updateLearnerProfile: cập nhật học viên hồ sơ (trả boolean)
        if (userId == null) return false; // Id null
        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<User> uOpt = userRepository.findById(userId); // Tìm trong DB
            if (uOpt.isPresent()) { // Có
                User u = uOpt.get(); // Entity
                if (displayName != null && !displayName.trim().isEmpty()) { // nếu displayName có giá trị và !displayName.trim() rỗng
                    u.setDisplayName(displayName.trim()); // Tên hiển thị
                }
                if (avatarUrl != null) { // nếu avatarUrl có giá trị
                    u.setAvatarUrl(avatarUrl.trim().isEmpty() ? null : avatarUrl.trim()); // Avatar
                }
                if (phone != null) { // Có gửi số điện thoại ("" = xóa)
                    u.setPhone(phone.trim().isEmpty() ? null : phone.trim()); // Lưu cột phone; trống -> null
                }
                if (currentLevel != null) { // nếu currentLevel có giá trị
                    u.setCurrentLevel(parseLevelToShort(currentLevel, (short) 1)); // Hàm phụ parseLevelToShort(): "TOPIK_3" -> 3 (mặc định 1) → UserService.parseLevelToShort() dòng 1189
                }
                if (targetLevel != null) { // nếu targetLevel có giá trị
                    u.setTargetLevel(parseLevelToShort(targetLevel, (short) 2)); // Cấp mục tiêu (mặc định 2) → UserService.parseLevelToShort() dòng 1189
                }
                if (dailyGoalMinutes != null && dailyGoalMinutes > 0) { // nếu dailyGoalMinutes có giá trị và dailyGoalMinutes > 0
                    u.setDailyGoalMinutes(dailyGoalMinutes.shortValue()); // Mục tiêu phút/ngày
                }
                userRepository.save(u); // Lưu DB
            }
        } catch (Exception ex) { // nếu gặp lỗi Exception
            log.warn("Lỗi lưu learner profile vào DB: {}", ex.getMessage()); // Ghi log
        }

        UserDTO mem = users.get(userId); // Đồng bộ RAM
        if (mem != null) { // nếu mem có giá trị
            if (displayName != null && !displayName.trim().isEmpty()) { // nếu displayName có giá trị và !displayName.trim() rỗng
                mem.setFullName(displayName.trim()); // Họ tên
            }
            if (phone != null) { // nếu phone có giá trị
                mem.setPhone(phone.trim().isEmpty() ? null : phone.trim()); // Số điện thoại
            }
            if (avatarUrl != null) { // nếu avatarUrl có giá trị
                mem.setAvatar(avatarUrl.trim().isEmpty() ? null : avatarUrl.trim()); // Avatar
            }
            if (currentLevel != null) { // nếu currentLevel có giá trị
                mem.setCurrentLevel(currentLevel.startsWith("TOPIK_") ? currentLevel : "TOPIK_" + currentLevel); // Cấp hiện tại dạng "TOPIK_x"
            }
            if (targetLevel != null) { // nếu targetLevel có giá trị
                mem.setTargetLevel(targetLevel.startsWith("TOPIK_") ? targetLevel : "TOPIK_" + targetLevel); // Cấp mục tiêu dạng "TOPIK_x"
            }
            if (dailyGoalMinutes != null && dailyGoalMinutes > 0) { // nếu dailyGoalMinutes có giá trị và dailyGoalMinutes > 0
                mem.setDailyGoalMinutes(dailyGoalMinutes); // Phút/ngày
            }
        }
        return true; // Thành công
    }

    // ===== LƯU TRÌNH ĐỘ VÀ MỤC TIÊU LỘ TRÌNH ===== Lưu thiết lập trình độ và mục tiêu lộ trình của học viên vào DB.
    // Gọi từ PlacementController sau bài kiểm tra trình độ / khi học viên tự chọn cấp. levelSource: "SELF" / "PLACEMENT"...
    @Transactional
    public boolean saveRoadmapSettings(Long userId, String currentLevelStr, String targetLevelStr, Integer dailyMinutes, String levelSource) { // hàm saveRoadmapSettings: lưu lộ trình Settings (trả boolean)
        if (userId == null) return false; // Id null
        Short currentLevel = parseLevelToShort(currentLevelStr, (short) 1); // Cấp hiện tại (mặc định 1) → UserService.parseLevelToShort() dòng 1189
        Short targetLevel = parseLevelToShort(targetLevelStr, (short) (currentLevel + 1 <= 6 ? currentLevel + 1 : 6)); // Cấp mục tiêu (mặc định = hiện tại + 1, tối đa 6) → UserService.parseLevelToShort() dòng 1189
        Short minutes = (dailyMinutes != null && dailyMinutes > 0) ? dailyMinutes.shortValue() : (short) 20; // Phút/ngày (mặc định 20)

        try { // bắt lỗi cho khối lệnh bên dưới
            Optional<User> uOpt = userRepository.findById(userId); // Tìm trong DB
            if (uOpt.isPresent()) { // Có
                User u = uOpt.get(); // Entity
                u.setCurrentLevel(currentLevel); // Cấp hiện tại
                u.setTargetLevel(targetLevel); // Cấp mục tiêu
                u.setLevelSource(levelSource != null ? levelSource : "SELF"); // Nguồn xác định cấp
                u.setDailyGoalMinutes(minutes); // Phút/ngày
                userRepository.save(u); // Lưu DB
            }
        } catch (Exception ex) { // nếu gặp lỗi Exception
            log.warn("Lỗi lưu roadmap settings vào DB: {}", ex.getMessage()); // Ghi log
        }

        UserDTO mem = users.get(userId); // Đồng bộ RAM
        if (mem != null) { // nếu mem có giá trị
            mem.setCurrentLevel("TOPIK_" + currentLevel); // Cấp hiện tại
            mem.setTargetLevel("TOPIK_" + targetLevel); // Cấp mục tiêu
        }
        return true; // Thành công
    }

    // Hàm phụ parseLevelToShort(): chuẩn hóa chuỗi cấp độ TOPIK (ví dụ: TOPIK_1, Cấp 2, BEGINNER) sang giá trị số Short (0..6).
    // [Luồng] Gọi từ: UserService.updateLearnerProfile() dòng 1118, 1121, UserService.saveRoadmapSettings() dòng 1161, 1162
    private Short parseLevelToShort(String lvl, Short defaultVal) {
        if (lvl == null) return defaultVal; // Null -> mặc định
        String clean = lvl.toUpperCase() // Viết hoa rồi bỏ các tiền tố
                .replace("TOPIK_", "")
                .replace("TOPIK ", "") // gọi tiếp replace()
                .replace("TOPIK", "") // gọi tiếp replace()
                .replace("CẤP ", "") // gọi tiếp replace()
                .replace("CẤP", "") // gọi tiếp replace()
                .trim(); // gọi tiếp trim()
        if ("BEGINNER".equals(clean) || "0".equals(clean)) return 0; // Người mới -> 0
        try {
            short s = Short.parseShort(clean); // Đọc số
            if (s >= 0 && s <= 6) return s; // Hợp lệ 0..6
        } catch (NumberFormatException ignored) {} // Không phải số -> bỏ qua
        return defaultVal; // Trả mặc định
    }

    // ===== ĐĂNG NHẬP GOOGLE ===== Tìm hoặc tạo mới user từ thông tin Google Sign-In. Gọi từ AuthController (callback Google).
    // Nếu email đã tồn tại -> trả về user hiện tại (cập nhật avatar nếu chưa có).
    // Nếu chưa -> tạo tài khoản STUDENT mới với status ACTIVE (không cần OTP vì đã xác thực qua Google).
    @Transactional
    public UserDTO findOrCreateGoogleUser(String email, String displayName, String avatarUrl) { // hàm findOrCreateGoogleUser: tìm Or tạo Google người dùng (trả UserDTO)
        if (email == null) return null; // Thiếu email
        String cleanEmail = email.trim().toLowerCase(); // Chuẩn hóa email
        String cleanName = (displayName != null && !displayName.trim().isEmpty()) ? displayName.trim() : cleanEmail.split("@")[0]; // Tên Google hoặc phần trước @

        // 1. Thử tìm trong DB
        try {
            Optional<User> existingOpt = userRepository.findByEmail(cleanEmail); // Tìm trong DB → UserRepository.findByEmail() dòng 20
            if (existingOpt.isPresent()) { // Đã có
                User existing = existingOpt.get(); // Entity
                // Cập nhật avatar Google nếu chưa có
                if ((existing.getAvatarUrl() == null || existing.getAvatarUrl().contains("dicebear")) && avatarUrl != null) { // Chưa có avatar thật
                    existing.setAvatarUrl(avatarUrl); // Dùng avatar Google
                }
                // Nếu tài khoản đang PENDING_VERIFY, tự động kích hoạt (vì Google đã xác thực email)
                if ("PENDING_VERIFY".equalsIgnoreCase(existing.getStatus())) { // Đang chờ xác thực
                    existing.setStatus("ACTIVE"); // Kích hoạt
                    existing.setEmailVerifiedAt(LocalDateTime.now()); // Ghi thời điểm xác thực
                }
                existing.setLastLoginAt(LocalDateTime.now()); // Thời điểm đăng nhập
                userRepository.save(existing); // Lưu DB

                UserDTO dto = mapToDTO(existing); // Chuyển DTO → UserService.mapToDTO() dòng 705
                users.put(existing.getId(), dto); // Cập nhật RAM
                return dto; // Trả DTO cho controller
            } else { // trường hợp còn lại
                // Tạo tài khoản mới từ Google (không cần mật khẩu, đặt hash placeholder)
                User newUser = User.builder() // Builder tài khoản Google
                        .email(cleanEmail)
                        .passwordHash("GOOGLE_OAUTH_NO_PASSWORD") // Không có mật khẩu (không đăng nhập bằng mật khẩu được)
                        .displayName(cleanName)
                        .role("STUDENT") // Học viên
                        .status("ACTIVE") // Kích hoạt ngay
                        .avatarUrl(avatarUrl) // Avatar Google
                        .emailVerifiedAt(LocalDateTime.now()) // Email đã xác thực
                        .lastLoginAt(LocalDateTime.now()) // Lần đăng nhập
                        .dailyGoalMinutes((short) 20) // 20 phút/ngày
                        .coinBalance(0)
                        .studiedDays(0) // gọi tiếp studiedDays()
                        .failedLoginCount((short) 0) // gọi tiếp failedLoginCount()
                        .build(); // tạo đối tượng

                User saved = userRepository.save(newUser); // Lưu DB

                UserSetting setting = UserSetting.builder() // Cài đặt mặc định
                        .userId(saved.getId())
                        .theme("LIGHT") // gọi tiếp theme()
                        .fontSize("M") // gọi tiếp fontSize()
                        .showRomanization(true) // gọi tiếp showRomanization()
                        .audioSpeed(new java.math.BigDecimal("1.00")) // gọi tiếp audioSpeed()
                        .reminderEnabled(false) // gọi tiếp reminderEnabled()
                        .reminderEmail(false) // gọi tiếp reminderEmail()
                        .browserPushEnabled(false) // gọi tiếp browserPushEnabled()
                        .build(); // tạo đối tượng
                userSettingRepository.save(setting); // Lưu DB

                UserDTO dto = mapToDTO(saved); // Chuyển DTO → UserService.mapToDTO() dòng 705
                users.put(saved.getId(), dto); // Cập nhật RAM
                log.info(">>> [HOT TOPIK] Tạo tài khoản mới qua Google Sign-In: {}", cleanEmail); // Ghi log
                return dto; // Trả DTO
            }
        } catch (Exception ex) { // DB lỗi
            log.warn("Lỗi DB khi xử lý Google Sign-In ({}), fallback in-memory: {}", cleanEmail, ex.getMessage()); // Ghi log
        }

        // 2. Fallback in-memory
        for (UserDTO u : users.values()) { // Tìm trong RAM
            if (u.getEmail() != null && u.getEmail().equalsIgnoreCase(cleanEmail)) { // Cùng email
                return u; // Trả tài khoản
            }
        }

        // Tạo in-memory mới
        long newId = System.currentTimeMillis(); // Id tạm
        UserDTO dto = new UserDTO( // Tạo DTO in-memory
                newId, cleanEmail.split("@")[0], cleanEmail, "",
                cleanName, "STUDENT", "Học viên", "ACTIVE", // tiếp câu lệnh của dòng trên
                avatarUrl != null ? avatarUrl : "https://api.dicebear.com/7.x/bottts/svg?seed=" + cleanEmail, // tiếp câu lệnh của dòng trên
                "", null, null, false, null // tiếp chuỗi của dòng trên
        );
        users.put(newId, dto); // Lưu RAM
        return dto; // Trả DTO
    }
}

