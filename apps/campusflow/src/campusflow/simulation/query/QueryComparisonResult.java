package campusflow.simulation.query;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 두 시점의 정형 조회 결과와 대상별 증감. */
public final class QueryComparisonResult {
    private final QueryResult first;
    private final QueryResult second;
    private final List<QueryComparisonRow> floorRows;
    private final List<QueryComparisonRow> stairRows;
    private final List<QueryComparisonRow> walkRows;

    public QueryComparisonResult(QueryResult first, QueryResult second,
                                 List<QueryComparisonRow> floorRows, List<QueryComparisonRow> stairRows) {
        this(first, second, floorRows, stairRows, Collections.<QueryComparisonRow>emptyList());
    }

    /** 두 시점의 층·계단·보행로 대상별 증감을 보관한다. */
    public QueryComparisonResult(QueryResult first, QueryResult second,
                                 List<QueryComparisonRow> floorRows, List<QueryComparisonRow> stairRows,
                                 List<QueryComparisonRow> walkRows) {
        this.first = first;
        this.second = second;
        this.floorRows = Collections.unmodifiableList(new ArrayList<QueryComparisonRow>(floorRows));
        this.stairRows = Collections.unmodifiableList(new ArrayList<QueryComparisonRow>(stairRows));
        this.walkRows = Collections.unmodifiableList(new ArrayList<QueryComparisonRow>(walkRows));
    }

    public QueryResult getFirst() { return first; }
    public QueryResult getSecond() { return second; }
    public List<QueryComparisonRow> getFloorRows() { return floorRows; }
    public List<QueryComparisonRow> getStairRows() { return stairRows; }
    public List<QueryComparisonRow> getWalkRows() { return walkRows; }
}
