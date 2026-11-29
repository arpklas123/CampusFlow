package campusflow.test;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.ElevatorLink;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.simulation.elevator.CampusElevatorSimulation;
import campusflow.simulation.elevator.CampusJourneyPlan;
import campusflow.simulation.elevator.ElevatorCarSnapshot;
import campusflow.simulation.elevator.ElevatorGroup;
import campusflow.simulation.elevator.ElevatorRunSettings;
import campusflow.simulation.elevator.GroupElevatorSimulation;
import campusflow.simulation.elevator.SingleCarSimulation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public final class CampusGroupElevatorTest implements TestSuite {
    public String getName() { return "다호기·학생 공통 사건 큐와 실제 배정 간선"; }
    public void run(Assertions check) throws Exception {
        parallelAndActualLinks(check);
        latenessAndParity(check);
        immediateChain(check);
        replayAndValidation(check);
    }

    private static final class Fixture {
        final Campus campus = new Campus();
        final Building building = new Building("CG", "다호기관", PlaceKind.LECTURE, 0, 0);
        final Floor entrance = new Floor("다호기-입구", building, "B1", 0, 1);
        final Floor one = new Floor("다호기-1F", building, "1", 100, 1);
        final Floor three = new Floor("다호기-3F", building, "3", 100, 1);
        final Floor room = new Floor("다호기-강의실", building, "4", 100, 1);
        final Elevator a, b;
        final Link approach, corridor, aLink;
        Fixture() {
            campus.addBuilding(building);
            campus.addFloor(entrance); campus.addFloor(one); campus.addFloor(three); campus.addFloor(room);
            a = new Elevator("A", Arrays.asList(one, three), 1, 1, 4, 30, 8, "합성 사양");
            b = new Elevator("B", Arrays.asList(three, one), 1, 1, 4, 30, 8, "합성 사양");
            campus.addElevator(a); campus.addElevator(b);
            aLink = campus.findLink(one, three, LinkType.ELEVATOR);
            approach = new Link(LinkType.WALK, entrance, one, 2, 0);
            corridor = new Link(LinkType.WALK, three, room, 3, 0);
            campus.addLink(approach); campus.addLink(corridor);
        }
        ElevatorRunSettings settings(double seconds) {
            return new ElevatorRunSettings(one, 0, seconds, seconds, seconds, seconds, "합성 서비스 시간");
        }
        ElevatorGroup group(double seconds, boolean reverse) {
            ElevatorGroup.Member first = new ElevatorGroup.Member(a, settings(seconds));
            ElevatorGroup.Member second = new ElevatorGroup.Member(b, settings(seconds));
            return new ElevatorGroup(campus, "명시적그룹", reverse ? Arrays.asList(second, first) : Arrays.asList(first, second),
                    "합성 검사에서 공동 승강장 가정");
        }
        CampusJourneyPlan plan(String id, double firstDeparture) {
            Student student = new Student(id, "학생", "", 1, entrance, 1);
            Schedule first = new Schedule("월", 0, 1, room, "", "첫 수업");
            Schedule second = new Schedule("월", 1, 2, entrance, "", "다음 수업");
            student.getTimeTable().add(first); student.getTimeTable().add(second);
            return new CampusJourneyPlan(student, "월", Arrays.asList(
                    new CampusJourneyPlan.Visit(first, firstDeparture, Arrays.asList(approach, aLink, corridor)),
                    new CampusJourneyPlan.Visit(second, 60, Arrays.asList(corridor, aLink, approach))));
        }
    }

    private void parallelAndActualLinks(Assertions check) {
        Fixture f = new Fixture();
        CampusElevatorSimulation sim = new CampusElevatorSimulation(f.group(1, false), "월",
                Arrays.asList(f.plan("A", 0), f.plan("B", 0), f.plan("C", 0)));
        CampusElevatorSimulation.Journey firstA = sim.getJourneys().get("A").get(0);
        CampusElevatorSimulation.Journey firstB = sim.getJourneys().get("B").get(0);
        CampusElevatorSimulation.Journey firstC = sim.getJourneys().get("C").get(0);
        check.near("A 첫 도착 수계산", 18, firstA.getArrivalSeconds(), 0);
        check.near("B 병렬 도착 수계산", 18, firstB.getArrivalSeconds(), 0);
        check.near("정원 초과 C 실제 도착", 40, firstC.getArrivalSeconds(), 0);
        check.near("A 복귀 수계산", 78, sim.getJourneys().get("A").get(1).getArrivalSeconds(), 0);
        check.near("C 잔류 대기 후 복귀", 100, sim.getJourneys().get("C").get(1).getArrivalSeconds(), 0);
        CampusElevatorSimulation.Step step = firstB.getSteps().get(1);
        check.truth("계획 간선은 A", step.getPlannedLink() == f.aLink);
        check.truth("실제 배정 간선은 B", ((ElevatorLink) step.getLink()).getElevator() == f.b);
        check.truth("실제 간선도 등록 객체", f.campus.getLinks().contains(step.getLink()));
        check.truth("조회도 실제 B 간선 사용", sim.snapshotAtSeconds(5).get(1).getLink() == step.getLink());
        for (List<CampusElevatorSimulation.Journey> list : sim.getJourneys().values()) {
            for (CampusElevatorSimulation.Journey journey : list) {
                for (CampusElevatorSimulation.Step current : journey.getSteps()) {
                    if (current.getRide() == null) continue;
                    GroupElevatorSimulation.Assignment assignment = sim.getGroupSimulation().getAssignment(current.getRide().getRequest().getId());
                    check.truth("학생 간선과 배차 결과의 호기 일치", ((ElevatorLink) current.getLink()).getElevator() == assignment.getElevator());
                    check.near("보행 뒤 실제 요청 시각", current.getRequestedSeconds(), assignment.getCall().getRequestedSeconds(), 0);
                }
            }
        }
    }

    private void latenessAndParity(Assertions check) {
        Fixture f = new Fixture();
        List<CampusJourneyPlan> plans = Arrays.asList(f.plan("A", 0), f.plan("B", 0), f.plan("C", 0));
        CampusElevatorSimulation sim = new CampusElevatorSimulation(f.group(11, false), "월", plans);
        CampusElevatorSimulation.Journey first = sim.getJourneys().get("A").get(0);
        CampusElevatorSimulation.Journey next = sim.getJourneys().get("A").get(1);
        check.near("실제 첫 하차와 복도 이동으로 도착", 68, first.getArrivalSeconds(), 0);
        check.near("끝난 수업은 도착 후 다음 이동", 68, next.getDepartureSeconds(), 0);
        check.near("후속 복도 뒤에만 호출", 71, next.getSteps().get(1).getRequestedSeconds(), 0);
        check.truth("현재 남은 작업량으로 다음 호기 재선택", ((ElevatorLink) next.getSteps().get(1).getLink()).getElevator() == f.b);
        for (List<CampusElevatorSimulation.Journey> list : sim.getJourneys().values()) {
            check.near("각 학생 지각의 후속 전파", Math.max(60, list.get(0).getArrivalSeconds()),
                    list.get(1).getDepartureSeconds(), 0);
        }
        for (double service : new double[] { 0, 1, 11 }) {
            ElevatorGroup solo = new ElevatorGroup(f.campus, "한대", List.<ElevatorGroup.Member>of(
                    new ElevatorGroup.Member(f.a, f.settings(service))), "한 대와 기존 API 비교");
            CampusElevatorSimulation group = new CampusElevatorSimulation(solo, "월", plans);
            CampusElevatorSimulation old = new CampusElevatorSimulation(f.campus, f.a, f.settings(service), "월", plans);
            for (String id : old.getJourneys().keySet()) {
                List<CampusElevatorSimulation.Journey> expected = old.getJourneys().get(id), actual = group.getJourneys().get(id);
                for (int i = 0; i < expected.size(); i++) {
                    check.near("한 대 그룹 실제 출발 일치", expected.get(i).getDepartureSeconds(), actual.get(i).getDepartureSeconds(), 0);
                    check.near("한 대 그룹 실제 도착 일치", expected.get(i).getArrivalSeconds(), actual.get(i).getArrivalSeconds(), 0);
                    for (int j = 0; j < expected.get(i).getSteps().size(); j++) {
                        check.near("한 대 그룹 간선 진입 일치", expected.get(i).getSteps().get(j).getEnteredSeconds(),
                                actual.get(i).getSteps().get(j).getEnteredSeconds(), 0);
                    }
                }
            }
        }
    }

    private void replayAndValidation(Assertions check) throws Exception {
        final Fixture f = new Fixture();
        List<CampusJourneyPlan> plans = new ArrayList<CampusJourneyPlan>();
        for (int i = 0; i < 8; i++) plans.add(f.plan("학생" + i, (i / 2) * 2));
        final CampusElevatorSimulation sim = new CampusElevatorSimulation(f.group(1, false), "월", plans);
        Collections.reverse(plans);
        CampusElevatorSimulation reverse = new CampusElevatorSimulation(f.group(1, true), "월", plans);
        plans.add(f.plan("미래", 1000));
        CampusElevatorSimulation future = new CampusElevatorSimulation(f.group(1, false), "월", plans);
        for (String id : sim.getJourneys().keySet()) {
            for (int i = 0; i < 2; i++) {
                double arrival = sim.getJourneys().get(id).get(i).getArrivalSeconds();
                check.near("학생/호기 순서 독립", arrival, reverse.getJourneys().get(id).get(i).getArrivalSeconds(), 0);
                check.near("미래 학생이 과거 도착 변경 안 함", arrival, future.getJourneys().get(id).get(i).getArrivalSeconds(), 0);
            }
        }
        for (double time = 0; time <= 400; time += .5) {
            for (SingleCarSimulation car : sim.getGroupSimulation().getCars().values()) {
                int queue = 0, onboard = 0;
                for (CampusElevatorSimulation.TravelerSnapshot snapshot : sim.snapshotAtSeconds(time)) {
                    if (!(snapshot.getLink() instanceof ElevatorLink)
                            || ((ElevatorLink) snapshot.getLink()).getElevator() != car.getElevator()) continue;
                    if (snapshot.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_QUEUE) queue++;
                    if (snapshot.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_RIDING) onboard++;
                }
                ElevatorCarSnapshot snapshot = car.snapshotAtSeconds(time);
                check.same("차량별 학생 승강장 집계 일치", queue, snapshot.getQueuedCount());
                check.same("차량별 학생 객실 집계 일치", onboard, snapshot.getOnboardCount());
                check.truth("차량별 정원", onboard <= car.getElevator().getCapacity());
            }
            check.same("학생 상태 보존", 8, sim.snapshotAtSeconds(time).size());
        }
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();
        final double arrival = sim.getJourneys().get("학생0").get(0).getArrivalSeconds();
        for (int i = 0; i < 4; i++) {
            Thread thread = new Thread(new Runnable() { public void run() {
                try {
                    for (int j = 0; j < 100; j++) {
                        sim.snapshotAtSeconds(400); sim.snapshotAtSeconds(2);
                        if (sim.getJourneys().get("학생0").get(0).getArrivalSeconds() != arrival)
                            throw new IllegalStateException("동시 조회가 결과 변경");
                    }
                } catch (Throwable error) { failure.compareAndSet(null, error); }
            } });
            threads.add(thread); thread.start();
        }
        for (Thread thread : threads) thread.join();
        check.truth("동시 조회와 되감기", failure.get() == null);
        boolean rejected = false;
        try { sim.getCarSimulation(); } catch (IllegalStateException expected) { rejected = true; }
        check.truth("그룹 결과를 단일 호기로 오인하지 않음", rejected);
        final Elevator outsider = new Elevator("외부호기", Arrays.asList(f.one, f.three), 1, 1, 4, 30, 8, "검사");
        f.campus.addElevator(outsider);
        final ElevatorGroup other = new ElevatorGroup(f.campus, "다른그룹", List.<ElevatorGroup.Member>of(
                new ElevatorGroup.Member(outsider, f.settings(1))), "검사");
        rejected = false;
        try { new CampusElevatorSimulation(other, "월", List.<CampusJourneyPlan>of(f.plan("밖", 0))); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("그룹 밖 계획 간선 거부", rejected);
        check.same("빈 학생 목록도 완료", 0, new CampusElevatorSimulation(f.group(1, false), "월",
                Collections.<CampusJourneyPlan>emptyList()).getGroupSimulation().getAssignments().size());
    }

    private void immediateChain(Assertions check) {
        Fixture f = new Fixture();
        List<CampusJourneyPlan> plans = new ArrayList<CampusJourneyPlan>();
        for (String id : new String[] { "A", "B" }) {
            Student student = new Student(id, "학생", "", 1, f.one, 1);
            Schedule first = new Schedule("월", 0, 1, f.three, "", "이미 끝난 수업");
            Schedule second = new Schedule("월", 1, 2, f.one, "", "다음 수업");
            student.getTimeTable().add(first); student.getTimeTable().add(second);
            plans.add(new CampusJourneyPlan(student, "월", Arrays.asList(
                    new CampusJourneyPlan.Visit(first, 0, Arrays.asList(f.aLink)),
                    new CampusJourneyPlan.Visit(second, 60, Arrays.asList(f.aLink)))));
        }
        CampusElevatorSimulation sim = new CampusElevatorSimulation(f.group(11, false), "월", plans);
        for (String id : new String[] { "A", "B" }) {
            List<CampusElevatorSimulation.Journey> list = sim.getJourneys().get(id);
            check.near("두 차량 첫 하차 정각", 63, list.get(0).getArrivalSeconds(), 0);
            check.near("하차에서 생성한 후속 호출 정각 재승차", 63, list.get(1).getSteps().get(0).getEnteredSeconds(), 0);
            check.near("두 차량 연쇄 복귀 수계산", 115, list.get(1).getArrivalSeconds(), 0);
        }
        CampusElevatorSimulation.Step returnA = sim.getJourneys().get("A").get(1).getSteps().get(0);
        GroupElevatorSimulation.Assignment decision = sim.getGroupSimulation().getAssignment(returnA.getRide().getRequest().getId());
        check.same("후속 호출은 원인 차량의 하차 뒤 상태 사용", 0, decision.getCandidates().get(0).getOutstandingCount());
        check.same("같은 시각 미처리 다른 차량의 미래 하차 미리 읽지 않음", 1,
                decision.getCandidates().get(1).getOutstandingCount());
        check.truth("남은 작업량에 따라 원인 차량 재배정", decision.getElevator() == f.a);
        check.same("동시 하차/재승차 객실 인원", 1, sim.getGroupSimulation().getCars().get("B").snapshotAtSeconds(63).getOnboardCount());
    }
}
