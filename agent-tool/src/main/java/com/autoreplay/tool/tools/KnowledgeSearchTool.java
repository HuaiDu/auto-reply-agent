package com.autoreplay.tool.tools;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 知识库全文检索 Tool（PostgreSQL full-text search + ILIKE 兜底）。
 */
@Component
public class KnowledgeSearchTool implements ToolProvider {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeSearchTool.class);

    private final JdbcTemplate jdbcTemplate;

    public KnowledgeSearchTool(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public String name() { return "knowledge_search"; }

    @Override
    public String description() {
        return "搜索公司内部知识库，查找与用户问题相关的文档。适用于 FAQ、政策咨询等场景。";
    }

    @Override
    public Map<String, Object> parameterSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "query", Map.of("type", "string",
                                "description", "用户的搜索查询"),
                        "limit", Map.of("type", "integer",
                                "description", "返回结果数量，默认 5")
                ),
                "required", List.of("query")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> params) {
        long start = System.currentTimeMillis();
        String query = (String) params.getOrDefault("query", "");
        int limit = (int) params.getOrDefault("limit", 5);

        try {
            String sql = """
                    SELECT title, content,
                           ts_rank(to_tsvector('simple', content),
                                   plainto_tsquery('simple', ?)) AS rank
                    FROM knowledge_docs
                    WHERE to_tsvector('simple', content)
                              @@ plainto_tsquery('simple', ?)
                       OR content ILIKE '%' || ? || '%'
                    ORDER BY rank DESC
                    LIMIT ?
                    """;

            var results = jdbcTemplate.query(sql,
                    (rs, rowNum) -> String.format("【%s】%s",
                            rs.getString("title"),
                            rs.getString("content")),
                    query, query, query, limit);

            if (results.isEmpty()) {
                return ToolResult.ok(
                        "未找到与「" + query + "」相关的知识文档。",
                        System.currentTimeMillis() - start);
            }

            String data = String.join("\n---\n", results);
            log.info("Knowledge search: query='{}', found {} results",
                    query, results.size());
            return ToolResult.ok(data, System.currentTimeMillis() - start);

        } catch (Exception e) {
            log.error("Knowledge search error", e);
            return ToolResult.fail("搜索异常: " + e.getMessage(),
                    System.currentTimeMillis() - start);
        }
    }

    @Override
    public String category() { return "knowledge"; }
}
