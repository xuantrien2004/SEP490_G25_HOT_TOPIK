package com.hottopik.repository.subscription; // gói com.hottopik.repository.subscription

import com.hottopik.entity.subscription.VipCompensation; // entity VipCompensation
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data

import java.util.List; // kiểu List

// ===== VipCompensationRepository: LỊCH SỬ CẤP BÙ VIP =====
// Dùng ở OperationService
public interface VipCompensationRepository extends JpaRepository<VipCompensation, Long> { // kế thừa CRUD sẵn

    List<VipCompensation> findTop200ByOrderByCreatedAtDescIdDesc(); // SELECT tối đa 200 bản tất cả, sắp createdAt giảm, id giảm
}
