package campusflow.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 캠퍼스 그래프. 노드는 {@link Floor}, 간선은 {@link Link} 다.
 *
 * 로딩이 끝나면 불변으로 취급한다. 인원 같은 가변 상태는 담지 않는다.
 *
 * 건물 간 {@code WALK} 간선은 거리 축척이 확정되기 전까지 비어 있다.
 * 그동안 그래프는 건물별로 분리된 조각들이며, 서로 다른 건물 사이 경로 탐색은
 * 빈 경로를 돌려준다. 호출부는 이 상황을 정상으로 다뤄야 한다.
 */
public class Campus {
    private final Map<String, Building> buildingsById = new LinkedHashMap<String, Building>();
    private final Map<String, Building> buildingsByName = new LinkedHashMap<String, Building>();
    private final Map<String, Floor> floorsById = new LinkedHashMap<String, Floor>();
    private final List<Link> links = new ArrayList<Link>();
    private final Map<Floor, List<Link>> adjacency = new HashMap<Floor, List<Link>>();

    public void addBuilding(Building building) {
        Building previous = buildingsByName.put(building.getName(), building);
        if (previous != null) {
            throw new IllegalArgumentException("건물 이름이 중복됩니다: " + building.getName());
        }
        buildingsById.put(building.getId(), building);
    }

    public void addFloor(Floor floor) {
        Floor previous = floorsById.put(floor.getId(), floor);
        if (previous != null) {
            throw new IllegalArgumentException("층 식별자가 중복됩니다: " + floor.getId());
        }
        floor.getBuilding().addFloor(floor);
        adjacency.put(floor, new ArrayList<Link>());
    }

    public void addLink(Link link) {
        links.add(link);
        adjacency.get(link.getFrom()).add(link);
        adjacency.get(link.getTo()).add(link);
    }

    public Building getBuilding(String nameOrId) {
        Building byName = buildingsByName.get(nameOrId);
        return byName != null ? byName : buildingsById.get(nameOrId);
    }

    public Floor getFloor(String floorId) {
        return floorsById.get(floorId);
    }

    public List<Building> getBuildings() {
        return Collections.unmodifiableList(new ArrayList<Building>(buildingsByName.values()));
    }

    public List<Floor> getFloors() {
        return Collections.unmodifiableList(new ArrayList<Floor>(floorsById.values()));
    }

    public List<Link> getLinks() {
        return Collections.unmodifiableList(links);
    }

    public List<Link> getAdjacentLinks(Floor floor) {
        List<Link> connected = adjacency.get(floor);
        if (connected == null) return Collections.emptyList();
        return Collections.unmodifiableList(connected);
    }

    /** 두 층을 직접 잇는 간선. 없으면 null. */
    public Link findLink(Floor a, Floor b) {
        List<Link> connected = adjacency.get(a);
        if (connected == null) return null;
        for (Link link : connected) {
            if (b.equals(link.getOther(a))) {
                return link;
            }
        }
        return null;
    }
}
