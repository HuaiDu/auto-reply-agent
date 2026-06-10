package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 上下文窗口裁剪器。
 * 当 Token 总量超出预算时，保留最新消息并删除最旧消息。
 */
@Component
public class ContextTrimmer {

    private final int maxTokens;

    public ContextTrimmer(@Value("${app.memory.max-tokens:4000}") int maxTokens) {
        this.maxTokens = maxTokens;
    }

    public List<Message> trim(List<Message> messages) {
        if (messages.isEmpty()) return messages;

        int totalTokens = messages.stream()
                .mapToInt(m -> estimateTokens(m.getContent()))
                .sum();

        if (totalTokens <= maxTokens) {
            return messages;
        }

        List<Message> trimmed = new ArrayList<>(messages);
        while (!trimmed.isEmpty() && totalTokens > maxTokens) {
            totalTokens -= estimateTokens(trimmed.get(0).getContent());
            trimmed.remove(0);
        }
        return trimmed;
    }

    private int estimateTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        int chineseChars = 0;
        int englishChars = 0;
        for (char c : text.toCharArray()) {
            if (Character.UnicodeBlock.of(c)
                    == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS) {
                chineseChars++;
            } else {
                englishChars++;
            }
        }
        return (int) (chineseChars / 1.5 + englishChars / 4.0);
    }
}
