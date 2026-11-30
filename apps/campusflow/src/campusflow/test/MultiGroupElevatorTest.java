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
import campusflow.simulation.elevator.ElevatorNetwork;
import campusflow.simulation.elevator.ElevatorRunSettings;
import campusflow.simulation.elevator.GroupElevatorSimulation;
import campusflow.simulation.elevator.ModeChoicePlanner;
import campusflow.simulation.elevator.ModeChoiceSettings;
import campusflow.simulation.elevator.SegmentedJourneyPlan;
import campusflow.simulation.elevator.SingleCarSimulation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public final class MultiGroupElevatorTest implements TestSuite {
    public String getName() { return "복수 그룹·건물 구간 선택·공통 사건 시간축"; }
    public void run(Assertions check) throws Exception {
        choicesAndHandoffs(check);
        causalityAndLateness(check);
        parityReplayAndConservation(check);
        validation(check);
    }
    private static final class Fixture {
        final Campus campus = new Campus();
        final Floor a1, a3, b1, b3;
        final ElevatorGroup a, b;
        final ElevatorNetwork network;
        final Link walk;
        Fixture(int count, double service, double walking) {
            Building first = new Building("A", "출발관", PlaceKind.LECTURE, 0, 0);
            Building second = new Building("B", "도착관", PlaceKind.LECTURE, 1, 1);
            campus.addBuilding(first); campus.addBuilding(second);
            a1 = new Floor("A1", first, "1", 10, 1); a3 = new Floor("A3", first, "3", 10, 1);
            b1 = new Floor("B1", second, "1", 10, 1); b3 = new Floor("B3", second, "3", 10, 1);
            for (Floor floor : Arrays.asList(a1, a3, b1, b3)) campus.addFloor(floor);
            campus.addLink(new Link(LinkType.STAIR, a1, a3, 40, 1));
            campus.addLink(new Link(LinkType.STAIR, b1, b3, 40, 1));
            walk = new Link(LinkType.WALK, a1, b1, walking, 0); campus.addLink(walk);
            a = group("A", a3, Arrays.asList(a1, a3), count, service, 0);
            b = group("B", b1, Arrays.asList(b1, b3), count, service, 0);
            network = new ElevatorNetwork(campus, Arrays.asList(b, a), "합성 두 건물과 명시적 그룹");
        }
        ElevatorGroup group(String id, Floor initial, List<Floor> stops, int count, double service, double start) {
            List<ElevatorGroup.Member> members = new ArrayList<ElevatorGroup.Member>();
            for (int i = 0; i < count; i++) {
                Elevator car = new Elevator(id + i, stops, 1, 1, 4, 30, 8, "합성 사양");
                campus.addElevator(car);
                members.add(new ElevatorGroup.Member(car, new ElevatorRunSettings(initial, start,
                        service, service, service, service, "합성 서비스")));
            }
            return new ElevatorGroup(campus, id, members, "검사용 명시적 공동 승강장");
        }
        ModeChoicePlanner planner(ElevatorGroup group, double up, double down) {
            return new ModeChoicePlanner(group, new ModeChoiceSettings(up, down, 0,
                    group.getMembers().get(0), "합성 선택 가중치"));
        }
        Student student(String id, Floor from, Floor to, boolean back) {
            Student student = new Student(id, "학생", "", 1, from, 1);
            student.getTimeTable().add(new Schedule("월", 0, 1, to, "", "첫 수업"));
            if (back) student.getTimeTable().add(new Schedule("월", 1, 2, from, "", "복귀 수업"));
            return student;
        }
        SegmentedJourneyPlan plan(String id, double departure, double up, double down, boolean back) {
            List<SegmentedJourneyPlan.Visit> visits = new ArrayList<SegmentedJourneyPlan.Visit>();
            visits.add(new SegmentedJourneyPlan.Visit(departure, Arrays.asList(
                    SegmentedJourneyPlan.Leg.choice(a1, planner(a, up, down)),
                    SegmentedJourneyPlan.Leg.walk(b1, Arrays.asList(walk)),
                    SegmentedJourneyPlan.Leg.choice(b3, planner(b, up, down)))));
            if (back) visits.add(new SegmentedJourneyPlan.Visit(60, Arrays.asList(
                    SegmentedJourneyPlan.Leg.choice(b1, planner(b, up, down)),
                    SegmentedJourneyPlan.Leg.walk(a1, Arrays.asList(walk)),
                    SegmentedJourneyPlan.Leg.choice(a3, planner(a, up, down)))));
            return new SegmentedJourneyPlan(network, student(id, a3, b3, back), "월", visits);
        }
    }
    private void choicesAndHandoffs(Assertions check) {
        Fixture f = new Fixture(2, 1, 5);
        SegmentedJourneyPlan chosen = f.plan("P", 0, 1, 1, false);
        check.same("수업별 세 구간", 3, chosen.getResults().get(0).size());
        check.same("하행 비교 그룹", "A", chosen.getResults().get(0).get(0).getGroupId());
        check.same("실외 보행은 선택 기록 없음", null, chosen.getResults().get(0).get(1).getGroupId());
        check.same("상행 비교 그룹", "B", chosen.getResults().get(0).get(2).getGroupId());
        CampusElevatorSimulation sim = new CampusElevatorSimulation(f.network, "월", Arrays.asList(
                f.plan("R", 0, 1, 1, false).getPlan(), chosen.getPlan(), f.plan("Q", 0, 1, 1, false).getPlan()));
        check.near("첫 학생: 하행13+보행5+상행13", 31, sim.getJourneys().get("P").get(0).getArrivalSeconds(), 0);
        check.near("병렬 두 번째", 31, sim.getJourneys().get("Q").get(0).getArrivalSeconds(), 0);
        check.near("정원 대기와 다른 건물 재픽업", 61, sim.getJourneys().get("R").get(0).getArrivalSeconds(), 0);
        for (String id : sim.getJourneys().keySet()) {
            List<CampusElevatorSimulation.Step> steps = sim.getJourneys().get(id).get(0).getSteps();
            check.near("하행 실제 하차 뒤 보행", steps.get(0).getExitedSeconds(), steps.get(1).getEnteredSeconds(), 0);
            check.near("보행 완료 뒤 다음 그룹 요청", steps.get(1).getExitedSeconds(), steps.get(2).getRequestedSeconds(), 0);
            check.truth("그룹별 실제 간선", f.network.getGroupFor(((ElevatorLink) steps.get(0).getLink()).getElevator()) == f.a
                    && f.network.getGroupFor(((ElevatorLink) steps.get(2).getLink()).getElevator()) == f.b);
        }
        check.truth("입력 그룹 순서와 무관하게 ID 정렬", sim.getGroupSimulations().keySet().iterator().next().equals("A"));
        SegmentedJourneyPlan mixed = f.plan("S", 0, 1, 0.1, false);
        check.same("출발 하행 계단 선택", "WALK_STAIRS", mixed.getResults().get(0).get(0).getDecision().getSelected().getMode().name());
        check.same("도착 상행 엘베 선택", "ELEVATOR", mixed.getResults().get(0).get(2).getDecision().getSelected().getMode().name());
        CampusElevatorSimulation mixedSim = new CampusElevatorSimulation(f.network, "월", Arrays.asList(mixed.getPlan()));
        check.near("가중 비용4와 물리 계단40 분리", 58, mixedSim.getJourneys().get("S").get(0).getArrivalSeconds(), 0);
        check.same("출발 그룹 무수요", 0, mixedSim.getGroupSimulations().get("A").getAssignments().size());
        check.near("무수요 차량 종료를 다른 그룹 종료로 늘리지 않음", 0,
                mixedSim.getGroupSimulations().get("A").getCars().get("A0").getEndSeconds(), 0);
        check.same("도착 그룹 한 요청", 1, mixedSim.getGroupSimulations().get("B").getAssignments().size());
    }
    private void causalityAndLateness(Assertions check) {
        Fixture f = new Fixture(1, 1, 0);
        SegmentedJourneyPlan traveler = f.plan("P", 0, 1, 1, false);
        Student local = f.student("X", f.b1, f.b3, false);
        CampusJourneyPlan localPlan = new CampusJourneyPlan(local, "월", Arrays.asList(new CampusJourneyPlan.Visit(
                local.getTimeTable().getSchedules().get(0), 0, f.planner(f.b, 1, 1).choose(f.b1, f.b3, 1).getSelected().getRoute())));
        CampusElevatorSimulation sim = new CampusElevatorSimulation(f.network, "월", Arrays.asList(localPlan, traveler.getPlan()));
        CampusElevatorSimulation.Step transfer = sim.getJourneys().get("P").get(0).getSteps().get(2);
        check.near("0초 보행으로 같은 시각 그룹 전환", 13, transfer.getRequestedSeconds(), 0);
        GroupElevatorSimulation.Assignment assignment = sim.getGroupSimulations().get("B").getAssignment(transfer.getRide().getRequest().getId());
        check.same("다른 그룹의 같은 시각 미래 완료를 미리 읽지 않음", 1, assignment.getCandidates().get(0).getOutstandingCount());
        check.near("다른 그룹 완료와 역방향 픽업", 35, transfer.getExitedSeconds(), 0);
        Fixture slow = new Fixture(1, 11, 5);
        CampusElevatorSimulation late = new CampusElevatorSimulation(slow.network, "월", Arrays.asList(slow.plan("L", 0, 10, 10, true).getPlan()));
        List<CampusElevatorSimulation.Journey> journeys = late.getJourneys().get("L");
        check.near("두 그룹 지연 합산:63+5+63", 131, journeys.get(0).getArrivalSeconds(), 0);
        check.near("늦은 도착이 다음 수업 출발에 반영", 131, journeys.get(1).getDepartureSeconds(), 0);
        check.near("후속 건물 요청도 실제 출발 사용", 131, journeys.get(1).getSteps().get(0).getRequestedSeconds(), 0);
        check.near("복귀 상행 요청도 실제 하차+보행", journeys.get(1).getSteps().get(0).getExitedSeconds() + 5,
                journeys.get(1).getSteps().get(2).getRequestedSeconds(), 0);
        Fixture zero = new Fixture(1, 0, 0);
        CampusElevatorSimulation instantaneous = new CampusElevatorSimulation(zero.network, "월",
                Arrays.asList(zero.plan("Z", 0, 1, 1, false).getPlan()));
        check.near("0 서비스·0 보행도 유한한 두 번 주행", 16, instantaneous.getJourneys().get("Z").get(0).getArrivalSeconds(), 0);
    }
    private void parityReplayAndConservation(Assertions check) throws Exception {
        final Fixture f = new Fixture(2, 1, 5);
        List<CampusJourneyPlan> plans = new ArrayList<CampusJourneyPlan>();
        for (int i = 0; i < 6; i++) plans.add(f.plan("학생" + i, i, 1, 1, true).getPlan());
        final CampusElevatorSimulation sim = new CampusElevatorSimulation(f.network, "월", plans);
        Collections.reverse(plans);
        CampusElevatorSimulation reversed = new CampusElevatorSimulation(new ElevatorNetwork(f.campus,
                Arrays.asList(f.a, f.b), "반대 입력 순서"), "월", plans);
        plans.add(f.plan("미래", 1000, 1, 1, false).getPlan());
        CampusElevatorSimulation future = new CampusElevatorSimulation(f.network, "월", plans);
        for (String id : sim.getJourneys().keySet()) {
            for (int i = 0; i < 2; i++) {
                check.near("그룹·학생 순서 독립", sim.getJourneys().get(id).get(i).getArrivalSeconds(), reversed.getJourneys().get(id).get(i).getArrivalSeconds(), 0);
                check.near("미래 학생이 과거에 영향 없음", sim.getJourneys().get(id).get(i).getArrivalSeconds(), future.getJourneys().get(id).get(i).getArrivalSeconds(), 0);
            }
        }
        for (double time = 0; time <= 250; time += 0.5) {
            for (GroupElevatorSimulation group : sim.getGroupSimulations().values()) {
                for (SingleCarSimulation car : group.getCars().values()) {
                    int queued = 0, onboard = 0;
                    for (CampusElevatorSimulation.TravelerSnapshot student : sim.snapshotAtSeconds(time)) {
                        if (!(student.getLink() instanceof ElevatorLink)
                                || ((ElevatorLink) student.getLink()).getElevator() != car.getElevator()) continue;
                        if (student.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_QUEUE) queued++;
                        if (student.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_RIDING) onboard++;
                    }
                    ElevatorCarSnapshot snapshot = car.snapshotAtSeconds(time);
                    check.same("그룹별 실제 호기 큐 보존", queued, snapshot.getQueuedCount());
                    check.same("그룹별 실제 호기 객실 보존", onboard, snapshot.getOnboardCount());
                    check.truth("호기 정원", onboard <= car.getElevator().getCapacity());
                }
            }
            check.same("학생 상태 수 보존", 6, sim.snapshotAtSeconds(time).size());
        }
        Student local = f.student("단일", f.a3, f.a1, false);
        CampusJourneyPlan one = new CampusJourneyPlan(local, "월", Arrays.asList(new CampusJourneyPlan.Visit(
                local.getTimeTable().getSchedules().get(0), 0, f.planner(f.a, 1, 1).choose(f.a3, f.a1, 1).getSelected().getRoute())));
        CampusElevatorSimulation legacy = new CampusElevatorSimulation(f.a, "월", Arrays.asList(one));
        CampusElevatorSimulation network = new CampusElevatorSimulation(new ElevatorNetwork(f.campus, Arrays.asList(f.a), "한 그룹"), "월", Arrays.asList(one));
        check.near("한 그룹 기존 생성자와 결과 일치", legacy.getJourneys().get("단일").get(0).getArrivalSeconds(), network.getJourneys().get("단일").get(0).getArrivalSeconds(), 0);
        check.near("단일 그룹 getter 보존", legacy.getGroupSimulation().getAssignments().get(0).getRide().getArrivedSeconds(), network.getGroupSimulation().getAssignments().get(0).getRide().getArrivedSeconds(), 0);
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();
        for (int i = 0; i < 4; i++) {
            Thread thread = new Thread(new Runnable() { public void run() {
                try {
                    for (int n = 0; n < 50; n++) {
                        sim.snapshotAtSeconds(250); sim.snapshotAtSeconds(13);
                        if (sim.getGroupSimulations().get("A").getCars().get("A0").snapshotAtSeconds(0).getArrivedCount() != 0) {
                            throw new AssertionError("되감기 불일치");
                        }
                    }
                } catch (Throwable error) { failure.compareAndSet(null, error); }
            } });
            threads.add(thread); thread.start();
        }
        for (Thread thread : threads) thread.join();
        check.truth("4스레드·역순 시간 조회", failure.get() == null);
    }
    private void validation(Assertions check) {
        Fixture f = new Fixture(1, 1, 5);
        boolean rejected = false;
        try { new ElevatorNetwork(f.campus, Arrays.asList(f.a, f.a), "중복"); } catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("중복 그룹 ID 거부", rejected); rejected = false;
        ElevatorGroup overlap = new ElevatorGroup(f.campus, "다른ID", f.a.getMembers(), "같은 호기");
        try { new ElevatorNetwork(f.campus, Arrays.asList(f.a, overlap), "중복"); } catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("호기 이중 소유 거부", rejected); rejected = false;
        try { new ElevatorNetwork(f.campus, Arrays.asList(new Fixture(1, 1, 5).a), "다른 캠퍼스"); } catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("다른 캠퍼스 객체 거부", rejected); rejected = false;
        ElevatorGroup delayed = f.group("나중시작", f.a1, Arrays.asList(f.a1, f.a3), 1, 1, 10);
        try { new ElevatorNetwork(f.campus, Arrays.asList(f.a, delayed), "시각 불일치"); } catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("다른 시작 시각 거부", rejected); rejected = false;
        try { new ElevatorNetwork(f.campus, Collections.<ElevatorGroup>emptyList(), "빈 등록"); } catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("빈 네트워크 거부", rejected); rejected = false;
        CampusJourneyPlan plan = f.plan("P", 0, 1, 1, false).getPlan();
        try { new CampusElevatorSimulation(new ElevatorNetwork(f.campus, Arrays.asList(f.a), "A만"), "월", Arrays.asList(plan)); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("계획의 미등록 그룹 간선 거부", rejected); rejected = false;
        try { f.network.getGroups().clear(); } catch (UnsupportedOperationException expected) { rejected = true; }
        check.truth("그룹 등록부 불변", rejected); rejected = false;
        CampusElevatorSimulation empty = new CampusElevatorSimulation(f.network, "월", Collections.<CampusJourneyPlan>emptyList());
        check.same("수요 없어도 모든 그룹 결과", 2, empty.getGroupSimulations().size());
        try { empty.getGroupSimulation(); } catch (IllegalStateException expected) { rejected = true; }
        check.truth("복수 결과를 한 그룹으로 오인 방지", rejected); rejected = false;
        try { empty.getGroupSimulations().clear(); } catch (UnsupportedOperationException expected) { rejected = true; }
        check.truth("그룹 결과 맵 불변", rejected); rejected = false;
        SegmentedJourneyPlan chosen = f.plan("P", 0, 1, 1, false);
        try { chosen.getResults().get(0).clear(); } catch (UnsupportedOperationException expected) { rejected = true; }
        check.truth("구간 기록 불변", rejected); rejected = false;
        Student student = f.student("잘못된", f.a3, f.b3, false);
        try { new SegmentedJourneyPlan(f.network, student, "월", Arrays.asList(new SegmentedJourneyPlan.Visit(0,
                Arrays.asList(SegmentedJourneyPlan.Leg.walk(f.b1, Arrays.asList(f.walk)))))); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("단절 보행 구간 거부", rejected); rejected = false;
        try { new SegmentedJourneyPlan(f.network, student, "월", Arrays.asList(new SegmentedJourneyPlan.Visit(0,
                Arrays.asList(SegmentedJourneyPlan.Leg.choice(f.a1, f.planner(f.a, 1, 1)))))); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("수업층에 도착하지 않는 구간 거부", rejected);
        rejected = false;
        try { new SegmentedJourneyPlan(f.network, student, "월", Arrays.asList(new SegmentedJourneyPlan.Visit(0,
                Arrays.asList(SegmentedJourneyPlan.Leg.choice(f.a1, f.planner(overlap, 1, 1)))))); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("네트워크 밖 그룹의 선택기 거부", rejected); rejected = false;
        try { new SegmentedJourneyPlan(f.network, student, "월", Arrays.asList(new SegmentedJourneyPlan.Visit(0,
                Arrays.asList(SegmentedJourneyPlan.Leg.walk(f.a1, Arrays.asList(f.campus.findLink(f.a3, f.a1, LinkType.STAIR))))))); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("보행 구간에 계단 삽입 거부", rejected); rejected = false;
        try { chosen.getResults().get(0).get(0).getRoute().clear(); }
        catch (UnsupportedOperationException expected) { rejected = true; }
        check.truth("선택 구간 경로 불변", rejected);
    }
}
