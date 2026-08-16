package campusflow.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 건물. 층을 담는 그릇이자 지도 좌표의 보유자다.
 *
 * 시뮬레이션 노드가 아니다 — 인원은 {@link Floor} 단위로 센다.
 * 건물 단위 수치가 필요하면 소속 층을 합산해 얻는다.
 *
 * 강의동만 여기 들어오는 게 아니다. 생활관·정류장·교문도 학생이 출발하는
 * 지점이라 그래프 노드가 필요하고, 편의시설·운동장은 보행로가 지나가는
 * 분기점이라 노드가 있어야 통행이 나뉜다. 이들은 층이 하나뿐이고 정원이 0이다.
 * 종류는 {@link #getKind()}로 구분한다.
 */
public class Building {
    private final String id;
    private final String name;
    private final PlaceKind kind;
    private final int x;
    private final int y;
    private final List<Floor> floors = new ArrayList<Floor>();

    public Building(String id, String name, PlaceKind kind, int x, int y) {
        this.id = id;
        this.name = name;
        this.kind = kind;
        this.x = x;
        this.y = y;
    }

    /** 층 등록. 로딩 시점에만 호출하고 이후에는 불변으로 취급한다. */
    public void addFloor(Floor floor) {
        floors.add(floor);
        Collections.sort(floors, new Comparator<Floor>() {
            @Override
            public int compare(Floor a, Floor b) {
                return Integer.compare(a.getLevel(), b.getLevel());
            }
        });
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public PlaceKind getKind() {
        return kind;
    }

    /**
     * 강의가 열리는 건물인가.
     *
     * 층 뷰와 혼잡도 집계는 강의동만 대상으로 한다. 나머지는 경유·출발 지점이라
     * 층이 하나뿐이고 정원이 0이어서 같이 세면 수치가 흐려진다.
     */
    public boolean isLecture() {
        return kind == PlaceKind.LECTURE;
    }

    /**
     * 지도 픽셀 좌표. 캠퍼스 배치 자료에서 읽는다.
     *
     * 안전보행지도 이미지 기준이며 1픽셀 = 1.1063m 다 (이슈 #8).
     */
    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    /** 아래층부터 위층 순. */
    public List<Floor> getFloors() {
        return Collections.unmodifiableList(floors);
    }

    /** 1층. 건물 간 이동은 이 층을 경유한다. 없으면 가장 낮은 층. */
    public Floor getGroundFloor() {
        for (Floor floor : floors) {
            if (floor.isGround()) {
                return floor;
            }
        }
        return floors.isEmpty() ? null : floors.get(0);
    }

    public int getCapacity() {
        int total = 0;
        for (Floor floor : floors) {
            total += floor.getCapacity();
        }
        return total;
    }

    @Override
    public String toString() {
        return name;
    }
}
