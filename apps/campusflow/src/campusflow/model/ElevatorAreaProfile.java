package campusflow.model;

import java.math.BigDecimal;

/** 객실 면적·1인 면적·순간 점유 상한의 불변 입력. 관측과 가정은 source에 구분한다. */
public final class ElevatorAreaProfile {
    private final double usableArea, passengerArea, maxOccupancyRatio;
    private final String source;

    public ElevatorAreaProfile(double usableArea, double passengerArea, double maxOccupancyRatio, String source) {
        if (!positive(usableArea) || !positive(passengerArea) || !positive(maxOccupancyRatio)
                || maxOccupancyRatio > 1 || source == null || source.trim().isEmpty()) {
            throw new IllegalArgumentException("양의 객실/1인 면적·0 초과 1 이하 순간 상한·근거가 필요합니다.");
        }
        if (BigDecimal.valueOf(usableArea).multiply(BigDecimal.valueOf(maxOccupancyRatio))
                .compareTo(BigDecimal.valueOf(passengerArea)) < 0) {
            throw new IllegalArgumentException("면적 설정으로 한 명도 탑승할 수 없습니다.");
        }
        this.usableArea = usableArea; this.passengerArea = passengerArea;
        this.maxOccupancyRatio = maxOccupancyRatio; this.source = source.trim();
    }

    private static boolean positive(double value) { return Double.isFinite(value) && value > 0; }
    public double getUsableAreaSquareMeters() { return usableArea; }
    public double getPassengerAreaSquareMeters() { return passengerArea; }
    public double getMaxOccupancyRatio() { return maxOccupancyRatio; }
    public String getSource() { return source; }
}
