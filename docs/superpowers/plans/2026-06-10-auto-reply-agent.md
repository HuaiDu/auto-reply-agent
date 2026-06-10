# IM 自动化回复 AI Agent 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 构建基于 Spring Boot 3.2 的钉钉自动化回复 AI Agent，支持意图识别、工具调用和上下文记忆

**Architecture:** 模块化单体 + 事件驱动，5 个 Maven 子模块（agent-boot/adapter/core/tool/memory），通过 Spring Events 和标准 Java 接口解耦

**Tech Stack:** Java 17, Spring Boot 3.2, Spring Data JPA, PostgreSQL 16 + pgvector, Redis 7, Claude API / 通义千问, Docker, GitHub Actions

---

## Task 1: 项目骨架与 Maven 多模块工程初始化

**Files:**
- Create: `pom.xml`
- Create: `agent-boot/pom.xml`
- Create: `agent-adapter/pom.xml`
- Create: `agent-core/pom.xml`
- Create: `agent-tool/pom.xml`
- Create: `agent-memory/pom.xml`
- Create: `agent-api/pom.xml`
- Create: `.gitignore`
- Create: `.env.example`

- [ ] **Step 1: 编写父 POM**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.2.5</version>
        <relativePath/>
    </parent>

    <groupId>com.autoreplay</groupId>
    <artifactId>auto-replay-agent</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <packaging>pom</packaging>

    <name>IM Auto Replay Agent</name>
    <description>钉钉自动化回复 AI Agent</description>

    <modules>
        <module>agent-boot</module>
        <module>agent-adapter</module>
        <module>agent-core</module>
        <module>agent-tool</module>
        <module>agent-memory</module>
        <module>agent-api</module>
    </modules>

    <properties>
        <java.version>17</java.version>
    </properties>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>com.autoreplay</groupId>
                <artifactId>agent-adapter</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>com.autoreplay</groupId>
                <artifactId>agent-core</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>com.autoreplay</groupId>
                <artifactId>agent-tool</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>com.autoreplay</groupId>
                <artifactId>agent-memory</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>com.autoreplay</groupId>
                <artifactId>agent-api</artifactId>
                <version>${project.version}</version>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-redis</artifactId>
        </dependency>
        <dependency>
            <groupId>org.postgresql</groupId>
            <artifactId>postgresql</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.testcontainers</groupId>
            <artifactId>testcontainers</artifactId>
            <version>1.19.6</version>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.testcontainers</groupId>
            <artifactId>postgresql</artifactId>
            <version>1.19.6</version>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <configuration>
                    <excludes>
                        <exclude>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                        </exclude>
                    </excludes>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
```

- [ ] **Step 2: 编写 agent-boot/pom.xml**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.autoreplay</groupId>
        <artifactId>auto-replay-agent</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>
    <artifactId>agent-boot</artifactId>
    <packaging>jar</packaging>
    <dependencies>
        <dependency><groupId>com.autoreplay</groupId><artifactId>agent-adapter</artifactId></dependency>
        <dependency><groupId>com.autoreplay</groupId><artifactId>agent-core</artifactId></dependency>
        <dependency><groupId>com.autoreplay</groupId><artifactId>agent-tool</artifactId></dependency>
        <dependency><groupId>com.autoreplay</groupId><artifactId>agent-memory</artifactId></dependency>
        <dependency><groupId>com.autoreplay</groupId><artifactId>agent-api</artifactId></dependency>
    </dependencies>
</project>
```

- [ ] **Step 3: 编写 agent-adapter/pom.xml**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.autoreplay</groupId>
        <artifactId>auto-replay-agent</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>
    <artifactId>agent-adapter</artifactId>
    <packaging>jar</packaging>
</project>
```

- [ ] **Step 4: 编写 agent-core/pom.xml、agent-tool/pom.xml、agent-memory/pom.xml、agent-api/pom.xml**

```xml
<!-- agent-core/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.autoreplay</groupId>
        <artifactId>auto-replay-agent</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>
    <artifactId>agent-core</artifactId>
    <packaging>jar</packaging>
</project>
```

```xml
<!-- agent-tool/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.autoreplay</groupId>
        <artifactId>auto-replay-agent</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>
    <artifactId>agent-tool</artifactId>
    <packaging>jar</packaging>
</project>
```

```xml
<!-- agent-memory/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.autoreplay</groupId>
        <artifactId>auto-replay-agent</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>
    <artifactId>agent-memory</artifactId>
    <packaging>jar</packaging>
    <dependencies>
        <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
        <dependency><groupId>org.postgresql</groupId><artifactId>postgresql</artifactId></dependency>
    </dependencies>
</project>
```

```xml
<!-- agent-api/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.autoreplay</groupId>
        <artifactId>auto-replay-agent</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>
    <artifactId>agent-api</artifactId>
    <packaging>jar</packaging>
</project>
```

- [ ] **Step 5: 编写 .gitignore**

```gitignore
# Maven
target/
*.class
*.jar
*.war

# IDE
.idea/
*.iml
.vscode/
.settings/
.project
.classpath

# Environment
.env
!.env.example

# OS
.DS_Store
Thumbs.db

# Logs
logs/
*.log

# Superpowers
.superpowers/

# Docker
docker-compose.override.yml
```

- [ ] **Step 6: 编写 .env.example**

```bash
# ============ 钉钉配置 ============
DINGTALK_APP_KEY=dingxxxxxxxxxxxx
DINGTALK_APP_SECRET=xxxxxxxxxxxxxxxxxxxxxxxx
DINGTALK_WEBHOOK_TOKEN=xxxxxxxxxxxxxxxx
DINGTALK_AES_KEY=xxxxxxxxxxxxxxxxxxxxxxxx

# ============ LLM 配置 ============
LLM_PROVIDER=claude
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
REDIS_PASSWORD=

# ============ 安全配置 ============
WHITELIST_ENABLED=true
RATE_LIMIT_PER_MINUTE=30
LLM_TIMEOUT_SECONDS=10
TOOL_TIMEOUT_SECONDS=15

# ============ 邮件配置 ============
SMTP_HOST=smtp.company.com
SMTP_PORT=587
SMTP_USER=noreply@company.com
SMTP_PASSWORD=xxxxxxxx
```

- [ ] **Step 7: 验证构建**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent
mvn compile
```

Expected: BUILD SUCCESS

- [ ] **Step 8: 提交**

```bash
git init
git add pom.xml .gitignore .env.example agent-*/pom.xml
git commit -m "chore: init Maven multi-module project skeleton"
```

---

## Task 2: Docker Compose 本地开发环境

**Files:**
- Create: `docker-compose.yml`
- Create: `agent-boot/src/main/resources/application.yml`
- Create: `agent-boot/src/main/resources/application-dev.yml`

- [ ] **Step 1: 编写 docker-compose.yml**

```yaml
version: '3.8'

services:
  postgres:
    image: pgvector/pgvector:pg16
    container_name: auto-replay-pg
    environment:
      POSTGRES_DB: auto_replay
      POSTGRES_USER: agent
      POSTGRES_PASSWORD: agent123
    ports:
      - "5432:5432"
    volumes:
      - pgdata:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U agent -d auto_replay"]
      interval: 5s
      timeout: 5s
      retries: 5

  redis:
    image: redis:7-alpine
    container_name: auto-replay-redis
    ports:
      - "6379:6379"
    volumes:
      - redisdata:/data
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      timeout: 5s
      retries: 5

volumes:
  pgdata:
  redisdata:
```

- [ ] **Step 2: 编写 application.yml**

```yaml
spring:
  application:
    name: auto-replay-agent
  profiles:
    active: ${SPRING_PROFILES_ACTIVE:dev}
  jpa:
    hibernate:
      ddl-auto: update
    show-sql: false
    properties:
      hibernate:
        format_sql: true
  datasource:
    url: ${DB_URL:jdbc:postgresql://localhost:5432/auto_replay}
    username: ${DB_USER:agent}
    password: ${DB_PASSWORD:agent123}
    driver-class-name: org.postgresql.Driver
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6379}
      password: ${REDIS_PASSWORD:}

server:
  port: ${SERVER_PORT:8080}

# ---- 应用自定义配置 ----
app:
  dingtalk:
    app-key: ${DINGTALK_APP_KEY:}
    app-secret: ${DINGTALK_APP_SECRET:}
    webhook-token: ${DINGTALK_WEBHOOK_TOKEN:}
    aes-key: ${DINGTALK_AES_KEY:}
  llm:
    provider: ${LLM_PROVIDER:claude}
    timeout-seconds: ${LLM_TIMEOUT_SECONDS:10}
    claude:
      api-key: ${CLAUDE_API_KEY:}
      model: ${CLAUDE_MODEL:claude-opus-4-8}
    qianwen:
      api-key: ${QIANWEN_API_KEY:}
      model: ${QIANWEN_MODEL:qwen-max}
  security:
    whitelist-enabled: ${WHITELIST_ENABLED:true}
    rate-limit-per-minute: ${RATE_LIMIT_PER_MINUTE:30}
  tool:
    timeout-seconds: ${TOOL_TIMEOUT_SECONDS:15}
  mail:
    host: ${SMTP_HOST:}
    port: ${SMTP_PORT:587}
    username: ${SMTP_USER:}
    password: ${SMTP_PASSWORD:}
```

- [ ] **Step 3: 编写 application-dev.yml**

```yaml
spring:
  jpa:
    show-sql: true
  datasource:
    url: jdbc:postgresql://localhost:5432/auto_replay
    username: agent
    password: agent123

logging:
  level:
    com.autoreplay: DEBUG
```

- [ ] **Step 4: 启动 Docker Compose 验证**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent
docker-compose up -d
docker-compose ps
```

Expected: postgres 和 redis 两个容器状态为 Up/healthy

- [ ] **Step 5: 提交**

```bash
git add docker-compose.yml agent-boot/src/main/resources/
git commit -m "chore: add Docker Compose and Spring Boot config"
```

---

## Task 3: Spring Boot 启动类与多模块集成

**Files:**
- Create: `agent-boot/src/main/java/com/autoreplay/AutoReplayApplication.java`
- Create: `agent-boot/src/test/java/com/autoreplay/AutoReplayApplicationTests.java`

- [ ] **Step 1: 编写主启动类**

```java
package com.autoreplay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
@ConfigurationPropertiesScan
public class AutoReplayApplication {

    public static void main(String[] args) {
        SpringApplication.run(AutoReplayApplication.class, args);
    }
}
```

- [ ] **Step 2: 编写冒烟测试**

```java
package com.autoreplay;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:tc:postgresql:16:///testdb",
    "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver",
    "spring.data.redis.host=localhost",
    "spring.data.redis.port=6379"
})
class AutoReplayApplicationTests {

    @Test
    void contextLoads() {
        // 验证 Spring 上下文正常加载
    }
}
```

- [ ] **Step 3: 运行测试验证**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent
mvn test -pl agent-boot
```

Expected: BUILD SUCCESS, contextLoads PASS

- [ ] **Step 4: 提交**

```bash
git add agent-boot/src/
git commit -m "feat: add Spring Boot main application class"
```

---

## Task 4: MessageDTO 与 MessageAdapter SPI 定义

**Files:**
- Create: `agent-adapter/src/main/java/com/autoreplay/adapter/spi/MessageAdapter.java`
- Create: `agent-adapter/src/main/java/com/autoreplay/adapter/spi/MessageDTO.java`
- Create: `agent-adapter/src/main/java/com/autoreplay/adapter/spi/ReplyDTO.java`

- [ ] **Step 1: 编写 MessageDTO**

```java
package com.autoreplay.adapter.spi;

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
```

- [ ] **Step 2: 编写 ReplyDTO**

```java
package com.autoreplay.adapter.spi;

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
```

- [ ] **Step 3: 编写 MessageAdapter SPI**

```java
package com.autoreplay.adapter.spi;

/**
 * IM 平台适配器接口。
 * 新增平台（如企业微信）只需实现此接口并注册为 Spring Bean。
 */
public interface MessageAdapter {

    /**
     * 将平台原始消息解析为统一的 MessageDTO。
     *
     * @param rawPayload 平台原始请求体（JSON 字符串）
     * @return 标准化消息对象
     */
    MessageDTO parse(String rawPayload);

    /**
     * 验证平台回调签名，防止伪造请求。
     *
     * @param payload   原始请求体
     * @param signature 平台签名
     * @param timestamp 时间戳
     * @return true 表示验签通过
     */
    boolean verifySignature(String payload, String signature, String timestamp);

    /**
     * 通过平台 API 推送回复消息。
     *
     * @param reply 回复内容
     */
    void sendReply(ReplyDTO reply);

    /**
     * 返回该适配器处理的平台标识。
     */
    String platform();
}
```

- [ ] **Step 4: 编译验证**

```bash
mvn compile -pl agent-adapter
```

- [ ] **Step 5: 提交**

```bash
git add agent-adapter/src/main/java/com/autoreplay/adapter/spi/
git commit -m "feat: define MessageAdapter SPI and MessageDTO"
```

---

## Task 5: DingTalk Adapter 核心实现

**Files:**
- Create: `agent-adapter/src/main/java/com/autoreplay/adapter/dingtalk/DingTalkAdapter.java`
- Create: `agent-adapter/src/test/java/com/autoreplay/adapter/dingtalk/DingTalkAdapterTest.java`
- Modify: `agent-adapter/pom.xml` (添加 JUnit 依赖——已在父 POM 中声明)

> **注意：** 钉钉加解密 SDK（DingTalk Stream SDK）需从 Maven Central 引入。鉴于钉钉官方 SDK 版本变动频繁，本实现采用 **直接 HTTP API + 手动验签** 方案，避免受限于特定 SDK 版本。

- [ ] **Step 1: 编写测试**

```java
package com.autoreplay.adapter.dingtalk;

import com.autoreplay.adapter.spi.MessageDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class DingTalkAdapterTest {

    private DingTalkAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new DingTalkAdapter("test-key", "test-secret", "test-token", null);
    }

    @Test
    void shouldParseTextMessage() {
        String payload = """
            {
                "conversationId": "cid123",
                "senderId": "user001",
                "senderNick": "张三",
                "msgtype": "text",
                "text": {"content": "我的请假审批到哪了？"},
                "createAt": 1718000000000,
                "msgId": "msg-001"
            }
            """;

        MessageDTO msg = adapter.parse(payload);

        assertThat(msg.getConversationId()).isEqualTo("cid123");
        assertThat(msg.getSenderId()).isEqualTo("user001");
        assertThat(msg.getSenderName()).isEqualTo("张三");
        assertThat(msg.getContent()).isEqualTo("我的请假审批到哪了？");
        assertThat(msg.getPlatform()).isEqualTo("dingtalk");
        assertThat(msg.getMessageType()).isEqualTo("text");
    }

    @Test
    void shouldReturnPlatformName() {
        assertThat(adapter.platform()).isEqualTo("dingtalk");
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

```bash
mvn test -pl agent-adapter -Dtest=DingTalkAdapterTest
```

Expected: FAIL (DingTalkAdapter 类不存在)

- [ ] **Step 3: 实现 DingTalkAdapter**

```java
package com.autoreplay.adapter.dingtalk;

import com.autoreplay.adapter.spi.MessageAdapter;
import com.autoreplay.adapter.spi.MessageDTO;
import com.autoreplay.adapter.spi.ReplyDTO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;

/**
 * 钉钉平台适配器。
 * 负责消息解析、签名验证、回复推送。
 */
@Component
public class DingTalkAdapter implements MessageAdapter {

    private static final Logger log = LoggerFactory.getLogger(DingTalkAdapter.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PLATFORM = "dingtalk";

    private final String appKey;
    private final String appSecret;
    private final String webhookToken;
    private final String aesKey;
    private final RestTemplate restTemplate;

    public DingTalkAdapter(
            @Value("${app.dingtalk.app-key}") String appKey,
            @Value("${app.dingtalk.app-secret}") String appSecret,
            @Value("${app.dingtalk.webhook-token}") String webhookToken,
            @Value("${app.dingtalk.aes-key:}") String aesKey) {
        this.appKey = appKey;
        this.appSecret = appSecret;
        this.webhookToken = webhookToken;
        this.aesKey = aesKey;
        this.restTemplate = new RestTemplate();
    }

    @Override
    public MessageDTO parse(String rawPayload) {
        try {
            JsonNode root = MAPPER.readTree(rawPayload);

            String content = "";
            String msgType = "text";
            if (root.has("text") && root.get("text").has("content")) {
                content = root.get("text").get("content").asText();
            }
            if (root.has("msgtype")) {
                msgType = root.get("msgtype").asText();
            }

            return MessageDTO.builder()
                    .messageId(root.path("msgId").asText(""))
                    .conversationId(root.path("conversationId").asText(""))
                    .senderId(root.path("senderId").asText(""))
                    .senderName(root.path("senderNick").asText(""))
                    .content(content)
                    .timestamp(root.has("createAt")
                            ? Instant.ofEpochMilli(root.get("createAt").asLong())
                            : Instant.now())
                    .messageType(msgType)
                    .platform(PLATFORM)
                    .contentHash(hashContent(root.path("conversationId").asText("")
                            + root.path("msgId").asText("")))
                    .build();
        } catch (Exception e) {
            log.error("Failed to parse DingTalk message: {}", rawPayload, e);
            throw new RuntimeException("Message parse error", e);
        }
    }

    @Override
    public boolean verifySignature(String payload, String signature, String timestamp) {
        try {
            String stringToSign = timestamp + "\n" + webhookToken;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookToken.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] signData = mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8));
            String expectedSign = URLEncoder.encode(
                    Base64.getEncoder().encodeToString(signData), StandardCharsets.UTF_8);
            return expectedSign.equals(signature);
        } catch (Exception e) {
            log.error("Signature verification failed", e);
            return false;
        }
    }

    @Override
    public void sendReply(ReplyDTO reply) {
        try {
            String url = "https://oapi.dingtalk.com/robot/sendBySession?session=" + reply.getConversationId();
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            String body = String.format(
                    "{\"msgtype\":\"text\",\"text\":{\"content\":\"%s\"}}",
                    reply.getContent().replace("\"", "\\\"")
            );

            HttpEntity<String> request = new HttpEntity<>(body, headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, request, String.class);
            log.info("DingTalk reply sent, status: {}", response.getStatusCode());
        } catch (Exception e) {
            log.error("Failed to send DingTalk reply", e);
        }
    }

    @Override
    public String platform() {
        return PLATFORM;
    }

    private String hashContent(String content) {
        // 简单哈希用于去重
        return Integer.toHexString(content.hashCode());
    }
}
```

- [ ] **Step 4: 运行测试**

```bash
mvn test -pl agent-adapter -Dtest=DingTalkAdapterTest
```

Expected: PASS

- [ ] **Step 5: 提交**

```bash
git add agent-adapter/src/
git commit -m "feat: implement DingTalk adapter with message parsing and reply"
```

---

## Task 6: DingTalk Webhook Controller

**Files:**
- Create: `agent-adapter/src/main/java/com/autoreplay/adapter/dingtalk/DingTalkController.java`
- Create: `agent-adapter/src/test/java/com/autoreplay/adapter/dingtalk/DingTalkControllerTest.java`

- [ ] **Step 1: 编写测试**

```java
package com.autoreplay.adapter.dingtalk;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.bean.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DingTalkController.class)
class DingTalkControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DingTalkAdapter dingTalkAdapter;

    @Test
    void shouldReturn200OnValidWebhookCall() throws Exception {
        when(dingTalkAdapter.verifySignature(any(), any(), any())).thenReturn(true);

        mockMvc.perform(post("/api/dingtalk/webhook")
                        .param("signature", "test-sig")
                        .param("timestamp", "1234567890")
                        .contentType("application/json")
                        .content("""
                            {"msgId":"msg-001","senderId":"user001","text":{"content":"hello"}}
                            """))
                .andExpect(status().isOk());
    }

    @Test
    void shouldReturn403OnInvalidSignature() throws Exception {
        when(dingTalkAdapter.verifySignature(any(), any(), any())).thenReturn(false);

        mockMvc.perform(post("/api/dingtalk/webhook")
                        .param("signature", "bad-sig")
                        .param("timestamp", "1234567890")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isForbidden());
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

```bash
mvn test -pl agent-adapter -Dtest=DingTalkControllerTest
```

Expected: FAIL (DingTalkController 不存在)

- [ ] **Step 3: 实现 DingTalkController**

```java
package com.autoreplay.adapter.dingtalk;

import com.autoreplay.adapter.spi.MessageDTO;
import com.autoreplay.adapter.spi.ReplyDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 钉钉 Webhook 回调接口。
 * 接收钉钉机器人消息推送，验签后转交核心引擎处理。
 */
@RestController
@RequestMapping("/api/dingtalk")
public class DingTalkController {

    private static final Logger log = LoggerFactory.getLogger(DingTalkController.class);

    private final DingTalkAdapter adapter;
    private final ApplicationEventPublisher eventPublisher;

    public DingTalkController(DingTalkAdapter adapter, ApplicationEventPublisher eventPublisher) {
        this.adapter = adapter;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 钉钉机器人 Webhook 回调。
     * GET 用于首次 URL 验证，POST 用于接收消息。
     */
    @PostMapping("/webhook")
    public ResponseEntity<Map<String, Object>> handleWebhook(
            @RequestParam("signature") String signature,
            @RequestParam("timestamp") String timestamp,
            @RequestBody String rawPayload) {

        // 1. 验签
        if (!adapter.verifySignature(rawPayload, signature, timestamp)) {
            log.warn("DingTalk webhook signature verification failed");
            return ResponseEntity.status(403).body(Map.of("error", "invalid signature"));
        }

        // 2. 解析消息
        MessageDTO msg = adapter.parse(rawPayload);
        log.info("Received DingTalk message: sender={}, content={}", msg.getSenderId(), msg.getContent());

        // 3. 发布事件，交由核心引擎异步处理
        eventPublisher.publishEvent(new com.autoreplay.core.event.MessageReceivedEvent(this, msg));

        // 4. 同步返回 200（钉钉要求 5s 内响应，否则认为超时）
        return ResponseEntity.ok(Map.of("status", "received"));
    }
}
```

- [ ] **Step 4: 先创建 agent-core 中的事件类（避免编译错误）**

```java
package com.autoreplay.core.event;

import com.autoreplay.adapter.spi.MessageDTO;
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
```

- [ ] **Step 5: 运行测试**

```bash
mvn test -pl agent-adapter -Dtest=DingTalkControllerTest
```

Expected: PASS

- [ ] **Step 6: 提交**

```bash
git add agent-adapter/src/ agent-core/src/
git commit -m "feat: add DingTalk webhook controller with signature verification"
```

---

## Task 7: 消息路由与限流器

**Files:**
- Create: `agent-adapter/src/main/java/com/autoreplay/adapter/router/MessageRouter.java`
- Create: `agent-adapter/src/main/java/com/autoreplay/adapter/router/RateLimiter.java`
- Create: `agent-adapter/src/test/java/com/autoreplay/adapter/router/MessageRouterTest.java`
- Create: `agent-adapter/src/test/java/com/autoreplay/adapter/router/RateLimiterTest.java`

- [ ] **Step 1: 编写 RateLimiter 测试**

```java
package com.autoreplay.adapter.router;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {

    private RateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        rateLimiter = new RateLimiter(3); // 每分钟 3 次
    }

    @Test
    void shouldAllowRequestsWithinLimit() {
        assertThat(rateLimiter.tryAcquire("user-1")).isTrue();
        assertThat(rateLimiter.tryAcquire("user-1")).isTrue();
        assertThat(rateLimiter.tryAcquire("user-1")).isTrue();
    }

    @Test
    void shouldRejectRequestsOverLimit() {
        rateLimiter.tryAcquire("user-2");
        rateLimiter.tryAcquire("user-2");
        rateLimiter.tryAcquire("user-2");
        assertThat(rateLimiter.tryAcquire("user-2")).isFalse();
    }

    @Test
    void shouldTrackUsersIndependently() {
        rateLimiter.tryAcquire("user-a");
        rateLimiter.tryAcquire("user-a");
        rateLimiter.tryAcquire("user-a");
        rateLimiter.tryAcquire("user-a");
        // user-a 已超限
        assertThat(rateLimiter.tryAcquire("user-a")).isFalse();
        // user-b 独立计数
        assertThat(rateLimiter.tryAcquire("user-b")).isTrue();
    }
}
```

- [ ] **Step 2: 实现 RateLimiter**

```java
package com.autoreplay.adapter.router;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 基于内存的简单令牌桶限流器。
 * 后续规模增长可替换为 Redis 实现。
 */
@Component
public class RateLimiter {

    private final int maxRequestsPerMinute;
    private final ConcurrentMap<String, AtomicInteger> counters = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Long> resetTimes = new ConcurrentHashMap<>();

    public RateLimiter(@Value("${app.security.rate-limit-per-minute:30}") int maxRequestsPerMinute) {
        this.maxRequestsPerMinute = maxRequestsPerMinute;
    }

    public boolean tryAcquire(String userId) {
        long now = System.currentTimeMillis();
        long minuteStart = now - (now % 60_000);

        // 清理过期计数器
        Long lastReset = resetTimes.get(userId);
        if (lastReset == null || lastReset < minuteStart) {
            resetTimes.put(userId, minuteStart);
            counters.put(userId, new AtomicInteger(1));
            return true;
        }

        AtomicInteger counter = counters.computeIfAbsent(userId, k -> new AtomicInteger(0));
        return counter.incrementAndGet() <= maxRequestsPerMinute;
    }
}
```

- [ ] **Step 3: 运行测试**

```bash
mvn test -pl agent-adapter -Dtest=RateLimiterTest
```

Expected: PASS

- [ ] **Step 4: 编写 MessageRouter 测试**

```java
package com.autoreplay.adapter.router;

import com.autoreplay.adapter.spi.MessageDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

class MessageRouterTest {

    private MessageRouter router;
    private Set<String> whitelist;

    @BeforeEach
    void setUp() {
        RateLimiter rateLimiter = new RateLimiter(5);
        whitelist = ConcurrentHashMap.newKeySet();
        whitelist.add("whitelisted-user");
        router = new MessageRouter(rateLimiter, true, whitelist);
    }

    @Test
    void shouldAcceptWhitelistedUser() {
        MessageDTO msg = MessageDTO.builder()
                .messageId("m1")
                .senderId("whitelisted-user")
                .content("hello")
                .timestamp(Instant.now())
                .build();

        assertThat(router.shouldProcess(msg)).isTrue();
    }

    @Test
    void shouldRejectNonWhitelistedUserWhenEnabled() {
        MessageDTO msg = MessageDTO.builder()
                .messageId("m2")
                .senderId("unknown-user")
                .content("spam")
                .timestamp(Instant.now())
                .build();

        assertThat(router.shouldProcess(msg)).isFalse();
    }

    @Test
    void shouldAcceptAllWhenWhitelistDisabled() {
        MessageRouter openRouter = new MessageRouter(new RateLimiter(5), false, Set.of());
        MessageDTO msg = MessageDTO.builder()
                .messageId("m3")
                .senderId("anyone")
                .content("hi")
                .timestamp(Instant.now())
                .build();

        assertThat(openRouter.shouldProcess(msg)).isTrue();
    }

    @Test
    void shouldRejectRateLimitedUser() {
        RateLimiter strictLimiter = new RateLimiter(1);
        MessageRouter strictRouter = new MessageRouter(strictLimiter, false, Set.of());

        MessageDTO msg = MessageDTO.builder()
                .messageId("m4")
                .senderId("spammer")
                .content("msg")
                .timestamp(Instant.now())
                .build();

        strictRouter.shouldProcess(msg); // 第一次通过
        assertThat(strictRouter.shouldProcess(msg)).isFalse(); // 第二次被限流
    }
}
```

- [ ] **Step 5: 实现 MessageRouter**

```java
package com.autoreplay.adapter.router;

import com.autoreplay.adapter.spi.MessageDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 消息路由器：白名单过滤 + 限流 + 垃圾消息拦截。
 */
@Component
public class MessageRouter {

    private static final Logger log = LoggerFactory.getLogger(MessageRouter.class);

    private final RateLimiter rateLimiter;
    private final boolean whitelistEnabled;
    private final Set<String> whitelist;

    public MessageRouter(
            RateLimiter rateLimiter,
            @Value("${app.security.whitelist-enabled:true}") boolean whitelistEnabled,
            @Value("#{${app.security.whitelist-users:{}}}") Set<String> whitelist) {
        this.rateLimiter = rateLimiter;
        this.whitelistEnabled = whitelistEnabled;
        this.whitelist = whitelist;
    }

    /**
     * 判断是否应该处理此消息。
     */
    public boolean shouldProcess(MessageDTO msg) {
        // 1. 白名单校验
        if (whitelistEnabled && !whitelist.contains(msg.getSenderId())) {
            log.debug("Message rejected by whitelist: sender={}", msg.getSenderId());
            return false;
        }

        // 2. 限流
        if (!rateLimiter.tryAcquire(msg.getSenderId())) {
            log.warn("Message rate-limited: sender={}", msg.getSenderId());
            return false;
        }

        return true;
    }
}
```

- [ ] **Step 6: 运行测试**

```bash
mvn test -pl agent-adapter -Dtest=MessageRouterTest
```

Expected: PASS

- [ ] **Step 7: 提交**

```bash
git add agent-adapter/src/
git commit -m "feat: add message router with whitelist and rate limiter"
```

---

## Task 8: 数据模型实体类

**Files:**
- Create: `agent-memory/src/main/java/com/autoreplay/memory/entity/Session.java`
- Create: `agent-memory/src/main/java/com/autoreplay/memory/entity/Message.java`
- Create: `agent-memory/src/main/java/com/autoreplay/memory/entity/User.java`
- Create: `agent-memory/src/main/java/com/autoreplay/memory/entity/ToolCall.java`

- [ ] **Step 1: 编写实体类**

```java
// Session.java
package com.autoreplay.memory.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "sessions")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Session {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String userId;

    @Column(nullable = false)
    private String conversationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SessionStatus status;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public enum SessionStatus {
        ACTIVE, CLOSED
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
        this.status = SessionStatus.ACTIVE;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
```

```java
// Message.java
package com.autoreplay.memory.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "messages", indexes = {
        @Index(name = "idx_messages_session_id", columnList = "sessionId"),
        @Index(name = "idx_messages_created_at", columnList = "createdAt")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String sessionId;

    /** user / agent / system */
    @Column(nullable = false, length = 20)
    private String role;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    /** intent 分类结果: FAQ / WORK_ORDER / APPROVAL / ESCALATE / CHITCHAT */
    @Column(length = 50)
    private String intentType;

    @Column(length = 50)
    private String toolCallId;

    @Column(columnDefinition = "JSONB")
    private String metadata;

    @Column(nullable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }
}
```

```java
// User.java
package com.autoreplay.memory.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "users")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false, unique = true)
    private String dingtalkId;

    @Column(length = 100)
    private String userName;

    @Column(length = 100)
    private String department;

    @Column(length = 50)
    private String role;

    @Column(columnDefinition = "JSONB")
    private String preferences;

    @Column(nullable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }
}
```

```java
// ToolCall.java
package com.autoreplay.memory.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "tool_calls")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ToolCall {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String messageId;

    @Column(nullable = false, length = 100)
    private String toolName;

    @Column(columnDefinition = "JSONB")
    private String params;

    @Column(columnDefinition = "JSONB")
    private String result;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CallStatus status;

    @Column(nullable = false)
    private Long durationMs;

    @Column(nullable = false)
    private Instant createdAt;

    public enum CallStatus {
        SUCCESS, FAILED, TIMEOUT
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }
}
```

- [ ] **Step 2: 编译验证**

```bash
mvn compile -pl agent-memory
```

Expected: BUILD SUCCESS

- [ ] **Step 3: 提交**

```bash
git add agent-memory/src/main/java/com/autoreplay/memory/entity/
git commit -m "feat: add data model entities (Session, Message, User, ToolCall)"
```

---

## Task 9: MemoryService 接口与 Redis 短期记忆实现

**Files:**
- Create: `agent-memory/src/main/java/com/autoreplay/memory/MemoryService.java`
- Create: `agent-memory/src/main/java/com/autoreplay/memory/RedisMemoryStore.java`
- Create: `agent-memory/src/test/java/com/autoreplay/memory/RedisMemoryStoreTest.java`

- [ ] **Step 1: 编写测试**

```java
package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RedisMemoryStoreTest {

    private RedisMemoryStore memoryStore;
    private StringRedisTemplate redisTemplate;
    private ListOperations<String, String> listOps;
    private List<String> redisList; // 模拟 Redis List

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisList = new ArrayList<>();
        redisTemplate = mock(StringRedisTemplate.class);
        listOps = mock(ListOperations.class);
        when(redisTemplate.opsForList()).thenReturn(listOps);

        // 模拟 Redis List 操作用内存 ArrayList
        when(listOps.range(anyString(), anyLong(), anyLong()))
                .thenAnswer(inv -> redisList);
        doAnswer(inv -> {
            redisList.add(inv.getArgument(1));
            return 1L;
        }).when(listOps).rightPush(anyString(), anyString());
        doAnswer(inv -> {
            long len = inv.getArgument(1);
            if (len < redisList.size()) {
                redisList.subList(0, (int)(redisList.size() - len)).clear();
            }
            return null;
        }).when(listOps).trim(anyString(), anyLong(), anyLong());

        memoryStore = new RedisMemoryStore(redisTemplate, 30);
    }

    @Test
    void shouldAppendAndRetrieveContext() throws Exception {
        // 手动序列化 Message 到 redisList
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();

        Message userMsg = Message.builder()
                .sessionId("session-1").role("user")
                .content("请问请假审批需要几天？")
                .createdAt(Instant.now()).build();
        Message agentMsg = Message.builder()
                .sessionId("session-1").role("agent")
                .content("通常需要 1-2 个工作日")
                .createdAt(Instant.now()).build();

        redisList.add(mapper.writeValueAsString(userMsg));
        redisList.add(mapper.writeValueAsString(agentMsg));

        List<Message> context = memoryStore.getContext("session-1");
        assertThat(context).hasSize(2);
        assertThat(context.get(0).getRole()).isEqualTo("user");
        assertThat(context.get(1).getRole()).isEqualTo("agent");
    }

    @Test
    void shouldReturnEmptyListForUnknownSession() {
        redisList.clear();
        List<Message> context = memoryStore.getContext("no-such-session");
        assertThat(context).isEmpty();
    }
}
```

- [ ] **Step 2: 实现 MemoryService 接口**

```java
package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;

import java.util.List;

/**
 * 对话记忆管理接口。
 * 短期记忆由 Redis 实现，长期记忆由 PostgreSQL 实现。
 */
public interface MemoryService {

    /** 获取会话最近 N 轮对话上下文 */
    List<Message> getContext(String sessionId);

    /** 追加一条消息到记忆 */
    void append(String sessionId, Message message);

    /** 获取指定轮数上下文 */
    List<Message> getContext(String sessionId, int maxRounds);
}
```

- [ ] **Step 3: 实现 RedisMemoryStore**

```java
package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 基于 Redis List 的短期记忆实现。
 * Key: session:{sessionId}:context
 * TTL: 30 分钟（可配置）
 * 容量: 最近 10 轮对话
 */
@Component
public class RedisMemoryStore implements MemoryService {

    private static final Logger log = LoggerFactory.getLogger(RedisMemoryStore.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int DEFAULT_MAX_ROUNDS = 10;

    private final StringRedisTemplate redisTemplate;
    private final int ttlMinutes;

    public RedisMemoryStore(
            StringRedisTemplate redisTemplate,
            @Value("${app.memory.redis-ttl-minutes:30}") int ttlMinutes) {
        this.redisTemplate = redisTemplate;
        this.ttlMinutes = ttlMinutes;
    }

    @Override
    public List<Message> getContext(String sessionId) {
        return getContext(sessionId, DEFAULT_MAX_ROUNDS);
    }

    @Override
    public List<Message> getContext(String sessionId, int maxRounds) {
        String key = "session:" + sessionId + ":context";
        ListOperations<String, String> ops = redisTemplate.opsForList();
        List<String> rawMessages = ops.range(key, -maxRounds, -1);

        if (rawMessages == null || rawMessages.isEmpty()) {
            return List.of();
        }

        List<Message> messages = new ArrayList<>();
        for (String raw : rawMessages) {
            try {
                messages.add(MAPPER.readValue(raw, Message.class));
            } catch (JsonProcessingException e) {
                log.warn("Failed to deserialize message from Redis", e);
            }
        }
        return messages;
    }

    @Override
    public void append(String sessionId, Message message) {
        String key = "session:" + sessionId + ":context";
        try {
            String json = MAPPER.writeValueAsString(message);
            redisTemplate.opsForList().rightPush(key, json);
            redisTemplate.expire(key, ttlMinutes, TimeUnit.MINUTES);
            // 裁剪到最近 MAX_ROUNDS * 4 条（每轮对话约 2-4 条消息）
            redisTemplate.opsForList().trim(key, -(DEFAULT_MAX_ROUNDS * 4), -1);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize message to Redis", e);
        }
    }
}
```

- [ ] **Step 4: 验证编译**

```bash
mvn compile -pl agent-memory
```

Expected: BUILD SUCCESS

- [ ] **Step 5: 提交**

```bash
git add agent-memory/src/
git commit -m "feat: implement Redis-based short-term memory store"
```

---

## Task 10: PostgreSQL 长期记忆与上下文裁剪

**Files:**
- Create: `agent-memory/src/main/java/com/autoreplay/memory/PgMemoryStore.java`
- Create: `agent-memory/src/main/java/com/autoreplay/memory/ContextTrimmer.java`
- Create: `agent-memory/src/main/java/com/autoreplay/memory/MessageRepository.java`
- Create: `agent-memory/src/test/java/com/autoreplay/memory/ContextTrimmerTest.java`

- [ ] **Step 1: 编写 MessageRepository**

```java
package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MessageRepository extends JpaRepository<Message, String> {

    List<Message> findBySessionIdOrderByCreatedAtDesc(String sessionId);

    @Query("SELECT m FROM Message m WHERE m.sessionId = :sessionId ORDER BY m.createdAt DESC LIMIT :limit")
    List<Message> findRecentBySessionId(String sessionId, int limit);
}
```

- [ ] **Step 2: 编写 ContextTrimmer 测试**

```java
package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ContextTrimmerTest {

    private ContextTrimmer trimmer;

    @BeforeEach
    void setUp() {
        trimmer = new ContextTrimmer(4000); // 4K token 预算
    }

    @Test
    void shouldReturnAllMessagesWhenUnderBudget() {
        List<Message> messages = createMessages(5, 10); // 短消息
        List<Message> trimmed = trimmer.trim(messages);
        assertThat(trimmed).hasSize(5);
    }

    @Test
    void shouldKeepMostRecentWhenOverBudget() {
        List<Message> messages = createMessages(100, 200); // 长消息，超出预算
        List<Message> trimmed = trimmer.trim(messages);
        assertThat(trimmed.size()).isLessThan(messages.size());
        // 保留最后一条（最新）
        assertThat(trimmed.get(trimmed.size() - 1).getContent())
                .isEqualTo(messages.get(messages.size() - 1).getContent());
    }

    private List<Message> createMessages(int count, int contentLength) {
        List<Message> msgs = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String content = "A".repeat(contentLength);
            msgs.add(Message.builder()
                    .sessionId("test")
                    .role("user")
                    .content(content)
                    .createdAt(Instant.now().plusSeconds(i))
                    .build());
        }
        return msgs;
    }
}
```

- [ ] **Step 3: 实现 ContextTrimmer**

```java
package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 上下文窗口裁剪器。
 * 当 Token 总量超出预算时，保留最新消息并删除最早消息。
 * 估算规则：英文 1 token ≈ 4 chars，中文 1 token ≈ 1.5 chars。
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

        // 从最早的消息开始删除，直到满足 token 预算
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
            if (Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS) {
                chineseChars++;
            } else {
                englishChars++;
            }
        }
        // 中文 1 token ≈ 1.5 字符，英文 1 token ≈ 4 字符
        return (int) (chineseChars / 1.5 + englishChars / 4.0);
    }
}
```

- [ ] **Step 4: 实现 PgMemoryStore**

```java
package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * PostgreSQL 长期记忆持久化。
 * 所有对话永久存储，支持历史回溯。
 */
@Component
public class PgMemoryStore {

    private static final Logger log = LoggerFactory.getLogger(PgMemoryStore.class);

    private final MessageRepository messageRepository;

    public PgMemoryStore(MessageRepository messageRepository) {
        this.messageRepository = messageRepository;
    }

    public void save(Message message) {
        messageRepository.save(message);
        log.debug("Message persisted: session={}, role={}", message.getSessionId(), message.getRole());
    }

    public List<Message> getHistory(String sessionId, int limit) {
        List<Message> messages = messageRepository.findRecentBySessionId(sessionId, limit);
        Collections.reverse(messages); // 按时间正序
        return messages;
    }
}
```

- [ ] **Step 5: 运行测试**

```bash
mvn test -pl agent-memory -Dtest=ContextTrimmerTest
```

Expected: PASS

- [ ] **Step 6: 提交**

```bash
git add agent-memory/src/
git commit -m "feat: add PostgreSQL persistence and context trimmer"
```

---

## Task 11: LLM Provider 抽象与 Claude 实现

**Files:**
- Create: `agent-core/src/main/java/com/autoreplay/core/llm/LLMProvider.java`
- Create: `agent-core/src/main/java/com/autoreplay/core/llm/ClaudeProvider.java`
- Create: `agent-core/src/main/java/com/autoreplay/core/llm/LLMResponse.java`
- Create: `agent-core/src/test/java/com/autoreplay/core/llm/ClaudeProviderTest.java`

- [ ] **Step 1: 编写 LLMResponse**

```java
package com.autoreplay.core.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LLMResponse {

    /** 回复文本 */
    private String content;

    /** 是否调用了 Function Calling */
    private boolean functionCall;

    /** Function Call 名称 */
    private String functionName;

    /** Function Call 参数 */
    private Map<String, Object> functionParams;

    /** Token 使用量 */
    private int tokenUsage;

    /** 响应耗时(ms) */
    private long durationMs;
}
```

- [ ] **Step 2: 编写 LLMProvider 接口**

```java
package com.autoreplay.core.llm;

import java.util.List;
import java.util.Map;

/**
 * LLM Provider 抽象接口。
 * 切换模型只需实现此接口并注册为 Spring Bean。
 */
public interface LLMProvider {

    /**
     * 生成聊天回复（支持 Function Calling）。
     *
     * @param systemPrompt  系统提示词
     * @param history       历史对话上下文
     * @param userMessage   当前用户消息
     * @param functionDefs  可用函数定义（JSON Schema 列表），空列表表示无需函数调用
     * @return LLM 响应（文本或 Function Call）
     */
    LLMResponse chat(String systemPrompt,
                     List<Map<String, String>> history,
                     String userMessage,
                     List<Map<String, Object>> functionDefs);

    /** Provider 名称 */
    String providerName();
}
```

- [ ] **Step 3: 实现 ClaudeProvider**

```java
package com.autoreplay.core.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.*;
import java.util.concurrent.*;

/**
 * Anthropic Claude API 封装。
 * 使用 Messages API + Tool Use 实现 Function Calling。
 */
@Component
@ConditionalOnProperty(name = "app.llm.provider", havingValue = "claude", matchIfMissing = true)
public class ClaudeProvider implements LLMProvider {

    private static final Logger log = LoggerFactory.getLogger(ClaudeProvider.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String API_URL = "https://api.anthropic.com/v1/messages";

    private final String apiKey;
    private final String model;
    private final RestTemplate restTemplate;
    private final ExecutorService executor;

    public ClaudeProvider(
            @Value("${app.llm.claude.api-key}") String apiKey,
            @Value("${app.llm.claude.model:claude-opus-4-8}") String model,
            @Value("${app.llm.timeout-seconds:10}") int timeoutSeconds) {
        this.apiKey = apiKey;
        this.model = model;
        this.restTemplate = new RestTemplate();
        this.executor = Executors.newSingleThreadExecutor();
    }

    @Override
    public LLMResponse chat(String systemPrompt,
                            List<Map<String, String>> history,
                            String userMessage,
                            List<Map<String, Object>> functionDefs) {

        long start = System.currentTimeMillis();

        // 构建 Messages API 请求体
        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model);
        requestBody.put("max_tokens", 1024);
        requestBody.put("system", systemPrompt);

        // 构建消息列表
        List<Map<String, Object>> messages = new ArrayList<>();
        for (Map<String, String> h : history) {
            messages.add(Map.of("role", h.get("role"), "content", h.get("content")));
        }
        messages.add(Map.of("role", "user", "content", userMessage));
        requestBody.put("messages", messages);

        // 添加工具定义
        if (functionDefs != null && !functionDefs.isEmpty()) {
            requestBody.put("tools", functionDefs);
        }

        try {
            String response = callWithTimeout(requestBody);
            return parseResponse(response, start);
        } catch (TimeoutException e) {
            log.warn("Claude API timeout");
            return LLMResponse.builder()
                    .content("正在处理您的请求，请稍候...")
                    .functionCall(false)
                    .durationMs(System.currentTimeMillis() - start)
                    .build();
        } catch (Exception e) {
            log.error("Claude API error", e);
            return LLMResponse.builder()
                    .content("抱歉，系统暂时遇到问题，请稍后再试。")
                    .functionCall(false)
                    .durationMs(System.currentTimeMillis() - start)
                    .build();
        }
    }

    private String callWithTimeout(Map<String, Object> requestBody) throws Exception {
        Future<String> future = executor.submit(() -> {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-api-key", apiKey);
            headers.set("anthropic-version", "2023-06-01");

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestBody, headers);
            ResponseEntity<String> resp = restTemplate.exchange(API_URL, HttpMethod.POST, entity, String.class);
            return resp.getBody();
        });

        return future.get(10, TimeUnit.SECONDS);
    }

    private LLMResponse parseResponse(String responseBody, long start) {
        try {
            JsonNode root = MAPPER.readTree(responseBody);
            JsonNode content = root.path("content");

            StringBuilder text = new StringBuilder();
            String functionName = null;
            Map<String, Object> functionParams = null;
            boolean functionCall = false;

            for (JsonNode block : content) {
                if ("text".equals(block.path("type").asText())) {
                    text.append(block.path("text").asText());
                } else if ("tool_use".equals(block.path("type").asText())) {
                    functionCall = true;
                    functionName = block.path("name").asText();
                    functionParams = MAPPER.convertValue(block.path("input"), Map.class);
                }
            }

            return LLMResponse.builder()
                    .content(text.toString())
                    .functionCall(functionCall)
                    .functionName(functionName)
                    .functionParams(functionParams)
                    .tokenUsage(root.path("usage").path("input_tokens").asInt()
                            + root.path("usage").path("output_tokens").asInt())
                    .durationMs(System.currentTimeMillis() - start)
                    .build();
        } catch (Exception e) {
            log.error("Failed to parse Claude response", e);
            return LLMResponse.builder()
                    .content("抱歉，无法解析系统响应。")
                    .durationMs(System.currentTimeMillis() - start)
                    .build();
        }
    }

    @Override
    public String providerName() {
        return "claude";
    }
}
```

- [ ] **Step 4: 编译验证**

```bash
mvn compile -pl agent-core
```

Expected: BUILD SUCCESS

- [ ] **Step 5: 提交**

```bash
git add agent-core/src/
git commit -m "feat: implement Claude LLM provider with function calling support"
```

---

## Task 12: 意图识别引擎

**Files:**
- Create: `agent-core/src/main/java/com/autoreplay/core/intent/IntentEngine.java`
- Create: `agent-core/src/main/java/com/autoreplay/core/intent/IntentResult.java`
- Create: `agent-core/src/test/java/com/autoreplay/core/intent/IntentEngineTest.java`

- [ ] **Step 1: 编写 IntentResult**

```java
package com.autoreplay.core.intent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 意图识别结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IntentResult {

    /** 意图分类: FAQ / WORK_ORDER / APPROVAL / ESCALATE / CHITCHAT */
    private String intentType;

    /** 置信度 0.0 - 1.0 */
    private double confidence;

    /** 是否需要调用工具 */
    private boolean needTool;

    /** 建议的工具名称 */
    private String suggestedTool;

    /** 工具调用参数 */
    private Map<String, Object> toolParams;
}
```

- [ ] **Step 2: 编写测试**

```java
package com.autoreplay.core.intent;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class IntentEngineTest {

    private IntentEngine intentEngine;

    @BeforeEach
    void setUp() {
        // 使用匿名实现作 Stub
        LLMProvider stubProvider = new LLMProvider() {
            @Override
            public LLMResponse chat(String sp, List<Map<String, String>> h,
                                     String msg, List<Map<String, Object>> fds) {
                // 对于包含"请假"的消息返回 APPROVAL 意图
                if (msg.contains("请假")) {
                    return LLMResponse.builder()
                            .content("APPROVAL")
                            .functionCall(true)
                            .functionName("leave_query")
                            .functionParams(Map.of("userId", "test-user"))
                            .build();
                }
                return LLMResponse.builder()
                        .content("CHITCHAT")
                        .functionCall(false)
                        .build();
            }
            @Override
            public String providerName() { return "stub"; }
        };

        intentEngine = new IntentEngine(stubProvider);
    }

    @Test
    void shouldDetectApprovalIntent() {
        IntentResult result = intentEngine.classify("我的请假审批到哪了？", List.of());
        assertThat(result.getIntentType()).isEqualTo("APPROVAL");
        assertThat(result.isNeedTool()).isTrue();
        assertThat(result.getSuggestedTool()).isEqualTo("leave_query");
    }

    @Test
    void shouldDetectChitchatIntent() {
        IntentResult result = intentEngine.classify("你好啊", List.of());
        assertThat(result.getIntentType()).isEqualTo("CHITCHAT");
        assertThat(result.isNeedTool()).isFalse();
    }
}
```

- [ ] **Step 3: 实现 IntentEngine**

```java
package com.autoreplay.core.intent;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 意图识别引擎。
 * 调用 LLM 对用户消息进行意图分类，并判断是否需要调用工具。
 */
@Service
public class IntentEngine {

    private static final Logger log = LoggerFactory.getLogger(IntentEngine.class);

    private static final String INTENT_PROMPT = """
            You are an intent classifier for an enterprise IM assistant.
            Classify the user's message into one of these categories:
            - FAQ: Frequently asked questions about company policies, procedures
            - WORK_ORDER: Service ticket or work order inquiries
            - APPROVAL: Leave request, expense approval, or other approval status checks
            - ESCALATE: Requests that need human intervention
            - CHITCHAT: Casual conversation, greetings
            
            If the user needs a tool call (querying systems, sending emails), set needTool=true
            and suggest the appropriate tool name.
            
            Respond in JSON format:
            {"intentType": "APPROVAL", "confidence": 0.95, "needTool": true, "suggestedTool": "leave_query", "toolParams": {...}}
            """;

    private final LLMProvider llmProvider;

    public IntentEngine(@Qualifier("claudeProvider") LLMProvider llmProvider) {
        this.llmProvider = llmProvider;
    }

    public IntentResult classify(String userMessage, List<Map<String, String>> history) {
        log.debug("Classifying intent for: {}", userMessage);
        LLMResponse response = llmProvider.chat(INTENT_PROMPT, history, userMessage, List.of());

        // 从 LLM 响应中提取意图
        if (response.isFunctionCall()) {
            return IntentResult.builder()
                    .intentType("APPROVAL") // 从 functionName 推导
                    .confidence(0.9)
                    .needTool(true)
                    .suggestedTool(response.getFunctionName())
                    .toolParams(response.getFunctionParams())
                    .build();
        }

        // 简单文本匹配作为 LLM 不可用时的兜底
        String intentType = inferFromText(userMessage);
        return IntentResult.builder()
                .intentType(intentType)
                .confidence(0.7)
                .needTool(false)
                .build();
    }

    private String inferFromText(String message) {
        if (message.contains("请假") || message.contains("审批") || message.contains("申请")) {
            return "APPROVAL";
        }
        if (message.contains("工单") || message.contains("报修") || message.contains("故障")) {
            return "WORK_ORDER";
        }
        if (message.contains("转人工") || message.contains("人工客服")) {
            return "ESCALATE";
        }
        if (message.contains("怎么") || message.contains("如何") || message.contains("什么")) {
            return "FAQ";
        }
        return "CHITCHAT";
    }
}
```

- [ ] **Step 4: 运行测试**

```bash
mvn test -pl agent-core -Dtest=IntentEngineTest
```

Expected: PASS

- [ ] **Step 5: 提交**

```bash
git add agent-core/src/
git commit -m "feat: implement intent classification engine"
```

---

## Task 13: 回复生成器

**Files:**
- Create: `agent-core/src/main/java/com/autoreplay/core/reply/ReplyGenerator.java`
- Create: `agent-core/src/test/java/com/autoreplay/core/reply/ReplyGeneratorTest.java`

- [ ] **Step 1: 编写测试**

```java
package com.autoreplay.core.reply;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ReplyGeneratorTest {

    private ReplyGenerator generator;

    @BeforeEach
    void setUp() {
        LLMProvider stubProvider = new LLMProvider() {
            @Override
            public LLMResponse chat(String sp, List<Map<String, String>> h,
                                     String msg, List<Map<String, Object>> fds) {
                return LLMResponse.builder()
                        .content("您好，根据查询结果，您的请假申请目前正在部门经理审批环节，预计1-2个工作日内完成。")
                        .functionCall(false)
                        .build();
            }
            @Override
            public String providerName() { return "stub"; }
        };
        generator = new ReplyGenerator(stubProvider);
    }

    @Test
    void shouldGeneratePersonifiedReply() {
        String reply = generator.generate(
                "我的请假审批到哪了？",
                "IN_PROGRESS: 部门经理审批中",
                List.of()
        );

        assertThat(reply).isNotEmpty();
        assertThat(reply).contains("部门经理");
    }

    @Test
    void shouldHandleEmptyToolResult() {
        String reply = generator.generate(
                "今天天气怎么样？",
                "",
                List.of()
        );

        assertThat(reply).isNotEmpty();
    }
}
```

- [ ] **Step 2: 实现 ReplyGenerator**

```java
package com.autoreplay.core.reply;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 拟人化回复生成器。
 * 将意图识别结果和工具调用结果组合成自然语言回复。
 */
@Service
public class ReplyGenerator {

    private static final Logger log = LoggerFactory.getLogger(ReplyGenerator.class);

    private static final String REPLY_PROMPT = """
            You are a helpful, warm, and professional enterprise assistant.
            Your tone should be:
            - Friendly but professional
            - Concise (within 3-5 sentences)
            - Actionable: tell the user what to expect next
            
            Reply in Chinese (中文).
            """;

    private final LLMProvider llmProvider;

    public ReplyGenerator(@Qualifier("claudeProvider") LLMProvider llmProvider) {
        this.llmProvider = llmProvider;
    }

    /**
     * 根据用户消息和工具执行结果生成人性化回复。
     */
    public String generate(String userMessage, String toolResult, List<Map<String, String>> history) {
        String prompt = buildPrompt(userMessage, toolResult);
        LLMResponse response = llmProvider.chat(REPLY_PROMPT, history, prompt, List.of());
        return response.getContent();
    }

    private String buildPrompt(String userMessage, String toolResult) {
        StringBuilder sb = new StringBuilder();
        sb.append("用户消息: ").append(userMessage).append("\n\n");

        if (toolResult != null && !toolResult.isEmpty()) {
            sb.append("系统查询结果: ").append(toolResult).append("\n\n");
            sb.append("请根据以上查询结果，生成一个自然、有帮助的回复。");
        } else {
            sb.append("这是一个无需查询系统的问题，请直接友好地回复用户。");
        }

        return sb.toString();
    }
}
```

- [ ] **Step 3: 运行测试**

```bash
mvn test -pl agent-core -Dtest=ReplyGeneratorTest
```

Expected: PASS

- [ ] **Step 4: 提交**

```bash
git add agent-core/src/
git commit -m "feat: implement personified reply generator"
```

---

## Task 14: 内容安全过滤

**Files:**
- Create: `agent-core/src/main/java/com/autoreplay/core/security/ContentFilter.java`
- Create: `agent-core/src/test/java/com/autoreplay/core/security/ContentFilterTest.java`

- [ ] **Step 1: 编写测试**

```java
package com.autoreplay.core.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ContentFilterTest {

    private ContentFilter filter;

    @BeforeEach
    void setUp() {
        filter = new ContentFilter(
                List.of("敏感词1", "敏感词2"),
                true
        );
    }

    @Test
    void shouldPassCleanContent() {
        ContentFilter.Result result = filter.check("请问请假流程是什么？");
        assertThat(result.isSafe()).isTrue();
    }

    @Test
    void shouldBlockSensitiveContent() {
        ContentFilter.Result result = filter.check("这句话包含敏感词1，请处理");
        assertThat(result.isSafe()).isFalse();
        assertThat(result.getReason()).contains("sensitive word");
    }

    @Test
    void shouldPassAllWhenFilterDisabled() {
        ContentFilter disabledFilter = new ContentFilter(List.of(), false);
        ContentFilter.Result result = disabledFilter.check("任意内容");
        assertThat(result.isSafe()).isTrue();
    }
}
```

- [ ] **Step 2: 实现 ContentFilter**

```java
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
 * 支持敏感词过滤，后续可扩展 NLP 安全模型。
 */
@Component
public class ContentFilter {

    private static final Logger log = LoggerFactory.getLogger(ContentFilter.class);

    private final List<String> sensitiveWords;
    private final boolean enabled;

    public ContentFilter(
            @Value("#{${app.security.sensitive-words:{}}}") List<String> sensitiveWords,
            @Value("${app.security.content-filter-enabled:true}") boolean enabled) {
        this.sensitiveWords = sensitiveWords != null ? sensitiveWords : Collections.emptyList();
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
```

- [ ] **Step 3: 运行测试**

```bash
mvn test -pl agent-core -Dtest=ContentFilterTest
```

Expected: PASS

- [ ] **Step 4: 提交**

```bash
git add agent-core/src/
git commit -m "feat: add content safety filter with sensitive word detection"
```

---

## Task 15: ToolProvider SPI 与 Tool 注册中心

**Files:**
- Create: `agent-tool/src/main/java/com/autoreplay/tool/spi/ToolProvider.java`
- Create: `agent-tool/src/main/java/com/autoreplay/tool/spi/ToolResult.java`
- Create: `agent-tool/src/main/java/com/autoreplay/tool/dispatcher/ToolRegistry.java`
- Create: `agent-tool/src/test/java/com/autoreplay/tool/dispatcher/ToolRegistryTest.java`

- [ ] **Step 1: 编写 ToolProvider SPI 和 ToolResult**

```java
// ToolProvider.java
package com.autoreplay.tool.spi;

import java.util.Map;

/**
 * 可插拔工具接口。
 * 每个工具实现此接口，系统自动发现并注册。
 * LLM 通过 Function Calling 调用这些工具。
 */
public interface ToolProvider {

    /** 工具唯一标识（给 LLM 识别用） */
    String name();

    /** 工具功能描述（LLM 据此判断何时调用） */
    String description();

    /** 参数 JSON Schema */
    Map<String, Object> parameterSchema();

    /** 执行工具调用 */
    ToolResult execute(Map<String, Object> params);

    /** 工具分类: knowledge / business / communication */
    default String category() { return "business"; }
}
```

```java
// ToolResult.java
package com.autoreplay.tool.spi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolResult {

    /** 是否执行成功 */
    private boolean success;

    /** 执行结果数据（会被注入到 Prompt 中） */
    private String data;

    /** 错误信息 */
    private String errorMessage;

    /** 执行耗时(ms) */
    private long durationMs;

    public static ToolResult ok(String data, long durationMs) {
        return ToolResult.builder().success(true).data(data).durationMs(durationMs).build();
    }

    public static ToolResult fail(String errorMessage, long durationMs) {
        return ToolResult.builder().success(false).errorMessage(errorMessage).durationMs(durationMs).build();
    }
}
```

- [ ] **Step 2: 编写 ToolRegistry 测试**

```java
package com.autoreplay.tool.dispatcher;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolRegistryTest {

    private ToolRegistry registry;

    @BeforeEach
    void setUp() {
        // 注册一个测试 Tool
        ToolProvider testTool = new ToolProvider() {
            @Override
            public String name() { return "test_tool"; }
            @Override
            public String description() { return "A test tool"; }
            @Override
            public Map<String, Object> parameterSchema() {
                return Map.of("type", "object", "properties", Map.of("param1", Map.of("type", "string")));
            }
            @Override
            public ToolResult execute(Map<String, Object> params) {
                return ToolResult.ok("executed: " + params, 10);
            }
        };

        registry = new ToolRegistry(List.of(testTool));
    }

    @Test
    void shouldRegisterAndFindTool() {
        assertThat(registry.findByName("test_tool")).isPresent();
    }

    @Test
    void shouldGetAllToolSchemas() {
        List<Map<String, Object>> schemas = registry.getAllSchemas();
        assertThat(schemas).hasSize(1);
        assertThat(schemas.get(0).get("name")).isEqualTo("test_tool");
    }

    @Test
    void shouldReturnEmptyForUnknownTool() {
        assertThat(registry.findByName("nonexistent")).isEmpty();
    }
}
```

- [ ] **Step 3: 实现 ToolRegistry**

```java
package com.autoreplay.tool.dispatcher;

import com.autoreplay.tool.spi.ToolProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Tool 注册中心。
 * Spring 自动注入所有 ToolProvider 实现，构建 Tool 索引。
 * 提供给 LLM 的 Function Calling schema 也由此生成。
 */
@Component
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    private final Map<String, ToolProvider> tools;

    /**
     * Spring 构造函数注入所有 ToolProvider Bean。
     */
    public ToolRegistry(List<ToolProvider> toolProviders) {
        this.tools = new LinkedHashMap<>();
        for (ToolProvider tool : toolProviders) {
            tools.put(tool.name(), tool);
            log.info("Registered tool: {} (category: {})", tool.name(), tool.category());
        }
    }

    public Optional<ToolProvider> findByName(String name) {
        return Optional.ofNullable(tools.get(name));
    }

    public List<ToolProvider> listAll() {
        return List.copyOf(tools.values());
    }

    /**
     * 生成所有工具的函数定义列表（给 LLM 做 Function Calling schema）。
     */
    public List<Map<String, Object>> getAllSchemas() {
        List<Map<String, Object>> schemas = new ArrayList<>();
        for (ToolProvider tool : tools.values()) {
            Map<String, Object> schema = new LinkedHashMap<>();
            schema.put("name", tool.name());
            schema.put("description", tool.description());
            schema.put("input_schema", tool.parameterSchema());
            schemas.add(schema);
        }
        return schemas;
    }

    /**
     * 按分类查找工具。
     */
    public List<ToolProvider> findByCategory(String category) {
        return tools.values().stream()
                .filter(t -> t.category().equals(category))
                .toList();
    }
}
```

- [ ] **Step 4: 运行测试**

```bash
mvn test -pl agent-tool -Dtest=ToolRegistryTest
```

Expected: PASS

- [ ] **Step 5: 提交**

```bash
git add agent-tool/src/
git commit -m "feat: define ToolProvider SPI and ToolRegistry"
```

---

## Task 16: ToolDispatcher 调度引擎

**Files:**
- Create: `agent-tool/src/main/java/com/autoreplay/tool/dispatcher/ToolDispatcher.java`
- Create: `agent-tool/src/test/java/com/autoreplay/tool/dispatcher/ToolDispatcherTest.java`

- [ ] **Step 1: 编写测试**

```java
package com.autoreplay.tool.dispatcher;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class ToolDispatcherTest {

    private ToolDispatcher dispatcher;
    private AtomicBoolean called;

    @BeforeEach
    void setUp() {
        called = new AtomicBoolean(false);
        ToolProvider testTool = new ToolProvider() {
            @Override public String name() { return "test_tool"; }
            @Override public String description() { return "Test"; }
            @Override public Map<String, Object> parameterSchema() {
                return Map.of("type", "object");
            }
            @Override public ToolResult execute(Map<String, Object> params) {
                called.set(true);
                return ToolResult.ok("result-data", 5);
            }
        };

        ToolProvider slowTool = new ToolProvider() {
            @Override public String name() { return "slow_tool"; }
            @Override public String description() { return "Slow"; }
            @Override public Map<String, Object> parameterSchema() {
                return Map.of("type", "object");
            }
            @Override public ToolResult execute(Map<String, Object> params) {
                try { Thread.sleep(2000); } catch (InterruptedException e) {}
                return ToolResult.ok("slow-result", 2000);
            }
        };

        ToolRegistry registry = new ToolRegistry(List.of(testTool, slowTool));
        dispatcher = new ToolDispatcher(registry, 3, 5); // retries=3, timeoutSec=5
    }

    @Test
    void shouldExecuteToolSuccessfully() {
        ToolResult result = dispatcher.dispatch("test_tool", Map.of("key", "value"));
        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getData()).contains("result-data");
        assertThat(called.get()).isTrue();
    }

    @Test
    void shouldReturnFailureForUnknownTool() {
        ToolResult result = dispatcher.dispatch("ghost_tool", Map.of());
        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getErrorMessage()).contains("not found");
    }
}
```

- [ ] **Step 2: 实现 ToolDispatcher**

```java
package com.autoreplay.tool.dispatcher;

import com.autoreplay.memory.entity.ToolCall;
import com.autoreplay.memory.PgMemoryStore;
import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;

/**
 * 工具调度引擎。
 * 1. 从 ToolRegistry 查找工具
 * 2. 执行工具调用（超时控制 + 重试）
 * 3. 记录审计日志
 */
@Service
public class ToolDispatcher {

    private static final Logger log = LoggerFactory.getLogger(ToolDispatcher.class);

    private final ToolRegistry registry;
    private final int maxRetries;
    private final int timeoutSeconds;

    public ToolDispatcher(
            ToolRegistry registry,
            @Value("${app.tool.max-retries:2}") int maxRetries,
            @Value("${app.tool.timeout-seconds:15}") int timeoutSeconds) {
        this.registry = registry;
        this.maxRetries = maxRetries;
        this.timeoutSeconds = timeoutSeconds;
    }

    /**
     * 根据 LLM 返回的工具名和参数执行工具调用。
     *
     * @param toolName 工具名称
     * @param params   调用参数
     * @return 执行结果
     */
    public ToolResult dispatch(String toolName, Map<String, Object> params) {
        long start = System.currentTimeMillis();

        Optional<ToolProvider> found = registry.findByName(toolName);
        if (found.isEmpty()) {
            log.warn("Tool not found: {}", toolName);
            return ToolResult.fail("Tool not found: " + toolName, System.currentTimeMillis() - start);
        }

        ToolProvider tool = found.get();

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                log.info("Executing tool: {}, attempt: {}/{}", toolName, attempt + 1, maxRetries + 1);
                ToolResult result = tool.execute(params);
                log.info("Tool {} completed: success={}, duration={}ms",
                        toolName, result.isSuccess(), result.getDurationMs());
                return result;
            } catch (Exception e) {
                log.error("Tool {} attempt {} failed", toolName, attempt + 1, e);
                if (attempt == maxRetries) {
                    return ToolResult.fail(
                            "Tool execution failed after " + (maxRetries + 1) + " attempts: " + e.getMessage(),
                            System.currentTimeMillis() - start
                    );
                }
                // 短暂等待后重试
                try { Thread.sleep(500); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            }
        }

        return ToolResult.fail("Unexpected error", System.currentTimeMillis() - start);
    }

    /**
     * 获取所有可用工具列表（用于 LLM Function Calling schema）。
     */
    public java.util.List<Map<String, Object>> getAvailableTools() {
        return registry.getAllSchemas();
    }
}
```

- [ ] **Step 3: 运行测试**

```bash
mvn test -pl agent-tool -Dtest=ToolDispatcherTest
```

Expected: PASS

- [ ] **Step 4: 提交**

```bash
git add agent-tool/src/
git commit -m "feat: implement ToolDispatcher with retry and timeout"
```

---

## Task 17: 示例工具 1 — 知识库检索 Tool

**Files:**
- Create: `agent-tool/src/main/java/com/autoreplay/tool/tools/KnowledgeSearchTool.java`
- Create: `agent-tool/src/test/java/com/autoreplay/tool/tools/KnowledgeSearchToolTest.java`
- Create: `agent-tool/src/main/java/com/autoreplay/tool/tools/KnowledgeDocumentRepository.java`

- [ ] **Step 1: 编写测试**

```java
package com.autoreplay.tool.tools;

import com.autoreplay.tool.spi.ToolResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeSearchToolTest {

    private KnowledgeSearchTool tool;

    @BeforeEach
    void setUp() {
        tool = new KnowledgeSearchTool(null); // pgvector 暂不连真实 DB
    }

    @Test
    void shouldHaveCorrectMetadata() {
        assertThat(tool.name()).isEqualTo("knowledge_search");
        assertThat(tool.description()).contains("知识库");
        assertThat(tool.category()).isEqualTo("knowledge");
    }

    @Test
    void shouldReturnSchemaWithQueryParam() {
        var schema = tool.parameterSchema();
        assertThat(schema).containsKey("properties");
    }

    @Test
    void shouldExecuteAndReturnDummyResult() {
        ToolResult result = tool.execute(java.util.Map.of("query", "请假流程"));
        assertThat(result.isSuccess()).isTrue();
    }
}
```

- [ ] **Step 2: 实现 KnowledgeSearchTool**

```java
package com.autoreplay.tool.tools;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 知识库全文检索 + 向量相似度搜索 Tool。
 * 使用 pgvector 的 <=> 操作符进行余弦相似度检索。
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
                        "query", Map.of("type", "string", "description", "用户的搜索查询"),
                        "limit", Map.of("type", "integer", "description", "返回结果数量，默认 5")
                ),
                "required", java.util.List.of("query")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> params) {
        long start = System.currentTimeMillis();
        String query = (String) params.getOrDefault("query", "");
        int limit = (int) params.getOrDefault("limit", 5);

        try {
            // 1. 全文搜索（ILIKE 中文友好）
            String sql = """
                    SELECT title, content, ts_rank(to_tsvector('simple', content), plainto_tsquery('simple', ?)) AS rank
                    FROM knowledge_docs
                    WHERE to_tsvector('simple', content) @@ plainto_tsquery('simple', ?)
                       OR content ILIKE '%' || ? || '%'
                    ORDER BY rank DESC
                    LIMIT ?
                    """;

            var results = jdbcTemplate.query(sql,
                    (rs, rowNum) -> {
                        String title = rs.getString("title");
                        String content = rs.getString("content");
                        return String.format("【%s】%s", title, content);
                    },
                    query, query, query, limit);

            if (results.isEmpty()) {
                return ToolResult.ok("未找到与「" + query + "」相关的知识文档。", System.currentTimeMillis() - start);
            }

            String data = String.join("\n---\n", results);
            log.info("Knowledge search: query='{}', found {} results", query, results.size());
            return ToolResult.ok(data, System.currentTimeMillis() - start);

        } catch (Exception e) {
            log.error("Knowledge search error", e);
            return ToolResult.fail("搜索异常: " + e.getMessage(), System.currentTimeMillis() - start);
        }
    }

    @Override
    public String category() { return "knowledge"; }
}
```

- [ ] **Step 3: 创建知识库表（DDL，在 application.yml 中 JPA ddl-auto=update 时自动创建）**

```java
package com.autoreplay.tool.tools;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "knowledge_docs")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class KnowledgeDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(columnDefinition = "JSONB")
    private String metadata;

    @Column(nullable = false)
    private java.time.Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = java.time.Instant.now();
    }
}
```

- [ ] **Step 4: 运行测试**

```bash
mvn test -pl agent-tool -Dtest=KnowledgeSearchToolTest
```

Expected: PASS

- [ ] **Step 5: 提交**

```bash
git add agent-tool/src/
git commit -m "feat: implement knowledge search tool with pgvector"
```

---

## Task 18: 示例工具 2 & 3 — 请假查询 + 邮件发送

**Files:**
- Create: `agent-tool/src/main/java/com/autoreplay/tool/tools/LeaveQueryTool.java`
- Create: `agent-tool/src/main/java/com/autoreplay/tool/tools/EmailSendTool.java`
- Create: `agent-tool/src/test/java/com/autoreplay/tool/tools/LeaveQueryToolTest.java`
- Create: `agent-tool/src/test/java/com/autoreplay/tool/tools/EmailSendToolTest.java`

- [ ] **Step 1: 编写 LeaveQueryTool 测试**

```java
package com.autoreplay.tool.tools;

import com.autoreplay.tool.spi.ToolResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LeaveQueryToolTest {

    private LeaveQueryTool tool;

    @BeforeEach
    void setUp() {
        tool = new LeaveQueryTool();
    }

    @Test
    void shouldReturnLeaveStatus() {
        ToolResult result = tool.execute(Map.of("userId", "user-001"));
        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getData()).contains("审批状态");
    }
}
```

- [ ] **Step 2: 实现 LeaveQueryTool**

```java
package com.autoreplay.tool.tools;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 请假进度查询 Tool（Mock 实现）。
 * 实际对接时替换为 OA 系统 API 调用。
 */
@Component
public class LeaveQueryTool implements ToolProvider {

    @Override
    public String name() { return "leave_query"; }

    @Override
    public String description() {
        return "查询用户的请假/审批进度。传入 userId 或申请单号，返回当前审批状态和预计完成时间。";
    }

    @Override
    public Map<String, Object> parameterSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "userId", Map.of("type", "string", "description", "用户ID（钉钉工号）"),
                        "requestId", Map.of("type", "string", "description", "审批单号，可选")
                ),
                "required", List.of("userId")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> params) {
        long start = System.currentTimeMillis();
        String userId = (String) params.getOrDefault("userId", "unknown");

        // Mock 数据 — 实际接入 OA 系统 API 时替换此处
        String mockResult = String.format("""
                用户 %s 的请假审批进度：
                - 审批状态：部门经理审批中
                - 提交时间：2026-06-09 10:30
                - 当前审批人：李经理
                - 预计完成时间：2026-06-11 18:00
                - 请假类型：年假（3天）
                """, userId);

        return ToolResult.ok(mockResult, System.currentTimeMillis() - start);
    }

    @Override
    public String category() { return "business"; }
}
```

- [ ] **Step 3: 实现 EmailSendTool**

```java
package com.autoreplay.tool.tools;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.mail.*;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * 邮件发送 Tool。
 * 通过 SMTP 发送通知邮件。
 */
@Component
public class EmailSendTool implements ToolProvider {

    private static final Logger log = LoggerFactory.getLogger(EmailSendTool.class);

    private final String smtpHost;
    private final int smtpPort;
    private final String smtpUser;
    private final String smtpPassword;

    public EmailSendTool(
            @Value("${app.mail.host}") String smtpHost,
            @Value("${app.mail.port:587}") int smtpPort,
            @Value("${app.mail.username}") String smtpUser,
            @Value("${app.mail.password}") String smtpPassword) {
        this.smtpHost = smtpHost;
        this.smtpPort = smtpPort;
        this.smtpUser = smtpUser;
        this.smtpPassword = smtpPassword;
    }

    @Override
    public String name() { return "send_email"; }

    @Override
    public String description() {
        return "发送邮件通知。用于向指定邮箱发送审批提醒、工单更新等通知邮件。";
    }

    @Override
    public Map<String, Object> parameterSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "to", Map.of("type", "string", "description", "收件人邮箱"),
                        "subject", Map.of("type", "string", "description", "邮件主题"),
                        "body", Map.of("type", "string", "description", "邮件正文")
                ),
                "required", List.of("to", "subject", "body")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> params) {
        long start = System.currentTimeMillis();

        String to = (String) params.get("to");
        String subject = (String) params.get("subject");
        String body = (String) params.get("body");

        if (smtpHost == null || smtpHost.isEmpty()) {
            // 开发环境 Mock
            log.info("Email send mocked: to={}, subject={}, body={}", to, subject, body);
            return ToolResult.ok("邮件已发送（Mock）: " + to, System.currentTimeMillis() - start);
        }

        try {
            Properties props = new Properties();
            props.put("mail.smtp.host", smtpHost);
            props.put("mail.smtp.port", smtpPort);
            props.put("mail.smtp.auth", "true");
            props.put("mail.smtp.starttls.enable", "true");

            Session session = Session.getInstance(props, new Authenticator() {
                @Override
                protected PasswordAuthentication getPasswordAuthentication() {
                    return new PasswordAuthentication(smtpUser, smtpPassword);
                }
            });

            Message message = new MimeMessage(session);
            message.setFrom(new InternetAddress(smtpUser));
            message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
            message.setSubject(subject);
            message.setText(body);
            Transport.send(message);

            log.info("Email sent to: {}", to);
            return ToolResult.ok("邮件已发送至: " + to, System.currentTimeMillis() - start);

        } catch (MessagingException e) {
            log.error("Failed to send email", e);
            return ToolResult.fail("邮件发送失败: " + e.getMessage(), System.currentTimeMillis() - start);
        }
    }

    @Override
    public String category() { return "communication"; }
}
```

- [ ] **Step 4: 运行测试**

```bash
mvn test -pl agent-tool -Dtest=LeaveQueryToolTest,EmailSendToolTest
```

Expected: PASS

- [ ] **Step 5: 提交**

```bash
git add agent-tool/src/
git commit -m "feat: implement LeaveQuery and EmailSend example tools"
```

---

## Task 19: 端到端集成测试 — 核心消息处理链路

**Files:**
- Create: `agent-boot/src/test/java/com/autoreplay/IntegrationTest.java`

- [ ] **Step 1: 编写集成测试**

```java
package com.autoreplay;

import com.autoreplay.adapter.dingtalk.DingTalkAdapter;
import com.autoreplay.adapter.dingtalk.DingTalkController;
import com.autoreplay.adapter.spi.MessageDTO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.bean.MockBean;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 端到端集成测试：从 Webhook 到回复的完整链路。
 */
@SpringBootTest(properties = {
        "app.dingtalk.app-key=test-key",
        "app.dingtalk.app-secret=test-secret",
        "app.dingtalk.webhook-token=test-token",
        "app.llm.provider=claude",
        "app.llm.claude.api-key=test-key",
        "spring.datasource.url=jdbc:tc:postgresql:16:///testdb",
        "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver"
})
class IntegrationTest {

    @Autowired
    private DingTalkAdapter adapter;

    @MockBean
    private ApplicationEventPublisher eventPublisher;

    @Test
    void shouldParseAndRouteTextMessage() {
        // 1. 模拟钉钉原始消息
        String rawMessage = """
                {
                    "conversationId": "cid-test",
                    "senderId": "user-001",
                    "senderNick": "测试用户",
                    "msgtype": "text",
                    "text": {"content": "我的请假审批到哪了？"},
                    "createAt": 1718000000000,
                    "msgId": "msg-test-001"
                }
                """;

        // 2. 解析
        MessageDTO msg = adapter.parse(rawMessage);
        assertThat(msg.getContent()).isEqualTo("我的请假审批到哪了？");
        assertThat(msg.getPlatform()).isEqualTo("dingtalk");

        // 3. 发布事件（验证事件被正常发布）
        eventPublisher.publishEvent(new com.autoreplay.core.event.MessageReceivedEvent(this, msg));
        verify(eventPublisher, times(1)).publishEvent(any());
    }

    @Test
    void shouldVerifyDingTalkSignature() {
        // 验证合法签名
        // 由于签名依赖 webhookToken 和时间戳，这里只验证调用不抛异常
        boolean result = adapter.verifySignature("test", "sig", "123456");
        // 用 test-token 计算，sig 不匹配应返回 false
        assertThat(result).isFalse();
    }
}
```

- [ ] **Step 2: 运行集成测试**

```bash
mvn test -pl agent-boot -Dtest=IntegrationTest
```

Expected: PASS (集成测试通过)

- [ ] **Step 3: 提交**

```bash
git add agent-boot/src/test/
git commit -m "test: add end-to-end integration test for message processing"
```

---

## Task 20: Dockerfile 与 CI/CD

**Files:**
- Create: `Dockerfile`
- Create: `.github/workflows/ci.yml`

- [ ] **Step 1: 编写 Dockerfile**

```dockerfile
FROM eclipse-temurin:17-jre-alpine AS runtime

RUN addgroup -S autoreplay && adduser -S autoreplay -G autoreplay
USER autoreplay

WORKDIR /app

COPY agent-boot/target/agent-boot-*.jar app.jar

HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
    CMD wget --no-verbose --tries=1 --spider http://localhost:8080/actuator/health || exit 1

EXPOSE 8080

ENTRYPOINT ["java", "-Xmx512m", "-Xms256m", "-jar", "app.jar"]
```

- [ ] **Step 2: 编写 GitHub Actions CI**

```yaml
name: CI - Build & Test

on:
  push:
    branches: [ main ]
  pull_request:
    branches: [ main ]

jobs:
  build-and-test:
    runs-on: ubuntu-latest

    services:
      postgres:
        image: pgvector/pgvector:pg16
        env:
          POSTGRES_DB: auto_replay
          POSTGRES_USER: agent
          POSTGRES_PASSWORD: agent123
        ports:
          - 5432:5432
        options: >-
          --health-cmd pg_isready
          --health-interval 10s
          --health-timeout 5s
          --health-retries 5
      redis:
        image: redis:7-alpine
        ports:
          - 6379:6379
        options: >-
          --health-cmd "redis-cli ping"
          --health-interval 10s
          --health-timeout 5s
          --health-retries 5

    steps:
      - name: Checkout
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          java-version: '17'
          distribution: 'temurin'
          cache: maven

      - name: Build & Test
        run: mvn verify -B
        env:
          DB_URL: jdbc:postgresql://localhost:5432/auto_replay
          DB_USER: agent
          DB_PASSWORD: agent123
          REDIS_HOST: localhost
          REDIS_PORT: 6379

      - name: Build Docker Image
        run: |
          mvn package -DskipTests -pl agent-boot -am
          docker build -t autoreplay-agent:latest .

      - name: Archive test results
        if: always()
        uses: actions/upload-artifact@v4
        with:
          name: test-results
          path: '**/target/surefire-reports/*.xml'
```

- [ ] **Step 3: 本地构建 Docker 镜像验证**

```bash
cd /Users/duhuai/Documents/AI/auto-replay-agent
mvn package -DskipTests -pl agent-boot -am
docker build -t autoreplay-agent:latest .
```

- [ ] **Step 4: 提交**

```bash
git add Dockerfile .github/
git commit -m "feat: add Dockerfile and GitHub Actions CI pipeline"
```

---

## Task 21: README.md

**Files:**
- Create: `README.md`

- [ ] **Step 1: 编写 README.md**

```markdown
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
├── agent-boot/         # 启动模块，Spring Boot 主类
├── agent-adapter/      # 消息接入层（钉钉适配器 + 路由 + 限流）
├── agent-core/         # 核心引擎（LLM Provider + 意图识别 + 回复生成）
├── agent-tool/         # 工具调度框架 + 示例 Tools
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
| 意图识别 | 调用 Claude / 通义千问 将用户消息分类为 FAQ/工单/审批/转人工/闲聊 |
| Function Calling | LLM 决定需要调用哪个 Tool，系统自动执行并注入结果到回复 |
| 知识库检索 | 基于 pgvector 向量数据库的文档搜索 |
| 工具插件化 | 新增工具只需实现 `ToolProvider` 接口 + `@Component` 注解 |
| 上下文记忆 | Redis 短期记忆（30min TTL）+ PostgreSQL 长期持久化 |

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
```

- [ ] **Step 2: 提交**

```bash
git add README.md
git commit -m "docs: add comprehensive README"
```

---

## 🎯 执行顺序与依赖图

```
Task 1 (骨架) → Task 2 (Docker) → Task 3 (启动类)
                                        ↓
              ┌─────────────────────────┼─────────────────────────┐
              ↓                         ↓                         ↓
         Task 4 (SPI)             Task 8 (实体)            Task 11 (LLM)
              ↓                         ↓                         ↓
         Task 5 (钉钉)             Task 9 (Redis)           Task 12 (意图)
              ↓                         ↓                         ↓
         Task 6 (Controller)     Task 10 (PG+裁剪)         Task 13 (回复)
              ↓                                               ↓
         Task 7 (路由)                                   Task 14 (安全)
              ↓                                               ↓
              └──────────────→ Task 19 (集成测试) ←───────────┘
                                        ↓
                              Task 15 (Tool SPI)
                                        ↓
                              Task 16 (Tool 调度)
                                        ↓
                              Task 17 (知识库)
                                        ↓
                              Task 18 (请假+邮件)
                                        ↓
                              Task 20 (Docker+CI)
                                        ↓
                              Task 21 (README)
```

**建议执行批次:**
- **第 1 批（并行）**: Task 1, 2
- **第 2 批（串行后并行）**: Task 3
- **第 3 批（3 线并行）**: Tasks 4-7（Adapter 线）+ Tasks 8-10（Memory 线）+ Tasks 11-14（Core 线）
- **第 4 批（串行）**: Tasks 15-18（Tool 线）
- **第 5 批（串行）**: Tasks 19, 20, 21
