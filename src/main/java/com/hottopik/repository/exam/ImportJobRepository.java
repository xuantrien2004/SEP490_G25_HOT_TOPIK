package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.ImportJob; // entity ImportJob
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== ImportJobRepository: PHIÊN IMPORT FILE ĐỀ =====
// Dùng ở ExamImportService
public interface ImportJobRepository extends JpaRepository<ImportJob, Long> { // kế thừa CRUD sẵn
    Optional<ImportJob> findFirstBySourceIdOrderByIdDesc(Long sourceId); // phiên import mới nhất của nguồn đề

    List<ImportJob> findBySourceIdOrderByIdDesc(Long sourceId); // mọi phiên import của nguồn đề
}
