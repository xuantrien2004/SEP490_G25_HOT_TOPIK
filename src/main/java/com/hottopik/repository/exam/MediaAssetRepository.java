package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.MediaAsset; // entity MediaAsset
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== MediaAssetRepository: FILE ẢNH / AUDIO CỦA NGUỒN ĐỀ =====
// Dùng ở ExamImportService, QuestionBankService, các seeder
public interface MediaAssetRepository extends JpaRepository<MediaAsset, Long> { // kế thừa CRUD sẵn
    List<MediaAsset> findBySourceIdOrderByFilenameAsc(Long sourceId); // SELECT theo sourceId, sắp filename tăng

    Optional<MediaAsset> findBySourceIdAndFilename(Long sourceId, String filename); // SELECT theo sourceId và filename
}
