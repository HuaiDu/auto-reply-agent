package com.autoreplay.adapter.wecom;

import com.autoreplay.core.dto.MessageDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WeComAdapterTest {

    private static final String TEST_AES_KEY =
            "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG";

    private WeComAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new WeComAdapter(
                "test-corp-id", "test-token", TEST_AES_KEY,
                "1000001", "test-secret");
    }

    @Test
    void shouldReturnPlatformName() {
        assertThat(adapter.platform()).isEqualTo("wecom");
    }

    @Test
    void shouldGetCorpId() {
        assertThat(adapter.getCorpId()).isEqualTo("test-corp-id");
    }

    @Test
    void shouldGetToken() {
        assertThat(adapter.getToken()).isEqualTo("test-token");
    }

    @Test
    void shouldParseTextMessage() {
        String xmlPayload = """
                <xml>
                  <ToUserName><![CDATA[test-corp-id]]></ToUserName>
                  <FromUserName><![CDATA[user-001]]></FromUserName>
                  <CreateTime>1718000000</CreateTime>
                  <MsgType><![CDATA[text]]></MsgType>
                  <Content><![CDATA[我的请假审批到哪了？]]></Content>
                  <MsgId>msg-001</MsgId>
                </xml>
                """;

        MessageDTO msg = adapter.parse(xmlPayload);

        assertThat(msg.getSenderId()).isEqualTo("user-001");
        assertThat(msg.getContent()).isEqualTo("我的请假审批到哪了？");
        assertThat(msg.getPlatform()).isEqualTo("wecom");
        assertThat(msg.getMessageType()).isEqualTo("text");
        assertThat(msg.getMessageId()).isEqualTo("msg-001");
    }

    @Test
    void shouldEncryptAndDecryptMessage() {
        String plainXml = "<xml><Content>hello</Content></xml>";

        String encrypted = adapter.encryptMessage(plainXml);
        assertThat(encrypted).isNotEmpty();

        String decrypted = adapter.decryptMessage(encrypted);
        assertThat(decrypted).isEqualTo(plainXml);
    }

    @Test
    void shouldVerifyUrlCorrectly() {
        // 构造 URL 验证场景：先用有效的 CorpID 加密生成 echostr
        String plainEchostr = "test-corp-id";
        String echostr = adapter.encryptMessage(plainEchostr);
        String nonce = "abc";
        String timestamp = "1718000000";
        String sig = WeComCryptUtil.generateSignature(
                "test-token", timestamp, nonce, echostr);

        // 用正确的签名调用 verifyUrl
        String result = adapter.verifyUrl(sig, timestamp, nonce, echostr);
        assertThat(result).isEqualTo(plainEchostr);
    }

    @Test
    void shouldRejectWrongSignature() {
        String plainEchostr = "test-corp-id";
        String echostr = adapter.encryptMessage(plainEchostr);

        String result = adapter.verifyUrl(
                "wrong-signature", "123", "abc", echostr);
        assertThat(result).isEmpty(); // 签名错误，返回空
    }

    @Test
    void shouldRejectUnsupportedPlainSignatureVerification() {
        assertThatThrownBy(() -> adapter.verifySignature("payload", "sig", "123"))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("nonce");
    }
}
