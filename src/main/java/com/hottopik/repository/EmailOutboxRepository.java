package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.EmailOutbox; // entity EmailOutbox
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.util.List; // kiểu List

@Repository // Spring bean repository
// ===== EmailOutboxRepository: TRUY VẤN BẢNG email_outbox (HÀNG ĐỢI EMAIL) =====
// Dùng ở UserService
public interface EmailOutboxRepository extends JpaRepository<EmailOutbox, Long> { // kế thừa CRUD sẵn
    // [Luồng] Spring Data JPA tự sinh câu truy vấn; chưa thấy service nào gọi hàm này
    List<EmailOutbox> findByStatusOrderByCreatedAtAsc(String status); // email theo trạng thái (vd PENDING), cũ nhất trước để gửi lần lượt
}
