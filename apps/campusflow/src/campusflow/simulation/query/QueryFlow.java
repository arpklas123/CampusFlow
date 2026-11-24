package campusflow.simulation.query;

import campusflow.model.Building;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;

import java.util.ArrayList;
import java.util.List;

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
        String clarification = clarificationMessage(conditionJson);
        if (clarification != null) return new ChatAnswer(clarification, "");
        try {
            QueryCondition condition = applyScreenSelection(parser.parse(conditionJson), screen);
            ValidatedQuery query = validator.validate(condition, screen);
            if (query.getType() == QueryCondition.Type.COMPARE) {
                QueryComparisonResult result = service.compare(query);
                return new ChatAnswer(formatter.summarizeComparison(result),
                        formatter.formatComparison(result), result.getFirst().getQuery(),
                        result.getSecond().getQuery());
            }
            QueryResult result = service.query(query);
            QueryEvidenceRow lead = leadEvidence(result);
            return new ChatAnswer(formatSnapshotSummary(result, lead), formatter.format(result),
                    result.getQuery(), null, lead);
        } catch (IllegalArgumentException invalidCondition) {
            String message = invalidCondition.getMessage();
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
        if (row.isWalk()) {
            return query.getPlaceDisplayName() + " " + row.getDisplayName() + "의 " + time
                    + " 구간 이동 인원은 " + row.getCount() + "명입니다.";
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

        ChatAnswer(String summary, String evidence) {
            this(summary, evidence, null, null);
        }

        ChatAnswer(String summary, String evidence, ValidatedQuery firstQuery, ValidatedQuery secondQuery) {
            this(summary, evidence, firstQuery, secondQuery, null);
        }

        ChatAnswer(String summary, String evidence, ValidatedQuery firstQuery, ValidatedQuery secondQuery,
                   QueryEvidenceRow leadEvidence) {
            this.summary = summary;
            this.evidence = evidence;
            this.firstQuery = firstQuery;
            this.secondQuery = secondQuery;
            this.leadEvidence = leadEvidence;
        }

        public String getSummary() { return summary; }
        public String getEvidence() { return evidence; }
        public ValidatedQuery getFirstQuery() { return firstQuery; }
        public ValidatedQuery getSecondQuery() { return secondQuery; }
        public QueryEvidenceRow getLeadEvidence() { return leadEvidence; }
    }
}
