# Resilience Improvements Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add retry, circuit breaker, timeout control, and error-handling safety net across the core message processing pipeline.

**Architecture:** One new component (`SimpleCircuitBreaker` — a lightweight in-memory circuit breaker with CLOSED/OPEN/HALF_OPEN states) + targeted modifications to five existing files. No external dependencies. Exponential backoff retry for LLM calls and adapter pushes. Future.get(timeout) for tool execution. Outer try-catch in CoreEventHandler as a last-resort safety net.

**Tech Stack:** Java 21, Spring Boot 3.2, Spring RestTemplate, Lombok, SLF4J

---

## File Map

| File | Role | Action |
|------|------|--------|
| `agent-core/.../llm/SimpleCircuitBreaker.java` | Lightweight circuit breaker | **Create** |
| `agent-core/.../llm/ClaudeProvider.java` | Anthropic API wrapper | **Modify** |
| `agent-tool/.../dispatcher/ToolDispatcher.java` | Tool execution + retry | **Modify** |
| `agent-adapter/.../dingtalk/DingTalkAdapter.java` | DingTalk platform adapter | **Modify** |
| `agent-adapter/.../wecom/WeComAdapter.java` | WeCom platform adapter | **Modify** |
| `agent-boot/.../CoreEventHandler.java` | Central message orchestrator | **Modify** |
| `agent-boot/.../application.yml` | Application configuration | **Modify** |
| `.env.example` | Environment variable template | **Modify** |

---

### Task 1: Create SimpleCircuitBreaker

**Files:**
- Create: `agent-core/src/main/java/com/autoreplay/core/llm/SimpleCircuitBreaker.java`

- [ ] **Step 1: Write SimpleCircuitBreaker class**

```java
package com.autoreplay.core.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 轻量级内存熔断器 —— 保护 LLM 调用在持续故障时快速失败。
 *
 * <h3>状态机</h3>
 * <pre>
 *   CLOSED ──连续失败达标──→ OPEN
 *     ↑                      │
 *     │ 试探成功              │ 冷却到期
 *     │                      ↓
 *     └──────────────── HALF_OPEN
 *           试探失败 → 回到 OPEN
 * </pre>
 *
 * <h3>使用方式</h3>
 * <pre>{@code
 * if (!circuitBreaker.allowRequest()) { return fallback(); }
 * try {
 *     doCall();
 *     circuitBreaker.recordSuccess();
 * } catch (Exception e) {
 *     circuitBreaker.recordFailure();
 *     return fallback();
 * }
 * }</pre>
 */
public class SimpleCircuitBreaker {

    private static final Logger log = LoggerFactory.getLogger(SimpleCircuitBreaker.class);

    private enum State { CLOSED, OPEN, HALF_OPEN }

    private final int failureThreshold;
    private final long cooldownMs;

    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong lastFailureTimeMs = new AtomicLong(0);
    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);

    /**
     * @param failureThreshold 连续失败多少次后打开熔断
     * @param cooldownSeconds  熔断打开后冷却多少秒进入半开状态
     */
    public SimpleCircuitBreaker(int failureThreshold, int cooldownSeconds) {
        this.failureThreshold = failureThreshold;
        this.cooldownMs = cooldownSeconds * 1000L;
    }

    /**
     * 检查当前是否允许请求通过。
     *
     * <ul>
     *   <li>CLOSED — 直接放行</li>
     *   <li>OPEN — 检查冷却时间。到期则转 HALF_OPEN 并放行；未到期则拒绝</li>
     *   <li>HALF_OPEN — 拒绝（同一时刻只允许一个试探请求，由放行后状态自然控制）</li>
     * </ul>
     */
    public boolean allowRequest() {
        State current = state.get();

        if (current == State.CLOSED) {
            return true;
        }

        if (current == State.OPEN) {
            long elapsed = System.currentTimeMillis() - lastFailureTimeMs.get();
            if (elapsed >= cooldownMs) {
                // 冷却到期，转 HALF_OPEN 并允许试探
                if (state.compareAndSet(State.OPEN, State.HALF_OPEN)) {
                    log.info("Circuit breaker: OPEN → HALF_OPEN (cooldown elapsed)");
                    return true;
                }
                // CAS 失败说明其他线程抢先了，退回到 OPEN 处理
                return false;
            }
            // 冷却未到期，快速失败
            log.debug("Circuit breaker OPEN, request rejected ({}ms remaining)",
                    cooldownMs - elapsed);
            return false;
        }

        // HALF_OPEN: 已有试探请求在进行中，拒绝后续请求
        return false;
    }

    /**
     * 记录一次成功调用。连续失败计数归零，状态回到 CLOSED。
     */
    public void recordSuccess() {
        consecutiveFailures.set(0);
        State prev = state.getAndSet(State.CLOSED);
        if (prev != State.CLOSED) {
            log.info("Circuit breaker: {} → CLOSED (probe succeeded)", prev);
        }
    }

    /**
     * 记录一次失败调用。连续失败达到阈值则打开熔断。
     */
    public void recordFailure() {
        int failures = consecutiveFailures.incrementAndGet();
        lastFailureTimeMs.set(System.currentTimeMillis());

        if (failures >= failureThreshold && state.get() != State.OPEN) {
            if (state.compareAndSet(State.CLOSED, State.OPEN)
                    || state.compareAndSet(State.HALF_OPEN, State.OPEN)) {
                log.warn("Circuit breaker: → OPEN after {} consecutive failures", failures);
            }
        }
    }

    /**
     * 暴露当前状态供监控/日志使用。
     */
    public String getState() {
        return state.get().name();
    }

    /**
     * 重置熔断器到 CLOSED 状态（供手动恢复或测试使用）。
     */
    public void reset() {
        consecutiveFailures.set(0);
        lastFailureTimeMs.set(0);
        state.set(State.CLOSED);
        log.info("Circuit breaker manually reset to CLOSED");
    }
}
```

- [ ] **Step 2: Verify compilation**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent && mvn compile -pl agent-core -q
```

Expected: BUILD SUCCESS

- [ ] **Step 3: Commit**

```bash
git add agent-core/src/main/java/com/autoreplay/core/llm/SimpleCircuitBreaker.java
git commit -m "feat: add SimpleCircuitBreaker for LLM call protection"
```

---

### Task 2: Integrate retry + circuit breaker into ClaudeProvider

**Files:**
- Modify: `agent-core/src/main/java/com/autoreplay/core/llm/ClaudeProvider.java` (lines 1-185)

- [ ] **Step 1: Inject CircuitBreaker and retry config into ClaudeProvider constructor**

Replace the constructor (lines 51-59) with:

```java
    /** 熔断器，防止持续故障时每次都等待超时 */
    private final SimpleCircuitBreaker circuitBreaker;
    /** 最大重试次数（不含首次调用，默认 3） */
    private final int maxRetries;
    /** 退避基准间隔（毫秒） */
    private final long retryBackoffMs;

    public ClaudeProvider(
            @Value("${app.llm.claude.api-key}") String apiKey,
            @Value("${app.llm.claude.model:claude-opus-4-8}") String model,
            @Value("${app.llm.timeout-seconds:10}") int timeoutSeconds,
            @Value("${app.llm.max-retries:3}") int maxRetries,
            @Value("${app.llm.retry-backoff-ms:1000}") long retryBackoffMs,
            @Value("${app.llm.circuit-breaker.failure-threshold:5}") int cbFailureThreshold,
            @Value("${app.llm.circuit-breaker.cooldown-seconds:30}") int cbCooldownSeconds) {
        this.apiKey = apiKey;
        this.model = model;
        this.maxRetries = maxRetries;
        this.retryBackoffMs = retryBackoffMs;
        this.restTemplate = new RestTemplate();
        this.executor = Executors.newSingleThreadExecutor();
        this.circuitBreaker = new SimpleCircuitBreaker(cbFailureThreshold, cbCooldownSeconds);
    }
```

- [ ] **Step 2: Replace the chat() method with retry + circuit breaker logic**

Replace lines 84-124 with:

```java
    @Override
    public LLMResponse chat(String systemPrompt,
                            List<Map<String, String>> history,
                            String userMessage,
                            List<Map<String, Object>> functionDefs) {

        long start = System.currentTimeMillis();

        // 熔断器快速失败
        if (!circuitBreaker.allowRequest()) {
            log.warn("Circuit breaker open, fast-failing LLM call");
            return LLMResponse.builder()
                    .content("系统繁忙，请稍后再试。")
                    .durationMs(System.currentTimeMillis() - start)
                    .build();
        }

        Map<String, Object> requestBody = buildRequestBody(systemPrompt, history, userMessage, functionDefs);

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                String response = callWithTimeout(requestBody);
                circuitBreaker.recordSuccess();
                return parseResponse(response, start);
            } catch (TimeoutException e) {
                log.warn("LLM timeout, attempt {}/{}", attempt + 1, maxRetries + 1);
                if (attempt == maxRetries) {
                    circuitBreaker.recordFailure();
                    return LLMResponse.builder()
                            .content("正在处理您的请求，请稍候...")
                            .durationMs(System.currentTimeMillis() - start)
                            .build();
                }
                sleepBackoff(attempt);
            } catch (Exception e) {
                log.error("LLM error, attempt {}/{}", attempt + 1, maxRetries + 1, e);
                if (attempt == maxRetries) {
                    circuitBreaker.recordFailure();
                    return LLMResponse.builder()
                            .content("抱歉，系统暂时遇到问题，请稍后再试。")
                            .durationMs(System.currentTimeMillis() - start)
                            .build();
                }
                sleepBackoff(attempt);
            }
        }

        // Unreachable，但编译器需要
        circuitBreaker.recordFailure();
        return LLMResponse.builder()
                .content("抱歉，系统暂时遇到问题，请稍后再试。")
                .durationMs(System.currentTimeMillis() - start)
                .build();
    }
```

- [ ] **Step 3: Extract request body building to a helper method**

Add `buildRequestBody()` method (extracts lines 92-106 into a separate method to keep chat() clean):

```java
    private Map<String, Object> buildRequestBody(String systemPrompt,
                                                  List<Map<String, String>> history,
                                                  String userMessage,
                                                  List<Map<String, Object>> functionDefs) {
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

        return requestBody;
    }
```

- [ ] **Step 4: Add sleepBackoff helper method**

```java
    /**
     * 指数退避等待。基准间隔 * 2^attempt。
     * 例如基准 1000ms：attempt 0 → 1s, attempt 1 → 2s, attempt 2 → 4s。
     */
    private void sleepBackoff(int attempt) {
        try {
            long sleepMs = retryBackoffMs * (1L << attempt); // 2^attempt
            Thread.sleep(sleepMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
```

- [ ] **Step 5: Update Javadoc for the chat() method**

Replace the Javadoc block above `chat()` (lines 61-83) with:

```java
    /**
     * 调用 Claude Messages API 进行对话或 Function Calling。
     *
     * <p>请求体结构：
     * <pre>{@code
     * {
     *   "model": "claude-opus-4-8",
     *   "max_tokens": 1024,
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
```

- [ ] **Step 6: Verify compilation**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent && mvn compile -pl agent-core -q
```

Expected: BUILD SUCCESS

- [ ] **Step 7: Commit**

```bash
git add agent-core/src/main/java/com/autoreplay/core/llm/ClaudeProvider.java
git commit -m "feat: add exponential backoff retry and circuit breaker to ClaudeProvider"
```

---

### Task 3: Wire timeout control into ToolDispatcher

**Files:**
- Modify: `agent-tool/src/main/java/com/autoreplay/tool/dispatcher/ToolDispatcher.java` (lines 1-117)

- [ ] **Step 1: Add ExecutorService field and update constructor**

Replace the field declarations and constructor (lines 41-56) with:

```java
    private final ToolRegistry registry;
    /** 最大重试次数（不含首次调用） */
    private final int maxRetries;
    /** 工具执行超时秒数 */
    private final int timeoutSeconds;
    /** 线程池，用于工具调用超时控制 */
    private final ExecutorService executor;

    public ToolDispatcher(
            ToolRegistry registry,
            @Value("${app.tool.max-retries:2}") int maxRetries,
            @Value("${app.tool.timeout-seconds:15}") int timeoutSeconds) {
        this.registry = registry;
        this.maxRetries = maxRetries;
        this.timeoutSeconds = timeoutSeconds;
        this.executor = Executors.newCachedThreadPool();
    }
```

Add the import at the top:

```java
import java.util.concurrent.*;
```

(replace the existing `import java.util.List; import java.util.Map; import java.util.Optional;` with adding the concurrent import alongside them — note that `List`, `Map`, `Optional` are already there)

- [ ] **Step 2: Wrap tool execution with Future.get(timeout) in the retry loop**

Replace the for-loop body in `dispatch()` (lines 85-107) with:

```java
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                log.info("Executing tool: {}, attempt: {}/{}",
                        toolName, attempt + 1, maxRetries + 1);
                Future<ToolResult> future = executor.submit(() -> tool.execute(params));
                ToolResult result = future.get(timeoutSeconds, TimeUnit.SECONDS);
                log.info("Tool {} completed: success={}, duration={}ms",
                        toolName, result.isSuccess(), result.getDurationMs());
                return result;
            } catch (TimeoutException e) {
                log.warn("Tool {} timeout after {}s, attempt: {}/{}",
                        toolName, timeoutSeconds, attempt + 1, maxRetries + 1);
                if (attempt == maxRetries) {
                    return ToolResult.fail(
                            "Tool execution timeout after "
                                    + (maxRetries + 1) + " attempts",
                            System.currentTimeMillis() - start);
                }
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return ToolResult.fail("Interrupted during retry",
                            System.currentTimeMillis() - start);
                }
            } catch (Exception e) {
                log.error("Tool {} attempt {} failed", toolName, attempt + 1, e);
                if (attempt == maxRetries) {
                    return ToolResult.fail(
                            "Tool execution failed after "
                                    + (maxRetries + 1) + " attempts: "
                                    + e.getMessage(),
                            System.currentTimeMillis() - start);
                }
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return ToolResult.fail("Interrupted during retry",
                            System.currentTimeMillis() - start);
                }
            }
        }
```

- [ ] **Step 3: Update the Javadoc @param entry for timeoutSeconds**

Replace the Javadoc block above the constructor section (update the existing "预留的工具超时秒数" description) — the `@Value` annotation Javadoc at line 46 should now say:

```java
    /** 工具执行超时秒数（通过 Future.get(timeout) 实现） */
    private final int timeoutSeconds;
```

Also update the class-level Javadoc at lines 32-37 to replace:
```
 *   <li>{@code app.tool.timeout-seconds} — 预留超时配置（默认 15）</li>
```
with:
```
 *   <li>{@code app.tool.timeout-seconds} — 工具执行超时秒数（默认 15）</li>
```

- [ ] **Step 4: Verify compilation**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent && mvn compile -pl agent-tool -q
```

Expected: BUILD SUCCESS

- [ ] **Step 5: Commit**

```bash
git add agent-tool/src/main/java/com/autoreplay/tool/dispatcher/ToolDispatcher.java
git commit -m "feat: wire timeout control into ToolDispatcher via Future.get(timeout)"
```

---

### Task 4: Add retry to DingTalkAdapter.sendReply()

**Files:**
- Modify: `agent-adapter/src/main/java/com/autoreplay/adapter/dingtalk/DingTalkAdapter.java` (lines 101-120)

- [ ] **Step 1: Replace sendReply() with retry logic**

Replace lines 101-120 with:

```java
    @Override
    public void sendReply(ReplyDTO reply) {
        int maxRetries = 2;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                String url = "https://oapi.dingtalk.com/robot/sendBySession?session="
                        + reply.getConversationId();
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);

                String body = String.format(
                        "{\"msgtype\":\"text\",\"text\":{\"content\":\"%s\"}}",
                        reply.getContent().replace("\"", "\\\""));

                HttpEntity<String> request = new HttpEntity<>(body, headers);
                ResponseEntity<String> response = restTemplate.exchange(
                        url, HttpMethod.POST, request, String.class);
                log.info("DingTalk reply sent, status: {}", response.getStatusCode());
                return; // 成功即退出
            } catch (Exception e) {
                log.error("Failed to send DingTalk reply, attempt {}/{}",
                        attempt + 1, maxRetries + 1, e);
                if (attempt == maxRetries) {
                    String preview = reply.getContent() != null
                            ? reply.getContent().substring(0,
                                    Math.min(100, reply.getContent().length()))
                            : "<null>";
                    log.error("DingTalk reply permanently failed after {} attempts, "
                            + "receiver={}, content preview: {}",
                            maxRetries + 1, reply.getReceiverId(), preview);
                    return;
                }
                try {
                    Thread.sleep(1000L * (attempt + 1)); // 1s, 2s
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }
```

- [ ] **Step 2: Verify compilation**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent && mvn compile -pl agent-adapter -q
```

Expected: BUILD SUCCESS

- [ ] **Step 3: Commit**

```bash
git add agent-adapter/src/main/java/com/autoreplay/adapter/dingtalk/DingTalkAdapter.java
git commit -m "feat: add exponential backoff retry to DingTalkAdapter.sendReply"
```

---

### Task 5: Add retry to WeComAdapter.sendReply()

**Files:**
- Modify: `agent-adapter/src/main/java/com/autoreplay/adapter/wecom/WeComAdapter.java` (lines 121-169)

- [ ] **Step 1: Replace sendReply() with retry logic**

Replace lines 121-169 with:

```java
    @Override
    public void sendReply(ReplyDTO reply) {
        int maxRetries = 2;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                // 构建回复 XML
                long now = System.currentTimeMillis() / 1000;
                String replyXml = String.format(
                        "<xml>" +
                        "<ToUserName><![CDATA[%s]]></ToUserName>" +
                        "<FromUserName><![CDATA[%s]]></FromUserName>" +
                        "<CreateTime>%d</CreateTime>" +
                        "<MsgType><![CDATA[text]]></MsgType>" +
                        "<Content><![CDATA[%s]]></Content>" +
                        "</xml>",
                        reply.getReceiverId(), corpId, now,
                        reply.getContent());

                // 加密回复
                String encrypted = cryptUtil.encrypt(replyXml);

                // 生成签名
                String nonce = String.valueOf((int) (Math.random() * 1000000000));
                String timestamp = String.valueOf(now);

                // 实际发送通过 HTTP POST 到企业微信 API
                String accessToken = getAccessToken();
                String url = "https://qyapi.weixin.qq.com/cgi-bin/message/send"
                        + "?access_token=" + accessToken;

                String body = String.format(
                        "{\"touser\":\"%s\",\"msgtype\":\"text\"," +
                        "\"agentid\":%s,\"text\":{\"content\":\"%s\"}}",
                        reply.getReceiverId(), agentId,
                        reply.getContent().replace("\"", "\\\""));

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                HttpEntity<String> request = new HttpEntity<>(body, headers);

                ResponseEntity<String> response = restTemplate.exchange(
                        url, HttpMethod.POST, request, String.class);
                log.info("WeCom reply sent, status: {}", response.getStatusCode());
                return; // 成功即退出
            } catch (Exception e) {
                log.error("Failed to send WeCom reply, attempt {}/{}",
                        attempt + 1, maxRetries + 1, e);
                if (attempt == maxRetries) {
                    String preview = reply.getContent() != null
                            ? reply.getContent().substring(0,
                                    Math.min(100, reply.getContent().length()))
                            : "<null>";
                    log.error("WeCom reply permanently failed after {} attempts, "
                            + "receiver={}, content preview: {}",
                            maxRetries + 1, reply.getReceiverId(), preview);
                    return;
                }
                try {
                    Thread.sleep(1000L * (attempt + 1)); // 1s, 2s
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }
```

- [ ] **Step 2: Verify compilation**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent && mvn compile -pl agent-adapter -q
```

Expected: BUILD SUCCESS

- [ ] **Step 3: Commit**

```bash
git add agent-adapter/src/main/java/com/autoreplay/adapter/wecom/WeComAdapter.java
git commit -m "feat: add exponential backoff retry to WeComAdapter.sendReply"
```

---

### Task 6: Add outer try-catch safety net to CoreEventHandler

**Files:**
- Modify: `agent-boot/src/main/java/com/autoreplay/CoreEventHandler.java` (lines 115-207)

- [ ] **Step 1: Wrap handleMessage body in try-catch**

Replace the `handleMessage` method (lines 115-207) with:

```java
    @Async
    @EventListener
    public void handleMessage(MessageReceivedEvent event) {
        MessageDTO msg = event.getMessage();
        try {
            log.info("Processing message: session={}, sender={}",
                    msg.getConversationId(), msg.getSenderId());

            // 1. 消息路由：白名单 + 限流
            if (!messageRouter.shouldProcess(msg)) {
                log.info("Message rejected by router: sender={}", msg.getSenderId());
                return;
            }

            // 2. 保存用户消息到记忆
            Message userMsg = Message.builder()
                    .sessionId(msg.getConversationId())
                    .role("user")
                    .content(msg.getContent())
                    .createdAt(Instant.now())
                    .build();
            memoryService.append(msg.getConversationId(), userMsg);
            pgMemoryStore.save(userMsg);

            // 3. 内容安全检查
            ContentFilter.Result filterResult = contentFilter.check(msg.getContent());
            if (!filterResult.isSafe()) {
                log.warn("Message filtered: {}", filterResult.getReason());
                return;
            }

            // 4. 加载上下文 + 滑动窗口摘要压缩
            List<Message> context = memoryService.getContext(msg.getConversationId());
            String existingSummary = memoryService.getSummary(msg.getConversationId());
            TrimResult trimmed = contextTrimmer.trimWithSummary(context, existingSummary);

            // 构建 LLM 用的历史列表：摘要作为 system 消息前置
            List<Map<String, String>> history = new ArrayList<>();
            if (trimmed.hasSummary()) {
                Map<String, String> summaryEntry = new HashMap<>();
                summaryEntry.put("role", "system");
                summaryEntry.put("content", "[历史对话摘要]\n" + trimmed.getSummary());
                history.add(summaryEntry);
            }
            history.addAll(convertToHistory(trimmed.getRecentMessages()));

            // 5. 意图识别（传入可用工具列表 + 含摘要的上下文）
            List<Map<String, Object>> availableTools = toolDispatcher.getAvailableTools();
            IntentResult intent = intentEngine.classify(
                    msg.getContent(), history, availableTools);

            // 6. 工具调用（如果需要）
            String toolResult = "";
            if (intent.isNeedTool() && intent.getSuggestedTool() != null) {
                ToolResult tr = toolDispatcher.dispatch(
                        intent.getSuggestedTool(),
                        intent.getToolParams() != null
                                ? intent.getToolParams() : Map.of());
                toolResult = tr.isSuccess() ? tr.getData()
                        : "工具执行失败: " + tr.getErrorMessage();
            }

            // 7. 生成回复（含摘要的上下文）
            String replyContent = replyGenerator.generate(
                    msg.getContent(), toolResult, history);

            // 8. 持久化新的摘要（如果有更新）
            if (trimmed.isSummaryUpdated() && trimmed.hasSummary()) {
                memoryService.saveSummary(msg.getConversationId(), trimmed.getSummary());
            }

            // 9. 保存 Agent 回复到记忆
            Message agentMsg = Message.builder()
                    .sessionId(msg.getConversationId())
                    .role("agent")
                    .content(replyContent)
                    .intentType(intent.getIntentType())
                    .createdAt(Instant.now())
                    .build();
            memoryService.append(msg.getConversationId(), agentMsg);
            pgMemoryStore.save(agentMsg);

            // 10. 推送回复（按平台选择适配器）
            ReplyDTO reply = ReplyDTO.builder()
                    .conversationId(msg.getConversationId())
                    .receiverId(msg.getSenderId())
                    .content(replyContent)
                    .build();
            getAdapter(msg.getPlatform()).sendReply(reply);

            log.info("Message processed: session={}, intent={}, tool={}, summaryUpdated={}",
                    msg.getConversationId(), intent.getIntentType(),
                    intent.getSuggestedTool(), trimmed.isSummaryUpdated());

        } catch (Exception e) {
            log.error("Unhandled exception in message pipeline: "
                    + "session={}, sender={}, content={}",
                    msg.getConversationId(), msg.getSenderId(),
                    msg.getContent() != null
                            ? msg.getContent().substring(0,
                                    Math.min(200, msg.getContent().length()))
                            : "<null>", e);
        }
    }
```

- [ ] **Step 2: Verify compilation**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent && mvn compile -pl agent-boot -q
```

Expected: BUILD SUCCESS

- [ ] **Step 3: Commit**

```bash
git add agent-boot/src/main/java/com/autoreplay/CoreEventHandler.java
git commit -m "feat: add outer try-catch safety net to CoreEventHandler"
```

---

### Task 7: Update configuration files

**Files:**
- Modify: `agent-boot/src/main/resources/application.yml` (lines 40-48)
- Modify: `.env.example` (lines 14-19, 34-35)

- [ ] **Step 1: Add new LLM config block in application.yml**

Replace the `llm:` block (lines 40-48) with:

```yaml
  llm:
    provider: ${LLM_PROVIDER:claude}
    timeout-seconds: ${LLM_TIMEOUT_SECONDS:10}
    max-retries: ${LLM_MAX_RETRIES:3}
    retry-backoff-ms: ${LLM_RETRY_BACKOFF_MS:1000}
    circuit-breaker:
      failure-threshold: ${CB_FAILURE_THRESHOLD:5}
      cooldown-seconds: ${CB_COOLDOWN_SECONDS:30}
    claude:
      api-key: ${CLAUDE_API_KEY:}
      model: ${CLAUDE_MODEL:claude-opus-4-8}
    qianwen:
      api-key: ${QIANWEN_API_KEY:}
      model: ${QIANWEN_MODEL:qwen-max}
```

- [ ] **Step 2: Add new env vars in .env.example**

Replace the LLM section (lines 14-19) with:

```bash
# ============ LLM 配置 ============
LLM_PROVIDER=claude
CLAUDE_API_KEY=sk-ant-xxxxxxxxx
CLAUDE_MODEL=claude-opus-4-8
QIANWEN_API_KEY=sk-xxxxxxxxx
QIANWEN_MODEL=qwen-max
LLM_TIMEOUT_SECONDS=10
LLM_MAX_RETRIES=3
LLM_RETRY_BACKOFF_MS=1000
CB_FAILURE_THRESHOLD=5
CB_COOLDOWN_SECONDS=30
```

- [ ] **Step 3: Verify full project compilation**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent && mvn compile -q
```

Expected: BUILD SUCCESS

- [ ] **Step 4: Commit**

```bash
git add agent-boot/src/main/resources/application.yml .env.example
git commit -m "chore: add circuit breaker and retry configuration entries"
```

---

### Task 8: Final verification

- [ ] **Step 1: Full project compile and verify all modules**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent && mvn compile
```

Expected: BUILD SUCCESS for all modules (agent-core, agent-memory, agent-tool, agent-adapter, agent-boot)

- [ ] **Step 2: Verify git log**

```bash
git log --oneline -10
```

Expected: All 7 commits present in order.

---

## Self-Review

**1. Spec coverage:**
- ✅ SimpleCircuitBreaker → Task 1
- ✅ ClaudeProvider retry + circuit breaker → Task 2
- ✅ ToolDispatcher timeout → Task 3
- ✅ DingTalkAdapter sendReply retry → Task 4
- ✅ WeComAdapter sendReply retry → Task 5
- ✅ CoreEventHandler try-catch → Task 6
- ✅ Configuration updates → Task 7

**2. Placeholder scan:** No TBD, TODO, or vague instructions. All code blocks are complete.

**3. Type consistency:**
- `SimpleCircuitBreaker` constructor: `(int failureThreshold, int cooldownSeconds)` → used consistently in Task 2
- `sleepBackoff(int attempt)` → used in Task 2 chat() loop
- `buildRequestBody()` → returns `Map<String, Object>`, consumed by `callWithTimeout()` — consistent
- `ToolDispatcher` has same `dispatch(String, Map)` signature → used in CoreEventHandler unchanged
- All `sendReply(ReplyDTO)` signatures unchanged → used in CoreEventHandler unchanged
