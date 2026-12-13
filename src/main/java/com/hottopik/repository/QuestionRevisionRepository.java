package com.hottopik.repository; // gói com.hottopik.repository
import com.hottopik.entity.QuestionRevision; // entity QuestionRevision
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import java.util.Optional; // kiểu Optional
// ===== QuestionRevisionRepository: LỊCH SỬ SỬA CÂU HỎI TỪ BÁO LỖI =====
// Dùng ở QuestionCorrectionService
public interface QuestionRevisionRepository extends JpaRepository<QuestionRevision,Long> { // kế thừa CRUD sẵn
    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    Optional<QuestionRevision> findTopByReportIdOrderByIdDesc(Long reportId); // bản sửa mới nhất của 1 báo lỗi
}
