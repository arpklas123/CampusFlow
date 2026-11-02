package campusflow.simulation;

import campusflow.model.Floor;
import campusflow.model.Building;
import campusflow.model.Link;

import java.util.HashMap;
import java.util.Map;

/**
 * 한 시점의 인원 집계.
 *
 * 시뮬레이션에서 변하는 것은 여기뿐이다. 도메인 모델({@code Floor}, {@code Link})은
 * 인원을 들고 있지 않으므로, 스냅샷을 몇 개 만들어 나란히 놓고 비교할 수 있다.
 */
public class Occupancy {
    private final Map<Floor, Integer> floorCounts = new HashMap<Floor, Integer>();
    private final Map<Link, Integer> linkCounts = new HashMap<Link, Integer>();
    private final Map<Floor, Integer> queueCounts = new HashMap<Floor, Integer>();

    /** 진입 전 대기는 해당 노드에 위치하되 이동 중 인원의 하위 상태다. */
    public void addQueuedAt(Floor floor, int count) {
        queueCounts.put(floor, getQueuedAt(floor) + count);
    }

    public int getQueuedAt(Floor floor) {
        Integer count = queueCounts.get(floor);
        return count == null ? 0 : count;
    }

    public int getTotalQueued() {
        int total = 0;
        for (Integer count : queueCounts.values()) total += count;
        return total;
    }

    public void addToFloor(Floor floor, int count) {
        Integer current = floorCounts.get(floor);
        floorCounts.put(floor, (current == null ? 0 : current) + count);
    }

    public void addToLink(Link link, int count) {
        Integer current = linkCounts.get(link);
        linkCounts.put(link, (current == null ? 0 : current) + count);
    }

    public int getFloorCount(Floor floor) {
        Integer count = floorCounts.get(floor);
        return count == null ? 0 : count;
    }

    public int getLinkCount(Link link) {
        Integer count = linkCounts.get(link);
        return count == null ? 0 : count;
    }

    /** 건물 전체 인원 — 소속 층의 합. */
    public int getBuildingCount(Building building) {
        int total = 0;
        for (Floor floor : building.getFloors()) {
            total += getFloorCount(floor);
        }
        return total;
    }

    public int getTotalOnFloors() {
        int total = 0;
        for (Integer count : floorCounts.values()) {
            total += count;
        }
        return total;
    }

    public int getTotalOnLinks() {
        int total = 0;
        for (Integer count : linkCounts.values()) {
            total += count;
        }
        return total;
    }
}
