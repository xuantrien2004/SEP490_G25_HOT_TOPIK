package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.UserSavedGrammar; // entity UserSavedGrammar
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Modifying; // truy vấn UPDATE / DELETE
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

// ===== UserSavedGrammarRepository: SỔ TAY NGỮ PHÁP ĐÃ LƯU =====
// Dùng ở SavedGrammarService, GrammarService
// Truy vấn sổ tay ngữ pháp đã lưu của học viên.
@Repository // Spring bean repository
public interface UserSavedGrammarRepository extends JpaRepository<UserSavedGrammar, Long> { // kế thừa CRUD sẵn

    // [Luồng] Gọi từ: SavedGrammarService.toggle() dòng 52, SavedGrammarService.isSaved() dòng 101
    Optional<UserSavedGrammar> findByUserIdAndGrammar_Id(Long userId, Long grammarId); // học viên đã lưu ngữ pháp này chưa

    // Chỉ trả về mẫu đang hiển thị cho học viên (mẫu và nhóm đều ACTIVE); nạp sẵn nhóm + ví dụ vì open-in-view=false.
    @Query("SELECT DISTINCT s FROM UserSavedGrammar s JOIN FETCH s.grammar g JOIN FETCH g.grammarGroup grp " // lấy kèm ngữ pháp và nhóm
            + "LEFT JOIN FETCH g.examples WHERE s.userId = :userId AND g.status = 'ACTIVE' AND grp.status = 'ACTIVE' " // kèm ví dụ; chỉ mẫu đang hiển thị
            + "ORDER BY s.createdAt DESC") // mới lưu trước
    // [Luồng] Gọi từ: SavedGrammarService.getSavedGrammars() dòng 81
    List<UserSavedGrammar> findVisibleByUserId(@Param("userId") Long userId); // userId

    // Id các ngữ pháp học viên đã lưu (đánh dấu trên giao diện)
    // [Luồng] Gọi từ: SavedGrammarService.getSavedGrammarIds() dòng 92
    @Query("SELECT s.grammar.id FROM UserSavedGrammar s WHERE s.userId = :userId") // câu JPQL tự viết
    List<Long> findGrammarIdsByUserId(@Param("userId") Long userId); // userId

    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    // Xoá mọi lượt lưu của 1 ngữ pháp (khi ngữ pháp bị xoá)
    // [Luồng] Gọi từ: GrammarService.deleteGrammar() dòng 335
    @Query("DELETE FROM UserSavedGrammar s WHERE s.grammar.id = :grammarId") // câu JPQL tự viết
    void deleteByGrammarId(@Param("grammarId") Long grammarId); // grammarId
}
