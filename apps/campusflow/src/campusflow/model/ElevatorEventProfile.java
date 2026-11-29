package campusflow.model;

/** 호기별 사건 운행·선택의 명시적 입력. 시간은 초이며 모든 가정의 근거를 보존한다. */
public final class ElevatorEventProfile {
    public final Elevator elevator;
    public final Floor initialFloor;
    public final String groupId, source;
    public final double startSeconds, openSeconds, closeSeconds, boardingSeconds, alightingSeconds;
    public final double upWeight, downWeight, expectedWaitSeconds, departureLeadSeconds;

    public ElevatorEventProfile(Elevator elevator, Floor initialFloor, String groupId,
            double start, double open, double close, double boarding, double alighting,
            double up, double down, double wait, double lead, String source) {
        if (elevator == null || initialFloor == null || !elevator.getStops().contains(initialFloor)
                || groupId == null || groupId.trim().isEmpty() || source == null || source.trim().isEmpty()) {
            throw new IllegalArgumentException("등록 호기·초기 정차층·그룹·근거를 명시하세요.");
        }
        for (double value : new double[] {start, open, close, boarding, alighting, up, down, wait, lead}) {
            if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("운행 시간·가중치·출발 여유는 유한한 0 이상이어야 합니다.");
        }
        this.elevator = elevator; this.initialFloor = initialFloor; this.groupId = groupId.trim(); this.source = source.trim();
        startSeconds = start; openSeconds = open; closeSeconds = close; boardingSeconds = boarding; alightingSeconds = alighting;
        upWeight = up; downWeight = down; expectedWaitSeconds = wait; departureLeadSeconds = lead;
    }
}
