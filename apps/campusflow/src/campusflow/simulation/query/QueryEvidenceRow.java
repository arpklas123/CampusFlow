package campusflow.simulation.query;

import campusflow.model.CongestionLevel;

/** 답변 근거 표의 한 행. 수치는 기존 엔진 스냅샷에서만 만든다. */
public final class QueryEvidenceRow {
    private final String targetId;
    private final String displayName;
    private final int count;
    private final int capacity;
    private final boolean ratioAvailable;
    private final double ratio;
    private final CongestionLevel level;
    private final int rank;
    private final boolean walk;
    private final int queuedFrom;
    private final int queuedTo;
    private final String scenarioSource;
    private final String walkStatus;

    public QueryEvidenceRow(String targetId, String displayName, int count, int capacity,
                            boolean ratioAvailable, double ratio, CongestionLevel level, int rank) {
        this(targetId, displayName, count, capacity, ratioAvailable, ratio, level, rank,
                false, 0, 0, "", "");
    }

    private QueryEvidenceRow(String targetId, String displayName, int count, int capacity,
                            boolean ratioAvailable, double ratio, CongestionLevel level, int rank,
                            boolean walk, int queuedFrom, int queuedTo, String scenarioSource, String walkStatus) {
        this.targetId = targetId;
        this.displayName = displayName;
        this.count = count;
        this.capacity = capacity;
        this.ratioAvailable = ratioAvailable;
        this.ratio = ratio;
        this.level = level;
        this.rank = rank;
        this.walk = walk;
        this.queuedFrom = queuedFrom;
        this.queuedTo = queuedTo;
        this.scenarioSource = scenarioSource;
        this.walkStatus = walkStatus;
    }

    /** 보행로 동시 이동과 양쪽 진입 대기는 서로 다른 근거 값이다. */
    public static QueryEvidenceRow walk(String id, String name, int moving,
                                        int queuedFrom, int queuedTo, String source, String status) {
        return new QueryEvidenceRow(id, name, moving, 0, false, Double.NaN, null, 0,
                true, queuedFrom, queuedTo, source, status);
    }

    /** 순위를 붙여도 보행 지표와 근거 출처를 보존한다. */
    public QueryEvidenceRow withRank(int newRank) {
        return new QueryEvidenceRow(targetId, displayName, count, capacity, ratioAvailable, ratio,
                level, newRank, walk, queuedFrom, queuedTo, scenarioSource, walkStatus);
    }

    public String getTargetId() { return targetId; }
    public String getDisplayName() { return displayName; }
    public int getCount() { return count; }
    public int getCapacity() { return capacity; }
    public boolean isRatioAvailable() { return ratioAvailable; }
    public double getRatio() { return ratio; }
    public CongestionLevel getLevel() { return level; }
    public int getRank() { return rank; }
    public boolean isWalk() { return walk; }
    public int getQueuedFrom() { return queuedFrom; }
    public int getQueuedTo() { return queuedTo; }
    public int getQueuedTotal() { return queuedFrom + queuedTo; }
    public String getScenarioSource() { return scenarioSource; }
    public String getWalkStatus() { return walkStatus; }
}
