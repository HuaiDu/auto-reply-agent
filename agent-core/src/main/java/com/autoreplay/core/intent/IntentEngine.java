package com.autoreplay.core.intent;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 意图识别引擎 —— 用户消息 → 意图分类 + Function Calling 决策。
 *
 * <p>采用双路径策略保障可用性：
 * <ol>
 *   <li><b>LLM 路径</b>（高精度）— 调用当前配置的 LLM Provider，传入完整历史上下文和可用工具列表，
 *       由 LLM 判定意图标签并决定是否调用 Tool（Function Calling）。</li>
 *   <li><b>规则路径</b>（兜底）— 当 LLM 未返回 Function Call 时，回退到中文关键词匹配，
 *       覆盖 APPROVAL / WORK_ORDER / ESCALATE / FAQ / CHITCHAT 五个类别。</li>
 * </ol>
 *
 * <p>意图标签定义（由 {@code INTENT_PROMPT} 驱动）：
 * <ul>
 *   <li>FAQ — 政策/流程咨询类</li>
 *   <li>WORK_ORDER — 工单/报修类</li>
 *   <li>APPROVAL — 请假/审批进度类</li>
 *   <li>ESCALATE — 需人工介入</li>
 *   <li>CHITCHAT — 寒暄/闲聊</li>
 * </ul>
 */
@Service
public class IntentEngine {

    private static final Logger log = LoggerFactory.getLogger(IntentEngine.class);

    /** 驱动 LLM 进行意图分类 + Function Calling 的 System Prompt */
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

    /**
     * 对用户消息进行意图分类，同时判定是否需要 Function Calling。
     *
     * <p>调用链路：
     * <ol>
     *   <li>将 System Prompt + 历史上下文 + 用户消息 + 可用工具定义 发送给 LLM</li>
     *   <li>若 LLM 返回 tool_use → 解析工具名和参数，构建 FunctionCall 意图结果</li>
     *   <li>若 LLM 返回纯文本 → 回退到 {@link #inferFromText} 关键词匹配</li>
     * </ol>
     *
     * @param userMessage    用户原始消息文本
     * @param history        历史对话上下文（role: user/agent, content: 消息内容）
     * @param availableTools 可用工具函数定义列表（来自 {@code ToolRegistry.getAllSchemas()}），
     *                       传入 LLM 供其进行 Function Calling 决策
     * @return 意图分类结果，包含意图标签、置信度、是否需要调用工具及工具参数
     */
    public IntentResult classify(String userMessage,
                                  List<Map<String, String>> history,
                                  List<Map<String, Object>> availableTools) {
        log.debug("Classifying intent for: {}, tools available: {}",
                userMessage, availableTools.size());
        LLMResponse response = llmProvider.chat(
                INTENT_PROMPT, history, userMessage, availableTools);

        // LLM 判定需要 Function Calling → 从 functionName 反推意图标签
        if (response.isFunctionCall()) {
            return IntentResult.builder()
                    .intentType(intentFromTool(response.getFunctionName()))
                    .confidence(0.9)
                    .needTool(true)
                    .suggestedTool(response.getFunctionName())
                    .toolParams(response.getFunctionParams())
                    .build();
        }

        // LLM 未返回 Function Call → 回退到本地关键词规则
        String intentType = inferFromText(userMessage);
        return IntentResult.builder()
                .intentType(intentType)
                .confidence(0.7)
                .needTool(false)
                .build();
    }

    /**
     * 从 LLM 返回的 Function Call 工具名推导意图类别。
     *
     * <p>映射规则（基于工具名前缀）：
     * <ul>
     *   <li>leave_* / approval_* → APPROVAL</li>
     *   <li>knowledge_* / *_search → FAQ</li>
     *   <li>email_* / send_* → WORK_ORDER</li>
     *   <li>其他 → WORK_ORDER（默认按业务操作处理）</li>
     * </ul>
     *
     * @param toolName LLM 返回的 functionName
     * @return 对应的意图标签
     */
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

    /**
     * 本地中文关键词匹配（LLM 不可用时的兜底策略）。
     *
     * <p>匹配优先级从高到低：
     * <ol>
     *   <li>请假/审批/申请 → APPROVAL</li>
     *   <li>工单/报修/故障 → WORK_ORDER</li>
     *   <li>转人工/人工客服 → ESCALATE</li>
     *   <li>怎么/如何/什么 → FAQ</li>
     *   <li>以上均不匹配 → CHITCHAT</li>
     * </ol>
     *
     * <p>注意：匹配顺序影响结果，如 "怎么申请" 会先命中 APPROVAL 再命中 FAQ。
     *
     * @param message 用户消息文本
     * @return 意图标签
     */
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
