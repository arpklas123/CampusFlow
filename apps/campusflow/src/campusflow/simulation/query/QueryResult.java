package campusflow.simulation.query;

import campusflow.simulation.SimulationSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 검증된 조건과 그 조건으로 계산한 정형 조회 결과. */
public final class QueryResult {
    private final ValidatedQuery query;
    private final SimulationSnapshot snapshot;
    private final List<QueryEvidenceRow> floorRows;
    private final List<QueryEvidenceRow> stairRows;
    private final List<QueryEvidenceRow> walkRows;
    private final QueryDataContext dataContext;
    private final String queryId;

    public QueryResult(ValidatedQuery query, SimulationSnapshot snapshot,
                       List<QueryEvidenceRow> floorRows, List<QueryEvidenceRow> stairRows) {
        this(query, snapshot, floorRows, stairRows, Collections.<QueryEvidenceRow>emptyList(), null, "");
    }

    /** 조회 출처와 식별자를 근거 행과 함께 보존한다. */
    public QueryResult(ValidatedQuery query, SimulationSnapshot snapshot,
                       List<QueryEvidenceRow> floorRows, List<QueryEvidenceRow> stairRows,
                       List<QueryEvidenceRow> walkRows, QueryDataContext dataContext, String queryId) {
        this.query = query;
        this.snapshot = snapshot;
        this.floorRows = Collections.unmodifiableList(new ArrayList<QueryEvidenceRow>(floorRows));
        this.stairRows = Collections.unmodifiableList(new ArrayList<QueryEvidenceRow>(stairRows));
        this.walkRows = Collections.unmodifiableList(new ArrayList<QueryEvidenceRow>(walkRows));
        this.dataContext = dataContext;
        this.queryId = queryId;
    }

    public ValidatedQuery getQuery() { return query; }
    public SimulationSnapshot getSnapshot() { return snapshot; }
    public List<QueryEvidenceRow> getFloorRows() { return floorRows; }
    public List<QueryEvidenceRow> getStairRows() { return stairRows; }
    public List<QueryEvidenceRow> getWalkRows() { return walkRows; }
    public QueryDataContext getDataContext() { return dataContext; }
    public String getQueryId() { return queryId; }
}
