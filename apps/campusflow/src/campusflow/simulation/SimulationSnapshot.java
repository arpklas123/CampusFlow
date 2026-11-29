package campusflow.simulation;

import campusflow.model.Link;
import campusflow.model.Schedule;
import campusflow.model.Elevator;
import campusflow.simulation.elevator.ElevatorCarSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 한 시점의 계산 결과. 만들어진 뒤에는 바뀌지 않는다.
 *
 * 같은 (요일, 시각)으로 계산하면 언제나 같은 스냅샷이 나온다.
 * 두 시점을 나란히 놓고 비교하거나 시간을 되감을 수 있다.
 */
public class SimulationSnapshot {
    private final String day;
    private final int timeMinutes;
    private final double timeSeconds;
    private final boolean secondPrecision;
    private final Occupancy occupancy;
    private final List<Link> bottlenecks;
    private final List<String> movementLogs;
    private final int inClassCount;
    private final int movingCount;
    private final int waitingCount;
    private final Map<String, Integer> buildingFlows;
    private final Map<Link, WalkMetrics> walkMetrics;
    private final String scenarioLabel;
    private final Map<Elevator, ElevatorCarSnapshot> elevatorStates;

    public SimulationSnapshot(String day, int timeMinutes, Occupancy occupancy,
                              List<Link> bottlenecks, List<String> movementLogs,
                              int inClassCount, int movingCount, int waitingCount,
                              Map<String, Integer> buildingFlows) {
        this(day, timeMinutes, occupancy, bottlenecks, movementLogs, inClassCount,
                movingCount, waitingCount, buildingFlows, Collections.<Link, WalkMetrics>emptyMap(), "");
    }

    public SimulationSnapshot(String day, int timeMinutes, Occupancy occupancy,
                              List<Link> bottlenecks, List<String> movementLogs,
                              int inClassCount, int movingCount, int waitingCount,
                              Map<String, Integer> buildingFlows, Map<Link, WalkMetrics> walkMetrics,
                              String scenarioLabel) {
        this(day, timeMinutes, occupancy, bottlenecks, movementLogs, inClassCount, movingCount, waitingCount,
                buildingFlows, walkMetrics, scenarioLabel, Collections.<Elevator, ElevatorCarSnapshot>emptyMap());
    }

    public SimulationSnapshot(String day, int timeMinutes, Occupancy occupancy,
                              List<Link> bottlenecks, List<String> movementLogs,
                              int inClassCount, int movingCount, int waitingCount,
                              Map<String, Integer> buildingFlows, Map<Link, WalkMetrics> walkMetrics,
                              String scenarioLabel, Map<Elevator, ElevatorCarSnapshot> elevatorStates) {
        this(day, timeMinutes * 60.0, false, occupancy, bottlenecks, movementLogs, inClassCount, movingCount,
                waitingCount, buildingFlows, walkMetrics, scenarioLabel, elevatorStates);
    }

    public SimulationSnapshot(String day, double seconds, Occupancy occupancy,
                              List<Link> bottlenecks, List<String> movementLogs,
                              int inClassCount, int movingCount, int waitingCount,
                              Map<String, Integer> buildingFlows, Map<Link, WalkMetrics> walkMetrics,
                              String scenarioLabel, Map<Elevator, ElevatorCarSnapshot> elevatorStates) {
        this(day, seconds, true, occupancy, bottlenecks, movementLogs, inClassCount, movingCount,
                waitingCount, buildingFlows, walkMetrics, scenarioLabel, elevatorStates);
    }

    private SimulationSnapshot(String day, double seconds, boolean precision, Occupancy occupancy,
                              List<Link> bottlenecks, List<String> movementLogs,
                              int inClassCount, int movingCount, int waitingCount,
                              Map<String, Integer> buildingFlows, Map<Link, WalkMetrics> walkMetrics,
                              String scenarioLabel, Map<Elevator, ElevatorCarSnapshot> elevatorStates) {
        if (precision && (!Double.isFinite(seconds) || seconds < 0 || seconds / 60 > Integer.MAX_VALUE)) {
            throw new IllegalArgumentException("조회 시각은 표현 가능한 유한한 0 이상 초여야 합니다.");
        }
        this.day = day;
        this.timeSeconds = seconds;
        this.secondPrecision = precision;
        this.timeMinutes = (int) Math.floor(seconds / 60);
        this.occupancy = occupancy;
        this.bottlenecks = Collections.unmodifiableList(new ArrayList<Link>(bottlenecks));
        this.movementLogs = Collections.unmodifiableList(new ArrayList<String>(movementLogs));
        this.inClassCount = inClassCount;
        this.movingCount = movingCount;
        this.waitingCount = waitingCount;
        this.buildingFlows = Collections.unmodifiableMap(
                new LinkedHashMap<String, Integer>(buildingFlows));
        this.walkMetrics = Collections.unmodifiableMap(new LinkedHashMap<Link, WalkMetrics>(walkMetrics));
        this.scenarioLabel = scenarioLabel;
        this.elevatorStates = Collections.unmodifiableMap(new LinkedHashMap<Elevator, ElevatorCarSnapshot>(elevatorStates));
    }

    public WalkMetrics getWalkMetrics(Link link) { return walkMetrics.get(link); }
    public Map<Link, WalkMetrics> getWalkMetrics() { return walkMetrics; }
    public String getScenarioLabel() { return scenarioLabel; }
    /** 사건 운행 모드의 실제 차량 상태. 기존 평균 대기 모드는 빈 맵이다. */
    public Map<Elevator, ElevatorCarSnapshot> getElevatorStates() { return elevatorStates; }

    public String getDay() {
        return day;
    }

    public int getTimeMinutes() {
        return timeMinutes;
    }

    public double getTimeSeconds() { return timeSeconds; }
    public boolean hasSecondPrecision() { return secondPrecision; }
    public String getClockText() {
        return Schedule.formatTime(timeMinutes) + (secondPrecision
                ? String.format(java.util.Locale.ROOT, ":%02d", (long) Math.floor(timeSeconds) % 60) : "");
    }
    /** CSV와 파일명은 같은 초 안의 다른 조회도 밀리초까지 구분한다. */
    public String getReportTimeText() {
        return getClockText() + (secondPrecision
                ? String.format(java.util.Locale.ROOT, ".%03d", (long) Math.floor(timeSeconds * 1000) % 1000) : "");
    }

    public Occupancy getOccupancy() {
        return occupancy;
    }

    public List<Link> getBottlenecks() {
        return bottlenecks;
    }

    public List<String> getMovementLogs() {
        return movementLogs;
    }

    /** 수업 중인 인원. */
    public int getInClassCount() {
        return inClassCount;
    }

    /** 이동 중인 인원. */
    public int getMovingCount() {
        return movingCount;
    }

    /**
     * 수업 전후로 층에 머무는 인원.
     *
     * 직전 수업이 끝났지만 아직 출발하지 않았거나, 도착해서 다음 수업을 기다리는 상태다.
     * 이 인원까지 세어야 층 인원이 쉬는시간에 끊기지 않는다.
     */
    public int getWaitingCount() {
        return waitingCount;
    }

    /**
     * 이 시점에 이동 중인 인원의 출발지 → 목적지 집계.
     *
     * 키는 {@code "출발건물|도착건물"} 이며, 건물 안에서만 움직이는 경우 둘이 같다.
     * 지도에 이동 흐름을 그릴 때 쓴다.
     */
    public Map<String, Integer> getBuildingFlows() {
        return buildingFlows;
    }

    public String getTimeText() {
        return day + " " + getClockText();
    }
}
