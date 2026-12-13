package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.QuestionTypeEntity; // entity QuestionTypeEntity
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

// ===== QuestionTypeRepository: LOẠI CÂU HỎI (KHOÁ LÀ MÃ CHUỖI) =====
// Dùng ở QuestionTypeSeeder; chỉ dùng CRUD sẵn
public interface QuestionTypeRepository extends JpaRepository<QuestionTypeEntity, String> { // kế thừa CRUD sẵn
}
