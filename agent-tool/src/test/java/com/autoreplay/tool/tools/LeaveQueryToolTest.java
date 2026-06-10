package com.autoreplay.tool.tools;

import com.autoreplay.tool.spi.ToolResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LeaveQueryToolTest {

    private LeaveQueryTool tool;

    @BeforeEach
    void setUp() {
        tool = new LeaveQueryTool();
    }

    @Test
    void shouldReturnLeaveStatus() {
        ToolResult result = tool.execute(Map.of("userId", "user-001"));
        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getData()).contains("审批状态");
        assertThat(result.getData()).contains("user-001");
    }

    @Test
    void shouldHaveCorrectMetadata() {
        assertThat(tool.name()).isEqualTo("leave_query");
        assertThat(tool.description()).contains("请假");
        assertThat(tool.category()).isEqualTo("business");
    }

    @Test
    void shouldDefineRequiredParams() {
        var schema = tool.parameterSchema();
        assertThat(schema).containsKey("required");
    }
}
