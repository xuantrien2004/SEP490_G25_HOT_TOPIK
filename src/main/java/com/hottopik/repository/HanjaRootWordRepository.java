package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.HanjaRootWord; // entity HanjaRootWord
import com.hottopik.entity.HanjaRootWordId; // entity HanjaRootWordId
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Modifying; // truy vấn UPDATE / DELETE
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.util.List; // kiểu List

@Repository // Spring bean repository
// ===== HanjaRootWordRepository: TRUY VẤN BẢNG LIÊN KẾT GỐC HÁN - TỪ VỰNG =====
// Dùng ở HanjaServiceImpl
public interface HanjaRootWordRepository extends JpaRepository<HanjaRootWord, HanjaRootWordId> { // kế thừa CRUD sẵn, khoá ghép HanjaRootWordId

    // [Luồng] Gọi từ: HanjaServiceImpl.getWordsByRootId() dòng 192, HanjaServiceImpl.convertToDTO() dòng 392, HanjaServiceImpl.previewImportExcel() dòng 795, HanjaServiceImpl.getRandomQuizQuestions() dòng 1155
    List<HanjaRootWord> findByHanjaRootId(Integer rootId); // các từ vựng thuộc 1 gốc Hán

    // [Luồng] Gọi từ: HanjaServiceImpl.updateHanjaRoot() dòng 151, HanjaServiceImpl.deleteHanjaRoot() dòng 182
    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Query("DELETE FROM HanjaRootWord hrw WHERE hrw.hanjaRoot.id = :rootId") // câu JPQL tự viết
    void deleteByRootId(@Param("rootId") Integer rootId); // xoá mọi liên kết của 1 gốc Hán

    // [Luồng] Gọi từ: HanjaServiceImpl.deleteWord() dòng 314
    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Query("DELETE FROM HanjaRootWord hrw WHERE hrw.hanjaRoot.id = :rootId AND hrw.vocabulary.id = :vocabId") // câu JPQL tự viết
    void deleteByRootIdAndVocabId(@Param("rootId") Integer rootId, @Param("vocabId") Long vocabId); // xoá 1 liên kết gốc Hán - từ vựng
}
