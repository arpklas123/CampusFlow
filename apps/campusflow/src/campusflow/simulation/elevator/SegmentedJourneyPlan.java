package campusflow.simulation.elevator;

import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.model.Student;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 명시적 구간 경계별 선택과 보행을 하나의 기존 실행 계획으로 조립한다. */
public final class SegmentedJourneyPlan {
    public static final class Leg {
        private final Floor destination;
        private final ModeChoicePlanner planner;
        private final List<Link> walk;
        private Leg(Floor destination, ModeChoicePlanner planner, List<Link> walk) {
            if (destination == null || (planner == null && walk == null)) {
                throw new IllegalArgumentException("구간 목적층과 선택기 또는 보행 경로가 필요합니다.");
            }
            this.destination = destination; this.planner = planner;
            this.walk = walk == null ? null : Collections.unmodifiableList(new ArrayList<Link>(walk));
        }
        public static Leg choice(Floor destination, ModeChoicePlanner planner) {
            if (planner == null) throw new IllegalArgumentException("구간 선택기가 필요합니다.");
            return new Leg(destination, planner, null);
        }
        /** 보행 경로의 출입층·실외 경계는 호출자가 명시한다. */
        public static Leg walk(Floor destination, List<Link> route) { return new Leg(destination, null, route); }
    }
    public static final class Visit {
        private final double departure;
        private final List<Leg> legs;
        public Visit(double plannedDepartureSeconds, List<Leg> legs) {
            if (!Double.isFinite(plannedDepartureSeconds) || plannedDepartureSeconds < 0 || legs == null) {
                throw new IllegalArgumentException("유한한 계획 출발 시각과 구간 목록이 필요합니다.");
            }
            for (Leg leg : legs) if (leg == null) throw new IllegalArgumentException("빈 이동 구간은 허용하지 않습니다.");
            departure = plannedDepartureSeconds;
            this.legs = Collections.unmodifiableList(new ArrayList<Leg>(legs));
        }
    }
    public static final class LegResult {
        private final Floor origin, destination;
        private final String groupId;
        private final ModeChoicePlanner.Decision decision;
        private final List<Link> route;
        private LegResult(Floor origin, Leg leg, ModeChoicePlanner.Decision decision, List<Link> route) {
            this.origin = origin; destination = leg.destination;
            groupId = leg.planner == null ? null : leg.planner.getGroup().getId();
            this.decision = decision;
            this.route = Collections.unmodifiableList(new ArrayList<Link>(route));
        }
        public Floor getOrigin() { return origin; }
        public Floor getDestination() { return destination; }
        /** 명시적 보행 구간은 null, 선택 구간은 계단을 골랐어도 비교 그룹 ID를 보존한다. */
        public String getGroupId() { return groupId; }
        public ModeChoicePlanner.Decision getDecision() { return decision; }
        public List<Link> getRoute() { return route; }
    }

    private final CampusJourneyPlan plan;
    private final List<List<LegResult>> results;
    public SegmentedJourneyPlan(ElevatorNetwork network, Student student, String day, List<Visit> input) {
        if (network == null || student == null || day == null || day.trim().isEmpty() || input == null
                || student.getStartFloor() == null
                || network.getCampus().getFloor(student.getStartFloor().getId()) != student.getStartFloor()
                || !Double.isFinite(student.getWalkingSpeed()) || student.getWalkingSpeed() < 0.1) {
            throw new IllegalArgumentException("네트워크·등록 출발층의 학생·요일·구간 계획·보행 속도를 확인하세요.");
        }
        List<Schedule> schedules = new ArrayList<Schedule>();
        for (Schedule schedule : student.getTimeTable().getSchedules()) {
            if (day.equals(schedule.getDay())) schedules.add(schedule);
        }
        if (input.size() != schedules.size()) throw new IllegalArgumentException("요일의 모든 수업 방문을 입력하세요.");
        List<CampusJourneyPlan.Visit> visits = new ArrayList<CampusJourneyPlan.Visit>();
        List<List<LegResult>> records = new ArrayList<List<LegResult>>();
        Floor from = student.getStartFloor();
        for (int i = 0; i < input.size(); i++) {
            Visit visit = input.get(i);
            if (visit == null || visit.departure < network.getStartSeconds()) {
                throw new IllegalArgumentException("방문 계획과 네트워크 시작 이후의 출발 시각이 필요합니다.");
            }
            List<Link> route = new ArrayList<Link>();
            List<LegResult> legs = new ArrayList<LegResult>();
            for (Leg leg : visit.legs) {
                if (network.getCampus().getFloor(leg.destination.getId()) != leg.destination) {
                    throw new IllegalArgumentException("구간 목적층은 등록 객체여야 합니다.");
                }
                ModeChoicePlanner.Decision decision = null;
                List<Link> selected = leg.walk;
                if (leg.planner != null) {
                    ElevatorGroup group = leg.planner.getGroup();
                    if (network.getGroups().get(group.getId()) != group) {
                        throw new IllegalArgumentException("선택기는 네트워크에 등록한 그룹 객체를 사용해야 합니다.");
                    }
                    decision = leg.planner.choose(from, leg.destination, student.getWalkingSpeed());
                    if (!decision.isReachable()) throw new IllegalArgumentException("학생 " + student.getStudentId()
                            + "의 " + (i + 1) + "번째 수업 구간에 이용 가능한 경로가 없습니다.");
                    selected = decision.getSelected().getRoute();
                } else {
                    Floor at = from;
                    for (Link link : selected) {
                        if (link == null || link.getType() != LinkType.WALK
                                || !network.getCampus().getLinks().contains(link) || link.getOther(at) == null) {
                            throw new IllegalArgumentException("보행 구간은 연결된 등록 WALK 간선만 사용할 수 있습니다.");
                        }
                        double seconds = link.getTravelMinutes(student.getWalkingSpeed()) * 60;
                        if (!Double.isFinite(seconds) || seconds < 0 || (link.getDistance() > 0 && seconds == 0)
                                || link.getWaitingMinutes() != 0) {
                            throw new IllegalArgumentException("보행 구간의 시간·평균 대기 입력이 지원 범위를 벗어났습니다.");
                        }
                        at = link.getOther(at);
                    }
                    if (at != leg.destination) throw new IllegalArgumentException("보행 구간이 지정 목적층에 도착하지 않습니다.");
                }
                legs.add(new LegResult(from, leg, decision, selected));
                route.addAll(selected); from = leg.destination;
            }
            if (from != schedules.get(i).getFloor()) throw new IllegalArgumentException("마지막 구간은 수업층에 도착해야 합니다.");
            visits.add(new CampusJourneyPlan.Visit(schedules.get(i), visit.departure, route));
            records.add(Collections.unmodifiableList(legs));
        }
        plan = new CampusJourneyPlan(student, day, visits);
        results = Collections.unmodifiableList(records);
    }
    public CampusJourneyPlan getPlan() { return plan; }
    /** 수업 순서 → 명시적 구간 순서의 불변 결과. */
    public List<List<LegResult>> getResults() { return results; }
}
