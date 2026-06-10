package com.autoreplay.core.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ContentFilterTest {

    private ContentFilter filter;

    @BeforeEach
    void setUp() {
        filter = new ContentFilter(
                List.of("敏感词1", "敏感词2"), true);
    }

    @Test
    void shouldPassCleanContent() {
        ContentFilter.Result result = filter.check("请问请假流程是什么？");
        assertThat(result.isSafe()).isTrue();
    }

    @Test
    void shouldBlockSensitiveContent() {
        ContentFilter.Result result = filter.check(
                "这句话包含敏感词1，请处理");
        assertThat(result.isSafe()).isFalse();
        assertThat(result.getReason()).contains("sensitive word");
    }

    @Test
    void shouldPassAllWhenFilterDisabled() {
        ContentFilter disabledFilter = new ContentFilter(List.of(), false);
        ContentFilter.Result result = disabledFilter.check("任意内容");
        assertThat(result.isSafe()).isTrue();
    }

    @Test
    void shouldPassNullContent() {
        ContentFilter.Result result = filter.check(null);
        assertThat(result.isSafe()).isTrue();
    }

    @Test
    void shouldPassEmptyContent() {
        ContentFilter.Result result = filter.check("");
        assertThat(result.isSafe()).isTrue();
    }
}
