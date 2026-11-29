#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REPEAT="${REPEAT:-3}"
SIZES="${SIZES:-100 300 500}"
WINDOWS="${WINDOWS:-10 1}"
MODES="${MODES:-sync async}"
PORT=8081
OUT="$ROOT/loadtest/results/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT"

command -v k6 >/dev/null || { echo "k6가 없어요: brew install k6"; exit 1; }
if curl -s -o /dev/null "http://localhost:$PORT/actuator/health"; then
  echo "8081 포트에 서버가 이미 떠 있어요. 켜 둔 서버를 Ctrl+C로 끄고 다시 실행해주세요."
  exit 1
fi

cd "$ROOT/backend"
docker compose up -d

SERVER_PID=""
stop_server() {
  if [ -n "$SERVER_PID" ] && kill -0 "$SERVER_PID" 2>/dev/null; then
    kill "$SERVER_PID" 2>/dev/null || true
  fi
  local pids
  pids="$(lsof -ti tcp:$PORT -sTCP:LISTEN 2>/dev/null || true)"
  if [ -n "$pids" ]; then
    kill $pids 2>/dev/null || true
  fi
  for _ in $(seq 1 30); do
    curl -s -o /dev/null "http://localhost:$PORT/actuator/health" || break
    sleep 1
  done
  SERVER_PID=""
}
trap stop_server EXIT

start_server() {
  LOADTEST_ENABLED=true SEED_ENABLED=false SAME_IP_LIMIT=0 WRITE_MODE="$1" \
    ./gradlew --console=plain bootRun > "$OUT/server-$1.log" 2>&1 &
  SERVER_PID=$!
  for _ in $(seq 1 180); do
    if curl -s "http://localhost:$PORT/actuator/health" | grep -q UP; then
      return 0
    fi
    sleep 1
  done
  echo "서버가 3분 안에 뜨지 않았어요. $OUT/server-$1.log 를 확인해주세요."
  exit 1
}

run_k6() {
  k6 run -q -e STUDENTS="$1" -e WINDOW_SEC="$2" --summary-export "$3" "$ROOT/loadtest/checkin.js" \
    > "$3.log" 2>&1 || true
}

total=0
for _ in $MODES; do for _ in $SIZES; do for _ in $WINDOWS; do total=$((total + REPEAT)); done; done; done
n=0

for mode in $MODES; do
  echo "== ${mode} 모드 서버 시작"
  start_server "$mode"
  run_k6 100 10 "$OUT/warmup-$mode.json"
  for size in $SIZES; do
    for window in $WINDOWS; do
      for r in $(seq 1 "$REPEAT"); do
        n=$((n + 1))
        echo "[${n}/${total}] ${mode}, 학생 ${size}명, ${window}초, ${r}회차"
        run_k6 "$size" "$window" "$OUT/$mode-$size-w$window-r$r.json"
      done
    done
  done
  stop_server
done

python3 "$ROOT/loadtest/summarize.py" "$OUT" | tee "$OUT/summary.md"
echo
echo "결과: $OUT/summary.md"
