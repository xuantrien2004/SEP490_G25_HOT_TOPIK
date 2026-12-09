
package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.GrammarExample; // entity GrammarExample
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.util.List; // kiểu List

@Repository // Spring bean repository
// ===== GrammarExampleRepository: TRUY VẤN BẢNG grammar_examples (CÂU VÍ DỤ NGỮ PHÁP) =====
// Dùng ở GrammarExampleService, GrammarDataSeeder
public interface GrammarExampleRepository // khai báo interface
        extends JpaRepository<GrammarExample, Long> { // kế thừa CRUD sẵn

    // Lấy toàn bộ câu ví dụ của một ngữ pháp
    List<GrammarExample> findByGrammar_IdOrderBySortOrderAscIdAsc( // SELECT theo grammar.id, sắp sortOrder tăng, id tăng
            Long grammarId // grammarId = id ngữ pháp
    ); // kết thúc khai báo

    // Đếm số câu ví dụ của một ngữ pháp
    long countByGrammar_Id(Long grammarId); // đếm theo grammar.id

    // Xóa toàn bộ câu ví dụ của một ngữ pháp
    void deleteByGrammar_Id(Long grammarId); // xoá theo grammar.id
}
