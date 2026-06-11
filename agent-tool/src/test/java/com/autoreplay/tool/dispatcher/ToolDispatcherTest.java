package com.autoreplay.tool.dispatcher;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolDispatcherTest {

    private ToolDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        ToolProvider testTool = new ToolProvider() {
            @Override public String name() { return "test_tool"; }
            @Override public String description() { return "Test"; }
            @Override public Map<String, Object> parameterSchema() {
                return Map.of("type", "object");
            }
            @Override
            public ToolResult execute(Map<String, Object> params) {
                return ToolResult.ok("result-data", 5);
            }
        };

        ToolRegistry registry = new ToolRegistry(List.of(testTool));
        dispatcher = new ToolDispatcher(registry, 2, 5);
    }

    @Test
    void shouldExecuteToolSuccessfully() {
        ToolResult result = dispatcher.dispatch(
                "test_tool", Map.of("key", "value"));
        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getData()).contains("result-data");
    }

    @Test
    void shouldReturnFailureForUnknownTool() {
        ToolResult result = dispatcher.dispatch("ghost_tool", Map.of());
        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getErrorMessage()).contains("not found");
    }

    @Test
    void shouldReturnFailureWhenToolTimesOut() {
        ToolProvider slowTool = new ToolProvider() {
            @Override public String name() { return "slow"; }
            @Override public String description() { return "Slow"; }
            @Override public Map<String, Object> parameterSchema() {
                return Map.of("type", "object");
            }
            @Override
            public ToolResult execute(Map<String, Object> params) {
                try {
                    Thread.sleep(2_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return ToolResult.ok("too-late", 2_000);
            }
        };

        ToolDispatcher slowDispatcher = new ToolDispatcher(
                new ToolRegistry(List.of(slowTool)), 0, 1);

        ToolResult result = slowDispatcher.dispatch("slow", Map.of());

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getErrorMessage()).contains("timeout");
        assertThat(result.getDurationMs()).isLessThan(1_800);
    }

    @Test
    void shouldRetryOnFailure() {
        ToolProvider flakyTool = new ToolProvider() {
            private int attempt = 0;
            @Override public String name() { return "flaky"; }
            @Override public String description() { return "Flaky"; }
            @Override public Map<String, Object> parameterSchema() {
                return Map.of("type", "object");
            }
            @Override
            public ToolResult execute(Map<String, Object> params) {
                attempt++;
                if (attempt < 3) throw new RuntimeException("fail " + attempt);
                return ToolResult.ok("success-at-" + attempt, 1);
            }
        };

        ToolRegistry flakyRegistry = new ToolRegistry(List.of(flakyTool));
        ToolDispatcher flakyDispatcher = new ToolDispatcher(flakyRegistry, 3, 5);

        ToolResult result = flakyDispatcher.dispatch("flaky", Map.of());
        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getData()).isEqualTo("success-at-3");
    }
}
