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

import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;

/**
 * Anthropic Claude API 封装 —— 通过 Messages API 实现 Chat + Tool Use。
 *
 * <p>核心特性：
 * <ul>
 *   <li><b>Tool Use（Function Calling）</b>：将 ToolRegistry 中的工具定义转为
 *       Anthropic tool 格式传给模型，模型自主决定是否调用以及调用哪个工具</li>
 *   <li><b>超时降级</b>：HTTP 调用设置 10s 超时（可配置），超时返回友好提示文本，
 *       不抛异常避免上层崩溃</li>
 *   <li><b>响应解析</b>：区分 text 块和 tool_use 块，tool_use 块的 name/input 会
 *       被提取为 functionName/functionParams 传回调用方</li>
 *   <li><b>条件装配</b>：仅当 {@code app.llm.provider=claude} 时激活</li>
 * </ul>
 *
 * <p>API 参考：https://docs.anthropic.com/en/docs/messages
 */
@Component
@ConditionalOnProperty(name = "app.llm.provider", havingValue = "claude", matchIfMissing = true)
public class ClaudeProvider implements LLMProvider {

    private static final Logger log = LoggerFactory.getLogger(ClaudeProvider.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Anthropic Messages API 端点 */
    private static final String API_URL = "https://api.anthropic.com/v1/messages";

    /** 从环境变量注入的 API Key（严禁硬编码） */
    private final String apiKey;
    /** 模型版本，默认 claude-opus-4-8 */
    private final String model;
    private final RestTemplate restTemplate;
    /** 单线程执行器，用于实现 HTTP 调用的超时控制 */
    private final ExecutorService executor;
    /** 熔断器，防止持续故障时每次都等待超时 */
    private final SimpleCircuitBreaker circuitBreaker;
    /** 最大重试次数（不含首次调用，默认 3） */
    private final int maxRetries;
    /** LLM 请求超时秒数 */
    private final int timeoutSeconds;
    /** LLM 单次响应最大 token 数 */
    private final int maxTokens;
    /** 退避基准间隔（毫秒） */
    private final long retryBackoffMs;

    public ClaudeProvider(
            @Value("${app.llm.claude.api-key}") String apiKey,
            @Value("${app.llm.claude.model:claude-opus-4-8}") String model,
            @Value("${app.llm.timeout-seconds:10}") int timeoutSeconds,
            @Value("${app.llm.max-tokens:1024}") int maxTokens,
            @Value("${app.llm.max-retries:3}") int maxRetries,
            @Value("${app.llm.retry-backoff-ms:1000}") long retryBackoffMs,
            @Value("${app.llm.circuit-breaker.failure-threshold:5}") int cbFailureThreshold,
            @Value("${app.llm.circuit-breaker.cooldown-seconds:30}") int cbCooldownSeconds) {
        this.apiKey = apiKey;
        this.model = model;
        this.timeoutSeconds = timeoutSeconds;
        this.maxTokens = maxTokens;
        this.maxRetries = maxRetries;
        this.retryBackoffMs = retryBackoffMs;
        this.restTemplate = new RestTemplate();
        this.executor = Executors.newSingleThreadExecutor();
        this.circuitBreaker = new SimpleCircuitBreaker(cbFailureThreshold, cbCooldownSeconds);
    }

    /**
     * 调用 Claude Messages API 进行对话或 Function Calling。
     *
     * <p>请求体结构：
     * <pre>{@code
     * {
     *   "model": "claude-opus-4-8",
     *   "max_tokens": <app.llm.max-tokens>,
     *   "system": "<systemPrompt>",
     *   "messages": [{"role": "user/assistant", "content": "..."}],
     *   "tools": [{"name": "...", "description": "...", "input_schema": {...}}]
     * }
     * }</pre>
     *
     * <p>容错策略：
     * <ul>
     *   <li><b>熔断</b>：连续 {@code app.llm.circuit-breaker.failure-threshold} 次失败后
     *       打开熔断，直接返回友好提示，不等待超时</li>
     *   <li><b>重试</b>：指数退避，间隔 = backoffMs * 2^attempt（1s → 2s → 4s），
     *       最多 {@code app.llm.max-retries} 次</li>
     *   <li><b>超时</b>：HTTP 调用最多等待 {@code app.llm.timeout-seconds} 秒</li>
     *   <li><b>降级</b>：所有重试耗尽 / 熔断打开 → 返回友好提示文本，不抛异常</li>
     * </ul>
     *
     * @param systemPrompt 系统级 Prompt（定义 Agent 角色和行为）
     * @param history      历史对话上下文
     * @param userMessage  当前用户消息
     * @param functionDefs 可用工具函数定义（Tool Use schema），空列表表示无需工具
     * @return LLM 响应，包含文本回复或 Function Call 指令
     */
    @Override
    public LLMResponse chat(String systemPrompt,
                            List<Map<String, String>> history,
                            String userMessage,
                            List<Map<String, Object>> functionDefs) {

        long start = System.currentTimeMillis();

        // 熔断器快速失败
        if (!circuitBreaker.allowRequest()) {
            log.warn("Circuit breaker open, fast-failing LLM call");
            LLMResponse fallback = LLMResponse.builder()
                    .content("系统繁忙，请稍后再试。")
                    .durationMs(System.currentTimeMillis() - start)
                    .build();
            logUsage("circuit_open", fallback);
            return fallback;
        }

        Map<String, Object> requestBody = buildRequestBody(systemPrompt, history, userMessage, functionDefs);

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                String response = callWithTimeout(requestBody);
                circuitBreaker.recordSuccess();
                LLMResponse parsed = parseResponse(response, start);
                logUsage("success", parsed);
                return parsed;
            } catch (TimeoutException e) {
                log.warn("LLM timeout, attempt {}/{}", attempt + 1, maxRetries + 1);
                if (attempt == maxRetries) {
                    circuitBreaker.recordFailure();
                    LLMResponse fallback = LLMResponse.builder()
                            .content("正在处理您的请求，请稍候...")
                            .durationMs(System.currentTimeMillis() - start)
                            .build();
                    logUsage("timeout_fallback", fallback);
                    return fallback;
                }
                sleepBackoff(attempt);
            } catch (Exception e) {
                log.error("LLM error, attempt {}/{}", attempt + 1, maxRetries + 1, e);
                if (attempt == maxRetries) {
                    circuitBreaker.recordFailure();
                    LLMResponse fallback = LLMResponse.builder()
                            .content("抱歉，系统暂时遇到问题，请稍后再试。")
                            .durationMs(System.currentTimeMillis() - start)
                            .build();
                    logUsage("error_fallback", fallback);
                    return fallback;
                }
                sleepBackoff(attempt);
            }
        }

        // Unreachable，但编译器需要
        circuitBreaker.recordFailure();
        LLMResponse fallback = LLMResponse.builder()
                .content("抱歉，系统暂时遇到问题，请稍后再试。")
                .durationMs(System.currentTimeMillis() - start)
                .build();
        logUsage("unexpected_fallback", fallback);
        return fallback;
    }

    private Map<String, Object> buildRequestBody(String systemPrompt,
                                                  List<Map<String, String>> history,
                                                  String userMessage,
                                                  List<Map<String, Object>> functionDefs) {
        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model);
        requestBody.put("max_tokens", maxTokens);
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

        return requestBody;
    }

    /**
     * 指数退避等待。基准间隔 * 2^attempt。
     * 例如基准 1000ms：attempt 0 → 1s, attempt 1 → 2s, attempt 2 → 4s。
     */
    private void sleepBackoff(int attempt) {
        try {
            long sleepMs = retryBackoffMs * (1L << attempt);
            Thread.sleep(sleepMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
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

        try {
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw e;
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    private void logUsage(String status, LLMResponse response) {
        log.info("LLM call completed: provider={}, model={}, status={}, "
                        + "tokens={}, durationMs={}, functionCall={}, functionName={}",
                providerName(), model, status, response.getTokenUsage(),
                response.getDurationMs(), response.isFunctionCall(),
                response.getFunctionName());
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
