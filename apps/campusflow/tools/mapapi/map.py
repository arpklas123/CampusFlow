import json
import math
import os
import urllib.parse
import urllib.request


SEARCH_QUERY = "선문대학교 인문관"
BUILDING_LAYER = "lt_c_spbd"  ## 브이월드 건물통합정보 WFS 레이어
EARTH_RADIUS_M = 6_378_137.0
PROJECT_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "..", ".."))
ENV_FILE = os.path.join(PROJECT_ROOT, ".env")  ## 비밀값은 저장소 루트 .env 한 곳에 모은다


def load_env_file(path=None):
    """.env가 있으면 읽어 환경변수로 채운다. 이미 설정된 값은 덮지 않는다."""
    path = path or ENV_FILE
    if not os.path.exists(path):
        return
    with open(path, encoding="utf-8") as handle:
        for line in handle:
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            name, value = line.split("=", 1)
            os.environ.setdefault(name.strip(), value.strip().strip("\"'"))


def require_api_key():
    load_env_file()
    key = os.getenv("VWORLD_API_KEY")
    if not key:
        raise RuntimeError(
            "브이월드 API 키가 없습니다. 저장소 루트의 .env.example을 .env로 복사한 뒤 "
            "발급받은 키를 채우거나, 환경변수 VWORLD_API_KEY를 직접 설정하세요. "
            "키 발급은 https://www.vworld.kr 에서 받습니다."
        )
    return key


def request_json(url, params):
    query = urllib.parse.urlencode(params)
    with urllib.request.urlopen(f"{url}?{query}", timeout=20) as response:
        return json.loads(response.read().decode("utf-8"))


def search_place(query):
    data = request_json(
        "https://api.vworld.kr/req/search",
        {
            "service": "search",
            "request": "search",
            "version": "2.0",
            "crs": "EPSG:4326",
            "size": 5,
            "page": 1,
            "query": query,
            "type": "PLACE",
            "format": "json",
            "errorFormat": "json",
            "key": require_api_key(),
        },
    )

    result = data.get("response", {}).get("result", {})
    items = result.get("items", [])
    if not items:
        raise RuntimeError(f"장소 검색 실패: {query}")

    item = items[0]
    return {
        "title": item.get("title", query),
        "lon": float(item["point"]["x"]),
        "lat": float(item["point"]["y"]),
        "address": item.get("address", {}),
    }


def meter_radius_to_bbox(lon, lat, radius_m):
    lon_delta = radius_m / (111_320.0 * math.cos(math.radians(lat)))
    lat_delta = radius_m / 110_540.0
    return [
        lon - lon_delta,
        lat - lat_delta,
        lon + lon_delta,
        lat + lat_delta,
    ]


def fetch_buildings(lon, lat, radius_m=80):
    bbox = meter_radius_to_bbox(lon, lat, radius_m)
    return request_json(
        "https://api.vworld.kr/req/wfs",
        {
            "SERVICE": "WFS",
            "REQUEST": "GetFeature",
            "VERSION": "1.1.0",
            "TYPENAME": BUILDING_LAYER,
            "BBOX": ",".join(f"{value:.8f}" for value in bbox),
            "SRSNAME": "EPSG:4326",
            "OUTPUT": "application/json",
            "MAXFEATURES": 50,
            "KEY": require_api_key(),
            "DOMAIN": "localhost",
        },
    ).get("features", [])


def polygon_rings(geometry):
    if geometry["type"] == "Polygon":
        return geometry["coordinates"]
    if geometry["type"] == "MultiPolygon":
        return [ring for polygon in geometry["coordinates"] for ring in polygon]
    raise ValueError(f"지원하지 않는 geometry 타입: {geometry['type']}")


def point_in_ring(point, ring):
    x, y = point
    inside = False
    j = len(ring) - 1
    for i in range(len(ring)):
        xi, yi = ring[i]
        xj, yj = ring[j]
        if (yi > y) != (yj > y):
            x_at_y = (xj - xi) * (y - yi) / ((yj - yi) or 1e-12) + xi
            if x < x_at_y:
                inside = not inside
        j = i
    return inside


def centroid(ring):
    points = ring[:-1] if ring and ring[0] == ring[-1] else ring
    return (
        sum(lon for lon, _ in points) / len(points),
        sum(lat for _, lat in points) / len(points),
    )


def choose_target_building(features, lon, lat):
    target = (lon, lat)
    scored = []
    for feature in features:
        rings = polygon_rings(feature["geometry"])
        outer_ring = max(rings, key=len)
        center = centroid(outer_ring)
        contains_target = point_in_ring(target, outer_ring)
        distance_score = math.hypot(target[0] - center[0], target[1] - center[1])
        scored.append((not contains_target, distance_score, feature))

    if not scored:
        raise RuntimeError("인문관 주변에서 건물 폴리곤을 찾지 못했습니다.")

    scored.sort(key=lambda row: (row[0], row[1]))
    return scored[0][2]


def lonlat_to_local_meters(points, origin_lon, origin_lat):
    origin_lat_rad = math.radians(origin_lat)
    converted = []
    for lon, lat in points:
        x = math.radians(lon - origin_lon) * EARTH_RADIUS_M * math.cos(origin_lat_rad)
        y = math.radians(lat - origin_lat) * EARTH_RADIUS_M
        converted.append((x, y))
    return converted


def convex_hull(points):
    points = sorted(set(points))
    if len(points) <= 1:
        return points

    def cross(origin, a, b):
        return (a[0] - origin[0]) * (b[1] - origin[1]) - (a[1] - origin[1]) * (b[0] - origin[0])

    lower = []
    for point in points:
        while len(lower) >= 2 and cross(lower[-2], lower[-1], point) <= 0:
            lower.pop()
        lower.append(point)

    upper = []
    for point in reversed(points):
        while len(upper) >= 2 and cross(upper[-2], upper[-1], point) <= 0:
            upper.pop()
        upper.append(point)

    return lower[:-1] + upper[:-1]


def rotated_rectangle_size(points):
    hull = convex_hull(points)
    best = None

    for p1, p2 in zip(hull, hull[1:] + hull[:1]):
        angle = math.atan2(p2[1] - p1[1], p2[0] - p1[0])
        cos_a = math.cos(-angle)
        sin_a = math.sin(-angle)
        rotated = [(x * cos_a - y * sin_a, x * sin_a + y * cos_a) for x, y in hull]
        xs = [x for x, _ in rotated]
        ys = [y for _, y in rotated]
        width = max(xs) - min(xs)
        height = max(ys) - min(ys)
        area = width * height
        if best is None or area < best["area_m2"]:
            best = {
                "long_side_m": max(width, height),
                "short_side_m": min(width, height),
                "area_m2": area,
                "angle_degrees": math.degrees(angle) % 180,
            }

    return best


def polygon_area_m2(points):
    area = 0
    for (x1, y1), (x2, y2) in zip(points, points[1:]):
        area += x1 * y2 - x2 * y1
    return abs(area) / 2


def measure_building(feature, origin_lon, origin_lat):
    outer_ring = max(polygon_rings(feature["geometry"]), key=len)
    points_m = lonlat_to_local_meters(outer_ring, origin_lon, origin_lat)
    unique_points_m = points_m[:-1] if points_m and points_m[0] == points_m[-1] else points_m
    xs = [x for x, _ in unique_points_m]
    ys = [y for _, y in unique_points_m]

    return {
        "east_west_width_m": max(xs) - min(xs),
        "north_south_depth_m": max(ys) - min(ys),
        "footprint_area_m2": polygon_area_m2(points_m),
        "rotated_rectangle": rotated_rectangle_size(unique_points_m),
        "vertex_count": len(unique_points_m),
    }


def main():
    place = search_place(SEARCH_QUERY)
    features = fetch_buildings(place["lon"], place["lat"])
    building = choose_target_building(features, place["lon"], place["lat"])
    measurement = measure_building(building, place["lon"], place["lat"])

    print(f"대상: {place['title']}")
    print(f"좌표: {place['lon']}, {place['lat']}")
    print(f"매칭 건물 ID: {building.get('id')}")
    print(f"건물명: {building.get('properties', {}).get('buld_nm', '이름없음')}")
    print(f"동서 방향 가로폭: 약 {measurement['east_west_width_m']:.2f}m")
    print(f"남북 방향 깊이: 약 {measurement['north_south_depth_m']:.2f}m")
    print(f"주축 긴 변: 약 {measurement['rotated_rectangle']['long_side_m']:.2f}m")
    print(f"주축 짧은 변: 약 {measurement['rotated_rectangle']['short_side_m']:.2f}m")
    print(f"바닥면적 추정: 약 {measurement['footprint_area_m2']:.2f}㎡")


if __name__ == "__main__":
    main()
