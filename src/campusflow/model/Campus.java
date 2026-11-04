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
 * 건물 간 WALK 간선은 확정 축척으로 생성된다.
 * 층은 ID당 한 인스턴스만 등록한다. 간선과 점유 맵은 이 등록 객체를 공유한다.
 */
public class Campus {
    private final Map<String, Building> buildingsById = new LinkedHashMap<String, Building>();
    private final Map<String, Building> buildingsByName = new LinkedHashMap<String, Building>();
    private final Map<String, Floor> floorsById = new LinkedHashMap<String, Floor>();
    private final List<Link> links = new ArrayList<Link>();
    private final Map<Floor, List<Link>> adjacency = new HashMap<Floor, List<Link>>();
    private final Map<String, Elevator> elevators = new LinkedHashMap<String, Elevator>();

    /** 전체 호기와 간선을 검증한 뒤 등록한다. 중간 상태는 남기지 않는다. */
    public void addElevator(Elevator elevator) {
        if (elevators.containsKey(elevator.getId())) {
            throw new IllegalArgumentException("엘리베이터 번호가 중복됩니다: " + elevator.getId());
        }
        List<Floor> stops = elevator.getStops();
        List<Link> additions = new ArrayList<Link>();
        for (Floor floor : stops) {
            if (floorsById.get(floor.getId()) != floor) {
                throw new IllegalArgumentException("엘리베이터는 등록된 층 객체를 참조해야 합니다: " + floor.getId());
            }
        }
        for (int i = 0; i < stops.size(); i++) {
            for (int j = i + 1; j < stops.size(); j++) {
                additions.add(new ElevatorLink(elevator, stops.get(i), stops.get(j)));
            }
        }
        elevators.put(elevator.getId(), elevator);
        for (Link link : additions) addLink(link);
    }

    public List<Elevator> getElevators() {
        return Collections.unmodifiableList(new ArrayList<Elevator>(elevators.values()));
    }

    public void addBuilding(Building building) {
        if (buildingsByName.containsKey(building.getName())) {
            throw new IllegalArgumentException("건물 이름이 중복됩니다: " + building.getName());
        }
        if (buildingsById.containsKey(building.getId())) {
            throw new IllegalArgumentException("건물 식별자가 중복됩니다: " + building.getId());
        }
        buildingsByName.put(building.getName(), building);
        buildingsById.put(building.getId(), building);
    }

    public void addFloor(Floor floor) {
        if (floorsById.containsKey(floor.getId())) {
            throw new IllegalArgumentException("층 식별자가 중복됩니다: " + floor.getId());
        }
        if (buildingsById.get(floor.getBuilding().getId()) != floor.getBuilding()) {
            throw new IllegalArgumentException("등록되지 않은 건물의 층입니다: " + floor.getId());
        }
        floor.getBuilding().addFloor(floor);
        floorsById.put(floor.getId(), floor);
        adjacency.put(floor, new ArrayList<Link>());
    }

    public void addLink(Link link) {
        if (link.getType() == LinkType.ELEVATOR && (!(link instanceof ElevatorLink)
                || elevators.get(((ElevatorLink) link).getElevator().getId()) != ((ElevatorLink) link).getElevator())) {
            throw new IllegalArgumentException("엘리베이터 간선은 등록된 호기의 간선이어야 합니다.");
        }
        if (floorsById.get(link.getFrom().getId()) != link.getFrom()
                || floorsById.get(link.getTo().getId()) != link.getTo()) {
            throw new IllegalArgumentException("간선은 등록된 층 인스턴스를 참조해야 합니다.");
        }
        if (links.contains(link)) {
            throw new IllegalArgumentException("이미 등록된 간선입니다: " + link.getName());
        }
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

    /** 종류를 지정한 직접 연결 조회. 병렬 이동 수단을 혼동하지 않는다. */
    public Link findLink(Floor a, Floor b, LinkType type) {
        for (Link link : getAdjacentLinks(a)) {
            if (link.getType() == type && link.getOther(a) == b) return link;
        }
        return null;
    }

    public List<Link> findLinks(Floor a, Floor b) {
        List<Link> matches = new ArrayList<Link>();
        for (Link link : getAdjacentLinks(a)) {
            if (link.getOther(a) == b) matches.add(link);
        }
        return Collections.unmodifiableList(matches);
    }
}
