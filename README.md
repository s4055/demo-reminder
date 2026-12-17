# demo-reminder

[![CI](https://github.com/s4055/demo-reminder/actions/workflows/ci.yml/badge.svg)](https://github.com/s4055/demo-reminder/actions/workflows/ci.yml)

Apple Reminders의 핵심 사용 경험(리스트, 리마인더, 완료 처리, 스마트 리스트)을 웹에서 재현한 데모 프로젝트입니다.
이메일/비밀번호로 가입·로그인하며, 사용자마다 자기 리스트와 리마인더만 볼 수 있습니다. Spring Boot REST API와 Next.js 프론트엔드로 구성됩니다.

## 주요 기능

- 리스트 생성 / 이름·색상 수정 / 삭제(소속 리마인더 함께 삭제), 사이드바에 미완료 개수 뱃지 표시
- 리마인더 생성 / 수정(제목·메모·마감일시·플래그) / 완료 토글 / 삭제
- 스마트 리스트: 오늘, 예정됨, 전체, 플래그 지정됨, 완료됨
- 모바일 화면에서는 사이드바가 슬라이드 메뉴로 전환
- 회원가입 / 로그인 / 로그아웃 (JWT 액세스 토큰 + 리프레시 토큰 쿠키), 사용자별 데이터 분리

## 기술 스택

| 구분 | 스택 |
|---|---|
| 백엔드 | Java 21, Spring Boot 4, Spring Data JPA, Spring Security, MySQL 8.4(배포는 MariaDB 10.11), Lombok, Actuator·Micrometer(Prometheus) |
| 프론트엔드 | Next.js(App Router), TypeScript, Tailwind CSS, shadcn/ui, TanStack Query, React Hook Form, date-fns |

## 사전 준비

- JDK 21
- Node.js 24 (`frontend/package.json`, `e2e/package.json`의 Volta 설정 기준)
- 공용 MySQL 8.4 (`localhost:3306`, 아래 [MySQL](#mysql-3306) 참고)
- Docker (로컬 Redis 실행과 백엔드 테스트의 Testcontainers에 사용)

## 실행 방법

MySQL을 띄운 뒤 백엔드와 프론트엔드를 각각 실행합니다.

| 구분 | 접속 주소 | 비고 |
|---|---|---|
| 프론트엔드 | http://localhost:3000 | 처음 접속하면 `/login`으로 이동 |
| MySQL | `localhost:3306` | DB `reminder`, 사용자 `reminder`, 비밀번호 `reminder-local-pw` (로컬 전용) |

### MySQL (`:3306`)

이 저장소는 MySQL을 직접 띄우지 않고, PC에서 여러 프로젝트가 함께 쓰는 공용 MySQL(`localhost:3306`)에 DB 이름으로 나눠 접속합니다.
공용 MySQL은 MySQL 8.4, 문자셋 `utf8mb4`(콜레이션 `utf8mb4_0900_ai_ci`), 서버 시간대 UTC로 준비합니다. Docker로 띄운다면 다음과 같습니다.

```yaml
services:
  mysql:
    image: mysql:8.4
    restart: unless-stopped
    command:
      - --character-set-server=utf8mb4
      - --collation-server=utf8mb4_0900_ai_ci
      - --default-time-zone=+00:00
    ports:
      - "3306:3306"
    environment:
      MYSQL_ROOT_PASSWORD: <로컬 전용 root 비밀번호>
    volumes:
      - mysql-shared-data:/var/lib/mysql

volumes:
  mysql-shared-data:
```

공용 MySQL에 `root`로 접속해 앱 DB `reminder`, E2E용 DB `reminder_e2e`와 앱 전용 계정 `reminder`를 한 번 만듭니다.

```sql
CREATE DATABASE reminder CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE reminder_e2e CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'reminder'@'%' IDENTIFIED BY 'reminder-local-pw';
GRANT ALL PRIVILEGES ON reminder.* TO 'reminder'@'%';
GRANT ALL PRIVILEGES ON reminder_e2e.* TO 'reminder'@'%';
```

- `reminder` 계정은 이 프로젝트의 두 DB에만 권한이 있어 공용 MySQL의 다른 DB를 건드리지 않습니다.
- 데이터를 초기화하려면 공용 MySQL 전체가 아니라 이 프로젝트의 DB만 지우고 다시 만듭니다(`DROP DATABASE reminder; CREATE DATABASE reminder ...`). 스키마는 `ddl-auto: update`로 관리하므로, 엔티티 변경이 기존 데이터와 맞지 않아 기동에 실패할 때도 같은 방법으로 초기화합니다.
- 접속 정보는 환경 변수로 바꿀 수 있고, 없으면 위 로컬 기본값을 씁니다. 로컬 기본값에는 다른 곳에서 쓰는 비밀번호를 넣지 않습니다.

| 환경 변수 | 기본값 |
|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/reminder` |
| `DB_USERNAME` | `reminder` |
| `DB_PASSWORD` | `reminder-local-pw` |

### 백엔드 (`:8080`)

```bash
cd backend
./gradlew bootRun        # Windows: gradlew.bat bootRun
```

- 서버 기본 시간대와 관계없이 동작합니다. 시각은 UTC 기준 `Instant`로 저장(`hibernate.jdbc.time_zone: UTC`)·응답하고, "오늘"과 반복 일정은 브라우저가 보내는 시간대로 계산합니다(`-Duser.timezone=UTC`로 실행해도 같은 결과).
- 백엔드 테스트는 로컬 MySQL을 건드리지 않고 Testcontainers로 띄운 MySQL(`mysql:8.4`)을 사용하므로 Docker가 실행 중이어야 합니다. 테스트 JVM 하나에서 컨테이너 하나를 띄워 모든 테스트가 함께 씁니다.
- 인증은 서버 세션 없이 JWT로 합니다. 로그인·회원가입 응답의 액세스 토큰(수명 15분)을 `Authorization: Bearer` 헤더로 보내고,
  리프레시 토큰(수명 14일)은 `refresh_token` 쿠키(`HttpOnly`, `SameSite=Lax`, `Path=/api/auth`)로 받아 `POST /api/auth/refresh`로 액세스 토큰을 재발급합니다.
  회원가입·로그인·재발급·로그아웃을 제외한 모든 API는 유효한 액세스 토큰이 필요합니다.
- 리프레시 토큰은 DB에 SHA-256 해시로만 저장하고 재발급할 때마다 교체합니다. 이미 교체·폐기된 토큰이 다시 쓰이면 탈취로 보고
  해당 사용자의 리프레시 토큰을 모두 폐기하므로 다시 로그인해야 합니다. 만료된 토큰은 로그인과 재발급 때 정리합니다.
- 서명 키는 `app.jwt.secret`(32바이트 이상)이며 로컬 전용 기본값이 있습니다. 운영(`prod` 프로파일)에서는 `JWT_SECRET` 환경 변수가 필수이고,
  리프레시 쿠키에 항상 `Secure`를 붙입니다. 로컬에서 HTTPS로 확인할 때는 `JWT_COOKIE_SECURE=true`로 켤 수 있습니다.
- 로그인 시도 제한: 15분 안에 같은 이메일로 5번, 같은 IP에서 20번 실패하면 15분 동안 로그인을 막고 429와 `Retry-After` 헤더로 응답합니다.
  기준값은 `app.auth.login-attempt`(`max-failures-per-email`, `max-failures-per-ip`, `window`, `lock-duration`)로 바꿀 수 있습니다.
- 로그인 시도 제한의 IP는 로컬에서는 접속한 주소(`getRemoteAddr()`)이고, 운영에서는 신뢰할 프록시(클라우드타입 입구)가 넣어 준 `X-Real-IP`입니다([클라이언트 IP](#클라이언트-ip) 참고).
- 로그인 시도 기록 저장소는 `app.auth.login-attempt.store`(환경 변수 `LOGIN_ATTEMPT_STORE`)로 고릅니다.
  - `memory`(기본값): 서버 메모리에 두므로 Redis 없이 실행되지만, 재시작하면 초기화되고 서버를 여러 대 띄우면 서버끼리 공유하지 않습니다.
  - `redis`: 모든 서버가 같은 Redis(`REDIS_HOST`, `REDIS_PORT`, 기본 `localhost:6379`)에 기록해 실패 횟수와 차단을 공유합니다. 만료는 Redis TTL로 처리합니다.
  - Redis에 연결할 수 없으면 로그인 가용성을 우선해 차단하지 않고(fail-open) ERROR 로그를 남깁니다.
- CORS는 `http://localhost:3000`만 허용하며, 리프레시 토큰 쿠키를 보낼 수 있도록 `allowCredentials`를 켭니다.

### 상태 확인과 메트릭 (management 포트 `:8090`)

Actuator는 앱 포트(`:8080`)와 분리된 management 포트(`MANAGEMENT_PORT`, 기본 `8090`)에서만 응답합니다. 앱 포트의 `/actuator/**`는 404입니다.

| 엔드포인트 | 내용 |
|---|---|
| `GET :8090/actuator/health` | 전체 상태와 구성 요소(`db`, `diskSpace` 등, `store=redis`이면 `redis`)별 상태. 연결 정보 같은 세부 값은 보여 주지 않음 |
| `GET :8090/actuator/health/liveness` | liveness 프로브 |
| `GET :8090/actuator/health/readiness` | readiness 프로브 (DB 포함, Redis는 fail-open이라 제외) |
| `GET :8090/actuator/info` | 애플리케이션 이름과 빌드 버전 |
| `GET :8090/actuator/prometheus` | Prometheus 형식 메트릭 (HTTP 요청 히스토그램, JVM, HikariCP, 프로세스). 모든 메트릭에 `application="reminder"` 태그 |

- 이 세 엔드포인트 외에는 노출하지 않으며(`env`, `beans` 등은 404), 인증 없이 응답합니다. **운영에서는 management 포트를 외부에 열지 않고** 내부 네트워크의 수집기·프로브만 접근하게 한다는 전제입니다.
- Actuator 요청은 요청 로그(`HttpLoggingFilter`)에 남지 않습니다.

인증·보안 메트릭 (모두 카운터이며, 서버를 띄운 직후부터 0으로 노출됩니다):

| 메트릭 (Prometheus 이름) | 태그 | 늘어나는 때 |
|---|---|---|
| `reminder_auth_login_failures_total` | - | 이메일·비밀번호가 맞지 않아 로그인에 실패했을 때 |
| `reminder_auth_login_locks_total` | `scope`(`email`, `ip`) | 로그인 차단이 시작될 때 (서버 여러 대여도 한 번) |
| `reminder_auth_login_rejected_total` | - | 차단 중이라 429로 거부했을 때 |
| `reminder_auth_refresh_reuse_total` | - | 폐기된 리프레시 토큰의 재사용을 감지했을 때 |
| `reminder_auth_login_attempt_store_errors_total` | - | Redis 오류로 차단 확인 없이 로그인을 통과시켰을 때 (fail-open) |

태그에는 이메일, IP 같은 값을 넣지 않습니다.

DB 오류 메트릭 `reminder_db_errors_total`은 처리되지 않아 500으로 응답한 DB 오류를 `type` 태그로 나눠 셉니다(기동 직후부터 0으로 노출).

| `type` | 늘어나는 때 |
|---|---|
| `connection` | DB에 연결하지 못했거나 쓰던 연결이 끊겼을 때 |
| `pool` | 커넥션을 모두 쓰고 있어 획득 시간이 초과됐을 때 |
| `lock` | 데드락이나 락 대기 시간 초과가 났을 때 |
| `query` | 그 밖의 SQL 실행 오류가 났을 때 |

409로 응답하는 중복 저장과 낙관적 락 충돌, 로그인 인증 조회 중 401로 응답하는 DB 오류는 세지 않습니다.

### 모니터링 스택 (Prometheus `:9090`, Grafana `:3001`, Loki `:3100`, Alloy `:12347`)

Prometheus, Grafana, Loki, Alloy는 `docker-compose.yml`의 `monitoring` 프로필로 따로 띄웁니다(Docker 필요). 스택이 없어도 앱, 테스트, E2E는 그대로 동작합니다.

```bash
docker compose --profile monitoring up -d
docker compose --profile monitoring down
```

| 주소 | 내용 |
|---|---|
| http://localhost:9090/targets | 수집 대상. 호스트에서 실행한 백엔드(`host.docker.internal:8090`)를 15초마다 수집하며 `reminder-backend`가 UP이어야 합니다 |
| http://localhost:9090/alerts | 알림 규칙과 상태(inactive, pending, firing) |
| http://localhost:3001 | Grafana. 로그인 없이 보기 권한으로 열리며, `Reminder` 폴더에 대시보드가 있습니다 |
| http://localhost:12347/collect | Alloy `faro.receiver`. 브라우저가 보낸 프론트엔드 이벤트를 받아 Loki에 저장합니다 |
| http://localhost:3100/ready | Loki 준비 상태 |

- 설정은 저장소의 `monitoring/`에서 관리합니다. Prometheus 설정(`prometheus/prometheus.yml`), 알림 규칙(`prometheus/rules/`),
  Grafana 데이터 소스·대시보드 프로비저닝(`grafana/provisioning/`), 대시보드 JSON(`grafana/dashboards/`),
  Alloy 설정(`alloy/config.alloy`), Loki 설정(`loki/loki.yml`)과 Loki 알림 규칙(`loki/rules/fake/`)이 있습니다.
- 프로비저닝한 대시보드는 Grafana 화면에서 저장할 수 없습니다. 바꾸려면 `grafana/dashboards/`의 JSON을 고친 뒤 Grafana를 다시 띄웁니다.
- 백엔드는 호스트에서 실행하므로 Linux에서도 `host.docker.internal`이 동작하도록 `extra_hosts: host-gateway`를 둡니다.
- Grafana는 로컬 확인용 설정(익명 보기 허용)이며, 운영 배포 구성은 범위 밖입니다.

| 대시보드 | 내용 |
|---|---|
| 서비스 상태 | 서버 상태(UP·DOWN), 프론트엔드 오류(JS 오류 수·최근 오류), 백엔드 오류(5xx 수·비율, 응답 시간 p95·p99), DB 오류(연결 실패, 커넥션 풀 획득 실패·사용량, 락 문제, 쿼리 실행 실패) |

대시보드에 없는 메트릭(JVM, 인증·보안, Web Vitals 등)도 계속 수집하며 Grafana Explore나 Prometheus에서 조회할 수 있습니다.

대시보드 위쪽의 `서버` 선택으로 이중화 실행 시 서버별로 볼 수 있습니다(두 번째 서버를 수집하려면 `prometheus.yml`의 대상에 `host.docker.internal:8091`을 더합니다).

#### 알림 규칙

백엔드 규칙은 `monitoring/prometheus/rules/alerts.yml`에 정의하며, 전송 채널(Alertmanager 등)은 연결하지 않습니다. 발생한 알림은 Prometheus `/alerts`와 Grafana의 알림 화면(Alerting → Alert rules)에서 확인합니다.

| 규칙 | 조건 | 심각도 |
|---|---|---|
| `BackendDown` | 백엔드 수집 실패가 1분 이상 | critical |
| `HighServerErrorRate` | 5분간 5xx 응답 비율 5% 초과 | critical |
| `HighLatencyP95` | 10분간 API 응답 시간 p95 1초 초과 | warning |
| `DbConnectionPending` | 커넥션을 기다리는 요청이 5분 이상 계속 | warning |
| `JvmHeapHigh` | 10분간 힙 사용률 90% 초과 | warning |
| `LoginLockSpike` | 10분간 로그인 차단 시작 10회 이상 | warning |
| `RefreshTokenReuseDetected` | 5분 안에 리프레시 토큰 재사용 감지 1회 이상 | warning |
| `LoginAttemptStoreFailOpen` | 5분 안에 로그인 시도 저장소 오류 1회 이상 | critical |

규칙마다 `summary`, `description`에 원인과 확인할 대시보드(대시보드에 없는 메트릭은 Explore에서 볼 메트릭 이름)를 적어 둡니다. 규칙 문법 검사와 단위 테스트(`alerts.test.yml`)는 `promtool`로 실행합니다(CI의 `Monitoring config` job과 같음).

```bash
docker run --rm -v "$PWD/monitoring/prometheus:/etc/prometheus" -w /etc/prometheus --entrypoint promtool prom/prometheus:v3.16.0 check config prometheus.yml
docker run --rm -v "$PWD/monitoring/prometheus:/etc/prometheus" -w /etc/prometheus --entrypoint promtool prom/prometheus:v3.16.0 test rules rules/alerts.test.yml
```

Docker 없이 확인하려면 [Prometheus 릴리스](https://github.com/prometheus/prometheus/releases)의 `promtool`을 받아 `monitoring/prometheus`에서 같은 명령(`promtool check config prometheus.yml` 등)을 실행합니다.

프론트엔드 규칙은 Loki ruler가 평가합니다(`monitoring/loki/rules/fake/alerts.yml`, 인증을 끈 단일 테넌트라 디렉터리 이름이 `fake`입니다).
Grafana 알림 화면에서 데이터 소스 관리 규칙(`Loki`)으로 보이며, Loki의 `http://localhost:3100/prometheus/api/v1/rules`에서도 상태를 확인할 수 있습니다.

| 규칙 | 조건 | 심각도 |
|---|---|---|
| `FrontendErrorSpike` | 5분간 프론트엔드 JS 오류 20건 이상 | warning |

#### 프론트엔드 수집 (Grafana Faro)

프론트엔드는 [Grafana Faro Web SDK](https://grafana.com/oss/faro/)로 화면 오류와 사용자 체감 성능을 Alloy(`:12347`)에 보냅니다.
수집 주소를 설정하지 않으면 SDK를 켜지 않으며 수집 요청도 나가지 않습니다(CI와 E2E는 설정하지 않습니다).

```bash
# frontend/.env.local
NEXT_PUBLIC_FARO_URL=http://localhost:12347/collect
```

`NEXT_PUBLIC_*` 값은 빌드 시점에 들어가므로, 설정을 바꾼 뒤에는 `npm run dev`를 다시 띄우거나 다시 빌드합니다.
앱 이름(`reminder-frontend`)은 `NEXT_PUBLIC_FARO_APP_NAME`, 환경(기본값 `NODE_ENV`)은 `NEXT_PUBLIC_FARO_ENVIRONMENT`로 바꿀 수 있고, 버전은 `package.json`의 `version`을 씁니다.

| 수집 | 제외 |
|---|---|
| JS 오류(처리하지 않은 오류·Promise 거부, 렌더링 중 오류)의 메시지·스택 | 콘솔 로그, 사용자 정보(ID·이메일·이름) |
| Web Vitals(LCP, INP, CLS, FCP, TTFB)와 등급 | 리소스·요청 타이밍, 사용자 행동(클릭 추적), 트레이싱 |
| 세션 ID(브라우저 탭 단위 임의 값), 페이지 경로, 브라우저·OS 이름과 버전 | URL(상대 경로 포함) 쿼리 문자열·`#` 뒤 값, `Bearer`·JWT 형태 토큰, 이메일 형태 값 |

- 제외 항목은 `frontend/src/lib/faro.ts`의 `beforeSend`에서 보내기 전에 지우거나 `[REDACTED]`로 바꿉니다.
- 수집기는 `http://localhost:3000` 출처만 CORS로 허용하고 요청 속도를 제한합니다(초당 50건, 순간 100건).
- 이벤트는 Loki에 `app_name`, `kind`(`exception`, `measurement`, `event`) 라벨과 logfmt 본문으로 저장됩니다. Grafana Explore에서 `{app_name="reminder-frontend", kind="exception"} | logfmt`처럼 조회합니다.

### 서버 이중화 실행 (로그인 시도 기록 공유)

로컬 Redis는 저장소 루트의 `docker-compose.yml`로 띄웁니다(Docker 필요). 이미 `localhost:6379`에서 Redis가 실행 중이면 그대로 사용해도 됩니다.
두 서버는 같은 MySQL에 접속합니다.

```bash
docker compose up -d redis
cd backend && ./gradlew bootJar
LOGIN_ATTEMPT_STORE=redis java -jar build/libs/reminder-0.0.1-SNAPSHOT.jar --server.port=8080
LOGIN_ATTEMPT_STORE=redis java -jar build/libs/reminder-0.0.1-SNAPSHOT.jar --server.port=8081 --management.server.port=8091
```

두 번째 서버는 management 포트가 첫 번째 서버(`:8090`)와 겹치지 않도록 `--management.server.port=8091`로 띄웁니다.

두 서버는 같은 Redis에 실패 횟수와 차단을 기록하므로, 어느 서버로 요청해도 같은 한도가 적용됩니다.
Redis 저장소 테스트(`RedisLoginAttemptStoreTest`)는 Testcontainers로 Redis를 띄우므로 Docker가 없는 환경에서는 건너뜁니다(CI에서는 실행됩니다).

### 프론트엔드 (`:3000`)

```bash
cd frontend
npm install
npm run dev
```

http://localhost:3000 에서 확인할 수 있습니다. 처음에는 `/login`으로 이동하므로 회원가입 후 사용합니다. 백엔드 주소가 다르면 `NEXT_PUBLIC_API_BASE_URL`
환경 변수로 지정합니다(기본값 `http://localhost:8080`).

## 테스트 / 검사

```bash
# 백엔드 테스트 (JUnit 5 + AssertJ, 서비스 계층은 @SpringBootTest 통합 테스트, Docker 필요)
cd backend && ./gradlew test

# 프론트엔드 린트 / 타입 검사 / 프로덕션 빌드
cd frontend && npm run lint && npx tsc --noEmit && npm run build
```

### E2E 테스트 (Playwright)

브라우저로 실제 화면을 조작해 사용자 흐름을 확인합니다. 백엔드·프론트엔드와 분리된 `e2e` 패키지이며, 시나리오는 `e2e/tests/*.spec.ts`에 있습니다.
E2E가 프론트엔드를 띄우므로 `frontend`에서도 `npm install`이 되어 있어야 하고, 공용 MySQL(`localhost:3306`의 `reminder_e2e` DB)이 떠 있어야 합니다.

```bash
cd e2e
npm install                       # 처음 한 번
npx playwright install chromium   # 처음 한 번
npm run typecheck                 # 타입 검사
npm run e2e                       # 전체 실행 (헤드리스)
npm run e2e:essential             # 필수 테스트만
npm run e2e:supplementary         # 보조 테스트만
npm run e2e:ui                    # 디버그용 UI 모드
```

- 테스트는 **필수**(`@essential` 태그)와 **보조**(태그 없음)로 나눕니다. 필수는 실패하면 배포를 멈춰야 하는 동작으로, 서비스를 쓸 수 없게 되거나(로그인, 핵심 CRUD), 데이터가 사라지거나 덮어써지거나(삭제 범위, 동시 편집 충돌), 권한이 새는(공유 멤버 권한) 경우입니다. 그 밖의 안내 문구, 표시, 편의 기능은 보조입니다.

- 서버를 미리 띄우지 않아도 `npm run e2e`가 백엔드(`bootRun`)와 프론트엔드(`npm run dev`)를 띄우고, 끝나면 종료합니다. 이미 떠 있는 서버가 있으면 재사용합니다(CI에서는 항상 새로 띄우고 프론트엔드는 `build` 후 `start`).
- 백엔드는 E2E용 DB `reminder_e2e`(`DB_URL`로 바꿀 수 있음)에 `ddl-auto=create-drop`으로 실행하므로, 실행마다 빈 DB에서 시작하고 로컬 개발 DB `reminder`를 건드리지 않습니다.
  모든 테스트가 같은 IP에서 실행되므로 IP 로그인 시도 한도를 1000으로 높이고(이메일 한도 5회는 그대로), 액세스 토큰 수명을 30초로 줄여 자동 재발급을 거치게 합니다.
  이미 떠 있는 백엔드를 재사용하면 이 설정이 적용되지 않고 개발 DB에 테스트 데이터가 쌓이므로, E2E 전에는 로컬 백엔드를 끄고 실행합니다.
- 브라우저는 Chromium, `ko-KR` 로케일, `Asia/Seoul` 시간대로 고정합니다. 실패하면 스크린샷과 trace를 남기며, 리포트는 `npx playwright show-report`로 봅니다.

### CI

`master`로 향하는 PR과 `master` 푸시마다 GitHub Actions(`.github/workflows/ci.yml`)가 위 검사를 자동으로 실행합니다.

- **Backend test**: JDK 21(Temurin)에서 `./gradlew test`(러너의 Docker로 Testcontainers MySQL 실행), 성공·실패와 관계없이 테스트 리포트(HTML)와 결과(XML)를 아티팩트(`backend-test-report`)로 업로드해 건너뛴 테스트도 확인할 수 있게 함
- **Frontend lint & build**: `package.json`의 Volta Node 버전에서 `npm ci` → `npm run lint` → `npm test` → `npm run build`(타입 검사 포함)
- **E2E essential**: MySQL 서비스 컨테이너(`mysql:8.4`, DB `reminder_e2e`)를 띄우고 `DB_URL`·`DB_USERNAME`·`DB_PASSWORD`를 job 환경 변수로 주입한 뒤, JDK 21과 Node에서 `frontend`·`e2e`의 `npm ci` → `npm run typecheck` → `npx playwright install --with-deps chromium` → `npm run e2e:essential`, 실패하면 리포트와 실패 화면·trace를 아티팩트(`e2e-essential-report`)로 업로드
- **E2E supplementary**: 같은 준비(MySQL 서비스 컨테이너 포함) 후 `npm run e2e:supplementary`, 실패하면 아티팩트(`e2e-supplementary-report`)로 업로드. 두 E2E job은 병렬로 실행되며, 브랜치별로 실행할 job을 고를 수 있도록 나눠 둡니다
- **Backend image**: `backend/Dockerfile`로 이미지를 빌드하고, root가 아닌 사용자로 실행되는지, 필수 환경변수 없이 띄우면 기동에 실패하는지, MariaDB 서비스 컨테이너(`mariadb:10.11.20`)에 붙여 메모리 256MB 제한에서 기동하고 회원가입·로그인·리스트·리마인더·Actuator 요청을 처리한 뒤에도 강제 종료되지 않는지 확인
- **Frontend image**: `frontend/Dockerfile`로 이미지를 빌드하고, root가 아닌 사용자로 실행되는지, `/api` 요청을 백엔드 내부 주소로 넘기는지, 브라우저 코드가 `localhost:8080`을 부르지 않는지, 메모리 256MB 제한에서 기동하는지 확인
- **Deploy backend**: `master` 푸시에서만, 위 job이 모두 통과한 뒤 `backend/`가 바뀌었으면 클라우드타입에 배포([CI 통과 후 배포](#ci-통과-후-배포) 참고). PR에서는 건너뜁니다
- **Deploy frontend**: 같은 조건에서 `frontend/`가 바뀌었으면 클라우드타입에 배포([프론트엔드](#3-프론트엔드-클라우드타입) 참고)

## 배포 (클라우드타입)

프론트엔드, 백엔드, DB를 클라우드타입 무료 플랜에 배포합니다. 저장소를 나누지 않고 서비스마다 폴더를 지정해 배포하며, DB → 백엔드 → 프론트엔드 순서로 하나씩 배포하고 확인합니다.
로컬 실행, 백엔드 테스트, E2E, CI는 배포 설정 없이 지금처럼 MySQL에서 동작합니다.

| 순서 | 서비스 | 플랫폼 | 비고 |
|---|---|---|---|
| 1 | DB | 클라우드타입 MariaDB 10.11 | 로컬·테스트·CI는 MySQL 8.4 유지 |
| 2 | 백엔드 | 클라우드타입 (Dockerfile, 폴더 `backend`) | Phase 51 |
| 3 | 프론트엔드 | 클라우드타입 (Dockerfile, 폴더 `frontend`) | Phase 52 |

무료 플랜 제약
- 카드를 등록해야 무료 리소스를 쓸 수 있습니다.
- 서비스는 매일 한 번 자동으로 중지되고, 중지된 동안에는 쓸 수 없습니다. 무료 리소스는 언제든 재시작될 수 있습니다.
- 서비스 3개가 메모리 1GB를 나눠 씁니다.

DB 비밀번호 같은 비밀 값은 저장소에 두지 않습니다. 앱이 쓰는 비밀 값은 클라우드타입 배포환경 시크릿에, 배포에 쓰는 클라우드타입 API 키만 GitHub Secrets에 넣고, 저장소에는 이름만 적습니다.

### 1. DB (클라우드타입 MariaDB)

클라우드타입 프로젝트에 MariaDB 서비스를 만듭니다. 버전은 무료 플랜에서 고를 수 있는 LTS인 **10.11**로 고정합니다(11.2는 지원이 끝난 단기 버전).

| 항목 | 값 |
|---|---|
| Root Password | 강한 비밀번호 (앱에서는 쓰지 않음) |
| Database Name | `reminder` |
| Username / Password | 앱 전용 계정과 root와 다른 강한 비밀번호 |
| Timezone | `UTC` |
| Config (my.cnf) | 아래 설정 |

```ini
[mysqld]
character-set-server = utf8mb4
collation-server = utf8mb4_uca1400_ai_ci
default-time-zone = '+00:00'
```

- `utf8mb4_uca1400_ai_ci`는 로컬 MySQL의 `utf8mb4_0900_ai_ci`처럼 대소문자·악센트를 구분하지 않는 MariaDB 콜레이션입니다. MariaDB는 `utf8mb4_0900_ai_ci`를 지원하지 않습니다.
- 서비스를 만든 뒤 클라우드타입 터미널에서 설정이 적용됐는지 확인합니다. 값이 다르면 my.cnf를 고치고 재시작합니다.
  터미널 클라이언트는 기본 연결 문자셋이 `utf8mb3`일 수 있어 이모지를 넣으면 `ERROR 1366`이 나므로 `utf8mb4`로 접속합니다(앱의 JDBC 드라이버는 항상 `utf8mb4`).
  ```bash
  mariadb --default-character-set=utf8mb4 -u <앱 계정> -p reminder
  ```
  ```sql
  SELECT VERSION(), @@character_set_server, @@collation_server, @@time_zone;
  SHOW CREATE DATABASE reminder;
  ```
  현재 서비스의 확인 결과는 버전 `10.11.20`, 문자셋 `utf8mb4`, 콜레이션 `utf8mb4_uca1400_ai_ci`, 시간대 `+00:00`이며, `reminder` DB도 같은 문자셋·콜레이션입니다.
- 접속 정보(내부 호스트, 포트, 계정, 비밀번호)는 비밀번호 관리자에 보관합니다. DB는 클라우드타입 내부망에서만 접속하고, 외부 접속은 열지 않습니다.
- 자동 중지 후 데이터 유지: 무료 플랜의 자동 중지 뒤 MariaDB 서비스가 재시작돼도 넣어 둔 데이터가 그대로 남는 것을 확인했습니다. 임시 디스크가 초기화되는 것과 달리 DB 데이터는 유지됩니다.

백엔드는 MariaDB 드라이버(`mariadb-java-client`)로 접속하며, `DB_URL`이 `jdbc:mariadb://`로 시작하면 Hibernate가 MariaDB 방언을 고릅니다. 문자셋은 서버 설정을 따르므로 URL 옵션은 필요 없습니다.
MariaDB 드라이버는 접속 URL에 계정과 비밀번호를 붙여 돌려주므로, 이를 기동 로그에 찍는 Hibernate 접속 정보 로그(`org.hibernate.orm.connections.pooling`)는 `warn`으로 꺼 둡니다.

| 환경 변수 | 값 |
|---|---|
| `DB_URL` | `jdbc:mariadb://<내부 호스트>:<포트>/reminder` |
| `DB_USERNAME` | 앱 전용 계정 |
| `DB_PASSWORD` | 앱 전용 계정 비밀번호 |

#### 로컬 MariaDB로 확인하기

백엔드 테스트(`MariaDbCompatibilityTest`)는 Testcontainers로 클라우드타입과 같은 버전(`mariadb:10.11.20`)을 띄워, MariaDB 드라이버·방언 선택, 테이블 문자셋, 기동 로그에 DB 비밀번호가 남지 않는지를 확인합니다.
화면 흐름은 같은 버전의 MariaDB 컨테이너를 띄우고 E2E를 그 DB로 실행해 확인합니다. 포트는 공용 MySQL과 겹치지 않게 `3307`을 씁니다.

```bash
docker run -d --name reminder-mariadb -p 3307:3306 \
  -e MARIADB_ROOT_PASSWORD=<로컬 전용 root 비밀번호> \
  -e MARIADB_DATABASE=reminder_e2e \
  -e MARIADB_USER=reminder -e MARIADB_PASSWORD=reminder-local-pw \
  mariadb:10.11.20 \
  --character-set-server=utf8mb4 --collation-server=utf8mb4_uca1400_ai_ci --default-time-zone=+00:00

cd e2e
DB_URL=jdbc:mariadb://localhost:3307/reminder_e2e npm run e2e   # PowerShell: $env:DB_URL="jdbc:mariadb://localhost:3307/reminder_e2e"; npm run e2e

docker rm -f reminder-mariadb   # 확인이 끝나면 삭제
```

### 2. 백엔드 (클라우드타입)

백엔드는 `backend/Dockerfile`로 이미지를 만들어 `prod` 프로파일로 실행합니다. 클라우드타입의 push 자동 배포는 쓰지 않고, CI가 모두 통과한 커밋만 GitHub Actions가 배포합니다.

#### 준비 순서

1. 운영용 `JWT_SECRET`을 만듭니다(32바이트 이상, 예: `openssl rand -base64 48`). 로컬 기본값이나 다른 곳에서 쓰는 값을 재사용하지 않습니다.
2. 클라우드타입 **스페이스 설정 → 인증**에서 API 키를 만들고, 저장소 **Settings → Secrets and variables → Actions**에 `CLOUDTYPE_TOKEN`으로 등록합니다.
3. 클라우드타입 배포환경(`main`) **설정 → 시크릿**에 아래 시크릿을 저장합니다.
4. 프로젝트에 **Dockerfile** 템플릿으로 서비스를 만듭니다. Spring Boot 템플릿은 클라우드타입이 직접 빌드하므로 이 저장소의 Dockerfile(JVM 메모리 옵션, 비root 실행)이 쓰이지 않습니다.
   - 서브 디렉토리 `backend`, Port `8080` (management 포트 `8090`은 열지 않음)
5. `master`에 `backend/` 변경이 들어가면 CI 통과 후 자동으로 배포됩니다. 서비스 설정은 워크플로(`.github/workflows/ci.yml`의 `deploy-backend`)가 배포할 때마다 덮어쓰므로, 화면이 아니라 워크플로에서 바꿉니다.

| 환경 변수 | 클라우드타입 시크릿 | 값 |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | (워크플로에 직접) | `prod` (이미지 기본값도 `prod`) |
| `DB_URL` | `db-url` | `jdbc:mariadb://<MariaDB 내부 호스트>:<포트>/reminder` |
| `DB_USERNAME` | `db-username` | 앱 전용 계정 |
| `DB_PASSWORD` | `db-password` | 앱 전용 계정 비밀번호 |
| `JWT_SECRET` | `jwt-secret` | 운영 전용 서명 키 |

| GitHub Secrets | 값 |
|---|---|
| `CLOUDTYPE_TOKEN` | 클라우드타입 API 키 |

#### `prod` 프로파일

`application-prod.yml`은 배포에서만 쓰며, 로컬 실행·테스트·E2E·CI는 이 파일 없이 지금처럼 동작합니다.

- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`은 기본값이 없습니다. 하나라도 없거나 비어 있으면 `Required properties are not set: ...` 메시지로 빠진 이름을 모두 알리고 기동하지 않습니다(`app.required-properties`).
- 리프레시 쿠키 `Secure` 고정, 앱 포트 `8080`, SQL 디버그 로그 끔, 로그인 시도 기록 `memory` 고정(Redis는 배포하지 않음).

#### 이미지와 메모리

- 멀티 스테이지 빌드(JDK로 `bootJar` 후 jar 압축 해제 → `eclipse-temurin:21.0.13_9-jre-noble`로 실행), 비root 사용자 `app`으로 실행합니다.
- 클라우드타입 무료 플랜의 서비스별 최소 메모리가 DB 512MB, 백엔드 256MB, 프론트엔드 256MB라 합계 1GB를 꽉 채웁니다. 백엔드는 **256MB** 안에서 돌아야 합니다.
- 조정 전 이미지는 256MB에서 기동을 마치지 못하고 메모리 초과로 강제 종료되었습니다(DB 로그에 `Aborted connection ... Got an error reading communication packets` 10건). 백엔드가 불러오는 클래스가 약 22,000개라, 힙 밖에서 쓰는 메모리(클래스 메타데이터 등)만 약 200MB였습니다. 살아 있는 힙 데이터는 약 50MB입니다.

256MB에 맞춘 설정은 다음과 같습니다. 모두 배포 전용(`backend/Dockerfile`, `application-prod.yml`)이라 로컬·테스트·E2E에는 영향이 없습니다.

| 설정 | 값 | 이유 |
|---|---|---|
| CDS 아카이브 | 이미지 빌드 때 DB 없이 한 번 기동해 `app.jsa`를 만들고 실행 시 사용(`-XX:SharedArchiveFile`) | 클래스 메타데이터를 파일에서 매핑해 메모리를 줄이고, 기동을 약 33초 → 6초로 단축 |
| `-XX:ArchiveRelocationMode=0` | 진단 옵션(`-XX:+UnlockDiagnosticVMOptions`) | 아카이브를 정해진 주소에 매핑해 익명 메모리로 복사하지 않음(JDK 21 기본값은 매번 재배치) |
| JVM 힙 | 컨테이너 메모리의 32%(`-XX:MaxRAMPercentage=32`, 약 82MB) | 힙이 남는 메모리를 잡아먹지 않게 상한 |
| JIT | C1만 사용(`-XX:TieredStopAtLevel=1`), 코드 캐시 32MB | 컴파일러 메모리와 코드 캐시 축소 |
| 기타 JVM | 스레드 스택 256KB, 다이렉트 버퍼 16MB, `MALLOC_ARENA_MAX=2`, SerialGC, `ExitOnOutOfMemoryError` | 네이티브 메모리 축소, 부족하면 바로 종료해 재시작 |
| Redis | 자동 설정 제외(`spring.autoconfigure.exclude`) | 배포는 메모리 저장소를 쓰므로 Lettuce·Netty·Reactor 클래스 약 1,600개를 불러오지 않음 |
| Tomcat·DB 연결 | 최대 스레드 20, HikariCP 연결 5 | 무료 플랜 트래픽 기준으로 축소 |

- 로컬에서 같은 MariaDB 10.11.20에 메모리 256MB로 제한해 확인했습니다. 기동 직후 약 170MB였습니다. 사용자 6명이 동시에 회원가입·로그인·리스트·리마인더(태그·반복)·공유·완료·스마트 보기·검색·Actuator 조회를 반복했을 때(3회 × 8라운드, 요청 약 23,700건) 최대 약 251MB였고, 실패·강제 종료는 없었습니다. 동시 사용자 12명에서도 최대 246MB였습니다.
- 한도까지 여유가 5~10MB뿐이므로, 의존성을 추가하거나 기능을 늘리면 `Backend image` CI의 256MB 확인과 함께 메모리를 다시 재야 합니다. 컨테이너 안에서 `jcmd` 같은 JVM 도구를 실행하면 그 자체로 한도를 넘을 수 있습니다.

#### CI 통과 후 배포

- `Deploy backend` job은 CI의 다른 job(`needs`)이 모두 통과한 뒤 `master` 푸시에서만 실행됩니다. 하나라도 실패하면 배포하지 않습니다.
- 푸시 전후 커밋 사이에 `backend/` 변경이 없으면 배포 단계를 건너뜁니다.
- CI가 검사한 커밋(`github.sha`)을 배포하므로, CI 도중 들어온 다른 커밋이 대신 배포되지 않습니다.
- 배포 액션(`cloudtype-github-actions/deploy`)은 태그가 아니라 커밋 SHA로 고정합니다.

#### 클라이언트 IP

클라우드타입 입구(프록시)를 거친 요청에서 확인한 헤더 처리는 다음과 같습니다.

| 클라이언트가 보낸 헤더 | 백엔드가 받는 값 |
|---|---|
| `X-Real-IP` | 입구가 실제 클라이언트 IP로 덮어씀 |
| `X-Forwarded-For` | 지워지고 `X-Original-Forwarded-For`로 전달됨 |
| `Forwarded` | 그대로 통과 |

그래서 `prod`에서는 신뢰할 프록시에서 온 요청의 `X-Real-IP`만 클라이언트 IP로 씁니다(`server.forward-headers-strategy: native`, `server.tomcat.remoteip.remote-ip-header: X-Real-IP`). `X-Forwarded-For`와 `Forwarded`는 읽지 않습니다.
신뢰할 프록시는 Tomcat 기본값인 사설망 대역이며 `server.tomcat.remoteip.internal-proxies`로 바꿀 수 있습니다. 로컬에서는 프록시 헤더를 모두 무시하고 접속한 주소를 씁니다.

#### 무료 플랜에서 알아 둘 점

- 매일 자동 중지되면 백엔드도 멈춥니다. 다시 쓰려면 클라우드타입 서비스 화면에서 시작합니다.
- 로그인 시도 기록(`memory`)은 서버 메모리에 있으므로 재시작하면 초기화됩니다.
- 배포 주소에서 확인한 결과: 회원가입 → 로그인 → 토큰 재발급 → 리마인더 저장·조회, 리프레시 쿠키 `Secure; HttpOnly; SameSite=Lax`, 외부에서 `/actuator/**` 404, 서로 다른 IP별 로그인 시도 제한과 위조 헤더로 우회 불가.

### 3. 프론트엔드 (클라우드타입)

프론트엔드는 `frontend/Dockerfile`로 이미지를 만들어 Next.js standalone 서버(`node server.js`)로 실행합니다. 백엔드와 마찬가지로 CI가 모두 통과한 커밋만 GitHub Actions가 배포합니다.

#### 같은 출처 프록시 구조

브라우저는 백엔드 주소를 모르고 프론트엔드 주소의 `/api/*`로만 요청합니다. Next.js가 이 요청을 클라우드타입 내부 주소로 백엔드에 넘깁니다.

```
브라우저 → 클라우드타입 입구 → Next.js (/api/* rewrite) → 백엔드 내부 주소 (http://demo-reminder:8080)
```

- 리프레시 쿠키가 프론트엔드와 같은 출처에 저장되므로 CORS나 서드파티 쿠키 설정이 필요 없습니다.
- 백엔드를 공개 주소로 부르면 입구가 `X-Real-IP`를 프론트엔드 서버 IP로 덮어써 모든 사용자가 같은 IP로 보입니다. 그래서 내부 주소로 부릅니다.
- Next.js rewrite는 들어온 헤더를 그대로 넘기므로, 입구가 넣은 `X-Real-IP`가 백엔드까지 전달됩니다. 프론트엔드는 사설망 대역에서 백엔드로 접속하므로 백엔드의 신뢰할 프록시 설정을 바꾸지 않아도 됩니다. 클라이언트가 보낸 `X-Forwarded-For`·`Forwarded`는 백엔드가 읽지 않습니다([클라이언트 IP](#클라이언트-ip)).
- 백엔드가 멈춰 있으면 rewrite가 500을 돌려주고, 화면은 "서버에 연결하지 못했습니다" 안내와 다시 시도 버튼을 보여 줍니다. 백엔드를 다시 시작한 뒤 다시 시도하면 로그인 상태 그대로 돌아옵니다.
- 로컬과 E2E는 `BACKEND_ORIGIN` 없이 빌드하므로 rewrite가 없고, 지금처럼 `http://localhost:8080`으로 직접 요청합니다.

#### 준비 순서

1. 백엔드가 배포되어 있어야 합니다. 내부 주소는 클라우드타입 규칙대로 "서비스 이름:포트"(`demo-reminder:8080`)입니다.
2. 프로젝트에 **Dockerfile** 템플릿으로 서비스 `demo-reminder-frontend`를 만듭니다. 서브 디렉토리 `frontend`, Port `3000`, Start commands는 비워 둡니다.
3. `master`에 `frontend/` 변경이 들어가면 CI 통과 후 자동으로 배포됩니다. 서비스 설정은 워크플로(`deploy-frontend`, preset `dockerfile-react`)가 배포할 때마다 덮어쓰므로, 화면의 환경변수·빌드 인자는 비워 둡니다. `Deploy frontend`도 `Deploy backend`와 같이 CI의 다른 job이 모두 통과한 `master` 푸시에서만 실행되고, `frontend/` 변경이 없으면 배포 단계를 건너뜁니다.

#### 환경변수

rewrite 주소와 `NEXT_PUBLIC_*` 값은 실행할 때가 아니라 `next build` 때 정해지므로, 실행 환경변수(ENV)가 아니라 빌드 인자(ARG)로 받습니다. 기본값이 배포에 맞춰져 있어 따로 넣지 않아도 됩니다.

| 빌드 인자 | 기본값 | 설명 |
|---|---|---|
| `BACKEND_ORIGIN` | `http://demo-reminder:8080` | `/api/*`를 넘길 백엔드 내부 주소. 백엔드 서비스 이름을 바꾸면 클라우드타입 Build arguments로 덮어씁니다 |
| `NEXT_PUBLIC_API_BASE_URL` | (빈 값) | 빈 값이면 브라우저가 같은 출처(`/api/*`)로 요청합니다. 값이 없을 때(로컬)는 `http://localhost:8080` |

`NEXT_PUBLIC_FARO_URL`은 넣지 않습니다. 배포에서는 Faro를 켜지 않습니다.

#### 이미지와 메모리

- 멀티 스테이지 빌드(`node:24.21.0-alpine`에서 `npm ci` → `next build`(standalone) → 실행 이미지에는 standalone 결과물과 정적 파일만 복사), 비root 사용자 `node`로 실행합니다.
- 로컬에서 메모리를 256MB로 제한하고 회원가입·로그인·목록 화면을 쓴 뒤 약 45MB를 썼습니다. 서비스별 배정은 DB 512MB, 백엔드 256MB, 프론트엔드 256MB입니다(클라우드타입 무료 플랜 최소값, 합계 1GB).

#### 무료 플랜에서 알아 둘 점

- 매일 자동 중지되면 세 서비스가 모두 멈춥니다. 클라우드타입 서비스 화면에서 DB → 백엔드 → 프론트엔드 순서로 시작합니다.
- 프론트엔드만 떠 있고 백엔드가 멈춰 있으면 화면에 "서버에 연결하지 못했습니다"가 보입니다. 백엔드를 시작한 뒤 다시 시도를 누르면 됩니다.

#### 배포 주소에서 확인한 결과

- 프론트엔드 주소에서 회원가입 → 리마인더 등록 → 새로고침 후 로그인 유지, 다른 계정에 리스트 공유(공유받은 계정의 사이드바에 표시, 양쪽에서 서로 추가한 항목이 보임), 매주 월·수 반복 리마인더 완료 시 다음 회차(월 → 수, 같은 현지 시각) 생성.
- 클라이언트 IP: 프론트엔드 주소로 `X-Real-IP`·`X-Forwarded-For`·`X-Original-Forwarded-For`·`Forwarded`를 매번 바꿔 로그인에 20번 실패하자 21번째에 `429`가 나왔고, 이어서 백엔드 공개 주소로 보낸 요청도 바로 `429`였습니다. 위조 헤더로 우회할 수 없고, 프론트엔드를 거친 요청도 프론트엔드 서버가 아닌 실제 클라이언트 IP로 판별됩니다.
- 배포된 화면에서 Faro 요청이 나가지 않습니다.
- DB 512MB, 백엔드 256MB, 프론트엔드 256MB(합계 1GB)로 세 서비스가 함께 동작합니다.
- CI 실패 커밋 차단: `frontend/Dockerfile`에 `RUN false`를 넣은 커밋(#106)을 `master`에 머지하자 `Frontend image`가 실패하고 `Deploy frontend`가 건너뛰어져, 클라우드타입 프론트엔드는 이전 버전 그대로였습니다. 확인 후 되돌렸습니다(#107).

## API 명세

`backend/openapi.yml`(OpenAPI 3.0)에 정리되어 있습니다.

| Method | Path | 설명 |
|---|---|---|
| GET | `/api/lists` | 리스트 전체 조회(미완료 리마인더 개수 포함) |
| POST | `/api/lists` | 리스트 생성 |
| PUT | `/api/lists/{id}` | 리스트 이름/색상 수정 |
| DELETE | `/api/lists/{id}` | 리스트 삭제(소속 리마인더 함께 삭제) |
| GET | `/api/reminders?listId=` | 리마인더 조회(리스트별 필터 선택) |
| GET | `/api/reminders/smart/{view}` | 스마트 뷰 조회(`today`, `scheduled`, `all`, `flagged`, `completed`) |
| POST | `/api/reminders` | 리마인더 생성 |
| PUT | `/api/reminders/{id}` | 리마인더 수정 |
| PATCH | `/api/reminders/{id}/complete` | 완료 토글 |
| PATCH | `/api/reminders/{id}/flag` | 플래그 토글 |
| DELETE | `/api/reminders/{id}` | 리마인더 삭제 |

## 문서

- `spec.md` — 요구사항(PRD)
- `plan.md` — Phase별 개발 계획
- `tasks.md` — Phase별 체크리스트
- `CLAUDE.md` — 코딩 관례
