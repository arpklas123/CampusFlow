package campusflow.simulation.query;

import campusflow.model.Building;
import campusflow.model.Floor;

/** 같은 건물의 등록 출발·도착층 사이 시간 기준 비교. 시각은 시뮬레이션 기준이다. */
public record RouteComparisonRequest(String day, int departureMinute, Building building,
        Floor origin, Floor destination, Integer deadlineMinute, Answer answer) {
    public enum Answer { COMPARE, WAIT, ARRIVAL, TRAVEL }
    public RouteComparisonRequest(String day,int departureMinute,Building building,Floor origin,Floor destination,Integer deadlineMinute) {
        this(day,departureMinute,building,origin,destination,deadlineMinute,Answer.COMPARE);
    }
}
