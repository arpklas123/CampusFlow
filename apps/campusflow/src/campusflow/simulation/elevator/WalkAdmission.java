package campusflow.simulation.elevator;

import campusflow.model.Campus;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.WalkScenario;
import java.util.HashMap;
import java.util.Map;

/** 생성 중에만 사용하는 WALK 양방향 공유 진입 자원. 단위는 초다. */
final class WalkAdmission {
    private final Map<Link, Double> intervals = new HashMap<Link, Double>();
    private final Map<Link, Double> available = new HashMap<Link, Double>();
    WalkAdmission(Campus campus, WalkScenario scenario) {
        for (Map.Entry<Link, WalkScenario.Profile> entry : scenario.getProfiles().entrySet()) {
            Link link = entry.getKey(); WalkScenario.Profile profile = entry.getValue();
            if (link == null || link.getType() != LinkType.WALK || !campus.getLinks().contains(link) || profile == null) {
                throw new IllegalArgumentException("보행 처리율은 등록 WALK 간선과 유효 프로필에만 지정하세요.");
            }
            double capacity = profile.capacityPerMinute();
            if (capacity > 0) {
                double interval = 60.0 / capacity;
                if (!Double.isFinite(interval) || interval <= 0) throw new IllegalArgumentException("보행 진입 간격을 표현할 수 없습니다.");
                intervals.put(link, interval);
            } else if (profile.width > 0 && profile.flowPerMeterSecond > 0) {
                throw new IllegalArgumentException("양의 보행 처리율을 표현할 수 없습니다.");
            }
        }
    }
    double enter(Link link, double requested) {
        Double interval = intervals.get(link);
        if (interval == null) return requested; // 미지정/0 처리율은 미정이며 기존 자유 이동을 유지한다.
        Double next = available.get(link);
        double enter = next == null ? requested : Math.max(requested, next);
        double after = enter + interval;
        if (!Double.isFinite(after) || after <= enter) throw new IllegalArgumentException("보행 진입 예약 시각을 표현할 수 없습니다.");
        available.put(link, after);
        return enter;
    }
}
