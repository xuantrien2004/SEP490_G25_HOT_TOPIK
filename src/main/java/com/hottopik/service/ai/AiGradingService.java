package com.hottopik.service.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hottopik.dto.WritingSubmissionDTO;
import com.hottopik.dto.WritingSubmissionDTO.CriterionScore;
import com.hottopik.dto.WritingSubmissionDTO.CorrectionAnnotation;
import com.hottopik.entity.exam.WritingPrompt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dịch vụ AI chấm bài thi kỹ năng Viết TOPIK II (Câu 51, 52, 53, 54)
 * theo chuẩn tiêu chí chấm thi của Viện Giáo dục Quốc tế Quốc gia Hàn Quốc (NIIED).
 * 
 * Lưu ý: Kết quả chấm điểm và nhận xét của AI chỉ mang tính chất tham khảo
 * để hỗ trợ học viên định hướng và cải thiện kỹ năng.
 */
@Service
public class AiGradingService {

    private static final Logger log = LoggerFactory.getLogger(AiGradingService.class);

    private final GrokApiClient grokClient;
    private final ObjectMapper json;

    public AiGradingService(GrokApiClient grokClient, ObjectMapper json) {
        this.grokClient = grokClient;
        this.json = json;
    }

    /**
     * Chấm điểm bài viết của học viên bằng Grok AI theo chuẩn tiêu chí NIIED.
     * Tự động fallback sang Rule-based Evaluator nếu Grok API gặp sự cố.
     */
    public void gradeSubmission(WritingSubmissionDTO sub, WritingPrompt prompt) {
        if (sub == null) return;
        int questionNo = sub.getQuestionNo();
        String studentAnswer = Objects.toString(sub.getStudentAnswer(), "").trim();

        int maxScore = (questionNo == 54) ? 50 : (questionNo == 53 ? 30 : 10);
        sub.setMaxScore(maxScore);

        if (studentAnswer.isBlank()) {
            sub.setAiScore(0);
            sub.setTotalScore(0);
            sub.setOverallFeedback("Bài chưa có nội dung làm bài.");
            sub.setCriteriaScores(createEmptyCriteria(questionNo, maxScore));
            return;
        }

        // Chốt chặn: Nếu bài làm không chứa bất kỳ ký tự tiếng Hàn (Hangul) nào -> Chấm 0đ ngay, không gọi API
        if (!studentAnswer.matches("(?s).*[가-힣]+.*")) {
            sub.setAiScore(0);
            sub.setTotalScore(0);
            sub.setOverallFeedback("⚠️ Nội dung bài làm không hợp lệ (không chứa tiếng Hàn). Hệ thống chấm 0 điểm.");
            sub.setCriteriaScores(createEmptyCriteria(questionNo, maxScore));
            sub.setAnnotations(Collections.emptyList());
            if (prompt != null && prompt.getModelAnswer() != null && !prompt.getModelAnswer().isBlank()) {
                sub.setModelAnswer(prompt.getModelAnswer());
            }
            return;
        }

        boolean aiSuccess = false;
        if (grokClient.isConfigured()) {
            try {
                String systemPrompt = buildSystemPrompt(questionNo, prompt);
                String userMessage = buildUserMessage(questionNo, prompt, studentAnswer);

                Optional<String> responseOpt = grokClient.chatCompletion(systemPrompt, userMessage);
                if (responseOpt.isPresent()) {
                    aiSuccess = parseAiResponse(responseOpt.get(), sub, questionNo, maxScore);
                }
            } catch (Exception ex) {
                log.error("Lỗi AI chấm điểm câu {}: {}", questionNo, ex.getMessage(), ex);
            }
        }

        if (!aiSuccess) {
            log.info("Sử dụng bộ chấm Fallback theo chuẩn tiêu chí TOPIK cho câu {}", questionNo);
            applyFallbackGrading(sub, prompt, questionNo, maxScore, studentAnswer);
        }
    }

    private String buildSystemPrompt(int questionNo, WritingPrompt prompt) {
        StringBuilder sb = new StringBuilder();
        sb.append("Bạn là Giám khảo chấm thi kỹ năng Viết TOPIK II của Viện Giáo dục Quốc tế Quốc gia Hàn Quốc (NIIED).\n");
        sb.append("NHIỆM VỤ CỐT LÕI:\n");
        sb.append("1. Tự đọc hiểu ngữ cảnh đề bài, tự suy luận logic/ngữ pháp và CHẤM ĐỘC LẬP bài làm của thí sinh dựa trên năng lực tiếng Hàn thực tế. Không chấm máy móc theo một khuôn mẫu duy nhất.\n");
        sb.append("2. Tự biên soạn câu/đoạn đáp án tham khảo chuẩn mực, tự nhiên nhất như người bản xứ và sát barem NIIED.\n");
        sb.append("3. Nhận xét bằng tiếng Việt rõ ràng, chỉ rõ lỗi sai ở đâu, tại sao sai và sửa lại thế nào.\n\n");

        sb.append("### CHỐT CHẶN KIỂM DUYỆT ĐẦU VÀO (BẮT BUỘC KIỂM TRA TRƯỚC KHI CHẤM):\n");
        sb.append("- Nếu bài làm KHÔNG phải tiếng Hàn hợp lệ (ví dụ: tiếng Việt, tiếng Anh, từ vô nghĩa như 'haha', 'hihi', ký tự spam 'ㅁㄴㅇㄹ', hoặc sao chép nguyên văn đề bài mà không trả lời): BẮT BUỘC chấm 0 điểm cho tất cả tiêu chí, giải thích thẳng thắn rằng nội dung không hợp lệ/vô nghĩa, và vẫn cung cấp đáp án tham khảo chuẩn để người học rút kinh nghiệm.\n\n");

        if (questionNo == 51) {
            sb.append("### BAREM CHẤM CÂU 51 (Tổng 10 điểm - Điền từ văn bản đời sống/thông báo):\n");
            sb.append("- Chỗ trống ㉠ (tối đa 5 điểm) và Chỗ trống ㉡ (tối đa 5 điểm).\n");
            sb.append("- Cách đánh giá từng chỗ trống:\n");
            sb.append("  + Chấp nhận MỌI phương án diễn đạt miễn là: (1) Đúng logic liên kết với câu trước và câu sau, (2) Đúng ngữ pháp, (3) Đúng sắc thái trang trọng lịch sự (-습니다/ㅂ니다, -습니까, -십시오, -(으)시기 바랍니다).\n");
            sb.append("  + Thang điểm mỗi ý: 5đ (Hoàn hảo, tự nhiên) | 4đ (Đúng ý nhưng hơi gượng hoặc lỗi tiểu từ nhẹ) | 2-3đ (Đúng ý nhưng sai thể văn sang -다/-아요, hoặc sai ngữ pháp trung cấp) | 1đ (Có từ vựng liên quan nhưng câu què cụt/sai nghĩa) | 0đ (Sai hoàn toàn hoặc vô nghĩa).\n");
            sb.append("  + Lưu ý dấu câu: Nếu chỗ trống đứng cuối câu (trước dấu chấm có sẵn trong đề), thí sinh không cần lặp lại dấu chấm nhưng BẮT BUỘC chia đúng đuôi kết thúc câu.\n");
        } else if (questionNo == 52) {
            sb.append("### BAREM CHẤM CÂU 52 (Tổng 10 điểm - Điền từ văn bản giải thích/khoa học):\n");
            sb.append("- Chỗ trống ㉠ (tối đa 5 điểm) và Chỗ trống ㉡ (tối đa 5 điểm).\n");
            sb.append("- Cách đánh giá từng chỗ trống:\n");
            sb.append("  + Chấp nhận MỌI phương án diễn đạt miễn là: (1) Đảm bảo tính logic nhân-quả/đối lập/giải thích của đoạn văn, (2) BẮT BUỘC dùng thể văn viết khách quan (-ㄴ/는다, -다, -(으)ㅁ).\n");
            sb.append("  + Trừ ngay 2 điểm/ý nếu dùng đuôi kính ngữ giao tiếp (-습니다/아요/어요).\n");
            sb.append("  + Thang điểm mỗi ý: 5đ (Chính xác, tự nhiên) | 3-4đ (Đúng ý, lỗi ngữ pháp/từ vựng nhỏ) | 1-2đ (Hiểu sai một phần logic đoạn văn hoặc sai thể văn) | 0đ (Sai hoàn toàn/vô nghĩa).\n");
        } else if (questionNo == 53) {
            sb.append("### BAREM CHẤM CÂU 53 (Tổng 30 điểm - Viết đoạn văn mô tả biểu đồ/số liệu 200~300 chữ):\n");
            sb.append("- Nội dung & Thực hiện nhiệm vụ (7đ): Nêu đủ chủ đề, số liệu tiêu biểu, xu hướng tăng/giảm, nguyên nhân/so sánh từ đề; không suy diễn ngoài dữ liệu.\n");
            sb.append("- Triển khai & Cấu trúc (7đ): Mạch lạc, sử dụng từ nối logic (한편, 반면에, 이에 따라, 그 결과...), đảm bảo dung lượng 200~300 chữ.\n");
            sb.append("- Sử dụng ngôn ngữ x2 (16đ): Dùng đúng cấu trúc mô tả biểu đồ (-에 따르면, -(으)로 나타났다, -을/를 차지했다...), bắt buộc thể văn viết (-다/-는다), chuẩn chính tả và cách dòng (띄어쓰기).\n");
        } else {
            sb.append("### BAREM CHẤM CÂU 54 (Tổng 50 điểm - Bài văn nghị luận 600~700 chữ):\n");
            sb.append("- Nội dung & Luận điểm (12đ): Trả lời trọn vẹn tất cả câu hỏi gợi ý của đề, lập luận sâu sắc, ví dụ thuyết phục.\n");
            sb.append("- Triển khai & Cấu trúc (12đ): Bố cục 3 phần (Mở - Thân - Kết) rõ ràng, chuyển đoạn mượt mà, đạt dung lượng 600~700 chữ.\n");
            sb.append("- Sử dụng ngôn ngữ x2 (26đ): Từ vựng/ngữ pháp trình độ cao cấp (TOPIK 5-6), đa dạng cấu trúc, nhất quán thể văn viết (-다/-는다), không lặp từ đơn điệu.\n");
        }

        sb.append("\n### ĐỊNH DẠNG ĐẦU RA BẮT BUỘC:\n");
        sb.append("Trả về DUY NHẤT 1 object JSON hợp lệ (không bọc markdown ```json, không thêm lời dẫn bên ngoài), tuân thủ schema sau:\n");
        sb.append("{\n");
        sb.append("  \"totalScore\": <tổng điểm số nguyên>,\n");

        if (questionNo <= 52) {
            sb.append("  \"criteriaScores\": [\n");
            sb.append("    {\"name\": \"Chỗ trống ㉠\", \"score\": <0~5>, \"max\": 5},\n");
            sb.append("    {\"name\": \"Chỗ trống ㉡\", \"score\": <0~5>, \"max\": 5}\n");
            sb.append("  ],\n");
            sb.append("  \"overallFeedback\": \"📖 1. TÓM TẮT NGỮ CẢNH ĐỀ:\\n<Dịch toàn bộ ý đoạn văn tiếng Hàn sang tiếng Việt để người học nắm ngữ cảnh>\\n\\n🔍 2. NHẬN XÉT CHI TIẾT BÀI LÀM:\\n- Chỗ trống ㉠ (<điểm>/5đ): <Phân tích rõ bài làm của học viên về nghĩa, ngữ pháp và đuôi câu đúng/sai ở đâu>\\n- Chỗ trống ㉡ (<điểm>/5đ): <Phân tích rõ bài làm của học viên về nghĩa, ngữ pháp và đuôi câu đúng/sai ở đâu>\\n\\n💡 3. ĐÁP ÁN THAM KHẢO CHUẨN:\\n- ㉠: <Đáp án chuẩn 1> (hoặc: <Đáp án chuẩn 2>) — <Giải thích ngắn cấu trúc ngữ pháp được dùng>\\n- ㉡: <Đáp án chuẩn 1> (hoặc: <Đáp án chuẩn 2>) — <Giải thích ngắn cấu trúc ngữ pháp được dùng>\\n\\n🎯 4. GỢI Ý CẢI THIỆN:\\n<1-2 lời khuyên cụ thể giúp tránh lỗi vừa mắc phải>\",\n");
            sb.append("  \"suggestedModelSentence\": \"㉠ <Đáp án chuẩn nhất cho ㉠> / ㉡ <Đáp án chuẩn nhất cho ㉡>\",\n");
        } else {
            int maxC1 = (questionNo == 54) ? 12 : 7;
            int maxC2 = (questionNo == 54) ? 12 : 7;
            int maxC3 = (questionNo == 54) ? 26 : 16;
            sb.append("  \"criteriaScores\": [\n");
            sb.append("    {\"name\": \"Nội dung / Thực hiện yêu cầu\", \"score\": <0~").append(maxC1).append(">, \"max\": ").append(maxC1).append("},\n");
            sb.append("    {\"name\": \"Triển khai bài viết / Cấu trúc\", \"score\": <0~").append(maxC2).append(">, \"max\": ").append(maxC2).append("},\n");
            sb.append("    {\"name\": \"Sử dụng ngôn ngữ (x2)\", \"score\": <0~").append(maxC3).append(">, \"max\": ").append(maxC3).append("}\n");
            sb.append("  ],\n");
            sb.append("  \"overallFeedback\": \"📋 1. ĐÁNH GIÁ TỔNG QUAN:\\n<Nhận xét tổng thể về mức độ đáp ứng yêu cầu đề, bố cục và dung lượng chữ>\\n\\n✅ 2. ĐIỂM MẠNH:\\n<Chỉ ra điểm tốt về ý tưởng, cấu trúc câu hay, từ vựng hoặc người học đã đạt được>\\n\\n🔍 3. CÁC LỖI CẦN KHẮC PHỤC:\\n<Liệt kê rõ các lỗi về ngữ pháp, từ vựng, văn phong, thiếu từ nối, sai thể văn (-다/-습니다) kèm cách sửa diễn đạt tự nhiên>\\n\\n🎯 4. HƯỚNG DẪN NÂNG ĐIỂM:\\n<Gợi ý cấu trúc ngữ pháp/từ vựng cao cấp phù hợp với chủ đề đề này để nâng điểm>\",\n");
            sb.append("  \"suggestedModelSentence\": \"<Một đoạn mẫu hoàn chỉnh chuẩn NIIED bằng tiếng Hàn đúng thể văn và số chữ quy định của câu ").append(questionNo).append(">\",\n");
        }

        sb.append("  \"annotations\": [\n");
        sb.append("    {\n");
        sb.append("      \"phrase\": \"<trích dẫn chính xác cụm từ sai trong bài làm của học viên, để rỗng [] nếu bài đúng hoàn toàn hoặc vô nghĩa>\",\n");
        sb.append("      \"kind\": \"grammar | vocab | spelling | style\",\n");
        sb.append("      \"kindLabel\": \"Ngữ pháp | Từ vựng | Chính tả | Văn phong\",\n");
        sb.append("      \"fix\": \"<cách sửa đúng bằng tiếng Hàn>\",\n");
        sb.append("      \"note\": \"<giải thích ngắn gọn bằng tiếng Việt>\",\n");
        sb.append("      \"color\": \"#EF4444 | #F59E0B | #3B82F6\"\n");
        sb.append("    }\n");
        sb.append("  ]\n");
        sb.append("}\n");

        return sb.toString();
    }

    private String buildUserMessage(int questionNo, WritingPrompt prompt, String studentAnswer) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== ĐỀ BÀI CÂU ").append(questionNo).append(" ===\n");
        if (prompt != null) {
            sb.append(Objects.toString(prompt.getPromptKo(), "")).append("\n");
            if (prompt.getChartJson() != null && !prompt.getChartJson().isBlank()) {
                sb.append("\n[Dữ liệu biểu đồ / Gợi ý đề bài]:\n").append(prompt.getChartJson()).append("\n");
            }
            if (prompt.getModelAnswer() != null && !prompt.getModelAnswer().isBlank()) {
                sb.append("\n[Đáp án gợi ý của đề]:\n").append(prompt.getModelAnswer()).append("\n");
            }
            if (prompt.getKeys1() != null) sb.append("[Gợi ý ㉠]: ").append(prompt.getKeys1()).append("\n");
            if (prompt.getKeys2() != null) sb.append("[Gợi ý ㉡]: ").append(prompt.getKeys2()).append("\n");
        }
        sb.append("\n=== BÀI LÀM CỦA THÍ SINH ===\n");
        sb.append(studentAnswer).append("\n\n");
        sb.append("Hãy phân tích độc lập ngữ cảnh đề bài, đánh giá chi tiết bài làm của thí sinh, tự biên soạn đáp án tham khảo chuẩn xác và xuất ra JSON đúng định dạng.");
        return sb.toString();
    }

    private boolean parseAiResponse(String rawResponse, WritingSubmissionDTO sub, int questionNo, int maxScore) {
        try {
            String jsonStr = extractJsonString(rawResponse);
            JsonNode root = json.readTree(jsonStr);

            int totalScore = root.path("totalScore").asInt(-1);
            if (totalScore < 0) totalScore = root.path("aiScore").asInt(0);
            totalScore = Math.max(0, Math.min(maxScore, totalScore));

            sub.setAiScore(totalScore);
            sub.setTotalScore(totalScore);

            String feedback = root.path("overallFeedback").asText("");
            sub.setOverallFeedback(feedback);
            sub.setAiFeedback(feedback);

            String modelSentence = root.path("suggestedModelSentence").asText();
            if (modelSentence != null && !modelSentence.isBlank()) {
                sub.setModelAnswer(modelSentence);
            }

            // Criteria
            List<CriterionScore> criteria = new ArrayList<>();
            JsonNode critArray = root.path("criteriaScores");
            if (critArray.isArray() && !critArray.isEmpty()) {
                for (JsonNode cNode : critArray) {
                    String name = cNode.path("name").asText("Tiêu chí");
                    int score = cNode.path("score").asInt(0);
                    int max = cNode.path("max").asInt(10);
                    criteria.add(new CriterionScore(name, Math.max(0, Math.min(max, score)), max));
                }
            } else {
                criteria = createEmptyCriteria(questionNo, maxScore);
            }
            sub.setCriteriaScores(criteria);

            // Annotations
            List<CorrectionAnnotation> annotations = new ArrayList<>();
            JsonNode annoArray = root.path("annotations");
            if (annoArray.isArray()) {
                for (JsonNode aNode : annoArray) {
                    String phrase = aNode.path("phrase").asText();
                    String kind = aNode.path("kind").asText("grammar");
                    String kindLabel = aNode.path("kindLabel").asText("Ngữ pháp");
                    String fix = aNode.path("fix").asText();
                    String note = aNode.path("note").asText();
                    String color = aNode.path("color").asText("#EF4444");

                    if (phrase != null && !phrase.isBlank()) {
                        annotations.add(new CorrectionAnnotation(phrase, kind, kindLabel, fix, note, color));
                    }
                }
            }
            sub.setAnnotations(annotations);
            return true;
        } catch (Exception ex) {
            log.warn("Lỗi khi đọc cây JSON từ AI: {}. Thử trích xuất dự phòng...", ex.getMessage());
            try {
                Pattern scorePattern = Pattern.compile("\"(?:totalScore|aiScore)\"\\s*:\\s*(\\d+)");
                Matcher m = scorePattern.matcher(rawResponse);
                if (m.find()) {
                    int total = Math.max(0, Math.min(maxScore, Integer.parseInt(m.group(1))));
                    sub.setAiScore(total);
                    sub.setTotalScore(total);

                    Pattern fbPattern = Pattern.compile("\"overallFeedback\"\\s*:\\s*\"([\\s\\S]*?)(?:\"\\s*,|\\\"\\s*\\}|$)", Pattern.MULTILINE);
                    Matcher mFb = fbPattern.matcher(rawResponse);
                    if (mFb.find()) {
                        String fb = mFb.group(1).replace("\\n", "\n").replace("\\\"", "\"");
                        sub.setOverallFeedback(fb);
                        sub.setAiFeedback(fb);
                    }
                    List<CriterionScore> crit = createEmptyCriteria(questionNo, maxScore);
                    if (questionNo <= 52 && crit.size() == 2) {
                        crit.get(0).setScore(total >= 5 ? 5 : total);
                        crit.get(1).setScore(total >= 10 ? 5 : Math.max(0, total - crit.get(0).getScore()));
                    }
                    sub.setCriteriaScores(crit);
                    sub.setAnnotations(Collections.emptyList());
                    return true;
                }
            } catch (Exception ignored) {}
            return false;
        }
    }

    private String extractJsonString(String raw) {
        if (raw == null) return "{}";
        String trimmed = raw.trim();
        if (trimmed.startsWith("```json")) {
            trimmed = trimmed.substring(7);
        } else if (trimmed.startsWith("```")) {
            trimmed = trimmed.substring(3);
        }
        if (trimmed.endsWith("```")) {
            trimmed = trimmed.substring(0, trimmed.length() - 3);
        }
        trimmed = trimmed.trim();

        int firstBrace = trimmed.indexOf('{');
        int lastBrace = trimmed.lastIndexOf('}');
        if (firstBrace != -1 && lastBrace > firstBrace) {
            return trimmed.substring(firstBrace, lastBrace + 1);
        }
        if (firstBrace != -1) {
            String partial = trimmed.substring(firstBrace);
            if (!partial.endsWith("}")) {
                partial += "\"}";
            }
            return partial;
        }
        return trimmed;
    }

    /**
     * Bộ chấm Rule-based Fallback khi chưa có mạng hoặc API key chưa kích hoạt.
     * Đảm bảo hệ thống luôn trả về kết quả chuẩn NIIED cho học viên.
     */
    private void applyFallbackGrading(WritingSubmissionDTO sub, WritingPrompt prompt, int questionNo, int maxScore, String answer) {
        // Kiểm tra lại Hangul phòng trường hợp gọi trực tiếp fallback
        if (!answer.matches("(?s).*[가-힣]+.*")) {
            sub.setAiScore(0);
            sub.setTotalScore(0);
            sub.setOverallFeedback("⚠️ Nội dung bài làm không hợp lệ (không chứa tiếng Hàn). Hệ thống chấm 0 điểm.");
            sub.setCriteriaScores(createEmptyCriteria(questionNo, maxScore));
            sub.setAnnotations(Collections.emptyList());
            return;
        }

        if (questionNo <= 52) {
            String k1 = prompt != null && prompt.getKeys1() != null ? prompt.getKeys1() : "";
            String k2 = prompt != null && prompt.getKeys2() != null ? prompt.getKeys2() : "";
            String model = prompt != null && prompt.getModelAnswer() != null ? prompt.getModelAnswer() : "";

            String ans1 = "";
            String ans2 = "";
            for (String line : answer.split("\\r?\\n")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("㉠")) {
                    ans1 = trimmed.substring(1).trim();
                } else if (trimmed.startsWith("㉡")) {
                    ans2 = trimmed.substring(1).trim();
                } else if (ans1.isEmpty()) {
                    ans1 = trimmed;
                } else if (ans2.isEmpty()) {
                    ans2 = trimmed;
                }
            }

            boolean valid1 = ans1.matches("(?s).*[가-힣]+.*");
            boolean valid2 = ans2.matches("(?s).*[가-힣]+.*");

            int s1 = !valid1 ? 0 : (isMatchingKey(ans1, k1, model) ? 5 : 3);
            int s2 = !valid2 ? 0 : (isMatchingKey(ans2, k2, model) ? 5 : 3);
            int total = s1 + s2;

            sub.setAiScore(total);
            sub.setTotalScore(total);

            List<CriterionScore> crit = new ArrayList<>();
            crit.add(new CriterionScore("Chỗ trống ㉠", s1, 5));
            crit.add(new CriterionScore("Chỗ trống ㉡", s2, 5));
            sub.setCriteriaScores(crit);

            String note1 = (s1 == 5) ? "Đúng ngữ cảnh và thể câu chuẩn TOPIK."
                    : (s1 == 0 ? "Chưa điền nội dung tiếng Hàn hợp lệ."
                    : "Có ý liên quan nhưng cần hoàn thiện ngữ pháp và đuôi câu chuẩn hơn.");
            String note2 = (s2 == 5) ? "Đúng ngữ cảnh và thể câu chuẩn TOPIK."
                    : (s2 == 0 ? "Chưa điền nội dung tiếng Hàn hợp lệ."
                    : "Có ý liên quan nhưng cần hoàn thiện ngữ pháp và đuôi câu chuẩn hơn.");

            StringBuilder fb = new StringBuilder();
            fb.append("📖 1. NGỮ CẢNH ĐỀ BÀI:\n")
              .append(prompt != null && prompt.getPromptKo() != null ? prompt.getPromptKo().replace("\n", " ") : "Đề bài câu " + questionNo)
              .append("\n\n🔍 2. PHÂN TÍCH ĐÁP ÁN:\n")
              .append("- Ý ㉠ (").append(s1).append("/5đ): ").append(note1)
              .append("\n- Ý ㉡ (").append(s2).append("/5đ): ").append(note2)
              .append("\n\n💡 3. ĐÁP ÁN THAM KHẢO:\n").append(!model.isBlank() ? model : (!k1.isBlank() ? "㉠ " + k1 + "\n㉡ " + k2 : "Tham khảo đáp án chuẩn TOPIK."))
              .append("\n\n🎯 4. LỜI KHUYÊN:\n")
              .append(questionNo == 51 ? "Sử dụng đuôi kính ngữ trang trọng (-습니다/습니까, -십시오, -바랍니다)."
                                       : "Sử dụng thể văn viết khách quan (-ㄴ/는다, -다) và từ nối logic.");

            sub.setOverallFeedback(fb.toString());
            sub.setAiFeedback(fb.toString());
            sub.setAnnotations(Collections.emptyList());
            if (!model.isBlank()) {
                sub.setModelAnswer(model);
            }
        } else if (questionNo == 53) {
            int charCount = answer.length();
            int scoreContent = (charCount >= 200 && charCount <= 350) ? 6 : (charCount >= 100 ? 4 : 2);
            boolean hasConnectors = answer.contains("첫째") || answer.contains("반면에") || answer.contains("이와 같이")
                    || answer.contains("따라서") || answer.contains("그 결과") || answer.contains("먼저");
            int scoreStructure = hasConnectors ? 6 : 4;

            boolean correctEndings = answer.endsWith("다.") || answer.contains("ㄴ다.") || answer.contains("는다.");
            boolean usedHonorifics = answer.contains("습니다") || answer.contains("습니까") || answer.contains("해요");
            int rawLang = 6;
            if (usedHonorifics) rawLang -= 3;
            if (!correctEndings) rawLang -= 1;
            int scoreLang = Math.max(0, Math.min(16, rawLang * 2));

            int total = scoreContent + scoreStructure + scoreLang;
            sub.setAiScore(total);
            sub.setTotalScore(total);

            List<CriterionScore> crit = new ArrayList<>();
            crit.add(new CriterionScore("Nội dung / Thực hiện yêu cầu", scoreContent, 7));
            crit.add(new CriterionScore("Triển khai bài viết / Cấu trúc", scoreStructure, 7));
            crit.add(new CriterionScore("Sử dụng ngôn ngữ (x2)", scoreLang, 16));
            sub.setCriteriaScores(crit);

            sub.setOverallFeedback("Bài viết đạt " + total + "/30 điểm (Độ dài: " + charCount + " ký tự). "
                    + (usedHonorifics ? "Lưu ý: Câu 53 tuyệt đối không dùng đuôi kính ngữ -습니다/아요, phải dùng thể văn viết (-ㄴ/는다, -다). " : "")
                    + (charCount < 200 ? "Độ dài chưa đạt mức tối thiểu 200 ký tự. " : "")
                    + "Cần duy trì việc liên kết câu bằng các từ nối logic để đạt điểm tối đa.");
            sub.setAiFeedback(sub.getOverallFeedback());
            sub.setAnnotations(Collections.emptyList());
        } else {
            int charCount = answer.length();
            int scoreContent = (charCount >= 550 && charCount <= 750) ? 10 : (charCount >= 300 ? 7 : 3);
            boolean has3Paragraphs = answer.split("\\n+").length >= 3;
            int scoreStructure = has3Paragraphs ? 10 : 6;

            boolean usedHonorifics = answer.contains("습니다") || answer.contains("습니까") || answer.contains("해요");
            int rawLang = 9;
            if (usedHonorifics) rawLang -= 4;
            int scoreLang = Math.max(0, Math.min(26, rawLang * 2));

            int total = scoreContent + scoreStructure + scoreLang;
            sub.setAiScore(total);
            sub.setTotalScore(total);

            List<CriterionScore> crit = new ArrayList<>();
            crit.add(new CriterionScore("Nội dung / Thực hiện yêu cầu", scoreContent, 12));
            crit.add(new CriterionScore("Triển khai bài viết / Cấu trúc", scoreStructure, 12));
            crit.add(new CriterionScore("Sử dụng ngôn ngữ (x2)", scoreLang, 26));
            sub.setCriteriaScores(crit);

            sub.setOverallFeedback("Bài viết nghị luận đạt " + total + "/50 điểm (Độ dài: " + charCount + " ký tự). "
                    + (has3Paragraphs ? "Bố cục đã phân định các đoạn tương đối rõ ràng. " : "Cần phân định rõ 3 phần Mở bài - Thân bài - Kết bài. ")
                    + (usedHonorifics ? "Chú ý: Bài nghị luận câu 54 bắt buộc viết thể văn viết (-ㄴ/는다, -다). " : "")
                    + "Hãy trau chuốt thêm các cặp cấu trúc ngữ pháp cao cấp và từ vựng chuyên đề.");
            sub.setAiFeedback(sub.getOverallFeedback());
            sub.setAnnotations(Collections.emptyList());
        }
    }

    private boolean isMatchingKey(String studentAns, String keys, String modelAnswer) {
        if (studentAns == null || studentAns.isBlank()) return false;
        String cleanAns = studentAns.replaceAll("[\\s,.?!~㉠㉡()]", "").toLowerCase();
        if (cleanAns.isBlank()) return false;

        String combined = (keys + " " + modelAnswer).replaceAll("[\\s,.?!~㉠㉡()]", "").toLowerCase();
        if (combined.contains(cleanAns)) return true;

        if (keys != null) {
            for (String k : keys.split("[/|,]")) {
                String cleanK = k.replaceAll("[\\s,.?!~㉠㉡()]", "").toLowerCase();
                if (!cleanK.isBlank() && (cleanAns.contains(cleanK) || cleanK.contains(cleanAns))) {
                    return true;
                }
            }
        }
        return false;
    }

    private List<CriterionScore> createEmptyCriteria(int questionNo, int maxScore) {
        List<CriterionScore> list = new ArrayList<>();
        if (questionNo <= 52) {
            list.add(new CriterionScore("Chỗ trống ㉠", 0, 5));
            list.add(new CriterionScore("Chỗ trống ㉡", 0, 5));
        } else if (questionNo == 53) {
            list.add(new CriterionScore("Nội dung / Thực hiện yêu cầu", 0, 7));
            list.add(new CriterionScore("Triển khai bài viết / Cấu trúc", 0, 7));
            list.add(new CriterionScore("Sử dụng ngôn ngữ (x2)", 0, 16));
        } else {
            list.add(new CriterionScore("Nội dung / Thực hiện yêu cầu", 0, 12));
            list.add(new CriterionScore("Triển khai bài viết / Cấu trúc", 0, 12));
            list.add(new CriterionScore("Sử dụng ngôn ngữ (x2)", 0, 26));
        }
        return list;
    }
}
