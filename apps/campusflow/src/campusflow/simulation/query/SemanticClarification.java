package campusflow.simulation.query;

import java.util.*;

/** LLM은 지원 기능의 누락 조건만 지정한다. 확인 문구와 제공 가능한 선택지는 앱이 소유한다. */
final class SemanticClarification {
    private static final Set<String> OPERATIONS=Set.of("count","floor","rank","most_people","highest_occupancy","building_rank","campus_summary","campus_rank","elevator","compare","series","peak","range","selection","query","route_compare");
    static String message(Object operation,Object missing){
        if(!(operation instanceof String)||!OPERATIONS.contains(operation)||!(missing instanceof List))throw new IllegalArgumentException();
        List<?> slots=(List<?>)missing;
        if(slots.isEmpty()||slots.size()>3)throw new IllegalArgumentException();
        Set<String> unique=new HashSet<String>();StringBuilder result=new StringBuilder();
        for(Object value:slots){
            if(!(value instanceof String)||!unique.add((String)value)||!allowed((String)operation,(String)value))
                throw new IllegalArgumentException("확인 operation="+operation+"에서 missing="+value+"는 허용되지 않습니다. 특정 층의 누락 확인은 operation=floor, 건물 인원은 count로 구분하세요.");
            if(result.length()>0)result.append(' ');
            result.append(switch((String)value){
                case "place" -> "조회할 건물이나 등록 장소를 알려주세요.";
                case "floor" -> "조회할 층을 알려주세요.";
                case "at" -> "route_compare".equals(operation)?"출발할 요일과 시각을 알려주세요.":"조회할 요일과 시각을 알려주세요.";
                case "day" -> "조회할 요일을 알려주세요.";
                case "clock" -> "route_compare".equals(operation)?"몇 시에 승강장을 이용할 예정인가요? 출발 시각을 알려주세요.":"조회할 시각을 알려주세요.";
                case "from_floor" -> "출발할 층을 알려주세요.";
                case "to_floor" -> "도착할 층을 알려주세요.";
                case "points" -> "비교할 요일과 시각을 각각 알려주세요.";
                case "window" -> "조회 구간의 시작·종료 시각을 알려주세요.";
                case "car" -> "조회할 등록 승강기 ID를 알려주세요. 호기 순번은 임의로 대응하지 않습니다.";
                case "metric" -> "인원과 점유율 중 조회할 기준을 알려주세요.";
                case "subjects" -> "층·계단·보행로 중 조회할 대상을 알려주세요.";
                case "scope" -> "학교 전체 요약, 건물·층·계단·보행로 순위, 승강기 현황 중 조회할 항목을 알려주세요.";
                default -> throw new IllegalArgumentException();
            });
        }
        return result.toString();
    }
    static String contract(Object operation,Object missing,String message){
        StringBuilder out=new StringBuilder("{\"operation\":").append(campusflow.io.Json.quote((String)operation)).append(",\"missing\":[");
        for(Object slot:(List<?>)missing){if(out.charAt(out.length()-1)!='[')out.append(',');out.append(campusflow.io.Json.quote((String)slot));}
        return out.append("],\"message\":").append(campusflow.io.Json.quote(message)).append('}').toString();
    }

    private static boolean allowed(String operation,String slot){
        if("route_compare".equals(operation))return Set.of("place","from_floor","to_floor","at","day","clock").contains(slot);
        if("query".equals(operation))return Set.of("scope","place","at","day","clock","subjects").contains(slot);
        if("scope".equals(slot))return false;
        if("day".equals(slot))return !"selection".equals(operation);
        if("at".equals(slot)||"clock".equals(slot))return Set.of("count","floor","rank","most_people","highest_occupancy","building_rank","campus_summary","campus_rank","elevator").contains(operation);
        if("place".equals(slot))return Set.of("count","floor","rank","most_people","highest_occupancy","elevator","compare","series","peak","range").contains(operation);
        if("floor".equals(slot))return "floor".equals(operation);
        if("points".equals(slot))return "compare".equals(operation)||"series".equals(operation);
        if("window".equals(slot))return "range".equals(operation)||"peak".equals(operation);
        if("car".equals(slot))return "elevator".equals(operation);
        if("metric".equals(slot))return Set.of("rank","floor","building_rank","campus_rank","compare","series","peak","range").contains(operation);
        if("subjects".equals(slot))return Set.of("rank","most_people","highest_occupancy","campus_rank").contains(operation);
        return false;
    }
}
