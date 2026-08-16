"""
xlsx 원본 → 시뮬레이터용 CSV 추출.

런타임(Java)은 CSV만 읽는다. 이 스크립트는 빌드 전 1회 실행하는 전처리 도구이며
산출물을 git에 커밋한다. 덕분에 본체는 외부 의존성 0을 유지한다.

  입력  data/26-2_최종_시간표_수정본.xlsx      실 강의: 시간, 강의실, 제한인원
        data/26-2_수강인원현황.xlsx            강좌별 실 수강인원 (제한인원 폴백용)
        data/synthetic_student_timetables.xlsx 합성 학생 8,096명 / 수강배정 49,142건
        data/periods.csv                       교시 → 시각 매핑 (수기 관리)

  출력  data/generated/buildings.csv           건물
        data/generated/floors.csv              층 노드
        data/generated/rooms.csv               강의실 (정원 산출 근거)
        data/generated/links.csv               간선 (현재 계단만)
        data/generated/students.csv            학생
        data/generated/timetable.csv           수업 배정

핵심 규칙: 강의실 호수의 첫 숫자가 층이다.
  "본관 619"  → 본관 6층      "인문 B129" → 인문 지하1층
  "공학 306A" → 공학 3층      "자연 B205" → 자연 지하2층

실행:  python tools/extract.py
"""

import csv
import heapq
import math
import os
import re
import sys
from collections import defaultdict

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from xlsx_reader import read_records  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, "data")
OUT = os.path.join(DATA, "generated")

TIMETABLE_XLSX = os.path.join(DATA, "26-2_최종_시간표_수정본.xlsx")
ENROLLMENT_XLSX = os.path.join(DATA, "26-2_수강인원현황.xlsx")
SYNTHETIC_XLSX = os.path.join(DATA, "synthetic_student_timetables.xlsx")
PERIODS_CSV = os.path.join(DATA, "periods.csv")

DEFAULT_WALKING_SPEED = "1.3"

# 계단 간선. 실제 설비 데이터를 받기 전까지 쓰는 추정값이다.
#
# distance 는 '등가 거리'다 — 이동 소요 시간을 거리 ÷ 보행속도로 계산하므로,
# 계단 한 층을 오르는 데 걸리는 시간이 나오도록 역산한 값을 넣는다.
# 한 층 오르는 데 약 15초, 기본 보행속도 1.3 m/s 기준으로 20m.
# 4m를 쓰던 때는 통과 시간이 3초로 나와 사실상 순간이동이었다.
#
# capacity 는 '동시 점유 인원'이다. 이동 시간 분산이 들어오면서 이 기준이 성립한다.
STAIR_DISTANCE = "20"       # 층당 등가 거리(m) — 약 15초
STAIR_CAPACITY = 40         # 계단 1개당 동시 통행 인원

# 건물별 계단 수.
#
# 선문대는 본관만 계단이 여러 개이고 나머지 건물은 하나다.
# 경로 탐색 관점에서 같은 두 층을 잇는 계단들은 구분할 이유가 없으므로,
# 간선을 늘리는 대신 통행 용량에 계단 수를 곱한다.
STAIRS_PER_BUILDING = {"본관": 2}
DEFAULT_STAIRS = 1

# 캠퍼스 배치와 보행로. 손으로 관리하는 파일이며 산출물이 아니다.
CAMPUS_PLACES_CSV = os.path.join(DATA, "campus_places.csv")
CAMPUS_WALKS_CSV = os.path.join(DATA, "campus_walks.csv")

# 지도 픽셀 → 미터 축척.
#
# 안전보행지도의 건물 픽셀 좌표와 브이월드 POI 의 실제 위경도를 짝지어
# 2D 유사변환(축척·회전·평행이동)을 최소제곱으로 적합해 얻었다. 대응점 8쌍에
# 파라미터 4개라 과결정이다. 스포·학군·야외는 브이월드 POI DB 에 없어 빠졌다.
#
# 대응점을 하나씩 빼고 재적합하면 축척이 1.0838~1.1273 m/px 안에 들어온다.
# 폭 3.93% — 300m 구간에서 약 12m, 도보 9초 차이다. 개별 건물 잔차는 RMS 16.5m
# (최대 33.1m, 산학)로 지도 자체의 왜곡이지 매칭 오류는 아니다.
#
# 재확인:  python MapApi/campus_scale.py
PIXEL_TO_METER = 1.1063

# 보행로 통행 용량은 아직 근거가 없다.
#
# 안전보행지도의 적색 동선은 보행 전용로인데 국가 데이터에 없다 — 브이월드
# 보도구간 레이어(lt_c_a4subsidiarysection)는 캠퍼스를 덮지 않고, 도로중심선의
# 도로폭(rvwd)은 차도 기준이라 그대로 쓸 수 없다.
#
# 0 은 '용량 미정'이다. CongestionAnalyzer.getRatio() 가 capacity <= 0 을 0.0 으로
# 돌려주므로 보도는 병목 판정에서 빠진다. 거리는 정상이라 경로 탐색과 이동 시간은
# 그대로 계산된다. 이슈 #8.
WALK_CAPACITY = 0

# 강의실이 아닌 값 — 이동 대상에서 제외한다.
NON_ROOM_MARKERS = ("원격", "강의실없음", "미정")

# 정규 강의가 아닌 과목. 정원 산출에서 제외한다.
#
# '상담지도(교수-학생상담)'는 지도교수 상담 배정이라 학생 이동이 발생하지 않는데,
# 제한인원이 '없음'이라 실 수강인원(상담 명부)으로 폴백되어 층 정원을 오염시켰다.
# 본관 7·8·9층과 스포 3층은 이 과목만 배정되어 정원 1,658명분이 근거 없이 잡혀 있었다.
NON_LECTURE_SUBJECTS = ("상담지도",)

ROOM_PATTERN = re.compile(r"^(.+?)\s+([0-9A-Za-z]+)$")
DAY_BLOCK_PATTERN = re.compile(r"^([월화수목금토일])\s*([0-9]+(?:\s*[,\-]\s*[0-9]+)*)")
DAY_ORDER = {"월": 1, "화": 2, "수": 3, "목": 4, "금": 5, "토": 6, "일": 7}


class Stats:
    """추출 과정에서 버려진 데이터를 세어 마지막에 보고한다."""

    def __init__(self):
        self.counters = defaultdict(int)

    def bump(self, key, amount=1):
        self.counters[key] += amount

    def report(self, title):
        if not self.counters:
            return
        print(f"\n  [{title}]")
        for key, value in sorted(self.counters.items(), key=lambda kv: -kv[1]):
            print(f"    {key}: {value:,}")


# ---------------------------------------------------------------- 파싱 헬퍼

def parse_room(text):
    """'본관 619' → ('본관', '619', '6'). 강의실이 아니면 None."""
    text = (text or "").strip()
    if not text or any(marker in text for marker in NON_ROOM_MARKERS):
        return None
    matched = ROOM_PATTERN.match(text)
    if not matched:
        return None
    building, number = matched.group(1).strip(), matched.group(2).strip()
    floor = parse_floor(number)
    if floor is None:
        return None
    return building, number, floor


def parse_floor(number):
    """호수에서 층을 뽑는다. 'B205' → 'B2', '306A' → '3'. 판별 불가면 None."""
    if not number:
        return None
    if number[0].upper() == "B":
        digits = re.match(r"[Bb]([0-9])", number)
        return "B" + digits.group(1) if digits else None
    return number[0] if number[0].isdigit() else None


def is_non_lecture(subject):
    """정규 강의가 아닌 과목인가."""
    text = str(subject or "")
    return any(marker in text for marker in NON_LECTURE_SUBJECTS)


def split_rooms(text):
    """'원화 604,원격수업(녹화)' → [('원화','604','6')]. 실물 강의실만 남긴다."""
    rooms = []
    for part in (text or "").split(","):
        parsed = parse_room(part)
        if parsed:
            rooms.append(parsed)
    return rooms


def floor_id(building, floor):
    return f"{building}-{floor}F"


def floor_sort_key(floor):
    """지하를 지상보다 아래로, 지하는 깊을수록 아래로 정렬."""
    if floor.startswith("B"):
        return (0, -int(floor[1:]))
    return (1, int(floor))


def parse_class_time(text):
    """
    '월4,5 수6' → [('월', [4, 5]), ('수', [6])]

    공백으로 구분된 블록 단위로 읽고, 원격 표기가 붙은 블록은 버린다.
    연속되지 않은 교시는 별도 구간으로 나눈다.
    """
    blocks = []
    for token in (text or "").split():
        if "원격" in token:
            continue
        matched = DAY_BLOCK_PATTERN.match(token)
        if not matched:
            continue
        day = matched.group(1)
        periods = [int(p) for p in re.split(r"[,\-]", matched.group(2)) if p.strip().isdigit()]
        if periods:
            blocks.append((day, sorted(set(periods))))
    return blocks


def consecutive_runs(periods):
    """[1,2,3,7,8] → [[1,2,3],[7,8]]"""
    runs = []
    current = [periods[0]]
    for period in periods[1:]:
        if period == current[-1] + 1:
            current.append(period)
        else:
            runs.append(current)
            current = [period]
    runs.append(current)
    return runs


def to_int(text):
    text = str(text or "").strip()
    if text.isdigit():
        return int(text)
    try:
        return int(float(text))
    except (ValueError, TypeError):
        return None


# ---------------------------------------------------------------- 입력 로딩

def load_periods():
    """data/periods.csv → {교시: (시작, 종료)}"""
    periods = {}
    with open(PERIODS_CSV, encoding="utf-8") as handle:
        for row in csv.reader(handle):
            if not row or row[0].strip().startswith("#") or row[0].strip() == "period":
                continue
            if len(row) >= 3 and row[0].strip().isdigit():
                periods[int(row[0])] = (row[1].strip(), row[2].strip())
    if not periods:
        raise SystemExit("data/periods.csv 를 읽지 못했습니다.")
    return periods


def load_room_capacity():
    """
    실 강의 데이터에서 강의실 정원을 산출한다.

    정원은 '제한인원'을 쓰되 '없음'이면 수강인원현황의 '계'(실 수강인원)로
    대체한다. 한 강의실을 여러 강좌가 쓰면 가장 큰 값을 그 강의실 정원으로 본다.
    """
    stats = Stats()

    enrolled = {}
    for record in read_records(ENROLLMENT_XLSX, "수강인원현황"):
        key = (str(record["교과목코드"]).strip(), str(record["분반"]).strip())
        total = to_int(record.get("계"))
        if total is not None:
            enrolled[key] = total

    capacity = defaultdict(int)          # (건물, 호수) -> 정원
    seen_floors = set()                  # (건물, 층) — 정원 0이어도 층은 존재한다
    courses = read_records(TIMETABLE_XLSX)
    for course in courses:
        rooms = split_rooms(course.get("강의실"))
        if not rooms:
            stats.bump("강의실 없음/원격")
            continue
        for building, _number, floor in rooms:
            seen_floors.add((building, floor))

        if is_non_lecture(course.get("교과목명")):
            stats.bump("비강의 과목(상담지도) 정원 제외")
            continue

        key = (str(course["교과목번호"]).strip(), str(course["분반"]).strip())
        seats = to_int(course.get("제한인원"))
        if seats is None:
            seats = enrolled.get(key)
            stats.bump("제한인원 '없음' → 실 수강인원 폴백" if seats is not None
                       else "정원 산출 불가 (0 처리)")
            seats = seats or 0

        for building, number, _floor in rooms:
            key2 = (building, number)
            capacity[key2] = max(capacity[key2], seats)

    print(f"  실 강의 {len(courses):,}건 / 수강인원 {len(enrolled):,}건 → 강의실 {len(capacity):,}개")
    stats.report("강의실 정원 산출")
    return capacity, seen_floors


# ---------------------------------------------------------------- 산출물 작성

def read_layout_csv(path):
    """주석(#)과 헤더를 걷어낸 행 목록. 캠퍼스 배치 파일용."""
    rows = []
    with open(path, encoding="utf-8") as handle:
        header_seen = False
        for line in handle:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            if not header_seen:
                header_seen = True
                continue
            rows.append(line.split(","))
    return rows


def load_campus_layout():
    """캠퍼스 배치와 보행로. 좌표는 지도 이미지 픽셀 기준이다."""
    places = {}
    for name, kind, building, x, y in read_layout_csv(CAMPUS_PLACES_CSV):
        places[name] = {"kind": kind, "building": building,
                        "x": float(x), "y": float(y)}

    walks = defaultdict(list)
    edges = 0
    for source, target in read_layout_csv(CAMPUS_WALKS_CSV):
        for name in (source, target):
            if name not in places:
                raise SystemExit(f"보행로가 모르는 장소를 가리킨다: {name}")
        distance = math.hypot(places[source]["x"] - places[target]["x"],
                              places[source]["y"] - places[target]["y"]) * PIXEL_TO_METER
        walks[source].append((target, distance))
        walks[target].append((source, distance))
        edges += 1
    return places, walks, edges


def reachable_lectures(source, walks, lecture_places):
    """source 에서 다른 강의동을 거치지 않고 닿는 강의동들. (장소, 거리) 목록.

    보행로 그래프에는 정류장·교문·편의시설처럼 아직 시뮬레이션 노드가 아닌 지점이
    섞여 있다(이슈 #14). 그런 지점은 경유지로만 쓰고 강의동에 닿으면 멈춘다.
    """
    best = {source: 0.0}
    queue = [(0.0, source)]
    found = []
    while queue:
        distance, place = heapq.heappop(queue)
        if distance > best.get(place, float("inf")):
            continue                        # 더 짧은 경로가 이미 처리됨
        if place != source and place in lecture_places:
            found.append((place, distance))
            continue                        # 건물을 지나쳐 더 뻗지 않는다
        for neighbour, step in walks[place]:
            candidate = distance + step
            if candidate < best.get(neighbour, float("inf")):
                best[neighbour] = candidate
                heapq.heappush(queue, (candidate, neighbour))
    return found


def build_walk_links(places, walks, building_names):
    """건물 1층끼리 잇는 WALK 간선. 거리는 경유지를 따라간 보행로 길이다."""
    place_of_building = {}
    for name, place in places.items():
        if place["kind"] == "LECTURE" and place["building"]:
            place_of_building[place["building"]] = name

    missing = [name for name in building_names if name not in place_of_building]
    if missing:
        raise SystemExit(f"배치 정보가 없는 건물: {', '.join(missing)}")

    lecture_places = set(place_of_building.values())
    shortest = {}
    for building in building_names:
        source = place_of_building[building]
        for target, distance in reachable_lectures(source, walks, lecture_places):
            pair = tuple(sorted((source, target)))
            if pair not in shortest or distance < shortest[pair]:
                shortest[pair] = distance

    shortest = prune_redundant_walks(shortest)

    building_of_place = {name: place["building"] for name, place in places.items()}
    rows = []
    for (source, target), distance in shortest.items():
        rows.append(["WALK",
                     floor_id(building_of_place[source], "1"),
                     floor_id(building_of_place[target], "1"),
                     str(round(distance)), WALK_CAPACITY])
    rows.sort(key=lambda row: (row[1], row[2]))
    return rows


def prune_redundant_walks(pairs):
    """다른 건물을 거쳐 같거나 더 짧게 갈 수 있는 간선을 뺀다.

    강의동을 거치지 않고 이어진다는 이유만으로 캠퍼스를 빙 도는 간선이 생긴다
    (산학↔원화 1,140m 등). 같은 보도를 두 번 표현하는 셈이고 최단 경로에는 쓰이지
    않는다. 긴 것부터 보면서, 그 간선을 빼고도 같거나 더 짧게 닿으면 버린다.
    남는 거리는 모두 그대로다 — 최단 경로 길이는 바뀌지 않는다.
    """
    kept = dict(pairs)
    for pair in sorted(pairs, key=lambda p: -pairs[p]):
        source, target = pair
        candidate = dict(kept)
        del candidate[pair]
        if walk_distance(candidate, source, target) <= kept[pair]:
            kept = candidate
    return kept


def walk_distance(pairs, source, target):
    """건물 간선만으로 이룬 그래프에서의 최단 거리. 닿지 못하면 무한대."""
    graph = defaultdict(list)
    for (a, b), distance in pairs.items():
        graph[a].append((b, distance))
        graph[b].append((a, distance))

    best = {source: 0.0}
    queue = [(0.0, source)]
    while queue:
        distance, place = heapq.heappop(queue)
        if place == target:
            return distance
        if distance > best.get(place, float("inf")):
            continue
        for neighbour, step in graph[place]:
            candidate = distance + step
            if candidate < best.get(neighbour, float("inf")):
                best[neighbour] = candidate
                heapq.heappush(queue, (candidate, neighbour))
    return float("inf")


def write_csv(name, header, rows):
    path = os.path.join(OUT, name)
    with open(path, "w", encoding="utf-8", newline="") as handle:
        writer = csv.writer(handle)
        writer.writerow(header)
        writer.writerows(rows)
    print(f"  {os.path.relpath(path, ROOT)}  {len(rows):,}행")


def build_campus(room_capacity, seen_floors, places, walks):
    """강의실 목록 → 건물 / 층 / 계단 간선.

    강의가 없어 정원이 0인 층도 노드로 남긴다. 물리적으로 존재하는 층이고,
    빼버리면 그 위아래 층을 잇는 계단이 끊기거나 실제로 없는 직결 계단이 생긴다.
    """
    floors = defaultdict(lambda: {"capacity": 0, "rooms": 0})
    for key in seen_floors:
        floors[key]
    for (building, number), seats in room_capacity.items():
        floor = parse_floor(number)
        entry = floors[(building, floor)]
        entry["capacity"] += seats
        entry["rooms"] += 1

    building_names = sorted({b for b, _ in floors},
                            key=lambda b: -sum(v["capacity"] for (bb, _), v in floors.items() if bb == b))
    building_ids = {name: f"B{i + 1:02d}" for i, name in enumerate(building_names)}

    # 건물 좌표는 안전보행지도 픽셀 기준이다. 화면이 이 좌표계를 그대로 쓴다.
    place_of_building = {place["building"]: place for place in places.values()
                         if place["kind"] == "LECTURE" and place["building"]}
    building_rows = []
    for name in building_names:
        place = place_of_building[name]
        building_rows.append([building_ids[name], name, round(place["x"]), round(place["y"])])

    floor_rows = []
    room_rows = []
    link_rows = []
    for name in building_names:
        levels = sorted([f for b, f in floors if b == name], key=floor_sort_key)
        for level in levels:
            entry = floors[(name, level)]
            floor_rows.append([floor_id(name, level), building_ids[name], level,
                               entry["capacity"], entry["rooms"]])
        # 인접 층끼리 계단으로 연결. 계단이 여러 개인 건물은 용량에 그 수를 곱한다.
        stairs = STAIRS_PER_BUILDING.get(name, DEFAULT_STAIRS)
        for lower, upper in zip(levels, levels[1:]):
            link_rows.append(["STAIR", floor_id(name, lower), floor_id(name, upper),
                              STAIR_DISTANCE, STAIR_CAPACITY * stairs])

    link_rows.extend(build_walk_links(places, walks, building_names))

    for (building, number), seats in sorted(room_capacity.items()):
        room_rows.append([floor_id(building, parse_floor(number)), building, number, seats])

    return building_rows, floor_rows, room_rows, link_rows


def build_students_and_timetable(periods):
    """합성 수강배정 → 학생 / 수업 배정."""
    stats = Stats()
    assignments = read_records(SYNTHETIC_XLSX, "수강배정")
    print(f"  합성 수강배정 {len(assignments):,}건")

    sessions = []               # (studentId, day, start, end, floorId, room, subject)
    majors = {}
    for record in assignments:
        student_id = str(record["student_id"]).strip()
        majors.setdefault(student_id, str(record.get("학과", "")).strip())

        if str(record.get("온라인여부", "")).strip().upper() == "Y":
            stats.bump("온라인 강의 제외")
            continue

        rooms = split_rooms(record.get("강의실"))
        if not rooms:
            stats.bump("강의실 없음/원격 제외")
            continue
        if len(rooms) > 1:
            stats.bump("복수 강의실 — 첫 번째만 사용")
        building, number, floor = rooms[0]

        blocks = parse_class_time(record.get("수업시간"))
        if not blocks:
            stats.bump("수업시간 파싱 불가 제외")
            continue

        subject = str(record.get("교과목명", "")).strip()
        for day, period_list in blocks:
            for run in consecutive_runs(period_list):
                if run[0] not in periods or run[-1] not in periods:
                    stats.bump(f"periods.csv에 없는 교시 ({run[0]}~{run[-1]})")
                    continue
                sessions.append([student_id, day, periods[run[0]][0], periods[run[-1]][1],
                                 floor_id(building, floor), number, subject])

    sessions.sort(key=lambda s: (s[0], DAY_ORDER.get(s[1], 9), s[2]))

    # 학생 시작 위치: 주중 가장 이른 수업이 있는 층.
    first_floor = {}
    for student_id, day, start, _end, node, _room, _subject in sessions:
        key = (DAY_ORDER.get(day, 9), start)
        if student_id not in first_floor or key < first_floor[student_id][0]:
            first_floor[student_id] = (key, node)

    student_rows = []
    for record in read_records(SYNTHETIC_XLSX, "학생"):
        student_id = str(record["student_id"]).strip()
        if student_id not in first_floor:
            stats.bump("대면 수업 없는 학생 제외")
            continue
        student_rows.append([
            student_id,
            student_id,                                   # 이름 — 합성 데이터라 학번으로 대체
            record.get("학과", majors.get(student_id, "")),
            record.get("학년", ""),
            first_floor[student_id][1],
            DEFAULT_WALKING_SPEED,
        ])

    stats.report("수업 배정 추출")
    return student_rows, sessions


# ---------------------------------------------------------------- 진입점

def main():
    # 콘솔 기본 인코딩(cp949)으로는 한글·기호 출력이 깨지거나 예외가 난다.
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except AttributeError:
        pass
    os.makedirs(OUT, exist_ok=True)

    print("교시 매핑 읽는 중...")
    periods = load_periods()
    print(f"  {len(periods)}교시 정의됨 ({min(periods)}~{max(periods)}교시)")

    print("\n실 강의 데이터에서 강의실 정원 산출 중...")
    room_capacity, seen_floors = load_room_capacity()

    print("\n캠퍼스 배치 읽는 중...")
    places, walks, walk_edges = load_campus_layout()
    lecture_count = sum(1 for p in places.values() if p["kind"] == "LECTURE")
    print(f"  장소 {len(places)}곳 (강의동 {lecture_count}) / 보행로 {walk_edges}구간")
    print(f"  축척 {PIXEL_TO_METER} m/px — MapApi/campus_scale.py 적합값")

    print("\n건물 / 층 / 간선 구성 중...")
    buildings, floors, rooms, links = build_campus(room_capacity, seen_floors, places, walks)
    stair_links = [row for row in links if row[0] == "STAIR"]
    walk_links = [row for row in links if row[0] == "WALK"]
    print(f"  건물 {len(buildings)}개 / 층 노드 {len(floors)}개")
    print(f"  계단 간선 {len(stair_links)}개 / 보도 간선 {len(walk_links)}개")
    for name, count in sorted(STAIRS_PER_BUILDING.items()):
        print(f"  {name} 계단 {count}개 → 구간 통행 용량 {STAIR_CAPACITY * count}명")
    print("  보도 간선 거리 (건물 1층 사이, 경유지 포함)")
    for row in sorted(walk_links, key=lambda r: int(r[3])):
        print(f"    {row[1]:<8} ↔ {row[2]:<8} {row[3]:>4}m")

    print("\n합성 학생 시간표 추출 중...")
    students, timetable = build_students_and_timetable(periods)

    print("\n산출물 작성 중...")
    write_csv("buildings.csv", ["buildingId", "name", "x", "y"], buildings)
    write_csv("floors.csv", ["floorId", "buildingId", "floor", "capacity", "roomCount"], floors)
    write_csv("rooms.csv", ["floorId", "building", "room", "capacity"], rooms)
    write_csv("links.csv", ["type", "from", "to", "distance", "capacity"], links)
    write_csv("students.csv",
              ["studentId", "name", "major", "grade", "startFloorId", "speed"], students)
    write_csv("timetable.csv",
              ["studentId", "day", "startTime", "endTime", "floorId", "room", "subject"], timetable)

    print("\n=== 층 노드 요약 ===")
    by_building = defaultdict(list)
    for node, _bid, level, capacity, room_count in floors:
        by_building[node.rsplit("-", 1)[0]].append((level, capacity, room_count))
    for name, levels in sorted(by_building.items(), key=lambda kv: -sum(c for _, c, _ in kv[1])):
        total = sum(c for _, c, _ in levels)
        detail = " ".join(f"{lv}:{c}" for lv, c, _ in levels)
        print(f"  {name:6s} 정원 {total:5,d}  층 {len(levels):2d}개   {detail}")

    print("\n  건물 좌표는 안전보행지도 픽셀 기준입니다.")
    print("  WALK 간선의 capacity 0 은 '용량 미정'입니다 — 거리는 정상이라 경로와")
    print("  이동 시간은 계산되지만 보도 병목은 판정에서 빠집니다 (이슈 #8).")


if __name__ == "__main__":
    main()
