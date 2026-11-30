package campusflow.test;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.simulation.elevator.CampusElevatorSimulation;
import campusflow.simulation.elevator.ElevatorGroup;
import campusflow.simulation.elevator.ElevatorRunSettings;
import campusflow.simulation.elevator.ModeChoiceJourneyPlan;
import campusflow.simulation.elevator.ModeChoicePlanner;
import campusflow.simulation.elevator.ModeChoiceSettings;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public final class ModeChoiceTest implements TestSuite {
    public String getName() { return "계단·엘베 비용 선택과 고정 경로 연결"; }
    public void run(Assertions check) throws Exception {
        formulaAndBoundaries(check);
        routesAndUnavailable(check);
        actualTimesAndPlan(check);
        directionalAlternativesAndGroup(check);
        validationAndConcurrentReads(check);
    }
    private static final class Fixture {
        final Campus campus = new Campus();
        final Building building = new Building("MC", "선택관", PlaceKind.LECTURE, 0, 0);
        final Floor one = new Floor("MC1", building, "1", 10, 1);
        final Floor three = new Floor("MC3", building, "3", 10, 1);
        final Floor entry = new Floor("MCB1", building, "B1", 0, 1);
        final Floor room = new Floor("MC4", building, "4", 10, 1);
        final Floor isolated = new Floor("MC5", building, "5", 10, 1);
        final ElevatorGroup.Member profile;
        final ElevatorGroup group;
        final Link stair = new Link(LinkType.STAIR, one, three, 40, 1);
        Fixture(boolean stairs) {
            campus.addBuilding(building);
            for (Floor floor : Arrays.asList(one, three, entry, room, isolated)) campus.addFloor(floor);
            Elevator lift = new Elevator("A", Arrays.asList(one, three), 1, 1, 4, 999, 999, "합성 검사");
            campus.addElevator(lift);
            profile = new ElevatorGroup.Member(lift,
                    new ElevatorRunSettings(one, 0, 3, 2, 1, 4, "합성 서비스"));
            group = new ElevatorGroup(campus, "선택그룹", Collections.singletonList(profile), "합성 공동 승강장");
            if (stairs) campus.addLink(stair);
            campus.addLink(new Link(LinkType.WALK, entry, one, 2, 0));
            campus.addLink(new Link(LinkType.WALK, three, room, 3, 0));
        }
        ModeChoicePlanner planner(double up, double down, double wait) {
            return new ModeChoicePlanner(group, new ModeChoiceSettings(up, down, wait, profile, "사용자 합성 시나리오"));
        }
        Student student(String id, Floor from, Floor to) {
            Student student = new Student(id, "학생", "", 1, from, 1);
            student.getTimeTable().add(new Schedule("월", 0, 1, to, "", "수업"));
            return student;
        }
    }
    private void formulaAndBoundaries(Assertions check) {
        Fixture f = new Fixture(true);
        ModeChoicePlanner.Decision tie = f.planner(1, 0.5, 22).choose(f.one, f.three, 1);
        check.same("동률은 계단", "WALK_STAIRS", tie.getSelected().getMode().name());
        check.same("동률 근거", "비용 동률: 보행·계단 우선", tie.getReason());
        check.near("계단 물리 시간", 40, tie.getSelected().getUpStairSeconds(), 0);
        check.near("계단 비용", 40, tie.getSelected().getCost(), 0);
        ModeChoicePlanner.Candidate lift = tie.getCandidates().get(1);
        check.near("승차 이후: 1+2+8+3+4", 18, lift.getExpectedRideSeconds(), 0);
        check.near("평균 999초 미사용", 40, lift.getCost(), 0);
        check.same("문턱 바로 아래", "ELEVATOR", f.planner(1, 1, 21.999).choose(f.one, f.three, 1).getSelected().getMode().name());
        check.same("문턱 바로 위", "WALK_STAIRS", f.planner(1, 1, 22.001).choose(f.one, f.three, 1).getSelected().getMode().name());
        ModeChoicePlanner.Decision down = f.planner(2, 0.5, 22).choose(f.three, f.one, 1);
        check.near("하행 별도 가중", 20, down.getSelected().getCost(), 0);
        check.near("하행 실제 시간은 40", 40, down.getSelected().getDownStairSeconds(), 0);
        check.same("가중 0은 명시적 비용 0", "WALK_STAIRS", f.planner(0, 0, 0).choose(f.one, f.three, 1).getSelected().getMode().name());
        check.near("속도 반영", 80, f.planner(1, 1, 200).choose(f.one, f.three, 0.5).getSelected().getCost(), 0);
    }
    private void routesAndUnavailable(Assertions check) {
        Fixture f = new Fixture(true);
        ModeChoicePlanner.Decision decision = f.planner(1, 1, 21).choose(f.entry, f.room, 1);
        check.same("보행 포함해 엘베 선택", "ELEVATOR", decision.getSelected().getMode().name());
        check.near("접근·이탈 2+3", 5, decision.getSelected().getWalkingSeconds(), 0);
        check.near("총 비용", 44, decision.getSelected().getCost(), 0);
        Floor at = f.entry;
        for (Link link : decision.getSelected().getRoute()) {
            check.truth("등록 Link 보존", f.campus.getLinks().contains(link));
            at = link.getOther(at);
        }
        check.truth("실제 경로 목적층", at == f.room);
        check.truth("보행·계단 경로 있음", decision.getExclusionReason(ModeChoicePlanner.Mode.WALK_STAIRS).isEmpty());
        ModeChoicePlanner.Decision missing = f.planner(1, 1, 0).choose(f.one, f.isolated, 1);
        check.truth("단절을 비용 0으로 만들지 않음", !missing.isReachable() && missing.getSelected() == null);
        check.same("단절 후보 없음", 0, missing.getCandidates().size());
        check.truth("엘베 제외 사유", !missing.getExclusionReason(ModeChoicePlanner.Mode.ELEVATOR).isEmpty());
        ModeChoicePlanner.Decision same = f.planner(1, 1, 0).choose(f.one, f.one, 1);
        check.truth("같은 층은 유효한 빈 경로", same.isReachable() && same.getSelected().getRoute().isEmpty());
        check.near("같은 층 비용", 0, same.getSelected().getCost(), 0);
        Fixture noStairs = new Fixture(false);
        ModeChoicePlanner.Decision onlyLift = noStairs.planner(1, 1, 1000).choose(noStairs.one, noStairs.three, 1);
        check.same("계단 없으면 비용 높아도 엘베", "ELEVATOR", onlyLift.getSelected().getMode().name());
        check.same("유일 후보", "이용 가능한 유일한 수단", onlyLift.getReason());
        // 계단 등가 거리를 두 번 보정하지 않고 대체 보행 경로도 실제 비용으로 탐색한다.
        f.campus.addLink(new Link(LinkType.WALK, f.one, f.three, 10, 0));
        ModeChoicePlanner.Decision walk = f.planner(10, 10, 100).choose(f.one, f.three, 1);
        check.near("계단 높은 비용이면 보행 우회", 10, walk.getSelected().getCost(), 0);
    }
    private void actualTimesAndPlan(Assertions check) {
        Fixture f = new Fixture(true);
        Student a = f.student("A", f.entry, f.room);
        ModeChoiceJourneyPlan chosen = new ModeChoiceJourneyPlan(f.planner(1, 1, 21), a, "월", Arrays.asList(0.0));
        CampusElevatorSimulation simulation = new CampusElevatorSimulation(f.group, "월", Collections.singletonList(chosen.getPlan()));
        CampusElevatorSimulation.Journey journey = simulation.getJourneys().get("A").get(0);
        check.near("실제 도착: 보행5+승차후18+문열림3", 26, journey.getArrivalSeconds(), 0);
        check.near("예상 대기21을 실제 대기에 더하지 않음", 3, journey.getSteps().get(1).getRide().getWaitingSeconds(), 0);
        Student b = f.student("B", f.entry, f.room);
        ModeChoiceJourneyPlan second = new ModeChoiceJourneyPlan(f.planner(1, 1, 21), b, "월", Arrays.asList(0.0));
        CampusElevatorSimulation crowded = new CampusElevatorSimulation(f.group, "월", Arrays.asList(chosen.getPlan(), second.getPlan()));
        check.truth("실제 정원 대기는 추가 발생", crowded.getJourneys().get("B").get(0).getArrivalSeconds() > journey.getArrivalSeconds());
        check.near("혼잡 결과로 사전 선택을 바꾸지 않음", 44, second.getDecisions().get(0).getSelected().getCost(), 0);
        ModeChoiceJourneyPlan stairs = new ModeChoiceJourneyPlan(f.planner(0.5, 0.5, 22), a, "월", Arrays.asList(0.0));
        CampusElevatorSimulation stairSim = new CampusElevatorSimulation(f.group, "월", Collections.singletonList(stairs.getPlan()));
        check.near("가중 0.5여도 실제 계단 시간 40", 45, stairSim.getJourneys().get("A").get(0).getArrivalSeconds(), 0);
        check.same("계단이면 승차 없음", 0, stairSim.getGroupSimulation().getAssignments().size());
        a.getTimeTable().add(new Schedule("월", 1, 2, f.entry, "", "복귀"));
        ModeChoiceJourneyPlan roundTrip = new ModeChoiceJourneyPlan(f.planner(2, 0.1, 0), a, "월", Arrays.asList(0.0, 60.0));
        check.same("상행 엘베", "ELEVATOR", roundTrip.getDecisions().get(0).getSelected().getMode().name());
        check.same("다음 수업은 하행 계단", "WALK_STAIRS", roundTrip.getDecisions().get(1).getSelected().getMode().name());
    }
    private void directionalAlternativesAndGroup(Assertions check) {
        Fixture f = new Fixture(true);
        // 1→3 직접 계단 40초와 1→B1→3 하행 1초+상행 10초를 비교한다.
        Link down = new Link(LinkType.STAIR, f.one, f.entry, 1, 1);
        Link up = new Link(LinkType.STAIR, f.entry, f.three, 10, 1);
        f.campus.addLink(down); f.campus.addLink(up);
        ModeChoicePlanner.Decision detour = f.planner(1, 0, 100).choose(f.one, f.three, 1);
        check.near("방향별 비용으로 우회 계단 탐색", 10, detour.getSelected().getCost(), 0);
        check.near("상행 시간 별도 보존", 10, detour.getSelected().getUpStairSeconds(), 0);
        check.near("하행 가중 0이어도 물리 시간 보존", 1, detour.getSelected().getDownStairSeconds(), 0);
        check.truth("선택 등록 계단 순서", detour.getSelected().getRoute().get(0) == down
                && detour.getSelected().getRoute().get(1) == up);
        // 0 비용 순환에서도 경로 복원이 끝나고 같은 등록 간선을 반복하지 않는다.
        ModeChoicePlanner.Decision zero = f.planner(0, 0, 100).choose(f.one, f.three, 1);
        check.near("0 비용 순환", 0, zero.getSelected().getCost(), 0);
        check.truth("0 비용 경로 유한", zero.getSelected().getRoute().size() <= f.campus.getFloors().size() - 1);

        Fixture g = new Fixture(true);
        Elevator fast = new Elevator("B", Arrays.asList(g.one, g.three), 1, 2, 4, 0, 0, "다른 속도 합성 호기");
        g.campus.addElevator(fast);
        ElevatorGroup.Member fastMember = new ElevatorGroup.Member(fast, g.profile.getSettings());
        ElevatorGroup group = new ElevatorGroup(g.campus, "다른사양", Arrays.asList(fastMember, g.profile), "합성 그룹");
        ModeChoicePlanner planner = new ModeChoicePlanner(group, new ModeChoiceSettings(1, 1, 0, g.profile, "A를 예측 기준으로 명시"));
        ModeChoiceJourneyPlan first = new ModeChoiceJourneyPlan(planner, g.student("A", g.one, g.three), "월", Arrays.asList(0.0));
        ModeChoiceJourneyPlan second = new ModeChoiceJourneyPlan(planner, g.student("B", g.one, g.three), "월", Arrays.asList(0.0));
        CampusElevatorSimulation sim = new CampusElevatorSimulation(group, "월", Arrays.asList(second.getPlan(), first.getPlan()));
        check.near("예측 기준 A의 주행 8초 사용", 18, second.getDecisions().get(0).getSelected().getCost(), 0);
        CampusElevatorSimulation.Step actual = sim.getJourneys().get("B").get(0).getSteps().get(0);
        check.truth("계획과 실제 호기 간선 분리", actual.getPlannedLink() != actual.getLink());
        check.near("배정 B의 실제 주행 4초 사용", 17, actual.getExitedSeconds(), 0);
        check.near("첫 요청 A는 실제 21초", 21, sim.getJourneys().get("A").get(0).getArrivalSeconds(), 0);
        check.truth("선택 비용을 실제 혼잡으로 갱신하지 않음", first.getDecisions().get(0).getSelected().getCost()
                == second.getDecisions().get(0).getSelected().getCost());
    }
    private void validationAndConcurrentReads(final Assertions check) throws Exception {
        final Fixture f = new Fixture(true);
        final ModeChoicePlanner planner = f.planner(1, 1, 21);
        for (double invalid : new double[] { -1, Double.NaN, Double.POSITIVE_INFINITY }) {
            try { new ModeChoiceSettings(invalid, 1, 1, f.profile, "근거"); check.fail("잘못된 가중치 허용"); }
            catch (IllegalArgumentException expected) { check.counted(); }
            try { new ModeChoiceSettings(1, 1, invalid, f.profile, "근거"); check.fail("잘못된 대기 허용"); }
            catch (IllegalArgumentException expected) { check.counted(); }
        }
        try { new ModeChoiceSettings(1, 1, 1, f.profile, " "); check.fail("근거 누락 허용"); }
        catch (IllegalArgumentException expected) { check.counted(); }
        try { f.planner(Double.MAX_VALUE, 1, 0).choose(f.one, f.three, 1); check.fail("비용 오버플로 허용"); }
        catch (IllegalArgumentException expected) { check.counted(); }
        try { planner.choose(f.one, f.three, 0.01); check.fail("엔진과 다른 최소 속도 허용"); }
        catch (IllegalArgumentException expected) { check.counted(); }
        try { planner.choose(new Floor("MC1", f.building, "1", 10, 1), f.three, 1); check.fail("미등록 층 허용"); }
        catch (IllegalArgumentException expected) { check.counted(); }
        try { new ModeChoicePlanner(f.group, new ModeChoiceSettings(1, 1, 1, new Fixture(true).profile, "근거")); check.fail("다른 그룹 프로필 허용"); }
        catch (IllegalArgumentException expected) { check.counted(); }
        try { new ModeChoiceJourneyPlan(planner, f.student("A", f.one, f.isolated), "월", Arrays.asList(0.0)); check.fail("도달 불가 계획 허용"); }
        catch (IllegalArgumentException expected) { check.counted(); }
        try { new ModeChoiceJourneyPlan(planner, f.student("A", f.one, f.three), "월", Collections.<Double>emptyList()); check.fail("출발 누락 허용"); }
        catch (IllegalArgumentException expected) { check.counted(); }
        try { planner.choose(f.one, f.three, 1).getSelected().getRoute().clear(); check.fail("선택 경로 변경 허용"); }
        catch (UnsupportedOperationException expected) { check.counted(); }
        final AtomicReference<Throwable> error = new AtomicReference<Throwable>();
        Thread[] threads = new Thread[4];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(new Runnable() {
                public void run() {
                    try {
                        for (int n = 0; n < 50; n++) {
                            ModeChoicePlanner.Decision up = planner.choose(f.one, f.three, 1);
                            ModeChoicePlanner.Decision down = planner.choose(f.three, f.one, 1);
                            if (up.getSelected().getCost() != 39 || down.getSelected().getCost() != 39) {
                                throw new AssertionError("동시 선택 결과 불일치");
                            }
                        }
                    } catch (Throwable thrown) { error.compareAndSet(null, thrown); }
                }
            });
            threads[i].start();
        }
        for (Thread thread : threads) thread.join();
        check.truth("4스레드 순서 교차 선택", error.get() == null);
    }
}
