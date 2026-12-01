package campusflow.simulation.query;

import java.util.List;

/** 엔진의 숫자/상태만으로 만든 읽기 결과. navigation은 실제 등록 대상이며 없는 경우 null이다. */
record CampusReadResult(String summary, String detail, ValidatedQuery navigation,
                        QueryCondition.Target subject, List<QueryEvidenceRow> rows) {
    CampusReadResult { rows = List.copyOf(rows); }
}
