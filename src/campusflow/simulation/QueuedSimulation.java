package campusflow.simulation;

import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.model.WalkScenario;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** 생성 시 전체 이벤트를 계산한다. 조회 시에는 어떤 큐도 진행시키지 않는다.
 * 각 WALK 양방향의 진입이 하나의 용량을 공유하는 FCFS 점 대기 모델이다.
 * 대기 공간/역류/개인 간 회피는 모델링하지 않는다.
 */
final class QueuedSimulation {
    // 분 단위 누적 연산 오차만 흡수한다. 이벤트 정렬은 원래 double 순서를 유지한다.
    private static final double TIME_EPSILON = 1e-9;

    private static boolean before(double time, double boundary) {
        return time < boundary - TIME_EPSILON;
    }
    private static final class Step {
        final Link link;
        final Floor from;
        final double request, enter, exit;
        Step(Link link, Floor from, double request, double enter, double exit) {
            this.link = link; this.from = from; this.request = request;
            this.enter = enter; this.exit = exit;
        }
    }
    private static final class Journey {
        final Student student;
        final Schedule schedule, previous;
        final Floor origin;
        final double departure, earliest;
        final List<Link> route;
        final List<Step> steps = new ArrayList<Step>();
        double arrival;
        Journey(Student student, Schedule schedule, Schedule previous, Floor origin,
                double departure, double earliest, List<Link> route) {
            this.student = student; this.schedule = schedule; this.previous = previous;
            this.origin = origin; this.departure = departure; this.earliest = earliest; this.route = route;
        }
    }
    private static final class Event {
        final Journey journey;
        final List<Schedule> schedules;
        final int scheduleIndex, stepIndex;
        final Floor from;
        final double time;
        final long serial;
        Event(Journey journey, List<Schedule> schedules, int scheduleIndex, int stepIndex,
                Floor from, double time, long serial) {
            this.journey = journey; this.schedules = schedules; this.scheduleIndex = scheduleIndex;
            this.stepIndex = stepIndex; this.from = from; this.time = time; this.serial = serial;
        }
    }
    private static final class Counts {
        final double[] forward, reverse, admitted;
        final double[] delayPrefix;
        Counts(List<Step> steps) {
            delayPrefix = new double[steps.size() + 1];
            List<Double> a = new ArrayList<Double>(), b = new ArrayList<Double>(), c = new ArrayList<Double>();
            for (Step step : steps) {
                (step.from == step.link.getFrom() ? a : b).add(step.request);
                c.add(step.enter);
                delayPrefix[c.size()] = delayPrefix[c.size() - 1] + (step.enter - step.request) * 60;
            }
            forward = array(a); reverse = array(b); admitted = array(c);
        }
        private static double[] array(List<Double> values) {
            Collections.sort(values);
            double[] result = new double[values.size()];
            for (int i = 0; i < result.length; i++) result[i] = values.get(i);
            return result;
        }
        static int upper(double[] values, double time) {
            int low = 0, high = values.length;
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (!before(time, values[middle])) low = middle + 1; else high = middle;
            }
            return low;
        }
        static double rate(double[] values, double time, double window) {
            return (upper(values, time) - upper(values, time - window)) / window;
        }
        double meanDelay(double time, double window) {
            int a = upper(admitted, time - window), b = upper(admitted, time);
            return a == b ? 0 : (delayPrefix[b] - delayPrefix[a]) / (b - a);
        }
    }
    private static final class Day {
        final Map<Student, List<Journey>> journeys = new LinkedHashMap<Student, List<Journey>>();
        final Map<Link, Counts> counts = new HashMap<Link, Counts>();
    }

    private final SimulationEngine engine;
    private final WalkScenario scenario;
    private final Map<String, Day> days = new LinkedHashMap<String, Day>();
    private double lastArrival = 0;
    private double firstDeparture = Double.POSITIVE_INFINITY;
    private long serial;

    QueuedSimulation(SimulationEngine engine, WalkScenario scenario) {
        this.engine = engine; this.scenario = scenario;
        for (Student student : engine.getStudents()) {
            for (Schedule schedule : student.getTimeTable().getSchedules()) {
                if (!days.containsKey(schedule.getDay())) days.put(schedule.getDay(), new Day());
            }
        }
        for (Map.Entry<String, Day> entry : days.entrySet()) build(entry.getKey(), entry.getValue());
    }

    private void build(String dayName, Day day) {
        PriorityQueue<Event> events = new PriorityQueue<Event>(11, new Comparator<Event>() {
            public int compare(Event a, Event b) {
                int time = Double.compare(a.time, b.time);
                if (time != 0) return time;
                int id = a.journey.student.getStudentId().compareTo(b.journey.student.getStudentId());
                return id != 0 ? id : Long.compare(a.serial, b.serial);
            }
        });
        Map<Link, Double> available = new HashMap<Link, Double>();
        Map<Link, List<Step>> linkSteps = new HashMap<Link, List<Step>>();
        for (Student student : engine.getStudents()) {
            List<Schedule> schedules = new ArrayList<Schedule>();
            for (Schedule schedule : student.getTimeTable().getSchedules()) {
                if (dayName.equals(schedule.getDay())) schedules.add(schedule);
            }
            if (schedules.isEmpty() || student.getStartFloor() == null) continue;
            day.journeys.put(student, new ArrayList<Journey>());
            start(student, schedules, 0, Double.NEGATIVE_INFINITY, day, events);
        }
        while (!events.isEmpty()) {
            Event event = events.remove();
            Journey journey = event.journey;
            if (event.stepIndex == journey.route.size()) {
                journey.arrival = event.time;
                lastArrival = Math.max(lastArrival, event.time);
                if (event.scheduleIndex + 1 < event.schedules.size()) {
                    start(journey.student, event.schedules, event.scheduleIndex + 1,
                            event.time, day, events);
                }
                continue;
            }
            Link link = journey.route.get(event.stepIndex);
            WalkScenario.Profile profile = link.getType() == LinkType.WALK && scenario != null ? scenario.get(link) : null;
            double capacity = profile == null ? 0 : profile.capacityPerMinute();
            double enter = event.time + link.getWaitingMinutes();
            if (capacity > 0) {
                Double next = available.get(link);
                if (next != null) enter = Math.max(enter, next);
                available.put(link, enter + 1.0 / capacity);
            }
            double exit = enter + link.getTravelMinutes(journey.student.getWalkingSpeed()) - link.getWaitingMinutes();
            if (!Double.isFinite(exit) || exit > Integer.MAX_VALUE - 1) {
                throw new IllegalArgumentException("시나리오 대기 시간이 표현 가능한 범위를 넘습니다. 처리율을 확인하세요.");
            }
            Step step = new Step(link, event.from, event.time, enter, exit);
            journey.steps.add(step);
            List<Step> list = linkSteps.get(link);
            if (list == null) { list = new ArrayList<Step>(); linkSteps.put(link, list); }
            list.add(step);
            events.add(new Event(journey, event.schedules, event.scheduleIndex, event.stepIndex + 1,
                    link.getOther(event.from), exit, serial++));
        }
        for (Map.Entry<Link, List<Step>> entry : linkSteps.entrySet()) {
            day.counts.put(entry.getKey(), new Counts(entry.getValue()));
        }
    }

    private void start(Student student, List<Schedule> schedules, int index, double arrived,
            Day day, PriorityQueue<Event> events) {
        Schedule next = schedules.get(index), previous = index == 0 ? null : schedules.get(index - 1);
        Floor origin = previous == null ? student.getStartFloor() : previous.getFloor();
        double earliest = engine.earliestDeparture(previous, next);
        Transit free = engine.planTransit(student, origin, previous, next, earliest);
        List<Link> route = engine.getRouteFinder(student.getWalkingSpeed()).findLinks(origin, next.getFloor());
        if (route.isEmpty() && origin != next.getFloor()) {
            throw new IllegalArgumentException("시나리오 이동 경로가 없습니다: " + origin.getId() + " → " + next.getFloor().getId());
        }
        double departure = Math.max(arrived, free == null ? next.getStartMinutes() : free.getDeparture());
        Journey journey = new Journey(student, next, previous, origin, departure, earliest, route);
        day.journeys.get(student).add(journey);
        firstDeparture = Math.min(firstDeparture, departure);
        events.add(new Event(journey, schedules, index, 0, origin, departure, serial++));
    }

    int end() { return (int) Math.ceil(lastArrival - TIME_EPSILON); }
    int start() { return Double.isFinite(firstDeparture) ? (int) Math.floor(firstDeparture + TIME_EPSILON) : Integer.MAX_VALUE; }

    SimulationSnapshot snapshotAt(String dayName, int minute) {
        Day day = days.get(dayName);
        Occupancy occupancy = new Occupancy();
        Map<Link, int[]> queues = new HashMap<Link, int[]>();
        Map<Link, Double> waits = new HashMap<Link, Double>();
        Map<String, Integer> flows = new LinkedHashMap<String, Integer>();
        List<String> logs = new ArrayList<String>();
        int inClass = 0, moving = 0, waiting = 0;
        if (day != null) for (List<Journey> journeys : day.journeys.values()) {
            for (Journey journey : journeys) {
                if (before(minute, journey.departure)) {
                    if (engine.isAtOrigin(journey.previous, minute, journey.earliest)) {
                        occupancy.addToFloor(journey.origin, 1); waiting++;
                    }
                    break;
                }
                if (before(minute, journey.arrival)) {
                    moving++;
                    String key = journey.origin.getBuilding().getName() + "|" + journey.schedule.getFloor().getBuilding().getName();
                    Integer count = flows.get(key); flows.put(key, count == null ? 1 : count + 1);
                    for (Step step : journey.steps) {
                        if (before(minute, step.request) || !before(minute, step.exit)) continue;
                        boolean queued = before(minute, step.enter);
                        if (queued) {
                            occupancy.addQueuedFor(step.link, step.from, 1);
                            int[] counts = queues.get(step.link);
                            if (counts == null) { counts = new int[2]; queues.put(step.link, counts); }
                            counts[step.from == step.link.getFrom() ? 0 : 1]++;
                            Double old = waits.get(step.link);
                            waits.put(step.link, Math.max(old == null ? 0 : old, (minute - step.request) * 60));
                        } else occupancy.addToLink(step.link, 1);
                        if (logs.size() < 50) logs.add(journey.student.getName() + ": " + step.link.getName()
                                + (queued ? " 진입 대기" : " 이동") + " → " + journey.schedule.getFloor().getId());
                        break;
                    }
                    break;
                }
                if (minute < journey.schedule.getEndMinutes()) {
                    occupancy.addToFloor(journey.schedule.getFloor(), 1);
                    if (minute >= journey.schedule.getStartMinutes()) inClass++; else waiting++;
                    break;
                }
                // 늦어 이미 끝난 수업에도 목적지까지 이동을 마친 뒤 다음 일정으로 간다.
            }
        }
        Map<Link, WalkMetrics> metrics = new LinkedHashMap<Link, WalkMetrics>();
        for (Link link : engine.getCampus().getLinks()) {
            if (link.getType() != LinkType.WALK || scenario == null) continue;
            Counts counts = day == null ? null : day.counts.get(link);
            int[] queue = queues.get(link);
            double window = scenario.getWindowMinutes();
            metrics.put(link, new WalkMetrics(link, scenario.get(link), occupancy.getLinkCount(link),
                    counts == null ? 0 : Counts.rate(counts.forward, minute, window),
                    counts == null ? 0 : Counts.rate(counts.reverse, minute, window),
                    counts == null ? 0 : Counts.rate(counts.admitted, minute, window),
                    queue == null ? 0 : queue[0], queue == null ? 0 : queue[1],
                    waits.containsKey(link) ? waits.get(link) : 0,
                    counts == null ? 0 : counts.meanDelay(minute, window)));
        }
        return new SimulationSnapshot(dayName, minute, occupancy,
                engine.getCongestionAnalyzer().findBottlenecks(engine.getCampus().getLinks(), occupancy),
                logs, inClass, moving, waiting, flows, metrics,
                (scenario == null ? "" : "시나리오: " + scenario.getName() + " · 현장 미검증"
                        + " · 최근 " + scenario.getWindowMinutes() + "분 수요")
                        + (engine.getCampus().getElevators().isEmpty() ? "" : " · 엘리베이터 평균 대기 · 정원은 참고값"));
    }
}
