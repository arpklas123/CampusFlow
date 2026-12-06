package campusflow.simulation.elevator;

import campusflow.model.Elevator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

/** 호출 도착 때만 미완료 요청/유효 탑승 한도, 거리, ID 순으로 배정하는 가상 정책. ETA 최적화가 아니다. */
public final class GroupElevatorSimulation {
    public static final class Candidate {
        private final Elevator elevator;
        private final int outstanding, boardingCapacity;
        private final double positionLevel, directTravelSeconds;
        Candidate(Elevator elevator, int boardingCapacity, int outstanding, double positionLevel, double directTravelSeconds) {
            this.elevator = elevator; this.outstanding = outstanding; this.boardingCapacity = boardingCapacity;
            this.positionLevel = positionLevel; this.directTravelSeconds = directTravelSeconds;
        }
        public Elevator getElevator() { return elevator; }
        /** 이 호출을 배정하기 직전의 배정 후 미하차 인원. 객실 점유율과 다르다. */
        public int getOutstandingCount() { return outstanding; }
        public int getBoardingCapacity() { return boardingCapacity; }
        public double getPositionLevel() { return positionLevel; }
        /** 문·기존 정차·방향을 무시한 직접 주행 시간. 실제 픽업 ETA가 아니다. */
        public double getDirectTravelSeconds() { return directTravelSeconds; }
    }

    public static final class Assignment {
        private final ElevatorHallCall call;
        private final Elevator elevator;
        private final ElevatorRide ride;
        private final List<Candidate> candidates;
        Assignment(Decision decision, ElevatorRide ride) {
            call = decision.call; elevator = decision.selected.member.getElevator();
            candidates = decision.candidates; this.ride = ride;
        }
        public ElevatorHallCall getCall() { return call; }
        public Elevator getElevator() { return elevator; }
        public ElevatorRide getRide() { return ride; }
        public List<Candidate> getCandidates() { return candidates; }
    }

    private static final class LiveCar {
        final ElevatorGroup.Member member;
        final SingleCarSimulation.Builder builder;
        int outstanding;
        LiveCar(ElevatorGroup.Member member, ElevatorDemand empty, SingleCarSimulation.Timeline timeline) {
            this.member = member;
            builder = new SingleCarSimulation.Builder(member.getElevator(), member.getSettings(), empty, timeline);
        }
    }

    private static final class Decision {
        final ElevatorHallCall call;
        final LiveCar selected;
        final List<Candidate> candidates;
        Decision(ElevatorHallCall call, LiveCar selected, List<Candidate> candidates) {
            this.call = call; this.selected = selected;
            this.candidates = Collections.unmodifiableList(new ArrayList<Candidate>(candidates));
        }
    }

    private final ElevatorGroup group;
    private final Map<String, SingleCarSimulation> cars;
    private final List<Assignment> assignments;
    private final Map<String, Assignment> assignmentsById;
    private final long predictionCount, predictionEvents;
    private final int maxPredictionEvents;

    public GroupElevatorSimulation(ElevatorGroup group, ElevatorDemand demand) {
        this(prepared(group, demand));
    }

    private static Session prepared(ElevatorGroup group, ElevatorDemand demand) {
        if (group == null || demand == null) throw new IllegalArgumentException("그룹과 요청 목록이 필요합니다.");
        // 다른 Campus에서 만든 수요도 이 그룹의 등록 객체로 다시 검증한다.
        ElevatorDemand checked = new ElevatorDemand(group.getCampus(), demand.getRequests());
        Session session = new Session(group);
        for (ElevatorRequest request : checked.getRequests()) {
            session.submit(request, null);
        }
        return session;
    }

    GroupElevatorSimulation(Session session) {
        this(session, true);
    }

    /** 공통 큐 실행 뒤에는 다른 그룹을 재실행하지 않고 결과만 동결한다. */
    GroupElevatorSimulation(Session session, boolean execute) {
        if (execute) session.timeline.run();
        Map<String, SingleCarSimulation> completed = new LinkedHashMap<String, SingleCarSimulation>();
        for (LiveCar car : session.live) {
            Elevator elevator = car.member.getElevator();
            completed.put(elevator.getId(), new SingleCarSimulation(elevator, car.member.getSettings(), car.builder));
            if (car.outstanding != 0) throw new IllegalStateException("배정한 승강기 요청이 모두 완료되지 않았습니다.");
        }
        List<Assignment> results = new ArrayList<Assignment>();
        Map<String, Assignment> byId = new LinkedHashMap<String, Assignment>();
        for (Decision decision : session.decisions) {
            Assignment assignment = new Assignment(decision,
                    completed.get(decision.selected.member.getElevator().getId()).getRide(decision.call.getRequestId()));
            results.add(assignment); byId.put(decision.call.getRequestId(), assignment);
        }
        this.group = session.group;
        cars = Collections.unmodifiableMap(completed);
        assignments = Collections.unmodifiableList(results);
        assignmentsById = Collections.unmodifiableMap(byId);
        predictionCount = session.predictionCount; predictionEvents = session.predictionEvents;
        maxPredictionEvents = session.maxPredictionEvents;
    }

    interface Completion { void arrived(Elevator elevator, ElevatorRide ride); }

    /** 외부에 노출하지 않는 구성 세션. 완료된 결과만 공개한다. */
    static final class Session {
        final ElevatorGroup group;
        final SingleCarSimulation.Timeline timeline;
        private final List<LiveCar> live = new ArrayList<LiveCar>();
        private final List<Decision> decisions = new ArrayList<Decision>();
        private final Set<String> submitted = new HashSet<String>();
        private long predictionCount, predictionEvents;
        private int maxPredictionEvents;
        Session(ElevatorGroup group) {
            this(group, new SingleCarSimulation.Timeline(group.getMembers().get(0).getSettings().getStartSeconds()));
        }
        Session(ElevatorGroup group, SingleCarSimulation.Timeline timeline) {
            this.group = group;
            this.timeline = timeline;
            ElevatorDemand empty = new ElevatorDemand(group.getCampus(), Collections.<ElevatorRequest>emptyList());
            for (ElevatorGroup.Member member : group.getMembers()) live.add(new LiveCar(member, empty, timeline));
        }
        ElevatorEtaEstimate estimate(double now, ElevatorRequest hypothetical) {
            if (!Double.isFinite(now) || hypothetical.getRequestedSeconds() < now) {
                throw new IllegalArgumentException("관측 이후의 가상 호출이 필요합니다.");
            }
            final Session shadow = new Session(group, new SingleCarSimulation.Timeline(now));
            int unknown = 0;
            for (int i = 0; i < live.size(); i++) {
                LiveCar source = live.get(i);
                final LiveCar target = shadow.live.get(i);
                unknown += source.builder.copyObservedTo(target.builder, now, new SingleCarSimulation.Completion() {
                    public void arrived(ElevatorRide ride) { target.outstanding--; }
                });
                target.outstanding = target.builder.waiting.size() + target.builder.riders.size();
            }
            final ElevatorRide[] result = new ElevatorRide[1];
            final Elevator[] assigned = new Elevator[1];
            shadow.submit(hypothetical, new Completion() {
                public void arrived(Elevator elevator, ElevatorRide ride) { assigned[0] = elevator; result[0] = ride; }
            });
            int events = 0;
            while (result[0] == null) {
                if (events == 20000) throw new IllegalStateException("엘베 예측 사건 상한20000을 넘었습니다.");
                if (!shadow.timeline.runOne()) throw new IllegalStateException("엘베 예측에서 승차/하차를 완료하지 못했습니다.");
                events++;
            }
            predictionCount++; predictionEvents += events; maxPredictionEvents = Math.max(maxPredictionEvents, events);
            return new ElevatorEtaEstimate(assigned[0], now, result[0], unknown, events);
        }
        void submit(final ElevatorRequest request, final Completion completion) {
            ElevatorGroup.Member first = group.getMembers().get(0);
            if (request == null || request.getRequestedSeconds() < first.getSettings().getStartSeconds()
                    || group.getCampus().getFloor(request.getOrigin().getId()) != request.getOrigin()
                    || group.getCampus().getFloor(request.getDestination().getId()) != request.getDestination()
                    || !first.getElevator().getStops().contains(request.getOrigin())
                    || !first.getElevator().getStops().contains(request.getDestination())
                    || !submitted.add(request.getId())) {
                throw new IllegalArgumentException("그룹 요청의 시각·등록 층·정차 범위·중복 ID를 확인하세요.");
            }
            timeline.dispatch(request.getRequestedSeconds(), request.getId(), new Runnable() {
                public void run() {
                    // 목적층은 배정 후 운행에만 전달한다.
                    Decision decision = choose(request.getHallCall(), live);
                    final LiveCar selected = decision.selected;
                    selected.outstanding++;
                    selected.builder.addRequest(request, new SingleCarSimulation.Completion() {
                        public void arrived(ElevatorRide ride) {
                            selected.outstanding--;
                            if (completion != null) completion.arrived(selected.member.getElevator(), ride);
                        }
                    });
                    decisions.add(decision);
                }
            });
        }
    }

    private static Decision choose(ElevatorHallCall call, List<LiveCar> live) {
        LiveCar selected = null;
        Candidate best = null;
        List<Candidate> candidates = new ArrayList<Candidate>();
        for (LiveCar car : live) {
            Elevator elevator = car.member.getElevator();
            double position = car.builder.positionAt(call.getRequestedSeconds());
            double distance = Math.abs(Elevator.level(call.getOrigin()) - position) * elevator.getFloorHeight() / elevator.getSpeed();
            if (!Double.isFinite(distance) || (distance == 0 && position != Elevator.level(call.getOrigin()))) {
                throw new IllegalArgumentException("배차 후보의 직접 주행 시간을 표현할 수 없습니다.");
            }
            Candidate candidate = new Candidate(elevator, car.builder.boardingCapacity, car.outstanding, position, distance);
            candidates.add(candidate);
            if (best == null || compare(candidate, best) < 0) { best = candidate; selected = car; }
        }
        return new Decision(call, selected, candidates);
    }

    private static int compare(Candidate a, Candidate b) {
        // 실제 승차에 사용하는 유효 한도로 나눈 미완료 요청량을 반올림 없이 비교한다.
        int load = Long.compare((long) a.outstanding * b.boardingCapacity,
                (long) b.outstanding * a.boardingCapacity);
        if (load != 0) return load;
        int distance = Double.compare(a.directTravelSeconds, b.directTravelSeconds);
        return distance == 0 ? a.elevator.getId().compareTo(b.elevator.getId()) : distance;
    }

    /** 임의 관측 시점의 읽기 전용 가상 호출. 원 운행/계측을 바꾸거나 관측 이후 실제 요청을 읽지 않는다. */
    public ElevatorEtaEstimate estimateAt(double now, campusflow.model.Floor origin, campusflow.model.Floor destination, double accessSeconds) {
        double start=group.getMembers().get(0).getSettings().getStartSeconds();
        if(!Double.isFinite(now)||now<start||!Double.isFinite(accessSeconds)||accessSeconds<0||!Double.isFinite(now+accessSeconds))
            throw new IllegalArgumentException("운행 시작 이후 관측 시각과 유한한 접근 시간이 필요합니다.");
        Session observed=new Session(group,new SingleCarSimulation.Timeline(now));
        String id="@query";
        Set<String> ids=new HashSet<String>();
        for(int i=0;i<observed.live.size();i++){
            LiveCar target=observed.live.get(i);
            cars.get(target.member.getElevator().getId()).restoreObservedTo(target.builder,now);
            target.outstanding=target.builder.waiting.size()+target.builder.riders.size();
            ids.addAll(target.builder.passengers.keySet());
        }
        while(ids.contains(id))id+="#";
        return observed.estimate(now,new ElevatorRequest(id,now+accessSeconds,origin,destination));
    }

    public ElevatorGroup getGroup() { return group; }
    /** 탈락한 정차층 조합의 예측 호출까지 포함한 생성 중 연산 계측. */
    public long getPredictionCount() { return predictionCount; }
    public long getPredictionEventCount() { return predictionEvents; }
    public int getMaxPredictionEvents() { return maxPredictionEvents; }
    public Map<String, SingleCarSimulation> getCars() { return cars; }
    public List<Assignment> getAssignments() { return assignments; }
    public Assignment getAssignment(String requestId) {
        Assignment result = assignmentsById.get(requestId);
        if (result == null) throw new IllegalArgumentException("그룹의 배정 요청을 찾을 수 없습니다: " + requestId);
        return result;
    }
}
