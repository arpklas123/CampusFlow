package campusflow.simulation.query;

import campusflow.io.Json;
import campusflow.model.Days;
import campusflow.model.Schedule;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 모델의 의미 표현을 참조·등록값으로 확정한다. 자연문을 정규식으로 다시 해석하지 않는다. */
final class SemanticQueryAdapter {
    record Resolved(QueryRequest request, QueryScreenContext screen, List<ValidatedQuery> queries, String context, boolean usesPending, ValidatedQuery focus) {
        Resolved(QueryRequest request, QueryScreenContext screen, List<ValidatedQuery> queries, String context, boolean usesPending) {
            this(request, screen, queries, context, usesPending, null);
        }
        Resolved withAnswer(QueryFlow.ChatAnswer answer) {
            if (request.route() != null) return new Resolved(request,screen,queries,context,usesPending,answer.getFirstQuery());
            if (request.view() != null) {
                boolean unique = request.view().kind() == CampusReadRequest.Kind.ELEVATOR
                        || request.view().kind() == CampusReadRequest.Kind.RANK && !answer.getSnapshotSections().isEmpty()
                        && answer.getSnapshotSections().get(0).rows().size() == 1;
                return new Resolved(request, screen, queries, context, usesPending, unique ? answer.getFirstQuery() : null);
            }
            if (!request.buildingRanking()) return this;
            int leaders = answer.getSnapshotSections().isEmpty() ? 0 : answer.getSnapshotSections().get(0).rows().size();
            return new Resolved(request, screen, queries, context, usesPending, leaders == 1 ? answer.getFirstQuery() : null);
        }
        Resolved { queries = List.copyOf(queries); }
    }
    static final class Unavailable extends IllegalArgumentException {
        Unavailable(String message) { super(message); }
    }
    static final class Missing extends IllegalArgumentException {
        final String operation; final List<String> slots; final String answer;
        String draft="";
        Missing(String operation,String slot) { this(operation,slot,"compare"); }
        Missing(String operation,String slot,String answer) { this.operation=operation; this.slots=List.of(slot); this.answer=answer; }
    }
    private boolean usesPending;
    private final QueryFlow flow;
    private final QueryScreenContext screen;
    private final QueryScreenContext pending;
    private final Resolved previous;
    private final String revision;

    SemanticQueryAdapter(QueryFlow flow, QueryScreenContext screen, QueryScreenContext pending, Resolved previous) {
        this(flow,screen,pending,previous,"");
    }
    SemanticQueryAdapter(QueryFlow flow,QueryScreenContext screen,QueryScreenContext pending,Resolved previous,String revision) {
        this.flow=flow;this.screen=screen;this.pending=pending;this.previous=previous;this.revision=revision;
    }

    /** 정정은 검증된 이전 의미에 명시한 변경만 적용한다. 원문 문장 패턴은 검사하지 않는다. */
    Resolved revise(Map<String, Object> fields) {
        if (previous == null) throw new Unavailable("이어받을 조회가 없어요. 조회할 장소와 시점을 알려주세요.");
        requireKeys(fields, "changes");
        Map<String, Object> changes = object(fields.get("changes"));
        requireKeys(changes, "place", "floor", "at", "metric", "subjects", "points", "day", "window", "criterion", "operation", "car", "from_floor", "to_floor", "arrive_by", "answer", "floor_scope", "point_changes");
        if(changes.containsKey("point_changes")) {
            if(changes.containsKey("points"))throw new IllegalArgumentException("points와 point_changes를 동시에 지정할 수 없습니다.");
            Map<String,Object> baseline=new QueryJsonParser().read(previous.context());
            if(!List.of("compare","series").contains(baseline.get("operation")))
                throw new IllegalArgumentException("point_changes는 이전 비교/여러 시점 조회에만 사용합니다.");
            changes.put("points",revisePoints(baseline.get("points"),changes.remove("point_changes")));
        }
        if (changes.containsKey("floor") && changes.get("floor") == null) {
            if (changes.containsKey("floor_scope") && !"all".equals(changes.get("floor_scope")))
                throw new IllegalArgumentException("floor=null은 층 제한 해제이므로 floor_scope=single과 함께 쓸 수 없습니다.");
            changes.remove("floor"); changes.put("floor_scope", "all");
        }
        if ("@previous".equals(changes.get("floor"))) {
            if (previous().getSelectedFloor() == null) throw new Unavailable("이전 결과에 단일 층이 없어요. 조회할 층을 알려주세요.");
            changes.put("floor", previous().getSelectedFloor().getDisplayLabel());
        }
        Map<String, Object> candidate = new QueryJsonParser().read(revision.isEmpty()?previous.context():revision);
        boolean selection = "selection".equals(candidate.get("operation"));
        if (selection) requireKeys(changes, "metric", "at");
        String rankOperation = null;
        // 이미 확정한 비교/구간 기능을 다시 명시한 후속은 기능 전환이 아니다.
        if (changes.containsKey("operation") && changes.get("operation").equals(candidate.get("operation"))
                && List.of("compare","series","peak","range").contains(candidate.get("operation"))) changes.remove("operation");
        if (changes.containsKey("operation")) {
            String before = text(candidate.get("operation"));
            String next = text(changes.remove("operation"));
            if (!snapshotOperation(before) || !snapshotOperation(next)) throw invalid();
            boolean needsPlace = "count".equals(next) || "floor".equals(next) || "most_people".equals(next) || "highest_occupancy".equals(next) || "route_compare".equals(next) || "rank".equals(next);
            if (needsPlace && !candidate.containsKey("place") && !changes.containsKey("place"))
                candidate.put("place", previous().getBuilding().getName());
            boolean nextRank = "rank".equals(next) || "most_people".equals(next) || "highest_occupancy".equals(next);
            boolean globalRank = "building_rank".equals(next) || "campus_rank".equals(next);
            if (!needsPlace && !"elevator".equals(next)) candidate.remove("place");
            if (!"floor".equals(next)) candidate.remove("floor");
            if (!"route_compare".equals(next)) for(String field:List.of("from_floor","to_floor","arrive_by","answer"))candidate.remove(field);
            if (!nextRank && !"campus_rank".equals(next)) candidate.remove("subjects");
            if (!"elevator".equals(next)) candidate.remove("car");
            if (nextRank) {
                rankOperation = next;
                String inheritedMetric = candidate.containsKey("metric") ? text(candidate.get("metric"))
                        : "highest_occupancy".equals(before) ? "occupancy_ratio" : "count";
                candidate.remove("metric");
                if ("rank".equals(next) && !changes.containsKey("metric") && !changes.containsKey("criterion"))
                    candidate.put("metric", inheritedMetric);
            }
            else if (globalRank || "floor".equals(next)) {
                if ("highest_occupancy".equals(before)) candidate.put("metric", "occupancy_ratio");
                else if ("most_people".equals(before)) candidate.put("metric", "count");
            } else candidate.remove("metric");
            if ("floor".equals(next) && !candidate.containsKey("floor") && !changes.containsKey("floor")
                    && previous().getSelectedFloor() != null) candidate.put("floor", previous().getSelectedFloor().getDisplayLabel());
            candidate.put("operation", next);
        } else if ("count".equals(candidate.get("operation")) && changes.containsKey("floor")) {
            // 전체 조회에 특정 층 조건을 추가하면 장소·시각을 보존한 층 조회다.
            candidate.put("operation", "floor");
        }
        if (changes.containsKey("criterion")) {
            String metric = metricForCriterion(text(changes.remove("criterion")));
            if (changes.containsKey("metric") && !metric.equals(changes.get("metric")))
                throw new IllegalArgumentException("metric과 criterion은 같은 기준이어야 합니다.");
            changes.put("metric", metric);
        }
        for (String field : Arrays.asList("at", "window", "arrive_by")) {
            if (!(changes.get(field) instanceof Map) || !(candidate.get(field) instanceof Map)) continue;
            Map<String, Object> update = object(changes.get(field));
            // 기준 자체를 명시한 시점은 전체 참조다. 시각/요일만 바꾸면 나머지를 보존한다.
            if (!"window".equals(field) && (update.containsKey("basis") || update.containsKey("offset_days"))) continue;
            Map<String, Object> merged = object(candidate.get(field));
            merged.putAll(update); changes.put(field, merged);
        }
        if ("all".equals(changes.get("floor_scope"))) {
            candidate.remove("floor");
            if ("floor".equals(candidate.get("operation"))) candidate.put("operation", "count");
        }
        if (changes.containsKey("place") && candidate.containsKey("floor") && !changes.containsKey("floor")) {
            String nextPlace = place(changes.get("place"));
            if (flow.resolveReadPlace(nextPlace) != previous().getBuilding())
                throw new IllegalArgumentException("건물 변경 시 이전 층을 자동 적용할 수 없습니다. floor를 명시하거나 floor_scope=all로 전체 층을 선택하세요.");
        }
        // 순위의 기준만 정정하면 장소·시점을 보존하고 정규화된 순위 기능으로 바꾼다.
        if (changes.containsKey("metric") && rankOperation == null
                && ("most_people".equals(candidate.get("operation")) || "highest_occupancy".equals(candidate.get("operation"))))
            candidate.put("operation", "rank");
        candidate.putAll(changes);
        Resolved resolved;
        try { resolved=selection?reviseSelection(candidate):resolve(candidate); }
        catch(Missing missing) {
            if("route_compare".equals(candidate.get("operation")) && previous.request().route()!=null)
                missing.draft=routeDraft(candidate);
            throw missing;
        }
        // 재확인·조건 취소의 결과가 이전과 같아도 유효한 읽기 조회다.
        return resolved;
    }

    /** 선택 객체는 원래 화면에서 보존하고, 정정한 지표/시각으로만 다시 조회한다. */
    private Resolved reviseSelection(Map<String, Object> candidate) {
        QueryScreenContext captured = previous.screen();
        Map<String, Object> time = at(candidate.get("at"));
        QueryCondition point = new QueryJsonParser().parseRequest(internal("building_count",
                previous().getBuilding().getId(), time, Collections.<Object>singletonList("floor"), "count", null), false)
                .conditions().get(0);
        QueryScreenContext frozen = new QueryScreenContext(point.getDay(), point.getTimeMinutes(),
                captured.getSelectedBuilding(), captured.getSelectedFloor(), captured.getSelectedLink());
        Map<String, Object> selection = new HashMap<String, Object>();
        selection.put("operation", "selection"); selection.put("metric", candidate.get("metric"));
        Resolved resolved = new SemanticQueryAdapter(flow, frozen, pending, previous).resolve(selection);
        return new Resolved(resolved.request(), resolved.screen(), resolved.queries(), resolved.context(),
                usesPending || resolved.usesPending());
    }

    Resolved resolve(Map<String, Object> source) {
        Map<String, Object> fields = new HashMap<String, Object>(source);
        String operation = text(fields.remove("operation"));
        if ("campus_summary".equals(operation) || "campus_rank".equals(operation) || "elevator".equals(operation))
            return resolveRead(operation, fields);
        if ("route_compare".equals(operation)) return resolveRoute(fields);
        boolean selection = "selection".equals(operation);
        boolean buildingRanking = "building_rank".equals(operation);
        boolean ranked = "rank".equals(operation) || "most_people".equals(operation) || "highest_occupancy".equals(operation);
        String floor = optional(fields.remove("floor"));
        if ("@previous".equals(floor))
            throw new IllegalArgumentException("execute의 floor=@previous는 허용되지 않습니다. 새 조회는 층을 명시하거나 생략하고, 이전 층 유지 후속은 revise를 사용하세요.");
        String floorScope = optional(fields.remove("floor_scope"));
        if (floorScope != null && !"all".equals(floorScope) && !"single".equals(floorScope))
            throw new IllegalArgumentException("floor_scope는 all 또는 single이어야 합니다.");
        if ("all".equals(floorScope) && floor != null || "single".equals(floorScope) && floor == null
                || ranked && "single".equals(floorScope) || (selection || buildingRanking) && floorScope != null)
            throw new IllegalArgumentException("floor_scope와 floor/operation의 범위가 다릅니다. 전체 층은 floor_scope=all이며 floor를 생략합니다.");
        boolean hasMetric = fields.containsKey("metric");
        String metric = hasMetric ? text(fields.remove("metric")) : "count";
        if (fields.containsKey("criterion")) {
            String normalized = metricForCriterion(text(fields.remove("criterion")));
            if (hasMetric && !metric.equals(normalized))
                throw new IllegalArgumentException("metric과 criterion은 같은 기준이어야 합니다.");
            metric = normalized; hasMetric = true;
        }
        if (ranked) {
            if ("rank".equals(operation)) {
                if (!hasMetric) throw new IllegalArgumentException("rank에는 metric=count 또는 occupancy_ratio가 필요합니다.");
                if (!"count".equals(metric) && !"occupancy_ratio".equals(metric)) throw invalid();
                operation = "count".equals(metric) ? "most_people" : "highest_occupancy";
            } else {
                String expected = "most_people".equals(operation) ? "count" : "occupancy_ratio";
                if (hasMetric && !metric.equals(expected)) throw rankConflict();
                metric = expected;
            }
        }
        Object place = fields.remove("place");
        String building = selection || buildingRanking ? null : place(place);
        List<Object> subjects = Collections.<Object>singletonList("floor");
        if (ranked) subjects = subjects(fields.remove("subjects"));
        else if (fields.containsKey("subjects") && List.of("compare", "series", "peak", "range").contains(operation)) {
            subjects = subjects(fields.remove("subjects"));
            if (!subjects.equals(List.of("floor")))
                throw new IllegalArgumentException("건물 내 비교·추이·구간 조회의 subjects는 [floor]만 지원합니다.");
        }
        List<QueryCondition> conditions = new ArrayList<QueryCondition>();
        Integer end = null;
        QueryScreenContext executionScreen = screen;
        if (buildingRanking) {
            if (place != null || floor != null) throw invalid();
            Map<String, Object> time = at(fields.remove("at"));
            for (String name : flow.semanticBuildings())
                conditions.add(new QueryJsonParser().parseRequest(internal("building_count", name, time,
                        subjects, "count", null), false).conditions().get(0));
            if (conditions.isEmpty()) throw new Unavailable("비교할 등록 강의동이 없습니다.");
            if (!"count".equals(metric) && !"occupancy_ratio".equals(metric)) throw invalid();
            // 전체 순위도 기존 건물 등록·시각 검증을 재사용한다.
        } else if (selection) {
            if (place != null || floor != null) throw invalid();
            Map<String, Object> query = internal("current_summary", null, null, subjects, metric, null);
            query.put("use_screen_time", Boolean.TRUE);
            conditions.add(new QueryJsonParser().parseRequest(query, false).conditions().get(0));
        } else if ("peak".equals(operation) || "range".equals(operation)) {
            String day = day(fields.remove("day"));
            Object window = fields.remove("window");
            Map<String, Object> bounds;
            if ("whole_day".equals(window) || window == null && "peak".equals(operation)) {
                bounds = new QueryJsonParser().read(flow.semanticTimeWindow());
            } else bounds = object(window);
            requireKeys(bounds, "start", "end");
            String start = text(bounds.get("start")), finish = text(bounds.get("end"));
            Map<String, Object> at = new HashMap<String, Object>();
            at.put("day", day); at.put("time", start);
            Map<String, Object> query = internal("time_range", building, at, subjects, metric, floor);
            query.put("end_time", finish);
            QueryRequest request = new QueryJsonParser().parseRequest(query, false);
            conditions.addAll(request.conditions()); end = request.endMinute();
        } else if ("compare".equals(operation) || "series".equals(operation)) {
            Object points = fields.remove("points");
            if (!(points instanceof List) || ((List<?>) points).size() < 2 || ((List<?>) points).size() > 8
                    || "compare".equals(operation) && ((List<?>) points).size() != 2) throw invalid();
            List<Map<String, Object>> times = new ArrayList<Map<String, Object>>();
            for (Object point : (List<?>) points) times.add(at(point));
            if ("compare".equals(operation)) {
                Map<String, Object> query = internal("compare", building, times.get(0), subjects, metric, floor);
                query.put("comparison_day", times.get(1).get("day"));
                query.put("comparison_time", times.get(1).get("time"));
                conditions.add(new QueryJsonParser().parseRequest(query, false).conditions().get(0));
            } else for (Map<String, Object> time : times) {
                conditions.add(new QueryJsonParser().parseRequest(internal(floor == null ? "building_count" : "floor_snapshot",
                        building, time, subjects, metric, floor), false).conditions().get(0));
            }
        } else {
            String type;
            if ("count".equals(operation)) { type = floor == null ? "building_count" : "floor_snapshot"; if (floor != null) operation = "floor"; }
            else if ("floor".equals(operation)) { if (floor == null) throw invalid(); type = "floor_snapshot"; }
            else if (ranked) { if (floor != null) throw invalid(); type = "snapshot_rank"; }
            else throw invalid();
            conditions.add(new QueryJsonParser().parseRequest(internal(type, building, at(fields.remove("at")),
                    subjects, metric, floor), false).conditions().get(0));
        }
        if (!fields.isEmpty()) throw unexpected(fields);
        List<ValidatedQuery> validated = new ArrayList<ValidatedQuery>();
        for (QueryCondition condition : conditions) {
            try { validated.add(flow.validateSemantic(condition, executionScreen)); }
            catch (IllegalArgumentException invalid) {
                throw new Unavailable("조회 장소·층·지표 또는 시각이 지원 범위와 맞지 않아요. 조건을 확인해 주세요.");
            }
        }
        QueryRequest request = new QueryRequest(conditions, end, buildingRanking, metric);
        return new Resolved(request, executionScreen, validated, context(operation, validated, request), usesPending);
    }

    private Resolved resolveRoute(Map<String,Object> fields) {
        requireKeys(fields,"place","from_floor","to_floor","at","arrive_by","answer");
        String answer=fields.containsKey("answer")?text(fields.get("answer")):"compare";
        RouteComparisonRequest.Answer requested;
        try { requested=RouteComparisonRequest.Answer.valueOf(answer.toUpperCase(java.util.Locale.ROOT)); }
        catch(IllegalArgumentException invalid){throw invalid();}
        if(fields.get("at") instanceof Map) {
            Map<String,Object> point=object(fields.get("at"));
            boolean shifted=point.get("offset_days") instanceof Number && ((Number)point.get("offset_days")).intValue()!=0;
            boolean otherDay=point.containsKey("day") && (screen==null || !point.get("day").equals(screen.getDay()));
            if(!point.containsKey("clock") || "reference".equals(point.get("clock"))&&(shifted||otherDay))throw new Missing("route_compare","clock",answer);
        }
        for(String field:List.of("place","from_floor","to_floor"))if(!fields.containsKey(field))throw new Missing("route_compare",field,answer);
        if(fields.containsKey("arrive_by")&&(!fields.containsKey("at")||implicitClock(fields.get("at"))))throw new Missing("route_compare","clock",answer);
        campusflow.model.Building building=flow.resolveReadPlace(place(fields.get("place")));
        campusflow.model.Floor origin=routeFloor(building,fields.get("from_floor")), destination=routeFloor(building,fields.get("to_floor"));
        Map<String,Object> start=at(fields.containsKey("at")?fields.get("at"):"screen");
        Integer deadline=null;
        Map<String,Object> end=null;
        if(fields.containsKey("arrive_by")) {
            end=at(fields.get("arrive_by"));
            if(!start.get("day").equals(end.get("day")))throw new Unavailable("출발과 도착 기한은 같은 요일이어야 합니다. 다른 날의 이동은 지원하지 않습니다.");
            deadline=clockMinute(text(end.get("time")));
        }
        RouteComparisonRequest route=flow.validateRoute(new RouteComparisonRequest(text(start.get("day")),clockMinute(text(start.get("time"))),building,origin,destination,deadline,requested));
        List<ValidatedQuery> anchors=new ArrayList<ValidatedQuery>();
        for(campusflow.model.Floor floor:List.of(origin,destination)) {
            QueryCondition condition=new QueryJsonParser().parseRequest(internal("floor_snapshot",building.getId(),start,List.of("floor"),"count",floor.getLabel()),false).conditions().get(0);
            anchors.add(flow.validateSemantic(condition,screen));
        }
        Map<String,Object> canonical=new HashMap<String,Object>();
        canonical.put("operation","route_compare");canonical.put("answer",answer);canonical.put("place",building.getName());
        canonical.put("from_floor",origin.getDisplayLabel());canonical.put("to_floor",destination.getDisplayLabel());
        canonical.put("at",canonicalTime(start));
        if(end!=null)canonical.put("arrive_by",canonicalTime(end));
        return new Resolved(QueryRequest.route(route),screen,anchors,jsonObject(canonical),usesPending);
    }
    /** 이전 경로를 기반으로 한 미완성 정정만 저장한다. 미확정 clock은 임의로 채우지 않는다. */
    private String routeDraft(Map<String,Object> source) {
        Map<String,Object> draft=new HashMap<String,Object>(source);
        campusflow.model.Building building=flow.resolveReadPlace(place(source.get("place")));
        draft.put("place",building.getName());
        draft.put("from_floor",routeFloor(building,source.get("from_floor")).getDisplayLabel());
        draft.put("to_floor",routeFloor(building,source.get("to_floor")).getDisplayLabel());
        Map<String,Object> raw=source.get("at") instanceof Map?object(source.get("at")):Map.of("basis",text(source.get("at")));
        Map<String,Object> point=new HashMap<String,Object>();
        String resolvedDay=raw.containsKey("day")?supportedDay(text(raw.get("day")))
                :offsetDay(reference(text(raw.get("basis"))),raw.get("offset_days"));
        point.put("day",resolvedDay);
        if(raw.containsKey("clock")&&!"reference".equals(raw.get("clock")))point.put("clock",text(raw.get("clock")));
        draft.put("at",point);
        if(source.containsKey("arrive_by"))draft.put("arrive_by",canonicalTime(at(source.get("arrive_by"))));
        return jsonObject(draft);
    }

    private static boolean implicitClock(Object value) {
        if(!(value instanceof Map))return true;
        Object clock=object(value).get("clock");
        return clock==null || "reference".equals(clock);
    }
    private campusflow.model.Floor routeFloor(campusflow.model.Building building,Object raw) {
        String value=text(raw);
        if("@previous".equals(value)) {
            if(previous().getSelectedFloor()==null)throw new Unavailable("이전 결과에 단일 층이 없습니다. 출발·도착 층을 알려주세요.");
            value=previous().getSelectedFloor().getDisplayLabel();
        }
        return flow.resolveRouteFloor(building,value);
    }
    private static Map<String,Object> canonicalTime(Map<String,Object> time) {
        Map<String,Object> value=new HashMap<String,Object>();value.put("day",time.get("day"));value.put("clock",time.get("time"));return value;
    }

    private Resolved resolveRead(String operation, Map<String, Object> fields) {
        requireKeys(fields, "at", "place", "car", "metric", "criterion", "subjects");
        Map<String, Object> time = at(fields.remove("at"));
        boolean ranked = "campus_rank".equals(operation), elevator = "elevator".equals(operation);
        boolean hasMetric = fields.containsKey("metric");
        String metricText = hasMetric ? text(fields.remove("metric")) : "count";
        if (fields.containsKey("criterion")) {
            String expected = metricForCriterion(text(fields.remove("criterion")));
            if (hasMetric && !metricText.equals(expected))
                throw new IllegalArgumentException("metric과 criterion은 같은 기준이어야 합니다.");
            metricText = expected;
        }
        QueryCondition.Metric metric = "count".equals(metricText) ? QueryCondition.Metric.COUNT
                : "occupancy_ratio".equals(metricText) ? QueryCondition.Metric.OCCUPANCY_RATIO : null;
        if (metric == null) throw invalid();
        QueryCondition.Target target = null;
        if (ranked) {
            List<Object> targets = subjects(fields.remove("subjects"));
            if (targets.size() != 1) throw invalid();
            String value = text(targets.get(0));
            target = "floor".equals(value) ? QueryCondition.Target.FLOOR : "stair".equals(value) ? QueryCondition.Target.STAIR
                    : "walk".equals(value) ? QueryCondition.Target.WALK : null;
            if (target == null) throw invalid();
        }
        Object rawPlace = fields.remove("place"), rawCar = fields.remove("car");
        if (!elevator && (rawPlace != null || rawCar != null) || !fields.isEmpty()) throw invalid();
        campusflow.model.Building building = rawPlace == null ? null : flow.resolveReadPlace(place(rawPlace));
        campusflow.model.Elevator car = rawCar == null ? null : flow.resolveReadCar(text(rawCar));
        CampusReadRequest view = flow.validateRead(new CampusReadRequest(ranked ? CampusReadRequest.Kind.RANK
                : elevator ? CampusReadRequest.Kind.ELEVATOR : CampusReadRequest.Kind.SUMMARY,
                text(time.get("day")), clockMinute(text(time.get("time"))), target, metric, building, car));
        Map<String,Object> canonical = new HashMap<String,Object>();
        canonical.put("operation",operation); canonical.put("metric",metric.name().toLowerCase(java.util.Locale.ROOT));
        Map<String,Object> point = new HashMap<String,Object>(); point.put("day",view.day()); point.put("clock",Schedule.formatTime(view.minute())); canonical.put("at",point);
        if (view.subject() != null) canonical.put("subjects",List.of(view.subject().name().toLowerCase(java.util.Locale.ROOT)));
        if (view.building() != null) canonical.put("place",view.building().getName());
        if (view.car() != null) canonical.put("car",view.car().getId());
        return new Resolved(QueryRequest.view(view), screen, List.of(), jsonObject(canonical), usesPending);
    }

    private static int clockMinute(String clock) {
        if (!clock.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")) throw invalid();
        return Integer.parseInt(clock.substring(0,2))*60+Integer.parseInt(clock.substring(3));
    }

    private static String jsonObject(Map<String,Object> fields) {
        StringBuilder out = new StringBuilder("{");
        for (String key : Arrays.asList("operation","place","car","metric","subjects","from_floor","to_floor","answer","at","arrive_by")) if (fields.containsKey(key)) {
            if (out.length()>1) out.append(',');
            out.append(Json.quote(key)).append(':'); Object value=fields.get(key);
            if (value instanceof Map) {
                Map<String,Object> point = object(value);
                out.append("{\"day\":").append(Json.quote(text(point.get("day"))));
                if(point.containsKey("clock"))out.append(",\"clock\":").append(Json.quote(text(point.get("clock"))));
                out.append('}');
            } else if (value instanceof List) out.append('[').append(Json.quote(text(((List<?>)value).get(0)))).append(']');
            else out.append(Json.quote(text(value)));
        }
        return out.append('}').toString();
    }

    private String place(Object value) {
        String place = text(value);
        if ("@previous".equals(place)) return previous().getBuilding().getId();
        if ("@screen".equals(place)) {
            if (screen != null && screen.getSelectedBuilding() != null) return screen.getSelectedBuilding().getId();
            if (screen != null && screen.getSelectedFloor() != null) return screen.getSelectedFloor().getBuilding().getId();
            throw new Unavailable("지도에서 조회할 건물을 선택하거나 건물명을 알려주세요.");
        }
        return place;
    }

    /** 시점 번호로 지정한 필드만 바꿔 요일·시각의 짝과 다른 시점의 순서를 보존한다. */
    private List<Object> revisePoints(Object source,Object updates) {
        if(!(source instanceof List)||!(updates instanceof List)||((List<?>)updates).isEmpty())
            throw new IllegalArgumentException("point_changes는 변경할 시점의 index와 변경 필드 배열입니다.");
        List<Object> points=new ArrayList<Object>((List<?>)source);
        Set<Integer> seen=new HashSet<Integer>();
        for(Object item:(List<?>)updates) {
            Map<String,Object> update=object(item);
            requireKeys(update,"index","day","clock","basis","offset_days");
            Object raw=update.remove("index");
            if(!(raw instanceof Integer)||((Integer)raw).intValue()<1||((Integer)raw).intValue()>points.size()||!seen.add((Integer)raw)||update.isEmpty())
                throw new IllegalArgumentException("point_changes.index는 이전 points의1부터 시작하는 중복 없는 번호이며 변경 필드가 필요합니다.");
            int index=((Integer)raw).intValue()-1;
            Map<String,Object> point=update;
            if(!update.containsKey("basis")&&!update.containsKey("offset_days")) {
                point=object(points.get(index));point.putAll(update);
            }
            points.set(index,point);
        }
        return points;
    }

    private Map<String, Object> at(Object value) {
        if (value == null) value = "screen";
        Map<String, Object> result = new HashMap<String, Object>();
        if (value instanceof String) {
            QueryScreenContext reference = reference((String) value);
            result.put("day", supportedDay(reference.getDay()));
            result.put("time", Schedule.formatTime(reference.getTimeMinutes()));
            return result;
        }
        Map<String, Object> point = object(value);
        requireKeys(point, "basis", "day", "offset_days", "clock");
        String basis = optional(point.get("basis"));
        Object explicit = point.get("day"), offset = point.get("offset_days");
        // 참조 기준·요일·일자 이동이 모두 없는 reference는 화면 전체 시점의 축약이다.
        if(basis==null&&explicit==null&&offset==null&&"reference".equals(point.get("clock")))basis="screen";
        QueryScreenContext reference = basis == null ? null : reference(basis);
        if (reference == null && explicit == null)
            throw new IllegalArgumentException("시점에는 day 또는 basis가 필요합니다. 현재 화면 전체는 screen을 사용하세요.");
        if (explicit != null && offset != null) {
            // 의미가 같은 중복 표기만 정규화한다. 모순되는 요일은 추정하지 않는다.
            if (reference != null) {
                if (!supportedDay(text(explicit)).equals(offsetDay(reference, offset)))
                    throw new IllegalArgumentException("명시 day와 기준일+offset_days가 충돌합니다. 의도한 요일 하나로 확정하세요.");
            } else if (!(offset instanceof Integer) || ((Integer)offset).intValue()!=0)
                throw new IllegalArgumentException("기준 없는 day/offset_days 동시 지정은 offset_days=0만 허용합니다.");
        }
        result.put("day", explicit != null ? supportedDay(text(explicit)) : offsetDay(reference, offset));
        String clock = !point.containsKey("clock") && reference != null ? "reference" : text(point.get("clock"));
        if ("reference".equals(clock)) {
            if (reference == null) throw new IllegalArgumentException("clock=reference에는 basis가 필요합니다. 현재 화면 전체는 screen을 사용하세요.");
            clock = Schedule.formatTime(reference.getTimeMinutes());
        }
        result.put("time", clock);
        return result;
    }

    private String day(Object value) {
        if (value instanceof String) return supportedDay((String) value);
        Map<String, Object> spec = object(value);
        requireKeys(spec, "basis", "offset_days");
        return offsetDay(reference(text(spec.get("basis"))), spec.get("offset_days"));
    }

    private String offsetDay(QueryScreenContext base, Object value) {
        int offset = 0;
        if (value != null) {
            if (!(value instanceof Number) || ((Number) value).doubleValue() != ((Number) value).intValue()
                    || Math.abs(((Number) value).doubleValue()) > 6) throw invalid();
            offset = ((Number) value).intValue();
        }
        int index = "월화수목금토일".indexOf(base.getDay());
        if (base.getDay().length() != 1 || index < 0) throw invalid();
        return supportedDay(String.valueOf("월화수목금토일".charAt(Math.floorMod(index + offset, 7))));
    }

    private String supportedDay(String day) {
        if ("일".equals(day)) throw new Unavailable("일요일은 조회를 지원하지 않아요. 월요일부터 토요일 중 조회할 요일을 알려주세요.");
        if (!Days.all().contains(day)) throw invalid();
        return day;
    }

    private QueryScreenContext reference(String name) {
        QueryScreenContext value;
        if ("screen".equals(name)) value = screen;
        else if ("pending".equals(name)) { value = pending; usesPending = true; }
        else if ("previous".equals(name)) {
            if (previous == null) throw new Unavailable("참조할 이전 조회가 없어요.");
            CampusReadRequest read = previous.request().view();
            ValidatedQuery q = read == null ? previous.queries().get(0) : null;
            value = read == null ? new QueryScreenContext(q.getDay(), q.getTimeMinutes()) : new QueryScreenContext(read.day(), read.minute());
        } else throw invalid();
        if (value == null) throw new Unavailable("참조할 화면이나 이전 조회가 없어요. 장소와 조회 시점을 알려주세요.");
        return value;
    }

    private ValidatedQuery previous() {
        if (previous == null) throw new Unavailable("이어받을 조회가 없어요. 조회할 장소와 시점을 알려주세요.");
        if (previous.request().route() != null) return previous.focus()!=null?previous.focus():previous.queries().get(1);
        if (previous.request().view() != null) {
            if (previous.focus() == null) throw new Unavailable("이전 결과의 대상이 하나로 정해지지 않았어요. 조회할 건물·층·구간을 알려주세요.");
            return previous.focus();
        }
        if (previous.request().buildingRanking()) {
            if (previous.focus() == null) throw new Unavailable("이전 건물 순위에 단일 1위가 없어요. 조회할 건물을 알려주세요.");
            return previous.focus();
        }
        return previous.queries().get(0);
    }

    private static boolean snapshotOperation(String operation) {
        return "rank".equals(operation) || "count".equals(operation) || "floor".equals(operation)
                || "most_people".equals(operation) || "highest_occupancy".equals(operation) || "building_rank".equals(operation) || "campus_summary".equals(operation)
                || "campus_rank".equals(operation) || "elevator".equals(operation) || "route_compare".equals(operation);
    }

    private static Map<String, Object> internal(String type, String place, Map<String, Object> time,
                                               List<Object> targets, String metric, String floor) {
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("query_type", type); out.put("targets", targets); out.put("metric", metric);
        if (place != null) out.put("building_id", place);
        if (time != null) out.putAll(time);
        if (floor != null) out.put("floor", floor);
        return out;
    }

    private static List<Object> subjects(Object value) {
        if (value == null) return Collections.<Object>singletonList("floor");
        if (!(value instanceof List)) throw invalid();
        return new ArrayList<Object>((List<?>) value);
    }
    private static String optional(Object value) { return value == null ? null : text(value); }
    private static String text(Object value) {
        if (!(value instanceof String) || ((String) value).isBlank()) throw invalid();
        return (String) value;
    }
    private static Map<String, Object> object(Object value) {
        if (!(value instanceof Map)) throw invalid();
        Map<String, Object> out = new HashMap<String, Object>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
            if (!(entry.getKey() instanceof String)) throw invalid();
            out.put((String) entry.getKey(), entry.getValue());
        }
        return out;
    }
    private static void requireKeys(Map<String, Object> fields, String... allowed) {
        Set<String> keys = new HashSet<String>(Arrays.asList(allowed));
        Set<String> extra = new java.util.TreeSet<String>(fields.keySet());
        extra.removeAll(keys);
        if (!extra.isEmpty()) throw new IllegalArgumentException("미지원 필드: " + extra + ". 허용 필드: " + new java.util.TreeSet<String>(keys));
    }
    private static String metricForCriterion(String criterion) {
        if ("people".equals(criterion)) return "count";
        if ("occupancy".equals(criterion)) return "occupancy_ratio";
        throw new IllegalArgumentException("criterion은 people 또는 occupancy여야 합니다.");
    }
    private static IllegalArgumentException rankConflict() {
        return new IllegalArgumentException("순위 operation과 지표가 충돌합니다. rank와 metric=count(인원) 또는 occupancy_ratio(혼잡도)를 사용하세요.");
    }
    private static IllegalArgumentException unexpected(Map<String, Object> fields) {
        return new IllegalArgumentException("미지원 필드: " + new java.util.TreeSet<String>(fields.keySet()) + ". 해당 operation의 허용 필드만 보내세요.");
    }
    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("의미 표현의 필드와 참조 형식을 확인해 주세요.");
    }

    private static String context(String operation, List<ValidatedQuery> queries, QueryRequest request) {
        ValidatedQuery q = queries.get(0);
        boolean ranked = "most_people".equals(operation) || "highest_occupancy".equals(operation);
        if (request.buildingRanking()) {
            StringBuilder global = new StringBuilder("{\"operation\":\"building_rank\",\"metric\":")
                    .append(Json.quote(request.rankingMetric())).append(",\"at\":");
            appendPoint(global, q.getDay(), q.getTimeMinutes());
            return global.append('}').toString();
        }
        StringBuilder out = new StringBuilder("{\"operation\":").append(Json.quote(operation))
                .append(",\"place\":").append(Json.quote(q.getBuilding().getName()));
        if (!ranked && !"count".equals(operation)) out.append(",\"metric\":")
                .append(Json.quote(q.getMetric().name().toLowerCase(java.util.Locale.ROOT)));
        if (q.getSelectedFloor() != null) out.append(",\"floor\":").append(Json.quote(q.getSelectedFloor().getDisplayLabel()));
        if (ranked) {
            out.append(",\"subjects\":[");
            for (int i = 0; i < q.getTargets().size(); i++) {
                if (i > 0) out.append(',');
                out.append(Json.quote(q.getTargets().get(i).name().toLowerCase(java.util.Locale.ROOT)));
            }
            out.append(']');
        }
        if (request.endMinute() != null) out.append(",\"day\":").append(Json.quote(q.getDay()))
                .append(",\"window\":{\"start\":")
                .append(Json.quote(Schedule.formatTime(q.getTimeMinutes()))).append(",\"end\":")
                .append(Json.quote(Schedule.formatTime(request.endMinute().intValue()))).append('}');
        else if (queries.size() > 1 || q.hasComparison()) {
            out.append(",\"points\":[");
            for (int i = 0; i < queries.size(); i++) {
                if (i > 0) out.append(',');
                appendPoint(out, queries.get(i).getDay(), queries.get(i).getTimeMinutes());
            }
            if (q.hasComparison()) { out.append(','); appendPoint(out, q.getComparisonDay(), q.getComparisonTimeMinutes()); }
            out.append(']');
        } else { out.append(",\"at\":"); appendPoint(out, q.getDay(), q.getTimeMinutes()); }
        return out.append('}').toString();
    }
    private static void appendPoint(StringBuilder out, String day, int time) {
        out.append("{\"day\":").append(Json.quote(day)).append(",\"clock\":")
                .append(Json.quote(Schedule.formatTime(time))).append('}');
    }
}
