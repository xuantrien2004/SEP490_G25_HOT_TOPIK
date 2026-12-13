package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.Skill; // Enum kỹ năng
import com.hottopik.entity.exam.Track; // Enum TOPIK I/II
import org.apache.poi.ss.usermodel.*; // Apache POI: Workbook, Sheet, Row, Cell, CellStyle...
import org.apache.poi.xssf.usermodel.XSSFWorkbook; // Tạo file .xlsx

import java.io.ByteArrayOutputStream; // Bộ đệm ghi file ra byte
import java.io.IOException; // Lỗi ghi file
import java.util.List; // List

// Lớp ExamTemplateBuilder: tạo file Excel mẫu nhập đề: mẫu theo từng kỹ năng hoặc toàn bộ đề (mỗi kỹ năng một sheet riêng). Cột tiếng Việt chuẩn.
// Gọi từ controller nhập đề (ContentExamController) khi Content Manager bấm "Tải file mẫu"; trả mảng byte để gửi file về trình duyệt.
public final class ExamTemplateBuilder { // Lớp tiện ích tĩnh

    public static final String[] HEADERS_LISTENING = { // Tiêu đề cột sheet Nghe
            "Câu", "Mã dạng câu", "Tên dạng câu", "Phụ đề", // tiếp chuỗi của dòng trên
            "Câu hỏi/Đề bài", "Phương án 1", "Phương án 2", "Phương án 3", "Phương án 4", // tiếp chuỗi của dòng trên
            "Đáp án đúng", "Giải thích" // tiếp chuỗi của dòng trên
    };

    public static final String[] HEADERS_READING = { // Tiêu đề cột sheet Đọc
            "Câu", "Mã dạng câu", "Tên dạng câu", "Đoạn văn chung", // tiếp chuỗi của dòng trên
            "Câu hỏi/Đề bài", "Phương án 1", "Phương án 2", "Phương án 3", "Phương án 4", // tiếp chuỗi của dòng trên
            "Đáp án đúng", "Giải thích" // tiếp chuỗi của dòng trên
    };

    public static final String[] HEADERS_WRITING = { // Tiêu đề cột sheet Viết
            "Câu", "Mã dạng câu", "Tên dạng câu", "Đoạn văn dùng chung", // tiếp chuỗi của dòng trên
            "Câu hỏi/Đề bài", "Đáp án chấp nhận chỗ ㉠", "Đáp án chấp nhận chỗ ㉡", "Giải thích" // tiếp chuỗi của dòng trên
    };

    public static final String DANG_CAU_NOTE = "(*) GHI CHÚ: Cột 'Vị trí câu' và 'Số câu yêu cầu' là mặc định, có thể thay đổi tuỳ vào đề. Nếu đề không có gì khác biệt thì phải theo thông số của 2 cột này."; // Ghi chú in ở đầu sheet DANG_CAU

    // [Luồng] Constructor private: ExamTemplateBuilder là lớp tiện ích chỉ có hàm static (gọi thẳng ExamTemplateBuilder.tênHàm(...)), không tạo đối tượng
    private ExamTemplateBuilder() { // Không cho tạo đối tượng
    }

    // Hàm phụ: style dòng tiêu đề (đậm, nền xanh nhạt, canh giữa, viền)
    // [Luồng] Gọi từ: ExamTemplateBuilder.buildSkillTemplate() dòng 153, ExamTemplateBuilder.buildFullTemplate() dòng 242
    private static CellStyle createHeaderStyle(Workbook wb) {
        CellStyle header = wb.createCellStyle(); // Style mới
        Font bold = wb.createFont(); // Font
        bold.setBold(true); // Đậm
        header.setFont(bold); // Gán font
        header.setFillForegroundColor(IndexedColors.LIGHT_GREEN.getIndex()); // Nền xanh nhạt
        header.setFillPattern(FillPatternType.SOLID_FOREGROUND); // Tô đặc
        header.setAlignment(HorizontalAlignment.CENTER); // Canh giữa ngang
        header.setVerticalAlignment(VerticalAlignment.CENTER); // Canh giữa dọc
        header.setBorderBottom(BorderStyle.THIN); // Viền 4 phía
        header.setBorderTop(BorderStyle.THIN); // gọi header.setBorderTop()
        header.setBorderLeft(BorderStyle.THIN); // gọi header.setBorderLeft()
        header.setBorderRight(BorderStyle.THIN); // gọi header.setBorderRight()
        return header; // Trả style
    }

    // Hàm phụ: style dòng ghi chú (nghiêng, đậm, đỏ, nền vàng nhạt)
    // [Luồng] Gọi từ: ExamTemplateBuilder.buildSkillTemplate() dòng 201, ExamTemplateBuilder.buildFullTemplate() dòng 289
    private static CellStyle createNoteStyle(Workbook wb) {
        CellStyle noteStyle = wb.createCellStyle(); // Style mới
        Font noteFont = wb.createFont(); // Font
        noteFont.setItalic(true); // Nghiêng
        noteFont.setBold(true); // Đậm
        noteFont.setColor(IndexedColors.DARK_RED.getIndex()); // Màu đỏ sẫm
        noteStyle.setFont(noteFont); // Gán font
        noteStyle.setVerticalAlignment(VerticalAlignment.CENTER); // Canh giữa dọc
        noteStyle.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex()); // Nền vàng nhạt
        noteStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND); // Tô đặc
        noteStyle.setBorderBottom(BorderStyle.THIN); // Viền 4 phía
        noteStyle.setBorderTop(BorderStyle.THIN); // gọi noteStyle.setBorderTop()
        noteStyle.setBorderLeft(BorderStyle.THIN); // gọi noteStyle.setBorderLeft()
        noteStyle.setBorderRight(BorderStyle.THIN); // gọi noteStyle.setBorderRight()
        return noteStyle; // Trả style
    }

    // Hàm phụ: style ô dữ liệu (xuống dòng, canh trên)
    // [Luồng] Gọi từ: ExamTemplateBuilder.buildSkillTemplate() dòng 154, ExamTemplateBuilder.buildFullTemplate() dòng 243
    private static CellStyle createWrapStyle(Workbook wb) {
        CellStyle wrap = wb.createCellStyle(); // Style mới
        wrap.setWrapText(true); // Xuống dòng
        wrap.setVerticalAlignment(VerticalAlignment.TOP); // Canh trên
        return wrap; // Trả style
    }

    // Hàm phụ: style ô canh giữa
    // [Luồng] Gọi từ: ExamTemplateBuilder.buildSkillTemplate() dòng 155, ExamTemplateBuilder.buildFullTemplate() dòng 244
    private static CellStyle createCenterStyle(Workbook wb) {
        CellStyle centerWrap = wb.createCellStyle(); // Style mới
        centerWrap.setWrapText(true); // Xuống dòng
        centerWrap.setVerticalAlignment(VerticalAlignment.TOP); // Canh trên
        centerWrap.setAlignment(HorizontalAlignment.CENTER); // Canh giữa ngang
        return centerWrap; // Trả style
    }

    // Hàm phụ: style ô mã dạng (canh giữa + đậm)
    // [Luồng] Gọi từ: ExamTemplateBuilder.buildSkillTemplate() dòng 156, ExamTemplateBuilder.buildFullTemplate() dòng 245
    private static CellStyle createCodeStyle(Workbook wb, CellStyle centerWrap) {
        CellStyle codeStyle = wb.createCellStyle(); // Style mới
        codeStyle.cloneStyleFrom(centerWrap); // Chép từ style canh giữa
        Font codeFont = wb.createFont(); // Font
        codeFont.setBold(true); // Đậm
        codeStyle.setFont(codeFont); // Gán font
        return codeStyle; // Trả style
    }

    // Hàm phụ: đặt độ rộng cột theo kỹ năng (đơn vị 1/256 ký tự)
    // [Luồng] Gọi từ: ExamTemplateBuilder.buildSkillTemplate() dòng 197, ExamTemplateBuilder.buildFullTemplate() dòng 284
    private static void setColumnWidths(Sheet sheet, Skill skill) {
        if (skill == Skill.LISTENING) { // Sheet Nghe: 11 cột
            sheet.setColumnWidth(0, 8 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(1, 15 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(2, 35 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(3, 45 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(4, 35 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(5, 25 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(6, 25 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(7, 25 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(8, 25 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(9, 14 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(10, 35 * 256); // gọi sheet.setColumnWidth()
        } else if (skill == Skill.READING) { // Sheet Đọc: 11 cột
            sheet.setColumnWidth(0, 8 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(1, 15 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(2, 35 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(3, 45 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(4, 35 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(5, 25 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(6, 25 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(7, 25 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(8, 25 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(9, 14 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(10, 35 * 256); // gọi sheet.setColumnWidth()
        } else { // Sheet Viết: 8 cột
            sheet.setColumnWidth(0, 8 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(1, 15 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(2, 35 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(3, 45 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(4, 45 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(5, 35 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(6, 35 * 256); // gọi sheet.setColumnWidth()
            sheet.setColumnWidth(7, 35 * 256); // gọi sheet.setColumnWidth()
        }
    }

    // ===== FILE MẪU THEO 1 KỸ NĂNG =====
    // Sheet chính có sẵn số câu của phần thi + sheet DANG_CAU liệt kê dạng câu.
    // [Luồng] Gọi từ: ContentExamController.template() dòng 1292, ContentExamController.sourceTemplate() dòng 1329
    public static byte[] buildSkillTemplate(Track track, Skill skill) throws IOException {
        if (track == Track.TOPIK_I && skill == Skill.WRITING) { // TOPIK I không có Viết
            throw new IllegalArgumentException("TOPIK I không có kỹ năng Viết."); // báo lỗi: TOPIK I không có kỹ năng Viết.
        }
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) { // Tạo workbook + bộ đệm
            CellStyle header = createHeaderStyle(wb); // Style tiêu đề → ExamTemplateBuilder.createHeaderStyle() dòng 41
            CellStyle wrap = createWrapStyle(wb); // Style dữ liệu → ExamTemplateBuilder.createWrapStyle() dòng 78
            CellStyle centerWrap = createCenterStyle(wb); // Style canh giữa → ExamTemplateBuilder.createCenterStyle() dòng 87
            CellStyle codeStyle = createCodeStyle(wb, centerWrap); // Style mã dạng → ExamTemplateBuilder.createCodeStyle() dòng 97

            String sheetName = switch (skill) { // Tên sheet theo kỹ năng
                case LISTENING -> "NGHE"; // trường hợp LISTENING
                case READING -> "DOC"; // trường hợp READING
                case WRITING -> "VIET"; // trường hợp WRITING
            };

            Sheet mainSheet = wb.createSheet(sheetName); // Tạo sheet chính
            String[] headers = switch (skill) { // Tiêu đề cột theo kỹ năng
                case LISTENING -> HEADERS_LISTENING; // trường hợp LISTENING
                case READING -> HEADERS_READING; // trường hợp READING
                case WRITING -> HEADERS_WRITING; // trường hợp WRITING
            };

            writeRow(mainSheet, 0, headers, header); // Hàm phụ writeRow(): ghi dòng tiêu đề → ExamTemplateBuilder.writeRow() dòng 336

            QuestionTypeCatalog.Section section = QuestionTypeCatalog.section(track, skill) // Phần thi (số câu đầu/cuối) của track + kỹ năng → QuestionTypeCatalog.section() dòng 227
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy section cho " + track + " - " + skill));

            int rowIdx = 1; // Dòng bắt đầu dữ liệu
            for (int no = section.firstNo(); no <= section.lastNo(); no++) { // Mỗi số câu 1 dòng
                Row r = mainSheet.createRow(rowIdx++); // Tạo dòng
                for (int c = 0; c < headers.length; c++) { // Tạo các ô
                    Cell cell = r.createCell(c); // Ô
                    if (c == 0) { // Cột Câu: ghi số câu
                        cell.setCellValue(no); // Số câu
                        cell.setCellStyle(centerWrap); // Canh giữa
                    } else if (c == 1) { // Cột Mã dạng: để trống
                        cell.setCellValue(""); // Rỗng
                        cell.setCellStyle(codeStyle); // Style mã
                    } else if (c == 2) { // Cột Tên dạng
                        cell.setCellValue(""); // Rỗng
                        cell.setCellStyle(wrap); // Style dữ liệu
                    } else { // Các cột còn lại
                        cell.setCellValue(""); // Rỗng
                        cell.setCellStyle(wrap); // Style dữ liệu
                    }
                }
            }

            setColumnWidths(mainSheet, skill); // Đặt độ rộng cột → ExamTemplateBuilder.setColumnWidths() dòng 108

            // Sheet 2: Danh sách dạng câu (DANG_CAU)
            Sheet typesSheet = wb.createSheet("DANG_CAU"); // Sheet tra cứu dạng câu
            CellStyle noteStyle = createNoteStyle(wb); // Style ghi chú → ExamTemplateBuilder.createNoteStyle() dòng 59

            Row noteRow = typesSheet.createRow(0); // Dòng ghi chú
            noteRow.setHeightInPoints(24); // Chiều cao
            Cell noteCell = noteRow.createCell(0); // Ô ghi chú
            noteCell.setCellValue(DANG_CAU_NOTE); // Nội dung ghi chú
            noteCell.setCellStyle(noteStyle); // Style
            for (int i = 1; i <= 5; i++) { // Tô style cho các ô gộp
                Cell nc = noteRow.createCell(i); // Ô
                nc.setCellStyle(noteStyle); // Style
            }
            typesSheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, 5)); // Gộp ô A1:F1

            String[] typeHeaders = {"Mã dạng câu", "Tên dạng câu", "Vị trí câu (*Mặc định)", "Đề bài mẫu tiếng Hàn", "Số câu yêu cầu (*Mặc định)", "Cấu trúc bài / Ghi chú"}; // Tiêu đề sheet DANG_CAU
            writeRow(typesSheet, 1, typeHeaders, header); // Ghi tiêu đề ở dòng 2 → ExamTemplateBuilder.writeRow() dòng 336
            int tr = 2; // Dòng bắt đầu
            for (QuestionTypeDef d : QuestionTypeCatalog.forTrackAndSkill(track, skill)) { // Mỗi dạng câu của track + kỹ năng 1 dòng → QuestionTypeCatalog.forTrackAndSkill() dòng 199
                Row r = typesSheet.createRow(tr++); // Tạo dòng
                Cell c0 = r.createCell(0); c0.setCellValue(d.code()); c0.setCellStyle(codeStyle); // Mã dạng
                Cell c1 = r.createCell(1); c1.setCellValue(d.name()); c1.setCellStyle(wrap); // Tên dạng
                Cell c2 = r.createCell(2); c2.setCellValue(d.rangeLabel()); c2.setCellStyle(centerWrap); // Dải số câu → QuestionTypeDef.rangeLabel() dòng 64
                Cell c3 = r.createCell(3); c3.setCellValue(d.instructionKo()); c3.setCellStyle(wrap); // Hướng dẫn tiếng Hàn
                Cell c4 = r.createCell(4); c4.setCellValue(d.requiredCount()); c4.setCellStyle(centerWrap); // Số câu yêu cầu → QuestionTypeDef.requiredCount() dòng 27
                Cell c5 = r.createCell(5); c5.setCellValue(d.groupLabel()); c5.setCellStyle(wrap); // Kiểu nhóm câu → QuestionTypeDef.groupLabel() dòng 93
            }
            typesSheet.setColumnWidth(0, 15 * 256); // Độ rộng các cột sheet DANG_CAU
            typesSheet.setColumnWidth(1, 35 * 256); // gọi typesSheet.setColumnWidth()
            typesSheet.setColumnWidth(2, 22 * 256); // gọi typesSheet.setColumnWidth()
            typesSheet.setColumnWidth(3, 50 * 256); // gọi typesSheet.setColumnWidth()
            typesSheet.setColumnWidth(4, 22 * 256); // gọi typesSheet.setColumnWidth()
            typesSheet.setColumnWidth(5, 25 * 256); // gọi typesSheet.setColumnWidth()

            wb.write(out); // Ghi workbook
            return out.toByteArray(); // Trả mảng byte
        }
    }

    // ===== FILE MẪU CẢ ĐỀ (mỗi kỹ năng 1 sheet) =====
    // [Luồng] Gọi từ: ExamTemplateBuilder.build() dòng 331, ContentExamController.template() dòng 1303, ContentExamController.sourceFullTemplate() dòng 1348
    public static byte[] buildFullTemplate(Track track) throws IOException {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) { // Tạo workbook + bộ đệm
            CellStyle header = createHeaderStyle(wb); // Style tiêu đề → ExamTemplateBuilder.createHeaderStyle() dòng 41
            CellStyle wrap = createWrapStyle(wb); // Style dữ liệu → ExamTemplateBuilder.createWrapStyle() dòng 78
            CellStyle centerWrap = createCenterStyle(wb); // Style canh giữa → ExamTemplateBuilder.createCenterStyle() dòng 87
            CellStyle codeStyle = createCodeStyle(wb, centerWrap); // Style mã dạng → ExamTemplateBuilder.createCodeStyle() dòng 97

            List<QuestionTypeCatalog.Section> sections = QuestionTypeCatalog.sections(track); // Các phần thi của track → QuestionTypeCatalog.sections() dòng 213
            for (QuestionTypeCatalog.Section section : sections) { // Mỗi phần 1 sheet
                Skill skill = section.skill(); // Kỹ năng
                String sheetName = switch (skill) { // Tên sheet
                    case LISTENING -> "NGHE"; // trường hợp LISTENING
                    case READING -> "DOC"; // trường hợp READING
                    case WRITING -> "VIET"; // trường hợp WRITING
                };
                String[] headers = switch (skill) { // Tiêu đề cột
                    case LISTENING -> HEADERS_LISTENING; // trường hợp LISTENING
                    case READING -> HEADERS_READING; // trường hợp READING
                    case WRITING -> HEADERS_WRITING; // trường hợp WRITING
                };

                Sheet sheet = wb.createSheet(sheetName); // Tạo sheet
                writeRow(sheet, 0, headers, header); // Ghi tiêu đề → ExamTemplateBuilder.writeRow() dòng 336

                int rowIdx = 1; // Dòng bắt đầu
                for (int no = section.firstNo(); no <= section.lastNo(); no++) { // Mỗi số câu 1 dòng (giống bản theo kỹ năng)
                    Row r = sheet.createRow(rowIdx++); // r = kết quả sheet.createRow()
                    for (int c = 0; c < headers.length; c++) { // vòng lặp theo chỉ số
                        Cell cell = r.createCell(c); // cell = kết quả r.createCell()
                        if (c == 0) { // nếu c == 0
                            cell.setCellValue(no); // gọi cell.setCellValue()
                            cell.setCellStyle(centerWrap); // gọi cell.setCellStyle()
                        } else if (c == 1) { // ngược lại, nếu c == 1
                            cell.setCellValue(""); // gọi cell.setCellValue()
                            cell.setCellStyle(codeStyle); // gọi cell.setCellStyle()
                        } else if (c == 2) { // ngược lại, nếu c == 2
                            cell.setCellValue(""); // gọi cell.setCellValue()
                            cell.setCellStyle(wrap); // gọi cell.setCellStyle()
                        } else { // trường hợp còn lại
                            cell.setCellValue(""); // gọi cell.setCellValue()
                            cell.setCellStyle(wrap); // gọi cell.setCellStyle()
                        }
                    }
                }
                setColumnWidths(sheet, skill); // Độ rộng cột → ExamTemplateBuilder.setColumnWidths() dòng 108
            }

            // Sheet DANG_CAU: Danh sách toàn bộ dạng câu của track
            Sheet typesSheet = wb.createSheet("DANG_CAU"); // Sheet tra cứu dạng câu
            CellStyle noteStyle = createNoteStyle(wb); // Style ghi chú → ExamTemplateBuilder.createNoteStyle() dòng 59

            Row noteRow = typesSheet.createRow(0); // Dòng ghi chú
            noteRow.setHeightInPoints(24); // Chiều cao
            Cell noteCell = noteRow.createCell(0); // Ô ghi chú
            noteCell.setCellValue(DANG_CAU_NOTE); // Nội dung
            noteCell.setCellStyle(noteStyle); // Style
            for (int i = 1; i <= 6; i++) { // Tô style ô gộp
                Cell nc = noteRow.createCell(i); // nc = kết quả noteRow.createCell()
                nc.setCellStyle(noteStyle); // gọi nc.setCellStyle()
            }
            typesSheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, 6)); // Gộp ô A1:G1

            String[] typeHeaders = {"Mã dạng câu", "Kỹ năng", "Tên dạng câu", "Vị trí câu (*Mặc định)", "Đề bài mẫu tiếng Hàn", "Số câu yêu cầu (*Mặc định)", "Cấu trúc bài / Ghi chú"}; // Tiêu đề sheet DANG_CAU (thêm cột Kỹ năng)
            writeRow(typesSheet, 1, typeHeaders, header); // Ghi tiêu đề → ExamTemplateBuilder.writeRow() dòng 336
            int tr = 2; // Dòng bắt đầu
            for (QuestionTypeDef d : QuestionTypeCatalog.forTrack(track)) { // Mỗi dạng câu của track 1 dòng → QuestionTypeCatalog.forTrack() dòng 187
                Row r = typesSheet.createRow(tr++); // Tạo dòng
                Cell c0 = r.createCell(0); c0.setCellValue(d.code()); c0.setCellStyle(codeStyle); // Mã dạng
                Cell c1 = r.createCell(1); c1.setCellValue(d.skill().getLabel()); c1.setCellStyle(wrap); // Kỹ năng
                Cell c2 = r.createCell(2); c2.setCellValue(d.name()); c2.setCellStyle(wrap); // Tên dạng
                Cell c3 = r.createCell(3); c3.setCellValue(d.rangeLabel()); c3.setCellStyle(centerWrap); // Dải số câu → QuestionTypeDef.rangeLabel() dòng 64
                Cell c4 = r.createCell(4); c4.setCellValue(d.instructionKo()); c4.setCellStyle(wrap); // Hướng dẫn tiếng Hàn
                Cell c5 = r.createCell(5); c5.setCellValue(d.requiredCount()); c5.setCellStyle(centerWrap); // Số câu yêu cầu → QuestionTypeDef.requiredCount() dòng 27
                Cell c6 = r.createCell(6); c6.setCellValue(d.groupLabel()); c6.setCellStyle(wrap); // Kiểu nhóm câu → QuestionTypeDef.groupLabel() dòng 93
            }
            typesSheet.setColumnWidth(0, 15 * 256); // Độ rộng các cột
            typesSheet.setColumnWidth(1, 15 * 256); // gọi typesSheet.setColumnWidth()
            typesSheet.setColumnWidth(2, 35 * 256); // gọi typesSheet.setColumnWidth()
            typesSheet.setColumnWidth(3, 22 * 256); // gọi typesSheet.setColumnWidth()
            typesSheet.setColumnWidth(4, 50 * 256); // gọi typesSheet.setColumnWidth()
            typesSheet.setColumnWidth(5, 22 * 256); // gọi typesSheet.setColumnWidth()
            typesSheet.setColumnWidth(6, 25 * 256); // gọi typesSheet.setColumnWidth()

            wb.write(out); // Ghi workbook
            return out.toByteArray(); // Trả mảng byte
        }
    }

    // Mặc định: file mẫu cả đề TOPIK II
    // [Luồng] Gọi từ: ContentExamController.template() dòng 1276, 1290, 1301, ContentExamController.sourceTemplate() dòng 1313, 1327, ContentExamController.sourceFullTemplate() dòng 1338, 1346, ContentExamController.candidates() dòng 1538, ContentExamController.questionDetail() dòng 1756 …
    public static byte[] build() throws IOException {
        return buildFullTemplate(Track.TOPIK_II); // Gọi buildFullTemplate → ExamTemplateBuilder.buildFullTemplate() dòng 240
    }

    // Hàm phụ: ghi 1 dòng giá trị vào sheet với style
    // [Luồng] Gọi từ: ExamTemplateBuilder.buildSkillTemplate() dòng 171, 215, ExamTemplateBuilder.buildFullTemplate() dòng 262, 303
    private static void writeRow(Sheet sheet, int idx, String[] values, CellStyle style) {
        Row row = sheet.createRow(idx); // Tạo dòng
        for (int i = 0; i < values.length; i++) { // Duyệt giá trị
            Cell c = row.createCell(i); // Ô
            c.setCellValue(values[i]); // Giá trị
            if (style != null) c.setCellStyle(style); // Gán style nếu có
        }
    }
}
