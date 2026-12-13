package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.ProgramVersionItem; // entity ProgramVersionItem
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết

import java.util.List; // kiểu List

// ===== ProgramVersionItemRepository: CÁC MỤC TRONG PHIÊN BẢN LỘ TRÌNH =====
// Dùng ở ProgramRoadmapService, ProgramVersionSeeder
public interface ProgramVersionItemRepository extends JpaRepository<ProgramVersionItem, Long> { // kế thừa CRUD sẵn

    // Các mục của 1 lộ trình kèm mẫu câu hỏi, theo thứ tự
    // [Luồng] Gọi từ: ProgramRoadmapService.itemsOf() dòng 73, ProgramVersionSeeder.migrateLegacyItems() dòng 93
    @Query("select i from ProgramVersionItem i join fetch i.template where i.program.id = :programId order by i.orderNo") // câu JPQL tự viết
    List<ProgramVersionItem> findWithTemplate(Long programId); // programId

    // Đếm số mục theo từng lộ trình: [id lộ trình, số mục]
    // [Luồng] Gọi từ: ProgramRoadmapService.itemCounts() dòng 58
    @Query("select i.program.id, count(i) from ProgramVersionItem i group by i.program.id") // câu JPQL tự viết
    List<Object[]> countByProgram(); // hàm
}
