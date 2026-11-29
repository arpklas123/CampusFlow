package campusflow.test;

import campusflow.model.*;
import campusflow.simulation.elevator.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** 현재 상태 예측의 정보 경계/시간 경계와 실제 선택·지연 전파를 검증한다. */
public final class ElevatorLiveChoiceTest implements TestSuite {
    public String getName() { return "현재 상태 ETA·실제 분기점 선택·예측 격리"; }
    public void run(Assertions check) throws Exception {
        emptyAndTie(check);
        capacityAndHiddenDestinations(check);
        movingAndFutureCalls(check);
        remainingServiceAndGroupDispatch(check);
        equalCostGroupOrder(check);
        isolationAndReplay(check);
        accessAndActualArrival(check);
        delayedNextVisit(check);
        validation(check);
    }
    private static final class Fixture {
        final Campus campus = new Campus();
        final Building building = new Building("L", "검사관", PlaceKind.LECTURE, 0, 0);
        final List<Floor> floors = new ArrayList<Floor>();
        final ElevatorGroup group;
        final ElevatorNetwork network;
        Fixture(int capacity) {
            campus.addBuilding(building);
            for (int i = 1; i <= 4; i++) {
                Floor floor = new Floor("L" + i, building, "" + i, 100, 1);
                floors.add(floor); campus.addFloor(floor);
                if (i > 1) campus.addLink(new Link(LinkType.STAIR, floors.get(i - 2), floor, 20, 40));
            }
            Elevator car = new Elevator("A", floors, capacity, 1, 4, 999, 999, "합성 사양");
            campus.addElevator(car);
            ElevatorGroup.Member member = new ElevatorGroup.Member(car,
                    new ElevatorRunSettings(floors.get(0), 0, 3, 2, 1, 4, "합성 서비스"));
            group = new ElevatorGroup(campus, "G", Collections.singletonList(member), "합성 공동 승강장");
            network = new ElevatorNetwork(campus, Collections.singletonList(group), "합성 네트워크");
        }
        ModeChoicePlanner planner(double weight, double wait) {
            return new ModeChoicePlanner(group, new ModeChoiceSettings(weight, weight, wait,
                    group.getMembers().get(0), "합성 비교 입력"));
        }
        Student student(String id, Floor from, Floor to) {
            Student student = new Student(id, "학생", "", 1, from, 1);
            student.getTimeTable().add(new Schedule("월", 0, 1, to, "", "수업"));
            return student;
        }
        LiveJourneyPlan plan(String id, int from, int to, double at, double weight) {
            return plan(student(id, floors.get(from - 1), floors.get(to - 1)), at, weight);
        }
        LiveJourneyPlan plan(Student student, double at, double weight) {
            return new LiveJourneyPlan(network, student, "월", Collections.singletonList(new SegmentedJourneyPlan.Visit(at,
                    Collections.singletonList(SegmentedJourneyPlan.Leg.choice(
                    student.getTimeTable().getSchedules().get(0).getFloor(), planner(weight, 1000))))));
        }
        CampusElevatorSimulation run(LiveJourneyPlan... plans) {
            return CampusElevatorSimulation.createLive(network, null, "월", Arrays.asList(plans));
        }
    }
    private static CampusElevatorSimulation.ChoiceRecord record(CampusElevatorSimulation sim, String id, int visit) {
        for (CampusElevatorSimulation.ChoiceRecord record : sim.getChoiceDecisions()) {
            if (id.equals(record.getStudentId()) && record.getVisitIndex() == visit) return record;
        }
        throw new AssertionError("선택 기록 누락 " + id);
    }
    private static ElevatorEtaEstimate eta(CampusElevatorSimulation sim, String id) {
        for (ModeChoicePlanner.Candidate candidate : record(sim, id, 0).getDecision().getCandidates()) {
            if (candidate.getMode() == ModeChoicePlanner.Mode.ELEVATOR) return candidate.getEtaEstimate();
        }
        throw new AssertionError("엘베 예측 누락");
    }
    private static CampusElevatorSimulation.Journey journey(CampusElevatorSimulation sim, String id) {
        return sim.getJourneys().get(id).get(0);
    }
    private void emptyAndTie(Assertions check) {
        Fixture f = new Fixture(1);
        LiveJourneyPlan plan = f.plan("P", 1, 4, 0, 1);
        check.truth("고정1000초 기준은 계단", plan.getBaselinePlan().getVisits().get(0).getRoute().get(0).getType() == LinkType.STAIR);
        CampusElevatorSimulation sim = f.run(plan);
        check.truth("현재 빈 호기를 보고 엘베 선택", record(sim, "P", 0).getDecision().getSelected().getMode() == ModeChoicePlanner.Mode.ELEVATOR);
        ElevatorEtaEstimate eta = eta(sim, "P");
        check.near("출발층 문 열림은 대기", 3, eta.getWaitingSeconds(), 0);
        check.near("승차 이후1+2+12+3+4", 22, eta.getRidingSeconds(), 0);
        check.near("실제 도착25초", 25, journey(sim, "P").getArrivalSeconds(), 0);
        check.near("예측 승차와 실제 승차", eta.getBoardingStartSeconds(), journey(sim, "P").getSteps().get(0).getEnteredSeconds(), 0);
        check.same("빈 호기에는 숨은 목적층 없음", 0, eta.getUnknownDestinationCount());
        check.truth("모든 후보 예측 호출 계측", sim.getGroupSimulation().getPredictionCount() == 1);
        check.truth("실제 예측 사건 계측", sim.getGroupSimulation().getPredictionEventCount() == eta.getProcessedEvents());
        f.campus.addLink(new Link(LinkType.STAIR, f.floors.get(0), f.floors.get(3), 25, 40));
        CampusElevatorSimulation tie = f.run(f.plan("T", 1, 4, 0, 1));
        check.truth("동적 비용 동률도 기존 계단 우선", record(tie, "T", 0).getDecision().getSelected().getMode() == ModeChoicePlanner.Mode.WALK_STAIRS);
        check.near("계단 실행 시간/가중치 유지", 25, journey(tie, "T").getArrivalSeconds(), 0);
    }
    private void capacityAndHiddenDestinations(Assertions check) {
        Fixture f = new Fixture(1);
        CampusElevatorSimulation full = f.run(f.plan("A", 1, 4, 0, 100), f.plan("B", 1, 4, 0, 1));
        check.near("만원으로 다음 승차 기회까지42초", 42, eta(full, "B").getWaitingSeconds(), 0);
        check.truth("길어진 대기로 B는 계단", record(full, "B", 0).getDecision().getSelected().getMode() == ModeChoicePlanner.Mode.WALK_STAIRS);
        check.same("A는 미탑승 목적층 근사1명", 1, eta(full, "B").getUnknownDestinationCount());
        CampusElevatorSimulation lower = f.run(f.plan("A", 1, 2, 0, 100), f.plan("B", 1, 4, 0, 1));
        check.near("숨은 실제 목적층을 바꿔도 승차 전 예측 동일", eta(full, "B").getWaitingSeconds(), eta(lower, "B").getWaitingSeconds(), 0);
        check.near("숨은 실제 목적층을 바꿔도 승차 이후 예측 동일", eta(full, "B").getRidingSeconds(), eta(lower, "B").getRidingSeconds(), 0);
        Fixture roomy = new Fixture(2);
        CampusElevatorSimulation space = roomy.run(roomy.plan("A", 1, 4, 0, 100), roomy.plan("B", 1, 4, 0, 1));
        check.near("앞선 승객1초 승차 후 빈자리에 탑승", 4, eta(space, "B").getWaitingSeconds(), 0);
        check.truth("자리가 있으면 B는 엘베", record(space, "B", 0).getDecision().getSelected().getMode() == ModeChoicePlanner.Mode.ELEVATOR);
    }
    private void movingAndFutureCalls(Assertions check) {
        Fixture f = new Fixture(1);
        CampusElevatorSimulation sim = f.run(f.plan("A", 1, 4, 0, 100), f.plan("Q", 2, 3, 8, 100));
        ElevatorEtaEstimate predicted = eta(sim, "Q");
        CampusElevatorSimulation.Step actual = journey(sim, "Q").getSteps().get(0);
        check.same("이미 탑승한 목적층은 공개 정보", 0, predicted.getUnknownDestinationCount());
        check.near("이동 잔여/반대 방향/정원 포함 승차 일치", actual.getEnteredSeconds(), predicted.getBoardingStartSeconds(), 0);
        check.near("예측과 실제 하차 일치", actual.getExitedSeconds(), predicted.getAlightingCompleteSeconds(), 0);
        CampusElevatorSimulation without = f.run(f.plan("A", 1, 4, 0, 100), f.plan("Q", 1, 4, 1, 0));
        CampusElevatorSimulation future = f.run(f.plan("A", 1, 4, 0, 100), f.plan("Q", 1, 4, 1, 0), f.plan("Z", 2, 3, 2, 100));
        check.near("공통 큐에 예약된 미래 학생은 예측에 안 들어감", eta(without, "Q").getWaitingSeconds(), eta(future, "Q").getWaitingSeconds(), 0);
    }
    private void isolationAndReplay(final Assertions check) throws Exception {
        final Fixture f = new Fixture(1);
        CampusElevatorSimulation control = f.run(f.plan("A", 1, 4, 0, 100));
        CampusElevatorSimulation probe = f.run(f.plan("A", 1, 4, 0, 100), f.plan("Q", 1, 4, 1, 0));
        check.near("선택하지 않은 가상 호출은 실제 운행 변경 없음", journey(control, "A").getArrivalSeconds(), journey(probe, "A").getArrivalSeconds(), 0);
        List<LiveJourneyPlan> plans = new ArrayList<LiveJourneyPlan>();
        for (int i = 0; i < 6; i++) plans.add(f.plan("P" + i, 1, 4, 0, 100));
        final CampusElevatorSimulation first = CampusElevatorSimulation.createLive(f.network, null, "월", plans);
        Collections.reverse(plans);
        CampusElevatorSimulation reversed = CampusElevatorSimulation.createLive(f.network, null, "월", plans);
        for (int i = 0; i < 6; i++) {
            String id = "P" + i;
            check.near("같은 시각 선택 순서는 입력 나열과 독립", eta(first, id).getBoardingStartSeconds(), eta(reversed, id).getBoardingStartSeconds(), 0);
            check.near("같은 시각 앞선 확정 선택을 반영", journey(first, id).getSteps().get(0).getEnteredSeconds(), eta(first, id).getBoardingStartSeconds(), 0);
        }
        for (double time = 0; time <= 300; time += .5) {
            int queued = 0, riding = 0;
            for (CampusElevatorSimulation.TravelerSnapshot traveler : first.snapshotAtSeconds(time)) {
                if (traveler.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_QUEUE) queued++;
                if (traveler.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_RIDING) riding++;
            }
            ElevatorCarSnapshot car = first.getGroupSimulation().getCars().get("A").snapshotAtSeconds(time);
            check.same("새 선택 경로 승강장 보존", queued, car.getQueuedCount());
            check.same("새 선택 경로 객실 보존", riding, car.getOnboardCount());
            check.truth("유효 정원 보존", riding <= 1);
        }
        final AtomicReference<Throwable> error = new AtomicReference<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();
        for (int i = 0; i < 4; i++) {
            Thread thread = new Thread(new Runnable() { public void run() {
                try { for (int time = 300; time >= 0; time--) first.snapshotAtSeconds(time); }
                catch (Throwable failure) { error.compareAndSet(null, failure); }
            }});
            threads.add(thread); thread.start();
        }
        for (Thread thread : threads) thread.join();
        check.truth("생성 후 역순/동시 조회는 예측 재실행 없음", error.get() == null);
        boolean immutable = false;
        try { first.getChoiceDecisions().clear(); } catch (UnsupportedOperationException expected) { immutable = true; }
        check.truth("선택 기록 불변", immutable);
    }
    private void remainingServiceAndGroupDispatch(Assertions check) {
        Fixture f = new Fixture(1);
        for (double time : new double[] {1, 3.5, 4.5, 8, 19, 22, 26, 28, 40}) {
            CampusElevatorSimulation sim = f.run(f.plan("A", 1, 4, 0, 100), f.plan("Q", 1, 3, time, 100));
            ElevatorEtaEstimate predicted = eta(sim, "Q");
            CampusElevatorSimulation.Step actual = journey(sim, "Q").getSteps().get(0);
            check.near("문/승하차/주행의 진행 중 잔여를 재시작하지 않음: " + time,
                    actual.getEnteredSeconds(), predicted.getBoardingStartSeconds(), 0);
            check.near("같은 진행 상태에서 하차 예측 일치: " + time,
                    actual.getExitedSeconds(), predicted.getAlightingCompleteSeconds(), 0);
        }
        Elevator other = new Elevator("B", f.floors, 1, 1, 4, 999, 999, "합성 다른 호기");
        f.campus.addElevator(other);
        ElevatorGroup group = new ElevatorGroup(f.campus, "AB", Arrays.asList(f.group.getMembers().get(0),
                new ElevatorGroup.Member(other, new ElevatorRunSettings(f.floors.get(3), 0, 3, 2, 1, 4, "합성 서비스"))), "합성 공동 승강장");
        ElevatorNetwork network = new ElevatorNetwork(f.campus, Collections.singletonList(group), "합성 두 호기");
        ModeChoicePlanner planner = new ModeChoicePlanner(group, new ModeChoiceSettings(100, 100, 1000,
                group.getMembers().get(0), "합성 비용"));
        List<LiveJourneyPlan> plans = new ArrayList<LiveJourneyPlan>();
        for (String id : Arrays.asList("A", "B")) plans.add(new LiveJourneyPlan(network,
                f.student(id, f.floors.get(0), f.floors.get(3)), "월", Collections.singletonList(
                new SegmentedJourneyPlan.Visit(0, Collections.singletonList(SegmentedJourneyPlan.Leg.choice(f.floors.get(3), planner))))));
        CampusElevatorSimulation sim = CampusElevatorSimulation.createLive(network, null, "월", plans);
        check.same("현재 그룹 부하로 두 번째 요청은 B 배정", "B", eta(sim, "B").getElevator().getId());
        check.truth("예측 호기와 실제 기존 배차 일치", ((ElevatorLink) journey(sim, "B").getSteps().get(0).getLink()).getElevator() == eta(sim, "B").getElevator());
        check.near("예측 호기 B의 이동/문 대기 반영", 15, eta(sim, "B").getWaitingSeconds(), 0);
    }
    private void accessAndActualArrival(Assertions check) {
        Fixture f = new Fixture(1);
        Floor entry = new Floor("entry", f.building, "B1", 0, 1);
        Floor room = new Floor("room", f.building, "5", 100, 1);
        f.campus.addFloor(entry); f.campus.addFloor(room);
        f.campus.addLink(new Link(LinkType.WALK, entry, f.floors.get(0), 2, 0));
        f.campus.addLink(new Link(LinkType.WALK, f.floors.get(3), room, 3, 0));
        CampusElevatorSimulation sim = f.run(f.plan(f.student("P", entry, room), 0, 100));
        check.near("접근 후 호출 시각", 2, eta(sim, "P").getRequestedSeconds(), 0);
        check.near("접근/대기/승차/이탈 중복 없음", 30, journey(sim, "P").getArrivalSeconds(), 0);
        Student student = f.student("W", entry, f.floors.get(3));
        Link access = f.campus.getAdjacentLinks(entry).get(0);
        LiveJourneyPlan segmented = new LiveJourneyPlan(f.network, student, "월", Collections.singletonList(
                new SegmentedJourneyPlan.Visit(0, Arrays.asList(SegmentedJourneyPlan.Leg.walk(f.floors.get(0), Collections.singletonList(access)),
                        SegmentedJourneyPlan.Leg.choice(f.floors.get(3), f.planner(100, 1000))))));
        CampusElevatorSimulation arrived = f.run(segmented);
        check.near("분기점 실제 도착 후 선택", 2, record(arrived, "W", 0).getSeconds(), 0);
        check.near("선택 예측 관측 시각도 실제 도착", 2, eta(arrived, "W").getObservedSeconds(), 0);
    }
    private void equalCostGroupOrder(Assertions check) {
        Fixture f = new Fixture(1);
        Elevator second = new Elevator("B", f.floors, 1, 1, 4, 999, 999, "동일 사양 합성 호기");
        f.campus.addElevator(second);
        ElevatorGroup a = new ElevatorGroup(f.campus, "A", f.group.getMembers(), "합성 그룹A");
        ElevatorGroup b = new ElevatorGroup(f.campus, "B", Collections.singletonList(new ElevatorGroup.Member(second,
                new ElevatorRunSettings(f.floors.get(0), 0, 3, 2, 1, 4, "동일 합성 서비스"))), "합성 그룹B");
        ElevatorNetwork network = new ElevatorNetwork(f.campus, Arrays.asList(b, a), "동일 비용 복수 그룹");
        ModeChoicePlanner plannerA = new ModeChoicePlanner(a, new ModeChoiceSettings(100, 100, 0, a.getMembers().get(0), "합성 비용"));
        ModeChoicePlanner plannerB = new ModeChoicePlanner(b, new ModeChoiceSettings(100, 100, 0, b.getMembers().get(0), "합성 비용"));
        for (List<ModeChoicePlanner> order : Arrays.asList(Arrays.asList(plannerA, plannerB), Arrays.asList(plannerB, plannerA))) {
            List<LiveJourneyPlan> plans = new ArrayList<LiveJourneyPlan>();
            for (String id : Arrays.asList("P", "Q")) plans.add(new LiveJourneyPlan(network,
                    f.student(id, f.floors.get(0), f.floors.get(3)), "월", Collections.singletonList(
                    new SegmentedJourneyPlan.Visit(0, Collections.singletonList(SegmentedJourneyPlan.Leg.choices(f.floors.get(3), order))))));
            Elevator baseline = ((ElevatorLink) plans.get(0).getBaselinePlan().getVisits().get(0).getRoute().get(0)).getElevator();
            CampusElevatorSimulation sim = CampusElevatorSimulation.createLive(network, null, "월", plans);
            check.same("기준 고정 계획은 그룹A 동률 우선", "A", baseline.getId());
            check.same("실제 선택도 입력 순서와 무관하게 그룹A 동률 우선", "A", record(sim, "P", 0).getGroupId());
            check.same("동률 선택 그룹A의 실제 호기 사용", "A", ((ElevatorLink) journey(sim, "P").getSteps().get(0).getLink()).getElevator().getId());
            check.same("비교 기록도 그룹 ID 순서", "A", record(sim, "P", 0).getComparisons().get(0).getCandidates().get(0).getEtaEstimate().getElevator().getId());
            check.same("다음 선택은 낮은 실제 예상 비용의 그룹B", "B", record(sim, "Q", 0).getGroupId());
            check.same("다음 선택의 실제 배정 호기B", "B", ((ElevatorLink) journey(sim, "Q").getSteps().get(0).getLink()).getElevator().getId());
        }
    }
    private void delayedNextVisit(Assertions check) {
        Fixture f = new Fixture(1);
        List<LiveJourneyPlan> plans = new ArrayList<LiveJourneyPlan>();
        for (int i = 0; i < 4; i++) {
            Student student = f.student("P" + i, f.floors.get(0), f.floors.get(3));
            student.getTimeTable().add(new Schedule("월", 1, 2, f.floors.get(0), "", "복귀"));
            plans.add(new LiveJourneyPlan(f.network, student, "월", Arrays.asList(
                    new SegmentedJourneyPlan.Visit(0, Collections.singletonList(SegmentedJourneyPlan.Leg.choice(f.floors.get(3), f.planner(100, 1000)))),
                    new SegmentedJourneyPlan.Visit(60, Collections.singletonList(SegmentedJourneyPlan.Leg.choice(f.floors.get(0), f.planner(100, 1000)))))));
        }
        CampusElevatorSimulation sim = CampusElevatorSimulation.createLive(f.network, null, "월", plans);
        check.truth("합성 혼잡으로 실제 지각 발생", journey(sim, "P3").getLatenessSeconds() > 0);
        for (int i = 0; i < 4; i++) {
            String id = "P" + i;
            check.near("후속 선택에 실제 도착/수업 종료 지연 전파", Math.max(60, journey(sim, id).getArrivalSeconds()), record(sim, id, 1).getSeconds(), 0);
        }
    }
    private void validation(Assertions check) {
        Fixture f = new Fixture(1);
        boolean rejected = false;
        LiveJourneyPlan plan = f.plan("P", 1, 4, 0, 1);
        try { f.run(plan, plan); } catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("실제 선택 계획 학생 중복 거부", rejected);
        rejected = false;
        try { CampusElevatorSimulation.createLive(new Fixture(1).network, null, "월", Collections.singletonList(plan)); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check.truth("다른 네트워크 의도 계획 거부", rejected);
    }
}
