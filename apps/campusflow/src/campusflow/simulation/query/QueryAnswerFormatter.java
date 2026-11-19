package campusflow.simulation.query;

import campusflow.model.Schedule;

/** 검증된 조회 결과만으로 만드는 화면용 정형 한국어 답변. */
public final class QueryAnswerFormatter {
    /** 단일 시점의 조건과 엔진 근거를 한국어 정형 답변으로 표시한다. */
    public String format(QueryResult result) {
        requireKnownOrigin(result);
        StringBuilder text = new StringBuilder();
        ValidatedQuery query = result.getQuery();
        if (query.getType() == QueryCondition.Type.CURRENT_SUMMARY) {
            text.append("현재 화면 기준 ");
        }
        text.append(query.getDay()).append("요일 ")
                .append(Schedule.formatTime(query.getTimeMinutes()))
                .append(" 시뮬레이션 예측입니다.\n");
        text.append("조회 장소: ").append(query.getPlaceDisplayName()).append('\n');
        appendMetadata(text, result);
        if (query.getTargets().contains(QueryCondition.Target.FLOOR)) {
            appendRows(text, "층", query.getPlaceDisplayName(), result.getFloorRows(), query);
        }
        if (query.getTargets().contains(QueryCondition.Target.STAIR)) {
            appendRows(text, "계단", "", result.getStairRows(), query);
        }
        if (query.getTargets().contains(QueryCondition.Target.WALK)) {
            appendWalkRows(text, result.getWalkRows(), query);
        }
        return text.toString();
    }

    /** 두 시점의 동일 대상 수치와 증감을 함께 표시한다. */
    public String formatComparison(QueryComparisonResult result) {
        requireKnownOrigin(result.getFirst());
        requireKnownOrigin(result.getSecond());
        StringBuilder text = new StringBuilder();
        ValidatedQuery first = result.getFirst().getQuery();
        ValidatedQuery second = result.getSecond().getQuery();
        text.append(first.getDay()).append("요일 ").append(Schedule.formatTime(first.getTimeMinutes()))
                .append("과 ").append(second.getDay()).append("요일 ")
                .append(Schedule.formatTime(second.getTimeMinutes()))
                .append("의 시뮬레이션 예측 비교입니다.\n");
        text.append("조회 장소: ").append(first.getPlaceDisplayName()).append('\n');
        appendMetadata(text, result.getFirst());
        String secondScenario = result.getSecond().getSnapshot().getScenarioLabel();
        if (!scenario(secondScenario).equals(scenario(result.getFirst().getSnapshot().getScenarioLabel()))) {
            text.append("비교 시점 시나리오: ").append(scenario(secondScenario)).append('\n');
        }
        text.append("비교 기준: ").append(metric(first.getMetric())).append('\n');
        if (first.getTargets().contains(QueryCondition.Target.FLOOR)) {
            appendChanges(text, "층", first.getPlaceDisplayName(), result.getFloorRows());
        }
        if (first.getTargets().contains(QueryCondition.Target.STAIR)) {
            appendChanges(text, "계단", "", result.getStairRows());
        }
        if (first.getTargets().contains(QueryCondition.Target.WALK)) {
            appendWalkChanges(text, result.getWalkRows());
        }
        return text.toString();
    }

    /** 용량이 없으면 점유율·혼잡 단계 대신 미정으로 표시한다. */
    private void appendRows(StringBuilder text, String title, String buildingName,
                            java.util.List<QueryEvidenceRow> rows, ValidatedQuery query) {
        if (rows.isEmpty()) {
            appendNoTarget(text, title);
            return;
        }
        text.append(title).append(query.getType() == QueryCondition.Type.CURRENT_SUMMARY
                ? " 선택 결과\n" : " (" + metric(query.getMetric()) + ")\n");
        for (QueryEvidenceRow row : rows) {
            if (row.getRank() > 0) text.append(row.getRank()).append("위 ");
            text.append(prefix(buildingName)).append(row.getDisplayName())
                    .append(" [ID: ").append(row.getTargetId()).append("] — ")
                    .append(row.getCount()).append("명 / ");
            if (row.isRatioAvailable()) {
                text.append(row.getCapacity()).append("명 (")
                        .append(percent(row.getRatio())).append(", ")
                        .append(row.getLevel().getDescription()).append(")\n");
            } else {
                text.append("정원 또는 용량 미정 (점유율 산정 불가");
                if (query.getMetric() == QueryCondition.Metric.OCCUPANCY_RATIO) {
                    text.append("·비율 순위 제외");
                }
                text.append(")\n");
            }
        }
    }

    /** 두 시점의 인원 차이와 산정 가능한 점유율 차이를 출력한다. */
    private void appendChanges(StringBuilder text, String title, String buildingName,
                               java.util.List<QueryComparisonRow> rows) {
        if (rows.isEmpty()) {
            appendNoTarget(text, title);
            return;
        }
        text.append(title).append(" 증감\n");
        for (QueryComparisonRow row : rows) {
            QueryEvidenceRow first = row.getFirst();
            QueryEvidenceRow second = row.getSecond();
            text.append(prefix(buildingName)).append(first.getDisplayName())
                    .append(" [ID: ").append(first.getTargetId()).append("] — ")
                    .append(first.getCount()).append("명 → ").append(second.getCount()).append("명 (")
                    .append(signed(row.getCountDifference())).append("명)");
            if (first.isRatioAvailable() && second.isRatioAvailable()) {
                text.append(", ").append(percent(first.getRatio())).append(" → ")
                        .append(percent(second.getRatio())).append(" (")
                        .append(signedPercent(row.getRatioDifference())).append(")");
            } else {
                text.append(", 용량 미정으로 점유율 산정 불가");
            }
            text.append('\n');
        }
    }

    private String percent(double ratio) {
        return String.format("%.0f%%", ratio * 100.0);
    }

    private String signed(int value) {
        return value > 0 ? "+" + value : String.valueOf(value);
    }

    private String signedPercent(double ratio) {
        String text = String.format("%.0f", ratio * 100.0);
        return (ratio > 0 ? "+" : "") + text + "%p";
    }

    private String prefix(String buildingName) {
        return buildingName.isEmpty() ? "" : buildingName + " ";
    }

    /** 실제 0명인 행과 등록된 조회 대상 자체가 없는 경우를 구분한다. */
    private void appendNoTarget(StringBuilder text, String title) {
        text.append("등록된 ").append(title).append(" 조회 대상이 없습니다.\n");
    }

    /** 보행로 동시 이동과 진입 대기를 별도 단위로 표시한다. */
    private void appendWalkRows(StringBuilder text, java.util.List<QueryEvidenceRow> rows, ValidatedQuery query) {
        if (rows.isEmpty()) {
            appendNoTarget(text, "보행로");
            return;
        }
        text.append(query.getType() == QueryCondition.Type.CURRENT_SUMMARY
                ? "보행로 선택 결과\n" : "보행로 (이동 인원순, 점유율·안전 판정 없음)\n");
        for (QueryEvidenceRow row : rows) {
            if (row.getRank() > 0) text.append(row.getRank()).append("위 ");
            text.append(row.getDisplayName()).append(" [ID: ").append(row.getTargetId()).append("] — ")
                    .append("구간 이동 ").append(row.getCount()).append("명, 진입 대기 ")
                    .append(row.getQueuedTotal()).append("명 (→ ").append(row.getQueuedFrom())
                    .append("명 / ← ").append(row.getQueuedTo()).append("명), ")
                    .append(row.getWalkStatus()).append(" · 시나리오 근거: ")
                    .append(row.getScenarioSource()).append('\n');
        }
    }

    /** 두 시점의 보행로 이동·대기 증감을 각각 계산된 근거로 표시한다. */
    private void appendWalkChanges(StringBuilder text, java.util.List<QueryComparisonRow> rows) {
        if (rows.isEmpty()) {
            appendNoTarget(text, "보행로");
            return;
        }
        text.append("보행로 이동·진입 대기 증감\n");
        for (QueryComparisonRow row : rows) {
            QueryEvidenceRow first = row.getFirst();
            QueryEvidenceRow second = row.getSecond();
            text.append(first.getDisplayName()).append(" [ID: ").append(first.getTargetId())
                    .append("] — 구간 이동 ").append(first.getCount()).append("명 → ")
                    .append(second.getCount()).append("명 (").append(signed(row.getCountDifference()))
                    .append("명), 진입 대기 ").append(first.getQueuedTotal()).append("명 → ")
                    .append(second.getQueuedTotal()).append("명 (")
                    .append(signed(second.getQueuedTotal() - first.getQueuedTotal())).append("명)\n");
        }
    }

    /** 조회 결과가 기록한 출처·시나리오·식별자를 그대로 표시한다. */
    private void appendMetadata(StringBuilder text, QueryResult result) {
        QueryDataContext context = result.getDataContext();
        if (context.getKind() == QueryDataContext.Kind.TEST_FIXTURE) {
            text.append("데이터 구분: 테스트 자료 기반 시뮬레이션\n");
        } else if (context.getKind() == QueryDataContext.Kind.LOCAL_CSV) {
            text.append("데이터 구분: 로컬 프로젝트 CSV 기반 시뮬레이션 (DB 적재본 미확인)\n");
        } else {
            text.append("데이터 구분: DB 기본 입력 기반 시뮬레이션\n")
                    .append("DB 데이터 버전: ").append(context.getDbDatasetId()).append('\n')
                    .append("프로젝트 CSV 설정 버전: ").append(context.getSettingsId()).append('\n');
        }
        text.append("시나리오: ").append(scenario(result.getSnapshot().getScenarioLabel())).append('\n');
        text.append("조회 식별자: ").append(result.getQueryId()).append('\n');
    }

    private String scenario(String label) {
        if (label == null || label.isEmpty()) return "미지정";
        return label.startsWith("시나리오: ") ? label.substring("시나리오: ".length()) : label;
    }

    private String metric(QueryCondition.Metric value) {
        return value == QueryCondition.Metric.COUNT ? "인원순" : "점유율순";
    }

    /** 출처를 확인하지 못한 결과에는 수치 답변을 만들지 않는다. */
    private void requireKnownOrigin(QueryResult result) {
        if (result.getDataContext() == null
                || (result.getDataContext().getKind() != QueryDataContext.Kind.TEST_FIXTURE
                && result.getDataContext().getKind() != QueryDataContext.Kind.LOCAL_CSV)
                || result.getQueryId() == null || result.getQueryId().isEmpty()) {
            throw new IllegalStateException("조회 데이터 출처가 확인되지 않아 답변을 만들 수 없습니다.");
        }
    }
}
