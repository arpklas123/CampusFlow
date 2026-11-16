package campusflow.simulation;

import campusflow.model.Floor;
import campusflow.model.Link;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;

/**
 * 한 번의 이동. 언제 출발해 어느 간선을 언제 지나는지를 담는다.
 *
 * 예전에는 이동 중인 학생이 경로상 모든 간선을 이동 구간 내내 점유했다.
 * 그래서 쉬는시간에 흩어질 인원이 한 시점에 전부 잡혀 계단 부하가 정원의 20배까지 나왔다.
 * 지금은 실제로 그 간선 위에 있는 순간에만 계상한다.
 */
public class Transit {
    private final Floor origin;
    private final List<Link> links;
    private final double[] cumulative;      // 각 간선 끝까지의 누적 소요 시간(분)
    private final double departure;         // 출발 시각(분)
    private final double duration;          // 총 소요 시간(분)

    public Transit(Floor origin, List<Link> links, double departure, double speedMetersPerSecond) {
        this.origin = origin;
        this.links = Collections.unmodifiableList(new ArrayList<Link>(links));
        this.cumulative = new double[links.size()];
        double sum = 0.0;
        for (int i = 0; i < links.size(); i++) {
            sum += links.get(i).getTravelMinutes(speedMetersPerSecond);
            cumulative[i] = sum;
        }
        this.departure = departure;
        this.duration = sum;
    }

    public Floor getOrigin() {
        return origin;
    }

    public double getDeparture() {
        return departure;
    }

    public double getDuration() {
        return duration;
    }

    public double getArrival() {
        return departure + duration;
    }

    /** 그 시각에 아직 이동 중인가. */
    public boolean isInTransitAt(double minutes) {
        return minutes >= departure && minutes < getArrival();
    }

    /**
     * 그 시각에 점유 중인 간선. 이동 중이 아니면 null.
     *
     * 출발 후 흐른 시간에 비례해 경로를 따라간 지점이 어느 간선 위인지 찾는다.
     */
    public Link getLinkAt(double minutes) {
        if (!isInTransitAt(minutes) || links.isEmpty()) {
            return null;
        }
        if (duration <= 0.0) {
            return links.get(0);
        }
        double travelled = minutes - departure;
        for (int i = 0; i < cumulative.length; i++) {
            if (travelled < cumulative[i] - 1e-9) {
                double started = i == 0 ? 0 : cumulative[i - 1];
                if (travelled < started + links.get(i).getWaitingMinutes() - 1e-9) return null;
                return links.get(i);
            }
        }
        return links.get(links.size() - 1);
    }

    /** 간선 진입 전 평균 대기가 있으면 승강장 층을 반환한다. */
    public Floor getWaitingFloorAt(double minutes) {
        if (!isInTransitAt(minutes)) return null;
        Floor floor = origin;
        double elapsed = minutes - departure;
        for (int i = 0; i < links.size(); i++) {
            double started = i == 0 ? 0 : cumulative[i - 1];
            if (elapsed < cumulative[i] - 1e-9) {
                return elapsed < started + links.get(i).getWaitingMinutes() - 1e-9 ? floor : null;
            }
            floor = links.get(i).getOther(floor);
        }
        return null;
    }

}
