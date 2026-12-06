package campusflow.algorithm;

import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** 시간에 비례하는 비용의 Dijkstra. 선택 간선을 생성 시 계산하고 읽기 전용으로 보관한다. */
public class RouteFinder {
    private final Campus campus;
    private final double walkingSpeed;
    private final campusflow.model.Building onFootBuilding;
    private final Map<Floor, Map<Floor, Link>> previousByOrigin;
    private final Map<Floor, Map<Floor, Double>> distanceByOrigin;

    public RouteFinder(Campus campus) {
        this(campus, 1.3);
    }

    public RouteFinder(Campus campus, double walkingSpeed) {
        this(campus,walkingSpeed,null);
    }

    /** 같은 건물의 등록 WALK/STAIR만 기존 탐색으로 비교한다. 전체 캠퍼스 재계산은 하지 않는다. */
    public static RouteFinder withinBuildingOnFoot(Campus campus, campusflow.model.Building building, double speed) {
        if(campus==null || building==null || campus.getBuilding(building.getId())!=building || !Double.isFinite(speed) || speed<0.1)
            throw new IllegalArgumentException("등록 건물과 유한한 보행 속도가 필요합니다.");
        return new RouteFinder(campus,speed,building);
    }
    private RouteFinder(Campus campus, double walkingSpeed, campusflow.model.Building onFootBuilding) {
        this.onFootBuilding=onFootBuilding;
        this.campus = campus;
        this.walkingSpeed = Math.max(0.1, walkingSpeed);
        Map<Floor, Map<Floor, Link>> previous = new HashMap<Floor, Map<Floor, Link>>();
        Map<Floor, Map<Floor, Double>> distances = new HashMap<Floor, Map<Floor, Double>>();
        for (Floor origin : onFootBuilding==null?campus.getFloors():onFootBuilding.getFloors()) {
            Search search = search(origin);
            previous.put(origin, Collections.unmodifiableMap(search.previous));
            distances.put(origin, Collections.unmodifiableMap(search.physical));
        }
        previousByOrigin = Collections.unmodifiableMap(previous);
        distanceByOrigin = Collections.unmodifiableMap(distances);
    }

    /** 출발 층을 포함한 경로. 서로 닿지 않으면 빈 리스트. */
    public List<Floor> findRoute(Floor origin, Floor destination) {
        if (origin == null || destination == null) return Collections.emptyList();
        if (origin == destination) return Collections.singletonList(origin);
        List<Link> links = findLinks(origin, destination);
        if (links.isEmpty()) return Collections.emptyList();
        List<Floor> floors = new ArrayList<Floor>();
        Floor current = origin;
        floors.add(current);
        for (Link link : links) {
            current = link.getOther(current);
            floors.add(current);
        }
        return Collections.unmodifiableList(floors);
    }

    /** 실제 선택한 등록 간선 객체. 병렬 이동 수단을 다시 추측하지 않는다. */
    public List<Link> findLinks(Floor origin, Floor destination) {
        if (origin == null || destination == null || origin == destination) {
            return Collections.emptyList();
        }
        Map<Floor, Link> previous = previousByOrigin.get(origin);
        if (previous == null || !previous.containsKey(destination)) return Collections.emptyList();
        List<Link> result = new ArrayList<Link>();
        Floor step = destination;
        while (step != origin) {
            Link link = previous.get(step);
            if (link == null) return Collections.emptyList();
            result.add(link);
            step = link.getOther(step);
        }
        Collections.reverse(result);
        return Collections.unmodifiableList(result);
    }

    /** 선택 경로의 물리 거리. 경로가 없거나 같은 층이면 0. */
    public double getDistance(Floor origin, Floor destination) {
        Map<Floor, Double> distances = distanceByOrigin.get(origin);
        if (distances == null) return 0;
        Double distance = distances.get(destination);
        return distance == null ? 0 : distance;
    }

    public double getTravelMinutes(Floor origin, Floor destination) {
        double duration = 0;
        for (Link link : findLinks(origin, destination)) duration += link.getTravelMinutes(walkingSpeed);
        return duration;
    }

    /** 기존 호출 호환용. 인접 층 사이에서도 현재 속도의 최소 시간 간선을 고른다. */
    public List<Link> toLinks(List<Floor> route) {
        if (route == null || route.size() < 2) return Collections.emptyList();
        List<Link> result = new ArrayList<Link>();
        for (int i = 0; i + 1 < route.size(); i++) {
            Link best = null;
            for (Link link : campus.findLinks(route.get(i), route.get(i + 1))) {
                if(!allowed(link))continue;
                if (best == null || link.getRoutingCost(walkingSpeed) < best.getRoutingCost(walkingSpeed)) {
                    best = link;
                }
            }
            if (best == null) return Collections.emptyList();
            result.add(best);
        }
        return Collections.unmodifiableList(result);
    }

    private boolean allowed(Link link) {
        return onFootBuilding==null || link.getType()!=campusflow.model.LinkType.ELEVATOR
                && link.getFrom().getBuilding()==onFootBuilding && link.getTo().getBuilding()==onFootBuilding;
    }

    private Search search(Floor origin) {
        Map<Floor, Double> distance = new HashMap<Floor, Double>();
        Map<Floor, Double> physical = new HashMap<Floor, Double>();
        Map<Floor, Link> previous = new HashMap<Floor, Link>();
        PriorityQueue<Step> queue = new PriorityQueue<Step>(11, new Comparator<Step>() {
            public int compare(Step a, Step b) { return Double.compare(a.cost, b.cost); }
        });
        distance.put(origin, 0.0);
        physical.put(origin, 0.0);
        queue.add(new Step(origin, 0));
        while (!queue.isEmpty()) {
            Step current = queue.remove();
            if (current.cost > distance.get(current.floor)) continue;
            for (Link link : campus.getAdjacentLinks(current.floor)) {
                if(!allowed(link))continue;
                Floor next = link.getOther(current.floor);
                double cost = link.getRoutingCost(walkingSpeed);
                if (!Double.isFinite(cost) || cost < 0) {
                    throw new IllegalArgumentException("이동 비용은 유한한 0 이상 값이어야 합니다: " + link.getName());
                }
                double candidate = current.cost + cost;
                Double best = distance.get(next);
                if (best == null || candidate < best) {
                    distance.put(next, candidate);
                    previous.put(next, link);
                    physical.put(next, physical.get(current.floor) + link.getDistance());
                    queue.add(new Step(next, candidate));
                }
            }
        }
        return new Search(previous, physical);
    }

    private static final class Search {
        final Map<Floor, Link> previous;
        final Map<Floor, Double> physical;
        Search(Map<Floor, Link> previous, Map<Floor, Double> physical) {
            this.previous = previous; this.physical = physical;
        }
    }

    private static final class Step {
        final Floor floor;
        final double cost;
        Step(Floor floor, double cost) { this.floor = floor; this.cost = cost; }
    }
}
