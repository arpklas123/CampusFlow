package campusflow.model;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** 실측 용량과 별개인 불변 시나리오. 0은 미정이다. */
public final class WalkScenario {
    public static final class Profile {
        public final double width;
        public final double flowPerMeterSecond;
        public final String source;

        public Profile(double width, double flowPerMeterSecond, String source) {
            if (!Double.isFinite(width) || !Double.isFinite(flowPerMeterSecond)
                    || width < 0 || flowPerMeterSecond < 0 || source == null || source.trim().isEmpty()
                    || !Double.isFinite(width * flowPerMeterSecond * 60)) {
                throw new IllegalArgumentException("폭·처리율은 유한한 0 이상 값이고 근거가 필요합니다.");
            }
            this.width = width;
            this.flowPerMeterSecond = flowPerMeterSecond;
            this.source = source;
        }

        public double capacityPerMinute() { return width * flowPerMeterSecond * 60; }
    }

    private final Map<Link, Profile> profiles;
    private final double windowMinutes;
    private final String name;

    public WalkScenario(String name, double windowMinutes, Map<Link, Profile> profiles) {
        if (!Double.isFinite(windowMinutes) || windowMinutes <= 0 || windowMinutes > 60) {
            throw new IllegalArgumentException("집계 시간창은 0분 초과 60분 이하이어야 합니다.");
        }
        this.name = name;
        this.windowMinutes = windowMinutes;
        this.profiles = Collections.unmodifiableMap(new HashMap<Link, Profile>(profiles));
    }

    public Profile get(Link link) { return profiles.get(link); }
    public Map<Link, Profile> getProfiles() { return profiles; }
    public double getWindowMinutes() { return windowMinutes; }
    public String getName() { return name; }
}
