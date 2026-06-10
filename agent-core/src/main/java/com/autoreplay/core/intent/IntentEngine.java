package com.autoreplay.core.intent;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 意图识别引擎。调用 LLM 对用户消息进行意图分类。
 */
@Service
public class IntentEngine {

    private static final Logger log = LoggerFactory.getLogger(IntentEngine.class);

    private static final String INTENT_PROMPT = """
            You are an intent classifier for an enterprise IM assistant.
            Classify the user's message into one of these categories:
            - FAQ: Frequently asked questions about company policies, procedures
            - WORK_ORDER: Service ticket or work order inquiries
            - APPROVAL: Leave request, expense approval status checks
            - ESCALATE: Requests that need human intervention
            - CHITCHAT: Casual conversation, greetings

            If the user needs a tool call, set needTool=true and suggest
            the appropriate tool name.
            """;

    private final LLMProvider llmProvider;

    public IntentEngine(LLMProvider llmProvider) {
        this.llmProvider = llmProvider;
    }

    public IntentResult classify(String userMessage,
                                  List<Map<String, String>> history,
                                  List<Map<String, Object>> availableTools) {
        log.debug("Classifying intent for: {}, tools available: {}",
                userMessage, availableTools.size());
        LLMResponse response = llmProvider.chat(
                INTENT_PROMPT, history, userMessage, availableTools);

        if (response.isFunctionCall()) {
            return IntentResult.builder()
                    .intentType(intentFromTool(response.getFunctionName()))
                    .confidence(0.9)
                    .needTool(true)
                    .suggestedTool(response.getFunctionName())
                    .toolParams(response.getFunctionParams())
                    .build();
        }

        String intentType = inferFromText(userMessage);
        return IntentResult.builder()
                .intentType(intentType)
                .confidence(0.7)
                .needTool(false)
                .build();
    }

    /** 从工具名推导意图类型 */
    private String intentFromTool(String toolName) {
        if (toolName == null) return "CHITCHAT";
        if (toolName.contains("leave") || toolName.contains("approval"))
            return "APPROVAL";
        if (toolName.contains("knowledge") || toolName.contains("search"))
            return "FAQ";
        if (toolName.contains("email") || toolName.contains("send"))
            return "WORK_ORDER";
        return "WORK_ORDER";
    }

    private String inferFromText(String message) {
        if (message.contains("请假") || message.contains("审批")
                || message.contains("申请")) {
            return "APPROVAL";
        }
        if (message.contains("工单") || message.contains("报修")
                || message.contains("故障")) {
            return "WORK_ORDER";
        }
        if (message.contains("转人工") || message.contains("人工客服")) {
            return "ESCALATE";
        }
        if (message.contains("怎么") || message.contains("如何")
                || message.contains("什么")) {
            return "FAQ";
        }
        return "CHITCHAT";
    }
}
