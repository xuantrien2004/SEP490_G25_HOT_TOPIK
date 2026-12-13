package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.ImportJob; // entity ImportJob
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== ImportJobRepository: PHIÊN IMPORT FILE ĐỀ =====
// Dùng ở ExamImportService
public interface ImportJobRepository extends JpaRepository<ImportJob, Long> { // kế thừa CRUD sẵn
    // [Luồng] Gọi từ: ExamImportService.uploadExcel() dòng 244, ExamImportService.uploadSkillExcel() dòng 290, ExamImportService.preCheckExcel() dòng 415, ExamImportService.getExistingSystemWorkbook() dòng 532, ExamImportService.confirmImport() dòng 697, ExamImportService.uploadMedia() dòng 2017 … (+4 nơi khác)
    Optional<ImportJob> findFirstBySourceIdOrderByIdDesc(Long sourceId); // phiên import mới nhất của nguồn đề

    // [Luồng] Gọi từ: ExamImportService.deleteDraftSource() dòng 3590, ExamImportService.jobHistory() dòng 3629
    List<ImportJob> findBySourceIdOrderByIdDesc(Long sourceId); // mọi phiên import của nguồn đề
}
