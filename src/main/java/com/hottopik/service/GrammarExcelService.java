package com.hottopik.service; // Gói service: lớp nghiệp vụ

import com.hottopik.dto.GrammarExampleForm; // Form ví dụ ngữ pháp (câu tiếng Hàn + dịch)
import com.hottopik.dto.GrammarForm; // Form mẫu ngữ pháp, truyền vào GrammarService.saveGrammar()
import com.hottopik.dto.GrammarGroupForm; // Form Dạng/Nhóm ngữ pháp, truyền vào GrammarGroupService.saveGroup()
import com.hottopik.entity.Grammar; // Entity mẫu ngữ pháp
import com.hottopik.entity.GrammarGroup; // Entity Dạng/Nhóm ngữ pháp
import com.hottopik.repository.GrammarGroupRepository; // Repository Dạng/Nhóm ngữ pháp
import com.hottopik.repository.GrammarRepository; // Repository mẫu ngữ pháp
import org.apache.poi.ss.usermodel.*; // Apache POI: Workbook, Sheet, Row, Cell, CellStyle, DataFormatter...
import org.apache.poi.xssf.usermodel.XSSFWorkbook; // Apache POI: tạo file .xlsx
import org.springframework.beans.factory.annotation.Autowired; // Tiêm phụ thuộc qua constructor
import org.springframework.stereotype.Service; // Đánh dấu Spring Bean tầng service
import org.springframework.transaction.annotation.Transactional; // Quản lý transaction
import org.springframework.web.multipart.MultipartFile; // File upload từ form (multipart)

import java.io.ByteArrayOutputStream; // Bộ đệm ghi file Excel ra mảng byte
import java.io.IOException; // Lỗi đọc/ghi file
import java.io.InputStream; // Luồng đọc file upload
import java.util.*; // List, Map, Set, Objects, Locale...

// Lớp GrammarExcelService: tải file mẫu và import Excel cho Kho ngữ pháp, theo 2 bước giống module Hán tự:
// preview() đọc và kiểm tra từng dòng (không ghi DB), confirmImport() lưu các dòng hợp lệ dưới dạng Bản nháp.
// File không chứa cấp/nhóm: mọi dòng được nhập vào đúng nhóm đang mở trên màn hình Content Manager.
// Ngoài ra có bộ "nhập tổng hợp" (buildGlobalTemplate/previewGlobal/confirmGlobalImport): file có cột Cấp TOPIK + Dạng/Nhóm.
// Được gọi từ ContentPortalController (các endpoint tải mẫu / xem trước / xác nhận import ngữ pháp).
@Service // Spring tạo 1 bean
public class GrammarExcelService {

    static final String[] HEADERS = { // Tiêu đề 8 cột của file mẫu import theo 1 nhóm
            "Mẫu ngữ pháp (*)", "Bản dịch ngắn (*)", "Ý nghĩa chi tiết", "Giải thích / Cấu trúc", // tiếp chuỗi của dòng trên
            "Ghi chú", "Thường gặp (Có/Không)", "Ví dụ tiếng Hàn", "Dịch ví dụ tiếng Việt" // tiếp chuỗi của dòng trên
    };
    static final String[] GLOBAL_HEADERS = { // Tiêu đề 10 cột của file mẫu import tổng hợp (thêm Cấp TOPIK, Dạng/Nhóm)
            "Cấp TOPIK (*)", "Dạng/Nhóm ngữ pháp (*)", "Mẫu ngữ pháp (*)", "Bản dịch ngắn (*)", // tiếp chuỗi của dòng trên
            "Ý nghĩa chi tiết", "Giải thích / Cấu trúc", "Ghi chú", "Thường gặp (Có/Không)", // tiếp chuỗi của dòng trên
            "Ví dụ tiếng Hàn", "Dịch ví dụ tiếng Việt" // tiếp chuỗi của dòng trên
    };
    private static final int MAX_ROWS = 500; // Tối đa 500 dòng dữ liệu mỗi lần import
    private static final long MAX_FILE_BYTES = 5L * 1024 * 1024; // Dung lượng file tối đa 5MB

    private final GrammarRepository grammarRepository; // Truy vấn mẫu ngữ pháp (kiểm tra trùng, lấy thứ tự)
    private final GrammarGroupRepository groupRepository; // Truy vấn Dạng/Nhóm ngữ pháp
    private final GrammarService grammarService; // Gọi GrammarService.saveGrammar() để lưu từng mẫu (có validate đầy đủ)
    private final GrammarGroupService groupService; // Gọi GrammarGroupService.saveGroup() để tạo nhóm mới (có thể null trong test)

    // ===== CONSTRUCTOR PHỤ (dùng trong test, không có GrammarGroupService) =====
    // [Luồng] Constructor: Spring tự tạo bean GrammarExcelService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public GrammarExcelService(GrammarRepository grammarRepository, GrammarGroupRepository groupRepository,
                               GrammarService grammarService) { // grammarService = service ngữ pháp
        this(grammarRepository, groupRepository, grammarService, null); // Gọi constructor chính với groupService = null
    }

    // ===== CONSTRUCTOR CHÍNH (Spring dùng) =====
    // [Luồng] Constructor: Spring tự tạo bean GrammarExcelService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired // Spring tiêm phụ thuộc qua constructor này
    public GrammarExcelService(GrammarRepository grammarRepository, GrammarGroupRepository groupRepository,
                               GrammarService grammarService, GrammarGroupService groupService) { // grammarService = service ngữ pháp; groupService = service nhóm
        this.grammarRepository = grammarRepository; // Gán repository mẫu ngữ pháp
        this.groupRepository = groupRepository; // Gán repository nhóm
        this.grammarService = grammarService; // Gán GrammarService
        this.groupService = groupService; // Gán GrammarGroupService
    }

    // Record ImportRow: một dòng đã đọc từ Excel kèm kết quả kiểm tra; JS hiển thị và gửi lại các dòng hợp lệ khi xác nhận.
    public record ImportRow(int rowNo, String pattern, String translation, String meaning, String explanation, // rowNo: số dòng trong Excel; các cột nội dung mẫu ngữ pháp
                            String notes, boolean frequent, String exampleKo, String exampleVi,
                            boolean valid, String message) {} // valid: hợp lệ hay không; message: thông báo lỗi / "Hợp lệ"

    // Record PreviewResult: kết quả bước xem trước (tên nhóm, cấp, số dòng hợp lệ/lỗi, danh sách dòng) -> trả JSON cho trang Content
    public record PreviewResult(String groupName, int level, int validCount, int errorCount, List<ImportRow> rows) {}

    // Record ConfirmResult: kết quả lưu (số mẫu đã tạo, danh sách lỗi)
    public record ConfirmResult(int created, List<String> errors) {}

    // Record GlobalImportRow: dòng preview cho import cả Dạng/Nhóm và Ngữ pháp ở Kho ngữ pháp TOPIK 1–6.
    public record GlobalImportRow(int rowNo, int level, String groupName, Integer existingGroupId, boolean groupExists, // existingGroupId/groupExists: nhóm đã có trong DB chưa
                                  String pattern, String translation, String meaning, String explanation, String notes,
                                  boolean frequent, String exampleKo, String exampleVi, // frequent = thường gặp; exampleKo = tiếng Hàn ví dụ; exampleVi = tiếng Việt ví dụ
                                  boolean valid, boolean duplicate, String message) {} // duplicate: mẫu trùng (đã có trong nhóm hoặc trùng trong file)

    // Record GroupSummary: thống kê theo từng (cấp, nhóm): đã có trong hệ thống chưa, số mẫu hợp lệ/trùng/lỗi
    public record GroupSummary(int level, String groupName, boolean existsInSystem, Integer existingGroupId,
                               int existingGrammarCount, int validCount, int duplicateCount, int errorCount, // existingGrammarCount = existing ngữ pháp đếm; validCount = valid đếm; duplicateCount = duplicate đếm; errorCount = số lượng lỗi
                               List<String> duplicatePatterns) {} // tiếp câu lệnh của dòng trên

    // Record GlobalPreviewResult: tổng kết bước xem trước import tổng hợp
    public record GlobalPreviewResult(int validCount, int duplicateCount, int errorCount,
                                      boolean hasExistingGroups, int existingGroupCount, int newGroupCount, // hasExistingGroups = có Existing nhóm; existingGroupCount = existing nhóm đếm; newGroupCount = số lượng nhóm mới
                                      List<GroupSummary> groups, List<GlobalImportRow> rows) {} // tiếp câu lệnh của dòng trên

    // Record GlobalConfirmRequest: dữ liệu client gửi về khi xác nhận (các dòng + lựa chọn gộp/bỏ qua nhóm đã có)
    public record GlobalConfirmRequest(List<GlobalImportRow> rows, boolean confirmMergeExisting, boolean skipExistingGroups) {}

    // Record GlobalConfirmResult: kết quả import tổng hợp (số mẫu/nhóm đã tạo, nhóm gộp, mục bỏ qua, lỗi)
    public record GlobalConfirmResult(int createdGrammars, int createdGroups, int mergedGroups, int skippedDuplicates,
                                      List<String> createdGroupNames, List<String> mergedGroupNames, // createdGroupNames = tên nhóm tạo; mergedGroupNames = merged nhóm Names
                                      List<String> skippedItems, List<String> errors) {} // tiếp câu lệnh của dòng trên

    // ======================= FILE MẪU =======================

    // ===== TẠO FILE EXCEL MẪU CHO 1 NHÓM =====
    // Tạo file Excel mẫu (sheet NguPhap có 2 dòng ví dụ + sheet HuongDan) cho nhóm ngữ pháp được chọn.
    // Gọi từ ContentPortalController (nút "Tải file mẫu"), trả mảng byte để controller gửi file .xlsx về trình duyệt.
    @Transactional(readOnly = true) // Chỉ đọc DB
    public byte[] buildTemplate(Integer groupId) {
        GrammarGroup group = requireGroup(groupId); // Hàm phụ requireGroup(): lấy nhóm theo id, không có -> lỗi → GrammarExcelService.requireGroup() dòng 730
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) { // Tạo workbook mới và bộ đệm ra; try-with-resources tự đóng
            Font bold = wb.createFont(); // Font đậm cho dòng tiêu đề
            bold.setBold(true); // In đậm
            bold.setColor(IndexedColors.WHITE.getIndex()); // Chữ trắng
            CellStyle header = wb.createCellStyle(); // Style cho ô tiêu đề
            header.setFont(bold); // Gán font
            header.setFillForegroundColor(IndexedColors.SEA_GREEN.getIndex()); // Nền xanh
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND); // Tô nền đặc
            header.setWrapText(true); // Tự xuống dòng
            header.setVerticalAlignment(VerticalAlignment.CENTER); // Canh giữa theo chiều dọc
            CellStyle wrap = wb.createCellStyle(); // Style cho ô dữ liệu
            wrap.setWrapText(true); // Tự xuống dòng
            wrap.setVerticalAlignment(VerticalAlignment.TOP); // Canh trên

            Sheet sheet = wb.createSheet("NguPhap"); // Sheet dữ liệu "NguPhap"
            Row h = sheet.createRow(0); // Dòng tiêu đề (dòng 0)
            h.setHeightInPoints(32); // Chiều cao dòng tiêu đề
            for (int i = 0; i < HEADERS.length; i++) { // Ghi 8 tiêu đề cột từ HEADERS
                Cell c = h.createCell(i); // c = kết quả h.createCell()
                c.setCellValue(HEADERS[i]); // gọi c.setCellValue()
                c.setCellStyle(header); // gọi c.setCellStyle()
            }
            String[][] samples = { // 2 dòng ví dụ mẫu
                    {"-아서/어서", "Vì... nên...", "Diễn tả nguyên nhân, lý do dẫn đến kết quả ở vế sau.", // dòng dữ liệu mẫu
                            "V/A + 아서/어서", "Không dùng với câu mệnh lệnh, rủ rê.", "Có", // tiếp chuỗi của dòng trên
                            "배가 아파서 병원에 갔어요.", "Vì đau bụng nên tôi đã đến bệnh viện."}, // tiếp chuỗi của dòng trên
                    {"-고 싶다", "Muốn...", "Diễn tả mong muốn của người nói.", "V + 고 싶다", "", "Không", // dòng dữ liệu mẫu
                            "한국에 가고 싶어요.", "Tôi muốn đi Hàn Quốc."} // tiếp chuỗi của dòng trên
            };
            for (int r = 0; r < samples.length; r++) { // Ghi các dòng ví dụ từ dòng 1
                Row row = sheet.createRow(r + 1); // row = kết quả sheet.createRow()
                for (int c = 0; c < samples[r].length; c++) { // vòng lặp theo chỉ số
                    Cell cell = row.createCell(c); // cell = kết quả row.createCell()
                    cell.setCellValue(samples[r][c]); // gọi cell.setCellValue()
                    cell.setCellStyle(wrap); // gọi cell.setCellStyle()
                }
            }
            int[] widths = {18, 22, 40, 24, 30, 14, 34, 38}; // Độ rộng từng cột (đơn vị ký tự)
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256); // POI tính độ rộng theo 1/256 ký tự
            sheet.createFreezePane(0, 1); // Cố định dòng tiêu đề khi cuộn

            Sheet guide = wb.createSheet("HuongDan"); // Sheet hướng dẫn
            String[] lines = { // Các dòng hướng dẫn (có tên nhóm và cấp hiện tại)
                    "HƯỚNG DẪN NHẬP NGỮ PHÁP TỪ EXCEL", // tiếp chuỗi của dòng trên
                    "File này dùng để nhập vào nhóm: " + group.getNameVi() + " (TOPIK cấp " + group.getLevel() + ").", // tiếp chuỗi của dòng trên
                    "1. Nhập dữ liệu ở sheet \"NguPhap\" từ dòng 2. Giữ nguyên dòng tiêu đề và thứ tự cột.", // tiếp chuỗi của dòng trên
                    "2. Cột có dấu (*) là bắt buộc. Mẫu ngữ pháp tối đa 100 ký tự, Bản dịch ngắn tối đa 200 ký tự, Ý nghĩa tối đa 1000 ký tự.", // tiếp chuỗi của dòng trên
                    "3. Cột \"Quan trọng\": ghi Có hoặc Không (để trống = Không).", // tiếp chuỗi của dòng trên
                    "4. Ví dụ tiếng Hàn và Dịch ví dụ tiếng Việt phải điền cả hai hoặc bỏ trống cả hai (mỗi câu tối đa 500 ký tự).", // tiếp chuỗi của dòng trên
                    "5. Mẫu ngữ pháp trùng với mẫu đã có trong nhóm, hoặc trùng nhau trong file, sẽ bị bỏ qua.", // tiếp chuỗi của dòng trên
                    "6. Mọi dòng hợp lệ được lưu ở trạng thái Bản nháp. Tối đa " + MAX_ROWS + " dòng mỗi lần nhập.", // tiếp chuỗi của dòng trên
                    "7. Xóa 2 dòng ví dụ mẫu trước khi nhập nếu không muốn thêm chúng vào hệ thống." // tiếp chuỗi của dòng trên
            };
            for (int i = 0; i < lines.length; i++) guide.createRow(i).createCell(0).setCellValue(lines[i]); // Mỗi dòng hướng dẫn ghi vào cột A
            guide.setColumnWidth(0, 120 * 256); // Cột A rộng 120 ký tự

            wb.write(out); // Ghi workbook vào bộ đệm
            return out.toByteArray(); // Trả mảng byte về controller
        } catch (IOException e) { // Lỗi ghi file
            throw new IllegalStateException("Không tạo được file mẫu Excel.", e); // Báo lỗi hệ thống
        }
    }

    // ======================= BƯỚC 1: XEM TRƯỚC (import theo 1 nhóm) =======================

    // Đọc file Excel và kiểm tra từng dòng (thiếu dữ liệu, trùng trong nhóm / trong file, sai định dạng); chưa lưu gì vào database.
    // Gọi từ ContentPortalController khi Content Manager upload file; kết quả JSON hiển thị bảng xem trước.
    @Transactional(readOnly = true)
    public PreviewResult preview(MultipartFile file, Integer groupId) { // hàm preview: xem trước (trả PreviewResult)
        GrammarGroup group = requireGroup(groupId); // Lấy nhóm đích, không có -> lỗi → GrammarExcelService.requireGroup() dòng 730
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Vui lòng chọn file Excel."); // Chưa chọn file
        String name = Objects.toString(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT); // Tên file viết thường
        if (!name.endsWith(".xlsx") && !name.endsWith(".xls")) // Chỉ nhận .xlsx/.xls
            throw new IllegalArgumentException("Chỉ hỗ trợ file Excel .xlsx hoặc .xls.");
        if (file.getSize() > MAX_FILE_BYTES) throw new IllegalArgumentException("File quá lớn (tối đa 5MB)."); // Quá 5MB -> lỗi

        Set<String> existing = new HashSet<>(); // Tập mẫu đã có trong nhóm (đã chuẩn hóa) để kiểm tra trùng
        for (Grammar g : grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(groupId)) // Lấy toàn bộ mẫu của nhóm từ DB → GrammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc() dòng 18
            existing.add(key(g.getPattern())); // Hàm phụ key(): chuẩn hóa mẫu (bỏ khoảng trắng thừa, viết thường) → GrammarExcelService.key() dòng 738

        List<ImportRow> rows = new ArrayList<>(); // Danh sách dòng kết quả
        Set<String> seenInFile = new HashSet<>(); // Tập mẫu đã gặp trong file (phát hiện trùng trong file)
        DataFormatter fmt = new DataFormatter(); // DataFormatter: đọc giá trị ô thành chuỗi đúng như hiển thị
        try (InputStream is = file.getInputStream(); Workbook wb = WorkbookFactory.create(is)) { // Mở file upload thành Workbook (tự nhận .xls/.xlsx)
            Sheet sheet = wb.getSheetAt(0); // Sheet đầu tiên
            checkHeader(sheet.getRow(0), fmt); // Hàm phụ checkHeader(): kiểm tra dòng tiêu đề đúng file mẫu → GrammarExcelService.checkHeader() dòng 220
            for (int r = 1; r <= sheet.getLastRowNum(); r++) { // Duyệt từ dòng 2 (index 1) đến hết
                Row row = sheet.getRow(r); // Dòng hiện tại (có thể null nếu trống hoàn toàn)
                String[] v = new String[HEADERS.length]; // Mảng giá trị 8 cột
                boolean blank = true; // Cờ dòng trống
                for (int c = 0; c < HEADERS.length; c++) { // Đọc từng ô
                    v[c] = row == null ? "" : fmt.formatCellValue(row.getCell(c)).trim(); // Ô trống -> ""
                    if (!v[c].isEmpty()) blank = false; // Có dữ liệu -> không trống
                }
                if (blank) continue; // Bỏ qua dòng trống
                if (rows.size() >= MAX_ROWS) // Vượt quá 500 dòng
                    throw new IllegalArgumentException("File có quá " + MAX_ROWS + " dòng dữ liệu. Vui lòng chia nhỏ file.");
                rows.add(validateRow(r + 1, v, existing, seenInFile)); // Hàm phụ validateRow(): kiểm tra và tạo ImportRow (rowNo = r + 1 theo số dòng Excel) → GrammarExcelService.validateRow() dòng 230
            }
        } catch (IllegalArgumentException e) { // Lỗi nghiệp vụ -> ném lại nguyên văn
            throw e; // báo lỗi
        } catch (Exception e) { // Lỗi đọc file khác
            throw new IllegalArgumentException("Không đọc được file Excel. Hãy dùng đúng file mẫu (.xlsx)."); // Báo file không hợp lệ
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("File không có dòng dữ liệu nào (dữ liệu bắt đầu từ dòng 2)."); // Không có dòng dữ liệu nào

        int valid = (int) rows.stream().filter(ImportRow::valid).count(); // Đếm số dòng hợp lệ
        return new PreviewResult(group.getNameVi(), group.getLevel(), valid, rows.size() - valid, rows); // Trả kết quả: tên nhóm, cấp, số hợp lệ, số lỗi, các dòng
    }

    // Hàm phụ: kiểm tra 2 ô tiêu đề đầu là "Mẫu ngữ pháp" và "Bản dịch"
    // [Luồng] Gọi từ: GrammarExcelService.preview() dòng 193
    private void checkHeader(Row header, DataFormatter fmt) {
        String first = header == null ? "" : fmt.formatCellValue(header.getCell(0)).trim().toLowerCase(Locale.ROOT); // Ô A1 viết thường
        String second = header == null ? "" : fmt.formatCellValue(header.getCell(1)).trim().toLowerCase(Locale.ROOT); // Ô B1 viết thường
        if (!first.startsWith("mẫu ngữ pháp") || !second.startsWith("bản dịch")) // Sai tiêu đề -> lỗi
            throw new IllegalArgumentException("Sai định dạng file: dòng 1 phải là tiêu đề của file mẫu "
                    + "(\"Mẫu ngữ pháp (*)\", \"Bản dịch ngắn (*)\", ...). Hãy tải file mẫu và nhập lại."); // tiếp biểu thức của dòng trên
    }

    // Hàm phụ: kiểm tra 1 dòng của file import theo nhóm, trả ImportRow kèm thông báo
    // [Luồng] Gọi từ: GrammarExcelService.preview() dòng 205
    private ImportRow validateRow(int rowNo, String[] v, Set<String> existing, Set<String> seenInFile) {
        String pattern = v[0], translation = v[1], meaning = v[2], explanation = v[3], notes = v[4]; // Lấy giá trị theo vị trí cột
        String exKo = v[6], exVi = v[7]; // Ví dụ tiếng Hàn (cột 7) và bản dịch (cột 8)
        List<String> errors = new ArrayList<>(); // Danh sách lỗi của dòng
        if (pattern.isEmpty()) errors.add("Thiếu mẫu ngữ pháp"); // Bắt buộc mẫu ngữ pháp
        else if (pattern.length() > 100) errors.add("Mẫu ngữ pháp quá 100 ký tự"); // Tối đa 100 ký tự
        if (translation.isEmpty()) errors.add("Thiếu bản dịch ngắn"); // Bắt buộc bản dịch ngắn
        else if (translation.length() > 200) errors.add("Bản dịch quá 200 ký tự"); // Tối đa 200 ký tự
        if (meaning.length() > 1000) errors.add("Ý nghĩa quá 1000 ký tự"); // Ý nghĩa tối đa 1000
        if (explanation.length() > 4000) errors.add("Giải thích quá 4000 ký tự"); // Giải thích tối đa 4000
        if (notes.length() > 4000) errors.add("Ghi chú quá 4000 ký tự"); // Ghi chú tối đa 4000
        Boolean frequent = parseYesNo(v[5]); // Hàm phụ parseYesNo(): "Có"/"Không" -> true/false, sai -> null → GrammarExcelService.parseYesNo() dòng 744
        if (frequent == null) errors.add("Cột Quan trọng chỉ nhận Có hoặc Không"); // Sai giá trị cột Thường gặp
        if (exKo.isEmpty() != exVi.isEmpty()) errors.add("Ví dụ phải có đủ câu tiếng Hàn và câu dịch"); // Ví dụ phải có đủ 2 câu hoặc bỏ trống cả 2
        if (exKo.length() > 500 || exVi.length() > 500) errors.add("Câu ví dụ quá 500 ký tự"); // Câu ví dụ tối đa 500
        if (!pattern.isEmpty()) { // Kiểm tra trùng
            String k = key(pattern); // Khóa chuẩn hóa → GrammarExcelService.key() dòng 738
            if (existing.contains(k)) errors.add("Đã có trong nhóm này"); // Đã có trong DB
            else if (!seenInFile.add(k)) errors.add("Trùng với dòng phía trên trong file"); // Trùng trong file (add trả false khi đã có)
        }
        boolean ok = errors.isEmpty(); // Không lỗi -> hợp lệ
        return new ImportRow(rowNo, pattern, translation, meaning, explanation, notes, // Tạo ImportRow trả về
                Boolean.TRUE.equals(frequent), exKo, exVi, ok, ok ? "Hợp lệ" : String.join("; ", errors));
    }

    // ======================= BƯỚC 2: XÁC NHẬN LƯU (import theo 1 nhóm) =======================

    // Lưu lại các dòng hợp lệ do trình duyệt gửi về. Không tin dữ liệu client: kiểm tra trùng lần nữa,
    // ép nhóm/cấp theo groupId và trạng thái DRAFT; mỗi dòng lưu qua GrammarService.saveGrammar (validate đầy đủ).
    // Gọi từ ContentPortalController khi Content Manager bấm "Xác nhận nhập".
    public ConfirmResult confirmImport(Integer groupId, List<ImportRow> rows) {
        GrammarGroup group = requireGroup(groupId); // Lấy nhóm đích → GrammarExcelService.requireGroup() dòng 730
        if (rows == null || rows.isEmpty()) throw new IllegalArgumentException("Không có dòng hợp lệ nào để lưu."); // Không có dòng
        if (rows.size() > MAX_ROWS) throw new IllegalArgumentException("Tối đa " + MAX_ROWS + " dòng mỗi lần nhập."); // Quá 500 dòng

        List<Grammar> current = grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(groupId); // Mẫu hiện có của nhóm → GrammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc() dòng 18
        Set<String> existing = new HashSet<>(); // Tập khóa mẫu đã có
        int nextOrder = 0; // Thứ tự lớn nhất hiện tại
        for (Grammar g : current) { // Duyệt mẫu hiện có
            existing.add(key(g.getPattern())); // Ghi khóa → GrammarExcelService.key() dòng 738
            if (g.getSortOrder() != null) nextOrder = Math.max(nextOrder, g.getSortOrder()); // Cập nhật sortOrder lớn nhất
        }

        int created = 0; // Đếm số mẫu tạo được
        List<String> errors = new ArrayList<>(); // Danh sách lỗi
        for (ImportRow row : rows) { // Duyệt từng dòng client gửi
            String pattern = Objects.toString(row.pattern(), "").trim(); // Chuẩn hóa mẫu
            if (!existing.add(key(pattern))) { // Đã có (trong DB hoặc dòng trước) -> bỏ qua → GrammarExcelService.key() dòng 738
                errors.add("Dòng " + row.rowNo() + ": \"" + pattern + "\" đã có trong nhóm, bỏ qua."); // Ghi lỗi bỏ qua
                continue;
            }
            GrammarForm form = buildGrammarForm(group.getId(), group.getLevel(), pattern, row.translation(), // Hàm phụ buildGrammarForm(): tạo GrammarForm trạng thái DRAFT với 1 ví dụ → GrammarExcelService.buildGrammarForm() dòng 635
                    row.meaning(), row.explanation(), row.notes(), row.frequent(), row.exampleKo(), row.exampleVi(),
                    (short) Math.min(Short.MAX_VALUE, ++nextOrder)); // Thứ tự tiếp theo (không vượt Short.MAX_VALUE)
            try { // bắt lỗi cho khối lệnh bên dưới
                grammarService.saveGrammar(form); // Gọi GrammarService.saveGrammar() dòng 173: validate và lưu mẫu + ví dụ
                created++; // Tăng số mẫu đã tạo
            } catch (Exception e) { // Lỗi lưu dòng này
                errors.add("Dòng " + row.rowNo() + ": " + e.getMessage()); // Ghi lỗi, tiếp tục dòng khác
            }
        }
        return new ConfirmResult(created, errors); // Trả kết quả về controller (JSON)
    }

    // ======================= NHẬP TỔNG HỢP: DẠNG/NHÓM + NGỮ PHÁP (TOPIK 1–6) =======================

    // ===== TẠO FILE MẪU IMPORT TỔNG HỢP =====
    // Tạo file Excel mẫu gồm cột Cấp TOPIK, Dạng/Nhóm và toàn bộ thông tin mẫu ngữ pháp.
    // Gọi từ ContentPortalController (Kho ngữ pháp TOPIK 1–6, nút "Tải file mẫu").
    public byte[] buildGlobalTemplate(Integer defaultLevel) {
        int lvl = (defaultLevel != null && defaultLevel >= 1 && defaultLevel <= 6) ? defaultLevel : 1; // Cấp mặc định cho dòng ví dụ 1 (sai -> 1)
        int nextLvl = Math.min(6, lvl + 1); // Cấp cho dòng ví dụ 2
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) { // Tạo workbook và bộ đệm
            Font bold = wb.createFont(); // Font đậm trắng cho tiêu đề
            bold.setBold(true); // gọi bold.setBold()
            bold.setColor(IndexedColors.WHITE.getIndex()); // gọi bold.setColor()
            CellStyle header = wb.createCellStyle(); // Style ô tiêu đề (nền xanh, xuống dòng)
            header.setFont(bold); // gọi header.setFont()
            header.setFillForegroundColor(IndexedColors.SEA_GREEN.getIndex()); // gọi header.setFillForegroundColor()
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND); // gọi header.setFillPattern()
            header.setWrapText(true); // gọi header.setWrapText()
            header.setVerticalAlignment(VerticalAlignment.CENTER); // gọi header.setVerticalAlignment()
            CellStyle wrap = wb.createCellStyle(); // Style ô dữ liệu
            wrap.setWrapText(true); // gọi wrap.setWrapText()
            wrap.setVerticalAlignment(VerticalAlignment.TOP); // gọi wrap.setVerticalAlignment()

            Sheet sheet = wb.createSheet("DangNhomVaNguPhap"); // Sheet dữ liệu
            Row h = sheet.createRow(0); // Dòng tiêu đề
            h.setHeightInPoints(32); // gọi h.setHeightInPoints()
            for (int i = 0; i < GLOBAL_HEADERS.length; i++) { // Ghi 10 tiêu đề từ GLOBAL_HEADERS
                Cell c = h.createCell(i); // c = kết quả h.createCell()
                c.setCellValue(GLOBAL_HEADERS[i]); // gọi c.setCellValue()
                c.setCellStyle(header); // gọi c.setCellStyle()
            }
            String[][] samples = { // 2 dòng ví dụ
                    {String.valueOf(lvl), "Diễn tả nguyên nhân", "-아서/어서", "Vì... nên...", // dòng dữ liệu mẫu
                            "Diễn tả nguyên nhân, lý do dẫn đến kết quả ở vế sau.", "V/A + 아서/어서", // tiếp chuỗi của dòng trên
                            "Không dùng với câu mệnh lệnh, rủ rê.", "Có", // tiếp chuỗi của dòng trên
                            "배가 아파서 병원에 갔어요.", "Vì đau bụng nên tôi đã đến bệnh viện."}, // tiếp chuỗi của dòng trên
                    {String.valueOf(nextLvl), "Diễn tả mong muốn", "-고 싶다", "Muốn...", // dòng dữ liệu mẫu
                            "Diễn tả mong muốn của người nói.", "V + 고 싶다", "", "Không", // tiếp chuỗi của dòng trên
                            "한국에 가고 싶어요.", "Tôi muốn đi Hàn Quốc."} // tiếp chuỗi của dòng trên
            };
            for (int r = 0; r < samples.length; r++) { // Ghi dòng ví dụ
                Row row = sheet.createRow(r + 1); // row = kết quả sheet.createRow()
                for (int c = 0; c < samples[r].length; c++) { // vòng lặp theo chỉ số
                    Cell cell = row.createCell(c); // cell = kết quả row.createCell()
                    cell.setCellValue(samples[r][c]); // gọi cell.setCellValue()
                    cell.setCellStyle(wrap); // gọi cell.setCellStyle()
                }
            }
            int[] widths = {14, 24, 18, 22, 36, 22, 28, 14, 32, 36}; // Độ rộng 10 cột
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256); // Đặt độ rộng
            sheet.createFreezePane(0, 1); // Cố định dòng tiêu đề

            Sheet guide = wb.createSheet("HuongDan"); // Sheet hướng dẫn
            String[] lines = { // Nội dung hướng dẫn
                    "HƯỚNG DẪN IMPORT DẠNG/NHÓM & NGỮ PHÁP THEO TOPIK 1–6", // tiếp chuỗi của dòng trên
                    "1. Nhập dữ liệu ở sheet 1 từ dòng 2. Giữ nguyên dòng tiêu đề và thứ tự 10 cột.", // tiếp chuỗi của dòng trên
                    "2. Cột \"Cấp TOPIK (*)\": nhập số từ 1 đến 6 (hoặc TOPIK 1..6).", // tiếp chuỗi của dòng trên
                    "3. Cột \"Dạng/Nhóm ngữ pháp (*)\": tối đa 100 ký tự. Nếu cấp TOPIK đó chưa có nhóm này, hệ thống sẽ tạo mới; nếu đã có, hệ thống sẽ báo để Quản lý xác nhận gộp vào nhóm đã có.", // tiếp chuỗi của dòng trên
                    "4. Các mẫu ngữ pháp đã tồn tại trong Dạng/Nhóm đó sẽ được báo cáo rõ và KHÔNG import trùng.", // tiếp chuỗi của dòng trên
                    "5. Cột \"Quan trọng\": ghi Có hoặc Không. Ví dụ tiếng Hàn và Dịch ví dụ phải điền đủ cả hai hoặc cùng để trống.", // tiếp chuỗi của dòng trên
                    "6. Tối đa " + MAX_ROWS + " dòng mỗi lần import. Mọi mẫu mới tạo ở trạng thái Bản nháp." // tiếp chuỗi của dòng trên
            };
            for (int i = 0; i < lines.length; i++) guide.createRow(i).createCell(0).setCellValue(lines[i]); // Ghi vào cột A
            guide.setColumnWidth(0, 130 * 256); // Cột A rộng 130 ký tự

            wb.write(out); // Ghi workbook
            return out.toByteArray(); // Trả mảng byte
        } catch (IOException e) { // Lỗi ghi file
            throw new IllegalStateException("Không tạo được file mẫu Excel.", e); // báo lỗi: Không tạo được file mẫu Excel.
        }
    }

    // ===== BƯỚC 1 IMPORT TỔNG HỢP: XEM TRƯỚC =====
    // Đọc file Excel, đối chiếu Cấp TOPIK + Dạng/Nhóm đã có hay mới + kiểm tra mẫu trùng trong nhóm. Không ghi DB.
    // Gọi từ ContentPortalController; defaultLevel là cấp đang chọn trên màn hình (dùng khi ô Cấp để trống).
    @Transactional(readOnly = true) // Chỉ đọc
    public GlobalPreviewResult previewGlobal(MultipartFile file, Integer defaultLevel) {
        validateUploadedExcelFile(file); // Hàm phụ: kiểm tra file (có file, đúng đuôi, <= 5MB) → GrammarExcelService.validateUploadedExcelFile() dòng 663

        Map<String, GrammarGroup> existingGroupsByKey = new HashMap<>(); // Map khóa (cấp::tên nhóm) -> nhóm đã có trong DB
        for (GrammarGroup g : groupRepository.findAllByOrderByLevelAscGroupNoAsc()) { // Lấy tất cả nhóm theo cấp và số thứ tự → GrammarGroupRepository.findAllByOrderByLevelAscGroupNoAsc() dòng 26
            if (g.getLevel() != null && g.getNameVi() != null) { // nếu g.getLevel() có giá trị và g.getNameVi() có giá trị
                existingGroupsByKey.putIfAbsent(groupKey(g.getLevel(), g.getNameVi()), g); // Hàm phụ groupKey(): khóa chuẩn hóa cấp + tên nhóm → GrammarExcelService.groupKey() dòng 722
            }
        }
        Map<Integer, Set<String>> existingPatternsCache = new HashMap<>(); // Cache: id nhóm -> tập mẫu đã có (tránh truy vấn lặp)
        Map<Integer, Integer> existingCountsCache = new HashMap<>(); // Cache: id nhóm -> số mẫu đã có
        Map<String, Set<String>> seenInFilePerGroup = new HashMap<>(); // Khóa nhóm -> tập mẫu đã gặp trong file

        List<GlobalImportRow> rows = new ArrayList<>(); // Danh sách dòng kết quả
        // Lưu thống kê theo từng (level, groupName)
        Map<String, int[]> groupCounters = new LinkedHashMap<>(); // Khóa nhóm -> [số hợp lệ, số trùng, số lỗi]
        Map<String, GrammarGroup> groupEntityRef = new HashMap<>(); // Khóa nhóm -> entity nhóm (null nếu nhóm mới)
        Map<String, Integer> groupLevelRef = new HashMap<>(); // Khóa nhóm -> cấp
        Map<String, String> groupNameRef = new HashMap<>(); // Khóa nhóm -> tên nhóm
        Map<String, List<String>> groupDuplicatePatterns = new HashMap<>(); // Khóa nhóm -> danh sách mẫu trùng

        DataFormatter fmt = new DataFormatter(); // Đọc giá trị ô thành chuỗi
        try (InputStream is = file.getInputStream(); Workbook wb = WorkbookFactory.create(is)) { // Mở workbook từ file upload
            Sheet sheet = wb.getSheetAt(0); // Sheet đầu
            checkGlobalHeader(sheet.getRow(0), fmt); // Hàm phụ checkGlobalHeader(): kiểm tra 4 tiêu đề đầu → GrammarExcelService.checkGlobalHeader() dòng 676
            for (int r = 1; r <= sheet.getLastRowNum(); r++) { // Duyệt từ dòng 2
                Row row = sheet.getRow(r); // row = kết quả sheet.getRow()
                String[] v = new String[GLOBAL_HEADERS.length]; // 10 cột
                boolean blank = true; // blank = true
                for (int c = 0; c < GLOBAL_HEADERS.length; c++) { // Đọc từng ô
                    v[c] = row == null ? "" : fmt.formatCellValue(row.getCell(c)).trim(); // cập nhật v[c]
                    if (!v[c].isEmpty()) blank = false; // nếu !v[c] rỗng
                }
                if (blank) continue; // Bỏ qua dòng trống
                if (rows.size() >= MAX_ROWS) { // Giới hạn 500 dòng
                    throw new IllegalArgumentException("File có quá " + MAX_ROWS + " dòng dữ liệu. Vui lòng chia nhỏ file."); // báo lỗi: File có quá
                }

                int rowNo = r + 1; // Số dòng Excel
                int level = parseTopikLevel(v[0], defaultLevel); // Hàm phụ parseTopikLevel(): đọc số cấp 1-6 (trống -> defaultLevel, sai -> 0) → GrammarExcelService.parseTopikLevel() dòng 705
                String rawGroup = v[1]; // Tên nhóm thô
                String pattern = v[2], translation = v[3], meaning = v[4], explanation = v[5], notes = v[6]; // Các cột mẫu ngữ pháp
                String exKo = v[8], exVi = v[9]; // Ví dụ Hàn / Việt

                List<String> errors = new ArrayList<>(); // Lỗi của dòng
                boolean isDup = false; // Cờ trùng
                if (level < 1 || level > 6) errors.add("Cấp TOPIK phải từ 1 đến 6"); // Cấp sai
                if (rawGroup.isEmpty()) errors.add("Thiếu tên Dạng/Nhóm"); // Thiếu nhóm
                else if (rawGroup.length() > 100) errors.add("Tên Dạng/Nhóm tối đa 100 ký tự"); // Tên nhóm quá dài

                GrammarGroup matchedGroup = (level >= 1 && level <= 6 && !rawGroup.isEmpty()) // Tìm nhóm đã có theo (cấp, tên)
                        ? existingGroupsByKey.get(groupKey(level, rawGroup)) : null; // → GrammarExcelService.groupKey() dòng 722
                boolean groupExists = matchedGroup != null; // Nhóm đã tồn tại?
                String canonicalGroup = matchedGroup != null ? matchedGroup.getNameVi().trim() : rawGroup; // Dùng tên chuẩn trong DB nếu có

                validateGrammarFields(pattern, translation, meaning, explanation, notes, v[7], exKo, exVi, errors); // Hàm phụ validateGrammarFields(): kiểm tra các cột mẫu, thêm lỗi vào errors → GrammarExcelService.validateGrammarFields() dòng 689
                Boolean frequent = parseYesNo(v[7]); // Đọc cột Thường gặp → GrammarExcelService.parseYesNo() dòng 744

                if (level >= 1 && level <= 6 && !canonicalGroup.isEmpty() && !pattern.isEmpty()) { // Đủ thông tin để kiểm tra trùng
                    String gKey = groupKey(level, canonicalGroup); // Khóa nhóm → GrammarExcelService.groupKey() dòng 722
                    String pKey = key(pattern); // Khóa mẫu → GrammarExcelService.key() dòng 738
                    if (matchedGroup != null) { // Nhóm đã có -> kiểm tra mẫu đã có trong DB
                        Set<String> inDb = existingPatternsCache.computeIfAbsent(matchedGroup.getId(), gid -> { // Lấy (hoặc nạp vào cache) tập mẫu của nhóm
                            List<Grammar> list = grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(gid); // Truy vấn mẫu của nhóm → GrammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc() dòng 18
                            existingCountsCache.put(gid, list.size()); // Ghi số mẫu hiện có
                            Set<String> s = new HashSet<>(); // s = tạo mới HashSet<>
                            for (Grammar g : list) s.add(key(g.getPattern())); // duyệt từng g trong list → GrammarExcelService.key() dòng 738
                            return s; // trả s
                        });
                        if (inDb.contains(pKey)) { // Mẫu đã có trong nhóm
                            isDup = true; // cập nhật isDup
                            errors.add("Đã có trong Dạng/Nhóm \"" + canonicalGroup + "\" — Không import"); // gọi errors.add()
                        }
                    }
                    if (!isDup && !seenInFilePerGroup.computeIfAbsent(gKey, k -> new HashSet<>()).add(pKey)) { // Kiểm tra trùng trong file theo từng nhóm
                        isDup = true; // cập nhật isDup
                        errors.add("Trùng mẫu ở dòng trên trong file Excel (Dạng/Nhóm \"" + canonicalGroup + "\") — Không import"); // gọi errors.add()
                    }
                }

                boolean valid = errors.isEmpty(); // Hợp lệ khi không lỗi
                String msg = valid // Thông báo: gộp vào nhóm cũ hay tạo nhóm mới, hoặc danh sách lỗi
                        ? (groupExists ? "Hợp lệ (gộp vào Dạng/Nhóm đã có)" : "Hợp lệ (tạo Dạng/Nhóm mới)")
                        : String.join("; ", errors); // tiếp biểu thức của dòng trên

                if (level >= 1 && level <= 6 && !canonicalGroup.isEmpty()) { // Cộng thống kê theo nhóm
                    String gKey = groupKey(level, canonicalGroup); // gKey = groupKey(level, canonicalGroup) → GrammarExcelService.groupKey() dòng 722
                    int[] counts = groupCounters.computeIfAbsent(gKey, k -> new int[3]); // Bộ đếm của nhóm
                    groupEntityRef.putIfAbsent(gKey, matchedGroup); // Ghi nhớ entity nhóm
                    groupLevelRef.putIfAbsent(gKey, level); // Ghi nhớ cấp
                    groupNameRef.putIfAbsent(gKey, canonicalGroup); // Ghi nhớ tên
                    if (valid) counts[0]++; // Hợp lệ
                    else if (isDup) { // Trùng
                        counts[1]++; // cập nhật counts[1]
                        groupDuplicatePatterns.computeIfAbsent(gKey, k -> new ArrayList<>()).add(pattern); // Lưu tên mẫu trùng
                    } else { // trường hợp còn lại
                        counts[2]++; // Lỗi khác
                    }
                }

                rows.add(new GlobalImportRow(rowNo, level, canonicalGroup, // Thêm dòng kết quả
                        matchedGroup != null ? matchedGroup.getId() : null, groupExists,
                        pattern, translation, meaning, explanation, notes, Boolean.TRUE.equals(frequent), // tiếp câu lệnh của dòng trên
                        exKo, exVi, valid, isDup, msg)); // tiếp câu lệnh của dòng trên
            }
        } catch (IllegalArgumentException e) { // Lỗi nghiệp vụ -> ném lại
            throw e; // báo lỗi
        } catch (Exception e) { // Lỗi đọc file
            throw new IllegalArgumentException("Không đọc được file Excel. Hãy dùng đúng file mẫu Dạng/Nhóm & Ngữ pháp (.xlsx)."); // báo lỗi: Không đọc được file Excel. Hãy dùng đúng file mẫu…
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("File không có dòng dữ liệu nào (dữ liệu bắt đầu từ dòng 2)."); // Không có dữ liệu

        List<GroupSummary> groups = new ArrayList<>(); // Danh sách tổng kết theo nhóm
        for (Map.Entry<String, int[]> e : groupCounters.entrySet()) { // Duyệt từng nhóm đã thống kê
            String gKey = e.getKey(); // gKey = kết quả e.getKey()
            int[] c = e.getValue(); // c = kết quả e.getValue()
            GrammarGroup g = groupEntityRef.get(gKey); // g = kết quả groupEntityRef.get()
            int existingCount = 0; // Số mẫu hiện có trong nhóm
            if (g != null) { // nếu g có giá trị
                existingCount = existingCountsCache.computeIfAbsent(g.getId(), // Lấy từ cache hoặc truy vấn
                        gid -> grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(gid).size()); // → GrammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc() dòng 18
            }
            groups.add(new GroupSummary(groupLevelRef.get(gKey), groupNameRef.get(gKey), g != null, // Tạo GroupSummary
                    g != null ? g.getId() : null, existingCount, c[0], c[1], c[2],
                    groupDuplicatePatterns.getOrDefault(gKey, List.of()))); // gọi groupDuplicatePatterns.getOrDefault()
        }

        int validCount = (int) rows.stream().filter(GlobalImportRow::valid).count(); // Tổng số dòng hợp lệ
        int dupCount = (int) rows.stream().filter(GlobalImportRow::duplicate).count(); // Tổng số dòng trùng
        int errCount = rows.size() - validCount - dupCount; // Số dòng lỗi còn lại
        int existingGroupCount = (int) groups.stream().filter(GroupSummary::existsInSystem).count(); // Số nhóm đã có
        int newGroupCount = groups.size() - existingGroupCount; // Số nhóm mới
        return new GlobalPreviewResult(validCount, dupCount, errCount, // Trả kết quả JSON về controller
                existingGroupCount > 0, existingGroupCount, newGroupCount, groups, rows);
    }

    // ===== BƯỚC 2 IMPORT TỔNG HỢP: XÁC NHẬN LƯU =====
    // Lưu Dạng/Nhóm mới (nếu chưa có) hoặc gộp vào Dạng/Nhóm đã có sau khi Quản lý xác nhận; bỏ qua mẫu đã có.
    // Gọi từ ContentPortalController khi bấm "Xác nhận import".
    @Transactional // Cả lần import trong 1 transaction
    public GlobalConfirmResult confirmGlobalImport(GlobalConfirmRequest req) {
        if (req == null || req.rows() == null || req.rows().isEmpty()) { // Không có dòng
            throw new IllegalArgumentException("Không có dữ liệu hợp lệ nào để import."); // báo lỗi: Không có dữ liệu hợp lệ nào để import.
        }
        if (req.rows().size() > MAX_ROWS) { // Quá 500 dòng
            throw new IllegalArgumentException("Tối đa " + MAX_ROWS + " dòng mỗi lần import."); // báo lỗi: Tối đa
        }

        Map<String, GrammarGroup> existingByKey = new HashMap<>(); // Map khóa nhóm -> nhóm đã có
        for (GrammarGroup g : groupRepository.findAllByOrderByLevelAscGroupNoAsc()) { // duyệt từng g trong groupRepository.findAllByOrderByLevelAs… → GrammarGroupRepository.findAllByOrderByLevelAscGroupNoAsc() dòng 26
            if (g.getLevel() != null && g.getNameVi() != null) { // nếu g.getLevel() có giá trị và g.getNameVi() có giá trị
                existingByKey.putIfAbsent(groupKey(g.getLevel(), g.getNameVi()), g); // gọi existingByKey.putIfAbsent() → GrammarExcelService.groupKey() dòng 722
            }
        }

        List<String> existingLabels = new ArrayList<>(); // Nhãn các nhóm đã có xuất hiện trong file
        for (GlobalImportRow row : req.rows()) { // Duyệt dòng để kiểm tra
            if (row.level() < 1 || row.level() > 6 || row.groupName() == null || row.groupName().isBlank()) { // Cấp hoặc tên nhóm sai -> dừng
                throw new IllegalArgumentException("Dòng " + row.rowNo() + ": Cấp TOPIK hoặc Dạng/Nhóm không hợp lệ."); // báo lỗi: Dòng
            }
            GrammarGroup found = existingByKey.get(groupKey(row.level(), row.groupName())); // Tìm nhóm đã có → GrammarExcelService.groupKey() dòng 722
            if (found != null) { // nếu found có giá trị
                String label = "TOPIK " + row.level() + " · " + found.getNameVi(); // Nhãn "TOPIK x · tên"
                if (!existingLabels.contains(label)) existingLabels.add(label); // Không lặp nhãn
            }
        }

        if (!existingLabels.isEmpty() && !req.confirmMergeExisting() && !req.skipExistingGroups()) { // Có nhóm đã tồn tại mà người dùng chưa chọn gộp hay bỏ qua -> yêu cầu xác nhận
            throw new IllegalArgumentException("Phát hiện Dạng/Nhóm đã có trong hệ thống (" // báo lỗi: Phát hiện Dạng/Nhóm đã có trong hệ thống (
                    + String.join(", ", existingLabels) // tiếp biểu thức của dòng trên
                    + "). Vui lòng xác nhận gộp vào Dạng/Nhóm đã có hoặc chọn bỏ qua Dạng/Nhóm trùng."); // tiếp biểu thức của dòng trên
        }

        Map<Integer, Set<String>> patternsInGroup = new HashMap<>(); // Id nhóm -> tập mẫu đã có
        Map<Integer, Integer> maxOrderInGroup = new HashMap<>(); // Id nhóm -> sortOrder lớn nhất
        Set<String> createdGroupNames = new LinkedHashSet<>(); // Tên nhóm vừa tạo mới
        Set<String> mergedGroupNames = new LinkedHashSet<>(); // Tên nhóm được gộp
        List<String> skippedItems = new ArrayList<>(); // Mục bị bỏ qua
        List<String> errors = new ArrayList<>(); // Lỗi
        int createdGrammars = 0; // Số mẫu tạo được

        for (GlobalImportRow row : req.rows()) { // Duyệt từng dòng để lưu
            String cleanGroup = row.groupName().trim(); // Tên nhóm sạch
            String gKey = groupKey(row.level(), cleanGroup); // Khóa nhóm → GrammarExcelService.groupKey() dòng 722
            GrammarGroup target = existingByKey.get(gKey); // Nhóm đích (null nếu chưa có)
            boolean existedBefore = (target != null) && !createdGroupNames.contains("TOPIK " + row.level() + " · " + target.getNameVi()); // Nhóm có từ trước lần import này (không phải vừa tạo)

            if (existedBefore && req.skipExistingGroups()) { // Người dùng chọn bỏ qua nhóm đã có
                skippedItems.add(row.pattern() + " (TOPIK " + row.level() + " · " + target.getNameVi() + " — Bỏ qua nhóm đã có)"); // gọi skippedItems.add()
                continue; // bỏ qua, xét phần tử tiếp theo
            }

            if (target == null) { // Nhóm chưa có -> tạo mới
                GrammarGroupForm gForm = new GrammarGroupForm(); // Form nhóm
                gForm.setLevel((short) row.level()); // Cấp
                gForm.setNameVi(cleanGroup); // Tên
                target = createGroupInternal(gForm); // Hàm phụ createGroupInternal(): tạo nhóm (qua GrammarGroupService nếu có) → GrammarExcelService.createGroupInternal() dòng 611
                existingByKey.put(gKey, target); // Ghi vào map để các dòng sau dùng lại
                createdGroupNames.add("TOPIK " + row.level() + " · " + target.getNameVi()); // Ghi nhận nhóm mới
            } else if (existedBefore) { // Nhóm đã có -> gộp
                mergedGroupNames.add("TOPIK " + row.level() + " · " + target.getNameVi()); // gọi mergedGroupNames.add()
            }

            final Integer gid = target.getId(); // Id nhóm đích
            Set<String> existingPatterns = patternsInGroup.computeIfAbsent(gid, id -> { // Lấy (hoặc nạp) tập mẫu đã có của nhóm
                Set<String> s = new HashSet<>(); // s = tạo mới HashSet<>
                int maxOrd = 0; // maxOrd = 0
                for (Grammar g : grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(id)) { // Truy vấn mẫu của nhóm → GrammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc() dòng 18
                    s.add(key(g.getPattern())); // gọi s.add() → GrammarExcelService.key() dòng 738
                    if (g.getSortOrder() != null) maxOrd = Math.max(maxOrd, g.getSortOrder()); // Cập nhật thứ tự lớn nhất
                }
                maxOrderInGroup.put(id, maxOrd); // Lưu thứ tự lớn nhất
                return s; // trả s
            });

            String pattern = Objects.toString(row.pattern(), "").trim(); // Chuẩn hóa mẫu
            if (!existingPatterns.add(key(pattern))) { // Đã có -> bỏ qua → GrammarExcelService.key() dòng 738
                skippedItems.add(pattern + " (TOPIK " + row.level() + " · " + target.getNameVi() + " — Đã có trong nhóm)"); // gọi skippedItems.add()
                continue; // bỏ qua, xét phần tử tiếp theo
            }

            int nextOrd = maxOrderInGroup.getOrDefault(gid, 0) + 1; // Thứ tự tiếp theo
            maxOrderInGroup.put(gid, nextOrd); // Cập nhật

            GrammarForm form = buildGrammarForm(gid, target.getLevel(), pattern, row.translation(), // Tạo GrammarForm DRAFT → GrammarExcelService.buildGrammarForm() dòng 635
                    row.meaning(), row.explanation(), row.notes(), row.frequent(), row.exampleKo(), row.exampleVi(),
                    (short) Math.min(Short.MAX_VALUE, nextOrd)); // tiếp câu lệnh của dòng trên
            try { // bắt lỗi cho khối lệnh bên dưới
                grammarService.saveGrammar(form); // Gọi GrammarService.saveGrammar() dòng 173
                createdGrammars++; // Tăng đếm
            } catch (Exception e) { // nếu gặp lỗi Exception
                errors.add("Dòng " + row.rowNo() + ": " + e.getMessage()); // Ghi lỗi
            }
        }

        return new GlobalConfirmResult(createdGrammars, createdGroupNames.size(), mergedGroupNames.size(), // Trả kết quả về controller
                skippedItems.size(), new ArrayList<>(createdGroupNames), new ArrayList<>(mergedGroupNames),
                skippedItems, errors); // tiếp câu lệnh của dòng trên
    }

    // Hàm phụ: tạo Dạng/Nhóm mới. Ưu tiên GrammarGroupService.saveGroup() (có validate); nếu null (test) thì tự tìm số nhóm trống 1-14 và lưu
    // [Luồng] Gọi từ: GrammarExcelService.confirmGlobalImport() dòng 565
    private GrammarGroup createGroupInternal(GrammarGroupForm gForm) {
        if (groupService != null) { // nếu groupService có giá trị
            return groupService.saveGroup(gForm); // Gọi GrammarGroupService.saveGroup() dòng 89
        }
        List<GrammarGroup> sameLevel = groupRepository.findByLevelOrderByGroupNoAsc(gForm.getLevel()); // Các nhóm cùng cấp → GrammarGroupRepository.findByLevelOrderByGroupNoAsc() dòng 19
        Set<Short> used = new HashSet<>(); // Số nhóm đã dùng
        sameLevel.forEach(g -> used.add(g.getGroupNo())); // Ghi các số đã dùng
        short freeNo = 0; // Số nhóm trống
        for (short no = 1; no <= 14; no++) { // Tìm số nhỏ nhất chưa dùng trong 1-14
            if (!used.contains(no)) { freeNo = no; break; } // nếu !used.contains(no)
        }
        if (freeNo == 0) { // Hết chỗ
            throw new IllegalArgumentException("Mỗi cấp TOPIK chỉ có tối đa 14 dạng/nhóm ngữ pháp."); // báo lỗi: Mỗi cấp TOPIK chỉ có tối đa 14 dạng/nhóm ngữ pháp.
        }
        GrammarGroup g = new GrammarGroup(); // Tạo entity nhóm
        g.setLevel(gForm.getLevel()); // gọi g.setLevel()
        g.setGroupNo(freeNo); // gọi g.setGroupNo()
        g.setNameVi(gForm.getNameVi().trim()); // gọi g.setNameVi()
        g.setStatus("ACTIVE"); // Trạng thái ACTIVE
        return groupRepository.save(g); // Lưu DB
    }

    // Hàm phụ: tạo GrammarForm (trạng thái DRAFT) kèm tối đa 1 ví dụ từ dữ liệu dòng Excel
    // [Luồng] Gọi từ: GrammarExcelService.confirmImport() dòng 281, GrammarExcelService.confirmGlobalImport() dòng 593
    private static GrammarForm buildGrammarForm(Integer groupId, Short level, String pattern, String translation,
                                                String meaning, String explanation, String notes, boolean frequent, // meaning = nghĩa; explanation = giải thích; notes = notes; frequent = thường gặp
                                                String exampleKo, String exampleVi, short sortOrder) { // exampleKo = tiếng Hàn ví dụ; exampleVi = tiếng Việt ví dụ; sortOrder = đơn thứ tự
        GrammarForm form = new GrammarForm(); // Form mới
        form.setGroupId(groupId); // Nhóm
        form.setLevel(level); // Cấp
        form.setPattern(pattern); // Mẫu
        form.setTranslation(translation); // Bản dịch ngắn
        form.setMeaning(meaning); // Ý nghĩa
        form.setExplanation(explanation); // Giải thích
        form.setNotes(notes); // Ghi chú
        form.setIsFrequent(frequent); // Thường gặp
        form.setStatus("DRAFT"); // Luôn lưu dạng Bản nháp
        form.setSortOrder(sortOrder); // Thứ tự
        List<GrammarExampleForm> examples = new ArrayList<>(); // Danh sách ví dụ
        if (exampleKo != null && !exampleKo.isBlank()) { // Có ví dụ tiếng Hàn
            GrammarExampleForm ex = new GrammarExampleForm(); // Form ví dụ
            ex.setSentenceKo(exampleKo); // Câu Hàn
            ex.setSentenceVi(exampleVi); // Câu Việt
            ex.setSortOrder((short) 1); // Thứ tự 1
            examples.add(ex); // Thêm ví dụ
        }
        form.setExamples(examples); // Gán danh sách ví dụ
        return form; // Trả form
    }

    // Hàm phụ: kiểm tra file upload (có file, đuôi .xlsx/.xls, tối đa 5MB)
    // [Luồng] Gọi từ: GrammarExcelService.previewGlobal() dòng 370
    private void validateUploadedExcelFile(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Vui lòng chọn file Excel."); // nếu file chưa có hoặc file rỗng -> báo lỗi
        String name = Objects.toString(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT); // name = kết quả file.getOriginalFilename()
        if (!name.endsWith(".xlsx") && !name.endsWith(".xls")) { // nếu !name.endsWith(".xlsx") và !name.endsWith(".xls")
            throw new IllegalArgumentException("Chỉ hỗ trợ file Excel .xlsx hoặc .xls."); // báo lỗi: Chỉ hỗ trợ file Excel .xlsx hoặc .xls.
        }
        if (file.getSize() > MAX_FILE_BYTES) { // nếu file.getSize() > MAX_FILE_BYTES
            throw new IllegalArgumentException("File quá lớn (tối đa 5MB)."); // báo lỗi: File quá lớn (tối đa 5MB).
        }
    }

    // Hàm phụ: kiểm tra 4 tiêu đề đầu của file import tổng hợp (Cấp, Dạng/Nhóm, Mẫu ngữ pháp, Bản dịch)
    // [Luồng] Gọi từ: GrammarExcelService.previewGlobal() dòng 393
    private void checkGlobalHeader(Row header, DataFormatter fmt) {
        String c0 = header == null ? "" : fmt.formatCellValue(header.getCell(0)).trim().toLowerCase(Locale.ROOT); // c0 = kết quả fmt.formatCellValue()
        String c1 = header == null ? "" : fmt.formatCellValue(header.getCell(1)).trim().toLowerCase(Locale.ROOT); // c1 = kết quả fmt.formatCellValue()
        String c2 = header == null ? "" : fmt.formatCellValue(header.getCell(2)).trim().toLowerCase(Locale.ROOT); // c2 = kết quả fmt.formatCellValue()
        String c3 = header == null ? "" : fmt.formatCellValue(header.getCell(3)).trim().toLowerCase(Locale.ROOT); // c3 = kết quả fmt.formatCellValue()
        if (!(c0.contains("topik") || c0.contains("cấp")) || !(c1.contains("dạng") || c1.contains("nhóm")) // Sai tiêu đề -> lỗi
                || !c2.startsWith("mẫu ngữ pháp") || !c3.startsWith("bản dịch")) {
            throw new IllegalArgumentException("Sai định dạng file: hãy dùng đúng file mẫu Dạng/Nhóm & Ngữ pháp (dòng 1: \"Cấp TOPIK (*)\", \"Dạng/Nhóm ngữ pháp (*)\", \"Mẫu ngữ pháp (*)\", \"Bản dịch ngắn (*)\", ...)."); // báo lỗi: Sai định dạng file: hãy dùng đúng file mẫu Dạng/N…
        }
    }

    // Hàm phụ: kiểm tra các cột mẫu ngữ pháp, thêm thông báo lỗi vào danh sách errors truyền vào
    // [Luồng] Gọi từ: GrammarExcelService.previewGlobal() dòng 424
    private static void validateGrammarFields(String pattern, String translation, String meaning, String explanation,
                                              String notes, String frequentRaw, String exKo, String exVi, List<String> errors) { // notes = notes; frequentRaw = frequent Raw; exKo = ex Ko; exVi = ex Vi; errors = errors
        if (pattern.isEmpty()) errors.add("Thiếu mẫu ngữ pháp"); // nếu pattern rỗng
        else if (pattern.length() > 100) errors.add("Mẫu ngữ pháp quá 100 ký tự"); // ngược lại, nếu pattern.length() > 100) errors.add("Mẫu ngữ pháp quá 100 ký tự"
        if (translation.isEmpty()) errors.add("Thiếu bản dịch ngắn"); // nếu translation rỗng
        else if (translation.length() > 200) errors.add("Bản dịch quá 200 ký tự"); // ngược lại, nếu translation.length() > 200) errors.add("Bản dịch quá 200 ký tự"
        if (meaning.length() > 1000) errors.add("Ý nghĩa quá 1000 ký tự"); // nếu meaning.length() > 1000
        if (explanation.length() > 4000) errors.add("Giải thích quá 4000 ký tự"); // nếu explanation.length() > 4000
        if (notes.length() > 4000) errors.add("Ghi chú quá 4000 ký tự"); // nếu notes.length() > 4000
        if (parseYesNo(frequentRaw) == null) errors.add("Cột Quan trọng chỉ nhận Có hoặc Không"); // nếu parseYesNo(frequentRaw) == null → GrammarExcelService.parseYesNo() dòng 744
        if (exKo.isEmpty() != exVi.isEmpty()) errors.add("Ví dụ phải có đủ câu tiếng Hàn và câu dịch"); // nếu exKo rỗng != exVi rỗng
        if (exKo.length() > 500 || exVi.length() > 500) errors.add("Câu ví dụ quá 500 ký tự"); // nếu exKo.length() > 500 hoặc exVi.length() > 500
    }

    // Hàm phụ: đọc cấp TOPIK từ ô Excel ("3", "TOPIK 3"...) -> 1..6, trống dùng defaultLevel, sai trả 0
    // [Luồng] Gọi từ: GrammarExcelService.previewGlobal() dòng 408
    private static int parseTopikLevel(String raw, Integer defaultLevel) {
        String s = raw == null ? "" : raw.trim(); // s = kết quả raw.trim()
        if (s.isEmpty()) { // nếu s rỗng
            return (defaultLevel != null && defaultLevel >= 1 && defaultLevel <= 6) ? defaultLevel : 0; // trả (defaultLevel != null && defaultLevel >= 1 && def…
        }
        String digits = s.replaceAll("\\D", ""); // Chỉ giữ chữ số
        if (digits.isEmpty()) return 0;
        try { // bắt lỗi cho khối lệnh bên dưới
            int val = Integer.parseInt(digits); // val = Integer.parseInt(digits)
            return (val >= 1 && val <= 6) ? val : 0; // trả (val >= 1 && val <= 6) ? val : 0
        } catch (NumberFormatException e) { // nếu gặp lỗi NumberFormatException
            return 0; // trả 0
        }
    }

    // Hàm phụ: khóa nhóm = "cấp::tên nhóm chuẩn hóa" (bỏ khoảng trắng thừa, viết thường)
    // [Luồng] Gọi từ: GrammarExcelService.previewGlobal() dòng 375, 420, 428 …, GrammarExcelService.confirmGlobalImport() dòng 520, 529, 552
    private static String groupKey(int level, String groupName) {
        return level + "::" + (groupName == null ? "" : groupName.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT)); // trả kết quả của groupName.trim()
    }

    // ======================= TIỆN ÍCH =======================

    // Hàm phụ: lấy nhóm theo id, thiếu/không có -> IllegalArgumentException
    // [Luồng] Gọi từ: GrammarExcelService.buildTemplate() dòng 107, GrammarExcelService.preview() dòng 177, GrammarExcelService.confirmImport() dòng 261
    private GrammarGroup requireGroup(Integer groupId) {
        if (groupId == null) throw new IllegalArgumentException("Thiếu nhóm ngữ pháp cần nhập."); // nếu groupId chưa có -> báo lỗi
        return groupRepository.findById(groupId) // trả kết quả của groupRepository.findById()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhóm ngữ pháp.")); // không có thì báo lỗi
    }

    // Hàm phụ: chuẩn hóa mẫu ngữ pháp để so trùng
    // [Luồng] Gọi từ: GrammarExcelService.preview() dòng 186, GrammarExcelService.validateRow() dòng 246, GrammarExcelService.confirmImport() dòng 269, 277, GrammarExcelService.previewGlobal() dòng 429, 435, GrammarExcelService.confirmGlobalImport() dòng 577, 585
    private static String key(String pattern) {
        return pattern == null ? "" : pattern.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT); // trả kết quả của pattern.trim()
    }

    // Hàm phụ: "Có/co/x/yes/true/1/quan trọng" -> true; trống/"Không/no/false/0" -> false; khác -> null (lỗi)
    // [Luồng] Gọi từ: GrammarExcelService.validateRow() dòng 241, GrammarExcelService.previewGlobal() dòng 425, GrammarExcelService.validateGrammarFields() dòng 698
    private static Boolean parseYesNo(String raw) {
        String v = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT); // v = kết quả raw.trim()
        if (v.isEmpty() || v.equals("không") || v.equals("khong") || v.equals("no") || v.equals("false") || v.equals("0")) // nếu v rỗng hoặc v.equals("không") hoặc v.equals("khong") hoặc v.equals("n…
            return false; // trả false
        if (v.equals("có") || v.equals("co") || v.equals("x") || v.equals("yes") || v.equals("true") || v.equals("1") // nếu v.equals("có") hoặc v.equals("co") hoặc v.equals("x") hoặc v.equals("…
                || v.equals("quan trọng")) // tiếp biểu thức của dòng trên
            return true; // trả true
        return null; // trả null
    }
}
