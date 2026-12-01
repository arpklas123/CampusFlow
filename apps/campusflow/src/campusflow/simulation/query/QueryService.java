package campusflow.simulation.query;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.CongestionLevel;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 검증된 조건을 기존 시뮬레이션 엔진으로 조회해 근거 표 데이터를 만든다.
 * LLM은 이 결과를 설명할 수만 있고 수치나 순위를 계산하지 않는다.
 */
public final class QueryService {
    private final Campus campus;
    private final SimulationEngine engine;
    private final CongestionAnalyzer analyzer;
    private final QueryDataContext dataContext;
    private final CampusLayout layout;

    public QueryService(Campus campus, SimulationEngine engine, CongestionAnalyzer analyzer) {
        this(campus, engine, analyzer, null);
    }

    /** 입력·설정 출처가 명시된 엔진만 질의에 사용한다. */
    public QueryService(Campus campus, SimulationEngine engine, CongestionAnalyzer analyzer,
                        QueryDataContext dataContext) {
        this(campus, engine, analyzer, dataContext, null);
    }

    /** 지도 배치가 있는 경우 생활관 표시명을 보행로 근거에도 적용한다. */
    public QueryService(Campus campus, SimulationEngine engine, CongestionAnalyzer analyzer,
                        QueryDataContext dataContext, CampusLayout layout) {
        this.campus = campus;
        this.engine = engine;
        this.analyzer = analyzer;
        this.dataContext = dataContext;
        this.layout = layout;
    }

    /** 단일 시점 또는 현재 화면 요약의 엔진 근거를 만든다. */
    public QueryResult query(ValidatedQuery query) {
        requireKnownDataOrigin();
        if (query.getType() == QueryCondition.Type.COMPARE) {
            throw new IllegalArgumentException("두 시점 비교는 compare()로 조회해야 합니다.");
        }
        rejectUnsupportedTargets(query);
        QueryResult point = queryAt(query, query.getDay(), query.getTimeMinutes(), UUID.randomUUID().toString());
        return new QueryResult(query, point.getSnapshot(), point.getFloorRows(), point.getStairRows(),
                point.getWalkRows(), dataContext, point.getQueryId());
    }

    /** 시작과 종료 시각을 포함해 매분 같은 건물 또는 층의 재실 인원을 집계한다. */
    FloorRange floorRange(ValidatedQuery start, int end) throws InterruptedException {
        requireKnownDataOrigin();
        checkTimeRange(start.getTimeMinutes());
        checkTimeRange(end);
        int minimum = Integer.MAX_VALUE;
        int maximum = -1;
        int peakTime = start.getTimeMinutes();
        long total = 0;
        for (int minute = start.getTimeMinutes(); minute <= end; minute++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            Occupancy occupancy = engine.snapshotAt(start.getDay(), minute).getOccupancy();
            int count = start.getSelectedFloor() == null ? occupancy.getBuildingCount(start.getBuilding())
                    : occupancy.getFloorCount(start.getSelectedFloor());
            minimum = Math.min(minimum, count);
            total += count;
            if (count > maximum) {
                maximum = count;
                peakTime = minute;
            }
        }
        ValidatedQuery peak = new ValidatedQuery(start.getType(), start.getDay(), peakTime, null, -1,
                start.getBuilding(), start.getTargets(), start.getMetric(), start.getSelectedFloor(), null,
                start.getPlaceDisplayName());
        return new FloorRange(query(peak), minimum, (double) total / (end - start.getTimeMinutes() + 1));
    }

    record FloorRange(QueryResult peak, int minimum, double average) {}

    /** 두 검증 시점의 결과와 대상별 증감을 만든다. */
    public QueryComparisonResult compare(ValidatedQuery query) {
        requireKnownDataOrigin();
        if (query.getType() != QueryCondition.Type.COMPARE || !query.hasComparison()) {
            throw new IllegalArgumentException("비교할 두 시점이 필요합니다.");
        }
        rejectUnsupportedTargets(query);
        String queryId = UUID.randomUUID().toString();
        QueryResult first = queryAt(query, query.getDay(), query.getTimeMinutes(), queryId);
        QueryResult second = queryAt(query, query.getComparisonDay(), query.getComparisonTimeMinutes(), queryId);
        return new QueryComparisonResult(first, second, compareRows(first.getFloorRows(), second.getFloorRows()),
                compareRows(first.getStairRows(), second.getStairRows()),
                compareRows(first.getWalkRows(), second.getWalkRows()));
    }

    /** 엔진의 하루 범위를 확인한 뒤 한 시점의 층·계단 수치를 조회한다. */
    private QueryResult queryAt(ValidatedQuery query, String day, int minutes, String queryId) {
        checkTimeRange(minutes);
        SimulationSnapshot snapshot = engine.snapshotAt(day, minutes);
        List<QueryEvidenceRow> floors = new ArrayList<QueryEvidenceRow>();
        List<QueryEvidenceRow> stairs = new ArrayList<QueryEvidenceRow>();
        List<QueryEvidenceRow> walks = new ArrayList<QueryEvidenceRow>();
        if (query.getTargets().contains(QueryCondition.Target.FLOOR)) {
            floors.addAll(floorRows(query, snapshot));
        }
        if (query.getTargets().contains(QueryCondition.Target.STAIR)) {
            stairs.addAll(stairRows(query, snapshot));
        }
        if (query.getTargets().contains(QueryCondition.Target.WALK)) {
            walks.addAll(walkRows(query, snapshot));
        }
        ValidatedQuery point = new ValidatedQuery(QueryCondition.Type.SNAPSHOT_RANK, day, minutes,
                null, -1, query.getBuilding(), query.getTargets(), query.getMetric(), query.getSelectedFloor(), null,
                query.getPlaceDisplayName());
        return new QueryResult(point, snapshot, floors, stairs, walks, dataContext, queryId);
    }

    record BuildingRank(List<QueryEvidenceRow> rows) { }

    /** 등록 강의동의 같은 스냅샷을 비교한다. LLM은 후보나 숫자를 만들지 않는다. */
    BuildingRank rankBuildings(List<ValidatedQuery> queries, QueryCondition.Metric metric) {
        requireKnownDataOrigin();
        if (queries.isEmpty()) throw new IllegalArgumentException("비교할 등록 강의동이 없습니다.");
        ValidatedQuery first = queries.get(0);
        checkTimeRange(first.getTimeMinutes());
        SimulationSnapshot snapshot = engine.snapshotAt(first.getDay(), first.getTimeMinutes());
        List<QueryEvidenceRow> rows = new ArrayList<QueryEvidenceRow>();
        for (ValidatedQuery q : queries) {
            if (q.getType() != QueryCondition.Type.BUILDING_COUNT || !q.getBuilding().isLecture()
                    || !q.getDay().equals(first.getDay()) || q.getTimeMinutes() != first.getTimeMinutes())
                throw new IllegalArgumentException("건물 순위는 등록 강의동의 같은 시점만 비교합니다.");
            Building building = q.getBuilding();
            rows.add(new QueryEvidenceRow(building.getId(), q.getPlaceDisplayName(),
                    snapshot.getOccupancy().getBuildingCount(building), building.getCapacity(), building.getCapacity() > 0,
                    analyzer.getBuildingRatio(building, snapshot.getOccupancy()),
                    analyzer.analyzeBuilding(building, snapshot.getOccupancy()), 0));
        }
        return new BuildingRank(rank(rows, metric));
    }

    int getDayStartMinutes() { return engine.getDayStartMinutes(); }

    int getDayEndMinutes() { return engine.getDayEndMinutes(); }

    private void checkTimeRange(int minutes) {
        if (minutes < engine.getDayStartMinutes() || minutes > engine.getDayEndMinutes()) {
            throw new IllegalArgumentException("조회 시각은 "
                    + Schedule.formatTime(engine.getDayStartMinutes()) + "부터 "
                    + Schedule.formatTime(engine.getDayEndMinutes()) + " 사이여야 합니다.");
        }
    }

    /** 입력 출처나 설정 대응이 없는 엔진을 챗봇 답변의 근거로 사용하지 않는다. */
    private void requireKnownDataOrigin() {
        if (dataContext == null) {
            throw new IllegalStateException("조회 데이터 출처가 확인되지 않아 답변을 만들 수 없습니다.");
        }
        if (!dataContext.supportsQueries()) {
            throw new IllegalStateException("실제 DB 입력과 CSV 설정의 대응 검증 전에는 답변을 만들 수 없습니다.");
        }
    }

    /** 두 스냅샷에서 같은 대상 ID만 연결해 증감을 계산한다. */
    private List<QueryComparisonRow> compareRows(List<QueryEvidenceRow> first,
                                                  List<QueryEvidenceRow> second) {
        List<QueryComparisonRow> rows = new ArrayList<QueryComparisonRow>();
        for (QueryEvidenceRow row : first) {
            QueryEvidenceRow next = findById(second, row.getTargetId());
            if (next != null) rows.add(new QueryComparisonRow(row, next));
        }
        return rows;
    }

    private QueryEvidenceRow findById(List<QueryEvidenceRow> rows, String id) {
        for (QueryEvidenceRow row : rows) {
            if (row.getTargetId().equals(id)) return row;
        }
        return null;
    }

    /** 시나리오 없이 대기를 0명으로 추정하지 않도록 보행 지표를 확인한다. */
    private void rejectUnsupportedTargets(ValidatedQuery query) {
        if (query.getTargets().contains(QueryCondition.Target.WALK) && layout == null) {
            throw new IllegalStateException("보행로 표시명을 확인할 지도 배치가 필요합니다.");
        }
        if (query.getTargets().contains(QueryCondition.Target.WALK)
                && query.getType() != QueryCondition.Type.CURRENT_SUMMARY
                && query.getMetric() != QueryCondition.Metric.COUNT) {
            throw new IllegalArgumentException("보행로는 이동 인원 기준으로만 조회할 수 있습니다.");
        }
    }

    /** 층 인원과 기존 혼잡도 판정을 근거 행으로 옮긴다. */
    private List<QueryEvidenceRow> floorRows(ValidatedQuery query, SimulationSnapshot snapshot) {
        List<QueryEvidenceRow> rows = new ArrayList<QueryEvidenceRow>();
        if (query.getType() == QueryCondition.Type.BUILDING_COUNT) {
            Building building = query.getBuilding();
            rows.add(new QueryEvidenceRow(building.getId(), "건물 전체",
                    snapshot.getOccupancy().getBuildingCount(building), building.getCapacity(),
                    building.getCapacity() > 0, analyzer.getBuildingRatio(building, snapshot.getOccupancy()),
                    analyzer.analyzeBuilding(building, snapshot.getOccupancy()), 0));
            return rows;
        }
        for (Floor floor : query.getBuilding().getFloors()) {
            if (query.getSelectedFloor() != null && floor != query.getSelectedFloor()) continue;
            int count = snapshot.getOccupancy().getFloorCount(floor);
            int capacity = floor.getCapacity();
            boolean available = capacity > 0;
            double ratio = analyzer.getFloorRatio(floor, snapshot.getOccupancy());
            CongestionLevel level = analyzer.analyzeFloor(floor, snapshot.getOccupancy());
            rows.add(new QueryEvidenceRow(floor.getId(), floor.getDisplayLabel(), count, capacity,
                    available, ratio, level, 0));
        }
        return query.getType() == QueryCondition.Type.SNAPSHOT_RANK || query.getType() == QueryCondition.Type.COMPARE
                ? rank(rows, query.getMetric()) : rows;
    }

    /** 해당 건물의 계단 간선만 집계하고 보행로·승강기는 제외한다. */
    private List<QueryEvidenceRow> stairRows(ValidatedQuery query, SimulationSnapshot snapshot) {
        List<QueryEvidenceRow> rows = new ArrayList<QueryEvidenceRow>();
        for (Link link : collectStairs(query.getBuilding())) {
            if (query.getType() == QueryCondition.Type.CURRENT_SUMMARY
                    && query.getSelectedLink() != null && link != query.getSelectedLink()) continue;
            int count = snapshot.getOccupancy().getLinkCount(link);
            int capacity = link.getCapacity();
            boolean available = capacity > 0;
            double ratio = analyzer.getLinkRatio(link, snapshot.getOccupancy());
            CongestionLevel level = analyzer.analyzeLink(link, snapshot.getOccupancy());
            rows.add(new QueryEvidenceRow(linkId(link), link.getName(), count, capacity,
                    available, ratio, level, 0));
        }
        return query.getType() == QueryCondition.Type.CURRENT_SUMMARY ? rows : rank(rows, query.getMetric());
    }

    /** 양쪽 층에서 보이는 동일 간선을 한 번만 수집한다. */
    private List<Link> collectStairs(Building building) {
        List<Link> links = new ArrayList<Link>();
        for (Floor floor : building.getFloors()) {
            for (Link link : campus.getAdjacentLinks(floor)) {
                if (link.getType() == LinkType.STAIR && link.getFrom().getBuilding() == building
                        && link.getTo().getBuilding() == building && !links.contains(link)) {
                    links.add(link);
                }
            }
        }
        return links;
    }

    /** 등록된 보행로의 이동 인원과 양쪽 진입 대기를 기존 스냅샷에서 분리한다. */
    private List<QueryEvidenceRow> walkRows(ValidatedQuery query, SimulationSnapshot snapshot) {
        List<QueryEvidenceRow> rows = new ArrayList<QueryEvidenceRow>();
        for (Link link : campus.getLinks()) {
            if (link.getType() != LinkType.WALK
                    || (link.getFrom().getBuilding() != query.getBuilding()
                    && link.getTo().getBuilding() != query.getBuilding())) continue;
            if (query.getType() == QueryCondition.Type.CURRENT_SUMMARY && link != query.getSelectedLink()) continue;
            campusflow.simulation.WalkMetrics metrics = snapshot.getWalkMetrics(link);
            if (metrics == null || !Double.isFinite(metrics.capacity) || metrics.capacity <= 0
                    || metrics.source == null || metrics.source.trim().isEmpty()
                    || "미정".equals(metrics.source)) {
                throw new IllegalStateException("보행 시나리오 근거가 없어 진입 대기를 조회할 수 없습니다.");
            }
            rows.add(QueryEvidenceRow.walk(linkId(link), layout.linkDisplayName(link),
                    snapshot.getOccupancy().getLinkCount(link), metrics.queuedFrom, metrics.queuedTo,
                    metrics.source, metrics.getStatus()));
        }
        return query.getType() == QueryCondition.Type.CURRENT_SUMMARY ? rows
                : rank(rows, QueryCondition.Metric.COUNT);
    }

    private String linkId(Link link) {
        String databaseId = dataContext.getLinkId(link);
        return databaseId == null ? "ENGINE-LINK-" + campus.getLinks().indexOf(link) : databaseId;
    }

    /** 점유율 내림차순과 공동 순위를 적용하고 용량 미정은 순위에서 제외한다. */
    private List<QueryEvidenceRow> rank(List<QueryEvidenceRow> rows, final QueryCondition.Metric metric) {
        Collections.sort(rows, new Comparator<QueryEvidenceRow>() {
            public int compare(QueryEvidenceRow a, QueryEvidenceRow b) {
                if (metric == QueryCondition.Metric.COUNT) {
                    int count = Integer.compare(b.getCount(), a.getCount());
                    if (count != 0) return count;
                } else {
                    if (a.isRatioAvailable() != b.isRatioAvailable()) return a.isRatioAvailable() ? -1 : 1;
                    if (a.isRatioAvailable()) {
                        int ratio = Double.compare(b.getRatio(), a.getRatio());
                        if (ratio != 0) return ratio;
                    }
                }
                return a.getDisplayName().compareTo(b.getDisplayName());
            }
        });
        List<QueryEvidenceRow> ranked = new ArrayList<QueryEvidenceRow>();
        int rank = 0;
        double previous = 0;
        boolean previousAvailable = false;
        for (int i = 0; i < rows.size(); i++) {
            QueryEvidenceRow row = rows.get(i);
            if (metric == QueryCondition.Metric.COUNT) {
                if (i == 0 || rows.get(i - 1).getCount() != row.getCount()) rank = i + 1;
            } else if (row.isRatioAvailable()) {
                if (!previousAvailable || Double.compare(previous, row.getRatio()) != 0) rank = i + 1;
                previous = row.getRatio();
                previousAvailable = true;
            } else {
                rank = 0;
                previousAvailable = false;
            }
            ranked.add(row.withRank(rank));
        }
        return ranked;
    }
}
