package campusflow.simulation;

import campusflow.algorithm.RouteFinder;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.model.WalkScenario;
import campusflow.model.Elevator;
import campusflow.model.ElevatorAreaProfile;
import campusflow.model.ElevatorEventProfile;
import campusflow.simulation.elevator.CampusElevatorSimulation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Collections;

/**
 * 시뮬레이션 엔진.
 *
 * {@link #snapshotAt(String, int)}는 순수 함수다 — 같은 (요일, 시각)이면 언제나 같은
 * 결과가 나오고 학생이나 캠퍼스를 건드리지 않는다. 덕분에 시간 되감기, 임의 시점 조회,
 * 두 시점 비교가 모두 가능하다.
 *
 * 시간 커서는 GUI가 관리한다. 엔진은 요청받은 시점만 계산한다.
 *
 * 인원 배치 규칙:
 *   수업 중        강의가 열리는 층
 *   출발 전        직전 수업이 열렸던 층 — 끝나자마자 사라지지 않는다
 *   이동 중        그 순간 실제로 지나고 있는 간선 하나
 *   도착 후        다음 수업이 열릴 층 — 수업 시작 전까지 기다린다
 *   그 외          어디에도 세지 않는다 (등교 전이거나 하루 일과가 끝난 뒤)
 *
 * 앞의 네 가지가 이어져 있어야 층 인원이 끊기지 않는다. 수업 중일 때만 세면
 * 쉬는시간마다 층이 텅 비었다가 정각에 갑자기 차오른다.
 */
public class SimulationEngine {
    private static final int DEFAULT_DAY_START_MINUTES = 9 * 60;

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

    /**
     * 수업이 끝난 뒤 그 층에 남아 있는 시간(분).
     *
     * 짐 챙기고 나오는 정도의 시간이다. 다음 수업이 바로 이어지면 그대로 이동으로 넘어가지만,
     * 공강이 길면 이 시간이 지난 뒤 자리를 뜬다 — 도서관이나 식당으로 가지 강의실에
     * 한 시간씩 눌러앉지는 않는다. 그 사이에는 어느 노드에도 세지 않는다.
     */
    private static final double LINGER_MINUTES = 5.0;

    /** 이동 로그는 화면 표시용이라 앞부분만 만든다. */
    private static final int MAX_MOVEMENT_LOGS = 50;

    private final Campus campus;
    private final List<Student> students;
    private final RouteFinder routeFinder;
    private final Map<Double, RouteFinder> routesBySpeed;
    private final boolean hasElevators;
    private final CongestionAnalyzer congestionAnalyzer = new CongestionAnalyzer();

    private final int dayStartMinutes;
    private final int dayEndMinutes;
    private final QueuedSimulation queuedSimulation;
    private final EventCampusSimulation eventSimulation;

    public SimulationEngine(Campus campus, List<Student> students) {
        this(campus, students, null);
    }

    public SimulationEngine(Campus campus, List<Student> students, WalkScenario scenario) {
        this(campus, students, scenario, null, null);
    }

    /** 명시한 사건 운행/면적 입력을 기존 화면 조회 API에 연결한다. 기존 생성자는 평균 대기 모드다. */
    public SimulationEngine(Campus campus, List<Student> students, WalkScenario scenario,
            List<ElevatorEventProfile> profiles, Map<Elevator, ElevatorAreaProfile> areas) {
        if ((profiles == null) != (areas == null)) throw new IllegalArgumentException("사건 운행과 면적 입력을 함께 지정하세요.");
        this.campus = campus;
        this.students = students;
        this.routeFinder = new RouteFinder(campus);
        Map<Double, RouteFinder> routes = new LinkedHashMap<Double, RouteFinder>();
        routes.put(1.3, routeFinder);
        boolean elevatorLinks = false;
        for (Link link : campus.getLinks()) {
            if (link.getType() == LinkType.ELEVATOR) elevatorLinks = true;
        }
        hasElevators = elevatorLinks;
        if (hasElevators) {
            for (Student student : students) {
                double speed = Math.max(0.1, student.getWalkingSpeed());
                if (!routes.containsKey(speed)) routes.put(speed, new RouteFinder(campus, speed));
            }
        }
        routesBySpeed = Collections.unmodifiableMap(routes);
        eventSimulation = profiles == null ? null : new EventCampusSimulation(campus, students, scenario, profiles, areas);
        if (eventSimulation != null) {
            queuedSimulation = null;
            dayStartMinutes = Math.min(DEFAULT_DAY_START_MINUTES, eventSimulation.start());
            dayEndMinutes = eventSimulation.end();
            return;
        }

        int earliest = Integer.MAX_VALUE;
        int latest = Integer.MIN_VALUE;
        for (Student student : students) {
            for (Schedule schedule : student.getTimeTable().getSchedules()) {
                earliest = Math.min(earliest, schedule.getStartMinutes());
                latest = Math.max(latest, schedule.getEndMinutes());
            }
        }
        // 수업이 하나도 없으면 09:00~18:00으로 둔다.
        //
        // 09:00부터 조회할 수 있게 하고, 등교가 그 전에 시작되는 데이터는 범위를 더 앞당긴다.
        int lead = Math.max(MOVE_WINDOW_MINUTES, longestCommuteMinutes());
        int start = earliest == Integer.MAX_VALUE ? DEFAULT_DAY_START_MINUTES
                : Math.min(DEFAULT_DAY_START_MINUTES, earliest - lead);
        int end = latest == Integer.MIN_VALUE ? 18 * 60 : latest;
        queuedSimulation = scenario == null && !hasElevators ? null : new QueuedSimulation(this, scenario);
        this.dayStartMinutes = queuedSimulation == null ? start : Math.min(start, queuedSimulation.start());
        this.dayEndMinutes = queuedSimulation == null ? end : Math.max(end, queuedSimulation.end());
    }

    /**
     * 등교에 가장 오래 걸리는 학생의 소요 시간(분, 올림).
     *
     * 출발 지점에서 그날 첫 수업까지의 거리로 잰다. 수업 사이 이동은 직전 수업이
     * 끝나야 움직일 수 있어 하루 시작에 영향을 주지 않는다.
     */
    private int longestCommuteMinutes() {
        double longest = 0;
        for (Student student : students) {
            Floor origin = student.getStartFloor();
            if (origin == null) continue;

            Set<String> seen = new HashSet<String>();
            for (Schedule schedule : student.getTimeTable().getSchedules()) {
                if (!seen.add(schedule.getDay())) {
                    continue;               // 그날 첫 수업만 본다 (시간표는 정렬돼 있다)
                }
                double duration = 0;
                for (Link link : getRouteFinder(student.getWalkingSpeed()).findLinks(origin, schedule.getFloor())) {
                    duration += link.getTravelMinutes(student.getWalkingSpeed());
                }
                longest = Math.max(longest, duration);
            }
        }
        return (int) Math.ceil(longest);
    }

    /**
     * 그 시각의 캠퍼스 상태. 부작용이 없다.
     */
    public SimulationSnapshot snapshotAt(String day, int timeMinutes) {
        if (eventSimulation != null) return eventSimulation.snapshot(day, timeMinutes);
        if (queuedSimulation != null) return queuedSimulation.snapshotAt(day, timeMinutes);
        Occupancy occupancy = new Occupancy();
        List<String> logs = new ArrayList<String>();
        Map<String, Integer> flows = new LinkedHashMap<String, Integer>();
        int inClass = 0;
        int moving = 0;
        int waiting = 0;

        for (Student student : students) {
            Schedule active = student.getTimeTable().findActiveAt(day, timeMinutes);
            if (active != null) {
                occupancy.addToFloor(active.getFloor(), 1);
                inClass++;
                continue;
            }

            Schedule next = student.getTimeTable().findNextAfter(day, timeMinutes);
            if (next == null) {
                continue;                       // 하루 일과가 끝났다 — 캠퍼스를 떠난 것으로 본다
            }

            Schedule previous = student.getTimeTable().findLastEndedBy(day, timeMinutes);
            Floor origin = previous != null ? previous.getFloor() : student.getStartFloor();
            if (origin == null) {
                continue;
            }

            double earliest = earliestDeparture(previous, next);
            Transit transit = planTransit(student, origin, previous, next, earliest);
            double departure = transit != null ? transit.getDeparture() : next.getStartMinutes();

            if (timeMinutes < departure && !isAtOrigin(previous, timeMinutes, earliest)) {
                continue;                       // 등교 전이거나, 공강이라 자리를 뜬 상태
            }

            if (transit == null) {
                occupancy.addToFloor(origin, 1);  // 이동할 필요가 없다 — 같은 층에 머문다
                waiting++;
                continue;
            }

            if (timeMinutes < transit.getDeparture()) {
                occupancy.addToFloor(origin, 1);  // 아직 출발 전
                waiting++;
            } else if (timeMinutes < transit.getArrival()) {
                moving++;
                Link link = transit.getLinkAt(timeMinutes);
                if (link != null) {
                    occupancy.addToLink(link, 1);
                    countFlow(flows, origin, next.getFloor());
                }
                if (logs.size() < MAX_MOVEMENT_LOGS) {
                    logs.add(student.getName() + ": " + next.getSubject() + " → "
                            + next.getFloor().getId()
                            + " (" + (link != null ? link.getName() : "-") + ")");
                }
            } else {
                occupancy.addToFloor(next.getFloor(), 1);  // 도착해서 수업 시작을 기다린다
                waiting++;
            }
        }

        List<Link> bottlenecks = congestionAnalyzer.findBottlenecks(campus.getLinks(), occupancy);
        return new SimulationSnapshot(day, timeMinutes, occupancy, bottlenecks, logs,
                inClass, moving, waiting, flows);
    }

    /**
     * 이동을 시작할 수 있는 가장 이른 시각.
     *
     * 직전 수업 종료와 "다음 수업 시작 {@value #MOVE_WINDOW_MINUTES}분 전" 중 늦은 쪽이다.
     * 공강이 길면 수업 직전에야 움직인다. 그날 첫 수업이면 이 시각이 곧 등교 시각이 된다.
     */
    double earliestDeparture(Schedule previous, Schedule next) {
        double earliest = next.getStartMinutes() - MOVE_WINDOW_MINUTES;
        if (previous != null) {
            earliest = Math.max(earliest, previous.getEndMinutes());
        }
        return earliest;
    }

    /**
     * 출발 전에 아직 출발지 층에 있는가.
     *
     * 쉬는시간이 짧으면 수업이 끝난 그 층에 그대로 머물다 이동한다.
     * 공강이 길면 {@value #LINGER_MINUTES}분쯤 머물다 자리를 뜨고, 다시 움직일 때가
     * 되어서야 나타난다. 그 사이에는 어느 노드에도 세지 않는다.
     *
     * 그날 첫 수업이면 등교 시각 전까지는 캠퍼스에 없다.
     */
    boolean isAtOrigin(Schedule previous, int timeMinutes, double earliest) {
        if (previous == null) {
            return timeMinutes >= earliest;
        }
        return timeMinutes <= previous.getEndMinutes() + LINGER_MINUTES
                || timeMinutes >= earliest;
    }

    private void countFlow(Map<String, Integer> flows, Floor origin, Floor destination) {
        if (origin == null || destination == null) return;
        String key = origin.getBuilding().getName() + "|" + destination.getBuilding().getName();
        Integer current = flows.get(key);
        flows.put(key, (current == null ? 0 : current) + 1);
    }

    /**
     * 다음 수업으로 가는 이동 계획. 이미 도착지 층에 있거나 경로가 없으면 null.
     *
     * 출발 가능 시점부터 {@value #DEPARTURE_SPREAD_MINUTES}분에 걸쳐 학생마다 출발이
     * 흩어진다. 흩어지는 폭은 학번에서 결정적으로 뽑으므로 난수를 쓰지 않는다 —
     * 순수성이 깨지면 같은 시각을 두 번 계산했을 때 결과가 달라진다.
     */
    Transit planTransit(Student student, Floor origin, Schedule previous,
                                Schedule next, double earliest) {
        if (origin.equals(next.getFloor())) {
            return null;
        }

        List<Link> links = getRouteFinder(student.getWalkingSpeed()).findLinks(origin, next.getFloor());
        if (links.isEmpty()) {
            // 서로 닿지 않는 두 층 사이는 정상적으로 빈 경로가 된다.
            return null;
        }

        double speed = student.getWalkingSpeed();
        double duration = new Transit(origin, links, earliest, speed).getDuration();

        // 수업 시작까지 닿으려면 늦어도 이 시각에는 출발해야 한다.
        double required = next.getStartMinutes() - duration;

        // 직전 수업이 끝나기 전에는 움직일 수 없다. 그날 첫 수업이면 제약이 없다.
        double notBefore = previous == null
                ? Double.NEGATIVE_INFINITY : previous.getEndMinutes();

        // 소요가 이동 창보다 길면 그만큼 일찍 나선다. 예전에는 창에 갇혀 출발이
        // 늦어졌고, 도착하지 못한 채 수업 시작 시각에 강의실로 계상됐다
        // (docs/DEFECTS.md 결함 4).
        double anchor = Math.max(notBefore, Math.min(earliest, required));

        // 출발을 흩어뜨린다. 기준 시각보다 늦출 여유가 있으면 뒤로, 없으면 앞으로.
        //
        // 소요가 이동 창보다 긴 학생은 늦출 여유가 0이다. 그때 흩어뜨리지 않으면
        // 같은 목적지로 가는 전원이 같은 순간에 출발해 같은 순간에 도착한다 —
        // DEPARTURE_SPREAD_MINUTES 주석이 경고하는 "계단 부하가 실제보다 크게
        // 잡히는" 상황 그대로다. 앞으로 흩어뜨리면 아무도 늦지 않으면서 분산이 산다.
        double forward = Math.min(DEPARTURE_SPREAD_MINUTES, Math.max(0.0, required - anchor));
        double backward = forward > 0 ? 0.0 : DEPARTURE_SPREAD_MINUTES;
        double from = Math.max(notBefore, anchor - backward);
        double to = anchor + forward;

        return new Transit(origin, links, from + (to - from) * offsetOf(student), speed);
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

    /** 사건 운행 전용 초 단위 조회. 위치와 모든 인원 집계를 같은 실제 시각에서 읽는다. */
    public SimulationSnapshot snapshotAtSeconds(String day, double seconds) {
        if (eventSimulation == null) throw new IllegalStateException("초 단위 조회는 사건 운행 모드에서 지원합니다.");
        return eventSimulation.snapshotSeconds(day, seconds);
    }

    public boolean usesElevatorEvents() { return eventSimulation != null; }
    public CampusElevatorSimulation getElevatorTimeline(String day) {
        if (eventSimulation == null) throw new IllegalStateException("사건 운행 모드가 아닙니다.");
        return eventSimulation.timeline(day);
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

    /** 생성 시 준비한 학생 속도별 캐시만 조회한다. */
    public RouteFinder getRouteFinder(double speed) {
        RouteFinder finder = routesBySpeed.get(Math.max(0.1, speed));
        if (finder != null) return finder;
        if (!hasElevators) return routeFinder;
        throw new IllegalArgumentException("초기화하지 않은 학생 보행 속도입니다: " + speed);
    }

    /** 기본 시작은 09:00이며 등교·이동 데이터가 더 이르면 그 시각까지 포함한다. */
    public int getDayStartMinutes() {
        return dayStartMinutes;
    }

    /** 데이터에서 계산한 하루 종료 시각. 야간 수업까지 포함한다. */
    public int getDayEndMinutes() {
        return dayEndMinutes;
    }
}
