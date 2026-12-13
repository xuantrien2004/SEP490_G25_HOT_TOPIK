
package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.Grammar; // entity Grammar
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.util.List; // kiểu List

@Repository // Spring bean repository
// ===== GrammarRepository: TRUY VẤN BẢNG grammars (MẪU NGỮ PHÁP) =====
// Dùng ở GrammarService, GrammarExampleService, GrammarExcelService, SavedGrammarService, GrammarDataSeeder
public interface GrammarRepository extends JpaRepository<Grammar, Long> { // kế thừa CRUD sẵn

    // Lấy ngữ pháp thuộc một nhóm
    List<Grammar> findByGrammarGroup_IdOrderBySortOrderAscIdAsc( // SELECT theo grammarGroup.id, sắp sortOrder tăng, id tăng
            Integer groupId // groupId = id nhóm
    ); // kết thúc khai báo

    // Lấy ngữ pháp theo cấp TOPIK
    List<Grammar> findByLevelOrderBySortOrderAscIdAsc(Short level); // SELECT theo level, sắp sortOrder tăng, id tăng
    // Trong GrammarRepository.java

    // Lấy ngữ pháp theo trạng thái
    List<Grammar> findByStatusOrderByLevelAscSortOrderAscIdAsc( // SELECT theo status, sắp level, sortOrder, id tăng
            String status // status = trạng thái
    ); // kết thúc khai báo

    // Lấy ngữ pháp thường gặp
    List<Grammar> findByIsFrequentTrueOrderByLevelAscSortOrderAscIdAsc(); // SELECT theo isFrequent = true, sắp level tăng, sortOrder tăng, id tăng

    // Tìm kiếm theo mẫu ngữ pháp hoặc bản dịch
    @Query("""
        SELECT g
        FROM Grammar g
        WHERE LOWER(g.pattern) LIKE LOWER(CONCAT('%', :keyword, '%'))
           OR LOWER(g.translation) LIKE LOWER(CONCAT('%', :keyword, '%'))
        ORDER BY g.level ASC, g.sortOrder ASC, g.id ASC
        """)
    List<Grammar> searchByKeyword( // tìm theo từ khoá trong mẫu hoặc bản dịch
            @Param("keyword") String keyword // keyword = từ khoá
    ); // kết thúc khai báo

    // Lọc kết hợp theo cấp TOPIK, nhóm, trạng thái và từ khóa
    @Query("""
        SELECT g
        FROM Grammar g
        WHERE (:level IS NULL OR g.level = :level)
          AND (:groupId IS NULL OR g.grammarGroup.id = :groupId)
          AND (:status IS NULL OR g.status = :status)
          AND (
              :keyword IS NULL
              OR LOWER(g.pattern) LIKE LOWER(CONCAT('%', :keyword, '%'))
              OR LOWER(g.translation) LIKE LOWER(CONCAT('%', :keyword, '%'))
          )
        ORDER BY g.level ASC, g.sortOrder ASC, g.id ASC
        """)
    List<Grammar> filterGrammars( // lọc kết hợp (tham số null = bỏ qua điều kiện đó)
            @Param("level") Short level, // cấp TOPIK
            @Param("groupId") Integer groupId, // nhóm
            @Param("status") String status, // trạng thái
            @Param("keyword") String keyword // từ khoá
    ); // kết thúc khai báo

    // Lấy ngữ pháp theo nhóm và trạng thái
    List<Grammar> findByGrammarGroup_IdAndStatusOrderBySortOrderAscIdAsc( // SELECT theo grammarGroup.id và status, sắp sortOrder, id tăng
            Integer groupId, // id nhóm
            String status // trạng thái
    ); // kết thúc khai báo

    // Ngữ pháp của 1 nhóm, nạp kèm câu ví dụ (JOIN FETCH)
    @Query("SELECT DISTINCT g FROM Grammar g LEFT JOIN FETCH g.examples WHERE g.grammarGroup.id = :groupId ORDER BY g.sortOrder ASC, g.id ASC") // câu JPQL tự viết
    List<Grammar> findByGrammarGroupIdWithExamples(@Param("groupId") Integer groupId); // groupId = id nhóm

    // Lấy danh sách ngữ pháp theo nhóm và lọc theo status (VD: 'ACTIVE') có kèm fetch examples
    @Query("SELECT g FROM Grammar g LEFT JOIN FETCH g.examples WHERE g.grammarGroup.id = :groupId AND g.status = :status ORDER BY g.sortOrder ASC, g.id ASC") // câu JPQL tự viết
    List<Grammar> findByGrammarGroupIdAndStatusWithExamples(Integer groupId, String status); // ngữ pháp của nhóm theo trạng thái, kèm câu ví dụ

    // Như trên nhưng chỉ khi nhóm cũng đang ACTIVE (trang học viên)
    @Query("SELECT g FROM Grammar g LEFT JOIN FETCH g.examples WHERE g.grammarGroup.id = :groupId AND g.status = :status AND g.grammarGroup.status = 'ACTIVE' ORDER BY g.sortOrder ASC, g.id ASC") // câu JPQL tự viết
    List<Grammar> findActiveByGrammarGroupIdWithExamples(@Param("groupId") Integer groupId, @Param("status") String status); // groupId, status

    // Lấy theo level và status (phục vụ phần ngữ pháp liên quan)
    List<Grammar> findByLevelAndStatus(Short level, String status); // SELECT theo level và status

    // Ngữ pháp theo cấp + trạng thái, nhóm phải ACTIVE
    @Query("SELECT g FROM Grammar g WHERE g.level = :level AND g.status = :status AND g.grammarGroup.status = 'ACTIVE' ORDER BY g.sortOrder ASC, g.id ASC") // câu JPQL tự viết
    List<Grammar> findActiveByLevelAndStatus(@Param("level") Short level, @Param("status") String status); // level, status

    // Trang chi tiết cho học viên: nạp sẵn nhóm và câu ví dụ vì open-in-view=false,
    // template đọc grammarGroup/examples sau khi transaction đã đóng.
    @Query("SELECT DISTINCT g FROM Grammar g JOIN FETCH g.grammarGroup LEFT JOIN FETCH g.examples WHERE g.id = :id") // câu JPQL tự viết
    java.util.Optional<Grammar> findDetailById(@Param("id") Long id); // chi tiết 1 ngữ pháp kèm nhóm và ví dụ
}
