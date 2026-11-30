package campusflow.simulation.elevator;

import campusflow.model.ElevatorAreaProfile;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** 객실의 사용 가능 바닥면적과 동일 1인 면적을 사용하는 명시적 집계 제한. 단위는 ㎡다. */
public final class ElevatorAreaLimit {
    private final double usableArea, passengerArea, maxOccupancyRatio;
    private final String source;
    /** CSV 모델 입력에서 실제 운행 제한으로 명시적으로 변환한다. */
    public static ElevatorAreaLimit fromProfile(ElevatorAreaProfile profile) {
        if (profile == null) throw new IllegalArgumentException("호기별 면적 프로필이 필요합니다.");
        return new ElevatorAreaLimit(profile.getUsableAreaSquareMeters(), profile.getPassengerAreaSquareMeters(),
                profile.getMaxOccupancyRatio(), profile.getSource());
    }
    public ElevatorAreaLimit(double usableArea, double passengerArea, double maxOccupancyRatio, String source) {
        if (!positive(usableArea) || !positive(passengerArea) || !positive(maxOccupancyRatio)
                || maxOccupancyRatio > 1 || source == null || source.trim().isEmpty()) {
            throw new IllegalArgumentException("양의 객실/1인 면적·0 초과 1 이하 허용 점유율·근거를 명시하세요.");
        }
        this.usableArea = usableArea; this.passengerArea = passengerArea;
        this.maxOccupancyRatio = maxOccupancyRatio; this.source = source.trim();
    }
    private static boolean positive(double value) { return Double.isFinite(value) && value > 0; }
    public double getUsableAreaSquareMeters() { return usableArea; }
    public double getPassengerAreaSquareMeters() { return passengerArea; }
    public double getMaxOccupancyRatio() { return maxOccupancyRatio; }
    public String getSource() { return source; }
    /** 입력의 10진수 의미로 내림해 0.6/0.2 등의 경계 손실을 피한다. 정원은 변경하지 않는다. */
    public int capacityFor(int ratedCapacity) {
        if (ratedCapacity <= 0) throw new IllegalArgumentException("등록 정원은 양수여야 합니다.");
        BigDecimal allowed = BigDecimal.valueOf(usableArea).multiply(BigDecimal.valueOf(maxOccupancyRatio));
        BigDecimal perPerson = BigDecimal.valueOf(passengerArea);
        if (allowed.compareTo(perPerson) < 0) throw new IllegalArgumentException("면적 설정으로 한 명도 탑승할 수 없습니다.");
        if (allowed.compareTo(perPerson.multiply(BigDecimal.valueOf(ratedCapacity))) >= 0) return ratedCapacity;
        return allowed.divide(perPerson, 0, RoundingMode.FLOOR).intValueExact();
    }
    double occupancyRatio(int onboard) {
        if (onboard < 0) throw new IllegalArgumentException("객실 인원은 0 이상이어야 합니다.");
        return BigDecimal.valueOf(passengerArea).multiply(BigDecimal.valueOf(onboard))
                .divide(BigDecimal.valueOf(usableArea), java.math.MathContext.DECIMAL128).doubleValue();
    }
}
