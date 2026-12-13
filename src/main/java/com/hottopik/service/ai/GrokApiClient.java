package com.hottopik.service.ai; // gói service gọi AI

import com.fasterxml.jackson.databind.JsonNode; // nút JSON (đọc phản hồi)
import com.fasterxml.jackson.databind.ObjectMapper; // Jackson: object <-> JSON
import org.slf4j.Logger; // ghi log
import org.slf4j.LoggerFactory; // tạo logger
import org.springframework.beans.factory.annotation.Value; // đọc giá trị từ application.properties
import org.springframework.stereotype.Component; // đánh dấu Spring bean

import java.net.URI; // địa chỉ endpoint
import java.net.http.HttpClient; // HTTP client có sẵn của Java 11+
import java.net.http.HttpRequest; // dựng request
import java.net.http.HttpResponse; // phản hồi
import java.time.Duration; // thời gian chờ
import java.util.*; // Map, List, Optional...

// ===== GrokApiClient: GỌI API AI CHẤM BÀI VIẾT =====
// Được AiGradingService gọi qua chatCompletion(); cấu hình lấy từ application.properties (xai.grok.*)
// Client kết nối với Grok API (xAI) hoặc các dịch vụ AI tương thích OpenAI Chat Completion API.
// Hỗ trợ timeout, parse JSON và non-blocking fallback an toàn.
@Component // Spring bean, inject vào AiGradingService
public class GrokApiClient { // khai báo class

    private static final Logger log = LoggerFactory.getLogger(GrokApiClient.class); // logger

    @Value("${xai.grok.api-key:}") // đọc khoá API từ cấu hình (mặc định rỗng)
    private String apiKey; // khoá API

    @Value("${xai.grok.base-url:https://api.x.ai/v1}") // địa chỉ gốc API (mặc định https://api.x.ai/v1)
    private String baseUrl; // base URL

    @Value("${xai.grok.model:grok-beta}") // tên model (mặc định grok-beta)
    private String model; // model

    @Value("${xai.grok.timeout-seconds:45}") // số giây chờ tối đa (mặc định 45)
    private int timeoutSeconds; // timeout

    private final ObjectMapper json; // ObjectMapper do Spring cấp
    private final HttpClient httpClient; // HTTP client dùng lại cho mọi request

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean GrokApiClient và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public GrokApiClient(ObjectMapper json) { // Spring truyền ObjectMapper
        this.json = json; // gán ObjectMapper
        this.httpClient = HttpClient.newBuilder() // tạo HttpClient
                .connectTimeout(Duration.ofSeconds(5)) // chờ kết nối tối đa 5 giây
                .build(); // dựng client
    }

    // ===== ĐÃ CẤU HÌNH KHOÁ API CHƯA =====
    // Gọi từ chatCompletion() và AiGradingService (bỏ qua AI nếu chưa cấu hình)
    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank() && !apiKey.startsWith("YOUR_"); // có khoá và không phải giá trị mẫu "YOUR_..."
    }

    // ===== GỬI CÂU HỎI TỚI AI =====
    // Gọi từ AiGradingService: systemPrompt = hướng dẫn chấm, userMessage = đề + bài viết
    // Gửi yêu cầu Chat Completion tới Grok API và trả về chuỗi nội dung văn bản phản hồi.
    public Optional<String> chatCompletion(String systemPrompt, String userMessage) { // trả Optional rỗng nếu lỗi
        if (!isConfigured()) { // chưa cấu hình khoá → GrokApiClient.isConfigured() dòng 52
            log.warn("Grok API key chưa được cấu hình hợp lệ."); // ghi cảnh báo
            return Optional.empty(); // không gọi API
        }

        try { // bắt mọi lỗi mạng / JSON
            String endpoint = baseUrl.endsWith("/") ? baseUrl + "chat/completions" : baseUrl + "/chat/completions"; // URL endpoint /chat/completions

            Map<String, Object> body = new LinkedHashMap<>(); // thân request
            body.put("model", model); // tên model
            body.put("temperature", 0.1); // nhiệt độ thấp để chấm ổn định
            body.put("max_tokens", 2500); // giới hạn độ dài trả lời

            List<Map<String, String>> messages = new ArrayList<>(); // danh sách tin nhắn
            if (systemPrompt != null && !systemPrompt.isBlank()) { // có system prompt
                messages.add(Map.of("role", "system", "content", systemPrompt)); // thêm tin nhắn system
            }
            messages.add(Map.of("role", "user", "content", userMessage)); // thêm tin nhắn user
            body.put("messages", messages); // gắn vào thân request

            String requestBodyJson = json.writeValueAsString(body); // chuyển thân request sang JSON

            int effectiveTimeout = Math.max(3, timeoutSeconds); // timeout tối thiểu 3 giây
            HttpRequest request = HttpRequest.newBuilder() // dựng request
                    .uri(URI.create(endpoint)) // endpoint
                    .timeout(Duration.ofSeconds(effectiveTimeout)) // timeout
                    .header("Content-Type", "application/json") // kiểu nội dung JSON
                    .header("Authorization", "Bearer " + apiKey.trim()) // khoá API dạng Bearer
                    .POST(HttpRequest.BodyPublishers.ofString(requestBodyJson)) // phương thức POST kèm JSON
                    .build(); // tạo request

            log.info("Gửi request chấm điểm bài viết tới Grok API: model={}, endpoint={}", model, endpoint); // ghi log
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString()); // gửi request (chờ phản hồi)

            if (response.statusCode() == 429) { // bị giới hạn tần suất (429)
                log.warn("Grok API trả về HTTP 429 (Rate limit). Tạm dừng 1.2s và thử lại..."); // ghi cảnh báo
                try { // thử lại
                    Thread.sleep(1200); // chờ 1.2 giây
                    response = httpClient.send(request, HttpResponse.BodyHandlers.ofString()); // gửi lại request
                } catch (InterruptedException ie) { // bị ngắt
                    Thread.currentThread().interrupt(); // giữ cờ ngắt
                }
            }

            if (response.statusCode() >= 200 && response.statusCode() < 300) { // thành công 2xx
                JsonNode root = json.readTree(response.body()); // đọc JSON phản hồi
                JsonNode choices = root.path("choices"); // mảng choices
                if (choices.isArray() && !choices.isEmpty()) { // có ít nhất 1 lựa chọn
                    String content = choices.get(0).path("message").path("content").asText(); // nội dung trả lời của AI
                    return Optional.ofNullable(content); // trả về cho AiGradingService
                }
            } else { // trường hợp còn lại
                log.warn("Grok API trả về HTTP error {}: {}", response.statusCode(), response.body()); // lỗi HTTP: ghi cảnh báo
            }
        } catch (Exception ex) { // lỗi bất ngờ
            log.error("Lỗi khi gọi Grok API: {}", ex.getMessage(), ex); // ghi lỗi
        }

        return Optional.empty(); // không có kết quả
    }
}
