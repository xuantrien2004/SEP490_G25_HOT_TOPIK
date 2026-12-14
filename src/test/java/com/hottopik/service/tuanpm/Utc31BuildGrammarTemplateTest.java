package com.hottopik.service.tuanpm; // gói unit test của TuanPM (Report 5: UTC28–UTC35)

import org.apache.poi.ss.usermodel.Workbook; // workbook Excel
import org.apache.poi.ss.usermodel.WorkbookFactory; // mở workbook từ bytes
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test

import java.io.ByteArrayInputStream; // đọc bytes
import java.util.Optional; // kết quả có thể rỗng

import static org.junit.jupiter.api.Assertions.*; // các hàm assert
import static org.mockito.Mockito.when; // giả lập kết quả

/**
 * UTC31 – GrammarExcelService.buildTemplate(Integer groupId): tạo file Excel mẫu để nhập ngữ pháp.
 * Excel: sheet "UTC31_buildGrammarTemplate".
 * File gồm sheet "NguPhap" (8 cột tiêu đề, 2 dòng mẫu) và sheet "HuongDan" ghi tên nhóm đích.
 */
class Utc31BuildGrammarTemplateTest extends GrammarExcelTestSupport {

    @Test @DisplayName("UTC31 UTCID01 N: nhóm 7 \"Nối mệnh đề\" → sheet \"NguPhap\" (A1 = \"Mẫu ngữ pháp (*)\") + sheet \"HuongDan\" ghi tên nhóm")
    void UTC31_UTCID01_buildTemplate() throws Exception {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(service.buildTemplate(GROUP)))) { // mở file vừa tạo
            assertEquals("NguPhap", wb.getSheetAt(0).getSheetName()); // sheet đầu là NguPhap
            assertEquals("Mẫu ngữ pháp (*)", wb.getSheetAt(0).getRow(0).getCell(0).getStringCellValue()); // ô A1
            assertEquals(8, wb.getSheetAt(0).getRow(0).getLastCellNum()); // 8 cột tiêu đề
            assertEquals(2, wb.getSheetAt(0).getLastRowNum()); // 2 dòng mẫu
            assertTrue(wb.getSheet("HuongDan").getRow(1).getCell(0).getStringCellValue().contains("Nối mệnh đề")); // hướng dẫn ghi tên nhóm
        }
    }

    @Test @DisplayName("UTC31 UTCID02 A: groupId = null → \"Thiếu nhóm ngữ pháp cần nhập.\"")
    void UTC31_UTCID02_missingGroupId() {
        var ex = assertThrows(IllegalArgumentException.class, () -> service.buildTemplate(null)); // thiếu nhóm
        assertEquals("Thiếu nhóm ngữ pháp cần nhập.", ex.getMessage()); // đúng thông báo
    }

    @Test @DisplayName("UTC31 UTCID03 A: nhóm 99 không tồn tại → \"Không tìm thấy nhóm ngữ pháp.\"")
    void UTC31_UTCID03_groupNotFound() {
        when(groups.findById(99)).thenReturn(Optional.empty()); // không có nhóm 99
        var ex = assertThrows(IllegalArgumentException.class, () -> service.buildTemplate(99)); // nhóm lạ
        assertEquals("Không tìm thấy nhóm ngữ pháp.", ex.getMessage()); // đúng thông báo
    }
}
