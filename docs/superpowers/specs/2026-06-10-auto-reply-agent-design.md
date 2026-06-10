# IM 自动化回复 AI Agent — 产品与架构设计文档

> 版本：v1.0  
> 日期：2026-06-10  
> 状态：设计阶段

---

## 1. 项目概述

### 1.1 项目背景

在日常业务中，跨部门沟通和客户支持经常产生大量重复性消息（如请假审批咨询、服务工单跟进、常见问题解答）。本项目旨在实现一个钉钉（首期）自动化回复 AI Agent，能理解上下文、查询内部知识库、调用系统接口执行操作，并输出拟人化回复。

### 1.2 核心目标

| 目标 | 描述 | 成功标准 |
|------|------|----------|
| 消息监听与路由 | 实时监听钉钉消息，过滤垃圾/非白名单消息 | 消息处理延迟 < 500ms |
| 意图识别与回复 | LLM 理解意图，生成拟人化回复 | 意图识别准确率 ≥ 85% |
| 工具调用 | 可插拔工具框架，查询知识库/OA/邮件等 | 新增 Tool 只需 1 个类 + 注解 |
| 长短期记忆 | 记住对话上下文，会话级状态管理 | 30min 内上下文连续可用 |

### 1.3 范围边界

- ✅ **首版包含**：钉钉机器人接入、意图识别、回复生成、可插拔工具框架、记忆管理、3 个示例 Tool
- ⏸️ **暂缓开发**：前端监控面板（模块6）
- 🔮 **后续版本**：企业微信适配、前端管理控制台、NL2SQL 查询、多租户

---

## 2. 架构设计

### 2.1 架构模式

采用 **模块化单体 + 事件驱动** 架构（方案C），基于 Spring Boot 3.2+ 实现。模块间通过标准 Java Interface + Spring Events 解耦，未来可按需拆分为独立微服务。

### 2.2 分层架构

```
┌────────────────────────────────────────────────────────┐
│                    接入层 (Adapter Layer)                │
│  ┌──────────┐  ┌──────────────┐  ┌──────────────┐     │
│  │ 钉钉      │  │ 企微(预留)    │  │ REST API     │     │
│  │ Webhook   │  │ Adapter      │  │ Controller   │     │
│  └──────────┘  └──────────────┘  └──────────────┘     │
├────────────────────────────────────────────────────────┤
│                  核心引擎 (Core Engine)                  │
│  ┌──────────┐ ┌───────────┐ ┌──────────┐ ┌─────────┐ │
│  │ 消息路由  │ │ 意图引擎   │ │ 回复生成  │ │ 工具调度 │ │
│  │ Router   │ │ Intent    │ │ Reply    │ │ Tool     │ │
│  └──────────┘ └───────────┘ └──────────┘ └─────────┘ │
│  ┌──────────┐                                          │
│  │ 记忆管理  │  ←  Spring EventBus 解耦 →               │
│  │ Memory   │                                          │
│  └──────────┘                                          │
├────────────────────────────────────────────────────────┤
│                  基础设施 (Infrastructure)               │
│  ┌──────┐  ┌───────┐  ┌──────────┐  ┌──────────┐     │
│  │ PG 16│  │Redis 7│  │Claude/千问│  │pgvector  │     │
│  └──────┘  └───────┘  └──────────┘  └──────────┘     │
└────────────────────────────────────────────────────────┘
```

### 2.3 请求处理完整链路

```
钉钉 Webhook 回调
  → MessageAdapter 验签/解密/白名单
  → 发射 MessageReceivedEvent
  → MessageRouter 消费（去重/限流）
  → MemoryManager 加载历史上下文
  → IntentEngine 调用 LLM 识别意图
  → [如需工具] ToolDispatcher 执行 Tool 调用
  → ReplyGenerator 生成拟人化回复
  → MessageAdapter 通过钉钉 API 推送回复
  → 对话持久化到 PostgreSQL + Redis 缓存
```

### 2.4 超时与降级策略

| 环节 | 超时时间 | 降级策略 |
|------|----------|----------|
| 消息验签 | 500ms | 直接丢弃 |
| LLM 意图识别 | 10s | 返回「正在处理中，请稍候...」 |
| Tool 调用 | 15s | 重试 2 次，失败返回降级回复 |
| 总链路 | 30s | 异步处理，返回受理回执 |

---

## 3. 子模块详细设计

### 3.1 模块拆分总览

| 编号 | 模块 | Maven 工程名 | AI 角色 | 优先级 |
|------|------|-------------|---------|--------|
| M1 | 需求分析与架构设计 | `docs/` | 系统架构师 | P0 |
| M2 | 消息接入与路由 | `agent-adapter/` | 后端开发工程师 | P0 |
| M3 | 意图识别与回复引擎 | `agent-core/` | AI 引擎工程师 | P0 |
| M4 | 工具调度框架 | `agent-tool/` | 集成工程师 | P0 |
| M5 | 记忆管理服务 | `agent-memory/` | 数据存储工程师 | P0 |
| M6 | 测试工程与部署 | 全局 | QA + DevOps | P0 |

### 3.2 M1 — 需求分析与架构设计

| 维度 | 内容 |
|------|------|
| **AI 角色** | 系统架构师 (System Architect) |
| **输入** | 用户需求描述、钉钉开放平台文档 |
| **输出** | `docs/architecture.md`、`docs/api-design.md`、`docs/data-model.md` |
| **核心任务** | 1. 梳理功能需求与非功能需求<br>2. 设计分层架构与模块接口契约<br>3. 数据模型设计（ER 图）<br>4. 技术选型与版本确定<br>5. 输出启动计划与任务依赖图 |
| **约束** | 遵循 Spring 生态规范、模块间接口隔离、预留企微扩展点 |

### 3.3 M2 — 消息接入与路由

| 维度 | 内容 |
|------|------|
| **AI 角色** | 后端开发工程师 (Backend Developer — Adapter) |
| **核心接口** | `MessageAdapter`（适配器 SPI）、`MessageRouter`（路由策略） |
| **核心任务** | 1. 实现钉钉 Webhook 回调接口（验签/解密/去重）<br>2. 白名单过滤 + 垃圾消息策略<br>3. Redis 令牌桶限流<br>4. 消息标准化为 `MessageDTO`<br>5. 发射 `MessageReceivedEvent` 到 Spring EventBus<br>6. 回复通过钉钉 API 推送<br>7. 预留 `MessageAdapter` 扩展点（企微等） |
| **输入** | 钉钉 HTTP 回调、`dingtalk.appKey/appSecret` |
| **输出** | `MessageDTO`（标准化后）、`MessageReceivedEvent` |
| **约束** | 处理延迟 < 500ms，配置从 `.env` 读取，支持多群组独立配置 |

**接口定义：**
```java
public interface MessageAdapter {
    /** 解析原始消息为统一 DTO */
    MessageDTO parse(String rawPayload);
    /** 验证签名 */
    boolean verifySignature(String payload, String signature, String timestamp);
    /** 推送回复消息 */
    void reply(String conversationId, String userId, String content);
}
```

### 3.4 M3 — 意图识别与回复引擎

| 维度 | 内容 |
|------|------|
| **AI 角色** | AI 引擎开发工程师 (AI Engineer) |
| **核心接口** | `LLMProvider`（LLM 抽象）、`IntentClassifier`、`ReplyGenerator` |
| **核心任务** | 1. 实现 LLM 意图分类（标签：FAQ/工单查询/审批进度/人工转接/闲聊）<br>2. 实现拟人化回复生成（Prompt Template + 上下文注入）<br>3. 实现 Function Calling 决策（判定是否调用 Tool）<br>4. 安全校验（敏感词过滤/幻觉检测）<br>5. 多 LLM Provider 支持（Claude → 通义千问可切换）<br>6. 10s 超时降级策略 |
| **输入** | `MessageDTO`、历史上下文列表、可用 Tool 列表 |
| **输出** | `IntentResult`（意图类型+置信度）、`ReplyResult`（回复文本+Functions Calls） |
| **约束** | LLM 超时 10s，超时返回「正在处理中」，安全性校验必须通过 |

**接口定义：**
```java
public interface LLMProvider {
    /** 意图分类 */
    IntentResult classify(String message, List<Message> history, List<ToolSchema> availableTools);
    /** 生成回复（可能包含 Function Call） */
    ReplyResult generate(String message, List<Message> history, String systemPrompt);
}
```

### 3.5 M4 — 工具调度框架

| 维度 | 内容 |
|------|------|
| **AI 角色** | 平台集成工程师 (Integration Engineer) |
| **核心接口** | `ToolProvider`（可插拔工具 SPI）、`ToolDispatcher`（调度引擎） |
| **核心任务** | 1. 设计 `ToolProvider` SPI 接口规范<br>2. 实现 Tool Registry（Spring 自动发现 + 注册）<br>3. 实现 Tool 执行器（超时 15s、重试 2 次、降级）<br>4. 实现 3 个示例 Tool：<br>   - **知识库检索 Tool**：pgvector 向量相似度搜索<br>   - **请假进度 Tool**：Mock OA API 查询<br>   - **邮件发送 Tool**：SMTP 发送<br>5. Tool 调用审计日志 |
| **输入** | LLM 返回的 Function Call 请求 |
| **输出** | `ToolResult`（成功/失败 + 结构化数据） |
| **约束** | Tool 超时 15s，重试 2 次，新增 Tool 只需 `@Tool` 注解 |

**核心思想：** 新增一个工具只需实现 `ToolProvider` 接口 + 添加 `@Component`，系统自动发现并注册，LLM 自动感知可用工具列表。零配置接入。

**接口定义：**
```java
public interface ToolProvider {
    /** 工具唯一名称（给 LLM 做 Function Calling） */
    String name();
    /** 工具描述（LLM 用此判断是否调用） */
    String description();
    /** 参数 Schema（JSON Schema 格式） */
    Map<String, Object> parameterSchema();
    /** 执行工具调用 */
    ToolResult execute(Map<String, Object> params);
}
```

### 3.6 M5 — 记忆管理服务

| 维度 | 内容 |
|------|------|
| **AI 角色** | 数据与存储工程师 (Data/Storage Engineer) |
| **核心接口** | `MemoryService` |
| **核心任务** | 1. 设计对话数据模型（会话/消息/用户）<br>2. 短期记忆：Redis 最近 N 轮对话，TTL 30min<br>3. 长期记忆：PostgreSQL 持久化全部对话<br>4. 上下文窗口裁剪：最近 N 轮 + 关键信息摘要<br>5. 用户画像存储（角色/部门/偏好）<br>6. 提供 Memory 查询 API 供意图引擎使用 |
| **输入** | `MessageDTO`、`sessionId` |
| **输出** | `List<Message>`（上下文历史） |
| **约束** | Token 预算 ≤ 4K，Redis TTL ≤ 30min，裁剪策略保留最近 10 轮 + 关键摘要 |

**接口定义：**
```java
public interface MemoryService {
    /** 获取会话上下文 */
    List<Message> getContext(String sessionId);
    /** 追加消息到会话 */
    void append(String sessionId, Message message);
    /** 获取用户画像 */
    UserProfile getProfile(String userId);
    /** 裁剪上下文到 Token 预算内 */
    List<Message> trim(List<Message> context, int maxTokens);
}
```

---

## 4. 数据模型

### 4.1 核心实体

```
┌─────────────┐     ┌──────────────────┐     ┌─────────────┐
│   Session   │     │     Message      │     │    User     │
├─────────────┤     ├──────────────────┤     ├─────────────┤
│ id (PK)     │←──→│ id (PK)          │     │ id (PK)     │
│ userId      │     │ sessionId (FK)   │←──→│ dingtalkId  │
│ status      │     │ role (user/agent)│     │ userName    │
│ createdAt   │     │ content          │     │ department  │
│ updatedAt   │     │ intentType       │     │ role        │
└─────────────┘     │ toolCallId       │     │ createdAt   │
                    │ metadata (JSONB) │     └─────────────┘
                    │ createdAt        │
                    └──────────────────┘

┌──────────────┐    ┌──────────────────┐
│  ToolCall    │    │  KnowledgeDoc    │
├──────────────┤    ├──────────────────┤
│ id (PK)      │    │ id (PK)          │
│ messageId FK │    │ title            │
│ toolName     │    │ content          │
│ params (JSON)│    │ embedding (VECTOR)│
│ result (JSON)│    │ metadata (JSONB) │
│ status       │    │ createdAt        │
│ duration     │    └──────────────────┘
│ createdAt    │
└──────────────┘
```

### 4.2 Redis 缓存设计

| Key Pattern | 用途 | TTL |
|-------------|------|-----|
| `session:{id}:context` | 会话上下文列表 | 30 min |
| `user:{id}:profile` | 用户画像 | 60 min |
| `rate:{userId}:{minute}` | 限流计数器 | 1 min |
| `dedup:{msgHash}` | 消息去重 | 5 min |

---

## 5. 项目工程结构

```
auto-replay-agent/
├── agent-boot/                # 启动模块：聚合所有模块，Spring Boot 主类
│   ├── src/main/java/.../
│   │   └── AutoReplayApplication.java
│   └── src/main/resources/
│       ├── application.yml    # 非敏感配置
│       └── application-dev.yml
├── agent-adapter/             # 消息接入层
│   ├── src/main/java/.../
│   │   ├── dingtalk/          # 钉钉实现
│   │   │   ├── DingTalkAdapter.java
│   │   │   └── DingTalkController.java
│   │   ├── router/
│   │   │   ├── MessageRouter.java
│   │   │   └── RateLimiter.java
│   │   └── spi/
│   │       └── MessageAdapter.java  # 适配器 SPI
│   └── src/test/
├── agent-core/                # 核心引擎
│   ├── src/main/java/.../
│   │   ├── intent/
│   │   │   ├── IntentEngine.java
│   │   │   └── IntentClassifier.java
│   │   ├── reply/
│   │   │   └── ReplyGenerator.java
│   │   ├── llm/
│   │   │   ├── LLMProvider.java      # LLM 抽象 SPI
│   │   │   ├── ClaudeProvider.java
│   │   │   └── QianwenProvider.java
│   │   ├── event/
│   │   │   └── MessageReceivedEvent.java
│   │   └── security/
│   │       └── ContentFilter.java
│   └── src/test/
├── agent-tool/                # 工具调度框架
│   ├── src/main/java/.../
│   │   ├── spi/
│   │   │   └── ToolProvider.java     # 工具 SPI
│   │   ├── dispatcher/
│   │   │   ├── ToolDispatcher.java
│   │   │   └── ToolRegistry.java
│   │   └── tools/
│   │       ├── KnowledgeSearchTool.java
│   │       ├── LeaveQueryTool.java
│   │       └── EmailSendTool.java
│   └── src/test/
├── agent-memory/              # 记忆管理
│   ├── src/main/java/.../
│   │   ├── MemoryService.java
│   │   ├── RedisMemoryStore.java
│   │   ├── PgMemoryStore.java
│   │   └── ContextTrimmer.java
│   └── src/test/
├── agent-api/                 # REST API（轻量，供后续前端对接）
│   ├── src/main/java/.../
│   │   ├── controller/
│   │   │   ├── SessionController.java
│   │   │   └── StatsController.java
│   │   └── dto/
│   └── src/test/
├── docker-compose.yml         # PostgreSQL + Redis 本地开发环境
├── Dockerfile                 # 应用容器化
├── .env.example               # 环境变量模板
├── .env                       # 实际环境变量（gitignore）
├── .gitignore
├── pom.xml                    # Maven 父 POM
└── README.md
```

---

## 6. 关键配置与环境变量 (`.env`)

```bash
# ============ 钉钉配置 ============
DINGTALK_APP_KEY=dingxxxxxxxxxxxx
DINGTALK_APP_SECRET=xxxxxxxxxxxxxxxxxxxxxxxx
DINGTALK_WEBHOOK_TOKEN=xxxxxxxxxxxxxxxx
DINGTALK_AES_KEY=xxxxxxxxxxxxxxxxxxxxxxxx

# ============ LLM 配置 ============
LLM_PROVIDER=claude              # claude | qianwen
CLAUDE_API_KEY=sk-ant-xxxxxxxxx
CLAUDE_MODEL=claude-opus-4-8
QIANWEN_API_KEY=sk-xxxxxxxxx
QIANWEN_MODEL=qwen-max

# ============ 数据库配置 ============
DB_URL=jdbc:postgresql://localhost:5432/auto_replay
DB_USER=agent
DB_PASSWORD=xxxxxxxx

# ============ Redis 配置 ============
REDIS_HOST=localhost
REDIS_PORT=6379
REDIS_PASSWORD=xxxxxxxx

# ============ 安全配置 ============
WHITELIST_ENABLED=true
RATE_LIMIT_PER_MINUTE=30
LLM_TIMEOUT_SECONDS=10
TOOL_TIMEOUT_SECONDS=15

# ============ 邮件配置（示例 Tool） ============
SMTP_HOST=smtp.company.com
SMTP_PORT=587
SMTP_USER=noreply@company.com
SMTP_PASSWORD=xxxxxxxx
```

---

## 7. 部署架构（AWS）

```
                              ┌──────────────────────┐
                              │   AWS Cloud          │
                              │                      │
  Internet ──────────────────►│  ┌────────────────┐  │
                            │  │  ALB (HTTPS)    │  │
                            │  └───────┬────────┘  │
                            │          │            │
                            │  ┌───────▼────────┐  │
                            │  │  EC2 (Auto Scaling)│
                            │  │  ┌────────────┐ │  │
                            │  │  │ Docker     │ │  │
                            │  │  │ Agent Boot │ │  │
                            │  │  └────────────┘ │  │
                            │  └───────┬─────────┘  │
                            │          │            │
                            │  ┌───────▼────────┐  │
                            │  │  RDS PostgreSQL │  │
                            │  │  + pgvector     │  │
                            │  └────────────────┘  │
                            │                      │
                            │  ┌────────────────┐  │
                            │  │  ElastiCache    │  │
                            │  │  (Redis)        │  │
                            │  └────────────────┘  │
                            │                      │
                            │  ┌────────────────┐  │
                            │  │  Secrets Manager│  │
                            │  └────────────────┘  │
                            └──────────────────────┘
```

- **ALB**：HTTPS 终结，转发到 EC2
- **EC2**：Docker 运行 Spring Boot 应用，Auto Scaling 2-4 台
- **RDS PostgreSQL**：db.t4g.medium，多 AZ，开启 pgvector 扩展
- **ElastiCache**：cache.t4g.small，会话缓存 + 限流
- **Secrets Manager**：存储 API Key、Token 等敏感配置

---

## 8. 模块间依赖关系

```
M1（架构设计）
    ↓
M2（消息接入）──→ M3（意图引擎）──→ M4（工具调度）
                    ↓
                  M5（记忆管理）←── 被 M3/M4 依赖
                    ↓
                  M6（测试 + 部署）—— 横切所有模块
```

**开发顺序建议：** M1 → M2 + M5（并行）→ M3 → M4 → M6

---

## 9. 非功能需求

| 需求 | 指标 |
|------|------|
| 可用性 | 99.5%（非核心关键业务，单实例 + ALB 即可） |
| 消息处理延迟 | P99 < 10s（含 LLM 调用） |
| 并发 | 支持 50 QPS（日均千条消息场景） |
| 安全 | 钉钉验签 + 敏感词过滤 + API Key 加密存储 |
| 可测试性 | 核心模块单测覆盖率 ≥ 80% |
| 可扩展性 | 新增 IM 平台只需实现 `MessageAdapter` 接口 |

---

## 10. 风险与缓解

| 风险 | 概率 | 影响 | 缓解措施 |
|------|------|------|----------|
| LLM API 不稳定 | 中 | 高 | 多 Provider 切换 + 10s 超时降级 |
| 钉钉接口变更 | 低 | 中 | Adapter 接口隔离，变更局限在 `agent-adapter` |
| 向量检索延迟高 | 低 | 低 | pgvector 足够支撑当前规模，后续可切 Milvus |
| 单点故障 | 中 | 中 | ALB + Auto Scaling 2+ 实例 |
| 幻觉导致错误回复 | 中 | 中 | 内容安全过滤 + 人工抽查日志 |
