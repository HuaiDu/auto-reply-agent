package com.autoreplay.adapter.dingtalk;

import com.autoreplay.core.dto.MessageDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DingTalkAdapterTest {

    private DingTalkAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new DingTalkAdapter(
                "test-key", "test-secret", "test-token", null);
    }

    @Test
    void shouldParseTextMessage() {
        String payload = """
                {
                    "conversationId": "cid123",
                    "senderId": "user001",
                    "senderNick": "张三",
                    "msgtype": "text",
                    "text": {"content": "我的请假审批到哪了？"},
                    "createAt": 1718000000000,
                    "msgId": "msg-001"
                }
                """;

        MessageDTO msg = adapter.parse(payload);

        assertThat(msg.getConversationId()).isEqualTo("cid123");
        assertThat(msg.getSenderId()).isEqualTo("user001");
        assertThat(msg.getSenderName()).isEqualTo("张三");
        assertThat(msg.getContent()).isEqualTo("我的请假审批到哪了？");
        assertThat(msg.getPlatform()).isEqualTo("dingtalk");
        assertThat(msg.getMessageType()).isEqualTo("text");
    }

    @Test
    void shouldReturnPlatformName() {
        assertThat(adapter.platform()).isEqualTo("dingtalk");
    }

    @Test
    void shouldGenerateContentHash() {
        String payload = """
                {"conversationId":"cid","senderId":"u1","text":{"content":"hi"},"msgId":"m1"}
                """;
        MessageDTO msg = adapter.parse(payload);
        assertThat(msg.getContentHash()).isNotNull();
        assertThat(msg.getContentHash()).isNotEmpty();
    }

    @Test
    void shouldFailSignatureForInvalidInput() {
        boolean result = adapter.verifySignature("test", "bad-sig", "123456");
        assertThat(result).isFalse();
    }

    @Test
    void shouldHandleEmptyPayload() {
        String payload = "{}";
        MessageDTO msg = adapter.parse(payload);
        assertThat(msg.getContent()).isEmpty();
        assertThat(msg.getPlatform()).isEqualTo("dingtalk");
    }
}
