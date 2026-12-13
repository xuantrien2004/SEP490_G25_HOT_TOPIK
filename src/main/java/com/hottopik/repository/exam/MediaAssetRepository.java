package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.MediaAsset; // entity MediaAsset
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== MediaAssetRepository: FILE ẢNH / AUDIO CỦA NGUỒN ĐỀ =====
// Dùng ở ExamImportService, QuestionBankService, các seeder
public interface MediaAssetRepository extends JpaRepository<MediaAsset, Long> { // kế thừa CRUD sẵn
    // [Luồng] Gọi từ: ExamImportService.buildAudioMapFromMediaAssets() dòng 1519, ExamImportService.deleteAllMedia() dòng 2216, ExamImportService.mediaSizes() dòng 2404, ExamImportService.validateManual() dòng 2797, ExamImportService.deleteDraftSource() dòng 3591, ExamImportService.mediaOf() dòng 3635 … (+3 nơi khác)
    List<MediaAsset> findBySourceIdOrderByFilenameAsc(Long sourceId); // SELECT theo sourceId, sắp filename tăng

    // [Luồng] Gọi từ: ExamImportService.confirmBulkAudio() dòng 1872, ExamImportService.storeOne() dòng 2135, ExamImportService.findMedia() dòng 3665, 3673, PlacementBankSeeder.copyMedia() dòng 184, PlacementBankSeeder.putMedia() dòng 309, QuestionBankService.updateWriting() dòng 205 … (+1 nơi khác)
    Optional<MediaAsset> findBySourceIdAndFilename(Long sourceId, String filename); // SELECT theo sourceId và filename
}
