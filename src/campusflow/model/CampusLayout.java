package campusflow.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 캠퍼스 지도 배치. 어디에 무엇이 있고 어떤 보행로로 이어지는지를 담는다.
 *
 * 좌표는 안전보행지도 이미지의 픽셀 기준이며 미터 환산 축척은 미확정이다.
 * 그래서 보행로는 아직 {@link Link}가 아니라 화면에 그리는 배경 동선일 뿐이다.
 * 축척이 정해지면 이 목록이 그대로 건물 간 간선이 된다.
 */
public class CampusLayout {

    /** 지도 위의 한 지점. */
    public static class Place {
        private final String name;
        private final PlaceKind kind;
        private final String buildingName;      // LECTURE만 값이 있다
        private final int x;
        private final int y;

        public Place(String name, PlaceKind kind, String buildingName, int x, int y) {
            this.name = name;
            this.kind = kind;
            this.buildingName = buildingName;
            this.x = x;
            this.y = y;
        }

        public String getName() {
            return name;
        }

        public PlaceKind getKind() {
            return kind;
        }

        /** 시간표 데이터의 건물명. 강의동이 아니면 빈 문자열. */
        public String getBuildingName() {
            return buildingName;
        }

        public int getX() {
            return x;
        }

        public int getY() {
            return y;
        }

        public boolean isLecture() {
            return kind == PlaceKind.LECTURE;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** 보행로 한 구간. */
    public static class Walk {
        private final Place from;
        private final Place to;

        public Walk(Place from, Place to) {
            this.from = from;
            this.to = to;
        }

        public Place getFrom() {
            return from;
        }

        public Place getTo() {
            return to;
        }
    }

    private final Map<String, Place> placesByName = new LinkedHashMap<String, Place>();
    private final Map<String, Place> placesByBuilding = new LinkedHashMap<String, Place>();
    private final List<Walk> walks = new ArrayList<Walk>();

    public void addPlace(Place place) {
        placesByName.put(place.getName(), place);
        if (place.isLecture() && !place.getBuildingName().isEmpty()) {
            placesByBuilding.put(place.getBuildingName(), place);
        }
    }

    public void addWalk(String fromName, String toName) {
        Place from = placesByName.get(fromName);
        Place to = placesByName.get(toName);
        if (from == null || to == null) {
            throw new IllegalArgumentException("보행로가 참조하는 지점이 없습니다: "
                    + fromName + " - " + toName);
        }
        walks.add(new Walk(from, to));
    }

    public List<Place> getPlaces() {
        return Collections.unmodifiableList(new ArrayList<Place>(placesByName.values()));
    }

    public List<Walk> getWalks() {
        return Collections.unmodifiableList(walks);
    }

    /**
     * 그래프 노드 이름으로 지도상 위치를 찾는다. 없으면 null.
     *
     * 강의동은 시간표 데이터의 건물명(본관·인문…)이 노드 이름이고, 생활관·정류장·
     * 교문처럼 강의 데이터에 없는 곳은 지도상 이름이 그대로 노드 이름이다
     * (이슈 #14). 두 경우를 모두 찾아야 등교 이동이 화면에 그려진다.
     */
    public Place findByBuilding(String nodeName) {
        Place byBuilding = placesByBuilding.get(nodeName);
        return byBuilding != null ? byBuilding : placesByName.get(nodeName);
    }

    public boolean isEmpty() {
        return placesByName.isEmpty();
    }

    /** 모든 지점을 담는 최소 사각형에 여백을 더한 값. 화면 뷰포트로 쓴다. */
    public int[] getBounds(int margin) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (Place place : placesByName.values()) {
            minX = Math.min(minX, place.getX());
            minY = Math.min(minY, place.getY());
            maxX = Math.max(maxX, place.getX());
            maxY = Math.max(maxY, place.getY());
        }
        if (minX > maxX) {
            return new int[] {0, 0, 1, 1};
        }
        return new int[] {minX - margin, minY - margin,
                (maxX - minX) + margin * 2, (maxY - minY) + margin * 2};
    }
}
