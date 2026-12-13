package com.hottopik.repository; // gói com.hottopik.repository
import com.hottopik.entity.QuestionRevisionRecipient; // entity QuestionRevisionRecipient
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import java.util.Optional; // kiểu Optional
// ===== QuestionRevisionRecipientRepository: NGƯỜI NHẬN THÔNG BÁO CÂU HỎI ĐÃ SỬA =====
// Dùng ở QuestionCorrectionService
public interface QuestionRevisionRecipientRepository extends JpaRepository<QuestionRevisionRecipient,Long> { // kế thừa CRUD sẵn
    // [Luồng] Gọi từ: QuestionCorrectionService.owned() dòng 208, QuestionCorrectionService.adjustments() dòng 216
    Optional<QuestionRevisionRecipient> findByRevisionIdAndUserId(Long revisionId,Long userId); // SELECT theo revisionId và userId
}
