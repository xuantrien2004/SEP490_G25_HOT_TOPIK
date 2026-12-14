package com.hottopik.service.tuanpm; // gói unit test của TuanPM (Report 5: UTC28–UTC35)

import com.hottopik.entity.Grammar; // entity mẫu ngữ pháp
import com.hottopik.entity.GrammarGroup; // entity nhóm ngữ pháp
import com.hottopik.repository.GrammarGroupRepository; // repository nhóm ngữ pháp
import com.hottopik.repository.GrammarRepository; // repository ngữ pháp
import com.hottopik.service.GrammarExcelService; // service được kiểm thử
import com.hottopik.service.GrammarService; // service lưu ngữ pháp (bị mock)
import org.apache.poi.ss.usermodel.Row; // dòng Excel
import org.apache.poi.ss.usermodel.Sheet; // sheet Excel
import org.apache.poi.ss.usermodel.Workbook; // workbook Excel
import org.apache.poi.ss.usermodel.WorkbookFactory; // mở workbook từ bytes
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.springframework.mock.web.MockMultipartFile; // file upload giả

import java.io.ByteArrayInputStream; // đọc bytes
import java.io.ByteArrayOutputStream; // ghi bytes
import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu danh sách
import java.util.Optional; // kết quả có thể rỗng

import static org.mockito.Mockito.mock; // tạo mock
import static org.mockito.Mockito.when; // giả lập kết quả

/**
 * Phần dùng chung cho UTC31–UTC33 (GrammarExcelService: tải file mẫu, xem trước, xác nhận nhập).
 * Dữ liệu giống Excel: nhóm 7 "Nối mệnh đề" (TOPIK 2) đang có sẵn "-고 싶다" (sortOrder 4).
 */
abstract class GrammarExcelTestSupport {

    static final int GROUP = 7; // nhóm 7 trong Excel

    GrammarRepository grammars; // mock ngữ pháp
    GrammarGroupRepository groups; // mock nhóm
    GrammarService grammarService; // mock service lưu ngữ pháp
    GrammarExcelService service; // service được kiểm thử

    @BeforeEach // trước mỗi case
    void setUpGroup() {
        grammars = mock(GrammarRepository.class); // tạo mock
        groups = mock(GrammarGroupRepository.class); // tạo mock
        grammarService = mock(GrammarService.class); // tạo mock
        service = new GrammarExcelService(grammars, groups, grammarService); // service dùng 3 mock

        GrammarGroup g = new GrammarGroup(); // nhóm 7
        g.setId(GROUP); // id
        g.setLevel((short) 2); // TOPIK 2
        g.setGroupNo((short) 1); // số nhóm
        g.setNameVi("Nối mệnh đề"); // tên nhóm
        when(groups.findById(GROUP)).thenReturn(Optional.of(g)); // nhóm 7 tồn tại

        Grammar existing = new Grammar(); // ngữ pháp có sẵn trong nhóm
        existing.setPattern("-고 싶다"); // mẫu
        existing.setSortOrder((short) 4); // thứ tự lớn nhất hiện tại
        when(grammars.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(GROUP)).thenReturn(new ArrayList<>(List.of(existing))); // ngữ pháp của nhóm 7
    }

    /** Bọc bytes thành file .xlsx upload. */
    static MockMultipartFile xlsx(byte[] bytes) {
        return new MockMultipartFile("file", "ngu-phap.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes); // file Excel giả
    }

    /** Mở file mẫu của nhóm 7, thay các dòng dữ liệu bằng rows (8 cột) rồi trả bytes. */
    byte[] templateWith(String[]... rows) throws Exception {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(service.buildTemplate(GROUP))); // mở file mẫu
             ByteArrayOutputStream out = new ByteArrayOutputStream()) { // nơi ghi kết quả
            Sheet s = wb.getSheetAt(0); // sheet NguPhap
            for (int r = s.getLastRowNum(); r >= 1; r--) if (s.getRow(r) != null) s.removeRow(s.getRow(r)); // xoá 2 dòng mẫu, giữ tiêu đề
            for (int r = 0; r < rows.length; r++) { // ghi từng dòng
                Row row = s.createRow(r + 1); // dòng dữ liệu bắt đầu từ dòng 2
                for (int c = 0; c < rows[r].length; c++) row.createCell(c).setCellValue(rows[r][c]); // ghi từng ô
            }
            wb.write(out); // xuất workbook
            return out.toByteArray(); // trả bytes
        }
    }
}
