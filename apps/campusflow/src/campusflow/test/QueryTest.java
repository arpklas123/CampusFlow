package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.ElevatorLoader;
import campusflow.io.WalkScenarioLoader;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.model.WalkScenario;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.WalkMetrics;
import campusflow.simulation.query.QueryCondition;
import campusflow.simulation.query.QueryDataContext;
import campusflow.simulation.query.QueryJsonParser;
import campusflow.simulation.query.QueryComparisonRow;
import campusflow.simulation.query.QueryComparisonResult;
import campusflow.simulation.query.QueryAnswerFormatter;
import campusflow.simulation.query.QueryEvidenceRow;
import campusflow.simulation.query.QueryResult;
import campusflow.simulation.query.QueryScreenContext;
import campusflow.simulation.query.QueryService;
import campusflow.simulation.query.QueryValidator;
import campusflow.simulation.query.ValidatedQuery;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** 자연어 어댑터가 넘기는 조회 조건의 검증 규약. */
public class QueryTest implements TestSuite {
    public String getName() { return "자연어 조회 조건 검증"; }

    public void run(Assertions check) throws Exception {
        Campus campus = new Campus();
        Building engineering = new Building("ENG", "공학관", PlaceKind.LECTURE, 0, 0);
        Building dorm = new Building("DORM_N", "N동", PlaceKind.DORM, 0, 0);
        Building isolated = new Building("QUIET", "조용한곳", PlaceKind.FACILITY, 0, 0);
        campus.addBuilding(engineering);
        campus.addBuilding(dorm);
        campus.addBuilding(isolated);
        Floor first = new Floor("ENG-1F", engineering, "1", 2, 1);
        Floor second = new Floor("ENG-2F", engineering, "2", 10, 1);
        Floor noCapacity = new Floor("ENG-3F", engineering, "3", 0, 0);
        Floor dormEntrance = new Floor("DORM-N-1", dorm, "1", 0, 0);
        Floor isolatedFloor = new Floor("QUIET-1F", isolated, "1", 5, 0);
        campus.addFloor(first);
        campus.addFloor(second);
        campus.addFloor(noCapacity);
        campus.addFloor(dormEntrance);
        campus.addFloor(isolatedFloor);
        Link stair = new Link(LinkType.STAIR, first, second, 20, 10);
        Link parallelStair = new Link(LinkType.STAIR, first, second, 40, 10);
        Link walk = new Link(LinkType.WALK, first, dormEntrance, 20, 0);
        campus.addLink(stair);
        campus.addLink(parallelStair);
        campus.addLink(walk);
        CampusLayout layout = new CampusLayout();
        layout.addPlace(new CampusLayout.Place("공학관 위치", PlaceKind.LECTURE, "공학관", 0, 0));
        layout.addPlace(new CampusLayout.Place("N동", PlaceKind.DORM, "", 0, 0, "101동"));
        QueryValidator validator = new QueryValidator(campus, layout);
        QueryJsonParser parser = new QueryJsonParser();
        QueryCondition parsed = parser.parse("{\"query_type\":\"snapshot_rank\",\"day\":\"수\",\"time\":\"12:50\",\"building_id\":\"공학관\",\"targets\":[\"floor\",\"stair\"],\"metric\":\"occupancy_ratio\"}");
        check.same("JSON 조회 종류", QueryCondition.Type.SNAPSHOT_RANK.name(), parsed.getType().name());
        check.same("JSON 시각", 12 * 60 + 50, parsed.getTimeMinutes());
        check.same("JSON 대상 수", 2, parsed.getTargets().size());
        jsonInvalid(check, parser, "{\"query_type\":\"snapshot_rank\",\"day\":\"수\",\"time\":\"12:50\",\"building_id\":\"공학관\",\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\",\"sql\":\"select *\"}");
        QueryCondition count = parser.parse("{\"query_type\":\"snapshot_rank\",\"day\":\"수\",\"time\":\"12:50\",\"building_id\":\"공학관\",\"targets\":[\"floor\"],\"metric\":\"count\"}");
        check.same("JSON 인원순 지표", QueryCondition.Metric.COUNT.name(), count.getMetric().name());
        QueryCondition escaped = parser.parse("{\"query_type\":\"snapshot_rank\",\"day\":\"수\",\"time\":\"12:50\",\"building_id\":\"\\uACF5\\uD559\\uAD00\",\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\"}");
        check.same("JSON 유니코드 장소명", "공학관", escaped.getPlaceText());
        jsonInvalid(check, parser, "{\"query_type\":\"snapshot_rank\",\"day\":\"수\",\"time\":\"12:50\",\"building_id\":\"\\uD800\",\"targets\":[\"floor\"],\"metric\":\"count\"}");
        jsonInvalid(check, parser, "{\"query_type\":\"snapshot_rank\",\"day\":\"수\",\"time\":\"12:50\",\"building_id\":\"공학관\",\"targets\":[\"floor\"],\"metric\":\"count\",\"use_screen_time\":true}");
        jsonInvalid(check, parser, "{\"query_type\":\"snapshot_rank\",\"day\":\"수\",\"time\":\"12:50\",\"building_id\":\"공학관\",\"targets\":[\"floor\"],\"metric\":\"count\",}");
        jsonInvalid(check, parser, "{\"query_type\":\"snapshot_rank\",\"day\":\"수\",\"time\":\"12:60\",\"building_id\":\"공학관\",\"targets\":[\"floor\"],\"metric\":\"count\"}");
        jsonInvalid(check, parser, "{\"query_type\":\"snapshot_rank\",\"day\":\"수\",\"time\":\"12:-1\",\"building_id\":\"공학관\",\"targets\":[\"floor\"],\"metric\":\"count\"}");
        jsonInvalid(check, parser, "{\"query_type\":\"snapshot_rank\",\"day\":\"수\",\"time\":\"24:00\",\"building_id\":\"공학관\",\"targets\":[\"floor\"],\"metric\":\"count\"}");
        jsonInvalid(check, parser, "{\"query_type\":\"compare\",\"day\":\"수\",\"time\":\"12:50\",\"comparison_day\":\"수\",\"comparison_time\":\"12:60\",\"building_id\":\"공학관\",\"targets\":[\"floor\"],\"metric\":\"count\"}");
        jsonInvalid(check, parser, "{\"query_type\":\"compare\",\"day\":\"수\",\"time\":\"12:50\",\"comparison_day\":\"수\",\"comparison_time\":\"12:-1\",\"building_id\":\"공학관\",\"targets\":[\"floor\"],\"metric\":\"count\"}");
        jsonInvalid(check, parser, "{\"query_type\":\"current_summary\",\"day\":\"수\",\"time\":\"13:00\",\"use_screen_time\":false,\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\"}");
        QueryCondition selectedJson = parser.parse("{\"query_type\":\"current_summary\",\"use_screen_time\":true,\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\"}");
        check.truth("현재 선택 결과는 장소 생략 가능", selectedJson.getPlaceText() == null);

        QueryCondition explicit = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK, "수", 12 * 60 + 50,
                false, "공학관", Arrays.asList(QueryCondition.Target.FLOOR, QueryCondition.Target.STAIR));
        ValidatedQuery validated = validator.validate(explicit, new QueryScreenContext("월", 9 * 60));
        check.same("명시 요일 유지", "수", validated.getDay());
        check.same("명시 시각 유지", 12 * 60 + 50, validated.getTimeMinutes());
        check.same("건물 내부 ID", "ENG", validated.getBuilding().getId());
        check.same("대상 수", 2, validated.getTargets().size());
        QueryCondition wrongCurrentTime = new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY,
                "수", 13 * 60, false, "공학관", Arrays.asList(QueryCondition.Target.FLOOR));
        try {
            validator.validate(wrongCurrentTime, new QueryScreenContext("수", 12 * 60 + 50, second, null));
            check.fail("현재 선택 결과가 화면과 다른 시점을 조회함");
        } catch (IllegalArgumentException expected) {
            check.truth("현재 선택 결과의 화면 시점 강제", expected.getMessage().contains("화면 시점"));
        }

        QueryCondition current = new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY, null, -1,
                true, "101동", Arrays.asList(QueryCondition.Target.WALK));
        ValidatedQuery screen = validator.validate(current, new QueryScreenContext("수", 12 * 60 + 45,
                null, walk));
        check.same("지금은 화면 요일", "수", screen.getDay());
        check.same("지금은 화면 시각", 12 * 60 + 45, screen.getTimeMinutes());
        check.same("생활관 표시명은 내부 건물", "DORM_N", screen.getBuilding().getId());

        Student one = new Student("1", "학생1", "전공", 1, first, 1.3);
        Student two = new Student("2", "학생2", "전공", 1, first, 1.3);
        Student three = new Student("3", "학생3", "전공", 1, first, 1.3);
        one.getTimeTable().add(new Schedule("수", 12 * 60, 13 * 60, first, "101", "수업"));
        two.getTimeTable().add(new Schedule("수", 12 * 60, 13 * 60, second, "201", "수업"));
        three.getTimeTable().add(new Schedule("수", 12 * 60, 13 * 60, second, "202", "수업"));
        one.getTimeTable().sort();
        two.getTimeTable().sort();
        three.getTimeTable().sort();
        SimulationEngine engine = new SimulationEngine(campus, Arrays.asList(one, two, three));
        QueryService unverified = new QueryService(campus, engine, new CongestionAnalyzer());
        try {
            unverified.query(validated);
            check.fail("출처 미확인 엔진의 조회를 허용함");
        } catch (IllegalStateException expected) {
            check.truth("출처 미확인 조회 차단", expected.getMessage().contains("출처"));
        }
        QueryService service = new QueryService(campus, engine, new CongestionAnalyzer(),
                QueryDataContext.testFixture(), layout);
        try {
            new QueryAnswerFormatter().format(new QueryResult(validated, engine.snapshotAt("수", 12 * 60 + 50),
                    Arrays.<QueryEvidenceRow>asList(), Arrays.<QueryEvidenceRow>asList()));
            check.fail("출처 미확인 결과를 정형 답변으로 표시함");
        } catch (IllegalStateException expected) {
            check.truth("정형 답변 출처 검사", expected.getMessage().contains("출처"));
        }
        try {
            service.query(screen);
            check.fail("시나리오 없는 보행로 대기를 0명으로 표시함");
        } catch (IllegalStateException expected) {
            check.truth("시나리오 없는 보행로 대기 차단", expected.getMessage().contains("시나리오"));
        }
        Map<Link, WalkScenario.Profile> profiles = new HashMap<Link, WalkScenario.Profile>();
        profiles.put(walk, new WalkScenario.Profile(3, 1, "테스트 시나리오"));
        SimulationEngine walkEngine = new SimulationEngine(campus, Arrays.asList(one, two, three),
                new WalkScenario("테스트", 1, profiles));
        QueryService walkService = new QueryService(campus, walkEngine, new CongestionAnalyzer(),
                QueryDataContext.testFixture(), layout);
        try {
            new QueryService(campus, walkEngine, new CongestionAnalyzer(),
                    QueryDataContext.testFixture()).query(screen);
            check.fail("지도 배치 없는 보행로 표시명을 허용함");
        } catch (IllegalStateException expected) {
            check.truth("지도 배치 누락 안내", expected.getMessage().contains("지도 배치"));
        }
        QueryResult walkResult = walkService.query(screen);
        check.same("선택 보행로 한 개", 1, walkResult.getWalkRows().size());
        QueryEvidenceRow walkRow = walkResult.getWalkRows().get(0);
        check.same("보행로 이동은 스냅샷 간선 인원", walkEngine.snapshotAt("수", 12 * 60 + 45)
                .getOccupancy().getLinkCount(walk), walkRow.getCount());
        check.same("보행로 대기는 두 진입점 합", walkRow.getQueuedFrom() + walkRow.getQueuedTo(),
                walkRow.getQueuedTotal());
        String walkAnswer = new QueryAnswerFormatter().format(walkResult);
        check.truth("보행로 이동과 대기 분리", walkAnswer.contains("구간 이동") && walkAnswer.contains("진입 대기"));
        check.truth("생활관 보행로 표시명 일치", walkAnswer.contains("조회 장소: 101동")
                && walkResult.getWalkRows().get(0).getDisplayName().contains("101동")
                && !walkResult.getWalkRows().get(0).getDisplayName().contains("N동"));
        check.truth("보행로 안전 판정 없음", !walkAnswer.contains("안전"));
        QueryCondition walkCount = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK, "수", 12 * 60 + 45,
                false, null, -1, false, "공학관", Arrays.asList(QueryCondition.Target.WALK),
                QueryCondition.Metric.COUNT);
        QueryResult walkCountResult = walkService.query(validator.validate(walkCount, null));
        check.same("보행로 인원 조회", 1, walkCountResult.getWalkRows().size());
        QueryCondition noWalk = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK, "수", 12 * 60 + 45,
                false, null, -1, false, "조용한곳", Arrays.asList(QueryCondition.Target.WALK),
                QueryCondition.Metric.COUNT);
        QueryResult noWalkResult = walkService.query(validator.validate(noWalk, null));
        check.same("등록 보행로 없는 결과", 0, noWalkResult.getWalkRows().size());
        check.truth("보행로 대상 없음 안내", new QueryAnswerFormatter().format(noWalkResult)
                .contains("등록된 보행로 조회 대상이 없습니다"));
        QueryCondition walkCompare = new QueryCondition(QueryCondition.Type.COMPARE, "수", 12 * 60 + 45,
                false, "수", 12 * 60 + 46, false, "공학관", Arrays.asList(QueryCondition.Target.WALK),
                QueryCondition.Metric.COUNT);
        QueryComparisonResult comparedWalk = walkService.compare(validator.validate(walkCompare, null));
        check.same("보행로 두 시점 비교", 1, comparedWalk.getWalkRows().size());
        check.truth("보행로 비교에 이동·대기 표시", new QueryAnswerFormatter().formatComparison(comparedWalk)
                .contains("보행로 이동·진입 대기 증감"));
        Map<Link, String> dbLinks = new HashMap<Link, String>();
        dbLinks.put(stair, "DB-1");
        dbLinks.put(parallelStair, "DB-2");
        dbLinks.put(walk, "DB-3");
        QueryDataContext mapped = QueryDataContext.projectData(campus, "DB 버전", "CSV 설정 버전", dbLinks);
        check.same("DB 간선 ID 대응", "DB-3", mapped.getLinkId(walk));
        try {
            new QueryService(campus, walkEngine, new CongestionAnalyzer(), mapped).query(screen);
            check.fail("버전 문자열만으로 DB 출처를 검증된 것으로 허용함");
        } catch (IllegalStateException expected) {
            check.truth("실제 DB 연결 전 결과 차단", expected.getMessage().contains("DB"));
        }
        dbLinks.remove(walk);
        try {
            QueryDataContext.projectData(campus, "DB 버전", "CSV 설정 버전", dbLinks);
            check.fail("누락된 DB 간선 대응을 허용함");
        } catch (IllegalArgumentException expected) { check.counted(); }
        QueryResult result = service.query(validated);
        check.same("조회 결과 층 수", 3, result.getFloorRows().size());
        QueryEvidenceRow firstRow = result.getFloorRows().get(0);
        check.same("점유율순은 정원 대비 비율 우선", "ENG-1F", firstRow.getTargetId());
        check.same("순위 1", 1, firstRow.getRank());
        check.same("층 인원", 1, firstRow.getCount());
        check.same("병렬 계단 결과 수", 2, result.getStairRows().size());
        check.truth("병렬 계단 대상 ID 구분", !result.getStairRows().get(0).getTargetId()
                .equals(result.getStairRows().get(1).getTargetId()));
        check.same("용량 미정 층은 점유율순 제외", 0, result.getFloorRows().get(2).getRank());
        String answer = new QueryAnswerFormatter().format(result);
        check.truth("정형 답변에 시뮬레이션 표시", answer.contains("시뮬레이션 예측"));
        check.truth("정형 답변에 근거 수치", answer.contains("1명 / 2명 (50%"));
        check.truth("정형 답변에 테스트 출처", answer.contains("테스트 자료 기반"));
        check.truth("정형 답변에 시나리오 상태", answer.contains("시나리오: 미지정"));
        check.truth("정형 답변에 조회 식별자", answer.contains(result.getQueryId()));
        check.truth("정형 답변에 대상 ID", answer.contains("ID: ENG-1F"));
        check.truth("용량 미정 비율 순위 제외 안내", answer.contains("점유율 산정 불가·비율 순위 제외"));
        QueryCondition noStairs = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK, "수", 12 * 60 + 50,
                false, "101동", Arrays.asList(QueryCondition.Target.STAIR));
        QueryResult noStairResult = service.query(validator.validate(noStairs, null));
        check.same("등록 계단 없는 결과", 0, noStairResult.getStairRows().size());
        String noStairAnswer = new QueryAnswerFormatter().format(noStairResult);
        check.truth("계단 대상 없음 안내", noStairAnswer.contains("등록된 계단 조회 대상이 없습니다"));
        check.truth("대상 없음은 0명으로 추정하지 않음", !noStairAnswer.contains("0명"));
        QueryCondition zeroFloor = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK, "수", 13 * 60,
                false, "공학관", Arrays.asList(QueryCondition.Target.FLOOR));
        String zeroFloorAnswer = new QueryAnswerFormatter().format(service.query(validator.validate(zeroFloor, null)));
        check.truth("실제 0명은 수치로 표시", zeroFloorAnswer.contains("0명 / 2명"));
        check.truth("실제 0명은 대상 없음이 아님", !zeroFloorAnswer.contains("등록된 층 조회 대상이 없습니다"));
        QueryResult byCount = service.query(validator.validate(count, null));
        check.same("인원순은 인원 많은 층 우선", "ENG-2F", byCount.getFloorRows().get(0).getTargetId());
        check.same("용량 미정도 인원순에 포함", 3, byCount.getFloorRows().get(2).getRank());
        check.truth("인원순 기준 표시", new QueryAnswerFormatter().format(byCount).contains("인원순"));
        check.truth("용량 미정 인원순 유지", !new QueryAnswerFormatter().format(byCount).contains("비율 순위 제외"));
        QueryCondition selectedFloor = new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY, null, -1,
                true, "공학관", Arrays.asList(QueryCondition.Target.FLOOR));
        ValidatedQuery selected = validator.validate(selectedFloor,
                new QueryScreenContext("수", 12 * 60 + 50, second, null));
        QueryResult selectedResult = service.query(selected);
        check.same("현재 선택 층만 요약", 1, selectedResult.getFloorRows().size());
        check.same("선택 층 ID", "ENG-2F", selectedResult.getFloorRows().get(0).getTargetId());
        ValidatedQuery selectedFromJson = validator.validate(selectedJson,
                new QueryScreenContext("수", 12 * 60 + 50, second, null));
        check.same("선택 층에서 장소 확인", "ENG", selectedFromJson.getBuilding().getId());
        QueryCondition selectedStair = new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY, null, -1,
                true, "공학관", Arrays.asList(QueryCondition.Target.STAIR));
        QueryResult stairSummary = service.query(validator.validate(selectedStair,
                new QueryScreenContext("수", 12 * 60 + 50, null, stair)));
        check.same("현재 선택 계단만 요약", 1, stairSummary.getStairRows().size());
        check.truth("선택 요약에 임의 순위 없음", !new QueryAnswerFormatter().format(stairSummary).contains("1위"));
        invalid(check, validator, selectedFloor, "선택");
        QueryCondition comparison = new QueryCondition(QueryCondition.Type.COMPARE, "수", 12 * 60 + 50,
                false, "수", 13 * 60, false, "공학관",
                Arrays.asList(QueryCondition.Target.FLOOR));
        QueryComparisonResult compared = service.compare(validator.validate(comparison, null));
        check.same("비교 두번째 시각", 13 * 60, compared.getSecond().getQuery().getTimeMinutes());
        check.same("비교 대상 수", 3, compared.getFloorRows().size());
        check.same("비교 인원 증감", -1, compared.getFloorRows().get(0).getCountDifference());
        String comparisonAnswer = new QueryAnswerFormatter().formatComparison(compared);
        check.truth("비교 답변에 증감", comparisonAnswer.contains("1명 → 0명 (-1명)"));
        check.truth("비교의 용량 미정 안내", comparisonAnswer.contains("용량 미정으로 점유율 산정 불가"));
        QueryCondition noStairCompare = new QueryCondition(QueryCondition.Type.COMPARE, "수", 12 * 60 + 50,
                false, "수", 13 * 60, false, "101동", Arrays.asList(QueryCondition.Target.STAIR));
        String emptyCompareAnswer = new QueryAnswerFormatter().formatComparison(
                service.compare(validator.validate(noStairCompare, null)));
        check.truth("비교 대상 없음 안내", emptyCompareAnswer.contains("등록된 계단 조회 대상이 없습니다"));
        try {
            service.query(validator.validate(new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK,
                    "수", 8 * 60, false, "공학관", Arrays.asList(QueryCondition.Target.FLOOR)), null));
            check.fail("엔진 조회 범위 밖 시각을 허용함");
        } catch (IllegalArgumentException expected) {
            check.truth("엔진 조회 범위 안내", expected.getMessage().contains("조회 시각"));
        }

        invalid(check, validator, new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK, "일", 600,
                false, "공학관", Arrays.asList(QueryCondition.Target.FLOOR)), "요일");
        invalid(check, validator, new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK, "월", 24 * 60,
                false, "공학관", Arrays.asList(QueryCondition.Target.FLOOR)), "시각");
        invalid(check, validator, new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK, "월", 600,
                false, "2공학관", Arrays.asList(QueryCondition.Target.FLOOR)), "장소");
        invalid(check, validator, new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK, "월", 600,
                false, "공학관", Arrays.<QueryCondition.Target>asList()), "대상");
        try {
            validator.validate(current, null);
            check.fail("화면 시점 없는 지금을 허용함");
        } catch (IllegalArgumentException expected) {
            check.truth("화면 시점 누락 안내", expected.getMessage().contains("화면"));
        }
        localCsvData(check);
    }

    /** 실제 프로젝트 CSV 로딩 결과를 로컬 출처로만 표시하고 기존 엔진 수치와 대조한다. */
    private void localCsvData(Assertions check) throws Exception {
        DataLoader.CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        new ElevatorLoader().load(new File(ElevatorLoader.DEFAULT_FILE), data.getCampus());
        WalkScenario scenario = new WalkScenarioLoader().load(
                new File(WalkScenarioLoader.DEFAULT_FILE), data.getCampus());
        SimulationEngine loadedEngine = new SimulationEngine(data.getCampus(), data.getStudents(), scenario);
        QueryCondition condition = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK,
                "월", 14 * 60 + 30, false, "공학관", Arrays.asList(QueryCondition.Target.FLOOR));
        ValidatedQuery validated = new QueryValidator(data.getCampus(), data.getLayout())
                .validate(condition, null);
        QueryResult result = new QueryService(data.getCampus(), loadedEngine,
                new CongestionAnalyzer(), QueryDataContext.localCsv()).query(validated);
        check.truth("프로젝트 CSV 층 조회", !result.getFloorRows().isEmpty());
        QueryEvidenceRow row = result.getFloorRows().get(0);
        check.same("프로젝트 CSV 결과와 기존 엔진 일치",
                loadedEngine.snapshotAt("월", 14 * 60 + 30).getOccupancy()
                        .getFloorCount(data.getCampus().getFloor(row.getTargetId())), row.getCount());
        String answer = new QueryAnswerFormatter().format(result);
        check.truth("로컬 CSV 출처 표시", answer.contains("로컬 프로젝트 CSV 기반 시뮬레이션"));
        check.truth("로컬 CSV를 DB로 표시하지 않음", !answer.contains("DB 기본 입력 기반"));

        QueryValidator validator = new QueryValidator(data.getCampus(), data.getLayout());
        QueryService service = new QueryService(data.getCampus(), loadedEngine,
                new CongestionAnalyzer(), QueryDataContext.localCsv(), data.getLayout());
        // 같은 실제 CSV에서도 인원순과 점유율순을 다른 지표로 유지한다.
        QueryCondition countCondition = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK,
                "월", 14 * 60 + 30, false, null, -1, false, "공학관",
                Arrays.asList(QueryCondition.Target.FLOOR), QueryCondition.Metric.COUNT);
        QueryResult countResult = service.query(validator.validate(countCondition, null));
        check.same("CSV 인원순 대상 수", result.getFloorRows().size(), countResult.getFloorRows().size());
        for (int i = 1; i < countResult.getFloorRows().size(); i++) {
            check.truth("CSV 인원순 내림차순", countResult.getFloorRows().get(i - 1).getCount()
                    >= countResult.getFloorRows().get(i).getCount());
        }
        check.truth("CSV 인원순 답변 기준", new QueryAnswerFormatter().format(countResult)
                .contains("층 (인원순)"));
        check.truth("CSV 점유율순 답변 기준", answer.contains("층 (점유율순)"));
        QueryCondition comparison = new QueryCondition(QueryCondition.Type.COMPARE,
                "월", 14 * 60 + 30, false, "월", 14 * 60 + 31, false, "공학관",
                Arrays.asList(QueryCondition.Target.FLOOR, QueryCondition.Target.STAIR));
        QueryComparisonResult compared = service.compare(validator.validate(comparison, null));
        SimulationSnapshot first = loadedEngine.snapshotAt("월", 14 * 60 + 30);
        SimulationSnapshot second = loadedEngine.snapshotAt("월", 14 * 60 + 31);
        check.truth("프로젝트 CSV 두 시점 층 비교", !compared.getFloorRows().isEmpty());
        check.truth("프로젝트 CSV 두 시점 계단 비교", !compared.getStairRows().isEmpty());
        CongestionAnalyzer csvAnalyzer = new CongestionAnalyzer();
        for (QueryEvidenceRow floorRow : result.getFloorRows()) {
            Floor floor = data.getCampus().getFloor(floorRow.getTargetId());
            check.same("CSV 층 정원", floor.getCapacity(), floorRow.getCapacity());
            check.truth("CSV 층 점유율 산정 여부", floorRow.isRatioAvailable() == (floor.getCapacity() > 0));
            if (floor.getCapacity() > 0) {
                check.near("CSV 층 점유율", csvAnalyzer.getFloorRatio(floor, first.getOccupancy()),
                        floorRow.getRatio(), 0.000000001);
                check.same("CSV 층 혼잡 단계", csvAnalyzer.analyzeFloor(floor, first.getOccupancy()).name(),
                        floorRow.getLevel().name());
                check.truth("CSV 층 답변 인원·정원 단위", answer.contains(floorRow.getCount()
                        + "명 / " + floorRow.getCapacity() + "명"));
            }
        }
        for (QueryComparisonRow change : compared.getFloorRows()) {
            Floor floor = data.getCampus().getFloor(change.getFirst().getTargetId());
            int before = first.getOccupancy().getFloorCount(floor);
            int after = second.getOccupancy().getFloorCount(floor);
            check.same("CSV 비교 첫 시점 층", before, change.getFirst().getCount());
            check.same("CSV 비교 둘째 시점 층", after, change.getSecond().getCount());
            check.same("CSV 비교 층 증감", after - before, change.getCountDifference());
        }
        for (QueryComparisonRow change : compared.getStairRows()) {
            Link link = localLink(data.getCampus(), change.getFirst().getTargetId());
            int before = first.getOccupancy().getLinkCount(link);
            int after = second.getOccupancy().getLinkCount(link);
            check.same("CSV 비교 첫 시점 계단", before, change.getFirst().getCount());
            check.same("CSV 비교 둘째 시점 계단", after, change.getSecond().getCount());
            check.same("CSV 비교 계단 증감", after - before, change.getCountDifference());
            check.same("CSV 계단 용량", link.getCapacity(), change.getFirst().getCapacity());
            check.truth("CSV 계단 점유율 산정 여부",
                    change.getFirst().isRatioAvailable() == (link.getCapacity() > 0));
            if (link.getCapacity() > 0) {
                check.near("CSV 계단 점유율", csvAnalyzer.getLinkRatio(link, first.getOccupancy()),
                        change.getFirst().getRatio(), 0.000000001);
                check.same("CSV 계단 혼잡 단계", csvAnalyzer.analyzeLink(link, first.getOccupancy()).name(),
                        change.getFirst().getLevel().name());
            }
        }
        String comparisonAnswer = new QueryAnswerFormatter().formatComparison(compared);
        check.truth("CSV 비교 출처 표시", comparisonAnswer.contains("로컬 프로젝트 CSV 기반 시뮬레이션"));
        check.truth("CSV 계단 비교 인원 단위", comparisonAnswer.contains("계단 증감")
                && comparisonAnswer.contains("명 → "));

        int walkTime = 9 * 60 + 23;
        QueryCondition walkCondition = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK,
                "화", walkTime, false, null, -1, false, "공학서쪽",
                Arrays.asList(QueryCondition.Target.WALK), QueryCondition.Metric.COUNT);
        QueryResult walkResult = service.query(validator.validate(walkCondition, null));
        SimulationSnapshot walkSnapshot = loadedEngine.snapshotAt("화", walkTime);
        check.truth("프로젝트 CSV 보행로 조회", !walkResult.getWalkRows().isEmpty());
        boolean sawQueue = false;
        for (QueryEvidenceRow walkRow : walkResult.getWalkRows()) {
            Link link = localLink(data.getCampus(), walkRow.getTargetId());
            WalkMetrics metrics = walkSnapshot.getWalkMetrics(link);
            check.truth("CSV 보행로 시나리오 근거", metrics != null);
            check.same("CSV 보행로 이동 인원", walkSnapshot.getOccupancy().getLinkCount(link),
                    walkRow.getCount());
            check.same("CSV 보행로 시작점 대기", metrics.queuedFrom, walkRow.getQueuedFrom());
            check.same("CSV 보행로 끝점 대기", metrics.queuedTo, walkRow.getQueuedTo());
            check.same("CSV 보행로 근거 출처", metrics.source, walkRow.getScenarioSource());
            if (walkRow.getQueuedTotal() > 0) sawQueue = true;
        }
        check.truth("프로젝트 CSV에서 실제 진입 대기 발생", sawQueue);
        String walkAnswer = new QueryAnswerFormatter().format(walkResult);
        check.truth("CSV 보행 답변 출처 표시", walkAnswer.contains("로컬 프로젝트 CSV 기반 시뮬레이션"));
        check.truth("CSV 보행 답변의 이동·대기 구분",
                walkAnswer.contains("구간 이동") && walkAnswer.contains("진입 대기"));
        check.truth("CSV 보행 답변 인원 단위", walkAnswer.contains("구간 이동 ")
                && walkAnswer.contains("명, 진입 대기 "));

        // 등록된 생활관 표시명 전체를 조회하고 내부 건물명과 답변 표시를 구분한다.
        Map<String, QueryResult> dormResults = new HashMap<String, QueryResult>();
        for (CampusLayout.Place place : data.getLayout().getPlaces()) {
            if (place.getKind() != PlaceKind.DORM) continue;
            String label = place.getDisplayName();
            check.truth("CSV 생활관 번호 범위", label.matches("10[1-8]동"));
            QueryCondition dormCondition = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK,
                    "화", walkTime, false, null, -1, false, label,
                    Arrays.asList(QueryCondition.Target.WALK), QueryCondition.Metric.COUNT);
            ValidatedQuery dormQuery = validator.validate(dormCondition, null);
            check.same("CSV 생활관 내부 건물명", place.getName(), dormQuery.getBuilding().getName());
            check.same("CSV 생활관 답변 표시명", label, dormQuery.getPlaceDisplayName());
            QueryResult dormResult = service.query(dormQuery);
            check.truth("CSV 생활관 연결 보행로 조회", !dormResult.getWalkRows().isEmpty());
            String dormAnswer = new QueryAnswerFormatter().format(dormResult);
            check.truth("CSV 생활관 답변 조회 장소", dormAnswer.contains("조회 장소: " + label));
            for (QueryEvidenceRow dormWalkRow : dormResult.getWalkRows()) {
                check.truth("CSV 생활관 보행로 이름", dormWalkRow.getDisplayName().contains(label));
            }
            check.truth("CSV 생활관 표시명 중복 없음", dormResults.put(label, dormResult) == null);
        }
        check.same("CSV 생활관 표시명 수", 8, dormResults.size());
        for (int number = 101; number <= 108; number++) {
            check.truth("CSV 생활관 번호별 조회", dormResults.containsKey(number + "동"));
        }
        QueryResult dormResult = dormResults.get("101동");
        QueryCondition dormComparison = new QueryCondition(QueryCondition.Type.COMPARE,
                "화", walkTime, false, "화", walkTime + 1, false, "101동",
                Arrays.asList(QueryCondition.Target.WALK), QueryCondition.Metric.COUNT);
        QueryComparisonResult dormCompared = service.compare(validator.validate(dormComparison, null));
        check.truth("CSV 생활관 비교 표시명", new QueryAnswerFormatter().formatComparison(dormCompared)
                .contains("조회 장소: 101동"));
        Link dormWalk = localLink(data.getCampus(), dormResult.getWalkRows().get(0).getTargetId());
        QueryCondition dormCurrent = new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY,
                null, -1, true, "101동", Arrays.asList(QueryCondition.Target.WALK));
        QueryResult dormCurrentResult = service.query(validator.validate(dormCurrent,
                new QueryScreenContext("화", walkTime, null, dormWalk)));
        check.truth("CSV 생활관 현재 선택 표시명", new QueryAnswerFormatter().format(dormCurrentResult)
                .contains("조회 장소: 101동"));

        // 아직 화면 연결 전이므로 선택 객체와 시점만 전달해 현재 요약을 검증한다.
        Floor selectedCsvFloor = data.getCampus().getFloor(row.getTargetId());
        QueryCondition currentFloor = new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY,
                null, -1, true, null, Arrays.asList(QueryCondition.Target.FLOOR));
        QueryResult currentFloorResult = service.query(validator.validate(currentFloor,
                new QueryScreenContext("월", 14 * 60 + 30, selectedCsvFloor, null)));
        check.same("CSV 현재 선택 층 한 개", 1, currentFloorResult.getFloorRows().size());
        check.same("CSV 현재 선택 층 ID", selectedCsvFloor.getId(),
                currentFloorResult.getFloorRows().get(0).getTargetId());
        check.same("CSV 현재 선택 시점 층 인원", first.getOccupancy().getFloorCount(selectedCsvFloor),
                currentFloorResult.getFloorRows().get(0).getCount());
        check.truth("CSV 현재 요약 화면 시점 표시", new QueryAnswerFormatter().format(currentFloorResult)
                .contains("현재 화면 기준 월요일 14:30"));

        Link selectedCsvStair = localLink(data.getCampus(), compared.getStairRows().get(0)
                .getFirst().getTargetId());
        QueryCondition currentStair = new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY,
                null, -1, true, null, Arrays.asList(QueryCondition.Target.STAIR));
        QueryResult currentStairResult = service.query(validator.validate(currentStair,
                new QueryScreenContext("월", 14 * 60 + 30, null, selectedCsvStair)));
        check.same("CSV 현재 선택 계단 한 개", 1, currentStairResult.getStairRows().size());
        check.same("CSV 현재 선택 계단 인원", first.getOccupancy().getLinkCount(selectedCsvStair),
                currentStairResult.getStairRows().get(0).getCount());

        Link selectedCsvWalk = localLink(data.getCampus(), walkResult.getWalkRows().get(0).getTargetId());
        QueryCondition currentWalk = new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY,
                null, -1, true, null, Arrays.asList(QueryCondition.Target.WALK));
        QueryResult currentWalkResult = service.query(validator.validate(currentWalk,
                new QueryScreenContext("화", walkTime, null, selectedCsvWalk)));
        check.same("CSV 현재 선택 보행로 한 개", 1, currentWalkResult.getWalkRows().size());
        check.same("CSV 현재 선택 보행로 이동 인원", walkSnapshot.getOccupancy()
                .getLinkCount(selectedCsvWalk), currentWalkResult.getWalkRows().get(0).getCount());
        check.same("CSV 현재 선택 보행로 진입 대기", walkSnapshot.getWalkMetrics(selectedCsvWalk).queuedFrom
                + walkSnapshot.getWalkMetrics(selectedCsvWalk).queuedTo,
                currentWalkResult.getWalkRows().get(0).getQueuedTotal());

        // 보행로 비교는 두 스냅샷의 이동 인원과 진입 대기 차이를 각각 대조한다.
        QueryCondition walkComparison = new QueryCondition(QueryCondition.Type.COMPARE,
                "화", walkTime, false, "화", walkTime + 1, false, "공학서쪽",
                Arrays.asList(QueryCondition.Target.WALK), QueryCondition.Metric.COUNT);
        QueryComparisonResult walkCompared = service.compare(validator.validate(walkComparison, null));
        SimulationSnapshot nextWalkSnapshot = loadedEngine.snapshotAt("화", walkTime + 1);
        check.truth("CSV 보행로 두 시점 비교", !walkCompared.getWalkRows().isEmpty());
        for (QueryComparisonRow change : walkCompared.getWalkRows()) {
            Link link = localLink(data.getCampus(), change.getFirst().getTargetId());
            int before = walkSnapshot.getOccupancy().getLinkCount(link);
            int after = nextWalkSnapshot.getOccupancy().getLinkCount(link);
            check.same("CSV 보행로 비교 첫 시점 이동", before, change.getFirst().getCount());
            check.same("CSV 보행로 비교 둘째 시점 이동", after, change.getSecond().getCount());
            check.same("CSV 보행로 비교 이동 증감", after - before, change.getCountDifference());
            WalkMetrics nextMetrics = nextWalkSnapshot.getWalkMetrics(link);
            check.truth("CSV 보행로 비교 둘째 시점 근거", nextMetrics != null);
            check.same("CSV 보행로 비교 둘째 시점 대기", nextMetrics.queuedFrom + nextMetrics.queuedTo,
                    change.getSecond().getQueuedTotal());
        }
        check.truth("CSV 보행로 비교 답변 출처", new QueryAnswerFormatter()
                .formatComparison(walkCompared).contains("로컬 프로젝트 CSV 기반 시뮬레이션"));
    }

    /** 로컬 검증용 엔진 간선 ID를 같은 캠퍼스의 간선 객체로 되돌린다. */
    private static Link localLink(Campus campus, String id) {
        String prefix = "ENGINE-LINK-";
        if (id == null || !id.startsWith(prefix)) {
            throw new IllegalArgumentException("로컬 엔진 간선 ID가 아닙니다: " + id);
        }
        return campus.getLinks().get(Integer.parseInt(id.substring(prefix.length())));
    }

    private static void invalid(Assertions check, QueryValidator validator, QueryCondition condition,
                                String expected) {
        try {
            validator.validate(condition, new QueryScreenContext("월", 600));
            check.fail("잘못된 " + expected + " 조건을 허용함");
        } catch (IllegalArgumentException error) {
            check.truth("잘못된 " + expected + " 안내", error.getMessage().contains(expected));
        }
    }

    private static void jsonInvalid(Assertions check, QueryJsonParser parser, String json) {
        try { parser.parse(json); check.fail("잘못된 JSON 조회 조건을 허용함"); }
        catch (IllegalArgumentException expected) { check.counted(); }
    }
}
