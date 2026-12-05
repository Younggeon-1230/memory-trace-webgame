# Memory Trace 발표 자료 정리

평가 항목(2026-11-30 안내): 사용 AI · 3계층 구조 · 진행 프로세스 · 기능 실행 위치 · AOP · 기술 이미지.
기준 코드: `@After` 추가까지의 `main` (2026-12-05). **[확인 필요]** 표시는 발표 전에 직접 채우거나 확인할 곳입니다.

## 0. 한 줄 소개

> 변신한 메타몽이 누구의 모습이었는지, 현장의 증거로 용의자를 배제해 밝혀내는 추리 웹게임.

- 사건 3개 + 튜토리얼. 로그인, 현장 조사, 추론 단서, 증거 배제, 최종 지목, 점수·등급, 마이페이지
- 핵심: **추측이 아니라 증거로만** 배제할 수 있고, 판정은 서버가 합니다

## 권장 슬라이드 순서

| # | 제목 | 보여 줄 것 | 아래 장 |
|---|---|---|---|
| 1 | 게임 소개 | 현장 화면 캡처 | 0 |
| 2 | 사용 AI | 역할 분담 표 | 1 |
| 3 | 기술 이미지 | 구성도 | 2 |
| 4 | 3계층 구조 | 계층도, 패키지 | 3 |
| 5 | 요청 한 번의 흐름 | 증거 배제 순서도 | 3 |
| 6 | 기능 실행 위치 | 표 | 4 |
| 7 | AOP (1) | 포인트컷·조인포인트 | 5 |
| 8 | AOP (2) | Before/After, `[GAME]` 로그 | 5 |
| 9 | 진행 프로세스 | 일정, 작업 방식, 테스트 | 6 |
| 10 | 시연 | 시연 순서 | 7 |

## 1. 사용 AI

| 도구 | 맡긴 일 | 사람이 한 일 |
|---|---|---|
| Claude (대화) | 기획·설계 정리 (`docs/project_context.md`) | 게임 규칙 결정 |
| Claude Code | 설계 문서 작성, 프론트·백엔드 구현, 테스트 작성, 빌드·문서 정리 | 계획 승인, DB 준비와 SQL 실행, 통합 테스트 실행, 브라우저 확인, 병합 결정 |
| ChatGPT / Claude 채팅방 | 작업 상황 공유, 튜토리얼 상의 **[확인 필요: 실제로 맡긴 역할]** | |
| 이미지 생성 | 현장 이미지 **[확인 필요: 사용한 도구]** | 클릭 영역 확인 |

**AI를 통제한 방법**
- 저장소의 `CLAUDE.md`에 반드시 지킬 규칙을 적었습니다 (정답은 서버에만, 처리 순서, 계층 구조 등)
- 큰 작업은 **계획 → 승인 → 구현 → 테스트 → 사람이 화면 확인 → 병합** 순서
- 문서와 코드가 다르면 임의로 고치지 않고 먼저 알리게 했습니다

**게임 실행 중에는 AI를 호출하지 않습니다.** 판정은 DB의 규칙과 Java 판정기 7종으로 하므로 같은 입력에는 항상 같은 결과가 나옵니다.

## 2. 기술 이미지

| 영역 | 기술 |
|---|---|
| 프론트 | React 19, TypeScript, Vite 8, React Router 7 |
| 백엔드 | Java 17, Spring Boot 3.5.16, Spring Security, Spring Data JPA, Spring AOP, Gradle 9 |
| DB | MySQL 8.0 |
| 외부 데이터 | PokéAPI — 미리 DB에 저장. **게임 중에는 호출하지 않음** |
| 배포 형태 | React 화면을 담은 jar 하나 (같은 출처) |

```mermaid
flowchart LR
    B["브라우저<br/>React + TypeScript"]
    subgraph J["Spring Boot jar 하나"]
        S["정적 화면 제공"]
        F["Security 필터<br/>세션 인증, Origin 검사(prod)"]
        A["REST API"]
    end
    D[("MySQL 8")]
    B -- "화면" --> S
    B -- "/api (JSON, 세션 쿠키)" --> F --> A
    A -- "JPA" --> D
```

ERD: `docs/erd_final.png` **[확인 필요: `users.tutorial_completed_at`이 아직 그림에 없음]**

## 3. 3계층 구조

```mermaid
flowchart TB
    subgraph P["표현 계층"]
        R["React 화면"]
        C["Controller<br/>요청 검증, 응답 DTO"]
    end
    subgraph L["비즈니스 계층"]
        SV["Facade · Service<br/>게임 규칙, 트랜잭션"]
        JD["판정기 7종, ScorePolicy, 사건 검증기"]
    end
    subgraph DA["데이터 계층"]
        RP["Repository (JPA)"]
        DB[("MySQL")]
    end
    R --> C --> SV --> RP --> DB
    SV --> JD
```

| 패키지 | 내용 |
|---|---|
| `auth` | 회원, 로그인, 튜토리얼 처리 |
| `cases` | 사건 목록, 사건 검증기 |
| `game` | 수사 시작, 조사·배제·지목, 결과, AOP 로깅 |
| `judge` | 판정기 7종 (Spring·JPA에 의존하지 않는 순수 로직) |
| `record` | 마이페이지 조회 |
| `pokemon`, `common` | 포켓몬 캐시, 설정·보안·오류 처리 |

각 기능 패키지는 `controller / service / repository / dto / entity`로 나눕니다.

### 요청 한 번의 흐름: 증거 배제

```mermaid
sequenceDiagram
    participant R as React
    participant C as GameActionController
    participant F as GameActionFacade (AOP)
    participant S as ExclusionService (트랜잭션)
    participant J as JudgeRegistry
    participant D as MySQL
    R->>C: POST /api/sessions/{id}/exclusions
    C->>F: exclude(userId, sessionId, request)
    F->>S: 같은 requestId가 없으면 처리
    S->>D: 세션 잠금 (FOR UPDATE), 소유자·상태 확인
    S->>D: 수집한 단서, 용의자 상태, 중복 제출 확인
    S->>J: 이 단서의 규칙으로 배제되는가
    J-->>S: 예 / 아니오
    S->>D: 점수·용의자 갱신, session_action 기록
    S-->>R: 결과와 최신 게임 상태
```

**설명할 점**
- **Facade와 Service 분리:** 트랜잭션은 Service에만 있습니다. 같은 요청이 동시에 들어와 저장이 실패하면, 트랜잭션이 끝난 뒤 Facade가 저장된 결과를 다시 돌려줍니다
- **중복 방지:** 버튼을 두 번 누르거나 응답을 못 받아 다시 보내도 한 번만 처리됩니다 (requestId, 세션 잠금)
- **판정기 분리:** 게임과 사건 검증기가 같은 판정기를 씁니다

## 4. 기능 실행 위치

| 기능 | 실행 위치 | 이유 |
|---|---|---|
| 정답 보관, 배제 판정, 점수·등급 | **서버** | 브라우저에서는 조작하거나 정답을 볼 수 있음 |
| 추론 단서 생성, 중복 요청 처리 | **서버** (트랜잭션) | 기록의 일관성 |
| 사건 검증 | **서버 시작 시** | 정답이 하나로 남는 사건만 플레이 가능 |
| 로그인·권한 확인 | **서버** | 데이터 보호 |
| 입력 형식 검사 | 브라우저 + 서버 | 빠른 안내 + 최종 확인 |
| 화면 이동, 조사 지점 표시, 선택 상태 | **브라우저** | 서버가 알 필요 없음 |
| 튜토리얼 연습 판정 | **브라우저** | 점수·기록이 없는 학습용 |
| 튜토리얼 완료 여부 | **서버 + DB** | 계정 기준으로 유지 |
| 회원·수사 기록 저장 | **DB** | 제약(UNIQUE, CHECK)으로 한 번 더 보호 |

- 정답·진상은 **끝난 수사의 결과 API에서만** 응답합니다. 판정 규칙 ID와 핵심 단서 표시는 보내지 않습니다
- 배포 빌드는 임시 서버(mock) 코드가 섞이면 **실패**합니다. 섞이면 정답이 JS에 공개되기 때문입니다

## 5. AOP — 게임 행동 로깅

코드: `game/logging/GameActionLoggingAspect.java`, `LogGameAction.java`

**왜 AOP인가:** 조사·배제·지목에 같은 로그가 필요합니다. 업무 코드에 넣으면 세 곳에 중복되고 게임 규칙과 섞입니다.

### 포인트컷

```java
@Pointcut("execution(public * com.metamong.memorytrace.game.service..*(..))")
void gameServiceLayer() { }

@Pointcut("@annotation(logGameAction)")
void annotated(LogGameAction logGameAction) { }

@Pointcut("gameServiceLayer() && annotated(logGameAction)")
void gameAction(LogGameAction logGameAction) { }

@Pointcut("execution(public * com.metamong.memorytrace.game.service.ActionReplayService.*(..))")
void replayExecution() { }
```

- `execution(...)`: 위치(게임 서비스 계층)로 선택
- `@annotation(...)`: 표시(`@LogGameAction`)로 선택
- 둘을 `&&`로 조합해 **의도한 메서드만** 대상으로 합니다

### 조인포인트

실제로 적용되는 지점은 `GameActionFacade`의 세 메서드입니다.

| 메서드 | 어노테이션 |
|---|---|
| `investigate` | `@LogGameAction(ActionType.INVESTIGATE)` |
| `exclude` | `@LogGameAction(ActionType.EXCLUDE)` |
| `accuse` | `@LogGameAction(ActionType.ACCUSE)` |

`JoinPoint`에서 메서드 이름과 인자(userId, sessionId, 요청)를 꺼내 로그를 만듭니다.

### 어드바이스

| 어드바이스 | 메서드 | 하는 일 |
|---|---|---|
| `@Before` | `logRequest` | 실행 전: 누가 무엇을 요청했는지 |
| `@AfterReturning` | `logResponse` | 정상 종료: 결과와 점수 변화 |
| `@AfterThrowing` | `logFailure` | 예외: 업무 오류는 INFO, 그 밖은 WARN |
| `@After` | `logEnd` | 성공·실패와 관계없이 항상 남기는 종료 로그 |
| `@Around` | `measure` | 처리 시간과 한 줄 요약 |
| `@AfterReturning` (재생) | `markReplay` | 재전송이면 "재생"으로 표시 |

- After 계열 셋의 차이: `@AfterReturning`은 정상 반환만, `@AfterThrowing`은 예외만, `@After`는 둘 다 (finally)

### 실행 순서

| 순서 | 정상 반환 | 예외 | Around와의 관계 |
|---|---|---|---|
| 1 | `@Around` 시작 | `@Around` 시작 | 대상 실행을 감싸기 시작, 시간 측정 |
| 2 | `@Before` | `@Before` | `proceed()` 안쪽 |
| 3 | 대상 메서드 | 대상 메서드 | |
| 4 | `@AfterReturning` | `@AfterThrowing` | |
| 5 | `@After` | `@After` | |
| 6 | `@Around` 종료 | `@Around` 종료 | 처리 시간과 한 줄 요약 |

### 실제 로그 (단위 테스트: 실제 Aspect와 Facade, 서비스는 가짜, 2026-12-05)

성공: 조사

```text
[GAME][before] investigate user=5 session=2 INVESTIGATE clue=24 req=8f1c2a3b
[GAME][afterReturning] investigate session=2 -> SUCCESS +0 처리
[GAME][after] END action=INVESTIGATE user=5 session=2 처리
[GAME][around] session=2 user=5 INVESTIGATE clue=24 -> SUCCESS +0 처리 (0ms)
```

실패: 끝난 수사에 조사

```text
[GAME][before] investigate user=5 session=2 INVESTIGATE clue=24 req=8f1c2a3b
[GAME][afterThrowing] investigate session=2 -> SESSION_ENDED
[GAME][after] END action=INVESTIGATE user=5 session=2 처리
[GAME][around] session=2 user=5 INVESTIGATE clue=24 -> SESSION_ENDED (2ms)
```

태그는 어드바이스 이름과 같습니다. 앞의 시각과 클래스 이름은 생략했습니다. **[확인 필요: 통합 테스트(MySQL) 로그로 교체]**

### 설계에서 신경 쓴 점
- 로깅은 인자·반환값·예외를 **바꾸지 않습니다**
- 로그를 만들다 난 오류는 삼켜 게임에 영향을 주지 않습니다
- 이름, 판정 규칙, 진상은 로그에 남기지 않고 requestId는 앞 8자리만 남깁니다
- Facade에 적용해, 트랜잭션 commit 결과와 재생까지 한 번에 기록합니다
- Spring AOP는 프록시 방식이므로 **빈 밖에서 호출할 때** 적용됩니다 (Controller → Facade)

## 6. 진행 프로세스

| 날짜 | 단계 | 내용 |
|---|---|---|
| 11/25~27 | 준비 | 저장소, 화면 설계, 화면 8개와 임시 서버 |
| 11/28 | 0~1 | 백엔드 설계, 뼈대, 인증, 사건 목록, 수사 시작 |
| 11/29~30 | 2 | 현장 조사, 추론, 재전송 처리, **AOP 로깅**, 판정기 |
| 12/05 | 3 | 사건 검증기, 배제, 지목·결과 |
| 12/05 | 4 | 마이페이지, 운영 보안, 현장 이미지, jar 빌드 |
| 12/05 | 추가 | 튜토리얼 |
| 12/12~13 | 마무리 | 전체 점검·기능 동결, 시연 준비 |

**작업 방식:** 한 번에 기능 하나 → 브랜치 → 테스트 → 브라우저 확인 → `main` 병합. 미룬 항목은 `backend_design.md` 11장에 기록.

**테스트:** 단위 309개, 통합(실제 MySQL) 137개, 실패·건너뜀 0.
- 사건 3개 모두 정답이 하나만 남는지 검사
- 중복 클릭·동시 요청, 권한, 정답 비공개, 운영 Origin 검사
- 테스트가 개발 DB를 건드리지 못하게 하는 안전장치

**겪은 문제 (질문 대비)**

| 문제 | 해결 |
|---|---|
| 응답을 못 받은 행동을 다시 보내면 두 번 감점될 수 있음 | 같은 requestId 재전송 + 저장된 결과 재생 |
| mock이 섞여 빌드되면 정답이 공개됨 | 빌드 때 자동 검사 |
| 새로고침하면 화면 경로가 404 | `SpaWebConfig`에서 `index.html` 응답 |
| 처음 사용자가 조작을 이해하기 어려움 | 체험형 튜토리얼 추가 |

**DB 설계 변경 이력(11/30 제출본 대비):** `users.tutorial_completed_at` 추가. 사유는 `backend_design.md` 11장의 튜토리얼 항목.

## 7. 시연 순서 (약 5분)

**준비**
1. `npm run dev`를 끄고 `.\gradlew.bat build -PwithFrontend`
2. `java -jar build\libs\memorytrace-0.0.1-SNAPSHOT.jar --spring.config.additional-location=file:src/main/resources/application-local.yml`
3. 콘솔 창을 보이게 두기 (`[CaseValidator]`, `[GAME]` 로그)
4. **새 계정**을 만들 준비 (튜토리얼은 처음 로그인에만 자동으로 나옴). 실제로 쓰는 비밀번호는 쓰지 않기

| 순서 | 화면 | 말할 것 |
|---|---|---|
| 1 | 서버 시작 로그 | 사건 검증기가 3개 사건을 통과시킴 |
| 2 | 가입 → 로그인 → 튜토리얼 | 브라우저에서 하는 연습 |
| 3 | 사건 시작, 현장 조사 | 단서 수집, 추론 단서 |
| 4 | 틀린 배제 한 번 | -10점, 반박 대사, **콘솔의 `[GAME]` 로그 (AOP)** |
| 5 | 옳은 배제 → 지목 | 서버 판정, 보너스, 결과에서 처음 진상 공개 |
| 6 | 마이페이지 | 기록과 행동 타임라인 |

시연 전에 **같은 순서로 한 번 연습**하고, 실패에 대비해 화면 캡처를 준비하세요.

## 8. 예상 질문

| 질문 | 답 |
|---|---|
| 브라우저에서 정답을 볼 수 있나? | 아니요. 진행 중 응답에는 정답·규칙이 없고, 임시 서버 코드는 배포 빌드에서 차단됩니다 |
| 버튼을 연타하면? | 세션 행을 잠그고 requestId를 확인해 한 번만 처리합니다 |
| 사건 데이터가 잘못되면? | 서버 시작 때 검증에 실패한 사건은 플레이할 수 없습니다 |
| `@Around`만 써도 되지 않나? | 가능하지만 역할을 나눠 보여 주려고 Before·AfterReturning·AfterThrowing·After를 구분했고, Around는 시간 측정에 씁니다 |
| CSRF 방어는? | `SameSite=Lax` 쿠키와 운영 환경의 Origin 검사 |
| HTTPS는? | 시연은 HTTP입니다. 비밀번호가 암호화되지 않고 전송되는 한계가 있어 시연용 계정만 씁니다 |

## 9. 캡처 체크리스트

- [ ] 메인, 사건 목록, CASE 1~3 수사 화면
- [ ] 튜토리얼 (시작, 배제, 정리 화면)
- [ ] 배제 실패 반박, 결과 화면, 마이페이지 타임라인
- [ ] 콘솔의 `[CaseValidator]`와 `[GAME]` 로그
- [ ] `GameActionLoggingAspect` 코드의 포인트컷 부분
- [ ] 테스트 통과 화면, ERD
