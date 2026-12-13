// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Email dạng MIME (HTML)
import jakarta.mail.internet.MimeMessage;
// Ghi log
import org.slf4j.Logger;
// Tạo logger
import org.slf4j.LoggerFactory;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Đọc giá trị từ application.properties
import org.springframework.beans.factory.annotation.Value;
// Gửi email qua SMTP
import org.springframework.mail.javamail.JavaMailSender;
// Hỗ trợ dựng email MIME
import org.springframework.mail.javamail.MimeMessageHelper;
// Chạy hàm ở luồng nền
import org.springframework.scheduling.annotation.Async;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;

// Bảng mã UTF-8
import java.nio.charset.StandardCharsets;

// Service gửi email OTP (đăng ký, quên mật khẩu). Được UserService/AuthController gọi.
// Luôn in OTP ra console để kiểm thử; nếu đã cấu hình SMTP thì gửi email HTML thật.
@Service
public class EmailService { // khai báo class EmailService

    // Logger
    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    // Bộ gửi mail (null nếu chưa cấu hình SMTP)
    private final JavaMailSender mailSender;

    // Địa chỉ gửi: spring.mail.username, mặc định noreply@hottopik.vn
    @Value("${spring.mail.username:noreply@hottopik.vn}")
    private String fromEmail; // email từ

    // Constructor: mailSender có thể không có (required = false)
    // [Luồng] Constructor: Spring tự tạo bean EmailService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired(required = false)
    public EmailService(JavaMailSender mailSender) { // constructor EmailService
        this.mailSender = mailSender; // gán mailSender do Spring truyền vào
    }

    // ===== GỬI OTP ĐĂNG KÝ =====
    // Gửi Email OTP Đăng ký tài khoản (Chạy Async không làm đơ giao diện người dùng)
    // [Luồng] Gọi từ: UserService.registerStudent() dòng 378, UserService.resendRegistrationOtp() dòng 549
    @Async
    public void sendRegistrationOtp(String toEmail, String displayName, String otpCode) { // hàm sendRegistrationOtp: gửi Registration Otp
        // Tiêu đề email kèm mã OTP
        String subject = "[HOT TOPIK] Mã OTP kích hoạt tài khoản học tập: " + otpCode;
        // Nội dung HTML (buildOtpHtml bên dưới)
        String htmlContent = buildOtpHtml( // → EmailService.buildOtpHtml() dòng 123
                displayName, // tiếp câu lệnh của dòng trên
                "Chào mừng bạn đến với HOT TOPIK & Bé Ssak!", // tiếp chuỗi của dòng trên
                "Cảm ơn bạn đã đăng ký tài khoản học tiếng Hàn. Vui lòng sử dụng mã OTP 6 số dưới đây để kích hoạt tài khoản của bạn:", // tiếp chuỗi của dòng trên
                otpCode, // tiếp câu lệnh của dòng trên
                "Mã OTP này có hiệu lực trong vòng <strong>5 phút</strong>. Vui lòng không chia sẻ mã cho bất kỳ ai để bảo vệ tài khoản." // tiếp chuỗi của dòng trên
        );

        // Gửi (sendHtmlEmail bên dưới)
        sendHtmlEmail(toEmail, subject, htmlContent, otpCode, "ĐĂNG KÝ"); // → EmailService.sendHtmlEmail() dòng 89
    }

    // ===== GỬI OTP QUÊN MẬT KHẨU =====
    // [Luồng] Gọi từ: UserService.sendPasswordResetOtp() dòng 597
    @Async
    public void sendForgotPasswordOtp(String toEmail, String displayName, String otpCode) { // hàm sendForgotPasswordOtp: gửi Forgot mật khẩu Otp
        // Tiêu đề
        String subject = "[HOT TOPIK] Mã OTP đặt lại mật khẩu của bạn: " + otpCode;
        // Nội dung HTML (không có tên -> "Bạn")
        String htmlContent = buildOtpHtml( // → EmailService.buildOtpHtml() dòng 123
                displayName != null ? displayName : "Bạn", // tiếp câu lệnh của dòng trên
                "Yêu cầu đặt lại mật khẩu tài khoản", // tiếp chuỗi của dòng trên
                "Chúng tôi nhận được yêu cầu khôi phục mật khẩu cho tài khoản HOT TOPIK của bạn. Sử dụng mã OTP dưới đây để hoàn tất:", // tiếp chuỗi của dòng trên
                otpCode, // tiếp câu lệnh của dòng trên
                "Mã OTP này có hiệu lực trong vòng <strong>5 phút</strong>. Nếu bạn không yêu cầu hành động này, vui lòng bỏ qua email hoặc đổi mật khẩu ngay." // tiếp chuỗi của dòng trên
        );

        // Gửi
        sendHtmlEmail(toEmail, subject, htmlContent, otpCode, "QUÊN MẬT KHẨU"); // → EmailService.sendHtmlEmail() dòng 89
    }

    // Hàm phụ: in mã OTP ra log console để kiểm thử nhanh và gửi email HTML qua JavaMailSender.
    // [Luồng] Gọi từ: EmailService.sendRegistrationOtp() dòng 65, EmailService.sendForgotPasswordOtp() dòng 84
    private void sendHtmlEmail(String toEmail, String subject, String htmlContent, String otpCode, String purpose) {
        // Luôn in mã OTP to rõ ràng ra Terminal để dev/test tức thì
        log.info("========================================================================");
        log.info("📧 >>> [MÃ OTP {} CHO EMAIL: {}]: {}", purpose, toEmail, otpCode); // ghi log
        log.info("========================================================================"); // ghi log

        // Chưa cấu hình SMTP -> chỉ in OTP
        if (mailSender == null) {
            log.warn("JavaMailSender chưa được cấu hình. Chỉ in OTP ra console để kiểm thử."); // ghi log
            return; // Thoát sớm nếu chưa cấu hình SMTP
        }

        try { // bắt lỗi cho khối lệnh bên dưới
            MimeMessage message = mailSender.createMimeMessage(); // Tạo đối tượng MIME message
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name()); // Bật multipart và UTF-8

            helper.setFrom(fromEmail, "HOT TOPIK · Bé Ssak"); // Gán địa chỉ và tên người gửi
            helper.setTo(toEmail); // Gán người nhận
            helper.setSubject(subject); // Gán tiêu đề email
            helper.setText(htmlContent, true); // Gán nội dung dạng HTML

            mailSender.send(message); // Gửi email qua máy chủ SMTP
            log.info("✅ Gửi email thật thành công tới: {}", toEmail); // ghi log

        } catch (Exception ex) { // nếu gặp lỗi Exception
            // Gửi lỗi -> chỉ cảnh báo, vẫn dùng được OTP đã in
            log.warn("⚠️ Không thể gửi email thật tới {} qua SMTP (Lỗi: {}). Bạn vẫn có thể dùng mã OTP [{}] đã in ở trên để xác thực!",
                    toEmail, ex.getMessage(), otpCode); // gọi ex.getMessage()
        }
    }

    // Hàm phụ: tạo mẫu Email HTML theo thương hiệu Bé Ssak (Mầm cây):
    // tiêu đề, lời chào theo tên, đoạn giới thiệu, ô mã OTP, ghi chú, chân trang
    // [Luồng] Gọi từ: EmailService.sendRegistrationOtp() dòng 56, EmailService.sendForgotPasswordOtp() dòng 75
    private String buildOtpHtml(String recipientName, String title, String intro, String otpCode, String note) {
        return "<!DOCTYPE html>" + // trả "<!DOCTYPE html>" +
                "<html>" + // tiếp chuỗi của dòng trên
                "<head><meta charset='UTF-8'></head>" + // tiếp chuỗi của dòng trên
                "<body style='margin:0; padding:0; background-color:#F8F6EF; font-family:\"Segoe UI\", Arial, sans-serif; color:#24363D;'>" + // tiếp chuỗi của dòng trên
                "  <div style='max-width:560px; margin:30px auto; background:#FFFFFF; border-radius:20px; overflow:hidden; box-shadow:0 6px 24px rgba(0,0,0,0.06); border:1px solid #E8E4DA;'>" + // tiếp chuỗi của dòng trên
                "    <div style='background:#2E7D67; padding:32px 28px; text-align:center; color:#FFFFFF;'>" + // tiếp chuỗi của dòng trên
                "      <h1 style='margin:0; font-size:26px; font-weight:800; letter-spacing:1px;'>🌿 HOT TOPIK</h1>" + // tiếp chuỗi của dòng trên
                "      <p style='margin:6px 0 0 0; font-size:14px; opacity:0.9;'>Luyện thi TOPIK thông minh cùng Bé Ssak</p>" + // tiếp chuỗi của dòng trên
                "    </div>" + // tiếp chuỗi của dòng trên
                "    <div style='padding:36px 32px;'>" + // tiếp chuỗi của dòng trên
                "      <h2 style='margin:0 0 16px 0; font-size:20px; color:#1F6B56;'>" + title + "</h2>" + // tiếp chuỗi của dòng trên
                "      <p style='font-size:15px; line-height:1.6; margin:0 0 20px 0;'>Xin chào <strong>" + recipientName + "</strong>,</p>" + // tiếp chuỗi của dòng trên
                "      <p style='font-size:15px; line-height:1.6; margin:0 0 24px 0;'>" + intro + "</p>" + // tiếp chuỗi của dòng trên
                "      <div style='text-align:center; margin:28px 0;'>" + // tiếp chuỗi của dòng trên
                "        <div style='display:inline-block; padding:16px 36px; background:#E3F2EA; border:2px dashed #2E7D67; border-radius:16px; font-size:36px; font-weight:800; letter-spacing:8px; color:#1F6B56; font-family:monospace;'>" + // tiếp chuỗi của dòng trên
                otpCode + // tiếp câu lệnh của dòng trên
                "        </div>" + // tiếp chuỗi của dòng trên
                "      </div>" + // tiếp chuỗi của dòng trên
                "      <p style='font-size:13.5px; line-height:1.6; color:#5A6E72; background:#FBF0D3; border-left:4px solid #F4C45A; padding:12px 16px; border-radius:8px; margin:24px 0 0 0;'>" + // tiếp chuỗi của dòng trên
                note + // tiếp câu lệnh của dòng trên
                "      </p>" + // tiếp chuỗi của dòng trên
                "    </div>" + // tiếp chuỗi của dòng trên
                "    <div style='background:#F8F6EF; padding:20px 32px; text-align:center; font-size:12.5px; color:#8C9B9E; border-top:1px solid #E8E4DA;'>" + // tiếp chuỗi của dòng trên
                "      <p style='margin:0;'>© 2026 HOT TOPIK (SEP490_G25) · Mầm cây Ssak không áp lực</p>" + // tiếp chuỗi của dòng trên
                "      <p style='margin:4px 0 0 0;'>Email này được gửi tự động. Vui lòng không trả lời email này.</p>" + // tiếp chuỗi của dòng trên
                "    </div>" + // tiếp chuỗi của dòng trên
                "  </div>" + // tiếp chuỗi của dòng trên
                "</body>" + // tiếp chuỗi của dòng trên
                "</html>"; // tiếp chuỗi của dòng trên
    }
}
