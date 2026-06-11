# 容错机制改进设计

## 概述

为 auto-replay-agent 的核心链路增加重试、熔断、超时控制和全局异常兜底，提升系统在 LLM API 故障、网络波动、工具执行超时等异常场景下的鲁棒性。

## 现状回顾

当前容错能力矩阵：

| 组件 | 重试 | 降级 | 超时控制 | 熔断 |
|------|------|------|---------|------|
| ClaudeProvider | ❌ | ✅ | ✅ | ❌ |
| ToolDispatcher | ✅ | ✅ | ⚠️ 预留未实现 | ❌ |
| IntentEngine | ❌ | ✅ | ❌ | ❌ |
| ReplyGenerator | ❌ | ❌ | ❌ | ❌ |
| ContextTrimmer | ❌ | ✅ | ❌ | ❌ |
| DingTalkAdapter | ❌ | ❌ | ❌ | ❌ |
| WeComAdapter | ❌ | ❌ | ❌ | ❌ |
| CoreEventHandler | ❌ | N/A | ❌ | ❌ |

## 改进目标

1. LLM 调用（ClaudeProvider）增加指数退避重试 + 熔断器保护
2. 工具执行（ToolDispatcher）接入预留的 timeoutSeconds，实现真正的超时控制
3. 平台适配器（DingTalkAdapter / WeComAdapter）回复推送失败增加重试
4. 添加 SimpleCircuitBreaker 防止持续故障时每次都等待超时
5. CoreEventHandler 外层增加 try-catch，防止意外异常导致异步任务静默失败

## 架构设计

```
CoreEventHandler (新增 try-catch 安全网)
  │
  ├── MessageRouter (不变)
  ├── ContentFilter (不变)
  ├── ContextTrimmer (不变)
  │     └── LLM 调用 ─── SimpleCircuitBreaker + 指数退避重试
  ├── IntentEngine (不变)
  │     └── LLM 调用 ─── 同上
  ├── ToolDispatcher (新增 Future.get(timeout) 超时控制)
  │     └── ExecutorService.submit + Future.get(timeoutSeconds)
  ├── ReplyGenerator (不变)
  │     └── LLM 调用 ─── 同上
  └── Adapter.sendReply() (新增指数退避重试)
        └── 最多 2 次，间隔 1s / 2s
```

## 新增组件

### SimpleCircuitBreaker

位置：`agent-core/src/main/java/com/autoreplay/core/llm/SimpleCircuitBreaker.java`

轻量级内存熔断器，零外部依赖。

状态机：

```
        ┌─────────┐  连续失败 >= threshold   ┌──────┐
        │ CLOSED  │ ───────────────────────→ │ OPEN │
        │ (正常)  │                           │(快断)│
        └────┬────┘                           └──┬───┘
             ↑                                   │
             │ 试探成功                          │ 冷却时间到
             │                                   ↓
             │                            ┌──────────┐
             └─────────────────────────── │ HALF_OPEN│
                     试探失败重新断开       │(半开试探)│
                                          └──────────┘
```

| 属性 | 默认值 | 说明 |
|------|--------|------|
| `failureThreshold` | 5 | 连续失败 N 次后打开熔断 |
| `cooldownSeconds` | 30 | 熔断打开后冷却时间（秒） |
| `consecutiveFailures` | - | 当前连续失败计数 |
| `lastFailureTime` | - | 上次失败时间戳（毫秒） |
| `state` | CLOSED | 当前状态 |

核心方法：

- `boolean allowRequest()` — CLOSED 直接放行；OPEN 检查 cooling 是否到期（到期转 HALF_OPEN 放行）；HALF_OPEN 不放行（只允许一个试探请求）
- `void recordSuccess()` — 重置 consecutiveFailures → 0，状态 → CLOSED
- `void recordFailure()` — consecutiveFailures++，达标则状态 → OPEN 并记录 lastFailureTime
- `CircuitState getState()` — 返回当前状态（用于监控/日志）

线程安全：使用 `synchronized` 保护状态变更，并发场景下状态一致性有保障。

## 改造详情

### 1. ClaudeProvider — 集成熔断 + 指数退避重试

**改造文件：** `agent-core/src/main/java/com/autoreplay/core/llm/ClaudeProvider.java`

**改造内容：**

在 `chat()` 方法中插入熔断检查和重试循环：

```
chat() 流程：
  1. 记录开始时间
  2. 熔断检查 → allowRequest() == false → 立即返回友好提示
  3. 进入重试循环（最多 maxRetries 次）
     a. 调用 callWithTimeout() 发起 HTTP 请求
     b. 成功 → recordSuccess() → parseResponse() → 返回
     c. 超时 → 记录 warn 日志 → 退避等待 → 继续重试
     d. 其他异常 → 记录 error 日志 → 退避等待 → 继续重试
  4. 重试耗尽 → recordFailure() → 返回兜底文案
```

退避计算：`backoff = retryBackoffMs * 2^attempt` ms，即 1s → 2s → 4s → 8s

新增配置项：

| 配置 | 环境变量 | 默认值 |
|------|---------|--------|
| `app.llm.max-retries` | `LLM_MAX_RETRIES` | 3 |
| `app.llm.retry-backoff-ms` | `LLM_RETRY_BACKOFF_MS` | 1000 |
| `app.llm.circuit-breaker.failure-threshold` | `CB_FAILURE_THRESHOLD` | 5 |
| `app.llm.circuit-breaker.cooldown-seconds` | `CB_COOLDOWN_SECONDS` | 30 |

**注意：** ContextTrimmer 和 IntentEngine 都通过 `LLMProvider.chat()` 调用 LLM，自动获得重试 + 熔断保护，无需单独改造。

### 2. ToolDispatcher — 接入超时控制

**改造文件：** `agent-tool/src/main/java/com/autoreplay/tool/dispatcher/ToolDispatcher.java`

**改造内容：**

- 新增 `ExecutorService` 字段（`Executors.newCachedThreadPool()`）
- 在重试循环内，用 `executor.submit(() -> tool.execute(params))` 提交工具调用
- 通过 `Future.get(timeoutSeconds, TimeUnit.SECONDS)` 实现超时控制
- 捕获 `TimeoutException` → 记录 warn 日志 → 进入重试循环
- 重试耗尽 → 返回 `ToolResult.fail("Tool execution timeout after retries")`

**注意：** timeoutSeconds 参数已经注入（`@Value("${app.tool.timeout-seconds:15}")`），只是没有使用。本次改造将其接入实际执行流程。

### 3. 平台适配器 — 推送加重试

**改造文件：**
- `agent-adapter/src/main/java/com/autoreplay/adapter/dingtalk/DingTalkAdapter.java`
- `agent-adapter/src/main/java/com/autoreplay/adapter/wecom/WeComAdapter.java`

**改造内容：**

在 `sendReply()` 方法中加入重试循环：

```
sendReply() 流程：
  1. 进入重试循环（最多 2 次）
  2. 执行现有发送逻辑
  3. 成功 → log.info → return
  4. 失败（含网络异常、HTTP 非 2xx 等）
     a. 记录 error 日志（含 attempt 信息）
     b. 最后一次 → 记录完整错误 + 截断的回复内容前 100 字符 → return
     c. 非最后一次 → 退避等待 1s / 2s → 继续重试
```

退避间隔：1s → 2s（共 2 次重试，总计最多 3 次尝试）。

重试次数硬编码（不在配置中暴露），因为推送重试是基础保障，不应成为用户可调的配置项。

### 4. CoreEventHandler — 外层 try-catch

**改造文件：** `agent-boot/src/main/java/com/autoreplay/CoreEventHandler.java`

**改造内容：**

将 `handleMessage()` 方法的整个方法体包裹在 `try-catch(Exception)` 中：

```java
@EventListener
public void handleMessage(MessageReceivedEvent event) {
    MessageDTO msg = event.getMessage();
    try {
        // 现有的 10 步处理逻辑（完全不变）
    } catch (Exception e) {
        log.error("Unhandled exception in pipeline: session={}, sender={}, content={}",
                  msg.getConversationId(), msg.getSenderId(),
                  truncate(msg.getContent(), 200), e);
    }
}
```

关键点：
- 只捕获 `Exception`（不捕获 `Error`，如 `OutOfMemoryError` 应让 JVM 处理）
- 记录完整上下文：session、sender、content 前 200 字符、完整堆栈
- 不再向上抛出，确保单条消息处理失败不影响后续消息

## 文件变更清单

| 文件 | 操作 | 内容 |
|------|------|------|
| `agent-core/.../llm/SimpleCircuitBreaker.java` | **新增** | 轻量级熔断器（~100 行） |
| `agent-core/.../llm/ClaudeProvider.java` | **改造** | 注入 CircuitBreaker + 重试循环（~30 行变更） |
| `agent-tool/.../dispatcher/ToolDispatcher.java` | **改造** | ExecutorService + Future.get(timeout)（~15 行变更） |
| `agent-adapter/.../dingtalk/DingTalkAdapter.java` | **改造** | sendReply 加重试循环（~15 行变更） |
| `agent-adapter/.../wecom/WeComAdapter.java` | **改造** | sendReply 加重试循环（~15 行变更） |
| `agent-boot/.../CoreEventHandler.java` | **改造** | 外层 try-catch（~5 行新增） |
| `agent-boot/.../application.yml` | **改造** | 新增熔断和重试配置项 |
| `.env.example` | **改造** | 新增环境变量示例 |

## 配置项汇总

```yaml
app:
  llm:
    timeout-seconds: ${LLM_TIMEOUT_SECONDS:10}
    max-retries: ${LLM_MAX_RETRIES:3}                         # 新增
    retry-backoff-ms: ${LLM_RETRY_BACKOFF_MS:1000}            # 新增
    circuit-breaker:                                          # 新增整个块
      failure-threshold: ${CB_FAILURE_THRESHOLD:5}
      cooldown-seconds: ${CB_COOLDOWN_SECONDS:30}
    claude:
      api-key: ${CLAUDE_API_KEY:}
      model: ${CLAUDE_MODEL:claude-opus-4-8}
    qianwen:
      api-key: ${QIANWEN_API_KEY:}
      model: ${QIANWEN_MODEL:qwen-max}
  tool:
    max-retries: ${TOOL_MAX_RETRIES:2}
    timeout-seconds: ${TOOL_TIMEOUT_SECONDS:15}               # 已有，本次接入实现
```

## 测试策略

1. **SimpleCircuitBreaker 单元测试** — 验证状态转换：CLOSED→OPEN（连续失败达标）、OPEN→HALF_OPEN（冷却后）、HALF_OPEN→CLOSED（试探成功）、HALF_OPEN→OPEN（试探失败）
2. **ClaudeProvider 重试测试** — 模拟网络超时/异常，验证重试次数和退避间隔
3. **ClaudeProvider 熔断测试** — 连续失败达标后快速失败，不等待超时
4. **ToolDispatcher 超时测试** — 模拟工具执行超时，验证 TimeoutException 捕获和重试
5. **适配器重试测试** — 模拟推送失败，验证重试和日志记录
6. **CoreEventHandler 异常兜底测试** — 模拟 NPE，验证 catch 块记录完整上下文
