package com.hottopik.service.exam; // gói service đề thi

import com.hottopik.entity.exam.Skill; // enum kỹ năng LISTENING / READING / WRITING
import com.hottopik.entity.exam.Track; // enum cấp thi TOPIK_I / TOPIK_II
import org.apache.poi.ss.usermodel.*; // Apache POI: Workbook, Sheet, Row, Cell, DataFormatter... để đọc .xlsx

import java.io.InputStream; // luồng byte của file upload
import java.util.*; // List, Map, HashMap, Optional, Locale, Comparator...

// Đọc file .xlsx theo mẫu: sheet QUESTIONS (trắc nghiệm) và WRITING (51–54). Cột tra theo tên tiêu đề (Anh hoặc Việt).
// Kết quả là ParsedWorkbook (questions, writings, issues). Gọi từ ExamImportService (uploadExcel, import theo kỹ năng, xem lại job).
// ===== ExamWorkbookParser: ĐỌC FILE EXCEL ĐỀ THI =====
public final class ExamWorkbookParser { // class tiện ích chỉ có hàm static, final để không kế thừa

    public static final List<String> QUESTION_COLUMNS = List.of( // tên chuẩn các cột của sheet câu hỏi trắc nghiệm
            "no", "skill", "type_code", "group_id", "audio_file", "script_ko", "passage_ko", "image_file", // số câu, kỹ năng, mã dạng, nhóm, file nghe, lời thoại, đoạn văn, ảnh
            "prompt_ko", "opt_1", "opt_2", "opt_3", "opt_4", "answer", "explanation_vi", "cause_hint", // câu hỏi, 4 phương án, đáp án, giải thích, gợi ý nguyên nhân sai
            "vocab_ids", "grammar_ids", "purpose"); // id từ vựng / ngữ pháp liên quan, mục đích dùng câu
    public static final List<String> QUESTION_REQUIRED = List.of( // các cột bắt buộc khi đọc sheet QUESTIONS (có cột skill)
            "no", "skill", "prompt_ko", "opt_1", "opt_2", "opt_3", "opt_4", "answer"); // số câu, kỹ năng, câu hỏi, 4 phương án, đáp án
    public static final List<String> QUESTION_SKILL_REQUIRED = List.of( // các cột bắt buộc khi đọc sheet theo kỹ năng (NGHE/DOC) — không cần cột skill
            "no", "prompt_ko", "opt_1", "opt_2", "opt_3", "opt_4", "answer"); // số câu, câu hỏi, 4 phương án, đáp án

    public static final List<String> WRITING_COLUMNS = List.of( // tên chuẩn các cột của sheet Viết
            "no", "prompt_ko", "keys_1", "keys_2", "chart_json", "model_answer", "rubric_note"); // số câu, đề, đáp án ㉠/㉡, dữ liệu biểu đồ, bài mẫu, ghi chú chấm
    public static final List<String> WRITING_REQUIRED = List.of("no"); // sheet Viết chỉ bắt buộc cột số câu

    private static final DataFormatter FORMATTER = new DataFormatter(Locale.ROOT); // chuyển giá trị ô (số, chữ, công thức) thành chuỗi hiển thị

    // constructor private: không cho tạo đối tượng
    // [Luồng] Constructor private: ExamWorkbookParser là lớp tiện ích chỉ có hàm static (gọi thẳng ExamWorkbookParser.tênHàm(...)), không tạo đối tượng
    private ExamWorkbookParser() {
    }

    // ===== ĐỌC FILE (MẶC ĐỊNH TOPIK II) =====
    // Bản rút gọn, mặc định Track.TOPIK_II
    // [Luồng] Gọi từ: ExamImportService.uploadExcel() dòng 253, ExamImportService.preCheckExcel() dòng 409, ExamImportService.confirmImport() dòng 768, ExamImportService.parseJobFile() dòng 2363
    public static ParsedWorkbook parse(InputStream in) {
        return parse(in, Track.TOPIK_II); // gọi parse(in, track) bên dưới → ExamWorkbookParser.parse() dòng 44
    }

    // ===== ĐỌC CẢ FILE ĐỀ =====
    // Gọi từ ExamImportService khi upload file đề đầy đủ / đọc lại file của ImportJob
    public static ParsedWorkbook parse(InputStream in, Track track) { // in = file .xlsx upload, track = cấp thi của đề nguồn
        ParsedWorkbook out = new ParsedWorkbook(); // kết quả trả về (câu hỏi, câu viết, lỗi)
        Workbook wb; // workbook POI
        try { // thử mở file
            wb = WorkbookFactory.create(in); // POI tự nhận dạng .xlsx/.xls
        } catch (Exception e) { // file hỏng / không phải Excel
            out.issues.add(ImportIssue.error("FILE", null, null, null, // thêm lỗi cấp FILE vào out.issues (ImportIssue.error) → ImportIssue.error() dòng 14
                    "Không đọc được file Excel (.xlsx). Hãy dùng đúng file mẫu."));
            return out; // trả kết quả chỉ có lỗi
        }
        try (wb) { // try-with-resources: tự đóng workbook
            Sheet qs = findSheet(wb, ParsedWorkbook.SHEET_QUESTIONS); // tìm sheet "QUESTIONS" (ParsedWorkbook.SHEET_QUESTIONS) → ExamWorkbookParser.findSheet() dòng 151
            if (qs == null) qs = findSheet(wb, "CAU_HOI"); // không có thì thử tên tiếng Việt "CAU_HOI" → ExamWorkbookParser.findSheet() dòng 151

            Sheet ngheSheet = findSheet(wb, "NGHE"); // tìm sheet Nghe → ExamWorkbookParser.findSheet() dòng 151
            if (ngheSheet == null) ngheSheet = findSheet(wb, "LISTENING"); // tên tiếng Anh → ExamWorkbookParser.findSheet() dòng 151
            Sheet docSheet = findSheet(wb, "DOC"); // tìm sheet Đọc → ExamWorkbookParser.findSheet() dòng 151
            if (docSheet == null) docSheet = findSheet(wb, "ĐỌC"); // tên có dấu → ExamWorkbookParser.findSheet() dòng 151
            if (docSheet == null) docSheet = findSheet(wb, "READING"); // tên tiếng Anh → ExamWorkbookParser.findSheet() dòng 151
            Sheet vietSheet = findSheet(wb, "VIET"); // tìm sheet Viết → ExamWorkbookParser.findSheet() dòng 151
            if (vietSheet == null) vietSheet = findSheet(wb, "VIẾT"); // tên có dấu → ExamWorkbookParser.findSheet() dòng 151
            if (vietSheet == null) vietSheet = findSheet(wb, "WRITING"); // tên tiếng Anh → ExamWorkbookParser.findSheet() dòng 151

            boolean hasSkillSheets = (ngheSheet != null || docSheet != null || (vietSheet != null && qs == null)); // file chia theo kỹ năng (NGHE/DOC/VIET) thay vì 1 sheet QUESTIONS
            if (hasSkillSheets) { // kiểu file theo kỹ năng
                if (ngheSheet != null) { // có sheet Nghe
                    parseSkillQuestions(ngheSheet, track, Skill.LISTENING, out); // đọc câu Nghe qua parseSkillQuestions() → ExamWorkbookParser.parseSkillQuestions() dòng 349
                }
                if (vietSheet != null) { // có sheet Viết
                    out.hasWritingSheet = true; // đánh dấu file có phần Viết
                    parseSkillWriting(vietSheet, track, out); // đọc câu Viết qua parseSkillWriting() → ExamWorkbookParser.parseSkillWriting() dòng 613
                }
                if (docSheet != null) { // có sheet Đọc
                    parseSkillQuestions(docSheet, track, Skill.READING, out); // đọc câu Đọc qua parseSkillQuestions() → ExamWorkbookParser.parseSkillQuestions() dòng 349
                }
            } else if (qs != null) { // kiểu file cũ: 1 sheet QUESTIONS chứa cả Nghe và Đọc
                parseQuestions(qs, track, out); // đọc qua parseQuestions() → ExamWorkbookParser.parseQuestions() dòng 288
                Sheet ws = findSheet(wb, ParsedWorkbook.SHEET_WRITING); // tìm sheet "WRITING" → ExamWorkbookParser.findSheet() dòng 151
                if (ws == null) ws = findSheet(wb, "VIET"); // hoặc "VIET" → ExamWorkbookParser.findSheet() dòng 151
                if (ws != null) { // có sheet Viết
                    out.hasWritingSheet = true; // đánh dấu có phần Viết
                    parseWriting(ws, out); // đọc qua parseWriting() → ExamWorkbookParser.parseWriting() dòng 582
                }
            } else { // không có sheet câu hỏi nào
                out.issues.add(ImportIssue.error(ParsedWorkbook.SHEET_QUESTIONS, null, null, null, // báo lỗi thiếu sheet → ImportIssue.error() dòng 14
                        "Thiếu sheet câu hỏi. Hãy dùng đúng file mẫu."));
            }
        } catch (Exception e) { // lỗi bất ngờ khi đọc
            out.issues.add(ImportIssue.error("FILE", null, null, null, "Lỗi đọc file: " + e.getMessage())); // ghi lỗi kèm thông điệp → ImportIssue.error() dòng 14
        }
        return out; // trả ParsedWorkbook cho ExamImportService -> ExamImportValidator kiểm tra tiếp
    }

    // ===== ĐỌC 1 KỸ NĂNG TRONG FILE =====
    // Gọi từ ExamImportService khi Content Manager import riêng phần Nghe / Đọc / Viết
    public static ParsedWorkbook parseSkill(InputStream in, Track track, Skill targetSkill) { // targetSkill = kỹ năng cần đọc
        ParsedWorkbook out = new ParsedWorkbook(); // kết quả trả về
        Workbook wb; // workbook POI
        try { // thử mở file
            wb = WorkbookFactory.create(in); // POI tự nhận dạng định dạng
        } catch (Exception e) { // không mở được
            out.issues.add(ImportIssue.error("FILE", null, null, null, // thêm lỗi cấp FILE → ImportIssue.error() dòng 14
                    "Không đọc được file Excel (.xlsx). Hãy dùng đúng file mẫu."));
            return out; // trả kết quả lỗi
        }
        try (wb) { // tự đóng workbook
            Sheet sheet = findSkillSheet(wb, targetSkill); // tìm sheet của kỹ năng qua findSkillSheet() → ExamWorkbookParser.findSkillSheet() dòng 130
            if (sheet == null) { // không có sheet phù hợp
                out.issues.add(ImportIssue.error("FILE", null, targetSkill.name(), null, // báo lỗi kèm kỹ năng → ImportIssue.error() dòng 14
                        "Không tìm thấy sheet cho kỹ năng " + targetSkill.getLabel() + "."));
                return out; // dừng
            }
            if (targetSkill == Skill.WRITING) { // kỹ năng Viết
                out.hasWritingSheet = true; // đánh dấu có phần Viết
                parseSkillWriting(sheet, track, out); // đọc qua parseSkillWriting() → ExamWorkbookParser.parseSkillWriting() dòng 613
            } else { // trường hợp còn lại
                parseSkillQuestions(sheet, track, targetSkill, out); // Nghe / Đọc: đọc qua parseSkillQuestions() → ExamWorkbookParser.parseSkillQuestions() dòng 349
            }
        } catch (Exception e) { // lỗi bất ngờ
            out.issues.add(ImportIssue.error("FILE", null, null, null, "Lỗi đọc file: " + e.getMessage())); // ghi lỗi → ImportIssue.error() dòng 14
        }
        return out; // trả kết quả
    }

    // ===== Hàm phụ: TÌM SHEET THEO KỸ NĂNG =====
    // Gọi từ parseSkill()
    private static Sheet findSkillSheet(Workbook wb, Skill skill) {
        List<String> names = switch (skill) { // danh sách tên sheet có thể có theo kỹ năng
            case LISTENING -> List.of("NGHE", "LISTENING", "QUESTIONS", "CAU_HOI"); // tên sheet Nghe
            case READING -> List.of("DOC", "ĐỌC", "READING", "QUESTIONS", "CAU_HOI"); // tên sheet Đọc
            case WRITING -> List.of("VIET", "VIẾT", "WRITING"); // tên sheet Viết
        };
        for (String n : names) { // thử lần lượt từng tên
            Sheet s = findSheet(wb, n); // tìm sheet theo tên qua findSheet() → ExamWorkbookParser.findSheet() dòng 151
            if (s != null) return s; // thấy thì trả
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) { // không thấy: duyệt mọi sheet
            String sname = wb.getSheetName(i).trim().toUpperCase(Locale.ROOT); // tên sheet viết hoa
            if (!sname.contains("DANG_CAU") && !sname.contains("HUONG_DAN")) { // bỏ qua sheet danh mục dạng câu / hướng dẫn
                return wb.getSheetAt(i); // lấy sheet dữ liệu đầu tiên
            }
        }
        return wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null; // còn lại lấy sheet đầu (hoặc null nếu file rỗng)
    }

    // ===== Hàm phụ: TÌM SHEET THEO TÊN (không phân biệt hoa thường) =====
    // Gọi từ parse() và findSkillSheet()
    private static Sheet findSheet(Workbook wb, String name) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) { // duyệt các sheet
            if (wb.getSheetName(i).trim().equalsIgnoreCase(name)) return wb.getSheetAt(i); // trùng tên thì trả sheet
        }
        return null; // không có
    }

    // ===== CHUẨN HOÁ TIÊU ĐỀ CỘT =====
    // Gọi từ headerIndex(): đổi tiêu đề Việt/Anh về tên cột chuẩn (no, prompt_ko, opt_1...)
    public static String canonicalHeader(String raw) {
        if (raw == null) return ""; // ô tiêu đề rỗng
        String h = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "_"); // chữ thường, khoảng trắng -> "_"
        h = h.replaceAll("[/\\\\:;]", "_"); // các ký tự / \ : ; cũng thành "_"
        if (h.equals("câu") || h.equals("cau") || h.equals("stt") || h.equals("no")) return "no"; // Câu / STT / No -> "no"
        if (h.contains("tên_dạng") || h.contains("ten_dang") || h.equals("type_name")) return "type_name"; // Tên dạng -> "type_name"
        if (h.equals("dạng") || h.equals("dang") || h.contains("dạng") || h.contains("dang") || h.contains("mã_dạng") || h.contains("ma_dang") || h.equals("type_code") || h.equals("type")) return "type_code"; // Dạng / Mã dạng -> "type_code"
        if (h.contains("kỹ_năng") || h.contains("ky_nang") || h.equals("skill")) return "skill"; // Kỹ năng -> "skill"
        if (h.contains("phụ_đề") || h.contains("phu_de") || h.contains("lời_thoại") || h.equals("script_ko") || h.equals("script")) return "script_ko"; // Phụ đề / Lời thoại -> "script_ko"
        if (h.contains("file_nghe") || h.contains("tên_file_nghe") || h.contains("audio") || h.equals("audio_file")) return "audio_file"; // File nghe -> "audio_file"
        if (h.contains("đoạn_văn") || h.contains("doan_van") || h.equals("passage_ko") || h.equals("passage")) return "passage_ko"; // Đoạn văn -> "passage_ko"
        if (h.contains("câu_hỏi") || h.contains("cau_hoi") || h.contains("đề_bài") || h.contains("de_bai") || h.equals("prompt_ko") || h.equals("prompt")) return "prompt_ko"; // Câu hỏi / Đề bài -> "prompt_ko"
        if (h.contains("phương_án_1") || h.contains("phuong_an_1") || h.equals("opt_1") || h.equals("opt1") || h.equals("1")) return "opt_1"; // Phương án 1 -> "opt_1"
        if (h.contains("phương_án_2") || h.contains("phuong_an_2") || h.equals("opt_2") || h.equals("opt2") || h.equals("2")) return "opt_2"; // Phương án 2 -> "opt_2"
        if (h.contains("phương_án_3") || h.contains("phuong_an_3") || h.equals("opt_3") || h.equals("opt3") || h.equals("3")) return "opt_3"; // Phương án 3 -> "opt_3"
        if (h.contains("phương_án_4") || h.contains("phuong_an_4") || h.equals("opt_4") || h.equals("opt4") || h.equals("4")) return "opt_4"; // Phương án 4 -> "opt_4"
        if (h.contains("đáp_án_đúng") || h.contains("dap_an_dung") || (h.startsWith("đáp_án") && !h.contains("chấp_nhận")) || h.equals("answer")) return "answer"; // Đáp án đúng -> "answer" (trừ cột "đáp án chấp nhận" của Viết)
        if (h.contains("giải_thích") || h.contains("giai_thich") || h.equals("explanation_vi") || h.equals("explanation")) return "explanation_vi"; // Giải thích -> "explanation_vi"
        if (h.contains("㉠") || h.contains("keys_1") || h.contains("dap_an_1") || (h.contains("chấp_nhận") && (h.contains("1") || h.contains("a") || h.contains("giáp")))) return "keys_1"; // cột ㉠ / đáp án chấp nhận 1 -> "keys_1"
        if (h.contains("㉡") || h.contains("keys_2") || h.contains("dap_an_2") || (h.contains("chấp_nhận") && (h.contains("2") || h.contains("b") || h.contains("ất")))) return "keys_2"; // cột ㉡ / đáp án chấp nhận 2 -> "keys_2"
        if (h.contains("hình_ảnh") || h.contains("hinh_anh") || h.contains("image") || h.equals("image_file")) return "image_file"; // Hình ảnh -> "image_file"
        if (h.contains("group") || h.contains("nhóm")) return "group_id"; // Nhóm -> "group_id"
        if (h.contains("bài_mẫu") || h.contains("model_answer")) return "model_answer"; // Bài mẫu -> "model_answer"
        if (h.contains("biểu_đồ") || h.contains("chart")) return "chart_json"; // Biểu đồ -> "chart_json"
        return h; // không khớp thì giữ tên đã chuẩn hoá
    }

    // ===== Hàm phụ: MAP TÊN CỘT -> CHỈ SỐ CỘT =====
    // Gọi từ parseQuestions(), parseSkillQuestions(), parseWriting(), parseSkillWriting()
    private static Map<String, Integer> headerIndex(Sheet sheet) {
        Map<String, Integer> idx = new HashMap<>(); // map tên cột -> index
        Row header = sheet.getRow(sheet.getFirstRowNum()); // dòng tiêu đề = dòng đầu tiên của sheet
        if (header == null) return idx; // sheet rỗng
        for (Cell c : header) { // duyệt từng ô tiêu đề
            String raw = FORMATTER.formatCellValue(c).trim(); // đọc chữ trong ô
            if (!raw.isEmpty()) { // bỏ ô trống
                String lower = raw.toLowerCase(Locale.ROOT); // tên gốc viết thường
                idx.putIfAbsent(lower, c.getColumnIndex()); // lưu tên gốc -> index (lấy cột xuất hiện trước)
                String canon = canonicalHeader(raw); // tên chuẩn qua canonicalHeader() → ExamWorkbookParser.canonicalHeader() dòng 160
                if (!canon.isEmpty()) { // có tên chuẩn
                    idx.putIfAbsent(canon, c.getColumnIndex()); // lưu tên chuẩn -> index
                }
            }
        }
        return idx; // trả map
    }

    // ===== Hàm phụ: KIỂM TRA ĐỦ CỘT BẮT BUỘC =====
    // Gọi từ các hàm parse*; thiếu cột thì ghi lỗi vào out.issues
    private static boolean checkHeaders(Sheet sheet, Map<String, Integer> idx, List<String> required, ParsedWorkbook out) {
        List<String> missing = required.stream().filter(c -> !idx.containsKey(c)).toList(); // lọc các cột bắt buộc không có trong map
        if (!missing.isEmpty()) { // có cột thiếu
            out.issues.add(ImportIssue.error(sheet.getSheetName(), 1, null, null, // lỗi ở dòng 1 (dòng tiêu đề) → ImportIssue.error() dòng 14
                    "Thiếu cột bắt buộc: " + String.join(", ", missing))); // liệt kê cột thiếu
            return false; // báo không đọc tiếp
        }
        return true; // đủ cột
    }

    // ===== Hàm phụ: ĐỌC GIÁ TRỊ 1 Ô =====
    // Gọi từ mọi hàm parse*: trả chuỗi đã trim, ô trống trả null
    private static String cell(Row row, Map<String, Integer> idx, String col) {
        Integer i = idx.get(col); // index cột theo tên
        if (i == null || row == null) return null; // không có cột / dòng
        Cell c = row.getCell(i); // lấy ô
        if (c == null) return null; // ô chưa từng nhập
        String v = c.getCellType() == CellType.FORMULA // ô công thức thì tính ra kết quả
                ? FORMATTER.formatCellValue(c, c.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator()) // dùng FormulaEvaluator của workbook
                : FORMATTER.formatCellValue(c); // ô thường: định dạng như Excel hiển thị
        v = v == null ? null : v.trim(); // cắt khoảng trắng
        return (v == null || v.isEmpty()) ? null : v; // chuỗi rỗng -> null
    }

    // ===== Hàm phụ: DÒNG TRỐNG HOÀN TOÀN =====
    // Gọi từ các hàm parse* để bỏ qua dòng trống
    private static boolean isBlankRow(Row row, Map<String, Integer> idx) {
        if (row == null) return true; // dòng không tồn tại
        for (Integer i : idx.values()) { // duyệt các cột đã biết
            Cell c = row.getCell(i); // lấy ô
            if (c != null && !FORMATTER.formatCellValue(c).trim().isEmpty()) return false; // có ô có chữ -> không trống
        }
        return true; // mọi ô đều trống
    }

    // ===== Hàm phụ: DÒNG CÂU HỎI KHÔNG CÓ NỘI DUNG =====
    // Gọi từ parseQuestions(), parseSkillQuestions(): dòng chỉ có số câu / mã dạng thì bỏ qua
    private static boolean isQuestionContentEmpty(Row row, Map<String, Integer> idx) {
        String prompt = cell(row, idx, "prompt_ko"); // câu hỏi → ExamWorkbookParser.cell() dòng 221
        String opt1 = cell(row, idx, "opt_1"); // phương án 1 → ExamWorkbookParser.cell() dòng 221
        String opt2 = cell(row, idx, "opt_2"); // phương án 2 → ExamWorkbookParser.cell() dòng 221
        String opt3 = cell(row, idx, "opt_3"); // phương án 3 → ExamWorkbookParser.cell() dòng 221
        String opt4 = cell(row, idx, "opt_4"); // phương án 4 → ExamWorkbookParser.cell() dòng 221
        String ans = cell(row, idx, "answer"); // đáp án → ExamWorkbookParser.cell() dòng 221
        String script = cell(row, idx, "script_ko"); // lời thoại → ExamWorkbookParser.cell() dòng 221
        String passage = cell(row, idx, "passage_ko"); // đoạn văn → ExamWorkbookParser.cell() dòng 221
        String audio = cell(row, idx, "audio_file"); // file nghe → ExamWorkbookParser.cell() dòng 221
        return blank(prompt) && blank(opt1) && blank(opt2) && blank(opt3) && blank(opt4) // tất cả đều trống → ExamWorkbookParser.blank() dòng 660
                && blank(ans) && blank(script) && blank(passage) && blank(audio); // thì coi là dòng rỗng → ExamWorkbookParser.blank() dòng 660
    }

    // ===== Hàm phụ: DÒNG VIẾT KHÔNG CÓ NỘI DUNG =====
    // Gọi từ parseWriting(), parseSkillWriting()
    private static boolean isWritingContentEmpty(Row row, Map<String, Integer> idx) {
        String prompt = cell(row, idx, "prompt_ko"); // đề bài → ExamWorkbookParser.cell() dòng 221
        String passage = cell(row, idx, "passage_ko"); // đoạn văn → ExamWorkbookParser.cell() dòng 221
        String k1 = cell(row, idx, "keys_1"); // đáp án ㉠ → ExamWorkbookParser.cell() dòng 221
        String k2 = cell(row, idx, "keys_2"); // đáp án ㉡ → ExamWorkbookParser.cell() dòng 221
        String model = cell(row, idx, "model_answer"); // bài mẫu → ExamWorkbookParser.cell() dòng 221
        String exp = cell(row, idx, "explanation_vi"); // giải thích → ExamWorkbookParser.cell() dòng 221
        String rub = cell(row, idx, "rubric_note"); // ghi chú chấm → ExamWorkbookParser.cell() dòng 221
        return blank(prompt) && blank(passage) && blank(k1) && blank(k2) && blank(model) && blank(exp) && blank(rub); // tất cả trống -> dòng rỗng → ExamWorkbookParser.blank() dòng 660
    }

    // ===== Hàm phụ: CHUỖI -> SỐ NGUYÊN =====
    // Gọi từ các hàm parse* (số câu, đáp án)
    static Integer parseInt(String raw) {
        if (raw == null) return null; // không có giá trị
        String s = raw.trim(); // cắt khoảng trắng
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2); // Excel hay trả "3.0" -> bỏ ".0"
        try { // thử đổi sang int
            return Integer.parseInt(s); // thành công
        } catch (NumberFormatException e) { // không phải số
            return null; // trả null để validator báo lỗi
        }
    }

    // ===== ĐỌC SHEET QUESTIONS (CÓ CỘT KỸ NĂNG) =====
    // Gọi từ parse() khi file dùng 1 sheet chung cho Nghe + Đọc
    private static void parseQuestions(Sheet sheet, Track track, ParsedWorkbook out) {
        Map<String, Integer> idx = headerIndex(sheet); // map cột qua headerIndex() → ExamWorkbookParser.headerIndex() dòng 189
        if (!checkHeaders(sheet, idx, QUESTION_REQUIRED, out)) return; // thiếu cột bắt buộc thì dừng (checkHeaders) → ExamWorkbookParser.checkHeaders() dòng 209
        for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) { // duyệt từ dòng sau tiêu đề tới dòng cuối
            Row row = sheet.getRow(r); // dòng thứ r
            if (isBlankRow(row, idx) || isQuestionContentEmpty(row, idx)) continue; // bỏ dòng trống / không có nội dung → ExamWorkbookParser.isBlankRow() dòng 235 → ExamWorkbookParser.isQuestionContentEmpty() dòng 246
            ParsedWorkbook.QuestionRow q = new ParsedWorkbook.QuestionRow(); // tạo 1 dòng câu hỏi (ParsedWorkbook.QuestionRow)
            q.row = r + 1; // số dòng Excel (bắt đầu từ 1) để báo lỗi
            q.noRaw = cell(row, idx, "no"); // số câu dạng chuỗi gốc → ExamWorkbookParser.cell() dòng 221
            q.no = parseInt(q.noRaw); // số câu dạng số → ExamWorkbookParser.parseInt() dòng 275
            q.skillRaw = cell(row, idx, "skill"); // kỹ năng dạng chuỗi gốc → ExamWorkbookParser.cell() dòng 221
            q.skill = parseSkill(q.skillRaw); // kỹ năng dạng enum qua parseSkill() → ExamWorkbookParser.parseSkill() dòng 644
            q.groupId = cell(row, idx, "group_id"); // mã nhóm câu → ExamWorkbookParser.cell() dòng 221
            q.audioFile = cell(row, idx, "audio_file"); // tên file nghe → ExamWorkbookParser.cell() dòng 221
            q.scriptKo = cell(row, idx, "script_ko"); // lời thoại tiếng Hàn → ExamWorkbookParser.cell() dòng 221
            q.passageKo = cell(row, idx, "passage_ko"); // đoạn văn tiếng Hàn → ExamWorkbookParser.cell() dòng 221
            q.imageFile = cell(row, idx, "image_file"); // tên file ảnh → ExamWorkbookParser.cell() dòng 221
            q.promptKo = cell(row, idx, "prompt_ko"); // nội dung câu hỏi → ExamWorkbookParser.cell() dòng 221
            for (int k = 0; k < 4; k++) q.options[k] = cell(row, idx, "opt_" + (k + 1)); // đọc 4 phương án opt_1..opt_4 → ExamWorkbookParser.cell() dòng 221
            q.answerRaw = cell(row, idx, "answer"); // đáp án gốc → ExamWorkbookParser.cell() dòng 221
            q.answer = parseInt(q.answerRaw); // đáp án dạng số 1..4 → ExamWorkbookParser.parseInt() dòng 275
            q.explanationVi = cell(row, idx, "explanation_vi"); // giải thích tiếng Việt → ExamWorkbookParser.cell() dòng 221
            q.causeHint = cell(row, idx, "cause_hint"); // gợi ý nguyên nhân sai → ExamWorkbookParser.cell() dòng 221
            q.vocabIds = cell(row, idx, "vocab_ids"); // id từ vựng liên quan → ExamWorkbookParser.cell() dòng 221
            q.grammarIds = cell(row, idx, "grammar_ids"); // id ngữ pháp liên quan → ExamWorkbookParser.cell() dòng 221
            q.purpose = upper(cell(row, idx, "purpose")); // mục đích (viết hoa) → ExamWorkbookParser.upper() dòng 654 → ExamWorkbookParser.cell() dòng 221

            String rawTypeCode = cell(row, idx, "type_code"); // mã dạng trong file → ExamWorkbookParser.cell() dòng 221
            String rawTypeName = cell(row, idx, "type_name"); // tên dạng trong file → ExamWorkbookParser.cell() dòng 221
            if (!blank(rawTypeCode)) { // có mã dạng → ExamWorkbookParser.blank() dòng 660
                q.typeCode = resolveTypeCode(track, q.skill, rawTypeCode); // chuẩn hoá mã qua resolveTypeCode() → ExamWorkbookParser.resolveTypeCode() dòng 410
            } else if (!blank(rawTypeName)) { // không có mã nhưng có tên dạng → ExamWorkbookParser.blank() dòng 660
                q.typeCode = resolveTypeCode(track, q.skill, rawTypeName); // tra mã từ tên dạng → ExamWorkbookParser.resolveTypeCode() dòng 410
            }

            if (q.no != null && q.skill != null) { // biết số câu và kỹ năng
                if (blank(q.typeCode)) { // chưa xác định được dạng → ExamWorkbookParser.blank() dòng 660
                    QuestionTypeCatalog.resolve(track, q.skill, q.no).ifPresent(type -> { // suy dạng theo số câu chuẩn TOPIK (QuestionTypeCatalog.resolve) → QuestionTypeCatalog.resolve() dòng 205
                        q.typeCode = type.code(); // gán mã dạng
                        List<Integer> block = type.blockOf(q.no); // các câu cùng khối với câu này
                        if (block.size() > 1 && blank(q.groupId)) { // khối nhiều câu và chưa có nhóm → ExamWorkbookParser.blank() dòng 660
                            q.groupId = (q.skill == Skill.LISTENING ? "L" : "R") + block.get(0); // tự đặt nhóm "L"/"R" + câu đầu khối
                        }
                    });
                } else { // đã có mã dạng
                    QuestionTypeCatalog.byCode(q.typeCode).ifPresent(type -> { // tra định nghĩa dạng theo mã → QuestionTypeCatalog.byCode() dòng 180
                        List<Integer> block = type.blockOf(q.no); // các câu cùng khối
                        if (block.size() > 1 && blank(q.groupId)) { // khối nhiều câu và chưa có nhóm → ExamWorkbookParser.blank() dòng 660
                            q.groupId = (q.skill == Skill.LISTENING ? "L" : "R") + block.get(0); // tự đặt nhóm
                        }
                    });
                }
            }
            out.questions.add(q); // thêm câu vào kết quả
        }

        propagateSharedResources(track, null, out); // chép tài nguyên dùng chung trong nhóm qua propagateSharedResources() → ExamWorkbookParser.propagateSharedResources() dòng 441
    }

    // ===== ĐỌC SHEET THEO KỸ NĂNG (NGHE / ĐỌC) =====
    // Gọi từ parse() và parseSkill(); kỹ năng lấy từ tên sheet, không cần cột skill
    private static void parseSkillQuestions(Sheet sheet, Track track, Skill targetSkill, ParsedWorkbook out) {
        Map<String, Integer> idx = headerIndex(sheet); // map cột → ExamWorkbookParser.headerIndex() dòng 189
        if (!checkHeaders(sheet, idx, QUESTION_SKILL_REQUIRED, out)) return; // kiểm tra cột bắt buộc → ExamWorkbookParser.checkHeaders() dòng 209
        for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) { // duyệt các dòng dữ liệu
            Row row = sheet.getRow(r); // dòng thứ r
            if (isBlankRow(row, idx) || isQuestionContentEmpty(row, idx)) continue; // bỏ dòng trống → ExamWorkbookParser.isBlankRow() dòng 235 → ExamWorkbookParser.isQuestionContentEmpty() dòng 246
            ParsedWorkbook.QuestionRow q = new ParsedWorkbook.QuestionRow(); // tạo dòng câu hỏi
            q.row = r + 1; // số dòng Excel
            q.noRaw = cell(row, idx, "no"); // số câu gốc → ExamWorkbookParser.cell() dòng 221
            q.no = parseInt(q.noRaw); // số câu dạng số → ExamWorkbookParser.parseInt() dòng 275
            q.skill = targetSkill; // kỹ năng = kỹ năng của sheet
            q.skillRaw = targetSkill.name(); // chuỗi kỹ năng
            q.groupId = cell(row, idx, "group_id"); // mã nhóm → ExamWorkbookParser.cell() dòng 221
            q.audioFile = cell(row, idx, "audio_file"); // file nghe → ExamWorkbookParser.cell() dòng 221
            q.scriptKo = cell(row, idx, "script_ko"); // lời thoại → ExamWorkbookParser.cell() dòng 221
            q.passageKo = cell(row, idx, "passage_ko"); // đoạn văn → ExamWorkbookParser.cell() dòng 221
            q.imageFile = cell(row, idx, "image_file"); // file ảnh → ExamWorkbookParser.cell() dòng 221
            q.promptKo = cell(row, idx, "prompt_ko"); // câu hỏi → ExamWorkbookParser.cell() dòng 221
            for (int k = 0; k < 4; k++) q.options[k] = cell(row, idx, "opt_" + (k + 1)); // 4 phương án → ExamWorkbookParser.cell() dòng 221
            q.answerRaw = cell(row, idx, "answer"); // đáp án gốc → ExamWorkbookParser.cell() dòng 221
            q.answer = parseInt(q.answerRaw); // đáp án dạng số → ExamWorkbookParser.parseInt() dòng 275
            q.explanationVi = cell(row, idx, "explanation_vi"); // giải thích → ExamWorkbookParser.cell() dòng 221
            q.causeHint = cell(row, idx, "cause_hint"); // gợi ý nguyên nhân sai → ExamWorkbookParser.cell() dòng 221
            q.vocabIds = cell(row, idx, "vocab_ids"); // id từ vựng → ExamWorkbookParser.cell() dòng 221
            q.grammarIds = cell(row, idx, "grammar_ids"); // id ngữ pháp → ExamWorkbookParser.cell() dòng 221
            q.purpose = upper(cell(row, idx, "purpose")); // mục đích → ExamWorkbookParser.upper() dòng 654 → ExamWorkbookParser.cell() dòng 221

            String rawTypeCode = cell(row, idx, "type_code"); // mã dạng trong file → ExamWorkbookParser.cell() dòng 221
            String rawTypeName = cell(row, idx, "type_name"); // tên dạng trong file → ExamWorkbookParser.cell() dòng 221
            if (!blank(rawTypeCode)) { // có mã dạng → ExamWorkbookParser.blank() dòng 660
                q.typeCode = resolveTypeCode(track, targetSkill, rawTypeCode); // chuẩn hoá qua resolveTypeCode() → ExamWorkbookParser.resolveTypeCode() dòng 410
            } else if (!blank(rawTypeName)) { // chỉ có tên dạng → ExamWorkbookParser.blank() dòng 660
                q.typeCode = resolveTypeCode(track, targetSkill, rawTypeName); // tra mã từ tên → ExamWorkbookParser.resolveTypeCode() dòng 410
            }

            if (q.no != null) { // biết số câu
                if (blank(q.typeCode)) { // chưa có dạng → ExamWorkbookParser.blank() dòng 660
                    QuestionTypeCatalog.resolve(track, q.skill, q.no).ifPresent(type -> { // suy dạng theo số câu chuẩn → QuestionTypeCatalog.resolve() dòng 205
                        q.typeCode = type.code(); // gán mã
                        List<Integer> block = type.blockOf(q.no); // khối câu
                        if (block.size() > 1 && blank(q.groupId)) { // khối nhiều câu, chưa có nhóm → ExamWorkbookParser.blank() dòng 660
                            q.groupId = (q.skill == Skill.LISTENING ? "L" : "R") + block.get(0); // tự đặt nhóm
                        }
                    });
                } else { // đã có mã
                    QuestionTypeCatalog.byCode(q.typeCode).ifPresent(type -> { // tra định nghĩa dạng → QuestionTypeCatalog.byCode() dòng 180
                        List<Integer> block = type.blockOf(q.no); // khối câu
                        if (block.size() > 1 && blank(q.groupId)) { // khối nhiều câu, chưa có nhóm → ExamWorkbookParser.blank() dòng 660
                            q.groupId = (q.skill == Skill.LISTENING ? "L" : "R") + block.get(0); // tự đặt nhóm
                        }
                    });
                }
            }
            out.questions.add(q); // thêm câu vào kết quả
        }

        propagateSharedResources(track, targetSkill, out); // chép tài nguyên dùng chung, chỉ trong kỹ năng này → ExamWorkbookParser.propagateSharedResources() dòng 441
    }

    // ===== CHUẨN HOÁ MÃ DẠNG =====
    // Gọi từ parseQuestions(), parseSkillQuestions(); package-private để test
    static String resolveTypeCode(Track track, Skill skill, String codeOrName) { // codeOrName = mã hoặc tên dạng do người nhập ghi
        if (codeOrName == null || codeOrName.isBlank()) return null; // trống thì không có mã
        String raw = codeOrName.trim(); // cắt khoảng trắng
        Optional<QuestionTypeDef> byCode = QuestionTypeCatalog.byCode(raw); // tra đúng mã trong QuestionTypeCatalog → QuestionTypeCatalog.byCode() dòng 180
        if (byCode.isPresent()) return byCode.get().code(); // khớp mã thì trả mã chuẩn

        List<QuestionTypeDef> list = (track != null && skill != null) // danh sách dạng để so khớp
                ? QuestionTypeCatalog.forTrackAndSkill(track, skill) // đủ track + skill: chỉ lấy dạng của kỹ năng đó → QuestionTypeCatalog.forTrackAndSkill() dòng 199
                : QuestionTypeCatalog.all(); // thiếu thông tin: lấy tất cả dạng → QuestionTypeCatalog.all() dòng 174

        for (QuestionTypeDef td : list) { // so khớp chính xác
            if (td.code().equalsIgnoreCase(raw)) return td.code(); // trùng mã (không phân biệt hoa thường)
            if (td.name().equalsIgnoreCase(raw)) return td.code(); // trùng tên dạng
        }
        for (QuestionTypeDef td : list) { // so khớp gần đúng
            if (raw.toLowerCase(Locale.ROOT).contains(td.code().toLowerCase(Locale.ROOT)) // chuỗi nhập chứa mã dạng
                    || td.name().toLowerCase(Locale.ROOT).contains(raw.toLowerCase(Locale.ROOT))) { // hoặc tên dạng chứa chuỗi nhập
                return td.code(); // trả mã dạng
            }
        }
        return raw; // không khớp: giữ nguyên để validator báo lỗi
    }

    // Hàm phụ: chuẩn hoá chuỗi để so sánh (gộp khoảng trắng, chữ thường). Gọi từ propagateSharedResources()
    private static String clean(String s) {
        if (s == null) return ""; // null -> rỗng
        return s.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT); // gộp khoảng trắng, trim, viết thường
    }

    // ===== Hàm phụ: CHÉP TÀI NGUYÊN DÙNG CHUNG TRONG NHÓM CÂU =====
    // Gọi từ parseQuestions(), parseSkillQuestions(): câu sau trong nhóm được lấy file nghe/lời thoại/đoạn văn/ảnh của câu trước
    private static void propagateSharedResources(Track track, Skill targetSkill, ParsedWorkbook out) { // targetSkill null = cả Nghe và Đọc
        // 1. Lan truyền theo blocks chuẩn của đề TOPIK nếu khớp số câu chính thức
        for (QuestionTypeDef type : QuestionTypeCatalog.mcqTypes(track)) { // duyệt các dạng trắc nghiệm của cấp thi → QuestionTypeCatalog.mcqTypes() dòng 193
            if (targetSkill != null && type.skill() != targetSkill) continue; // chỉ xét kỹ năng đang đọc
            for (List<Integer> block : type.blocks()) { // các khối câu chuẩn của dạng
                if (block.size() > 1) { // khối có từ 2 câu
                    String audio = null; // file nghe chung
                    String script = null; // lời thoại chung
                    String passage = null; // đoạn văn chung
                    String img = null; // ảnh chung
                    for (int no : block) { // duyệt số câu trong khối
                        for (ParsedWorkbook.QuestionRow q : out.questions) { // tìm dòng câu tương ứng
                            if (q.skill == type.skill() && q.no != null && q.no == no) { // cùng kỹ năng và cùng số câu
                                if (audio == null && !blank(q.audioFile)) audio = q.audioFile; // lấy file nghe đầu tiên có → ExamWorkbookParser.blank() dòng 660
                                if (script == null && !blank(q.scriptKo)) script = q.scriptKo; // lấy lời thoại đầu tiên có → ExamWorkbookParser.blank() dòng 660
                                if (passage == null && !blank(q.passageKo)) passage = q.passageKo; // lấy đoạn văn đầu tiên có → ExamWorkbookParser.blank() dòng 660
                                if (img == null && !blank(q.imageFile)) img = q.imageFile; // lấy ảnh đầu tiên có → ExamWorkbookParser.blank() dòng 660
                            }
                        }
                    }
                    for (int no : block) { // duyệt lại khối để điền
                        for (ParsedWorkbook.QuestionRow q : out.questions) { // tìm dòng câu tương ứng
                            if (q.skill == type.skill() && q.no != null && q.no == no) { // cùng kỹ năng và số câu
                                if (blank(q.audioFile) && audio != null) q.audioFile = audio; // thiếu file nghe thì điền → ExamWorkbookParser.blank() dòng 660
                                if (blank(q.scriptKo) && script != null) q.scriptKo = script; // thiếu lời thoại thì điền → ExamWorkbookParser.blank() dòng 660
                                if (blank(q.passageKo) && passage != null) q.passageKo = passage; // thiếu đoạn văn thì điền → ExamWorkbookParser.blank() dòng 660
                                if (blank(q.imageFile) && img != null) q.imageFile = img; // thiếu ảnh thì điền → ExamWorkbookParser.blank() dòng 660
                                if (blank(q.groupId)) { // chưa có nhóm → ExamWorkbookParser.blank() dòng 660
                                    q.groupId = (q.skill == Skill.LISTENING ? "L" : "R") + block.get(0); // đặt nhóm theo câu đầu khối
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Lan truyền theo group_id nếu file Excel có cột group_id
        Map<String, List<ParsedWorkbook.QuestionRow>> byGid = new HashMap<>(); // gom câu theo "kỹ năng#group_id"
        for (ParsedWorkbook.QuestionRow q : out.questions) { // duyệt mọi câu
            if (!blank(q.groupId) && (targetSkill == null || q.skill == targetSkill)) { // có group_id và đúng kỹ năng → ExamWorkbookParser.blank() dòng 660
                byGid.computeIfAbsent(q.skill + "#" + q.groupId.trim(), k -> new ArrayList<>()).add(q); // thêm vào nhóm
            }
        }
        for (List<ParsedWorkbook.QuestionRow> group : byGid.values()) { // duyệt từng nhóm
            if (group.size() > 1) { // nhóm từ 2 câu
                String audio = group.stream().map(q -> q.audioFile).filter(s -> !blank(s)).findFirst().orElse(null); // file nghe đầu tiên trong nhóm → ExamWorkbookParser.blank() dòng 660
                String script = group.stream().map(q -> q.scriptKo).filter(s -> !blank(s)).findFirst().orElse(null); // lời thoại đầu tiên → ExamWorkbookParser.blank() dòng 660
                String passage = group.stream().map(q -> q.passageKo).filter(s -> !blank(s)).findFirst().orElse(null); // đoạn văn đầu tiên → ExamWorkbookParser.blank() dòng 660
                String img = group.stream().map(q -> q.imageFile).filter(s -> !blank(s)).findFirst().orElse(null); // ảnh đầu tiên → ExamWorkbookParser.blank() dòng 660
                for (ParsedWorkbook.QuestionRow q : group) { // duyệt câu trong nhóm
                    if (blank(q.audioFile) && audio != null) q.audioFile = audio; // điền file nghe còn thiếu → ExamWorkbookParser.blank() dòng 660
                    if (blank(q.scriptKo) && script != null) q.scriptKo = script; // điền lời thoại còn thiếu → ExamWorkbookParser.blank() dòng 660
                    if (blank(q.passageKo) && passage != null) q.passageKo = passage; // điền đoạn văn còn thiếu → ExamWorkbookParser.blank() dòng 660
                    if (blank(q.imageFile) && img != null) q.imageFile = img; // điền ảnh còn thiếu → ExamWorkbookParser.blank() dòng 660
                }
            }
        }

        // 3. Lan truyền các câu liên tiếp theo dạng nhóm hoặc khi dùng chung đoạn văn / phụ đề
        List<Skill> skills = targetSkill != null ? List.of(targetSkill) : List.of(Skill.LISTENING, Skill.READING); // các kỹ năng cần xét
        for (Skill sk : skills) { // duyệt từng kỹ năng
            List<ParsedWorkbook.QuestionRow> list = out.questions.stream() // các câu của kỹ năng
                    .filter(q -> q.skill == sk && q.no != null) // có số câu
                    .sorted(Comparator.comparingInt(q -> q.no)) // sắp theo số câu
                    .toList(); // danh sách bất biến
            if (list.size() < 2) continue; // dưới 2 câu thì bỏ qua

            int n = list.size(); // tổng số câu
            int i = 0; // con trỏ câu đang xét
            while (i < n) { // duyệt tới hết
                ParsedWorkbook.QuestionRow q0 = list.get(i); // câu đầu của nhóm tiềm năng
                QuestionTypeDef type0 = null; // dạng của câu đầu
                if (!blank(q0.typeCode)) { // có mã dạng → ExamWorkbookParser.blank() dòng 660
                    type0 = QuestionTypeCatalog.byCode(q0.typeCode).orElse(null); // tra theo mã → QuestionTypeCatalog.byCode() dòng 180
                }
                if (type0 == null && q0.no != null) { // chưa có dạng
                    type0 = QuestionTypeCatalog.resolve(track, sk, q0.no).orElse(null); // suy theo số câu chuẩn → QuestionTypeCatalog.resolve() dòng 205
                }

                boolean isGrouped = type0 != null && type0.isGrouped(); // dạng thuộc loại nhóm câu (isGrouped) → QuestionTypeDef.isGrouped() dòng 40
                int maxGroup = (sk == Skill.READING) ? 3 : 2; // nhóm tối đa: Đọc 3 câu, Nghe 2 câu

                int matched = 1; // số câu đã khớp nhóm (tính câu đầu)
                while (matched < maxGroup && (i + matched) < n) { // còn chỗ và còn câu
                    ParsedWorkbook.QuestionRow qNext = list.get(i + matched); // câu kế tiếp
                    boolean samePassage = (sk == Skill.READING && !blank(q0.passageKo) && !blank(qNext.passageKo) // Đọc: cùng đoạn văn → ExamWorkbookParser.blank() dòng 660
                            && clean(q0.passageKo).equals(clean(qNext.passageKo))); // so sánh sau khi clean() → ExamWorkbookParser.clean() dòng 434
                    boolean passBlank = (sk == Skill.READING && !blank(q0.passageKo) && blank(qNext.passageKo)); // Đọc: câu sau bỏ trống đoạn văn → ExamWorkbookParser.blank() dòng 660

                    boolean sameScript = (sk == Skill.LISTENING && !blank(q0.scriptKo) && !blank(qNext.scriptKo) // Nghe: cùng lời thoại → ExamWorkbookParser.blank() dòng 660
                            && clean(q0.scriptKo).equals(clean(qNext.scriptKo))); // so sánh sau khi clean() → ExamWorkbookParser.clean() dòng 434
                    boolean scriptBlank = (sk == Skill.LISTENING && !blank(q0.scriptKo) && blank(qNext.scriptKo)); // Nghe: câu sau bỏ trống lời thoại → ExamWorkbookParser.blank() dòng 660

                    boolean sameAudio = (sk == Skill.LISTENING && !blank(q0.audioFile) && !blank(qNext.audioFile) // Nghe: cùng file nghe → ExamWorkbookParser.blank() dòng 660
                            && q0.audioFile.trim().equalsIgnoreCase(qNext.audioFile.trim())); // so tên file không phân biệt hoa thường
                    boolean audioBlank = (sk == Skill.LISTENING && !blank(q0.audioFile) && blank(qNext.audioFile)); // Nghe: câu sau bỏ trống file nghe → ExamWorkbookParser.blank() dòng 660

                    boolean sameType = isGrouped && (blank(qNext.typeCode) || (type0 != null && qNext.typeCode.equalsIgnoreCase(type0.code()))); // cùng dạng nhóm (hoặc câu sau chưa ghi dạng) → ExamWorkbookParser.blank() dòng 660

                    if (samePassage || (isGrouped && passBlank && sameType) // cùng đoạn văn, hoặc dạng nhóm mà câu sau bỏ trống đoạn văn
                            || sameScript || sameAudio || (isGrouped && (scriptBlank || audioBlank) && sameType)) { // hoặc cùng lời thoại / file nghe, hoặc dạng nhóm bỏ trống
                        matched++; // tính vào nhóm
                    } else { // trường hợp còn lại
                        break; // không khớp thì dừng nhóm
                    }
                }

                if (matched > 1) { // có nhóm từ 2 câu
                    String sharedAudio = null; // file nghe chung
                    String sharedScript = null; // lời thoại chung
                    String sharedPassage = null; // đoạn văn chung
                    String sharedImg = null; // ảnh chung
                    for (int k = 0; k < matched; k++) { // duyệt câu trong nhóm
                        ParsedWorkbook.QuestionRow q = list.get(i + k); // câu thứ k
                        if (sharedAudio == null && !blank(q.audioFile)) sharedAudio = q.audioFile; // lấy file nghe đầu tiên → ExamWorkbookParser.blank() dòng 660
                        if (sharedScript == null && !blank(q.scriptKo)) sharedScript = q.scriptKo; // lấy lời thoại đầu tiên → ExamWorkbookParser.blank() dòng 660
                        if (sharedPassage == null && !blank(q.passageKo)) sharedPassage = q.passageKo; // lấy đoạn văn đầu tiên → ExamWorkbookParser.blank() dòng 660
                        if (sharedImg == null && !blank(q.imageFile)) sharedImg = q.imageFile; // lấy ảnh đầu tiên → ExamWorkbookParser.blank() dòng 660
                    }

                    String gid = !blank(q0.groupId) ? q0.groupId : ((sk == Skill.LISTENING ? "L" : "R") + q0.no); // mã nhóm: giữ của câu đầu, không có thì "L"/"R" + số câu → ExamWorkbookParser.blank() dòng 660
                    for (int k = 0; k < matched; k++) { // duyệt lại để điền
                        ParsedWorkbook.QuestionRow q = list.get(i + k); // câu thứ k
                        if (blank(q.audioFile) && sharedAudio != null) q.audioFile = sharedAudio; // điền file nghe → ExamWorkbookParser.blank() dòng 660
                        if (blank(q.scriptKo) && sharedScript != null) q.scriptKo = sharedScript; // điền lời thoại → ExamWorkbookParser.blank() dòng 660
                        if (blank(q.passageKo) && sharedPassage != null) q.passageKo = sharedPassage; // điền đoạn văn → ExamWorkbookParser.blank() dòng 660
                        if (blank(q.imageFile) && sharedImg != null) q.imageFile = sharedImg; // điền ảnh → ExamWorkbookParser.blank() dòng 660
                        if (blank(q.groupId)) q.groupId = gid; // điền mã nhóm → ExamWorkbookParser.blank() dòng 660
                        if (type0 != null && blank(q.typeCode)) q.typeCode = type0.code(); // điền mã dạng theo câu đầu → ExamWorkbookParser.blank() dòng 660
                    }
                    i += matched; // nhảy qua cả nhóm
                } else { // trường hợp còn lại
                    i++; // không có nhóm thì sang câu kế
                }
            }
        }
    }

    // ===== ĐỌC SHEET WRITING (KIỂU FILE CŨ) =====
    // Gọi từ parse() khi file có sheet QUESTIONS + WRITING
    private static void parseWriting(Sheet sheet, ParsedWorkbook out) {
        Map<String, Integer> idx = headerIndex(sheet); // map cột → ExamWorkbookParser.headerIndex() dòng 189
        if (idx.isEmpty()) return; // sheet rỗng thì bỏ qua
        if (!checkHeaders(sheet, idx, WRITING_REQUIRED, out)) return; // kiểm tra cột "no" → ExamWorkbookParser.checkHeaders() dòng 209
        for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) { // duyệt các dòng dữ liệu
            Row row = sheet.getRow(r); // dòng thứ r
            if (isBlankRow(row, idx) || isWritingContentEmpty(row, idx)) continue; // bỏ dòng trống → ExamWorkbookParser.isBlankRow() dòng 235 → ExamWorkbookParser.isWritingContentEmpty() dòng 262
            ParsedWorkbook.WritingRow w = new ParsedWorkbook.WritingRow(); // tạo dòng Viết (ParsedWorkbook.WritingRow)
            w.row = r + 1; // số dòng Excel
            w.noRaw = cell(row, idx, "no"); // số câu gốc → ExamWorkbookParser.cell() dòng 221
            w.no = parseInt(w.noRaw); // số câu dạng số → ExamWorkbookParser.parseInt() dòng 275
            w.typeCode = upper(cell(row, idx, "type_code")); // mã dạng (viết hoa) → ExamWorkbookParser.upper() dòng 654 → ExamWorkbookParser.cell() dòng 221
            w.promptKo = cell(row, idx, "prompt_ko"); // đề bài → ExamWorkbookParser.cell() dòng 221
            w.passageKo = cell(row, idx, "passage_ko"); // đoạn văn → ExamWorkbookParser.cell() dòng 221
            w.keys1 = cell(row, idx, "keys_1"); // đáp án chấp nhận ㉠ (ngăn bằng "|") → ExamWorkbookParser.cell() dòng 221
            w.keys2 = cell(row, idx, "keys_2"); // đáp án chấp nhận ㉡ → ExamWorkbookParser.cell() dòng 221
            w.chartJson = cell(row, idx, "chart_json"); // dữ liệu biểu đồ (câu 53) → ExamWorkbookParser.cell() dòng 221
            w.modelAnswer = cell(row, idx, "model_answer"); // bài mẫu → ExamWorkbookParser.cell() dòng 221
            w.rubricNote = cell(row, idx, "rubric_note"); // ghi chú chấm → ExamWorkbookParser.cell() dòng 221
            if (w.rubricNote == null) w.rubricNote = cell(row, idx, "explanation_vi"); // không có thì lấy cột giải thích → ExamWorkbookParser.cell() dòng 221
            if ((w.no == null || w.no <= 52) && blank(w.modelAnswer) && (!blank(w.keys1) || !blank(w.keys2))) { // câu 51–52 thiếu bài mẫu nhưng có đáp án → ExamWorkbookParser.blank() dòng 660
                String k1 = w.keys1 != null ? w.keys1.split("\\|")[0].trim() : ""; // lấy đáp án đầu tiên của ㉠
                String k2 = w.keys2 != null ? w.keys2.split("\\|")[0].trim() : ""; // lấy đáp án đầu tiên của ㉡
                w.modelAnswer = "㉠ " + k1 + " ㉡ " + k2; // tự ghép bài mẫu "㉠ ... ㉡ ..."
            }
            out.writings.add(w); // thêm vào kết quả
        }
    }

    // ===== ĐỌC SHEET VIẾT (KIỂU FILE THEO KỸ NĂNG) =====
    // Gọi từ parse() và parseSkill(); logic giống parseWriting()
    private static void parseSkillWriting(Sheet sheet, Track track, ParsedWorkbook out) {
        Map<String, Integer> idx = headerIndex(sheet); // map cột → ExamWorkbookParser.headerIndex() dòng 189
        if (idx.isEmpty()) return; // sheet rỗng
        if (!checkHeaders(sheet, idx, WRITING_REQUIRED, out)) return; // kiểm tra cột "no" → ExamWorkbookParser.checkHeaders() dòng 209
        for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) { // duyệt dòng dữ liệu
            Row row = sheet.getRow(r); // dòng thứ r
            if (isBlankRow(row, idx) || isWritingContentEmpty(row, idx)) continue; // bỏ dòng trống → ExamWorkbookParser.isBlankRow() dòng 235 → ExamWorkbookParser.isWritingContentEmpty() dòng 262
            ParsedWorkbook.WritingRow w = new ParsedWorkbook.WritingRow(); // tạo dòng Viết
            w.row = r + 1; // số dòng Excel
            w.noRaw = cell(row, idx, "no"); // số câu gốc → ExamWorkbookParser.cell() dòng 221
            w.no = parseInt(w.noRaw); // số câu dạng số → ExamWorkbookParser.parseInt() dòng 275
            w.typeCode = upper(cell(row, idx, "type_code")); // mã dạng → ExamWorkbookParser.upper() dòng 654 → ExamWorkbookParser.cell() dòng 221
            w.promptKo = cell(row, idx, "prompt_ko"); // đề bài → ExamWorkbookParser.cell() dòng 221
            w.passageKo = cell(row, idx, "passage_ko"); // đoạn văn → ExamWorkbookParser.cell() dòng 221
            w.keys1 = cell(row, idx, "keys_1"); // đáp án ㉠ → ExamWorkbookParser.cell() dòng 221
            w.keys2 = cell(row, idx, "keys_2"); // đáp án ㉡ → ExamWorkbookParser.cell() dòng 221
            w.chartJson = cell(row, idx, "chart_json"); // dữ liệu biểu đồ → ExamWorkbookParser.cell() dòng 221
            w.modelAnswer = cell(row, idx, "model_answer"); // bài mẫu → ExamWorkbookParser.cell() dòng 221
            w.rubricNote = cell(row, idx, "rubric_note"); // ghi chú chấm → ExamWorkbookParser.cell() dòng 221
            if (w.rubricNote == null) w.rubricNote = cell(row, idx, "explanation_vi"); // không có thì lấy cột giải thích → ExamWorkbookParser.cell() dòng 221
            if ((w.no == null || w.no <= 52) && blank(w.modelAnswer) && (!blank(w.keys1) || !blank(w.keys2))) { // câu 51–52 thiếu bài mẫu nhưng có đáp án → ExamWorkbookParser.blank() dòng 660
                String k1 = w.keys1 != null ? w.keys1.split("\\|")[0].trim() : ""; // đáp án đầu của ㉠
                String k2 = w.keys2 != null ? w.keys2.split("\\|")[0].trim() : ""; // đáp án đầu của ㉡
                w.modelAnswer = "㉠ " + k1 + " ㉡ " + k2; // tự ghép bài mẫu
            }
            out.writings.add(w); // thêm vào kết quả
        }
    }

    // ===== Hàm phụ: CHUỖI -> Skill =====
    // Gọi từ parseQuestions() (cột skill)
    private static Skill parseSkill(String raw) {
        if (raw == null) return null; // không có giá trị
        try { // thử đổi sang enum
            return Skill.valueOf(raw.trim().toUpperCase(Locale.ROOT)); // "listening" -> LISTENING
        } catch (IllegalArgumentException e) { // giá trị lạ
            return null; // trả null để validator báo lỗi
        }
    }

    // Hàm phụ: trim + viết hoa (null giữ null). Gọi từ các hàm parse*
    private static String upper(String s) {
        return s == null ? null : s.trim().toUpperCase(Locale.ROOT); // chuẩn hoá chuỗi
    }

    // Hàm phụ: chuỗi null hoặc toàn khoảng trắng. Dùng khắp class
    // [Luồng] Gọi từ: ExamWorkbookParser.isQuestionContentEmpty() dòng 256, 257, ExamWorkbookParser.isWritingContentEmpty() dòng 270, ExamWorkbookParser.parseQuestions() dòng 317, 319, 324 …, ExamWorkbookParser.parseSkillQuestions() dòng 378, 380, 385 …, ExamWorkbookParser.propagateSharedResources() dòng 454, 455, 456 …, ExamWorkbookParser.parseWriting() dòng 602 … (+1 nơi khác)
    private static boolean blank(String s) {
        return s == null || s.isBlank(); // kiểm tra trống
    }
}
