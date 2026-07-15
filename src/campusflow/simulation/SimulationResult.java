package campusflow.simulation;

import campusflow.model.Building;
import campusflow.model.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SimulationResult {
    private final int timeMinutes;
    private final List<String> movementLogs = new ArrayList<String>();
    private final List<Path> bottleneckPaths = new ArrayList<Path>();
    private final List<Building> changedBuildings = new ArrayList<Building>();

    public SimulationResult(int timeMinutes) {
        this.timeMinutes = timeMinutes;
    }

    public int getTimeMinutes() {
        return timeMinutes;
    }

    public void addMovementLog(String log) {
        movementLogs.add(log);
    }

    public List<String> getMovementLogs() {
        return Collections.unmodifiableList(movementLogs);
    }

    public void addBottleneckPath(Path path) {
        bottleneckPaths.add(path);
    }

    public List<Path> getBottleneckPaths() {
        return Collections.unmodifiableList(bottleneckPaths);
    }

    public void addChangedBuilding(Building building) {
        if (!changedBuildings.contains(building)) {
            changedBuildings.add(building);
        }
    }

    public List<Building> getChangedBuildings() {
        return Collections.unmodifiableList(changedBuildings);
    }
}
