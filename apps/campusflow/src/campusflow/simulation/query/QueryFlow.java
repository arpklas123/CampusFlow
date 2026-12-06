package campusflow.simulation.query;

import campusflow.model.Building;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** LLM이 반환한 조건 JSON을 기존 조회와 정형 답변에 연결한다. */
public final class QueryFlow {
    private static final String CLARIFICATION_PREFIX = "확인 필요:";
    private static final int MAX_CLARIFICATION_LENGTH = 500;
    private final QueryJsonParser parser = new QueryJsonParser();
    private final QueryAnswerFormatter formatter = new QueryAnswerFormatter();
    private final QueryValidator validator;
    private final QueryService service;

    public QueryFlow(QueryValidator validator, QueryService service) {
        if (validator == null || service == null) {
            throw new IllegalArgumentException("조회 검증기와 서비스가 필요합니다.");
        }
        this.validator = validator;
        this.service = service;
    }

    /** JSON을 검증한 뒤 질의 종류에 맞는 기존 엔진 조회 결과만 답변으로 만든다. */
    public String answer(String conditionJson, QueryScreenContext screen) {
        String clarification = clarificationMessage(conditionJson);
        if (clarification != null) return clarification;
        ValidatedQuery query = validator.validate(parser.parse(conditionJson), screen);
        if (query.getType() == QueryCondition.Type.COMPARE) {
            return formatter.formatComparison(service.compare(query));
        }
        return formatter.format(service.query(query));
    }

    /** JSON·조회 조건 오류를 사용자 확인 안내로 바꾼다. */
    public String answerOrClarify(String conditionJson, QueryScreenContext screen) {
        try {
            return answer(conditionJson, screen);
        } catch (IllegalArgumentException invalidCondition) {
            return "조회 조건을 확인해 주세요: " + invalidCondition.getMessage();
        }
    }

    /** 답변용 한 줄 요약과 접이식 상세 근거를 함께 만든다. */
    public ChatAnswer answerForChat(String conditionJson, QueryScreenContext screen) {
        return answerForChat(conditionJson, screen, null);
    }

    /** 명시된 시간 구간을 검증한 뒤 시뮬레이션의 분별 결과를 요약한다. */
    public ChatAnswer answerFloorRange(QueryPrompt.Prepared prompt) throws InterruptedException {
        QueryQuestion question = prompt.question;
        if (!question.hasFloorRange()) throw new IllegalArgumentException("조회할 시간 구간이 필요합니다.");
        return executeRequest(QueryRequest.range(question.floorRangeStart(), question.floorRangeEnd()),
                null, question, false);
    }

    private ChatAnswer rangeAnswer(ValidatedQuery start, int end) throws InterruptedException {
        QueryService.FloorRange range = service.floorRange(start, end);
        QueryResult peak = range.peak();
        QueryEvidenceRow row = peak.getFloorRows().get(0);
        String window = start.getDay() + "요일 " + Schedule.formatTime(start.getTimeMinutes())
                + "~" + Schedule.formatTime(end);
        String place = start.getPlaceDisplayName() + " " + row.getDisplayName();
        String peakTime = Schedule.formatTime(peak.getQuery().getTimeMinutes());
        String summary;
        if (row.getCount() == 0) {
            summary = window + " 시뮬레이션에서 " + place + "에 재실 인원이 없습니다.";
        } else {
            summary = String.format(Locale.ROOT,
                    "%s 시뮬레이션에서 %s의 평균 재실 인원은 %.1f명, 최대 재실 인원은 %d명(%s)입니다.",
                    window, place, range.average(), row.getCount(), peakTime);
        }
        if (row.isRatioAvailable()) {
            summary += String.format(Locale.ROOT, " 평균 점유율은 %.1f%%, 최대 점유율은 %.1f%%입니다.",
                    range.average() * 100.0 / row.getCapacity(), row.getRatio() * 100.0);
        } else {
            summary += " 정원 정보가 없어 점유율은 계산할 수 없습니다.";
        }
        String evidence = window + " 양 끝 시각을 포함해 1분 간격으로 "
                + (end - start.getTimeMinutes() + 1) + "회 조회했습니다.\n"
                + "최저 재실 인원 " + range.minimum() + "명. 최대 인원이 같은 시각이 여럿이면 첫 시각을 표시합니다.\n"
                + formatter.format(peak);
        return new ChatAnswer(summary, evidence, peak.getQuery(), null, row);
    }

    /** 건물과 시각만 입력한 집계 질문을 조회한다. */
    public ChatAnswer answerShortSnapshot(QueryPrompt.Prepared prompt, QueryScreenContext screen) throws InterruptedException {
        if (!prompt.hasShortSnapshot()) throw new IllegalArgumentException("장소와 시각을 입력해 주세요.");
        QueryQuestion question = prompt.question;
        List<QueryCondition> conditions = question.shortSnapshotConditions(service.getDayStartMinutes(), service.getDayEndMinutes());
        return executeRequest(new QueryRequest(conditions, null), screen, question, false);
    }

    private ChatAnswer seriesAnswer(List<ValidatedQuery> queries, QueryQuestion question) throws InterruptedException {
        boolean comparing = question == null || question.hasMultiTimeComparison();
        boolean showDayPerRow = comparing || question != null && question.hasMultipleWeekdays();
        StringBuilder summary = new StringBuilder();
        QueryEvidenceRow previous = null;
        for (int i = 0; i < queries.size(); i++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            ValidatedQuery query = queries.get(i);
            String time = Schedule.formatTime(query.getTimeMinutes());
            String dayAndTime = query.getDay() + "요일 " + time;
            QueryEvidenceRow row;
            try {
                row = service.query(query).getFloorRows().get(0);
            } catch (IllegalArgumentException invalidTime) {
                throw new IllegalArgumentException(dayAndTime + " · " + invalidTime.getMessage(), invalidTime);
            }
            if (summary.length() == 0) {
                summary.append(query.getPlaceDisplayName()).append(' ').append(row.getDisplayName()).append(" · ");
                if (comparing) summary.append("시뮬레이션 비교 (입력 순서)");
                else if (showDayPerRow) summary.append("시뮬레이션 조회 (입력 순서)");
                else summary.append(query.getDay()).append("요일 시뮬레이션");
            }
            summary.append('\n').append(showDayPerRow ? dayAndTime : time);
            if (question != null && question.wasInterpretedAsAfternoon(i, query.getTimeMinutes())) summary.append(" (오후로 해석)");
            summary.append(" · ").append(row.getCount()).append("명");
            if (row.isRatioAvailable()) {
                summary.append(String.format(Locale.ROOT, " · 점유율 %.1f%%", row.getRatio() * 100.0));
            }
            if (comparing && previous != null) {
                QueryComparisonRow change = new QueryComparisonRow(previous, row);
                summary.append(String.format(Locale.ROOT, " · 직전 표시 시점 대비 %+d명", change.getCountDifference()));
                if (previous.isRatioAvailable() && row.isRatioAvailable()) {
                    summary.append(String.format(Locale.ROOT, ", %+.1f%%p", change.getRatioDifference() * 100.0));
                }
            }
            previous = row;
        }
        return new ChatAnswer(summary.toString(), "");
    }

    /** 앱 채팅은 사용자 문장에서 확인한 조건도 모델 응답과 대조한다. */
    public ChatAnswer answerForChat(String conditionJson, QueryScreenContext screen, QueryPrompt.Prepared prompt) {
        String clarification = clarificationMessage(conditionJson);
        if (clarification != null) return new ChatAnswer(clarification, "");
        try {
            QueryQuestion question = prompt == null ? null : prompt.question;
            QueryRequest request = parser.parseRequest(conditionJson, question != null && question.usesScreenTime());
            return executeRequest(request, screen, question, true);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return new ChatAnswer("시간 구간 조회를 취소했습니다.", "");
        } catch (IllegalArgumentException invalidCondition) {
            String message = invalidCondition.getMessage();
            String question = clarificationMessage(message);
            if (question != null) return new ChatAnswer(question, "");
            if (message != null && message.contains("현재 선택 대상이 필요합니다.")) {
                return new ChatAnswer("먼저 지도에서 건물이나 보행로를 선택해 주세요. "
                        + "선택한 대상의 현재 시뮬레이션 결과를 요약할게요.", "");
            }
            if (message != null && message.contains("보행로는 이동 인원 기준으로만 조회할 수 있습니다.")) {
                return new ChatAnswer("질문을 보행로 이동 인원 조회로 해석했어요. "
                        + "건물 혼잡도를 확인하려면 ‘공학관의 층 혼잡도’처럼 다시 물어봐 주세요.", "");
            }
            return new ChatAnswer("조회 조건을 확인해 주세요: " + message, "");
        }
    }

    /** LLM 중심 해석 경로: 문장 재해석 없이 실행 계약과 등록값을 검증한다. */
    String semanticTimeWindow() {
        return "{\"start\":" + campusflow.io.Json.quote(Schedule.formatTime(service.getDayStartMinutes()))
                + ",\"end\":" + campusflow.io.Json.quote(Schedule.formatTime(service.getDayEndMinutes())) + "}";
    }

    ValidatedQuery validateSemantic(QueryCondition condition, QueryScreenContext screen) {
        return validateCondition(condition, screen);
    }

    ChatAnswer answerSemantic(QueryRequest request, QueryScreenContext screen) throws InterruptedException {
        return executeRequest(request, screen, null, false);
    }

    RouteComparisonRequest validateRoute(RouteComparisonRequest request) { return service.validateRoute(request); }
    Floor resolveRouteFloor(Building building,String floor) { return validator.resolveFloor(building,floor); }
    private ChatAnswer routeAnswer(RouteComparisonRequest request) {
        RouteComparisonResult result=service.compareRoute(request);
        String json="{\"query_type\":\"floor_snapshot\",\"building_id\":"+campusflow.io.Json.quote(request.building().getId())
                +",\"floor\":"+campusflow.io.Json.quote(request.destination().getLabel())+",\"day\":"+campusflow.io.Json.quote(request.day())
                +",\"time\":"+campusflow.io.Json.quote(Schedule.formatTime(request.departureMinute()))+",\"targets\":[\"floor\"],\"metric\":\"count\"}";
        ValidatedQuery navigation=validator.validate(parser.parse(json),null);
        String detail=formatter.formatRoute(result);
        String assumptions=formatter.routeAssumptions(result);
        return new ChatAnswer(formatter.summarizeRoute(result,navigation.getPlaceDisplayName()),detail+"\n"+assumptions,navigation,null,null,detail,List.of(),assumptions);
    }

    CampusReadRequest validateRead(CampusReadRequest view) { return service.validateRead(view); }
    Building resolveReadPlace(String text) { return validator.resolveBuilding(text); }
    campusflow.model.Elevator resolveReadCar(String id) { return service.resolveReadCar(id); }

    private ChatAnswer readAnswer(CampusReadRequest view) {
        CampusReadResult result = service.read(view);
        List<SnapshotSection> sections = result.rows().isEmpty() ? List.of() : List.of(new SnapshotSection(result.subject(), result.rows()));
        return new ChatAnswer(result.summary(), result.detail(), result.navigation(), null,
                result.rows().isEmpty() ? null : result.rows().get(0), result.detail(), sections);
    }

    List<String> semanticBuildings() { return validator.semanticBuildings(); }

    private ChatAnswer buildingRankAnswer(List<ValidatedQuery> queries, String metricText) {
        QueryCondition.Metric metric;
        if ("count".equals(metricText)) metric = QueryCondition.Metric.COUNT;
        else if ("occupancy_ratio".equals(metricText)) metric = QueryCondition.Metric.OCCUPANCY_RATIO;
        else throw new IllegalArgumentException("건물 순위 지표를 확인해 주세요.");
        QueryService.BuildingRank result = service.rankBuildings(queries, metric);
        boolean hasPeople = false;
        for (QueryEvidenceRow row : result.rows()) if (row.getCount() > 0) hasPeople = true;
        if (!hasPeople) return new ChatAnswer("해당 시점 등록 강의동의 재실 인원이 모두 0명입니다.", "");
        List<QueryEvidenceRow> leaders = new ArrayList<QueryEvidenceRow>();
        for (QueryEvidenceRow row : result.rows()) if (row.getRank() == 1
                && (metric == QueryCondition.Metric.COUNT ? row.getCount() > 0 : row.isRatioAvailable())) leaders.add(row);
        if (leaders.isEmpty()) return new ChatAnswer("해당 시점 등록 강의동의 재실 인원이 모두 0명이거나 비교할 점유율이 없습니다.", "");
        QueryEvidenceRow lead = leaders.get(0);
        ValidatedQuery destination = null;
        for (ValidatedQuery q : queries) if (q.getBuilding().getId().equals(lead.getTargetId())) { destination = q; break; }
        StringBuilder summary = new StringBuilder(destination.getDay()).append("요일 ")
                .append(Schedule.formatTime(destination.getTimeMinutes())).append(" 기준 등록 강의동 중 ")
                .append(metric == QueryCondition.Metric.COUNT ? "재실 인원이 가장 많은 건물은 " : "점유율이 가장 높은 건물은 ");
        for (int i = 0; i < leaders.size(); i++) {
            if (i > 0) summary.append(", ");
            QueryEvidenceRow row = leaders.get(i);
            summary.append(row.getDisplayName()).append(" (").append(row.getCount()).append("명");
            if (row.isRatioAvailable()) summary.append(String.format(Locale.ROOT, ", %.1f%%", row.getRatio() * 100));
            summary.append(')');
        }
        summary.append(leaders.size() > 1 ? "입니다. 공동 1위입니다." : "입니다.");
        summary.append(" 건물 소속 층의 재실 인원을 비교한 시뮬레이션 결과입니다.");
        return new ChatAnswer(summary.toString(), "등록 강의동 " + queries.size() + "개를 같은 시점으로 비교했습니다.",
                destination, null, lead, "", List.of(new SnapshotSection(QueryCondition.Target.FLOOR, leaders)));
    }

    ChatAnswer answerContext(QueryCondition condition, QueryScreenContext screen) {
        return singleAnswer(validateCondition(condition, screen));
    }

    private ChatAnswer executeRequest(QueryRequest request, QueryScreenContext screen, QueryQuestion question,
                                      boolean fromModel) throws InterruptedException {
        if (request.route() != null) return routeAnswer(request.route());
        if (request.view() != null) return readAnswer(request.view());
        List<ValidatedQuery> queries = new ArrayList<ValidatedQuery>();
        for (QueryCondition condition : request.conditions()) {
            queries.add(validateCondition(condition, screen));
        }
        ValidatedQuery first = queries.get(0);
        if (fromModel) {
            if (question == null) {
                if (request.endMinute() != null) throw new IllegalArgumentException("질문에서 조회할 구간을 지정해 주세요.");
            } else if (question.hasFloorRange() || request.endMinute() != null) {
                question.verifyRange(validator, first, request.endMinute());
            } else {
                question.verify(validator, first, screen);
            }
        }
        if (request.buildingRanking()) return buildingRankAnswer(queries, request.rankingMetric());
        if (request.endMinute() != null) return rangeAnswer(first, request.endMinute());
        if (queries.size() > 1) return seriesAnswer(queries, question);
        return singleAnswer(first);
    }

    private ValidatedQuery validateCondition(QueryCondition condition, QueryScreenContext screen) {
        return validator.validate(applyScreenSelection(condition, screen), screen);
    }

    private ChatAnswer singleAnswer(ValidatedQuery query) {
        if (query.getType() == QueryCondition.Type.COMPARE) {
            QueryComparisonResult result = service.compare(query);
            return new ChatAnswer(formatter.summarizeComparison(result),
                    formatter.formatComparison(result), result.getFirst().getQuery(),
                    result.getSecond().getQuery(), null, formatter.comparisonValues(result));
        }
        return snapshotAnswer(query);
    }

    private ChatAnswer snapshotAnswer(ValidatedQuery query) {
        QueryResult result = service.query(query);
        boolean emptyRank = isEmptyRank(result);
        QueryEvidenceRow lead = emptyRank ? null : leadEvidence(result);
        String summary = emptyRank ? emptyRankSummary(query) : formatSnapshotSummary(result, lead);
        return new ChatAnswer(summary, formatter.format(result), result.getQuery(), null, lead, "", snapshotSections(result));
    }

    private boolean isEmptyRank(QueryResult result) {
        return result.getQuery().getType() == QueryCondition.Type.SNAPSHOT_RANK
                && (!result.getFloorRows().isEmpty() || !result.getStairRows().isEmpty() || !result.getWalkRows().isEmpty())
                && !QueryAnswerFormatter.hasPeople(result.getFloorRows())
                && !QueryAnswerFormatter.hasPeople(result.getStairRows())
                && !QueryAnswerFormatter.hasPeople(result.getWalkRows());
    }

    private List<SnapshotSection> snapshotSections(QueryResult result) {
        List<SnapshotSection> sections = new ArrayList<SnapshotSection>();
        for (QueryCondition.Target target : result.getQuery().getTargets()) {
            List<QueryEvidenceRow> rows = switch (target) {
                case FLOOR -> result.getFloorRows();
                case STAIR -> result.getStairRows();
                case WALK -> result.getWalkRows();
            };
            if (result.getQuery().getType() == QueryCondition.Type.SNAPSHOT_RANK) {
                List<QueryEvidenceRow> visible = new ArrayList<QueryEvidenceRow>();
                for (QueryEvidenceRow row : rows) {
                    boolean active = row.getCount() > 0 || row.getQueuedTotal() > 0;
                    if (active && (row.isWalk() || row.getRank() == 1 || row.getRank() == 0 && visible.isEmpty())) {
                        visible.add(row);
                    }
                }
                rows = visible;
            }
            sections.add(new SnapshotSection(target, rows));
        }
        return sections;
    }

    /** 단일 시점에서 요청한 대상과 답변 카드에 표시할 수치. */
    public record SnapshotSection(QueryCondition.Target target, List<QueryEvidenceRow> rows) {
        public SnapshotSection { rows = List.copyOf(rows); }
    }

    private String emptyRankSummary(ValidatedQuery query) {
        String population = query.getTargets().equals(java.util.Collections.singletonList(QueryCondition.Target.FLOOR))
                ? "재실 인원" : "조회 대상에 집계된 인원";
        return query.getDay() + "요일 " + Schedule.formatTime(query.getTimeMinutes()) + " 기준 "
                + query.getPlaceDisplayName() + "에 " + population + "이 없습니다.";
    }

    /** 모델이 JSON 대신 반환한 확인 요청은 조회 오류로 취급하지 않고 사용자에게 전달한다. */
    private String clarificationMessage(String response) {
        if (response == null) return null;
        String trimmed = response.trim();
        if (!trimmed.startsWith(CLARIFICATION_PREFIX)) return null;
        String question = trimmed.substring(CLARIFICATION_PREFIX.length()).trim();
        if (question.isEmpty() || question.length() > MAX_CLARIFICATION_LENGTH) {
            return "조회 조건을 조금 더 구체적으로 알려주세요.";
        }
        return "확인해 주세요: " + question;
    }

    /** 현재 선택 요약의 대상은 LLM 추측 대신 실제 화면에서 고른 객체로 정한다. */
    private QueryCondition applyScreenSelection(QueryCondition condition, QueryScreenContext screen) {
        if (condition.getType() != QueryCondition.Type.CURRENT_SUMMARY || screen == null) return condition;
        List<QueryCondition.Target> targets = new ArrayList<QueryCondition.Target>();
        QueryCondition.Metric metric = condition.getMetric();
        Building building = screen.getSelectedBuilding();
        Floor floor = screen.getSelectedFloor();
        Link link = screen.getSelectedLink();
        if (building != null || floor != null) {
            targets.add(QueryCondition.Target.FLOOR);
        } else if (link != null && link.getType() == LinkType.STAIR) {
            targets.add(QueryCondition.Target.STAIR);
        } else if (link != null && link.getType() == LinkType.WALK) {
            targets.add(QueryCondition.Target.WALK);
            metric = QueryCondition.Metric.COUNT;
        } else {
            return condition;
        }
        return new QueryCondition(condition.getType(), condition.getDay(), condition.getTimeMinutes(),
                condition.usesScreenTime(), condition.getComparisonDay(), condition.getComparisonTimeMinutes(),
                condition.usesComparisonScreenTime(), condition.getPlaceText(), targets, metric);
    }

    private QueryEvidenceRow leadEvidence(QueryResult result) {
        ValidatedQuery query = result.getQuery();
        if (query.getType() == QueryCondition.Type.CURRENT_SUMMARY
                && query.getSelectedFloor() == null && query.getSelectedLink() == null
                && !result.getFloorRows().isEmpty()) {
            return bestBuildingRow(result);
        }
        if (!result.getFloorRows().isEmpty()) return result.getFloorRows().get(0);
        if (!result.getStairRows().isEmpty()) return result.getStairRows().get(0);
        if (!result.getWalkRows().isEmpty()) return result.getWalkRows().get(0);
        return null;
    }

    /** 단일 조회는 대표 근거의 결과를 짧은 답변으로 보여준다. */
    private String formatSnapshotSummary(QueryResult result, QueryEvidenceRow row) {
        ValidatedQuery query = result.getQuery();
        if (query.getType() == QueryCondition.Type.CURRENT_SUMMARY
                && query.getSelectedFloor() == null && query.getSelectedLink() == null
                && !result.getFloorRows().isEmpty()) {
            return summarizeSelectedBuilding(query, row);
        }
        String time = query.getDay() + "요일 " + Schedule.formatTime(query.getTimeMinutes());
        if (row == null) return query.getPlaceDisplayName() + "의 " + time + " 조회 결과가 없습니다.";
        if (query.getType() == QueryCondition.Type.BUILDING_COUNT) {
            String headcount = time + " 기준 " + query.getPlaceDisplayName() + " 전체 재실 인원은 " + row.getCount() + "명입니다.";
            if (!row.isRatioAvailable()) return headcount + " 정원 정보가 없어 점유율은 계산할 수 없습니다.";
            return headcount + String.format(Locale.ROOT, " 점유율은 %.1f%%입니다.", row.getRatio() * 100.0);
        }
        if (row.isWalk()) {
            return query.getPlaceDisplayName() + " " + row.getDisplayName() + "의 " + time
                    + " 구간 이동 인원은 " + row.getCount() + "명, 진입 대기는 " + row.getQueuedTotal()
                    + "명(시작점 " + row.getQueuedFrom() + "명, 끝점 " + row.getQueuedTo() + "명)입니다.";
        }
        String summary = query.getPlaceDisplayName() + " " + row.getDisplayName() + "은 " + time
                + "에 " + row.getCount() + "명입니다";
        if (row.isRatioAvailable()) {
            summary += " (점유율 " + String.format(java.util.Locale.ROOT, "%.1f", row.getRatio() * 100.0) + "%).";
        } else {
            summary += " (정원 정보가 없어 점유율은 계산할 수 없습니다).";
        }
        if (query.getType() == QueryCondition.Type.SNAPSHOT_RANK) {
            String ranking;
            if (query.getMetric() == QueryCondition.Metric.COUNT) {
                ranking = "인원이 가장 많습니다";
            } else if (row.isRatioAvailable()) {
                ranking = "점유율이 가장 높습니다";
            } else {
                ranking = "정원 정보가 없어 점유율을 계산할 수 없습니다";
            }
            String details = " (" + row.getCount() + "명";
            if (row.isRatioAvailable()) {
                details += ", 점유율 "
                        + String.format(java.util.Locale.ROOT, "%.1f", row.getRatio() * 100.0) + "%";
            } else if (query.getMetric() == QueryCondition.Metric.COUNT) {
                details += ", 정원 정보가 없어 점유율은 계산할 수 없습니다";
            }
            return query.getPlaceDisplayName() + " " + row.getDisplayName() + "은 " + time
                    + "에 " + ranking + details + ").";
        }
        return summary;
    }

    /** 건물 선택에서 질문의 인원·점유율 기준 최고 층을 고른다. */
    private QueryEvidenceRow bestBuildingRow(QueryResult result) {
        ValidatedQuery query = result.getQuery();
        QueryEvidenceRow best = null;
        for (QueryEvidenceRow row : result.getFloorRows()) {
            if (best == null) {
                best = row;
            } else if (query.getMetric() == QueryCondition.Metric.COUNT
                    && row.getCount() > best.getCount()) {
                best = row;
            } else if (query.getMetric() == QueryCondition.Metric.OCCUPANCY_RATIO
                    && row.isRatioAvailable()
                    && (!best.isRatioAvailable() || row.getRatio() > best.getRatio())) {
                best = row;
            }
        }
        return best;
    }

    private String summarizeSelectedBuilding(ValidatedQuery query, QueryEvidenceRow best) {
        String time = query.getDay() + "요일 " + Schedule.formatTime(query.getTimeMinutes());
        if (best == null || (query.getMetric() == QueryCondition.Metric.OCCUPANCY_RATIO
                && !best.isRatioAvailable())) {
            return query.getPlaceDisplayName() + "은 " + time
                    + "에 층 정원 자료가 없어 점유율을 계산할 수 없습니다.";
        }
        String basis = query.getMetric() == QueryCondition.Metric.COUNT ? "인원이 가장 많은 층" : "점유율이 가장 높은 층";
        String summary = "화면에서 선택한 " + query.getPlaceDisplayName() + "의 " + time + " 기준 "
                + basis + "은 " + best.getDisplayName() + "입니다 (" + best.getCount() + "명";
        if (best.isRatioAvailable()) {
            summary += ", 점유율 "
                    + String.format(java.util.Locale.ROOT, "%.1f", best.getRatio() * 100.0) + "%";
        }
        return summary + ").";
    }

    /** 채팅에 표시할 짧은 답변과 근거 원문을 구분해 보관한다. */
    public static final class ChatAnswer {
        private final String summary;
        private final String evidence;
        private final ValidatedQuery firstQuery;
        private final ValidatedQuery secondQuery;
        private final QueryEvidenceRow leadEvidence;
        private final String comparisonValues;
        private final List<SnapshotSection> snapshotSections;
        private final String details;

        ChatAnswer(String summary, String evidence) {
            this(summary, evidence, null, null);
        }

        ChatAnswer(String summary, String evidence, ValidatedQuery firstQuery, ValidatedQuery secondQuery) {
            this(summary, evidence, firstQuery, secondQuery, null);
        }

        ChatAnswer(String summary, String evidence, ValidatedQuery firstQuery, ValidatedQuery secondQuery,
                   QueryEvidenceRow leadEvidence) {
            this(summary, evidence, firstQuery, secondQuery, leadEvidence, "");
        }

        private ChatAnswer(String summary, String evidence, ValidatedQuery firstQuery, ValidatedQuery secondQuery,
                           QueryEvidenceRow leadEvidence, String comparisonValues) {
            this(summary, evidence, firstQuery, secondQuery, leadEvidence, comparisonValues,
                    leadEvidence == null ? List.of() : List.of(new SnapshotSection(QueryCondition.Target.FLOOR, List.of(leadEvidence))));
        }

        private ChatAnswer(String summary, String evidence, ValidatedQuery firstQuery, ValidatedQuery secondQuery,
                           QueryEvidenceRow leadEvidence, String comparisonValues, List<SnapshotSection> snapshotSections) {
            this(summary,evidence,firstQuery,secondQuery,leadEvidence,comparisonValues,snapshotSections,"");
        }
        private ChatAnswer(String summary,String evidence,ValidatedQuery firstQuery,ValidatedQuery secondQuery,
                           QueryEvidenceRow leadEvidence,String comparisonValues,List<SnapshotSection> snapshotSections,String details) {
            this.details=details;
            this.summary = summary;
            this.evidence = evidence;
            this.firstQuery = firstQuery;
            this.secondQuery = secondQuery;
            this.leadEvidence = leadEvidence;
            this.comparisonValues = comparisonValues;
            this.snapshotSections = List.copyOf(snapshotSections);
        }

        public String getSummary() { return summary; }

        ChatAnswer withContext(String context) {
            return new ChatAnswer(context + "\n" + summary, evidence, firstQuery, secondQuery, leadEvidence,
                    comparisonValues, snapshotSections,details);
        }
        public String getEvidence() { return evidence; }
        public String getDetails() { return details; }
        public ValidatedQuery getFirstQuery() { return firstQuery; }
        public ValidatedQuery getSecondQuery() { return secondQuery; }
        public QueryEvidenceRow getLeadEvidence() { return leadEvidence; }
        public String getComparisonValues() { return comparisonValues; }
        public List<SnapshotSection> getSnapshotSections() { return snapshotSections; }
    }
}
