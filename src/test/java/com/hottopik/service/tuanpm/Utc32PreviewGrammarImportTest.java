package com.hottopik.service.tuanpm; // gói unit test của TuanPM (Report 5: UTC28–UTC35)

import org.apache.poi.ss.usermodel.Row; // dòng Excel
import org.apache.poi.ss.usermodel.Workbook; // workbook Excel
import org.apache.poi.xssf.usermodel.XSSFWorkbook; // tạo file .xlsx mới
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.mock.web.MockMultipartFile; // file upload giả

import java.io.ByteArrayOutputStream; // ghi bytes

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC32 – GrammarExcelService.preview(MultipartFile file, Integer groupId): đọc và kiểm tra file Excel (bước 1, chưa lưu).
 * Excel: sheet "UTC32_previewGrammarImport".
 * Mỗi dòng: bắt buộc mẫu + bản dịch, cột "Quan trọng" = Có/Không, ví dụ phải đủ 2 câu, không trùng trong nhóm / trong file.
 * File rỗng, không phải Excel hoặc sai tiêu đề bị từ chối; dòng trống bị bỏ qua.
 */
class Utc32PreviewGrammarImportTest extends GrammarExcelTestSupport {

    /** Xem trước file chỉ có 1 dòng dữ liệu, trả kết quả của dòng đó. */
    com.hottopik.service.GrammarExcelService.ImportRow previewOne(String... cells) throws Exception {
        var p = service.preview(xlsx(templateWith(cells)), GROUP); // xem trước
        assertEquals(1, p.rows().size()); // đúng 1 dòng
        return p.rows().get(0); // trả dòng đó
    }

    @Test @DisplayName("UTC32 UTCID01 N: file mẫu chưa sửa (2 dòng mẫu) → \"-아서/어서\" hợp lệ; \"-고 싶다\" lỗi \"Đã có trong nhóm này\"")
    void UTC32_UTCID01_untouchedTemplate() {
        var p = service.preview(xlsx(service.buildTemplate(GROUP)), GROUP); // xem trước file mẫu nguyên bản
        assertEquals(2, p.rows().size()); // 2 dòng mẫu
        assertEquals("-아서/어서", p.rows().get(0).pattern()); // dòng 1
        assertTrue(p.rows().get(0).valid()); // hợp lệ
        assertEquals("-고 싶다", p.rows().get(1).pattern()); // dòng 2
        assertFalse(p.rows().get(1).valid()); // không hợp lệ
        assertTrue(p.rows().get(1).message().contains("Đã có trong nhóm này")); // đã có trong nhóm 7
    }

    @Test @DisplayName("UTC32 UTCID02 N: dòng \"-(으)니까\" | \"Vì... nên\" | Quan trọng \"có\" | đủ ví dụ → hợp lệ, frequent = true")
    void UTC32_UTCID02_validRow() throws Exception {
        var row = previewOne("-(으)니까", "Vì... nên", "", "", "", "có", "비가 오니까 우산을 가져가세요.", "Trời mưa nên hãy mang ô."); // dòng đầy đủ
        assertTrue(row.valid()); // hợp lệ
        assertTrue(row.frequent()); // "có" → quan trọng
        assertEquals(2, row.rowNo()); // dòng 2 trong file
    }

    @Test @DisplayName("UTC32 UTCID03 A: dòng thiếu mẫu ngữ pháp → lỗi \"Thiếu mẫu ngữ pháp\"")
    void UTC32_UTCID03_emptyPattern() throws Exception {
        var row = previewOne("", "Thiếu mẫu", "", "", "", "", "", ""); // không có mẫu
        assertFalse(row.valid()); // không hợp lệ
        assertTrue(row.message().contains("Thiếu mẫu ngữ pháp")); // đúng lỗi
    }

    @Test @DisplayName("UTC32 UTCID04 A: dòng thiếu bản dịch ngắn → lỗi \"Thiếu bản dịch ngắn\"")
    void UTC32_UTCID04_emptyTranslation() throws Exception {
        var row = previewOne("-지만", "", "", "", "", "", "", ""); // không có bản dịch
        assertFalse(row.valid()); // không hợp lệ
        assertTrue(row.message().contains("Thiếu bản dịch ngắn")); // đúng lỗi
    }

    @Test @DisplayName("UTC32 UTCID05 A: dòng lặp lại mẫu của dòng phía trên → lỗi \"Trùng với dòng phía trên trong file\"")
    void UTC32_UTCID05_duplicateInFile() throws Exception {
        var p = service.preview(xlsx(templateWith( // 2 dòng cùng mẫu
                new String[]{"-(으)니까", "Vì... nên", "", "", "", "", "", ""},
                new String[]{"-(으)니까", "Trùng dòng 2", "", "", "", "", "", ""})), GROUP);
        assertTrue(p.rows().get(0).valid()); // dòng đầu hợp lệ
        assertFalse(p.rows().get(1).valid()); // dòng sau không hợp lệ
        assertTrue(p.rows().get(1).message().contains("Trùng với dòng phía trên trong file")); // đúng lỗi
    }

    @Test @DisplayName("UTC32 UTCID06 A: cột Quan trọng = \"có lẽ\" → lỗi \"Cột Quan trọng chỉ nhận Có hoặc Không\"")
    void UTC32_UTCID06_invalidFrequent() throws Exception {
        var row = previewOne("-는데", "Nhưng", "", "", "", "có lẽ", "", ""); // giá trị lạ
        assertFalse(row.valid()); // không hợp lệ
        assertTrue(row.message().contains("Cột Quan trọng chỉ nhận Có hoặc Không")); // đúng lỗi
    }

    @Test @DisplayName("UTC32 UTCID07 A: có câu ví dụ tiếng Hàn nhưng thiếu câu dịch → lỗi \"Ví dụ phải có đủ câu tiếng Hàn và câu dịch\"")
    void UTC32_UTCID07_exampleWithoutTranslation() throws Exception {
        var row = previewOne("-거나", "Hoặc", "", "", "", "", "책을 읽거나", ""); // thiếu câu dịch
        assertFalse(row.valid()); // không hợp lệ
        assertTrue(row.message().contains("Ví dụ phải có đủ câu tiếng Hàn và câu dịch")); // đúng lỗi
    }

    @Test @DisplayName("UTC32 UTCID08 B: file có 1 dòng toàn ô trống (cùng 6 dòng khác) → dòng trống bị bỏ qua: 6 dòng, validCount = 1")
    void UTC32_UTCID08_emptyRowSkipped() throws Exception {
        var p = service.preview(xlsx(templateWith(
                new String[]{"-(으)니까", "Vì... nên", "", "", "", "có", "비가 오니까 우산을 가져가세요.", "Trời mưa nên hãy mang ô."}, // hợp lệ
                new String[]{"", "Thiếu mẫu", "", "", "", "", "", ""}, // thiếu mẫu
                new String[]{"-지만", "", "", "", "", "", "", ""}, // thiếu bản dịch
                new String[]{"-(으)니까", "Trùng dòng 2", "", "", "", "", "", ""}, // trùng trong file
                new String[]{"-는데", "Nhưng", "", "", "", "có lẽ", "", ""}, // sai cột Quan trọng
                new String[]{"-거나", "Hoặc", "", "", "", "", "책을 읽거나", ""}, // thiếu câu dịch
                new String[]{"", "", "", "", "", "", "", ""})), GROUP); // dòng trống
        assertEquals(6, p.rows().size()); // dòng trống không được tính
        assertEquals(1, p.validCount()); // chỉ 1 dòng hợp lệ
    }

    @Test @DisplayName("UTC32 UTCID09 A: dòng tiêu đề là \"Tên\", \"Nghĩa\" → \"Sai định dạng file: dòng 1 phải là tiêu đề của file mẫu...\"")
    void UTC32_UTCID09_wrongHeader() throws Exception {
        byte[] bytes; // file tự tạo với tiêu đề sai
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Row h = wb.createSheet().createRow(0); // dòng tiêu đề
            h.createCell(0).setCellValue("Tên"); // cột 1 sai
            h.createCell(1).setCellValue("Nghĩa"); // cột 2 sai
            wb.write(out); // xuất file
            bytes = out.toByteArray(); // lấy bytes
        }
        var ex = assertThrows(IllegalArgumentException.class, () -> service.preview(xlsx(bytes), GROUP)); // bị từ chối
        assertTrue(ex.getMessage().startsWith("Sai định dạng file: dòng 1 phải là tiêu đề của file mẫu")); // đúng thông báo
    }

    @Test @DisplayName("UTC32 UTCID10 A: file rỗng → \"Vui lòng chọn file Excel.\"")
    void UTC32_UTCID10_emptyFile() {
        var empty = new MockMultipartFile("file", "ngu-phap.xlsx", "application/octet-stream", new byte[0]); // file 0 byte
        var ex = assertThrows(IllegalArgumentException.class, () -> service.preview(empty, GROUP)); // bị từ chối
        assertEquals("Vui lòng chọn file Excel.", ex.getMessage()); // đúng thông báo
    }

    @Test @DisplayName("UTC32 UTCID11 A: file \"ngu-phap.txt\" → \"Chỉ hỗ trợ file Excel .xlsx hoặc .xls.\"")
    void UTC32_UTCID11_notExcelFile() {
        var txt = new MockMultipartFile("file", "ngu-phap.txt", "text/plain", "abc".getBytes()); // file văn bản
        var ex = assertThrows(IllegalArgumentException.class, () -> service.preview(txt, GROUP)); // bị từ chối
        assertEquals("Chỉ hỗ trợ file Excel .xlsx hoặc .xls.", ex.getMessage()); // đúng thông báo
    }
}
