package campusflow.algorithm;

import campusflow.model.*;
import java.util.*;

/** 선택용 보행/계단 최단 경로. 조회마다 지역 상태를 사용하며 등록 간선을 반환한다. */
public final class PedestrianPathFinder {
    private PedestrianPathFinder() { }
    /** 도달 불가는 null, 같은 층은 빈 경로. walkOnly가 아니면 출발 건물 내부로 한정한다. */
    public static List<Link> find(Campus campus, Floor origin, Floor destination, double speed,
            double upWeight, double downWeight, boolean walkOnly) {
        if (campus == null || origin == null || destination == null || campus.getFloor(origin.getId()) != origin
                || campus.getFloor(destination.getId()) != destination || !Double.isFinite(speed) || speed < 0.1
                || !valid(upWeight) || !valid(downWeight)) throw new IllegalArgumentException("보행 경로 입력을 확인하세요.");
        final Map<Floor, Double> distance = new HashMap<Floor, Double>();
        Map<Floor, Link> previous = new HashMap<Floor, Link>();
        Set<Floor> done = new HashSet<Floor>();
        distance.put(origin, 0.0);
        while (true) {
            Floor current = null;
            for (Floor floor : campus.getFloors()) {
                if (!done.contains(floor) && distance.containsKey(floor)
                        && (current == null || distance.get(floor) < distance.get(current)
                        || (distance.get(floor).equals(distance.get(current)) && floor.getId().compareTo(current.getId()) < 0))) current = floor;
            }
            if (current == null) return null;
            if (current == destination) break;
            done.add(current);
            for (Link link : campus.getAdjacentLinks(current)) {
                if (link.getType() != LinkType.WALK && (walkOnly || link.getType() != LinkType.STAIR)) continue;
                Floor next = link.getOther(current);
                if (!walkOnly && next.getBuilding() != origin.getBuilding()) continue;
                double time = link.getTravelMinutes(speed) * 60;
                if (!valid(time) || (link.getDistance() > 0 && time == 0) || link.getWaitingMinutes() != 0) {
                    throw new IllegalArgumentException("보행 시간·평균 대기 입력이 지원 범위를 벗어났습니다.");
                }
                double weight = link.getType() == LinkType.STAIR
                        ? (Elevator.level(next) > Elevator.level(current) ? upWeight : downWeight) : 1;
                double cost = distance.get(current) + time * weight;
                if (!valid(cost)) throw new IllegalArgumentException("보행 선택 비용을 표현할 수 없습니다.");
                if (!distance.containsKey(next) || cost < distance.get(next)) {
                    distance.put(next, cost); previous.put(next, link);
                }
            }
        }
        List<Link> result = new ArrayList<Link>();
        for (Floor at = destination; at != origin;) {
            Link link = previous.get(at); result.add(link); at = link.getOther(at);
        }
        Collections.reverse(result);
        return Collections.unmodifiableList(result);
    }
    private static boolean valid(double value) { return Double.isFinite(value) && value >= 0; }
}
