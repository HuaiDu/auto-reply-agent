package com.autoreplay.tool.dispatcher;

import com.autoreplay.tool.spi.ToolProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Tool 注册中心。Spring 自动注入所有 ToolProvider 实现。
 */
@Component
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    private final Map<String, ToolProvider> tools;

    public ToolRegistry(List<ToolProvider> toolProviders) {
        this.tools = new LinkedHashMap<>();
        for (ToolProvider tool : toolProviders) {
            tools.put(tool.name(), tool);
            log.info("Registered tool: {} (category: {})",
                    tool.name(), tool.category());
        }
    }

    public Optional<ToolProvider> findByName(String name) {
        return Optional.ofNullable(tools.get(name));
    }

    public List<ToolProvider> listAll() {
        return List.copyOf(tools.values());
    }

    /**
     * 生成所有工具的函数定义（给 LLM 做 Function Calling schema）。
     */
    public List<Map<String, Object>> getAllSchemas() {
        List<Map<String, Object>> schemas = new ArrayList<>();
        for (ToolProvider tool : tools.values()) {
            Map<String, Object> schema = new LinkedHashMap<>();
            schema.put("name", tool.name());
            schema.put("description", tool.description());
            schema.put("input_schema", tool.parameterSchema());
            schemas.add(schema);
        }
        return schemas;
    }
}
