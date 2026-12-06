package campusflow.test;

import campusflow.model.*;
import campusflow.algorithm.PedestrianPathFinder;
import campusflow.simulation.elevator.*;
import java.util.*;

public final class CampusJourneyPlannerTest implements TestSuite {
    public String getName() { return "학교 그래프·시간표 자동 계획과 그룹 비교"; }
    public void run(Assertions check) {
        Fixture f = new Fixture();
        CampusJourneyPlanner planner = f.planner(Collections.<Building, Floor>emptyMap());
        check.truth("그래프의 유일한 출입층 사용", planner.getEntrances().get(f.a) == f.a1 && planner.getEntrances().get(f.b) == f.b1);
        List<SegmentedJourneyPlan> plans = planner.createPlans(Arrays.asList(f.student()), "월", 600);
        SegmentedJourneyPlan chosen = plans.get(0);
        check.same("출발·보행·계단 세 구간", 3, chosen.getResults().get(0).size());
        check.same("두 그룹 모두 비교", 2, chosen.getResults().get(0).get(0).getComparisons().size());
        check.same("더 빠른 그룹 선택", "Z-fast", chosen.getResults().get(0).get(0).getGroupId());
        check.same("미활성 건물은 비교 그룹 없음", null, chosen.getResults().get(0).get(2).getGroupId());
        check.truth("미활성 건물의 계단 간선", chosen.getResults().get(0).get(2).getRoute().get(0) == f.bStair);
        check.near("첫 출발은 시작 시각 이상", 0, chosen.getPlan().getVisits().get(0).getPlannedDepartureSeconds(), 0);
        check.near("다음 출발은 직전 수업 종료 이상", 60, chosen.getPlan().getVisits().get(1).getPlannedDepartureSeconds(), 0);
        CampusElevatorSimulation sim = new CampusElevatorSimulation(f.network, "월", Arrays.asList(chosen.getPlan()));
        check.near("그룹 이동4+보행5+계단40", 49, sim.getJourneys().get("S").get(0).getArrivalSeconds(), 0);
        check.near("돌아오는 경로도 자동 조립", 109, sim.getJourneys().get("S").get(1).getArrivalSeconds(), 0);
        check.same("다른 요일 빈 계획", 0, planner.createPlans(Arrays.asList(f.student()), "화", 0).get(0).getPlan().getVisits().size());
        boolean rejected = false;
        try { planner.createPlans(Arrays.asList(f.student(), f.student()), "월", 0); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("학생 중복 거부", rejected); rejected = false;
        try { planner.createPlans(Arrays.asList(f.student()), "월", Double.NaN); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("미확정 출발 여유 거부", rejected); rejected = false;
        try { new CampusJourneyPlanner(f.network, Arrays.asList(f.slow), Collections.<Building, Floor>emptyMap(), "검사"); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("그룹 선택 설정 누락 거부", rejected); rejected = false;
        ModeChoicePlanner mismatched = new ModeChoicePlanner(f.fast.getGroup(), new ModeChoiceSettings(2, 1, 0,
                f.fast.getSettings().getPredictionProfile(), "다른 계단 가중치"));
        try { new CampusJourneyPlanner(f.network, Arrays.asList(f.slow, mismatched), Collections.<Building, Floor>emptyMap(), "검사"); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("그룹 간 서로 다른 비용 기준 거부", rejected); rejected = false;
        try { chosen.getResults().get(0).get(0).getComparisons().clear(); }
        catch (UnsupportedOperationException expected) { rejected = true; }
        check.truth("비교 기록 불변", rejected);
        // 같은 비용에서는 그룹 입력 순서보다 보행·계단을 먼저 선택한다.
        ModeChoicePlanner tie = new ModeChoicePlanner(f.fast.getGroup(), new ModeChoiceSettings(1, 1, 36,
                f.fast.getSettings().getPredictionProfile(), "계단 40과 동률"));
        CampusJourneyPlanner tied = new CampusJourneyPlanner(f.network, Arrays.asList(tie,
                new ModeChoicePlanner(f.slow.getGroup(), new ModeChoiceSettings(1, 1, 32,
                        f.slow.getSettings().getPredictionProfile(), "동률"))), Collections.<Building, Floor>emptyMap(), "동률 검사");
        check.same("그룹 동률은 ID 고정", "A-slow", tied.createPlans(Arrays.asList(f.student()), "월", 0)
                .get(0).getResults().get(0).get(0).getGroupId());
        check.same("수단 동률은 계단", "WALK_STAIRS", tied.createPlans(Arrays.asList(f.student()), "월", 0)
                .get(0).getResults().get(0).get(0).getDecision().getSelected().getMode().name());
        // 외부 연결층이 두 개면 자동으로 1층을 선택하지 않는다.
        f.campus.addLink(new Link(LinkType.WALK, f.a3, f.b1, 50, 0));
        CampusJourneyPlanner ambiguous = f.planner(Collections.<Building, Floor>emptyMap());
        rejected = false;
        try { ambiguous.createPlans(Arrays.asList(f.student()), "월", 0); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("다중 출입층 명시 요구", rejected);
        Map<Building, Floor> explicit = new HashMap<Building, Floor>(); explicit.put(f.a, f.a1);
        check.same("명시 출입층으로 해소", 2, f.planner(explicit).createPlans(Arrays.asList(f.student()), "월", 0)
                .get(0).getPlan().getVisits().size());
        Fixture paths = new Fixture();
        check.truth("보행 전용 탐색은 계단을 이용하지 않음", PedestrianPathFinder.find(paths.campus,
                paths.a1, paths.b3, 1, 1, 1, true) == null);
        check.same("가중 0 계단도 복원", 1, PedestrianPathFinder.find(paths.campus, paths.b3, paths.b1, 1, 0, 0, false).size());
        check.truth("같은 층 빈 경로", PedestrianPathFinder.find(paths.campus, paths.a1, paths.a1, 1, 1, 1, true).isEmpty());
        rejected = false;
        try { PedestrianPathFinder.find(paths.campus, new Floor("A1", paths.a, "1", 10, 1), paths.a3, 1, 1, 1, false); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("탐색의 미등록 객체 거부", rejected);
        Fixture lateStart = new Fixture(100);
        SegmentedJourneyPlan latePlan = lateStart.planner(Collections.<Building, Floor>emptyMap())
                .createPlans(Arrays.asList(lateStart.student()), "월", 60).get(0);
        check.near("늦은 실행 시작: 첫 계획 출발", 100, latePlan.getPlan().getVisits().get(0).getPlannedDepartureSeconds(), 0);
        check.near("늦은 실행 시작: 후속 계획 출발도 시작 이후", 100, latePlan.getPlan().getVisits().get(1).getPlannedDepartureSeconds(), 0);
        CampusElevatorSimulation lateSim = new CampusElevatorSimulation(lateStart.network, "월", Arrays.asList(latePlan.getPlan()));
        check.near("늦은 시작의 실제 첫 도착", 149, lateSim.getJourneys().get("S").get(0).getArrivalSeconds(), 0);
        check.near("실제 도착으로 후속 출발 지연", 149, lateSim.getJourneys().get("S").get(1).getDepartureSeconds(), 0);
        check.near("후속 실제 도착도 완료", 198, lateSim.getJourneys().get("S").get(1).getArrivalSeconds(), 0);
    }
    private static final class Fixture {
        final Campus campus = new Campus();
        final Building a = new Building("A", "등록관", PlaceKind.LECTURE, 0, 0);
        final Building b = new Building("B", "계단관", PlaceKind.LECTURE, 1, 1);
        final Floor a1 = new Floor("A1", a, "1", 10, 1), a3 = new Floor("A3", a, "3", 10, 1);
        final Floor b1 = new Floor("B1", b, "1", 10, 1), b3 = new Floor("B3", b, "3", 10, 1);
        final Link bStair = new Link(LinkType.STAIR, b1, b3, 40, 1);
        final ElevatorNetwork network;
        final ModeChoicePlanner slow, fast;
        Fixture() {
            this(0);
        }
        Fixture(double start) {
            campus.addBuilding(a); campus.addBuilding(b);
            for (Floor floor : Arrays.asList(a1, a3, b1, b3)) campus.addFloor(floor);
            campus.addLink(new Link(LinkType.STAIR, a1, a3, 40, 1)); campus.addLink(bStair);
            campus.addLink(new Link(LinkType.WALK, a1, b1, 5, 0));
            ElevatorGroup one = group("A-slow", 1, start), two = group("Z-fast", 2, start);
            network = new ElevatorNetwork(campus, Arrays.asList(two, one), "합성 그룹");
            slow = new ModeChoicePlanner(one, new ModeChoiceSettings(1, 1, 0, one.getMembers().get(0), "검사"));
            fast = new ModeChoicePlanner(two, new ModeChoiceSettings(1, 1, 0, two.getMembers().get(0), "검사"));
        }
        ElevatorGroup group(String id, double speed, double start) {
            Elevator elevator = new Elevator(id, Arrays.asList(a1, a3), 1, speed, 4, 30, 8, "합성 사양");
            campus.addElevator(elevator);
            return new ElevatorGroup(campus, id, Arrays.asList(new ElevatorGroup.Member(elevator,
                    new ElevatorRunSettings(a3, start, 0, 0, 0, 0, "0 서비스 검사"))), "합성 그룹");
        }
        CampusJourneyPlanner planner(Map<Building, Floor> entries) {
            return new CampusJourneyPlanner(network, Arrays.asList(fast, slow), entries, "검증용 자동 계획");
        }
        Student student() {
            Student student = new Student("S", "합성 학생", "", 1, a3, 1);
            student.getTimeTable().add(new Schedule("월", 0, 1, b3, "", "첫 수업"));
            student.getTimeTable().add(new Schedule("월", 1, 2, a3, "", "복귀"));
            return student;
        }
    }
}
