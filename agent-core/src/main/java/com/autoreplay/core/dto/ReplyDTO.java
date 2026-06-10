package com.autoreplay.core.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 标准化回复对象，各平台 Adapter 根据此对象推送回复。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReplyDTO {

    private String conversationId;
    private String receiverId;
    private String content;

    /** 回复类型: text / markdown / action_card */
    @Builder.Default
    private String contentType = "text";
}
