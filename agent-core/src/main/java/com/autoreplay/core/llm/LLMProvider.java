package com.autoreplay.core.llm;

import java.util.List;
import java.util.Map;

/**
 * LLM Provider 抽象接口。
 */
public interface LLMProvider {

    LLMResponse chat(String systemPrompt,
                     List<Map<String, String>> history,
                     String userMessage,
                     List<Map<String, Object>> functionDefs);

    String providerName();
}
