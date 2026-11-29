## 실행

```bash
docker compose up -d     # PostgreSQL 5433, Redis 6379
./gradlew bootRun        # http://localhost:8081
```

개발용 계정 (SEED_ENABLED=true, 빈 DB일 때): 교수 `P2026001`, 학생 `202600001`~`202600004`, 관리자 `A0001`, 비밀번호 `1234`.

## 테스트

```bash
./gradlew test
```

Docker가 켜져 있어야 한다. Testcontainers가 PostgreSQL과 Redis를 띄워서 출석 흐름을 동기·비동기 저장 방식 둘 다로 검사한다
(출석, 지각, 중복, 만료, 옆 강의실, 잘못된 토큰, 다른 기기, 마감된 세션, rate limit, 수동 승인, 100명 동시 제출).

## 출석 토큰 (6자리 OTP)

- 출석을 시작하면 세션마다 32바이트 비밀키를 만든다.
- `코드 = HMAC-SHA256(비밀키, 슬롯 번호)`를 6자리 숫자로 줄인다 (HOTP와 같은 방식). 슬롯은 5초.
- 0.5초마다 `/topic/sessions/{id}/token`으로 `{ token, slot, expiresAt }`을 보낸다. 담당 교수만 구독할 수 있다.
- 출석 제출 시 학생이 수강 중인 열린 세션에 대해 현재·직전 슬롯 코드와 비교한다. 열린 세션 목록은 0.5초마다 메모리에 새로 읽어 둔다.

| 응답 code | 조건 |
| --- | --- |
| PRESENT / LATE | 현재·직전 슬롯과 일치, 지각 기준 시간으로 구분 |
| DUPLICATE | 이미 출석함 |
| TOKEN_EXPIRED | 내 세션의 2~13 슬롯 전 코드 |
| SESSION_CLOSED | 10분 안에 끝난 내 세션의 코드 |
| NOT_ENROLLED | 수강하지 않는 다른 열린 세션의 코드 |
| UNREGISTERED_DEVICE | 처음 출석한 기기와 다른 기기 |
| INVALID_TOKEN | 아무것과도 맞지 않음 |

실패도 HTTP 200에 `code`로 돌려준다. 학생당 10초에 10번까지 받고(Redis 카운터), 넘으면 429.

## 출석 저장 방식 (`WRITE_MODE`)

| 값 | 중복 판단 | 저장 |
| --- | --- | --- |
| `async` (기본) | Redis `HSETNX session:{id}:attended` | `stream:attendance`에 넣고 바로 응답, 워커가 200ms마다 최대 500건씩 upsert |
| `sync` | DB upsert 결과 (0행이면 중복) | 요청 스레드에서 바로 저장 |

두 방식 모두 `attendance_records (session_id, user_id)` 유니크 제약과
`ON CONFLICT ... WHERE status = 'ABSENT'`로 Redis가 놓친 중복도 DB에서 막는다.
워커가 저장에 실패하면 스트림에서 지우지 않고 다음 주기에 다시 시도한다. 비교 실험은 `../loadtest/README.md`.

## 대리출석 의심 점수

출석이 맞아도 아래 점수 합이 50 이상이면 상태를 `SUSPICIOUS`로 저장하고, 학생에게는 출석/지각으로 보여준다. 교수가 명단에서 최종 판단한다.

| 규칙 | 점수 | 설정 |
| --- | --- | --- |
| 학교망 밖 IP | 40 | `CAMPUS_CIDRS` (예: `165.246.0.0/16`), 비우면 끔 |
| 최근 1시간 안에 같은 기기로 다른 계정이 출석 | 50 | |
| 같은 세션에 같은 IP로 1분에 N건 넘게 제출 | 30 | `SAME_IP_LIMIT` (기본 30, 0이면 끔) |
| 10분 안에 틀린 신호 5번 이상 | 30 | |

IP는 Caddy가 붙이는 `X-Forwarded-For`로 읽는다 (`server.forward-headers-strategy: native`).

## 실시간 대시보드

1초마다 열린 세션의 변경 번호(`session:{id}:version`)를 보고, 바뀌었으면 `/topic/sessions/{id}/status`로
`{ version, present, late, suspicious, absent, total, pendingRequests }`를 보낸다. 출석 하나마다 보내지 않는다.
서버를 여러 대 띄워도 각 서버가 같은 Redis 값을 보고 자기에게 붙은 교수에게 보내므로 따로 Pub/Sub이 필요 없다.

## API

| 메서드 | 경로 | 권한 |
| --- | --- | --- |
| POST | /api/auth/login, /api/auth/signup | 전체 |
| GET | /api/me/courses | 로그인 |
| GET | /api/me/attendance | 학생, 내 출석 기록 |
| GET | /api/me/open-sessions | 학생, 지금 열린 내 강의 출석 |
| POST | /api/me/device-change | 학생, 기기 변경 요청 (`{ deviceId }`) |
| POST | /api/check-in | 학생 |
| POST | /api/sessions/{sessionId}/manual-requests | 학생, 수동 출석·정정 요청 (`{ reason }`, 끝난 수업은 2주까지) |
| GET | /api/courses/{courseId}/sessions/active | 교수 (없으면 204) |
| POST | /api/courses/{courseId}/sessions | 교수 |
| GET | /api/courses/{courseId}/sessions | 교수, 출석 기록과 회차별 집계 |
| GET | /api/courses/{courseId}/export | 교수, 출석부 CSV (엑셀에서 바로 열림) |
| GET | /api/courses/{courseId}/manual-requests | 교수, 강의 전체 대기 요청 |
| PATCH | /api/sessions/{sessionId} | 교수 |
| GET | /api/sessions/{sessionId} | 교수 |
| GET | /api/sessions/{sessionId}/records | 교수 |
| GET | /api/sessions/{sessionId}/manual-requests | 교수, 대기 요청 |
| PUT | /api/sessions/{sessionId}/records/{userId} | 교수, 변경 이력 저장 |
| PUT | /api/manual-requests/{requestId} | 교수 (`{ decision: PRESENT \| LATE \| REJECTED }`) |
| GET | /api/admin/device-requests | 관리자 |
| PUT | /api/admin/device-requests/{requestId} | 관리자 (`{ approve }`) |
| POST | /api/admin/import/{users \| courses \| enrollments} | 관리자 (`{ csv }`) |
| GET | /api/admin/stats | 관리자 |
| STOMP | /ws → /topic/sessions/{id}/token, /topic/sessions/{id}/status | 교수, CONNECT 헤더에 `Authorization: Bearer <JWT>` |
| GET | /actuator/health, /actuator/prometheus | 내부 (Caddy가 밖으로 열지 않음) |

## 환경 변수

| 이름 | 기본값 | 설명 |
| --- | --- | --- |
| JWT_SECRET | 개발용 값 | 32자 이상 |
| REDIS_HOST / REDIS_PORT | localhost / 6379 | |
| WRITE_MODE | async | `sync`로 바꾸면 비교 실험용 동기 저장 |
| CAMPUS_CIDRS | (빈 값) | 학교망 대역, 쉼표로 여러 개 |
| SAME_IP_LIMIT | 30 | 0이면 같은 IP 규칙 끔 |
| ADMIN_NUMBER / ADMIN_PASSWORD | (빈 값) | 둘 다 있으면 시작할 때 관리자 계정을 만든다 (비밀번호 8자 이상) |
| LOADTEST_ENABLED | false | `true`면 `/api/loadtest/**` 셋업 API가 열린다. 배포 환경에서는 켜지 않는다 |
| SEED_ENABLED | true | 빈 DB에 개발용 계정을 넣는다 |
