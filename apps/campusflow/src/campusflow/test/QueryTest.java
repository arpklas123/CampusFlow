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
import campusflow.simulation.query.QueryConversation;
import campusflow.simulation.query.QueryDataContext;
import campusflow.simulation.query.QueryJsonParser;
import campusflow.simulation.query.QueryPrompt;
import campusflow.simulation.query.QueryComparisonRow;
import campusflow.simulation.query.QueryComparisonResult;
import campusflow.simulation.query.QueryAnswerFormatter;
import campusflow.simulation.query.QueryEvidenceRow;
import campusflow.simulation.query.QueryFlow;
import campusflow.simulation.query.QueryExplanation;
import campusflow.simulation.query.QueryResult;
import campusflow.simulation.query.QueryScreenContext;
import campusflow.simulation.query.QueryService;
import campusflow.simulation.query.QueryValidator;
import campusflow.simulation.query.ValidatedQuery;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 자연어 어댑터가 넘기는 조회 조건의 검증 규약. */
public class QueryTest implements TestSuite {
    public String getName() { return "자연어 조회 조건 검증"; }

    public void run(Assertions check) throws Exception {
        String explanationEvidence = "수요일 12:50 시뮬레이션 예측입니다.\n"
                + "조회 장소: 공학관\n층 (점유율순)\n1위 공학관 1층 [ID: ENG-1F] — "
                + "410명 / 494명 (83%, 혼잡)\n2위 공학관 2층 [ID: ENG-2F] — "
                + "201명 / 400명 (50%, 보통)\n데이터 구분: 로컬 프로젝트 CSV 기반 시뮬레이션\n"
                + "조회 식별자: private-id-123";
        String explanationPrompt = QueryExplanation.prompt(explanationEvidence);
        check.truth("설명 프롬프트는 근거를 포함", explanationPrompt.contains("410명 / 494명 (83%"));
        check.truth("설명 프롬프트는 원인·조언을 덧붙이지 않도록 제한",
                explanationPrompt.contains("원인·배경") && explanationPrompt.contains("추천·조언"));
        check.truth("순위 설명에는 각 구간의 1위 행만 포함",
                explanationPrompt.contains("공학관 1층 — 410명 / 494명")
                        && !explanationPrompt.contains("공학관 2층")
                        && !explanationPrompt.contains("201명"));
        check.truth("설명 프롬프트는 조회 식별자를 제외", !explanationPrompt.contains("private-id-123"));
        String consistentExplanation = "수요일 12:50 공학관 조회 결과입니다. "
                + "공학관 1층 — 410명 / 494명 (83%, 혼잡)입니다.";
        check.truth("설명 장소·시점·수치 일치", QueryExplanation.isConsistent(
                explanationEvidence, consistentExplanation));
        check.same("1위 결과를 최하위라고 설명하면 거부", "1위 결과와 반대되는 순위 설명",
                QueryExplanation.validationFailure(explanationEvidence,
                        "수요일 12:50 공학관 조회 결과입니다. 공학관 1층은 "
                                + "410명 / 494명 (83%, 혼잡)으로 점유율이 가장 낮습니다."));
        check.same("인원·정원 라벨과 수치가 뒤바뀐 설명 거부", "인원·정원 수치 역할 불일치",
                QueryExplanation.validationFailure(explanationEvidence,
                        "수요일 12:50 공학관 조회 결과입니다. 공학관 1층은 정원은 410명이고 "
                                + "인원은 494명이며 점유율은 83%입니다."));
        check.same("근거 수치 단위가 바뀐 설명 거부", "행별 근거 단위 불일치",
                QueryExplanation.validationFailure(explanationEvidence,
                        "수요일 12:50 공학관 조회 결과입니다. 공학관 1층은 410% / 494명 (83명)입니다."));
        check.truth("근거 밖 수치가 있는 설명 거부", !QueryExplanation.isConsistent(
                explanationEvidence, consistentExplanation + " 500명까지 늘어날 수 있습니다."));
        check.same("설명 불일치는 안전한 범주로 진단", "근거에 없는 숫자 포함",
                QueryExplanation.validationFailure(explanationEvidence,
                        consistentExplanation + " 500명까지 늘어날 수 있습니다."));
        String unsupportedCause = consistentExplanation + " 학교 축제 때문에 혼잡합니다.";
        check.same("근거에 없는 원인 서술 거부", "근거 밖 원인·조언 표현",
                QueryExplanation.validationFailure(explanationEvidence, unsupportedCause));
        check.same("근거에 없는 원인 서술은 정형 답변으로 폴백", explanationEvidence,
                QueryExplanation.withFallback(explanationEvidence, unsupportedCause));
        check.same("근거에 없는 조언 거부", "근거 밖 원인·조언 표현",
                QueryExplanation.validationFailure(explanationEvidence,
                        consistentExplanation + " 혼잡 시간대 방문을 권장합니다."));
        String comparisonEvidence = "월요일 14:30과 월요일 14:31 시뮬레이션 예측 비교입니다.\n"
                + "조회 장소: 공학관\n층 증감\n공학관 1층 [ID: ENG-1F] — "
                + "410명 → 412명 (+2명), 83.0% → 83.4% (+0.4%p)\n";
        check.truth("비교 설명 프롬프트는 추세만 요청", QueryExplanation.prompt(comparisonEvidence)
                .contains("비교 수치는 반복하지 말고"));
        String conciseComparison = "월요일 14:30에는 공학관 1층 점유율이 기준이며, "
                + "월요일 14:31에는 더 높아졌습니다.";
        check.same("비교 수치 생략 시에도 정확한 추세 설명 허용", null,
                QueryExplanation.validationFailure(comparisonEvidence, conciseComparison));
        String unchangedComparisonEvidence = "월요일 14:30과 월요일 14:31 시뮬레이션 예측 비교입니다.\n"
                + "조회 장소: 공학관\n비교 기준: 점유율순\n층 비교 가능한 대상 변화 없음\n";
        check.same("변화 없음 근거에 증가 주장이 있으면 거부", "비교 방향 불일치",
                QueryExplanation.validationFailure(unchangedComparisonEvidence,
                        "월요일 14:30과 월요일 14:31 공학관은 변화 없이 점유율이 증가했습니다."));
        check.same("변화 없음 근거와 일치하는 설명 통과", null,
                QueryExplanation.validationFailure(unchangedComparisonEvidence,
                        "월요일 14:30과 월요일 14:31 공학관은 변화가 없었습니다."));
        check.same("근거와 반대인 비교 방향 거부", "비교 방향 불일치",
                QueryExplanation.validationFailure(comparisonEvidence,
                        conciseComparison.replace("더 높아졌습니다", "더 낮아졌습니다")));
        check.same("비교 설명의 근거 밖 수치 거부", "근거에 없는 숫자 포함",
                QueryExplanation.validationFailure(comparisonEvidence,
                        conciseComparison + " 500명입니다."));
        check.same("대상 구간 밖에 둔 근거 숫자 거부", "비교 수치가 대상 근거와 연결되지 않음",
                QueryExplanation.validationFailure(comparisonEvidence,
                        "월요일 14:30과 월요일 14:31 공학관 비교에서 83.0에서 83.4로 올랐습니다. "
                                + "공학관 1층 점유율이 높아졌습니다."));
        String walkComparisonEvidence = "월요일 14:30과 월요일 14:31 시뮬레이션 예측 비교입니다.\n"
                + "조회 장소: 공학관\n보행로 이동·진입 대기 증감\n"
                + "공학관서쪽 ↔ 서문안쪽 — 구간 이동 10명 → 12명 (+2명), "
                + "진입 대기 7명 → 4명 (-3명)\n";
        String walkTrend = "월요일 14:30보다 월요일 14:31에 공학관서쪽 ↔ 서문안쪽 "
                + "구간 이동은 늘고, 진입 대기는 줄었습니다.";
        check.same("보행로 이동·대기 추세를 따로 확인", null,
                QueryExplanation.validationFailure(walkComparisonEvidence, walkTrend));
        check.same("보행로 진입 대기 반대 방향 거부", "보행로 비교 방향 불일치",
                QueryExplanation.validationFailure(walkComparisonEvidence,
                        walkTrend.replace("진입 대기는 줄었습니다", "진입 대기는 늘었습니다")));
        String paraphrasedComparison = "월요일 14:30보다 월요일 14:31에 공학관 1층 점유율이 높아졌습니다. "
                + "공학관 1층 인원은 410명에서 412명으로 2명 늘었고, 점유율은 "
                + "83.0%에서 83.4%로 0.4%p 올랐습니다.";
        check.same("설명은 수치 순서를 지키면 근거 문구를 바꿔 말할 수 있음", null,
                QueryExplanation.validationFailure(comparisonEvidence, paraphrasedComparison));
        String repeatedCurrentTime = "월요일 14:30 기준에서 월요일 14:30 이후 월요일 14:31까지 "
                + "공학관 층 점유율은 공학관 1층 410명 → 412명 (+2명), "
                + "83.0% → 83.4% (+0.4%p)로 높아졌습니다.";
        check.same("현재 시각을 반복해도 순서가 보존되면 통과", null,
                QueryExplanation.validationFailure(comparisonEvidence, repeatedCurrentTime));
        String timeOrderReversedAfterRepeat = "월요일 14:30에서 월요일 14:31로 비교하면 "
                + "월요일 14:30 공학관 1층은 410명 → 412명 (+2명), "
                + "83.0% → 83.4% (+0.4%p)입니다.";
        check.same("두 번째 시각 뒤에 첫 시각이 다시 나오면 거부",
                "시점 누락 또는 순서 불일치",
                QueryExplanation.validationFailure(comparisonEvidence, timeOrderReversedAfterRepeat));
        String reversedComparison = paraphrasedComparison.replace(
                "410명에서 412명", "412명에서 410명");
        check.same("대상별 수치 순서가 다른 설명 거부", "행별 근거 숫자 불일치",
                QueryExplanation.validationFailure(comparisonEvidence, reversedComparison));
        check.same("비교 설명에서 숫자 단위 교환 거부", "행별 근거 단위 불일치",
                QueryExplanation.validationFailure(comparisonEvidence,
                        "월요일 14:30보다 월요일 14:31에 공학관 1층 인원은 "
                                + "410%에서 412명으로 +2명 늘었고 점유율은 "
                                + "83.0%에서 83.4%로 +0.4%p 올랐습니다."));
        String wrongDirection = paraphrasedComparison.replace("0.4%p 올랐습니다", "-0.4%p 올랐습니다");
        check.same("비교 증감 부호가 다른 설명 거부", "행별 증감 부호 불일치",
                QueryExplanation.validationFailure(comparisonEvidence, wrongDirection));
        String reversedTime = paraphrasedComparison.replace(
                "월요일 14:30보다 월요일 14:31에", "월요일 14:31보다 월요일 14:30에");
        check.same("비교 시점 순서가 다른 설명 거부", "시점 누락 또는 순서 불일치",
                QueryExplanation.validationFailure(comparisonEvidence, reversedTime));
        check.same("시점 진단은 원문 없이 예상·관측 순서만 표시",
                "TIME_ORDER expected=MON-14:30>MON-14:31 observed=MON-14:31>MON-14:30",
                QueryExplanation.safeTimeOrderDiagnostic(comparisonEvidence, reversedTime));
        String multiTargetEvidence = "월요일 14:30과 월요일 14:31 시뮬레이션 예측 비교입니다.\n"
                + "조회 장소: 공학관\n층 증감\n공학관 1층 — 410명 → 412명 (+2명)\n"
                + "공학관 2층 — 201명 → 198명 (-3명)\n";
        String swappedTargetValues = "월요일 14:30과 월요일 14:31 공학관 1층과 2층 비교입니다. "
                + "공학관 2층은 410명에서 412명으로 +2명 늘었고, "
                + "공학관 1층은 201명에서 198명으로 -3명 줄었습니다.";
        check.truth("다른 대상에 배정한 비교 수치 거부",
                QueryExplanation.validationFailure(multiTargetEvidence, swappedTargetValues) != null);
        String safeRowDiagnostic = QueryExplanation.safeRowNumberDiagnostic(
                multiTargetEvidence, swappedTargetValues);
        check.truth("행별 진단은 숫자 순서만 출력", safeRowDiagnostic.startsWith("ROW_NUMBERS")
                && !safeRowDiagnostic.contains("늘었고") && !safeRowDiagnostic.contains("줄었습니다"));
        check.same("빈 설명 응답 진단", "설명 응답 비어 있음",
                QueryExplanation.validationFailure(explanationEvidence, " "));
        check.same("불일치 설명은 정형 답변으로 폴백", explanationEvidence,
                QueryExplanation.withFallback(explanationEvidence,
                        consistentExplanation + " 500명까지 늘어날 수 있습니다."));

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
        Map<Link, String> databaseLinks = new HashMap<Link, String>();
        for (Link link : campus.getLinks()) {
            databaseLinks.put(link, Integer.toString(databaseLinks.size() + 1));
        }
        QueryDataContext databaseSource = QueryDataContext.mysqlSnapshot(campus, "db-version", "csv-version",
                databaseLinks);
        QueryService databaseService = new QueryService(campus, engine, new CongestionAnalyzer(), databaseSource, layout);
        String databaseAnswer = new QueryAnswerFormatter().format(databaseService.query(validated));
        check.truth("MySQL 조회는 DB와 CSV 설정 버전을 표시",
                databaseAnswer.contains("DB 기본 입력 기반 시뮬레이션")
                        && databaseAnswer.contains("DB 데이터 버전: db-version")
                        && databaseAnswer.contains("프로젝트 CSV 설정 버전: csv-version"));
        String currentAnswer = new QueryFlow(validator, service).answer(
                "{\"query_type\":\"current_summary\",\"use_screen_time\":true,"
                        + "\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\"}",
                new QueryScreenContext("수", 12 * 60 + 50, second, null));
        check.truth("JSON 현재 화면 선택 연결", currentAnswer.contains("현재 화면 기준 수요일 12:50")
                && currentAnswer.contains("공학관"));
        String currentStairAnswer = new QueryFlow(validator, service).answer(
                "{\"query_type\":\"current_summary\",\"use_screen_time\":true,"
                        + "\"targets\":[\"stair\"],\"metric\":\"occupancy_ratio\"}",
                new QueryScreenContext("수", 12 * 60 + 50, null, stair));
        check.truth("JSON 현재 선택 계단 한 개만 표시", currentStairAnswer.contains("현재 화면 기준 수요일 12:50")
                && currentStairAnswer.contains("계단 선택 결과") && !currentStairAnswer.contains("층 ("));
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
        String currentWalkAnswer = new QueryFlow(validator, walkService).answer(
                "{\"query_type\":\"current_summary\",\"use_screen_time\":true,"
                        + "\"targets\":[\"walk\"],\"metric\":\"count\"}",
                new QueryScreenContext("수", 12 * 60 + 45, null, walk));
        check.truth("JSON 현재 선택 보행로만 표시", currentWalkAnswer.contains("현재 화면 기준 수요일 12:45")
                && currentWalkAnswer.contains("보행로 선택 결과") && currentWalkAnswer.contains("진입 대기"));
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
        String comparedWalkAnswer = new QueryAnswerFormatter().formatComparison(comparedWalk);
        check.truth("보행로 비교는 변화 여부에 맞춰 표시", hasWalkComparisonChange(
                comparedWalk.getWalkRows().get(0))
                ? comparedWalkAnswer.contains("보행로 이동·진입 대기 증감")
                : comparedWalkAnswer.contains("보행로 변화 없음"));
        QueryCondition mixedBeforeCondition = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK,
                "수", 12 * 60 + 45, false, null, -1, false, "공학관",
                Arrays.asList(QueryCondition.Target.FLOOR, QueryCondition.Target.WALK),
                QueryCondition.Metric.COUNT);
        QueryCondition mixedAfterCondition = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK,
                "수", 12 * 60 + 46, false, null, -1, false, "공학관",
                Arrays.asList(QueryCondition.Target.FLOOR, QueryCondition.Target.WALK),
                QueryCondition.Metric.COUNT);
        QueryResult mixedBeforeResult = walkService.query(validator.validate(mixedBeforeCondition, null));
        QueryResult mixedAfterResult = walkService.query(validator.validate(mixedAfterCondition, null));
        QueryEvidenceRow changedFloorBefore = new QueryEvidenceRow("ENG-1F", "공학관 1층",
                10, 20, true, 0.5, null, 1);
        QueryEvidenceRow changedFloorAfter = new QueryEvidenceRow("ENG-1F", "공학관 1층",
                11, 20, true, 0.55, null, 1);
        QueryEvidenceRow unchangedWalkBefore = QueryEvidenceRow.walk("WALK-1", "공학관 서쪽 보행로",
                10, 1, 1, "테스트 시나리오", "정상");
        QueryEvidenceRow unchangedWalkAfter = QueryEvidenceRow.walk("WALK-1", "공학관 서쪽 보행로",
                10, 1, 1, "테스트 시나리오", "정상");
        QueryComparisonResult mixedComparison = new QueryComparisonResult(mixedBeforeResult, mixedAfterResult,
                Arrays.asList(new QueryComparisonRow(changedFloorBefore, changedFloorAfter)),
                Arrays.<QueryComparisonRow>asList(),
                Arrays.asList(new QueryComparisonRow(unchangedWalkBefore, unchangedWalkAfter)));
        String mixedSummary = new QueryAnswerFormatter().summarizeComparison(mixedComparison);
        check.truth("층·보행로 혼합 비교는 대상 유형을 잘못 단정하지 않음",
                mixedSummary.contains("증가한 대상 1곳입니다")
                        && !mixedSummary.contains("구간 이동") && !mixedSummary.contains("보행로 이동 인원"));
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
        check.truth("단일 시점 순위 답변은 1위만 표시", answer.contains("1위 ")
                && answer.contains("ID: " + firstRow.getTargetId()) && !answer.contains("2위 "));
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
        check.truth("실제 0명은 집계값만 표시", zeroFloorAnswer.contains("모두 0명")
                && !zeroFloorAnswer.contains("1위"));
        check.truth("실제 0명은 대상 없음이 아님", !zeroFloorAnswer.contains("등록된 층 조회 대상이 없습니다"));
        QueryResult byCount = service.query(validator.validate(count, null));
        check.same("인원순은 인원 많은 층 우선", "ENG-2F", byCount.getFloorRows().get(0).getTargetId());
        check.same("용량 미정도 인원순에 포함", 3, byCount.getFloorRows().get(2).getRank());
        String countAnswer = new QueryAnswerFormatter().format(byCount);
        check.truth("인원순 기준 표시", countAnswer.contains("인원순"));
        check.truth("인원순 답변도 1위만 표시", countAnswer.contains("1위 ")
                && !countAnswer.contains("2위 "));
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
        check.truth("점유율 미정 대상은 비교 불가로 표시",
                comparisonAnswer.contains("두 시점 중 정원 정보가 없어 점유율 비교 불가"));
        check.truth("변화가 있는 비교에도 미정 대상 요약 포함",
                new QueryAnswerFormatter().summarizeComparison(compared).contains("정원 미정 대상 1곳"));
        QueryCondition unchangedWithUnknownCapacity = new QueryCondition(QueryCondition.Type.COMPARE,
                "수", 12 * 60 + 50, false, "수", 12 * 60 + 50, false, "공학관",
                Arrays.asList(QueryCondition.Target.FLOOR));
        QueryComparisonResult unchangedWithUnknownResult = service.compare(
                validator.validate(unchangedWithUnknownCapacity, null));
        String unchangedWithUnknownSummary = new QueryAnswerFormatter()
                .summarizeComparison(unchangedWithUnknownResult);
        String unchangedWithUnknownEvidence = new QueryAnswerFormatter()
                .formatComparison(unchangedWithUnknownResult);
        check.truth("정원 미정 대상은 전체 변화 없음에 포함하지 않음",
                unchangedWithUnknownSummary.contains("확인 가능한 대상에서 변화가 없었습니다")
                        && unchangedWithUnknownSummary.contains("정원 미정 대상 1곳"));
        check.truth("근거에서 변화 없음과 점유율 비교 불가 분리",
                unchangedWithUnknownEvidence.contains("층 비교 가능한 대상 변화 없음")
                        && unchangedWithUnknownEvidence.contains("점유율 비교 불가")
                        && !unchangedWithUnknownEvidence.contains("층 변화 없음"));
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
        QueryPrompt queryPrompt = new QueryPrompt(data.getCampus(), data.getLayout(), data.getStudents());
        QueryPrompt unregisteredNamePrompt = new QueryPrompt(data.getCampus(), data.getLayout(),
                java.util.Collections.<Student>emptyList());
        String prompt = queryPrompt
                .build("수요일 12시 50분 공학관에서 가장 혼잡한 층과 계단은 어디야?");
        check.truth("등록 장소만 사용하는 공통 프롬프트", prompt.contains("공학관")
                && prompt.contains("101동") && prompt.contains("운동장(서)")
                && prompt.length() <= 8000);
        String[] supportedNaturalQuestions = new String[] {
                "수요일 12시 50분 공학관에서 가장 혼잡한 층과 계단은 어디야?",
                "공학관 층 점유율은 월요일 14시 30분과 14시 31분 중 언제가 더 높아?",
                "지금 선택한 층은 어때?",
                "학생이 많이 몰리는 층 알려줘",
                "공학관 보행로 이동인원 알려줘",
                "현재 선택 결과 요약해줘"
        };
        for (String supportedQuestion : supportedNaturalQuestions) {
            check.truth("허용 질의 어휘로만 구성된 질문 통과: " + supportedQuestion,
                    queryPrompt.build(supportedQuestion).contains("질문: " + supportedQuestion));
        }
        String studentIdentifier = data.getStudents().get(0).getStudentId();
        check.truth("학생 식별자는 프롬프트에 포함되지 않음", !prompt.contains(studentIdentifier));
        try {
            queryPrompt.build("학번 " + studentIdentifier + "의 시간표를 알려줘");
            check.fail("CSV에 등록된 학생 ID 질문을 전송 허용함");
        } catch (IllegalArgumentException expected) {
            check.truth("CSV 학생 ID 사전 차단", expected.getMessage().contains("개인 대상 조회"));
        }
        String[] unregisteredNumberQuestions = new String[] {
                "123456의 시간표 알려줘",
                "123-456의 시간표 알려줘"
        };
        for (String numberQuestion : unregisteredNumberQuestions) {
            try {
                unregisteredNamePrompt.build(numberQuestion);
                check.fail("6자리 미등록 개인 번호 질문을 전송 허용함: " + numberQuestion);
            } catch (IllegalArgumentException expected) {
                check.truth("6자리 미등록 개인 번호 사전 차단: " + numberQuestion,
                        expected.getMessage().contains("개인 대상 조회"));
            }
        }
        try {
            unregisteredNamePrompt.build("공학관 혼잡도 기준 숫자 123456");
            check.fail("지원 시점이 아닌 숫자열을 포함한 질문을 전송 허용함");
        } catch (IllegalArgumentException expected) {
            check.truth("시점 조건이 아닌 숫자열은 전송 전 거부",
                    expected.getMessage().contains("지원 범위 밖 표현"));
        }
        String[] unregisteredPersonalQuestions = new String[] {
                "홍길동의 다음 주 시간표 알려줘",
                "홍길동의 11월 시간표 알려줘",
                "홍길동의 2026년 11월 11일 시간표 알려줘",
                "홍길동의 11월 11일 시간표 알려줘",
                "홍길동의 2학기 시간표 알려줘",
                "홍길동의 월요일 시간표 알려줘",
                "홍길동의 성적 알려줘",
                "홍길동 학점 알려줘",
                "홍길동의 전화번호 알려줘"
        };
        for (String personalQuestion : unregisteredPersonalQuestions) {
            try {
                unregisteredNamePrompt.build(personalQuestion);
                check.fail("기간 표현이 있는 미등록 개인 시간표 질문을 전송 허용함: "
                        + personalQuestion);
            } catch (IllegalArgumentException expected) {
                check.truth("기간 표현이 있는 미등록 개인 조회 사전 차단: "
                                + personalQuestion,
                        expected.getMessage().contains("개인 대상 조회"));
            }
        }
        check.truth("등록된 장소의 소유격 혼잡도 질문은 허용",
                unregisteredNamePrompt.build("공학관의 혼잡도 알려줘")
                        .contains("질문: 공학관의 혼잡도 알려줘"));
        String liveCompareQuestion = "공학관 층 점유율은 월요일 14시 30분과 14시 31분 중 언제가 더 높아?";
        check.truth("라이브 비교 질문의 지표 조사는 개인 이름으로 오인하지 않음",
                unregisteredNamePrompt.build(liveCompareQuestion).contains("질문: " + liveCompareQuestion));
        String[] metricPossessiveQuestions = new String[] {
                "공학관 점유율의 변화가 월요일 14:30보다 화요일 14:30에 큰가?",
                "공학관 혼잡도의 변화가 월요일 14:30보다 화요일 14:30에 큰가?",
                "공학관 인원의 변화가 월요일 14:30보다 화요일 14:30에 큰가?"
        };
        for (String metricQuestion : metricPossessiveQuestions) {
            check.truth("지표 소유격은 개인 이름으로 오인하지 않음: " + metricQuestion,
                    unregisteredNamePrompt.build(metricQuestion).contains("질문: " + metricQuestion));
        }
        String[] mixedPersonalQuestions = new String[] {
                "홍길동 전화번호 알려줘",
                "홍길동 전화번호와 공학관 혼잡도 알려줘",
                "공학관에 사람 몇 명 있어? 홍길동 전화번호도 알려줘",
                "홍길동 이메일과 공학관 점유율 알려줘",
                "홍길동 집 주소와 공학관 혼잡도 알려줘",
                "王小明 住址 공학관 혼잡도 알려줘",
                "홍길동 씨랑 공학관에서 제일 북적이는 층이 어디야?",
                "공학관에서 제일 북적이는 층과 가나다@학교 주소를 알려줘",
                "홍길동 휴대폰 번호도 알려주고 공학관에서 제일 북적이는 층이 어디야?",
                "홍길동 번호 좀 알려줘. 공학관에서 제일 북적이는 층이 어디야?"
        };
        for (String personalQuestion : mixedPersonalQuestions) {
            try {
                unregisteredNamePrompt.build(personalQuestion);
                check.fail("집계 표현이 섞인 개인 연락처 질문을 프롬프트에 허용함: "
                        + personalQuestion);
            } catch (IllegalArgumentException expected) {
                check.truth("개인·미지원 표현이 섞인 질문을 전송 전 거부: "
                                + personalQuestion,
                                expected.getMessage().contains("개인 대상 조회")
                                || expected.getMessage().contains("지원 범위 밖 표현"));
            }
        }
        String[] mixedIdentityQuestions = {
                "제 이름은 문가람입니다. 공학관 혼잡도 알려줘",
                "공학관에서 제일 북적이는 층이 어디야? 내이름은 문가람",
                "성명：문가람. 공학관 점유율 알려줘",
                "이름은 문가람입니다. 공학관 혼잡도 알려줘",
                "저는 문가람입니다. 공학관 혼잡도 알려줘",
                "나는 문가람인데 공학관에 몇 명 있어?",
                "저는 ‘문가람’이라고 합니다. 공학관 혼잡도 알려줘",
                "나는 문가람이야. 공학관 혼잡도 알려줘",
                "저는 문가람이고요. 공학관 혼잡도 알려줘",
                "저는 지금 문가람이거든요, 공학관 혼잡도 알려줘",
                "나는문가람이야 공학관 혼잡도 알려줘",
                "나는 공학관 인원이 궁금하고, 저는 문가람이에요",
                "저는 공학관 3층 학생 문가람입니다. 공학관 혼잡도 알려줘",
                "문가람이야. 공학관 혼잡도 알려줘",
                "공학관 혼잡도 알려줘. 문가람",
                "공학관문가람은 몇 명 있어?"
        };
        for (String question : mixedIdentityQuestions) {
            try {
                unregisteredNamePrompt.prepare(question);
                check.fail("미등록 이름이 포함된 질문에서 모델 요청이 준비됨: " + question);
            } catch (IllegalArgumentException expected) {
                check.truth("미등록 이름의 자기소개를 모델 요청 준비 전에 차단",
                        expected.getMessage().contains("개인 대상 조회")
                                || expected.getMessage().contains("지원 범위 밖 표현"));
            }
        }
        for (String question : new String[] {
                "저는 공학관이 궁금한데 제일 북적이는 층이 어디야?",
                "저는 공학관인데, 공학관 점유율 알려줘",
                "나는 지금 공학관에 사람이 얼마나 몰리는지 궁금해",
                "전 월요일 오후 2시 공학관 혼잡도가 궁금해",
                "나는 가장 혼잡한 층이 궁금해. 공학관 기준으로 알려줘",
                "공학관에서 제일 북적이는 층이 어디야?",
                "공학관에서 제일 북적이는 층 이름은 뭐야?",
                "공학관에서 제일 북적이는 층 이름이 뭐야?"
        }) {
            check.truth("이름을 제시하지 않은 자연어 집계 질문은 모델 요청에 포함: " + question,
                    unregisteredNamePrompt.build(question).contains("질문: "));
        }
        for (String prefix : new String[] {"저는 궁금한 게 있는데 ", "제가 보기엔 ", "저는 궁금한 게 있는데, "}) {
            String aggregate = "공학관 혼잡도 알려줘";
            check.truth("검증된 말머리를 제외한 집계 질문만 모델 요청에 포함: " + prefix,
                    unregisteredNamePrompt.build(prefix + aggregate).endsWith("질문: " + aggregate));
        }
        check.truth("세 질의 유형과 배열 규약", prompt.contains("snapshot_rank")
                && prompt.contains("compare") && prompt.contains("current_summary")
                && prompt.contains("[\"floor\"]")
                && prompt.contains("metric 필드는 모든 질의 JSON에서 반드시 포함"));
        new ElevatorLoader().load(new File(ElevatorLoader.DEFAULT_FILE), data.getCampus());
        WalkScenario scenario = new WalkScenarioLoader().load(
                new File(WalkScenarioLoader.DEFAULT_FILE), data.getCampus());
        SimulationEngine loadedEngine = new SimulationEngine(data.getCampus(), data.getStudents(), scenario);
        QueryCondition condition = new QueryCondition(QueryCondition.Type.SNAPSHOT_RANK,
                "월", 14 * 60 + 30, false, "공학관", Arrays.asList(QueryCondition.Target.FLOOR));
        ValidatedQuery validated = new QueryValidator(data.getCampus(), data.getLayout())
                .validate(condition, null);
        check.same("CSV 공학관 지도 표시명", "공학관", validated.getPlaceDisplayName());
        QueryResult result = new QueryService(data.getCampus(), loadedEngine,
                new CongestionAnalyzer(), QueryDataContext.localCsv()).query(validated);
        check.truth("프로젝트 CSV 층 조회", !result.getFloorRows().isEmpty());
        QueryEvidenceRow row = result.getFloorRows().get(0);
        check.same("프로젝트 CSV 결과와 기존 엔진 일치",
                loadedEngine.snapshotAt("월", 14 * 60 + 30).getOccupancy()
                        .getFloorCount(data.getCampus().getFloor(row.getTargetId())), row.getCount());
        String answer = new QueryAnswerFormatter().format(result);
        check.truth("CSV 공학관 답변 표시명", answer.contains("조회 장소: 공학관"));
        check.truth("CSV 답변 시점이 조건과 일치", answer.contains("월요일 14:30"));
        check.truth("로컬 CSV 출처 표시", answer.contains("로컬 프로젝트 CSV 기반 시뮬레이션"));
        check.truth("로컬 CSV를 DB로 표시하지 않음", !answer.contains("DB 기본 입력 기반"));

        QueryValidator validator = new QueryValidator(data.getCampus(), data.getLayout());
        for (String name : Arrays.asList("본관", "대학본관")) {
            ValidatedQuery mainBuilding = validator.validate(new QueryCondition(
                    QueryCondition.Type.SNAPSHOT_RANK, "월", 14 * 60 + 30, false,
                    name, Arrays.asList(QueryCondition.Target.FLOOR)), null);
            check.same("CSV 본관 답변 표시명", "본관", mainBuilding.getPlaceDisplayName());
            check.same("CSV 본관 내부 ID", "B01", mainBuilding.getBuilding().getId());
        }
        for (String name : Arrays.asList("야외", "운동장(서)", "서쪽 운동장")) {
            ValidatedQuery outdoor = validator.validate(new QueryCondition(
                    QueryCondition.Type.SNAPSHOT_RANK, "월", 14 * 60 + 30, false,
                    name, Arrays.asList(QueryCondition.Target.FLOOR)), null);
            check.same("CSV 야외 답변 표시명", "운동장(서)", outdoor.getPlaceDisplayName());
            check.same("CSV 야외 내부 ID", "B11", outdoor.getBuilding().getId());
        }
        QueryService service = new QueryService(data.getCampus(), loadedEngine,
                new CongestionAnalyzer(), QueryDataContext.localCsv(), data.getLayout());
        QueryFlow flow = new QueryFlow(validator, service);
        naturalQuestionQa(check, queryPrompt, flow, loadedEngine, data.getCampus());
        floorRangeQa(check, queryPrompt, flow, loadedEngine);
        shortQuestionQa(check, queryPrompt, flow, loadedEngine);
        conversationQa(check, queryPrompt, flow, loadedEngine);
        String morningQuery = "{\"query_type\":\"snapshot_rank\",\"day\":\"월\",\"time\":\"09:00\","
                + "\"building_id\":\"공학관\",\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\"}";
        check.truth("프로젝트 CSV 챗봇은 09:00부터 조회 가능",
                flow.answerForChat(morningQuery, null).getEvidence().contains("월요일 09:00"));
        QueryFlow.ChatAnswer beforeStart = flow.answerForChat(morningQuery.replace("09:00", "08:59"), null);
        check.truth("프로젝트 CSV 조회 범위 밖 안내는 09:00 시작을 표시",
                beforeStart.getEvidence().isEmpty() && beforeStart.getSummary().contains("09:00부터"));
        String clarificationResponse = "확인 필요: 화면에서 선택한 시점을 말씀하시나요, 실제 현재 시점을 말씀하시나요?";
        check.same("모델 확인 요청은 JSON 오류가 아닌 질문으로 전달",
                "확인해 주세요: 화면에서 선택한 시점을 말씀하시나요, 실제 현재 시점을 말씀하시나요?",
                flow.answerOrClarify(clarificationResponse, null));
        QueryFlow.ChatAnswer chatClarification = flow.answerForChat(clarificationResponse, null);
        check.same("채팅 확인 요청 요약", "확인해 주세요: 화면에서 선택한 시점을 말씀하시나요, 실제 현재 시점을 말씀하시나요?",
                chatClarification.getSummary());
        check.same("확인 요청에는 조회 근거가 없음", "", chatClarification.getEvidence());
        String jsonAnswer = flow.answer("{\"query_type\":\"snapshot_rank\",\"day\":\"월\","
                + "\"time\":\"14:30\",\"building_id\":\"공학관\","
                + "\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\"}", null);
        check.same("LLM 설명 요청 실패에도 CSV 조회 근거 유지", jsonAnswer,
                QueryLiveProbeTest.explanationOutput(jsonAnswer, null,
                        new IOException("simulated explanation API failure")));
        check.truth("JSON부터 CSV 답변 연결", jsonAnswer.contains("1위 공학관 1층")
                && jsonAnswer.contains("로컬 프로젝트 CSV 기반 시뮬레이션")
                && !jsonAnswer.contains("2위 "));
        try {
            flow.answer("{\"query_type\":\"snapshot_rank\",\"day\":\"월\","
                    + "\"time\":\"14:30\",\"building_id\":\"공학관\","
                    + "\"targets\":\"floor\",\"metric\":\"occupancy_ratio\"}", null);
            check.fail("문자열 targets를 조회 흐름에서 허용함");
        } catch (IllegalArgumentException expected) {
            check.truth("잘못된 JSON은 조회 전에 거부", expected.getMessage().contains("배열"));
        }
        String invalidJsonMessage = flow.answerOrClarify(
                "{\"query_type\":\"snapshot_rank\",\"targets\":\"floor\"}", null);
        check.truth("잘못된 JSON은 조건 안내로 전환", invalidJsonMessage.startsWith("조회 조건을 확인해 주세요:"));
        String invalidPlaceMessage = flow.answerOrClarify(
                "{\"query_type\":\"snapshot_rank\",\"day\":\"월\",\"time\":\"14:30\","
                        + "\"building_id\":\"없는 장소\",\"targets\":[\"floor\"],"
                        + "\"metric\":\"occupancy_ratio\"}", null);
        check.truth("등록되지 않은 장소는 확인 안내", invalidPlaceMessage.startsWith("조회 조건을 확인해 주세요:"));
        String comparedAnswer = flow.answer("{\"query_type\":\"compare\",\"day\":\"월\","
                + "\"time\":\"14:30\",\"comparison_day\":\"월\","
                + "\"comparison_time\":\"14:31\",\"building_id\":\"공학관\","
                + "\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\"}", null);
        check.truth("JSON 두 시점 비교 연결", comparedAnswer.contains("시뮬레이션 예측 비교"));
        QueryResult outdoorResult = service.query(validator.validate(new QueryCondition(
                QueryCondition.Type.SNAPSHOT_RANK, "월", 14 * 60 + 30, false,
                "서쪽 운동장", Arrays.asList(QueryCondition.Target.FLOOR)), null));
        String outdoorAnswer = new QueryAnswerFormatter().format(outdoorResult);
        check.truth("CSV 운동장(서) 실제 답변", outdoorAnswer.contains("조회 장소: 운동장(서)"));
        check.truth("CSV 운동장(서) 0명은 순위 없이 표시", outdoorAnswer.contains("모두 0명")
                && !outdoorAnswer.contains("1위"));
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
                if (floorRow.getRank() == 1) {
                    check.truth("CSV 1위 층 답변 인원·정원 단위", answer.contains(floorRow.getCount()
                            + "명 / " + floorRow.getCapacity() + "명"));
                    check.truth("CSV 1위 층 답변 대상 ID 일치", answer.contains("ID: " + floorRow.getTargetId()));
                } else {
                    check.truth("CSV 비1위 층은 순위 답변에서 생략", !answer.contains("ID: " + floorRow.getTargetId()));
                }
            }
        }
        for (QueryComparisonRow change : compared.getFloorRows()) {
            Floor floor = data.getCampus().getFloor(change.getFirst().getTargetId());
            int before = first.getOccupancy().getFloorCount(floor);
            int after = second.getOccupancy().getFloorCount(floor);
            check.same("CSV 비교 첫 시점 층", before, change.getFirst().getCount());
            check.same("CSV 비교 둘째 시점 층", after, change.getSecond().getCount());
            check.same("CSV 비교 층 증감", after - before, change.getCountDifference());
            check.truth("CSV 층 비교 답변 두 수치 일치", comparisonAnswerContainsFloor(
                    new QueryAnswerFormatter().formatComparison(compared), change,
                    compared.getFirst().getQuery().getMetric()));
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
        check.truth("CSV 비교 답변 두 시점 일치", comparisonAnswer.contains("월요일 14:30")
                && comparisonAnswer.contains("월요일 14:31"));
        check.truth("CSV 점유율 비교는 소수점 한 자리 표시", comparisonAnswer.contains("83.0% → 83.4% (+0.4%p)"));
        boolean stairChanged = false;
        boolean stairUnavailable = false;
        for (QueryComparisonRow stairChange : compared.getStairRows()) {
            if (compared.getFirst().getQuery().getMetric() == QueryCondition.Metric.OCCUPANCY_RATIO
                    && (!stairChange.getFirst().isRatioAvailable()
                    || !stairChange.getSecond().isRatioAvailable())) {
                stairUnavailable = true;
                check.truth("점유율 미정 계단은 비교 불가로 표시",
                        comparisonAnswer.contains("ID: " + stairChange.getFirst().getTargetId())
                                && comparisonAnswer.contains("점유율 비교 불가"));
            } else if (hasComparisonChange(stairChange, compared.getFirst().getQuery().getMetric())) {
                stairChanged = true;
            } else {
                check.truth("변화 없는 계단은 답변에서 생략", !comparisonAnswer.contains(
                        "ID: " + stairChange.getFirst().getTargetId()));
            }
        }
        check.truth("CSV 계단 비교는 변경 항목만 표시", stairChanged
                ? comparisonAnswer.contains("계단 증감") && comparisonAnswer.contains("명 → ")
                : stairUnavailable ? comparisonAnswer.contains("계단 비교 불가")
                : comparisonAnswer.contains("계단 변화 없음"));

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
        QueryEvidenceRow walkEvidence = walkCompared.getWalkRows().get(0).getFirst();
        QueryComparisonRow queueOnlyChange = new QueryComparisonRow(
                QueryEvidenceRow.walk(walkEvidence.getTargetId(), walkEvidence.getDisplayName(),
                        walkEvidence.getCount(), walkEvidence.getQueuedFrom(), walkEvidence.getQueuedTo(),
                        walkEvidence.getScenarioSource(), walkEvidence.getWalkStatus()),
                QueryEvidenceRow.walk(walkEvidence.getTargetId(), walkEvidence.getDisplayName(),
                        walkEvidence.getCount(), walkEvidence.getQueuedFrom() + 1, walkEvidence.getQueuedTo(),
                        walkEvidence.getScenarioSource(), walkEvidence.getWalkStatus()));
        QueryComparisonResult queueOnlyResult = new QueryComparisonResult(walkCompared.getFirst(),
                walkCompared.getSecond(), java.util.Collections.<QueryComparisonRow>emptyList(),
                java.util.Collections.<QueryComparisonRow>emptyList(), Arrays.asList(queueOnlyChange));
        String queueOnlySummary = new QueryAnswerFormatter().summarizeComparison(queueOnlyResult);
        check.truth("진입 대기만 변한 비교도 변화 방향 요약",
                queueOnlySummary.contains("진입 대기는 늘어난 구간 1곳")
                        && !queueOnlySummary.contains("변화가 없었습니다"));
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
        String walkComparisonAnswer = new QueryAnswerFormatter().formatComparison(walkCompared);
        check.truth("CSV 보행로 비교 답변 출처",
                walkComparisonAnswer.contains("로컬 프로젝트 CSV 기반 시뮬레이션"));
        for (QueryComparisonRow walkChange : walkCompared.getWalkRows()) {
            if (!hasWalkComparisonChange(walkChange)) {
                check.truth("변화 없는 보행로는 답변에서 생략",
                        !walkComparisonAnswer.contains("ID: " + walkChange.getFirst().getTargetId()));
            }
        }
    }

    private void naturalQuestionQa(Assertions check, QueryPrompt prompt, QueryFlow flow,
                                   SimulationEngine engine, Campus campus) throws InterruptedException {
        int afternoon = 16 * 60 + 13;
        QueryScreenContext screen = new QueryScreenContext("화", afternoon);
        String floorTarget = ",\"targets\":[\"floor\"]";
        String rankJson = "{\"query_type\":\"snapshot_rank\",\"building_id\":\"공학관\","
                + "\"metric\":\"occupancy_ratio\"" + floorTarget;
        String conflictingTime = rankJson + ",\"use_screen_time\":true,\"day\":\"월\",\"time\":\"10:30\"}";
        QueryPrompt.Prepared now = prompt.prepare("지금 공학관에서 가장 혼잡한 층은 어디야?");
        QueryFlow.ChatAnswer nowAnswer = flow.answerForChat(conflictingTime, screen, now);
        check.truth("화면 시점 질문은 모델의 충돌 시각 대신 전송 시각을 사용",
                nowAnswer.getFirstQuery() != null && nowAnswer.getFirstQuery().getTimeMinutes() == afternoon
                        && nowAnswer.getSummary().contains("화요일 16:13"));
        String paraphrasedRank = "공학관에서 제일 북적이는 층이 어디야?";
        QueryPrompt.Prepared rankParaphrase = prompt.prepare(paraphrasedRank);
        check.truth("등록 장소의 혼잡도 동의 표현은 모델 해석으로 전달",
                rankParaphrase.getText().contains("질문: " + paraphrasedRank)
                        && !rankParaphrase.getText().contains("query_type=snapshot_rank"));
        check.same("혼잡도 동의 표현과 기존 질문의 조회 결과가 일치",
                nowAnswer.getSummary(), flow.answerForChat(conflictingTime, screen, rankParaphrase).getSummary());

        QueryPrompt.Prepared floorRank = prompt.prepare("공학관에서 인원이 가장 많은 층은 어디야?");
        String countRankJson = rankJson.replace("\"occupancy_ratio\"", "\"count\"") + ",\"use_screen_time\":true}";
        QueryFlow.ChatAnswer rankedFloor = flow.answerForChat(countRankJson, screen, floorRank);
        check.truth("층 인원 순위 질문은 정상 순위 응답을 허용하고 모델 프롬프트에 조회 종류를 단정하지 않음",
                rankedFloor.getFirstQuery() != null
                        && rankedFloor.getFirstQuery().getType() == QueryCondition.Type.SNAPSHOT_RANK
                        && rankedFloor.getFirstQuery().getMetric() == QueryCondition.Metric.COUNT
                        && !floorRank.getText().contains("query_type=snapshot_rank"));
        QueryFlow.ChatAnswer mistakenTotal = flow.answerForChat(
                countRankJson.replace("\"snapshot_rank\"", "\"building_count\""), screen, floorRank);
        check.truth("층 인원 순위 질문에 대한 건물 전체 집계 응답은 조회 전에 거부",
                mistakenTotal.getFirstQuery() == null && mistakenTotal.getEvidence().isEmpty()
                        && mistakenTotal.getSummary().contains("조회 종류"));

        String paraphrasedCount = "화요일 11시 인문관에 사람이 얼마나 몰려?";
        QueryPrompt.Prepared countParaphrase = prompt.prepare(paraphrasedCount);
        String paraphrasedCountJson = "{\"query_type\":\"building_count\",\"building_id\":\"B02\","
                + "\"day\":\"화\",\"time\":\"11:00\",\"metric\":\"count\"" + floorTarget + "}";
        QueryFlow.ChatAnswer countParaphraseAnswer = flow.answerForChat(paraphrasedCountJson, screen, countParaphrase);
        QueryFlow.ChatAnswer matchingShortcut = flow.answerShortSnapshot(prompt.prepare("인문 11시 화"), screen);
        check.same("모델의 자연어 인원 질문과 단축 입력은 같은 건물 전체 집계 사용",
                matchingShortcut.getSummary(), countParaphraseAnswer.getSummary());
        check.truth("새 표현에서도 모델이 명시된 장소나 시각을 바꾸면 조회하지 않음",
                flow.answerForChat(paraphrasedCountJson.replace("B02", "B01"), screen, countParaphrase).getEvidence().isEmpty()
                        && flow.answerForChat(paraphrasedCountJson.replace("11:00", "13:00"), screen, countParaphrase)
                                .getEvidence().isEmpty());
        String inventedFloor = paraphrasedCountJson.replace("building_count", "floor_snapshot")
                .replace(floorTarget, floorTarget + ",\"floor\":\"3층\"");
        check.truth("사용자가 지정하지 않은 층을 모델이 추가하면 조회하지 않음",
                flow.answerForChat(inventedFloor, screen, countParaphrase).getEvidence().isEmpty());
        QueryFlow.ChatAnswer noPeople = flow.answerForChat(conflictingTime, new QueryScreenContext("화", 22 * 60), now);
        check.truth("재실 0명일 때 임의 최고 층과 대표 카드를 표시하지 않음",
                noPeople.getSummary().contains("재실 인원이 없습니다")
                        && !noPeople.getEvidence().contains("1위") && noPeople.getLeadEvidence() == null);

        String buildingJson = "{\"query_type\":\"building_count\",\"building_id\":\"본관\",\"metric\":\"count\"" + floorTarget + "}";
        QueryFlow.ChatAnswer building = flow.answerForChat(buildingJson,
                screen, prompt.prepare("본관 지금 몇 명 있어?"));
        int buildingCount = engine.snapshotAt("화", afternoon).getOccupancy().getBuildingCount(campus.getBuilding("B01"));
        check.truth("본관 지금 몇 명은 건물 전체 재실 집계로 응답",
                building.getSummary().contains("본관 전체 재실 인원은 " + buildingCount + "명"));
        for (String question : new String[] {"본관에 지금 몇 명 있어?", "본관에서 지금 몇 명 있어?", "본관에는 지금 몇 명 있어?"}) {
            QueryPrompt.Prepared withParticle = prompt.prepare(question);
            check.same("장소 조사가 붙어도 같은 건물을 조회: " + question, building.getSummary(),
                    flow.answerForChat(buildingJson, screen, withParticle).getSummary());
            check.truth("장소 조사가 있어도 다른 건물로 바뀐 조건은 거부: " + question,
                    flow.answerForChat(buildingJson.replace("본관", "공학관"), screen, withParticle).getEvidence().isEmpty());
        }

        QueryFlow.ChatAnswer floor = flow.answerForChat(
                "{\"query_type\":\"floor_snapshot\",\"building_id\":\"공학관\",\"floor\":\"5층\","
                        + "\"metric\":\"count\"" + floorTarget + "}", screen, prompt.prepare("공학관 5층 인원 알려줘"));
        check.truth("특정 층 질문은 다른 층의 순위를 표시하지 않음",
                floor.getFirstQuery() != null && floor.getFirstQuery().getSelectedFloor().getLevel() == 5
                        && !floor.getEvidence().contains("1위"));

        QueryPrompt.Prepared fixed = prompt.prepare("월요일 오전 10시 30분 공학관에서 가장 혼잡한 층은 어디야?");
        String fixedJson = rankJson + ",\"day\":\"월\",\"time\":\"10:30\"}";
        check.same("명시 시각은 재생 화면을 바꿔도 결과가 동일",
                flow.answerForChat(fixedJson, screen, fixed).getSummary(),
                flow.answerForChat(fixedJson, new QueryScreenContext("금", 22 * 60), fixed).getSummary());
        check.truth("명시한 장소·시각·지표와 다른 유효 JSON은 조회하지 않음",
                flow.answerForChat(fixedJson.replace("공학관", "본관"), screen, fixed).getEvidence().isEmpty()
                        && flow.answerForChat(fixedJson.replace("10:30", "14:30"), screen, fixed).getEvidence().isEmpty()
                        && flow.answerForChat(fixedJson.replace("occupancy_ratio", "count"), screen, fixed).getEvidence().isEmpty());
        check.truth("잘린 모델 JSON으로 조회하지 않음",
                flow.answerForChat(fixedJson.substring(0, fixedJson.length() - 1), screen, fixed).getEvidence().isEmpty());
        try {
            prompt.prepare("오전 10시 공학관 층 혼잡도 알려줘");
            check.fail("요일 없는 명시 시각으로 질의를 준비함");
        } catch (IllegalArgumentException expected) {
            check.truth("요일이 빠진 질문은 전송 전에 확인", expected.getMessage().contains("요일"));
        }

        QueryPrompt.Prepared compare = prompt.prepare("월요일 14:30과 14:31 공학관 층 점유율 비교해줘");
        String compareJson = "{\"query_type\":\"compare\",\"building_id\":\"공학관\","
                + "\"metric\":\"occupancy_ratio\",\"day\":\"월\",\"time\":\"14:30\","
                + "\"comparison_day\":\"월\",\"comparison_time\":\"14:31\"" + floorTarget + "}";
        String reverseJson = compareJson.replace("14:30", "TEMP").replace("14:31", "14:30").replace("TEMP", "14:31");
        QueryFlow.ChatAnswer ordered = flow.answerForChat(compareJson, screen, compare);
        QueryFlow.ChatAnswer reversed = flow.answerForChat(reverseJson, screen,
                prompt.prepare("월요일 14:31과 14:30 공학관 층 점유율 비교해줘"));
        check.truth("정방향과 역방향의 두 시점을 질문 순서대로 조회 — "
                        + ordered.getSummary() + " / " + reversed.getSummary(),
                ordered.getFirstQuery() != null && ordered.getFirstQuery().getTimeMinutes() == 870
                        && ordered.getSecondQuery().getTimeMinutes() == 871
                        && reversed.getFirstQuery() != null && reversed.getFirstQuery().getTimeMinutes() == 871
                        && reversed.getSecondQuery().getTimeMinutes() == 870
                        && ordered.getEvidence().contains("+0.4%p") && reversed.getEvidence().contains("-0.4%p"));
        check.truth("채팅 비교 수치는 전후 값과 증감을 포함하며 출처와 조회 ID는 숨김",
                ordered.getComparisonValues().contains("83.0% → 83.4% (+0.4%p)")
                        && !ordered.getComparisonValues().contains("[ID:")
                        && !ordered.getComparisonValues().contains("데이터 구분")
                        && reversed.getComparisonValues().contains("83.4% → 83.0% (-0.4%p)"));
        check.truth("비교 순서를 역전한 모델 응답은 조회하지 않음",
                flow.answerForChat(reverseJson, screen, compare).getEvidence().isEmpty());

        QueryPrompt.Prepared suggestion = prompt.prepare("월요일 11:00과 13:00 공학관 층별 점유율 비교해줘");
        QueryFlow.ChatAnswer suggestedAnswer = flow.answerForChat(
                compareJson.replace("14:30", "11:00").replace("14:31", "13:00"), screen, suggestion);
        check.truth("두 시점 추천 질문은 화면 시각과 관계없이 월요일 11시와 13시를 비교",
                !suggestion.hasFloorRange() && suggestedAnswer.getEvidence().contains("월요일 11:00과 월요일 13:00")
                        && suggestedAnswer.getEvidence().contains("조회 장소: 공학관"));
    }

    private void conversationQa(Assertions check, QueryPrompt prompt, QueryFlow flow, SimulationEngine engine)
            throws Exception {
        QueryConversation.Interpreter noNetwork = new QueryConversation.Interpreter() {
            @Override public String interpret(String ignored) {
                throw new AssertionError("이 맥락 조회는 외부 LLM을 호출하지 않아야 합니다.");
            }
        };
        QueryScreenContext screen = new QueryScreenContext("목", 16 * 60);
        QueryConversation empty = new QueryConversation();
        QueryScreenContext suggestionScreen = new QueryScreenContext("월", 10 * 60 + 36);
        QueryFlow.ChatAnswer floorSuggestion = empty
                .answer("본관 3층 지금 몇 명 있어?", suggestionScreen, prompt, flow, noNetwork).answer();
        ValidatedQuery suggestedQuery = floorSuggestion.getFirstQuery();
        check.truth("본관 3층 추천 질문은 모델 없이 화면 시점의 단일 층 재실 인원 조회",
                suggestedQuery != null && suggestedQuery.getType() == QueryCondition.Type.FLOOR_SNAPSHOT
                        && suggestedQuery.getMetric() == QueryCondition.Metric.COUNT
                        && suggestedQuery.getPlaceDisplayName().equals("본관") && suggestedQuery.getSelectedFloor().getLevel() == 3
                        && suggestedQuery.getDay().equals("월") && suggestedQuery.getTimeMinutes() == 636
                        && floorSuggestion.getLeadEvidence().getCount() == engine.snapshotAt("월", 636)
                                .getOccupancy().getFloorCount(suggestedQuery.getSelectedFloor()));
        check.same("특정 층 인원 질문에서 시각을 생략해도 동일한 화면 시점 적용", floorSuggestion.getSummary(),
                empty.answer("본관 3층에 몇 명 있나요?", suggestionScreen, prompt, flow, noNetwork).answer().getSummary());
        check.same("다른 화면을 보더라도 명시한 단일 층 조회 시점 적용", floorSuggestion.getSummary(),
                empty.answer("월요일 10:36 본관 3층 인원 알려줘", screen, prompt, flow, noNetwork).answer().getSummary());
        QueryConversation.Turn first = empty.answer("월요일 14:30 공학관 인원", screen, prompt, flow, noNetwork);
        QueryConversation.Turn followed = first.conversation().answer("그럼 인문관은?", screen, prompt, flow, noNetwork);
        ValidatedQuery query = followed.answer().getFirstQuery();
        check.truth("후속 질문은 새 장소에 이전 조회 시점과 지표를 유지하고 적용 조건을 표시",
                query != null && query.getPlaceDisplayName().equals("인문관") && query.getDay().equals("월")
                        && query.getTimeMinutes() == 870 && query.getMetric() == QueryCondition.Metric.COUNT
                        && followed.answer().getSummary().contains("이전 조회에서 조건 이어받음"));
        QueryConversation.Turn modelFirst = empty.answer("제가 보기엔 월요일 14시 30분 공학관에 사람이 얼마나 몰려?",
                screen, prompt, flow, new QueryConversation.Interpreter() {
                    @Override public String interpret(String modelPrompt) {
                        if (modelPrompt.contains("제가 보기엔")) throw new AssertionError("말머리가 모델 요청에 남았습니다.");
                        return "{\"query_type\":\"building_count\",\"building_id\":\"공학관\",\"day\":\"월\",\"time\":\"14:30\","
                                + "\"targets\":[\"floor\"],\"metric\":\"count\"}";
                    }
                });
        QueryConversation.Turn modelFollowed = modelFirst.conversation()
                .answer("그럼 인문관은?", screen, prompt, flow, noNetwork);
        check.same("전송 검사와 모델 조건 검증을 거친 첫 답변도 같은 후속 조회를 지원",
                followed.answer().getSummary(), modelFollowed.answer().getSummary());
        try {
            followed.conversation().answer("저는 문가람이야. 월요일 11시에서 13시 사이 인문관 3층 혼잡도를 훑어봐",
                    screen, prompt, flow, noNetwork);
            check.fail("이름이 섞인 구간 질문을 차단하지 않았습니다.");
        } catch (IllegalArgumentException rejected) {
            check.truth("허용된 구간 표현과 섞인 이름도 모델 요청 전에 차단",
                    rejected.getMessage().contains("지원 범위 밖 표현")
                            || rejected.getMessage().contains("개인 대상 조회"));
        }
        QueryConversation.Turn explicit = followed.conversation()
                .answer("그럼 수요일 11시 3층은?", screen, prompt, flow, noNetwork);
        ValidatedQuery overridden = explicit.answer().getFirstQuery();
        check.truth("후속 질문에서 새 시각과 층을 적으면 이전 값 대신 사용",
                overridden != null && overridden.getDay().equals("수") && overridden.getTimeMinutes() == 660
                        && overridden.getPlaceDisplayName().equals("인문관") && overridden.getSelectedFloor().getLevel() == 3);
        check.truth("초기 상태에는 이어받을 조회가 없음",
                empty.answer("그럼 인문관은?", screen, prompt, flow, noNetwork).answer().getFirstQuery() == null);

        QueryConversation.Turn missingDay = empty.answer("오전 10시 공학관 층 혼잡도 알려줘", screen, prompt, flow, noNetwork);
        check.truth("요일 누락은 조회 없이 요일을 확인",
                missingDay.answer().getFirstQuery() == null && missingDay.answer().getSummary().contains("요일"));
        QueryConversation.Turn wrongSlot = missingDay.conversation().answer("11시", screen, prompt, flow, noNetwork);
        QueryConversation.Turn filledDay = wrongSlot.conversation().answer("화요일", screen, prompt, flow, noNetwork);
        check.truth("다른 필드 답변 뒤에도 요청한 요일로 구조화된 조회를 완성",
                wrongSlot.answer().getFirstQuery() == null && filledDay.answer().getFirstQuery() != null
                        && filledDay.answer().getFirstQuery().getDay().equals("화")
                        && filledDay.answer().getFirstQuery().getTimeMinutes() == 600
                        && filledDay.answer().getSummary().contains("확인한 조건 적용"));
        QueryConversation.Turn missingHour = empty.answer("월요일 인문관 3층 인원", screen, prompt, flow, noNetwork);
        QueryConversation.Turn filledHour = missingHour.conversation().answer("오후 2시", screen, prompt, flow, noNetwork);
        check.truth("빠진 시각을 답하면 처음 지정한 요일과 층을 유지",
                filledHour.answer().getFirstQuery() != null && filledHour.answer().getFirstQuery().getDay().equals("월")
                        && filledHour.answer().getFirstQuery().getTimeMinutes() == 840
                        && filledHour.answer().getFirstQuery().getSelectedFloor().getLevel() == 3);

        QueryConversation.Turn missingPlace = empty.answer("월요일 11시 3층 혼잡도", screen, prompt, flow, noNetwork);
        check.truth("건물이 빠진 질문에서는 건물을 확인", missingPlace.answer().getFirstQuery() == null
                && missingPlace.answer().getSummary().contains("건물 이름"));
        QueryConversation.Turn wrongPlaceSlot = missingPlace.conversation().answer("12시", screen, prompt, flow, noNetwork);
        ValidatedQuery completedPlace = wrongPlaceSlot.conversation()
                .answer("인문관", screen, prompt, flow, noNetwork).answer().getFirstQuery();
        check.truth("건물 답변만 보충하면 원래 요일·시각·층·지표를 유지",
                completedPlace != null && completedPlace.getPlaceDisplayName().equals("인문관")
                        && completedPlace.getSelectedFloor().getLevel() == 3 && completedPlace.getDay().equals("월")
                        && completedPlace.getTimeMinutes() == 660
                        && completedPlace.getMetric() == QueryCondition.Metric.OCCUPANCY_RATIO);

        QueryConversation.Turn missingMetric = empty.answer("공학관 월요일 11시 층별", screen, prompt, flow, noNetwork);
        check.truth("층별 지표가 빠지면 인원과 점유율 중 선택하도록 안내",
                missingMetric.answer().getFirstQuery() == null && missingMetric.answer().getSummary().contains("어떤 지표"));
        ValidatedQuery completedMetric = missingMetric.conversation()
                .answer("인원으로", screen, prompt, flow, noNetwork).answer().getFirstQuery();
        check.truth("지표 답변만 보충하면 기존 장소와 시각으로 층별 조회",
                completedMetric != null && completedMetric.getType() == QueryCondition.Type.SNAPSHOT_RANK
                        && completedMetric.getPlaceDisplayName().equals("공학관") && completedMetric.getDay().equals("월")
                        && completedMetric.getTimeMinutes() == 660 && completedMetric.getMetric() == QueryCondition.Metric.COUNT);
        QueryScreenContext changedScreen = new QueryScreenContext("금", 10 * 60);
        ValidatedQuery completedScreen = empty.answer("지금 3층 혼잡도", screen, prompt, flow, noNetwork).conversation()
                .answer("인문관", changedScreen, prompt, flow, noNetwork).answer().getFirstQuery();
        check.truth("확인 중 화면이 바뀌어도 처음 질문의 화면 시각을 사용",
                completedScreen != null && completedScreen.getDay().equals("목")
                        && completedScreen.getTimeMinutes() == 960);

        check.truth("이전 조회가 있어도 화면 참조에 선택이 없으면 선택을 요청",
                followed.conversation().answer("여기 대기 인원은?", screen, prompt, flow, noNetwork)
                        .answer().getSummary().contains("보행로를 선택"));
        SimulationSnapshot snapshot = engine.snapshotAt("화", 660);
        for (Map.Entry<Link, WalkMetrics> found : snapshot.getWalkMetrics().entrySet()) {
            WalkMetrics metrics = found.getValue();
            if (metrics.capacity <= 0 || metrics.source == null || metrics.source.isBlank()) continue;
            QueryConversation.Turn current = followed.conversation().answer("여기 대기 인원은?",
                    new QueryScreenContext("화", 660, null, found.getKey()), prompt, flow, noNetwork);
            check.truth("여기는 이전 건물·시각 대신 화면의 선택 보행로와 전송 시각을 사용",
                    current.answer().getFirstQuery() != null && current.answer().getFirstQuery().getSelectedLink() == found.getKey()
                            && current.answer().getFirstQuery().getTimeMinutes() == 660
                            && current.answer().getSummary().contains("진입 대기는 " + metrics.queued + "명"));
            List<QueryFlow.SnapshotSection> sections = current.answer().getSnapshotSections();
            check.truth("화면 맥락을 표시해도 답변 카드의 보행로 구분과 진입 대기 수치를 유지",
                    sections.size() == 1 && sections.get(0).target() == QueryCondition.Target.WALK
                            && !sections.get(0).rows().isEmpty()
                            && sections.get(0).rows().get(0).getQueuedTotal() == metrics.queued);
            return;
        }
        check.fail("화면 맥락 테스트에 사용할 등록 보행로 시나리오가 없습니다.");
    }

    private void shortQuestionQa(Assertions check, QueryPrompt prompt, QueryFlow flow, SimulationEngine engine)
            throws InterruptedException {
        QueryScreenContext screen = new QueryScreenContext("월", 9 * 60);
        QueryPrompt.Prepared shortQuery = prompt.prepare("인문 11시 화");
        QueryFlow.ChatAnswer answer = flow.answerShortSnapshot(shortQuery, screen);
        ValidatedQuery query = answer.getFirstQuery();
        int count = engine.snapshotAt("화", 660).getOccupancy().getBuildingCount(query.getBuilding());
        check.truth("짧은 질문은 등록 별칭과 뒤쪽 요일을 인식해 건물 전체를 직접 조회",
                shortQuery.hasShortSnapshot() && query.getPlaceDisplayName().equals("인문관")
                        && query.getDay().equals("화") && query.getTimeMinutes() == 660
                        && query.getType() == QueryCondition.Type.BUILDING_COUNT
                        && answer.getLeadEvidence().getCount() == count && answer.getLeadEvidence().isRatioAvailable());
        check.same("시간·장소 순서와 표기를 바꿔도 동일한 조회",
                answer.getSummary(), flow.answerShortSnapshot(prompt.prepare("화요일 11:00 인문관"), screen).getSummary());
        for (String input : new String[] {"인문11시화", "인문화요일11시", "인문(화)11시", "인문 11:0 화", "인문11:0화"}) {
            check.same("붙여 쓰거나 괄호를 써도 같은 시점 조회: " + input,
                    answer.getSummary(), flow.answerShortSnapshot(prompt.prepare(input), screen).getSummary());
        }

        QueryFlow.ChatAnswer floor = flow.answerShortSnapshot(prompt.prepare("인문 3층 11시 화"), screen);
        check.truth("짧은 질문에서 층을 지정하면 해당 층만 조회",
                floor.getFirstQuery().getType() == QueryCondition.Type.FLOOR_SNAPSHOT
                        && floor.getFirstQuery().getSelectedFloor().getLevel() == 3
                        && floor.getFirstQuery().getTimeMinutes() == 660);
        QueryFlow.ChatAnswer current = flow.answerShortSnapshot(prompt.prepare("인문 지금"), screen);
        check.truth("짧은 질문에 지금을 쓰면 화면 시각 사용", current.getFirstQuery().getDay().equals("월")
                && current.getFirstQuery().getTimeMinutes() == 540);
        QueryPrompt.Prepared several = prompt.prepare("인문 11시 14시 18시 수");
        String[] results = flow.answerShortSnapshot(several, screen).getSummary().split("\\n");
        check.truth("세 시각을 나열하면 같은 요일의 시각별 조회로 처리",
                several.hasShortSnapshot() && results.length == 4
                        && results[0].contains("인문관 건물 전체 · 수요일"));
        int index = 1;
        for (int minute : new int[] {660, 840, 1080}) {
            int people = engine.snapshotAt("수", minute).getOccupancy().getBuildingCount(query.getBuilding());
            check.truth("나열한 시각 순서대로 " + Schedule.formatTime(minute) + " 재실 인원과 점유율 표시",
                    results[index].startsWith(Schedule.formatTime(minute) + " · " + people + "명 · 점유율 "));
            index++;
        }
        QueryPrompt.Prepared paired = prompt.prepare("인문 월 11시 화 14시");
        String[] pairedResults = flow.answerShortSnapshot(paired, screen).getSummary().split("\\n");
        int monday = engine.snapshotAt("월", 660).getOccupancy().getBuildingCount(query.getBuilding());
        int tuesday = engine.snapshotAt("화", 840).getOccupancy().getBuildingCount(query.getBuilding());
        check.truth("요일을 각 시각 앞에 붙인 목록은 시점별 요일과 엔진 인원을 입력 순서로 표시",
                paired.hasShortSnapshot() && pairedResults.length == 3
                        && pairedResults[1].startsWith("월요일 11:00 · " + monday + "명")
                        && pairedResults[2].startsWith("화요일 14:00 · " + tuesday + "명"));
        for (String invalidTime : new String[] {"인문 11:60 화", "인문 11:000 화"}) {
            try {
                prompt.prepare(invalidTime);
                check.fail("잘못된 분 표기를 허용함: " + invalidTime);
            } catch (IllegalArgumentException expected) {
                check.truth("잘못된 분 표기는 조회 전 거부: " + invalidTime, !expected.getMessage().isEmpty());
            }
        }
        String reversed = flow.answerShortSnapshot(prompt.prepare("인문 18시 11시 수"), screen).getSummary();
        check.truth("시각은 입력 순서대로 표시", reversed.indexOf("18:00") < reversed.indexOf("11:00"));
        String expectedSeries = String.join("\n", results);
        for (String input : new String[] {"인문 11시·14시·18시 수", "인문 11시/14시/18시 수",
                "인문 11, 14, 18 수", "인문 11,14,18시 수", "인문 11시, 14시, 18시 수 혼잡도"}) {
            check.same("시간 구분자와 지표 표기가 달라도 동일한 조회: " + input,
                    expectedSeries, flow.answerShortSnapshot(prompt.prepare(input), screen).getSummary());
        }
        QueryPrompt.Prepared buildingComparison = prompt.prepare("인문 11시 14시 18시 수 비교");
        String[] buildingTimes = flow.answerShortSnapshot(buildingComparison, screen).getSummary().split("\\n");
        int firstCount = engine.snapshotAt("수", 660).getOccupancy().getBuildingCount(query.getBuilding());
        int secondCount = engine.snapshotAt("수", 840).getOccupancy().getBuildingCount(query.getBuilding());
        int thirdCount = engine.snapshotAt("수", 1080).getOccupancy().getBuildingCount(query.getBuilding());
        check.truth("층 없이 세 시점을 비교할 때 건물 전체의 수치와 직전 시점 대비 증감을 표시",
                buildingComparison.hasShortSnapshot() && buildingTimes.length == 4
                        && buildingTimes[0].contains("인문관 건물 전체")
                        && buildingTimes[1].startsWith("수요일 " + results[1])
                        && buildingTimes[2].startsWith("수요일 " + results[2])
                        && buildingTimes[3].startsWith("수요일 " + results[3])
                        && buildingTimes[2].contains(String.format(java.util.Locale.ROOT, "직전 표시 시점 대비 %+d명", secondCount - firstCount))
                        && buildingTimes[3].contains(String.format(java.util.Locale.ROOT, "직전 표시 시점 대비 %+d명", thirdCount - secondCount)));
        String twoBuildingTimes = flow.answerShortSnapshot(prompt.prepare("인문 11시 14시 수 비교"), screen).getSummary();
        check.same("건물 전체 두 시점 비교의 인원·점유율과 증감이 세 시점 비교의 첫 두 행과 같음",
                String.join("\n", buildingTimes[0], buildingTimes[1], buildingTimes[2]), twoBuildingTimes);
        buildingTotalComparisonQa(check, prompt, flow, engine, screen);
        try {
            prompt.prepare("월 11시 화 14시 금 인문 3층 비교");
            check.fail("시각이 빠진 금요일을 무시하고 두 시점 비교를 허용함");
        } catch (IllegalArgumentException expected) {
            check.truth("두 시점 비교에서도 짝이 빠진 요일은 조회 전에 확인", expected.getMessage().contains("시각이 빠진 요일"));
        }
        String joinedTimes = flow.answerShortSnapshot(prompt.prepare("인문 11시와 14시 수"), screen).getSummary();
        check.truth("와로 연결한 시각도 일반 목록 조회", joinedTimes.contains(results[1]) && joinedTimes.contains(results[2]));
        QueryFlow.ChatAnswer buildingCongestion = flow.answerShortSnapshot(prompt.prepare("인문 11시 수 혼잡도"), screen);
        check.truth("층을 지정하지 않은 건물 혼잡도 질문은 같은 시각의 건물 전체 인원과 점유율을 사용",
                buildingCongestion.getFirstQuery().getType() == QueryCondition.Type.BUILDING_COUNT
                        && buildingCongestion.getLeadEvidence().getCount() == firstCount
                        && buildingCongestion.getSummary().contains("점유율은"));
        check.same("전체를 명시해도 같은 건물 혼잡도 조회", buildingCongestion.getSummary(),
                flow.answerShortSnapshot(prompt.prepare("인문 수 11시 건물 전체 혼잡도"), screen).getSummary());
        check.truth("가장 혼잡한 층을 명시하면 층 순위 조회를 유지",
                !prompt.prepare("인문 수 11시 가장 혼잡한 층").hasShortSnapshot());
        for (String input : new String[] {"인문 11월 25일 수요일 11시 인원", "인문 2월 30일 수요일 11시 인원",
                "인문 2026년 11월 25일 수요일 11시 인원"}) {
            try {
                prompt.prepare(input);
                check.fail("달력 날짜를 무시하고 주간 시뮬레이션을 조회함: " + input);
            } catch (IllegalArgumentException expected) {
                check.truth("달력 날짜를 빼고 요일·시각을 적도록 안내: " + input, expected.getMessage().contains("달력 날짜"));
            }
        }
        try {
            prompt.prepare("인문 수요일 11시 3층과 가장 혼잡한 층");
            check.fail("단일 시점에서 두 번째 층 조건을 무시함");
        } catch (IllegalArgumentException expected) {
            check.truth("단일 시점에서도 특정 층 조회와 층 순위 조회를 함께 요청하면 확인",
                    expected.getMessage().contains("층 번호를 빼고"));
        }
        check.truth("비교를 명시한 두 시점 질문은 기존 비교 경로로 처리",
                !prompt.prepare("수요일 11시와 14시 인문 층별 점유율 비교해줘").hasShortSnapshot());
        QueryPrompt.Prepared floorCompare = prompt.prepare("수요일 11시와 14시 인문 3층 비교해줘");
        String comparison = "{\"query_type\":\"compare\",\"building_id\":\"B02\","
                + "\"day\":\"수\",\"time\":\"11:00\",\"comparison_day\":\"수\",\"comparison_time\":\"14:00\","
                + "\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\",\"floor\":\"3층\"}";
        QueryFlow.ChatAnswer compared = flow.answerForChat(comparison, screen, floorCompare);
        check.truth("특정 층 비교는 지정한 층의 두 시점만 계산",
                compared.getFirstQuery() != null && compared.getSecondQuery() != null
                        && compared.getFirstQuery().getSelectedFloor().getLevel() == 3
                        && compared.getSecondQuery().getSelectedFloor().getLevel() == 3
                        && compared.getEvidence().contains("[ID: 인문-3F]")
                        && !compared.getEvidence().replace("[ID: 인문-3F]", "").contains("[ID: "));
        check.truth("특정 층 비교에서 잘못된 층이나 층 누락을 거부",
                flow.answerForChat(comparison.replace("3층", "2층"), screen, floorCompare).getEvidence().isEmpty()
                        && flow.answerForChat(comparison.replace(",\"floor\":\"3층\"", ""), screen, floorCompare)
                                .getEvidence().isEmpty());
        QueryFlow.ChatAnswer unchangedFloor = flow.answerForChat(
                comparison.replace("11:00", "09:00").replace("14:00", "22:00"), screen,
                prompt.prepare("수요일 09:00과 22:00 인문 3층 비교해줘"));
        check.truth("변화가 없는 특정 층 비교도 층을 답변에 표시",
                unchangedFloor.getSummary().contains("인문관 3층") && unchangedFloor.getSummary().contains("변화가 없었습니다"));
        QueryPrompt.Prepared multiCompare = prompt.prepare("수 11시 목 14시 금 1시 인문 3층 비교");
        String[] comparedTimes = flow.answerShortSnapshot(multiCompare, screen).getSummary().split("\\n");
        check.truth("세 요일의 지정 층을 입력 순서대로 비교",
                multiCompare.hasShortSnapshot() && comparedTimes.length == 4
                        && comparedTimes[0].contains("인문관 3층")
                        && comparedTimes[1].startsWith("수요일 11:00")
                        && comparedTimes[2].startsWith("목요일 14:00")
                        && comparedTimes[3].startsWith("금요일 13:00 (오후로 해석)")
                        && comparedTimes[3].contains("직전 표시 시점 대비"));
        int fridayCount = engine.snapshotAt("금", 780).getOccupancy()
                .getFloorCount(compared.getFirstQuery().getSelectedFloor());
        check.truth("금요일 오후 시각의 3층 인원이 엔진 스냅샷과 일치",
                comparedTimes[3].contains(" · " + fridayCount + "명"));
        try {
            flow.answerShortSnapshot(prompt.prepare("수 11시 목 14시 금 오전 1시 인문 3층 비교"), screen);
            check.fail("명시한 오전 시각이 조회 범위를 벗어나도 통과함");
        } catch (IllegalArgumentException expected) {
            check.truth("명시한 오전 시각은 오후로 바꾸지 않음",
                    expected.getMessage().contains("금요일 01:00") && expected.getMessage().contains("조회 시각"));
        }
        for (String question : new String[] {"인문 11시", "인문 11시 14시 18시", "인문 화",
                "인문 화 11시 수", "인문 11시 화 학번 알려줘"}) {
            try {
                prompt.prepare(question);
                check.fail("모호하거나 개인 정보를 묻는 짧은 질문이 허용됨: " + question);
            } catch (IllegalArgumentException expected) {
                check.truth("짧은 질문의 시점 누락·충돌 및 개인 조회 차단: " + question,
                        expected.getMessage().contains("확인 필요") || expected.getMessage().contains("개인 대상"));
            }
        }
    }

    private void buildingTotalComparisonQa(Assertions check, QueryPrompt prompt, QueryFlow flow,
                                          SimulationEngine engine, QueryScreenContext screen) throws InterruptedException {
        QueryPrompt.Prepared plain = prompt.prepare("공학관 건물 전체 인원을 월요일 11시와 13시 비교해줘");
        QueryPrompt.Prepared withParticle = prompt.prepare("공학관 건물 전체 인원을 월요일 11시와 13시에 비교해줘");
        check.truth("시각에 조사가 붙어도 건물 전체 비교는 직접 조회", plain.hasShortSnapshot() && withParticle.hasShortSnapshot());
        String summary = flow.answerShortSnapshot(withParticle, screen).getSummary();
        check.same("건물 전체 비교에서 시각 조사 유무에 따른 결과가 동일",
                flow.answerShortSnapshot(plain, screen).getSummary(), summary);
        Building building = engine.getCampus().getBuilding("B03");
        int first = engine.snapshotAt("월", 660).getOccupancy().getBuildingCount(building);
        int second = engine.snapshotAt("월", 780).getOccupancy().getBuildingCount(building);
        check.truth("조사가 있는 두 시점 비교에서 층별 값 대신 기존 엔진 건물 합계와 증감을 표시",
                summary.contains("공학관 건물 전체") && summary.contains("월요일 11:00 · " + first + "명")
                        && summary.contains("월요일 13:00 · " + second + "명")
                        && summary.contains(String.format(java.util.Locale.ROOT, "직전 표시 시점 대비 %+d명", second - first)));
        check.same("시·분 표기와 조사가 달라도 건물 전체 비교 결과가 동일", summary,
                flow.answerShortSnapshot(
                        prompt.prepare("공학관 건물 전체 인원을 월요일 11:00과 13:00에 비교해줘"), screen).getSummary());
        String layerCompare = "{\"query_type\":\"compare\",\"building_id\":\"공학관\",\"day\":\"월\",\"time\":\"11:00\","
                + "\"comparison_day\":\"월\",\"comparison_time\":\"13:00\",\"targets\":[\"floor\"],\"metric\":\"count\"}";
        QueryFlow.ChatAnswer rejected = flow.answerForChat(layerCompare, screen, withParticle);
        check.truth("건물 전체 질문에 층별 비교 응답이 들어와도 집계 전에 차단",
                rejected.getFirstQuery() == null && rejected.getSecondQuery() == null
                        && rejected.getEvidence().isEmpty() && rejected.getSummary().contains("조회 종류"));
        check.truth("층별 비교를 명시한 질문에서는 기존 비교 응답이 유효",
                flow.answerForChat(layerCompare, screen, prompt.prepare(
                        "공학관 층별 인원을 월요일 11시와 13시에 비교해줘")).getSecondQuery() != null);
        try {
            prompt.prepare("공학관 건물 전체 인원을 월요일 11시에 비교해줘");
            check.fail("비교할 시각이 하나만 있는 건물 전체 질문을 허용함");
        } catch (IllegalArgumentException expected) {
            check.truth("건물 전체 비교에서 두 번째 시각이 빠지면 확인 요청",
                    expected.getMessage().contains("두 시점"));
        }
    }

    private void floorRangeQa(Assertions check, QueryPrompt prompt, QueryFlow flow,
                              SimulationEngine engine) throws InterruptedException {
        QueryPrompt.Prepared first = prompt.prepare("월요일 11시에서 13시 사이 인문관 3층 혼잡도");
        QueryPrompt.Prepared second = prompt.prepare("월요일 11시에서 13시 사이 인문관 3층 얼마나 혼잡한지 알려줘");
        check.truth("캡처의 두 질문은 API 없이 시간 구간으로 처리", first.hasFloorRange() && second.hasFloorRange());
        QueryFlow.ChatAnswer answer = flow.answerFloorRange(first);
        QueryPrompt.Prepared varied = prompt.prepare("월요일 11시에서 13시 사이 인문관 3층 혼잡도를 훑어봐");
        String rangeJson = "{\"query_type\":\"time_range\",\"building_id\":\"인문관\",\"floor\":\"3층\","
                + "\"day\":\"월\",\"time\":\"11:00\",\"end_time\":\"13:00\",\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\"}";
        check.truth("낯선 표현의 구간 질문은 모델을 거침", !varied.hasFloorRange() && varied.getText().contains("time_range"));
        check.same("모델과 단축 입력의 같은 구간은 같은 집계", answer.getSummary(),
                flow.answerForChat(rangeJson, null, varied).getSummary());
        for (String altered : new String[] {rangeJson.replace("13:00", "13:01"), rangeJson.replace("11:00", "11:01"),
                rangeJson.replace("인문관", "공학관"), rangeJson.replace("3층", "2층"),
                rangeJson.replace("time_range", "floor_snapshot").replace("\"end_time\":\"13:00\",", ""),
                rangeJson.replace("occupancy_ratio", "count"), rangeJson.replace("\"day\":\"월\",", "\"day\":\"화\",")}) {
            check.truth("질문과 달라진 모델 구간 조건은 실행하지 않음", flow.answerForChat(altered, null, varied).getFirstQuery() == null);
        }
        check.truth("질문 근거 없는 모델 구간은 실행하지 않음", flow.answerForChat(rangeJson, null).getFirstQuery() == null);
        check.same("두 가지 표현은 같은 구간 결과", answer.getSummary(), flow.answerFloorRange(second).getSummary());
        check.same("부터·까지 표기도 같은 구간 결과", answer.getSummary(), flow.answerFloorRange(
                prompt.prepare("월요일 11시부터 13시까지 인문관 3층 혼잡도")).getSummary());
        check.same("물결표도 같은 구간 결과", answer.getSummary(), flow.answerFloorRange(
                prompt.prepare("월요일 11:00~13:00 인문관 3층 혼잡도")).getSummary());
        check.same("첫 시각의 단위를 생략해도 같은 구간 결과", answer.getSummary(), flow.answerFloorRange(
                prompt.prepare("인문 3층 11~13시 월")).getSummary());

        Floor floor = answer.getFirstQuery().getSelectedFloor();
        int expectedPeak = -1;
        int peakTime = -1;
        int sum = 0;
        for (int time = 660; time <= 780; time++) {
            int people = engine.snapshotAt("월", time).getOccupancy().getFloorCount(floor);
            sum += people;
            if (people > expectedPeak) {
                expectedPeak = people;
                peakTime = time;
            }
        }
        check.truth("월요일 인문관 3층의 분별 평균과 최대가 엔진 집계와 일치",
                floor.getLevel() == 3 && answer.getFirstQuery().getPlaceDisplayName().equals("인문관")
                        && answer.getFirstQuery().getDay().equals("월") && answer.getFirstQuery().getTimeMinutes() == peakTime
                        && answer.getLeadEvidence().getCount() == expectedPeak && answer.getEvidence().contains("121회")
                        && answer.getSummary().contains(String.format(java.util.Locale.ROOT, "평균 재실 인원은 %.1f명", sum / 121.0)));

        QueryFlow.ChatAnswer whole = flow.answerFloorRange(prompt.prepare("화 11:00~13:00 인문"));
        for (String input : new String[] {"화 11~13:00 인문", "화 11시부터 13시까지 인문 평균 혼잡도",
                "인문 화 11:00~13 혼잡도"}) {
            check.same("건물 전체 시간 구간의 시각·지표를 다르게 써도 동일한 조회: " + input,
                    whole.getSummary(), flow.answerFloorRange(prompt.prepare(input)).getSummary());
        }
        ValidatedQuery wholeQuery = whole.getFirstQuery();
        int buildingPeak = -1;
        int buildingPeakTime = -1;
        int buildingSum = 0;
        for (int time = 660; time <= 780; time++) {
            int people = engine.snapshotAt("화", time).getOccupancy().getBuildingCount(wholeQuery.getBuilding());
            buildingSum += people;
            if (people > buildingPeak) {
                buildingPeak = people;
                buildingPeakTime = time;
            }
        }
        check.truth("층을 생략한 범위는 건물 전체 인원과 점유율을 엔진으로 집계",
                wholeQuery.getType() == QueryCondition.Type.BUILDING_COUNT && wholeQuery.getSelectedFloor() == null
                        && wholeQuery.getPlaceDisplayName().equals("인문관") && wholeQuery.getDay().equals("화")
                        && wholeQuery.getTimeMinutes() == buildingPeakTime && whole.getLeadEvidence().getCount() == buildingPeak
                        && whole.getSummary().contains(String.format(java.util.Locale.ROOT,
                                "평균 재실 인원은 %.1f명", buildingSum / 121.0))
                        && whole.getSummary().contains("평균 점유율"));

        invalidFloorRange(check, prompt, flow, "월요일 13시에서 11시 사이 인문관 3층 혼잡도", "종료 시각");
        invalidFloorRange(check, prompt, flow, "월요일 11시에서 화요일 13시 사이 인문관 3층 혼잡도", "같은 요일");
        invalidFloorRange(check, prompt, flow, "월 11:00~13:00 화 인문", "같은 요일");
        invalidFloorRange(check, prompt, flow, "화 11:00~13:00 인문 계단", "건물 내 특정 층");
        invalidFloorRange(check, prompt, flow, "화 11:00~13:00 인문 3층과 가장 혼잡한 층", "층을 하나만");
        invalidFloorRange(check, prompt, flow, "화 11:00~13:00 인문 3층 비교", "비교할 시각들을 각각");
        invalidFloorRange(check, prompt, flow, "월요일 8시에서 13시 사이 인문관 3층 혼잡도", "09:00");
        invalidFloorRange(check, prompt, flow, "월요일 11시에서 13시 사이 인문관 99층 혼잡도", "층");
        invalidFloorRange(check, prompt, flow, "월요일 11시에서 13시 사이 인문관 3층 혼잡도랑 학번 알려줘", "개인 대상");
    }

    private void invalidFloorRange(Assertions check, QueryPrompt prompt, QueryFlow flow,
                                   String question, String expected) throws InterruptedException {
        try {
            flow.answerFloorRange(prompt.prepare(question));
            check.fail("잘못된 구간을 조회함: " + question);
        } catch (IllegalArgumentException rejected) {
            check.truth("잘못된 구간 안내: " + question + " / " + rejected.getMessage(), rejected.getMessage().contains(expected));
        }
    }

    /** 비교 문장의 두 인원 값과 증감이 근거 행의 값에서 왔는지 확인한다. */
    private boolean comparisonAnswerContainsFloor(String answer, QueryComparisonRow row,
                                                  QueryCondition.Metric metric) {
        if (metric == QueryCondition.Metric.OCCUPANCY_RATIO
                && (!row.getFirst().isRatioAvailable() || !row.getSecond().isRatioAvailable())) {
            return answer.contains("ID: " + row.getFirst().getTargetId())
                    && answer.contains("점유율 비교 불가");
        }
        if (!hasComparisonChange(row, metric)) return !answer.contains("ID: " + row.getFirst().getTargetId());
        return answer.contains(row.getFirst().getCount() + "명 → " + row.getSecond().getCount()
                + "명 (" + (row.getCountDifference() > 0 ? "+" : "")
                + row.getCountDifference() + "명)");
    }

    private boolean hasComparisonChange(QueryComparisonRow row, QueryCondition.Metric metric) {
        QueryEvidenceRow first = row.getFirst();
        QueryEvidenceRow second = row.getSecond();
        if (metric == QueryCondition.Metric.COUNT) return row.getCountDifference() != 0;
        if (!first.isRatioAvailable() || !second.isRatioAvailable()) return false;
        return Math.round(first.getRatio() * 1000.0) != Math.round(second.getRatio() * 1000.0);
    }

    private boolean hasWalkComparisonChange(QueryComparisonRow row) {
        return row.getFirst().getCount() != row.getSecond().getCount()
                || row.getFirst().getQueuedTotal() != row.getSecond().getQueuedTotal();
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
