# CLAUDE.md

이 저장소에서 작업할 때 지켜야 할 코딩 관례입니다.

## 프로젝트 구조

- `spec.md` — 요구사항(PRD), `plan.md` — Phase별 개발 계획, `tasks.md` — Phase별 체크리스트.
- 기능 범위나 다음 작업을 특정하지 않고 요청받으면, 임의로 범위를 정하지 말고 `tasks.md`에서 현재 Phase의 다음 미완료 항목을 확인한다. 작업 완료 후에는 `tasks.md`의 체크박스를 갱신한다.

## 작업 방식

- 기능 검증은 백엔드(`:8080`)와 프론트엔드(`:3000`) 서버를 직접 실행한 뒤 직접 테스트하고, 확인한 항목만 `tasks.md`의 완료 항목으로 갱신한다. 화면 검증에는 `e2e`의 `npm run e2e` 결과를 쓸 수 있다(두 서버를 띄우고 끝나면 종료한다).
- 기능 검증이 완료되면 백엔드(`:8080`)와 프론트엔드(`:3000`) 서버를 종료한다.
- 코드를 설명하는 주석을 작성하지 말고 클린코드로 작성한다.
- 들여쓰기, 줄 끝 공백, 파일 끝 줄바꿈은 루트 `.editorconfig`를 따른다.
- Java import는 IntelliJ 기본 배치로 둔다: 그 밖의 import(알파벳순) → 빈 줄 → `javax.*`, `java.*` → 빈 줄 → static import. 와일드카드 import는 쓰지 않는다.
- PR 제목과 설명은 한글로 작성한다.
- 커밋과 푸시는 자동으로 하지 않는다. 사용자가 요청할 때만 한다.

## frontend 하위 - 프론트엔드(Next.js) 관례

### 테스트

- `lib/`와 `hooks/`의 로직을 추가하거나 바꿀 때는 이를 검증하는 Vitest 테스트를 같은 작업 안에서 함께 작성한다.
- 테스트 파일은 대상 파일 옆에 `*.test.ts`로 두고, `npm test`로 실행한다. 기본 환경은 `node`이며, `window`/`localStorage`가 필요한 파일만 `// @vitest-environment jsdom`으로 지정한다.
- 테스트 이름은 영어(camelCase)로 작성한다.
- 사용자 흐름이 바뀌는 화면 변경은 해당 E2E 시나리오(`e2e/tests/`)를 같은 작업 안에서 함께 갱신한다.

### 프론트엔드 수집 데이터(Faro)

- Faro 설정은 `lib/faro.ts`에만 두고 `src/instrumentation-client.ts`에서 초기화한다. `NEXT_PUBLIC_FARO_URL`이 없으면 SDK를 켜지 않는다(CI·E2E는 설정하지 않는다).
- 수집 데이터에 사용자 정보(ID, 이메일, 이름)와 토큰을 넣지 않는다. `user`를 설정하지 않고 콘솔 수집을 켜지 않으며, `beforeSend`에서 URL 쿼리 문자열과 `Bearer`·JWT·이메일 형태 값을 지운다.
- 계측(오류, Web Vitals, 세션)이나 지우는 값을 바꾸면 `lib/faro.test.ts`를 같은 작업 안에서 함께 갱신하고, 수집·제외 항목이 바뀌면 `README.md`의 표도 고친다.

## e2e 하위 - E2E 테스트(Playwright) 관례

- 백엔드·프론트엔드와 분리된 별도 패키지다. 시나리오는 `e2e/tests/*.spec.ts`, 공통 헬퍼는 `e2e/tests/support/`에 두고, `e2e`에서 `npm run e2e`로 실행한다.
- 앱 코드(`frontend/src`, `backend`)를 import하지 않고, 화면 조작과 HTTP API로만 검증한다.
- 테스트 이름은 영어(camelCase)로 작성하며 `대상_조건_결과` 형태로 써도 된다.
- 실패하면 배포를 멈춰야 하는 테스트(서비스 사용 불가, 데이터 손실·덮어쓰기, 권한 누출)에는 `{ tag: "@essential" }`을 붙이고, 그 밖의 안내 문구·표시·편의 기능 테스트는 태그 없이 보조로 둔다. 필수는 `npm run e2e:essential`, 보조는 `npm run e2e:supplementary`로 따로 실행하며 CI도 job을 나눠 실행한다.
- 타입 검사는 `npm run typecheck`로 한다.

## backend 하위 - 백엔드(Spring Boot) 관례

### 엔티티

- 필드는 생성자 또는 의도가 드러나는 도메인 메서드를 통해서만 변경한다.
- 도메인 규칙 위반은 `domain.common.DomainException`으로 던진다(`GlobalExceptionHandler`가 400으로 변환). 도메인은 `BusinessException`/`ResultCode`에 의존하지 않으며, 서비스는 도메인이 이미 검증하는 규칙을 중복 검사하지 않는다. 일어나면 안 되는 호출(프로그래밍 오류)은 `IllegalStateException` 등 표준 예외로 던져 500으로 드러낸다.
- JPA용 기본 생성자는 `@NoArgsConstructor(access = AccessLevel.PROTECTED)`로 제한해 외부에서 빈 객체를 생성하지 못하게 한다.
- `createdAt`/`updatedAt`은 도메인 코드에서 직접 넣지 않고 Spring Data JPA Auditing이 관리하도록 한다. 엔티티는 공통 상위 클래스 `BaseTimeEntity`(`@MappedSuperclass`, `@EntityListeners(AuditingEntityListener.class)`, `@CreatedDate`/`@LastModifiedDate`)를 상속하고 필드를 개별 선언하지 않으며(`@EnableJpaAuditing`은 `JpaAuditingConfig`에 선언), `createdAt`은 `@Column(updatable = false)`로 수정 불가 처리한다.

### 요청/응답 DTO

- 컨트롤러의 요청/응답 객체는 순수 DTO여야 한다. Lombok getter/setter 클래스가 아니라 불변 Java `record`로 작성한다.
- 모든 API 응답은 `common.ApiResponse`(`resultCode`, `resultMsg`, `data`)로 감싼다. 컨트롤러는 `ApiResponse.success(...)`를 반환하고(본문 없는 경우 `ApiResponse.success()`, 204 대신 200), 오류는 예외를 던져 `GlobalExceptionHandler`가 `ResultCode`로 변환하게 한다.
- 필드가 여러 개인 요청은 서비스에 요청 DTO를 그대로 넘기고, 필드 하나짜리는 값을 직접 넘긴다. 공백 정리나 생략 시 기본값 같은 API 입력 해석은 요청 DTO의 메서드(`strippedTitle()`, `recurrence()` 등)에서 한다.
- 입력 검증 위치: 값 하나의 형식·길이 검증과 문자열→enum 같은 형식 변환은 웹 경계(요청 DTO의 `@Valid`, 컨트롤러 파라미터 제약, 컨트롤러)에서 하고, 여러 값 사이의 관계(예: `from < to`)는 서비스, 도메인 규칙은 도메인에서 검증한다.

### 인증/토큰

- 서버 세션을 쓰지 않는다(`STATELESS`). API 인증은 `security.JwtAuthenticationFilter`가 Bearer 액세스 토큰을 검증해 `AuthenticatedUser(id)`로 설정하고, 서비스는 `CurrentUser`로 현재 사용자를 얻는다. 컨트롤러는 `SecurityContextHolder`나 세션을 직접 다루지 않는다.
- 액세스 토큰에는 사용자 ID(`sub`)만 담고, 권한은 지금처럼 요청마다 DB의 멤버 정보로 확인한다.
- 리프레시 토큰의 발급·회전·폐기는 `RefreshTokenService`가, 쿠키 설정·삭제는 `security.RefreshTokenCookie`가 맡는다. 토큰 원문은 DB와 로그에 남기지 않는다(DB에는 SHA-256 해시, 로그는 `HttpLoggingFilter`가 마스킹).
- 토큰과 관련된 시각은 주입한 `Clock` 기준으로 계산한다.

### 시각 처리

- 시각은 `Instant`로 저장·계산·응답한다(응답은 `Z`가 붙은 ISO-8601). 요청 시각도 오프셋이 있는 값으로 받는다.
- 날짜 경계("오늘")나 반복 일정처럼 현지 시간이 필요한 경우에만 요청이나 엔티티에 담긴 명시적인 `ZoneId`로 변환한다. 서버 기본 시간대(`ZoneId.systemDefault()`, `LocalDateTime.now()`)에 의존하지 않는다.
- 현재 시각은 주입한 `Clock`으로 `Instant.now(clock)`처럼 구한다. JPA Auditing(`createdAt`/`updatedAt`)도 `JpaAuditingConfig`의 `DateTimeProvider`로 같은 `Clock`을 따른다.
- 예외: Redis TTL로 관리하는 만료(로그인 시도 기록 등)는 주입한 `Clock`이 아니라 Redis 서버 시각을 따른다. 이런 만료는 실제 Redis에서 짧은 TTL로 테스트한다.

### 모니터링(Actuator)

- Actuator는 management 포트(`${MANAGEMENT_PORT:8090}`)에서만 노출하고, 앱 포트(`:8080`)에서는 응답하지 않게 둔다. 노출 엔드포인트는 `health`, `info`, `prometheus`로 제한한다.
- 노출 엔드포인트를 늘리거나 health 세부 값(`show-details`)을 보이게 바꿀 때는 보안 검토를 거치고, `ActuatorEndpointsTest`도 같은 작업 안에서 함께 바꾼다.
- 메트릭 이름은 `reminder.<영역>.<대상>` 형태의 점 구분 소문자로 짓는다(Prometheus에서는 `reminder_auth_login_failures_total`처럼 노출된다).
- 메트릭 태그에는 이메일, IP, 사용자 ID, 토큰 같은 민감한 값과, 요청마다 달라져 값이 계속 늘어나는 고유 값을 넣지 않는다. 태그 값은 `scope`(`email`, `ip`)처럼 정해진 몇 개로 제한하고, 경로는 `/api/reminders/{id}` 같은 템플릿으로 남긴다.
- 인증·보안 메트릭은 `security.AuthMetrics`를 통해 서비스·보안 계층에서만 기록한다. 도메인은 Micrometer에 의존하지 않는다. 카운터는 `AuthMetrics` 생성 시점에 미리 등록해 기동 직후부터 0으로 노출한다.

### DB

- DB는 MySQL이다. 접속 정보는 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` 환경변수로 받고, `application.yml`에는 로컬 공용 MySQL(`localhost:3306`)용 기본값만 둔다. 로컬 기본값에는 다른 곳에서 쓰는 비밀번호를 넣지 않는다.
- 로컬 MySQL은 저장소 밖의 공용 MySQL을 DB 이름(`reminder`, `reminder_e2e`)으로 나눠 쓰며, 이 저장소의 `docker-compose.yml`에 MySQL 서비스를 두지 않는다. 로컬 MySQL 설정(계정, 문자셋, 시간대, E2E용 DB)을 바꾸면 `README.md`의 공용 MySQL 준비 방법과 CI의 E2E MySQL 서비스를 함께 맞춘다.
- H2를 다시 들이지 않는다. 백엔드 테스트도 Testcontainers MySQL(`src/test/resources/application.properties`의 `jdbc:tc:mysql`)에서 실행한다.

### API 명세

- API를 추가하거나 변경할 때는 `backend/openapi.yml`도 같은 작업 안에서 함께 갱신한다.

### 테스트

- 기능을 새로 추가하거나 기존 동작을 수정할 때는 이를 검증하는 테스트도 같은 작업 안에서 함께 작성한다.
- 테스트 메서드명은 영어(camelCase)로 작성하고, 사람이 읽을 설명은 `@DisplayName`(한글)으로 표현한다. camelCase 구간을 밑줄로 이어 `대상_조건_결과` 형태(예: `login_withValidCredentials_issuesTokens`)로 써도 된다.
- Service 테스트는 `@SpringBootTest` + `@Transactional`을 이용한 통합 테스트로 작성한다. 예외: 커밋 시점 동작(`noRollbackFor`로 남는 커밋, 커밋 시점 낙관적 락 충돌 등)을 검증하는 테스트는 테스트 트랜잭션 안에서 재현할 수 없으므로 `@Transactional` 없이 작성하고, 만든 데이터는 `@AfterEach`에서 직접 정리한다.

## monitoring 하위 - 모니터링 스택(Prometheus·Grafana) 관례

- 설정은 `monitoring/`에서 관리하고, 스택은 `docker compose --profile monitoring`으로 따로 띄운다. 스택이 없어도 앱, 테스트, E2E는 그대로 동작해야 한다.
- 이미지 버전은 고정한다(`latest` 금지). Prometheus·Alloy·Loki 이미지를 바꾸면 CI의 `Monitoring config` job(과 Prometheus는 `README.md`의 `promtool` 명령)도 함께 바꾼다.
- 프론트엔드 알림 규칙은 Loki ruler 규칙(`loki/rules/fake/alerts.yml`)으로 두고, 바꾸면 Loki에 오류 이벤트를 넣어 발생·미발생을 직접 확인한다. Faro 이벤트 필드(`page_id`, `value_lcp` 등)를 쓰는 대시보드 쿼리는 Alloy 출력 형식이 바뀌면 함께 고친다.
- 알림 규칙(`prometheus/rules/alerts.yml`)을 추가하거나 바꿀 때는 `alerts.test.yml`의 발생·미발생 경계 테스트도 같은 작업 안에서 함께 갱신하고, `promtool check rules`·`test rules`로 확인한다.
- 알림 규칙에는 `severity`(`critical`, `warning`) 라벨과, 원인과 확인할 대시보드를 적은 `summary`, `description`을 단다.
- 대시보드는 `grafana/dashboards/`의 JSON으로 관리한다. 데이터 소스는 uid `prometheus`(프론트엔드는 `loki`)로 참조하고, 메트릭 이름이 바뀌면 대시보드 쿼리와 알림 규칙을 함께 바꾼다.
