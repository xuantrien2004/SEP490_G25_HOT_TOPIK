package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.*; // Enum Track, Skill, DisplayMode, AnswerType, ResourceScope, GradingMode

import java.util.*; // List, Map...

// Lớp QuestionTemplateCatalog: thư viện khuôn khởi tạo. Mã TPL là mã nội bộ.
// Nhiều dạng câu chuẩn (I-N6, II-N6…) có thể trỏ cùng một khuôn khi cách hiển thị giống nhau.
// Khoảng số câu nằm ở QuestionTypeCatalog, không phải ràng buộc của khuôn.
// Dùng bởi QuestionTemplateSeeder (ghi DB), QuestionTypeSeeder và ProgramVersionSeeder (tra mã khuôn).
public final class  QuestionTemplateCatalog { // Lớp tiện ích tĩnh

    public record Seed(String code, Track track, Skill skill, String name, String description, // Record Seed: cấu hình 1 khuôn (mã, track, kỹ năng, tên, mô tả, vùng vị trí, thẻ, cách hiển thị, kiểu đáp án, phạm vi tài nguyên, số lựa chọn, số câu con, cách chấm, độ dài, tiêu chí)
                       int zoneMin, int zoneMax, String tags,
                       DisplayMode displayMode, AnswerType answerType, // displayMode = hiển thị Mode; answerType = loại đáp án
                       ResourceScope audioScope, boolean audioRequired, // audioScope = âm thanh Scope; audioRequired = âm thanh Required
                       ResourceScope imageScope, boolean imageRequired, // imageScope = ảnh Scope; imageRequired = ảnh Required
                       ResourceScope passageScope, boolean passageRequired, // passageScope = passage Scope; passageRequired = passage Required
                       ResourceScope scriptScope, Integer optionCount, // scriptScope = script Scope; optionCount = số lượng lựa chọn
                       int childMin, int childMax, GradingMode grading, // childMin = child tối thiểu; childMax = child tối đa; grading = chấm
                       Integer minChars, Integer maxChars, String rubric) { // minChars = tối thiểu Chars; maxChars = tối đa Chars; rubric = rubric
    }

    private static final List<Seed> SEEDS = new ArrayList<>(); // Danh sách khuôn
    private static final Map<String, String> TYPE_TO_TEMPLATE = new LinkedHashMap<>(); // Mã dạng câu -> mã khuôn

    static { // Khối static: chạy 1 lần khi nạp lớp, khai báo toàn bộ khuôn
        lis("TPL1-LIS-01", "Nghe câu hỏi, chọn câu trả lời", "Nghe một câu hỏi ngắn và chọn câu trả lời trong bốn phương án.", // Khuôn nghe TOPIK I -> dạng I-N1
                1, 1, DisplayMode.SINGLE_CHOICE, "I-N1");
        lis("TPL1-LIS-02", "Nghe và chọn lời nói tiếp theo", "Nghe hội thoại rồi chọn câu nói tiếp theo.", // -> I-N2
                1, 1, DisplayMode.SINGLE_CHOICE, "I-N2");
        lis("TPL1-LIS-03", "Nghe, xác định địa điểm", "Nghe và chọn địa điểm phù hợp.", // -> I-N3
                1, 1, DisplayMode.SINGLE_CHOICE, "I-N3");
        lis("TPL1-LIS-04", "Nghe, xác định chủ đề", "Nghe và chọn chủ đề cuộc nói chuyện.", // -> I-N4
                1, 1, DisplayMode.SINGLE_CHOICE, "I-N4");
        lis("TPL1-LIS-05", "Nghe và chọn tranh", "Nghe hội thoại và chọn tranh đúng. Ảnh là bốn phương án.", // -> I-N5 (chọn tranh)
                1, 2, DisplayMode.IMAGE_CHOICE, "I-N5");
        lis("TPL1-LIS-06", "Nghe, chọn nội dung phù hợp", "Nghe và chọn câu có nội dung đúng với bài nghe.", // -> I-N6
                2, 2, DisplayMode.SINGLE_CHOICE, "I-N6");
        lis("TPL1-LIS-07", "Nghe và xác định ý chính", "Nghe và chọn ý chính của người nói.", // -> I-N7
                2, 2, DisplayMode.SINGLE_CHOICE, "I-N7");
        lisGroup("TPL1-LIS-08", "Nghe đoạn dài và trả lời nhiều câu", "Một file nghe dùng cho các câu con trong cùng bài. Mỗi câu con vẫn là một câu.", // Khuôn nghe nhóm -> I-N8
                2, 2, 2, 2, "I-N8");

        rea("TPL1-REA-01", "Xác định nội dung câu hoặc văn bản ngắn", "Đọc câu hoặc đoạn rất ngắn và chọn nội dung.", // Khuôn đọc TOPIK I -> I-D1
                1, 1, DisplayMode.SINGLE_CHOICE, 1, 1, "I-D1");
        rea("TPL1-REA-02", "Điền từ vào chỗ trống", "Chọn từ hoặc ngữ pháp điền vào chỗ trống. Đáp án là một trong bốn phương án.", // -> I-D2
                1, 1, DisplayMode.FILL_BLANK, 1, 1, "I-D2");
        rea("TPL1-REA-03", "Chọn nội dung không đúng", "Đọc thông báo hoặc quảng cáo và chọn ý không đúng.", // -> I-D3
                1, 1, DisplayMode.SINGLE_CHOICE, 1, 1, "I-D3");
        rea("TPL1-REA-04", "Chọn nội dung đúng", "Chọn ý trùng với nội dung đoạn văn.", // -> I-D4
                1, 2, DisplayMode.SINGLE_CHOICE, 1, 1, "I-D4");
        rea("TPL1-REA-05", "Xác định nội dung chính", "Đọc và chọn ý chính.", // -> I-D5
                2, 2, DisplayMode.SINGLE_CHOICE, 1, 1, "I-D5");
        rea("TPL1-REA-06", "Đọc đoạn văn và trả lời nhiều câu", "Một đoạn văn dùng chung. Các câu con tính riêng từng câu.", // -> I-D6, I-D9
                2, 2, DisplayMode.SINGLE_CHOICE, 2, 2, "I-D6", "I-D9");
        rea("TPL1-REA-07", "Sắp xếp câu", "Đề chuẩn chọn một trong bốn thứ tự có sẵn, không kéo thả.", // -> I-D7
                2, 2, DisplayMode.ORDERING, 1, 1, "I-D7");
        rea("TPL1-REA-08", "Đọc văn bản dài và trả lời nhiều câu", "Đoạn dài dùng chung cho các câu con.", // -> I-D10
                2, 2, DisplayMode.SINGLE_CHOICE, 2, 2, "I-D10");
        rea("TPL1-REA-09", "Chèn câu vào đoạn văn", "Chọn vị trí thích hợp để chèn câu cho sẵn. Tách riêng vì cách chọn khác dạng đọc nhiều câu.", // -> I-D8
                2, 2, DisplayMode.INSERT, 2, 2, "I-D8");

        lis("TPL2-LIS-01", "Chọn tranh hoặc biểu đồ đúng", "Nghe và chọn tranh hoặc biểu đồ đúng.", // Khuôn nghe TOPIK II -> II-N1
                3, 3, DisplayMode.IMAGE_CHOICE, "II-N1");
        lis("TPL2-LIS-02", "Chọn câu nói nối tiếp", "Nghe hội thoại và nắm bắt câu nói tiếp nối sau đó.", // -> II-N2
                3, 3, DisplayMode.SINGLE_CHOICE, "II-N2");
        lis("TPL2-LIS-03", "Chọn hành động tiếp theo", "Nghe hội thoại và suy luận hành động tiếp theo của người tham gia hội thoại.", // -> II-N3
                3, 3, DisplayMode.SINGLE_CHOICE, "II-N3");
        lis("TPL2-LIS-04", "Chọn nội dung trùng khớp (đúng với bài nghe)", "Nghe hội thoại/hướng dẫn/thông báo/bản tin/thời sự/phỏng vấn và nắm bắt nội dung chi tiết.", // -> II-N4
                3, 3, DisplayMode.SINGLE_CHOICE, "II-N4");
        lis("TPL2-LIS-05", "Chọn suy nghĩ trọng tâm", "Nghe hội thoại/phỏng vấn và chọn suy luận suy nghĩ trọng tâm.", // -> II-N5
                3, 4, DisplayMode.SINGLE_CHOICE, "II-N5");
        lisGroup("TPL2-LIS-06", "Nghe đoạn dài và trả lời nhiều câu", // Khuôn nghe nhóm -> II-N6, II-N7, II-N8
                "Một file nghe cho cả bài. Hội thoại đời sống, phỏng vấn và bài giảng dùng chung khuôn này vì cách hiển thị giống nhau.",
                4, 6, 2, 2, "II-N6", "II-N7", "II-N8"); // tiếp câu lệnh của dòng trên

        rea("TPL2-REA-01", "Điền từ/ngữ pháp thích hợp vào chỗ trống", "Chọn ngữ pháp hoặc từ điền vào chỗ trống.", // Khuôn đọc TOPIK II -> II-D1
                3, 3, DisplayMode.FILL_BLANK, 1, 1, "II-D1");
        rea("TPL2-REA-02", "Chọn từ/ ngữ pháp có nghĩa tương đồng (đồng nghĩa)", "Chọn từ/ngữ pháp có nghĩa gần với phần gạch chân.", // -> II-D2
                3, 3, DisplayMode.SINGLE_CHOICE, 1, 1, "II-D2");
        rea("TPL2-REA-03", "Xác định chủ đề", "Biển báo, quảng cáo: chọn bài viết nói về việc gì.", // -> II-D3
                3, 3, DisplayMode.SINGLE_CHOICE, 1, 1, "II-D3");
        reaChart("TPL2-REA-04", "Chọn nội dung trùng khớp với văn bản hoặc biểu đồ", // Khuôn đọc có biểu đồ -> II-D4
                "Biểu đồ hoặc bảng, nếu có, nằm ở nhóm câu. Không phải bài nào cũng có ảnh.",
                3, 3, "II-D4"); // tiếp câu lệnh của dòng trên
        rea("TPL2-REA-05", "Sắp xếp các câu theo thứ tự đúng", "Đọc đoạn văn đơn giản và suy luận mối quan hệ giữa các đơn vị câu/văn bản.", // -> II-D5
                3, 4, DisplayMode.ORDERING, 1, 1, "II-D5");
        rea("TPL2-REA-06", "Chọn từ/ngữ pháp thích hợp vào đoạn văn", // -> II-D6
                "Đề chuẩn gộp câu 16–18 và 28–31 vào cùng một dạng vì cùng cách điền. Khuôn TPL2-REA-09 để dành khi muốn tách bộ ôn.",
                4, 5, DisplayMode.FILL_BLANK, 1, 1, "II-D6"); // tiếp câu lệnh của dòng trên
        rea("TPL2-REA-07", "Đọc đoạn văn và trả lời nhiều câu", "Đọc một đoạn văn ngắn và trả lời nhiều câu hỏi.", // -> II-D7
                4, 4, DisplayMode.SINGLE_CHOICE, 2, 2, "II-D7");
        rea("TPL2-REA-08", "Chọn nội dung chính của tiêu đề bài báo", "Đọc tiêu đề bài báo và suy luận nội dung chính.", // -> II-D8
                4, 4, DisplayMode.SINGLE_CHOICE, 1, 1, "II-D8");
        bare("TPL2-REA-09", Track.TOPIK_II, Skill.READING, "Điền từ/ngữ pháp thích hợp vào đoạn văn theo ngữ cảnh", // Khuôn dự phòng, chưa gán dạng
                "Cùng cách hiển thị với TPL2-REA-06. Chưa gán số câu chuẩn, vì đề TOPIK II đang dùng một dạng cho cả hai cụm câu.",
                4, 5, "điền,ngữ cảnh", DisplayMode.FILL_BLANK, AnswerType.CHOICE_INDEX, // tiếp câu lệnh của dòng trên
                ResourceScope.NONE, false, ResourceScope.NONE, false, ResourceScope.GROUP, true, ResourceScope.NONE, // tiếp câu lệnh của dòng trên
                4, 1, 1, GradingMode.AUTO, null, null, null); // tiếp câu lệnh của dòng trên
        rea("TPL2-REA-10", "Chọn nội dung đúng", "Đọc đoạn học thuật và chọn ý trùng nội dung.", // -> II-D9
                5, 5, DisplayMode.SINGLE_CHOICE, 1, 1, "II-D9");
        rea("TPL2-REA-11", "Chọn nội dung chính", "Đọc đoạn văn và suy luận nội dung chính.", // -> II-D10
                5, 5, DisplayMode.SINGLE_CHOICE, 1, 1, "II-D10");
        rea("TPL2-REA-12", "Chọn vị trí thích hợp để chèn câu cho trước", "Chọn chỗ thích hợp để đặt câu cho sẵn.", // -> II-D11
                5, 5, DisplayMode.INSERT, 1, 1, "II-D11");
        rea("TPL2-REA-13", "Đọc bài dài và trả lời nhiều câu", "Bài dài dùng chung. Có bài 2 câu và bài 3 câu, số câu con không cố định một kiểu.", // -> II-D12
                5, 6, DisplayMode.SINGLE_CHOICE, 2, 3, "II-D12");

        wri("TPL2-WRI-01", "Hoàn thành văn bản thực dụng ngắn", // Khuôn Viết -> II-V1 (câu 51)
                "Điền một câu vào mỗi chỗ ㉠ và ㉡. Chấm bằng các đáp án chấp nhận.",
                3, 3, AnswerType.ACCEPT_KEYS, GradingMode.AUTO, null, null, null, "II-V1"); // tiếp câu lệnh của dòng trên
        wri("TPL2-WRI-02", "Hoàn thành đoạn văn", // -> II-V2 (câu 52)
                "Điền một câu vào mỗi chỗ trống của đoạn giải thích. Chấm bằng các đáp án chấp nhận.",
                3, 4, AnswerType.ACCEPT_KEYS, GradingMode.AUTO, null, null, null, "II-V2"); // tiếp câu lệnh của dòng trên
        wri("TPL2-WRI-03", "Viết mô tả biểu đồ hoặc bảng số liệu", // -> II-V3 (câu 53)
                "Bài viết 200–300 chữ tiếng Hàn theo biểu đồ. Giới hạn lấy từ hướng dẫn đề chuẩn, không phải điểm từng câu.",
                4, 4, AnswerType.FREE_TEXT, GradingMode.AI_ASSISTED, 200, 300, // số ý tối thiểu/tối đa, kiểu trả lời tự luận, chấm có AI hỗ trợ, số ký tự tối thiểu/tối đa
                "Có tiêu đề số liệu, xu hướng chính và so sánh. Không chép lại đề.", "II-V3"); // tiếp chuỗi của dòng trên
        wri("TPL2-WRI-04", "Viết bài luận theo chủ đề", // -> II-V4 (câu 54)
                "Bài luận 600–700 chữ tiếng Hàn. Giới hạn lấy từ hướng dẫn đề chuẩn.",
                5, 6, AnswerType.FREE_TEXT, GradingMode.AI_ASSISTED, 600, 700, // số ý tối thiểu/tối đa, kiểu trả lời tự luận, chấm có AI hỗ trợ, số ký tự tối thiểu/tối đa
                "Có mở bài, thân bài và kết bài. Người chấm hoặc AI hỗ trợ theo tiêu chí này, kết quả lịch sử không tự đổi khi sửa khuôn.", // tiếp chuỗi của dòng trên
                "II-V4"); // tiếp chuỗi của dòng trên
    }

    // [Luồng] Constructor private: QuestionTemplateCatalog là lớp tiện ích chỉ có hàm static (gọi thẳng QuestionTemplateCatalog.tênHàm(...)), không tạo đối tượng
    private QuestionTemplateCatalog() { // Không cho tạo đối tượng
    }

    // Tất cả khuôn (bản sao chỉ đọc)
    // [Luồng] Gọi từ: ContentExamController.resolveSkillHint() dòng 578, ExamComposerService.shareLabel() dòng 328, ProgramRoadmapService.catalogRank() dòng 339, ProgramVersionSeeder.run() dòng 66, QuestionBankService.detail() dòng 129, QuestionBankService.templateName() dòng 427 … (+3 nơi khác)
    public static List<Seed> all() {
        return List.copyOf(SEEDS); // Sao chép danh sách
    }

    // Mã dạng câu -> mã khuôn
    // [Luồng] Gọi từ: ContentExamController.questions() dòng 1736, ContentExamController.resolveMold() dòng 2251, ExamImportService.syncManualCards() dòng 1134, 1179, ExamImportService.confirmBulkAudio() dòng 1921, ExamImportService.saveCard() dòng 2573, LearnerRoadmapService.matchesPracticeSlot() dòng 453 … (+6 nơi khác)
    public static String templateCode(String typeCode) {
        return TYPE_TO_TEMPLATE.get(typeCode); // Tra map
    }

    // Mã khuôn -> các mã dạng câu dùng khuôn đó
    // [Luồng] Gọi từ: ContentExamController.templateDetail() dòng 285, ExamImportService.structureCode() dòng 3523, ExamImportService.officialWritingNo() dòng 3531, LearnerRoadmapService.practiceHref() dòng 437, QuestionBankService.spec() dòng 79, SamplePaperSeeder.typeCode() dòng 341
    public static List<String> typeCodes(String templateCode) {
        List<String> codes = new ArrayList<>(); // Kết quả
        TYPE_TO_TEMPLATE.forEach((type, template) -> { // Duyệt map
            if (template.equals(templateCode)) codes.add(type); // Cùng khuôn -> thêm
        });
        return codes; // Trả danh sách
    }

    // Hàm phụ: khai báo khuôn Nghe 1 câu (file nghe ở nhóm, 4 lựa chọn, chấm tự động; chọn tranh thì ảnh ở phương án)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    private static void lis(String code, String name, String description, int zoneMin, int zoneMax,
                            DisplayMode display, String typeCode) { // display = hiển thị; typeCode = mã loại
        boolean image = display == DisplayMode.IMAGE_CHOICE; // Có phải chọn tranh không
        Track track = code.startsWith("TPL2") ? Track.TOPIK_II : Track.TOPIK_I; // Track theo tiền tố mã
        add(new Seed(code, track, Skill.LISTENING, name, description, zoneMin, zoneMax, "nghe", // Tạo Seed và đăng ký → QuestionTemplateCatalog.add() dòng 230
                display, AnswerType.CHOICE_INDEX,
                ResourceScope.GROUP, true, // phạm vi tài nguyên dùng chung theo nhóm, bắt buộc
                image ? ResourceScope.OPTIONS : ResourceScope.NONE, image, // tiếp câu lệnh của dòng trên
                ResourceScope.NONE, false, ResourceScope.GROUP, 4,
                1, 1, GradingMode.AUTO, null, null, null), typeCode); // tiếp câu lệnh của dòng trên
    }

    // Hàm phụ: khai báo khuôn Nghe nhóm nhiều câu
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    private static void lisGroup(String code, String name, String description, int zoneMin, int zoneMax,
                                 int childMin, int childMax, String... typeCodes) { // childMin = child tối thiểu; childMax = child tối đa; typeCodes = các mã loại
        Track track = typeCodes[0].startsWith("II") ? Track.TOPIK_II : Track.TOPIK_I; // Track theo mã dạng đầu tiên
        add(new Seed(code, track, Skill.LISTENING, name, description, zoneMin, zoneMax, "nghe,nhóm", // Tạo Seed và đăng ký → QuestionTemplateCatalog.add() dòng 230
                DisplayMode.SINGLE_CHOICE, AnswerType.CHOICE_INDEX,
                ResourceScope.GROUP, true, ResourceScope.NONE, false, // phạm vi audio / đoạn văn (dùng chung theo nhóm hay không) và cờ bắt buộc
                ResourceScope.NONE, false, ResourceScope.GROUP, 4, // phạm vi ảnh, cờ bắt buộc, phạm vi phương án, số phương án
                childMin, childMax, GradingMode.AUTO, null, null, null), typeCodes); // tiếp câu lệnh của dòng trên
    }

    // Hàm phụ: khai báo khuôn Đọc (đoạn văn ở nhóm, 4 lựa chọn)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    private static void rea(String code, String name, String description, int zoneMin, int zoneMax,
                            DisplayMode display, int childMin, int childMax, String... typeCodes) { // display = hiển thị; childMin = child tối thiểu; childMax = child tối đa; typeCodes = các mã loại
        Track track = code.startsWith("TPL2") ? Track.TOPIK_II : Track.TOPIK_I; // Track
        add(new Seed(code, track, Skill.READING, name, description, zoneMin, zoneMax, "đọc", // Tạo Seed và đăng ký → QuestionTemplateCatalog.add() dòng 230
                display, AnswerType.CHOICE_INDEX,
                ResourceScope.NONE, false, ResourceScope.NONE, false, // phạm vi audio / đoạn văn và cờ bắt buộc
                ResourceScope.GROUP, true, ResourceScope.NONE, 4, // phạm vi ảnh, cờ bắt buộc, phạm vi phương án, số phương án
                childMin, childMax, GradingMode.AUTO, null, null, null), typeCodes); // tiếp câu lệnh của dòng trên
    }

    // Hàm phụ: khuôn Đọc có biểu đồ (ảnh không bắt buộc)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    private static void reaChart(String code, String name, String description, int zoneMin, int zoneMax, String typeCode) {
        add(new Seed(code, Track.TOPIK_II, Skill.READING, name, description, zoneMin, zoneMax, "đọc,biểu đồ", // Tạo Seed và đăng ký → QuestionTemplateCatalog.add() dòng 230
                DisplayMode.SINGLE_CHOICE, AnswerType.CHOICE_INDEX,
                ResourceScope.NONE, false, ResourceScope.GROUP, false, // phạm vi audio / đoạn văn và cờ bắt buộc
                ResourceScope.GROUP, true, ResourceScope.NONE, 4, // phạm vi ảnh, cờ bắt buộc, phạm vi phương án, số phương án
                1, 1, GradingMode.AUTO, null, null, null), typeCode); // tiếp câu lệnh của dòng trên
    }

    // Hàm phụ: khuôn khai báo đầy đủ tham số, không gắn dạng câu
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    private static void bare(String code, Track track, Skill skill, String name, String description,
                             int zoneMin, int zoneMax, String tags, DisplayMode display, AnswerType answer, // zoneMin = tối thiểu vùng; zoneMax = tối đa vùng; tags = nhãn; display = hiển thị; answer = đáp án
                             ResourceScope audio, boolean audioRequired, ResourceScope image, boolean imageRequired, // audio = âm thanh; audioRequired = âm thanh Required; image = ảnh; imageRequired = ảnh Required
                             ResourceScope passage, boolean passageRequired, ResourceScope script, // passage = đoạn văn; passageRequired = passage Required; script = lời thoại
                             Integer optionCount, int childMin, int childMax, GradingMode grading, // optionCount = số lượng lựa chọn; childMin = child tối thiểu; childMax = child tối đa; grading = chấm
                             Integer minChars, Integer maxChars, String rubric) { // minChars = tối thiểu Chars; maxChars = tối đa Chars; rubric = rubric
        SEEDS.add(new Seed(code, track, skill, name, description, zoneMin, zoneMax, tags, // Chỉ thêm vào danh sách
                display, answer, audio, audioRequired, image, imageRequired, passage, passageRequired, script,
                optionCount, childMin, childMax, grading, minChars, maxChars, rubric)); // tiếp câu lệnh của dòng trên
    }

    // Hàm phụ: khai báo khuôn Viết (nhập văn bản, câu 53 có biểu đồ)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    private static void wri(String code, String name, String description, int zoneMin, int zoneMax,
                            AnswerType answer, GradingMode grading, Integer minChars, Integer maxChars, // answer = đáp án; grading = chấm; minChars = tối thiểu Chars; maxChars = tối đa Chars
                            String rubric, String typeCode) { // rubric = rubric; typeCode = mã loại
        boolean chart = "TPL2-WRI-03".equals(code); // Câu 53 có biểu đồ
        add(new Seed(code, Track.TOPIK_II, Skill.WRITING, name, description, zoneMin, zoneMax, "viết", // Tạo Seed và đăng ký → QuestionTemplateCatalog.add() dòng 230
                DisplayMode.TEXT_INPUT, answer,
                ResourceScope.NONE, false, // phạm vi tài nguyên và cờ bắt buộc
                chart ? ResourceScope.GROUP : ResourceScope.NONE, chart, // tiếp câu lệnh của dòng trên
                ResourceScope.GROUP, true, ResourceScope.NONE, null,
                1, 1, grading, minChars, maxChars, rubric), typeCode); // tiếp câu lệnh của dòng trên
    }

    // Hàm phụ: thêm khuôn và gắn các mã dạng; 1 dạng trỏ 2 khuôn -> lỗi
    // [Luồng] Gọi từ: QuestionTemplateCatalog.lis() dòng 159, QuestionTemplateCatalog.lisGroup() dòng 172, QuestionTemplateCatalog.rea() dòng 184, QuestionTemplateCatalog.reaChart() dòng 194, QuestionTemplateCatalog.wri() dòng 220
    private static void add(Seed seed, String... typeCodes) {
        SEEDS.add(seed); // Thêm khuôn
        for (String typeCode : typeCodes) { // Duyệt mã dạng
            if (TYPE_TO_TEMPLATE.put(typeCode, seed.code()) != null) { // Đã gắn khuôn khác
                throw new IllegalStateException("Dạng " + typeCode + " đang trỏ hai khuôn."); // báo lỗi: Dạng
            }
        }
    }
}
