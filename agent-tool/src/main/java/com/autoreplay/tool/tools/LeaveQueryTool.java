package com.autoreplay.tool.tools;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 请假进度查询 Tool（Mock 实现，实际接入 OA 系统 API）。
 */
@Component
public class LeaveQueryTool implements ToolProvider {

    @Override
    public String name() { return "leave_query"; }

    @Override
    public String description() {
        return "查询用户的请假/审批进度。传入 userId 或申请单号，返回当前审批状态。";
    }

    @Override
    public Map<String, Object> parameterSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "userId", Map.of("type", "string",
                                "description", "用户ID（钉钉工号）"),
                        "requestId", Map.of("type", "string",
                                "description", "审批单号，可选")
                ),
                "required", List.of("userId")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> params) {
        long start = System.currentTimeMillis();
        String userId = (String) params.getOrDefault("userId", "unknown");

        String mockResult = String.format("""
                用户 %s 的请假审批进度：
                - 审批状态：部门经理审批中
                - 提交时间：2026-06-09 10:30
                - 当前审批人：李经理
                - 预计完成时间：2026-06-11 18:00
                - 请假类型：年假（3天）
                """, userId);

        return ToolResult.ok(mockResult, System.currentTimeMillis() - start);
    }

    @Override
    public String category() { return "business"; }
}
