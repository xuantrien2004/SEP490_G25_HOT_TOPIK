package com.hottopik.repository.exam;

import com.hottopik.entity.exam.StudyPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.List;

/**
 * Truy cập bảng study_plans (lịch học của học viên). Spring Data JPA tự sinh câu SQL theo tên hàm.
 * Bảng chỉ lưu tham số lịch + danh sách ô đã học; lịch từng ngày được dựng lại khi cần.
 */
public interface StudyPlanRepository extends JpaRepository<StudyPlan, Long> {

    /**
     * Lịch của một học viên theo email (mỗi email tối đa một lịch). SQL: SELECT … WHERE owner_email = ?
     */
    Optional<StudyPlan> findByOwnerEmail(String ownerEmail);

    /**
     * Các lịch được tạo từ một bản lộ trình (ProgramVersionSeeder dùng khi khởi động để cập nhật các lịch của bản đó).
     */
    List<StudyPlan> findByProgramId(Long programId);
}
