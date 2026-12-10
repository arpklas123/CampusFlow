package campusflow.simulation.query;

import campusflow.model.Schedule;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** LLM이 반환한 허용된 조회 조건 JSON만 읽는다. */
public final class QueryJsonParser {
    private static final int MAX_LENGTH = 4000;
    private static final Set<String> FIELDS = new HashSet<String>(Arrays.asList(
            "query_type", "day", "time", "comparison_day", "comparison_time",
            "use_screen_time", "comparison_use_screen_time", "building_id", "targets", "metric", "floor"));

    /** 길이와 허용 필드를 먼저 제한한 뒤 JSON 값을 조회 조건으로 변환한다. */
    public QueryCondition parse(String json) {
        return parse(json, false);
    }

    QueryCondition parse(String json, boolean questionUsesScreenTime) {
        return parse(read(json), questionUsesScreenTime);
    }

    QueryRequest parseRequest(String json, boolean questionUsesScreenTime) {
        return parseRequest(read(json), questionUsesScreenTime);
    }

    QueryRequest parseRequest(Map<String, Object> values, boolean questionUsesScreenTime) {
        if ("series".equals(values.get("query_type"))) {
            Object days = values.remove("days"), times = values.remove("times");
            if (!(days instanceof List) || !(times instanceof List) || ((List<?>) days).size() < 2
                    || ((List<?>) days).size() > 8 || ((List<?>) days).size() != ((List<?>) times).size())
                throw new IllegalArgumentException("시점 목록은 같은 길이의 요일/시각 2~8개가 필요합니다.");
            if (values.containsKey("day") || values.containsKey("time") || values.containsKey("use_screen_time"))
                throw new IllegalArgumentException("시점 목록에 단일 시점을 함께 지정할 수 없습니다.");
            List<QueryCondition> conditions = new ArrayList<QueryCondition>();
            for (int i = 0; i < ((List<?>) days).size(); i++) {
                Map<String, Object> point = new HashMap<String, Object>(values);
                point.put("query_type", values.containsKey("floor") ? "floor_snapshot" : "building_count");
                point.put("day", ((List<?>) days).get(i)); point.put("time", ((List<?>) times).get(i));
                conditions.add(parse(point, false));
            }
            return new QueryRequest(conditions, null);
        }
        if (!"time_range".equals(values.get("query_type"))) {
            return QueryRequest.single(parse(values, questionUsesScreenTime));
        }
        int end = time(values, "end_time", true);
        values.remove("end_time");
        values.put("query_type", values.containsKey("floor") ? "floor_snapshot" : "building_count");
        QueryCondition start = parse(values, false);
        if (start.usesScreenTime() || end <= start.getTimeMinutes()) {
            throw new IllegalArgumentException("같은 요일의 시작 시각과 종료 시각을 지정해 주세요.");
        }
        return QueryRequest.range(start, end);
    }

    Map<String, Object> read(String json) {
        if (json == null || json.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("조회 조건 JSON 길이가 올바르지 않습니다.");
        }
        return new Reader(json).readObject();
    }

    /** 의미 계층의 선택적 층 값만 null로 받을 수 있다. 기존 내부 조회 JSON은 그대로 엄격하게 읽는다. */
    Map<String, Object> readSemantic(String json) {
        if (json == null || json.length() > MAX_LENGTH)
            throw new IllegalArgumentException("조회 조건 JSON 길이가 올바르지 않습니다.");
        java.util.regex.Matcher fenced=java.util.regex.Pattern.compile("\\A```(?:json)?[ \\t]*\\R([\\s\\S]*)\\R```\\z").matcher(json.strip());
        if(fenced.matches())json=fenced.group(1);
        Map<String,Object> fields = new Reader(json, true).readObject();
        validateSemanticNulls(fields, "");
        return fields;
    }
    private static void validateSemanticNulls(Object value, String path) {
        if (value == null) {
            if (!"floor".equals(path) && !"changes.floor".equals(path))
                throw new IllegalArgumentException("null은 선택적 floor/changes.floor에만 허용합니다. 다른 선택 필드는 생략하세요.");
        } else if (value instanceof Map) {
            for (Map.Entry<?,?> entry : ((Map<?,?>)value).entrySet())
                validateSemanticNulls(entry.getValue(), path.isEmpty() ? (String)entry.getKey() : path+"."+entry.getKey());
        } else if (value instanceof List) {
            for (Object item : (List<?>)value) validateSemanticNulls(item,path+"[]");
        }
    }

    private QueryCondition parse(Map<String, Object> values, boolean questionUsesScreenTime) {
        for (String key : values.keySet()) {
            if (!FIELDS.contains(key)) throw new IllegalArgumentException("허용되지 않은 조회 조건 필드입니다: " + key);
        }
        String typeText = string(values, "query_type", true);
        QueryCondition.Type type = type(typeText);
        boolean screen = bool(values, "use_screen_time");
        if (questionUsesScreenTime && type != QueryCondition.Type.COMPARE) {
            // 질문 자체에서 시점 생략을 확인한 경우만 모델이 추가한 요일·시각을 버린다.
            values.remove("day");
            values.remove("time");
            screen = true;
        } else if (type != QueryCondition.Type.CURRENT_SUMMARY && type != QueryCondition.Type.COMPARE
                && !values.containsKey("day") && !values.containsKey("time")) {
            screen = true;
        }
        if (type == QueryCondition.Type.CURRENT_SUMMARY && !screen) {
            throw new IllegalArgumentException("현재 선택 결과는 화면 시점으로만 조회할 수 있습니다.");
        }
        if (screen && (values.containsKey("day") || values.containsKey("time"))) {
            throw new IllegalArgumentException("화면 시점과 명시 시점을 함께 지정할 수 없습니다.");
        }
        String day = string(values, "day", !screen);
        int time = screen ? -1 : time(values, "time", true);
        boolean comparisonScreen = bool(values, "comparison_use_screen_time");
        if (comparisonScreen && (values.containsKey("comparison_day") || values.containsKey("comparison_time"))) {
            throw new IllegalArgumentException("비교 화면 시점과 명시 시점을 함께 지정할 수 없습니다.");
        }
        if (type != QueryCondition.Type.COMPARE && (comparisonScreen || values.containsKey("comparison_day")
                || values.containsKey("comparison_time"))) {
            throw new IllegalArgumentException("비교 시점은 두 시점 비교에서만 지정할 수 있습니다.");
        }
        String comparisonDay = null;
        int comparisonTime = -1;
        if (type == QueryCondition.Type.COMPARE) {
            comparisonDay = string(values, "comparison_day", !comparisonScreen);
            comparisonTime = comparisonScreen ? -1 : time(values, "comparison_time", true);
        }
        String building = string(values, "building_id", type != QueryCondition.Type.CURRENT_SUMMARY);
        String floor = string(values, "floor", type == QueryCondition.Type.FLOOR_SNAPSHOT);
        if (floor != null && type != QueryCondition.Type.FLOOR_SNAPSHOT && type != QueryCondition.Type.COMPARE) {
            throw new IllegalArgumentException("층 지정은 단일 층 조회와 두 시점 비교에 사용할 수 있습니다.");
        }
        String metric = string(values, "metric", true);
        QueryCondition.Metric parsedMetric;
        if ("occupancy_ratio".equals(metric)) parsedMetric = QueryCondition.Metric.OCCUPANCY_RATIO;
        else if ("count".equals(metric)) parsedMetric = QueryCondition.Metric.COUNT;
        else {
            throw new IllegalArgumentException("지원하지 않는 조회 지표입니다: " + metric);
        }
        return new QueryCondition(type, day, time, screen, comparisonDay, comparisonTime,
                comparisonScreen, building, targets(values), parsedMetric, floor);
    }

    /** 외부 문자열을 프로그램이 허용한 질의 유형에만 대응시킨다. */
    private QueryCondition.Type type(String text) {
        if ("snapshot_rank".equals(text)) return QueryCondition.Type.SNAPSHOT_RANK;
        if ("building_count".equals(text)) return QueryCondition.Type.BUILDING_COUNT;
        if ("floor_snapshot".equals(text)) return QueryCondition.Type.FLOOR_SNAPSHOT;
        if ("compare".equals(text)) return QueryCondition.Type.COMPARE;
        if ("current_summary".equals(text)) return QueryCondition.Type.CURRENT_SUMMARY;
        throw new IllegalArgumentException("지원하지 않는 조회 종류입니다: " + text);
    }

    /** 대상 배열의 형식, 허용값과 중복을 확인한다. */
    private List<QueryCondition.Target> targets(Map<String, Object> values) {
        Object value = values.get("targets");
        if (!(value instanceof List) || ((List<?>) value).isEmpty()) {
            throw new IllegalArgumentException("조회 대상 배열이 필요합니다.");
        }
        List<QueryCondition.Target> targets = new ArrayList<QueryCondition.Target>();
        for (Object item : (List<?>) value) {
            if (!(item instanceof String)) throw new IllegalArgumentException("조회 대상은 문자열이어야 합니다.");
            String text = (String) item;
            QueryCondition.Target target;
            if ("floor".equals(text)) target = QueryCondition.Target.FLOOR;
            else if ("stair".equals(text)) target = QueryCondition.Target.STAIR;
            else if ("walk".equals(text)) target = QueryCondition.Target.WALK;
            else throw new IllegalArgumentException("지원하지 않는 조회 대상입니다: " + text);
            if (targets.contains(target)) throw new IllegalArgumentException("조회 대상이 중복됩니다: " + text);
            targets.add(target);
        }
        return targets;
    }

    private String string(Map<String, Object> values, String name, boolean required) {
        Object value = values.get(name);
        if (value == null && !required) return null;
        if (!(value instanceof String) || ((String) value).trim().isEmpty()) {
            throw new IllegalArgumentException("문자열 조회 조건이 필요합니다: " + name);
        }
        return (String) value;
    }

    /** HH:mm 형식과 시·분 범위를 확인한 뒤 분 단위 값으로 바꾼다. */
    private int time(Map<String, Object> values, String name, boolean required) {
        String value = string(values, name, required);
        if (!value.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")) {
            throw new IllegalArgumentException("시각 조회 조건이 올바르지 않습니다: " + name);
        }
        try {
            int minutes = Schedule.parseTime(value);
            if (minutes < 0 || minutes >= 24 * 60) throw new IllegalArgumentException();
            return minutes;
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("시각 조회 조건이 올바르지 않습니다: " + name);
        }
    }

    private boolean bool(Map<String, Object> values, String name) {
        Object value = values.get(name);
        if (value == null) return false;
        if (!(value instanceof Boolean)) throw new IllegalArgumentException("참·거짓 조회 조건이 필요합니다: " + name);
        return ((Boolean) value).booleanValue();
    }

    /** 조회 조건에 필요한 JSON 자료형만 읽는 작은 문법 분석기. */
    private static final class Reader {
        private final String text;
        private int index;
        private final boolean semantic;

        Reader(String text) { this(text,false); }
        Reader(String text, boolean semantic) { this.text = text; this.semantic = semantic; }

        /** 중첩 참조도 읽되 깊이·길이·중복 키를 제한한다. 실행 필드는 별도로 검사한다. */
        Map<String, Object> readObject() {
            skip(); Map<String, Object> result = object(0); skip();
            if (index != text.length()) throw error("조회 조건 JSON 뒤에 불필요한 값이 있습니다.");
            return result;
        }
        private Map<String, Object> object(int depth) {
            if (depth > 8) throw error("JSON 중첩이 너무 깊습니다.");
            expect('{'); skip(); Map<String, Object> result = new HashMap<String, Object>();
            while (!peek('}')) {
                String key = string(); skip(); expect(':'); skip();
                if (result.containsKey(key)) throw error("조회 조건 키가 중복됩니다: " + key);
                result.put(key, value(depth + 1)); skip();
                if (peek('}')) break;
                expect(','); skip();
                if (peek('}')) throw error("JSON 객체의 마지막 쉼표는 허용되지 않습니다.");
            }
            expect('}'); return result;
        }
        private Object value(int depth) {
            if (depth > 8) throw error("JSON 중첩이 너무 깊습니다.");
            if (peek('"')) return string();
            if (peek('{')) return object(depth);
            if (peek('[')) return array(depth);
            if (text.startsWith("true", index)) { index += 4; return Boolean.TRUE; }
            if (text.startsWith("false", index)) { index += 5; return Boolean.FALSE; }
            if (text.startsWith("null", index)) {
                if (!semantic) throw error("null 조건은 지원하지 않습니다. 선택 필드는 null 대신 생략하세요.");
                index += 4; return null;
            }
            int start = index;
            if (peek('-')) index++;
            while (index < text.length() && text.charAt(index) >= '0' && text.charAt(index) <= '9') index++;
            String number = text.substring(start, index);
            if (!number.matches("-?(0|[1-9][0-9]*)")) throw error("허용되지 않은 JSON 값입니다.");
            try { return Integer.valueOf(number); }
            catch (NumberFormatException invalid) { throw error("JSON 정수 범위가 너무 큽니다."); }
        }
        private List<Object> array(int depth) {
            expect('['); skip(); List<Object> result = new ArrayList<Object>();
            while (!peek(']')) {
                result.add(value(depth + 1)); skip();
                if (peek(']')) break;
                expect(','); skip();
                if (peek(']')) throw error("JSON 배열의 마지막 쉼표는 허용되지 않습니다.");
            }
            expect(']'); return result;
        }

        /** JSON 이스케이프를 처리해 문자열 값을 복원한다. */
        private String string() {
            expect('"'); StringBuilder result = new StringBuilder();
            while (index < text.length() && text.charAt(index) != '"') {
                char c = text.charAt(index++);
                if (c != '\\') {
                    if (c < 0x20 || Character.isLowSurrogate(c)) {
                        throw error("JSON 문자열 문자가 올바르지 않습니다.");
                    }
                    if (Character.isHighSurrogate(c)) {
                        if (index >= text.length() || !Character.isLowSurrogate(text.charAt(index))) {
                            throw error("JSON 유니코드 쌍이 올바르지 않습니다.");
                        }
                        result.append(c).append(text.charAt(index++));
                    } else result.append(c);
                    continue;
                }
                if (index >= text.length()) throw error("JSON 문자열 이스케이프가 끝나지 않았습니다.");
                char escaped = text.charAt(index++);
                if (escaped == '"' || escaped == '\\' || escaped == '/') result.append(escaped);
                else if (escaped == 'b') result.append('\b');
                else if (escaped == 'f') result.append('\f');
                else if (escaped == 'n') result.append('\n');
                else if (escaped == 'r') result.append('\r');
                else if (escaped == 't') result.append('\t');
                else if (escaped == 'u') {
                    char decoded = unicode();
                    if (Character.isHighSurrogate(decoded)) {
                        if (index + 2 > text.length() || text.charAt(index++) != '\\'
                                || text.charAt(index++) != 'u') {
                            throw error("JSON 유니코드 쌍이 올바르지 않습니다.");
                        }
                        char low = unicode();
                        if (!Character.isLowSurrogate(low)) throw error("JSON 유니코드 쌍이 올바르지 않습니다.");
                        result.append(decoded).append(low);
                    } else if (Character.isLowSurrogate(decoded)) {
                        throw error("JSON 유니코드 쌍이 올바르지 않습니다.");
                    } else result.append(decoded);
                }
                else throw error("지원하지 않는 JSON 이스케이프입니다.");
            }
            expect('"'); return result.toString();
        }

        /** 네 자리 16진수 이스케이프를 읽고 잘못된 숫자는 거부한다. */
        private char unicode() {
            if (index + 4 > text.length()) throw error("JSON 유니코드 이스케이프가 짧습니다.");
            int value = 0;
            for (int i = 0; i < 4; i++) {
                char c = text.charAt(index++);
                int digit = c >= '0' && c <= '9' ? c - '0'
                        : c >= 'a' && c <= 'f' ? c - 'a' + 10
                        : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
                if (digit < 0) throw error("JSON 유니코드 이스케이프가 올바르지 않습니다.");
                value = value * 16 + digit;
            }
            return (char) value;
        }

        private void skip() { while (index < text.length() && Character.isWhitespace(text.charAt(index))) index++; }
        private boolean peek(char expected) { return index < text.length() && text.charAt(index) == expected; }
        private void expect(char expected) { if (!peek(expected)) throw error("JSON 형식이 올바르지 않습니다."); index++; }
        private IllegalArgumentException error(String message) { return new IllegalArgumentException(message); }
    }
}
