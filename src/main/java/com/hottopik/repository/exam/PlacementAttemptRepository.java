package com.hottopik.repository.exam; // gói com.hottopik.repository.exam

import com.hottopik.entity.exam.PlacementAttempt; // entity PlacementAttempt
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

// ===== PlacementAttemptRepository: LƯỢT KIỂM TRA ĐẦU VÀO =====
// Dùng ở PlacementService; chỉ dùng CRUD sẵn
public interface PlacementAttemptRepository extends JpaRepository<PlacementAttempt, Long> { // kế thừa CRUD sẵn
}
