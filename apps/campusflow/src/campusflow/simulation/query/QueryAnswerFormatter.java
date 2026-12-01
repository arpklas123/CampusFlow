package campusflow.simulation.query;

import campusflow.model.Schedule;

import java.util.ArrayList;
import java.util.List;

/** 검증된 조회 결과만으로 만드는 화면용 정형 한국어 답변. */
public final class QueryAnswerFormatter {
    String summarizeRoute(RouteComparisonResult result, String placeDisplayName) {
        RouteComparisonRequest r=result.request();
        String heading=r.day()+"요일 "+campusflow.model.Schedule.formatTime(r.departureMinute())+" 출발 · "+placeDisplayName+" "+r.origin().getDisplayLabel()+" → "+r.destination().getDisplayLabel()+". ";
        if(r.origin()==r.destination())return heading+"같은 층이므로 층간 이동이 필요 없습니다.";
        if(r.answer()!=RouteComparisonRequest.Answer.COMPARE) {
            if(result.elevatorSeconds()==null)return heading+"승강기 예상 시간은 미정입니다.";
            return heading+switch(r.answer()) {
                case WAIT -> "승강기 예상 대기시간은 "+seconds(result.waitingSeconds())+"입니다. 시뮬레이션 예측입니다.";
                case ARRIVAL -> "승강기"+arrival(r,result.elevatorSeconds())+"입니다. 시뮬레이션 예측입니다.";
                case TRAVEL -> "승강기 예상 소요시간은 "+seconds(result.elevatorSeconds())+"입니다. 시뮬레이션 예측입니다.";
                default -> throw new IllegalArgumentException();
            };
        }
        if(result.stairSeconds()==null || result.elevatorSeconds()==null)return heading+"일부 경로의 예상 시간이 미정이어서 어느 수단이 빠른지 확정할 수 없습니다.";
        double difference=result.elevatorSeconds()-result.stairSeconds();
        return heading+"예상 소요시간은 계단 "+seconds(result.stairSeconds())+", 승강기 "+seconds(result.elevatorSeconds())+"입니다. "
                +(Math.abs(difference)<0.05?"시간 기준으로 비슷합니다.":(difference>0?"계단이":"승강기가")+" 약 "+seconds(Math.abs(difference))+" 빠릅니다.")
                +" 시뮬레이션 시간 기준 비교입니다.";
    }
    String formatRoute(RouteComparisonResult result) {
        RouteComparisonRequest r=result.request();
        if(r.origin()==r.destination())return "같은 층이므로 층간 이동이 필요 없습니다. 교실까지의 층내 이동은 이 비교에 포함하지 않습니다.";
        if(r.answer()!=RouteComparisonRequest.Answer.COMPARE) {
            if(result.elevatorSeconds()==null)return result.elevatorReason();
            return switch(r.answer()) {
                case WAIT -> "예상 대기 "+seconds(result.waitingSeconds());
                case ARRIVAL -> "승강기"+arrival(r,result.elevatorSeconds());
                case TRAVEL -> "승강기 "+seconds(result.elevatorSeconds())+" (대기 "+seconds(result.waitingSeconds())+")";
                default -> throw new IllegalArgumentException();
            };
        }
        StringBuilder out=new StringBuilder("계단: ").append(result.stairSeconds()==null?"미정 · "+result.stairReason():seconds(result.stairSeconds()));
        if(result.stairSeconds()!=null)out.append(arrival(r,result.stairSeconds()));
        out.append("\n승강기: ");
        if(result.elevatorSeconds()==null)out.append("미정 · ").append(result.elevatorReason());
        else {
            out.append(seconds(result.elevatorSeconds())).append(" (대기 ").append(seconds(result.waitingSeconds())).append(")")
                    .append(arrival(r,result.elevatorSeconds()));
        }
        return out.toString();
    }
    String routeAssumptions(RouteComparisonResult result) {
        RouteComparisonRequest r=result.request();
        if(r.origin()==r.destination())return "";
        StringBuilder out=new StringBuilder();
        if(result.elevatorSeconds()!=null)out.append("승강기 호기 ").append(result.elevatorId()).append(" · 탑승 시작~하차 완료 ")
                .append(seconds(result.ridingSeconds())).append('\n');
        if(r.answer()==RouteComparisonRequest.Answer.COMPARE)out.append("\n계단은 등록 등가 거리 / 보행속도 ").append(String.format(java.util.Locale.ROOT,"%.2f",RouteComparisonService.WALKING_SPEED))
                .append("m/s 기준입니다. 개인 체력·피로, 계단 혼잡 지연, 승강장까지 별도 접근 거리는 반영하지 않습니다.");
        if(result.eventMode())out.append("\n승강기는 출발 시점에 알려진 호기 상태·대기열만 복제한 가상 1인 예측입니다. 미래 신규 호출은 제외하고 미탑승 목적층 ")
                .append(result.unknownDestinations()).append("건은 호출 방향 끝층으로 근사합니다. 실제 도착을 보장하지 않습니다.");
        else out.append("\n승강기는 등록 평균 대기·주행·문 시간의 고정 시나리오이며 현재 대기열 기반 예측이 아닙니다.");
        if(r.answer()==RouteComparisonRequest.Answer.COMPARE)out.append("\n같은 건물 안의 계단 경로와 양쪽 층에 정차하는 직통 승강기를 비교합니다. 환승·건물 간 경로는 제외합니다.");
        return out.toString();
    }
    private static String seconds(double seconds) { return String.format(java.util.Locale.ROOT,"%.1f초",seconds); }
    private static String arrival(RouteComparisonRequest r,double duration) {
        long value=(long)Math.ceil(r.departureMinute()*60.0+duration);
        String clock=String.format(java.util.Locale.ROOT,"%02d:%02d:%02d",value%86400/3600,value%3600/60,value%60);
        String text=" · 예상 도착 "+(value>=86400?"다음 날 ":"")+clock;
        if(r.deadlineMinute()!=null) {
            double slack=r.deadlineMinute()*60.0-r.departureMinute()*60.0-duration;
            text+=" · 도착 기한 "+campusflow.model.Schedule.formatTime(r.deadlineMinute())+" 대비 "+seconds(Math.abs(slack))+(slack>=0?" 여유":" 초과");
        }
        return text;
    }

    /** 비교 결과의 방향만 짧게 요약한다. 정확한 수치와 출처는 별도 근거로 제공한다. */
    public String summarizeComparison(QueryComparisonResult result) {
        ValidatedQuery first = result.getFirst().getQuery();
        ValidatedQuery second = result.getSecond().getQuery();
        String firstTime = first.getDay() + "요일 " + Schedule.formatTime(first.getTimeMinutes());
        String secondTime = second.getDay() + "요일 " + Schedule.formatTime(second.getTimeMinutes());
        List<QueryComparisonRow> rows = new ArrayList<QueryComparisonRow>();
        if (first.getTargets().contains(QueryCondition.Target.FLOOR)) rows.addAll(result.getFloorRows());
        if (first.getTargets().contains(QueryCondition.Target.STAIR)) rows.addAll(result.getStairRows());
        if (first.getTargets().contains(QueryCondition.Target.WALK)) rows.addAll(result.getWalkRows());
        if (rows.isEmpty()) return first.getPlaceDisplayName() + "에는 비교할 조회 대상이 없습니다.";

        boolean hasWalk = first.getTargets().contains(QueryCondition.Target.WALK);
        boolean hasNonWalk = first.getTargets().contains(QueryCondition.Target.FLOOR)
                || first.getTargets().contains(QueryCondition.Target.STAIR);
        if (hasWalk && !hasNonWalk) {
            return summarizeWalkChanges(first.getPlaceDisplayName(), firstTime, secondTime, result.getWalkRows());
        }

        int increased = 0;
        int decreased = 0;
        int unchanged = 0;
        int unavailable = 0;
        String changedTarget = "";
        for (QueryComparisonRow row : rows) {
            int direction;
            if (row.getFirst().isWalk() || first.getMetric() == QueryCondition.Metric.COUNT) {
                direction = Integer.compare(row.getCountDifference(), 0);
            } else if (!row.getFirst().isRatioAvailable() || !row.getSecond().isRatioAvailable()) {
                unavailable++;
                continue;
            } else {
                double difference = row.getRatioDifference();
                direction = Math.abs(difference) < 0.0005 ? 0 : difference > 0 ? 1 : -1;
            }
            if (direction > 0) increased++;
            else if (direction < 0) decreased++;
            else unchanged++;
            if (direction != 0) changedTarget = row.getFirst().getDisplayName();
        }

        int compared = increased + decreased + unchanged;
        boolean walkChanged = hasWalkChange(result.getWalkRows());
        String place = first.getSelectedFloor() == null ? first.getPlaceDisplayName()
                : first.getPlaceDisplayName() + " " + first.getSelectedFloor().getDisplayLabel();
        if (compared == 0 && unavailable > 0 && !walkChanged) {
            return place + "은 정원 정보가 없어 " + firstTime + "과 "
                    + secondTime + "의 점유율을 비교할 수 없습니다.";
        }
        if ((compared == 0 || (increased == 0 && decreased == 0)) && !walkChanged) {
            if (unavailable > 0) {
                return place + "은 확인 가능한 대상에서 변화가 없었습니다. "
                        + "정원 미정 대상 " + unavailable + "곳은 점유율을 비교할 수 없습니다.";
            }
            return place + "은 " + firstTime + "과 " + secondTime
                    + " 사이에 비교 기준상 변화가 없었습니다.";
        }
        if (hasWalk && hasNonWalk) {
            String summary = first.getPlaceDisplayName() + "은 " + firstTime + "과 " + secondTime + " 비교에서 ";
            if (increased > 0 || decreased > 0) {
                if (increased > 0 && decreased == 0) summary += "증가한 대상 " + increased + "곳입니다.";
                else if (decreased > 0 && increased == 0) summary += "감소한 대상 " + decreased + "곳입니다.";
                else summary += "증가한 대상 " + increased + "곳, 감소한 대상 " + decreased + "곳입니다.";
            }
            String walkSummary = summarizeWalkChanges(first.getPlaceDisplayName(), firstTime, secondTime,
                    result.getWalkRows());
            return (increased > 0 || decreased > 0 ? summary + " " : "") + walkSummary;
        }
        String basis = first.getTargets().contains(QueryCondition.Target.WALK)
                ? "보행로 이동 인원" : first.getMetric() == QueryCondition.Metric.COUNT ? "인원" : "점유율";
        String increasedPhrase = "보행로 이동 인원".equals(basis) ? "구간 이동 인원이 늘었습니다."
                : "인원".equals(basis) ? "인원이 더 많았습니다." : "점유율이 더 높았습니다.";
        String decreasedPhrase = "보행로 이동 인원".equals(basis) ? "구간 이동 인원이 줄었습니다."
                : "인원".equals(basis) ? "인원이 더 적었습니다." : "점유율이 더 낮았습니다.";
        String increasedNoun = "보행로 이동 인원".equals(basis) ? "이동 인원이 늘어난"
                : "인원".equals(basis) ? "인원이 늘어난" : "점유율이 높아진";
        String decreasedNoun = "보행로 이동 인원".equals(basis) ? "이동 인원이 줄어든"
                : "인원".equals(basis) ? "인원이 줄어든" : "점유율이 낮아진";
        int changed = increased + decreased;
        if (increased > 0 && decreased == 0) {
            if (changed == 1) {
                return appendUnavailable(first.getPlaceDisplayName() + " " + changedTarget + "은 " + secondTime
                        + "에 " + firstTime + "보다 " + increasedPhrase, unavailable);
            }
            return appendUnavailable(first.getPlaceDisplayName() + "은 " + secondTime + "에 " + firstTime
                    + "보다 " + increasedNoun + " 대상이 " + increased + "곳입니다.", unavailable);
        }
        if (decreased > 0 && increased == 0) {
            if (changed == 1) {
                return appendUnavailable(first.getPlaceDisplayName() + " " + changedTarget + "은 " + secondTime
                        + "에 " + firstTime + "보다 " + decreasedPhrase, unavailable);
            }
            return appendUnavailable(first.getPlaceDisplayName() + "은 " + secondTime + "에 " + firstTime
                    + "보다 " + decreasedNoun + " 대상이 " + decreased + "곳입니다.", unavailable);
        }
        return appendUnavailable(first.getPlaceDisplayName() + "은 " + firstTime + "과 " + secondTime
                + " 사이에 " + increasedNoun + " 대상 " + increased + "곳, "
                + decreasedNoun + " 대상 " + decreased + "곳입니다.", unavailable);
    }

    private String appendUnavailable(String summary, int unavailable) {
        return unavailable == 0 ? summary : summary + " 정원 미정 대상 " + unavailable
                + "곳은 점유율을 비교할 수 없습니다.";
    }

    /** 보행로 폴백은 구간 이동 인원과 진입 대기 인원을 각각 비교해 요약한다. */
    private String summarizeWalkChanges(String place, String firstTime, String secondTime,
                                        List<QueryComparisonRow> rows) {
        int movementIncreased = 0;
        int movementDecreased = 0;
        int queueIncreased = 0;
        int queueDecreased = 0;
        for (QueryComparisonRow row : rows) {
            int movement = row.getCountDifference();
            int queue = row.getSecond().getQueuedTotal() - row.getFirst().getQueuedTotal();
            if (movement > 0) movementIncreased++;
            else if (movement < 0) movementDecreased++;
            if (queue > 0) queueIncreased++;
            else if (queue < 0) queueDecreased++;
        }
        if (movementIncreased + movementDecreased + queueIncreased + queueDecreased == 0) {
            return place + "은 " + firstTime + "과 " + secondTime + " 사이에 보행로 변화가 없었습니다.";
        }
        StringBuilder summary = new StringBuilder(place).append("은 ").append(firstTime)
                .append("과 ").append(secondTime).append(" 비교에서 ");
        boolean hasPrevious = false;
        if (movementIncreased + movementDecreased > 0) {
            summary.append("구간 이동 인원은 ")
                    .append(walkDirectionCounts(movementIncreased, movementDecreased));
            hasPrevious = true;
        }
        if (queueIncreased + queueDecreased > 0) {
            if (hasPrevious) summary.append(", ");
            summary.append("진입 대기는 ").append(walkDirectionCounts(queueIncreased, queueDecreased));
        }
        return summary.append(".").toString();
    }

    private String walkDirectionCounts(int increased, int decreased) {
        if (increased > 0 && decreased == 0) return "늘어난 구간 " + increased + "곳";
        if (decreased > 0 && increased == 0) return "줄어든 구간 " + decreased + "곳";
        return "늘어난 구간 " + increased + "곳, 줄어든 구간 " + decreased + "곳";
    }

    private boolean hasWalkChange(List<QueryComparisonRow> rows) {
        for (QueryComparisonRow row : rows) {
            if (row.getFirst().getCount() != row.getSecond().getCount()
                    || row.getFirst().getQueuedTotal() != row.getSecond().getQueuedTotal()) return true;
        }
        return false;
    }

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
            String title = query.getType() == QueryCondition.Type.BUILDING_COUNT ? "건물 전체 재실" : "층";
            appendRows(text, title, query.getPlaceDisplayName(), result.getFloorRows(), query);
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
        appendComparisonValues(text, result, true);
        return text.toString();
    }

    /** 채팅 답변에 표시할 시점별 수치와 증감을 구성한다. */
    String comparisonValues(QueryComparisonResult result) {
        StringBuilder text = new StringBuilder();
        appendComparisonValues(text, result, false);
        return text.toString().stripTrailing();
    }

    private void appendComparisonValues(StringBuilder text, QueryComparisonResult result, boolean includeId) {
        ValidatedQuery first = result.getFirst().getQuery();
        if (first.getTargets().contains(QueryCondition.Target.FLOOR)) {
            appendChanges(text, "층", first.getPlaceDisplayName(), result.getFloorRows(), first.getMetric(), includeId);
        }
        if (first.getTargets().contains(QueryCondition.Target.STAIR)) {
            appendChanges(text, "계단", "", result.getStairRows(), first.getMetric(), includeId);
        }
        if (first.getTargets().contains(QueryCondition.Target.WALK)) {
            appendWalkChanges(text, result.getWalkRows(), includeId);
        }
    }

    /** 용량이 없으면 점유율·혼잡 단계 대신 미정으로 표시한다. */
    private void appendRows(StringBuilder text, String title, String buildingName,
                            java.util.List<QueryEvidenceRow> rows, ValidatedQuery query) {
        if (rows.isEmpty()) {
            appendNoTarget(text, title);
            return;
        }
        boolean rankedAnswer = query.getType() == QueryCondition.Type.SNAPSHOT_RANK;
        if (rankedAnswer && !hasPeople(rows)) {
            text.append(title).append(" 집계 인원이 모두 0명입니다.\n");
            if (query.getMetric() == QueryCondition.Metric.OCCUPANCY_RATIO && rows.get(0).getRank() == 0) {
                text.append(title).append(" 점유율을 계산할 수 있는 대상이 없습니다.\n");
            }
            return;
        }
        if (rankedAnswer && query.getMetric() == QueryCondition.Metric.OCCUPANCY_RATIO
                && rows.get(0).getRank() == 0) {
            text.append(title).append(" 점유율을 계산할 수 있는 대상이 없습니다.\n");
            return;
        }
        text.append(title).append(query.getType() == QueryCondition.Type.CURRENT_SUMMARY
                ? " 선택 결과\n" : rankedAnswer ? " (" + metric(query.getMetric()) + ")\n" : " 조회 결과\n");
        for (QueryEvidenceRow row : rows) {
            if (rankedAnswer && row.getRank() != 1) break;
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

    static boolean hasPeople(java.util.List<QueryEvidenceRow> rows) {
        for (QueryEvidenceRow row : rows) {
            if (row.getCount() > 0 || row.isWalk() && row.getQueuedTotal() > 0) return true;
        }
        return false;
    }

    /** 두 시점의 인원 차이와 산정 가능한 점유율 차이를 출력한다. */
    private void appendChanges(StringBuilder text, String title, String buildingName,
                               java.util.List<QueryComparisonRow> rows, QueryCondition.Metric metric, boolean includeId) {
        if (rows.isEmpty()) {
            appendNoTarget(text, title);
            return;
        }
        boolean changes = hasChanges(rows, metric);
        boolean unavailable = metric == QueryCondition.Metric.OCCUPANCY_RATIO
                && hasUnavailableRatios(rows);
        if (!changes && !unavailable) {
            text.append(title).append(" 변화 없음\n");
            return;
        }
        String heading = changes && unavailable ? " 증감·점유율 비교 불가"
                : changes ? " 증감" : " 점유율 비교 불가";
        text.append(title).append(heading).append('\n');
        if (!changes && unavailable) text.append(title).append(" 비교 가능한 대상 변화 없음\n");
        for (QueryComparisonRow row : rows) {
            QueryEvidenceRow first = row.getFirst();
            QueryEvidenceRow second = row.getSecond();
            if (metric == QueryCondition.Metric.OCCUPANCY_RATIO
                    && (!first.isRatioAvailable() || !second.isRatioAvailable())) {
                appendComparisonTarget(text, prefix(buildingName), first, includeId);
                text.append(" — 두 시점 중 정원 정보가 없어 점유율 비교 불가\n");
                continue;
            }
            if (!hasChange(row, metric)) continue;
            appendComparisonTarget(text, prefix(buildingName), first, includeId);
            text.append(" — ").append(first.getCount()).append("명 → ").append(second.getCount()).append("명 (")
                    .append(signed(row.getCountDifference())).append("명)");
            if (first.isRatioAvailable() && second.isRatioAvailable()) {
                text.append(", ").append(comparisonPercent(first.getRatio())).append(" → ")
                        .append(comparisonPercent(second.getRatio())).append(" (")
                        .append(signedPercent(row.getRatioDifference())).append(")");
            } else {
                text.append(", 용량 미정으로 점유율 산정 불가");
            }
            text.append('\n');
        }
    }

    private void appendComparisonTarget(StringBuilder text, String prefix, QueryEvidenceRow row, boolean includeId) {
        text.append(prefix).append(row.getDisplayName());
        if (includeId) text.append(" [ID: ").append(row.getTargetId()).append(']');
    }

    private String percent(double ratio) {
        return String.format("%.0f%%", ratio * 100.0);
    }

    private String comparisonPercent(double ratio) {
        return String.format(java.util.Locale.ROOT, "%.1f%%", Math.round(ratio * 1000.0) / 10.0);
    }

    private String signed(int value) {
        return value > 0 ? "+" + value : String.valueOf(value);
    }

    private String signedPercent(double ratio) {
        long tenths = Math.round(ratio * 1000.0);
        String value = String.format(java.util.Locale.ROOT, "%.1f", Math.abs(tenths) / 10.0);
        return (tenths > 0 ? "+" : tenths < 0 ? "-" : "") + value + "%p";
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
        if (query.getType() == QueryCondition.Type.SNAPSHOT_RANK && rows.get(0).getRank() != 1) {
            text.append("보행로 조회 순위를 계산할 수 없습니다.\n");
            return;
        }
        text.append(query.getType() == QueryCondition.Type.CURRENT_SUMMARY
                ? "보행로 선택 결과\n" : "보행로 (이동 인원순, 점유율·안전 판정 없음)\n");
        for (QueryEvidenceRow row : rows) {
            if (query.getType() == QueryCondition.Type.SNAPSHOT_RANK && row.getRank() != 1) break;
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
    private void appendWalkChanges(StringBuilder text, java.util.List<QueryComparisonRow> rows, boolean includeId) {
        if (rows.isEmpty()) {
            appendNoTarget(text, "보행로");
            return;
        }
        boolean changed = false;
        for (QueryComparisonRow row : rows) {
            if (hasWalkChange(row)) { changed = true; break; }
        }
        if (!changed) {
            text.append("보행로 변화 없음\n");
            return;
        }
        text.append("보행로 이동·진입 대기 증감\n");
        for (QueryComparisonRow row : rows) {
            if (!hasWalkChange(row)) continue;
            QueryEvidenceRow first = row.getFirst();
            QueryEvidenceRow second = row.getSecond();
            appendComparisonTarget(text, "", first, includeId);
            text.append(" — 구간 이동 ").append(first.getCount()).append("명 → ")
                    .append(second.getCount()).append("명 (").append(signed(row.getCountDifference()))
                    .append("명), 진입 대기 ").append(first.getQueuedTotal()).append("명 → ")
                    .append(second.getQueuedTotal()).append("명 (")
                    .append(signed(second.getQueuedTotal() - first.getQueuedTotal())).append("명)\n");
        }
    }

    /** 두 시점에서 사용자에게 표시하는 층·계단 인원 또는 점유율이 달라진 행만 남긴다. */
    private boolean hasChange(QueryComparisonRow row, QueryCondition.Metric metric) {
        QueryEvidenceRow first = row.getFirst();
        QueryEvidenceRow second = row.getSecond();
        if (metric == QueryCondition.Metric.COUNT) return row.getCountDifference() != 0;
        if (!first.isRatioAvailable() || !second.isRatioAvailable()) return false;
        return Math.round(first.getRatio() * 1000.0) != Math.round(second.getRatio() * 1000.0);
    }

    private boolean hasChanges(java.util.List<QueryComparisonRow> rows, QueryCondition.Metric metric) {
        for (QueryComparisonRow row : rows) if (hasChange(row, metric)) return true;
        return false;
    }

    private boolean hasUnavailableRatios(java.util.List<QueryComparisonRow> rows) {
        for (QueryComparisonRow row : rows) {
            if (!row.getFirst().isRatioAvailable() || !row.getSecond().isRatioAvailable()) return true;
        }
        return false;
    }

    /** 보행로는 구간 이동 인원 또는 양쪽 진입 대기 합이 달라진 행만 남긴다. */
    private boolean hasWalkChange(QueryComparisonRow row) {
        QueryEvidenceRow first = row.getFirst();
        QueryEvidenceRow second = row.getSecond();
        return first.getCount() != second.getCount()
                || first.getQueuedTotal() != second.getQueuedTotal();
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
                || !result.getDataContext().supportsQueries()
                || result.getQueryId() == null || result.getQueryId().isEmpty()) {
            throw new IllegalStateException("조회 데이터 출처가 확인되지 않아 답변을 만들 수 없습니다.");
        }
    }
}
