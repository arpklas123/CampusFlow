package campusflow.simulation.query;

/** 같은 대상의 두 시점 근거 수치와 증감. */
public final class QueryComparisonRow {
    private final QueryEvidenceRow first;
    private final QueryEvidenceRow second;
    private final int countDifference;
    private final double ratioDifference;

    public QueryComparisonRow(QueryEvidenceRow first, QueryEvidenceRow second) {
        this.first = first;
        this.second = second;
        this.countDifference = second.getCount() - first.getCount();
        this.ratioDifference = second.getRatio() - first.getRatio();
    }

    public QueryEvidenceRow getFirst() { return first; }
    public QueryEvidenceRow getSecond() { return second; }
    public int getCountDifference() { return countDifference; }
    public double getRatioDifference() { return ratioDifference; }
}
