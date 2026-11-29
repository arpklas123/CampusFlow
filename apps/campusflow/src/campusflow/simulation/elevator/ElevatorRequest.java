package campusflow.simulation.elevator;

import campusflow.model.Elevator;
import campusflow.model.Floor;

/** 한 승객의 승강장 도착 요청. 시각은 자정 기준 초이며 목적층은 운행 엔진용이다. */
public final class ElevatorRequest {
    private final String id;
    private final double requestedSeconds;
    private final Floor origin;
    private final Floor destination;
    private final ElevatorHallCall hallCall;

    public ElevatorRequest(String id, double requestedSeconds, Floor origin, Floor destination) {
        if (id == null || id.trim().isEmpty() || !Double.isFinite(requestedSeconds)
                || requestedSeconds < 0 || origin == null || destination == null || origin.getBuilding() == null
                || origin.getBuilding() != destination.getBuilding()
                || Elevator.level(origin) == Elevator.level(destination)) {
            throw new IllegalArgumentException("승강기 요청의 식별자·도착 시각·같은 건물의 서로 다른 층을 확인하세요.");
        }
        this.id = id.trim();
        this.requestedSeconds = requestedSeconds == 0 ? 0 : requestedSeconds;
        this.origin = origin;
        this.destination = destination;
        this.hallCall = new ElevatorHallCall(this.id, this.requestedSeconds, origin,
                Elevator.level(destination) > Elevator.level(origin)
                        ? ElevatorHallCall.Direction.UP : ElevatorHallCall.Direction.DOWN);
    }

    public String getId() { return id; }
    public double getRequestedSeconds() { return requestedSeconds; }
    public Floor getOrigin() { return origin; }
    public Floor getDestination() { return destination; }
    public ElevatorHallCall getHallCall() { return hallCall; }
}
