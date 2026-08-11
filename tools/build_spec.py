"""
설계서 생성 — docs/design-spec.html

수치를 손으로 적으면 데이터가 바뀔 때마다 어긋난다. 그래서 data/generated 에서
직접 계산해 템플릿에 주입한다. 산문은 템플릿에, 숫자는 여기에 있다.

실행:  python tools/build_spec.py
"""
import csv
import json
import os
import sys
from collections import Counter, defaultdict

TOOLS = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(TOOLS)
G = os.path.join(ROOT, "data", "generated")
TEMPLATE = os.path.join(TOOLS, "spec_template.html")
OUTPUT = os.path.join(ROOT, "docs", "design-spec.html")

MEDIUM, HIGH = 0.50, 0.80
# 쉬는시간 10분 통과 인원 기준의 임시값. tools/build_mockup.py 와 같은 가정이다.
STAIR_THROUGHPUT = 500


def load(name):
    with open(os.path.join(G, name), encoding="utf-8") as handle:
        return list(csv.DictReader(handle))


def mins(text):
    hour, minute = text.split(":")
    return int(hour) * 60 + int(minute)


def hhmm(value):
    return "%02d:%02d" % (value // 60, value % 60)


def floor_sort_key(label):
    return (0, -int(label[1:])) if label.startswith("B") else (1, int(label))


def level(ratio):
    return "high" if ratio >= HIGH else "mid" if ratio >= MEDIUM else "low"


def build():
    floors = load("floors.csv")
    rooms = load("rooms.csv")
    links = load("links.csv")
    students = load("students.csv")
    timetable = load("timetable.csv")
    periods = []
    with open(os.path.join(ROOT, "data", "periods.csv"), encoding="utf-8") as handle:
        for row in csv.reader(handle):
            if row and row[0].strip().isdigit():
                periods.append((int(row[0]), row[1].strip(), row[2].strip()))

    cap = {f["floorId"]: int(f["capacity"]) for f in floors}
    by_building = defaultdict(list)
    for f in floors:
        by_building[f["floorId"].rsplit("-", 1)[0]].append(f)

    # ---------------- 10분 격자 점유 ----------------
    occ = defaultdict(Counter)                 # (요일, 분) -> 층 -> 인원
    for row in timetable:
        start, end = mins(row["startTime"]), mins(row["endTime"])
        for t in range(start, end, 10):
            occ[(row["day"], t)][row["floorId"]] += 1

    peak = {}
    for (day, t), counts in occ.items():
        for fid, n in counts.items():
            if fid not in peak or n > peak[fid][0]:
                peak[fid] = (n, day, t)

    # ---------------- 건물 스택 ----------------
    order = sorted(by_building, key=lambda b: -sum(int(f["capacity"]) for f in by_building[b]))
    stacks = []
    for name in order:
        rows = sorted(by_building[name], key=lambda f: floor_sort_key(f["floor"]))
        entries = []
        for f in reversed(rows):
            fid = f["floorId"]
            n, day, t = peak.get(fid, (0, "-", 0))
            c = cap[fid]
            entries.append({"label": f["floor"], "n": n, "cap": c,
                            "pct": round(n / c * 100) if c else 0,
                            "lv": level(n / c) if c else "none",
                            "at": ("%s %s" % (day, hhmm(t))) if n else ""})
        stacks.append({"name": name, "cap": sum(cap[f["floorId"]] for f in rows),
                       "floors": len(rows), "entries": entries})

    # ---------------- 등급 분포 ----------------
    dist = Counter()
    for f in floors:
        fid = f["floorId"]
        c = cap[fid]
        n = peak.get(fid, (0,))[0]
        dist[level(n / c) if c else "none"] += 1

    top_floors = sorted(
        ({"id": fid, "n": v[0], "cap": cap[fid], "pct": round(v[0] / cap[fid] * 100),
          "at": "%s %s" % (v[1], hhmm(v[2]))}
         for fid, v in peak.items() if cap[fid]),
        key=lambda x: -x["pct"])[:6]

    # ---------------- 동시 수업 인원 ----------------
    totals = sorted(((sum(c.values()), d, t) for (d, t), c in occ.items()), reverse=True)
    busiest = {"n": totals[0][0], "at": "%s %s" % (totals[0][1], hhmm(totals[0][2]))}

    # ---------------- 건물 vs 층 비교 ----------------
    bcap = {b: sum(cap[f["floorId"]] for f in fs) for b, fs in by_building.items()}
    comparisons = []
    for day, t in [("월", 14 * 60 + 30), ("목", 9 * 60 + 30), ("화", 10 * 60 + 30)]:
        counts = occ[(day, t)]
        bo = Counter()
        for fid, n in counts.items():
            bo[fid.rsplit("-", 1)[0]] += n
        blv = Counter(level(bo[b] / bcap[b]) if bcap[b] else "none" for b in bcap)
        flv = Counter(level(counts[f["floorId"]] / cap[f["floorId"]]) if cap[f["floorId"]] else "none"
                      for f in floors)
        best_b = max(bcap, key=lambda b: bo[b] / bcap[b] if bcap[b] else 0)
        worst = max((f for f in floors if cap[f["floorId"]]),
                    key=lambda f: counts[f["floorId"]] / cap[f["floorId"]])
        wid = worst["floorId"]
        comparisons.append({
            "at": "%s %s" % (day, hhmm(t)),
            "total": sum(counts.values()),
            "bHigh": blv["high"], "bMid": blv["mid"],
            "bTop": "%s %d%%" % (best_b, round(bo[best_b] / bcap[best_b] * 100)),
            "fHigh": flv["high"], "fMid": flv["mid"],
            "fTop": "%s %d/%d %d%%" % (wid, counts[wid], cap[wid],
                                       round(counts[wid] / cap[wid] * 100)),
        })

    # ---------------- 계단 부하 ----------------
    fidx = {f["floorId"]: i for i, f in enumerate(floors)}
    ordered = {}
    for name in order:
        rows = sorted(by_building[name], key=lambda f: floor_sort_key(f["floor"]))
        ordered[name] = [f["floorId"] for f in rows]

    sessions = defaultdict(list)
    for row in timetable:
        sessions[(row["studentId"], row["day"])].append(
            (mins(row["startTime"]), row["floorId"]))

    ground = {}
    for name in order:
        for f in by_building[name]:
            if f["floor"] == "1":
                ground[name] = f["floorId"]
                break

    stair_load = defaultdict(Counter)          # (요일, 시작분) -> 구간 -> 인원
    def walk(slot, a, b):
        bn = a.rsplit("-", 1)[0]
        if bn != b.rsplit("-", 1)[0] or a == b:
            return
        chain = ordered[bn]
        i, j = sorted((chain.index(a), chain.index(b)))
        for k in range(i, j):
            stair_load[slot][(chain[k], chain[k + 1])] += 1

    for (_sid, day), items in sessions.items():
        items.sort()
        prev = None
        for start, fid in items:
            slot = (day, start)
            bn = fid.rsplit("-", 1)[0]
            if prev is None:
                if bn in ground:
                    walk(slot, ground[bn], fid)
            elif prev.rsplit("-", 1)[0] == bn:
                walk(slot, prev, fid)
            else:
                pb = prev.rsplit("-", 1)[0]
                if pb in ground:
                    walk(slot, prev, ground[pb])
                if bn in ground:
                    walk(slot, ground[bn], fid)
            prev = fid

    worst_stairs = Counter()
    for slot, counts in stair_load.items():
        for seg, n in counts.items():
            if n > worst_stairs[seg]:
                worst_stairs[seg] = n
    stairs_top = [{"seg": "%s → %sF" % (a, b.rsplit("-", 1)[1][:-1]), "n": n,
                   "pct": round(n / STAIR_THROUGHPUT * 100)}
                  for (a, b), n in worst_stairs.most_common(6)]

    moves = {slot: sum(c.values()) for slot, c in stair_load.items()}
    busiest_move = max(moves.items(), key=lambda kv: kv[1]) if moves else (("-", 0), 0)

    return {
        "counts": {
            "buildings": len(by_building), "floors": len(floors), "rooms": len(rooms),
            "links": len(links), "students": len(students), "sessions": len(timetable),
        },
        "span": {"start": hhmm(min(mins(r["startTime"]) for r in timetable)),
                 "end": hhmm(max(mins(r["endTime"]) for r in timetable)),
                 "periods": len(periods),
                 "first": periods[1][1] + "-" + periods[1][2] if len(periods) > 1 else ""},
        "stacks": stacks,
        "dist": dict(dist),
        "topFloors": top_floors,
        "busiest": busiest,
        "comparisons": comparisons,
        "stairs": stairs_top,
        "stairThroughput": STAIR_THROUGHPUT,
        "busiestMove": {"at": "%s %s" % (busiest_move[0][0], hhmm(busiest_move[0][1])),
                        "n": busiest_move[1]},
        "emptyFloors": [f["floorId"] for f in floors if cap[f["floorId"]] == 0],
    }


def main():
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except AttributeError:
        pass

    data = build()
    with open(TEMPLATE, encoding="utf-8") as handle:
        html = handle.read()
    html = html.replace("__SPEC_DATA__", json.dumps(data, ensure_ascii=False, separators=(",", ":")))
    os.makedirs(os.path.dirname(OUTPUT), exist_ok=True)
    with open(OUTPUT, "w", encoding="utf-8") as handle:
        handle.write(html)

    c = data["counts"]
    print("%s  %.0f KB" % (os.path.relpath(OUTPUT, ROOT), os.path.getsize(OUTPUT) / 1024))
    print("  건물 %d / 층 %d / 강의실 %d / 간선 %d" % (c["buildings"], c["floors"], c["rooms"], c["links"]))
    print("  학생 %s / 수업 배정 %s" % (format(c["students"], ","), format(c["sessions"], ",")))
    print("  수업 시간대 %s ~ %s" % (data["span"]["start"], data["span"]["end"]))
    print("  최대 점유 등급 HIGH %d / MEDIUM %d / LOW %d / 정원0 %d"
          % (data["dist"].get("high", 0), data["dist"].get("mid", 0),
             data["dist"].get("low", 0), data["dist"].get("none", 0)))
    print("  최대 동시 수업 %s명 (%s)" % (format(data["busiest"]["n"], ","), data["busiest"]["at"]))


if __name__ == "__main__":
    main()
