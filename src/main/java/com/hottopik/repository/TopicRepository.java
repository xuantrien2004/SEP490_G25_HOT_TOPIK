package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.Topic; // entity Topic
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.data.jpa.repository.Modifying; // truy vấn UPDATE / DELETE
import org.springframework.data.jpa.repository.Query; // truy vấn tự viết
import org.springframework.data.repository.query.Param; // đặt tên tham số truy vấn
import org.springframework.stereotype.Repository; // đánh dấu bean repository
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

@Repository // Spring bean repository
// ===== TopicRepository: TRUY VẤN BẢNG topics (CHỦ ĐỀ TỪ VỰNG) =====
// Dùng ở VocabularyService
public interface TopicRepository extends JpaRepository<Topic, Long> { // kế thừa CRUD sẵn

    List<Topic> findByLevel(Integer level); // SELECT theo level

    List<Topic> findByLevelAndStatus(Integer level, String status); // SELECT theo level và status

    Optional<Topic> findByLevelAndName(Integer level, String name); // SELECT theo level và name

    Optional<Topic> findFirstByLevelAndName(Integer level, String name); // SELECT bản đầu tiên theo level và name

    boolean existsByLevelAndName(Integer level, String name); // kiểm tra tồn tại theo level và name

    @Modifying // truy vấn thay đổi dữ liệu (UPDATE / DELETE)
    @Transactional // chạy trong giao dịch DB
    // Xoá chủ đề theo cấp + tên (không phân biệt hoa thường)
    @Query("DELETE FROM Topic t WHERE t.level = :level AND LOWER(t.name) = LOWER(:name)") // câu JPQL tự viết
    int deleteByLevelAndName(@Param("level") Integer level, @Param("name") String name); // trả số dòng đã xoá
}
