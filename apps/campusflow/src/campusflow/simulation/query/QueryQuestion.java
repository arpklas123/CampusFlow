package campusflow.simulation.query;

import campusflow.model.Building;
import campusflow.model.Floor;
import campusflow.model.Schedule;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 사용자 문장에 명시된 조건을 모델 응답과 독립적으로 읽고 대조한다. */
final class QueryQuestion {
    private static final Pattern TIME = Pattern.compile(
            "(?<day>[월화수목금토일])(?:요일|(?=\\s+(?:오전|오후|\\d)))"
                    + "|(?:(?<period>오전|오후)\\s*)?(?<hour>\\d{1,2})(?::(?<colon>\\d{2})|\\s*시(?:\\s*(?<minute>\\d{1,2})\\s*분)?)"
                    + "|(?<named>정오|자정)|(?<screen>지금|현재(?:\\s*화면)?)");
    private static final Pattern FLOOR = Pattern.compile("(?<![0-9])(?:지하\\s*|[Bb])?\\d{1,2}\\s*층");
    private static final Pattern COUNT = Pattern.compile("몇\\s*명|인원|사람\\s*수");
    private static final Pattern RANK = Pattern.compile("가장|제일|순위|상위");
    private static final Pattern RATIO = Pattern.compile("점유율|혼잡");
    private static final Pattern COMPARE = Pattern.compile("비교|차이|변화|보다|증가|감소|중\\s*언제");
    private static final Pattern RANGE_CONNECTOR = Pattern.compile(
            "\\s*(?:에서|부터|[~–-])\\s*(?:[월화수목금토일](?:요일)?\\s*)?");
    private static final Pattern SELECTION = Pattern.compile("선택(?:한|된|\\s*결과|\\s*대상)");
    private static final Pattern RELATIVE = Pattern.compile("(?:내일|어제|오늘)|\\d+\\s*분\\s*(?:뒤|후|전)");

    private final String place;
    private final String floor;
    private final QueryCondition.Type type;
    private final QueryCondition.Metric metric;
    private final Set<QueryCondition.Target> targets = EnumSet.noneOf(QueryCondition.Target.class);
    private final List<TimePoint> points = new ArrayList<TimePoint>();
    private boolean explicitDay;
    private boolean missingDay;
    private boolean rangeConnector;

    QueryQuestion(String question, List<String> registeredPlaces) {
        String text = Normalizer.normalize(question, Normalizer.Form.NFKC);
        if (RELATIVE.matcher(text).find()) {
            throw new IllegalArgumentException("확인 필요: 조회할 장소와 요일·시각을 명시해 주세요.");
        }
        String remaining = text;
        String foundPlace = null;
        for (String name : registeredPlaces) {
            Pattern alias = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(name)
                    + "(?=(?:(?:에서|에)(?:는|도|만)?|은|는|이|가|의|을|를)?(?:$|[\\s\\p{P}]))");
            Matcher match = alias.matcher(remaining);
            if (!match.find()) continue;
            if (foundPlace != null) {
                throw new IllegalArgumentException("확인 필요: 조회할 장소 하나를 지정해 주세요.");
            }
            foundPlace = name;
            remaining = match.replaceAll(" ");
        }
        place = foundPlace;

        Matcher floorMatch = FLOOR.matcher(TIME.matcher(remaining).replaceAll(" "));
        floor = floorMatch.find() ? floorMatch.group().replaceAll("\\s+", "") : null;
        if (floor != null && floorMatch.find()) {
            throw new IllegalArgumentException("확인 필요: 조회할 층 하나를 지정해 주세요.");
        }
        if (remaining.contains("보행로")) targets.add(QueryCondition.Target.WALK);
        if (remaining.contains("계단")) targets.add(QueryCondition.Target.STAIR);
        if (remaining.contains("층")) targets.add(QueryCondition.Target.FLOOR);

        boolean countRequested = COUNT.matcher(remaining).find();
        boolean ratioRequested = RATIO.matcher(remaining).find();
        boolean ranking = RANK.matcher(remaining).find();
        readTimes(remaining);
        int explicitTimes = explicitTimeCount();
        if (rangeConnector) {
            type = QueryCondition.Type.FLOOR_SNAPSHOT;
        } else if (COMPARE.matcher(remaining).find() || explicitTimes > 1) {
            type = QueryCondition.Type.COMPARE;
        } else if (SELECTION.matcher(remaining).find()) {
            type = QueryCondition.Type.CURRENT_SUMMARY;
        } else if (floor != null) {
            type = QueryCondition.Type.FLOOR_SNAPSHOT;
        } else if (!ranking && targets.isEmpty() && countRequested) {
            type = QueryCondition.Type.BUILDING_COUNT;
        } else if (ranking || place != null && (ratioRequested || !targets.isEmpty())) {
            type = QueryCondition.Type.SNAPSHOT_RANK;
        } else {
            type = null;
        }
        metric = targets.contains(QueryCondition.Target.WALK) || countRequested && !ratioRequested
                ? QueryCondition.Metric.COUNT : ratioRequested && !countRequested
                ? QueryCondition.Metric.OCCUPANCY_RATIO : null;
        if (missingDay || (explicitDay && explicitTimes == 0)) {
            String missing = explicitTimes == 0 ? "시각" : "요일";
            throw new IllegalArgumentException("확인 필요: 조회할 " + missing + "을 알려주세요.");
        }
        if (type == QueryCondition.Type.COMPARE && points.size() != 2) {
            throw new IllegalArgumentException("확인 필요: 비교할 두 시점의 요일과 시각을 알려주세요.");
        }
        if (rangeConnector) validateFloorRange();
    }

    private void readTimes(String text) {
        String day = null;
        Matcher matcher = TIME.matcher(text);
        String onlyDay = null;
        int dayCount = 0;
        while (matcher.find()) {
            if (matcher.group("day") != null) {
                onlyDay = matcher.group("day");
                dayCount++;
            }
        }
        if (dayCount == 1) day = onlyDay;
        matcher.reset();
        int previousTimeEnd = -1;
        while (matcher.find()) {
            if (matcher.group("day") != null) {
                day = matcher.group("day");
                explicitDay = true;
            } else if (matcher.group("screen") != null) {
                if (points.isEmpty() || !points.get(points.size() - 1).screen()) {
                    points.add(new TimePoint(null, -1, true));
                }
            } else {
                if (day == null) missingDay = true;
                if (previousTimeEnd >= 0 && RANGE_CONNECTOR.matcher(text.substring(previousTimeEnd, matcher.start())).matches()) {
                    rangeConnector = true;
                }
                points.add(new TimePoint(day, minutes(matcher), false));
                previousTimeEnd = matcher.end();
            }
        }
    }

    private void validateFloorRange() {
        if (points.size() != 2 || explicitTimeCount() != 2 || !points.get(0).day().equals(points.get(1).day())) {
            throw new IllegalArgumentException("같은 요일의 시작 시각과 종료 시각을 지정해 주세요.");
        }
        if (points.get(0).minutes() >= points.get(1).minutes()) {
            throw new IllegalArgumentException("종료 시각은 시작 시각보다 늦어야 합니다.");
        }
        if (place == null || floor == null || targets.size() != 1 || !targets.contains(QueryCondition.Target.FLOOR)) {
            throw new IllegalArgumentException("시간 구간을 조회할 건물과 층을 하나씩 지정해 주세요.");
        }
    }

    boolean hasFloorRange() { return rangeConnector; }

    QueryCondition floorRangeStart() {
        TimePoint start = points.get(0);
        return new QueryCondition(QueryCondition.Type.FLOOR_SNAPSHOT, start.day(), start.minutes(), false,
                null, -1, false, place, java.util.Collections.singletonList(QueryCondition.Target.FLOOR),
                metric == null ? QueryCondition.Metric.OCCUPANCY_RATIO : metric, floor);
    }

    int floorRangeEnd() { return points.get(1).minutes(); }

    private static int minutes(Matcher matcher) {
        String named = matcher.group("named");
        if (named != null) return "정오".equals(named) ? 12 * 60 : 0;
        int hour = Integer.parseInt(matcher.group("hour"));
        String part = matcher.group("colon");
        if (part == null) part = matcher.group("minute");
        int minute = part == null ? 0 : Integer.parseInt(part);
        String period = matcher.group("period");
        if (minute > 59 || (period == null ? hour > 23 : hour < 1 || hour > 12)) {
            throw new IllegalArgumentException("조회 시각을 확인해 주세요.");
        }
        if (period != null) hour = hour % 12 + ("오후".equals(period) ? 12 : 0);
        return hour * 60 + minute;
    }

    private int explicitTimeCount() {
        int count = 0;
        for (TimePoint point : points) if (!point.screen()) count++;
        return count;
    }

    boolean usesScreenTime() { return type != QueryCondition.Type.COMPARE && explicitTimeCount() == 0; }

    String hints() {
        StringBuilder result = new StringBuilder();
        if (place != null) result.append(" 장소=").append(place);
        if (type != null) result.append(" query_type=").append(type.name().toLowerCase(java.util.Locale.ROOT));
        if (floor != null) result.append(" floor=").append(floor);
        if (metric != null) result.append(" metric=").append(metric.name().toLowerCase(java.util.Locale.ROOT));
        if (!targets.isEmpty()) result.append(" targets=").append(targets.toString().toLowerCase(java.util.Locale.ROOT));
        if (usesScreenTime()) result.append(" use_screen_time=true (day, time 생략)");
        else {
            for (TimePoint point : points) {
                if (point.screen() && type != QueryCondition.Type.COMPARE) continue;
                result.append(" / ").append(point.screen() ? "화면 시점"
                        : point.day() + "요일 " + Schedule.formatTime(point.minutes()));
            }
        }
        return result.toString();
    }

    void verify(QueryValidator validator, ValidatedQuery result, QueryScreenContext screen) {
        Building building = result.getBuilding();
        Floor selected = result.getSelectedFloor();
        if (place == null && type != QueryCondition.Type.CURRENT_SUMMARY) {
            throw new IllegalArgumentException("확인 필요: 조회할 건물이나 장소를 알려주세요.");
        }
        if ((place != null && validator.resolveBuilding(place) != building)
                || (type != null && result.getType() != type)
                || (metric != null && result.getMetric() != metric)
                || (!targets.isEmpty() && (targets.size() != result.getTargets().size()
                || !targets.containsAll(result.getTargets())))
                || (floor != null && validator.resolveFloor(building, floor) != selected)) {
            throw new IllegalArgumentException("확인 필요: 질문의 장소·대상·지표와 해석한 조회 조건이 다릅니다.");
        }
        if (type == QueryCondition.Type.COMPARE) {
            verifyTime(points.get(0), result.getDay(), result.getTimeMinutes(), screen);
            verifyTime(points.get(1), result.getComparisonDay(), result.getComparisonTimeMinutes(), screen);
        } else {
            for (TimePoint point : points) {
                if (!point.screen()) verifyTime(point, result.getDay(), result.getTimeMinutes(), screen);
            }
        }
    }

    private void verifyTime(TimePoint point, String day, int minutes, QueryScreenContext screen) {
        boolean matches = point.screen()
                ? screen != null && screen.getDay().equals(day) && screen.getTimeMinutes() == minutes
                : point.day().equals(day) && point.minutes() == minutes;
        if (!matches) throw new IllegalArgumentException("확인 필요: 질문의 요일·시각 또는 비교 순서가 해석 결과와 다릅니다.");
    }

    private record TimePoint(String day, int minutes, boolean screen) {}
}
