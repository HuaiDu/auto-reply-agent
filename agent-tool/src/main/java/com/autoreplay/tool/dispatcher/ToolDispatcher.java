package com.autoreplay.tool.dispatcher;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.*;

/**
 * 工具调度引擎 —— LLM Function Calling 的执行层。
 *
 * <p>职责：
 * <ol>
 *   <li>从 {@link ToolRegistry} 按名称查找 ToolProvider</li>
 *   <li>执行工具调用，最多重试 {@code maxRetries} 次</li>
 *   <li>每次重试间隔 500ms，给下游系统恢复时间</li>
 *   <li>记录执行耗时、成功/失败状态</li>
 * </ol>
 *
 * <p>容错设计：
 * <ul>
 *   <li>Tool 不存在 → 立即返回失败（不重试）</li>
 *   <li>Tool 抛出异常 → 重试（可配置次数，默认 2 次）</li>
 *   <li>所有重试耗尽 → 返回带详细错误信息的 ToolResult</li>
 * </ul>
 *
 * <p>配置项（application.yml → 环境变量）：
 * <ul>
 *   <li>{@code app.tool.max-retries} — 最大重试次数（默认 2）</li>
 *   <li>{@code app.tool.timeout-seconds} — 工具执行超时秒数（默认 15）</li>
 * </ul>
 */
@Service
public class ToolDispatcher {

    private static final Logger log = LoggerFactory.getLogger(ToolDispatcher.class);

    private final ToolRegistry registry;
    /** 最大重试次数（不含首次调用） */
    private final int maxRetries;
    /** 工具执行超时秒数（通过 Future.get(timeout) 实现） */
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

    /**
     * 执行工具调用。
     *
     * <p>执行流程：
     * <ol>
     *   <li>从 ToolRegistry 按名称查找 ToolProvider</li>
     *   <li>找到 → 执行 {@code tool.execute(params)}</li>
     *   <li>抛出异常 → 等待 500ms 后重试，最多 {@code maxRetries} 次</li>
     *   <li>找不到 → 立即返回失败 ToolResult</li>
     * </ol>
     *
     * @param toolName LLM 返回的工具名称（对应 {@link ToolProvider#name()}）
     * @param params   LLM 解析的工具调用参数
     * @return 工具执行结果（成功时 data 为业务数据，失败时 errorMessage 为错误描述）
     */
    public ToolResult dispatch(String toolName, Map<String, Object> params) {
        long start = System.currentTimeMillis();

        Optional<ToolProvider> found = registry.findByName(toolName);
        if (found.isEmpty()) {
            log.warn("Tool not found: {}", toolName);
            return ToolResult.fail("Tool not found: " + toolName,
                    System.currentTimeMillis() - start);
        }

        ToolProvider tool = found.get();

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            Future<ToolResult> future = null;
            try {
                log.info("Executing tool: {}, attempt: {}/{}, params={}",
                        toolName, attempt + 1, maxRetries + 1,
                        summarizeParams(params));
                future = executor.submit(() -> tool.execute(params));
                ToolResult result = future.get(timeoutSeconds, TimeUnit.SECONDS);
                log.info("Tool completed: name={}, success={}, durationMs={}, "
                                + "dataPreview={}, error={}",
                        toolName, result.isSuccess(), result.getDurationMs(),
                        truncate(result.getData(), 120),
                        truncate(result.getErrorMessage(), 120));
                return result;
            } catch (TimeoutException e) {
                if (future != null) {
                    future.cancel(true);
                }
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

        return ToolResult.fail("Unexpected error",
                System.currentTimeMillis() - start);
    }

    public List<Map<String, Object>> getAvailableTools() {
        return registry.getAllSchemas();
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    private String summarizeParams(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return "{}";
        }
        return truncate(params.toString(), 300);
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return "<null>";
        }
        return value.length() <= maxLength
                ? value
                : value.substring(0, maxLength) + "...";
    }
}
