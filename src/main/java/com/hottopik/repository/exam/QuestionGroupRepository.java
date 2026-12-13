package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.QuestionGroup; // entity QuestionGroup
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

// ===== QuestionGroupRepository: NHÓM CÂU HỎI (CHUNG ĐOẠN VĂN / ĐOẠN NGHE) =====
// Dùng ở QuestionBankService, ExamImportService, các seeder
public interface QuestionGroupRepository extends JpaRepository<QuestionGroup, Long> { // kế thừa CRUD sẵn
    // [Luồng] Gọi từ: QuestionBankService.update() dòng 240
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) // khoá ghi khi đọc
    @org.springframework.data.jpa.repository.Query("select g from QuestionGroup g where g.id=:id") // đọc nhóm theo id
    java.util.Optional<QuestionGroup> findForUpdate(@org.springframework.data.repository.query.Param("id") Long id); // id nhóm
}
