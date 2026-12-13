package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.Exam; // entity Exam
import com.hottopik.entity.exam.ExamKind; // entity ExamKind
import com.hottopik.entity.exam.ExamStatus; // entity ExamStatus
import com.hottopik.entity.exam.Track; // entity Track
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.EntityGraph; // tải kèm quan hệ
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import org.springframework.data.jpa.repository.Lock; // khoá bản ghi khi đọc
import jakarta.persistence.LockModeType; // kiểu khoá

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== ExamRepository: ĐỀ THI =====
// Dùng ở ExamComposerService, LearnerExamService, CoinService, ReportAttemptService, QuestionReportService, SamplePaperSeeder
public interface ExamRepository extends JpaRepository<Exam, Long> { // kế thừa CRUD sẵn

    // [Luồng] Gọi từ: ExamComposerService.releaseLegacyPendingExams() dòng 596, ExamComposerService.synchronizeExistingMinis() dòng 627
    List<Exam> findAllByOrderByIdDesc(); // SELECT tất cả, sắp id giảm

    // Thư viện đề: nạp sẵn mọi quan hệ hiển thị (vì open-in-view tắt)
    // Loads every association rendered by the exam library while Open Session in View is disabled.
    // [Luồng] Gọi từ: CoinService.findDefaultFreeMockExamId() dòng 311, ExamComposerService.library() dòng 108, FullMockHistorySeeder.seedTrack() dòng 143, LearnerExamService.getFreeMockExamId() dòng 93, LearnerExamService.library() dòng 132, LearnerExamService.canReadMedia() dòng 683
    @EntityGraph(attributePaths = {"source", "parent", "items", "writing51", "writing52", "writing53", "writing54"}) // tải kèm quan hệ trong cùng 1 query
    @Query("select distinct e from Exam e order by e.id desc") // câu JPQL tự viết
    List<Exam> findAllForLibrary(); // hàm

    @EntityGraph(attributePaths = { // nạp sẵn nguồn, đề cha, câu hỏi
            "source", "parent", "items", "items.question", "items.question.group", "items.question.source", // kèm nhóm và nguồn câu hỏi
            "writing51", "writing51.source", "writing52", "writing52.source", // kèm 4 câu Viết 51..54
            "writing53", "writing53.source", "writing54", "writing54.source" // tiếp
    }) // kết thúc danh sách
    // [Luồng] Gọi từ: CoinService.redeemFullMockExam() dòng 282, ExamComposerService.get() dòng 134, LearnerExamService.getFreeMockExamId() dòng 95, LearnerExamService.library() dòng 134, LearnerExamService.start() dòng 200, LearnerExamService.canReadMedia() dòng 686 … (+3 nơi khác)
    @Query("select distinct e from Exam e where e.id = :id") // câu JPQL tự viết
    Optional<Exam> findForComposerById(@Param("id") Long id); // chi tiết 1 đề cho màn soạn đề

    // Khoá ghi 1 đề (chống 2 thao tác xuất bản / sửa cùng lúc)
    // [Luồng] Gọi từ: LearnerExamService.start() dòng 199
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("select e from Exam e where e.id = :id") // câu JPQL tự viết
    Optional<Exam> lockById(@Param("id") Long id); // id đề

    // [Luồng] Gọi từ: ExamComposerService.children() dòng 140, ExamComposerService.deleteDraft() dòng 228, ExamComposerService.synchronizeMinis() dòng 638, ExamComposerService.archive() dòng 693
    @EntityGraph(attributePaths = {"items", "writing51", "writing52", "writing53", "writing54"}) // tải kèm quan hệ trong cùng 1 query
    List<Exam> findByParentId(Long parentId); // các đề con (bản sao) của 1 đề

    // [Luồng] Gọi từ: QuestionReportService.getPendingCount() dòng 184
    long countByStatus(ExamStatus status); // đếm theo status

    // Số thứ tự lớn nhất theo track + loại đề (đặt tên đề mới)
    // [Luồng] Gọi từ: ExamComposerService.newFullMock() dòng 178, SamplePaperSeeder.seedPaper() dòng 159
    @Query("select coalesce(max(e.seqNo), 0) from Exam e where e.track = ?1 and e.kind = ?2") // câu JPQL tự viết
    int maxSeqNo(Track track, ExamKind kind); // track, kind
}
