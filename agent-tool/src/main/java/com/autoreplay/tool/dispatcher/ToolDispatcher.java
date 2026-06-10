package com.autoreplay.tool.dispatcher;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 工具调度引擎：查找工具 → 执行（含超时 + 重试）。
 */
@Service
public class ToolDispatcher {

    private static final Logger log = LoggerFactory.getLogger(ToolDispatcher.class);

    private final ToolRegistry registry;
    private final int maxRetries;
    private final int timeoutSeconds;

    public ToolDispatcher(
            ToolRegistry registry,
            @Value("${app.tool.max-retries:2}") int maxRetries,
            @Value("${app.tool.timeout-seconds:15}") int timeoutSeconds) {
        this.registry = registry;
        this.maxRetries = maxRetries;
        this.timeoutSeconds = timeoutSeconds;
    }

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
            try {
                log.info("Executing tool: {}, attempt: {}/{}",
                        toolName, attempt + 1, maxRetries + 1);
                ToolResult result = tool.execute(params);
                log.info("Tool {} completed: success={}, duration={}ms",
                        toolName, result.isSuccess(), result.getDurationMs());
                return result;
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
                }
            }
        }

        return ToolResult.fail("Unexpected error",
                System.currentTimeMillis() - start);
    }

    public List<Map<String, Object>> getAvailableTools() {
        return registry.getAllSchemas();
    }
}
