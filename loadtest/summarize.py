import glob
import json
import os
import re
import statistics
import sys

out = sys.argv[1]
pattern = re.compile(r"(sync|async)-(\d+)-w(\d+)-r(\d+)\.json$")
rows = {}
for path in glob.glob(os.path.join(out, "*.json")):
    m = pattern.search(os.path.basename(path))
    if not m:
        continue
    mode, size, window, _ = m.groups()
    with open(path) as f:
        data = json.load(f)
    metrics = data.get("metrics", {})
    dur = metrics.get("http_req_duration{name:check-in}", {})
    failed = metrics.get("http_req_failed{name:check-in}", {})
    reqs = metrics.get("http_reqs", {})
    checks = data.get("root_group", {}).get("checks", {})
    checks = list(checks.values()) if isinstance(checks, dict) else checks
    db_ok = bool(checks) and all(c.get("fails", 1) == 0 for c in checks)
    rows.setdefault((int(size), int(window), mode), []).append({
        "avg": dur.get("avg"),
        "med": dur.get("med"),
        "p95": dur.get("p(95)"),
        "max": dur.get("max"),
        "fail": failed.get("value", 0),
        "rps": reqs.get("rate"),
        "ok": db_ok,
    })


def mean(values):
    values = [v for v in values if v is not None]
    return statistics.mean(values) if values else float("nan")


print("| 학생 수 | 제출 구간 | 모드 | 횟수 | 평균 (ms) | 중간값 (ms) | p95 (ms) | 최대 (ms) | 실패율 | 처리량 (req/s) | 체크 전부 통과 |")
print("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |")
for (size, window, mode) in sorted(rows, key=lambda k: (k[0], -k[1], k[2] != "sync")):
    rs = rows[(size, window, mode)]
    print(f"| {size} | {window}초 | {mode} | {len(rs)} | {mean([r['avg'] for r in rs]):.1f} | "
          f"{mean([r['med'] for r in rs]):.1f} | {mean([r['p95'] for r in rs]):.1f} | "
          f"{max(r['max'] or 0 for r in rs):.0f} | {mean([r['fail'] for r in rs]) * 100:.2f}% | "
          f"{mean([r['rps'] for r in rs]):.0f} | {'예' if all(r['ok'] for r in rs) else '아니오'} |")

print()
print("평균, 중간값, p95, 실패율, 처리량은 반복 측정의 평균이고 최대는 반복 중 가장 큰 값이다.")
