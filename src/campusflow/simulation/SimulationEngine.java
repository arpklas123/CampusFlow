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
 *   이동 중        경로상 간선에만 계상 — 지나가는 층에는 세지 않는다
 *   그 외          어디에도 세지 않는다 (캠퍼스에 없거나 대기 중)
 */
public class SimulationEngine {
    /** 다음 수업 전 이동을 시작하는 시간(분). 쉬는시간 길이에 맞춘 값이다. */
    private static final int MOVE_WINDOW_MINUTES = 10;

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
            if (next == null || !isMoving(student, day, timeMinutes, next)) {
                continue;
            }

            Floor origin = findOrigin(student, day, timeMinutes);
            List<Floor> route = routeFinder.findRoute(origin, next.getFloor());
            moving++;

            if (route.size() < 2) {
                // 같은 층에 머무르거나, 건물 간 WALK 간선이 없어 경로를 못 찾은 경우.
                if (logs.size() < MAX_MOVEMENT_LOGS && route.isEmpty()) {
                    logs.add(student.getName() + ": " + origin.getId() + " → "
                            + next.getFloor().getId() + " 경로 없음");
                }
                continue;
            }

            for (Link link : routeFinder.toLinks(route)) {
                occupancy.addToLink(link, 1);
            }
            if (logs.size() < MAX_MOVEMENT_LOGS) {
                logs.add(student.getName() + ": " + next.getSubject() + " "
                        + origin.getId() + " → " + next.getFloor().getId());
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
     * 다음 수업으로 이동 중인가.
     *
     * 직전 수업이 끝난 시점과 "다음 수업 시작 {@value #MOVE_WINDOW_MINUTES}분 전" 중
     * 늦은 쪽부터 움직이기 시작한다고 본다. 공강이 길면 수업 직전에야 움직인다.
     */
    private boolean isMoving(Student student, String day, int timeMinutes, Schedule next) {
        Schedule previous = student.getTimeTable().findLastEndedBy(day, timeMinutes);
        int departure = next.getStartMinutes() - MOVE_WINDOW_MINUTES;
        if (previous != null) {
            departure = Math.max(departure, previous.getEndMinutes());
        }
        return timeMinutes >= departure && timeMinutes < next.getStartMinutes();
    }

    /** 이동 출발 층. 그날 직전 수업이 있으면 그 층, 없으면 학생의 하루 출발 지점. */
    private Floor findOrigin(Student student, String day, int timeMinutes) {
        Schedule previous = student.getTimeTable().findLastEndedBy(day, timeMinutes);
        return previous != null ? previous.getFloor() : student.getStartFloor();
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
