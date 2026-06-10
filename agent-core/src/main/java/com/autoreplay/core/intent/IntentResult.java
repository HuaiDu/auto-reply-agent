package com.autoreplay.core.intent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IntentResult {

    private String intentType;
    private double confidence;
    private boolean needTool;
    private String suggestedTool;
    private Map<String, Object> toolParams;
}
