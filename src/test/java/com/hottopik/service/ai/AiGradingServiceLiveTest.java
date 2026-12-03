package com.hottopik.service.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hottopik.dto.WritingSubmissionDTO;
import com.hottopik.entity.exam.WritingPrompt;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class AiGradingServiceLiveTest {

    @Test
    void testSpamAnswerBlockedImmediatelyWithoutApi() {
        AiGradingService service = new AiGradingService(new GrokApiClient(new ObjectMapper()), new ObjectMapper());

        WritingSubmissionDTO sub = new WritingSubmissionDTO();
        sub.setQuestionNo(53);
        sub.setStudentAnswer("hahahahaha\nhahahaah\nhahaha");

        WritingPrompt prompt = new WritingPrompt();
        prompt.setNo(53);
        prompt.setPromptKo("국내 커피 시장 규모 변화를 설명하시오.");
        prompt.setModelAnswer("국내 커피 시장 규모는 지속적으로 성장하고 있다.");

        service.gradeSubmission(sub, prompt);

        assertEquals(0, sub.getAiScore(), "Nội dung spam haha phải bị 0 điểm!");
        assertEquals(0, sub.getTotalScore(), "Total score phải bằng 0!");
        assertTrue(sub.getOverallFeedback().contains("không chứa tiếng Hàn"), "Phải có thông báo bài không chứa tiếng Hàn!");
        assertEquals("국내 커피 시장 규모는 지속적으로 성장하고 있다.", sub.getModelAnswer(), "Vẫn phải có đáp án mẫu tham khảo!");
    }

    @Test
    void testFallbackDirectlyWithoutHangul() {
        AiGradingService service = new AiGradingService(new GrokApiClient(new ObjectMapper()), new ObjectMapper());

        WritingSubmissionDTO sub = new WritingSubmissionDTO();
        sub.setQuestionNo(53);
        sub.setMaxScore(30);

        WritingPrompt prompt = new WritingPrompt();
        prompt.setNo(53);

        ReflectionTestUtils.invokeMethod(service, "applyFallbackGrading", sub, prompt, 53, 30, "hahahahaha");

        assertEquals(0, sub.getAiScore(), "Fallback trực tiếp với chuỗi không có Hangul phải chấm 0 điểm!");
        assertTrue(sub.getOverallFeedback().contains("không chứa tiếng Hàn"));
    }

    @Test
    void testGradeSubmissionQuestion51Live() {
        ObjectMapper json = new ObjectMapper();
        GrokApiClient client = new GrokApiClient(json);
        ReflectionTestUtils.setField(client, "apiKey", "sk-17e7c3efe7554167b5fdf834");
        ReflectionTestUtils.setField(client, "baseUrl", "https://hhtechapi.com/v1");
        ReflectionTestUtils.setField(client, "model", "claude-5.3-flash");
        ReflectionTestUtils.setField(client, "timeoutSeconds", 25);

        AiGradingService service = new AiGradingService(client, json);

        WritingPrompt prompt = new WritingPrompt();
        prompt.setNo(51);
        prompt.setPromptKo("< 벼룩시장 신청 안내 >\n다른 사람에게 팔고 싶은 물건이 있습니까?\n그러면 주말 벼룩시장으로 오십시오.\n벼룩시장에는 누구나 ( ㉠ ).\n참여를 원하시는 분은 인터넷으로 접수하거나 직접 주민센터에 오셔서 ( ㉡ ).");
        prompt.setModelAnswer("㉠ 참여하실 수 있습니다 / 참여할 수 있습니다\n㉡ 내셔야 합니다 / 내야 합니다");
        prompt.setKeys1("참여하실 수 있습니다 / 참여할 수 있습니다");
        prompt.setKeys2("내셔야 합니다 / 내야 합니다");

        WritingSubmissionDTO sub = new WritingSubmissionDTO();
        sub.setQuestionNo(51);
        sub.setStudentAnswer("㉠ 참여할 수 있습니다\n㉡ 내야 합니다");

        long start = System.currentTimeMillis();
        service.gradeSubmission(sub, prompt);
        long elapsed = System.currentTimeMillis() - start;

        System.out.println("====== KẾT QUẢ CHẤM ĐIỂM CỦA AI ======");
        System.out.println("Thời gian chấm: " + elapsed + " ms");
        System.out.println("Điểm AI: " + sub.getAiScore() + " / " + sub.getMaxScore());
        System.out.println("Nhận xét:\n" + sub.getOverallFeedback());

        assertNotNull(sub.getAiScore());
        assertFalse(sub.getOverallFeedback().contains("Đánh giá chuẩn TOPIK II: Ý ㉠: 3.5/5đ"),
                "KHÔNG ĐƯỢC rơi vào fallback Writing5152Evaluator cũ!");
        assertEquals(10, sub.getAiScore(), "Đáp án đúng mẫu phải được 10/10!");
    }
}
