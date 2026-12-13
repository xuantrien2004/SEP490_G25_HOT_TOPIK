// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Service người dùng: xác thực, đăng ký, OTP, đặt lại mật khẩu, đăng nhập Google
import com.hottopik.service.UserService;
// Ghi log
import org.slf4j.Logger;
// Tạo logger
import org.slf4j.LoggerFactory;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Đọc giá trị cấu hình từ application.properties
import org.springframework.beans.factory.annotation.Value;
// Response có mã HTTP + body
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// @GetMapping, @PostMapping, @RequestParam, @RequestBody, @ResponseBody
import org.springframework.web.bind.annotation.*;
// Gửi thông báo flash sang trang sau redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Mã hóa chuỗi để đặt vào URL
import java.net.URLEncoder;
// Địa chỉ URL
import java.net.URI;
// HTTP client của Java (gọi Google xác thực token)
import java.net.http.HttpClient;
// Request gửi đi
import java.net.http.HttpRequest;
// Response nhận về
import java.net.http.HttpResponse;
// Bảng mã UTF-8
import java.nio.charset.StandardCharsets;
// Kiểu map key-value
import java.util.Map;
// Kiểu "có thể rỗng"
import java.util.Optional;

// Controller xác thực: đăng nhập, đăng ký + OTP email, quên mật khẩu bằng OTP, xác thực email cũ, đăng xuất, đăng nhập Google.
// Đăng nhập thành công -> lưu UserDTO vào session với khóa "LOGGED_IN_USER" (AuthHelper đọc khóa này ở mọi Controller)
@Controller
public class AuthController { // khai báo class AuthController

    // Logger
    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    // Service người dùng
    private final UserService userService;

    // Google Client ID đọc từ cấu hình google.client-id (rỗng nếu chưa cấu hình)
    @Value("${google.client-id:}")
    private String googleClientId; // google Client id

    // Constructor: Spring truyền UserService vào
    // [Luồng] Constructor: Spring tự tạo bean AuthController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired
    public AuthController(UserService userService) { // constructor AuthController
        // Gán service
        this.userService = userService;
    }


    // ===== TRANG ĐĂNG NHẬP / ĐĂNG KÝ =====
    // URL: GET /login?tab=login|register&error=&unauthorized=&logout=&verified=&verifyError=&resetSuccess=
    // Các tham số trạng thái do các luồng khác gắn vào khi chuyển về (vd RoleSecurityInterceptor gắn unauthorized=1)
    // Trả về view auth/login.html
    @GetMapping("/login") // ← gọi từ: templates/auth/reset-password-otp.html dòng 115, templates/auth/reset-password.html dòng 80, templates/auth/verify-otp.html dòng 102, templates/fragments/navbar.html dòng 166 … (+6)
    public String login(@RequestParam(value = "tab", defaultValue = "login") String tab, // hàm login: đăng nhập (trả String)
                        @RequestParam(value = "error", required = false) String error, // error = tham số query / form (không bắt buộc)
                        @RequestParam(value = "unauthorized", required = false) String unauthorized, // unauthorized = tham số query / form (không bắt buộc)
                        @RequestParam(value = "logout", required = false) String logout, // logout = tham số query / form (không bắt buộc)
                        @RequestParam(value = "verified", required = false) String verified, // verified = tham số query / form (không bắt buộc)
                        @RequestParam(value = "verifyError", required = false) String verifyError, // verifyError = tham số query / form (không bắt buộc)
                        @RequestParam(value = "resetSuccess", required = false) String resetSuccess, // resetSuccess = tham số query / form (không bắt buộc)
                        Model model, // model = dữ liệu đưa sang view
                        HttpSession session) { // session = phiên đăng nhập (session)
        // Tiêu đề tab trình duyệt
        model.addAttribute("pageTitle", "Đăng nhập · Đăng ký · HOT TOPIK"); // Tiêu đề trang
        // Tab đang chọn (login hoặc register)
        model.addAttribute("activeTab", tab); // Tab đang chọn (login hoặc register)

        // Gắn thông báo lỗi hoặc thành công tương ứng với query param truyền vào
        // Sai tài khoản/mật khẩu
        if (error != null) {
            model.addAttribute("errorMessage", "Tài khoản hoặc mật khẩu không chính xác! Vui lòng kiểm tra lại."); // đưa "errorMessage" sang view
        // Bị chặn vì không đủ quyền (từ RoleSecurityInterceptor)
        } else if (unauthorized != null) {
            model.addAttribute("errorMessage", "Bạn không có quyền truy cập vào khu vực này. Vui lòng đăng nhập với tài khoản phù hợp."); // đưa "errorMessage" sang view
        // Vừa đăng xuất (từ logout())
        } else if (logout != null) {
            model.addAttribute("successMessage", "Bạn đã đăng xuất thành công khỏi hệ thống."); // đưa "successMessage" sang view
        // Xác thực email thành công (từ verifyEmail())
        } else if (verified != null) {
            model.addAttribute("successMessage", "Chúc mừng! Tài khoản của bạn đã được kích hoạt thành công."); // đưa "successMessage" sang view
        // Link xác thực sai/hết hạn
        } else if (verifyError != null) {
            model.addAttribute("errorMessage", "Liên kết xác thực không hợp lệ hoặc đã hết hạn."); // đưa "errorMessage" sang view
        // Đặt lại mật khẩu thành công (từ handleResetPasswordOtp())
        } else if (resetSuccess != null) {
            model.addAttribute("successMessage", "Đặt lại mật khẩu thành công! Bạn có thể đăng nhập bằng mật khẩu mới ngay."); // đưa "successMessage" sang view
        }

        // Kiểm tra nếu đã đăng nhập sẵn trong session
        UserDTO loggedIn = (UserDTO) session.getAttribute("LOGGED_IN_USER"); // Kiểm tra nếu đã đăng nhập sẵn trong session
        // Đã đăng nhập -> đưa vào model để navbar hiện đúng
        if (loggedIn != null) {
            model.addAttribute("currentUser", loggedIn); // đưa "currentUser" sang view
        }

        // Trả về template src/main/resources/templates/auth/login.html
        return "auth/login"; // Trả về template auth/login.html
    }
    // ================= 2. XỬ LÝ ĐĂNG NHẬP PHÂN QUYỀN =================
    // ===== ĐĂNG NHẬP & ĐIỀU HƯỚNG THEO VAI TRÒ =====
    // URL: POST /login (form ở auth/login.html; gửi email, password)
    // UserService.authenticate(): tìm user theo email (dbo.users), so mật khẩu với bản mã hóa
    // Điều hướng: Admin -> /admin; Content Manager -> /content (hoặc trang trước khi đăng nhập);
    // Operation Manager -> /operation; Giáo viên -> /teacher; Học viên -> /today (hoặc /onboarding nếu chưa chọn mục tiêu)
    @PostMapping("/login") // ← gọi từ: templates/auth/login.html dòng 85
    public String handleLogin(@RequestParam(value = "email", required = false) String email, // hàm handleLogin: handle đăng nhập (trả String)
                              @RequestParam(value = "password", required = false) String password, // password = tham số query / form (không bắt buộc)
                              HttpSession session, // session = phiên đăng nhập (session)
                              Model model) { // model = dữ liệu đưa sang view
        // Kiểm tra dữ liệu đầu vào rỗng
        if (email == null || password == null || email.trim().isEmpty() || password.trim().isEmpty()) {
            // Thông báo lỗi
            model.addAttribute("errorMessage", "Vui lòng nhập đầy đủ thông tin đăng nhập.");
            // Giữ tab đăng nhập
            model.addAttribute("activeTab", "login");
            // Hiện lại form
            return "auth/login"; // → templates/auth/login.html
        }

        // Gọi UserService.authenticate(): đúng email + mật khẩu thì trả UserDTO, sai thì rỗng
        Optional<UserDTO> authResult = userService.authenticate(email, password); // Gọi service xác thực email & mật khẩu → UserService.authenticate() dòng 218

        // Sai email hoặc sai mật khẩu -> trả về form kèm email đã nhập
        if (!authResult.isPresent()) {
            // Thông báo lỗi
            model.addAttribute("errorMessage", "Tài khoản hoặc mật khẩu không chính xác! Vui lòng kiểm tra lại.");
            // Giữ tab đăng nhập
            model.addAttribute("activeTab", "login");
            // Giữ email đã nhập
            model.addAttribute("inputEmail", email);
            // Hiện lại form
            return "auth/login"; // → templates/auth/login.html
        }

        // Lấy thông tin user đã xác thực
        UserDTO user = authResult.get(); // Lấy thông tin user đã xác thực

        // Kiểm tra nếu tài khoản chưa xác thực OTP
        if ("PENDING_VERIFY".equalsIgnoreCase(user.getStatus())) {
            // Chuyển sang trang nhập OTP (verifyOtpPage)
            return "redirect:/verify-otp?email=" + URLEncoder.encode(user.getEmail(), StandardCharsets.UTF_8); // Chuyển sang trang nhập OTP → AuthController.verifyOtpPage() dòng 286
        }

        // Kiểm tra nếu tài khoản đang bị khóa (tạm thời hoặc vĩnh viễn)
        if ("LOCKED".equalsIgnoreCase(user.getStatus())) {
            // Thông báo bị khóa
            model.addAttribute("errorMessage", "Tài khoản " + user.getEmail() + " đang bị tạm khóa (do sai mật khẩu 5 lần hoặc vi phạm). Vui lòng thử lại sau.");
            // Giữ tab đăng nhập
            model.addAttribute("activeTab", "login");
            // Hiện lại form
            return "auth/login"; // → templates/auth/login.html
        }

        // Lưu thông tin người dùng vào Session (khóa "LOGGED_IN_USER")
        session.setAttribute("LOGGED_IN_USER", user);

        // Phân quyền và điều hướng theo vai trò
        if (user.isAdmin()) {
            // Cổng Quản trị viên (AdminController)
            return "redirect:/admin"; // Cổng Quản trị viên → AdminController.adminDashboard() dòng 58
        } else if (user.isContentManager()) {
            // Cổng Quản lý nội dung (hoặc URL trước khi đăng nhập, hàm redirectContent bên dưới)
            return redirectContent(session); // Cổng Quản lý nội dung (hoặc URL trước khi login) → AuthController.redirectContent() dòng 206
        } else if (user.isOperationManager()) { // ngược lại, nếu user.isOperationManager()
            // Cổng Quản lý vận hành (OperationPortalController)
            return "redirect:/operation"; // Cổng Quản lý vận hành → OperationPortalController.dashboard() dòng 75
        } else if (user.isMentor()) {
            // Khu Giáo viên chấm bài (TeacherPortalController)
            return "redirect:/teacher"; // Cổng Giảng viên chấm bài → TeacherPortalController.dashboard() dòng 64
        } else {
            // Học viên: nếu chưa chọn mục tiêu thì sang Onboarding, ngược lại vào trang học hôm nay
            if (user.getTargetLevel() == null || "TOPIK_0".equals(user.getTargetLevel())) {
                // Màn chọn mục tiêu (OnboardingController)
                return "redirect:/onboarding"; // → OnboardingController.onboarding() dòng 20
            }
            // Trang Hôm nay (LearnerController.today)
            return "redirect:/today"; // → LearnerController.today() dòng 119
        }
    }

    // ================= 3. ĐIỀU HƯỚNG TAB ĐĂNG KÝ =================
    // Hàm phụ: lấy đường dẫn RETURN_AFTER_LOGIN trong session (RoleSecurityInterceptor lưu khi chặn chưa đăng nhập)
    // để đưa Content Manager quay lại đúng trang trước đó; chỉ chấp nhận đường dẫn nội bộ bắt đầu bằng "/content/"
    // [Luồng] Gọi từ: AuthController.handleLogin() dòng 184
    private String redirectContent(HttpSession session) {
        // Đọc đường dẫn đã lưu
        Object back = session.getAttribute("RETURN_AFTER_LOGIN");
        // Xóa khỏi session (chỉ dùng 1 lần)
        session.removeAttribute("RETURN_AFTER_LOGIN");
        // Là chuỗi, bắt đầu bằng /content/, không phải URL ngoài (chống chuyển hướng sang trang lạ)
        if (back instanceof String path && path.startsWith("/content/") && !path.contains("://") && !path.startsWith("//")) {
            // Quay lại trang cũ
            return "redirect:" + path;
        }
        // Mặc định -> cổng Content
        return "redirect:/content";
    }

    // ===== TRANG ĐĂNG KÝ =====
    // URL: GET /register -> dùng chung template auth/login.html, mở sẵn tab đăng ký
    @GetMapping("/register") // ← gọi từ: templates/guest/home.html dòng 36, templates/guest/home.html dòng 223, templates/guest/trial.html dòng 28, templates/guest/trial.html dòng 148
    public String register(Model model) { // hàm register: đăng ký (trả String)
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Đăng ký tài khoản · HOT TOPIK");
        // Mở tab đăng ký
        model.addAttribute("activeTab", "register");
        // Trả về template auth/login.html
        return "auth/login"; // → templates/auth/login.html
    }

    // ================= 4. XỬ LÝ ĐĂNG KÝ & GỬI MÃ OTP =================
    // ===== ĐĂNG KÝ TÀI KHOẢN & GỬI OTP EMAIL =====
    // URL: POST /register (tab Đăng ký ở auth/login.html; gửi displayName, email, password, confirmPassword)
    // UserService.registerStudent(): mã hóa mật khẩu, tạo user PENDING_VERIFY vai trò học viên,
    // sinh OTP 6 số (hạn 5 phút, bảng dbo.auth_tokens) và gửi email qua EmailService
    // Thành công -> màn hình nhập OTP (auth/verify-otp.html)
    @PostMapping("/register") // ← gọi từ: templates/auth/login.html dòng 107
    public String handleRegister(@RequestParam(value = "displayName", required = false) String displayName, // hàm handleRegister: handle đăng ký (trả String)
                                 @RequestParam(value = "email", required = false) String email, // email = tham số query / form
                                 @RequestParam(value = "password", required = false) String password, // password = tham số query / form
                                 @RequestParam(value = "confirmPassword", required = false) String confirmPassword, // confirmPassword = tham số query / form
                                 RedirectAttributes redirectAttributes) { // redirectAttributes = thông báo flash qua redirect
        // Kiểm tra các trường bắt buộc
        if (displayName == null || email == null || password == null || confirmPassword == null) {
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Vui lòng điền đầy đủ các trường thông tin!");
            // Về tab đăng ký
            return "redirect:/login?tab=register"; // → AuthController.login() dòng 75
        }

        // Mật khẩu tối thiểu 6 ký tự
        if (password.length() < 6) {
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Mật khẩu phải có tối thiểu 6 ký tự!");
            // Về tab đăng ký
            return "redirect:/login?tab=register"; // → AuthController.login() dòng 75
        }

        // Kiểm tra mật khẩu xác nhận phải trùng khớp
        if (!password.equals(confirmPassword)) {
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Mật khẩu xác nhận không khớp! Vui lòng nhập lại.");
            // Về tab đăng ký
            return "redirect:/login?tab=register"; // → AuthController.login() dòng 75
        }

        // Gọi UserService.registerStudent(): lưu user PENDING_VERIFY và gửi OTP; false nếu email đã kích hoạt
        boolean registered = userService.registerStudent(displayName, email, password); // Lưu user PENDING_VERIFY và gửi OTP → UserService.registerStudent() dòng 284
        // Email đã được dùng
        if (!registered) {
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Email " + email + " đã được đăng ký và kích hoạt trước đó!");
            // Về tab đăng nhập
            return "redirect:/login?tab=login"; // → AuthController.login() dòng 75
        }

        // Chuyển hướng sang màn hình nhập mã OTP 6 số (email viết thường, mã hóa URL)
        return "redirect:/verify-otp?email=" + URLEncoder.encode(email.trim().toLowerCase(), StandardCharsets.UTF_8); // → AuthController.verifyOtpPage() dòng 286
    }

    // ================= 5. MÀN HÌNH & XỬ LÝ XÁC THỰC OTP ĐĂNG KÝ =================
    // ===== TRANG NHẬP OTP KÍCH HOẠT =====
    // URL: GET /verify-otp?email=...
    @GetMapping("/verify-otp")
    public String verifyOtpPage(@RequestParam("email") String email, Model model) { // hàm verifyOtpPage: verify Otp trang (trả String)
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Nhập mã OTP kích hoạt tài khoản · HOT TOPIK");
        // Email để gửi kèm form xác thực
        model.addAttribute("email", email);
        // Trả về template src/main/resources/templates/auth/verify-otp.html
        return "auth/verify-otp"; // → templates/auth/verify-otp.html
    }

    // ===== XÁC THỰC OTP & KÍCH HOẠT TÀI KHOẢN =====
    // URL: POST /verify-otp (form 6 ô số ở auth/verify-otp.html; gửi email, otpCode)
    // UserService.verifyRegistrationOtp(): OTP đúng, chưa dùng, chưa hết hạn -> user ACTIVE, token đánh dấu đã dùng
    // Thành công -> tự đăng nhập và sang /onboarding
    @PostMapping("/verify-otp") // ← gọi từ: templates/auth/verify-otp.html dòng 73
    public String handleVerifyOtp(@RequestParam("email") String email, // hàm handleVerifyOtp: handle Verify Otp (trả String)
                                  @RequestParam("otpCode") String otpCode, // otpCode = tham số query / form
                                  HttpSession session, // session = phiên đăng nhập (session)
                                  Model model) { // model = dữ liệu đưa sang view
        // Gọi UserService.verifyRegistrationOtp(): kiểm tra mã OTP
        Optional<UserDTO> userOpt = userService.verifyRegistrationOtp(email, otpCode); // Kiểm tra mã OTP trong DB/RAM → UserService.verifyRegistrationOtp() dòng 456

        // OTP hợp lệ
        if (userOpt.isPresent()) {
            // Lấy user vừa được kích hoạt (ACTIVE)
            UserDTO activeUser = userOpt.get(); // Lấy user vừa được kích hoạt (ACTIVE)
            // Đăng nhập tự động vào session
            session.setAttribute("LOGGED_IN_USER", activeUser); // Đăng nhập tự động vào session
            // Kích hoạt thành công -> chuyển ngay sang Onboarding để học viên chọn mục tiêu
            return "redirect:/onboarding"; // → OnboardingController.onboarding() dòng 20
        } else { // trường hợp còn lại
            // Sai hoặc hết hạn OTP -> giữ lại trang nhập OTP và báo lỗi
            model.addAttribute("errorMessage", "Mã OTP không chính xác hoặc đã hết hạn (quá 5 phút). Vui lòng thử lại!");
            // Email
            model.addAttribute("email", email);
            // Tiêu đề tab
            model.addAttribute("pageTitle", "Nhập mã OTP kích hoạt tài khoản · HOT TOPIK");
            // Hiện lại trang nhập OTP
            return "auth/verify-otp"; // → templates/auth/verify-otp.html
        }
    }

    // ===== GỬI LẠI OTP KÍCH HOẠT =====
    // URL: GET /resend-verify-otp?email=... (link "Gửi lại mã" ở auth/verify-otp.html)
    @GetMapping("/resend-verify-otp") // ← gọi từ: templates/auth/verify-otp.html dòng 90
    public String resendVerifyOtp(@RequestParam("email") String email, RedirectAttributes redirectAttributes) { // hàm resendVerifyOtp: resend Verify Otp (trả String)
        // Gọi UserService.resendRegistrationOtp(): sinh OTP mới và gửi email
        userService.resendRegistrationOtp(email); // → UserService.resendRegistrationOtp() dòng 519
        // Thông báo đã gửi
        redirectAttributes.addFlashAttribute("successMessage", "Đã gửi lại mã OTP mới đến email của bạn. Vui lòng kiểm tra hộp thư!");
        // Quay lại trang nhập OTP
        return "redirect:/verify-otp?email=" + URLEncoder.encode(email, StandardCharsets.UTF_8); // → AuthController.verifyOtpPage() dòng 286
    }

    // ================= 6. LUỒNG QUÊN MẬT KHẨU BẰNG MÃ OTP =================
    // ===== YÊU CẦU QUÊN MẬT KHẨU =====
    // URL: POST /forgot-password (form "Quên mật khẩu" ở auth/login.html; gửi email)
    // Gửi OTP khôi phục tới email rồi chuyển sang trang đặt lại mật khẩu
    @PostMapping("/forgot-password") // ← gọi từ: templates/auth/login.html dòng 172
    public String handleForgotPassword(@RequestParam("email") String email, RedirectAttributes redirectAttributes) { // hàm handleForgotPassword: handle Forgot mật khẩu (trả String)
        // Không nhập email
        if (email == null || email.trim().isEmpty()) {
            // Thông báo lỗi
            redirectAttributes.addFlashAttribute("errorMessage", "Vui lòng nhập địa chỉ email của bạn!");
            // Về tab đăng nhập
            return "redirect:/login?tab=login"; // → AuthController.login() dòng 75
        }

        // Gọi UserService.sendPasswordResetOtp(): sinh OTP khôi phục và gửi email
        userService.sendPasswordResetOtp(email.trim()); // → UserService.sendPasswordResetOtp() dòng 556
        // Chuyển hướng sang trang nhập OTP và mật khẩu mới
        return "redirect:/reset-password-otp?email=" + URLEncoder.encode(email.trim().toLowerCase(), StandardCharsets.UTF_8); // → AuthController.resetPasswordOtpPage() dòng 362
    }

    // ===== TRANG ĐẶT LẠI MẬT KHẨU BẰNG OTP =====
    // URL: GET /reset-password-otp?email=...
    @GetMapping("/reset-password-otp")
    public String resetPasswordOtpPage(@RequestParam("email") String email, Model model) { // hàm resetPasswordOtpPage: đặt lại mật khẩu Otp trang (trả String)
        // Tiêu đề tab
        model.addAttribute("pageTitle", "Đặt lại mật khẩu bằng mã OTP · HOT TOPIK");
        // Email
        model.addAttribute("email", email);
        // Trả về template src/main/resources/templates/auth/reset-password-otp.html
        return "auth/reset-password-otp"; // → templates/auth/reset-password-otp.html
    }

    // ===== ĐẶT LẠI MẬT KHẨU =====
    // URL: POST /reset-password-otp (gửi email, otpCode, newPassword, confirmPassword)
    // Kiểm tra mật khẩu mới rồi xác thực OTP và cập nhật mật khẩu
    @PostMapping("/reset-password-otp") // ← gọi từ: templates/auth/reset-password-otp.html dòng 76
    public String handleResetPasswordOtp(@RequestParam("email") String email, // hàm handleResetPasswordOtp: handle đặt lại mật khẩu Otp (trả String)
                                         @RequestParam("otpCode") String otpCode, // otpCode = tham số query / form
                                         @RequestParam("newPassword") String newPassword, // newPassword = tham số query / form
                                         @RequestParam("confirmPassword") String confirmPassword, // confirmPassword = tham số query / form
                                         Model model, // model = dữ liệu đưa sang view
                                         RedirectAttributes redirectAttributes) { // redirectAttributes = thông báo flash qua redirect
        // Kiểm tra độ dài mật khẩu mới
        if (newPassword == null || newPassword.length() < 6) {
            // Thông báo lỗi
            model.addAttribute("errorMessage", "Mật khẩu mới phải có tối thiểu 6 ký tự!");
            // Email
            model.addAttribute("email", email);
            // Hiện lại form
            return "auth/reset-password-otp"; // → templates/auth/reset-password-otp.html
        }

        // Kiểm tra xác nhận mật khẩu mới
        if (!newPassword.equals(confirmPassword)) {
            // Thông báo lỗi
            model.addAttribute("errorMessage", "Mật khẩu xác nhận không khớp!");
            // Email
            model.addAttribute("email", email);
            // Hiện lại form
            return "auth/reset-password-otp"; // → templates/auth/reset-password-otp.html
        }

        // Gọi UserService.resetPasswordWithOtp(): xác thực OTP và cập nhật mật khẩu mới (đã mã hóa)
        boolean success = userService.resetPasswordWithOtp(email, otpCode, newPassword); // Xác thực OTP và cập nhật mật khẩu mới → UserService.resetPasswordWithOtp() dòng 603
        // Thành công
        if (success) {
            // Báo thành công ở trang login (tham số resetSuccess)
            redirectAttributes.addFlashAttribute("resetSuccess", "1"); // Báo thành công ở trang login
            // Về tab đăng nhập
            return "redirect:/login?tab=login"; // → AuthController.login() dòng 75
        } else { // trường hợp còn lại
            // OTP sai/hết hạn
            model.addAttribute("errorMessage", "Mã OTP không đúng hoặc đã hết hạn (quá 5 phút). Vui lòng thử lại!");
            // Email
            model.addAttribute("email", email);
            // Hiện lại form
            return "auth/reset-password-otp"; // → templates/auth/reset-password-otp.html
        }
    }

    // ===== GỬI LẠI OTP KHÔI PHỤC MẬT KHẨU =====
    // URL: GET /resend-reset-otp?email=...
    @GetMapping("/resend-reset-otp") // ← gọi từ: templates/auth/reset-password-otp.html dòng 93
    public String resendResetOtp(@RequestParam("email") String email, RedirectAttributes redirectAttributes) { // hàm resendResetOtp: resend đặt lại Otp (trả String)
        // Gọi UserService.sendPasswordResetOtp(): sinh OTP mới và gửi email
        userService.sendPasswordResetOtp(email); // → UserService.sendPasswordResetOtp() dòng 556
        // Thông báo đã gửi
        redirectAttributes.addFlashAttribute("successMessage", "Đã gửi lại mã OTP khôi phục mật khẩu đến email của bạn!");
        // Quay lại trang đặt lại mật khẩu
        return "redirect:/reset-password-otp?email=" + URLEncoder.encode(email, StandardCharsets.UTF_8); // → AuthController.resetPasswordOtpPage() dòng 362
    }

    // ================= 7. HỖ TRỢ LINK XÁC THỰC EMAIL CŨ =================
    // ===== KÍCH HOẠT BẰNG LINK TOKEN (CÁCH CŨ) =====
    // URL: GET /verify-email?token=... (link trong email kiểu cũ)
    @GetMapping("/verify-email")
    public String verifyEmail(@RequestParam(value = "token", required = false) String token, // hàm verifyEmail: verify email (trả String)
                              RedirectAttributes redirectAttributes) { // redirectAttributes = thông báo flash qua redirect
        // Thiếu token -> báo lỗi xác thực
        if (token == null || token.trim().isEmpty()) {
            return "redirect:/login?verifyError=1"; // chuyển hướng về /login?verifyError=1 → AuthController.login() dòng 75
        }
        // Gọi UserService.verifyEmailByToken(): kích hoạt tài khoản nếu token hợp lệ
        boolean success = userService.verifyEmailByToken(token); // → UserService.verifyEmailByToken() dòng 672
        // Thành công -> verified=1; thất bại -> verifyError=1 (login() hiện thông báo tương ứng)
        return success ? "redirect:/login?verified=1" : "redirect:/login?verifyError=1";
    }

    // ================= 8. ĐĂNG XUẤT =================
    // ===== ĐĂNG XUẤT =====
    // URL: GET /logout (menu tài khoản)
    @GetMapping("/logout") // ← gọi từ: templates/admin/dashboard.html dòng 86, templates/admin/profile.html dòng 66, templates/admin/profile.html dòng 96, templates/admin/vocabulary.html dòng 196 … (+14)
    public String logout(HttpSession session) { // hàm logout: đăng xuất (trả String)
        // Xóa người dùng khỏi session
        session.removeAttribute("LOGGED_IN_USER");
        // Hủy toàn bộ phiên
        session.invalidate();
        // Về trang đăng nhập kèm thông báo đã đăng xuất
        return "redirect:/login?logout=1"; // → AuthController.login() dòng 75
    }

    // ================= 9. ĐĂNG NHẬP BẰNG GOOGLE (OAuth2 Sign-In) =================

    // ===== API: LẤY GOOGLE CLIENT ID =====
    // URL: GET /auth/google-client-id (JS ở auth/login.html gọi để khởi tạo nút "Đăng nhập với Google")
    @GetMapping("/auth/google-client-id") // ← gọi từ: templates/auth/login.html dòng 241
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, String>> getGoogleClientId() { // hàm getGoogleClientId: lấy Google Client id (trả ResponseEntity<Map<String, St…)
        // Chưa cấu hình -> configured = false (JS ẩn nút Google)
        if (googleClientId == null || googleClientId.isEmpty()) {
            return ResponseEntity.ok(Map.of("clientId", "", "configured", "false")); // HTTP 200 kèm dữ liệu
        }
        // Có cấu hình -> trả Client ID
        return ResponseEntity.ok(Map.of("clientId", googleClientId, "configured", "true"));
    }

    // ===== ĐĂNG NHẬP BẰNG GOOGLE =====
    // URL: POST /auth/google (JS Google Sign-In gửi body JSON {credential: <ID token>})
    // Server gọi Google tokeninfo để xác thực token, kiểm tra aud khớp Client ID, tìm/tạo user, lưu session
    // Trả JSON {redirect: URL theo vai trò, success}
    @PostMapping("/auth/google") // ← gọi từ: templates/auth/login.html dòng 328
    // Trả JSON
    @ResponseBody
    public ResponseEntity<Map<String, String>> handleGoogleSignIn( // hàm handleGoogleSignIn: handle Google Sign In (trả ResponseEntity<Map<String, St…)
            @RequestBody Map<String, String> payload, // payload = JSON gửi lên trong body
            HttpSession session) { // session = phiên đăng nhập (session)

        // Lấy ID token Google từ request JSON
        String credential = payload.get("credential"); // Lấy ID token Google từ request JSON
        // Thiếu token -> HTTP 400
        if (credential == null || credential.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Thiếu credential token từ Google.")); // trả HTTP 400
        }

        try { // bắt lỗi cho khối lệnh bên dưới
            // Xác thực ID token qua Google OAuth2 tokeninfo API
            // Tạo HTTP client
            HttpClient client = HttpClient.newHttpClient();
            // Request GET tới tokeninfo kèm id_token
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://oauth2.googleapis.com/tokeninfo?id_token=" + credential)) // gọi tiếp uri()
                    .GET() // gọi tiếp GET()
                    .build(); // tạo đối tượng

            // Gửi HTTP GET tới Google, nhận chuỗi JSON
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString()); // Gửi HTTP GET tới Google

            // Google trả lỗi -> token không hợp lệ/hết hạn
            if (response.statusCode() != 200) {
                // Ghi log cảnh báo
                log.warn("Google token verification failed: HTTP {}", response.statusCode());
                // HTTP 400
                return ResponseEntity.badRequest().body(Map.of("error", "Token Google không hợp lệ hoặc đã hết hạn."));
            }

            // Chuỗi JSON Google trả về
            String body = response.body(); // Chuỗi JSON Google trả về

            // Đọc JSON thủ công bằng hàm extractJsonValue (tránh thêm thư viện)
            // Email tài khoản Google
            String email = extractJsonValue(body, "email"); // Email tài khoản Google → AuthController.extractJsonValue() dòng 597
            // Tên hiển thị
            String name = extractJsonValue(body, "name"); // Tên hiển thị → AuthController.extractJsonValue() dòng 597
            // Ảnh đại diện
            String picture = extractJsonValue(body, "picture"); // Ảnh đại diện → AuthController.extractJsonValue() dòng 597
            // Trạng thái xác thực email (đọc nhưng chưa dùng)
            String emailVerified = extractJsonValue(body, "email_verified"); // Trạng thái xác thực email → AuthController.extractJsonValue() dòng 597
            // Client ID mà token được cấp cho
            String aud = extractJsonValue(body, "aud"); // Client ID nhận token → AuthController.extractJsonValue() dòng 597

            // Không có email -> HTTP 400
            if (email == null || email.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Không lấy được email từ tài khoản Google.")); // trả HTTP 400
            }

            // Kiểm tra audience khớp với client ID đã cấu hình (chống dùng token của ứng dụng khác)
            if (googleClientId != null && !googleClientId.isEmpty() && !googleClientId.equals(aud)) {
                // Ghi log cảnh báo
                log.warn("Google token audience mismatch: expected={}, got={}", googleClientId, aud);
                // HTTP 400
                return ResponseEntity.badRequest().body(Map.of("error", "Token Google không khớp với ứng dụng."));
            }

            // Gọi UserService.findOrCreateGoogleUser(): tìm user theo email, chưa có thì tạo học viên mới
            UserDTO user = userService.findOrCreateGoogleUser(email, name, picture); // → UserService.findOrCreateGoogleUser() dòng 1210
            // Không tạo/tìm được -> HTTP 400
            if (user == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "Không thể tạo hoặc tìm tài khoản.")); // trả HTTP 400
            }

            // Chặn đăng nhập nếu tài khoản đang bị khóa
            if ("LOCKED".equalsIgnoreCase(user.getStatus())) {
                return ResponseEntity.badRequest().body(Map.of("error", "Tài khoản " + email + " đang bị tạm khóa.")); // trả HTTP 400
            }

            // Lưu vào session
            session.setAttribute("LOGGED_IN_USER", user);
            // Ghi log đăng nhập thành công
            log.info(">>> [HOT TOPIK] Đăng nhập Google thành công: {} ({})", user.getDisplayName(), email);

            // Xác định URL chuyển hướng theo vai trò (giống handleLogin)
            String redirectUrl;
            // Admin
            if (user.isAdmin()) {
                redirectUrl = "/admin"; // cập nhật redirectUrl
            // Content Manager
            } else if (user.isContentManager()) {
                redirectUrl = "/content"; // cập nhật redirectUrl
            // Operation Manager
            } else if (user.isOperationManager()) {
                redirectUrl = "/operation"; // cập nhật redirectUrl
            // Giáo viên
            } else if (user.isMentor()) {
                redirectUrl = "/teacher"; // cập nhật redirectUrl
            } else { // trường hợp còn lại
                // Học viên - kiểm tra nếu chưa chọn mục tiêu
                if (user.getTargetLevel() == null || "TOPIK_0".equals(user.getTargetLevel())) {
                    redirectUrl = "/onboarding"; // cập nhật redirectUrl
                } else { // trường hợp còn lại
                    redirectUrl = "/today"; // cập nhật redirectUrl
                }
            }

            // Trả URL điều hướng cho JS frontend
            return ResponseEntity.ok(Map.of("redirect", redirectUrl, "success", "true")); // Trả URL điều hướng cho JS frontend

        } catch (Exception ex) {
            // Lỗi mạng/khác -> ghi log lỗi
            log.error("Lỗi xử lý Google Sign-In: {}", ex.getMessage(), ex);
            // HTTP 500
            return ResponseEntity.internalServerError().body(Map.of("error", "Lỗi hệ thống khi xử lý đăng nhập Google."));
        }
    }

    // Hàm phụ: lấy giá trị của khóa key trong chuỗi JSON phẳng đơn giản (tránh thêm thư viện Jackson/Gson)
    // Hỗ trợ giá trị chuỗi "..." và giá trị không phải chuỗi (true/false/số); không có khóa -> null
    // [Luồng] Gọi từ: AuthController.handleGoogleSignIn() dòng 520, 522, 524 …
    private String extractJsonValue(String json, String key) {
        // Chuỗi cần tìm, vd "email"
        String searchKey = "\"" + key + "\"";
        // Vị trí khóa
        int keyIdx = json.indexOf(searchKey);
        // Không có khóa -> null
        if (keyIdx == -1) return null;

        // Vị trí dấu ":" sau khóa
        int colonIdx = json.indexOf(":", keyIdx + searchKey.length());
        // Không có -> null
        if (colonIdx == -1) return null;

        // Tìm giá trị sau dấu :
        int start = colonIdx + 1;
        // Bỏ qua khoảng trắng và tab
        while (start < json.length() && (json.charAt(start) == ' ' || json.charAt(start) == '\t')) {
            start++; // cập nhật start
        }

        // Hết chuỗi -> null
        if (start >= json.length()) return null;

        // Giá trị bắt đầu bằng dấu nháy kép
        if (json.charAt(start) == '"') {
            // Giá trị chuỗi: tìm dấu nháy đóng
            int end = json.indexOf('"', start + 1);
            // Không có dấu đóng -> null
            if (end == -1) return null;
            // Phần giữa 2 dấu nháy
            return json.substring(start + 1, end);
        } else { // trường hợp còn lại
            // Giá trị không phải chuỗi (boolean, number): đọc tới dấu "," hoặc "}"
            int end = start;
            // Tiến tới khi gặp , hoặc }
            while (end < json.length() && json.charAt(end) != ',' && json.charAt(end) != '}') {
                end++; // cập nhật end
            }
            // Cắt và bỏ khoảng trắng
            return json.substring(start, end).trim();
        }
    }
}
