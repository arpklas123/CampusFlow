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
 */
public class Building {
    private final String id;
    private final String name;
    private final int x;
    private final int y;
    private final List<Floor> floors = new ArrayList<Floor>();

    public Building(String id, String name, int x, int y) {
        this.id = id;
        this.name = name;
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

    /**
     * 지도 픽셀 좌표. 캠퍼스 배치 자료에서 읽는다.
     *
     * 미터 환산 축척이 아직 확정되지 않아 현재 데이터에는 0이 들어있다.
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
