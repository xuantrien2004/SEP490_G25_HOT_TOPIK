package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.PlacementLine; // entity PlacementLine
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List

// ===== PlacementLineRepository: CẤU HÌNH ĐỀ KIỂM TRA ĐẦU VÀO (DẠNG CÂU + SỐ LƯỢNG) =====
// Dùng ở PlacementService, PlacementBankSeeder
public interface PlacementLineRepository extends JpaRepository<PlacementLine, Long> { // kế thừa CRUD sẵn
    List<PlacementLine> findByPaperCodeOrderBySortOrderAsc(String paperCode); // SELECT theo paperCode, sắp sortOrder tăng

    void deleteByPaperCode(String paperCode); // xoá theo paperCode
}
