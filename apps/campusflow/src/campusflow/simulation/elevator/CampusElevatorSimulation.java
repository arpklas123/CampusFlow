package campusflow.simulation.elevator;

import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.ElevatorLink;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.model.WalkScenario;
import campusflow.simulation.WalkMetrics;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 명시적 하루 계획과 단일 호기/그룹 차량을 공통 초 단위 사건 큐에서 계산한다. Main에 자동 적용하지 않는다. */
public final class CampusElevatorSimulation {
    public enum State { UNACCOUNTED, BEFORE_DEPARTURE, MOVING, WAITING, IN_CLASS }
    public enum Movement { NONE, WALKING, WALK_QUEUE, ELEVATOR_QUEUE, ELEVATOR_RIDING }

    public static final class Step {
        private final Link link;
        private final Link plannedLink;
        private final Floor from;
        private final double requestedSeconds, enteredSeconds, exitedSeconds;
        private final ElevatorRide ride;
        Step(Link link, Floor from, double requested, double entered, double exited, ElevatorRide ride) {
            this(link, link, from, requested, entered, exited, ride);
        }
        Step(Link plannedLink, Link link, Floor from, double requested, double entered, double exited, ElevatorRide ride) {
            this.link = link; this.from = from; requestedSeconds = requested;
            enteredSeconds = entered; exitedSeconds = exited; this.ride = ride;
            this.plannedLink = plannedLink;
        }
        /** 실제 배정 호기의 등록 간선. 그룹 실행에서는 계획 간선과 다를 수 있다. */
        public Link getLink() { return link; }
        public Link getPlannedLink() { return plannedLink; }
        public Floor getFrom() { return from; }
        public double getRequestedSeconds() { return requestedSeconds; }
        public double getEnteredSeconds() { return enteredSeconds; }
        public double getExitedSeconds() { return exitedSeconds; }
        public ElevatorRide getRide() { return ride; }
    }

    public static final class Journey {
        private final Schedule schedule;
        private final Floor origin;
        private final double departureSeconds, arrivalSeconds;
        private final List<Step> steps;
        Journey(Schedule schedule, Floor origin, double departure, double arrival, List<Step> steps) {
            this.schedule = schedule; this.origin = origin;
            departureSeconds = departure; arrivalSeconds = arrival;
            this.steps = Collections.unmodifiableList(new ArrayList<Step>(steps));
        }
        public Schedule getSchedule() { return schedule; }
        public Floor getOrigin() { return origin; }
        public double getDepartureSeconds() { return departureSeconds; }
        public double getArrivalSeconds() { return arrivalSeconds; }
        public double getLatenessSeconds() { return Math.max(0, arrivalSeconds - schedule.getStartMinutes() * 60.0); }
        public List<Step> getSteps() { return steps; }
    }

    public static final class TravelerSnapshot {
        private final String studentId;
        private final State state;
        private final Movement movement;
        private final Floor floor;
        private final Link link;
        TravelerSnapshot(String studentId, State state, Movement movement, Floor floor, Link link) {
            this.studentId = studentId; this.state = state; this.movement = movement;
            this.floor = floor; this.link = link;
        }
        public String getStudentId() { return studentId; }
        public State getState() { return state; }
        public Movement getMovement() { return movement; }
        /** 보행 진입/승강장 대기는 출발층, 구간·객실 이동은 null. */
        public Floor getFloor() { return floor; }
        public Link getLink() { return link; }
    }

    private final String day;
    private final SingleCarSimulation car;
    private final GroupElevatorSimulation groupSimulation;
    private final Map<String, GroupElevatorSimulation> groupSimulations;
    private final Map<String, List<Journey>> journeys;
    private final WalkFlowTimeline walkFlow;

    public CampusElevatorSimulation(Campus campus, Elevator elevator, ElevatorRunSettings settings,
            String day, List<CampusJourneyPlan> plans) {
        this(campus, elevator, settings, null, null, null, day, plans);
    }

    /** 그룹의 계획 승강기 간선은 승강장/목적층을 지정하며, 실제 호기는 도착 때 배정한다. */
    public CampusElevatorSimulation(ElevatorGroup group, String day, List<CampusJourneyPlan> plans) {
        this(group == null ? null : group.getCampus(),
                group == null ? null : group.getMembers().get(0).getElevator(),
                group == null ? null : group.getMembers().get(0).getSettings(), group, null, null, day, plans);
    }

    /** 등록된 모든 그룹·학생을 한 사건 큐에서 실행한다. */
    public CampusElevatorSimulation(ElevatorNetwork network, String day, List<CampusJourneyPlan> plans) {
        this(network == null ? null : network.getCampus(),
                network == null ? null : network.getGroups().values().iterator().next().getMembers().get(0).getElevator(),
                network == null ? null : network.getGroups().values().iterator().next().getMembers().get(0).getSettings(),
                null, network, null, day, plans);
    }

    /** 기존 처리율 프로필과 실제 그룹 운행을 공통 초 단위 사건 큐에 연결한다. */
    public CampusElevatorSimulation(ElevatorNetwork network, WalkScenario walkScenario, String day, List<CampusJourneyPlan> plans) {
        this(network == null ? null : network.getCampus(),
                network == null ? null : network.getGroups().values().iterator().next().getMembers().get(0).getElevator(),
                network == null ? null : network.getGroups().values().iterator().next().getMembers().get(0).getSettings(),
                null, network, requiredWalkScenario(walkScenario), day, plans);
    }
    private static WalkScenario requiredWalkScenario(WalkScenario scenario) {
        if (scenario == null) throw new IllegalArgumentException("보행 처리율 입력이 필요합니다.");
        return scenario;
    }

    private CampusElevatorSimulation(final Campus campus, final Elevator elevator, ElevatorRunSettings settings,
            ElevatorGroup group, final ElevatorNetwork network, WalkScenario walkScenario, String day, List<CampusJourneyPlan> plans) {
        if (campus == null || settings == null || elevator == null
                || !campus.getElevators().contains(elevator)
                || !elevator.getStops().contains(settings.getInitialFloor())
                || day == null || day.trim().isEmpty() || plans == null) {
            throw new IllegalArgumentException("캠퍼스·호기·설정·요일·학생 계획을 확인하세요.");
        }
        for (CampusJourneyPlan plan : plans) {
            if (plan == null) throw new IllegalArgumentException("빈 학생 계획을 넣을 수 없습니다.");
        }
        List<CampusJourneyPlan> ordered = new ArrayList<CampusJourneyPlan>(plans);
        Collections.sort(ordered, new Comparator<CampusJourneyPlan>() {
            public int compare(CampusJourneyPlan a, CampusJourneyPlan b) {
                return a.getStudentId().compareTo(b.getStudentId());
            }
        });
        Set<String> ids = new HashSet<String>();
        for (CampusJourneyPlan plan : ordered) {
            if (!ids.add(plan.getStudentId()) || !day.equals(plan.getDay())) {
                throw new IllegalArgumentException("학생 식별자가 중복되거나 실행 요일이 다릅니다.");
            }
            validate(campus, elevator, settings, group, network, plan);
        }
        final boolean single = group == null && network == null;
        final SingleCarSimulation.Builder builder = single ? new SingleCarSimulation.Builder(elevator, settings,
                new ElevatorDemand(campus, Collections.<ElevatorRequest>emptyList())) : null;
        final GroupElevatorSimulation.Session session = group == null ? null : new GroupElevatorSimulation.Session(group);
        final SingleCarSimulation.Timeline shared = network == null ? null
                : new SingleCarSimulation.Timeline(network.getStartSeconds());
        final Map<String, GroupElevatorSimulation.Session> sessions = new LinkedHashMap<String, GroupElevatorSimulation.Session>();
        if (network != null) {
            for (ElevatorGroup registered : network.getGroups().values()) {
                sessions.put(registered.getId(), new GroupElevatorSimulation.Session(registered, shared));
            }
        }
        final WalkAdmission admission = walkScenario == null ? null : new WalkAdmission(campus, walkScenario);
        Service service = new Service() {
            public void activity(double at, Runnable action) {
                if (shared != null) shared.activity(at, action);
                else if (session == null) builder.activity(at, action); else session.timeline.activity(at, action);
            }
            public void walk(final String id, final Link link, final double requested, final WalkCompletion completion) {
                if (admission == null) completion.entered(requested);
                else shared.walkAdmission(requested, id, new Runnable() {
                    public void run() { completion.entered(admission.enter(link, requested)); }
                });
            }
            public void request(Elevator planned, ElevatorRequest request, final GroupElevatorSimulation.Completion completion) {
                if (network != null) sessions.get(network.getGroupFor(planned).getId()).submit(request, completion);
                else if (session != null) session.submit(request, completion);
                else builder.addRequest(request, new SingleCarSimulation.Completion() {
                    public void arrived(ElevatorRide ride) { completion.arrived(elevator, ride); }
                });
            }
        };
        Map<String, List<Journey>> results = new LinkedHashMap<String, List<Journey>>();
        for (CampusJourneyPlan plan : ordered) {
            List<Journey> list = new ArrayList<Journey>();
            results.put(plan.getStudentId(), list);
            new Traveler(campus, service, plan, list).start(0, settings.getStartSeconds());
        }
        Map<String, GroupElevatorSimulation> completedGroups = new LinkedHashMap<String, GroupElevatorSimulation>();
        if (single) {
            car = new SingleCarSimulation(elevator, settings, builder);
            groupSimulation = null;
        } else if (network == null) {
            groupSimulation = new GroupElevatorSimulation(session);
            car = null;
            completedGroups.put(group.getId(), groupSimulation);
        } else {
            shared.run();
            for (Map.Entry<String, GroupElevatorSimulation.Session> entry : sessions.entrySet()) {
                completedGroups.put(entry.getKey(), new GroupElevatorSimulation(entry.getValue(), false));
            }
            groupSimulation = completedGroups.size() == 1 ? completedGroups.values().iterator().next() : null;
            car = null;
        }
        groupSimulations = Collections.unmodifiableMap(completedGroups);
        Map<String, List<Journey>> frozen = new LinkedHashMap<String, List<Journey>>();
        for (Map.Entry<String, List<Journey>> entry : results.entrySet()) {
            frozen.put(entry.getKey(), Collections.unmodifiableList(new ArrayList<Journey>(entry.getValue())));
        }
        journeys = Collections.unmodifiableMap(frozen);
        walkFlow = walkScenario == null ? null : new WalkFlowTimeline(campus, walkScenario, journeys);
        this.day = day;
    }

    private static void validate(Campus campus, Elevator elevator, ElevatorRunSettings settings,
            ElevatorGroup group, ElevatorNetwork network, CampusJourneyPlan plan) {
        Floor from = plan.getOrigin();
        if (campus.getFloor(from.getId()) != from) throw new IllegalArgumentException("등록된 출발층이 필요합니다.");
        for (CampusJourneyPlan.Visit visit : plan.getVisits()) {
            if (visit.getPlannedDepartureSeconds() < settings.getStartSeconds()) {
                throw new IllegalArgumentException("계획 출발이 차량 시뮬레이션 시작보다 빠릅니다.");
            }
            for (Link link : visit.getRoute()) {
                if (!campus.getLinks().contains(link) || link.getOther(from) == null) {
                    throw new IllegalArgumentException("이동 경로는 등록 간선 객체로 끊김 없이 연결되어야 합니다.");
                }
                if (link.getType() == LinkType.ELEVATOR) {
                    Elevator owner = link instanceof ElevatorLink ? ((ElevatorLink) link).getElevator() : null;
                    boolean allowed = owner == elevator;
                    if (network != null) {
                        network.getGroupFor(owner);
                        allowed = true;
                    } else if (group != null) {
                        allowed = false;
                        for (ElevatorGroup.Member member : group.getMembers()) {
                            if (member.getElevator() == owner) allowed = true;
                        }
                    }
                    if (!allowed) {
                        throw new IllegalArgumentException("이 실행은 선택한 호기/그룹의 등록 승강기 간선만 사용할 수 있습니다.");
                    }
                } else {
                    double seconds = link.getTravelMinutes(plan.getWalkingSpeed()) * 60;
                    if (!Double.isFinite(seconds) || seconds < 0 || (link.getDistance() > 0 && seconds == 0)
                            || link.getWaitingMinutes() != 0) {
                        throw new IllegalArgumentException("보행·계단 시간은 유한한 0 이상이어야 하며 별도 평균 대기는 지원하지 않습니다.");
                    }
                }
                from = link.getOther(from);
            }
            if (from != visit.getSchedule().getFloor() || campus.getFloor(from.getId()) != from) {
                throw new IllegalArgumentException("경로는 등록된 수업층에 도착해야 합니다.");
            }
        }
    }

    public String getDay() { return day; }
    public SingleCarSimulation getCarSimulation() {
        if (car == null) throw new IllegalStateException("그룹 실행은 getGroupSimulations로 차량 결과를 조회하세요.");
        return car;
    }
    public GroupElevatorSimulation getGroupSimulation() {
        if (groupSimulation == null) throw new IllegalStateException("단일 호기는 getCarSimulation, 복수 그룹은 getGroupSimulations로 조회하세요.");
        return groupSimulation;
    }
    /** 그룹 ID 순 불변 결과. 단일 호기 모드는 빈 맵이다. */
    public Map<String, GroupElevatorSimulation> getGroupSimulations() { return groupSimulations; }
    public Map<String, List<Journey>> getJourneys() { return journeys; }

    /** 처리율 모드의 보행 분석. 자유 이동 생성자는 이 API를 제공하지 않는다. */
    public Map<Link, WalkMetrics> getWalkMetricsAtSeconds(double seconds) {
        if (walkFlow == null) throw new IllegalStateException("보행 처리율을 지정한 생성자를 사용하세요.");
        return walkFlow.snapshotAtSeconds(seconds);
    }

    /** [시작, 끝) 경계로 학생 한 명당 정확히 한 상태를 반환한다. 조회 중 사건을 실행하지 않는다. */
    public List<TravelerSnapshot> snapshotAtSeconds(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("조회 시각을 확인하세요.");
        List<TravelerSnapshot> result = new ArrayList<TravelerSnapshot>();
        for (Map.Entry<String, List<Journey>> entry : journeys.entrySet()) {
            result.add(snapshot(entry.getKey(), entry.getValue(), seconds));
        }
        return Collections.unmodifiableList(result);
    }

    private static TravelerSnapshot snapshot(String id, List<Journey> list, double seconds) {
        for (int i = 0; i < list.size(); i++) {
            Journey journey = list.get(i);
            if (seconds < journey.departureSeconds) {
                if (i == 0) return state(id, State.UNACCOUNTED, null);
                return state(id, State.BEFORE_DEPARTURE, journey.origin);
            }
            if (seconds < journey.arrivalSeconds) {
                for (Step step : journey.steps) {
                    if (seconds < step.requestedSeconds || seconds >= step.exitedSeconds) continue;
                    boolean queued = seconds < step.enteredSeconds;
                    Movement movement = step.ride == null ? (queued ? Movement.WALK_QUEUE : Movement.WALKING)
                            : (queued ? Movement.ELEVATOR_QUEUE : Movement.ELEVATOR_RIDING);
                    return new TravelerSnapshot(id, State.MOVING, movement, queued ? step.from : null, step.link);
                }
                throw new IllegalStateException("학생의 이동 기록이 끊겼습니다: " + id);
            }
            if (seconds < journey.schedule.getEndMinutes() * 60.0) {
                return state(id, seconds < journey.schedule.getStartMinutes() * 60.0 ? State.WAITING : State.IN_CLASS,
                        journey.schedule.getFloor());
            }
        }
        return state(id, State.UNACCOUNTED, null);
    }

    private static TravelerSnapshot state(String id, State state, Floor floor) {
        return new TravelerSnapshot(id, state, Movement.NONE, floor, null);
    }

    private static double plus(double time, double duration) {
        double result = time + duration;
        if (!Double.isFinite(result) || duration < 0 || (duration > 0 && result <= time)) {
            throw new IllegalArgumentException("캠퍼스 후속 사건 시각이 표현 가능한 범위를 넘습니다.");
        }
        return result;
    }

    private interface WalkCompletion { void entered(double seconds); }

    private interface Service {
        void walk(String id, Link link, double requested, WalkCompletion completion);
        void activity(double at, Runnable action);
        void request(Elevator planned, ElevatorRequest request, GroupElevatorSimulation.Completion completion);
    }

    private static final class Traveler {
        final Campus campus;
        final Service service;
        final CampusJourneyPlan plan;
        final List<Journey> completed;
        Traveler(Campus campus, Service service, CampusJourneyPlan plan, List<Journey> completed) {
            this.campus = campus; this.service = service; this.plan = plan; this.completed = completed;
        }

        void start(final int index, double arrived) {
            if (index == plan.getVisits().size()) return;
            final CampusJourneyPlan.Visit visit = plan.getVisits().get(index);
            final Floor origin = index == 0 ? plan.getOrigin() : plan.getVisits().get(index - 1).getSchedule().getFloor();
            double previousEnd = index == 0 ? 0 : plan.getVisits().get(index - 1).getSchedule().getEndMinutes() * 60.0;
            final double departure = Math.max(Math.max(arrived, previousEnd), visit.getPlannedDepartureSeconds());
            service.activity(departure, new Runnable() {
                public void run() { step(index, 0, origin, origin, departure, departure, new ArrayList<Step>()); }
            });
        }

        void step(final int visitIndex, final int stepIndex, final Floor origin, final Floor from,
                final double departure, final double time, final List<Step> steps) {
            final CampusJourneyPlan.Visit visit = plan.getVisits().get(visitIndex);
            if (stepIndex == visit.getRoute().size()) {
                completed.add(new Journey(visit.getSchedule(), origin, departure, time, steps));
                start(visitIndex + 1, time);
                return;
            }
            final Link link = visit.getRoute().get(stepIndex);
            final Floor to = link.getOther(from);
            if (link.getType() == LinkType.ELEVATOR) {
                // 길이를 붙여 학번에 구분 문자가 들어 있어도 요청 ID 충돌을 막는다.
                String id = plan.getStudentId().length() + ":" + plan.getStudentId() + ":" + visitIndex + ":" + stepIndex;
                service.request(((ElevatorLink) link).getElevator(), new ElevatorRequest(id, time, from, to), new GroupElevatorSimulation.Completion() {
                    public void arrived(Elevator elevator, final ElevatorRide ride) {
                        Link actual = link;
                        if (((ElevatorLink) link).getElevator() != elevator) {
                            actual = null;
                            for (Link candidate : campus.getAdjacentLinks(from)) {
                                if (candidate instanceof ElevatorLink && ((ElevatorLink) candidate).getElevator() == elevator
                                        && candidate.getOther(from) == to) { actual = candidate; break; }
                            }
                            if (actual == null) throw new IllegalStateException("배정 호기의 등록 운행 간선이 없습니다.");
                        }
                        steps.add(new Step(link, actual, from, time, ride.getBoardedSeconds(), ride.getArrivedSeconds(), ride));
                        service.activity(ride.getArrivedSeconds(), new Runnable() {
                            public void run() {
                                step(visitIndex, stepIndex + 1, origin, to, departure, ride.getArrivedSeconds(), steps);
                            }
                        });
                    }
                });
            } else {
                WalkCompletion completion = new WalkCompletion() {
                    public void entered(double entered) {
                        final double exit = plus(entered, link.getTravelMinutes(plan.getWalkingSpeed()) * 60);
                        steps.add(new Step(link, from, time, entered, exit, null));
                        service.activity(exit, new Runnable() {
                            public void run() { step(visitIndex, stepIndex + 1, origin, to, departure, exit, steps); }
                        });
                    }
                };
                if (link.getType() == LinkType.WALK) {
                    String id = plan.getStudentId().length() + ":" + plan.getStudentId() + ":" + visitIndex + ":" + stepIndex;
                    service.walk(id, link, time, completion);
                } else completion.entered(time);
            }
        }
    }
}
