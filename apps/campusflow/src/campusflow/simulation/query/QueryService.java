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

    public RouteComparisonRequest validateRoute(RouteComparisonRequest request) {
        return new RouteComparisonService(campus,engine).validate(request);
    }
    public RouteComparisonResult compareRoute(RouteComparisonRequest request) {
        requireKnownDataOrigin();
        return new RouteComparisonService(campus,engine).compare(request);
    }

    CampusReadRequest validateRead(CampusReadRequest view) {
        if (view == null || view.kind() == null || !campusflow.model.Days.all().contains(view.day()) || "일".equals(view.day()))
            throw new IllegalArgumentException("월요일부터 토요일 중 조회 시점을 알려주세요.");
        if (view.minute() < 0 || view.minute() >= 1440) throw new IllegalArgumentException("하루 안의 조회 시각이 필요합니다.");
        checkTimeRange(view.minute());
        Building building = view.building();
        campusflow.model.Elevator car = view.car();
        if (building != null && !campus.getBuildings().contains(building)) throw new IllegalArgumentException("등록 건물이 필요합니다.");
        if (car != null) {
            if (!campus.getElevators().contains(car) || building != null && car.getBuilding() != building)
                throw new IllegalArgumentException("건물과 등록 호기 대응을 확인해 주세요.");
            building = car.getBuilding();
        }
        if (view.kind() == CampusReadRequest.Kind.RANK) {
            if (building != null || car != null || view.subject() == null || view.metric() == null
                    || view.subject() == QueryCondition.Target.WALK && view.metric() != QueryCondition.Metric.COUNT)
                throw new IllegalArgumentException("전체 순위의 대상/지표를 확인해 주세요. 보행로는 이동 인원순만 지원합니다.");
            if (view.subject() == QueryCondition.Target.WALK && layout == null)
                throw new IllegalArgumentException("보행로 표시명을 확인할 지도 배치가 필요합니다.");
        } else if (view.subject() != null || view.metric() != QueryCondition.Metric.COUNT
                || view.kind() == CampusReadRequest.Kind.SUMMARY && (building != null || car != null))
            throw new IllegalArgumentException("요약/호기 현황의 허용 조건을 확인해 주세요.");
        return new CampusReadRequest(view.kind(), view.day(), view.minute(), view.subject(), view.metric(), building, car);
    }

    campusflow.model.Elevator resolveReadCar(String id) {
        for (campusflow.model.Elevator car : campus.getElevators()) if (car.getId().equals(id)) return car;
        throw new IllegalArgumentException("활성 등록 호기를 찾을 수 없습니다. 건물 또는 호기 식별자를 확인해 주세요.");
    }

    CampusReadResult read(CampusReadRequest input) {
        requireKnownDataOrigin();
        CampusReadRequest view = validateRead(input);
        SimulationSnapshot snapshot = engine.snapshotAt(view.day(), view.minute());
        String time = view.day() + "요일 " + Schedule.formatTime(view.minute());
        if (view.kind() == CampusReadRequest.Kind.SUMMARY) {
            int total = snapshot.getInClassCount() + snapshot.getWaitingCount() + snapshot.getMovingCount();
            String detail = "수업 중 " + snapshot.getInClassCount() + "명\n수업 전후 층 체류 " + snapshot.getWaitingCount()
                    + "명\n이동 중 " + snapshot.getMovingCount() + "명 (진입·승강장 대기 포함)\n진입·승강장 대기 "
                    + snapshot.getOccupancy().getTotalQueued() + "명 (이동 중 인원의 하위 집계)";
            return new CampusReadResult(time + " 기준 시뮬레이션 집계 인원은 " + total + "명입니다. 수업 중 " + snapshot.getInClassCount()
                    + "명 · 수업 전후 층 체류 " + snapshot.getWaitingCount() + "명 · 이동 중 " + snapshot.getMovingCount() + "명입니다. "
                    + "수업 중·수업 전후 체류·이동 중의 합이며 실제 교내 모든 사람을 센 값은 아닙니다.", detail, null, null, List.of());
        }
        if (view.kind() == CampusReadRequest.Kind.ELEVATOR) return elevatorRead(view, snapshot, time);
        List<QueryEvidenceRow> rows = new ArrayList<QueryEvidenceRow>();
        Occupancy occupancy = snapshot.getOccupancy();
        if (view.subject() == QueryCondition.Target.FLOOR) {
            for (Floor floor : campus.getFloors()) if (floor.getBuilding().isLecture()) {
                rows.add(new QueryEvidenceRow(floor.getId(), display(floor.getBuilding()) + " " + floor.getDisplayLabel(),
                        occupancy.getFloorCount(floor), floor.getCapacity(), floor.getCapacity() > 0,
                        analyzer.getFloorRatio(floor, occupancy), analyzer.analyzeFloor(floor, occupancy), 0));
            }
        } else for (Link link : campus.getLinks()) {
            boolean stair = view.subject() == QueryCondition.Target.STAIR;
            if (link.getType() != (stair ? LinkType.STAIR : LinkType.WALK)) continue;
            if (stair && (!link.getFrom().getBuilding().isLecture() || !link.getTo().getBuilding().isLecture())) continue;
            String name = stair ? link.getName() : layout.linkDisplayName(link);
            int capacity = stair ? link.getCapacity() : 0;
            rows.add(new QueryEvidenceRow(linkId(link), name, occupancy.getLinkCount(link), capacity, capacity > 0,
                    stair ? analyzer.getLinkRatio(link, occupancy) : Double.NaN,
                    stair ? analyzer.analyzeLink(link, occupancy) : null, 0));
        }
        List<QueryEvidenceRow> leaders = new ArrayList<QueryEvidenceRow>();
        for (QueryEvidenceRow row : rank(rows, view.metric())) if (row.getRank() == 1 && row.getCount() > 0
                && (view.metric() == QueryCondition.Metric.COUNT || row.isRatioAvailable())) leaders.add(row);
        String scope = view.subject() == QueryCondition.Target.FLOOR ? "등록 강의동 전체 층"
                : view.subject() == QueryCondition.Target.STAIR ? "등록 강의동 전체 계단" : "등록 보행로 전체";
        String basis = view.metric() == QueryCondition.Metric.COUNT ? "인원" : "점유율";
        if (leaders.isEmpty()) return new CampusReadResult(time + " 기준 " + scope + "에 표시할 " + basis + " 순위가 없습니다. "
                + "모든 집계 인원이 0명이거나 해당 비율을 계산할 용량 정보가 없습니다.", "", null, view.subject(), List.of());
        StringBuilder summary = new StringBuilder(time).append(" 기준 ").append(scope).append(" 중 ").append(basis).append("이 가장 높은 곳은 ");
        for (int i = 0; i < leaders.size(); i++) {
            QueryEvidenceRow row = leaders.get(i);
            if (i > 0) summary.append(", ");
            summary.append(row.getDisplayName()).append(" (").append(row.getCount()).append("명");
            if (row.isRatioAvailable()) summary.append(String.format(java.util.Locale.ROOT, ", %.1f%%", row.getRatio()*100));
            summary.append(')');
        }
        summary.append(leaders.size() > 1 ? "입니다. 공동 1위입니다." : "입니다.");
        if (view.subject() == QueryCondition.Target.WALK) summary.append(" 구간 내 이동 인원순이며 진입 대기 인원순과 다릅니다.");
        return new CampusReadResult(summary.toString(), "같은 시점의 " + scope + " " + rows.size() + "개를 비교한 시뮬레이션 결과입니다.",
                rankNavigation(view, leaders.get(0)), view.subject(), leaders);
    }

    private ValidatedQuery rankNavigation(CampusReadRequest view, QueryEvidenceRow row) {
        QueryValidator validator = new QueryValidator(campus, layout == null ? new CampusLayout() : layout);
        if (view.subject() == QueryCondition.Target.FLOOR) {
            Floor floor = campus.getFloor(row.getTargetId());
            return validator.validate(new QueryCondition(QueryCondition.Type.FLOOR_SNAPSHOT, view.day(), view.minute(), false,
                    null, -1, false, floor.getBuilding().getId(), List.of(QueryCondition.Target.FLOOR), view.metric(), floor.getDisplayLabel()), null);
        }
        for (Link link : campus.getLinks()) if (linkId(link).equals(row.getTargetId())) {
            QueryScreenContext screen = new QueryScreenContext(view.day(), view.minute(), (Floor)null, link);
            return validator.validate(new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY, null, -1, true,
                    null, -1, false, null, List.of(view.subject()), view.metric(), null), screen);
        }
        throw new IllegalArgumentException("순위의 등록 대상을 확인할 수 없습니다.");
    }

    private String display(Building building) {
        if (layout == null || "본관".equals(building.getName())) return building.getName();
        CampusLayout.Place place = layout.findByBuilding(building.getName());
        return place != null && place.isLecture() ? place.getDisplayName() : layout.displayName(building.getName());
    }

    private CampusReadResult elevatorRead(CampusReadRequest view, SimulationSnapshot snapshot, String time) {
        StringBuilder detail = new StringBuilder();
        int cars = 0, onboard = 0, queued = 0, missing = 0;
        Building only = null; boolean several = false;
        for (campusflow.model.Elevator car : campus.getElevators()) {
            if (view.building() != null && car.getBuilding() != view.building() || view.car() != null && car != view.car()) continue;
            cars++;
            if (only == null) only = car.getBuilding(); else if (only != car.getBuilding()) several = true;
            detail.append(display(car.getBuilding())).append(" · 호기 ").append(car.getId()).append('\n');
            campusflow.simulation.elevator.ElevatorCarSnapshot state = snapshot.getElevatorStates().get(car);
            if (engine.usesElevatorEvents()) {
                if (state == null) { missing++; detail.append("이 시점 호기 상태 미제공 · 탑승/대기 미정\n\n"); continue; }
                onboard += state.getOnboardCount(); queued += state.getQueuedCount();
                detail.append("탑승 ").append(state.getOnboardCount()).append("명 / 유효 한도 ").append(state.getBoardingCapacity())
                        .append("명 · 등록 정원 ").append(state.getRatedCapacity()).append("명\n승강장 대기 ").append(state.getQueuedCount()).append("명\n")
                        .append(state.getFloor() == null ? "층간 이동" : "현재 " + state.getFloor().getDisplayLabel())
                        .append(" · ").append(switch(state.getDirection()) { case UP -> "상행"; case DOWN -> "하행"; case IDLE -> "방향 없음"; })
                        .append(" · ").append(switch(state.getPhase()) { case IDLE -> "대기"; case MOVING -> "주행"; case OPENING -> "문 열기"; case UNLOADING -> "하차"; case BOARDING -> "승차"; case CLOSING -> "문 닫기"; });
                if (state.getTargetFloor() != null) detail.append(" · 목표 ").append(state.getTargetFloor().getDisplayLabel());
                detail.append('\n');
                if (Double.isFinite(state.getAreaOccupancyRatio())) detail.append(String.format(java.util.Locale.ROOT, "면적 점유율 %.1f%%\n", state.getAreaOccupancyRatio()*100));
                else detail.append("면적 점유율 미적용\n");
            } else {
                int demand = snapshot.getOccupancy().getElevatorDemand(car), waiting = snapshot.getOccupancy().getElevatorQueued(car);
                onboard += demand; queued += waiting;
                detail.append("이용 수요 ").append(demand).append("명 · 승강장 대기 ").append(waiting).append("명 · 등록 정원 ").append(car.getCapacity())
                        .append("명\n평균 대기 모델의 이용 수요이며 실제 객실 탑승/위치/문 상태가 아닙니다.\n");
            }
            detail.append('\n');
        }
        if (cars == 0) return new CampusReadResult(time + " 기준 조회 범위에 활성 등록 승강기가 없습니다.", "미등록·비활성 호기의 탑승/대기를 0명으로 추정하지 않습니다.", null, null, List.of());
        String scope = view.building() == null ? "활성 등록 승강기 전체" : display(view.building()) + " 승강기";
        String summary = time + " 기준 " + scope + " " + cars + "대의 현황입니다. "
                + (engine.usesElevatorEvents() ? (cars == missing ? "모든 호기 상태 미제공 · 탑승/대기 합계 미정."
                    : "상태 확인 " + (cars-missing) + "대 · 확인된 호기의 모델 탑승 합계 " + onboard + "명 · 승강장 대기 합계 " + queued + "명.")
                    : "평균 대기 모델 이용 수요 합계 " + onboard + "명 · 승강장 대기 합계 " + queued + "명. 실제 객실 탑승 인원이 아닙니다.");
        if (missing > 0) summary += " 상태 미제공 " + missing + "대는 합계에서 제외했습니다.";
        ValidatedQuery navigation = null;
        if (!several && only != null) navigation = new QueryValidator(campus, layout == null ? new CampusLayout() : layout).validate(
                new QueryCondition(QueryCondition.Type.BUILDING_COUNT, view.day(), view.minute(), false, null, -1, false,
                        only.getId(), List.of(QueryCondition.Target.FLOOR), QueryCondition.Metric.COUNT, null), null);
        return new CampusReadResult(summary, detail.toString().strip(), navigation, null, List.of());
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
