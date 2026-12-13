// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;

// Bảng mã UTF-8
import java.nio.charset.StandardCharsets;
// Bộ băm (SHA-256)
import java.security.MessageDigest;
// Lỗi khi không có thuật toán băm
import java.security.NoSuchAlgorithmException;
// Sinh UUID ngẫu nhiên
import java.util.UUID;

// Service token xác thực: sinh token thô gửi qua email (xác minh email, quên mật khẩu) và băm token để lưu DB.
// Được AuthController / UserService gọi khi tạo và kiểm tra link trong email
@Service
public class AuthTokenService { // khai báo class AuthTokenService

    // ===== SINH TOKEN THÔ =====
    // Sinh chuỗi token ngẫu nhiên an toàn (64 ký tự hex) gửi cho người dùng qua URL
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public String generateRawToken() {
        // Ghép 2 UUID ngẫu nhiên và bỏ dấu gạch ngang để tạo chuỗi 64 ký tự hex
        return (UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "")).toLowerCase();
    }

    // ===== BĂM TOKEN =====
    // Băm token bằng thuật toán SHA-256 trước khi lưu vào dbo.auth_tokens.token_hash
    // (DB chỉ giữ bản băm; khi người dùng bấm link, token trên URL được băm lại để so khớp)
    // [Luồng] Gọi từ: UserService.registerStudent() dòng 341, UserService.verifyRegistrationOtp() dòng 465, UserService.resendRegistrationOtp() dòng 536, UserService.sendPasswordResetOtp() dòng 574, UserService.resetPasswordWithOtp() dòng 613, UserService.verifyEmailByToken() dòng 676
    public String hashToken(String rawToken) {
        if (rawToken == null) return null; // Trả về null nếu token đầu vào rỗng
        try { // bắt lỗi cho khối lệnh bên dưới
            MessageDigest digest = MessageDigest.getInstance("SHA-256"); // Khởi tạo bộ băm SHA-256
            byte[] encodedhash = digest.digest(rawToken.trim().getBytes(StandardCharsets.UTF_8)); // Băm chuỗi UTF-8 thành mảng byte
            // Chuỗi hex kết quả
            StringBuilder hexString = new StringBuilder();
            for (byte b : encodedhash) { // duyệt từng b trong encodedhash
                String hex = Integer.toHexString(0xff & b); // Chuyển từng byte sang chuỗi hex
                if (hex.length() == 1) hexString.append('0'); // Đệm số 0 ở đầu nếu chuỗi hex chỉ có 1 ký tự
                // Nối vào kết quả
                hexString.append(hex);
            }
            return hexString.toString(); // Trả về chuỗi hash 64 ký tự hex
        } catch (NoSuchAlgorithmException e) { // nếu gặp lỗi NoSuchAlgorithmException
            // JVM không có SHA-256 (không xảy ra trong thực tế)
            throw new RuntimeException("Lỗi tính toán băm SHA-256", e);
        }
    }
}
