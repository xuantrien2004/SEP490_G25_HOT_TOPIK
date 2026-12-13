package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.StudyPlan; // entity StudyPlan
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.Optional; // kiểu Optional
import java.util.List; // kiểu List

// ===== StudyPlanRepository: KẾ HOẠCH HỌC CỦA HỌC VIÊN =====
// Dùng ở LearnerRoadmapService, ProgramVersionSeeder
public interface StudyPlanRepository extends JpaRepository<StudyPlan, Long> { // kế thừa CRUD sẵn

    // [Luồng] Gọi từ: LearnerRoadmapService.find() dòng 48, LearnerRoadmapService.open() dòng 90, LearnerRoadmapService.reshape() dòng 112, LearnerRoadmapService.restoreRhythm() dòng 134, LearnerRoadmapService.matchesPracticeSlot() dòng 447, LearnerRoadmapService.setDone() dòng 520
    Optional<StudyPlan> findByOwnerEmail(String ownerEmail); // kế hoạch theo email học viên

    // [Luồng] Gọi từ: ProgramVersionSeeder.migrateLegacyItems() dòng 117
    List<StudyPlan> findByProgramId(Long programId); // các kế hoạch đang theo 1 lộ trình
}
