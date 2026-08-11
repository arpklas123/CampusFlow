package campusflow.simulation;

import campusflow.algorithm.RouteFinder;
import campusflow.model.Campus;
import campusflow.model.Days;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.Schedule;
import campusflow.model.Student;

import java.util.ArrayList;
import java.util.List;

/**
 * 시뮬레이션 엔진.
 *
 * {@link #snapshotAt(String, int)}는 순수 함수다 — 같은 (요일, 시각)이면 언제나 같은
 * 결과가 나오고 학생이나 캠퍼스를 건드리지 않는다. 덕분에 시간 되감기, 임의 시점 조회,
 * 두 시점 비교가 모두 가능하다.
 *
 * {@code currentDay} / {@code currentTimeMinutes}는 화면이 "지금 몇 시를 보고 있는지"
 * 기억하기 위한 커서일 뿐, 계산에 영향을 주는 상태가 아니다.
 *
 * 인원 배치 규칙:
 *   수업 중        강의가 열리는 층에 계상
 *   이동 중        그 순간 실제로 지나고 있는 간선 하나에만 계상
 *   그 외          어디에도 세지 않는다 (캠퍼스에 없거나 대기 중)
 */
public class SimulationEngine {
    /** 다음 수업 전 이동을 시작할 수 있는 가장 이른 시점(분). 쉬는시간 길이에 맞춘 값이다. */
    private static final int MOVE_WINDOW_MINUTES = 10;

    /**
     * 출발이 흩어지는 폭(분).
     *
     * 수업이 끝나자마자 전원이 동시에 움직이지는 않는다. 짐 챙기고 나오는 시간이 제각각이라
     * 출발 시점이 몇 분에 걸쳐 흩어진다. 이 값이 0이면 모두 같은 순간에 출발해
     * 계단 부하가 실제보다 크게 잡힌다.
     *
     * 근거 자료가 없는 행동 가정이다. 실측으로 교체해야 한다.
     */
    private static final double DEPARTURE_SPREAD_MINUTES = 3.0;

    /** 이동 로그는 화면 표시용이라 앞부분만 만든다. */
    private static final int MAX_MOVEMENT_LOGS = 50;

    private final Campus campus;
    private final List<Student> students;
    private final RouteFinder routeFinder;
    private final CongestionAnalyzer congestionAnalyzer = new CongestionAnalyzer();

    private final int dayStartMinutes;
    private final int dayEndMinutes;

    private String currentDay = Days.MONDAY;
    private int currentTimeMinutes;

    public SimulationEngine(Campus campus, List<Student> students) {
        this.campus = campus;
        this.students = students;
        this.routeFinder = new RouteFinder(campus);

        int earliest = Integer.MAX_VALUE;
        int latest = Integer.MIN_VALUE;
        for (Student student : students) {
            for (Schedule schedule : student.getTimeTable().getSchedules()) {
                earliest = Math.min(earliest, schedule.getStartMinutes());
                latest = Math.max(latest, schedule.getEndMinutes());
            }
        }
        // 수업이 하나도 없으면 09:00~18:00으로 둔다.
        this.dayStartMinutes = earliest == Integer.MAX_VALUE ? 9 * 60 : earliest - MOVE_WINDOW_MINUTES;
        this.dayEndMinutes = latest == Integer.MIN_VALUE ? 18 * 60 : latest;
        this.currentTimeMinutes = dayStartMinutes;
    }

    /**
     * 그 시각의 캠퍼스 상태. 부작용이 없다.
     */
    public SimulationSnapshot snapshotAt(String day, int timeMinutes) {
        Occupancy occupancy = new Occupancy();
        List<String> logs = new ArrayList<String>();
        int inClass = 0;
        int moving = 0;

        for (Student student : students) {
            Schedule active = student.getTimeTable().findActiveAt(day, timeMinutes);
            if (active != null) {
                occupancy.addToFloor(active.getFloor(), 1);
                inClass++;
                continue;
            }

            Schedule next = student.getTimeTable().findNextAfter(day, timeMinutes);
            if (next == null) {
                continue;
            }

            Transit transit = planTransit(student, day, timeMinutes, next);
            if (transit == null || !transit.isInTransitAt(timeMinutes)) {
                continue;
            }

            moving++;
            Link link = transit.getLinkAt(timeMinutes);
            if (link != null) {
                occupancy.addToLink(link, 1);
            }
            if (logs.size() < MAX_MOVEMENT_LOGS) {
                logs.add(student.getName() + ": " + next.getSubject() + " → "
                        + next.getFloor().getId()
                        + " (" + (link != null ? link.getName() : "-") + ")");
            }
        }

        List<Link> bottlenecks = congestionAnalyzer.findBottlenecks(campus.getLinks(), occupancy);
        return new SimulationSnapshot(day, timeMinutes, occupancy, bottlenecks, logs, inClass, moving);
    }

    /** 화면 커서 기준 스냅샷. */
    public SimulationSnapshot snapshot() {
        return snapshotAt(currentDay, currentTimeMinutes);
    }

    /** 커서를 앞으로 옮기고 그 시점 스냅샷을 돌려준다. 하루 끝을 넘으면 다음 요일로. */
    public SimulationSnapshot advance(int minutes) {
        currentTimeMinutes += minutes;
        if (currentTimeMinutes >= dayEndMinutes) {
            currentTimeMinutes = dayStartMinutes;
            currentDay = Days.next(currentDay);
        }
        return snapshot();
    }

    public void moveTo(String day, int timeMinutes) {
        currentDay = day;
        currentTimeMinutes = timeMinutes;
    }

    /**
     * 다음 수업으로 가는 이동 계획. 경로가 없거나 이미 도착지에 있으면 null.
     *
     * 출발 가능한 가장 이른 시점은 직전 수업 종료와 "다음 수업 시작
     * {@value #MOVE_WINDOW_MINUTES}분 전" 중 늦은 쪽이다. 공강이 길면 수업 직전에야 움직인다.
     *
     * 거기서부터 {@value #DEPARTURE_SPREAD_MINUTES}분에 걸쳐 학생마다 출발이 흩어진다.
     * 흩어지는 폭은 학번에서 결정적으로 뽑으므로 난수를 쓰지 않는다 — 순수성이 깨지면
     * 같은 시각을 두 번 계산했을 때 결과가 달라진다.
     */
    private Transit planTransit(Student student, String day, int timeMinutes, Schedule next) {
        Schedule previous = student.getTimeTable().findLastEndedBy(day, timeMinutes);
        Floor origin = previous != null ? previous.getFloor() : student.getStartFloor();
        if (origin == null || origin.equals(next.getFloor())) {
            return null;
        }

        List<Link> links = routeFinder.toLinks(routeFinder.findRoute(origin, next.getFloor()));
        if (links.isEmpty()) {
            // 건물 간 WALK 간선이 아직 없어 경로를 못 찾는 경우가 정상적으로 존재한다.
            return null;
        }

        double earliest = next.getStartMinutes() - MOVE_WINDOW_MINUTES;
        if (previous != null) {
            earliest = Math.max(earliest, previous.getEndMinutes());
        }

        Transit immediate = new Transit(links, earliest, student.getWalkingSpeed());
        // 수업 시작 전에 도착해야 하므로 늦출 수 있는 한계가 있다.
        double latest = next.getStartMinutes() - immediate.getDuration();
        double window = Math.min(DEPARTURE_SPREAD_MINUTES, Math.max(0.0, latest - earliest));

        return new Transit(links, earliest + window * offsetOf(student), student.getWalkingSpeed());
    }

    /**
     * 학생마다 고정된 0 이상 1 미만의 값.
     *
     * {@code String.hashCode()}는 명세로 고정된 계산이라 실행할 때마다 같은 값이 나온다.
     */
    private double offsetOf(Student student) {
        int hash = student.getStudentId().hashCode();
        return (hash & 0x7FFFFFFF) % 1000 / 1000.0;
    }

    public Campus getCampus() {
        return campus;
    }

    public List<Student> getStudents() {
        return students;
    }

    public CongestionAnalyzer getCongestionAnalyzer() {
        return congestionAnalyzer;
    }

    public RouteFinder getRouteFinder() {
        return routeFinder;
    }

    public String getCurrentDay() {
        return currentDay;
    }

    public int getCurrentTimeMinutes() {
        return currentTimeMinutes;
    }

    /** 데이터에서 계산한 하루 시작 시각. 상수로 박지 않는다. */
    public int getDayStartMinutes() {
        return dayStartMinutes;
    }

    /** 데이터에서 계산한 하루 종료 시각. 야간 수업까지 포함한다. */
    public int getDayEndMinutes() {
        return dayEndMinutes;
    }
}
