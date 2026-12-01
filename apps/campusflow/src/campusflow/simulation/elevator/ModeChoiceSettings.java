package campusflow.simulation.elevator;

/** 선택용 명시적 시나리오. 계단 가중치는 실제 이동 시간을 바꾸지 않는다. */
public final class ModeChoiceSettings {
    private final double upWeight, downWeight, expectedWaitSeconds;
    private final ElevatorGroup.Member predictionProfile;
    private final String source;

    public ModeChoiceSettings(double upWeight, double downWeight, double expectedWaitSeconds,
            ElevatorGroup.Member predictionProfile, String source) {
        if (!valid(upWeight) || !valid(downWeight) || !valid(expectedWaitSeconds)
                || predictionProfile == null || source == null || source.trim().isEmpty()) {
            throw new IllegalArgumentException("유한한 0 이상 가중치·예상 대기·예측 기준 호기·근거를 명시하세요.");
        }
        this.upWeight = upWeight;
        this.downWeight = downWeight;
        this.expectedWaitSeconds = expectedWaitSeconds;
        this.predictionProfile = predictionProfile;
        this.source = source.trim();
    }
    private static boolean valid(double value) { return Double.isFinite(value) && value >= 0; }
    public double getUpWeight() { return upWeight; }
    public double getDownWeight() { return downWeight; }
    /** 호출 도착부터 승차 시작까지. 출발층 문 열림은 이 대기에 포함된다. */
    public double getExpectedWaitSeconds() { return expectedWaitSeconds; }
    public ElevatorGroup.Member getPredictionProfile() { return predictionProfile; }
    public String getSource() { return source; }
}
