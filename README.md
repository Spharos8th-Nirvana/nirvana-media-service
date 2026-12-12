# nirvana-media-service

## 서비스 개요

- 목적: 미디어 서비스. 파일 자체만 관리합니다. 프론트가 S3에 올린 파일의 정보 저장, 메타데이터 조회, 연결 가능 여부 확인, 붙음·빠짐 상태 변경, 미사용 파일 정리를 맡습니다.
- 담당자 / 백업 리뷰어: @xoxxi / <!-- 확정 후 기입 -->
- 업로드 URL 발급과 S3 업로드는 프론트(Next.js 서버)가 합니다. 이 서비스는 S3에 접속하지 않습니다(키·권한 없음).
- 소유 데이터와 운영 책임: `nirvana_media` 스키마. 파일이 어느 글·사찰·프로그램에 어떤 순서로 붙었는지는 각 도메인 서비스의 연결 테이블(`postMedia`, `templeMedia`, `programMedia` 등)이 관리합니다(UUID 참조, FK 없음).
- API 문서: [Swagger UI](http://localhost:8085/swagger-ui/index.html) (local 프로필)
- 기본 포트 / 헬스체크: `8085` / `GET /actuator/health`

| 항목 | 값 |
| --- | --- |
| Gradle 프로젝트 | `nirvana-media-service` |
| Java 패키지 | `com.nirvana.media` |
| 시작 클래스 | `MediaServiceApplication` |
| `spring.application.name` | `media-service` → Config Repo `media-service*.yml` |

## 로컬 실행

- 사전 요구사항은 JDK 21입니다.
- macOS와 Linux: `./gradlew bootRun`
- Windows PowerShell: `.\gradlew.bat bootRun`
- Windows Git Bash: `./gradlew bootRun`
- 기본 local 프로필은 Config Server 없이 시작하며 Swagger UI를 활성화합니다.
- 다른 프로필에서는 API 문서와 Swagger UI가 기본으로 비활성화됩니다.

### 내부 인증 시크릿 (`INTERNAL_TOKEN_SECRET`)

- 게이트웨이가 `X-Internal-Token`에 넣는 값과 **같은 값**을 32자 이상으로 넣습니다. 없거나 32자 미만이면 앱이 시작하지 않습니다.
- 로컬: `.env`에 넣고(커밋 금지) 환경변수로 불러 실행합니다. 예: `set -a; source .env; set +a; ./gradlew bootRun`
- 서버: env 파일(`/home/ubuntu/env/media.env`)에 넣습니다.
- 테스트는 `InternalAuthTestSupport`의 가짜 값을 씁니다.

### 로컬 DB (MySQL)

local 프로필은 `localhost:13309`의 `nirvana_media` 스키마에 접속합니다. 아래 값은 로컬 전용 기본값입니다.

1. MySQL 컨테이너를 실행합니다.

   ```bash
   docker run -d --name media-mysql -p 13309:3306 \
     -e MYSQL_ROOT_PASSWORD=root \
     -e MYSQL_DATABASE=nirvana_media \
     -e MYSQL_USER=media -e MYSQL_PASSWORD=media \
     mysql:8.0 --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci
   ```

2. 스키마 DDL(`nirvana-app/db/schema/03_media.sql`)을 적용합니다. `<schema-dir>`은 DDL 폴더 경로입니다.

   ```bash
   docker exec -i media-mysql mysql -umedia -pmedia nirvana_media < <schema-dir>/03_media.sql
   ```

3. `./gradlew bootRun` 후 `GET /actuator/health`의 `db`가 `UP`인지 확인합니다.

- 접속 정보는 환경변수 `DB_HOST`, `DB_PORT`, `DB_USERNAME`, `DB_PASSWORD`로 바꿀 수 있습니다.
- JPA `ddl-auto`는 `validate`입니다. 테이블은 DDL로 만들고 애플리케이션이 생성하지 않습니다.
- DDL 컬럼이 camelCase라 Entity 필드 이름이 그대로 컬럼 이름이 됩니다(`PhysicalNamingStrategyStandardImpl`).

### Config Server 사용

- `SPRING_PROFILES_ACTIVE=config-server`로 설정합니다.
- 로컬 Swagger UI와 로컬 DB도 함께 사용하려면 `local,config-server`로 설정합니다.
- `CONFIG_SERVER_URL` 기본값은 `http://localhost:8888`입니다.
- config-server 프로필에서는 Config Server가 떠 있어야 시작합니다. 기본 local 프로필은 Config Server 없이 시작합니다.

## 빌드·테스트

macOS, Linux, Windows Git Bash:

```bash
./gradlew build
```

Windows PowerShell:

```powershell
.\gradlew.bat build
```

JAR만 빌드하려면 bootJar를 사용합니다.
현재 기본 CI는 develop·main 대상 PR에서 bootJar를 실행합니다.
build에 포함된 테스트 실행과 CI의 실제 검사 범위는 구분해서 확인하세요.

## 패키지 구조

```
com.nirvana.media
├── global/   # 여러 도메인이 같이 쓰는 코드: 공통 응답·예외, 요청자 정보, 공통 Entity 기반, 설정
└── domain/   # 도메인별 코드
    └── media/
```

새 코드는 그 코드가 다루는 테이블을 맡은 도메인 패키지에 둡니다.
여러 도메인이 같이 쓰는 코드만 `global`에 둡니다.

| 패키지 | 맡는 테이블 | 요구사항 |
| --- | --- | --- |
| `media` | media | MED-UPL, MED-GET, MED-ATT, MED-DEL, MED-INT, MED-NFR |

`package-info.java`에 맡는 일과 요구사항 ID 범위가 적혀 있습니다.

### 도메인 패키지 안의 계층

도메인 패키지 안은 계층별 하위 패키지로 나눕니다. 예: `domain/media/service/MediaService.java`

| 하위 패키지 | 두는 것 |
| --- | --- |
| `controller` | HTTP 요청·응답 처리, 요청 DTO 검증 |
| `service` | 비즈니스 로직, 권한 검증, 트랜잭션 |
| `repository` | Entity 조회·저장 (DB 접근) |
| `entity` | Entity와 도메인 상태 규칙, 상태 enum |
| `dto` | API 요청·응답 객체 |
| `event` | Kafka 메시지 수신(Listener)과 메시지 객체 |

- 호출 방향은 `controller → service → repository`입니다. Controller가 Repository를 직접 부르지 않습니다.
- 하위 패키지는 미리 만들지 않습니다. 그 계층의 첫 클래스를 만들 때 생깁니다.
- `outboxEvents`, `processedEvents`는 도메인이 아니라 Kafka 연동용 테이블이라 `global/kafka` 아래에 둡니다. (`ProcessedEvent`가 있습니다)

### 공통 Entity 기반 (`global/entity`)

| 클래스 | 컬럼 | 채우는 방법 |
| --- | --- | --- |
| `BaseTimeEntity` | `createdAt`, `updatedAt` | JPA Auditing이 저장·수정할 때 자동으로 채웁니다(`JpaAuditingConfig`). |
| `BaseAuditEntity` | 위 두 컬럼 + `createdBy`, `updatedBy` | Entity가 `recordCreator(uuid)`, `recordModifier(uuid)`로 직접 넘깁니다. |

- `createdBy`, `updatedBy`에는 요청 본문의 값이 아니라 인증된 요청자나 이벤트 행위자의 UUID를 넘깁니다(MED-UPL-05).
- `updatedBy`는 한 번도 바뀌지 않은 행에서 `NULL`입니다.

### 공통 응답과 오류 (`global/response`, `global/exception`)

- 일반 JSON API는 `ApiResponse<T>`(`success`, `data`, `error`)로 응답합니다. (MED-NFR-05)
- 예상 가능한 업무 오류는 `BusinessException(ErrorCode)`로 던집니다. `GlobalExceptionHandler`가 `error.code`·`message`·`traceId`로 바꿉니다.
- 요청 DTO `@Valid` 검증 실패는 400 `VALIDATION_FAILED`와 필드별 `error.details`로 응답합니다.
- `traceId`는 Micrometer Tracing(W3C `traceparent`)의 Trace ID이고, 구할 수 없으면 `null`입니다. 성공 응답에는 넣지 않습니다.

### 요청자 정보 (`global/auth`)

- Gateway가 JWT를 검증한 뒤 넣어 준 `X-User-Id`(계정 UUID), `X-Account-Type`(`USER`, `OPERATOR`, `ADMIN`)을 읽습니다.
- 공통 내부 인증 필터(`InternalAuthFilter`, nirvana-internal-auth-filter)가 먼저 `X-Internal-Token`을 확인합니다.
  - 세 헤더가 모두 없으면 비로그인으로 통과합니다.
  - `/internal/**` 서비스 간 호출은 인증하지 않습니다(팀 결정 34). 헤더 없이 부르면 통과하고, 틀린 토큰을 붙이면 401입니다.
  - 시크릿이 없거나 다름, 신원 헤더가 하나만 있거나 형식이 틀리면 401 `INVALID_INTERNAL_TOKEN`입니다.
  - `/actuator/**`, `/v3/api-docs/**`, `/swagger-ui/**`는 검사하지 않습니다.
- 컨트롤러에서 `@LoginAccount CurrentAccount account`로 받습니다. 헤더가 없으면 401 `UNAUTHORIZED`입니다. 비로그인도 받는 API는 `@LoginAccount(required = false)`로 받고, 비로그인이면 `null`입니다.
- 계정 유형을 제한하는 API는 컨트롤러나 메서드에 `@RequireAccountType(AccountType.ADMIN)`처럼 붙입니다. 유형이 다르면 Service 호출 전에 403 `FORBIDDEN`입니다.
- 업로드한 사람(`createdBy`)에는 요청 본문의 값이 아니라 `CurrentAccount.accountId()`를 넘깁니다. (MED-UPL-05)
- local 프로필의 Swagger UI에서는 Authorize 버튼으로 `X-Internal-Token`(로컬 `INTERNAL_TOKEN_SECRET` 값), `X-User-Id`, `X-Account-Type`을 넣고 호출합니다.

## API

| 메서드 | 경로 | 권한 | 성공 | 요구사항 |
| --- | --- | --- | --- | --- |
| `POST` | `/api/v1/media` | 로그인한 모든 계정 (ADMIN은 공지 이미지) | 201 | MED-UPL-01 ~ MED-UPL-05 |
| `GET` | `/api/v1/admin/media/{mediaUuid}` | ADMIN | 200 | MED-GET-02 |
| `POST` | `/internal/v1/media/attachability-checks` | 내부 서비스 | 200 | MED-GET-04, MED-GET-05, MED-INT-01 |

### 파일 정보 저장

업로드 흐름은 아래와 같습니다. 이 서비스는 S3와 대조(존재·크기 확인)하지 않고, 받은 값의 형식만 검사합니다.

1. 프론트(Next.js 서버)가 uuid를 새로 만들고 업로드 URL을 발급해 S3에 `media/{uuid}.{jpg|png|webp}`로 올립니다.
2. 올린 뒤 이 API로 파일 정보를 보냅니다. 파일은 `TEMP`로 저장됩니다.
3. 글·사찰 등을 저장할 때 도메인 서비스가 연결 가능 여부를 확인하고, 저장 후 `MediaAttached`로 `ATTACHED`가 됩니다.

- 헤더: `X-User-Id`(계정 UUID), `X-Account-Type`(`USER` 또는 `OPERATOR`). Gateway가 넣어 줍니다.
- 요청: `files` 1~10개.

  ```json
  {
    "files": [
      {
        "storageKey": "media/a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d.jpg",
        "originalFileName": "a.jpg",
        "mimeType": "image/jpeg",
        "fileSize": 12345
      }
    ]
  }
  ```

| 필드 | 규칙 |
| --- | --- |
| `storageKey` | `media/{UUID}.{확장자}`. UUID는 소문자 36자 표준 형식. 확장자는 `mimeType`과 맞아야 합니다(`image/jpeg` → `jpg`, `image/png` → `png`, `image/webp` → `webp`). 같은 요청 안에서 중복 불가 |
| `originalFileName` | 1~255자. 주소에는 넣지 않습니다(MED-NFR-03) |
| `mimeType` | `image/jpeg`, `image/png`, `image/webp` |
| `fileSize` | 1바이트 ~ 10MB(10,485,760바이트) |

- `storageKey`의 uuid가 파일 uuid(`mediaUuid`)가 됩니다. 커뮤니티는 본문 이미지 주소에서 이 uuid를 뽑습니다.
- `mediaUrl`은 `media.cdn-base-url` + `storageKey`, `createdBy`는 헤더의 요청자입니다(MED-UPL-04, MED-UPL-05).
- 응답(201): 요청 순서대로 `mediaUuid`, `mediaUrl`, `status`(`TEMP`).

  ```json
  {
    "success": true,
    "data": [
      {
        "mediaUuid": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
        "mediaUrl": "https://cdn.nirvana.com/media/a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d.jpg",
        "status": "TEMP"
      }
    ],
    "error": null
  }
  ```

- 오류
  - 입력값 검증 실패 400 `VALIDATION_FAILED`(+`details`). 예: `files[0].storageKey`, `files[0].extensionMatchingMimeType`, `files[0].mimeTypeAllowed`, `files[0].fileSize`, `storageKeysUnique`
  - 인증 헤더 없음 401 `UNAUTHORIZED`
  - 내부 시크릿 없음·불일치, 인증 헤더 형식 오류 401 `INVALID_INTERNAL_TOKEN`
  - 같은 uuid가 남의 파일·다른 경로·삭제된 파일이면 409 `MEDIA_ALREADY_EXISTS`. 이때 요청의 파일은 하나도 저장하지 않습니다
- 다시 보내기: 본인이 같은 경로로 이미 저장한 파일은 오류 없이 저장된 값을 돌려줍니다(201). 응답을 못 받았거나 5xx면 같은 값으로 다시 보내면 됩니다

| 설정 키 | 의미 | 기본값 |
| --- | --- | --- |
| `media.cdn-base-url` | 공개 이미지 주소의 앞부분(끝의 `/` 포함). 환경변수 `MEDIA_CDN_BASE_URL` | `https://cdn.nirvana.com/` (local도 같음) |

### 관리자 파일 정보 조회

- 관리자 화면이 운영자 가입 증빙 파일(`FILE`) 등을 볼 때 부릅니다. 관리자 Next 서버가 응답의 `storageKey`로 S3 보기 URL을 서명합니다. 이 서비스는 S3에 접근하지 않습니다.
- 헤더: `X-User-Id`, `X-Account-Type`(`ADMIN`). Gateway가 넣어 줍니다.
- `IMAGE`·`FILE` 모두 조회합니다. `FILE`은 공개 주소가 없어 `mediaUrl`이 `null`입니다.
- 응답(200):

  ```json
  {
    "success": true,
    "data": {
      "mediaUuid": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
      "mediaType": "FILE",
      "mimeType": "application/pdf",
      "originalFileName": "사업자등록증.pdf",
      "fileSize": 204800,
      "storageKey": "documents/a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d.pdf",
      "mediaUrl": null,
      "status": "ATTACHED",
      "createdBy": "6f1c2d3e-4b5a-4c6d-8e7f-9a0b1c2d3e4f",
      "createdAt": "2026-12-12T01:02:03"
    },
    "error": null
  }
  ```

- 오류
  - `mediaUuid` 형식 오류 400 `INVALID_REQUEST`
  - 인증 헤더 없음 401 `UNAUTHORIZED`, 내부 시크릿 없음·불일치 401 `INVALID_INTERNAL_TOKEN`
  - ADMIN이 아님 403 `FORBIDDEN`
  - 없거나 삭제 표시된 파일 404 `MEDIA_NOT_FOUND`

## 내부 API

서버끼리만 부르는 API는 `/internal/v1`로 시작합니다. `/internal`은 Gateway에 열지 않습니다.
서비스 간 호출은 `X-Internal-Token`, `X-User-Id`, `X-Account-Type` 헤더 없이 부릅니다(팀 결정 34). 틀린 토큰을 붙이면 401 `INVALID_INTERNAL_TOKEN`입니다.

### 연결 가능 여부 확인

- 커뮤니티·사찰·프로그램·Passport가 파일이 들어간 저장을 하기 전에 부릅니다. 미디어 서비스가 응답하지 않으면 새 파일이 들어간 저장은 거절합니다(MED-INT-01).
- 글을 수정할 때는 연결 테이블과 비교해 새로 추가한 파일만 보냅니다(MED-GET-05).
- 요청: `userUuid`(필수), `mediaUuids` 1~50개(null·중복 불가).

  ```json
  { "userUuid": "6f1c...", "mediaUuids": ["a1b2...", "c3d4..."] }
  ```

- 파일들을 한 번의 쿼리로 읽고, 요청 순서대로 파일마다 아래 순서로 확인합니다. 처음 걸린 이유를 `reason`에 넣습니다.
  1. 없거나 삭제됨, 비공개 파일(`FILE`): `MEDIA_NOT_FOUND`
  2. `userUuid`가 올린 파일이 아님: `MEDIA_NOT_OWNED`
  3. `ATTACHED`(이미 다른 곳에 연결됨): `MEDIA_ALREADY_ATTACHED`
  4. `TEMP`: 통과
- 응답(200): 하나라도 실패하면 `attachable`은 `false`입니다. 파일 상태는 바꾸지 않습니다(연결은 `MediaAttached` 이벤트로 합니다).

  ```json
  {
    "success": true,
    "data": {
      "attachable": false,
      "results": [
        { "mediaUuid": "a1b2...", "attachable": true, "reason": null },
        { "mediaUuid": "c3d4...", "attachable": false, "reason": "MEDIA_NOT_OWNED" }
      ]
    },
    "error": null
  }
  ```

- 오류: 입력값 검증 실패(빈 목록, 51개 이상, 중복, `userUuid` 없음) 400 `VALIDATION_FAILED`(+`details`).

## 이벤트 수신 (Kafka)

커뮤니티·사찰·프로그램·Passport가 연결 테이블을 저장한 뒤 보내는 이벤트를 받아 파일 상태를 바꿉니다. (MED-INT-02)
발행하는 쪽은 연결 테이블 저장과 같은 트랜잭션에 Outbox로 기록한 뒤 보냅니다.

| 항목 | 값 |
| --- | --- |
| 토픽 | `nirvana.media.media-lifecycle` (환경변수 `MEDIA_LIFECYCLE_TOPIC`). 파티션 3개, 보존 7일 |
| Kafka 키 | `ownerType:ownerUuid` (예: `POST:11111111-2222-4333-8444-555555555555`). 같은 대상의 이벤트가 순서대로 처리되게 합니다. payload의 `ownerType`, `ownerUuid`와 같아야 합니다 |
| 값 | JSON 문자열 (UTF-8) |
| 소비 그룹 | `nirvana-media` (환경변수 `MEDIA_KAFKA_GROUP_ID`) |
| DLT | `nirvana.dlt.nirvana-media` (환경변수 `MEDIA_LIFECYCLE_DLT_TOPIC`). 파티션 3개, 보존 14일. 원본과 같은 파티션 번호로 보냅니다 |
| 토픽 생성 | 앱이 뜰 때 원본·DLT 토픽이 없으면 만듭니다. 복제 수는 환경변수 `KAFKA_REPLICATION_FACTOR`(기본 1, local 프로필 3). 공용 서버는 env 파일에 `KAFKA_REPLICATION_FACTOR=3`을 넣습니다 |
| 이벤트 종류 | `MediaAttached`(파일을 붙음으로), `MediaDetached`(파일에 삭제 표시) |

### 메시지 형식

팀 공통 봉투(auth `EventEnvelope`와 같은 구조) 안에 `payload`가 들어 있습니다.

```json
{
  "eventId": "0b6f7a3e-2c1d-4e5f-8a9b-1c2d3e4f5a6b",
  "eventType": "MediaAttached",
  "schemaVersion": 1,
  "occurredAt": "2026-12-05T03:10:00Z",
  "producer": "community-service",
  "traceparent": null,
  "payload": {
    "mediaUuids": ["a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d", "c3d4e5f6-a7b8-4c9d-8e0f-1a2b3c4d5e6f"],
    "ownerType": "POST",
    "ownerUuid": "11111111-2222-4333-8444-555555555555",
    "actorUuid": "66666666-7777-4888-9999-000000000000",
    "actorType": "USER"
  }
}
```

| 필드 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| `eventId` | UUID 문자열 | 예 | 이벤트마다 새로 만듭니다. 다시 보낼 때는 같은 값을 씁니다(중복 처리 방지 키) |
| `eventType` | 문자열 | 예 | `MediaAttached` 또는 `MediaDetached` (대소문자 구분) |
| `schemaVersion` | 숫자 | 예 | `1`만 받습니다 |
| `occurredAt` | ISO 8601 UTC 문자열 | 예 | 저장한 시각. 예: `2026-12-05T03:10:00Z` |
| `producer` | 문자열 | 아니요 | 보낸 서비스. 예: `community-service` |
| `traceparent` | 문자열 | 아니요 | W3C Trace Context. `null` 가능 |
| `payload` | 객체 | 예 | 아래 필드를 담습니다 |
| `payload.mediaUuids` | UUID 문자열 배열 | 예 | 1개 이상, `null` 원소 불가. 글 수정이면 `MediaAttached`에는 새로 붙인 파일만, `MediaDetached`에는 빠진 파일만 넣습니다 |
| `payload.ownerType` | 문자열 | 예 | 연결 대상 종류. `POST`(후기 포함), `TEMPLE`, `PROGRAM` 중 하나 |
| `payload.ownerUuid` | UUID 문자열 | 예 | 연결 대상(글·사찰 등)의 UUID |
| `payload.actorUuid` | UUID 문자열 | 예 | 저장한 계정. 파일의 `updatedBy`에 남습니다 |
| `payload.actorType` | 문자열 | 예 | `USER`, `OPERATOR`, `ADMIN` 중 하나. `TEMPLE`, `PROGRAM`이면 `OPERATOR` 또는 `ADMIN`만 |

- 모르는 필드가 더 있어도 무시하고 처리합니다.

### 처리 규칙 (`MediaAttached`, `MediaDetached`)

1. 형식 오류면 재시도 없이 DLT로 보내고 warn 로그를 남깁니다.
   - 값이 없거나 JSON이 아님(UUID 형식 오류, 모르는 `ownerType`·`actorType` 포함)
   - 봉투 필수값이 없거나 `schemaVersion`이 `1`이 아님
   - `MediaAttached`·`MediaDetached`인데 `payload` 필수값이 없음
   - `TEMPLE`, `PROGRAM`인데 `actorType`이 `USER`임
   - 레코드 키가 없거나 `{ownerType}:{ownerUuid}`와 다름
2. `eventType`이 `MediaAttached`, `MediaDetached`가 아니면 info 로그를 남기고 무시합니다(커밋).
3. 아래를 한 트랜잭션에서 합니다.
   1. `processedEvents`에 `eventId`가 있으면 아무것도 하지 않습니다(같은 이벤트 두 번 → 결과 같음, MED-ATT-03).
   2. `processedEvents`에 `eventId`, `eventType`을 기록합니다. 같은 `eventId`가 동시에 처리되면 늦은 쪽은 키 중복으로 롤백되고 조용히 끝납니다.
   3. `mediaUuids`의 파일을 한 번에 읽고 파일마다 `TEMP` → `ATTACHED`로 바꿉니다(MED-ATT-01). 이미 `ATTACHED`면 그대로 둡니다.
   4. 붙일 수 없는 파일은 error 로그(`eventId`, `mediaUuid`, 이유)를 남기고 그 파일만 건너뜁니다. 나머지 파일은 붙입니다(MED-ATT-02).
      - 없는 파일, 삭제된 파일, 비공개 파일(`FILE`): `MEDIA_NOT_FOUND`
   5. `MediaDetached`면 3번 대신 파일마다 `deleted = true`, `updatedBy` = `actorUuid`로 바꿉니다(MED-DEL-01). 상태(`TEMP`/`ATTACHED`)는 그대로 둡니다.
      - 없는 파일, 비공개 파일(`FILE`)은 error 로그(`MEDIA_NOT_FOUND`)를 남기고 건너뜁니다. 이미 삭제된 파일은 그대로 둡니다.
      - S3 파일은 지우지 않습니다. 삭제 표시 7일 뒤 삭제 배치(MED-DEL-03)가 지웁니다.
4. 그 밖의 오류(DB 장애 등)는 1초부터 2배씩, 최대 60초 간격으로 누적 10분 동안 다시 시도합니다. 그래도 실패하면 DLT로 보내고 error 로그를 남깁니다(MED-NFR-04).
5. 로그에는 `eventId`, `eventType`, 토픽, 파티션, 오프셋만 남기고 메시지 내용은 남기지 않습니다.
6. DLT 메시지는 원인을 고친 뒤 원본 토픽으로 다시 보내면 됩니다. 같은 `eventId`는 한 번만 처리되므로 안전합니다.

### 로컬 Kafka

- local 프로필은 `localhost:9092,localhost:9094,localhost:9096`에 접속합니다(환경변수 `KAFKA_BOOTSTRAP_SERVERS`). 그 밖의 프로필은 `KAFKA_BOOTSTRAP_SERVERS`(기본 `localhost:9092`)를 씁니다. aws 프로필도 수신이 켜져 있으니 서버 env 파일(`/home/ubuntu/env/media.env`)에 `KAFKA_BOOTSTRAP_SERVERS`를 넣어야 합니다.
- 토픽은 앱이 뜰 때 만들어지므로 따로 만들지 않아도 됩니다. 이미 있는 토픽은 설정을 바꾸지 않습니다.
- local 프로필의 복제 수 기본값은 3입니다. 로컬 Kafka가 브로커 3대에 `min.insync.replicas=2`라 복제 수 1이면 발행이 실패합니다.
- 손으로 보내 보기: 키와 값을 `|`로 나눠 한 줄에 씁니다.

  ```bash
  echo 'POST:11111111-2222-4333-8444-555555555555|{"eventId":"0b6f7a3e-2c1d-4e5f-8a9b-1c2d3e4f5a6b","eventType":"MediaAttached","schemaVersion":1,"occurredAt":"2026-12-05T03:10:00Z","producer":"community-service","traceparent":null,"payload":{"mediaUuids":["<TEMP 파일 uuid>"],"ownerType":"POST","ownerUuid":"11111111-2222-4333-8444-555555555555","actorUuid":"66666666-7777-4888-9999-000000000000","actorType":"USER"}}' \
    | docker exec -i msa-kafka-1 /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka-1:19092 \
      --topic nirvana.media.media-lifecycle --property parse.key=true --property key.separator='|'
  ```

## 운영자 가입 증빙 파일 (Kafka 수신·발행)

사찰 운영자 가입 증빙 파일 정보를 Auth에게 받아 비공개로 저장하고 결과를 Auth에 보냅니다. (#51)
S3 업로드는 Next가 `documents/{uuid}.{pdf|jpg|png}`로 하고, 이 서비스는 받은 값만 검증합니다(S3와 대조하지 않음).

| 항목 | 수신 | 발행 |
| --- | --- | --- |
| 토픽 | `nirvana.auth.operator-document-registration-requested` (환경변수 `OPERATOR_DOCUMENT_REQUESTED_TOPIC`). Auth 소유라 이 앱이 만들지 않습니다 | `nirvana.media.operator-document-registration-result` (환경변수 `OPERATOR_DOCUMENT_RESULT_TOPIC`) |
| 이벤트 | `OperatorDocumentRegistrationRequested` | `OperatorDocumentRegistered`, `OperatorDocumentRegistrationFailed` |
| Kafka 키 | `applicationUuid` (payload와 같아야 함) | `applicationUuid` |
| 기타 | 소비 그룹·DLT는 `media-lifecycle`과 같습니다 | 같은 트랜잭션에 `outboxEvents`로 기록하고 발송기가 보냅니다(`aggregateType` = `OPERATOR_APPLICATION`) |

수신 payload (봉투는 위 `media-lifecycle`과 같은 팀 공통 봉투):

```json
{
  "applicationUuid": "11111111-2222-4333-8444-555555555555",
  "operatorUuid": "66666666-7777-4888-9999-000000000000",
  "documents": [
    { "storageKey": "documents/a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d.pdf", "originalFileName": "사업자등록증.pdf",
      "mimeType": "application/pdf", "fileSize": 123456 }
  ]
}
```

발행 payload:

```json
{ "applicationUuid": "…", "operatorUuid": "…", "fileUuids": ["a1b2c3d4-…"] }
{ "applicationUuid": "…", "operatorUuid": "…", "reasonCode": "INVALID_DOCUMENT" }
```

처리 규칙:

1. 형식 오류는 DLT로 보냅니다: 값이 없거나 JSON이 아님, 봉투 필수값 없음·`schemaVersion` ≠ 1, `applicationUuid`·`operatorUuid`·`documents` 또는 파일의 네 필드가 없음, 레코드 키가 `applicationUuid`와 다름. 다른 `eventType`은 무시합니다.
2. `processedEvents`로 같은 `eventId`를 한 번만 처리합니다.
3. 아래 규칙을 하나라도 어기면 아무것도 저장하지 않고 `OperatorDocumentRegistrationFailed`(`INVALID_DOCUMENT`)를 보냅니다.
   - `documents` 1~5개, 같은 `storageKey` 중복 불가
   - `storageKey` = `documents/{소문자 uuid}.{pdf|jpg|png}`, `mimeType`이 확장자와 맞음(`application/pdf`, `image/jpeg`, `image/png`)
   - `fileSize` 1바이트~10MB, `originalFileName` 1~255자
4. `storageKey`의 uuid가 남의 파일이거나 다른 경로의 파일과 겹치면 저장하지 않고 `MEDIA_ALREADY_EXISTS`로 실패를 보냅니다.
5. 통과하면 파일마다 `media` 행을 `mediaType` = `FILE`, `mediaUrl` = NULL, `status` = `ATTACHED`, `createdBy` = `operatorUuid`로 저장하고 `OperatorDocumentRegistered`(`fileUuids`는 요청 순서)를 보냅니다.
6. 같은 운영자·같은 경로로 이미 저장돼 있으면 다시 저장하지 않고 `OperatorDocumentRegistered`를 다시 보냅니다.
7. 비공개 파일(`FILE`)은 연결 가능 여부 확인과 `MediaAttached`·`MediaDetached`에서 없는 파일(`MEDIA_NOT_FOUND`)로 봅니다. 파일 정보 저장 API에서 같은 uuid를 보내면 409 `MEDIA_ALREADY_EXISTS`입니다.

- DB: `media.mediaUrl`은 NULL을 허용해야 합니다. 로컬 DB는 `ALTER TABLE media MODIFY mediaUrl VARCHAR(500) NULL;`을 적용합니다.

## 개발 규칙

개발과 기여 방법은 [CONTRIBUTING.md](CONTRIBUTING.md)를 참고하세요.

## 공통 내부 인증 패키지

Gradle과 Docker 빌드는 `com.nirvana:nirvana-internal-auth-filter:0.1.1`을 GitHub Packages에서 받습니다. Actions의 `NIRVANA_PACKAGES_USER` 변수와 `NIRVANA_PACKAGES_TOKEN` Secret을 사용합니다. 로컬 빌드에서도 같은 이름의 환경변수를 사용합니다.

실행 환경에는 Gateway와 같은 32자 이상의 `INTERNAL_TOKEN_SECRET`을 설정합니다. 서비스 간 `/internal/**` 요청은 헤더 없이 부릅니다. `/internal`은 Gateway에 열지 않습니다(팀 결정 34).
