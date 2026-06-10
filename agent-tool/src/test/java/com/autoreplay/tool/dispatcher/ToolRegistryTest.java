package com.autoreplay.tool.dispatcher;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolRegistryTest {

    private ToolRegistry registry;

    @BeforeEach
    void setUp() {
        ToolProvider testTool = new ToolProvider() {
            @Override public String name() { return "test_tool"; }
            @Override public String description() { return "A test tool"; }
            @Override
            public Map<String, Object> parameterSchema() {
                return Map.of("type", "object",
                        "properties", Map.of("param1", Map.of("type", "string")));
            }
            @Override
            public ToolResult execute(Map<String, Object> params) {
                return ToolResult.ok("executed: " + params, 10);
            }
        };
        registry = new ToolRegistry(List.of(testTool));
    }

    @Test
    void shouldRegisterAndFindTool() {
        assertThat(registry.findByName("test_tool")).isPresent();
    }

    @Test
    void shouldGetAllToolSchemas() {
        List<Map<String, Object>> schemas = registry.getAllSchemas();
        assertThat(schemas).hasSize(1);
        assertThat(schemas.get(0).get("name")).isEqualTo("test_tool");
    }

    @Test
    void shouldReturnEmptyForUnknownTool() {
        assertThat(registry.findByName("nonexistent")).isEmpty();
    }

    @Test
    void shouldHandleEmptyRegistry() {
        ToolRegistry empty = new ToolRegistry(List.of());
        assertThat(empty.listAll()).isEmpty();
        assertThat(empty.getAllSchemas()).isEmpty();
    }
}
