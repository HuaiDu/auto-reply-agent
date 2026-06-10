package com.autoreplay.core.event;

import com.autoreplay.core.dto.MessageDTO;
import org.springframework.context.ApplicationEvent;

/**
 * 消息接收事件。Adapter 解析消息后发布此事件，Core 引擎消费处理。
 */
public class MessageReceivedEvent extends ApplicationEvent {

    private final MessageDTO message;

    public MessageReceivedEvent(Object source, MessageDTO message) {
        super(source);
        this.message = message;
    }

    public MessageDTO getMessage() {
        return message;
    }
}
