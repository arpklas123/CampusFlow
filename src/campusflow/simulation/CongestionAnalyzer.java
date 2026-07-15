package campusflow.simulation;

import campusflow.model.Building;
import campusflow.model.CongestionLevel;
import campusflow.model.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class CongestionAnalyzer {
    private static final double MEDIUM_THRESHOLD = 0.50;
    private static final double HIGH_THRESHOLD = 0.80;

    public CongestionLevel analyzeBuilding(Building building) {
        return toLevel(building.getCongestionRatio());
    }

    public CongestionLevel analyzePath(Path path) {
        return toLevel(path.getCongestionRatio());
    }

    public boolean isBottleneck(Path path) {
        return analyzePath(path) == CongestionLevel.HIGH;
    }

    public List<Path> findBottleneckPaths(List<Path> paths) {
        List<Path> bottlenecks = new ArrayList<Path>();
        for (Path path : paths) {
            if (isBottleneck(path)) {
                bottlenecks.add(path);
            }
        }
        Collections.sort(bottlenecks, new Comparator<Path>() {
            @Override
            public int compare(Path a, Path b) {
                return Double.compare(b.getCongestionRatio(), a.getCongestionRatio());
            }
        });
        return bottlenecks;
    }

    private CongestionLevel toLevel(double ratio) {
        if (ratio >= HIGH_THRESHOLD) return CongestionLevel.HIGH;
        if (ratio >= MEDIUM_THRESHOLD) return CongestionLevel.MEDIUM;
        return CongestionLevel.LOW;
    }
}
