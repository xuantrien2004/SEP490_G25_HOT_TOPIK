package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.ProgramStatus; // entity ProgramStatus
import com.hottopik.entity.exam.ProgramVersion; // entity ProgramVersion
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.Collection; // kiểu Collection
import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== ProgramVersionRepository: PHIÊN BẢN LỘ TRÌNH HỌC =====
// Dùng ở ProgramRoadmapService, ProgramVersionSeeder
public interface ProgramVersionRepository extends JpaRepository<ProgramVersion, Long> { // kế thừa CRUD sẵn

    // [Luồng] Gọi từ: ProgramRoadmapService.list() dòng 38
    List<ProgramVersion> findAllByOrderByIdDesc(); // SELECT tất cả, sắp id giảm

    // [Luồng] Gọi từ: ProgramRoadmapService.published() dòng 44, ProgramRoadmapService.createDraft() dòng 141
    Optional<ProgramVersion> findFirstByStatusOrderByIdDesc(ProgramStatus status); // SELECT bản đầu tiên theo status, sắp id giảm

    // [Luồng] Gọi từ: ProgramRoadmapService.openCopy() dòng 50
    Optional<ProgramVersion> findFirstByStatusInOrderByIdDesc(Collection<ProgramStatus> statuses); // SELECT bản đầu tiên theo status thuộc danh sách, sắp id giảm

    // [Luồng] Gọi từ: ProgramRoadmapService.createDraft() dòng 138
    boolean existsByStatusIn(Collection<ProgramStatus> statuses); // kiểm tra tồn tại theo status thuộc danh sách

    // [Luồng] Gọi từ: ProgramRoadmapService.activateDirectly() dòng 254
    List<ProgramVersion> findByStatus(ProgramStatus status); // SELECT theo status
}
