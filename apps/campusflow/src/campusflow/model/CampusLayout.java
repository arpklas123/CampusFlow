package campusflow.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 캠퍼스 지도 배치. 어디에 무엇이 있고 어떤 보행로로 이어지는지를 담는다.
 *
 * 좌표는 안전보행지도 이미지의 픽셀 기준이며 1픽셀 = 1.1063m다.
 * 이 목록은 화면용 배치이고, 같은 보행로를 환산한 WALK 간선은 Campus에 로딩된다.
 */
public class CampusLayout {

    /** 지도 위의 한 지점. */
    public static class Place {
        private final String name;
        private final String displayName;
        private final PlaceKind kind;
        private final String buildingName;      // LECTURE만 값이 있다
        private final int x;
        private final int y;

        public Place(String name, PlaceKind kind, String buildingName, int x, int y) {
            this(name, kind, buildingName, x, y, name);
        }

        public Place(String name, PlaceKind kind, String buildingName, int x, int y,
                     String displayName) {
            this.displayName = displayName == null || displayName.trim().isEmpty() ? name : displayName;
            this.name = name;
            this.kind = kind;
            this.buildingName = buildingName;
            this.x = x;
            this.y = y;
        }

        public String getName() {
            return name;
        }

        /** 화면에만 쓰는 이름. 식별자에는 getName() 을 쓴다. */
        public String getDisplayName() {
            return displayName;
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
        private final List<Position> points;

        public Walk(Place from, Place to) {
            this(from, to, Collections.<Position>emptyList());
        }

        public Walk(Place from, Place to, List<Position> bends) {
            this.from = from;
            this.to = to;
            List<Position> path = new ArrayList<Position>();
            path.add(new Position(from.getX(), from.getY()));
            path.addAll(bends);
            path.add(new Position(to.getX(), to.getY()));
            this.points = Collections.unmodifiableList(path);
        }

        public Place getFrom() {
            return from;
        }

        public Place getTo() {
            return to;
        }

        public List<Position> getPoints() { return points; }
    }

    /** 꺾임점에서는 연결하지 않는다. 합류 위치는 별도 Place로 등록한다. */
    public static class Position {
        private final int x;
        private final int y;
        public Position(int x, int y) { this.x = x; this.y = y; }
        public int getX() { return x; }
        public int getY() { return y; }
    }

    private final Map<String, Place> placesByName = new LinkedHashMap<String, Place>();
    private final Map<String, Place> placesByBuilding = new LinkedHashMap<String, Place>();
    private final List<Walk> walks = new ArrayList<Walk>();

    public void addPlace(Place place) {
        if (placesByName.containsKey(place.getName())) {
            throw new IllegalArgumentException("지도 지점 이름이 중복됩니다: " + place.getName());
        }
        placesByName.put(place.getName(), place);
        if (place.isLecture() && !place.getBuildingName().isEmpty()) {
            placesByBuilding.put(place.getBuildingName(), place);
        }
    }

    public void addWalk(String fromName, String toName) {
        addWalk(fromName, toName, Collections.<Position>emptyList());
    }

    public void addWalk(String fromName, String toName, List<Position> bends) {
        Place from = placesByName.get(fromName);
        Place to = placesByName.get(toName);
        if (from == null || to == null) {
            throw new IllegalArgumentException("보행로가 참조하는 지점이 없습니다: "
                    + fromName + " - " + toName);
        }
        if (from == to) throw new IllegalArgumentException("보행로 양끝이 같습니다: " + fromName);
        for (Walk walk : walks) {
            if ((walk.getFrom() == from && walk.getTo() == to)
                    || (walk.getFrom() == to && walk.getTo() == from)) {
                throw new IllegalArgumentException("보행로가 중복됩니다: " + fromName + " - " + toName);
            }
        }
        walks.add(new Walk(from, to, bends));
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

    /** 번호가 등록된 생활관만 표시명을 바꾸고 나머지 노드명은 그대로 둔다. */
    public String displayName(String nodeName) {
        Place place = findByBuilding(nodeName);
        return place != null && place.getKind() == PlaceKind.DORM
                ? place.getDisplayName() : nodeName;
    }

    public String linkDisplayName(Link link) {
        if (link.getType() != LinkType.WALK) return link.getName();
        return displayName(link.getFrom().getBuilding().getName()) + " ↔ "
                + displayName(link.getTo().getBuilding().getName());
    }

    /** 지도/내보내기가 공통으로 사용하는 실제 외부 WALK 연결층. 여러 층이면 추정하지 않는다. */
    public Floor resolveWalkFloor(Campus campus, Place place) {
        String name = place.isLecture() ? place.getBuildingName() : place.getName();
        Building building = campus.getBuilding(name);
        Floor entrance = null;
        for (Link link : campus.getLinks()) {
            if (link.getType() != LinkType.WALK || link.getFrom().getBuilding() == link.getTo().getBuilding()) continue;
            Floor candidate = link.getFrom().getBuilding() == building ? link.getFrom()
                    : link.getTo().getBuilding() == building ? link.getTo() : null;
            if (candidate == null) continue;
            if (entrance != null && entrance != candidate) throw new IllegalArgumentException("지도 지점의 출입층이 여러 개입니다: " + name);
            entrance = candidate;
        }
        return entrance == null ? campus.getFloor(name + "-1F") : entrance;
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
