package com.autoreplay.adapter.wecom;

import com.autoreplay.adapter.router.MessageRouter;
import com.autoreplay.core.dto.MessageDTO;
import com.autoreplay.core.event.MessageReceivedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 企业微信回调接口。
 * GET 用于 URL 验证，POST 用于接收消息 + 返回加密回复。
 *
 * 注意：企业微信要求回复在 5s 内通过 HTTP Response 同步返回（被动回复），
 * 因此不适用异步事件模式，需同步处理。
 */
@RestController
@RequestMapping("/api/wecom")
public class WeComController {

    private static final Logger log = LoggerFactory.getLogger(WeComController.class);

    private final WeComAdapter adapter;
    private final MessageRouter router;
    private final ApplicationEventPublisher eventPublisher;

    public WeComController(WeComAdapter adapter,
                           MessageRouter router,
                           ApplicationEventPublisher eventPublisher) {
        this.adapter = adapter;
        this.router = router;
        this.eventPublisher = eventPublisher;
    }

    /**
     * GET: URL 验证（企业微信首次配置回调 URL 时调用）
     */
    @GetMapping("/callback")
    public ResponseEntity<String> verifyUrl(
            @RequestParam("msg_signature") String msgSignature,
            @RequestParam("timestamp") String timestamp,
            @RequestParam("nonce") String nonce,
            @RequestParam("echostr") String echostr) {

        log.info("WeCom URL verification request");
        String plainText = adapter.verifyUrl(msgSignature, timestamp, nonce, echostr);

        if (plainText.isEmpty()) {
            return ResponseEntity.status(403).body("signature verification failed");
        }
        return ResponseEntity.ok(plainText);
    }

    /**
     * POST: 接收消息 + 同步返回加密回复
     */
    @PostMapping("/callback")
    public ResponseEntity<String> handleMessage(
            @RequestParam("msg_signature") String msgSignature,
            @RequestParam("timestamp") String timestamp,
            @RequestParam("nonce") String nonce,
            @RequestBody String encryptedBody) {

        try {
            // 1. 解析加密 XML，提取 Encrypt 字段
            String encrypt = extractXmlField(encryptedBody, "Encrypt");

            // 2. 验签
            if (!adapter.verifySignature(encrypt, msgSignature, timestamp, nonce)) {
                log.warn("WeCom message: signature verification failed");
                return ResponseEntity.status(403).body("signature verification failed");
            }

            // 3. 解密消息
            String decryptedXml = adapter.decryptMessage(encrypt);
            log.debug("WeCom decrypted message: {}", decryptedXml);

            // 4. 解析为统一 MessageDTO
            MessageDTO msg = adapter.parse(decryptedXml);

            // 5. 路由过滤
            if (!router.shouldProcess(msg)) {
                return ResponseEntity.ok(buildEmptyResponse());
            }

            // 6. 发布事件（异步处理），同时返回同步回执
            eventPublisher.publishEvent(new MessageReceivedEvent(this, msg));

            // 7. 返回「收到消息」的加密回复给企业微信
            String replyXml = buildReceiveReply(msg);
            String encrypted = adapter.encryptMessage(replyXml);
            String signature = generateSignature(encrypted, timestamp, nonce);

            String responseXml = String.format(
                    "<xml>" +
                    "<Encrypt><![CDATA[%s]]></Encrypt>" +
                    "<MsgSignature><![CDATA[%s]]></MsgSignature>" +
                    "<TimeStamp>%s</TimeStamp>" +
                    "<Nonce><![CDATA[%s]]></Nonce>" +
                    "</xml>",
                    encrypted, signature, timestamp, nonce);

            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_XML)
                    .body(responseXml);

        } catch (Exception e) {
            log.error("WeCom message processing error", e);
            return ResponseEntity.ok(buildEmptyResponse());
        }
    }

    /**
     * 构建「已收到」确认回复的明文 XML。
     */
    private String buildReceiveReply(MessageDTO msg) {
        long now = System.currentTimeMillis() / 1000;
        return String.format(
                "<xml>" +
                "<ToUserName><![CDATA[%s]]></ToUserName>" +
                "<FromUserName><![CDATA[%s]]></FromUserName>" +
                "<CreateTime>%d</CreateTime>" +
                "<MsgType><![CDATA[text]]></MsgType>" +
                "<Content><![CDATA[已收到您的消息，正在处理中...]]></Content>" +
                "</xml>",
                msg.getSenderId(), adapter.getCorpId(), now);
    }

    private String buildEmptyResponse() {
        return "<xml></xml>";
    }

    /**
     * 从 XML 中提取指定标签的值（简单实现，不引入完整 XML 解析器）。
     */
    private String extractXmlField(String xml, String fieldName) {
        String openTag = "<" + fieldName + ">";
        String closeTag = "</" + fieldName + ">";
        String cdataOpen = "<![CDATA[";
        String cdataClose = "]]>";

        int startIdx = xml.indexOf(openTag);
        if (startIdx == -1) return "";
        startIdx += openTag.length();

        int endIdx = xml.indexOf(closeTag, startIdx);
        if (endIdx == -1) return "";

        String value = xml.substring(startIdx, endIdx);
        if (value.startsWith(cdataOpen) && value.endsWith(cdataClose)) {
            value = value.substring(cdataOpen.length(),
                    value.length() - cdataClose.length());
        }
        return value;
    }

    /**
     * 生成企业微信签名: SHA1(sort(token, timestamp, nonce, encrypt))
     */
    private String generateSignature(String encrypt, String timestamp, String nonce) {
        return WeComCryptUtil.generateSignature(
                adapter.getToken(), timestamp, nonce, encrypt);
    }
}
