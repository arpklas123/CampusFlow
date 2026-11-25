package campusflow.simulation.query;

import java.util.List;

/** 시점 하나, 시점 목록 또는 같은 요일의 연속 구간을 표현하는 조회 요청. */
record QueryRequest(List<QueryCondition> conditions, Integer endMinute) {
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
