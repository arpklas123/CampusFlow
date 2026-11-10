package campusflow.simulation;

import campusflow.model.Building;
import campusflow.model.CongestionLevel;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 인원 대비 수용 인원 비율로 혼잡도를 판정한다.
 *
 * 인원은 {@link Occupancy}에서 받는다. 도메인 객체는 인원을 들고 있지 않다.
 */
public class CongestionAnalyzer {
    private static final double MEDIUM_THRESHOLD = 0.50;
    private static final double HIGH_THRESHOLD = 0.80;

    public double getRatio(int count, int capacity) {
        if (capacity <= 0) return 0.0;
        return (double) count / capacity;
    }

    public CongestionLevel toLevel(double ratio) {
        if (ratio >= HIGH_THRESHOLD) return CongestionLevel.HIGH;
        if (ratio >= MEDIUM_THRESHOLD) return CongestionLevel.MEDIUM;
        return CongestionLevel.LOW;
    }

    public double getFloorRatio(Floor floor, Occupancy occupancy) {
        return getRatio(occupancy.getFloorCount(floor), floor.getCapacity());
    }

    public CongestionLevel analyzeFloor(Floor floor, Occupancy occupancy) {
        return toLevel(getFloorRatio(floor, occupancy));
    }

    public double getLinkRatio(Link link, Occupancy occupancy) {
        // 평균 대기 모델의 동시 이용 수요를 실제 객실 점유율로 표시하지 않는다.
        if (link.getType() == LinkType.ELEVATOR) return 0;
        return getRatio(occupancy.getLinkCount(link), link.getCapacity());
    }

    public CongestionLevel analyzeLink(Link link, Occupancy occupancy) {
        return toLevel(getLinkRatio(link, occupancy));
    }

    public double getBuildingRatio(Building building, Occupancy occupancy) {
        return getRatio(occupancy.getBuildingCount(building), building.getCapacity());
    }

    public CongestionLevel analyzeBuilding(Building building, Occupancy occupancy) {
        return toLevel(getBuildingRatio(building, occupancy));
    }

    public boolean isBottleneck(Link link, Occupancy occupancy) {
        return analyzeLink(link, occupancy) == CongestionLevel.HIGH;
    }

    /** 혼잡한 순으로 정렬된 병목 간선 목록. */
    public List<Link> findBottlenecks(List<Link> links, final Occupancy occupancy) {
        List<Link> bottlenecks = new ArrayList<Link>();
        for (Link link : links) {
            if (isBottleneck(link, occupancy)) {
                bottlenecks.add(link);
            }
        }
        Collections.sort(bottlenecks, new Comparator<Link>() {
            @Override
            public int compare(Link a, Link b) {
                return Double.compare(getLinkRatio(b, occupancy), getLinkRatio(a, occupancy));
            }
        });
        return bottlenecks;
    }
}
