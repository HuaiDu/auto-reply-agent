package com.autoreplay.tool.spi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolResult {

    private boolean success;
    private String data;
    private String errorMessage;
    private long durationMs;

    public static ToolResult ok(String data, long durationMs) {
        return ToolResult.builder()
                .success(true).data(data).durationMs(durationMs).build();
    }

    public static ToolResult fail(String errorMessage, long durationMs) {
        return ToolResult.builder()
                .success(false).errorMessage(errorMessage).durationMs(durationMs).build();
    }
}
