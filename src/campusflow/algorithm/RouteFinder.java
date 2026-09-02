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

/**
 * 거리 가중 Dijkstra 최단 경로.
 *
 * 캠퍼스 그래프는 로딩 후 변하지 않으므로 <b>생성 시점에 모든 출발 층을 미리 계산해
 * 두고 이후에는 읽기만 한다.</b> 학생 8,096명이 매 틱 경로를 물어도 실제 탐색은
 * 출발 층 수만큼만, 그것도 생성 때 한 번만 일어난다.
 *
 * <p><b>조회는 내부 상태를 바꾸지 않는다.</b> 예전에는 지연 채움이라 조회할 때마다
 * {@code HashMap} 에 쓰기가 일어났고, 재생 타이머(EDT)와 하루 추이 계산
 * ({@code SwingWorker})이 같은 엔진을 동시에 쓰면서 리사이즈 중 항목이 사라져
 * {@code resolve()} 가 {@code null} 을 돌려주는 일이 있었다 (docs/DEFECTS.md 결함 1).
 * 읽기가 쓰기를 일으키지 않으면 그 경로 자체가 없어진다.
 *
 * <p>락을 걸어 지연 채움을 유지하는 방법도 있지만, {@code CLAUDE.md} 가
 * <i>"가변 상태는 {@code Occupancy} 하나뿐"</i> 이라고 못박고 있고 이 캐시가 그 규약의
 * 유일한 예외였다. 예외를 없애는 쪽을 택했다.
 */
public class RouteFinder {
    private final Campus campus;
    private final Map<Floor, Map<Floor, Floor>> previousByOrigin;
    private final Map<Floor, Map<Floor, Double>> distanceByOrigin;

    public RouteFinder(Campus campus) {
        this.campus = campus;

        List<Floor> floors = campus.getFloors();
        Map<Floor, Map<Floor, Floor>> previous =
                new HashMap<Floor, Map<Floor, Floor>>(floors.size() * 2);
        Map<Floor, Map<Floor, Double>> distances =
                new HashMap<Floor, Map<Floor, Double>>(floors.size() * 2);

        for (Floor origin : floors) {
            Search result = search(origin);
            previous.put(origin, Collections.unmodifiableMap(result.previous));
            distances.put(origin, Collections.unmodifiableMap(result.distance));
        }

        this.previousByOrigin = Collections.unmodifiableMap(previous);
        this.distanceByOrigin = Collections.unmodifiableMap(distances);
    }

    /**
     * 최단 경로. 출발지를 포함하고 도착지로 끝난다.
     *
     * 경로가 없으면 빈 리스트를 돌려준다. 서로 닿지 않는 두 층 사이는 정상적으로
     * 빈 경로가 된다.
     */
    public List<Floor> findRoute(Floor origin, Floor destination) {
        if (origin == null || destination == null) {
            return Collections.emptyList();
        }
        if (origin.equals(destination)) {
            List<Floor> single = new ArrayList<Floor>(1);
            single.add(origin);
            return single;
        }

        Map<Floor, Floor> previous = previousByOrigin.get(origin);
        if (previous == null || !previous.containsKey(destination)) {
            return Collections.emptyList();
        }

        List<Floor> route = new ArrayList<Floor>();
        Floor step = destination;
        route.add(step);
        while (previous.containsKey(step)) {
            step = previous.get(step);
            route.add(step);
        }
        Collections.reverse(route);
        return route;
    }

    /**
     * 경로 총거리(m). 경로가 없으면 0.
     *
     * 같은 층일 때도 0 이므로 <b>거리만 보고 "닿는가"를 판단하면 안 된다.</b>
     * 그 판단은 {@link #findRoute} 로 한다.
     */
    public double getDistance(Floor origin, Floor destination) {
        if (origin == null || destination == null) return 0.0;
        Map<Floor, Double> distances = distanceByOrigin.get(origin);
        if (distances == null) return 0.0;
        Double distance = distances.get(destination);
        return distance == null || distance == Double.MAX_VALUE ? 0.0 : distance;
    }

    /** 경로상 인접 층을 잇는 간선들. */
    public List<Link> toLinks(List<Floor> route) {
        if (route.size() < 2) return Collections.emptyList();
        List<Link> links = new ArrayList<Link>(route.size() - 1);
        for (int i = 0; i < route.size() - 1; i++) {
            Link link = campus.findLink(route.get(i), route.get(i + 1));
            if (link != null) {
                links.add(link);
            }
        }
        return links;
    }

    /** 출발 층 하나에 대한 전체 탐색. 결과를 돌려주기만 하고 공유 상태를 건드리지 않는다. */
    private Search search(Floor origin) {
        Map<Floor, Double> distance = new HashMap<Floor, Double>();
        Map<Floor, Floor> previous = new HashMap<Floor, Floor>();
        PriorityQueue<Step> queue = new PriorityQueue<Step>(11, new Comparator<Step>() {
            @Override
            public int compare(Step a, Step b) {
                return Double.compare(a.distance, b.distance);
            }
        });

        distance.put(origin, 0.0);
        queue.add(new Step(origin, 0.0));

        while (!queue.isEmpty()) {
            Step current = queue.poll();
            Double known = distance.get(current.floor);
            if (known != null && current.distance > known) continue;

            for (Link link : campus.getAdjacentLinks(current.floor)) {
                Floor next = link.getOther(current.floor);
                if (next == null) continue;
                double candidate = current.distance + link.getDistance();
                Double best = distance.get(next);
                if (best == null || candidate < best) {
                    distance.put(next, candidate);
                    previous.put(next, current.floor);
                    queue.add(new Step(next, candidate));
                }
            }
        }

        return new Search(previous, distance);
    }

    /** 탐색 결과 한 벌. */
    private static class Search {
        private final Map<Floor, Floor> previous;
        private final Map<Floor, Double> distance;

        private Search(Map<Floor, Floor> previous, Map<Floor, Double> distance) {
            this.previous = previous;
            this.distance = distance;
        }
    }

    private static class Step {
        private final Floor floor;
        private final double distance;

        private Step(Floor floor, double distance) {
            this.floor = floor;
            this.distance = distance;
        }
    }
}
