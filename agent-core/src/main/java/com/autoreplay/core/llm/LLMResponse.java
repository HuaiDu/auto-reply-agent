package com.autoreplay.core.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LLMResponse {

    private String content;
    private boolean functionCall;
    private String functionName;
    private Map<String, Object> functionParams;
    private int tokenUsage;
    private long durationMs;
}
