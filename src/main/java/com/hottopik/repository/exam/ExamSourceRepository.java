package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.ExamSource; // entity ExamSource
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List

// ===== ExamSourceRepository: NGUỒN ĐỀ (FILE ĐỀ GỐC ĐÃ IMPORT) =====
// Dùng ở ExamImportService, ContentPortalController, PlacementController, các seeder
public interface ExamSourceRepository extends JpaRepository<ExamSource, Long> { // kế thừa CRUD sẵn
    // [Luồng] Gọi từ: ExamImportService.listSources() dòng 3611
    List<ExamSource> findAllByOrderByIdDesc(); // SELECT tất cả, sắp id giảm
}
