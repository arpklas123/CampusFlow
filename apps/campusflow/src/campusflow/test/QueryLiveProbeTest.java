package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.ElevatorLoader;
import campusflow.io.SunmoonChat;
import campusflow.io.WalkScenarioLoader;
import campusflow.model.Schedule;
import campusflow.model.Floor;
import campusflow.model.WalkScenario;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.query.QueryCondition;
import campusflow.simulation.query.QueryDataContext;
import campusflow.simulation.query.QueryFlow;
import campusflow.simulation.query.QueryExplanation;
import campusflow.simulation.query.QueryJsonParser;
import campusflow.simulation.query.QueryPrompt;
import campusflow.simulation.query.QueryScreenContext;
import campusflow.simulation.query.QueryService;
import campusflow.simulation.query.QueryValidator;
import campusflow.simulation.query.ValidatedQuery;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 고정 질문별 LLM 조건 해석·기존 조회·근거 설명을 실제 API로 수동 확인한다. */
public final class QueryLiveProbeTest {
    private static final String AMBIGUOUS_QUESTION = "오전 10시 공학관 층 혼잡도 알려줘";

    private QueryLiveProbeTest() { }

    /** 실제 API 응답이 고정 질문의 기대 조건과 일치할 때만 기존 엔진을 조회한다. */
    public static void main(String[] args) throws Exception {
        String mode = args.length == 0 ? "--current" : args[0];
        if (!"--current".equals(mode) && !"--snapshot".equals(mode)
                && !"--compare".equals(mode) && !"--ambiguous".equals(mode)) {
            throw new IllegalArgumentException("사용법: QueryLiveProbeTest [--current|--snapshot|--compare|--ambiguous]");
        }
        Path cwd = Path.of("").toAbsolutePath().normalize();
        Path root = cwd.resolve("../..").normalize();
        if (!Files.isRegularFile(root.resolve(".env.example"))
                || !Files.isDirectory(cwd.resolve(DataLoader.DEFAULT_DIRECTORY))) {
            throw new IllegalStateException("apps/campusflow 디렉터리에서 실행해야 합니다.");
        }

        DataLoader.CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        new ElevatorLoader().load(new File(ElevatorLoader.DEFAULT_FILE), data.getCampus());
        WalkScenario scenario = new WalkScenarioLoader().load(
                new File(WalkScenarioLoader.DEFAULT_FILE), data.getCampus());
        Floor selectedFloor = data.getCampus().getBuilding("B03").getFloors().get(0);
        QueryScreenContext screen = new QueryScreenContext("월", Schedule.parseTime("14:30"),
                selectedFloor, null);
        String question = question(mode);
        String prompt;
        try {
            prompt = new QueryPrompt(data.getCampus(), data.getLayout(), data.getStudents()).build(question);
        } catch (IllegalArgumentException clarification) {
            if ("--ambiguous".equals(mode)
                    && clarification.getMessage().startsWith("확인 필요:")) {
                System.out.println("API 전송 전 모호한 조건 확인 요청: 통과");
                System.out.println(clarification.getMessage());
                return;
            }
            throw clarification;
        }
        if ("--ambiguous".equals(mode)) {
            System.out.println("모호한 질문이 API 전송 전에 차단되지 않았습니다.");
            throw new IllegalStateException("모호한 질문의 사전 확인 검증에 실패했습니다.");
        }
        String json;
        try {
            json = new SunmoonChat(root).complete(prompt);
        } catch (IOException | InterruptedException | IllegalStateException apiFailure) {
            if (apiFailure instanceof InterruptedException) Thread.currentThread().interrupt();
            System.out.println("LLM 조건 해석 실패 (" + apiFailure.getClass().getSimpleName()
                    + safeHttpStatus(apiFailure) + ").");
            throw new IllegalStateException("LLM 조건 해석 API 호출에 실패했습니다.");
        }
        System.out.println("LLM 조건 JSON: " + json);
        QueryCondition condition;
        ValidatedQuery query;
        try {
            condition = new QueryJsonParser().parse(json);
            query = new QueryValidator(data.getCampus(), data.getLayout()).validate(condition, screen);
        } catch (IllegalArgumentException invalidCondition) {
            System.out.println("LLM 응답의 조회 조건을 확인해 주세요: " + invalidCondition.getMessage());
            throw new IllegalStateException("LLM 조회 조건 파싱·검증에 실패했습니다.");
        }
        if (!matchesExpected(mode, condition, query)) {
            System.out.println("LLM 조건이 고정 질문과 일치하지 않아 조회하지 않았습니다. 일반 조회는 계속 사용할 수 있습니다.");
            throw new IllegalStateException("LLM 조회 조건이 기대 조건과 일치하지 않습니다.");
        }

        SimulationEngine engine = new SimulationEngine(data.getCampus(), data.getStudents(), scenario);
        QueryService service = new QueryService(data.getCampus(), engine, new CongestionAnalyzer(),
                QueryDataContext.localCsv(), data.getLayout());
        QueryFlow flow = new QueryFlow(new QueryValidator(data.getCampus(), data.getLayout()), service);
        String evidence = flow.answer(json, screen);
        String explanation;
        try {
            explanation = new SunmoonChat(root).complete(QueryExplanation.prompt(evidence));
        } catch (IOException | InterruptedException | IllegalStateException apiFailure) {
            if (apiFailure instanceof InterruptedException) Thread.currentThread().interrupt();
            System.out.println("LLM 설명 요청 실패 (" + apiFailure.getClass().getSimpleName()
                    + safeHttpStatus(apiFailure) + "). 검증된 조회 근거를 표시합니다.");
            System.out.println(explanationOutput(evidence, null, apiFailure));
            throw new IllegalStateException("LLM 설명 API 호출에 실패했습니다.");
        }
        String mismatch = QueryExplanation.validationFailure(evidence, explanation);
        if (mismatch != null) {
            System.out.println("LLM_EXPLANATION_DIAGNOSTIC=" + diagnosticCode(mismatch));
            if ("시점 누락 또는 순서 불일치".equals(mismatch)) {
                System.out.println(QueryExplanation.safeTimeOrderDiagnostic(evidence, explanation));
            } else if ("행별 근거 숫자 불일치".equals(mismatch)) {
                System.out.println(QueryExplanation.safeRowNumberDiagnostic(evidence, explanation));
            }
        } else {
            System.out.println("LLM_EXPLANATION_DIAGNOSTIC=PASS");
        }
        System.out.println(explanationOutput(evidence, explanation, null));
        if (mismatch != null) {
            throw new IllegalStateException("LLM 설명 검증에 실패했습니다: " + diagnosticCode(mismatch));
        }
    }

    /** 설명 API 실패와 설명 검증 실패 모두 기존 조회 근거를 유지한다. */
    static String explanationOutput(String evidence, String explanation, Exception failure) {
        if (failure != null) return QueryExplanation.withFallback(evidence, null);
        return QueryExplanation.withFallback(evidence, explanation);
    }

    /** 콘솔 인코딩과 관계없이 생성된 설명 원문 없이 검증 분류만 기록한다. */
    private static String diagnosticCode(String mismatch) {
        if ("근거에 없는 숫자 포함".equals(mismatch)) return "UNSUPPORTED_NUMBER";
        if ("근거 숫자 누락".equals(mismatch)) return "MISSING_EVIDENCE_NUMBER";
        if ("행별 근거 숫자 불일치".equals(mismatch)) return "ROW_NUMBER_MISMATCH";
        if ("행별 증감 부호 불일치".equals(mismatch)) return "ROW_SIGN_MISMATCH";
        if ("비교 방향 불일치".equals(mismatch)) return "COMPARISON_DIRECTION_MISMATCH";
        if ("보행로 비교 방향 불일치".equals(mismatch)) return "WALK_COMPARISON_DIRECTION_MISMATCH";
        if ("비교 수치가 대상 근거와 연결되지 않음".equals(mismatch)) return "UNBOUND_COMPARISON_NUMBER";
        if ("조회 장소명 누락".equals(mismatch)) return "MISSING_PLACE";
        if ("대상명 누락".equals(mismatch)) return "MISSING_TARGET";
        if ("시점 누락".equals(mismatch)) return "MISSING_TIME";
        if ("시점 누락 또는 순서 불일치".equals(mismatch)) return "TIME_ORDER_MISMATCH";
        if ("설명 응답 비어 있음".equals(mismatch)) return "EMPTY_EXPLANATION";
        if ("설명 응답 길이 초과".equals(mismatch)) return "EXPLANATION_TOO_LONG";
        if ("코드 블록 응답".equals(mismatch)) return "CODE_BLOCK_RESPONSE";
        if ("조회 근거 없음".equals(mismatch)) return "NO_EVIDENCE";
        if ("근거 밖 원인·조언 표현".equals(mismatch)) return "UNSUPPORTED_CAUSE_OR_ADVICE";
        if ("1위 결과와 반대되는 순위 설명".equals(mismatch)) return "RANK_DIRECTION_MISMATCH";
        if ("행별 근거 단위 불일치".equals(mismatch)) return "ROW_UNIT_MISMATCH";
        if ("인원·정원 수치 역할 불일치".equals(mismatch)) return "COUNT_CAPACITY_ROLE_MISMATCH";
        if ("비교 변화 근거 불충분".equals(mismatch)) return "INSUFFICIENT_COMPARISON_EVIDENCE";
        return "UNKNOWN_VALIDATION_FAILURE";
    }

    /** 시험 유형별로 정해 둔 질문·시점·장소·대상·지표를 비교한다. */
    private static boolean matchesExpected(String mode, QueryCondition condition, ValidatedQuery query) {
        if (!"B03".equals(query.getBuilding().getId()) || query.getTargets().size() != 1
                || query.getTargets().get(0) != QueryCondition.Target.FLOOR) return false;
        if ("--current".equals(mode)) {
            return query.getType() == QueryCondition.Type.CURRENT_SUMMARY
                    && condition.usesScreenTime()
                    && "월".equals(query.getDay())
                    && query.getTimeMinutes() == Schedule.parseTime("14:30");
        }
        if ("--snapshot".equals(mode)) {
            return query.getType() == QueryCondition.Type.SNAPSHOT_RANK
                    && !condition.usesScreenTime()
                    && query.getMetric() == QueryCondition.Metric.OCCUPANCY_RATIO
                    && "월".equals(query.getDay())
                    && query.getTimeMinutes() == Schedule.parseTime("14:30")
                    && !query.hasComparison();
        }
        if ("--compare".equals(mode)) {
            return query.getType() == QueryCondition.Type.COMPARE
                    && !condition.usesScreenTime()
                    && !condition.usesComparisonScreenTime()
                    && query.getMetric() == QueryCondition.Metric.OCCUPANCY_RATIO
                    && "월".equals(query.getDay())
                    && query.getTimeMinutes() == Schedule.parseTime("14:30")
                    && "월".equals(query.getComparisonDay())
                    && query.getComparisonTimeMinutes() == Schedule.parseTime("14:31");
        }
        return false;
    }

    private static String question(String mode) {
        if ("--snapshot".equals(mode)) return "월요일 14시 30분 공학관에서 가장 혼잡한 층은 어디야?";
        if ("--compare".equals(mode)) return "공학관 층 점유율은 월요일 14시 30분과 14시 31분 중 언제가 더 높아?";
        if ("--ambiguous".equals(mode)) return AMBIGUOUS_QUESTION;
        return "지금 선택한 층은 어때?";
    }

    /** API 오류의 HTTP 상태만 표시하고 응답 본문·설정값은 출력하지 않는다. */
    private static String safeHttpStatus(Exception failure) {
        String message = failure.getMessage();
        if (message != null && message.matches("LLM API 요청 실패: HTTP [0-9]{3}")) {
            return ", " + message;
        }
        return "";
    }
}
