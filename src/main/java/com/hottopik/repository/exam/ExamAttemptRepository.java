package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.ExamAttempt; // entity ExamAttempt
import jakarta.persistence.LockModeType; // kiểu khoá
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Lock; // khoá bản ghi khi đọc
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== ExamAttemptRepository: LƯỢT LÀM ĐỀ THI THỬ =====
// Dùng ở LearnerExamService, ExamComposerService, ProgressService, ReportAttemptService, QuestionCorrectionService
public interface ExamAttemptRepository extends JpaRepository<ExamAttempt, Long> { // kế thừa CRUD sẵn
    // Các lượt đã nộp có chứa câu hỏi qid (chấm lại khi câu hỏi được sửa), khoá ghi
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("select a from ExamAttempt a where a.completedAt is not null and exists (select i.id from ExamItem i where i.exam = a.exam and i.question.id = :qid) order by a.id") // câu JPQL tự viết
    List<ExamAttempt> findCompletedWithQuestion(@Param("qid") Long qid); // qid = id câu hỏi
    @Query("select a from ExamAttempt a where a.completedAt is not null and a.answersJson like :key") // câu JPQL tự viết
    List<ExamAttempt> findCompletedWriting(@Param("key") String key); // lượt đã nộp có bài Viết khớp khoá (LIKE trên JSON đáp án)
    List<ExamAttempt> findByUserIdOrderByStartedAtDescIdDesc(Long userId); // SELECT theo userId, sắp startedAt giảm, id giảm

    @Query("select a from ExamAttempt a join fetch a.exam e where a.userId = :userId and a.completedAt is not null and e.kind = com.hottopik.entity.exam.ExamKind.FULL order by a.completedAt asc") // câu JPQL tự viết
    List<ExamAttempt> findCompletedFullMockByUser(@Param("userId") Long userId); // lượt Full Mock đã nộp của học viên, cũ trước (vẽ biểu đồ tiến bộ)

    boolean existsByExamId(Long examId); // đề đã có người làm chưa (chặn xoá đề)

    // Khóa cùng lượt làm khi save/submit/play để các yêu cầu đồng thời không ghi đè trạng thái; query kèm userId chống đọc/sửa lượt người khác.
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("select a from ExamAttempt a where a.id = :id and a.userId = :userId") // câu JPQL tự viết
    Optional<ExamAttempt> findOwnedForUpdate(@Param("id") Long id, @Param("userId") Long userId); // id lượt, userId chủ lượt
}
