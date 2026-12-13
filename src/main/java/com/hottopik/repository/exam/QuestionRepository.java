package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.Question; // entity Question
import com.hottopik.entity.exam.QuestionStatus; // entity QuestionStatus
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.JpaSpecificationExecutor; // repository JpaSpecificationExecutor
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.jpa.repository.EntityGraph; // tải kèm quan hệ

import java.util.Collection; // kiểu Collection
import java.util.List; // kiểu List

// ===== QuestionRepository: NGÂN HÀNG CÂU HỎI =====
// Dùng ở QuestionBankService, ExamComposerService, PracticeService, PlacementService, ExamImportService, QuestionReportService...
public interface QuestionRepository extends JpaRepository<Question, Long>, JpaSpecificationExecutor<Question> { // kế thừa CRUD sẵn + JpaSpecificationExecutor (lọc động)
    // [Luồng] Gọi từ: QuestionBankService.update() dòng 241
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) // khoá ghi khi đọc
    @Query("select q from Question q where q.id = :id") // câu JPQL tự viết
    java.util.Optional<Question> findForUpdate(@org.springframework.data.repository.query.Param("id") Long id); // id câu hỏi


    // [Luồng] Gọi từ: ExamComposerService.candidateGroups() dòng 384
    List<Question> findByTypeCodeAndStatus(String typeCode, QuestionStatus status); // SELECT theo typeCode và status

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    List<Question> findByTemplateCodeAndStatus(String templateCode, QuestionStatus status); // SELECT theo templateCode và status

    // [Luồng] Gọi từ: PlacementService.trialQuestions() dòng 213
    @EntityGraph(attributePaths = "group") // tải kèm quan hệ trong cùng 1 query
    List<Question> findByTrackAndSkillAndTypeCodeAndStatus(com.hottopik.entity.exam.Track track, // SELECT theo track, skill, typeCode, status (nạp kèm nhóm)
                                                           com.hottopik.entity.exam.Skill skill, // kỹ năng
                                                           String typeCode, QuestionStatus status); // dạng câu, trạng thái

    @EntityGraph(attributePaths = {"source", "group"}) // tải kèm quan hệ trong cùng 1 query
    // Pool dùng cho luyện dạng: câu ACTIVE, nguồn ACTIVE, không phải nguồn/câu đánh giá đầu vào.
    // EntityGraph nạp source và group phục vụ giữ đúng đoạn văn/đoạn nghe khi chọn block.
    @Query("select q from Question q where q.track = :track and q.skill = :skill " // cùng track + kỹ năng
            + "and q.originalNo in :numbers and q.status = com.hottopik.entity.exam.QuestionStatus.ACTIVE " // số câu gốc thuộc danh sách, câu ACTIVE
            + "and q.source.status = com.hottopik.entity.exam.SourceStatus.ACTIVE " // nguồn ACTIVE
            + "and q.source.assessment = false " // không phải nguồn kiểm tra đầu vào
            + "and q.purpose <> com.hottopik.entity.exam.QuestionPurpose.ASSESSMENT") // không phải câu đánh giá
    // [Luồng] Gọi từ: PracticeService.pool() dòng 616
    List<Question> findPracticeCandidates(com.hottopik.entity.exam.Track track, // track
                                          com.hottopik.entity.exam.Skill skill, Collection<Integer> numbers); // kỹ năng, các số câu

    // [Luồng] Gọi từ: ExamImportService.questionsOf() dòng 3743
    @EntityGraph(attributePaths = {"source", "group"}) // tải kèm quan hệ trong cùng 1 query
    List<Question> findBySourceIdOrderBySkillAscOriginalNoAsc(Long sourceId); // SELECT theo sourceId, sắp skill tăng, originalNo tăng

    // [Luồng] Gọi từ: ExamImportService.existingHashLookup() dòng 2411
    List<Question> findByContentHashIn(Collection<String> hashes); // SELECT theo contentHash thuộc danh sách

    // [Luồng] Gọi từ: QuestionBankService.counts() dòng 369, 370
    long countByStatus(QuestionStatus status); // đếm theo status

    // Đếm câu ACTIVE theo dạng: [dạng, số câu]
    // [Luồng] Gọi từ: ExamComposerService.frame() dòng 245, QuestionBankService.activeByType() dòng 378
    @Query("select q.typeCode, count(q) from Question q where q.status = com.hottopik.entity.exam.QuestionStatus.ACTIVE group by q.typeCode") // câu JPQL tự viết
    List<Object[]> countActiveByType(); // hàm

    // Mẫu + dạng của mọi câu ACTIVE
    // [Luồng] Gọi từ: QuestionBankService.activeByTemplate() dòng 386
    @Query("select q.templateCode, q.typeCode from Question q where q.status = com.hottopik.entity.exam.QuestionStatus.ACTIVE") // câu JPQL tự viết
    List<Object[]> activeTemplateCodes(); // hàm

    // Đếm câu đánh giá đầu vào đang dùng theo dạng
    @Query("select q.typeCode, count(q) from Question q " // đếm theo dạng
            + "where q.status = com.hottopik.entity.exam.QuestionStatus.ACTIVE " // câu ACTIVE
            + "and q.purpose = com.hottopik.entity.exam.QuestionPurpose.ASSESSMENT " // mục đích đánh giá
            + "and q.source.status = com.hottopik.entity.exam.SourceStatus.ACTIVE " // nguồn ACTIVE
            + "group by q.typeCode") // nhóm theo dạng
    // [Luồng] Gọi từ: PlacementBankSeeder.assessmentCounts() dòng 127
    List<Object[]> countActiveAssessmentByType(); // hàm

    @EntityGraph(attributePaths = {"source", "group"}) // tải kèm quan hệ trong cùng 1 query
    @Query("select q from Question q where q.typeCode = :typeCode " // theo dạng
            + "and q.status = com.hottopik.entity.exam.QuestionStatus.ACTIVE " // câu ACTIVE
            + "and q.purpose = com.hottopik.entity.exam.QuestionPurpose.ASSESSMENT " // câu đánh giá
            + "and q.source.status = com.hottopik.entity.exam.SourceStatus.ACTIVE") // nguồn ACTIVE
    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    List<Question> findAssessmentPool(@org.springframework.data.repository.query.Param("typeCode") String typeCode); // kho câu kiểm tra đầu vào của 1 dạng

    // Đếm kho câu kiểm tra đầu vào theo dạng
    @Query("select q.typeCode, count(q) from Question q " // đếm theo dạng
            + "where q.status = com.hottopik.entity.exam.QuestionStatus.ACTIVE " // câu ACTIVE
            + "and q.source.status = com.hottopik.entity.exam.SourceStatus.ACTIVE " // nguồn ACTIVE
            + "group by q.typeCode") // nhóm
    // [Luồng] Gọi từ: PlacementService.editor() dòng 97
    List<Object[]> countActivePlacementPoolByType(); // hàm

    @EntityGraph(attributePaths = {"source", "group", "group.source"}) // tải kèm quan hệ trong cùng 1 query
    @Query("select q from Question q where q.typeCode = :typeCode " // theo dạng
            + "and q.status = com.hottopik.entity.exam.QuestionStatus.ACTIVE " // câu ACTIVE
            + "and q.source.status = com.hottopik.entity.exam.SourceStatus.ACTIVE") // nguồn ACTIVE
    // [Luồng] Gọi từ: PlacementService.start() dòng 165
    List<Question> findPlacementPool(@org.springframework.data.repository.query.Param("typeCode") String typeCode); // kho câu kiểm tra đầu vào (kèm nhóm, nguồn)

    // [Luồng] Gọi từ: PlacementService.load() dòng 383, PracticeService.questions() dòng 467, PracticeService.result() dòng 522
    @EntityGraph(attributePaths = {"source", "group", "group.source"}) // tải kèm quan hệ trong cùng 1 query
    @Query("select q from Question q where q.id in :ids") // id thuộc danh sách
    List<Question> findWithMediaByIdIn(@org.springframework.data.repository.query.Param("ids") Collection<Long> ids); // nạp câu kèm media

    @EntityGraph(attributePaths = {"source", "group"}) // tải kèm quan hệ trong cùng 1 query
    @Query("select q from Question q where q.status = com.hottopik.entity.exam.QuestionStatus.ACTIVE " // câu ACTIVE
            + "and q.purpose <> com.hottopik.entity.exam.QuestionPurpose.ASSESSMENT " // không phải câu đánh giá
            + "and q.source.status = com.hottopik.entity.exam.SourceStatus.ACTIVE " // nguồn ACTIVE
            + "order by q.id asc") // theo id
    // [Luồng] Gọi từ: PlacementBankSeeder.run() dòng 76
    List<Question> findPlacementDonors(); // câu có thể bổ sung cho kho kiểm tra đầu vào
}
