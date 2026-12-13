package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.HanjaImportPreviewDTO; // kết quả xem trước file Excel
import com.hottopik.dto.HanjaRootDTO; // dữ liệu 1 chữ Hán
import com.hottopik.entity.HanjaRoot; // entity chữ Hán (bảng hanja_roots)
import com.hottopik.repository.HanjaRootRepository; // repository chữ Hán
import com.hottopik.service.HanjaService; // service được kiểm thử
import org.apache.poi.ss.usermodel.Row; // 1 dòng Excel
import org.apache.poi.ss.usermodel.Sheet; // 1 sheet Excel
import org.apache.poi.xssf.usermodel.XSSFWorkbook; // file .xlsx
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean
import org.springframework.mock.web.MockMultipartFile; // file upload giả (như trình duyệt gửi lên)

import java.io.ByteArrayOutputStream; // ghi workbook ra byte
import java.util.List; // danh sách
import java.util.Map; // kết quả xác nhận lưu

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC11 – HanjaServiceImpl.previewImportExcel(MultipartFile file) và confirmImport(List&lt;HanjaRootDTO&gt; rootsToSave).
 * Excel: sheet "UTC11_importHanjaExcel".
 * Luồng thật: Content Manager chọn file ở content/hanja.html → POST /content/hanja/import/preview (xem trước) rồi /import/confirm (lưu)
 * → ContentHanjaController → HanjaServiceImpl → HanjaRootRepository → bảng hanja_roots, hanja_root_words.
 */
class Utc11ImportHanjaExcelTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired HanjaService hanja; // service Hán tự
    @Autowired HanjaRootRepository roots; // repository chữ Hán

    HanjaRoot existing; // 1 chữ Hán đã có sẵn trong DB

    @BeforeEach // trước mỗi case
    void data() { // chuẩn bị dữ liệu
        hanja.seedInitialHanjaRootsIfEmpty(); // bảo đảm DB test có dữ liệu chữ Hán khởi tạo
        roots.findByHanjaChar("龍").ifPresent(roots::delete); // 龍 không có trong DB (đúng tiền điều kiện)
        roots.findByHanjaChar("鳳").ifPresent(roots::delete); // 鳳 không có trong DB
        existing = roots.findAll().get(0); // lấy 1 chữ đã có
    }

    /** Tạo file .xlsx: dòng 1 là tiêu đề, các dòng sau theo {@code rows} (null = dòng trống). */
    static MockMultipartFile xlsx(String[]... rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) { // workbook trong bộ nhớ
            Sheet sheet = wb.createSheet("Hanja"); // sheet đầu tiên
            Row header = sheet.createRow(0); // dòng tiêu đề
            String[] titles = {"Chữ Hán", "Âm Hán Việt", "Tiếng Hàn", "Audio", "Từ liên quan"}; // tên cột
            for (int c = 0; c < titles.length; c++) header.createCell(c).setCellValue(titles[c]); // ghi tiêu đề
            for (int r = 0; r < rows.length; r++) { // ghi từng dòng dữ liệu
                Row row = sheet.createRow(r + 1); // dòng r+2 trong Excel
                if (rows[r] == null) continue; // dòng trống
                for (int c = 0; c < rows[r].length; c++) row.createCell(c).setCellValue(rows[r][c]); // ghi ô
            }
            wb.write(out); // xuất ra byte
            return new MockMultipartFile("file", "hanja.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray()); // file upload giả
        }
    }

    @Test @DisplayName("UTC11 UTCID01 N: 1 dòng 龍 | long | 룡 → thành công, 1 dòng hợp lệ, trạng thái DRAFT, dòng số 2")
    void UTC11_UTCID01_oneValidRow() throws Exception {
        HanjaImportPreviewDTO p = hanja.previewImportExcel(xlsx(new String[]{"龍", "long", "룡"})); // xem trước
        assertTrue(p.isSuccess()); // thành công
        assertEquals(1, p.getValidCount()); // 1 dòng hợp lệ
        assertEquals("DRAFT", p.getValidRows().get(0).getRootDto().getStatus()); // sẽ lưu dạng nháp
        assertEquals(2, p.getValidRows().get(0).getRowIndex()); // dòng 2 trong Excel
    }

    @Test @DisplayName("UTC11 UTCID02 N: dòng có audio dragon.mp3 và 2 từ liên quan → audioUrl, 2 từ, từ thiếu chữ Hán lấy chữ gốc")
    void UTC11_UTCID02_audioAndRelatedWords() throws Exception {
        HanjaImportPreviewDTO p = hanja.previewImportExcel(xlsx(new String[]{"龍", "long", "룡", "dragon.mp3", "용왕|龍王|long vương|vua rồng;용궁"})); // xem trước
        HanjaImportPreviewDTO.ValidRowDetail row = p.getValidRows().get(0); // dòng hợp lệ
        assertEquals("dragon.mp3", row.getAudioUrl()); // audio
        assertEquals(2, row.getRelatedWordsCount()); // 2 từ liên quan
        assertEquals("龍", row.getRootDto().getRelatedWords().get(1).getHanjaWord()); // 용궁 không ghi chữ Hán → lấy 龍
    }

    @Test @DisplayName("UTC11 UTCID03 A: dòng 龍 thiếu Âm Hán Việt và Tiếng Hàn → 1 lỗi 'Thiếu trường bắt buộc: Âm Hán Việt, Tiếng Hàn'")
    void UTC11_UTCID03_missingRequiredFields() throws Exception {
        HanjaImportPreviewDTO p = hanja.previewImportExcel(xlsx(new String[]{"龍", "", ""})); // xem trước
        assertEquals(1, p.getErrorCount()); // 1 lỗi
        assertEquals("Thiếu trường bắt buộc: Âm Hán Việt, Tiếng Hàn", p.getErrorRows().get(0).getErrorMessage()); // nội dung lỗi
    }

    @Test @DisplayName("UTC11 UTCID04 A: 龍 xuất hiện ở dòng 2 và 3 → 1 hợp lệ, 1 trùng trong file (dòng 3 trùng dòng 2)")
    void UTC11_UTCID04_duplicateInFile() throws Exception {
        HanjaImportPreviewDTO p = hanja.previewImportExcel(xlsx(new String[]{"龍", "long", "룡"}, new String[]{"龍", "long", "룡"})); // xem trước
        assertEquals(1, p.getValidCount()); // 1 hợp lệ
        assertEquals(1, p.getDuplicateInFileCount()); // 1 trùng
        assertEquals(3, p.getDuplicateInFileRows().get(0).getRowIndex()); // dòng 3
        assertEquals(2, p.getDuplicateInFileRows().get(0).getOriginalRowIndex()); // trùng dòng 2
    }

    @Test @DisplayName("UTC11 UTCID05 A: dòng có chữ Hán đã có trong DB → 1 dòng 'đã tồn tại', 0 hợp lệ")
    void UTC11_UTCID05_alreadyInDatabase() throws Exception {
        HanjaImportPreviewDTO p = hanja.previewImportExcel(xlsx(new String[]{existing.getHanjaChar(), "x", "y"})); // xem trước
        assertEquals(1, p.getExistingInDbCount()); // 1 dòng đã có
        assertEquals(0, p.getValidCount()); // không có dòng hợp lệ
    }

    @Test @DisplayName("UTC11 UTCID06 B: dòng trống, dòng 龍, dòng trống → chỉ đếm 1 dòng, dòng hợp lệ là dòng 3")
    void UTC11_UTCID06_blankRowsSkipped() throws Exception {
        HanjaImportPreviewDTO p = hanja.previewImportExcel(xlsx(new String[]{"", "", ""}, new String[]{"龍", "long", "룡"}, new String[]{"", "", ""})); // xem trước
        assertEquals(1, p.getTotalRows()); // 1 dòng có dữ liệu
        assertEquals(3, p.getValidRows().get(0).getRowIndex()); // nằm ở dòng 3
    }

    @Test @DisplayName("UTC11 UTCID07 A: file rỗng 0 byte → thất bại 'Vui lòng chọn file Excel…'")
    void UTC11_UTCID07_emptyFile() {
        HanjaImportPreviewDTO p = hanja.previewImportExcel(new MockMultipartFile("file", "hanja.xlsx", "application/octet-stream", new byte[0])); // file rỗng
        assertFalse(p.isSuccess()); // thất bại
        assertEquals("Vui lòng chọn file Excel (.xlsx hoặc .xls) để phân tích!", p.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC11 UTCID08 A: file văn bản không phải Excel → thất bại, thông báo bắt đầu 'Lỗi phân tích file Excel: '")
    void UTC11_UTCID08_notAnExcelFile() {
        HanjaImportPreviewDTO p = hanja.previewImportExcel(new MockMultipartFile("file", "hanja.xlsx", "text/plain", "day khong phai excel".getBytes())); // file sai định dạng
        assertFalse(p.isSuccess()); // thất bại
        assertTrue(p.getMessage().startsWith("Lỗi phân tích file Excel: ")); // thông báo
    }

    @Test @DisplayName("UTC11 UTCID09 N: xác nhận lưu [' 鳳 ' (PUBLISHED), chữ đã có] → lưu 1, bỏ qua chữ đã có, 鳳 lưu dạng DRAFT")
    void UTC11_UTCID09_confirmImport() {
        HanjaRootDTO phoenix = HanjaRootDTO.builder().hanjaChar(" 鳳 ").sinoVi("phụng").koReading("봉").status("PUBLISHED").build(); // client gửi PUBLISHED
        HanjaRootDTO dup = HanjaRootDTO.builder().hanjaChar(existing.getHanjaChar()).sinoVi("x").koReading("y").build(); // chữ đã có
        Map<String, Object> r = hanja.confirmImport(List.of(phoenix, dup)); // xác nhận lưu
        assertEquals(1, r.get("savedCount")); // lưu 1
        assertEquals(List.of(existing.getHanjaChar()), r.get("skippedChars")); // bỏ qua chữ đã có
        assertEquals("Đã lưu thành công 1 chữ Hán vào hệ thống ở trạng thái Bản nháp!", r.get("message")); // thông báo
        assertEquals("DRAFT", roots.findByHanjaChar("鳳").orElseThrow().getStatus()); // lưu dạng nháp (không tin trạng thái client gửi)
    }

    @Test @DisplayName("UTC11 UTCID10 B: xác nhận lưu danh sách rỗng → thất bại 'Không có từ nào được chọn để lưu!', savedCount 0")
    void UTC11_UTCID10_confirmEmptyList() {
        Map<String, Object> r = hanja.confirmImport(List.of()); // danh sách rỗng
        assertEquals(false, r.get("success")); // thất bại
        assertEquals("Không có từ nào được chọn để lưu!", r.get("message")); // thông báo
        assertEquals(0, r.get("savedCount")); // 0
    }
}
