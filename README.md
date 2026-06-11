# IM 自动化回复 AI Agent

> 基于 Spring Boot 3.2 的钉钉/企业微信自动化回复 AI Agent，支持意图识别、工具调用（Function Calling）和上下文记忆。

## 🚀 快速开始

### 环境要求

- JDK 21+
- Maven 3.9+
- Docker & Docker Compose
- 钉钉机器人应用 或 企业微信应用

### 本地启动

```bash
# 1. 克隆仓库
git clone <repo-url> && cd auto-replay-agent

# 2. 配置环境变量
cp .env.example .env
# 编辑 .env 填入实际的 IM Token 和 LLM API Key（详见下方「配置说明」）

# 3. 启动依赖服务
docker-compose up -d

# 4. 编译并启动
mvn spring-boot:run -pl agent-boot
```

服务启动后：
- 应用端口: `http://localhost:8080`
- 钉钉 Webhook: `http://<your-domain>:8080/api/dingtalk/webhook`
- 企业微信回调: `http://<your-domain>:8080/api/wecom/callback`

### Docker 部署

```bash
mvn package -DskipTests -pl agent-boot -am
docker build -t autoreplay-agent:latest .
docker run -d \
  --env-file .env \
  -p 8080:8080 \
  --name autoreplay \
  autoreplay-agent:latest
```

## ⚙️ 配置说明

### 钉钉机器人配置

1. 登录 [钉钉开放平台](https://open.dingtalk.com)，创建机器人应用
2. 获取 AppKey、AppSecret、Webhook Token
3. 在 `.env` 中填入：

```bash
DINGTALK_APP_KEY=dingxxxxxxxxxxxx
DINGTALK_APP_SECRET=xxxxxxxxxxxxxxxx
DINGTALK_WEBHOOK_TOKEN=xxxxxxxxxxxxxxxx
```

4. 将 Webhook 地址配置为：`https://<your-domain>/api/dingtalk/webhook`

### 企业微信配置

1. 登录 [企业微信管理后台](https://work.weixin.qq.com)，创建自建应用
2. 获取 CorpID、Token、EncodingAESKey、AgentID、Secret
3. 在 `.env` 中填入：

```bash
WECOM_CORP_ID=wwxxxxxxxxxxxx
WECOM_TOKEN=xxxxxxxxxxxxxxxx
WECOM_ENCODING_AES_KEY=xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
WECOM_AGENT_ID=1000001
WECOM_SECRET=xxxxxxxxxxxxxxxxxxxxxxxx
```

4. 在应用设置中配置回调 URL：`https://<your-domain>/api/wecom/callback`

### LLM 配置

```bash
LLM_PROVIDER=claude             # 当前已实现: claude
CLAUDE_API_KEY=sk-ant-xxxxxxxxx
CLAUDE_MODEL=claude-opus-4-8
LLM_TIMEOUT_SECONDS=10
LLM_MAX_TOKENS=1024
MEMORY_MAX_TOKENS=4000
# 通义千问配置项已预留；需要新增 QianwenProvider 后再启用
# QIANWEN_API_KEY=sk-xxxxxxxxx
# QIANWEN_MODEL=qwen-max
```

### 完整环境变量

详见 [.env.example](.env.example)，包含数据库、Redis、限流参数、邮件 SMTP 等全部可配置项。

## 📁 项目结构

```
auto-replay-agent/
├── agent-boot/         # 启动模块，Spring Boot 主类 + 事件编排
├── agent-adapter/      # 消息接入层（钉钉 + 企业微信适配器 + 路由 + 限流）
├── agent-core/         # 核心引擎（LLM Provider + 意图识别 + 回复生成 + DTO）
├── agent-tool/         # 工具调度框架 + 3 个示例 Tools
├── agent-memory/       # 记忆管理（Redis 短期 + PostgreSQL 长期 + 裁剪）
├── agent-api/          # REST API（预留前端对接）
├── docs/               # 架构文档 + 实施计划
├── docker-compose.yml  # 本地开发环境（PostgreSQL + Redis）
├── Dockerfile          # 应用容器化
├── .github/workflows/  # CI/CD Pipeline
├── .env.example        # 环境变量模板
└── README.md
```

## 🔧 核心功能

| 功能 | 说明 |
|------|------|
| **双平台接入** | 钉钉 + 企业微信，统一 `MessageAdapter` SPI |
| **消息路由** | 实时监听 Webhook，白名单过滤 + 内存令牌桶限流；内容安全由敏感词过滤处理 |
| **意图识别** | LLM 分类为 FAQ / 工单 / 审批 / 转人工 / 闲聊，含关键词兜底 |
| **Function Calling** | LLM 从 ToolRegistry 获取可用工具列表，自主决策调用 |
| **工具插件化** | 新增工具只需实现 `ToolProvider` 接口 + `@Component` 注解，零配置注册；内置请假查询当前为 Mock 示例 |
| **上下文记忆** | Redis 短期记忆（30min TTL）+ PostgreSQL 长期持久化 + Token 预算裁剪 |
| **内容安全** | 敏感词过滤 + 超时降级（LLM 10s / Tool 15s） |

## 🏗️ 架构

```
钉钉/企业微信 Webhook → Adapter (验签/解密/解析)
                     ↓
                MessageRouter (白名单 + 限流)
                     ↓
                CoreEventHandler
                     ├── ContentFilter (敏感词)
                     ├── MemoryService (加载上下文)
                     ├── IntentEngine + 可用工具列表
                     ├── ToolDispatcher (执行工具调用)
                     ├── ReplyGenerator (拟人化中文回复)
                     ├── MemoryService (持久化记忆)
                     └── MessageAdapter (平台推送回复)
```

## 🔌 如何新增一个 Tool

1. 创建类实现 `ToolProvider` 接口：

```java
@Component
public class MyNewTool implements ToolProvider {
    @Override public String name() { return "my_new_tool"; }
    
    @Override public String description() { 
        return "这个工具的描述，LLM 根据此判断何时调用"; 
    }
    
    @Override public Map<String, Object> parameterSchema() {
        return Map.of("type", "object",
            "properties", Map.of("param1", 
                Map.of("type", "string", "description", "参数说明")),
            "required", List.of("param1"));
    }
    
    @Override public ToolResult execute(Map<String, Object> params) {
        String param1 = (String) params.get("param1");
        // 调用实际 API / 执行业务逻辑
        return ToolResult.ok("执行结果", durationMs);
    }
}
```

2. 重启应用，Tool 自动注册到 ToolRegistry，LLM 即可感知并调用。

## 🌐 API 端点

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/dingtalk/webhook` | 钉钉机器人消息回调 |
| GET | `/api/wecom/callback` | 企业微信 URL 验证 |
| POST | `/api/wecom/callback` | 企业微信消息回调 |

## 📊 技术栈

| 层级 | 技术 | 说明 |
|------|------|------|
| 语言 | Java 21 | LTS |
| 框架 | Spring Boot 3.2 | 模块化单体 |
| 解耦 | Spring Events | 内部事件总线 |
| 数据库 | PostgreSQL 16 | 对话记录 + 知识库全文检索 |
| 缓存 | Redis 7 | 会话上下文 + 摘要缓存 |
| LLM | Claude | Function Calling 支持；通义千问配置预留，Provider 待实现 |
| 构建 | Maven 3.9+ | 多模块管理 |
| 部署 | Docker | 本地 Compose 依赖 PostgreSQL + Redis |
| CI/CD | GitHub Actions | 自动构建 + 测试 |

## 📖 文档

- [架构设计文档](docs/superpowers/specs/2026-06-10-auto-reply-agent-design.md) — 完整架构、数据模型、接口设计
- [实施计划](docs/superpowers/plans/2026-06-10-auto-reply-agent.md) — 21 个分解任务

## 📄 License

MIT
