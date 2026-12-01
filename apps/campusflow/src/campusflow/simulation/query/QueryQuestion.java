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
            "(?<![\\p{L}\\p{N}])(?<day>[월화수목금토일])(?:요일|(?=$|[\\s\\p{P}]))"
                    + "|(?:(?<period>오전|오후)\\s*)?(?<hour>\\d{1,2})(?::(?<colon>\\d{1,2})(?!\\d)|\\s*시(?:\\s*(?<minute>\\d{1,2})\\s*분)?)"
                    + "|(?<named>정오|자정)|(?<screen>지금|현재(?:\\s*화면)?)");
    private static final Pattern FLOOR = Pattern.compile("(?<![0-9])(?:지하\\s*|[Bb])?\\d{1,2}\\s*층");
    private static final Pattern SHORT_REMAINDER = Pattern.compile("(?:[\\s\\p{P}]|와|과)*");
    private static final Pattern CONTEXT_REMAINDER = Pattern.compile("(?:[\\s\\p{P}]|은|는|요)*");
    private static final Pattern LIST_METRIC = Pattern.compile(
            "(?:(?:건물\\s*)?전체\\s*)?(?:혼잡도|점유율|인원)(?:을|를)?(?:\\s*알려줘)?");
    private static final Pattern BUILDING_TOTAL = Pattern.compile(
            "(?<![가-힣])(?:건물\\s*전체|전체\\s*(?:재실\\s*)?(?:인원|점유율|혼잡도|사람\\s*수))");
    private static final Pattern JOINED_WEEKDAY = Pattern.compile(
            "(?<=시|분|:\\d{1,2})(?=[월화수목금토일](?:요일|$|[\\s\\p{P}]))");
    private static final Pattern BARE_HOURS = Pattern.compile(
            "(?<![\\p{L}\\p{N}:])((?:\\d{1,2}\\s*[,·/]\\s*)+\\d{1,2})(?:\\s*시)?(?![\\p{L}\\p{N}:])");
    private static final Pattern BARE_RANGE_START = Pattern.compile(
            "(?<![\\p{L}\\p{N}:])(\\d{1,2})(?=\\s*[~–-]\\s*\\d{1,2}(?:\\s*시|:\\d{1,2}(?!\\d)))");
    private static final Pattern BARE_RANGE_END = Pattern.compile(
            "((?:\\d{1,2}:\\d{1,2}|\\d{1,2}\\s*시)\\s*[~–-]\\s*\\d{1,2})(?![\\d:]|\\s*[시분])");
    private static final Pattern COUNT = Pattern.compile("몇\\s*명|인원|사람\\s*수");
    private static final Pattern FLOOR_COUNT_QUESTION = Pattern.compile(
            "\\s*(?:에(?:는|도)?\\s*)?(?:몇\\s*명|인원(?:\\s*수)?|사람\\s*수)"
                    + "(?:이|은|는|을|를)?\\s*(?:있어|있어요|있나요|있습니까|이야|알려줘|알려주세요)?[\\s?!.,]*");
    private static final Pattern METRIC_REPLY = Pattern.compile(
            "\\s*(인원(?:\\s*수)?|사람\\s*수|점유율|혼잡도)(?:으로|로|이요|요)?[\\s.!?]*");
    private static final Pattern MISSING_METRIC_REQUEST = Pattern.compile(
            "\\s*(?:층별|각\\s*층)?\\s*(?:어때|알려줘|알려주세요)?[\\s.!?]*");
    private static final Pattern RANK = Pattern.compile("가장|제일|순위|상위");
    private static final Pattern RATIO = Pattern.compile("점유율|혼잡");
    private static final Pattern COMPARE = Pattern.compile("비교|차이|변화|보다|증가|감소|중\\s*언제");
    private static final Pattern COMPACT_COMPARISON = Pattern.compile("비교(?:해(?:\\s*(?:줘|주세요))?)?");
    private static final Pattern RANGE_CONNECTOR = Pattern.compile(
            "\\s*(?:에서|부터|[~–-])\\s*(?:[월화수목금토일](?:요일)?\\s*)?");
    private static final Pattern SELECTION = Pattern.compile("선택(?:한|된|\\s*결과|\\s*대상)");
    private static final Pattern RELATIVE = Pattern.compile("(?:내일|어제|오늘)|\\d+\\s*분\\s*(?:뒤|후|전)");
    private static final Pattern CALENDAR_DATE = Pattern.compile("(?:\\d{4}\\s*년|\\d{1,2}\\s*월\\s*\\d{1,2}\\s*일)");

    private final String place;
    private final String floor;
    private final QueryCondition.Type type;
    private final QueryCondition.Metric metric;
    private final boolean shortSnapshot;
    private final boolean multiTimeComparison;
    private final boolean buildingTotalComparison;
    private final String contextRemainder;
    private final Set<QueryCondition.Target> targets = EnumSet.noneOf(QueryCondition.Target.class);
    private final List<TimePoint> points = new ArrayList<TimePoint>();
    private int explicitDays;
    private String explicitDay;
    private boolean missingDay;
    private boolean unpairedDay;
    private boolean rangeConnector;

    static String normalizeInput(String question) {
        String text = Normalizer.normalize(question, Normalizer.Form.NFKC);
        text = JOINED_WEEKDAY.matcher(text).replaceAll(" ");
        text = BARE_RANGE_START.matcher(text).replaceAll("$1시");
        text = BARE_RANGE_END.matcher(text).replaceAll("$1시");
        Matcher hours = BARE_HOURS.matcher(text);
        StringBuilder result = new StringBuilder();
        while (hours.find()) {
            StringBuilder times = new StringBuilder();
            for (String hour : hours.group(1).split("\\s*[,·/]\\s*")) {
                if (times.length() > 0) times.append(", ");
                times.append(hour).append('시');
            }
            hours.appendReplacement(result, Matcher.quoteReplacement(times.toString()));
        }
        return hours.appendTail(result).toString();
    }

    QueryQuestion(String question, List<String> registeredPlaces) {
        this(question, registeredPlaces, false);
    }

    private QueryQuestion(String question, List<String> registeredPlaces, boolean allowIncompleteTime) {
        String text = Normalizer.normalize(question, Normalizer.Form.NFKC);
        if (RELATIVE.matcher(text).find()) {
            throw new IllegalArgumentException("확인 필요: 조회할 장소와 요일·시각을 명시해 주세요.");
        }
        if (CALENDAR_DATE.matcher(text).find()) {
            throw new IllegalArgumentException("확인 필요: 시뮬레이션은 요일과 시각으로 조회합니다. 달력 날짜를 빼고 입력해 주세요.");
        }
        String remaining = text;
        String foundPlace = null;
        for (String name : registeredPlaces) {
            Matcher match = registeredPlacePattern(name).matcher(remaining);
            if (!match.find()) continue;
            if (foundPlace != null) {
                throw new IllegalArgumentException("확인 필요: 조회할 장소 하나를 지정해 주세요.");
            }
            foundPlace = name;
            remaining = match.replaceAll(" ");
        }
        place = foundPlace;

        String withoutTime = TIME.matcher(remaining).replaceAll(" ");
        Matcher floorMatch = FLOOR.matcher(withoutTime);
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
        String withoutFloor = FLOOR.matcher(withoutTime).replaceAll(" ");
        contextRemainder = withoutFloor;
        String shortRemainder = withoutFloor;
        if (explicitTimes > 1 || targets.isEmpty()) {
            shortRemainder = LIST_METRIC.matcher(shortRemainder).replaceAll(" ");
        }
        boolean compareRequested = COMPARE.matcher(remaining).find();
        boolean singleFloor = floor != null && !withoutFloor.contains("층")
                && targets.equals(EnumSet.of(QueryCondition.Target.FLOOR));
        boolean directFloorCount = place != null && singleFloor && !rangeConnector && points.size() <= 1
                && FLOOR_COUNT_QUESTION.matcher(withoutFloor).matches();
        buildingTotalComparison = !rangeConnector && targets.isEmpty()
                && (compareRequested || points.size() > 1) && BUILDING_TOTAL.matcher(remaining).find();
        boolean buildingComparison = targets.isEmpty() && explicitTimes >= 2
                && SHORT_REMAINDER.matcher(COMPACT_COMPARISON.matcher(shortRemainder).replaceAll(" ")).matches();
        boolean floorComparison = singleFloor && explicitTimes > 2;
        multiTimeComparison = place != null && !rangeConnector
                && (buildingTotalComparison && points.size() >= 2
                || !ranking && (buildingComparison || floorComparison) && compareRequested && explicitTimes == points.size());
        shortSnapshot = directFloorCount || multiTimeComparison
                || (!buildingTotalComparison && place != null && !points.isEmpty() && !rangeConnector
                && SHORT_REMAINDER.matcher(shortRemainder).matches());
        if (rangeConnector) {
            type = floor == null ? QueryCondition.Type.BUILDING_COUNT : QueryCondition.Type.FLOOR_SNAPSHOT;
        } else if (!shortSnapshot && (compareRequested || explicitTimes > 1)) {
            type = QueryCondition.Type.COMPARE;
        } else if (SELECTION.matcher(remaining).find()) {
            type = QueryCondition.Type.CURRENT_SUMMARY;
        } else if (floor != null) {
            type = QueryCondition.Type.FLOOR_SNAPSHOT;
        } else if (shortSnapshot || !ranking && targets.isEmpty() && countRequested) {
            type = QueryCondition.Type.BUILDING_COUNT;
        } else if (ranking && !targets.isEmpty()) {
            type = QueryCondition.Type.SNAPSHOT_RANK;
        } else {
            type = null;
        }
        metric = targets.contains(QueryCondition.Target.WALK) || countRequested && !ratioRequested
                ? QueryCondition.Metric.COUNT : ratioRequested && !countRequested
                ? QueryCondition.Metric.OCCUPANCY_RATIO : null;
        if (!allowIncompleteTime && (missingDay || (explicitDays > 0 && explicitTimes == 0))) {
            String message = "확인 필요: 조회할 " + (explicitTimes == 0 ? "시각" : "요일") + "을 알려주세요.";
            QueryCondition draft = missingTimeDraft(explicitTimes, ranking);
            if (draft != null) throw new NeedsClarification(message, draft,
                    explicitTimes == 0 ? MissingField.TIME : MissingField.DAY);
            throw new IllegalArgumentException(message);
        }
        if (!rangeConnector && explicitDays > 1 && unpairedDay) {
            throw new IllegalArgumentException("확인 필요: 시각이 빠진 요일에도 조회할 시각을 적어 주세요.");
        }
        if (floor != null && withoutFloor.contains("층") && (ranking || rangeConnector || compareRequested || explicitTimes > 1)) {
            throw new IllegalArgumentException("확인 필요: 조회할 층을 하나만 지정해 주세요. "
                    + "가장 혼잡한 층을 찾으려면 층 번호를 빼고 시점 하나를 적어 주세요.");
        }
        if (type == QueryCondition.Type.COMPARE && points.size() != 2) {
            throw new IllegalArgumentException("확인 필요: 비교할 두 시점의 요일과 시각을 알려주세요.");
        }
        if (rangeConnector) {
            validateFloorRange();
            if (compareRequested) {
                throw new IllegalArgumentException("확인 필요: 비교할 시각들을 각각 적어 주세요. "
                        + "시간 구간으로 조회하면 평균과 최대를 표시합니다.");
            }
        }
        if (shortSnapshot && explicitDays > 1 && explicitDays != explicitTimes) {
            throw new IllegalArgumentException("확인 필요: 여러 요일을 조회할 때는 각 시각 앞에 요일을 적어 주세요.");
        }
        if (shortSnapshot && !multiTimeComparison
                && points.size() > 1 && explicitTimes != points.size()) {
            throw new IllegalArgumentException("확인 필요: 여러 시점을 조회할 때는 요일과 시각을 직접 적어 주세요.");
        }
    }

    static Pattern registeredPlacePattern(String name) {
        return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(name)
                + "(?=(?:(?:에서|에)(?:는|도|만)?|은|는|이|가|의|을|를|인데|이고)?(?:$|[\\s\\p{P}])"
                + "|\\d{1,2}(?:\\s*[시층]|:\\d{1,2}(?!\\d))|[월화수목금토일]요일)");
    }

    private void readTimes(String text) {
        String day = null;
        Matcher matcher = TIME.matcher(text);
        String onlyDay = null;
        while (matcher.find()) {
            if (matcher.group("day") != null) {
                onlyDay = matcher.group("day");
                explicitDay = onlyDay;
                explicitDays++;
            }
        }
        if (explicitDays == 1) day = onlyDay;
        matcher.reset();
        int previousTimeEnd = -1;
        boolean dayNeedsTime = false;
        while (matcher.find()) {
            if (matcher.group("day") != null) {
                if (dayNeedsTime) unpairedDay = true;
                day = matcher.group("day");
                dayNeedsTime = true;
            } else if (matcher.group("screen") != null) {
                if (points.isEmpty() || !points.get(points.size() - 1).screen()) {
                    points.add(new TimePoint(null, -1, true, false));
                }
            } else {
                if (day == null) missingDay = true;
                if (previousTimeEnd >= 0 && RANGE_CONNECTOR.matcher(text.substring(previousTimeEnd, matcher.start())).matches()) {
                    rangeConnector = true;
                }
                boolean unqualifiedHour = matcher.group("hour") != null
                        && matcher.group("period") == null && matcher.group("colon") == null;
                points.add(new TimePoint(day, minutes(matcher), false, unqualifiedHour));
                dayNeedsTime = false;
                previousTimeEnd = matcher.end();
            }
        }
        unpairedDay |= dayNeedsTime;
    }

    private QueryCondition missingTimeDraft(int explicitTimes, boolean rankRequested) {
        if (place == null || explicitTimes > 1 || points.size() != explicitTimes || explicitDays > 1
                || type == QueryCondition.Type.COMPARE || type == QueryCondition.Type.CURRENT_SUMMARY) return null;
        QueryCondition.Type draftType = type;
        if (draftType == null && (rankRequested || !targets.isEmpty())) {
            draftType = QueryCondition.Type.SNAPSHOT_RANK;
        } else if (draftType == null && metric == QueryCondition.Metric.OCCUPANCY_RATIO) {
            draftType = QueryCondition.Type.BUILDING_COUNT;
        }
        if (draftType == null) return null;
        List<QueryCondition.Target> draftTargets = targets.isEmpty() ? List.of(QueryCondition.Target.FLOOR) : List.copyOf(targets);
        QueryCondition.Metric draftMetric = draftType == QueryCondition.Type.BUILDING_COUNT ? QueryCondition.Metric.COUNT
                : metric == null ? QueryCondition.Metric.OCCUPANCY_RATIO : metric;
        return new QueryCondition(draftType, explicitDay, explicitTimes == 0 ? -1 : points.get(0).minutes(),
                false, null, -1, false, place, draftTargets, draftMetric, floor);
    }

    static ContextFields followUpFields(String question, List<String> registeredPlaces) {
        QueryQuestion parsed = new QueryQuestion(normalizeInput(question), registeredPlaces, true);
        if (parsed.explicitDays > 1 || parsed.points.size() > 1 || !CONTEXT_REMAINDER.matcher(parsed.contextRemainder).matches()) {
            return null;
        }
        TimePoint point = parsed.points.isEmpty() ? null : parsed.points.get(0);
        return new ContextFields(parsed.place, parsed.floor, parsed.explicitDay, point == null ? -1 : point.minutes(),
                point != null && point.screen());
    }

    static ContextFields timeReply(String answer) {
        Matcher matcher = TIME.matcher(normalizeInput(answer).replaceFirst("[\\s?!.]+$", "").strip());
        if (!matcher.matches() || matcher.group("screen") != null) return null;
        String day = matcher.group("day");
        return new ContextFields(null, null, day, day == null ? minutes(matcher) : -1, false);
    }

    record ContextFields(String place, String floor, String day, int minute, boolean screen) {}

    enum MissingField { DAY, TIME, PLACE, METRIC }

    static final class NeedsClarification extends IllegalArgumentException {
        final QueryCondition draft;
        final MissingField field;

        NeedsClarification(String message, QueryCondition draft, MissingField field) {
            super(message);
            this.draft = draft;
            this.field = field;
        }
    }

    void checkMissingField() {
        if (rangeConnector || points.size() > 1
                || type == QueryCondition.Type.COMPARE || type == QueryCondition.Type.CURRENT_SUMMARY) return;
        MissingField field;
        String message;
        if (place == null && metric != null && (type != null || !targets.isEmpty())
                && !targets.contains(QueryCondition.Target.WALK) && !targets.contains(QueryCondition.Target.STAIR)) {
            field = MissingField.PLACE;
            message = "조회할 건물 이름을 알려주세요.";
        } else if (place != null && metric == null && !shortSnapshot
                && (floor != null || targets.equals(EnumSet.of(QueryCondition.Target.FLOOR)))
                && MISSING_METRIC_REQUEST.matcher(contextRemainder).matches()) {
            field = MissingField.METRIC;
            message = "인원과 점유율 중 어떤 지표를 조회할까요?";
        } else {
            return;
        }
        QueryCondition.Type draftType = type == null ? QueryCondition.Type.SNAPSHOT_RANK : type;
        TimePoint point = points.isEmpty() ? new TimePoint(null, -1, true, false) : points.get(0);
        QueryCondition draft = new QueryCondition(draftType, point.day(), point.minutes(), point.screen(),
                null, -1, false, place, List.of(QueryCondition.Target.FLOOR), metric, floor);
        throw new NeedsClarification("확인 필요: " + message, draft, field);
    }

    static QueryCondition.Metric metricReply(String text) {
        Matcher reply = METRIC_REPLY.matcher(text);
        if (!reply.matches()) return null;
        return COUNT.matcher(reply.group(1)).find()
                ? QueryCondition.Metric.COUNT : QueryCondition.Metric.OCCUPANCY_RATIO;
    }

    private void validateFloorRange() {
        if (points.size() != 2 || explicitTimeCount() != 2
                || (explicitDays > 1 && unpairedDay) || !points.get(0).day().equals(points.get(1).day())) {
            throw new IllegalArgumentException("같은 요일의 시작 시각과 종료 시각을 지정해 주세요.");
        }
        if (points.get(0).minutes() >= points.get(1).minutes()) {
            throw new IllegalArgumentException("종료 시각은 시작 시각보다 늦어야 합니다.");
        }
        if (place == null || (floor == null ? !targets.isEmpty()
                : !targets.equals(EnumSet.of(QueryCondition.Target.FLOOR)))) {
            throw new IllegalArgumentException("시간 구간을 조회할 건물 또는 건물 내 특정 층을 지정해 주세요.");
        }
    }

    boolean hasFloorRange() { return rangeConnector; }

    boolean hasShortSnapshot() { return shortSnapshot; }

    boolean hasMultiTimeComparison() { return multiTimeComparison; }

    boolean hasBuildingTotalComparison() { return buildingTotalComparison && multiTimeComparison; }

    boolean hasMultipleWeekdays() { return explicitDays > 1; }

    List<QueryCondition> shortSnapshotConditions(int start, int end) {
        List<QueryCondition> queries = new ArrayList<QueryCondition>();
        List<TimePoint> requestedTimes = points.isEmpty() ? List.of(new TimePoint(null, -1, true, false)) : points;
        QueryCondition.Metric snapshotMetric = floor == null ? QueryCondition.Metric.COUNT
                : metric == null ? QueryCondition.Metric.OCCUPANCY_RATIO : metric;
        for (TimePoint time : requestedTimes) {
            int minute = time.minutes();
            if (multiTimeComparison && floor != null && time.unqualifiedHour() && minute > 0 && minute < 12 * 60
                    && minute < start && minute + 12 * 60 >= start && minute + 12 * 60 <= end) {
                minute += 12 * 60;
            }
            queries.add(new QueryCondition(type, time.day(), minute, time.screen(), null, -1, false,
                    place, java.util.Collections.singletonList(QueryCondition.Target.FLOOR),
                    snapshotMetric, floor));
        }
        return queries;
    }

    boolean wasInterpretedAsAfternoon(int index, int minute) { return points.get(index).minutes() != minute; }

    QueryCondition floorRangeStart() {
        TimePoint start = points.get(0);
        QueryCondition.Metric rangeMetric = floor == null ? QueryCondition.Metric.COUNT
                : metric == null ? QueryCondition.Metric.OCCUPANCY_RATIO : metric;
        return new QueryCondition(type, start.day(), start.minutes(), false,
                null, -1, false, place, java.util.Collections.singletonList(QueryCondition.Target.FLOOR),
                rangeMetric, floor);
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
        if (floor != null) result.append(" floor=").append(floor);
        if (rangeConnector) {
            QueryCondition start = floorRangeStart();
            return result.append(" query_type=time_range day=").append(start.getDay())
                    .append(" time=").append(Schedule.formatTime(start.getTimeMinutes()))
                    .append(" end_time=").append(Schedule.formatTime(floorRangeEnd()))
                    .append(" targets=[floor] metric=").append(start.getMetric().name().toLowerCase(java.util.Locale.ROOT))
                    .toString();
        }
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
        verifyTarget(validator, result, metric);
        if (result.getType() == QueryCondition.Type.COMPARE) {
            if (points.size() != 2) {
                throw new IllegalArgumentException("확인 필요: 비교할 두 시점의 요일과 시각을 알려주세요.");
            }
            verifyTime(points.get(0), result.getDay(), result.getTimeMinutes(), screen);
            verifyTime(points.get(1), result.getComparisonDay(), result.getComparisonTimeMinutes(), screen);
        } else {
            for (TimePoint point : points) {
                if (!point.screen()) verifyTime(point, result.getDay(), result.getTimeMinutes(), screen);
            }
        }
    }

    void verifyRange(QueryValidator validator, ValidatedQuery start, Integer end) {
        if (!rangeConnector || end == null || end.intValue() != floorRangeEnd()) {
            throw new IllegalArgumentException("확인 필요: 해석한 시간 구간이 질문과 다릅니다.");
        }
        verifyTarget(validator, start, floor == null ? QueryCondition.Metric.COUNT : metric);
        verifyTime(points.get(0), start.getDay(), start.getTimeMinutes(), null);
    }

    private void verifyTarget(QueryValidator validator, ValidatedQuery result, QueryCondition.Metric expectedMetric) {
        Building building = result.getBuilding();
        Floor selected = result.getSelectedFloor();
        if (place == null && type != QueryCondition.Type.CURRENT_SUMMARY) {
            throw new IllegalArgumentException("확인 필요: 조회할 건물이나 장소를 알려주세요.");
        }
        if ((place != null && validator.resolveBuilding(place) != building)
                || (type != null && result.getType() != type)
                || (expectedMetric != null && result.getMetric() != expectedMetric)
                || (!targets.isEmpty() && (targets.size() != result.getTargets().size()
                || !targets.containsAll(result.getTargets())))
                || (result.getType() != QueryCondition.Type.CURRENT_SUMMARY && floor == null && selected != null)
                || (floor != null && validator.resolveFloor(building, floor) != selected)) {
            throw new IllegalArgumentException("확인 필요: 질문의 조회 종류·장소·대상·지표와 해석한 조건이 다릅니다.");
        }
    }

    private void verifyTime(TimePoint point, String day, int minutes, QueryScreenContext screen) {
        boolean matches = point.screen()
                ? screen != null && screen.getDay().equals(day) && screen.getTimeMinutes() == minutes
                : point.day().equals(day) && point.minutes() == minutes;
        if (!matches) throw new IllegalArgumentException("확인 필요: 질문의 요일·시각 또는 비교 순서가 해석 결과와 다릅니다.");
    }

    private record TimePoint(String day, int minutes, boolean screen, boolean unqualifiedHour) {}
}
