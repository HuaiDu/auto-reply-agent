package com.autoreplay.core.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 标准化消息对象，由各平台 Adapter 将原始消息统一转换为此格式。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MessageDTO {

    /** 消息唯一标识（平台原生 msgId） */
    private String messageId;

    /** 会话标识（群聊 ID / 单聊 ID） */
    private String conversationId;

    /** 发送者唯一标识 */
    private String senderId;

    /** 发送者显示名称 */
    private String senderName;

    /** 消息文本内容（纯文本） */
    private String content;

    /** 消息时间戳 */
    private Instant timestamp;

    /** 消息类型: text / image / file / event */
    private String messageType;

    /** 平台来源: dingtalk / wecom */
    private String platform;

    /** 原始消息哈希，用于去重 */
    private String contentHash;
}
