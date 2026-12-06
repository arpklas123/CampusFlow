package campusflow.model;

/** 한 호기의 두 정차 층 사이를 환승 없이 잇는 이동. 대기는 탑승마다 한 번만 가산한다. */
public final class ElevatorLink extends Link {
    private final Elevator elevator;

    public ElevatorLink(Elevator elevator, Floor from, Floor to) {
        super(LinkType.ELEVATOR, from, to, elevator.distance(from, to), elevator.getCapacity());
        if (from == to || !elevator.getStops().contains(from) || !elevator.getStops().contains(to)) {
            throw new IllegalArgumentException("엘리베이터 간선은 해당 호기의 서로 다른 정차 층을 연결해야 합니다.");
        }
        this.elevator = elevator;
        if (!Double.isFinite(getTravelMinutes(1))) {
            throw new IllegalArgumentException("엘리베이터 이동 시간이 표현 가능한 범위를 넘습니다.");
        }
    }

    public Elevator getElevator() { return elevator; }

    @Override
    public double getWaitingMinutes() { return elevator.getWaitSeconds() / 60.0; }

    @Override
    public double getTravelMinutes(double walkingSpeed) {
        return getWaitingMinutes() + elevator.getDoorSeconds() / 60.0
                + getDistance() / elevator.getSpeed() / 60.0;
    }

    @Override
    public double getRoutingCost(double walkingSpeed) {
        return getTravelMinutes(walkingSpeed) * Math.max(0.1, walkingSpeed) * 60.0;
    }

    @Override
    public String getName() {
        return elevator.getBuilding().getName() + " 엘리베이터 " + elevator.getId()
                + " " + getFrom().getLabel() + "F↔" + getTo().getLabel() + "F";
    }
}
