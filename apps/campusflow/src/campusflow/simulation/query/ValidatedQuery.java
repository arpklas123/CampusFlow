package campusflow.simulation.query;

import campusflow.model.Building;
import campusflow.model.Floor;
import campusflow.model.Link;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;

/** 검증을 통과해 엔진 조회에 바로 쓸 수 있는 조건. */
public final class ValidatedQuery {
    private final QueryCondition.Type type;
    private final String day;
    private final int timeMinutes;
    private final String comparisonDay;
    private final int comparisonTimeMinutes;
    private final Building building;
    private final String placeDisplayName;
    private final List<QueryCondition.Target> targets;
    private final QueryCondition.Metric metric;
    private final Floor selectedFloor;
    private final Link selectedLink;

    public ValidatedQuery(QueryCondition.Type type, String day, int timeMinutes,
                          Building building, List<QueryCondition.Target> targets) {
        this(type, day, timeMinutes, null, -1, building, targets);
    }

    public ValidatedQuery(QueryCondition.Type type, String day, int timeMinutes,
                          String comparisonDay, int comparisonTimeMinutes,
                          Building building, List<QueryCondition.Target> targets) {
        this(type, day, timeMinutes, comparisonDay, comparisonTimeMinutes, building, targets,
                QueryCondition.Metric.OCCUPANCY_RATIO);
    }

    /** 검증된 지표를 엔진 조회까지 전달한다. */
    public ValidatedQuery(QueryCondition.Type type, String day, int timeMinutes,
                          String comparisonDay, int comparisonTimeMinutes,
                          Building building, List<QueryCondition.Target> targets, QueryCondition.Metric metric) {
        this(type, day, timeMinutes, comparisonDay, comparisonTimeMinutes, building, targets, metric, null, null);
    }

    /** 현재 선택 결과는 등록된 층 또는 간선 객체 동일성으로 보관한다. */
    public ValidatedQuery(QueryCondition.Type type, String day, int timeMinutes,
                          String comparisonDay, int comparisonTimeMinutes,
                          Building building, List<QueryCondition.Target> targets, QueryCondition.Metric metric,
                          Floor selectedFloor, Link selectedLink) {
        this(type, day, timeMinutes, comparisonDay, comparisonTimeMinutes, building, targets,
                metric, selectedFloor, selectedLink, building.getName());
    }

    /** 검증된 장소의 지도 표시명을 답변까지 전달하고 내부 건물 객체는 유지한다. */
    public ValidatedQuery(QueryCondition.Type type, String day, int timeMinutes,
                          String comparisonDay, int comparisonTimeMinutes,
                          Building building, List<QueryCondition.Target> targets, QueryCondition.Metric metric,
                          Floor selectedFloor, Link selectedLink, String placeDisplayName) {
        this.type = type;
        this.day = day;
        this.timeMinutes = timeMinutes;
        this.comparisonDay = comparisonDay;
        this.comparisonTimeMinutes = comparisonTimeMinutes;
        this.building = building;
        this.placeDisplayName = placeDisplayName;
        this.targets = Collections.unmodifiableList(new ArrayList<QueryCondition.Target>(targets));
        this.metric = metric;
        this.selectedFloor = selectedFloor;
        this.selectedLink = selectedLink;
    }

    public QueryCondition.Type getType() { return type; }
    public String getDay() { return day; }
    public int getTimeMinutes() { return timeMinutes; }
    public boolean hasComparison() { return comparisonDay != null; }
    public String getComparisonDay() { return comparisonDay; }
    public int getComparisonTimeMinutes() { return comparisonTimeMinutes; }
    public Building getBuilding() { return building; }
    public String getPlaceDisplayName() { return placeDisplayName; }
    public List<QueryCondition.Target> getTargets() { return targets; }
    public QueryCondition.Metric getMetric() { return metric; }
    public Floor getSelectedFloor() { return selectedFloor; }
    public Link getSelectedLink() { return selectedLink; }
}
