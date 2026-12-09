package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.QuestionReport; // entity QuestionReport
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional
import jakarta.persistence.LockModeType; // kiểu khoá
import org.springframework.data.jpa.repository.Lock; // khoá bản ghi khi đọc
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn

// ===== QuestionReportRepository: TRUY VẤN BẢNG question_reports (BÁO LỖI CÂU HỎI) =====
// Dùng ở QuestionReportService, QuestionCorrectionService
public interface QuestionReportRepository extends JpaRepository<QuestionReport, Long> { // kế thừa CRUD sẵn
    List<QuestionReport> findAllByOrderByCreatedAtDesc(); // SELECT tất cả, sắp createdAt giảm
    List<QuestionReport> findByUserIdOrderByCreatedAtDesc(Long userId); // SELECT theo userId, sắp createdAt giảm
    List<QuestionReport> findByStatusOrderByCreatedAtDesc(String status); // SELECT theo status, sắp createdAt giảm
    long countByStatus(String status); // đếm theo status

    // Khóa một báo lỗi trong transaction xử lý/từ chối; sau khóa service kiểm tra OPEN để một báo lỗi không được xử lý hai lần.
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khoá ghi bản ghi khi đọc (SELECT ... WITH UPDLOCK) chống xử lý trùng
    @Query("select r from QuestionReport r where r.id = :id") // câu JPQL tự viết
    Optional<QuestionReport> findForUpdate(@Param("id") Long id); // đọc báo lỗi và khoá ghi
}
