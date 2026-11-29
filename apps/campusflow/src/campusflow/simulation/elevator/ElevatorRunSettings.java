package campusflow.simulation.elevator;

import campusflow.model.Floor;

/** 현장값을 추측하지 않는 단일 호기 실행 입력. 모든 시간은 초다. */
public final class ElevatorRunSettings {
    private final Floor initialFloor;
    private final double startSeconds, doorOpenSeconds, doorCloseSeconds;
    private final double boardingSeconds, alightingSeconds;
    private final String source;

    public ElevatorRunSettings(Floor initialFloor, double startSeconds,
            double doorOpenSeconds, double doorCloseSeconds,
            double boardingSeconds, double alightingSeconds, String source) {
        if (initialFloor == null || !valid(startSeconds) || !valid(doorOpenSeconds)
                || !valid(doorCloseSeconds) || !valid(boardingSeconds) || !valid(alightingSeconds)
                || source == null || source.trim().isEmpty()) {
            throw new IllegalArgumentException("승강기 초기층·시작 시각·문/승하차 시간·근거를 명시하세요.");
        }
        this.initialFloor = initialFloor;
        this.startSeconds = startSeconds == 0 ? 0 : startSeconds;
        this.doorOpenSeconds = doorOpenSeconds;
        this.doorCloseSeconds = doorCloseSeconds;
        this.boardingSeconds = boardingSeconds;
        this.alightingSeconds = alightingSeconds;
        this.source = source.trim();
    }

    private static boolean valid(double value) { return Double.isFinite(value) && value >= 0; }
    public Floor getInitialFloor() { return initialFloor; }
    public double getStartSeconds() { return startSeconds; }
    public double getDoorOpenSeconds() { return doorOpenSeconds; }
    public double getDoorCloseSeconds() { return doorCloseSeconds; }
    public double getBoardingSeconds() { return boardingSeconds; }
    public double getAlightingSeconds() { return alightingSeconds; }
    public String getSource() { return source; }
}
