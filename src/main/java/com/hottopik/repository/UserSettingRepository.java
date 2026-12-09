package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.UserSetting; // entity UserSetting
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.stereotype.Repository; // đánh dấu bean repository

@Repository // Spring bean repository
// ===== UserSettingRepository: TRUY VẤN BẢNG user_settings (CÀI ĐẶT NGƯỜI DÙNG) =====
// Dùng ở UserService; chỉ dùng các hàm CRUD sẵn
public interface UserSettingRepository extends JpaRepository<UserSetting, Long> { // kế thừa CRUD sẵn
}
