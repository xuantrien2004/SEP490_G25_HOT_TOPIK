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

    Optional<QuestionTemplate> findByCode(String code); // SELECT theo code

    List<QuestionTemplate> findAllByOrderByCodeAsc(); // SELECT tất cả, sắp code tăng

    List<QuestionTemplate> findByTrackAndSkillOrderByCodeAsc(Track track, Skill skill); // SELECT theo track và skill, sắp code tăng
}
