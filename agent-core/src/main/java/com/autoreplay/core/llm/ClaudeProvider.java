package com.autoreplay.core.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.*;
import java.util.concurrent.*;

/**
 * Anthropic Claude API 封装。
 */
@Component
@ConditionalOnProperty(name = "app.llm.provider", havingValue = "claude", matchIfMissing = true)
public class ClaudeProvider implements LLMProvider {

    private static final Logger log = LoggerFactory.getLogger(ClaudeProvider.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String API_URL = "https://api.anthropic.com/v1/messages";

    private final String apiKey;
    private final String model;
    private final RestTemplate restTemplate;
    private final ExecutorService executor;

    public ClaudeProvider(
            @Value("${app.llm.claude.api-key}") String apiKey,
            @Value("${app.llm.claude.model:claude-opus-4-8}") String model,
            @Value("${app.llm.timeout-seconds:10}") int timeoutSeconds) {
        this.apiKey = apiKey;
        this.model = model;
        this.restTemplate = new RestTemplate();
        this.executor = Executors.newSingleThreadExecutor();
    }

    @Override
    public LLMResponse chat(String systemPrompt,
                            List<Map<String, String>> history,
                            String userMessage,
                            List<Map<String, Object>> functionDefs) {

        long start = System.currentTimeMillis();

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model);
        requestBody.put("max_tokens", 1024);
        requestBody.put("system", systemPrompt);

        List<Map<String, Object>> messages = new ArrayList<>();
        for (Map<String, String> h : history) {
            messages.add(Map.of("role", h.get("role"), "content", h.get("content")));
        }
        messages.add(Map.of("role", "user", "content", userMessage));
        requestBody.put("messages", messages);

        if (functionDefs != null && !functionDefs.isEmpty()) {
            requestBody.put("tools", functionDefs);
        }

        try {
            String response = callWithTimeout(requestBody);
            return parseResponse(response, start);
        } catch (TimeoutException e) {
            log.warn("Claude API timeout");
            return LLMResponse.builder()
                    .content("正在处理您的请求，请稍候...")
                    .durationMs(System.currentTimeMillis() - start)
                    .build();
        } catch (Exception e) {
            log.error("Claude API error", e);
            return LLMResponse.builder()
                    .content("抱歉，系统暂时遇到问题，请稍后再试。")
                    .durationMs(System.currentTimeMillis() - start)
                    .build();
        }
    }

    private String callWithTimeout(Map<String, Object> requestBody) throws Exception {
        Future<String> future = executor.submit(() -> {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-api-key", apiKey);
            headers.set("anthropic-version", "2023-06-01");

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestBody, headers);
            ResponseEntity<String> resp = restTemplate.exchange(
                    API_URL, HttpMethod.POST, entity, String.class);
            return resp.getBody();
        });

        return future.get(10, TimeUnit.SECONDS);
    }

    private LLMResponse parseResponse(String responseBody, long start) {
        try {
            JsonNode root = MAPPER.readTree(responseBody);
            JsonNode content = root.path("content");

            StringBuilder text = new StringBuilder();
            String functionName = null;
            Map<String, Object> functionParams = null;
            boolean functionCall = false;

            for (JsonNode block : content) {
                if ("text".equals(block.path("type").asText())) {
                    text.append(block.path("text").asText());
                } else if ("tool_use".equals(block.path("type").asText())) {
                    functionCall = true;
                    functionName = block.path("name").asText();
                    functionParams = MAPPER.convertValue(
                            block.path("input"), Map.class);
                }
            }

            return LLMResponse.builder()
                    .content(text.toString())
                    .functionCall(functionCall)
                    .functionName(functionName)
                    .functionParams(functionParams)
                    .tokenUsage(root.path("usage").path("input_tokens").asInt()
                            + root.path("usage").path("output_tokens").asInt())
                    .durationMs(System.currentTimeMillis() - start)
                    .build();
        } catch (Exception e) {
            log.error("Failed to parse Claude response", e);
            return LLMResponse.builder()
                    .content("抱歉，无法解析系统响应。")
                    .durationMs(System.currentTimeMillis() - start)
                    .build();
        }
    }

    @Override
    public String providerName() {
        return "claude";
    }
}
