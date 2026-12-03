package com.hottopik.service;

import com.hottopik.dto.GrammarExampleForm;
import com.hottopik.dto.GrammarForm;
import com.hottopik.dto.GrammarGroupForm;
import com.hottopik.entity.Grammar;
import com.hottopik.entity.GrammarGroup;
import com.hottopik.repository.GrammarGroupRepository;
import com.hottopik.repository.GrammarRepository;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * Tải file mẫu và import Excel cho Kho ngữ pháp, theo 2 bước giống module Hán tự:
 * preview() đọc và kiểm tra từng dòng (không ghi DB), confirmImport() lưu các dòng hợp lệ dưới dạng Bản nháp.
 * File không chứa cấp/nhóm: mọi dòng được nhập vào đúng nhóm đang mở trên màn hình Content Manager.
 */
@Service
public class GrammarExcelService {

    static final String[] HEADERS = {
            "Mẫu ngữ pháp (*)", "Bản dịch ngắn (*)", "Ý nghĩa chi tiết", "Giải thích / Cấu trúc",
            "Ghi chú", "Thường gặp (Có/Không)", "Ví dụ tiếng Hàn", "Dịch ví dụ tiếng Việt"
    };
    static final String[] GLOBAL_HEADERS = {
            "Cấp TOPIK (*)", "Dạng/Nhóm ngữ pháp (*)", "Mẫu ngữ pháp (*)", "Bản dịch ngắn (*)",
            "Ý nghĩa chi tiết", "Giải thích / Cấu trúc", "Ghi chú", "Thường gặp (Có/Không)",
            "Ví dụ tiếng Hàn", "Dịch ví dụ tiếng Việt"
    };
    private static final int MAX_ROWS = 500;
    private static final long MAX_FILE_BYTES = 5L * 1024 * 1024;

    private final GrammarRepository grammarRepository;
    private final GrammarGroupRepository groupRepository;
    private final GrammarService grammarService;
    private final GrammarGroupService groupService;

    public GrammarExcelService(GrammarRepository grammarRepository, GrammarGroupRepository groupRepository,
                               GrammarService grammarService) {
        this(grammarRepository, groupRepository, grammarService, null);
    }

    @Autowired
    public GrammarExcelService(GrammarRepository grammarRepository, GrammarGroupRepository groupRepository,
                               GrammarService grammarService, GrammarGroupService groupService) {
        this.grammarRepository = grammarRepository;
        this.groupRepository = groupRepository;
        this.grammarService = grammarService;
        this.groupService = groupService;
    }

    /** Một dòng đã đọc từ Excel kèm kết quả kiểm tra; JS hiển thị và gửi lại các dòng hợp lệ khi xác nhận. */
    public record ImportRow(int rowNo, String pattern, String translation, String meaning, String explanation,
                            String notes, boolean frequent, String exampleKo, String exampleVi,
                            boolean valid, String message) {}

    public record PreviewResult(String groupName, int level, int validCount, int errorCount, List<ImportRow> rows) {}

    public record ConfirmResult(int created, List<String> errors) {}

    /** Dòng preview cho import cả Dạng/Nhóm và Ngữ pháp ở Kho ngữ pháp TOPIK 1–6. */
    public record GlobalImportRow(int rowNo, int level, String groupName, Integer existingGroupId, boolean groupExists,
                                  String pattern, String translation, String meaning, String explanation, String notes,
                                  boolean frequent, String exampleKo, String exampleVi,
                                  boolean valid, boolean duplicate, String message) {}

    public record GroupSummary(int level, String groupName, boolean existsInSystem, Integer existingGroupId,
                               int existingGrammarCount, int validCount, int duplicateCount, int errorCount,
                               List<String> duplicatePatterns) {}

    public record GlobalPreviewResult(int validCount, int duplicateCount, int errorCount,
                                      boolean hasExistingGroups, int existingGroupCount, int newGroupCount,
                                      List<GroupSummary> groups, List<GlobalImportRow> rows) {}

    public record GlobalConfirmRequest(List<GlobalImportRow> rows, boolean confirmMergeExisting, boolean skipExistingGroups) {}

    public record GlobalConfirmResult(int createdGrammars, int createdGroups, int mergedGroups, int skippedDuplicates,
                                      List<String> createdGroupNames, List<String> mergedGroupNames,
                                      List<String> skippedItems, List<String> errors) {}

    // ======================= FILE MẪU =======================

    /** Tạo file Excel mẫu (sheet NguPhap có 2 dòng ví dụ + sheet HuongDan) cho nhóm ngữ pháp được chọn. */
    @Transactional(readOnly = true)
    public byte[] buildTemplate(Integer groupId) {
        GrammarGroup group = requireGroup(groupId);
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Font bold = wb.createFont();
            bold.setBold(true);
            bold.setColor(IndexedColors.WHITE.getIndex());
            CellStyle header = wb.createCellStyle();
            header.setFont(bold);
            header.setFillForegroundColor(IndexedColors.SEA_GREEN.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setWrapText(true);
            header.setVerticalAlignment(VerticalAlignment.CENTER);
            CellStyle wrap = wb.createCellStyle();
            wrap.setWrapText(true);
            wrap.setVerticalAlignment(VerticalAlignment.TOP);

            Sheet sheet = wb.createSheet("NguPhap");
            Row h = sheet.createRow(0);
            h.setHeightInPoints(32);
            for (int i = 0; i < HEADERS.length; i++) {
                Cell c = h.createCell(i);
                c.setCellValue(HEADERS[i]);
                c.setCellStyle(header);
            }
            String[][] samples = {
                    {"-아서/어서", "Vì... nên...", "Diễn tả nguyên nhân, lý do dẫn đến kết quả ở vế sau.",
                            "V/A + 아서/어서", "Không dùng với câu mệnh lệnh, rủ rê.", "Có",
                            "배가 아파서 병원에 갔어요.", "Vì đau bụng nên tôi đã đến bệnh viện."},
                    {"-고 싶다", "Muốn...", "Diễn tả mong muốn của người nói.", "V + 고 싶다", "", "Không",
                            "한국에 가고 싶어요.", "Tôi muốn đi Hàn Quốc."}
            };
            for (int r = 0; r < samples.length; r++) {
                Row row = sheet.createRow(r + 1);
                for (int c = 0; c < samples[r].length; c++) {
                    Cell cell = row.createCell(c);
                    cell.setCellValue(samples[r][c]);
                    cell.setCellStyle(wrap);
                }
            }
            int[] widths = {18, 22, 40, 24, 30, 14, 34, 38};
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
            sheet.createFreezePane(0, 1);

            Sheet guide = wb.createSheet("HuongDan");
            String[] lines = {
                    "HƯỚNG DẪN NHẬP NGỮ PHÁP TỪ EXCEL",
                    "File này dùng để nhập vào nhóm: " + group.getNameVi() + " (TOPIK cấp " + group.getLevel() + ").",
                    "1. Nhập dữ liệu ở sheet \"NguPhap\" từ dòng 2. Giữ nguyên dòng tiêu đề và thứ tự cột.",
                    "2. Cột có dấu (*) là bắt buộc. Mẫu ngữ pháp tối đa 100 ký tự, Bản dịch ngắn tối đa 200 ký tự, Ý nghĩa tối đa 1000 ký tự.",
                    "3. Cột \"Quan trọng\": ghi Có hoặc Không (để trống = Không).",
                    "4. Ví dụ tiếng Hàn và Dịch ví dụ tiếng Việt phải điền cả hai hoặc bỏ trống cả hai (mỗi câu tối đa 500 ký tự).",
                    "5. Mẫu ngữ pháp trùng với mẫu đã có trong nhóm, hoặc trùng nhau trong file, sẽ bị bỏ qua.",
                    "6. Mọi dòng hợp lệ được lưu ở trạng thái Bản nháp. Tối đa " + MAX_ROWS + " dòng mỗi lần nhập.",
                    "7. Xóa 2 dòng ví dụ mẫu trước khi nhập nếu không muốn thêm chúng vào hệ thống."
            };
            for (int i = 0; i < lines.length; i++) guide.createRow(i).createCell(0).setCellValue(lines[i]);
            guide.setColumnWidth(0, 120 * 256);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Không tạo được file mẫu Excel.", e);
        }
    }

    // ======================= BƯỚC 1: XEM TRƯỚC =======================

    /** Đọc file Excel và kiểm tra từng dòng (thiếu dữ liệu, trùng trong nhóm / trong file, sai định dạng); chưa lưu gì vào database. */
    @Transactional(readOnly = true)
    public PreviewResult preview(MultipartFile file, Integer groupId) {
        GrammarGroup group = requireGroup(groupId);
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Vui lòng chọn file Excel.");
        String name = Objects.toString(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT);
        if (!name.endsWith(".xlsx") && !name.endsWith(".xls"))
            throw new IllegalArgumentException("Chỉ hỗ trợ file Excel .xlsx hoặc .xls.");
        if (file.getSize() > MAX_FILE_BYTES) throw new IllegalArgumentException("File quá lớn (tối đa 5MB).");

        Set<String> existing = new HashSet<>();
        for (Grammar g : grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(groupId))
            existing.add(key(g.getPattern()));

        List<ImportRow> rows = new ArrayList<>();
        Set<String> seenInFile = new HashSet<>();
        DataFormatter fmt = new DataFormatter();
        try (InputStream is = file.getInputStream(); Workbook wb = WorkbookFactory.create(is)) {
            Sheet sheet = wb.getSheetAt(0);
            checkHeader(sheet.getRow(0), fmt);
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                String[] v = new String[HEADERS.length];
                boolean blank = true;
                for (int c = 0; c < HEADERS.length; c++) {
                    v[c] = row == null ? "" : fmt.formatCellValue(row.getCell(c)).trim();
                    if (!v[c].isEmpty()) blank = false;
                }
                if (blank) continue;
                if (rows.size() >= MAX_ROWS)
                    throw new IllegalArgumentException("File có quá " + MAX_ROWS + " dòng dữ liệu. Vui lòng chia nhỏ file.");
                rows.add(validateRow(r + 1, v, existing, seenInFile));
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Không đọc được file Excel. Hãy dùng đúng file mẫu (.xlsx).");
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("File không có dòng dữ liệu nào (dữ liệu bắt đầu từ dòng 2).");

        int valid = (int) rows.stream().filter(ImportRow::valid).count();
        return new PreviewResult(group.getNameVi(), group.getLevel(), valid, rows.size() - valid, rows);
    }

    private void checkHeader(Row header, DataFormatter fmt) {
        String first = header == null ? "" : fmt.formatCellValue(header.getCell(0)).trim().toLowerCase(Locale.ROOT);
        String second = header == null ? "" : fmt.formatCellValue(header.getCell(1)).trim().toLowerCase(Locale.ROOT);
        if (!first.startsWith("mẫu ngữ pháp") || !second.startsWith("bản dịch"))
            throw new IllegalArgumentException("Sai định dạng file: dòng 1 phải là tiêu đề của file mẫu "
                    + "(\"Mẫu ngữ pháp (*)\", \"Bản dịch ngắn (*)\", ...). Hãy tải file mẫu và nhập lại.");
    }

    private ImportRow validateRow(int rowNo, String[] v, Set<String> existing, Set<String> seenInFile) {
        String pattern = v[0], translation = v[1], meaning = v[2], explanation = v[3], notes = v[4];
        String exKo = v[6], exVi = v[7];
        List<String> errors = new ArrayList<>();
        if (pattern.isEmpty()) errors.add("Thiếu mẫu ngữ pháp");
        else if (pattern.length() > 100) errors.add("Mẫu ngữ pháp quá 100 ký tự");
        if (translation.isEmpty()) errors.add("Thiếu bản dịch ngắn");
        else if (translation.length() > 200) errors.add("Bản dịch quá 200 ký tự");
        if (meaning.length() > 1000) errors.add("Ý nghĩa quá 1000 ký tự");
        if (explanation.length() > 4000) errors.add("Giải thích quá 4000 ký tự");
        if (notes.length() > 4000) errors.add("Ghi chú quá 4000 ký tự");
        Boolean frequent = parseYesNo(v[5]);
        if (frequent == null) errors.add("Cột Quan trọng chỉ nhận Có hoặc Không");
        if (exKo.isEmpty() != exVi.isEmpty()) errors.add("Ví dụ phải có đủ câu tiếng Hàn và câu dịch");
        if (exKo.length() > 500 || exVi.length() > 500) errors.add("Câu ví dụ quá 500 ký tự");
        if (!pattern.isEmpty()) {
            String k = key(pattern);
            if (existing.contains(k)) errors.add("Đã có trong nhóm này");
            else if (!seenInFile.add(k)) errors.add("Trùng với dòng phía trên trong file");
        }
        boolean ok = errors.isEmpty();
        return new ImportRow(rowNo, pattern, translation, meaning, explanation, notes,
                Boolean.TRUE.equals(frequent), exKo, exVi, ok, ok ? "Hợp lệ" : String.join("; ", errors));
    }

    // ======================= BƯỚC 2: XÁC NHẬN LƯU =======================

    /**
     * Lưu lại các dòng hợp lệ do trình duyệt gửi về. Không tin dữ liệu client: kiểm tra trùng lần nữa,
     * ép nhóm/cấp theo groupId và trạng thái DRAFT; mỗi dòng lưu qua GrammarService.saveGrammar (validate đầy đủ).
     */
    public ConfirmResult confirmImport(Integer groupId, List<ImportRow> rows) {
        GrammarGroup group = requireGroup(groupId);
        if (rows == null || rows.isEmpty()) throw new IllegalArgumentException("Không có dòng hợp lệ nào để lưu.");
        if (rows.size() > MAX_ROWS) throw new IllegalArgumentException("Tối đa " + MAX_ROWS + " dòng mỗi lần nhập.");

        List<Grammar> current = grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(groupId);
        Set<String> existing = new HashSet<>();
        int nextOrder = 0;
        for (Grammar g : current) {
            existing.add(key(g.getPattern()));
            if (g.getSortOrder() != null) nextOrder = Math.max(nextOrder, g.getSortOrder());
        }

        int created = 0;
        List<String> errors = new ArrayList<>();
        for (ImportRow row : rows) {
            String pattern = Objects.toString(row.pattern(), "").trim();
            if (!existing.add(key(pattern))) {
                errors.add("Dòng " + row.rowNo() + ": \"" + pattern + "\" đã có trong nhóm, bỏ qua.");
                continue;
            }
            GrammarForm form = buildGrammarForm(group.getId(), group.getLevel(), pattern, row.translation(),
                    row.meaning(), row.explanation(), row.notes(), row.frequent(), row.exampleKo(), row.exampleVi(),
                    (short) Math.min(Short.MAX_VALUE, ++nextOrder));
            try {
                grammarService.saveGrammar(form);
                created++;
            } catch (Exception e) {
                errors.add("Dòng " + row.rowNo() + ": " + e.getMessage());
            }
        }
        return new ConfirmResult(created, errors);
    }

    // ======================= NHẬP TỔNG HỢP: DẠNG/NHÓM + NGỮ PHÁP (TOPIK 1–6) =======================

    /** Tạo file Excel mẫu gồm cột Cấp TOPIK, Dạng/Nhóm và toàn bộ thông tin mẫu ngữ pháp. */
    public byte[] buildGlobalTemplate(Integer defaultLevel) {
        int lvl = (defaultLevel != null && defaultLevel >= 1 && defaultLevel <= 6) ? defaultLevel : 1;
        int nextLvl = Math.min(6, lvl + 1);
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Font bold = wb.createFont();
            bold.setBold(true);
            bold.setColor(IndexedColors.WHITE.getIndex());
            CellStyle header = wb.createCellStyle();
            header.setFont(bold);
            header.setFillForegroundColor(IndexedColors.SEA_GREEN.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setWrapText(true);
            header.setVerticalAlignment(VerticalAlignment.CENTER);
            CellStyle wrap = wb.createCellStyle();
            wrap.setWrapText(true);
            wrap.setVerticalAlignment(VerticalAlignment.TOP);

            Sheet sheet = wb.createSheet("DangNhomVaNguPhap");
            Row h = sheet.createRow(0);
            h.setHeightInPoints(32);
            for (int i = 0; i < GLOBAL_HEADERS.length; i++) {
                Cell c = h.createCell(i);
                c.setCellValue(GLOBAL_HEADERS[i]);
                c.setCellStyle(header);
            }
            String[][] samples = {
                    {String.valueOf(lvl), "Diễn tả nguyên nhân", "-아서/어서", "Vì... nên...",
                            "Diễn tả nguyên nhân, lý do dẫn đến kết quả ở vế sau.", "V/A + 아서/어서",
                            "Không dùng với câu mệnh lệnh, rủ rê.", "Có",
                            "배가 아파서 병원에 갔어요.", "Vì đau bụng nên tôi đã đến bệnh viện."},
                    {String.valueOf(nextLvl), "Diễn tả mong muốn", "-고 싶다", "Muốn...",
                            "Diễn tả mong muốn của người nói.", "V + 고 싶다", "", "Không",
                            "한국에 가고 싶어요.", "Tôi muốn đi Hàn Quốc."}
            };
            for (int r = 0; r < samples.length; r++) {
                Row row = sheet.createRow(r + 1);
                for (int c = 0; c < samples[r].length; c++) {
                    Cell cell = row.createCell(c);
                    cell.setCellValue(samples[r][c]);
                    cell.setCellStyle(wrap);
                }
            }
            int[] widths = {14, 24, 18, 22, 36, 22, 28, 14, 32, 36};
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
            sheet.createFreezePane(0, 1);

            Sheet guide = wb.createSheet("HuongDan");
            String[] lines = {
                    "HƯỚNG DẪN IMPORT DẠNG/NHÓM & NGỮ PHÁP THEO TOPIK 1–6",
                    "1. Nhập dữ liệu ở sheet 1 từ dòng 2. Giữ nguyên dòng tiêu đề và thứ tự 10 cột.",
                    "2. Cột \"Cấp TOPIK (*)\": nhập số từ 1 đến 6 (hoặc TOPIK 1..6).",
                    "3. Cột \"Dạng/Nhóm ngữ pháp (*)\": tối đa 100 ký tự. Nếu cấp TOPIK đó chưa có nhóm này, hệ thống sẽ tạo mới; nếu đã có, hệ thống sẽ báo để Quản lý xác nhận gộp vào nhóm đã có.",
                    "4. Các mẫu ngữ pháp đã tồn tại trong Dạng/Nhóm đó sẽ được báo cáo rõ và KHÔNG import trùng.",
                    "5. Cột \"Quan trọng\": ghi Có hoặc Không. Ví dụ tiếng Hàn và Dịch ví dụ phải điền đủ cả hai hoặc cùng để trống.",
                    "6. Tối đa " + MAX_ROWS + " dòng mỗi lần import. Mọi mẫu mới tạo ở trạng thái Bản nháp."
            };
            for (int i = 0; i < lines.length; i++) guide.createRow(i).createCell(0).setCellValue(lines[i]);
            guide.setColumnWidth(0, 130 * 256);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Không tạo được file mẫu Excel.", e);
        }
    }

    /** Bước 1: Đọc file Excel, đối chiếu Cấp TOPIK + Dạng/Nhóm đã có hay mới + kiểm tra mẫu trùng trong nhóm. */
    @Transactional(readOnly = true)
    public GlobalPreviewResult previewGlobal(MultipartFile file, Integer defaultLevel) {
        validateUploadedExcelFile(file);

        Map<String, GrammarGroup> existingGroupsByKey = new HashMap<>();
        for (GrammarGroup g : groupRepository.findAllByOrderByLevelAscGroupNoAsc()) {
            if (g.getLevel() != null && g.getNameVi() != null) {
                existingGroupsByKey.putIfAbsent(groupKey(g.getLevel(), g.getNameVi()), g);
            }
        }
        Map<Integer, Set<String>> existingPatternsCache = new HashMap<>();
        Map<Integer, Integer> existingCountsCache = new HashMap<>();
        Map<String, Set<String>> seenInFilePerGroup = new HashMap<>();

        List<GlobalImportRow> rows = new ArrayList<>();
        // Lưu thống kê theo từng (level, groupName)
        Map<String, int[]> groupCounters = new LinkedHashMap<>();
        Map<String, GrammarGroup> groupEntityRef = new HashMap<>();
        Map<String, Integer> groupLevelRef = new HashMap<>();
        Map<String, String> groupNameRef = new HashMap<>();
        Map<String, List<String>> groupDuplicatePatterns = new HashMap<>();

        DataFormatter fmt = new DataFormatter();
        try (InputStream is = file.getInputStream(); Workbook wb = WorkbookFactory.create(is)) {
            Sheet sheet = wb.getSheetAt(0);
            checkGlobalHeader(sheet.getRow(0), fmt);
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                String[] v = new String[GLOBAL_HEADERS.length];
                boolean blank = true;
                for (int c = 0; c < GLOBAL_HEADERS.length; c++) {
                    v[c] = row == null ? "" : fmt.formatCellValue(row.getCell(c)).trim();
                    if (!v[c].isEmpty()) blank = false;
                }
                if (blank) continue;
                if (rows.size() >= MAX_ROWS) {
                    throw new IllegalArgumentException("File có quá " + MAX_ROWS + " dòng dữ liệu. Vui lòng chia nhỏ file.");
                }

                int rowNo = r + 1;
                int level = parseTopikLevel(v[0], defaultLevel);
                String rawGroup = v[1];
                String pattern = v[2], translation = v[3], meaning = v[4], explanation = v[5], notes = v[6];
                String exKo = v[8], exVi = v[9];

                List<String> errors = new ArrayList<>();
                boolean isDup = false;
                if (level < 1 || level > 6) errors.add("Cấp TOPIK phải từ 1 đến 6");
                if (rawGroup.isEmpty()) errors.add("Thiếu tên Dạng/Nhóm");
                else if (rawGroup.length() > 100) errors.add("Tên Dạng/Nhóm tối đa 100 ký tự");

                GrammarGroup matchedGroup = (level >= 1 && level <= 6 && !rawGroup.isEmpty())
                        ? existingGroupsByKey.get(groupKey(level, rawGroup)) : null;
                boolean groupExists = matchedGroup != null;
                String canonicalGroup = matchedGroup != null ? matchedGroup.getNameVi().trim() : rawGroup;

                validateGrammarFields(pattern, translation, meaning, explanation, notes, v[7], exKo, exVi, errors);
                Boolean frequent = parseYesNo(v[7]);

                if (level >= 1 && level <= 6 && !canonicalGroup.isEmpty() && !pattern.isEmpty()) {
                    String gKey = groupKey(level, canonicalGroup);
                    String pKey = key(pattern);
                    if (matchedGroup != null) {
                        Set<String> inDb = existingPatternsCache.computeIfAbsent(matchedGroup.getId(), gid -> {
                            List<Grammar> list = grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(gid);
                            existingCountsCache.put(gid, list.size());
                            Set<String> s = new HashSet<>();
                            for (Grammar g : list) s.add(key(g.getPattern()));
                            return s;
                        });
                        if (inDb.contains(pKey)) {
                            isDup = true;
                            errors.add("Đã có trong Dạng/Nhóm \"" + canonicalGroup + "\" — Không import");
                        }
                    }
                    if (!isDup && !seenInFilePerGroup.computeIfAbsent(gKey, k -> new HashSet<>()).add(pKey)) {
                        isDup = true;
                        errors.add("Trùng mẫu ở dòng trên trong file Excel (Dạng/Nhóm \"" + canonicalGroup + "\") — Không import");
                    }
                }

                boolean valid = errors.isEmpty();
                String msg = valid
                        ? (groupExists ? "Hợp lệ (gộp vào Dạng/Nhóm đã có)" : "Hợp lệ (tạo Dạng/Nhóm mới)")
                        : String.join("; ", errors);

                if (level >= 1 && level <= 6 && !canonicalGroup.isEmpty()) {
                    String gKey = groupKey(level, canonicalGroup);
                    int[] counts = groupCounters.computeIfAbsent(gKey, k -> new int[3]);
                    groupEntityRef.putIfAbsent(gKey, matchedGroup);
                    groupLevelRef.putIfAbsent(gKey, level);
                    groupNameRef.putIfAbsent(gKey, canonicalGroup);
                    if (valid) counts[0]++;
                    else if (isDup) {
                        counts[1]++;
                        groupDuplicatePatterns.computeIfAbsent(gKey, k -> new ArrayList<>()).add(pattern);
                    } else {
                        counts[2]++;
                    }
                }

                rows.add(new GlobalImportRow(rowNo, level, canonicalGroup,
                        matchedGroup != null ? matchedGroup.getId() : null, groupExists,
                        pattern, translation, meaning, explanation, notes, Boolean.TRUE.equals(frequent),
                        exKo, exVi, valid, isDup, msg));
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Không đọc được file Excel. Hãy dùng đúng file mẫu Dạng/Nhóm & Ngữ pháp (.xlsx).");
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("File không có dòng dữ liệu nào (dữ liệu bắt đầu từ dòng 2).");

        List<GroupSummary> groups = new ArrayList<>();
        for (Map.Entry<String, int[]> e : groupCounters.entrySet()) {
            String gKey = e.getKey();
            int[] c = e.getValue();
            GrammarGroup g = groupEntityRef.get(gKey);
            int existingCount = 0;
            if (g != null) {
                existingCount = existingCountsCache.computeIfAbsent(g.getId(),
                        gid -> grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(gid).size());
            }
            groups.add(new GroupSummary(groupLevelRef.get(gKey), groupNameRef.get(gKey), g != null,
                    g != null ? g.getId() : null, existingCount, c[0], c[1], c[2],
                    groupDuplicatePatterns.getOrDefault(gKey, List.of())));
        }

        int validCount = (int) rows.stream().filter(GlobalImportRow::valid).count();
        int dupCount = (int) rows.stream().filter(GlobalImportRow::duplicate).count();
        int errCount = rows.size() - validCount - dupCount;
        int existingGroupCount = (int) groups.stream().filter(GroupSummary::existsInSystem).count();
        int newGroupCount = groups.size() - existingGroupCount;
        return new GlobalPreviewResult(validCount, dupCount, errCount,
                existingGroupCount > 0, existingGroupCount, newGroupCount, groups, rows);
    }

    /** Bước 2: Lưu Dạng/Nhóm mới (nếu chưa có) hoặc gộp vào Dạng/Nhóm đã có sau khi Quản lý xác nhận; bỏ qua mẫu đã có. */
    @Transactional
    public GlobalConfirmResult confirmGlobalImport(GlobalConfirmRequest req) {
        if (req == null || req.rows() == null || req.rows().isEmpty()) {
            throw new IllegalArgumentException("Không có dữ liệu hợp lệ nào để import.");
        }
        if (req.rows().size() > MAX_ROWS) {
            throw new IllegalArgumentException("Tối đa " + MAX_ROWS + " dòng mỗi lần import.");
        }

        Map<String, GrammarGroup> existingByKey = new HashMap<>();
        for (GrammarGroup g : groupRepository.findAllByOrderByLevelAscGroupNoAsc()) {
            if (g.getLevel() != null && g.getNameVi() != null) {
                existingByKey.putIfAbsent(groupKey(g.getLevel(), g.getNameVi()), g);
            }
        }

        List<String> existingLabels = new ArrayList<>();
        for (GlobalImportRow row : req.rows()) {
            if (row.level() < 1 || row.level() > 6 || row.groupName() == null || row.groupName().isBlank()) {
                throw new IllegalArgumentException("Dòng " + row.rowNo() + ": Cấp TOPIK hoặc Dạng/Nhóm không hợp lệ.");
            }
            GrammarGroup found = existingByKey.get(groupKey(row.level(), row.groupName()));
            if (found != null) {
                String label = "TOPIK " + row.level() + " · " + found.getNameVi();
                if (!existingLabels.contains(label)) existingLabels.add(label);
            }
        }

        if (!existingLabels.isEmpty() && !req.confirmMergeExisting() && !req.skipExistingGroups()) {
            throw new IllegalArgumentException("Phát hiện Dạng/Nhóm đã có trong hệ thống ("
                    + String.join(", ", existingLabels)
                    + "). Vui lòng xác nhận gộp vào Dạng/Nhóm đã có hoặc chọn bỏ qua Dạng/Nhóm trùng.");
        }

        Map<Integer, Set<String>> patternsInGroup = new HashMap<>();
        Map<Integer, Integer> maxOrderInGroup = new HashMap<>();
        Set<String> createdGroupNames = new LinkedHashSet<>();
        Set<String> mergedGroupNames = new LinkedHashSet<>();
        List<String> skippedItems = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        int createdGrammars = 0;

        for (GlobalImportRow row : req.rows()) {
            String cleanGroup = row.groupName().trim();
            String gKey = groupKey(row.level(), cleanGroup);
            GrammarGroup target = existingByKey.get(gKey);
            boolean existedBefore = (target != null) && !createdGroupNames.contains("TOPIK " + row.level() + " · " + target.getNameVi());

            if (existedBefore && req.skipExistingGroups()) {
                skippedItems.add(row.pattern() + " (TOPIK " + row.level() + " · " + target.getNameVi() + " — Bỏ qua nhóm đã có)");
                continue;
            }

            if (target == null) {
                GrammarGroupForm gForm = new GrammarGroupForm();
                gForm.setLevel((short) row.level());
                gForm.setNameVi(cleanGroup);
                target = createGroupInternal(gForm);
                existingByKey.put(gKey, target);
                createdGroupNames.add("TOPIK " + row.level() + " · " + target.getNameVi());
            } else if (existedBefore) {
                mergedGroupNames.add("TOPIK " + row.level() + " · " + target.getNameVi());
            }

            final Integer gid = target.getId();
            Set<String> existingPatterns = patternsInGroup.computeIfAbsent(gid, id -> {
                Set<String> s = new HashSet<>();
                int maxOrd = 0;
                for (Grammar g : grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(id)) {
                    s.add(key(g.getPattern()));
                    if (g.getSortOrder() != null) maxOrd = Math.max(maxOrd, g.getSortOrder());
                }
                maxOrderInGroup.put(id, maxOrd);
                return s;
            });

            String pattern = Objects.toString(row.pattern(), "").trim();
            if (!existingPatterns.add(key(pattern))) {
                skippedItems.add(pattern + " (TOPIK " + row.level() + " · " + target.getNameVi() + " — Đã có trong nhóm)");
                continue;
            }

            int nextOrd = maxOrderInGroup.getOrDefault(gid, 0) + 1;
            maxOrderInGroup.put(gid, nextOrd);

            GrammarForm form = buildGrammarForm(gid, target.getLevel(), pattern, row.translation(),
                    row.meaning(), row.explanation(), row.notes(), row.frequent(), row.exampleKo(), row.exampleVi(),
                    (short) Math.min(Short.MAX_VALUE, nextOrd));
            try {
                grammarService.saveGrammar(form);
                createdGrammars++;
            } catch (Exception e) {
                errors.add("Dòng " + row.rowNo() + ": " + e.getMessage());
            }
        }

        return new GlobalConfirmResult(createdGrammars, createdGroupNames.size(), mergedGroupNames.size(),
                skippedItems.size(), new ArrayList<>(createdGroupNames), new ArrayList<>(mergedGroupNames),
                skippedItems, errors);
    }

    private GrammarGroup createGroupInternal(GrammarGroupForm gForm) {
        if (groupService != null) {
            return groupService.saveGroup(gForm);
        }
        List<GrammarGroup> sameLevel = groupRepository.findByLevelOrderByGroupNoAsc(gForm.getLevel());
        Set<Short> used = new HashSet<>();
        sameLevel.forEach(g -> used.add(g.getGroupNo()));
        short freeNo = 0;
        for (short no = 1; no <= 14; no++) {
            if (!used.contains(no)) { freeNo = no; break; }
        }
        if (freeNo == 0) {
            throw new IllegalArgumentException("Mỗi cấp TOPIK chỉ có tối đa 14 dạng/nhóm ngữ pháp.");
        }
        GrammarGroup g = new GrammarGroup();
        g.setLevel(gForm.getLevel());
        g.setGroupNo(freeNo);
        g.setNameVi(gForm.getNameVi().trim());
        g.setStatus("ACTIVE");
        return groupRepository.save(g);
    }

    private static GrammarForm buildGrammarForm(Integer groupId, Short level, String pattern, String translation,
                                                String meaning, String explanation, String notes, boolean frequent,
                                                String exampleKo, String exampleVi, short sortOrder) {
        GrammarForm form = new GrammarForm();
        form.setGroupId(groupId);
        form.setLevel(level);
        form.setPattern(pattern);
        form.setTranslation(translation);
        form.setMeaning(meaning);
        form.setExplanation(explanation);
        form.setNotes(notes);
        form.setIsFrequent(frequent);
        form.setStatus("DRAFT");
        form.setSortOrder(sortOrder);
        List<GrammarExampleForm> examples = new ArrayList<>();
        if (exampleKo != null && !exampleKo.isBlank()) {
            GrammarExampleForm ex = new GrammarExampleForm();
            ex.setSentenceKo(exampleKo);
            ex.setSentenceVi(exampleVi);
            ex.setSortOrder((short) 1);
            examples.add(ex);
        }
        form.setExamples(examples);
        return form;
    }

    private void validateUploadedExcelFile(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Vui lòng chọn file Excel.");
        String name = Objects.toString(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT);
        if (!name.endsWith(".xlsx") && !name.endsWith(".xls")) {
            throw new IllegalArgumentException("Chỉ hỗ trợ file Excel .xlsx hoặc .xls.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("File quá lớn (tối đa 5MB).");
        }
    }

    private void checkGlobalHeader(Row header, DataFormatter fmt) {
        String c0 = header == null ? "" : fmt.formatCellValue(header.getCell(0)).trim().toLowerCase(Locale.ROOT);
        String c1 = header == null ? "" : fmt.formatCellValue(header.getCell(1)).trim().toLowerCase(Locale.ROOT);
        String c2 = header == null ? "" : fmt.formatCellValue(header.getCell(2)).trim().toLowerCase(Locale.ROOT);
        String c3 = header == null ? "" : fmt.formatCellValue(header.getCell(3)).trim().toLowerCase(Locale.ROOT);
        if (!(c0.contains("topik") || c0.contains("cấp")) || !(c1.contains("dạng") || c1.contains("nhóm"))
                || !c2.startsWith("mẫu ngữ pháp") || !c3.startsWith("bản dịch")) {
            throw new IllegalArgumentException("Sai định dạng file: hãy dùng đúng file mẫu Dạng/Nhóm & Ngữ pháp (dòng 1: \"Cấp TOPIK (*)\", \"Dạng/Nhóm ngữ pháp (*)\", \"Mẫu ngữ pháp (*)\", \"Bản dịch ngắn (*)\", ...).");
        }
    }

    private static void validateGrammarFields(String pattern, String translation, String meaning, String explanation,
                                              String notes, String frequentRaw, String exKo, String exVi, List<String> errors) {
        if (pattern.isEmpty()) errors.add("Thiếu mẫu ngữ pháp");
        else if (pattern.length() > 100) errors.add("Mẫu ngữ pháp quá 100 ký tự");
        if (translation.isEmpty()) errors.add("Thiếu bản dịch ngắn");
        else if (translation.length() > 200) errors.add("Bản dịch quá 200 ký tự");
        if (meaning.length() > 1000) errors.add("Ý nghĩa quá 1000 ký tự");
        if (explanation.length() > 4000) errors.add("Giải thích quá 4000 ký tự");
        if (notes.length() > 4000) errors.add("Ghi chú quá 4000 ký tự");
        if (parseYesNo(frequentRaw) == null) errors.add("Cột Quan trọng chỉ nhận Có hoặc Không");
        if (exKo.isEmpty() != exVi.isEmpty()) errors.add("Ví dụ phải có đủ câu tiếng Hàn và câu dịch");
        if (exKo.length() > 500 || exVi.length() > 500) errors.add("Câu ví dụ quá 500 ký tự");
    }

    private static int parseTopikLevel(String raw, Integer defaultLevel) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return (defaultLevel != null && defaultLevel >= 1 && defaultLevel <= 6) ? defaultLevel : 0;
        }
        String digits = s.replaceAll("\\D", "");
        if (digits.isEmpty()) return 0;
        try {
            int val = Integer.parseInt(digits);
            return (val >= 1 && val <= 6) ? val : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String groupKey(int level, String groupName) {
        return level + "::" + (groupName == null ? "" : groupName.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT));
    }

    // ======================= TIỆN ÍCH =======================

    private GrammarGroup requireGroup(Integer groupId) {
        if (groupId == null) throw new IllegalArgumentException("Thiếu nhóm ngữ pháp cần nhập.");
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhóm ngữ pháp."));
    }

    private static String key(String pattern) {
        return pattern == null ? "" : pattern.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static Boolean parseYesNo(String raw) {
        String v = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty() || v.equals("không") || v.equals("khong") || v.equals("no") || v.equals("false") || v.equals("0"))
            return false;
        if (v.equals("có") || v.equals("co") || v.equals("x") || v.equals("yes") || v.equals("true") || v.equals("1")
                || v.equals("quan trọng"))
            return true;
        return null;
    }
}
