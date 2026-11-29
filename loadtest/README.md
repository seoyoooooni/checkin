# 출석 폭주 부하 테스트 (k6)

학생 N명이 W초 안에 한 번씩 출석을 제출하고, 바로 한 번 더 제출해 중복 차단까지 확인한다.
사람 없이 스크립트가 학생 역할을 하므로 혼자 돌릴 수 있다.

## 준비

1. k6 설치: `brew install k6`
2. 백엔드를 부하 테스트 모드로 띄운다. 셋업용 API(`/api/loadtest/**`)는 이 모드에서만 열린다.

```bash
cd backend
docker compose up -d
LOADTEST_ENABLED=true SEED_ENABLED=false SAME_IP_LIMIT=0 WRITE_MODE=async ./gradlew bootRun
```

`SAME_IP_LIMIT=0`은 한 컴퓨터(같은 IP)에서 모든 요청이 나가서 전부 '의심'으로 찍히는 것을 막는다.

## 실행

```bash
k6 run -e STUDENTS=100 loadtest/checkin.js
k6 run -e STUDENTS=300 loadtest/checkin.js
k6 run -e STUDENTS=500 loadtest/checkin.js
```

| 환경 변수 | 기본값 | 뜻 |
| --- | --- | --- |
| BASE_URL | http://localhost:8081 | 백엔드 주소 |
| STUDENTS | 100 | 학생 수 (가상 사용자 수) |
| WINDOW_SEC | 10 | 학생들이 이 시간 안에 무작위로 몰려서 제출 |

결과를 파일로 남기려면 `--summary-export result-async-500.json`을 붙인다.

## 동기 vs 비동기 비교 실험

같은 시나리오를 저장 방식만 바꿔서 두 번 돌린다. 백엔드를 다시 띄울 때 `WRITE_MODE`만 바꾼다.

| 모드 | 동작 |
| --- | --- |
| `WRITE_MODE=sync` | 요청 스레드에서 DB에 바로 저장 (upsert 한 번), DB로 중복 판단 |
| `WRITE_MODE=async` | Redis `HSETNX`로 중복 판단 후 Redis Streams에 넣고 바로 응답, 워커가 200ms마다 묶어서 저장 |

```bash
for n in 100 300 500; do
  k6 run -e STUDENTS=$n --summary-export result-sync-$n.json loadtest/checkin.js
done
```

동기 결과를 다 뽑았으면 백엔드를 `WRITE_MODE=async`로 다시 띄워서 같은 명령의 파일 이름만 바꿔 돌린다.

몰리는 정도를 키우려면 `WINDOW_SEC=1`로 한꺼번에 보내본다. 차이는 이때 더 크게 난다.

## 볼 숫자

k6 요약의 `http_req_duration{name:check-in}` p95, `http_req_failed{name:check-in}`, `checks`와
마지막 줄의 `DB 기록 수 = 학생 수`를 표로 옮긴다.

| 학생 수 | 모드 | p95 (ms) | 평균 (ms) | 실패율 | 처리량 (req/s) | DB 기록 = 학생 수 |
| --- | --- | --- | --- | --- | --- | --- |
| 100 | sync | | | | | |
| 100 | async | | | | | |
| 300 | sync | | | | | |
| 300 | async | | | | | |
| 500 | sync | | | | | |
| 500 | async | | | | | |

정량 목표: 500명이 10초 안에 제출해도 p95 500ms 이내, 오류율 1% 미만, 중복 기록 0건.

테스트에 쓴 계정과 강의는 `LTP...`, `LT...` 학번으로 DB에 남는다. 지우려면 개발 DB를 `docker compose down -v`로 초기화한다.
