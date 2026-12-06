package campusflow.simulation.elevator;

import campusflow.model.Floor;

/** 완료된 운행 기록을 조회한 불변 값. 큐나 차량을 진행시키지 않는다. */
public final class ElevatorCarSnapshot {
    public enum Phase { IDLE, MOVING, OPENING, UNLOADING, BOARDING, CLOSING }
    public enum Direction { IDLE, UP, DOWN }

    private final double timeSeconds, positionLevel;
    private final Phase phase;
    private final Direction direction;
    private final Floor floor, targetFloor;
    private final int notArrived, queued, onboard, arrived;
    private final int ratedCapacity, boardingCapacity;
    private final ElevatorAreaLimit areaLimit;

    ElevatorCarSnapshot(double timeSeconds, double positionLevel, Phase phase, Direction direction,
            Floor floor, Floor targetFloor, int notArrived, int queued, int onboard, int arrived,
            int ratedCapacity, int boardingCapacity, ElevatorAreaLimit areaLimit) {
        this.timeSeconds = timeSeconds;
        this.positionLevel = positionLevel;
        this.phase = phase;
        this.direction = direction;
        this.floor = floor;
        this.targetFloor = targetFloor;
        this.notArrived = notArrived;
        this.queued = queued;
        this.onboard = onboard;
        this.arrived = arrived;
        this.ratedCapacity = ratedCapacity; this.boardingCapacity = boardingCapacity; this.areaLimit = areaLimit;
    }

    public double getTimeSeconds() { return timeSeconds; }
    /** Elevator.level 기준 연속 위치. B1=0, 1층=1이다. */
    public double getPositionLevel() { return positionLevel; }
    public Phase getPhase() { return phase; }
    public Direction getDirection() { return direction; }
    /** 이동 중에는 null, 그 외에는 현재 등록층이다. */
    public Floor getFloor() { return floor; }
    public Floor getTargetFloor() { return targetFloor; }
    public int getNotArrivedCount() { return notArrived; }
    public int getQueuedCount() { return queued; }
    public int getOnboardCount() { return onboard; }
    public int getArrivedCount() { return arrived; }
    public int getRatedCapacity() { return ratedCapacity; }
    public int getBoardingCapacity() { return boardingCapacity; }
    /** 미적용은 null이며 면적 0을 뜻하지 않는다. */
    public ElevatorAreaLimit getAreaLimit() { return areaLimit; }
    /** 실제 동일 1인 면적 집계 비율. 면적 미적용은 NaN이다. */
    public double getAreaOccupancyRatio() { return areaLimit == null ? Double.NaN : areaLimit.occupancyRatio(onboard); }
}
