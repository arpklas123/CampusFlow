"""지도 픽셀 좌표 ↔ 실좌표 대응으로 캠퍼스 거리 축척을 구한다 (이슈 #8).

`data/campus_places.csv` 의 건물 픽셀 좌표와 브이월드가 주는 실제 위경도를
짝지어 2D 유사변환(축척·회전·평행이동)을 최소제곱으로 적합한다.

파라미터가 4개뿐인데 대응점이 11쌍이라 과결정이다. 그래서 축척과 함께
**건물별 잔차**가 나온다. 잔차가 크면 안전보행지도가 기하학적으로 정확하지
않다는 뜻이고, 단일 축척 가정 자체를 다시 봐야 한다.

    python tools/mapapi/campus_scale.py            캐시가 있으면 재사용
    python tools/mapapi/campus_scale.py --refresh  브이월드에 다시 물어본다

조회 결과는 build/vworld_places.json 에 캐시된다. API 호출을 반복하지 않기 위해서다.
"""

import json
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from map import lonlat_to_local_meters, search_place  # noqa: E402


PROJECT_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
PLACES_CSV = os.path.join(PROJECT_ROOT, "data", "campus_places.csv")
CACHE_FILE = os.path.join(PROJECT_ROOT, "build", "vworld_places.json")
SEARCH_PREFIX = "선문대학교 "


def read_lecture_places():
    """campus_places.csv 에서 강의동(LECTURE)만 읽는다. 픽셀 좌표의 기준점이 된다."""
    places = []
    with open(PLACES_CSV, encoding="utf-8") as handle:
        header_seen = False
        for line in handle:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            if not header_seen:
                header_seen = True
                continue
            name, kind, building, x, y = line.split(",")
            if kind == "LECTURE":
                places.append({
                    "name": name,
                    "building": building,
                    "x": float(x),
                    "y": float(y),
                })
    return places


def lookup(places, refresh):
    """건물별 실좌표를 조회한다. 캐시가 있으면 그대로 쓴다."""
    cache = {}
    if os.path.exists(CACHE_FILE) and not refresh:
        with open(CACHE_FILE, encoding="utf-8") as handle:
            cache = json.load(handle)

    changed = False
    for place in places:
        if place["name"] in cache:
            continue
        query = SEARCH_PREFIX + place["name"]
        try:
            found = search_place(query)
            cache[place["name"]] = {
                "query": query,
                "title": found["title"],
                "lon": found["lon"],
                "lat": found["lat"],
                "address": found["address"].get("road") or found["address"].get("parcel") or "",
            }
        except Exception as error:                                  # noqa: BLE001
            cache[place["name"]] = {"query": query, "error": str(error)}
        changed = True

    if changed:
        os.makedirs(os.path.dirname(CACHE_FILE), exist_ok=True)
        with open(CACHE_FILE, "w", encoding="utf-8") as handle:
            json.dump(cache, handle, ensure_ascii=False, indent=2)
    return cache


def fit_similarity(pixels, meters, reflect):
    """2D 유사변환 적합. (축척, 회전각, 예측점 리스트)를 돌려준다.

    지도 픽셀은 y축이 아래로 향하고 실좌표는 북쪽이 위라서 반사가 낀다.
    reflect 로 y 를 뒤집어 두 경우를 모두 시도한 뒤 잔차가 작은 쪽을 택한다.
    """
    source = [(x, -y if reflect else y) for x, y in pixels]

    source_mean = (sum(p[0] for p in source) / len(source),
                   sum(p[1] for p in source) / len(source))
    target_mean = (sum(q[0] for q in meters) / len(meters),
                   sum(q[1] for q in meters) / len(meters))

    centered_source = [(p[0] - source_mean[0], p[1] - source_mean[1]) for p in source]
    centered_target = [(q[0] - target_mean[0], q[1] - target_mean[1]) for q in meters]

    dot = 0.0    # Σ (a·b)
    cross = 0.0  # Σ (a×b)
    norm = 0.0   # Σ |a|²
    for a, b in zip(centered_source, centered_target):
        dot += a[0] * b[0] + a[1] * b[1]
        cross += a[0] * b[1] - a[1] * b[0]
        norm += a[0] * a[0] + a[1] * a[1]

    if norm == 0:
        raise SystemExit("대응점이 한 곳에 몰려 있어 변환을 구할 수 없습니다.")

    angle = math.atan2(cross, dot)
    scale = math.hypot(dot, cross) / norm

    cos_a = math.cos(angle)
    sin_a = math.sin(angle)
    predicted = []
    for a in centered_source:
        predicted.append((
            scale * (a[0] * cos_a - a[1] * sin_a) + target_mean[0],
            scale * (a[0] * sin_a + a[1] * cos_a) + target_mean[1],
        ))
    return scale, angle, predicted


def main():
    refresh = "--refresh" in sys.argv
    places = read_lecture_places()
    cache = lookup(places, refresh)

    print(f"강의동 {len(places)}개 — 브이월드 조회 결과\n")
    print(f"  {'건물':<6} {'지도 명칭':<12} {'조회된 이름':<22} {'경도':>11} {'위도':>10}")
    print(f"  {'─' * 6} {'─' * 12} {'─' * 22} {'─' * 11} {'─' * 10}")

    resolved = []
    for place in places:
        entry = cache[place["name"]]
        if "error" in entry:
            print(f"  {place['building']:<6} {place['name']:<12} 조회 실패 — {entry['error']}")
            continue
        print(f"  {place['building']:<6} {place['name']:<12} {entry['title']:<22}"
              f" {entry['lon']:>11.6f} {entry['lat']:>10.6f}")
        resolved.append((place, entry))

    print(f"\n조회 성공 {len(resolved)} / {len(places)}")

    # 서로 다른 좌표가 나왔는지 — 같은 점이 여럿이면 폴리곤 매칭이 실패한 것이다
    unique = set()
    for _, entry in resolved:
        unique.add((round(entry["lon"], 6), round(entry["lat"], 6)))
    print(f"서로 다른 좌표 {len(unique)}개")
    if len(unique) < len(resolved):
        print("  ⚠ 좌표가 겹친다 — 건물별로 구분되지 않았다. 축척 적합에 쓸 수 없다.")
        return

    if len(resolved) < 3:
        print("  ⚠ 대응점이 3개 미만이라 변환을 구할 수 없다.")
        return

    origin_lon = sum(e["lon"] for _, e in resolved) / len(resolved)
    origin_lat = sum(e["lat"] for _, e in resolved) / len(resolved)
    meters = lonlat_to_local_meters(
        [(e["lon"], e["lat"]) for _, e in resolved], origin_lon, origin_lat)
    pixels = [(p["x"], p["y"]) for p, _ in resolved]

    best = None
    for reflect in (True, False):
        scale, angle, predicted = fit_similarity(pixels, meters, reflect)
        errors = [math.hypot(pr[0] - m[0], pr[1] - m[1]) for pr, m in zip(predicted, meters)]
        rms = math.sqrt(sum(e * e for e in errors) / len(errors))
        if best is None or rms < best["rms"]:
            best = {"reflect": reflect, "scale": scale, "angle": angle,
                    "errors": errors, "rms": rms}

    print(f"\n=== 유사변환 적합 (대응점 {len(resolved)}쌍, 파라미터 4개) ===\n")
    print(f"  축척          {best['scale']:.4f} m/px   "
          f"(1픽셀 = {best['scale']:.2f}m, 100픽셀 = {best['scale'] * 100:.0f}m)")
    print(f"  회전          {math.degrees(best['angle']) % 360:.2f}°")
    print(f"  y축 반사      {'예 (픽셀 y가 아래로 향함 — 정상)' if best['reflect'] else '아니오'}")
    print(f"  RMS 잔차      {best['rms']:.1f}m")
    print(f"  최대 잔차     {max(best['errors']):.1f}m")

    print("\n  건물별 잔차")
    ordered = sorted(zip(resolved, best["errors"]), key=lambda row: -row[1])
    for (place, _), error in ordered:
        bar = "█" * min(40, int(error / 2))
        print(f"    {place['building']:<6} {place['name']:<12} {error:>7.1f}m  {bar}")

    span_px = 0.0
    for i in range(len(pixels)):
        for j in range(i + 1, len(pixels)):
            span_px = max(span_px, math.hypot(pixels[i][0] - pixels[j][0],
                                              pixels[i][1] - pixels[j][1]))
    print(f"\n  캠퍼스 최장 건물 간 거리  {span_px:.0f}px → 약 {span_px * best['scale']:.0f}m")

    report_stability(resolved, pixels, meters, best)


def report_stability(resolved, pixels, meters, best):
    """대응점을 하나씩 빼고 다시 적합한다 — 축척이 특정 건물에 좌우되는지 본다.

    잔차가 큰 건물이 축척을 끌고 있다면 여기서 드러난다. 축척이 흔들리지 않으면
    개별 잔차가 있어도 축척 자체는 신뢰할 수 있다는 뜻이다.
    """
    print("\n=== 축척 안정성 — 건물 하나씩 빼고 재적합 ===\n")
    scales = []
    lines = []
    for skipped in range(len(resolved)):
        kept_pixels = [p for i, p in enumerate(pixels) if i != skipped]
        kept_meters = [m for i, m in enumerate(meters) if i != skipped]
        scale, _, predicted = fit_similarity(kept_pixels, kept_meters, best["reflect"])
        errors = [math.hypot(pr[0] - m[0], pr[1] - m[1])
                  for pr, m in zip(predicted, kept_meters)]
        rms = math.sqrt(sum(e * e for e in errors) / len(errors))
        scales.append(scale)
        place = resolved[skipped][0]
        delta = (scale - best["scale"]) / best["scale"] * 100
        lines.append(f"    {place['building']:<6} 제외   축척 {scale:.4f} m/px"
                     f"  ({delta:+.2f}%)   RMS {rms:>5.1f}m")

    for line in lines:
        print(line)

    low = min(scales)
    high = max(scales)
    spread = (high - low) / best["scale"] * 100
    print(f"\n    축척 범위  {low:.4f} ~ {high:.4f} m/px   (폭 {spread:.2f}%)")

    span_m = 300.0
    print(f"    → 300m 구간에서 축척 폭이 만드는 거리 오차 약 "
          f"{span_m * spread / 100:.1f}m "
          f"(도보 {span_m * spread / 100 / 1.3:.0f}초)")


if __name__ == "__main__":
    main()
