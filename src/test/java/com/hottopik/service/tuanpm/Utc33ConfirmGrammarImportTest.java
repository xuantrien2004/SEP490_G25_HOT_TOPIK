package com.hottopik.service.tuanpm; // gói unit test của TuanPM (Report 5: UTC28–UTC35)

import com.hottopik.dto.GrammarForm; // form lưu ngữ pháp
import com.hottopik.service.GrammarExcelService; // service được kiểm thử
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.mockito.ArgumentCaptor; // bắt tham số truyền vào mock

import java.util.List; // kiểu danh sách

import static org.junit.jupiter.api.Assertions.*; // các hàm assert
import static org.mockito.Mockito.verify; // kiểm tra mock được gọi
import static org.mockito.Mockito.verifyNoInteractions; // kiểm tra mock không bị gọi

/**
 * UTC33 – GrammarExcelService.confirmImport(Integer groupId, List&lt;ImportRow&gt; rows): lưu các dòng hợp lệ thành DRAFT (bước 2).
 * Excel: sheet "UTC33_confirmGrammarImport".
 * Nhóm / cấp lấy theo groupId, trạng thái luôn DRAFT, thứ tự nối tiếp sau số lớn nhất; mẫu đã có trong nhóm bị bỏ qua và báo lại.
 */
class Utc33ConfirmGrammarImportTest extends GrammarExcelTestSupport {

    @Test @DisplayName("UTC33 UTCID01 N: rows [\"-(으)니까\" + 1 ví dụ, \"-고 싶다\"] → created = 1, errors = 1; DRAFT, nhóm 7, TOPIK 2, sortOrder 5, 1 ví dụ")
    void UTC33_UTCID01_saveValidRowsSkipDuplicate() {
        var ok = new GrammarExcelService.ImportRow(2, "-(으)니까", "Vì", "", "", "", true, "비가 오니까", "Vì mưa", true, "Hợp lệ"); // dòng mới
        var dup = new GrammarExcelService.ImportRow(3, "-고 싶다", "Muốn", "", "", "", false, "", "", true, "Hợp lệ"); // đã có trong nhóm 7

        var result = service.confirmImport(GROUP, List.of(ok, dup)); // xác nhận nhập

        assertEquals(1, result.created()); // lưu 1 dòng
        assertEquals(1, result.errors().size()); // báo lại 1 dòng bị bỏ qua
        ArgumentCaptor<GrammarForm> captor = ArgumentCaptor.forClass(GrammarForm.class); // bắt form được lưu
        verify(grammarService).saveGrammar(captor.capture()); // chỉ lưu 1 lần
        GrammarForm f = captor.getValue(); // form đã lưu
        assertEquals("DRAFT", f.getStatus()); // luôn là bản nháp
        assertEquals(GROUP, f.getGroupId()); // đúng nhóm 7
        assertEquals((short) 2, f.getLevel()); // cấp lấy theo nhóm
        assertEquals((short) 5, f.getSortOrder()); // nối tiếp sau sortOrder 4
        assertEquals(1, f.getExamples().size()); // có 1 ví dụ
    }

    @Test @DisplayName("UTC33 UTCID02 B: nhóm 7, danh sách rỗng → \"Không có dòng hợp lệ nào để lưu.\"")
    void UTC33_UTCID02_emptyRows() {
        var ex = assertThrows(IllegalArgumentException.class, () -> service.confirmImport(GROUP, List.of())); // không có dòng
        assertEquals("Không có dòng hợp lệ nào để lưu.", ex.getMessage()); // đúng thông báo
        verifyNoInteractions(grammarService); // không lưu gì
    }

    @Test @DisplayName("UTC33 UTCID03 A: groupId = null → \"Thiếu nhóm ngữ pháp cần nhập.\"")
    void UTC33_UTCID03_missingGroupId() {
        var ex = assertThrows(IllegalArgumentException.class, () -> service.confirmImport(null, List.of())); // thiếu nhóm
        assertEquals("Thiếu nhóm ngữ pháp cần nhập.", ex.getMessage()); // đúng thông báo
        verifyNoInteractions(grammarService); // không lưu gì
    }
}
