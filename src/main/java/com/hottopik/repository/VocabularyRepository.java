package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.Vocabulary; // entity Vocabulary
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Modifying; // truy vấn UPDATE / DELETE
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import org.springframework.stereotype.Repository; // đánh dấu bean repository
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

@Repository // Spring bean repository
// ===== VocabularyRepository: TRUY VẤN BẢNG vocabularies (TỪ VỰNG) =====
// Dùng ở VocabularyService, HanjaServiceImpl, LearnerController
public interface VocabularyRepository extends JpaRepository<Vocabulary, Long> { // kế thừa CRUD sẵn

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    Optional<Vocabulary> findFirstByWordAndPos(String word, String pos); // SELECT bản đầu tiên theo word và pos

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    boolean existsByWordAndPos(String word, String pos); // kiểm tra tồn tại theo word và pos

    // Tìm từ trùng (so sánh không phân biệt hoa thường, bỏ khoảng trắng)
    // [Luồng] Gọi từ: VocabularyService.findDuplicate() dòng 631, VocabularyService.findActiveImportDuplicate() dòng 703, VocabularyService.findWordInTargetTopic() dòng 1219
    @Query("SELECT v FROM Vocabulary v WHERE LOWER(TRIM(v.word)) = LOWER(TRIM(:word)) AND LOWER(TRIM(v.pos)) = LOWER(TRIM(:pos))") // câu JPQL tự viết
    List<Vocabulary> findDuplicates(@Param("word") String word, @Param("pos") String pos); // word, pos = từ loại

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    Optional<Vocabulary> findByWord(String word); // SELECT theo word

    // [Luồng] Gọi từ: HanjaServiceImpl.saveRelatedWords() dòng 352, HanjaServiceImpl.seedInitialHanjaRootsIfEmpty() dòng 1095
    Optional<Vocabulary> findFirstByWordAndHanja(String word, String hanja); // SELECT bản đầu tiên theo word và hanja

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    Optional<Vocabulary> findFirstByLevelAndTopicAndWord(Short level, String topic, String word); // SELECT bản đầu tiên theo level và topic và word

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    Optional<Vocabulary> findFirstByLevelAndWord(Short level, String word); // SELECT bản đầu tiên theo level và word

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    boolean existsByWord(String word); // kiểm tra tồn tại theo word

    // [Luồng] Gọi từ: VocabularyService.existsWordInLevel() dòng 738
    boolean existsByLevelAndWord(Short level, String word); // kiểm tra tồn tại theo level và word

    // [Luồng] Gọi từ: VocabularyService.toggleTopikLevelStatus() dòng 1052
    List<Vocabulary> findByLevel(Short level); // SELECT theo level

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    List<Vocabulary> findByTopic(String topic); // SELECT theo topic

    // [Luồng] Gọi từ: VocabularyService.toggleTopicStatus() dòng 1002
    List<Vocabulary> findByLevelAndTopic(Short level, String topic); // SELECT theo level và topic

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    List<Vocabulary> findByLevelAndTopicAndStatus(Short level, String topic, String status); // SELECT theo level và topic và status

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    List<Vocabulary> findByLevelAndStatus(Short level, String status); // SELECT theo level và status

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    List<Vocabulary> findByTopicAndStatus(String topic, String status); // SELECT theo topic và status

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    List<Vocabulary> findByStatus(String status); // SELECT theo status

    // [Luồng] Gọi từ: HanjaServiceImpl.getActiveRootsCount() dòng 435, HanjaServiceImpl.getDraftRootsCount() dòng 442, HanjaServiceImpl.getLearnerStats() dòng 1233
    long countByStatus(String status); // đếm theo status

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    long countByLevel(Short level); // đếm theo level

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    long countByLevelAndTopic(Short level, String topic); // đếm theo level và topic

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    long countByLevelAndTopicAndStatus(Short level, String topic, String status); // đếm theo level và topic và status

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Transactional // chạy trong giao dịch DB
    @Query("UPDATE Vocabulary v SET v.status = :status WHERE v.level = :level AND LOWER(v.topic) = LOWER(:topic)") // câu JPQL tự viết
    int updateStatusByLevelAndTopic(@Param("level") Short level, @Param("topic") String topic, @Param("status") String status); // đổi trạng thái mọi từ của 1 chủ đề; trả số dòng

    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Transactional // chạy trong giao dịch DB
    @Query("UPDATE Vocabulary v SET v.status = :status WHERE v.level = :level") // câu JPQL tự viết
    int updateStatusByLevel(@Param("level") Short level, @Param("status") String status); // đổi trạng thái mọi từ của 1 cấp

    // [Luồng] Gọi từ: VocabularyService.updateTopic() dòng 514
    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Transactional // chạy trong giao dịch DB
    @Query("UPDATE Vocabulary v SET v.topic = :newTopic WHERE v.level = :level AND LOWER(v.topic) = LOWER(:oldTopic)") // câu JPQL tự viết
    int updateTopicName(@Param("level") Short level, @Param("oldTopic") String oldTopic, @Param("newTopic") String newTopic); // đổi tên chủ đề cho các từ

    // [Luồng] Gọi từ: VocabularyService.deleteTopic() dòng 543
    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Transactional // chạy trong giao dịch DB
    @Query("DELETE FROM Vocabulary v WHERE v.level = :level AND LOWER(v.topic) = LOWER(:topic)") // câu JPQL tự viết
    int deleteByLevelAndTopic(@Param("level") Short level, @Param("topic") String topic); // xoá mọi từ của 1 chủ đề
}
