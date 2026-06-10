package com.autoreplay.adapter.spi;

import com.autoreplay.core.dto.MessageDTO;
import com.autoreplay.core.dto.ReplyDTO;

/**
 * IM 平台适配器接口。
 * 新增平台（如企业微信）只需实现此接口并注册为 Spring Bean。
 */
public interface MessageAdapter {

    /**
     * 将平台原始消息解析为统一的 MessageDTO。
     *
     * @param rawPayload 平台原始请求体（JSON 字符串）
     * @return 标准化消息对象
     */
    MessageDTO parse(String rawPayload);

    /**
     * 验证平台回调签名，防止伪造请求。
     *
     * @param payload   原始请求体
     * @param signature 平台签名
     * @param timestamp 时间戳
     * @return true 表示验签通过
     */
    boolean verifySignature(String payload, String signature, String timestamp);

    /**
     * 通过平台 API 推送回复消息。
     *
     * @param reply 回复内容
     */
    void sendReply(ReplyDTO reply);

    /**
     * 返回该适配器处理的平台标识。
     */
    String platform();
}
