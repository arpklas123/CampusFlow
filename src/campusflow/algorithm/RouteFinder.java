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
 * 캠퍼스 그래프는 로딩 후 변하지 않고 노드도 51개뿐이다.
 * 그래서 출발 층별 탐색 결과를 통째로 캐싱한다 — 학생 8,096명이 매 틱
 * 경로를 물어도 실제 탐색은 출발 층 수만큼만 일어난다.
 */
public class RouteFinder {
    private final Campus campus;
    private final Map<Floor, Map<Floor, Floor>> previousByOrigin =
            new HashMap<Floor, Map<Floor, Floor>>();
    private final Map<Floor, Map<Floor, Double>> distanceByOrigin =
            new HashMap<Floor, Map<Floor, Double>>();

    public RouteFinder(Campus campus) {
        this.campus = campus;
    }

    /**
     * 최단 경로. 출발지를 포함하고 도착지로 끝난다.
     *
     * 경로가 없으면 빈 리스트를 돌려준다. 건물 간 {@code WALK} 간선이 아직 없어
     * 서로 다른 건물 사이는 정상적으로 빈 경로가 된다.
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

        Map<Floor, Floor> previous = resolve(origin);
        if (!previous.containsKey(destination)) {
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

    /** 경로 총거리(m). 경로가 없으면 0. */
    public double getDistance(Floor origin, Floor destination) {
        if (origin == null || destination == null) return 0.0;
        Double distance = resolveDistances(origin).get(destination);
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

    private Map<Floor, Floor> resolve(Floor origin) {
        Map<Floor, Floor> cached = previousByOrigin.get(origin);
        if (cached == null) {
            search(origin);
            cached = previousByOrigin.get(origin);
        }
        return cached;
    }

    private Map<Floor, Double> resolveDistances(Floor origin) {
        Map<Floor, Double> cached = distanceByOrigin.get(origin);
        if (cached == null) {
            search(origin);
            cached = distanceByOrigin.get(origin);
        }
        return cached;
    }

    /** 출발 층 하나에 대한 전체 탐색. 결과를 캐시에 넣는다. */
    private void search(Floor origin) {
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

        previousByOrigin.put(origin, previous);
        distanceByOrigin.put(origin, distance);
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
