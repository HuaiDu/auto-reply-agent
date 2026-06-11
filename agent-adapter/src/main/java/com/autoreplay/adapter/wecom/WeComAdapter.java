package com.autoreplay.adapter.wecom;

import com.autoreplay.adapter.spi.MessageAdapter;
import com.autoreplay.core.dto.MessageDTO;
import com.autoreplay.core.dto.ReplyDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.Map;

/**
 * 企业微信平台适配器。
 * 负责消息解密、XML 解析、回复加密。
 */
@Component
public class WeComAdapter implements MessageAdapter {

    private static final Logger log = LoggerFactory.getLogger(WeComAdapter.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final XmlMapper XML_MAPPER = new XmlMapper();
    private static final String PLATFORM = "wecom";

    private final String corpId;
    private final String token;
    private final WeComCryptUtil cryptUtil;
    private final String agentId;
    private final String secret;
    private final RestTemplate restTemplate;

    public WeComAdapter(
            @Value("${app.wecom.corp-id}") String corpId,
            @Value("${app.wecom.token}") String token,
            @Value("${app.wecom.encoding-aes-key}") String encodingAesKey,
            @Value("${app.wecom.agent-id}") String agentId,
            @Value("${app.wecom.secret}") String secret) {
        this.corpId = corpId;
        this.token = token;
        this.cryptUtil = new WeComCryptUtil(encodingAesKey);
        this.agentId = agentId;
        this.secret = secret;
        this.restTemplate = new RestTemplate();
    }

    @Override
    public MessageDTO parse(String rawPayload) {
        try {
            // rawPayload 是解密后的 XML
            @SuppressWarnings("unchecked")
            Map<String, String> xmlMap = XML_MAPPER.readValue(
                    rawPayload, Map.class);

            String content = xmlMap.getOrDefault("Content", "");
            String msgType = xmlMap.getOrDefault("MsgType", "text");

            return MessageDTO.builder()
                    .messageId(xmlMap.getOrDefault("MsgId", ""))
                    .conversationId(xmlMap.getOrDefault("FromUserName", ""))
                    .senderId(xmlMap.getOrDefault("FromUserName", ""))
                    .senderName(xmlMap.getOrDefault("FromUserName", ""))
                    .content(content)
                    .timestamp(parseCreateTime(xmlMap.get("CreateTime")))
                    .messageType(msgType)
                    .platform(PLATFORM)
                    .contentHash(Integer.toHexString(content.hashCode()))
                    .build();
        } catch (Exception e) {
            log.error("Failed to parse WeCom message", e);
            throw new RuntimeException("Message parse error", e);
        }
    }

    @Override
    public boolean verifySignature(String payload, String signature,
                                    String timestamp) {
        throw new UnsupportedOperationException(
                "WeCom signature verification requires nonce");
    }

    /**
     * 企业微信专用验签（需要 nonce 参数）。
     */
    public boolean verifySignature(String encrypt, String signature,
                                    String timestamp, String nonce) {
        return WeComCryptUtil.verifySignature(
                token, timestamp, nonce, encrypt, signature);
    }

    /**
     * 解密企业微信消息体。
     */
    public String decryptMessage(String encryptedMsg) {
        return cryptUtil.decrypt(encryptedMsg);
    }

    /**
     * 加密回复消息。
     */
    public String encryptMessage(String plainXml) {
        return cryptUtil.encrypt(plainXml);
    }

    /**
     * 生成 URL 验证响应（GET 请求时用）。
     */
    public String verifyUrl(String msgSignature, String timestamp,
                             String nonce, String echostr) {
        if (!WeComCryptUtil.verifySignature(token, timestamp, nonce,
                echostr, msgSignature)) {
            log.warn("WeCom URL verification: signature mismatch");
            return "";
        }
        return cryptUtil.decrypt(echostr);
    }

    @Override
    public void sendReply(ReplyDTO reply) {
        int maxRetries = 2;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                // 构建回复 XML
                long now = System.currentTimeMillis() / 1000;
                String replyXml = String.format(
                        "<xml>" +
                        "<ToUserName><![CDATA[%s]]></ToUserName>" +
                        "<FromUserName><![CDATA[%s]]></FromUserName>" +
                        "<CreateTime>%d</CreateTime>" +
                        "<MsgType><![CDATA[text]]></MsgType>" +
                        "<Content><![CDATA[%s]]></Content>" +
                        "</xml>",
                        reply.getReceiverId(), corpId, now,
                        reply.getContent());

                // 加密回复
                String encrypted = cryptUtil.encrypt(replyXml);

                // 实际发送通过 HTTP POST 到企业微信 API
                String accessToken = getAccessToken();
                String url = "https://qyapi.weixin.qq.com/cgi-bin/message/send"
                        + "?access_token=" + accessToken;

                ObjectNode bodyNode = MAPPER.createObjectNode();
                bodyNode.put("touser", reply.getReceiverId());
                bodyNode.put("msgtype", "text");
                bodyNode.put("agentid", Long.parseLong(agentId));
                bodyNode.putObject("text").put("content", reply.getContent());

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                HttpEntity<String> request = new HttpEntity<>(
                        MAPPER.writeValueAsString(bodyNode), headers);

                ResponseEntity<String> response = restTemplate.exchange(
                        url, HttpMethod.POST, request, String.class);
                log.info("WeCom reply sent, status: {}", response.getStatusCode());
                return;
            } catch (Exception e) {
                log.error("Failed to send WeCom reply, attempt {}/{}",
                        attempt + 1, maxRetries + 1, e);
                if (attempt == maxRetries) {
                    String preview = reply.getContent() != null
                            ? reply.getContent().substring(0,
                                    Math.min(100, reply.getContent().length()))
                            : "<null>";
                    log.error("WeCom reply permanently failed after {} attempts, "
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

    public String getCorpId() {
        return corpId;
    }

    public String getToken() {
        return token;
    }

    public WeComCryptUtil getCryptUtil() {
        return cryptUtil;
    }

    private String getAccessToken() {
        try {
            String url = "https://qyapi.weixin.qq.com/cgi-bin/gettoken"
                    + "?corpid=" + corpId + "&corpsecret=" + secret;
            @SuppressWarnings("unchecked")
            Map<String, Object> resp = restTemplate.getForObject(
                    url, Map.class);
            if (resp != null && resp.containsKey("access_token")) {
                return (String) resp.get("access_token");
            }
        } catch (Exception e) {
            log.error("Failed to get WeCom access token", e);
        }
        return "";
    }

    private Instant parseCreateTime(String createTime) {
        try {
            if (createTime != null && !createTime.isEmpty()) {
                return Instant.ofEpochSecond(Long.parseLong(createTime));
            }
        } catch (NumberFormatException ignored) {}
        return Instant.now();
    }
}
