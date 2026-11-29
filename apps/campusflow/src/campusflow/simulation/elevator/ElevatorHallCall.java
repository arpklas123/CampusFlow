package campusflow.simulation.elevator;

import campusflow.model.Floor;

/** 일반 호출식 배차기에 전달하는 입력. 탑승 전 목적층은 포함하지 않는다. */
public final class ElevatorHallCall {
    public enum Direction { UP, DOWN }

    private final String requestId;
    private final double requestedSeconds;
    private final Floor origin;
    private final Direction direction;

    ElevatorHallCall(String requestId, double requestedSeconds, Floor origin, Direction direction) {
        this.requestId = requestId;
        this.requestedSeconds = requestedSeconds;
        this.origin = origin;
        this.direction = direction;
    }

    public String getRequestId() { return requestId; }
    public double getRequestedSeconds() { return requestedSeconds; }
    public Floor getOrigin() { return origin; }
    public Direction getDirection() { return direction; }
}
