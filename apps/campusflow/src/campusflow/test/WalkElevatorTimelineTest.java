package campusflow.test;

import campusflow.model.*;
import campusflow.simulation.WalkMetrics;
import campusflow.simulation.elevator.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public final class WalkElevatorTimelineTest implements TestSuite {
    public String getName() { return "보행 처리율·엘베 실제 운행 공통 시간축"; }
    public void run(Assertions check) throws Exception {
        Fixture f = new Fixture(1);
        List<CampusJourneyPlan> plans = Arrays.asList(f.plan("P", 0, false), f.plan("Q", 0, false), f.plan("R", 0, false));
        final CampusElevatorSimulation sim = new CampusElevatorSimulation(f.network, f.scenario(), "월", plans);
        check.near("첫 학생: 접근2+엘베13+보행3", 18, sim.getJourneys().get("P").get(0).getArrivalSeconds(), 0);
        check.near("Q: 접근 대기와 출구 대기", 38, sim.getJourneys().get("Q").get(0).getArrivalSeconds(), 0);
        check.near("R: 차량 재픽업과 출구 대기", 58, sim.getJourneys().get("R").get(0).getArrivalSeconds(), 0);
        for (String id : Arrays.asList("P", "Q", "R")) {
            List<CampusElevatorSimulation.Step> steps = sim.getJourneys().get(id).get(0).getSteps();
            check.near("실제 접근 완료 뒤 호출", steps.get(0).getExitedSeconds(), steps.get(1).getRequestedSeconds(), 0);
            check.near("실제 하차 뒤 출구 진입 요청", steps.get(1).getExitedSeconds(), steps.get(2).getRequestedSeconds(), 0);
        }
        check.near("미래 승차결과로 접근 지연을 계산하지 않음", 12,
                sim.getJourneys().get("Q").get(0).getSteps().get(1).getRequestedSeconds(), 0);
        check.truth("보행 대기는 독립 하위 상태", sim.snapshotAtSeconds(5).get(1).getMovement() == CampusElevatorSimulation.Movement.WALK_QUEUE);
        check.truth("보행 대기의 실제 위치", sim.snapshotAtSeconds(5).get(1).getFloor() == f.entry);
        WalkMetrics first = sim.getWalkMetricsAtSeconds(5).get(f.approach);
        check.same("접근 대기2명", 2, first.queued);
        check.near("최장 진입 대기", 5, first.longestWaitSeconds, 0);
        check.near("명/분 용량: 간격10초", 6, first.capacity, 1e-12);
        check.near("미래 입장은 통과량에 포함하지 않음", 1, first.throughput, 0);
        check.near("입장 시점 평균 지연", 5, sim.getWalkMetricsAtSeconds(10).get(f.approach).admittedDelaySeconds, 0);
        CampusElevatorSimulation reversed = new CampusElevatorSimulation(f.network, f.scenario(), "월", Arrays.asList(plans.get(2), plans.get(1), plans.get(0)));
        CampusElevatorSimulation future = new CampusElevatorSimulation(f.network, f.scenario(), "월", Arrays.asList(
                plans.get(0), plans.get(1), plans.get(2), f.plan("미래", 1000, false)));
        for (String id : Arrays.asList("P", "Q", "R")) {
            check.near("입력 역순 독립", sim.getJourneys().get(id).get(0).getArrivalSeconds(), reversed.getJourneys().get(id).get(0).getArrivalSeconds(), 0);
            check.near("미래 학생 독립", sim.getJourneys().get(id).get(0).getArrivalSeconds(), future.getJourneys().get(id).get(0).getArrivalSeconds(), 0);
        }
        for (double t = 0; t <= 100; t += .5) {
            List<CampusElevatorSimulation.TravelerSnapshot> states = sim.snapshotAtSeconds(t);
            Map<Link, WalkMetrics> metrics = sim.getWalkMetricsAtSeconds(t);
            check.same("학생 수 보존", 3, states.size());
            for (Link link : Arrays.asList(f.approach, f.corridor)) {
                int queued = 0, moving = 0;
                for (CampusElevatorSimulation.TravelerSnapshot state : states) if (state.getLink() == link) {
                    if (state.getMovement() == CampusElevatorSimulation.Movement.WALK_QUEUE) queued++;
                    if (state.getMovement() == CampusElevatorSimulation.Movement.WALKING) moving++;
                }
                check.same("학생/보행 대기 집계 일치", queued, metrics.get(link).queued);
                check.near("구간 밀도에서 대기 제외", moving / link.getDistance(), metrics.get(link).density, 1e-12);
            }
            for (SingleCarSimulation car : sim.getGroupSimulation().getCars().values()) {
                int queued = 0, riding = 0;
                for (CampusElevatorSimulation.TravelerSnapshot state : states) {
                    if (!(state.getLink() instanceof ElevatorLink) || ((ElevatorLink) state.getLink()).getElevator() != car.getElevator()) continue;
                    if (state.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_QUEUE) queued++;
                    if (state.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_RIDING) riding++;
                }
                check.same("객실 학생 보존", riding, car.snapshotAtSeconds(t).getOnboardCount());
                check.same("승강장 학생 보존", queued, car.snapshotAtSeconds(t).getQueuedCount());
                check.truth("객실 정원 유지", riding <= car.getElevator().getCapacity());
            }
        }
        sharedDirectionsAndLateness(check, f);
        validation(check, f, sim);
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();
        for (int i = 0; i < 4; i++) {
            Thread thread = new Thread(new Runnable() { public void run() {
                try {
                    for (int n = 0; n < 100; n++) {
                        sim.snapshotAtSeconds(100); sim.snapshotAtSeconds(5);
                        if (sim.getWalkMetricsAtSeconds(5).values().iterator().next().queued != 2) throw new AssertionError("조회 상태 변경");
                    }
                } catch (Throwable error) { failure.compareAndSet(null, error); }
            } });
            threads.add(thread); thread.start();
        }
        for (Thread thread : threads) thread.join();
        check.truth("4스레드/되감기 조회", failure.get() == null);
    }
    private void sharedDirectionsAndLateness(Assertions check, Fixture f) {
        Student a = f.student("A", f.entry, f.one, false), b = f.student("B", f.one, f.entry, false);
        CampusJourneyPlan pa = new CampusJourneyPlan(a, "월", Arrays.asList(new CampusJourneyPlan.Visit(a.getTimeTable().getSchedules().get(0), 0, Arrays.asList(f.approach))));
        CampusJourneyPlan pb = new CampusJourneyPlan(b, "월", Arrays.asList(new CampusJourneyPlan.Visit(b.getTimeTable().getSchedules().get(0), 0, Arrays.asList(f.approach))));
        CampusElevatorSimulation both = new CampusElevatorSimulation(f.network, f.scenario(), "월", Arrays.asList(pb, pa));
        check.near("양방향 진입 자원 공유", 10, both.getJourneys().get("B").get(0).getSteps().get(0).getEnteredSeconds(), 0);
        WalkMetrics metrics = both.getWalkMetricsAtSeconds(5).get(f.approach);
        check.same("반대 방향 대기", 1, metrics.queuedTo);
        check.near("정방향 수요", 1, metrics.forwardDemand, 0);
        check.near("역방향 수요", 1, metrics.reverseDemand, 0);
        check.near("시간창 왼쪽 경계 제외", 0, both.getWalkMetricsAtSeconds(60).get(f.approach).forwardDemand, 0);
        Fixture slow = new Fixture(11);
        CampusElevatorSimulation late = new CampusElevatorSimulation(slow.network, slow.scenario(), "월", Arrays.asList(slow.plan("P", 0, true)));
        List<CampusElevatorSimulation.Journey> list = late.getJourneys().get("P");
        check.near("서비스 지연 첫 도착", 68, list.get(0).getArrivalSeconds(), 0);
        check.near("후속 출발 지연 전파", 68, list.get(1).getDepartureSeconds(), 0);
        check.near("역방향 보행도 이전 진입 예약 공유", 85, list.get(1).getSteps().get(0).getEnteredSeconds(), 0);
        check.near("후속 호출은 병목 해소 뒤", 88, list.get(1).getSteps().get(1).getRequestedSeconds(), 0);
        CampusElevatorSimulation free = new CampusElevatorSimulation(f.network, "월", Arrays.asList(pa, pb));
        CampusElevatorSimulation unknown = new CampusElevatorSimulation(f.network,
                new WalkScenario("미정", 1, Collections.<Link, WalkScenario.Profile>emptyMap()), "월", Arrays.asList(pa, pb));
        check.near("미지정 처리율은 기존 자유 이동", free.getJourneys().get("B").get(0).getArrivalSeconds(), unknown.getJourneys().get("B").get(0).getArrivalSeconds(), 0);
        check.same("미지정은 미정 표시", "미정", unknown.getWalkMetricsAtSeconds(0).get(f.approach).getStatus());
        Map<Link, WalkScenario.Profile> zeroProfile = new HashMap<Link, WalkScenario.Profile>();
        zeroProfile.put(f.approach, new WalkScenario.Profile(1, 0, "처리율 미정"));
        CampusElevatorSimulation zeroCapacity = new CampusElevatorSimulation(f.network, new WalkScenario("미정", 1, zeroProfile), "월", Arrays.asList(pa, pb));
        check.near("0 처리율도 차단이 아닌 미정", 2, zeroCapacity.getJourneys().get("B").get(0).getArrivalSeconds(), 0);
        Fixture zero = new Fixture(0);
        check.near("0초 서비스에서도 보행/차량 사건 완료", 13, new CampusElevatorSimulation(zero.network, zero.scenario(), "월",
                Arrays.asList(zero.plan("Z", 0, false))).getJourneys().get("Z").get(0).getArrivalSeconds(), 0);
        check.same("빈 수요 보행 결과", 0, new CampusElevatorSimulation(f.network, f.scenario(), "월",
                Collections.<CampusJourneyPlan>emptyList()).getWalkMetricsAtSeconds(0).get(f.approach).queued);
    }
    private void validation(Assertions check, Fixture f, CampusElevatorSimulation sim) {
        boolean rejected = false;
        try { sim.getWalkMetricsAtSeconds(0).clear(); } catch (UnsupportedOperationException expected) { rejected = true; }
        check.truth("보행 결과 맵 불변", rejected); rejected = false;
        try { sim.getWalkMetricsAtSeconds(Double.NaN); } catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("조회 시각 검증", rejected); rejected = false;
        Map<Link, WalkScenario.Profile> bad = new HashMap<Link, WalkScenario.Profile>();
        bad.put(f.lift, new WalkScenario.Profile(1, 1, "잘못된 대상"));
        try { new CampusElevatorSimulation(f.network, new WalkScenario("검사", 1, bad), "월", Collections.<CampusJourneyPlan>emptyList()); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("승강기 처리율 입력 거부", rejected); rejected = false;
        bad.clear(); bad.put(new Link(LinkType.WALK, f.entry, f.one, 2, 0), new WalkScenario.Profile(1, 1, "미등록"));
        try { new CampusElevatorSimulation(f.network, new WalkScenario("검사", 1, bad), "월", Collections.<CampusJourneyPlan>emptyList()); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("미등록 처리율 대상 거부", rejected); rejected = false;
        bad.clear(); bad.put(f.approach, new WalkScenario.Profile(Double.MIN_VALUE, Double.MIN_VALUE, "표현 불가"));
        try { new CampusElevatorSimulation(f.network, new WalkScenario("검사", 1, bad), "월", Collections.<CampusJourneyPlan>emptyList()); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("양의 처리율 소실 거부", rejected);
        rejected = false;
        try { f.scenario().getProfiles().clear(); } catch (UnsupportedOperationException expected) { rejected = true; }
        check.truth("입력 프로필 맵 불변", rejected); rejected = false;
        try { new CampusElevatorSimulation(f.network, "월", Collections.<CampusJourneyPlan>emptyList()).getWalkMetricsAtSeconds(0); }
        catch (IllegalStateException expected) { rejected = true; }
        check.truth("자유 이동 모드는 처리율 결과로 오인하지 않음", rejected);
    }
    private static final class Fixture {
        final Campus campus = new Campus();
        final Building building = new Building("W", "공통관", PlaceKind.LECTURE, 0, 0);
        final Floor entry = new Floor("입구", building, "B1", 0, 1), one = new Floor("1층", building, "1", 10, 1);
        final Floor three = new Floor("3층", building, "3", 10, 1), room = new Floor("수업층", building, "4", 10, 1);
        final Link approach = new Link(LinkType.WALK, entry, one, 2, 0), corridor = new Link(LinkType.WALK, three, room, 3, 0);
        final Link lift;
        final ElevatorNetwork network;
        Fixture(double service) {
            campus.addBuilding(building);
            for (Floor floor : Arrays.asList(entry, one, three, room)) campus.addFloor(floor);
            campus.addLink(approach); campus.addLink(corridor);
            List<ElevatorGroup.Member> members = new ArrayList<ElevatorGroup.Member>();
            for (String id : Arrays.asList("A", "B")) {
                Elevator car = new Elevator(id, Arrays.asList(one, three), 1, 1, 4, 30, 8, "합성 사양"); campus.addElevator(car);
                members.add(new ElevatorGroup.Member(car, new ElevatorRunSettings(one, 0, service, service, service, service, "합성 서비스")));
            }
            lift = campus.findLink(one, three, LinkType.ELEVATOR);
            network = new ElevatorNetwork(campus, Arrays.asList(new ElevatorGroup(campus, "G", members, "합성 그룹")), "검증용");
        }
        WalkScenario scenario() {
            Map<Link, WalkScenario.Profile> profiles = new HashMap<Link, WalkScenario.Profile>();
            profiles.put(approach, new WalkScenario.Profile(1, .1, "합성: 진입 간격 10초"));
            profiles.put(corridor, new WalkScenario.Profile(1, .05, "합성: 진입 간격 20초"));
            return new WalkScenario("합성 보행 처리율", 1, profiles);
        }
        Student student(String id, Floor from, Floor to, boolean back) {
            Student student = new Student(id, "학생", "", 1, from, 1);
            student.getTimeTable().add(new Schedule("월", 0, 1, to, "", "첫 수업"));
            if (back) student.getTimeTable().add(new Schedule("월", 1, 2, from, "", "복귀"));
            return student;
        }
        CampusJourneyPlan plan(String id, double departure, boolean back) {
            Student student = student(id, entry, room, back);
            List<CampusJourneyPlan.Visit> visits = new ArrayList<CampusJourneyPlan.Visit>();
            visits.add(new CampusJourneyPlan.Visit(student.getTimeTable().getSchedules().get(0), departure, Arrays.asList(approach, lift, corridor)));
            if (back) visits.add(new CampusJourneyPlan.Visit(student.getTimeTable().getSchedules().get(1), 60, Arrays.asList(corridor, lift, approach)));
            return new CampusJourneyPlan(student, "월", visits);
        }
    }
}
