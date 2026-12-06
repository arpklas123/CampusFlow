package campusflow.simulation.query;

import java.util.List;

/** 시점·시점 목록·연속 구간 또는 같은 시점의 등록 강의동 순위를 표현하는 조회 요청. */
record QueryRequest(List<QueryCondition> conditions, Integer endMinute, boolean buildingRanking, String rankingMetric, CampusReadRequest view, RouteComparisonRequest route) {
    QueryRequest(List<QueryCondition> conditions, Integer endMinute, boolean buildingRanking, String rankingMetric, CampusReadRequest view) {
        this(conditions, endMinute, buildingRanking, rankingMetric, view, null);
    }
    static QueryRequest route(RouteComparisonRequest route) { return new QueryRequest(List.of(), null, false, "count", null, route); }
    QueryRequest(List<QueryCondition> conditions, Integer endMinute, boolean buildingRanking, String rankingMetric) {
        this(conditions, endMinute, buildingRanking, rankingMetric, null);
    }
    static QueryRequest view(CampusReadRequest view) { return new QueryRequest(List.of(), null, false, "count", view); }
    QueryRequest(List<QueryCondition> conditions, Integer endMinute) { this(conditions, endMinute, false, "count"); }
    QueryRequest {
        conditions = List.copyOf(conditions);
    }

    static QueryRequest single(QueryCondition condition) {
        return new QueryRequest(List.of(condition), null);
    }

    static QueryRequest range(QueryCondition start, int endMinute) {
        return new QueryRequest(List.of(start), endMinute);
    }
}
