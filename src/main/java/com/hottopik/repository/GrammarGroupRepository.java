
package com.hottopik.repository; // gói com.hottopik.repository

import com.hottopik.entity.GrammarGroup; // entity GrammarGroup
import org.springframework.data.jpa.repository.JpaRepository; // repository CRUD sẵn của Spring Data
import org.springframework.stereotype.Repository; // đánh dấu bean repository

import java.util.List; // kiểu List
import java.util.Optional; // kiểu Optional

@Repository // Spring bean repository
// ===== GrammarGroupRepository: TRUY VẤN BẢNG grammar_groups (NHÓM NGỮ PHÁP) =====
// Dùng ở GrammarGroupService, GrammarService, GrammarExcelService, GrammarDataSeeder
public interface GrammarGroupRepository // khai báo interface
        extends JpaRepository<GrammarGroup, Integer> { // kế thừa CRUD sẵn (khoá Integer)

    // Lấy danh sách nhóm theo cấp TOPIK
    // [Luồng] Gọi từ: GrammarExcelService.createGroupInternal() dòng 615, GrammarGroupService.saveGroup() dòng 98
    List<GrammarGroup> findByLevelOrderByGroupNoAsc(Short level); // SELECT theo level, sắp groupNo tăng

    // [Luồng] Gọi từ: GrammarGroupService.getActiveGroupsByLevel() dòng 74
    List<GrammarGroup> findByLevelAndStatusOrderByGroupNoAsc(Short level, String status); // nhóm theo cấp và trạng thái (học viên chỉ thấy ACTIVE)

    // Lấy toàn bộ nhóm, sắp xếp theo cấp TOPIK và số thứ tự
    // [Luồng] Gọi từ: GrammarExcelService.previewGlobal() dòng 373, GrammarExcelService.confirmGlobalImport() dòng 518, GrammarGroupService.getActiveGroups() dòng 81
    List<GrammarGroup> findAllByOrderByLevelAscGroupNoAsc(); // SELECT tất cả, sắp level tăng, groupNo tăng

    // Tìm nhóm theo cấp TOPIK và số thứ tự nhóm
    Optional<GrammarGroup> findByLevelAndGroupNo( // SELECT theo level và groupNo
            Short level, // cấp TOPIK
            Short groupNo // số thứ tự nhóm
    ); // kết thúc khai báo
}
