package com.hottopik.service.ai; // gói service gọi AI

import com.fasterxml.jackson.databind.JsonNode; // nút JSON (đọc kết quả AI)
import com.fasterxml.jackson.databind.ObjectMapper; // Jackson
import com.hottopik.dto.WritingSubmissionDTO; // DTO bài viết gửi chấm (điểm, nhận xét, bài mẫu...)
import com.hottopik.dto.WritingSubmissionDTO.CriterionScore; // điểm từng tiêu chí
import com.hottopik.dto.WritingSubmissionDTO.CorrectionAnnotation; // 1 lỗi được đánh dấu trong bài
import com.hottopik.entity.exam.WritingCriterion; // entity tiêu chí chấm Viết (bảng writing_criteria)
import com.hottopik.entity.exam.WritingPrompt; // entity đề Viết (đề, đáp án ㉠/㉡, bài mẫu, biểu đồ)
import org.slf4j.Logger; // ghi log
import org.slf4j.LoggerFactory; // tạo logger
import org.springframework.stereotype.Service; // Spring bean

import java.util.*; // List, Optional, Objects, Collections...
import java.util.regex.Matcher; // kết quả so khớp regex
import java.util.regex.Pattern; // biểu thức chính quy

// ===== AiGradingService: AI CHẤM BÀI VIẾT TOPIK II =====
// Gọi từ WritingSubmissionService.gradeSubmission khi học viên nộp bài Viết (luyện tập / thi); gọi GrokApiClient, lỗi thì chấm theo luật (fallback)
// Dịch vụ AI chấm bài thi kỹ năng Viết TOPIK II (Câu 51, 52, 53, 54)
// theo chuẩn tiêu chí chấm thi của Viện Giáo dục Quốc tế Quốc gia Hàn Quốc (NIIED).
// Lưu ý: Kết quả chấm điểm và nhận xét của AI chỉ mang tính chất tham khảo
// để hỗ trợ học viên định hướng và cải thiện kỹ năng.
@Service // Spring bean, inject vào WritingSubmissionService
public class AiGradingService { // khai báo class

    private static final Logger log = LoggerFactory.getLogger(AiGradingService.class); // logger

    private final GrokApiClient grokClient; // client gọi API Grok
    private final ObjectMapper json; // Jackson đọc JSON trả về

    // Tiêm service tiêu chí chấm Viết (không bắt buộc: test tự khởi tạo AiGradingService thì không có)
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    // Service đọc bảng writing_criteria để dựng barem trong prompt
    private com.hottopik.service.exam.WritingCriterionService criteriaService;

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean AiGradingService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public AiGradingService(GrokApiClient grokClient, ObjectMapper json) { // Spring truyền GrokApiClient và ObjectMapper
        this.grokClient = grokClient; // gán client
        this.json = json; // gán ObjectMapper
    }

    // ===== CHẤM 1 BÀI VIẾT =====
    // Gọi từ WritingSubmissionService; kết quả ghi thẳng vào sub (điểm, nhận xét, tiêu chí, lỗi, bài mẫu)
    // Chấm điểm bài viết của học viên bằng Grok AI theo chuẩn tiêu chí NIIED.
    // Tự động fallback sang Rule-based Evaluator nếu Grok API gặp sự cố.
    public void gradeSubmission(WritingSubmissionDTO sub, WritingPrompt prompt) { // sub = bài viết, prompt = đề Viết
        if (sub == null) return; // không có bài
        int questionNo = sub.getQuestionNo(); // số câu 51..54
        String studentAnswer = Objects.toString(sub.getStudentAnswer(), "").trim(); // bài làm đã trim

        int maxScore = (questionNo == 54) ? 50 : (questionNo == 53 ? 30 : 10); // điểm tối đa: 54 = 50, 53 = 30, 51/52 = 10
        sub.setMaxScore(maxScore); // lưu điểm tối đa

        if (studentAnswer.isBlank()) { // bài trống
            sub.setAiScore(0); // điểm AI = 0
            sub.setTotalScore(0); // tổng điểm = 0
            sub.setOverallFeedback("Bài chưa có nội dung làm bài."); // nhận xét
            sub.setCriteriaScores(createEmptyCriteria(questionNo, maxScore)); // tiêu chí đều 0 (createEmptyCriteria) → AiGradingService.createEmptyCriteria() dòng 481
            return; // dừng
        }

        // Chốt chặn: Nếu bài làm không chứa bất kỳ ký tự tiếng Hàn (Hangul) nào -> Chấm 0đ ngay, không gọi API
        if (!studentAnswer.matches("(?s).*[가-힣]+.*")) { // không có chữ Hàn
            sub.setAiScore(0); // điểm AI = 0
            sub.setTotalScore(0); // tổng = 0
            sub.setOverallFeedback("⚠️ Nội dung bài làm không hợp lệ (không chứa tiếng Hàn). Hệ thống chấm 0 điểm."); // nhận xét bài không hợp lệ
            sub.setCriteriaScores(createEmptyCriteria(questionNo, maxScore)); // tiêu chí đều 0 → AiGradingService.createEmptyCriteria() dòng 481
            sub.setAnnotations(Collections.emptyList()); // không có lỗi đánh dấu
            if (prompt != null && prompt.getModelAnswer() != null && !prompt.getModelAnswer().isBlank()) { // đề có bài mẫu
                sub.setModelAnswer(prompt.getModelAnswer()); // hiện bài mẫu cho học viên
            }
            return; // dừng, không gọi API
        }

        boolean aiSuccess = false; // cờ AI chấm thành công
        if (grokClient.isConfigured()) { // đã cấu hình khoá API → GrokApiClient.isConfigured() dòng 52
            try { // bắt lỗi
                String systemPrompt = buildSystemPrompt(questionNo, prompt); // dựng hướng dẫn chấm theo câu (buildSystemPrompt) → AiGradingService.buildSystemPrompt() dòng 100
                String userMessage = buildUserMessage(questionNo, prompt, studentAnswer); // dựng nội dung đề + bài làm (buildUserMessage) → AiGradingService.buildUserMessage() dòng 187

                Optional<String> responseOpt = grokClient.chatCompletion(systemPrompt, userMessage); // gọi GrokApiClient.chatCompletion() dòng 59
                if (responseOpt.isPresent()) { // có trả lời
                    aiSuccess = parseAiResponse(responseOpt.get(), sub, questionNo, maxScore); // đọc JSON và ghi vào sub (parseAiResponse) → AiGradingService.parseAiResponse() dòng 209
                }
            } catch (Exception ex) { // lỗi khi gọi AI
                log.error("Lỗi AI chấm điểm câu {}: {}", questionNo, ex.getMessage(), ex); // ghi log
            }
        }

        if (!aiSuccess) { // AI không chấm được
            log.info("Sử dụng bộ chấm Fallback theo chuẩn tiêu chí TOPIK cho câu {}", questionNo); // ghi log
            applyFallbackGrading(sub, prompt, questionNo, maxScore, studentAnswer); // chấm theo luật (applyFallbackGrading) → AiGradingService.applyFallbackGrading() dòng 329
        }
    }

    // ===== Hàm phụ: DỰNG HƯỚNG DẪN CHẤM (SYSTEM PROMPT) =====
    // Gọi từ gradeSubmission(); nội dung khác nhau theo câu 51 / 52 / 53 / 54
    private String buildSystemPrompt(int questionNo, WritingPrompt prompt) {
        StringBuilder sb = new StringBuilder(); // bộ dựng chuỗi
        sb.append("Bạn là Giám khảo chấm thi kỹ năng Viết TOPIK II của Viện Giáo dục Quốc tế Quốc gia Hàn Quốc (NIIED).\n"); // vai trò: giám khảo NIIED
        sb.append("NHIỆM VỤ CỐT LÕI:\n"); // nhiệm vụ
        sb.append("1. Tự đọc hiểu ngữ cảnh đề bài, tự suy luận logic/ngữ pháp và CHẤM ĐỘC LẬP bài làm của thí sinh dựa trên năng lực tiếng Hàn thực tế. Không chấm máy móc theo một khuôn mẫu duy nhất.\n"); // chấm độc lập theo năng lực thực tế
        sb.append("2. Tự biên soạn câu/đoạn đáp án tham khảo chuẩn mực, tự nhiên nhất như người bản xứ và sát barem NIIED.\n"); // tự viết đáp án tham khảo
        sb.append("3. Nhận xét bằng tiếng Việt rõ ràng, chỉ rõ lỗi sai ở đâu, tại sao sai và sửa lại thế nào.\n\n"); // nhận xét bằng tiếng Việt

        sb.append("### CHỐT CHẶN KIỂM DUYỆT ĐẦU VÀO (BẮT BUỘC KIỂM TRA TRƯỚC KHI CHẤM):\n"); // chốt chặn đầu vào
        sb.append("- Nếu bài làm KHÔNG phải tiếng Hàn hợp lệ (ví dụ: tiếng Việt, tiếng Anh, từ vô nghĩa như 'haha', 'hihi', ký tự spam 'ㅁㄴㅇㄹ', hoặc sao chép nguyên văn đề bài mà không trả lời): BẮT BUỘC chấm 0 điểm cho tất cả tiêu chí, giải thích thẳng thắn rằng nội dung không hợp lệ/vô nghĩa, và vẫn cung cấp đáp án tham khảo chuẩn để người học rút kinh nghiệm.\n\n"); // bài không phải tiếng Hàn -> 0 điểm

        // Barem chấm lấy từ bảng writing_criteria (Content Manager quản lý tại /content/writing-criteria), không viết cứng trong code
        String criteriaText = criteriaService != null ? criteriaService.promptSection(questionNo) : ""; // đoạn barem của câu (kèm quy tắc chung 53–54) → WritingCriterionService.promptSection() dòng 96
        if (criteriaText.isBlank()) { // chưa có tiêu chí nào trong DB
            sb.append("### TIÊU CHÍ CHẤM CÂU ").append(questionNo).append(" (Tổng ").append(maxScoreOf(questionNo)).append(" điểm):\n"); // tiêu đề → AiGradingService.maxScoreOf() dòng 181
            sb.append("- Chấm theo chuẩn tiêu chí chấm thi TOPIK II của NIIED cho câu này.\n"); // chỉ dẫn chung khi thiếu dữ liệu
        } else { // có tiêu chí
            sb.append(criteriaText); // barem từ DB
            sb.append("- Các dòng bắt đầu bằng \"Ví dụ (đề mẫu ...)\" chỉ minh họa cho đề mẫu trong tài liệu: áp dụng tinh thần tiêu chí cho đề đang chấm, không bắt buộc bài làm trùng nội dung ví dụ.\n"); // lưu ý về ví dụ
        }
        sb.append("- totalScore phải bằng tổng điểm các tiêu chí trong criteriaScores và không vượt quá ").append(maxScoreOf(questionNo)).append(" điểm.\n"); // ràng buộc tổng điểm → AiGradingService.maxScoreOf() dòng 181

        sb.append("\n### ĐỊNH DẠNG ĐẦU RA BẮT BUỘC:\n"); // định dạng đầu ra
        sb.append("Trả về DUY NHẤT 1 object JSON hợp lệ (không bọc markdown ```json, không thêm lời dẫn bên ngoài), tuân thủ schema sau:\n"); // chỉ trả 1 object JSON
        sb.append("{\n"); // mở JSON
        sb.append("  \"totalScore\": <tổng điểm số nguyên>,\n"); // trường totalScore

        if (questionNo <= 52) { // câu 51–52
            appendCriteriaSchema(sb, questionNo); // mảng criteriaScores theo tiêu chí tính điểm trong DB (appendCriteriaSchema) → AiGradingService.appendCriteriaSchema() dòng 155
            sb.append("  \"overallFeedback\": \"📖 1. TÓM TẮT NGỮ CẢNH ĐỀ:\\n<Dịch toàn bộ ý đoạn văn tiếng Hàn sang tiếng Việt để người học nắm ngữ cảnh>\\n\\n🔍 2. NHẬN XÉT CHI TIẾT BÀI LÀM:\\n- Chỗ trống ㉠ (<điểm>/5đ): <Phân tích rõ bài làm của học viên về nghĩa, ngữ pháp và đuôi câu đúng/sai ở đâu>\\n- Chỗ trống ㉡ (<điểm>/5đ): <Phân tích rõ bài làm của học viên về nghĩa, ngữ pháp và đuôi câu đúng/sai ở đâu>\\n\\n💡 3. ĐÁP ÁN THAM KHẢO CHUẨN:\\n- ㉠: <Đáp án chuẩn 1> (hoặc: <Đáp án chuẩn 2>) — <Giải thích ngắn cấu trúc ngữ pháp được dùng>\\n- ㉡: <Đáp án chuẩn 1> (hoặc: <Đáp án chuẩn 2>) — <Giải thích ngắn cấu trúc ngữ pháp được dùng>\\n\\n🎯 4. GỢI Ý CẢI THIỆN:\\n<1-2 lời khuyên cụ thể giúp tránh lỗi vừa mắc phải>\",\n"); // mẫu nhận xét 4 phần
            sb.append("  \"suggestedModelSentence\": \"㉠ <Đáp án chuẩn nhất cho ㉠> / ㉡ <Đáp án chuẩn nhất cho ㉡>\",\n"); // đáp án mẫu
        } else { // câu 53–54
            appendCriteriaSchema(sb, questionNo); // mảng criteriaScores theo tiêu chí tính điểm trong DB (appendCriteriaSchema) → AiGradingService.appendCriteriaSchema() dòng 155
            sb.append("  \"overallFeedback\": \"📋 1. ĐÁNH GIÁ TỔNG QUAN:\\n<Nhận xét tổng thể về mức độ đáp ứng yêu cầu đề, bố cục và dung lượng chữ>\\n\\n✅ 2. ĐIỂM MẠNH:\\n<Chỉ ra điểm tốt về ý tưởng, cấu trúc câu hay, từ vựng hoặc người học đã đạt được>\\n\\n🔍 3. CÁC LỖI CẦN KHẮC PHỤC:\\n<Liệt kê rõ các lỗi về ngữ pháp, từ vựng, văn phong, thiếu từ nối, sai thể văn (-다/-습니다) kèm cách sửa diễn đạt tự nhiên>\\n\\n🎯 4. HƯỚNG DẪN NÂNG ĐIỂM:\\n<Gợi ý cấu trúc ngữ pháp/từ vựng cao cấp phù hợp với chủ đề đề này để nâng điểm>\",\n"); // mẫu nhận xét 4 phần
            sb.append("  \"suggestedModelSentence\": \"<Một đoạn mẫu hoàn chỉnh chuẩn NIIED bằng tiếng Hàn đúng thể văn và số chữ quy định của câu ").append(questionNo).append(">\",\n"); // đoạn văn mẫu
        }

        sb.append("  \"annotations\": [\n"); // mảng lỗi đánh dấu
        sb.append("    {\n"); // mở object lỗi
        sb.append("      \"phrase\": \"<trích dẫn chính xác cụm từ sai trong bài làm của học viên, để rỗng [] nếu bài đúng hoàn toàn hoặc vô nghĩa>\",\n"); // cụm từ sai
        sb.append("      \"kind\": \"grammar | vocab | spelling | style\",\n"); // loại lỗi
        sb.append("      \"kindLabel\": \"Ngữ pháp | Từ vựng | Chính tả | Văn phong\",\n"); // nhãn loại lỗi
        sb.append("      \"fix\": \"<cách sửa đúng bằng tiếng Hàn>\",\n"); // cách sửa
        sb.append("      \"note\": \"<giải thích ngắn gọn bằng tiếng Việt>\",\n"); // giải thích
        sb.append("      \"color\": \"#EF4444 | #F59E0B | #3B82F6\"\n"); // màu đánh dấu
        sb.append("    }\n"); // đóng object
        sb.append("  ]\n"); // đóng mảng
        sb.append("}\n"); // đóng JSON

        return sb.toString(); // trả chuỗi hướng dẫn
    }

    // ===== Hàm phụ: KHUNG MẢNG criteriaScores TRONG PROMPT =====
    // Tên và điểm tối đa lấy từ tiêu chí tính điểm trong DB; câu chưa có tiêu chí thì dùng khung mặc định (createEmptyCriteria)
    // [Luồng] Gọi từ: AiGradingService.buildSystemPrompt() dòng 128, 132
    private void appendCriteriaSchema(StringBuilder sb, int questionNo) {
        List<CriterionScore> schema = criteriaSchema(questionNo); // danh sách tên + điểm tối đa → AiGradingService.criteriaSchema() dòng 169
        sb.append("  \"criteriaScores\": [\n"); // mở mảng tiêu chí
        for (int i = 0; i < schema.size(); i++) { // từng tiêu chí
            CriterionScore c = schema.get(i); // tiêu chí thứ i
            String name = c.getName().replace("\"", "'"); // tên, đổi dấu " để JSON mẫu hợp lệ
            sb.append("    {\"name\": \"").append(name).append("\", \"score\": <0~").append(c.getMax()) // tên + khoảng điểm
              .append(">, \"max\": ").append(c.getMax()).append("}").append(i < schema.size() - 1 ? "," : "").append("\n"); // điểm tối đa
        }
        sb.append("  ],\n"); // đóng mảng
    }

    // Hàm phụ: tiêu chí tính điểm của câu từ DB (điểm 0), không có thì khung mặc định theo chuẩn TOPIK
    // [Luồng] Gọi từ: AiGradingService.appendCriteriaSchema() dòng 156
    private List<CriterionScore> criteriaSchema(int questionNo) {
        List<CriterionScore> list = new ArrayList<>(); // kết quả
        if (criteriaService != null) { // có service tiêu chí
            for (WritingCriterion c : criteriaService.scoredCriteria(questionNo)) { // tiêu chí tính điểm → WritingCriterionService.scoredCriteria() dòng 118
                list.add(new CriterionScore(c.getTitle(), 0, c.getMaxScore())); // tên + điểm tối đa
            }
        }
        return list.isEmpty() ? createEmptyCriteria(questionNo, maxScoreOf(questionNo)) : list; // rỗng -> mặc định → AiGradingService.createEmptyCriteria() dòng 481 → AiGradingService.maxScoreOf() dòng 181
    }

    // Hàm phụ: điểm tối đa của câu theo chuẩn TOPIK II (54 = 50, 53 = 30, 51/52 = 10)
    // [Luồng] Gọi từ: AiGradingService.buildSystemPrompt() dòng 114, 120, AiGradingService.criteriaSchema() dòng 176
    private static int maxScoreOf(int questionNo) {
        return (questionNo == 54) ? 50 : (questionNo == 53 ? 30 : 10); // theo câu
    }

    // ===== Hàm phụ: DỰNG NỘI DUNG GỬI AI (ĐỀ + BÀI LÀM) =====
    // Gọi từ gradeSubmission()
    private String buildUserMessage(int questionNo, WritingPrompt prompt, String studentAnswer) {
        StringBuilder sb = new StringBuilder(); // bộ dựng chuỗi
        sb.append("=== ĐỀ BÀI CÂU ").append(questionNo).append(" ===\n"); // tiêu đề đề bài
        if (prompt != null) { // có đề
            sb.append(Objects.toString(prompt.getPromptKo(), "")).append("\n"); // nội dung đề
            if (prompt.getChartJson() != null && !prompt.getChartJson().isBlank()) { // có dữ liệu biểu đồ
                sb.append("\n[Dữ liệu biểu đồ / Gợi ý đề bài]:\n").append(prompt.getChartJson()).append("\n"); // thêm biểu đồ
            }
            if (prompt.getModelAnswer() != null && !prompt.getModelAnswer().isBlank()) { // có bài mẫu
                sb.append("\n[Đáp án gợi ý của đề]:\n").append(prompt.getModelAnswer()).append("\n"); // thêm bài mẫu
            }
            if (prompt.getKeys1() != null) sb.append("[Gợi ý ㉠]: ").append(prompt.getKeys1()).append("\n"); // gợi ý đáp án ㉠
            if (prompt.getKeys2() != null) sb.append("[Gợi ý ㉡]: ").append(prompt.getKeys2()).append("\n"); // gợi ý đáp án ㉡
        }
        sb.append("\n=== BÀI LÀM CỦA THÍ SINH ===\n"); // tiêu đề bài làm
        sb.append(studentAnswer).append("\n\n"); // bài làm của học viên
        sb.append("Hãy phân tích độc lập ngữ cảnh đề bài, đánh giá chi tiết bài làm của thí sinh, tự biên soạn đáp án tham khảo chuẩn xác và xuất ra JSON đúng định dạng."); // yêu cầu xuất JSON
        return sb.toString(); // trả chuỗi
    }

    // ===== Hàm phụ: ĐỌC KẾT QUẢ AI VÀ GHI VÀO BÀI =====
    // Gọi từ gradeSubmission(); trả true nếu đọc được điểm
    private boolean parseAiResponse(String rawResponse, WritingSubmissionDTO sub, int questionNo, int maxScore) {
        try { // bắt lỗi JSON
            String jsonStr = extractJsonString(rawResponse); // cắt phần JSON (extractJsonString) → AiGradingService.extractJsonString() dòng 297
            JsonNode root = json.readTree(jsonStr); // đọc JSON

            int totalScore = root.path("totalScore").asInt(-1); // tổng điểm
            if (totalScore < 0) totalScore = root.path("aiScore").asInt(0); // không có thì đọc aiScore
            totalScore = Math.max(0, Math.min(maxScore, totalScore)); // kẹp trong 0..maxScore

            sub.setAiScore(totalScore); // điểm AI
            sub.setTotalScore(totalScore); // tổng điểm

            String feedback = root.path("overallFeedback").asText(""); // nhận xét
            sub.setOverallFeedback(feedback); // lưu nhận xét chung
            sub.setAiFeedback(feedback); // lưu nhận xét AI

            String modelSentence = root.path("suggestedModelSentence").asText(); // bài mẫu AI đề xuất
            if (modelSentence != null && !modelSentence.isBlank()) { // có
                sub.setModelAnswer(modelSentence); // lưu bài mẫu
            }

            // Criteria
            List<CriterionScore> criteria = new ArrayList<>(); // danh sách tiêu chí
            JsonNode critArray = root.path("criteriaScores"); // mảng tiêu chí
            if (critArray.isArray() && !critArray.isEmpty()) { // có tiêu chí
                for (JsonNode cNode : critArray) { // duyệt
                    String name = cNode.path("name").asText("Tiêu chí"); // tên
                    int score = cNode.path("score").asInt(0); // điểm
                    int max = cNode.path("max").asInt(10); // điểm tối đa
                    criteria.add(new CriterionScore(name, Math.max(0, Math.min(max, score)), max)); // thêm (kẹp điểm 0..max)
                }
            } else { // trường hợp còn lại
                criteria = createEmptyCriteria(questionNo, maxScore); // AI không trả tiêu chí: tạo tiêu chí 0 → AiGradingService.createEmptyCriteria() dòng 481
            }
            sub.setCriteriaScores(criteria); // lưu tiêu chí

            // Annotations
            List<CorrectionAnnotation> annotations = new ArrayList<>(); // danh sách lỗi
            JsonNode annoArray = root.path("annotations"); // mảng lỗi
            if (annoArray.isArray()) { // là mảng
                for (JsonNode aNode : annoArray) { // duyệt
                    String phrase = aNode.path("phrase").asText(); // cụm từ sai
                    String kind = aNode.path("kind").asText("grammar"); // loại lỗi
                    String kindLabel = aNode.path("kindLabel").asText("Ngữ pháp"); // nhãn loại
                    String fix = aNode.path("fix").asText(); // cách sửa
                    String note = aNode.path("note").asText(); // giải thích
                    String color = aNode.path("color").asText("#EF4444"); // màu

                    if (phrase != null && !phrase.isBlank()) { // có cụm từ
                        annotations.add(new CorrectionAnnotation(phrase, kind, kindLabel, fix, note, color)); // thêm lỗi
                    }
                }
            }
            sub.setAnnotations(annotations); // lưu lỗi
            return true; // thành công
        } catch (Exception ex) { // JSON hỏng
            log.warn("Lỗi khi đọc cây JSON từ AI: {}. Thử trích xuất dự phòng...", ex.getMessage()); // ghi log
            try { // thử đọc bằng regex
                Pattern scorePattern = Pattern.compile("\"(?:totalScore|aiScore)\"\\s*:\\s*(\\d+)"); // regex tìm điểm
                Matcher m = scorePattern.matcher(rawResponse); // so khớp
                if (m.find()) { // tìm thấy điểm
                    int total = Math.max(0, Math.min(maxScore, Integer.parseInt(m.group(1)))); // kẹp điểm
                    sub.setAiScore(total); // điểm AI
                    sub.setTotalScore(total); // tổng điểm

                    Pattern fbPattern = Pattern.compile("\"overallFeedback\"\\s*:\\s*\"([\\s\\S]*?)(?:\"\\s*,|\\\"\\s*\\}|$)", Pattern.MULTILINE); // regex tìm nhận xét
                    Matcher mFb = fbPattern.matcher(rawResponse); // so khớp
                    if (mFb.find()) { // tìm thấy
                        String fb = mFb.group(1).replace("\\n", "\n").replace("\\\"", "\""); // bỏ ký tự escape
                        sub.setOverallFeedback(fb); // nhận xét chung
                        sub.setAiFeedback(fb); // nhận xét AI
                    }
                    List<CriterionScore> crit = createEmptyCriteria(questionNo, maxScore); // tiêu chí 0 → AiGradingService.createEmptyCriteria() dòng 481
                    if (questionNo <= 52 && crit.size() == 2) { // câu 51–52
                        crit.get(0).setScore(total >= 5 ? 5 : total); // chia điểm cho ㉠
                        crit.get(1).setScore(total >= 10 ? 5 : Math.max(0, total - crit.get(0).getScore())); // phần còn lại cho ㉡
                    }
                    sub.setCriteriaScores(crit); // lưu tiêu chí
                    sub.setAnnotations(Collections.emptyList()); // không có lỗi đánh dấu
                    return true; // thành công
                }
            } catch (Exception ignored) {} // lỗi thì bỏ
            return false; // thất bại -> dùng fallback
        }
    }

    // Hàm phụ: cắt phần JSON ra khỏi câu trả lời AI (bỏ ```json, lời dẫn)
    // [Luồng] Gọi từ: AiGradingService.parseAiResponse() dòng 211
    private String extractJsonString(String raw) {
        if (raw == null) return "{}"; // null -> {}
        String trimmed = raw.trim(); // trim
        if (trimmed.startsWith("```json")) { // mở đầu ```json
            trimmed = trimmed.substring(7); // bỏ
        } else if (trimmed.startsWith("```")) { // mở đầu ```
            trimmed = trimmed.substring(3); // bỏ
        }
        if (trimmed.endsWith("```")) { // kết thúc ```
            trimmed = trimmed.substring(0, trimmed.length() - 3); // bỏ
        }
        trimmed = trimmed.trim(); // trim

        int firstBrace = trimmed.indexOf('{'); // dấu { đầu
        int lastBrace = trimmed.lastIndexOf('}'); // dấu } cuối
        if (firstBrace != -1 && lastBrace > firstBrace) { // có cặp ngoặc
            return trimmed.substring(firstBrace, lastBrace + 1); // cắt JSON
        }
        if (firstBrace != -1) { // chỉ có ngoặc mở (bị cắt cụt)
            String partial = trimmed.substring(firstBrace); // phần sau ngoặc
            if (!partial.endsWith("}")) { // chưa đóng
                partial += "\"}"; // thêm "} để đóng
            }
            return partial; // trả
        }
        return trimmed; // không có JSON
    }

    // ===== Hàm phụ: CHẤM THEO LUẬT (KHI AI LỖI) =====
    // Gọi từ gradeSubmission()
    // Bộ chấm Rule-based Fallback khi chưa có mạng hoặc API key chưa kích hoạt.
    // Đảm bảo hệ thống luôn trả về kết quả chuẩn NIIED cho học viên.
    private void applyFallbackGrading(WritingSubmissionDTO sub, WritingPrompt prompt, int questionNo, int maxScore, String answer) { // answer = bài làm
        // Kiểm tra lại Hangul phòng trường hợp gọi trực tiếp fallback
        if (!answer.matches("(?s).*[가-힣]+.*")) { // không có chữ Hàn
            sub.setAiScore(0); // điểm 0
            sub.setTotalScore(0); // tổng 0
            sub.setOverallFeedback("⚠️ Nội dung bài làm không hợp lệ (không chứa tiếng Hàn). Hệ thống chấm 0 điểm."); // nhận xét
            sub.setCriteriaScores(createEmptyCriteria(questionNo, maxScore)); // tiêu chí 0 → AiGradingService.createEmptyCriteria() dòng 481
            sub.setAnnotations(Collections.emptyList()); // không có lỗi
            return; // dừng
        }

        if (questionNo <= 52) { // câu 51–52
            String k1 = prompt != null && prompt.getKeys1() != null ? prompt.getKeys1() : ""; // đáp án ㉠ của đề
            String k2 = prompt != null && prompt.getKeys2() != null ? prompt.getKeys2() : ""; // đáp án ㉡ của đề
            String model = prompt != null && prompt.getModelAnswer() != null ? prompt.getModelAnswer() : ""; // bài mẫu của đề

            String ans1 = ""; // bài làm ㉠
            String ans2 = ""; // bài làm ㉡
            for (String line : answer.split("\\r?\\n")) { // tách từng dòng
                String trimmed = line.trim(); // trim
                if (trimmed.startsWith("㉠")) { // dòng bắt đầu ㉠
                    ans1 = trimmed.substring(1).trim(); // lấy phần sau ㉠
                } else if (trimmed.startsWith("㉡")) { // dòng bắt đầu ㉡
                    ans2 = trimmed.substring(1).trim(); // lấy phần sau ㉡
                } else if (ans1.isEmpty()) { // chưa có ㉠
                    ans1 = trimmed; // dòng đầu là ㉠
                } else if (ans2.isEmpty()) { // chưa có ㉡
                    ans2 = trimmed; // dòng sau là ㉡
                }
            }

            boolean valid1 = ans1.matches("(?s).*[가-힣]+.*"); // ㉠ có chữ Hàn
            boolean valid2 = ans2.matches("(?s).*[가-힣]+.*"); // ㉡ có chữ Hàn

            int s1 = !valid1 ? 0 : (isMatchingKey(ans1, k1, model) ? 5 : 3); // điểm ㉠: khớp đáp án 5, không khớp 3, không hợp lệ 0 → AiGradingService.isMatchingKey() dòng 460
            int s2 = !valid2 ? 0 : (isMatchingKey(ans2, k2, model) ? 5 : 3); // điểm ㉡ → AiGradingService.isMatchingKey() dòng 460
            int total = s1 + s2; // tổng

            sub.setAiScore(total); // điểm AI
            sub.setTotalScore(total); // tổng điểm

            List<CriterionScore> crit = new ArrayList<>(); // tiêu chí
            crit.add(new CriterionScore("Chỗ trống ㉠", s1, 5)); // ㉠
            crit.add(new CriterionScore("Chỗ trống ㉡", s2, 5)); // ㉡
            sub.setCriteriaScores(crit); // lưu tiêu chí

            String note1 = (s1 == 5) ? "Đúng ngữ cảnh và thể câu chuẩn TOPIK." // nhận xét ㉠
                    : (s1 == 0 ? "Chưa điền nội dung tiếng Hàn hợp lệ." // không hợp lệ
                    : "Có ý liên quan nhưng cần hoàn thiện ngữ pháp và đuôi câu chuẩn hơn."); // chưa chuẩn
            String note2 = (s2 == 5) ? "Đúng ngữ cảnh và thể câu chuẩn TOPIK." // nhận xét ㉡
                    : (s2 == 0 ? "Chưa điền nội dung tiếng Hàn hợp lệ." // không hợp lệ
                    : "Có ý liên quan nhưng cần hoàn thiện ngữ pháp và đuôi câu chuẩn hơn."); // chưa chuẩn

            StringBuilder fb = new StringBuilder(); // nhận xét 4 phần
            fb.append("📖 1. NGỮ CẢNH ĐỀ BÀI:\n") // phần 1
              .append(prompt != null && prompt.getPromptKo() != null ? prompt.getPromptKo().replace("\n", " ") : "Đề bài câu " + questionNo) // ngữ cảnh đề
              .append("\n\n🔍 2. PHÂN TÍCH ĐÁP ÁN:\n") // phần 2
              .append("- Ý ㉠ (").append(s1).append("/5đ): ").append(note1) // ý ㉠
              .append("\n- Ý ㉡ (").append(s2).append("/5đ): ").append(note2) // ý ㉡
              .append("\n\n💡 3. ĐÁP ÁN THAM KHẢO:\n").append(!model.isBlank() ? model : (!k1.isBlank() ? "㉠ " + k1 + "\n㉡ " + k2 : "Tham khảo đáp án chuẩn TOPIK.")) // đáp án tham khảo
              .append("\n\n🎯 4. LỜI KHUYÊN:\n") // phần 4
              .append(questionNo == 51 ? "Sử dụng đuôi kính ngữ trang trọng (-습니다/습니까, -십시오, -바랍니다)." // lời khuyên câu 51
                                       : "Sử dụng thể văn viết khách quan (-ㄴ/는다, -다) và từ nối logic."); // lời khuyên câu 52

            sub.setOverallFeedback(fb.toString()); // nhận xét chung
            sub.setAiFeedback(fb.toString()); // nhận xét AI
            sub.setAnnotations(Collections.emptyList()); // không có lỗi
            if (!model.isBlank()) { // có bài mẫu
                sub.setModelAnswer(model); // lưu bài mẫu
            }
        } else if (questionNo == 53) { // câu 53
            int charCount = answer.length(); // số ký tự
            int scoreContent = (charCount >= 200 && charCount <= 350) ? 6 : (charCount >= 100 ? 4 : 2); // điểm nội dung theo độ dài
            boolean hasConnectors = answer.contains("첫째") || answer.contains("반면에") || answer.contains("이와 같이") // có từ nối
                    || answer.contains("따라서") || answer.contains("그 결과") || answer.contains("먼저"); // các từ nối khác
            int scoreStructure = hasConnectors ? 6 : 4; // điểm cấu trúc

            boolean correctEndings = answer.endsWith("다.") || answer.contains("ㄴ다.") || answer.contains("는다."); // đuôi văn viết -다
            boolean usedHonorifics = answer.contains("습니다") || answer.contains("습니까") || answer.contains("해요"); // dùng kính ngữ
            int rawLang = 6; // điểm ngôn ngữ gốc
            if (usedHonorifics) rawLang -= 3; // kính ngữ trừ 3
            if (!correctEndings) rawLang -= 1; // sai đuôi trừ 1
            int scoreLang = Math.max(0, Math.min(16, rawLang * 2)); // nhân đôi, kẹp 0..16

            int total = scoreContent + scoreStructure + scoreLang; // tổng
            sub.setAiScore(total); // điểm AI
            sub.setTotalScore(total); // tổng điểm

            List<CriterionScore> crit = new ArrayList<>(); // tiêu chí
            crit.add(new CriterionScore("Nội dung / Thực hiện yêu cầu", scoreContent, 7)); // nội dung
            crit.add(new CriterionScore("Triển khai bài viết / Cấu trúc", scoreStructure, 7)); // cấu trúc
            crit.add(new CriterionScore("Sử dụng ngôn ngữ (x2)", scoreLang, 16)); // ngôn ngữ
            sub.setCriteriaScores(crit); // lưu tiêu chí

            sub.setOverallFeedback("Bài viết đạt " + total + "/30 điểm (Độ dài: " + charCount + " ký tự). " // nhận xét
                    + (usedHonorifics ? "Lưu ý: Câu 53 tuyệt đối không dùng đuôi kính ngữ -습니다/아요, phải dùng thể văn viết (-ㄴ/는다, -다). " : "") // cảnh báo kính ngữ
                    + (charCount < 200 ? "Độ dài chưa đạt mức tối thiểu 200 ký tự. " : "") // cảnh báo độ dài
                    + "Cần duy trì việc liên kết câu bằng các từ nối logic để đạt điểm tối đa."); // lời khuyên
            sub.setAiFeedback(sub.getOverallFeedback()); // nhận xét AI
            sub.setAnnotations(Collections.emptyList()); // không có lỗi
        } else { // câu 54
            int charCount = answer.length(); // số ký tự
            int scoreContent = (charCount >= 550 && charCount <= 750) ? 10 : (charCount >= 300 ? 7 : 3); // điểm nội dung theo độ dài
            boolean has3Paragraphs = answer.split("\\n+").length >= 3; // có ít nhất 3 đoạn
            int scoreStructure = has3Paragraphs ? 10 : 6; // điểm cấu trúc

            boolean usedHonorifics = answer.contains("습니다") || answer.contains("습니까") || answer.contains("해요"); // dùng kính ngữ
            int rawLang = 9; // điểm ngôn ngữ gốc
            if (usedHonorifics) rawLang -= 4; // kính ngữ trừ 4
            int scoreLang = Math.max(0, Math.min(26, rawLang * 2)); // nhân đôi, kẹp 0..26

            int total = scoreContent + scoreStructure + scoreLang; // tổng
            sub.setAiScore(total); // điểm AI
            sub.setTotalScore(total); // tổng điểm

            List<CriterionScore> crit = new ArrayList<>(); // tiêu chí
            crit.add(new CriterionScore("Nội dung / Thực hiện yêu cầu", scoreContent, 12)); // nội dung
            crit.add(new CriterionScore("Triển khai bài viết / Cấu trúc", scoreStructure, 12)); // cấu trúc
            crit.add(new CriterionScore("Sử dụng ngôn ngữ (x2)", scoreLang, 26)); // ngôn ngữ
            sub.setCriteriaScores(crit); // lưu tiêu chí

            sub.setOverallFeedback("Bài viết nghị luận đạt " + total + "/50 điểm (Độ dài: " + charCount + " ký tự). " // nhận xét
                    + (has3Paragraphs ? "Bố cục đã phân định các đoạn tương đối rõ ràng. " : "Cần phân định rõ 3 phần Mở bài - Thân bài - Kết bài. ") // bố cục
                    + (usedHonorifics ? "Chú ý: Bài nghị luận câu 54 bắt buộc viết thể văn viết (-ㄴ/는다, -다). " : "") // cảnh báo kính ngữ
                    + "Hãy trau chuốt thêm các cặp cấu trúc ngữ pháp cao cấp và từ vựng chuyên đề."); // lời khuyên
            sub.setAiFeedback(sub.getOverallFeedback()); // nhận xét AI
            sub.setAnnotations(Collections.emptyList()); // không có lỗi
        }
    }

    // Hàm phụ: bài làm có khớp đáp án / bài mẫu không. Gọi từ applyFallbackGrading()
    private boolean isMatchingKey(String studentAns, String keys, String modelAnswer) {
        if (studentAns == null || studentAns.isBlank()) return false; // bài trống
        String cleanAns = studentAns.replaceAll("[\\s,.?!~㉠㉡()]", "").toLowerCase(); // bỏ khoảng trắng, dấu câu, ㉠㉡
        if (cleanAns.isBlank()) return false; // rỗng

        String combined = (keys + " " + modelAnswer).replaceAll("[\\s,.?!~㉠㉡()]", "").toLowerCase(); // gộp đáp án + bài mẫu đã làm sạch
        if (combined.contains(cleanAns)) return true; // chứa bài làm thì khớp

        if (keys != null) { // có đáp án
            for (String k : keys.split("[/|,]")) { // tách các đáp án chấp nhận
                String cleanK = k.replaceAll("[\\s,.?!~㉠㉡()]", "").toLowerCase(); // làm sạch
                if (!cleanK.isBlank() && (cleanAns.contains(cleanK) || cleanK.contains(cleanAns))) { // chứa nhau thì khớp
                    return true; // khớp
                }
            }
        }
        return false; // không khớp
    }

    // Hàm phụ: danh sách tiêu chí với điểm 0 theo câu
    // [Luồng] Gọi từ: AiGradingService.gradeSubmission() dòng 60, 69, AiGradingService.criteriaSchema() dòng 176, AiGradingService.parseAiResponse() dòng 241, 281, AiGradingService.applyFallbackGrading() dòng 335
    private List<CriterionScore> createEmptyCriteria(int questionNo, int maxScore) {
        List<CriterionScore> list = new ArrayList<>(); // kết quả
        if (questionNo <= 52) { // câu 51–52
            list.add(new CriterionScore("Chỗ trống ㉠", 0, 5)); // ㉠ tối đa 5
            list.add(new CriterionScore("Chỗ trống ㉡", 0, 5)); // ㉡ tối đa 5
        } else if (questionNo == 53) { // câu 53
            list.add(new CriterionScore("Nội dung / Thực hiện yêu cầu", 0, 7)); // nội dung 7
            list.add(new CriterionScore("Triển khai bài viết / Cấu trúc", 0, 7)); // cấu trúc 7
            list.add(new CriterionScore("Sử dụng ngôn ngữ (x2)", 0, 16)); // ngôn ngữ 16
        } else { // câu 54
            list.add(new CriterionScore("Nội dung / Thực hiện yêu cầu", 0, 12)); // nội dung 12
            list.add(new CriterionScore("Triển khai bài viết / Cấu trúc", 0, 12)); // cấu trúc 12
            list.add(new CriterionScore("Sử dụng ngôn ngữ (x2)", 0, 26)); // ngôn ngữ 26
        }
        return list; // trả danh sách
    }
}
