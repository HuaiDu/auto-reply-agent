# IM 自动化回复 AI Agent

> 基于 Spring Boot 3.2 的钉钉自动化回复 AI Agent，支持意图识别、工具调用和上下文记忆。

## 🚀 快速开始

### 环境要求

- JDK 17+
- Maven 3.9+
- Docker & Docker Compose
- 钉钉机器人应用（AppKey/AppSecret）

### 本地启动

```bash
# 1. 克隆仓库
git clone <repo-url> && cd auto-replay-agent

# 2. 配置环境变量
cp .env.example .env
# 编辑 .env 填入实际的钉钉 Token 和 LLM API Key

# 3. 启动依赖服务
docker-compose up -d

# 4. 编译并启动
mvn spring-boot:run -pl agent-boot
```

服务启动后：
- 应用端口: `http://localhost:8080`
- 钉钉 Webhook: `http://<your-domain>:8080/api/dingtalk/webhook`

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

## 📁 项目结构

```
auto-replay-agent/
├── agent-boot/         # 启动模块，Spring Boot 主类 + 事件编排
├── agent-adapter/      # 消息接入层（钉钉适配器 + 路由 + 限流）
├── agent-core/         # 核心引擎（LLM Provider + 意图识别 + 回复生成 + DTO）
├── agent-tool/         # 工具调度框架 + 3 个示例 Tools
├── agent-memory/       # 记忆管理（Redis 短期 + PostgreSQL 长期）
├── agent-api/          # REST API（预留前端对接）
├── docs/               # 架构文档
├── docker-compose.yml  # 本地开发环境
├── Dockerfile          # 应用容器化
└── .env.example        # 环境变量模板
```

## 🔧 核心功能

| 功能 | 说明 |
|------|------|
| 消息路由 | 监听钉钉 Webhook，自动过滤垃圾消息和白名单外用户 |
| 意图识别 | 调用 Claude / 通义千问将用户消息分类为 FAQ/工单/审批/转人工/闲聊 |
| Function Calling | LLM 决定需要调用哪个 Tool，系统自动执行并注入结果到回复 |
| 知识库检索 | 基于 pgvector + PostgreSQL 全文搜索的文档检索 |
| 工具插件化 | 新增工具只需实现 `ToolProvider` 接口 + `@Component` 注解 |
| 上下文记忆 | Redis 短期记忆（30min TTL）+ PostgreSQL 长期持久化 |

## 🏗️ 架构

```
钉钉 Webhook → Adapter (验签/解析) → EventBus → CoreEventHandler
                                                    ├── Memory (加载上下文)
                                                    ├── Intent Engine (意图分类)
                                                    ├── Tool Dispatcher (工具调用)
                                                    ├── Reply Generator (生成回复)
                                                    └── Adapter (推送回复)
```

## 📊 技术栈

- **语言**: Java 17
- **框架**: Spring Boot 3.2 + Spring Data JPA + Spring Data Redis
- **数据库**: PostgreSQL 16 (pgvector) + Redis 7
- **LLM**: Anthropic Claude API / 阿里通义千问
- **部署**: Docker + AWS (EC2 + RDS + ElastiCache)
- **CI/CD**: GitHub Actions

## 📖 文档

- [架构设计文档](docs/superpowers/specs/2026-06-10-auto-reply-agent-design.md)
- [实施计划](docs/superpowers/plans/2026-06-10-auto-reply-agent.md)

## 📄 License

MIT
