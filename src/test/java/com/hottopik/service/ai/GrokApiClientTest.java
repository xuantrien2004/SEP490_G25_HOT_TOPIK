package com.hottopik.service.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class GrokApiClientTest {

    // Test gọi API AI thật qua mạng: chỉ chạy khi đặt biến môi trường HOTTOPIK_AI_API_KEY (không ghi key vào mã nguồn).
    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "HOTTOPIK_AI_API_KEY", matches = ".+")
    void testChatCompletionLive() {
        GrokApiClient client = new GrokApiClient(new ObjectMapper());
        ReflectionTestUtils.setField(client, "apiKey", System.getenv("HOTTOPIK_AI_API_KEY"));
        ReflectionTestUtils.setField(client, "baseUrl", "https://hhtechapi.com/v1");
        ReflectionTestUtils.setField(client, "model", "claude-5.3-flash");
        ReflectionTestUtils.setField(client, "timeoutSeconds", 15);

        assertTrue(client.isConfigured());

        long start = System.currentTimeMillis();
        Optional<String> res = client.chatCompletion(
                "Bạn là giám khảo TOPIK.",
                "Hãy trả về JSON: {\"score\": 10, \"feedback\": \"Tốt\"}"
        );
        long elapsed = System.currentTimeMillis() - start;
        System.out.println("Thời gian thực hiện Java HttpClient: " + elapsed + " ms");
        System.out.println("Kết quả: " + res.orElse("EMPTY"));

        assertTrue(res.isPresent(), "GrokApiClient phải trả về kết quả hợp lệ!");
    }
}
