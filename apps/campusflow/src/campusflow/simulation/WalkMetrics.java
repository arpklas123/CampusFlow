package campusflow.simulation;

import campusflow.model.Link;
import campusflow.model.WalkScenario;
import java.util.Locale;

/** 한 시점의 구간 분석. 밀도에 진입 전 대기를 섞지 않는다. */
public final class WalkMetrics {
    public final double width, capacity, density, forwardDemand, reverseDemand, throughput;
    public final int queued, queuedFrom, queuedTo;
    public final double longestWaitSeconds;
    public final double admittedDelaySeconds;
    public final String source;

    public WalkMetrics(Link link, WalkScenario.Profile profile, int count,
            double forwardDemand, double reverseDemand, double throughput,
            int queuedFrom, int queuedTo, double longestWaitSeconds) {
        this(link, profile, count, forwardDemand, reverseDemand, throughput, queuedFrom, queuedTo, longestWaitSeconds, 0);
    }

    public WalkMetrics(Link link, WalkScenario.Profile profile, int count,
            double forwardDemand, double reverseDemand, double throughput,
            int queuedFrom, int queuedTo, double longestWaitSeconds, double admittedDelaySeconds) {
        width = profile == null ? 0 : profile.width;
        capacity = profile == null ? 0 : profile.capacityPerMinute();
        source = profile == null ? "미정" : profile.source;
        density = width > 0 && link.getDistance() > 0 ? count / (width * link.getDistance()) : Double.NaN;
        this.forwardDemand = forwardDemand;
        this.reverseDemand = reverseDemand;
        this.throughput = throughput;
        this.queuedFrom = queuedFrom;
        this.queuedTo = queuedTo;
        queued = queuedFrom + queuedTo;
        this.longestWaitSeconds = longestWaitSeconds;
        this.admittedDelaySeconds = admittedDelaySeconds;
    }

    public double getRatio() { return capacity > 0 ? (forwardDemand + reverseDemand) / capacity : Double.NaN; }
    public String getStatus() {
        if (capacity <= 0) return "미정";
        if (queued > 0) return "예측 정체";
        if (getRatio() > 1) return "병목 예상";
        return "모델상 대기 없음";
    }
    public String[] getDetailLines() {
        return new String[] {
            getStatus() + " · " + source,
            "폭 " + number(width > 0 ? width : Double.NaN) + "m · 구간 평균 밀도 " + number(density) + "명/㎡",
            "수요 → " + number(forwardDemand) + " / ← " + number(reverseDemand) + "명/분",
            "공유 용량 " + number(capacity > 0 ? capacity : Double.NaN) + "명/분 · 진입 처리 " + number(throughput) + "명/분",
            "진입 대기 " + queued + "명 (→ " + queuedFrom + " / ← " + queuedTo + ") · 최장 대기 " + number(longestWaitSeconds) + "초",
            "최근 진입자의 평균 추가 지연 " + number(admittedDelaySeconds) + "초 (해당 구간)"
        };
    }
    private static String number(double value) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%.2f", value) : "미정";
    }
}
