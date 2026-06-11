# Risk Hardening Plan

> **For agentic workers:** Follow this plan step-by-step and update checkboxes as work completes. Scope is limited to concrete vulnerabilities found after README/test alignment.

**Goal:** Address the main non-remote risks found in review: broken container healthcheck, duplicate rate limiting, unsafe persistence ordering, misleading WeCom SPI signature behavior, manual JSON construction, and executor lifecycle gaps.

## Task 1: Routing and content-filter ordering

**Files:**
- Modify: `agent-adapter/src/main/java/com/autoreplay/adapter/dingtalk/DingTalkController.java`
- Modify: `agent-adapter/src/main/java/com/autoreplay/adapter/wecom/WeComController.java`
- Modify: `agent-boot/src/main/java/com/autoreplay/CoreEventHandler.java`
- Modify tests that construct affected controllers.

- [x] Remove controller-level router checks so each message consumes rate limit once in `CoreEventHandler`.
- [x] Move content filtering before Redis/PostgreSQL persistence.
- [x] Verify existing controller tests still cover signature and event publication.

## Task 2: Runtime health and serialization hardening

**Files:**
- Modify: `agent-boot/pom.xml`
- Modify: `agent-adapter/src/main/java/com/autoreplay/adapter/dingtalk/DingTalkAdapter.java`
- Modify: `agent-adapter/src/main/java/com/autoreplay/adapter/wecom/WeComAdapter.java`

- [x] Add actuator dependency to support Docker healthcheck.
- [x] Replace manual JSON string formatting with Jackson serialization.
- [x] Make unsupported WeCom 3-argument SPI signature verification fail closed.

## Task 3: Executor lifecycle and timeout handling

**Files:**
- Modify: `agent-core/src/main/java/com/autoreplay/core/llm/ClaudeProvider.java`
- Modify: `agent-tool/src/main/java/com/autoreplay/tool/dispatcher/ToolDispatcher.java`

- [x] Cancel timed-out futures.
- [x] Add `@PreDestroy` shutdown hooks for executor services.

## Task 4: Verification

- [x] Run `mvn test`.
- [x] Run `mvn package -DskipTests`.
- [x] Run `git diff --check`.
- [x] Summarize final risks and changed files.
