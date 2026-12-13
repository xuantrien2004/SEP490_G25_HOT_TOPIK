package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.QuestionStatus; // entity QuestionStatus
import com.hottopik.entity.exam.WritingPrompt; // entity WritingPrompt
import org.springframework.data.jpa.repository.EntityGraph; // tải kèm quan hệ
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List

// ===== WritingPromptRepository: ĐỀ VIẾT (CÂU 51..54) =====
// Dùng ở PracticeService, ExamComposerService, ExamImportService, QuestionBankService, WritingSubmissionService, WritingController...
public interface WritingPromptRepository extends JpaRepository<WritingPrompt, Long> { // kế thừa CRUD sẵn
    // [Luồng] Gọi từ: QuestionBankService.updateWriting() dòng 190
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) // khoá ghi khi đọc
    @org.springframework.data.jpa.repository.Query("select p from WritingPrompt p where p.id = :id") // đọc đề Viết theo id
    java.util.Optional<WritingPrompt> findForUpdate(@org.springframework.data.repository.query.Param("id") Long id); // id đề Viết
    // [Luồng] Gọi từ: ExamComposerService.writingOptions() dòng 491, PracticeService.allSummaries() dòng 123, WritingController.writing() dòng 116
    @EntityGraph(attributePaths = "source") // tải kèm quan hệ trong cùng 1 query
    List<WritingPrompt> findByNoAndStatusOrderByIdDesc(int no, QuestionStatus status); // SELECT theo no và status, sắp id giảm

    // [Luồng] Gọi từ: ExamImportService.writingOf() dòng 3749
    @EntityGraph(attributePaths = "source") // tải kèm quan hệ trong cùng 1 query
    List<WritingPrompt> findBySourceIdOrderByNoAsc(Long sourceId); // SELECT theo sourceId, sắp no tăng

    // [Luồng] Gọi từ: QuestionBankService.activeByTemplate() dòng 390, QuestionBankService.writings() dòng 403
    @EntityGraph(attributePaths = "source") // tải kèm quan hệ trong cùng 1 query
    List<WritingPrompt> findAllByOrderByNoAscIdDesc(); // SELECT tất cả, sắp no tăng, id giảm
}
