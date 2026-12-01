# nirvana-media-service

## 서비스 개요

- 목적: 미디어 서비스. 파일 자체만 관리합니다. 업로드 URL 발급과 완료 확인, 메타데이터 조회, 연결 가능 여부 확인, 붙음·빠짐 상태 변경, 미사용 파일 정리를 맡습니다.
- 담당자 / 백업 리뷰어: @xoxxi / <!-- 확정 후 기입 -->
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

### 로컬 S3 (LocalStack)

local 프로필은 실제 S3 대신 `http://localhost:4566`의 LocalStack에 접속합니다. 코드는 실제 S3와 같고(AWS SDK v2) 주소만 다릅니다.
접속 키 `test`/`test`는 LocalStack이 받는 로컬 기본값이며 비밀값이 아닙니다.

1. LocalStack 컨테이너를 실행합니다.

   ```bash
   docker run -d --name media-localstack -p 4566:4566 \
     -e SERVICES=s3 \
     -e S3_SKIP_SIGNATURE_VALIDATION=0 \
     localstack/localstack:4.14.0
   ```

   - `S3_SKIP_SIGNATURE_VALIDATION=0`: 실제 S3처럼 서명을 검사합니다. 업로드 URL에 서명한 형식·크기와 다르게 올리면 403으로 거절됩니다.
   - 이미지 태그는 계정 토큰 없이 시작되는 것을 확인한 `4.14.0`으로 고정합니다. 최신 버전(`latest` 등)은 LocalStack 계정 토큰을 요구할 수 있습니다.
   - 컨테이너를 지우면 버킷과 파일도 사라집니다. 다시 만들면 2번부터 합니다.

2. 버킷을 만듭니다. 컨테이너 안의 `awslocal`을 쓰므로 AWS CLI를 따로 설치하지 않아도 됩니다.

   ```bash
   docker exec media-localstack awslocal s3 mb s3://nirvana-media --region ap-northeast-2
   docker exec media-localstack awslocal s3 ls
   ```

3. (선택) 업로드 URL로 직접 올려 봅니다. `<upload-url>`은 앱이 발급한 Presigned PUT URL입니다. 발급할 때 정한 Content-Type과 파일 크기가 같아야 합니다.

   ```bash
   curl -X PUT -H "Content-Type: image/png" --data-binary @sample.png "<upload-url>"
   docker exec media-localstack awslocal s3 ls s3://nirvana-media --recursive
   ```

| 설정 키 | 의미 | local 값 | 그 밖의 프로필 |
| --- | --- | --- | --- |
| `media.s3.bucket` | 버킷 이름 | `nirvana-media` | 환경변수 `MEDIA_S3_BUCKET` (필수) |
| `media.s3.region` | 리전 | `ap-northeast-2` | 환경변수 `AWS_REGION`, 기본 `ap-northeast-2` |
| `media.s3.endpoint` | S3 주소 | `http://localhost:4566` | 비움 → 실제 AWS S3 |
| `media.s3.path-style-access` | 버킷 이름을 주소 경로에 넣기 | `true` | `false` |
| `media.s3.access-key`, `secret-key` | 고정 접속 키 | `test` / `test` | 비움 → AWS 기본 자격 증명 체인(IAM Role 등) |
| `media.s3.presign-duration` | 업로드 URL 유효기간 (MED-NFR-02) | `10m` | `10m` |

- local의 버킷 이름과 주소는 환경변수 `MEDIA_S3_BUCKET`, `MEDIA_S3_ENDPOINT`로 바꿀 수 있습니다.
- 실제 S3로 옮길 때는 코드를 바꾸지 않고 `endpoint`, `path-style-access`, 접속 키를 비우고 버킷 이름만 넣습니다. 접속 키는 저장소에 커밋하지 않습니다.
- 실제 S3는 LocalStack과 달리 버킷 공개 차단·CORS·IAM 권한 설정이 필요합니다. 붙일 때 업로드 흐름을 한 번 더 확인합니다. (MED-NFR-01)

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
- 컨트롤러에서 `@CurrentRequester Requester requester`로 받습니다. 헤더가 없거나 형식이 틀리면 401 `UNAUTHORIZED`입니다.
- ADMIN만 부를 수 있는 API는 컨트롤러나 메서드에 `@AdminOnly`를 붙입니다. ADMIN이 아니면 Service 호출 전에 403 `FORBIDDEN`입니다.
- 업로드한 사람(`createdBy`)에는 요청 본문의 값이 아니라 `Requester`의 UUID를 넘깁니다. (MED-UPL-05)
- local 프로필의 Swagger UI에서는 Authorize 버튼으로 두 헤더를 넣고 호출합니다.

### 파일 저장소 (`global/storage`)

- 파일 저장소(S3) 연동은 `MediaStorage` 인터페이스로 씁니다. 구현은 `S3MediaStorage` 하나이고, 로컬(LocalStack)과 운영(실제 S3)은 설정만 다릅니다.
- `createUploadUrl(storageKey, contentType, contentLength)`: Presigned PUT URL과 만료 시각을 돌려줍니다. Content-Type과 크기를 서명에 넣어 다르게 올리면 저장소가 403으로 거절합니다. (MED-UPL-01, MED-NFR-02)
- `findObject(storageKey)`: 올라온 파일의 크기·Content-Type을 읽습니다. 파일이 없으면 `Optional.empty()`입니다. (MED-UPL-06)
- `deleteObject(storageKey)`: 파일을 지웁니다. 이미 없어도 오류가 아닙니다. (MED-DEL-02, MED-DEL-03)

## API

| 메서드 | 경로 | 권한 | 성공 | 요구사항 |
| --- | --- | --- | --- | --- |
| `POST` | `/api/v1/media/upload-urls` | USER, OPERATOR | 201 | MED-UPL-01 ~ MED-UPL-05 |
| `POST` | `/api/v1/media/{mediaUuid}/complete` | USER, OPERATOR | 200 | MED-UPL-03, MED-UPL-06, MED-NFR-02 |
| `POST` | `/internal/v1/media/attachability-checks` | 내부 서비스 | 200 | MED-GET-04, MED-GET-05, MED-INT-01 |

### 업로드 URL 발급

- 요청: `files` 1~10개. 파일마다 `mimeType`(`image/jpeg`, `image/png`, `image/webp`), `originalFileName`(255자 이하), `fileSize`(1바이트 ~ 10MB).
- 파일마다 `media` 행을 `UPLOADING`으로 만들고 업로드 URL을 발급합니다. 응답은 요청 순서대로 `mediaUuid`, `mediaUrl`, `uploadUrl`, `expiresAt`입니다.
- 저장 경로는 `media/{uuid}.{jpg|png|webp}`, `mediaUrl`은 `media.cdn-base-url` + 저장 경로입니다. 원래 파일명은 주소에 넣지 않습니다.
- 클라이언트는 `expiresAt` 전에 `uploadUrl`로 발급 요청과 같은 Content-Type·크기의 파일을 PUT 합니다. 다르면 저장소가 403으로 거절합니다.
- 오류: 입력값 검증 실패 400 `VALIDATION_FAILED`(+`details`), 인증 헤더 없음 401 `UNAUTHORIZED`, ADMIN 403 `FORBIDDEN`.

| 설정 키 | 의미 | 기본값 |
| --- | --- | --- |
| `media.cdn-base-url` | 공개 이미지 주소의 앞부분(끝의 `/` 포함). 환경변수 `MEDIA_CDN_BASE_URL` | `https://cdn.nirvana.com/` |

- local 프로필은 CDN이 없어 LocalStack 버킷 주소(`http://localhost:4566/nirvana-media/`)를 씁니다. 발급받은 `mediaUrl`로 올린 이미지를 브라우저에서 바로 열 수 있습니다.

### 업로드 완료 확인

- `uploadUrl`로 PUT 한 뒤 호출합니다. 요청 본문은 없습니다.
- 저장소에 파일이 있는지, 발급 요청과 Content-Type·크기가 같은지 확인하고 `UPLOADING`을 `TEMP`로 바꿉니다. 응답은 `mediaUuid`, `mediaUrl`, `status`(`TEMP`)입니다.
- `TEMP`가 되어야 글·사찰 등에 붙일 수 있습니다(MED-GET-04).
- 확인 순서와 오류
  1. 없거나 삭제된 파일: 404 `MEDIA_NOT_FOUND`
  2. 남이 올린 파일: 403 `MEDIA_NOT_OWNED`
  3. 이미 완료된 파일(`TEMP`·`ATTACHED`): S3를 다시 보지 않고 200과 현재 상태. 응답을 못 받아 다시 보내도 같은 결과입니다
  4. 저장소에 파일이 없음: 409 `MEDIA_NOT_UPLOADED`
  5. 형식이 다름: 400 `MEDIA_TYPE_NOT_ALLOWED`, 크기가 다름: 400 `MEDIA_SIZE_MISMATCH`
- 그 밖에 인증 헤더 없음 401 `UNAUTHORIZED`, ADMIN 403 `FORBIDDEN`입니다.
- 실패해도 저장소 파일은 지우지 않고 행도 `UPLOADING` 그대로 둡니다. 남은 파일은 정리 배치가 지웁니다(MED-DEL-02).
- S3 확인(네트워크 요청) 동안에는 DB 트랜잭션을 열지 않고, 상태 변경만 짧은 트랜잭션(`MediaWriter`)에서 행을 잠근 채 합니다. 같은 파일을 동시에 완료해도 상태는 한 번만 바뀌고, 나머지 요청도 200입니다.

## 내부 API

서버끼리만 부르는 API는 `/internal/v1`로 시작합니다. `/internal`은 Gateway에 열지 않습니다.
Gateway 인증 헤더(`X-User-Id`, `X-Account-Type`)를 쓰지 않으며, 서비스 간 인증은 팀이 정한 뒤 붙입니다.

### 연결 가능 여부 확인

- 커뮤니티·사찰·프로그램·Passport가 파일이 들어간 저장을 하기 전에 부릅니다. 미디어 서비스가 응답하지 않으면 새 파일이 들어간 저장은 거절합니다(MED-INT-01).
- 글을 수정할 때는 연결 테이블과 비교해 새로 추가한 파일만 보냅니다(MED-GET-05).
- 요청: `userUuid`(필수), `mediaUuids` 1~50개(null·중복 불가).

  ```json
  { "userUuid": "6f1c...", "mediaUuids": ["a1b2...", "c3d4..."] }
  ```

- 파일들을 한 번의 쿼리로 읽고, 요청 순서대로 파일마다 아래 순서로 확인합니다. 처음 걸린 이유를 `reason`에 넣습니다.
  1. 없거나 삭제됨: `MEDIA_NOT_FOUND`
  2. `userUuid`가 올린 파일이 아님: `MEDIA_NOT_OWNED`
  3. `UPLOADING`(업로드 완료 확인 전): `MEDIA_NOT_UPLOADED`
  4. `ATTACHED`(이미 다른 곳에 연결됨): `MEDIA_ALREADY_ATTACHED`
  5. `TEMP`: 통과. 업로드 완료 확인에서 S3를 확인했으므로 다시 보지 않습니다.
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
| 토픽 | `media-lifecycle` (환경변수 `MEDIA_LIFECYCLE_TOPIC`) |
| Kafka 키 | `ownerType:ownerUuid` (예: `POST:11111111-2222-4333-8444-555555555555`). 같은 대상의 이벤트가 순서대로 처리되게 합니다 |
| 값 | JSON 문자열 (UTF-8) |
| 소비 그룹 | `nirvana-media` (환경변수 `MEDIA_KAFKA_GROUP_ID`) |
| 이벤트 종류 | `MediaAttached`(지금 처리), `MediaDetached`(다음 작업. 지금은 로그만 남기고 무시) |

### 메시지 형식

```json
{
  "eventId": "0b6f7a3e-2c1d-4e5f-8a9b-1c2d3e4f5a6b",
  "eventType": "MediaAttached",
  "mediaUuids": ["a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d", "c3d4e5f6-a7b8-4c9d-8e0f-1a2b3c4d5e6f"],
  "ownerType": "POST",
  "ownerUuid": "11111111-2222-4333-8444-555555555555",
  "actorUuid": "66666666-7777-4888-9999-000000000000",
  "occurredAt": "2026-11-30T12:00:00Z"
}
```

| 필드 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| `eventId` | UUID 문자열 | 예 | 이벤트마다 새로 만듭니다. 다시 보낼 때는 같은 값을 씁니다(중복 처리 방지 키) |
| `eventType` | 문자열 | 예 | `MediaAttached` 또는 `MediaDetached` (대소문자 구분) |
| `mediaUuids` | UUID 문자열 배열 | 예 | 1개 이상, `null` 원소 불가. 글 수정이면 새로 붙인 파일만 넣습니다 |
| `ownerType` | 문자열 | 예 | 연결 대상 종류. 예: `POST`, `TEMPLE`, `PROGRAM`, `STAMP` |
| `ownerUuid` | UUID 문자열 | 예 | 연결 대상(글·사찰 등)의 UUID |
| `actorUuid` | UUID 문자열 | 예 | 저장한 사용자. 파일의 `updatedBy`에 남습니다 |
| `occurredAt` | ISO 8601 UTC 문자열 | 예 | 저장한 시각. 예: `2026-11-30T12:00:00Z` |

- 모르는 필드가 더 있어도 무시하고 처리합니다.

### 처리 규칙 (`MediaAttached`)

1. JSON 형식이 틀리거나(UUID 형식 오류 포함) 필수값이 없으면 warn 로그(토픽·파티션·오프셋만)를 남기고 버립니다. 재시도하지 않습니다.
2. `eventType`이 `MediaAttached`가 아니면 info 로그를 남기고 무시합니다.
3. 아래를 한 트랜잭션에서 합니다.
   1. `processedEvents`에 `eventId`가 있으면 아무것도 하지 않습니다(같은 이벤트 두 번 → 결과 같음, MED-ATT-03).
   2. `processedEvents`에 `eventId`, `eventType`을 기록합니다. 같은 `eventId`가 동시에 처리되면 늦은 쪽은 키 중복으로 롤백되고 조용히 끝납니다.
   3. `mediaUuids`의 파일을 한 번에 읽고 파일마다 `TEMP` → `ATTACHED`로 바꿉니다(MED-ATT-01). 이미 `ATTACHED`면 그대로 둡니다.
   4. 붙일 수 없는 파일은 error 로그(`eventId`, `mediaUuid`, 이유)를 남기고 그 파일만 건너뜁니다. 나머지 파일은 붙입니다(MED-ATT-02).
      - 없는 파일, 삭제된 파일: `MEDIA_NOT_FOUND`
      - 업로드 완료 확인 전(`UPLOADING`): `MEDIA_NOT_UPLOADED`
4. 그 밖의 오류(DB 장애 등)는 예외를 던져 spring-kafka 기본 재시도(10번 시도 후 로그 남기고 넘어감)에 맡깁니다. 재시도 정책·DLQ는 아직 없습니다(MED-NFR-04).

### 로컬 Kafka

- local 프로필은 `localhost:9092,localhost:9094,localhost:9096`에 접속합니다(환경변수 `KAFKA_BOOTSTRAP_SERVERS`). 그 밖의 프로필은 `KAFKA_BOOTSTRAP_SERVERS`(기본 `localhost:9092`)를 씁니다. aws 프로필은 서버에 Kafka가 아직 없어 수신을 꺼 두었습니다(`spring.kafka.listener.auto-startup: false`). Kafka를 붙이면 이 줄을 지웁니다.
- 토픽이 없으면 만듭니다.

  ```bash
  docker exec msa-kafka-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-1:19092 \
    --create --if-not-exists --topic media-lifecycle --partitions 3 --replication-factor 3
  ```

- 손으로 보내 보기: 키와 값을 `|`로 나눠 한 줄에 씁니다.

  ```bash
  echo 'POST:11111111-2222-4333-8444-555555555555|{"eventId":"0b6f7a3e-2c1d-4e5f-8a9b-1c2d3e4f5a6b","eventType":"MediaAttached","mediaUuids":["<TEMP 파일 uuid>"],"ownerType":"POST","ownerUuid":"11111111-2222-4333-8444-555555555555","actorUuid":"66666666-7777-4888-9999-000000000000","occurredAt":"2026-11-30T12:00:00Z"}' \
    | docker exec -i msa-kafka-1 /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka-1:19092 \
      --topic media-lifecycle --property parse.key=true --property key.separator='|'
  ```

## 개발 규칙

개발과 기여 방법은 [CONTRIBUTING.md](CONTRIBUTING.md)를 참고하세요.
