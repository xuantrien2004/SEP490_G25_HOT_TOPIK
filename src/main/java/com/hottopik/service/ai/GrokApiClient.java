package com.hottopik.service.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * Client kết nối với Grok API (xAI) hoặc các dịch vụ AI tương thích OpenAI Chat Completion API.
 * Hỗ trợ timeout, parse JSON và non-blocking fallback an toàn.
 */
@Component
public class GrokApiClient {

    private static final Logger log = LoggerFactory.getLogger(GrokApiClient.class);

    @Value("${xai.grok.api-key:}")
    private String apiKey;

    @Value("${xai.grok.base-url:https://api.x.ai/v1}")
    private String baseUrl;

    @Value("${xai.grok.model:grok-beta}")
    private String model;

    @Value("${xai.grok.timeout-seconds:45}")
    private int timeoutSeconds;

    private final ObjectMapper json;
    private final HttpClient httpClient;

    public GrokApiClient(ObjectMapper json) {
        this.json = json;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank() && !apiKey.startsWith("YOUR_");
    }

    /**
     * Gửi yêu cầu Chat Completion tới Grok API và trả về chuỗi nội dung văn bản phản hồi.
     */
    public Optional<String> chatCompletion(String systemPrompt, String userMessage) {
        if (!isConfigured()) {
            log.warn("Grok API key chưa được cấu hình hợp lệ.");
            return Optional.empty();
        }

        try {
            String endpoint = baseUrl.endsWith("/") ? baseUrl + "chat/completions" : baseUrl + "/chat/completions";

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("temperature", 0.1);
            body.put("max_tokens", 2500);

            List<Map<String, String>> messages = new ArrayList<>();
            if (systemPrompt != null && !systemPrompt.isBlank()) {
                messages.add(Map.of("role", "system", "content", systemPrompt));
            }
            messages.add(Map.of("role", "user", "content", userMessage));
            body.put("messages", messages);

            String requestBodyJson = json.writeValueAsString(body);

            int effectiveTimeout = Math.max(3, timeoutSeconds);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(effectiveTimeout))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey.trim())
                    .POST(HttpRequest.BodyPublishers.ofString(requestBodyJson))
                    .build();

            log.info("Gửi request chấm điểm bài viết tới Grok API: model={}, endpoint={}", model, endpoint);
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 429) {
                log.warn("Grok API trả về HTTP 429 (Rate limit). Tạm dừng 1.2s và thử lại...");
                try {
                    Thread.sleep(1200);
                    response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = json.readTree(response.body());
                JsonNode choices = root.path("choices");
                if (choices.isArray() && !choices.isEmpty()) {
                    String content = choices.get(0).path("message").path("content").asText();
                    return Optional.ofNullable(content);
                }
            } else {
                log.warn("Grok API trả về HTTP error {}: {}", response.statusCode(), response.body());
            }
        } catch (Exception ex) {
            log.error("Lỗi khi gọi Grok API: {}", ex.getMessage(), ex);
        }

        return Optional.empty();
    }
}
