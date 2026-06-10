package com.autoreplay.adapter.dingtalk;

import com.autoreplay.adapter.router.MessageRouter;
import com.autoreplay.core.dto.MessageDTO;
import com.autoreplay.core.event.MessageReceivedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 钉钉 Webhook 回调接口。
 * 接收钉钉机器人消息推送，验签后转交核心引擎处理。
 */
@RestController
@RequestMapping("/api/dingtalk")
public class DingTalkController {

    private static final Logger log = LoggerFactory.getLogger(DingTalkController.class);

    private final DingTalkAdapter adapter;
    private final MessageRouter router;
    private final ApplicationEventPublisher eventPublisher;

    public DingTalkController(DingTalkAdapter adapter,
                              MessageRouter router,
                              ApplicationEventPublisher eventPublisher) {
        this.adapter = adapter;
        this.router = router;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 钉钉机器人 Webhook 回调。
     * POST 用于接收消息。
     */
    @PostMapping("/webhook")
    public ResponseEntity<Map<String, Object>> handleWebhook(
            @RequestParam("signature") String signature,
            @RequestParam("timestamp") String timestamp,
            @RequestBody String rawPayload) {

        // 1. 验签
        if (!adapter.verifySignature(rawPayload, signature, timestamp)) {
            log.warn("DingTalk webhook signature verification failed");
            return ResponseEntity.status(403)
                    .body(Map.of("error", "invalid signature"));
        }

        // 2. 解析消息
        MessageDTO msg = adapter.parse(rawPayload);
        log.info("Received DingTalk message: sender={}, content={}",
                msg.getSenderId(), msg.getContent());

        // 3. 路由过滤：白名单 + 限流
        if (!router.shouldProcess(msg)) {
            log.info("Message rejected by router: sender={}", msg.getSenderId());
            return ResponseEntity.ok(Map.of("status", "filtered"));
        }

        // 4. 发布事件，交由核心引擎异步处理
        eventPublisher.publishEvent(new MessageReceivedEvent(this, msg));

        // 4. 同步返回 200（钉钉要求 5s 内响应）
        return ResponseEntity.ok(Map.of("status", "received"));
    }
}
