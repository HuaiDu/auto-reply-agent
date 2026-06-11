# Test and README Alignment Plan

> **For agentic workers:** Follow this plan step-by-step and update checkboxes as work completes. Scope is limited to full test pass and README accuracy against the current implementation.

**Goal:** Make the project pass `mvn test` in the local workspace and update README claims so they match implemented behavior.

**Current Findings:**
- `mvn test` fails in `agent-adapter` because `DingTalkControllerTest` relies on Mockito, and the local JDK cannot initialize the inline Byte Buddy mock maker.
- README overstates current implementation in a few places:
  - Qianwen is configured but no `QianwenProvider` implementation exists.
  - Knowledge search uses PostgreSQL full-text search + `ILIKE`, not pgvector vector similarity.
  - Message routing does not implement a dedicated spam classifier beyond whitelist, rate limiting, and sensitive-word filtering.

## Task 1: Remove Mockito dependency from DingTalkControllerTest

**Files:**
- Modify: `agent-adapter/src/test/java/com/autoreplay/adapter/dingtalk/DingTalkControllerTest.java`

- [x] Replace Mockito mocks with lightweight in-test fakes.
- [x] Preserve test coverage for valid signature, invalid signature, and router-filtered messages.
- [x] Verify with `mvn test -pl agent-adapter`.

## Task 2: Align README with current implementation

**Files:**
- Modify: `README.md`

- [x] Mark Qianwen as configuration placeholder / planned extension, not currently implemented.
- [x] Describe knowledge search as PostgreSQL full-text search, not pgvector vector search.
- [x] Clarify routing filters: whitelist, rate limit, and sensitive-word filtering.
- [x] Verify README references match code by scanning for stale claims.

## Task 3: Full verification

- [x] Run `mvn test`.
- [x] Run `git diff --check`.
- [x] Summarize changed files and verification results.
