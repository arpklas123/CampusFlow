package campusflow.simulation.query;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 자연어 질문에서 추출한 조회 조건.
 *
 * <p>이 객체에는 LLM이 만든 문장이나 명령을 담지 않는다. 화면 또는 API 어댑터가
 * 허용된 조회 종류와 값만 만들어 {@link QueryValidator}에 넘긴다.</p>
 */
public final class QueryCondition {
    public enum Type {
        SNAPSHOT_RANK,
        BUILDING_COUNT,
        FLOOR_SNAPSHOT,
        COMPARE,
        CURRENT_SUMMARY
    }

    public enum Target {
        FLOOR,
        STAIR,
        WALK
    }

    public enum Metric {
        OCCUPANCY_RATIO,
        COUNT
    }

    private final Type type;
    private final String day;
    private final int timeMinutes;
    private final boolean screenTime;
    private final String comparisonDay;
    private final int comparisonTimeMinutes;
    private final boolean comparisonScreenTime;
    private final String placeText;
    private final List<Target> targets;
    private final Metric metric;
    private final String floorText;

    public QueryCondition(Type type, String day, int timeMinutes, boolean screenTime,
                          String placeText, List<Target> targets) {
        this(type, day, timeMinutes, screenTime, null, -1, false, placeText, targets);
    }

    public QueryCondition(Type type, String day, int timeMinutes, boolean screenTime,
                          String comparisonDay, int comparisonTimeMinutes, boolean comparisonScreenTime,
                          String placeText, List<Target> targets) {
        this(type, day, timeMinutes, screenTime, comparisonDay, comparisonTimeMinutes,
                comparisonScreenTime, placeText, targets, Metric.OCCUPANCY_RATIO);
    }

    /** 명시적인 정렬 지표를 보관하고 기존 호출은 점유율순으로 유지한다. */
    public QueryCondition(Type type, String day, int timeMinutes, boolean screenTime,
                          String comparisonDay, int comparisonTimeMinutes, boolean comparisonScreenTime,
                          String placeText, List<Target> targets, Metric metric) {
        this(type, day, timeMinutes, screenTime, comparisonDay, comparisonTimeMinutes,
                comparisonScreenTime, placeText, targets, metric, null);
    }

    public QueryCondition(Type type, String day, int timeMinutes, boolean screenTime,
                          String comparisonDay, int comparisonTimeMinutes, boolean comparisonScreenTime,
                          String placeText, List<Target> targets, Metric metric, String floorText) {
        this.type = type;
        this.day = day;
        this.timeMinutes = timeMinutes;
        this.screenTime = screenTime;
        this.comparisonDay = comparisonDay;
        this.comparisonTimeMinutes = comparisonTimeMinutes;
        this.comparisonScreenTime = comparisonScreenTime;
        this.placeText = placeText;
        this.targets = Collections.unmodifiableList(new ArrayList<Target>(targets));
        this.metric = metric;
        this.floorText = floorText;
    }

    public Type getType() { return type; }
    public String getDay() { return day; }
    public int getTimeMinutes() { return timeMinutes; }
    public boolean usesScreenTime() { return screenTime; }
    public String getComparisonDay() { return comparisonDay; }
    public int getComparisonTimeMinutes() { return comparisonTimeMinutes; }
    public boolean usesComparisonScreenTime() { return comparisonScreenTime; }
    public String getPlaceText() { return placeText; }
    public List<Target> getTargets() { return targets; }
    public Metric getMetric() { return metric; }
    public String getFloorText() { return floorText; }
}
