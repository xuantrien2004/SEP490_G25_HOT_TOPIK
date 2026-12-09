package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.WritingSubmission; // entity WritingSubmission
import jakarta.persistence.LockModeType; // kiểu khoá
import org.springframework.data.jpa.repository.*; // các class trong gói org.springframework.data.jpa.repository
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import java.util.*; // các class trong gói java.util

// ===== WritingSubmissionRepository: BÀI VIẾT GỬI GIÁO VIÊN CHẤM =====
// Dùng ở WritingSubmissionService, QuestionCorrectionService, LearnerQuotaService
public interface WritingSubmissionRepository extends JpaRepository<WritingSubmission, Long> { // kế thừa CRUD sẵn
    @Query("select s from WritingSubmission s where s.payload like :key") // câu JPQL tự viết
    List<WritingSubmission> findByPayloadKey(@Param("key") String key); // tìm bài theo khoá trong payload (LIKE)
    List<WritingSubmission> findByLearnerId(Long learnerId); // bài của 1 học viên
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("select s from WritingSubmission s where s.id = :id") // câu JPQL tự viết
    Optional<WritingSubmission> findForUpdate(@Param("id") Long id); // đọc bài và khoá ghi (chống 2 giáo viên chấm cùng lúc)
}
