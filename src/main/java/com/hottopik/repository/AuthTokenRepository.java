package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.AuthToken; // entity AuthToken
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.util.Optional; // kiểu Optional

@Repository // Spring bean repository
// ===== AuthTokenRepository: TRUY VẤN BẢNG auth_tokens (TOKEN XÁC THỰC EMAIL / ĐẶT LẠI MẬT KHẨU) =====
// Dùng ở UserService
public interface AuthTokenRepository extends JpaRepository<AuthToken, Long> { // kế thừa JpaRepository<AuthToken, Long>: có sẵn save, findById, findAll, delete...
    // [Luồng] Gọi từ: UserService.verifyRegistrationOtp() dòng 466, UserService.resetPasswordWithOtp() dòng 614, UserService.verifyEmailByToken() dòng 678
    Optional<AuthToken> findByTokenHash(String tokenHash); // tìm token theo hash (link trong email chứa token gốc, DB chỉ lưu hash)
    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    Optional<AuthToken> findFirstByUserIdAndTypeAndUsedAtIsNullOrderByCreatedAtDesc(Long userId, String type); // token mới nhất chưa dùng của user theo loại
}
