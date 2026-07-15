package campusflow.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Campus {
    private final Map<String, Building> buildingsByName = new HashMap<String, Building>();
    private final Map<String, Building> buildingsById = new HashMap<String, Building>();
    private final List<Path> paths = new ArrayList<Path>();
    private final Map<Building, List<Path>> adjacency = new HashMap<Building, List<Path>>();

    public void addBuilding(Building building) {
        buildingsByName.put(building.getName(), building);
        buildingsById.put(building.getId(), building);
        adjacency.put(building, new ArrayList<Path>());
    }

    public void addPath(String fromName, String toName, double distance, int capacity) {
        Building from = getBuilding(fromName);
        Building to = getBuilding(toName);
        if (from == null || to == null) {
            throw new IllegalArgumentException("존재하지 않는 건물 경로입니다: " + fromName + " - " + toName);
        }
        Path path = new Path(from, to, distance, capacity);
        paths.add(path);
        adjacency.get(from).add(path);
        adjacency.get(to).add(path);
    }

    public Building getBuilding(String nameOrId) {
        Building byName = buildingsByName.get(nameOrId);
        if (byName != null) return byName;
        return buildingsById.get(nameOrId);
    }

    public Path findPath(Building a, Building b) {
        List<Path> connected = adjacency.get(a);
        if (connected == null) return null;
        for (Path path : connected) {
            if (b.equals(path.getOther(a))) {
                return path;
            }
        }
        return null;
    }

    public Collection<Building> getBuildings() {
        return Collections.unmodifiableCollection(buildingsByName.values());
    }

    public List<Path> getPaths() {
        return Collections.unmodifiableList(paths);
    }

    public List<Path> getAdjacentPaths(Building building) {
        List<Path> connected = adjacency.get(building);
        if (connected == null) return Collections.emptyList();
        return Collections.unmodifiableList(connected);
    }

    public void resetPeople() {
        for (Building building : buildingsByName.values()) {
            building.resetPeople();
        }
        for (Path path : paths) {
            path.resetPeople();
        }
    }
}
