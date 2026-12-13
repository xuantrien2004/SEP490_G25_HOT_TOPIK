package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.Skill; // Enum kỹ năng
import com.hottopik.entity.exam.Track; // Enum TOPIK I/II

import java.util.*; // List, Map, Optional...
import java.util.stream.Collectors; // Gom stream

// Lớp QuestionTypeCatalog: nguồn sự thật cho 42 dạng câu và cấu trúc đề TOPIK (BRD 7.1, 11.3).
// Mọi nơi (nhập Excel, soạn đề, tự sinh Mini Test, lộ trình) đều tra dạng câu qua lớp này.
public final class QuestionTypeCatalog { // Lớp tiện ích tĩnh

    public record Section(Skill skill, int firstNo, int lastNo, int minutes) { // Record Section: 1 phần thi (kỹ năng, số câu đầu, số câu cuối, số phút)
        // Số câu của phần
        public int count() {
            return lastNo - firstNo + 1; // cuối - đầu + 1
        }

        // Số câu no có thuộc phần không
        public boolean contains(int no) {
            return no >= firstNo && no <= lastNo; // So khoảng
        }
    }

    private static final List<QuestionTypeDef> TYPES = new ArrayList<>(); // Danh sách dạng theo thứ tự
    private static final Map<String, QuestionTypeDef> BY_CODE = new LinkedHashMap<>(); // Mã dạng -> dạng

    static { // Khối static: khai báo 42 dạng khi nạp lớp
        // ---------- TOPIK I · Nghe (1–30) ----------
        single("I-N1", Track.TOPIK_I, Skill.LISTENING, "Chọn câu trả lời phù hợp", 1, 1, "1-4", // single(mã, track, kỹ năng, tên, vùng min, vùng max, dải số câu, hướng dẫn tiếng Hàn): mỗi câu 1 block
                "※ [1~4] 다음을 듣고 <보기>와 같이 물음에 맞는 대답을 고르십시오.");
        single("I-N2", Track.TOPIK_I, Skill.LISTENING, "Chọn câu nói tiếp theo", 1, 1, "5-6", // constructor single
                "※ [5~6] 다음을 듣고 <보기>와 같이 이어지는 말을 고르십시오."); // tiếp chuỗi của dòng trên
        single("I-N3", Track.TOPIK_I, Skill.LISTENING, "Đoán địa điểm", 1, 1, "7-10", // constructor single
                "※ [7~10] 여기는 어디입니까? <보기>와 같이 알맞은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("I-N4", Track.TOPIK_I, Skill.LISTENING, "Đoán chủ đề cuộc nói chuyện", 1, 1, "11-14", // constructor single
                "※ [11~14] 다음은 무엇에 대해 말하고 있습니까? <보기>와 같이 알맞은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        def("I-N5", Track.TOPIK_I, Skill.LISTENING, "Chọn tranh phù hợp", 1, 2, "15|16", // def(...): block tự khai báo bằng "|", có thêm cờ đoạn văn/ảnh
                "※ [15~16] 다음 대화를 듣고 알맞은 그림을 고르십시오.", false, true);
        single("I-N6", Track.TOPIK_I, Skill.LISTENING, "Chọn nội dung giống hội thoại", 2, 2, "17-21", // constructor single
                "※ [17~21] 다음을 듣고 <보기>와 같이 대화 내용과 같은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("I-N7", Track.TOPIK_I, Skill.LISTENING, "Ý chính của người nói", 2, 2, "22-24", // constructor single
                "※ [22~24] 다음을 듣고 여자의 중심 생각을 고르십시오."); // tiếp chuỗi của dòng trên
        grouped("I-N8", Track.TOPIK_I, Skill.LISTENING, "Một đoạn nghe, 2 câu hỏi", 2, 2, "25-26|27-28|29-30", // grouped(...): mỗi block nhiều câu dùng chung ngữ liệu
                "※ [25~30] 다음을 듣고 물음에 답하십시오.");

        // ---------- TOPIK I · Đọc (31–70) ----------
        def("I-D1", Track.TOPIK_I, Skill.READING, "Câu văn nói về chủ đề gì", 1, 1, "31|32|33",
                "※ [31~33] 무엇에 대한 이야기입니까? <보기>와 같이 알맞은 것을 고르십시오.", false, false); // tiếp chuỗi của dòng trên
        def("I-D2", Track.TOPIK_I, Skill.READING, "Điền từ hoặc ngữ pháp", 1, 1, "34|35|36|37|38|39", // constructor def
                "※ [34~39] <보기>와 같이 (    )에 들어갈 가장 알맞은 것을 고르십시오.", false, false); // tiếp chuỗi của dòng trên
        single("I-D3", Track.TOPIK_I, Skill.READING, "Thông báo, quảng cáo: chọn ý không đúng", 1, 1, "40-42", // constructor single
                "※ [40~42] 다음을 읽고 맞지 않는 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("I-D4", Track.TOPIK_I, Skill.READING, "Chọn nội dung giống đoạn văn", 1, 2, "43-45", // constructor single
                "※ [43~45] 다음의 내용과 같은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("I-D5", Track.TOPIK_I, Skill.READING, "Chọn ý chính", 2, 2, "46-48", // constructor single
                "※ [46~48] 다음을 읽고 중심 생각을 고르십시오."); // tiếp chuỗi của dòng trên
        grouped("I-D6", Track.TOPIK_I, Skill.READING, "Đoạn ngắn, 2 câu hỏi", 2, 2, "49-50|51-52|53-54|55-56", // constructor grouped
                "※ [49~56] 다음을 읽고 물음에 답하십시오."); // tiếp chuỗi của dòng trên
        single("I-D7", Track.TOPIK_I, Skill.READING, "Sắp xếp thứ tự câu", 2, 2, "57-58", // constructor single
                "※ [57~58] 다음을 순서대로 맞게 나열한 것을 고르십시오."); // tiếp chuỗi của dòng trên
        grouped("I-D8", Track.TOPIK_I, Skill.READING, "Chèn câu vào đoạn văn", 2, 2, "59-60", // constructor grouped
                "※ [59~60] 다음을 읽고 물음에 답하십시오."); // tiếp chuỗi của dòng trên
        grouped("I-D9", Track.TOPIK_I, Skill.READING, "Mục đích viết + nội dung", 2, 2, "63-64", // constructor grouped
                "※ [63~64] 다음을 읽고 물음에 답하십시오."); // tiếp chuỗi của dòng trên
        grouped("I-D10", Track.TOPIK_I, Skill.READING, "Đoạn dài, 2 câu hỏi", 2, 2, "61-62|65-66|67-68|69-70", // constructor grouped
                "※ [61~70] 다음을 읽고 물음에 답하십시오."); // tiếp chuỗi của dòng trên

        // ---------- TOPIK II · Nghe (1–50) ----------
        def("II-N1", Track.TOPIK_II, Skill.LISTENING, "Chọn tranh hoặc biểu đồ đúng", 3, 3, "1|2|3",
                "※ [1~3] 다음을 듣고 알맞은 그림 또는 그래프를 고르십시오.", false, true); // tiếp chuỗi của dòng trên
        single("II-N2", Track.TOPIK_II, Skill.LISTENING, "Chọn câu nói nối tiếp", 3, 3, "4-8", // constructor single
                "※ [4~8] 다음 대화를 잘 듣고 이어질 수 있는 말로 가장 알맞은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("II-N3", Track.TOPIK_II, Skill.LISTENING, "Chọn hành động tiếp theo", 3, 3, "9-12", // constructor single
                "※ [9~12] 다음 대화를 잘 듣고 여자가 이어서 할 행동으로 가장 알맞은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("II-N4", Track.TOPIK_II, Skill.LISTENING, "Chọn nội dung trùng khớp (đúng với bài nghe)", 3, 3, "13-16", // constructor single
                "※ [13~16] 다음을 듣고 들은 내용과 같은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("II-N5", Track.TOPIK_II, Skill.LISTENING, "Chọn suy nghĩ trọng tâm", 3, 4, "17-20", // constructor single
                "※ [17~20] 다음을 듣고 남자의 중심 생각으로 가장 알맞은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        grouped("II-N6", Track.TOPIK_II, Skill.LISTENING, "Hội thoại đời sống, công việc (2 câu/bài)", 4, 4, // constructor grouped
                "21-22|23-24|25-26|27-28|29-30", "※ [21~30] 다음을 듣고 물음에 답하십시오."); // tiếp chuỗi của dòng trên
        grouped("II-N7", Track.TOPIK_II, Skill.LISTENING, "Phỏng vấn, tranh luận, bài nói (2 câu/bài)", 4, 5, // constructor grouped
                "31-32|33-34|35-36|37-38|39-40", "※ [31~40] 다음을 듣고 물음에 답하십시오."); // tiếp chuỗi của dòng trên
        grouped("II-N8", Track.TOPIK_II, Skill.LISTENING, "Bài giảng, tài liệu học thuật (2 câu/bài)", 5, 6, // constructor grouped
                "41-42|43-44|45-46|47-48|49-50", "※ [41~50] 다음을 듣고 물음에 답하십시오."); // tiếp chuỗi của dòng trên

        // ---------- TOPIK II · Viết (51–54) ----------
        def("II-V1", Track.TOPIK_II, Skill.WRITING, "Điền câu vào văn bản thực dụng", 3, 3, "51",
                "※ [51~52] 다음 글의 ㉠과 ㉡에 들어갈 말을 각각 한 문장으로 쓰십시오.", false, false); // tiếp chuỗi của dòng trên
        def("II-V2", Track.TOPIK_II, Skill.WRITING, "Điền câu vào đoạn giải thích", 3, 4, "52", // constructor def
                "※ [51~52] 다음 글의 ㉠과 ㉡에 들어갈 말을 각각 한 문장으로 쓰십시오.", false, false); // tiếp chuỗi của dòng trên
        def("II-V3", Track.TOPIK_II, Skill.WRITING, "Mô tả biểu đồ 200–300 chữ", 4, 4, "53", // constructor def
                "※ [53] 다음을 참고하여 200~300자로 글을 쓰십시오. 단, 글의 제목은 쓰지 마십시오.", false, false); // tiếp chuỗi của dòng trên
        def("II-V4", Track.TOPIK_II, Skill.WRITING, "Nghị luận 600–700 chữ", 5, 6, "54", // constructor def
                "※ [54] 다음을 주제로 하여 자신의 생각을 600~700자로 글을 쓰십시오. 단, 문제를 그대로 옮겨 쓰지 마십시오.", false, false); // tiếp chuỗi của dòng trên

        // ---------- TOPIK II · Đọc (1–50) ----------
        def("II-D1", Track.TOPIK_II, Skill.READING, "Điền từ/ngữ pháp thích hợp vào chỗ trống", 3, 3, "1|2",
                "※ [1~2] (    )에 들어갈 가장 알맞은 것을 고르십시오.", false, false); // tiếp chuỗi của dòng trên
        def("II-D2", Track.TOPIK_II, Skill.READING, "Chọn từ/ ngữ pháp có nghĩa tương đồng (đồng nghĩa)", 3, 3, "3|4", // constructor def
                "※ [3~4] 밑줄 친 부분과 의미가 가장 비슷한 것을 고르십시오.", false, false); // tiếp chuỗi của dòng trên
        single("II-D3", Track.TOPIK_II, Skill.READING, "Xác định chủ đề", 3, 3, "5-8", // constructor single
                "※ [5~8] 다음은 무엇에 대한 글인지 고르십시오."); // tiếp chuỗi của dòng trên
        single("II-D4", Track.TOPIK_II, Skill.READING, "Chọn nội dung trùng khớp với văn bản hoặc biểu đồ", 3, 3, "9-12", // constructor single
                "※ [9~12] 다음 글 또는 도표의 내용과 같은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("II-D5", Track.TOPIK_II, Skill.READING, "Sắp xếp các câu theo thứ tự đúng", 3, 4, "13-15", // constructor single
                "※ [13~15] 다음을 순서대로 맞게 배열한 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("II-D6", Track.TOPIK_II, Skill.READING, "Chọn từ/ngữ pháp thích hợp vào đoạn văn", 4, 5, "16-18,28-31", // constructor single
                "※ 다음을 읽고 (    )에 들어갈 내용으로 가장 알맞은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        grouped("II-D7", Track.TOPIK_II, Skill.READING, "Đọc đoạn văn và trả lời nhiều câu", 4, 4, // constructor grouped
                "19-20|21-22|23-24", "※ [19~24] 다음을 읽고 물음에 답하십시오."); // tiếp chuỗi của dòng trên
        single("II-D8", Track.TOPIK_II, Skill.READING, "Chọn nội dung chính của tiêu đề bài báo", 4, 4, "25-27", // constructor single
                "※ [25~27] 다음은 신문 기사의 제목입니다. 가장 잘 설명한 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("II-D9", Track.TOPIK_II, Skill.READING, "Điền từ/ngữ pháp thích hợp vào đoạn văn theo ngữ cảnh", 5, 5, "32-34", // constructor single
                "※ [32~34] 다음을 읽고 내용이 같은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("II-D10", Track.TOPIK_II, Skill.READING, "Chọn nội dung đúng", 5, 5, "35-38", // constructor single
                "※ [35~38] 다음 글의 주제로 가장 알맞은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        single("II-D11", Track.TOPIK_II, Skill.READING, "Chọn vị trí thích hợp để chèn câu cho trước", 5, 5, "39-41", // constructor single
                "※ [39~41] 주어진 문장이 들어갈 곳으로 가장 알맞은 것을 고르십시오."); // tiếp chuỗi của dòng trên
        grouped("II-D12", Track.TOPIK_II, Skill.READING, "Đọc bài dài và trả lời nhiều câu", 5, 6, "42-43|44-45|46-47|48-50", // constructor grouped
                "※ [42~50] 다음을 읽고 물음에 답하십시오."); // tiếp chuỗi của dòng trên
    }

    // [Luồng] Constructor private: QuestionTypeCatalog là lớp tiện ích chỉ có hàm static (gọi thẳng QuestionTypeCatalog.tênHàm(...)), không tạo đối tượng
    private QuestionTypeCatalog() { // Không cho tạo đối tượng
    }

    // Hàm phụ: dạng mà mỗi câu là 1 block riêng
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    private static void single(String code, Track track, Skill skill, String name, int zMin, int zMax,
                               String ranges, String instruction) { // ranges = ranges; instruction = instruction
        List<String> blockSpecs = new ArrayList<>(); // Danh sách block
        for (int n : expand(ranges)) blockSpecs.add(String.valueOf(n)); // Mỗi số câu thành 1 block → QuestionTypeCatalog.expand() dòng 161
        def(code, track, skill, name, zMin, zMax, String.join("|", blockSpecs), instruction, // Gọi def(); Đọc thì bắt buộc đoạn văn → QuestionTypeCatalog.def() dòng 147
                skill == Skill.READING, false);
    }

    // Hàm phụ: dạng nhóm (block nhiều câu)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    private static void grouped(String code, Track track, Skill skill, String name, int zMin, int zMax,
                                String blocks, String instruction) { // blocks = blocks; instruction = instruction
        def(code, track, skill, name, zMin, zMax, blocks, instruction, skill == Skill.READING, false); // Gọi def() → QuestionTypeCatalog.def() dòng 147
    }

    // Hàm phụ: tạo QuestionTypeDef và đăng ký vào TYPES, BY_CODE
    // [Luồng] Gọi từ: QuestionTypeCatalog.single() dòng 134, QuestionTypeCatalog.grouped() dòng 142
    private static void def(String code, Track track, Skill skill, String name, int zMin, int zMax,
                            String blockSpec, String instruction, boolean passageRequired, boolean imageRequired) { // blockSpec = block Spec; instruction = instruction; passageRequired = passage Required; imageRequired = ảnh Required
        List<List<Integer>> blocks = new ArrayList<>(); // Danh sách block
        for (String b : blockSpec.split("\\|")) { // Tách block theo "|"
            blocks.add(expand(b)); // Mỗi block -> danh sách số câu → QuestionTypeCatalog.expand() dòng 161
        }
        QuestionTypeDef t = new QuestionTypeDef(code, track, skill, name, zMin, zMax, instruction, // Tạo định nghĩa dạng (thứ tự = vị trí trong danh sách)
                List.copyOf(blocks), passageRequired, imageRequired, TYPES.size() + 1);
        TYPES.add(t); // Thêm vào danh sách
        BY_CODE.put(code, t); // Thêm vào map
    }

    // Hàm phụ: "1-4,7" -> [1,2,3,4,7]
    // [Luồng] Gọi từ: QuestionTypeCatalog.single() dòng 133, QuestionTypeCatalog.def() dòng 151
    private static List<Integer> expand(String spec) {
        List<Integer> out = new ArrayList<>(); // Kết quả
        for (String part : spec.split(",")) { // Tách theo dấu phẩy
            String[] ab = part.trim().split("-"); // Tách "a-b"
            int a = Integer.parseInt(ab[0].trim()); // Đầu
            int b = ab.length > 1 ? Integer.parseInt(ab[1].trim()) : a; // Cuối (không có thì = đầu)
            for (int i = a; i <= b; i++) out.add(i); // Thêm từng số
        }
        return List.copyOf(out); // Trả danh sách bất biến
    }

    // Tất cả dạng (chỉ đọc)
    // [Luồng] Gọi từ: ContentExamController.questions() dòng 1735, ExamWorkbookParser.resolveTypeCode() dòng 418, PlacementRules.allowed() dòng 80, PracticeService.allSummaries() dòng 117, ProgressService.buildTypeStats() dòng 287, QuestionTypeSeeder.run() dòng 30
    public static List<QuestionTypeDef> all() {
        return Collections.unmodifiableList(TYPES); // trả Collections.unmodifiableList(TYPES)
    }

    // Tra dạng theo mã (không phân biệt hoa thường)
    // [Luồng] Gọi từ: ContentExamController.resolveSkillHint() dòng 573, ExamComposerService.typeOf() dòng 714, ExamImportService.populateQuestionsFromCards() dòng 618, ExamImportService.syncManualCards() dòng 1025, 1046, ExamImportService.resolveQuestionType() dòng 1237, ExamImportService.preserveMediaFromPreviousDraft() dòng 1602 … (+16 nơi khác)
    public static Optional<QuestionTypeDef> byCode(String code) {
        if (code == null) return Optional.empty(); // Null -> rỗng
        return Optional.ofNullable(BY_CODE.get(code.trim().toUpperCase(Locale.ROOT))); // Chuẩn hóa rồi tra
    }

    // Các dạng của 1 track
    // [Luồng] Gọi từ: QuestionTypeCatalog.groupedBySkill() dòng 252, ExamTemplateBuilder.buildFullTemplate() dòng 305
    public static List<QuestionTypeDef> forTrack(Track track) {
        return TYPES.stream().filter(t -> t.track() == track).toList(); // trả kết quả của t.track()
    }

    // Các dạng trắc nghiệm (không phải Viết) của 1 track
    // [Luồng] Gọi từ: QuestionTypeCatalog.mcqCount() dòng 234, ExamComposerService.frame() dòng 250, ExamComposerService.autofillAll() dòng 418, ExamImportValidator.validateGroups() dòng 208, ExamImportValidator.validateStimulus() dòng 251, ExamImportValidator.validateStructure() dòng 518 … (+1 nơi khác)
    public static List<QuestionTypeDef> mcqTypes(Track track) {
        return TYPES.stream().filter(t -> t.track() == track && !t.isWriting()).toList(); // trả kết quả của t.track()
    }

    // Các dạng của track + kỹ năng
    // [Luồng] Gọi từ: ExamImportService.resolveQuestionType() dòng 1239, ExamTemplateBuilder.buildSkillTemplate() dòng 217, ExamWorkbookParser.resolveTypeCode() dòng 417, MiniTestSelector.select() dòng 20, MiniTestSelector.compact() dòng 38, PracticeService.summaries() dòng 90
    public static List<QuestionTypeDef> forTrackAndSkill(Track track, Skill skill) {
        return TYPES.stream().filter(t -> t.track() == track && t.skill() == skill).toList(); // trả kết quả của t.track()
    }

    // Tra mã dạng từ (track, kỹ năng, số câu). Rỗng nếu số câu nằm ngoài phạm vi.
    // [Luồng] Gọi từ: ContentExamController.sourceDetail() dòng 733, 734, ContentExamController.fillManualEntry() dòng 2214, ExamImportService.syncManualCards() dòng 1177, ExamImportService.resolveQuestionType() dòng 1247, ExamImportService.buildAudioMapFromMediaAssets() dòng 1537, ExamImportService.preCheckBulkAudio() dòng 1788 … (+14 nơi khác)
    public static Optional<QuestionTypeDef> resolve(Track track, Skill skill, int no) {
        return TYPES.stream() // Duyệt dạng
                .filter(t -> t.track() == track && t.skill() == skill && t.numbers().contains(no)) // Đúng track, kỹ năng và chứa số câu
                .findFirst();
    }

    // Thứ tự làm bài: TOPIK I = Nghe → Đọc; TOPIK II = Nghe → Viết → Đọc.
    // [Luồng] Gọi từ: QuestionTypeCatalog.section() dòng 228, QuestionTypeCatalog.totalMinutes() dòng 246, ContentExamController.questionTypes() dòng 189, 191, ContentExamController.sectionOrder() dòng 1489, ContentExamController.fillManualEntry() dòng 2015, ExamComposerService.newFullMock() dòng 185 … (+10 nơi khác)
    public static List<Section> sections(Track track) {
        if (track == Track.TOPIK_I) { // TOPIK I
            return List.of( // trả List.of(
                    new Section(Skill.LISTENING, 1, 30, 40), // Nghe câu 1-30, 40 phút
                    new Section(Skill.READING, 31, 70, 60)); // Đọc câu 31-70, 60 phút
        }
        return List.of( // TOPIK II
                new Section(Skill.LISTENING, 1, 50, 60), // Nghe 1-50, 60 phút
                new Section(Skill.WRITING, 51, 54, 50), // Viết 51-54, 50 phút
                new Section(Skill.READING, 1, 50, 70)); // Đọc 1-50, 70 phút
    }

    // Phần thi theo kỹ năng
    // [Luồng] Gọi từ: ContentExamController.fillManualEntry() dòng 2028, ExamImportService.syncManualCards() dòng 1050, ExamImportService.autoMatchAudioFromMediaAssets() dòng 1573, ExamImportService.saveCard() dòng 2605, ExamImportService.learnerBais() dòng 3082, ExamImportService.activate() dòng 3345 … (+3 nơi khác)
    public static Optional<Section> section(Track track, Skill skill) {
        return sections(track).stream().filter(s -> s.skill() == skill).findFirst(); // Tìm trong danh sách phần → QuestionTypeCatalog.sections() dòng 213
    }

    // Tổng số câu trắc nghiệm của track
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public static int mcqCount(Track track) {
        return mcqTypes(track).stream().mapToInt(QuestionTypeDef::requiredCount).sum(); // Cộng số câu cần của các dạng trắc nghiệm → QuestionTypeCatalog.mcqTypes() dòng 193 → QuestionTypeDef.requiredCount() dòng 27
    }

    // Tổng số câu của đề đầy đủ: TOPIK I = 70, TOPIK II = 104 (100 trắc nghiệm + 4 Viết).
    // [Luồng] Gọi từ: ContentExamController.sourceDetail() dòng 692, ExamImportService.createSource() dòng 201
    public static int fullExamCount(Track track) {
        return track == Track.TOPIK_I ? 70 : 104; // trả track == Track.TOPIK_I ? 70 : 104
    }

    // Tổng thời gian làm bài (phút)
    // [Luồng] Gọi từ: LearnerExamService.minutes() dòng 775
    public static int totalMinutes(Track track) {
        return sections(track).stream().mapToInt(Section::minutes).sum(); // Cộng số phút các phần → QuestionTypeCatalog.sections() dòng 213
    }

    // Gom dạng theo kỹ năng (EnumMap giữ thứ tự kỹ năng)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public static Map<Skill, List<QuestionTypeDef>> groupedBySkill(Track track) {
        return forTrack(track).stream().collect(Collectors.groupingBy(QuestionTypeDef::skill, // trả forTrack(track).stream().collect(Collectors.group… → QuestionTypeCatalog.forTrack() dòng 187
                () -> new EnumMap<>(Skill.class), Collectors.toList())); // tiếp câu lệnh của dòng trên
    }
}
