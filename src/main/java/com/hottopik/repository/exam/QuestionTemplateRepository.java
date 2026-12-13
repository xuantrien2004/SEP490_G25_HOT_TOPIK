package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.QuestionTemplate; // entity QuestionTemplate
import com.hottopik.entity.exam.Skill; // entity Skill
import com.hottopik.entity.exam.Track; // entity Track
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== QuestionTemplateRepository: MẪU CÂU HỎI (DẠNG ĐỀ) =====
// Dùng ở QuestionTemplateService, ExamImportService, LearnerRoadmapService, ProgramRoadmapService, seeder
public interface QuestionTemplateRepository extends JpaRepository<QuestionTemplate, Long> { // kế thừa CRUD sẵn

    // [Luồng] Gọi từ: ExamImportService.populateQuestionsFromCards() dòng 615, ExamImportService.syncManualCards() dòng 1022, 1044, ExamImportService.autoMatchAudioFromMediaAssets() dòng 1570, ExamImportService.preserveMediaFromPreviousDraft() dòng 1599, ExamImportService.saveCard() dòng 2576, 2626, ExamImportService.cards() dòng 2761 … (+8 nơi khác)
    Optional<QuestionTemplate> findByCode(String code); // SELECT theo code

    // [Luồng] Gọi từ: QuestionTemplateService.list() dòng 27
    List<QuestionTemplate> findAllByOrderByCodeAsc(); // SELECT tất cả, sắp code tăng

    // [Luồng] Gọi từ: ExamImportService.syncManualCards() dòng 1136, ExamImportService.confirmBulkAudio() dòng 1923, QuestionTemplateService.list() dòng 26
    List<QuestionTemplate> findByTrackAndSkillOrderByCodeAsc(Track track, Skill skill); // SELECT theo track và skill, sắp code tăng
}
