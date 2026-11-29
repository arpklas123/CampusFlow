package campusflow.simulation.elevator;

/** 완성된 한 이용 구간. 승차 시작에 객실로 집계하고 하차 완료에 도착으로 집계한다. */
public final class ElevatorRide {
    private final ElevatorRequest request;
    private final double boardedSeconds, arrivedSeconds;
    private final int deniedBoardings;

    ElevatorRide(ElevatorRequest request, double boardedSeconds, double arrivedSeconds, int deniedBoardings) {
        this.request = request;
        this.boardedSeconds = boardedSeconds;
        this.arrivedSeconds = arrivedSeconds;
        this.deniedBoardings = deniedBoardings;
    }

    public ElevatorRequest getRequest() { return request; }
    public double getBoardedSeconds() { return boardedSeconds; }
    public double getArrivedSeconds() { return arrivedSeconds; }
    public double getWaitingSeconds() { return boardedSeconds - request.getRequestedSeconds(); }
    public double getRidingSeconds() { return arrivedSeconds - boardedSeconds; }
    public int getDeniedBoardings() { return deniedBoardings; }

    /** 다음 이동의 가장 이른 요청 시각. 실제 하차 전에 계획 시각만으로 이동시키지 않는다. */
    public double earliestNextRequestSeconds(double plannedSeconds, double transferSeconds) {
        if (!Double.isFinite(plannedSeconds) || plannedSeconds < 0
                || !Double.isFinite(transferSeconds) || transferSeconds < 0) {
            throw new IllegalArgumentException("후속 이동의 계획 시각·이동 시간은 유한한 0 이상 값이어야 합니다.");
        }
        double actual = arrivedSeconds + transferSeconds;
        if (!Double.isFinite(actual) || (transferSeconds > 0 && actual <= arrivedSeconds)) {
            throw new IllegalArgumentException("후속 이동 시각이 표현 가능한 범위를 넘습니다.");
        }
        return Math.max(plannedSeconds, actual);
    }
}
