package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.HanjaRoot; // entity HanjaRoot
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

@Repository // Spring bean repository
// ===== HanjaRootRepository: TRUY VẤN BẢNG hanja_roots (GỐC HÁN TỰ) =====
// Dùng ở HanjaServiceImpl
public interface HanjaRootRepository extends JpaRepository<HanjaRoot, Integer> { // kế thừa CRUD sẵn (khoá Integer)

    // [Luồng] Gọi từ: HanjaServiceImpl.previewImportExcel() dòng 791
    Optional<HanjaRoot> findByHanjaChar(String hanjaChar); // SELECT theo hanjaChar

    // [Luồng] Gọi từ: HanjaServiceImpl.createHanjaRoot() dòng 99, HanjaServiceImpl.updateHanjaRoot() dòng 133, HanjaServiceImpl.importExcel() dòng 607, HanjaServiceImpl.confirmImport() dòng 918
    boolean existsByHanjaChar(String hanjaChar); // kiểm tra tồn tại theo hanjaChar

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    List<HanjaRoot> findByStatusOrderBySortOrderAscIdAsc(String status); // SELECT theo status, sắp sortOrder tăng, id tăng

    // Tìm gốc Hán theo trạng thái + từ khoá (chữ Hán, âm Hán Việt, âm Hàn, nghĩa)
    @Query("SELECT r FROM HanjaRoot r WHERE " + // lọc trạng thái (trống = tất cả)
           "(:status IS NULL OR :status = '' OR r.status = :status) AND " + // điều kiện trạng thái
           "(:query IS NULL OR :query = '' OR " + // từ khoá trống = tất cả
           " LOWER(r.hanjaChar) LIKE LOWER(CONCAT('%', :query, '%')) OR " + // khớp chữ Hán
           " LOWER(r.sinoVi) LIKE LOWER(CONCAT('%', :query, '%')) OR " + // khớp âm Hán Việt
           " LOWER(r.koReading) LIKE LOWER(CONCAT('%', :query, '%')) OR " + // khớp âm Hàn
           " (r.meaningVi IS NOT NULL AND LOWER(r.meaningVi) LIKE LOWER(CONCAT('%', :query, '%')))) " + // khớp nghĩa tiếng Việt
           "ORDER BY r.sortOrder ASC, r.id ASC") // sắp theo thứ tự hiển thị
    // [Luồng] Gọi từ: HanjaServiceImpl.getAllHanjaRoots() dòng 66, HanjaServiceImpl.getActiveHanjaRoots() dòng 1133, HanjaServiceImpl.getRandomQuizQuestions() dòng 1148
    List<HanjaRoot> searchRoots(@Param("query") String query, @Param("status") String status); // query = từ khoá, status = trạng thái

    // [Luồng] Gọi từ: HanjaServiceImpl.getActiveRootsCount() dòng 435, HanjaServiceImpl.getDraftRootsCount() dòng 442, HanjaServiceImpl.getLearnerStats() dòng 1233
    long countByStatus(String status); // đếm theo status
}
