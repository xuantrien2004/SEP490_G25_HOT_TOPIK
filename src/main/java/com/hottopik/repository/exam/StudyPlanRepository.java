package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.StudyPlan; // entity StudyPlan
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.Optional; // kiểu Optional
import java.util.List; // kiểu List

// ===== StudyPlanRepository: KẾ HOẠCH HỌC CỦA HỌC VIÊN =====
// Dùng ở LearnerRoadmapService, ProgramVersionSeeder
public interface StudyPlanRepository extends JpaRepository<StudyPlan, Long> { // kế thừa CRUD sẵn

    Optional<StudyPlan> findByOwnerEmail(String ownerEmail); // kế hoạch theo email học viên

    List<StudyPlan> findByProgramId(Long programId); // các kế hoạch đang theo 1 lộ trình
}
