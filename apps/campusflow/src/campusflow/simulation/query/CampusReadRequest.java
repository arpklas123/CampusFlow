package campusflow.simulation.query;

import campusflow.model.Building;
import campusflow.model.Elevator;

/** 조회만 하는 전체 요약/전체 순위/호기 현황. 등록 객체와 분 단위 시각을 확정한 뒤 실행한다. */
record CampusReadRequest(Kind kind, String day, int minute, QueryCondition.Target subject,
                         QueryCondition.Metric metric, Building building, Elevator car) {
    enum Kind { SUMMARY, RANK, ELEVATOR }
}
