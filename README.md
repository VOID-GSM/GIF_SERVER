<p align="center">
  <img src=".github/assets/banner.svg" alt="GIF: GSM Idea Festival 서버" width="100%" />
</p>

# GIF Server

**광주소프트웨어마이스터고등학교 아이디어 페스티벌(GSM Idea Festival) 통합 운영 플랫폼의 백엔드 API 서버입니다.**

팀 구성부터 자료 제출, 채점, 성적 공지, 그리고 행사 이후의 회고·역량검사·코인까지 — GIF의 모든 데이터가 여기를 지납니다.

<p align="left">
  <a href="https://gif.io.kr"><img src="https://img.shields.io/badge/service-gif.io.kr-FFE14D?style=flat-square&logo=googlechrome&logoColor=black" alt="서비스: gif.io.kr" /></a>
  <a href="https://github.com/VOID-GSM/GIF_WEB"><img src="https://img.shields.io/badge/frontend-GIF__WEB-222222?style=flat-square&logo=github" alt="프론트엔드: GIF_WEB" /></a>
  <a href="https://github.com/VOID-GSM/GIF_SERVER/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/VOID-GSM/GIF_SERVER/ci.yml?branch=develop&label=CI&style=flat-square" alt="CI 상태" /></a>
  <a href="https://github.com/VOID-GSM/GIF_SERVER/issues"><img src="https://img.shields.io/github/issues/VOID-GSM/GIF_SERVER?style=flat-square&color=f59e0b" alt="이슈" /></a>
  <a href="https://github.com/VOID-GSM/GIF_SERVER/pulls?q=is%3Apr+is%3Aclosed"><img src="https://img.shields.io/github/issues-pr-closed/VOID-GSM/GIF_SERVER?style=flat-square&color=818cf8&label=merged%20PRs" alt="머지된 PR" /></a>
  <img src="https://img.shields.io/badge/java-21-007396.svg?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21" />
  <img src="https://img.shields.io/badge/spring%20boot-3.4.3-6DB33F.svg?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 3.4.3" />
  <img src="https://img.shields.io/badge/db-MySQL%20%7C%20MariaDB-4479A1.svg?style=flat-square&logo=mysql&logoColor=white" alt="MySQL | MariaDB" />
  <img src="https://img.shields.io/badge/cache-Redis-DC382D.svg?style=flat-square&logo=redis&logoColor=white" alt="Redis" />
</p>

> [!NOTE]
> 교내에서 실제로 사용 중인 서비스로, 웹 개발 동아리 **[VOID](https://github.com/VOID-GSM)** 가 개발·유지보수하고 있습니다.
> 학생·선생님 웹은 [GIF_WEB](https://github.com/VOID-GSM/GIF_WEB)에서 관리합니다.

<br>

## 📌 소개

**GIF**는 매년 열리는 교내 **아이디어 페스티벌**을 운영하기 위해 만든 서비스입니다.
종이와 메신저로 흩어져 있던 기획서 제출, 양식 배포, 심사, 점수 합산을 하나의 플랫폼으로 옮겼고,
행사가 끝난 뒤에도 **회고, 역량검사, 코인·아이템 꾸미기**로 학생들이 계속 머무를 수 있는 공간을 만들고 있습니다.

<br>

## 🔐 사용자와 권한

| 역할 | 로그인 | 할 수 있는 일 |
|---|---|---|
| 🎓 **학생** (`USER`) | DataGSM | 팀 프로젝트 관리, 양식 제출, 회고, 역량검사, 코인·아이템. 팀 안에서는 팀장(`LEADER`)·팀원(`MEMBER`)으로 나뉩니다. |
| 🧑‍🏫 **관리자** (`ADMIN`) | DataGSM · Google | 양식 생성, 제출 현황 추적, 채점, 공지. 선생님은 DataGSM으로, VOID는 DataGSM 또는 `APP_VOID_EMAILS`에 등록한 Google 계정으로 로그인합니다. |
| 🌏 **외부 사용자** (`EXTERNAL`) | Google | 프로젝트 조회, 좋아요, 댓글처럼 명시적으로 연 기능만 사용합니다. |

관리자는 다시 **아이디어페스티벌 담당(`MASTER`) · 전공 교과(`MAJOR_TEACHER`) · 보통 교과(`GENERAL_TEACHER`) · VOID** 로 나뉘고, 학년부장과 학생회 권한도 따로 확인합니다.

<br>

## ✨ 주요 기능

<table>
<tr>
<td width="50%" valign="top">

### 🗂️ 프로젝트 · 팀

팀을 만들고 팀원을 초대하거나 참여 요청을 받습니다.
팀장 양도, 링크·로고 등록, 프로젝트 필터 검색까지
한 프로젝트의 모든 정보를 관리합니다.

</td>
<td width="50%" valign="top">

```http
POST  /api/project
GET   /api/project/filter
GET   /api/project/{projectId}
PATCH /api/project/{projectId}/transfer-leader
PATCH /api/project/join-requests/{requestId}
```

</td>
</tr>
<tr>
<td width="50%" valign="top">

```http
POST /api/form
POST /api/form/announce
POST /api/form/upload
POST /api/form/submit
GET  /api/form/admin/submit
```

</td>
<td width="50%" valign="top">

### 📝 양식 · 제출

선생님이 학년·파일 확장자 제한을 걸어 양식을 만들고 공지하면,
학생은 답변과 파일을 제출합니다.
마감 준수 여부는 자동으로 기록하고 수동으로 고칠 수도 있습니다.

</td>
</tr>
<tr>
<td width="50%" valign="top">

### 🏆 채점 · 성적 공지

점수 영역과 평가 항목(기준·배점)을 설정하고,
선생님별로 담당 프로젝트를 배정해 채점합니다.
집계가 끝나면 등수를 공지합니다.

</td>
<td width="50%" valign="top">

```http
POST  /api/score/areas
POST  /api/score/areas/{areaId}/items
GET   /api/teachers/assignments/my
PATCH /api/score/major/{projectId}
POST  /api/score/notice
```

</td>
</tr>
<tr>
<td width="50%" valign="top">

```http
POST /api/assessment/road-making/rounds
GET  /api/assessment/road-making/ranking
POST /api/assessment/cat-chase/rounds
GET  /api/assessment/cat-chase/ranking
```

</td>
<td width="50%" valign="top">

### 🎮 역량검사

미니게임 **길 만들기**와 **고양이 술래잡기**로 역량을 측정합니다.
라운드 기록과 랭킹을 보여 주고,
결과에 따라 코인을 지급합니다.

</td>
</tr>
<tr>
<td width="50%" valign="top">

### 🪙 코인 · Thyn 꾸미기

GitHub를 연동하면 커밋 1개당 10코인,
역량검사를 마치면 보상 코인을 받습니다.
모은 코인으로 **Thyn** 꾸미기 아이템을 사서 장착합니다.

</td>
<td width="50%" valign="top">

```http
POST /api/users/me/github
POST /api/users/me/github/sync
GET  /api/items
POST /api/items/buy
POST /api/items/equip
```

</td>
</tr>
<tr>
<td width="50%" valign="top">

```http
PUT  /api/project/{projectId}/retrospect
POST /api/retrospective
POST /api/ai/retrospective/polish
POST /api/project/{projectId}/like
POST /api/project/{projectId}/comments
```

</td>
<td width="50%" valign="top">

### 💬 회고 · 소통

프로젝트 회고와 개인 회고록을 쓰고,
AI가 문장 다듬기·구조화·포트폴리오 정리를 돕습니다.
외부 사용자도 프로젝트에 좋아요와 댓글을 남길 수 있습니다.

</td>
</tr>
</table>

- 🤖 **AI 요약 · 번역** — OpenAI(`gpt-4o-mini`)로 프로젝트와 제출 답변을 요약해 심사를 돕고, 프로젝트를 일본어로 번역합니다
- 🔔 **알림** — Web Push(VAPID)와 앱 내 알림으로 마감 임박, 팀원 변경, 점수 공지를 전합니다
- 🌏 **다국어 응답** — `lang` 쿼리 파라미터로 한국어 / 일본어
- 📖 **API 문서** — Springdoc 기반 Swagger UI

<br>

## 🏗️ 아키텍처

```mermaid
flowchart TB
    WEB["🖥️ GIF_WEB<br/>학생 · 선생님 웹"]

    subgraph Server["GIF_SERVER · Spring Boot"]
        direction LR
        SEC["Security<br/>토큰 인증 · 역할"] --> API["Controller<br/>요청 · 응답"] --> SVC["Service<br/>비즈니스 로직"] --> REPO["Repository<br/>JPA"]
    end

    subgraph Storage["저장소"]
        direction LR
        DB[("MySQL · MariaDB")] ~~~ REDIS[("Redis")] ~~~ FILES[("업로드 파일")]
    end

    subgraph External["외부 서비스"]
        direction LR
        OAUTH["DataGSM · Google<br/>OAuth"] ~~~ GH["GitHub API"] ~~~ AI["OpenAI"] ~~~ DC["Discord Bot"] ~~~ PUSH["Web Push"]
    end

    WEB -->|REST| Server
    Server --> Storage
    Server --> External
```

- 계층마다 역할을 나눕니다. Controller는 요청·응답만, Service는 비즈니스 로직만, Repository는 DB 접근만 맡습니다.
- 실패는 도메인별 예외(`XxxException extends ResponseStatusException`)로 던지고, 외부 API 실패는 502·503으로 응답합니다.

<br>

## 🗂️ 프로젝트 구조

```
src/main/java/com/example/gifserverv2
├── domain                  # 도메인별로 controller · service · repository · entity · dto · exception
│   ├── auth                # DataGSM · Google 로그인, 토큰
│   ├── user · student      # 사용자, 마이페이지, 학생 명단
│   ├── project             # 프로젝트 · 팀 · 팀원
│   ├── engagement          # 좋아요 · 댓글
│   ├── form                # 양식 · 제출
│   ├── score               # 점수 영역 · 평가 항목 · 채점 · 성적 공지
│   ├── notice · inquiry    # 공지 · 문의
│   ├── retrospect          # 프로젝트 회고
│   ├── retrospective       # 개인 회고록
│   ├── assessment          # 역량검사 (roadmaking · catchase · ranking)
│   ├── coin · item         # 코인 · GitHub 커밋 보상 · Thyn 아이템
│   ├── ai                  # AI 요약 · 번역 · 회고 도우미
│   └── push                # Web Push · 앱 내 알림
└── global                  # 여러 도메인이 함께 쓰는 것
    ├── config              # 설정, SchemaPatchRunner
    ├── security            # SecurityConfig, 토큰 필터, 역할
    ├── exception           # GlobalExceptionHandler
    └── file · ai · discord · i18n
```

<br>

## 🛠️ 기술 스택

| 분류 | 기술 |
|---|---|
| **Language · Framework** | Java 21, Spring Boot 3.4.3, Gradle |
| **Persistence** | Spring Data JPA (Hibernate), MySQL · MariaDB, Redis |
| **Auth** | Spring Security, DataGSM OAuth SDK, Google OAuth, 자체 토큰 인증 |
| **External** | OpenAI API, GitHub API, Discord (JDA), Web Push (VAPID) |
| **Docs · Validation** | Springdoc OpenAPI (Swagger UI), Bean Validation |
| **Test** | JUnit 5, `@DataJpaTest` + H2 |
| **Infra / CI·CD** | Docker Compose, GitHub Actions, Discord 알림 |

<br>

## 🚀 시작하기

### 요구 사항

- JDK 21
- MySQL 또는 MariaDB
- Redis (기본 `localhost:6379`)

### 설치 및 실행

```bash
git clone https://github.com/VOID-GSM/GIF_SERVER.git
cd GIF_SERVER

./gradlew build -x test
./gradlew bootRun
```

기본 포트는 `8080`입니다. 서버를 켠 뒤 http://localhost:8080/swagger-ui.html 에서 API 문서를 볼 수 있습니다.

### 환경 변수

필수 값이 없으면 서버가 뜨지 않습니다. Docker로 띄울 때는 같은 값을 `.env`에 넣습니다.

| 변수 | 설명 |
|---|---|
| `DB_HOST` · `DB_DRIVER` · `DB_USER` · `DB_PASSWORD` | DB 접속 정보 (`DB_HOST`는 JDBC URL) |
| `DB_DDL` | Hibernate `ddl-auto` 값 |
| `JWT_SECRET` · `JWT_EXPIRATION` | 토큰 서명 키와 만료 시간 |
| `CORS_ALLOWED_ORIGINS` | 허용할 프론트 주소 |
| `FILE_UPLOAD_DIR` · `FILE_BASE_URL` | 업로드 파일 저장 경로와 공개 URL |
| `VAPID_PUBLIC_KEY` · `VAPID_PRIVATE_KEY` · `VAPID_SUBJECT` | Web Push 키 |

<details>
<summary><b>선택 환경 변수</b></summary>

| 변수 | 설명 |
|---|---|
| `REDIS_HOST` · `REDIS_PORT` · `REDIS_PASSWORD` | Redis 접속 정보 (기본 `localhost:6379`) |
| `DATAGSM_CLIENT_ID` · `DATAGSM_CLIENT_SECRET` · `DATAGSM_REDIRECT_URIS` | DataGSM OAuth |
| `OAUTH_GOOGLE_CLIENT_ID` · `OAUTH_GOOGLE_CLIENT_SECRET` · `OAUTH_GOOGLE_REDIRECT_URIS` | Google OAuth |
| `OAUTH_GITHUB_CLIENT_ID` · `OAUTH_GITHUB_CLIENT_SECRET` | GitHub 연동 (커밋 코인) |
| `OAUTH_STATE_STORE` | OAuth state 저장소 (기본 `memory`) |
| `APP_VOID_EMAILS` · `APP_ADMIN_EMAILS` | Google 로그인 시 관리자로 볼 이메일 |
| `CLIENT_BASE_URL` | 프론트 주소 (알림 링크 등) |
| `OPEN_API_KEY` | OpenAI API 키 (AI 요약 · 번역) |
| `DISCORD_BOT_TOKEN` · `DISCORD_NOTICE_CHANNEL_ID` · `DISCORD_TITLE_PREFIX` | 디스코드 공지 알림 |
| `DISCORD_GRADE1_ROLE_ID` · `DISCORD_GRADE2_ROLE_ID` · `DISCORD_TEACHER_ROLE_ID` | 공지 대상별 멘션 역할 |

</details>

### 그 밖의 명령어

```bash
./gradlew compileJava compileTestJava -q   # 컴파일 확인
./gradlew test --tests "com.example.gifserverv2.domain.item.service.ItemServiceTest"   # 단일 테스트
docker compose up -d --build               # .env를 읽어 8080 포트로 컨테이너 실행
```

> [!NOTE]
> 서비스 테스트는 `@DataJpaTest` + H2로 로컬에서 바로 돌아갑니다.
> `GifServerV2ApplicationTests`는 전체 컨텍스트를 띄우므로 DB 환경 변수가 있어야 합니다.

<br>

## 🔄 배포 흐름

```mermaid
flowchart LR
    F["feature 브랜치"] -->|PR| D["develop"]
    D -->|PR| M["main"]
    F -.->|CI: Gradle 빌드| CI(("✓"))
    D -->|CD| DEV["개발 서버<br/>Docker Compose"]
    M -->|CD| PROD["운영 서버<br/>Docker Compose"]
    DEV & PROD -.-> N["Discord 알림"]
```

- **CI**: 모든 PR과 `develop`·`main` push에서 `./gradlew build -x test`를 돌립니다.
- **CD**: `develop`에 머지되면 개발 서버에, `main`에 머지되면 운영 서버에 SSH로 접속해 `docker compose up -d --build`로 배포합니다.

<br>

## 🤝 기여하기

1. 이슈를 먼저 등록합니다.
2. `develop`에서 `<태그>/#<이슈번호>-<설명>` 브랜치를 만듭니다. (예: `feat/#250-github-push-event-coin`)
3. 커밋 메시지는 `<type>: <한국어 설명> (#<이슈번호>)` 형식으로 씁니다. (예: `fix: 새 브랜치 푸시의 저장소가 404면 그 푸시만 건너뛰기 (#250)`)
4. PR 템플릿을 채워 `develop`으로 PR을 올립니다.

| type | 용도 |
|---|---|
| `feat` | 새로운 기능 |
| `fix` | 버그 수정 |
| `refactor` | 동작 변화 없는 코드 개선 |
| `test` | 테스트 추가·수정 |
| `docs` | 문서 수정 |
| `chore` | 설정, 패키지 등 기타 작업 |

<details>
<summary><b>코드 컨벤션</b></summary>

- 새 기능은 `domain/<도메인>/{controller, service, repository, entity, dto/request, dto/response, exception}` 구조로 둡니다.
- DTO 이름은 `Get` · `Create` · `Patch` · `Delete` 접두어와 `Request` · `Response` 접미어로 짓습니다. (예: `GetLectureRequest`)
- Entity · Repository는 `JpaEntity` · `JpaRepository` 접미어를 붙입니다. 테이블명은 `@Table(name = "snake_case")`로 적습니다.
- 예외는 도메인별 `XxxException`에 정적 팩토리 메서드로 추가합니다. (예: `FormException.notFound()`)
- 새 테이블·컬럼은 `SchemaPatchRunner`에 등록합니다. 운영 DB의 `DB_DDL`이 `update`가 아닐 수 있습니다.
- `bash .claude/scripts/convention-check.sh origin/develop`으로 컨벤션을 검사할 수 있습니다.

</details>

<br>

## 👥 Contributors

<a href="https://github.com/VOID-GSM/GIF_SERVER/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=VOID-GSM/GIF_SERVER" alt="contributors">
</a>

<br>

---

<sub>Made by <a href="https://github.com/VOID-GSM"><img src=".github/assets/void-avatar.png" alt="VOID" width="16" align="center"> VOID</a> · 광주소프트웨어마이스터고등학교</sub>
