package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.ExamItem; // entity ExamItem
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết

import java.util.List; // kiểu List

// ===== ExamItemRepository: CÂU HỎI TRONG ĐỀ (exam_items) =====
// Dùng ở QuestionBankService
public interface ExamItemRepository extends JpaRepository<ExamItem, Long> { // kế thừa CRUD sẵn

    // Các đề đang dùng 1 câu hỏi: [id đề, tên đề, trạng thái] (chặn xoá / cảnh báo khi sửa)
    // [Luồng] Gọi từ: QuestionBankService.usages() dòng 160
    @Query("select i.exam.id, i.exam.name, i.exam.status from ExamItem i where i.question.id = ?1") // câu JPQL tự viết
    List<Object[]> findExamUsages(Long questionId); // questionId
}
