package com.hottopik.service.exam; // gói service đề thi

import com.fasterxml.jackson.databind.JsonNode; // nút JSON (đọc chart_json)
import com.fasterxml.jackson.databind.ObjectMapper; // Jackson: chuyển chuỗi JSON thành JsonNode
import com.hottopik.entity.exam.Skill; // enum kỹ năng
import com.hottopik.entity.exam.Track; // enum cấp thi
import com.hottopik.service.exam.ParsedWorkbook.QuestionRow; // 1 dòng câu trắc nghiệm do ExamWorkbookParser đọc ra
import com.hottopik.service.exam.ParsedWorkbook.WritingRow; // 1 dòng câu Viết do ExamWorkbookParser đọc ra

import java.nio.charset.StandardCharsets; // mã hoá UTF-8 khi băm
import java.security.MessageDigest; // băm SHA-256 nội dung câu
import java.util.*; // List, Map, Set, Optional, Comparator, HexFormat...
import java.util.function.Function; // hàm tra hash câu đã có trong DB (truyền từ ngoài vào)
import java.util.regex.Pattern; // biểu thức chính quy
import java.util.stream.Collectors; // gom stream thành Map / Set / chuỗi

// ===== ExamImportValidator: KIỂM TRA FILE ĐỀ TRƯỚC KHI NHẬP =====
// Gọi từ ExamImportService.validate...() sau khi ExamWorkbookParser đọc file; contentHash() còn dùng ở QuestionBankService, PlacementBankSeeder, SamplePaperSeeder
// Danh sách kiểm tra khi nhập đề (BRD 8.4). Lỗi chặn kích hoạt; cảnh báo thì không.
// Không phụ thuộc DB: dữ liệu ngoài (file đã tải, câu đã có trong ngân hàng) được truyền vào.
public final class ExamImportValidator { // class chỉ có hàm static

    // ===== RECORD Context: DỮ LIỆU NGOÀI CẦN ĐỂ KIỂM TRA =====
    // ExamImportService tạo Context rồi truyền vào validate()
    public record Context(Track track, boolean fullExam, boolean assessment, // track = cấp thi, fullExam = đề đầy đủ, assessment = nguồn dành cho đánh giá
                          Map<String, Long> mediaSizes, // tên file media đã tải (chữ thường) -> dung lượng byte
                          Function<Set<String>, Map<String, String>> existingHashLookup, // hàm nhận tập hash -> trả map hash -> mã câu đã có trong ngân hàng
                          ParsedWorkbook existingSystemWb) { // dữ liệu đã có trên hệ thống của nguồn này (để báo trùng), có thể null

        // constructor phụ không có existingSystemWb
        public Context(Track track, boolean fullExam, boolean assessment, // cấp thi, cờ đề đầy đủ, cờ đánh giá
                       Map<String, Long> mediaSizes, // media đã tải
                       Function<Set<String>, Map<String, String>> existingHashLookup) { // hàm tra hash
            this(track, fullExam, assessment, mediaSizes, existingHashLookup, null); // gọi constructor chính với existingSystemWb = null
        }
    }

    // ===== RECORD Result: KẾT QUẢ KIỂM TRA =====
    // Trả về cho ExamImportService để lưu vào ImportJob và hiện trên màn hình
    public record Result(List<ImportIssue> issues) { // issues = danh sách lỗi + cảnh báo
        public long errorCount() { // số lỗi (chặn kích hoạt)
            return issues.stream().filter(ImportIssue::isError).count(); // đếm issue có isError() → ImportIssue.isError() dòng 32
        }

        public long warningCount() { // số cảnh báo
            return issues.size() - errorCount(); // tổng trừ số lỗi → ExamImportValidator.Result.errorCount() dòng 41
        }
    }

    static final long LARGE_AUDIO_BYTES = 6L * 1024 * 1024; // ngưỡng file nghe lớn bất thường: 6 MB (package-private để test)
    private static final Pattern CAUSE = Pattern.compile("^c([1-9]|10)$", Pattern.CASE_INSENSITIVE); // cause_hint hợp lệ: c1..c10
    private static final Pattern MULTI_ANSWER = Pattern.compile("^\\s*[1-4]\\s*([,;/ ]+\\s*[1-4]\\s*)+$"); // nhận dạng đáp án ghi nhiều số, vd "1,3"
    private static final ObjectMapper JSON = new ObjectMapper(); // bộ đọc JSON cho chart_json

    // constructor private: không tạo đối tượng
    // [Luồng] Constructor private: ExamImportValidator là lớp tiện ích chỉ có hàm static (gọi thẳng ExamImportValidator.tênHàm(...)), không tạo đối tượng
    private ExamImportValidator() {
    }

    // ===== KIỂM TRA TOÀN BỘ FILE =====
    // Gọi từ ExamImportService (upload / xem lại / kích hoạt nguồn đề)
    public static Result validate(ParsedWorkbook wb, Context ctx) { // wb = dữ liệu đã đọc từ Excel, ctx = dữ liệu ngoài
        List<ImportIssue> issues = new ArrayList<>(wb.issues); // bắt đầu với lỗi đọc file mà parser đã ghi
        validateQuestions(wb, ctx, issues); // kiểm tra câu trắc nghiệm → ExamImportValidator.validateQuestions() dòng 78
        validateWriting(wb, ctx, issues); // kiểm tra câu Viết → ExamImportValidator.validateWriting() dòng 533
        warnUnusedMedia(wb, ctx, issues); // cảnh báo file media tải lên nhưng không dùng → ExamImportValidator.warnUnusedMedia() dòng 613
        issues.sort(Comparator.comparing((ImportIssue i) -> i.isError() ? 0 : 1) // sắp xếp: lỗi trước, cảnh báo sau
                .thenComparing(i -> i.sheet() == null ? "" : i.sheet()) // rồi theo sheet
                .thenComparing(i -> i.skill() == null ? "" : i.skill()) // rồi theo kỹ năng
                .thenComparing(i -> i.no() == null ? 0 : i.no())); // rồi theo số câu
        return new Result(issues); // trả Result cho ExamImportService
    }

    // ------------------------------------------------------------------ QUESTIONS

    // ===== KIỂM TRA CÂU TRẮC NGHIỆM =====
    // Gọi từ validate()
    private static void validateQuestions(ParsedWorkbook wb, Context ctx, List<ImportIssue> issues) {
        final String S = ParsedWorkbook.SHEET_QUESTIONS; // tên sheet dùng khi ghi lỗi
        Map<String, QuestionRow> bySlot = new HashMap<>(); // map "kỹ năng#số câu" -> dòng, để phát hiện trùng và kiểm tra cấu trúc

        for (QuestionRow q : wb.questions) { // duyệt từng câu
            String skillName = q.skill == null ? null : q.skill.name(); // tên kỹ năng (để ghi lỗi)
            if (q.no == null) { // số câu không đọc được
                issues.add(ImportIssue.error(S, q.row, skillName, null, // lỗi: no phải là số → ImportIssue.error() dòng 14
                        "Cột no phải là số nguyên (đang là \"" + nz(q.noRaw) + "\").")); // hiện giá trị gốc → ExamImportValidator.nz() dòng 704
            }
            if (q.skill == null) { // kỹ năng không hợp lệ
                issues.add(ImportIssue.error(S, q.row, null, q.no, // lỗi kỹ năng → ImportIssue.error() dòng 14
                        "Cột skill phải là LISTENING hoặc READING (đang là \"" + nz(q.skillRaw) + "\").")); // hiện giá trị gốc → ExamImportValidator.nz() dòng 704
            } else if (q.skill == Skill.WRITING) { // câu Viết nằm nhầm sheet trắc nghiệm
                issues.add(ImportIssue.error(S, q.row, skillName, q.no, // báo lỗi → ImportIssue.error() dòng 14
                        "Câu Viết nhập ở sheet WRITING, không nhập ở sheet QUESTIONS.")); // hướng dẫn nhập ở sheet WRITING
                continue; // bỏ qua câu này
            }
            if (q.no == null || q.skill == null) continue; // thiếu số câu / kỹ năng thì không kiểm tra tiếp

            Optional<QuestionTypeCatalog.Section> section = QuestionTypeCatalog.section(ctx.track(), q.skill); // khoảng số câu hợp lệ của phần thi (QuestionTypeCatalog.section) → QuestionTypeCatalog.section() dòng 227
            if (section.isEmpty() || !section.get().contains(q.no)) { // số câu nằm ngoài khoảng
                String range = section.map(s -> s.firstNo() + "–" + s.lastNo()).orElse("?"); // nhãn khoảng "1–30"
                issues.add(ImportIssue.error(S, q.row, skillName, q.no, // báo lỗi ngoài phạm vi → ImportIssue.error() dòng 14
                        "Số câu ngoài phạm vi: " + ctx.track().getLabel() + " phần " + q.skill.getLabel() // kèm cấp thi + kỹ năng
                                + " chỉ có câu " + range + ".")); // và khoảng hợp lệ
                continue; // bỏ qua câu này
            }

            String slot = q.skill + "#" + q.no; // khoá vị trí "kỹ năng#số câu"
            QuestionRow first = bySlot.putIfAbsent(slot, q); // lưu dòng đầu tiên chiếm vị trí
            if (first != null) { // đã có dòng khác cùng vị trí
                issues.add(ImportIssue.error(S, q.row, skillName, q.no, // báo trùng → ImportIssue.error() dòng 14
                        "Trùng (skill, no) với dòng " + first.row + ".")); // kèm số dòng trước
                continue; // bỏ qua
            }

            QuestionTypeDef defaultType = QuestionTypeCatalog.resolve(ctx.track(), q.skill, q.no).orElse(null); // dạng mặc định theo số câu → QuestionTypeCatalog.resolve() dòng 205
            QuestionTypeDef appliedType = defaultType; // dạng thực dùng để kiểm tra

            if (!blank(q.typeCode)) { // file có ghi mã dạng → ExamImportValidator.blank() dòng 698
                Optional<QuestionTypeDef> customType = QuestionTypeCatalog.byCode(q.typeCode); // tra định nghĩa dạng theo mã → QuestionTypeCatalog.byCode() dòng 180
                if (customType.isPresent() && customType.get().track() == ctx.track() && customType.get().skill() == q.skill) { // mã hợp lệ và đúng cấp + kỹ năng
                    q.resolvedType = customType.get().code(); // ghi mã dạng đã xác nhận vào dòng (dùng khi lưu)
                    appliedType = customType.get(); // dùng dạng này để kiểm tra nội dung
                } else { // trường hợp còn lại
                    issues.add(ImportIssue.error(S, q.row, skillName, q.no, // mã không hợp lệ -> lỗi → ImportIssue.error() dòng 14
                            "Mã dạng câu \"" + q.typeCode + "\" không hợp lệ cho " + ctx.track().getLabel() // kèm mã sai và cấp thi
                                    + " phần " + q.skill.getLabel() + ". Hãy tra cứu tại sheet DANG_CAU.")); // gợi ý tra sheet DANG_CAU
                    q.resolvedType = defaultType != null ? defaultType.code() : null; // tạm dùng dạng mặc định
                }
            } else { // trường hợp còn lại
                // Để trống: tự động lấy dạng mặc định theo vị trí câu
                if (defaultType != null) { // có dạng mặc định
                    q.resolvedType = defaultType.code(); // dùng luôn
                } else { // trường hợp còn lại
                    issues.add(ImportIssue.error(S, q.row, skillName, q.no, // không suy được dạng → ImportIssue.error() dòng 14
                            "Không xác định được dạng câu mặc định cho câu " + q.no + ".")); // báo lỗi
                }
            }

            if (appliedType != null) { // có dạng để kiểm tra
                validateRowContent(q, appliedType, ctx, issues); // kiểm tra phương án / đáp án / giải thích... qua validateRowContent() → ExamImportValidator.validateRowContent() dòng 152
            }
        }

        validateGroups(wb, ctx, issues); // kiểm tra nhóm câu dùng chung bài → ExamImportValidator.validateGroups() dòng 201
        validateStimulus(wb, ctx, issues); // kiểm tra đoạn nghe / đoạn văn → ExamImportValidator.validateStimulus() dòng 245
        warnDuplicateContent(wb, ctx, issues); // cảnh báo câu trùng (trong file, với hệ thống, với ngân hàng) → ExamImportValidator.warnDuplicateContent() dòng 303
        if (ctx.fullExam()) validateStructure(bySlot, ctx, issues); // đề đầy đủ thì kiểm tra đủ số câu từng dạng → ExamImportValidator.validateStructure() dòng 517
    }

    // ===== Hàm phụ: KIỂM TRA NỘI DUNG 1 CÂU =====
    // Gọi từ validateQuestions()
    private static void validateRowContent(QuestionRow q, QuestionTypeDef type, Context ctx, List<ImportIssue> issues) {
        final String S = ParsedWorkbook.SHEET_QUESTIONS; // tên sheet
        String sk = q.skill.name(); // tên kỹ năng

        List<Integer> missingOpts = new ArrayList<>(); // các phương án bị thiếu
        for (int k = 0; k < 4; k++) if (blank(q.options[k])) missingOpts.add(k + 1); // phương án trống thì ghi lại số thứ tự → ExamImportValidator.blank() dòng 698
        if (!missingOpts.isEmpty()) { // có phương án thiếu
            issues.add(ImportIssue.error(S, q.row, sk, q.no, "Thiếu phương án " + joinInts(missingOpts) + ".")); // báo lỗi thiếu phương án → ImportIssue.error() dòng 14 → ExamImportValidator.joinInts() dòng 710
        } else {
            Set<String> seen = new HashSet<>(); // tập phương án đã gặp (sau normalize)
            for (int k = 0; k < 4; k++) { // duyệt 4 phương án
                if (!seen.add(normalize(q.options[k]))) { // phương án trùng với phương án trước → ExamImportValidator.normalize() dòng 642
                    issues.add(ImportIssue.error(S, q.row, sk, q.no, "Các phương án bị trùng nhau (opt_" + (k + 1) + ").")); // báo lỗi trùng → ImportIssue.error() dòng 14
                    break; // chỉ báo 1 lần
                }
            }
        }

        if (q.answerRaw == null) { // không có đáp án
            issues.add(ImportIssue.error(S, q.row, sk, q.no, "Thiếu đáp án (answer).")); // báo lỗi → ImportIssue.error() dòng 14
        } else if (MULTI_ANSWER.matcher(q.answerRaw).matches()) { // ghi nhiều đáp án
            issues.add(ImportIssue.error(S, q.row, sk, q.no, // báo lỗi → ImportIssue.error() dòng 14
                    "File đánh dấu nhiều đáp án đúng (\"" + q.answerRaw + "\"); mỗi câu chỉ có đúng 1 đáp án.")); // mỗi câu chỉ 1 đáp án
        } else if (q.answer == null || q.answer < 1 || q.answer > 4) { // đáp án không phải 1..4
            issues.add(ImportIssue.error(S, q.row, sk, q.no, "answer phải là số 1–4 (đang là \"" + q.answerRaw + "\").")); // báo lỗi → ImportIssue.error() dòng 14
        }

        if (blank(q.explanationVi)) { // thiếu giải thích → ExamImportValidator.blank() dòng 698
            issues.add(ImportIssue.warning(S, q.row, sk, q.no, "Thiếu giải thích tiếng Việt (explanation_vi).")); // chỉ cảnh báo → ImportIssue.warning() dòng 20
        }
        if (q.causeHint != null && !CAUSE.matcher(q.causeHint).matches()) { // cause_hint sai định dạng
            issues.add(ImportIssue.error(S, q.row, sk, q.no, "cause_hint phải là c1–c10 (đang là \"" + q.causeHint + "\").")); // báo lỗi → ImportIssue.error() dòng 14
        }
        if (q.purpose != null && !q.purpose.equals("EXAM") && !q.purpose.equals("PRACTICE")) { // purpose không phải EXAM/PRACTICE
            issues.add(ImportIssue.error(S, q.row, sk, q.no, "purpose chỉ nhận EXAM hoặc PRACTICE (đang là \"" + q.purpose + "\").")); // báo lỗi → ImportIssue.error() dòng 14
        }
        if (ctx.assessment() && q.purpose != null) { // nguồn đánh giá mà vẫn ghi purpose
            issues.add(ImportIssue.warning(S, q.row, sk, q.no, // cảnh báo → ImportIssue.warning() dòng 20
                    "Nguồn dành riêng cho đánh giá: mọi câu sẽ có purpose = ASSESSMENT, cột purpose bị bỏ qua.")); // purpose sẽ bị ghi đè = ASSESSMENT
        }

        if (!blank(q.imageFile) && !ctx.mediaSizes().containsKey(key(q.imageFile))) { // có ghi file ảnh nhưng chưa tải file đó lên → ExamImportValidator.blank() dòng 698 → ExamImportValidator.key() dòng 635
            issues.add(ImportIssue.error(S, q.row, sk, q.no, "Thiếu file ảnh " + q.imageFile + ".")); // báo lỗi thiếu ảnh → ImportIssue.error() dòng 14
        }
    }

    // ===== Hàm phụ: KIỂM TRA NHÓM CÂU =====
    // Gọi từ validateQuestions()
    // Dạng 2-câu/bài: các câu trong cùng block phải đủ cặp và chung một group_id.
    private static void validateGroups(ParsedWorkbook wb, Context ctx, List<ImportIssue> issues) {
        final String S = ParsedWorkbook.SHEET_QUESTIONS; // tên sheet
        Map<String, QuestionRow> bySlot = wb.questions.stream() // map vị trí -> dòng
                .filter(q -> q.resolvedType != null) // chỉ lấy câu đã xác định dạng
                .collect(Collectors.toMap(q -> q.skill + "#" + q.no, q -> q, (a, b) -> a)); // khoá "kỹ năng#số câu"; trùng thì giữ dòng đầu
        Map<String, String> groupOwner = new HashMap<>(); // group_id -> khối đang sở hữu (phát hiện dùng 1 group cho 2 khối)

        for (QuestionTypeDef type : QuestionTypeCatalog.mcqTypes(ctx.track())) { // duyệt các dạng trắc nghiệm của cấp thi → QuestionTypeCatalog.mcqTypes() dòng 193
            for (List<Integer> block : type.blocks()) { // duyệt từng khối câu của dạng
                List<QuestionRow> present = block.stream() // các câu của khối có trong file
                        .map(n -> bySlot.get(type.skill() + "#" + n)).filter(Objects::nonNull).toList(); // tra theo vị trí, bỏ câu không có
                if (present.isEmpty()) continue; // khối không có câu nào thì bỏ qua
                String blockLabel = block.get(0) + (block.size() > 1 ? "–" + block.get(block.size() - 1) : ""); // nhãn khối, vd "19–20"

                if (block.size() > 1) { // khối từ 2 câu
                    if (present.size() < block.size()) { // thiếu câu trong khối
                        List<Integer> missing = block.stream() // các số câu bị thiếu
                                .filter(n -> !bySlot.containsKey(type.skill() + "#" + n)).toList(); // lọc câu chưa có
                        issues.add(ImportIssue.error(S, present.get(0).row, type.skill().name(), present.get(0).no, // báo lỗi ở dòng đầu khối → ImportIssue.error() dòng 14
                                "Câu " + blockLabel + " (" + type.code() + ") dùng chung một bài nhưng thiếu câu " + joinInts(missing) + ".")); // kèm danh sách câu thiếu → ExamImportValidator.joinInts() dòng 710
                    }
                    Set<String> gids = present.stream().map(q -> q.groupId).filter(Objects::nonNull).collect(Collectors.toSet()); // các group_id khác nhau trong khối
                    boolean anyBlank = present.stream().anyMatch(q -> blank(q.groupId)); // có câu chưa ghi group_id → ExamImportValidator.blank() dòng 698
                    if (anyBlank || gids.size() != 1) { // thiếu hoặc khác group_id
                        issues.add(ImportIssue.error(S, present.get(0).row, type.skill().name(), present.get(0).no, // báo lỗi → ImportIssue.error() dòng 14
                                "Câu " + blockLabel + " (" + type.code() + ") phải có cùng một group_id.")); // yêu cầu cùng group_id
                    }
                }
                for (QuestionRow q : present) { // duyệt câu trong khối
                    if (blank(q.groupId)) continue; // chưa có group_id thì bỏ qua → ExamImportValidator.blank() dòng 698
                    String gk = q.skill + "#" + q.groupId.trim(); // khoá "kỹ năng#group_id"
                    String owner = groupOwner.putIfAbsent(gk, type.code() + ":" + blockLabel); // ghi khối sở hữu group_id nếu chưa có
                    if (owner != null && !owner.equals(type.code() + ":" + blockLabel)) { // group_id đã thuộc khối khác
                        issues.add(ImportIssue.error(S, q.row, q.skill.name(), q.no, // báo lỗi dùng trùng → ImportIssue.error() dòng 14
                                "group_id \"" + q.groupId + "\" đang dùng cho câu khác (" + owner.replace(":", " câu ") + ").")); // kèm khối đang dùng
                    }
                }
            }
        }
    }

    // ===== Hàm phụ: KIỂM TRA ĐOẠN NGHE / ĐOẠN VĂN =====
    // Gọi từ validateQuestions()
    // Đoạn nghe / đoạn văn dùng chung theo block: chỉ cần một dòng trong block có dữ liệu.
    private static void validateStimulus(ParsedWorkbook wb, Context ctx, List<ImportIssue> issues) {
        final String S = ParsedWorkbook.SHEET_QUESTIONS; // tên sheet
        Map<String, QuestionRow> bySlot = wb.questions.stream() // map vị trí -> dòng
                .filter(q -> q.resolvedType != null) // chỉ câu đã có dạng
                .collect(Collectors.toMap(q -> q.skill + "#" + q.no, q -> q, (a, b) -> a)); // khoá vị trí

        for (QuestionTypeDef type : QuestionTypeCatalog.mcqTypes(ctx.track())) { // duyệt dạng trắc nghiệm → QuestionTypeCatalog.mcqTypes() dòng 193
            for (List<Integer> block : type.blocks()) { // duyệt từng khối
                List<QuestionRow> present = block.stream() // các câu có trong file
                        .map(n -> bySlot.get(type.skill() + "#" + n)).filter(Objects::nonNull).toList(); // tra theo vị trí
                if (present.isEmpty()) continue; // không có câu thì bỏ qua
                QuestionRow head = present.get(0); // câu đầu khối (dùng khi báo lỗi)
                String sk = type.skill().name(); // tên kỹ năng

                if (type.skill() == Skill.LISTENING) { // phần Nghe
                    Set<String> audios = present.stream().map(q -> q.audioFile).filter(a -> !blank(a)) // các file nghe khác nhau trong khối → ExamImportValidator.blank() dòng 698
                            .map(String::trim).collect(Collectors.toCollection(LinkedHashSet::new)); // cắt khoảng trắng, giữ thứ tự
                    if (audios.isEmpty() && ctx.mediaSizes() != null) { // chưa ghi file nghe mà có danh sách media đã tải
                        String matched = findMatchingAudio(ctx.mediaSizes().keySet(), block.get(0)); // đoán file theo số câu qua findMatchingAudio() → ExamImportValidator.findMatchingAudio() dòng 671
                        if (matched != null) { // đoán được
                            audios.add(matched); // dùng file này
                            for (QuestionRow q : present) q.audioFile = matched; // gán file cho mọi câu trong khối
                        }
                    }
                    if (audios.isEmpty()) { // vẫn không có file nghe
                        issues.add(ImportIssue.warning(S, head.row, sk, head.no, "Câu Nghe chưa có file âm thanh. Bạn có thể tải file mp3 ở mục tệp đính kèm.")); // chỉ cảnh báo (có thể tải file sau) → ImportIssue.warning() dòng 20
                    } else {
                        if (audios.size() > 1) { // nhiều file nghe khác nhau trong 1 khối
                            issues.add(ImportIssue.error(S, head.row, sk, head.no, // báo lỗi → ImportIssue.error() dòng 14
                                    "Các câu dùng chung đoạn nghe phải cùng một audio_file (" + String.join(", ", audios) + ").")); // liệt kê các file
                        }
                        for (String a : audios) { // duyệt từng file nghe
                            Long size = ctx.mediaSizes().get(key(a)); // dung lượng file đã tải → ExamImportValidator.key() dòng 635
                            if (size == null) { // chưa tải file
                                issues.add(ImportIssue.warning(S, head.row, sk, head.no, "Chưa tìm thấy file âm thanh " + a + " trong danh sách tệp đã tải.")); // cảnh báo → ImportIssue.warning() dòng 20
                            } else if (size > LARGE_AUDIO_BYTES) { // file quá 6 MB
                                issues.add(ImportIssue.warning(S, head.row, sk, head.no, // cảnh báo file lớn → ImportIssue.warning() dòng 20
                                        "File âm thanh " + a + " lớn bất thường (" + (size / 1024 / 1024) + " MB, có thể dài hơn 4 phút).")); // kèm dung lượng MB
                            }
                        }
                    }
                    if (present.stream().allMatch(q -> blank(q.scriptKo))) { // cả khối không có lời thoại → ExamImportValidator.blank() dòng 698
                        issues.add(ImportIssue.error(S, head.row, sk, head.no, "Câu Nghe bắt buộc có lời thoại (script_ko).")); // báo lỗi bắt buộc script_ko → ImportIssue.error() dòng 14
                    }
                } else if (type.passageRequired()) { // phần Đọc mà dạng bắt buộc có đoạn văn
                    boolean hasPassage = present.stream().anyMatch(q -> !blank(q.passageKo)); // có đoạn văn → ExamImportValidator.blank() dòng 698
                    boolean hasImage = present.stream().anyMatch(q -> !blank(q.imageFile)); // có ảnh → ExamImportValidator.blank() dòng 698
                    if (!hasPassage && !hasImage) { // không có cả hai
                        issues.add(ImportIssue.error(S, head.row, sk, head.no, // báo lỗi → ImportIssue.error() dòng 14
                                "Câu Đọc dạng " + type.code() + " bắt buộc có đoạn văn (passage_ko) hoặc ảnh (image_file).")); // yêu cầu passage_ko hoặc image_file
                    }
                }
            }
        }
    }

    // ===== Hàm phụ: CẢNH BÁO CÂU TRÙNG =====
    // Gọi từ validateQuestions(); chỉ cảnh báo, không chặn
    private static void warnDuplicateContent(ParsedWorkbook wb, Context ctx, List<ImportIssue> issues) {
        // 1. Kiểm tra trùng lặp giữa các câu trong file Excel (MCQ: trùng đoạn văn/lời thoại và 4 phương án, hoặc trùng đề bài và 4 phương án)
        for (int i = 0; i < wb.questions.size(); i++) { // so từng cặp câu trong file
            QuestionRow q1 = wb.questions.get(i); // câu thứ nhất
            if (q1.skill == null || q1.no == null) continue; // thiếu kỹ năng / số câu thì bỏ
            for (int j = i + 1; j < wb.questions.size(); j++) { // duyệt câu sau
                QuestionRow q2 = wb.questions.get(j); // câu thứ hai
                if (q2.skill == null || q2.no == null || q1.skill != q2.skill) continue; // chỉ so câu cùng kỹ năng

                String sname = q2.skill == Skill.LISTENING ? "NGHE" : "DOC"; // tên sheet theo kỹ năng
                String p1 = normalize(q1.passageKo != null ? q1.passageKo : q1.scriptKo); // ngữ liệu câu 1 (đoạn văn, không có thì lời thoại) → ExamImportValidator.normalize() dòng 642
                String p2 = normalize(q2.passageKo != null ? q2.passageKo : q2.scriptKo); // ngữ liệu câu 2 → ExamImportValidator.normalize() dòng 642
                boolean hasPassage = !p1.isEmpty(); // câu 1 có ngữ liệu
                boolean samePassage = hasPassage && p1.equals(p2); // trùng ngữ liệu

                boolean optBlank1 = isAllOptionsBlank(q1.options); // câu 1 trống phương án → ExamImportValidator.isAllOptionsBlank() dòng 497
                boolean optBlank2 = isAllOptionsBlank(q2.options); // câu 2 trống phương án → ExamImportValidator.isAllOptionsBlank() dòng 497
                boolean sameOptions = !optBlank1 && !optBlank2 && areOptionsEqual(q1.options, q2.options); // trùng cả 4 phương án → ExamImportValidator.areOptionsEqual() dòng 506

                boolean sameAnswer = q1.answer != null && q1.answer.equals(q2.answer); // cùng đáp án
                String pr1 = normalize(q1.promptKo); // đề bài câu 1 → ExamImportValidator.normalize() dòng 642
                String pr2 = normalize(q2.promptKo); // đề bài câu 2 → ExamImportValidator.normalize() dòng 642
                boolean hasPrompt = !pr1.isEmpty(); // câu 1 có đề bài
                boolean samePrompt = hasPrompt && pr1.equals(pr2); // trùng đề bài

                if (samePassage && sameOptions) { // trùng ngữ liệu + phương án
                    String reason = "Trùng đoạn văn/ngữ liệu và 4 phương án" + (sameAnswer ? " (cùng đáp án đúng " + q1.answer + ")" : ""); // lý do (kèm đáp án nếu trùng)
                    issues.add(ImportIssue.warning(sname, q2.row, q2.skill.name(), q2.no, // cảnh báo ở câu sau → ImportIssue.warning() dòng 20
                            "Trùng câu với Câu " + q1.no + " (dòng " + q1.row + "): " + reason + ".")); // kèm số câu, số dòng câu trước
                } else if (!hasPassage && samePrompt && sameOptions) { // không có ngữ liệu nhưng trùng đề + phương án
                    String reason = "Trùng câu hỏi/đề bài và 4 phương án" + (sameAnswer ? " (cùng đáp án đúng " + q1.answer + ")" : ""); // lý do
                    issues.add(ImportIssue.warning(sname, q2.row, q2.skill.name(), q2.no, // cảnh báo → ImportIssue.warning() dòng 20
                            "Trùng câu với Câu " + q1.no + " (dòng " + q1.row + "): " + reason + ".")); // kèm vị trí câu trước
                }
            }
        }

        // 2. Kiểm tra trùng lặp câu Viết trong file Excel
        for (int i = 0; i < wb.writings.size(); i++) { // so từng cặp câu Viết
            WritingRow w1 = wb.writings.get(i); // câu thứ nhất
            if (w1.no == null) continue; // thiếu số câu thì bỏ
            for (int j = i + 1; j < wb.writings.size(); j++) { // duyệt câu sau
                WritingRow w2 = wb.writings.get(j); // câu thứ hai
                if (w2.no == null) continue; // thiếu số câu thì bỏ
                String pr1 = normalize(w1.promptKo); // đề câu 1 → ExamImportValidator.normalize() dòng 642
                String pr2 = normalize(w2.promptKo); // đề câu 2 → ExamImportValidator.normalize() dòng 642
                String pass1 = normalize(w1.passageKo); // đoạn văn câu 1 → ExamImportValidator.normalize() dòng 642
                String pass2 = normalize(w2.passageKo); // đoạn văn câu 2 → ExamImportValidator.normalize() dòng 642
                if (!pr1.isEmpty() && pr1.equals(pr2) && pass1.equals(pass2)) { // trùng đề và đoạn văn
                    issues.add(ImportIssue.warning(ParsedWorkbook.SHEET_WRITING, w2.row, "WRITING", w2.no, // cảnh báo → ImportIssue.warning() dòng 20
                            "Trùng câu với Câu " + w1.no + " (dòng " + w1.row + "): Trùng đề bài và đoạn văn.")); // kèm vị trí câu trước
                }
            }
        }

        // 3. Kiểm tra đối chiếu với dữ liệu hiện có trên hệ thống của nguồn đề này
        if (ctx.existingSystemWb() != null) { // có dữ liệu cũ của nguồn đề
            checkDuplicateWithExistingSystem(wb, ctx.existingSystemWb(), issues); // so với dữ liệu cũ qua checkDuplicateWithExistingSystem() → ExamImportValidator.checkDuplicateWithExistingSystem() dòng 385
        }

        // 4. Kiểm tra trùng nội dung với câu đã có trong ngân hàng
        Map<QuestionRow, String> rowHash = new HashMap<>(); // câu -> hash nội dung
        for (QuestionRow q : wb.questions) { // duyệt câu
            if (q.resolvedType == null || (blank(q.promptKo) && blank(q.passageKo))) continue; // bỏ câu chưa có dạng hoặc không có nội dung → ExamImportValidator.blank() dòng 698
            rowHash.put(q, contentHash(q)); // băm nội dung qua contentHash() → ExamImportValidator.contentHash() dòng 649
        }
        if (!rowHash.isEmpty() && ctx.existingHashLookup() != null) { // có hash và có hàm tra DB
            Map<String, String> existing = ctx.existingHashLookup().apply(new HashSet<>(rowHash.values())); // gọi hàm tra (do ExamImportService truyền vào, đọc bảng câu hỏi)
            for (Map.Entry<QuestionRow, String> e : rowHash.entrySet()) { // duyệt từng câu đã băm
                String code = existing.get(e.getValue()); // mã câu trong ngân hàng có cùng hash
                if (code != null) { // có câu trùng
                    QuestionRow q = e.getKey(); // dòng trong file
                    String sname = q.skill == Skill.LISTENING ? "NGHE" : (q.skill == Skill.READING ? "DOC" : ParsedWorkbook.SHEET_QUESTIONS); // tên sheet theo kỹ năng
                    issues.add(ImportIssue.warning(sname, q.row, q.skill.name(), q.no, // cảnh báo → ImportIssue.warning() dòng 20
                            "Câu trùng nội dung với câu " + code + " đã có trong ngân hàng.")); // kèm mã câu trong ngân hàng
                }
            }
        }
    }

    // ===== Hàm phụ: SO VỚI DỮ LIỆU ĐÃ CÓ CỦA NGUỒN ĐỀ =====
    // Gọi từ warnDuplicateContent() khi Context có existingSystemWb
    private static void checkDuplicateWithExistingSystem(ParsedWorkbook wb, ParsedWorkbook existingWb, List<ImportIssue> issues) {
        if (existingWb == null) return; // không có dữ liệu cũ

        // 1. Kiểm tra trắc nghiệm (MCQ)
        if (wb.questions != null && existingWb.questions != null && !existingWb.questions.isEmpty()) { // cả hai bên có câu trắc nghiệm
            Map<String, QuestionRow> existingBySlot = new HashMap<>(); // map vị trí -> câu cũ
            for (QuestionRow eq : existingWb.questions) { // duyệt câu cũ
                if (eq.skill != null && eq.no != null) { // có kỹ năng và số câu
                    existingBySlot.put(eq.skill.name() + "#" + eq.no, eq); // lưu theo vị trí
                }
            }

            for (QuestionRow q : wb.questions) { // duyệt câu trong file mới
                if (q.skill == null || q.no == null) continue; // thiếu thông tin thì bỏ
                String sname = q.skill == Skill.LISTENING ? "NGHE" : (q.skill == Skill.READING ? "DOC" : ParsedWorkbook.SHEET_QUESTIONS); // tên sheet theo kỹ năng
                String slotKey = q.skill.name() + "#" + q.no; // khoá vị trí

                QuestionRow sameSlot = existingBySlot.get(slotKey); // câu cũ cùng vị trí
                if (sameSlot != null) { // có câu cũ cùng vị trí
                    boolean existHasContent = !blank(sameSlot.promptKo) || !blank(sameSlot.passageKo) // câu cũ có nội dung → ExamImportValidator.blank() dòng 698
                            || !blank(sameSlot.scriptKo) || !isAllOptionsBlank(sameSlot.options); // (đề, đoạn văn, lời thoại hoặc phương án) → ExamImportValidator.blank() dòng 698 → ExamImportValidator.isAllOptionsBlank() dòng 497
                    boolean incomingHasContent = !blank(q.promptKo) || !blank(q.passageKo) // câu mới có nội dung → ExamImportValidator.blank() dòng 698
                            || !blank(q.scriptKo) || !isAllOptionsBlank(q.options); // (đề, đoạn văn, lời thoại hoặc phương án) → ExamImportValidator.blank() dòng 698 → ExamImportValidator.isAllOptionsBlank() dòng 497

                    if (existHasContent && incomingHasContent) { // cả hai có nội dung
                        String h1 = contentHash(q); // hash câu mới → ExamImportValidator.contentHash() dòng 649
                        String h2 = contentHash(sameSlot); // hash câu cũ → ExamImportValidator.contentHash() dòng 649
                        boolean sameContent = h1.equals(h2); // trùng nội dung
                        boolean sameAnswer = Objects.equals(q.answer, sameSlot.answer); // trùng đáp án

                        if (sameContent && sameAnswer) { // trùng hoàn toàn
                            String ansStr = q.answer != null ? ("đáp án " + q.answer) : ""; // nhãn đáp án
                            issues.add(ImportIssue.warning(sname, q.row, q.skill.name(), q.no, // cảnh báo sẽ ghi đè → ImportIssue.warning() dòng 20
                                    "Trùng câu với Câu " + q.no + " đã có trên hệ thống (nội dung và " + ansStr + " trùng khớp hoàn toàn, nếu nhập sẽ ghi đè dữ liệu cũ).")); // nội dung + đáp án trùng
                        } else if (sameContent) { // chỉ trùng nội dung
                            issues.add(ImportIssue.warning(sname, q.row, q.skill.name(), q.no, // cảnh báo khác đáp án → ImportIssue.warning() dòng 20
                                    "Trùng câu với Câu " + q.no + " đã có trên hệ thống (nội dung trùng khớp nhưng khác đáp án: file là " + q.answer + ", hệ thống là " + sameSlot.answer + ", nếu nhập sẽ ghi đè dữ liệu cũ).")); // hiện 2 đáp án
                        } else { // khác nội dung
                            issues.add(ImportIssue.warning(sname, q.row, q.skill.name(), q.no, // cảnh báo trùng số câu → ImportIssue.warning() dòng 20
                                    "Trùng số câu: Câu " + q.no + " đã có nội dung trên hệ thống (nội dung khác, nếu xác nhận nhập sẽ ghi đè lên câu hiện có).")); // xác nhận nhập sẽ ghi đè
                        }
                    }
                } else { // không có câu cũ cùng vị trí
                    boolean incomingHasContent = !blank(q.promptKo) || !blank(q.passageKo) // câu mới có nội dung → ExamImportValidator.blank() dòng 698
                            || !blank(q.scriptKo) || !isAllOptionsBlank(q.options); // (đề, đoạn văn, lời thoại hoặc phương án) → ExamImportValidator.blank() dòng 698 → ExamImportValidator.isAllOptionsBlank() dòng 497
                    if (incomingHasContent) { // có nội dung
                        String h1 = contentHash(q); // hash câu mới → ExamImportValidator.contentHash() dòng 649
                        for (QuestionRow eq : existingWb.questions) { // so với mọi câu cũ
                            if (eq.skill != q.skill || eq.no == null) continue; // khác kỹ năng thì bỏ
                            boolean eqHasContent = !blank(eq.promptKo) || !blank(eq.passageKo) // câu cũ có nội dung → ExamImportValidator.blank() dòng 698
                                    || !blank(eq.scriptKo) || !isAllOptionsBlank(eq.options); // (đề, đoạn văn, lời thoại hoặc phương án) → ExamImportValidator.blank() dòng 698 → ExamImportValidator.isAllOptionsBlank() dòng 497
                            if (eqHasContent && h1.equals(contentHash(eq))) { // trùng hash → ExamImportValidator.contentHash() dòng 649
                                issues.add(ImportIssue.warning(sname, q.row, q.skill.name(), q.no, // cảnh báo trùng nội dung ở vị trí khác → ImportIssue.warning() dòng 20
                                        "Trùng nội dung với Câu " + eq.no + " đã có trên hệ thống (trùng ngữ liệu và các phương án).")); // kèm số câu cũ
                                break; // chỉ báo 1 lần
                            }
                        }
                    }
                }
            }
        }

        // 2. Kiểm tra câu tự luận Viết
        if (wb.writings != null && existingWb.writings != null && !existingWb.writings.isEmpty()) { // cả hai bên có câu Viết
            Map<Integer, WritingRow> existingWByNo = new HashMap<>(); // map số câu -> câu Viết cũ
            for (WritingRow ew : existingWb.writings) { // duyệt câu cũ
                if (ew.no != null) existingWByNo.put(ew.no, ew); // lưu theo số câu
            }

            for (WritingRow w : wb.writings) { // duyệt câu Viết mới
                if (w.no == null) continue; // thiếu số câu thì bỏ
                WritingRow sameNo = existingWByNo.get(w.no); // câu cũ cùng số
                if (sameNo != null) { // có câu cũ cùng số
                    boolean existWHasContent = !blank(sameNo.promptKo) || !blank(sameNo.passageKo) || !blank(sameNo.modelAnswer); // câu cũ có nội dung → ExamImportValidator.blank() dòng 698
                    boolean incomingWHasContent = !blank(w.promptKo) || !blank(w.passageKo) || !blank(w.modelAnswer); // câu mới có nội dung → ExamImportValidator.blank() dòng 698

                    if (existWHasContent && incomingWHasContent) { // cả hai có nội dung
                        String pr1 = normalize(w.promptKo); // đề mới → ExamImportValidator.normalize() dòng 642
                        String pr2 = normalize(sameNo.promptKo); // đề cũ → ExamImportValidator.normalize() dòng 642
                        String pass1 = normalize(w.passageKo); // đoạn văn mới → ExamImportValidator.normalize() dòng 642
                        String pass2 = normalize(sameNo.passageKo); // đoạn văn cũ → ExamImportValidator.normalize() dòng 642
                        if (pr1.equals(pr2) && pass1.equals(pass2)) { // trùng đề + đoạn văn
                            issues.add(ImportIssue.warning(ParsedWorkbook.SHEET_WRITING, w.row, "WRITING", w.no, // cảnh báo sẽ ghi đè → ImportIssue.warning() dòng 20
                                    "Trùng câu với Câu " + w.no + " đã có trên hệ thống (đề bài và đoạn văn trùng khớp, nếu nhập sẽ ghi đè dữ liệu cũ).")); // nội dung trùng khớp
                        } else {
                            issues.add(ImportIssue.warning(ParsedWorkbook.SHEET_WRITING, w.row, "WRITING", w.no, // khác nội dung → ImportIssue.warning() dòng 20
                                    "Trùng số câu: Câu " + w.no + " đã có nội dung trên hệ thống (nội dung khác, nếu xác nhận nhập sẽ ghi đè lên câu hiện có).")); // cảnh báo trùng số câu
                        }
                    }
                } else { // trường hợp còn lại
                    boolean incomingWHasContent = !blank(w.promptKo) || !blank(w.passageKo) || !blank(w.modelAnswer); // không có câu cũ cùng số → ExamImportValidator.blank() dòng 698
                    if (incomingWHasContent) { // câu mới có nội dung
                        String pr1 = normalize(w.promptKo); // đề mới → ExamImportValidator.normalize() dòng 642
                        String pass1 = normalize(w.passageKo); // đoạn văn mới → ExamImportValidator.normalize() dòng 642
                        for (WritingRow ew : existingWb.writings) { // so mọi câu cũ
                            if (ew.no == null) continue; // thiếu số câu thì bỏ
                            boolean ewHasContent = !blank(ew.promptKo) || !blank(ew.passageKo) || !blank(ew.modelAnswer); // câu cũ có nội dung → ExamImportValidator.blank() dòng 698
                            String pr2 = normalize(ew.promptKo); // đề cũ → ExamImportValidator.normalize() dòng 642
                            String pass2 = normalize(ew.passageKo); // đoạn văn cũ → ExamImportValidator.normalize() dòng 642
                            if (ewHasContent && !pr1.isEmpty() && pr1.equals(pr2) && pass1.equals(pass2)) { // trùng đề + đoạn văn
                                issues.add(ImportIssue.warning(ParsedWorkbook.SHEET_WRITING, w.row, "WRITING", w.no, // cảnh báo → ImportIssue.warning() dòng 20
                                        "Trùng nội dung với Câu " + ew.no + " đã có trên hệ thống (trùng đề bài và đoạn văn).")); // kèm số câu cũ
                                break; // chỉ báo 1 lần
                            }
                        }
                    }
                }
            }
        }
    }

    // Hàm phụ: 4 phương án đều trống. Gọi từ warnDuplicateContent(), checkDuplicateWithExistingSystem()
    private static boolean isAllOptionsBlank(String[] opts) {
        if (opts == null) return true; // không có mảng
        for (String o : opts) { // duyệt phương án
            if (!blank(o)) return false; // có 1 phương án có chữ → ExamImportValidator.blank() dòng 698
        }
        return true; // tất cả trống
    }

    // Hàm phụ: 4 phương án giống nhau (sau normalize). Gọi từ warnDuplicateContent()
    private static boolean areOptionsEqual(String[] o1, String[] o2) {
        if (o1 == null || o2 == null || o1.length != 4 || o2.length != 4) return false; // thiếu hoặc không đủ 4 phương án
        for (int k = 0; k < 4; k++) { // so từng phương án
            if (!normalize(o1[k]).equals(normalize(o2[k]))) return false; // khác nhau → ExamImportValidator.normalize() dòng 642
        }
        return true; // giống cả 4
    }

    // ===== Hàm phụ: KIỂM TRA CẤU TRÚC ĐỀ ĐẦY ĐỦ =====
    // Gọi từ validateQuestions() khi ctx.fullExam() = true
    // Nguồn khai là đề đầy đủ: mọi dạng phải đủ số câu theo cấu trúc TOPIK.
    private static void validateStructure(Map<String, QuestionRow> bySlot, Context ctx, List<ImportIssue> issues) {
        for (QuestionTypeDef type : QuestionTypeCatalog.mcqTypes(ctx.track())) { // duyệt dạng trắc nghiệm của cấp thi → QuestionTypeCatalog.mcqTypes() dòng 193
            List<Integer> missing = type.numbers().stream() // các số câu của dạng chưa có trong file → QuestionTypeDef.numbers() dòng 52
                    .filter(n -> !bySlot.containsKey(type.skill() + "#" + n)).toList(); // lọc theo vị trí
            if (!missing.isEmpty()) { // có câu thiếu
                issues.add(ImportIssue.error(ParsedWorkbook.SHEET_QUESTIONS, null, type.skill().name(), missing.get(0), // báo lỗi → ImportIssue.error() dòng 14
                        "Không đủ số câu dạng " + type.code() + " (" + type.name() + ", cần " + type.requiredCount() // kèm dạng, tên dạng, số câu cần → QuestionTypeDef.requiredCount() dòng 27
                                + " câu " + type.rangeLabel() + "): thiếu câu " + joinInts(missing) + ".")); // khoảng câu và câu thiếu → QuestionTypeDef.rangeLabel() dòng 64 → ExamImportValidator.joinInts() dòng 710
            }
        }
    }

    // ------------------------------------------------------------------ WRITING

    // ===== KIỂM TRA CÂU VIẾT =====
    // Gọi từ validate()
    private static void validateWriting(ParsedWorkbook wb, Context ctx, List<ImportIssue> issues) {
        final String S = ParsedWorkbook.SHEET_WRITING; // tên sheet WRITING
        if (ctx.track() == Track.TOPIK_I) { // TOPIK I không có phần Viết
            if (!wb.writings.isEmpty()) { // mà file vẫn có câu Viết
                issues.add(ImportIssue.warning(S, null, "WRITING", null, // cảnh báo sẽ bỏ qua → ImportIssue.warning() dòng 20
                        "TOPIK I không có phần Viết; sheet WRITING sẽ bị bỏ qua."));
            }
            return; // dừng
        }
        if (ctx.fullExam() && !wb.hasWritingSheet) { // đề TOPIK II đầy đủ mà thiếu sheet Viết
            issues.add(ImportIssue.error(S, null, "WRITING", null, "Đề TOPIK II đầy đủ cần sheet WRITING với câu 51–54.")); // báo lỗi → ImportIssue.error() dòng 14
            return; // dừng
        }
        Map<Integer, WritingRow> byNo = new HashMap<>(); // map số câu -> dòng
        for (WritingRow w : wb.writings) { // duyệt câu Viết
            if (w.no == null || w.no < 51 || w.no > 54) { // số câu ngoài 51..54
                issues.add(ImportIssue.error(S, w.row, "WRITING", w.no, "Cột no của sheet WRITING chỉ nhận 51, 52, 53, 54 (đang là \"" + nz(w.noRaw) + "\").")); // báo lỗi → ImportIssue.error() dòng 14 → ExamImportValidator.nz() dòng 704
                continue; // bỏ qua
            }
            WritingRow prev = byNo.putIfAbsent(w.no, w); // lưu dòng đầu tiên của số câu
            if (prev != null) { // trùng số câu
                issues.add(ImportIssue.error(S, w.row, "WRITING", w.no, "Trùng câu " + w.no + " với dòng " + prev.row + ".")); // báo lỗi → ImportIssue.error() dòng 14
                continue; // bỏ qua
            }
            if ((w.no == 51 || w.no == 52) && blank(w.modelAnswer) && (!blank(w.keys1) || !blank(w.keys2))) { // câu 51–52 thiếu bài mẫu nhưng có đáp án → ExamImportValidator.blank() dòng 698
                String k1 = w.keys1 != null ? w.keys1.split("\\|")[0].trim() : ""; // đáp án đầu của ㉠
                String k2 = w.keys2 != null ? w.keys2.split("\\|")[0].trim() : ""; // đáp án đầu của ㉡
                w.modelAnswer = "㉠ " + k1 + " ㉡ " + k2; // tự ghép bài mẫu
            }
            if (w.no <= 52 && blank(w.modelAnswer)) issues.add(ImportIssue.error(S, w.row, "WRITING", w.no, "Thiếu bài mẫu / đáp án chuẩn (model_answer).")); // câu 51–52 vẫn thiếu bài mẫu -> lỗi → ExamImportValidator.blank() dòng 698 → ImportIssue.error() dòng 14
            if (w.no == 51 || w.no == 52) { // câu 51–52
                if (blank(w.keys1) || blank(w.keys2)) { // thiếu đáp án ㉠ hoặc ㉡ → ExamImportValidator.blank() dòng 698
                    issues.add(ImportIssue.error(S, w.row, "WRITING", w.no, "Câu " + w.no + " cần đáp án chấp nhận cho cả ㉠ (keys_1) và ㉡ (keys_2).")); // báo lỗi → ImportIssue.error() dòng 14
                }
                String combined = (w.promptKo == null ? "" : w.promptKo) + " " + (w.passageKo == null ? "" : w.passageKo); // ghép đề + đoạn văn
                if (!combined.contains("㉠") || !combined.contains("㉡")) { // không có chỗ trống ㉠/㉡
                    issues.add(ImportIssue.warning(S, w.row, "WRITING", w.no, "Đề câu " + w.no + " nên có hai chỗ trống ( ㉠ ) và ( ㉡ ).")); // cảnh báo → ImportIssue.warning() dòng 20
                }
            }
            if (w.no >= 53) validateChart(w, ctx, issues); // câu 53–54: kiểm tra biểu đồ qua validateChart() → ExamImportValidator.validateChart() dòng 588
            if (blank(w.rubricNote)) { // thiếu ghi chú chấm → ExamImportValidator.blank() dòng 698
                issues.add(ImportIssue.warning(S, w.row, "WRITING", w.no, "Chưa có ghi chú tiêu chí chấm (rubric_note).")); // cảnh báo → ImportIssue.warning() dòng 20
            }
        }
        if (ctx.fullExam() || !wb.writings.isEmpty()) { // đề đầy đủ hoặc có câu Viết
            for (int n = 51; n <= 54; n++) { // duyệt câu 51..54
                if (!byNo.containsKey(n) && (ctx.fullExam())) { // thiếu câu và là đề đầy đủ
                    issues.add(ImportIssue.error(S, null, "WRITING", n, "Sheet WRITING thiếu câu " + n + ".")); // báo lỗi thiếu câu → ImportIssue.error() dòng 14
                }
            }
        }
    }

    // ===== Hàm phụ: KIỂM TRA chart_json =====
    // Gọi từ validateWriting() cho câu 53–54
    private static void validateChart(WritingRow w, Context ctx, List<ImportIssue> issues) {
        final String S = ParsedWorkbook.SHEET_WRITING; // tên sheet
        if (blank(w.chartJson)) { // không có biểu đồ → ExamImportValidator.blank() dòng 698
            return; // bỏ qua
        }
        String v = w.chartJson.trim(); // giá trị đã trim
        if (v.startsWith("[")) { // dạng JSON mảng
            try { // thử đọc JSON
                JsonNode node = JSON.readTree(v); // đọc qua Jackson
                boolean ok = node.isArray() && node.size() > 0; // phải là mảng không rỗng
                for (JsonNode item : node) { // duyệt từng phần tử
                    ok &= item.isArray() && item.size() == 2 && item.get(0).isTextual() && item.get(1).isNumber(); // mỗi phần tử là ["nhãn", số]
                }
                if (!ok) throw new IllegalArgumentException(); // sai định dạng -> nhảy xuống catch
            } catch (Exception e) { // lỗi đọc JSON
                issues.add(ImportIssue.error(S, w.row, "WRITING", w.no, // báo lỗi → ImportIssue.error() dòng 14
                        "chart_json không đúng định dạng [[\"nhãn\", số], …].")); // hướng dẫn định dạng đúng
            }
        } else if (!ctx.mediaSizes().containsKey(key(v))) { // không phải JSON -> là tên file ảnh; chưa tải thì lỗi → ExamImportValidator.key() dòng 635
            issues.add(ImportIssue.error(S, w.row, "WRITING", w.no, "Thiếu file ảnh biểu đồ " + v + ".")); // báo lỗi thiếu ảnh biểu đồ → ImportIssue.error() dòng 14
        }
    }

    // ===== Hàm phụ: CẢNH BÁO MEDIA KHÔNG DÙNG =====
    // Gọi từ validate()
    private static void warnUnusedMedia(ParsedWorkbook wb, Context ctx, List<ImportIssue> issues) {
        Set<String> used = new HashSet<>(); // tập tên file được dùng
        for (QuestionRow q : wb.questions) { // duyệt câu trắc nghiệm
            if (!blank(q.audioFile)) used.add(key(q.audioFile)); // file nghe → ExamImportValidator.blank() dòng 698 → ExamImportValidator.key() dòng 635
            if (!blank(q.imageFile)) used.add(key(q.imageFile)); // file ảnh → ExamImportValidator.blank() dòng 698 → ExamImportValidator.key() dòng 635
        }
        for (WritingRow w : wb.writings) { // duyệt câu Viết
            if (!blank(w.chartJson) && !w.chartJson.trim().startsWith("[")) used.add(key(w.chartJson)); // chart_json là tên file ảnh → ExamImportValidator.blank() dòng 698 → ExamImportValidator.key() dòng 635
        }
        List<String> unused = ctx.mediaSizes().keySet().stream().filter(k -> !used.contains(k)).sorted().toList(); // các file đã tải nhưng không có trong tập dùng
        if (!unused.isEmpty()) { // có file thừa
            issues.add(ImportIssue.warning("MEDIA", null, null, null, // cảnh báo ở nhóm MEDIA → ImportIssue.warning() dòng 20
                    unused.size() + " file đã tải nhưng không được dùng trong Excel: " // số file thừa
                            + String.join(", ", unused.stream().limit(8).toList()) + (unused.size() > 8 ? "…" : ""))); // liệt kê tối đa 8 file
        }
    }

    // ------------------------------------------------------------------ helpers

    // ===== CHUẨN HOÁ TÊN FILE =====
    // Gọi khắp class và từ ExamImportService (so khớp tên media)
    // [Luồng] Gọi từ: ExamImportValidator.validateRowContent() dòng 193, ExamImportValidator.validateStimulus() dòng 277, ExamImportValidator.validateChart() dòng 606, ExamImportValidator.warnUnusedMedia() dòng 616, 617, 620, ExamImportValidator.findMatchingAudio() dòng 684, ExamImportService.mediaSizes() dòng 2405 … (+1 nơi khác)
    public static String key(String filename) {
        return filename == null ? null : filename.trim().toLowerCase(Locale.ROOT); // trim + chữ thường
    }

    // ===== CHUẨN HOÁ CHUỖI ĐỂ SO TRÙNG =====
    // Dùng ở các hàm so trùng và contentHash()
    // [Luồng] Gọi từ: ExamImportValidator.validateRowContent() dòng 163, ExamImportValidator.warnDuplicateContent() dòng 313, 314, 323 …, ExamImportValidator.checkDuplicateWithExistingSystem() dòng 462, 463, 464 …, ExamImportValidator.areOptionsEqual() dòng 509, ExamImportValidator.contentHash() dòng 656, 657, 659, QuestionBankService.update() dòng 263
    public static String normalize(String s) {
        if (s == null) return ""; // null -> rỗng
        return s.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}…“”‘’·]+", ""); // chữ thường, bỏ khoảng trắng và dấu câu
    }

    // ===== HASH NỘI DUNG 1 CÂU =====
    // Gọi từ warnDuplicateContent(), checkDuplicateWithExistingSystem(), ExamImportService
    public static String contentHash(QuestionRow q) {
        return contentHash(q.promptKo, q.passageKo, q.scriptKo, q.options); // gọi bản contentHash(4 tham số) bên dưới → ExamImportValidator.contentHash() dòng 655
    }

    // ===== HASH NỘI DUNG (đề, đoạn văn, lời thoại, phương án) =====
    // Gọi từ hàm trên, QuestionBankService, PlacementBankSeeder, SamplePaperSeeder: hash lưu vào cột contentHash để phát hiện câu trùng
    public static String contentHash(String prompt, String passage, String script, String[] options) {
        StringBuilder sb = new StringBuilder(normalize(prompt)).append('|').append(normalize(passage)) // ghép đề | đoạn văn → ExamImportValidator.normalize() dòng 642
                .append('|').append(normalize(script)); // | lời thoại → ExamImportValidator.normalize() dòng 642
        if (options != null) { // có phương án
            for (String o : options) sb.append('|').append(normalize(o)); // ghép từng phương án → ExamImportValidator.normalize() dòng 642
        }
        try { // thử băm
            byte[] d = MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8)); // SHA-256 của chuỗi UTF-8
            return HexFormat.of().formatHex(d); // đổi sang chuỗi hex
        } catch (Exception e) { // JVM không có SHA-256 (không xảy ra)
            throw new IllegalStateException(e); // ném lỗi hệ thống
        }
    }

    // ===== Hàm phụ: ĐOÁN FILE NGHE THEO SỐ CÂU =====
    // Gọi từ validateStimulus() khi dòng Nghe chưa ghi audio_file
    private static String findMatchingAudio(Set<String> mediaKeys, int no) {
        if (mediaKeys == null || mediaKeys.isEmpty()) return null; // chưa tải file nào
        List<String> candidates = List.of( // các tên file hay gặp
                "listening_" + no + ".mp3", // listening_5.mp3
                "listening_" + String.format("%02d", no) + ".mp3", // listening_05.mp3
                "l" + no + ".mp3", // l5.mp3
                "l" + String.format("%02d", no) + ".mp3", // l05.mp3
                no + ".mp3", // 5.mp3
                String.format("%02d", no) + ".mp3", // 05.mp3
                "cau_" + no + ".mp3", // cau_5.mp3
                "q" + no + ".mp3" // q5.mp3
        );
        for (String cand : candidates) { // thử từng tên
            String k = key(cand); // chuẩn hoá tên → ExamImportValidator.key() dòng 635
            if (mediaKeys.contains(k)) return cand; // có trong danh sách đã tải
        }
        for (String k : mediaKeys) { // không khớp tên mẫu: quét mọi file
            if (k.endsWith(".mp3") || !k.contains(".")) { // file mp3 hoặc không có đuôi
                List<Integer> extracted = ExamImportService.extractQuestionNumbers(k); // tách các số câu trong tên file qua ExamImportService.extractQuestionNumbers() dòng 1436
                if (extracted.contains(no)) return k; // chứa số câu cần tìm
            }
        }
        return null; // không tìm thấy
    }

    // Hàm phụ: chuỗi null hoặc toàn khoảng trắng
    // [Luồng] Gọi từ: ExamImportValidator.validateQuestions() dòng 118, ExamImportValidator.validateRowContent() dòng 157, 179, 193, ExamImportValidator.validateGroups() dòng 223, 230, ExamImportValidator.validateStimulus() dòng 260, 286, 290 …, ExamImportValidator.warnDuplicateContent() dòng 366, ExamImportValidator.checkDuplicateWithExistingSystem() dòng 404, 405, 406 … … (+4 nơi khác)
    private static boolean blank(String s) {
        return s == null || s.isBlank(); // kiểm tra trống
    }

    // Hàm phụ: null -> "" (để in vào thông báo lỗi)
    // [Luồng] Gọi từ: ExamImportValidator.validateQuestions() dòng 86, 90, ExamImportValidator.validateWriting() dòng 549
    private static String nz(String s) {
        return s == null ? "" : s; // đổi null thành rỗng
    }

    // Hàm phụ: nối danh sách số thành "1, 2, 3"
    // [Luồng] Gọi từ: ExamImportValidator.validateRowContent() dòng 159, ExamImportValidator.validateGroups() dòng 220, ExamImportValidator.validateStructure() dòng 524
    private static String joinInts(List<Integer> nums) {
        return nums.stream().map(String::valueOf).collect(Collectors.joining(", ")); // nối bằng dấu phẩy
    }
}
