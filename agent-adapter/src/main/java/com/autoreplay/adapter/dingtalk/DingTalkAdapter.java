package com.autoreplay.adapter.dingtalk;

import com.autoreplay.adapter.spi.MessageAdapter;
import com.autoreplay.core.dto.MessageDTO;
import com.autoreplay.core.dto.ReplyDTO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

/**
 * 钉钉平台适配器。
 * 负责消息解析、签名验证、回复推送。
 */
@Component
public class DingTalkAdapter implements MessageAdapter {

    private static final Logger log = LoggerFactory.getLogger(DingTalkAdapter.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PLATFORM = "dingtalk";

    private final String appKey;
    private final String appSecret;
    private final String webhookToken;
    private final String aesKey;
    private final RestTemplate restTemplate;

    public DingTalkAdapter(
            @Value("${app.dingtalk.app-key}") String appKey,
            @Value("${app.dingtalk.app-secret}") String appSecret,
            @Value("${app.dingtalk.webhook-token}") String webhookToken,
            @Value("${app.dingtalk.aes-key:}") String aesKey) {
        this.appKey = appKey;
        this.appSecret = appSecret;
        this.webhookToken = webhookToken;
        this.aesKey = aesKey;
        this.restTemplate = new RestTemplate();
    }

    @Override
    public MessageDTO parse(String rawPayload) {
        try {
            JsonNode root = MAPPER.readTree(rawPayload);

            String content = "";
            String msgType = "text";
            if (root.has("text") && root.get("text").has("content")) {
                content = root.get("text").get("content").asText();
            }
            if (root.has("msgtype")) {
                msgType = root.get("msgtype").asText();
            }

            return MessageDTO.builder()
                    .messageId(root.path("msgId").asText(""))
                    .conversationId(root.path("conversationId").asText(""))
                    .senderId(root.path("senderId").asText(""))
                    .senderName(root.path("senderNick").asText(""))
                    .content(content)
                    .timestamp(root.has("createAt")
                            ? Instant.ofEpochMilli(root.get("createAt").asLong())
                            : Instant.now())
                    .messageType(msgType)
                    .platform(PLATFORM)
                    .contentHash(hashContent(root.path("conversationId").asText("")
                            + root.path("msgId").asText("")))
                    .build();
        } catch (Exception e) {
            log.error("Failed to parse DingTalk message: {}", rawPayload, e);
            throw new RuntimeException("Message parse error", e);
        }
    }

    @Override
    public boolean verifySignature(String payload, String signature, String timestamp) {
        try {
            String stringToSign = timestamp + "\n" + webhookToken;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookToken.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] signData = mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8));
            String expectedSign = URLEncoder.encode(
                    Base64.getEncoder().encodeToString(signData), StandardCharsets.UTF_8);
            return expectedSign.equals(signature);
        } catch (Exception e) {
            log.error("Signature verification failed", e);
            return false;
        }
    }

    @Override
    public void sendReply(ReplyDTO reply) {
        int maxRetries = 2;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                String url = "https://oapi.dingtalk.com/robot/sendBySession?session="
                        + reply.getConversationId();
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);

                ObjectNode bodyNode = MAPPER.createObjectNode();
                bodyNode.put("msgtype", "text");
                bodyNode.putObject("text").put("content", reply.getContent());

                HttpEntity<String> request = new HttpEntity<>(
                        MAPPER.writeValueAsString(bodyNode), headers);
                ResponseEntity<String> response = restTemplate.exchange(
                        url, HttpMethod.POST, request, String.class);
                log.info("DingTalk reply sent, status: {}", response.getStatusCode());
                return;
            } catch (Exception e) {
                log.error("Failed to send DingTalk reply, attempt {}/{}",
                        attempt + 1, maxRetries + 1, e);
                if (attempt == maxRetries) {
                    String preview = reply.getContent() != null
                            ? reply.getContent().substring(0,
                                    Math.min(100, reply.getContent().length()))
                            : "<null>";
                    log.error("DingTalk reply permanently failed after {} attempts, "
                            + "receiver={}, content preview: {}",
                            maxRetries + 1, reply.getReceiverId(), preview);
                    return;
                }
                try {
                    Thread.sleep(1000L * (attempt + 1));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    @Override
    public String platform() {
        return PLATFORM;
    }

    private String hashContent(String content) {
        return Integer.toHexString(content.hashCode());
    }
}
