package campusflow.simulation;

import campusflow.model.Floor;
import campusflow.model.Link;

import java.util.List;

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
    private final double[] cumulative;      // 각 간선 끝까지의 누적 거리(m)
    private final double totalDistance;
    private final double departure;         // 출발 시각(분)
    private final double duration;          // 총 소요 시간(분)

    public Transit(Floor origin, List<Link> links, double departure, double speedMetersPerSecond) {
        this.origin = origin;
        this.links = links;
        this.cumulative = new double[links.size()];
        double sum = 0.0;
        for (int i = 0; i < links.size(); i++) {
            sum += links.get(i).getDistance();
            cumulative[i] = sum;
        }
        this.totalDistance = sum;
        this.departure = departure;
        double metersPerMinute = Math.max(0.1, speedMetersPerSecond) * 60.0;
        this.duration = sum / metersPerMinute;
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

    public double getTotalDistance() {
        return totalDistance;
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
        double travelled = (minutes - departure) / duration * totalDistance;
        for (int i = 0; i < cumulative.length; i++) {
            if (travelled < cumulative[i]) {
                return links.get(i);
            }
        }
        return links.get(links.size() - 1);
    }

    /** 도착 층. 출발 층에서 경로를 따라 끝까지 간 지점이다. */
    public Floor getDestination() {
        Floor at = origin;
        for (Link link : links) {
            Floor next = link.getOther(at);
            if (next == null) return at;
            at = next;
        }
        return at;
    }
}
