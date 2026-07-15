package campusflow.algorithm;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public class RouteFinder {
    private final Campus campus;

    public RouteFinder(Campus campus) {
        this.campus = campus;
    }

    public List<Building> findShortestRoute(Building start, Building destination) {
        if (start == null || destination == null) {
            return Collections.emptyList();
        }
        if (start.equals(destination)) {
            List<Building> same = new ArrayList<Building>();
            same.add(start);
            return same;
        }

        Map<Building, Double> distance = new HashMap<Building, Double>();
        Map<Building, Building> previous = new HashMap<Building, Building>();
        PriorityQueue<NodeDistance> queue = new PriorityQueue<NodeDistance>(new Comparator<NodeDistance>() {
            @Override
            public int compare(NodeDistance a, NodeDistance b) {
                return Double.compare(a.distance, b.distance);
            }
        });

        for (Building building : campus.getBuildings()) {
            distance.put(building, Double.MAX_VALUE);
        }
        distance.put(start, 0.0);
        queue.add(new NodeDistance(start, 0.0));

        while (!queue.isEmpty()) {
            NodeDistance current = queue.poll();
            if (current.distance > distance.get(current.building)) continue;
            if (current.building.equals(destination)) break;

            for (Path path : campus.getAdjacentPaths(current.building)) {
                Building next = path.getOther(current.building);
                double newDistance = current.distance + path.getDistance();
                if (newDistance < distance.get(next)) {
                    distance.put(next, newDistance);
                    previous.put(next, current.building);
                    queue.add(new NodeDistance(next, newDistance));
                }
            }
        }

        if (!previous.containsKey(destination)) {
            return Collections.emptyList();
        }

        List<Building> route = new ArrayList<Building>();
        Building step = destination;
        route.add(step);
        while (previous.containsKey(step)) {
            step = previous.get(step);
            route.add(step);
        }
        Collections.reverse(route);
        return route;
    }

    public double calculateDistance(List<Building> route) {
        double total = 0.0;
        for (int i = 0; i < route.size() - 1; i++) {
            Path path = campus.findPath(route.get(i), route.get(i + 1));
            if (path != null) total += path.getDistance();
        }
        return total;
    }

    private static class NodeDistance {
        private final Building building;
        private final double distance;

        private NodeDistance(Building building, double distance) {
            this.building = building;
            this.distance = distance;
        }
    }
}
