"""
화면 설계 목업 생성 — docs/mockup.html

실제 추출 데이터(data/generated)로 교시 슬롯별 층 점유·계단 부하·건물 간 이동을
미리 계산해 tools/mockup_template.html 에 주입한다.
산출물이 6단계(GUI)의 구현 목표 화면이다. 자세한 내용은 docs/ARCHITECTURE.md §5.12.

이동 모델은 설계서 §5.4를 따른다.

  - 등교(첫 수업)   : 1층 → 첫 수업 층
  - 건물 내 이동    : 출발 층 ↔ 도착 층 사이 모든 계단 구간
  - 건물 간 이동    : 출발 층 → 출발동 1층, 도착동 1층 → 도착 층

실행:  python tools/build_mockup.py
"""
import csv, json, os, sys
from collections import defaultdict

TOOLS = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(TOOLS)
G = os.path.join(ROOT, "data", "generated")
TEMPLATE = os.path.join(TOOLS, "mockup_template.html")
OUTPUT = os.path.join(ROOT, "docs", "mockup.html")

DAYS = ["월", "화", "수", "목", "금", "토"]

# 계단 통행 용량 — 쉬는시간 10분 동안 한 구간을 통과할 수 있는 인원.
# 계단 1개 단방향 약 50명/분을 가정한 임시값이며, 실측 자료 확보 시 교체한다(이슈 #9).
# links.csv의 40은 '동시 점유 인원' 기준이라 여기서는 쓰지 않는다.
STAIR_CAPACITY = 500


def load(name):
    with open(os.path.join(G, name), encoding="utf-8") as f:
        return list(csv.DictReader(f))


def mins(t):
    h, m = t.split(":")
    return int(h) * 60 + int(m)


def hhmm(v):
    return f"{v // 60:02d}:{v % 60:02d}"


def floor_key(f):
    return (0, -int(f[1:])) if f.startswith("B") else (1, int(f))


# ---------------------------------------------------------------- 입력
periods = {}
with open(os.path.join(ROOT, "data", "periods.csv"), encoding="utf-8") as f:
    for row in csv.reader(f):
        if row and row[0].strip().isdigit():
            periods[int(row[0])] = (row[1].strip(), row[2].strip())

floor_rows = load("floors.csv")
tt = load("timetable.csv")

# ---------------------------------------------------------------- 층 / 건물
by_building = defaultdict(list)
for r in floor_rows:
    by_building[r["floorId"].rsplit("-", 1)[0]].append(r)

building_names = sorted(by_building, key=lambda b: -sum(int(r["capacity"]) for r in by_building[b]))

floors, fidx, buildings = [], {}, []
for name in building_names:
    rows = sorted(by_building[name], key=lambda r: floor_key(r["floor"]))
    idxs = []
    for r in rows:
        fidx[r["floorId"]] = len(floors)
        idxs.append(len(floors))
        floors.append({"id": r["floorId"], "b": name, "f": r["floor"],
                       "cap": int(r["capacity"]), "rooms": int(r["roomCount"])})
    buildings.append({"n": name, "cap": sum(int(r["capacity"]) for r in rows), "fl": idxs})

# 인접 층 계단
stairs, sidx = [], {}
for b in buildings:
    for lo, hi in zip(b["fl"], b["fl"][1:]):
        sidx[(lo, hi)] = len(stairs)
        stairs.append({"a": lo, "b": hi, "cap": STAIR_CAPACITY})

ground = {}          # 건물명 -> 1층 floor index
for b in buildings:
    for i in b["fl"]:
        if floors[i]["f"] == "1":
            ground[b["n"]] = i
            break

# ---------------------------------------------------------------- 슬롯
slots = [{"d": d, "p": p, "s": periods[p][0], "e": periods[p][1]}
         for d in DAYS for p in sorted(periods)]
slot_at = {(s["d"], s["p"]): i for i, s in enumerate(slots)}

# ---------------------------------------------------------------- 점유
occ = [[0] * len(floors) for _ in slots]
sessions = defaultdict(list)          # (student, day) -> [(start, end, fi)]

for r in tt:
    fi = fidx[r["floorId"]]
    s, e = mins(r["startTime"]), mins(r["endTime"])
    sessions[(r["studentId"], r["day"])].append((s, e, fi))
    for p, (ps, pe) in periods.items():
        if s <= mins(ps) and mins(pe) <= e:
            occ[slot_at[(r["day"], p)]][fi] += 1

# ---------------------------------------------------------------- 이동 / 계단 부하
#
# 각 교시 직전의 쉬는시간(10분)에 발생하는 이동을 집계한다.
#   등교      외부 → 도착 건물 1층 → 강의실 층
#   건물 내   출발 층 → 도착 층
#   건물 간   출발 층 → 출발동 1층 → 도착동 1층 → 도착 층
#
bindex = {b["n"]: i for i, b in enumerate(buildings)}
stair_load = [[0] * len(stairs) for _ in slots]
enter = [[0] * len(buildings) for _ in slots]       # 외부에서 진입
intra = [[0] * len(buildings) for _ in slots]       # 건물 내 층 이동
od = [defaultdict(int) for _ in slots]              # (출발동, 도착동) -> 인원


def traverse(slot, lo_i, hi_i):
    """두 층 사이의 모든 계단 구간에 +1."""
    if lo_i == hi_i:
        return
    a, b = sorted((lo_i, hi_i))
    for x in range(a, b):
        si = sidx.get((x, x + 1))
        if si is not None:
            stair_load[slot][si] += 1


for (student, day), items in sessions.items():
    items.sort()
    prev = None
    for start, _end, fi in items:
        p = next((p for p, (ps, _) in periods.items() if mins(ps) == start), None)
        if p is None:
            continue
        slot = slot_at[(day, p)]
        here = floors[fi]["b"]

        if prev is None:                                   # 등교
            enter[slot][bindex[here]] += 1
            g = ground.get(here)
            if g is not None:
                traverse(slot, g, fi)
        elif floors[prev]["b"] == here:                    # 같은 건물
            if prev != fi:
                intra[slot][bindex[here]] += 1
                traverse(slot, prev, fi)
        else:                                              # 건물 간 — 1층 경유
            there = floors[prev]["b"]
            od[slot][(bindex[there], bindex[here])] += 1
            g1, g2 = ground.get(there), ground.get(here)
            if g1 is not None:
                traverse(slot, prev, g1)
            if g2 is not None:
                traverse(slot, g2, fi)
        prev = fi

flow = [sorted(([a, b, n] for (a, b), n in m.items()), key=lambda x: -x[2])
        for m in od]

# ---------------------------------------------------------------- 주입
data = {"floors": floors, "buildings": buildings, "stairs": stairs,
        "slots": slots, "occ": occ, "stair": stair_load,
        "flow": flow, "enter": enter, "intra": intra}

payload = json.dumps(data, ensure_ascii=False, separators=(",", ":"))

with open(TEMPLATE, encoding="utf-8") as f:
    html = f.read()
html = html.replace("__SIM_DATA__", payload)
with open(OUTPUT, "w", encoding="utf-8") as f:
    f.write(html)

# ---------------------------------------------------------------- 요약
sys.stdout.reconfigure(encoding="utf-8")
print(f"층 {len(floors)} / 건물 {len(buildings)} / 계단 {len(stairs)} / 슬롯 {len(slots)}")
print(f"데이터 {len(payload)/1024:.0f} KB, 출력 {os.path.getsize(OUTPUT)/1024:.0f} KB")

tot = [sum(o) for o in occ]
best = max(range(len(slots)), key=lambda i: tot[i])
print(f"최대 동시 수업  {slots[best]['d']} {slots[best]['s']}  {tot[best]:,}명")

peak_s = max(((stair_load[i][j], i, j) for i in range(len(slots)) for j in range(len(stairs))))
n, i, j = peak_s
st = stairs[j]
print(f"최대 계단 부하  {slots[i]['d']} {slots[i]['s']}  "
      f"{floors[st['a']]['id']}→{floors[st['b']]['id']}  {n}/{STAIR_CAPACITY}명")

over = sorted({(stair_load[i][j], j) for i in range(len(slots)) for j in range(len(stairs))
               if stair_load[i][j] > STAIR_CAPACITY}, reverse=True)
seen, top = set(), []
for n2, j2 in over:
    if j2 not in seen:
        seen.add(j2)
        top.append((n2, j2))
print(f"\n정원 초과 계단 {len(seen)}개 구간 (상위 6)")
for n2, j2 in top[:6]:
    st = stairs[j2]
    print(f"  {floors[st['a']]['id']:>10s} → {floors[st['b']]['id']:<10s} {n2:4d}/{STAIR_CAPACITY}"
          f"   {n2/STAIR_CAPACITY*100:.0f}%")

# ---------------------------------------------------------------- 이동 요약
mv = [sum(n for _, _, n in flow[i]) + sum(intra[i]) + sum(enter[i]) for i in range(len(slots))]
bi_ = mv.index(max(mv))
print(f"\n최대 이동 쉬는시간  {slots[bi_]['d']} {slots[bi_]['p']}교시 직전  {mv[bi_]:,}명")
print(f"  건물 간 {sum(n for _,_,n in flow[bi_]):,} · "
      f"건물 내 {sum(intra[bi_]):,} · 등교 {sum(enter[bi_]):,}")

pair = defaultdict(int)
for i in range(len(slots)):
    for a, b, n in flow[i]:
        pair[(a, b)] = max(pair[(a, b)], n)
print("\n최대 건물 간 이동량 (상위 8)")
for (a, b), n in sorted(pair.items(), key=lambda kv: -kv[1])[:8]:
    print(f"  {buildings[a]['n']:>4s} → {buildings[b]['n']:<4s} {n:4d}명")
