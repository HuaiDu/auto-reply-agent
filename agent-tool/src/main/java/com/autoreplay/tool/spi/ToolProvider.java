package com.autoreplay.tool.spi;

import java.util.Map;

/**
 * 可插拔工具接口。每个工具实现此接口，系统自动发现并注册。
 */
public interface ToolProvider {

    String name();
    String description();
    Map<String, Object> parameterSchema();
    ToolResult execute(Map<String, Object> params);

    default String category() { return "business"; }
}
