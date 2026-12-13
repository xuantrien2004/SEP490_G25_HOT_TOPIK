package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.WritingCriterion; // entity tiêu chí chấm Viết
import org.springframework.data.jpa.repository.JpaRepository; // CRUD sẵn có của Spring Data JPA

import java.util.Collection; // tập số câu cần lấy
import java.util.List; // danh sách kết quả

// ===== WritingCriterionRepository: TRUY VẤN BẢNG writing_criteria =====
// Dùng ở WritingCriterionService (trang quản lý, prompt AI, hiển thị cho học viên) và WritingCriteriaSeeder
public interface WritingCriterionRepository extends JpaRepository<WritingCriterion, Long> { // khai báo repository

    // Toàn bộ tiêu chí, sắp theo câu rồi thứ tự hiển thị (trang quản lý, trang Đề thi)
    // [Luồng] Gọi từ: WritingCriterionService.allGroups() dòng 63
    List<WritingCriterion> findAllByOrderByQuestionNoAscSortOrderAscIdAsc();

    // Tiêu chí của các câu được chọn (vd [53, 0] = câu 53 + quy tắc chung), sắp theo câu rồi thứ tự hiển thị
    // [Luồng] Gọi từ: WritingCriterionService.groupsForQuestion() dòng 76, WritingCriterionService.apply() dòng 178
    List<WritingCriterion> findByQuestionNoInOrderByQuestionNoAscSortOrderAscIdAsc(Collection<Integer> questionNos);
}
