# Railway 배포 안내

저장소 루트의 `Dockerfile`로 화면과 API를 한 서버에서 띄우고, DB는 Railway의 MySQL을 씁니다.

> **비밀 값은 저장소의 어떤 파일에도 적지 않습니다.** DB 비밀번호는 Railway가 만들고, 앱에는 참조(`${{MySQL.MYSQLPASSWORD}}`)로 전달합니다.

## 0. 준비

- 배포할 코드가 GitHub에 있어야 합니다. Railway는 기본으로 `main`을 배포하므로 `feat/deploy-railway`를 먼저 병합합니다(병합 전에 시험하려면 4번에서 서비스의 배포 브랜치를 바꿉니다).
- SQL을 넣을 PC에 `mysql` 클라이언트가 있어야 합니다(`mysql --version`).

Railway 화면의 메뉴 이름은 바뀔 수 있습니다. 아래와 다르면 같은 뜻의 메뉴를 찾으세요.

## 1. 프로젝트 만들기

Railway → **New Project** → **Deploy from GitHub repo** → `memory-trace-webgame`을 고릅니다.

첫 배포는 DB와 환경 변수가 없어 **실패하는 것이 정상**입니다. 계속 진행합니다.

## 2. MySQL 추가

프로젝트 화면에서 **Create(New)** → **Database** → **MySQL**.

서비스 이름은 `MySQL` 그대로 둡니다. 바꾸면 4번의 `${{MySQL.…}}`도 같이 바꿔야 합니다.

## 3. SQL 넣기

MySQL 서비스에서 **공개 접속 주소**를 확인합니다(Settings → Networking의 TCP Proxy 주소. Variables의 `MYSQL_PUBLIC_URL`에도 호스트와 포트가 있습니다). 비밀번호는 Variables의 `MYSQLPASSWORD`입니다.

PowerShell에서 **저장소 최상위 폴더**로 이동한 뒤 실행합니다. PowerShell은 `<` 입력이 안 되므로 `source`를 씁니다.

```powershell
cd C:\PokeWebgame
mysql -h <공개 호스트> -P <포트> -u root -p --default-character-set=utf8mb4 -e "source docs/01_schema.sql; source docs/03_prod_seed.sql;"
```

- 비밀번호는 `Enter password:`가 나오면 입력합니다. 명령에 적지 않습니다.
- `--default-character-set=utf8mb4`를 빼면 한글이 깨집니다.
- `02_sample.sql`은 넣지 않습니다(개발용 계정과 플레이 기록이 들어 있습니다).

확인:

```powershell
mysql -h <공개 호스트> -P <포트> -u root -p --default-character-set=utf8mb4 -e "SELECT case_code, title FROM metamong_case.case_file; SELECT COUNT(*) FROM metamong_case.clue;"
```

사건 3개의 제목이 한글로 보이고 단서가 25개면 됩니다.

## 4. 도메인 만들기와 환경 변수

### 4-1. 도메인

앱 서비스 → Settings → Networking → **Generate Domain**. 포트를 물으면 `8080`을 입력합니다.

### 4-2. 환경 변수

앱 서비스(MySQL이 아닙니다) → **Variables** → Raw Editor에 넣습니다. `(생성된 도메인)`만 4-1의 주소로 바꿉니다.

```
SPRING_DATASOURCE_URL=jdbc:mysql://${{MySQL.MYSQLHOST}}:${{MySQL.MYSQLPORT}}/metamong_case?characterEncoding=UTF-8&connectionTimeZone=Asia/Seoul
SPRING_DATASOURCE_USERNAME=${{MySQL.MYSQLUSER}}
SPRING_DATASOURCE_PASSWORD=${{MySQL.MYSQLPASSWORD}}
APP_SECURITY_ALLOWED_ORIGINS=https://(생성된 도메인)
SESSION_COOKIE_SECURE=true
PORT=8080
```

| 이름 | 설명 |
|---|---|
| `SPRING_DATASOURCE_URL` | DB 이름은 Railway 기본값(`railway`)이 아니라 `metamong_case`입니다 |
| `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | 참조 그대로 둡니다. 실제 값을 붙여 넣지 않습니다 |
| `APP_SECURITY_ALLOWED_ORIGINS` | `https://xxxx.up.railway.app` 형식. **끝에 `/`를 붙이지 않습니다** |
| `SESSION_COOKIE_SECURE` | HTTPS이므로 `true` |
| `PORT` | 4-1에서 입력한 포트와 같아야 합니다 |

`SPRING_PROFILES_ACTIVE`는 필요 없습니다(`Dockerfile`이 `prod`로 실행합니다). `TZ`도 `Dockerfile`에 있습니다.

## 5. 재배포 후 확인

변수를 저장하고 **Deploy**(또는 Redeploy)합니다. 아래 순서로 확인합니다.

1. **빌드 로그:** `Dockerfile`을 사용했고 `BUILD SUCCESSFUL`이 나옵니다.
2. **배포 로그:**
   ```
   [CaseValidator] CASE01 PASS (A 11/11, B 6/6)
   [CaseValidator] CASE02 PASS (A 11/11, B 6/6)
   [CaseValidator] CASE03 PASS (A 11/11, B 6/6)
   [CaseValidator] 검증 완료: 전체 3, 통과 3, 실패 0
   ...
   Tomcat started on port 8080
   Started MemorytraceApplication
   ```
3. `https://(도메인)`에서 **새 계정 가입** → 로그인이 유지되는지(새로고침해도 로그인 상태).
4. **튜토리얼**을 끝까지 진행합니다.
5. **사건 1개 완주:** 조사 → 배제 → 지목 → 결과 화면. 수사 중에 `/play/…`에서 새로고침해도 화면이 나와야 합니다.
6. **마이페이지**에 방금 기록이 보입니다.
7. 용의자 파일에서 **도감 설명**이 한글로 보입니다.
8. Railway 로그에서 `[GAME]`을 검색합니다. 행동마다 `[before]`, `[afterReturning]`, `[after]`, `[around]`가 남습니다(AOP 발표 자료로 쓸 수 있습니다).

## 6. 자주 나는 오류

| 증상 | 원인 | 해결 |
|---|---|---|
| `Schema-validation: missing table [...]` | SQL을 넣지 않았거나 다른 DB에 넣음 | 3번 실행. URL의 DB 이름이 `metamong_case`인지 확인 |
| `Unknown database 'metamong_case'` | `01_schema.sql`을 실행하지 않음 | 3번 실행 |
| `검증 완료: 전체 0`, 사건 목록이 비어 있음 (서버는 정상 시작) | 스키마만 넣고 `03_prod_seed.sql`이 빠짐 | `-e "source docs/03_prod_seed.sql;"`만 다시 실행하고 재배포 |
| `Table 'users' already exists` | 이미 넣은 DB에 다시 실행 | 이미 들어 있으면 그대로 둡니다. 처음부터 다시 하려면 `DROP DATABASE metamong_case;` 후 3번 (**가입 계정과 기록이 모두 지워집니다**) |
| `app.security.allowed-origins(...)가 비어 있습니다` 로 시작 실패 | `APP_SECURITY_ALLOWED_ORIGINS` 누락 | 4-2 |
| `scheme://host[:port] 형식이어야 합니다` 로 시작 실패 | 주소 끝의 `/`, `https://` 누락 | 4-2의 형식으로 수정 |
| 화면은 열리는데 가입·로그인이 403 "허용되지 않은 요청입니다." | 허용 Origin이 접속 주소와 다름(`http`와 `https`, 다른 도메인) | 로그의 `Origin 거절: ... origin=[...]`에 나온 주소를 `APP_SECURITY_ALLOWED_ORIGINS`에 넣음 |
| 로그인은 되는데 바로 로그아웃 상태 | `SESSION_COOKIE_SECURE=true`인데 `http://`로 접속(Secure 쿠키는 HTTPS로만 전송) | `https://`로 접속 |
| 재배포 후 로그인이 풀림 | 세션을 서버 메모리에 둠 | 정상입니다. 다시 로그인합니다. **발표 직전에는 재배포하지 않습니다** |
| `Communications link failure`, `Access denied` | DB 변수의 참조가 틀림 | MySQL 서비스 이름과 `${{MySQL.…}}`가 같은지, 변수를 **앱 서비스**에 넣었는지 확인 |
| 접속하면 502 "Application failed to respond" | 도메인의 포트와 앱의 포트가 다름, 또는 앱이 시작 실패 | 로그의 `Tomcat started on port`와 도메인 설정의 포트를 맞춤 |
| 갑자기 재시작, `Killed`, `OutOfMemoryError` | 메모리 부족. 힙 300MB + 메타스페이스 128MB에 그 밖의 JVM 메모리가 더 듭니다 | Metrics에서 사용량 확인. 서비스 메모리 한도가 512MB 이하면 늘리거나, `Dockerfile`의 `-Xmx300m`을 줄여 재배포 |

## 7. 알아 둘 것

- 서버는 **1대(replica 1)** 로 둡니다. 늘리면 로그인 세션이 서버마다 갈라집니다.
- DB를 넣은 뒤 공개 접속(TCP Proxy)이 필요 없으면 꺼도 됩니다. 앱은 내부 주소로 접속합니다.
- 전달 헤더(`X-Forwarded-*`)는 신뢰하지 않습니다(`forward-headers-strategy: none`). Origin 검사는 설정값과만 비교하고 쿠키 `Secure`는 환경 변수로 켜므로, Railway의 HTTPS 프록시 뒤에서도 바꿀 필요가 없습니다.
