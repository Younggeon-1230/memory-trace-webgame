# Memory Trace — Claude Code 작업 지침

## 먼저 읽을 문서
- `docs/project_context.md` — 게임 규칙, 사건 3개, 검증기, DB 결정사항 (기준 문서)
- `docs/api_spec.md` — REST API 명세 (v0.5, `[제안]` 항목 없이 모두 확정)
- `docs/01_schema.sql`, `docs/02_sample.sql` — DB 스키마와 샘플 데이터 (DB 이름 `metamong_case`)
- 문서와 코드가 다르면 임의로 고치지 말고 먼저 알려 줄 것

## 구조
- `frontendWork/` — React 19 + TypeScript + Vite + React Router (VS Code). `npm run dev`, `npm run build`, `npm run lint`
  - `src/api/types.ts` 응답 타입, `src/api/http.ts` 실제 서버 호출, `src/api/mock/server.ts` 임시 서버(명세·규칙 그대로 구현)
  - `VITE_USE_MOCK=false`면 실제 서버 사용. 백엔드 API를 바꾸면 types.ts와 api_spec.md도 같이 고칠 것
- `backendWork/` — Spring Boot, Gradle, Java 17+ (IntelliJ). `build.gradle`이 이 폴더 바로 안에 있음
- `image/` — 현장 이미지 원본. 게임용은 `frontendWork/public/scenes/`에 복사

## 반드시 지킬 규칙
- 정답·판정 규칙·점수 계산은 서버에서만. 프론트에 정답, `rule_id`, `is_core`, `truth_text`를 보내지 않는다
- 판정은 DB 정수값(height_dm, weight_hg)으로만. 표시용 m·kg 변환은 응답 DTO에서
- 게임 중 PokéAPI를 호출하지 않는다 (DB 캐시만 사용)
- `spring.jpa.hibernate.ddl-auto=validate` — 테이블은 SQL 파일로만 만든다. 엔티티는 스키마에 맞출 것
- 게임 행동 처리 순서: requestId 중복 확인 → play_session `FOR UPDATE` → 잠금 직후 같은 requestId 재조회 → 소유자 → IN_PROGRESS → 사건 validation_status가 VALID(아니면 409 CASE_UNAVAILABLE) → 같은 사건 → 수집·ACTIVE → dedup_key → 판정 → 갱신 → session_action → commit
  - 첫 조회나 재조회에서 이미 있으면 새로 처리하지 않고, 세션 존재·소유자와 저장된 sessionId·행동 종류·대상 ID(clueId, caseSuspectId)가 요청과 같은지 검증한 뒤 저장된 결과를 재생한다 (다르면 400)
- REJECTED 행은 dedup_key NULL, score_delta 0. 서버 자동 INFER는 request_id NULL
- 비밀번호·DB 계정은 `application-local.yml`에 (gitignore 되어 있음). 커밋하지 않는다

## 발표 평가 기준
기말 발표에서 평가하는 항목 (2026-11-30 교수님 안내)
1. 사용 AI
2. 3계층 구조
3. 진행 프로세스
4. 기능 실행 위치
5. AOP — 포인트컷·조인포인트·Before/After 어드바이스
6. 기술 이미지

AOP 게임 행동 로깅을 넣는 시점: 2-3 직후(2-6). 구현 순서는 `docs/backend_design.md` 11장 표를 따른다(2-5 다음, 단계 3 전)

- 새 코드는 Controller-Service-Repository 계층을 지키고, 공통 관심사(로깅 등)는 AOP로 분리한다
- 단계마다 "무엇을 구현했나 / 왜 그렇게 설계했나 / 어떤 테스트로 확인했나"를 보고에 남긴다

## 작업 방식
- 한 번에 기능 하나씩. 큰 변경 전에는 계획을 먼저 보여 줄 것
- 동작하는 최소 버전 먼저: 계획에서 최소 범위와 보강을 나누고, 최소 범위가 테스트를 통과하면 멈추고 보고. 보강은 승인 후에만 하며, 미룬 항목은 `docs/backend_design.md` 11장의 해당 단계에 적을 것
- 판정기·검증기는 단위 테스트를 함께 작성 (CASE 1~3 데이터로 정답이 유일하게 남는지)
- 커밋 메시지: `feat: …`, `fix: …`, `docs: …` 형식, 한국어 설명 가능
