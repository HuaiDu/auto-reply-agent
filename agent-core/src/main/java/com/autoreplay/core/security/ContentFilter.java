package com.autoreplay.core.security;

import lombok.AllArgsConstructor;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * 内容安全过滤器。
 */
@Component
public class ContentFilter {

    private static final Logger log = LoggerFactory.getLogger(ContentFilter.class);

    private final List<String> sensitiveWords;
    private final boolean enabled;

    public ContentFilter(
            @Value("#{${app.security.sensitive-words:{}}}") List<String> sensitiveWords,
            @Value("${app.security.content-filter-enabled:true}") boolean enabled) {
        this.sensitiveWords = sensitiveWords != null
                ? sensitiveWords : Collections.emptyList();
        this.enabled = enabled;
    }

    public Result check(String content) {
        if (!enabled || content == null) {
            return Result.safe();
        }

        for (String word : sensitiveWords) {
            if (content.contains(word)) {
                log.warn("Sensitive word detected: '{}'", word);
                return Result.unsafe("Contains sensitive word: " + word);
            }
        }

        return Result.safe();
    }

    @Data
    @AllArgsConstructor
    public static class Result {
        private boolean safe;
        private String reason;

        public static Result safe() {
            return new Result(true, null);
        }

        public static Result unsafe(String reason) {
            return new Result(false, reason);
        }
    }
}
