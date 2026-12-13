package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.PracticeAttempt; // entity PracticeAttempt
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== PracticeAttemptRepository: LƯỢT LUYỆN DẠNG CÂU =====
// Dùng ở PracticeService, ProgressService, ReportAttemptService, QuestionCorrectionService
public interface PracticeAttemptRepository extends JpaRepository<PracticeAttempt, Long> { // kế thừa CRUD sẵn
    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) // khoá ghi khi đọc
    @org.springframework.data.jpa.repository.Query("select a from PracticeAttempt a where a.completedAt is not null and concat(concat(',', a.questionIds), ',') like concat(concat('%,', :qid), ',%') order by a.id") // lượt đã nộp có chứa câu qid (tìm trong chuỗi id phân cách bằng dấu phẩy)
    List<PracticeAttempt> findCompletedWithQuestion(@org.springframework.data.repository.query.Param("qid") String qid); // qid = id câu hỏi dạng chuỗi
    // [Luồng] Gọi từ: PracticeService.summaries() dòng 95, PracticeService.allSummaries() dòng 148, PracticeService.start() dòng 206, PracticeService.result() dòng 541, PracticeService.historyOfType() dòng 592
    List<PracticeAttempt> findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc(Long userId, String typeCode); // SELECT theo userId và typeCode và completedAt khác null, sắp completedAt giảm
    // [Luồng] Gọi từ: PracticeService.start() dòng 192, PracticeService.findPendingAttempt() dòng 558
    List<PracticeAttempt> findByUserIdAndTypeCodeAndCompletedAtIsNullOrderByIdDesc(Long userId, String typeCode); // SELECT theo userId và typeCode và completedAt là null, sắp id giảm
    // [Luồng] Gọi từ: PracticeService.allHistoryOfType() dòng 575
    List<PracticeAttempt> findByUserIdAndTypeCodeOrderByStartedAtDescIdDesc(Long userId, String typeCode); // SELECT theo userId và typeCode, sắp startedAt giảm, id giảm
    // [Luồng] Gọi từ: ProgressService.buildTypeStats() dòng 272
    List<PracticeAttempt> findByUserIdAndCompletedAtIsNotNullOrderByCompletedAtDesc(Long userId); // SELECT theo userId và completedAt khác null, sắp completedAt giảm
    // [Luồng] Gọi từ: PracticeService.save() dòng 353, PracticeService.submit() dòng 419, PracticeService.check() dòng 489
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) // khoá ghi khi đọc
    @org.springframework.data.jpa.repository.Query("select a from PracticeAttempt a where a.id = :id and a.userId = :userId") // chỉ lượt của chính học viên
    Optional<PracticeAttempt> findOwnedForUpdate(@org.springframework.data.repository.query.Param("id") Long id, @org.springframework.data.repository.query.Param("userId") Long userId); // id lượt, userId
    // [Luồng] Gọi từ: PracticeService.retry() dòng 316, PracticeService.result() dòng 517, PracticeService.findAttempt() dòng 549, ReportAttemptService.validate() dòng 58, ReportAttemptService.historyLink() dòng 81
    Optional<PracticeAttempt> findByIdAndUserId(Long id, Long userId); // SELECT theo id và userId
}
