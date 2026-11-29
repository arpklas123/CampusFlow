package campusflow.test;

import campusflow.model.*;
import campusflow.simulation.elevator.*;
import java.util.*;

public final class ElevatorAreaLimitTest implements TestSuite {
    public String getName() { return "객실 면적·등록 정원 제한과 배차 일관성"; }
    public void run(Assertions check) {
        ElevatorAreaLimit decimal = new ElevatorAreaLimit(.6, .2, 1, "10진수 경계 검사");
        check.same("0.6/0.2는 세 명", 3, decimal.capacityFor(10));
        check.same("면적이 충분해도 등록 정원 유지", 2, decimal.capacityFor(2));
        check.same("면적 허용 비율 적용", 3, new ElevatorAreaLimit(2, .4, .6, "합성 선호 상한").capacityFor(5));
        check.same("거대한 면적 비율도 정원에서 제한", Integer.MAX_VALUE,
                new ElevatorAreaLimit(Double.MAX_VALUE, Double.MIN_VALUE, 1, "수치 경계").capacityFor(Integer.MAX_VALUE));
        for (double invalid : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            boolean rejected = false;
            try { new ElevatorAreaLimit(invalid, .4, 1, "검사"); } catch (IllegalArgumentException expected) { rejected = true; }
            check.truth("잘못된 객실 면적 거부", rejected); rejected = false;
            try { new ElevatorAreaLimit(1, invalid, 1, "검사"); } catch (IllegalArgumentException expected) { rejected = true; }
            check.truth("잘못된 1인 면적 거부", rejected); rejected = false;
            try { new ElevatorAreaLimit(1, .4, invalid, "검사"); } catch (IllegalArgumentException expected) { rejected = true; }
            check.truth("잘못된 점유율 거부", rejected);
        }
        boolean rejected = false;
        try { new ElevatorAreaLimit(1, .4, 1.01, "검사"); } catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("100% 초과 허용 비율 거부", rejected); rejected = false;
        try { new ElevatorAreaLimit(1, .4, 1, " "); } catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("근거 누락 거부", rejected); rejected = false;
        try { new ElevatorAreaLimit(.1, .4, 1, "아무도 못 탐").capacityFor(5); } catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("한 명도 못 타는 한도 거부", rejected);
        Fixture f = new Fixture();
        double exactRatio = .12345678901234567;
        SingleCarSimulation precise = new SingleCarSimulation(f.campus, f.a,
                f.settings(new ElevatorAreaLimit(1, exactRatio, exactRatio, "표시 정밀도 경계")), f.demand());
        check.near("점유율 표시가 허용 비율을 반올림으로 넘지 않음", exactRatio, precise.snapshotAtSeconds(1).getAreaOccupancyRatio(), 0);
        ElevatorAreaLimit area = new ElevatorAreaLimit(1, .4, .8, "합성 면적 1㎡/1인0.4㎡/허용80%");
        ElevatorRunSettings limited = f.settings(area);
        SingleCarSimulation sim = new SingleCarSimulation(f.campus, f.a, limited, f.demand());
        SingleCarSimulation legacy = new SingleCarSimulation(f.campus, f.a, f.settings(null), f.demand());
        check.same("유효 한도2", 2, sim.getBoardingCapacity());
        check.same("등록 정원은 그대로5", 5, f.a.getCapacity());
        check.near("두 명 탑승 첫 하차", 14, sim.getRide("P").getArrivedSeconds(), 0);
        check.near("두 번째 하차", 15, sim.getRide("Q").getArrivedSeconds(), 0);
        check.near("면적 때문에 다음 운행까지 대기", 37, sim.getRide("R").getArrivedSeconds(), 0);
        check.same("면적 한도 미탑승 집계", 1, sim.getRide("R").getDeniedBoardings());
        check.near("미적용이면 셋 다 첫 운행", 17, legacy.getRide("R").getArrivedSeconds(), 0);
        check.truth("미적용 면적은 미확인 NaN", Double.isNaN(legacy.snapshotAtSeconds(2).getAreaOccupancyRatio()));
        for (double time = 0; time <= 80; time += .5) {
            ElevatorCarSnapshot snap = sim.snapshotAtSeconds(time);
            check.same("스냅샷 등록 정원", 5, snap.getRatedCapacity());
            check.same("스냅샷 유효 한도", 2, snap.getBoardingCapacity());
            check.truth("유효 한도 유지", snap.getOnboardCount() <= 2);
            check.near("객실 인원과 면적 점유율 일치", snap.getOnboardCount() * .4, snap.getAreaOccupancyRatio(), 1e-12);
            check.truth("허용 면적 점유율 유지", snap.getAreaOccupancyRatio() <= .8);
        }
        check.near("실제 면적 80% 시점", .8, sim.snapshotAtSeconds(2).getAreaOccupancyRatio(), 0);
        check.truth("설정/스냅샷에 근거 프로필 보존", sim.snapshotAtSeconds(2).getAreaLimit() == area);
        ElevatorRunSettings delayed = new ElevatorRunSettings(f.one, 10, 1, 1, 1, 1, "검사", area);
        SingleCarSimulation idle = new SingleCarSimulation(f.campus, f.a, delayed,
                new ElevatorDemand(f.campus, Collections.<ElevatorRequest>emptyList()));
        check.same("실행 시작 전에도 유효 정원 표시", 2, idle.snapshotAtSeconds(0).getBoardingCapacity());
        check.near("실행 시작 전 면적 점유율", 0, idle.snapshotAtSeconds(0).getAreaOccupancyRatio(), 0);
        rejected = false;
        try { new ElevatorGroup.Member(f.a, f.settings(new ElevatorAreaLimit(.1, .4, 1, "이용 불가"))); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("0 유효 한도는 그룹 생성 때 거부", rejected);
        groupsAndCampus(check, f, area);
    }
    private void groupsAndCampus(Assertions check, Fixture f, ElevatorAreaLimit area) {
        ElevatorGroup single = new ElevatorGroup(f.campus, "한대", Arrays.asList(new ElevatorGroup.Member(f.a, f.settings(area))), "합성 그룹");
        GroupElevatorSimulation one = new GroupElevatorSimulation(single, f.demand());
        SingleCarSimulation solo = new SingleCarSimulation(f.campus, f.a, f.settings(area), f.demand());
        check.near("한대 그룹과 단일 코어 일치", solo.getRide("R").getArrivedSeconds(), one.getAssignment("R").getRide().getArrivedSeconds(), 0);
        ElevatorGroup group = new ElevatorGroup(f.campus, "두대", Arrays.asList(
                new ElevatorGroup.Member(f.a, f.settings(new ElevatorAreaLimit(.4, .4, 1, "A는 한 명"))),
                new ElevatorGroup.Member(f.b, f.settings(null))), "유효 한도 비교");
        GroupElevatorSimulation two = new GroupElevatorSimulation(group, f.demand());
        check.same("첫 호출은 ID", "A", two.getAssignment("P").getElevator().getId());
        check.same("둘째 호출은 빈 차", "B", two.getAssignment("Q").getElevator().getId());
        check.same("셋째는 유효 한도로 부하 비교", "B", two.getAssignment("R").getElevator().getId());
        check.same("배차 근거에 유효 한도 A", 1, two.getAssignment("R").getCandidates().get(0).getBoardingCapacity());
        check.same("배차 근거에 등록 한도 유지 B", 5, two.getAssignment("R").getCandidates().get(1).getBoardingCapacity());
        List<CampusJourneyPlan> plans = new ArrayList<CampusJourneyPlan>();
        for (String id : Arrays.asList("P", "Q", "R")) {
            Student student = new Student(id, "학생", "", 1, f.entry, 1);
            Schedule schedule = new Schedule("월", 0, 1, f.three, "", "수업"); student.getTimeTable().add(schedule);
            plans.add(new CampusJourneyPlan(student, "월", Arrays.asList(new CampusJourneyPlan.Visit(schedule, 0, Arrays.asList(f.walk, f.lift)))));
        }
        CampusElevatorSimulation campus = new CampusElevatorSimulation(new ElevatorNetwork(f.campus, Arrays.asList(single), "검사"),
                new WalkScenario("미지정 보행", 1, Collections.<Link, WalkScenario.Profile>emptyMap()), "월", plans);
        check.near("공통 큐에서도 면적 미탑승 대기", 39, campus.getJourneys().get("R").get(0).getArrivalSeconds(), 0);
        for (double time = 0; time <= 80; time += .5) {
            int onboard = 0;
            for (CampusElevatorSimulation.TravelerSnapshot snap : campus.snapshotAtSeconds(time)) {
                if (snap.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_RIDING) onboard++;
            }
            ElevatorCarSnapshot car = campus.getGroupSimulation().getCars().get("A").snapshotAtSeconds(time);
            check.same("학생/차량 객실 인원 보존", onboard, car.getOnboardCount());
            check.truth("공통 큐 유효 정원", onboard <= car.getBoardingCapacity());
        }
    }
    private static final class Fixture {
        final Campus campus = new Campus();
        final Building building = new Building("A", "면적관", PlaceKind.LECTURE, 0, 0);
        final Floor entry = new Floor("E", building, "B1", 0, 1), one = new Floor("1", building, "1", 10, 1);
        final Floor three = new Floor("3", building, "3", 10, 1);
        final Elevator a, b;
        final Link walk = new Link(LinkType.WALK, entry, one, 2, 0), lift;
        Fixture() {
            campus.addBuilding(building); campus.addFloor(entry); campus.addFloor(one); campus.addFloor(three); campus.addLink(walk);
            a = new Elevator("A", Arrays.asList(one, three), 5, 1, 4, 30, 8, "합성 사양");
            b = new Elevator("B", Arrays.asList(one, three), 5, 1, 4, 30, 8, "합성 사양");
            campus.addElevator(a); campus.addElevator(b); lift = campus.findLink(one, three, LinkType.ELEVATOR);
        }
        ElevatorRunSettings settings(ElevatorAreaLimit area) { return new ElevatorRunSettings(one, 0, 1, 1, 1, 1, "합성 서비스", area); }
        ElevatorDemand demand() {
            List<ElevatorRequest> requests = new ArrayList<ElevatorRequest>();
            for (String id : Arrays.asList("P", "Q", "R")) requests.add(new ElevatorRequest(id, 0, one, three));
            return new ElevatorDemand(campus, requests);
        }
    }
}
