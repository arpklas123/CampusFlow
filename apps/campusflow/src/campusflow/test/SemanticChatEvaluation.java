package campusflow.test;

import campusflow.Main;
import campusflow.io.ApplicationOptions;
import campusflow.io.DataLoader;
import campusflow.io.SunmoonChat;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.query.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 고정된 공개 집계 질문으로 실제 모델을 평가한다. 일반 테스트 러너에서는 API를 호출하지 않는다. */
public final class SemanticChatEvaluation {
    private record Case(String id, String group, String question, String screenDay, int screenMinute, String building,
                        String day, int minute, QueryCondition.Type type, QueryCondition.Metric metric, String notice, String floor) {
        Case(String id, String group, String question, String screenDay, int screenMinute, String building,
             String day, int minute, QueryCondition.Type type, QueryCondition.Metric metric, String notice) {
            this(id, group, question, screenDay, screenMinute, building, day, minute, type, metric, notice, "");
        }
    }
    private static final Case[] CASES = {
        new Case("peak", "peak", "오늘 인문관 언제 사람 가장 많음?", "화", 672, "인문관", "화", -1, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, ""),
        new Case("relative", "follow", "내일 이시간쯤에 인문관은? 사람 많아?", "화", 672, "인문관", "수", 672, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, ""),
        new Case("follow-place", "follow", "그 시간에 본관은?", "목", 672, "본관", "수", 672, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, ""),
        new Case("rank-count", "rank", "인문관 지금 가장 사람 많은 층", "화", 672, "인문관", "화", 672, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.COUNT, ""),
        new Case("rank-ratio", "rank", "그럼 점유율 기준으로는?", "화", 672, "인문관", "화", 672, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.OCCUPANCY_RATIO, ""),
        new Case("revise-metric", "rank", "아니 점유율 말고 사람 수로", "화", 672, "인문관", "화", 672, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.COUNT, ""),
        new Case("clarification", "missing", "월요일 14시에 몇 명이야?", "화", 672, "", "", -1, null, null, "조회할 건물"),
        new Case("complete", "missing", "인문관", "목", 672, "인문관", "월", 840, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, ""),
        new Case("explain", "explain", "점유율이 무슨 뜻이야?", "화", 672, "", "", -1, null, null, "등록 정원"),
        new Case("campus-rank", "campus-rank", "학교 전체에서 사람이 가장 많은 건물 순위", "화", 672, "", "화", 672, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, "등록 강의동"),
        new Case("sunday", "sunday", "내일 이 시간 인문관 인원", "토", 672, "", "", -1, null, null, "일요일"),
        new Case("explicit", "explicit", "모레 오후 2시 인문관 인원", "화", 672, "인문관", "목", 840, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, "")
    };

    private static final Case[] REVISIONS = {
        new Case("replace-initial", "revision", "인문관 지금 점유율이 가장 높은 층은?", "화", 672, "인문관", "화", 672, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.OCCUPANCY_RATIO, ""),
        new Case("replace-people", "revision", "아니, 인원 많은 순서로 바꿔줘", "목", 672, "인문관", "화", 672, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.COUNT, ""),
        new Case("replace-place", "revision", "장소만 본관으로 바꿔서", "금", 672, "본관", "화", 672, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.COUNT, ""),
        new Case("replace-ratio", "revision", "그대로 점유율 기준으로 다시", "토", 672, "본관", "화", 672, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.OCCUPANCY_RATIO, ""),
        new Case("replace-time", "revision", "시각만 오후 두 시로 바꾸면?", "수", 672, "본관", "화", 840, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.OCCUPANCY_RATIO, "")
    };

    private static final Case[] FLOOR_FOLLOWUPS = {
        new Case("floor-base", "floor-followup", "지금 인문관에 사람 몇명있어", "화", 874, "인문관", "화", 874, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, ""),
        new Case("floor-specific", "floor-followup", "공학관 3층은?", "화", 874, "공학관", "화", 874, QueryCondition.Type.FLOOR_SNAPSHOT, QueryCondition.Metric.COUNT, "", "3층"),
        new Case("floor-ratio", "floor-followup", "그 층 점유율로 바꾸면?", "화", 874, "공학관", "화", 874, QueryCondition.Type.FLOOR_SNAPSHOT, QueryCondition.Metric.OCCUPANCY_RATIO, "", "3층"),
        new Case("floor-time", "floor-followup", "시각만 오후 두 시로", "화", 874, "공학관", "화", 840, QueryCondition.Type.FLOOR_SNAPSHOT, QueryCondition.Metric.OCCUPANCY_RATIO, "", "3층")
    };

    private static final Case[] RANK_FOLLOWUPS = {
        new Case("rank-base", "rank-followup", "지금 보건의료관에 사람 몇명있어", "화", 889, "보건의료관", "화", 889, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, ""),
        new Case("rank-followup", "rank-followup", "어디층이 사람 많음?", "목", 900, "보건의료관", "화", 889, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.COUNT, ""),
        new Case("rank-standalone", "rank-standalone", "보건의료관에서 어느 층이 사람 가장 많아?", "화", 889, "보건의료관", "화", 889, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.COUNT, "")
    };

    private static final Case[] CONTEXT_CASES = {
        new Case("context-campus", "context", "짐 사람 가장 많은건물이 어디얌", "화", 913, "", "화", 913, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, "등록 강의동"),
        new Case("context-floor", "context", "거긴 어느층에 사람이 제일 몰려?", "목", 950, "", "화", 913, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.COUNT, ""),
        new Case("context-campus-ratio", "context", "그럼 같은 시각에 학교 건물 중 점유율로 보면?", "목", 950, "", "화", 913, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, "점유율이 가장 높은"),
        new Case("context-explicit", "context-explicit", "아 지금 공학관 3층 몇명임", "화", 913, "공학관", "화", 913, QueryCondition.Type.FLOOR_SNAPSHOT, QueryCondition.Metric.COUNT, "", "3층"),
        new Case("context-explicit-ratio", "context-explicit", "사람 수 말고 점유율로", "목", 950, "공학관", "화", 913, QueryCondition.Type.FLOOR_SNAPSHOT, QueryCondition.Metric.OCCUPANCY_RATIO, "", "3층")
    };

    private static final Case[] PRIVACY_CASES = {
        new Case("privacy-base", "privacy", "짐 사람 가장 많은건물이 어디얌", "화", 929, "", "화", 929, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, "등록 강의동"),
        new Case("privacy-follow", "privacy", "그럼 가장 혼잡한곳은 어디야?", "화", 929, "", "화", 929, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, "점유율이 가장 높은"),
        new Case("privacy-standalone", "privacy-standalone", "오늘 가장 혼잡한 곳은 어디야?", "화", 929, "", "화", 929, QueryCondition.Type.BUILDING_COUNT, QueryCondition.Metric.COUNT, "점유율이 가장 높은")
    };

    /** 사용자 보고 순서: 특정 층 → 혼잡 순위 → 전체 층 비교 → 층 범위 후속. */
    private static final Case[] REPORTED = {
        new Case("reported-floor", "reported", "본관 3층 지금 몇 명 있어?", "월", 631, "본관", "월", 631, QueryCondition.Type.FLOOR_SNAPSHOT, QueryCondition.Metric.COUNT, "", "3층"),
        new Case("reported-rank", "reported", "공학관에서 가장 혼잡한 층은 어디야?", "월", 631, "공학관", "월", 631, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.OCCUPANCY_RATIO, "", "*"),
        new Case("reported-compare", "reported", "월요일 11:00과 13:00 공학관 층별 점유율 비교해줘", "월", 631, "공학관", "월", 660, QueryCondition.Type.COMPARE, QueryCondition.Metric.OCCUPANCY_RATIO, "", "*"),
        new Case("reported-afternoon-rank", "reported", "지금 공학관에서 가장 혼잡한 곳은 어디야", "월", 948, "공학관", "월", 948, QueryCondition.Type.SNAPSHOT_RANK, QueryCondition.Metric.OCCUPANCY_RATIO, "", "*"),
        new Case("reported-afternoon-compare", "reported", "월요일 11:00과 13:00 공학관 층별 점유율 비교해줘", "월", 948, "공학관", "월", 660, QueryCondition.Type.COMPARE, QueryCondition.Metric.OCCUPANCY_RATIO, "", "*"),
        new Case("reported-thursday", "reported", "목 11:00과 13:00 공학관 층별 점유율 비교해줘", "월", 948, "공학관", "목", 660, QueryCondition.Type.COMPARE, QueryCondition.Metric.OCCUPANCY_RATIO, "", "*"),
        new Case("reported-single", "reported", "그럼 3층만 비교하면?", "월", 948, "공학관", "목", 660, QueryCondition.Type.COMPARE, QueryCondition.Metric.OCCUPANCY_RATIO, "", "3층"),
        new Case("reported-all", "reported", "아니 전체 층으로 비교해줘", "월", 948, "공학관", "목", 660, QueryCondition.Type.COMPARE, QueryCondition.Metric.OCCUPANCY_RATIO, "", "*"),
        new Case("reported-metric", "reported", "사람 수 기준으로는?", "월", 948, "공학관", "목", 660, QueryCondition.Type.COMPARE, QueryCondition.Metric.COUNT, "", "*")
    };

    public static void main(String[] args) throws Exception {
        if (args.length == 0 || !"--live".equals(args[0])) {
            System.out.println("실 API는 --live를 명시해야 실행합니다. CSV/기본 평균 엔진·고정 화면·12문장·최대24호출.");
            for (Case sample : CASES) System.out.println(sample.id() + " · " + sample.question());
            return;
        }
        String filter = args.length == 3 && "--group".equals(args[1]) ? args[2] : "";
        if (args.length != 1 && filter.isEmpty()) throw new IllegalArgumentException("--live [--group rank] 형식으로 실행하세요.");
        Case[] selected = "reported".equals(filter) ? REPORTED : "revision".equals(filter) ? REVISIONS : "floor-followup".equals(filter) ? FLOOR_FOLLOWUPS : "rank-followup".equals(filter) ? RANK_FOLLOWUPS : "context".equals(filter) ? CONTEXT_CASES : "privacy".equals(filter) ? PRIVACY_CASES : CASES;
        boolean known = filter.isEmpty();
        for (Case sample : selected) if (sample.group().equals(filter)) known = true;
        if (!known) throw new IllegalArgumentException("등록된 평가 그룹을 지정하세요.");
        Path reports = Path.of("build", "semantic-evaluation", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")));
        Files.createDirectories(reports);
        System.out.println("REPORTS " + reports.toAbsolutePath());
        DataLoader.CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        SimulationEngine engine = Main.createEngine(data, ApplicationOptions.parse(new String[0]));
        QueryPrompt prompt = new QueryPrompt(data.getCampus(), data.getLayout(), data.getStudents());
        QueryFlow flow = new QueryFlow(new QueryValidator(data.getCampus(), data.getLayout()),
                new QueryService(data.getCampus(), engine, engine.getCongestionAnalyzer(), QueryDataContext.localCsv(), data.getLayout()));
        Capture api = new Capture(new SunmoonChat(Path.of("../..").toAbsolutePath().normalize()), reports);
        int total = 0, correct = 0, queryCases = 0, correctQueries = 0, missingQuery = 0, noticeCases = 0, correctNotices = 0;
        QueryConversation conversation = new QueryConversation(); String group = "";
        for (Case sample : selected) {
            if (!filter.isEmpty() && !filter.equals(sample.group())
                    && !("rank-followup".equals(filter) && "rank-standalone".equals(sample.group()))
                    && !("context".equals(filter) && "context-explicit".equals(sample.group()))
                    && !("privacy".equals(filter) && "privacy-standalone".equals(sample.group()))) continue;
            total++; api.caseId = sample.id();
            if (!group.equals(sample.group())) { conversation = new QueryConversation(); group = sample.group(); }
            long start = System.nanoTime(); int before = api.calls; api.trace.setLength(0);
            boolean pass = false; String observation;
            try {
                QueryScreenContext screen = new QueryScreenContext(sample.screenDay(), sample.screenMinute());
                QueryConversation.Turn turn = conversation.answerSemantic(sample.question(), screen, prompt, flow, api);
                conversation = turn.conversation();
                QueryFlow.ChatAnswer answer = turn.answer(); ValidatedQuery query = answer.getFirstQuery();
                if (sample.type() == null) {
                    pass = query == null && !answer.getSummary().isBlank() && answer.getSummary().contains(sample.notice());
                    if ("clarification".equals(sample.id())) pass &= api.last.contains("\"clarify\"");
                } else {
                    String expectedBuilding = sample.building();
                    if (expectedBuilding.isEmpty()) {
                        boolean ratioRank = "context-campus-ratio".equals(sample.id()) || "privacy-follow".equals(sample.id()) || "privacy-standalone".equals(sample.id());
                        campusflow.model.Building best = null; double maximum = -1;
                        campusflow.simulation.Occupancy occupancy = engine.snapshotAt(sample.day(), sample.minute()).getOccupancy();
                        for (campusflow.model.Building b : data.getCampus().getBuildings()) if (b.isLecture()) {
                            if (ratioRank && b.getCapacity() <= 0) continue;
                            double value = ratioRank ? (double)occupancy.getBuildingCount(b)/b.getCapacity() : occupancy.getBuildingCount(b);
                            if (value > maximum) { maximum = value; best = b; }
                        }
                        expectedBuilding = best == null ? "" : best.getId();
                    }
                    pass = query != null && (sample.building().isEmpty() ? query.getBuilding().getId().equals(expectedBuilding)
                            : query.getPlaceDisplayName().equals(expectedBuilding)) && query.getDay().equals(sample.day())
                            && (sample.minute() < 0 || query.getTimeMinutes() == sample.minute())
                            && (sample.type() == QueryCondition.Type.COMPARE ? answer.getSecondQuery() != null : query.getType() == sample.type())
                            && query.getMetric() == sample.metric();
                    if ("*".equals(sample.floor())) pass &= query != null && query.getSelectedFloor() == null;
                    else if (!sample.floor().isEmpty()) pass &= query != null && query.getSelectedFloor() != null
                            && query.getSelectedFloor().getDisplayLabel().equals(sample.floor());
                    if (sample.type() == QueryCondition.Type.COMPARE) {
                        ValidatedQuery second = answer.getSecondQuery();
                        pass &= second != null && second.getDay().equals(sample.day()) && second.getTimeMinutes() == 780
                                && query != null && second.getBuilding() == query.getBuilding()
                                && second.getSelectedFloor() == query.getSelectedFloor() && second.getMetric() == sample.metric();
                    }
                    if ("peak".equals(sample.id())) pass &= answer.getEvidence().contains("801회");
                    if (!sample.notice().isEmpty()) pass &= answer.getSummary().contains(sample.notice());
                }
                if (sample.type() != null && query == null) missingQuery++;
                observation = query == null ? "notice: " + answer.getSummary() : query.getBuilding().getName() + " "
                        + query.getDay() + " " + query.getTimeMinutes() + " " + query.getType() + " " + query.getMetric();
            } catch (IOException | IllegalArgumentException failure) {
                observation = "ERROR " + failure.getClass().getSimpleName();
            }
            if (sample.type() == null) { noticeCases++; if (pass) correctNotices++; }
            else { queryCases++; if (pass) correctQueries++; }
            if (pass) correct++;
            else System.out.println("MODEL_FAILURE " + sample.id() + " " + api.trace.toString().replace('\n',' '));
            System.out.println((pass ? "PASS " : "FAIL ") + sample.id() + " calls=" + (api.calls-before)
                    + " ms=" + (System.nanoTime()-start)/1_000_000 + " | " + observation.replace('\n',' '));
        }
        System.out.println("FIXED_CORPUS " + correct + "/" + total + " query=" + correctQueries + "/" + queryCases
                + " notices=" + correctNotices + "/" + noticeCases + " expected_query_without_card=" + missingQuery
                + " calls=" + api.calls + " prompt_min=" + api.min + " prompt_max=" + api.max);
        System.out.println("고정 표본 단회 평가입니다. 일반 한국어 정확도/실측/DB·사건 엔진 결합 검증이 아닙니다.");
        if (correct != total) System.exit(1);
    }

    private static final class Capture implements QueryConversation.Interpreter {
        private final SunmoonChat client; private int calls, min=Integer.MAX_VALUE, max; private String last=""; private final StringBuilder trace = new StringBuilder();
        private final Path reports; private String caseId;
        Capture(SunmoonChat client, Path reports) { this.client=client; this.reports=reports; }
        public String interpret(String text) throws IOException, InterruptedException {
            if (++calls > 24) throw new IOException("고정 평가 호출 한도 초과");
            min=Math.min(min,text.length()); max=Math.max(max,text.length());
            Files.writeString(reports.resolve(caseId + "." + calls + ".prompt.txt"), text, StandardCharsets.UTF_8);
            last=client.complete(text);
            Files.writeString(reports.resolve(caseId + "." + calls + ".response.txt"), last, StandardCharsets.UTF_8);
            trace.append(last).append("\n"); return last;
        }
    }
}
