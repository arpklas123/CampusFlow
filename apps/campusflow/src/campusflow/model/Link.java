package campusflow.model;

/**
 * 두 층을 잇는 무향 간선. 불변이다.
 *
 * 통행 인원은 {@code simulation.Occupancy}가 따로 센다.
 * 객체 동일성으로 구분한다. 같은 두 층 사이의 별도 통로도 서로 다른 간선이다.
 */
public class Link {
    private final LinkType type;
    private final Floor from;
    private final Floor to;
    private final double distance;
    private final int capacity;

    public Link(LinkType type, Floor from, Floor to, double distance, int capacity) {
        this.type = type;
        this.from = from;
        this.to = to;
        this.distance = distance;
        this.capacity = capacity;
    }

    public LinkType getType() {
        return type;
    }

    public Floor getFrom() {
        return from;
    }

    public Floor getTo() {
        return to;
    }

    /** 거리(m). 계단은 층당 등가 거리다. */
    public double getDistance() {
        return distance;
    }

    public int getCapacity() {
        return capacity;
    }

    /** 이동 시간(분). 종류별 계산은 이 확장 지점에서만 바꾼다. */
    public double getTravelMinutes(double speedMetersPerSecond) {
        return distance / (Math.max(0.1, speedMetersPerSecond) * 60.0);
    }

    /** 시간 비용에 비례하는 보행 등가 거리. 기존 계단·보도의 동률을 보존한다. */
    public double getRoutingCost(double speedMetersPerSecond) {
        return distance;
    }

    /** 간선 진입 전 평균 대기. 보도 처리율로 발생하는 대기와는 별개다. */
    public double getWaitingMinutes() { return 0; }

    /** 반대쪽 끝. 주어진 층이 이 간선에 속하지 않으면 null. */
    public Floor getOther(Floor floor) {
        if (from.equals(floor)) return to;
        if (to.equals(floor)) return from;
        return null;
    }

    public String getName() {
        if (type == LinkType.STAIR && from.getBuilding() == to.getBuilding()) {
            return from.getBuilding().getName() + " "
                    + from.getLabel() + "F→" + to.getLabel() + "F";
        }
        if (type == LinkType.WALK) {
            return from.getBuilding().getName() + " ↔ " + to.getBuilding().getName();
        }
        return from.getId() + " → " + to.getId();
    }

    @Override
    public String toString() {
        return getName();
    }
}
