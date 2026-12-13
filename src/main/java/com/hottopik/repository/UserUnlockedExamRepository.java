package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.UserUnlockedExam; // entity UserUnlockedExam
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.util.List; // kiểu List
import java.util.Set; // kiểu Set

@Repository // Spring bean repository
// ===== UserUnlockedExamRepository: ĐỀ THI ĐÃ MỞ KHOÁ BẰNG XU =====
// Dùng ở CoinService, LearnerExamService, LearnerQuotaService
public interface UserUnlockedExamRepository extends JpaRepository<UserUnlockedExam, Long> { // kế thừa CRUD sẵn
    // [Luồng] Gọi từ: CoinService.redeemFullMockExam() dòng 296, LearnerExamService.start() dòng 207, LearnerQuotaService.isExamAllowed() dòng 338
    boolean existsByUserIdAndExamId(Long userId, Long examId); // học viên đã mở khoá đề này chưa

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    List<UserUnlockedExam> findByUserIdOrderByUnlockedAtDesc(Long userId); // đề đã mở khoá, mới nhất trước

    // Id các đề học viên đã mở khoá
    // [Luồng] Gọi từ: CoinService.getUnlockedExamIds() dòng 388, LearnerExamService.library() dòng 126
    @Query("SELECT u.examId FROM UserUnlockedExam u WHERE u.userId = :userId") // câu JPQL tự viết
    Set<Long> findExamIdsByUserId(@Param("userId") Long userId); // userId
}
