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

    Optional<Vocabulary> findFirstByWordAndPos(String word, String pos); // SELECT bản đầu tiên theo word và pos

    boolean existsByWordAndPos(String word, String pos); // kiểm tra tồn tại theo word và pos

    // Tìm từ trùng (so sánh không phân biệt hoa thường, bỏ khoảng trắng)
    @Query("SELECT v FROM Vocabulary v WHERE LOWER(TRIM(v.word)) = LOWER(TRIM(:word)) AND LOWER(TRIM(v.pos)) = LOWER(TRIM(:pos))") // câu JPQL tự viết
    List<Vocabulary> findDuplicates(@Param("word") String word, @Param("pos") String pos); // word, pos = từ loại

    Optional<Vocabulary> findByWord(String word); // SELECT theo word

    Optional<Vocabulary> findFirstByWordAndHanja(String word, String hanja); // SELECT bản đầu tiên theo word và hanja

    Optional<Vocabulary> findFirstByLevelAndTopicAndWord(Short level, String topic, String word); // SELECT bản đầu tiên theo level và topic và word

    Optional<Vocabulary> findFirstByLevelAndWord(Short level, String word); // SELECT bản đầu tiên theo level và word

    boolean existsByWord(String word); // kiểm tra tồn tại theo word

    boolean existsByLevelAndWord(Short level, String word); // kiểm tra tồn tại theo level và word

    List<Vocabulary> findByLevel(Short level); // SELECT theo level

    List<Vocabulary> findByTopic(String topic); // SELECT theo topic

    List<Vocabulary> findByLevelAndTopic(Short level, String topic); // SELECT theo level và topic

    List<Vocabulary> findByLevelAndTopicAndStatus(Short level, String topic, String status); // SELECT theo level và topic và status

    List<Vocabulary> findByLevelAndStatus(Short level, String status); // SELECT theo level và status

    List<Vocabulary> findByTopicAndStatus(String topic, String status); // SELECT theo topic và status

    List<Vocabulary> findByStatus(String status); // SELECT theo status

    long countByStatus(String status); // đếm theo status

    long countByLevel(Short level); // đếm theo level

    long countByLevelAndTopic(Short level, String topic); // đếm theo level và topic

    long countByLevelAndTopicAndStatus(Short level, String topic, String status); // đếm theo level và topic và status

    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Transactional // chạy trong giao dịch DB
    @Query("UPDATE Vocabulary v SET v.status = :status WHERE v.level = :level AND LOWER(v.topic) = LOWER(:topic)") // câu JPQL tự viết
    int updateStatusByLevelAndTopic(@Param("level") Short level, @Param("topic") String topic, @Param("status") String status); // đổi trạng thái mọi từ của 1 chủ đề; trả số dòng

    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Transactional // chạy trong giao dịch DB
    @Query("UPDATE Vocabulary v SET v.status = :status WHERE v.level = :level") // câu JPQL tự viết
    int updateStatusByLevel(@Param("level") Short level, @Param("status") String status); // đổi trạng thái mọi từ của 1 cấp

    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Transactional // chạy trong giao dịch DB
    @Query("UPDATE Vocabulary v SET v.topic = :newTopic WHERE v.level = :level AND LOWER(v.topic) = LOWER(:oldTopic)") // câu JPQL tự viết
    int updateTopicName(@Param("level") Short level, @Param("oldTopic") String oldTopic, @Param("newTopic") String newTopic); // đổi tên chủ đề cho các từ

    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Transactional // chạy trong giao dịch DB
    @Query("DELETE FROM Vocabulary v WHERE v.level = :level AND LOWER(v.topic) = LOWER(:topic)") // câu JPQL tự viết
    int deleteByLevelAndTopic(@Param("level") Short level, @Param("topic") String topic); // xoá mọi từ của 1 chủ đề
}
