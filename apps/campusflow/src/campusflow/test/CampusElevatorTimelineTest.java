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
import campusflow.simulation.elevator.CampusJourneyPlan;
import campusflow.simulation.elevator.ElevatorRunSettings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public final class CampusElevatorTimelineTest implements TestSuite {
    public String getName() { return "승강기·보행·수업 공통 시간축과 지각 전파"; }
    public void run(Assertions check) throws Exception {
        connection(check);
        lateAndCapacity(check);
        immediateTransfer(check);
        boundariesAndValidation(check);
    }

    private static final class Fixture {
        final Campus campus = new Campus();
        final Building building = new Building("T", "연계관", PlaceKind.LECTURE, 0, 0);
        final Floor outside = new Floor("연계관-입구", building, "B1", 0, 1);
        final Floor one = new Floor("연계관-1F", building, "1", 100, 1);
        final Floor three = new Floor("연계관-3F", building, "3", 100, 1);
        final Floor room = new Floor("연계관-강의실", building, "4", 100, 1);
        final Elevator elevator;
        final Link approach, corridor, carLink;
        Fixture(int capacity) {
            campus.addBuilding(building);
            campus.addFloor(outside); campus.addFloor(one); campus.addFloor(three); campus.addFloor(room);
            elevator = new Elevator("연계호기", Arrays.asList(one, three), capacity, 1, 4, 30, 8, "합성 검사");
            campus.addElevator(elevator);
            approach = new Link(LinkType.WALK, outside, one, 2, 0);
            corridor = new Link(LinkType.WALK, three, room, 3, 0);
            campus.addLink(approach); campus.addLink(corridor);
            carLink = campus.findLink(one, three, LinkType.ELEVATOR);
        }
        ElevatorRunSettings settings(double service) {
            return new ElevatorRunSettings(one, 0, service, service, service, service, "합성 검사 시간");
        }
        CampusJourneyPlan plan(String id) {
            Student student = new Student(id, "학생", "검사", 1, outside, 1);
            Schedule first = new Schedule("월", 0, 1, room, "", "첫 수업");
            Schedule second = new Schedule("월", 1, 2, outside, "", "다음 수업");
            student.getTimeTable().add(first); student.getTimeTable().add(second); student.getTimeTable().sort();
            return new CampusJourneyPlan(student, "월", Arrays.asList(
                    new CampusJourneyPlan.Visit(first, 0, Arrays.asList(approach, carLink, corridor)),
                    new CampusJourneyPlan.Visit(second, 10, Arrays.asList(corridor, carLink, approach))));
        }
        CampusElevatorSimulation run(double service, CampusJourneyPlan... plans) {
            return new CampusElevatorSimulation(campus, elevator, settings(service), "월", Arrays.asList(plans));
        }
    }

    private void connection(Assertions check) throws Exception {
        Fixture f = new Fixture(1);
        final CampusElevatorSimulation sim = f.run(1, f.plan("A"));
        List<CampusElevatorSimulation.Journey> journeys = sim.getJourneys().get("A");
        CampusElevatorSimulation.Journey first = journeys.get(0), second = journeys.get(1);
        check.near("보행 완료에 실제 호출", 2, first.getSteps().get(1).getRequestedSeconds(), 1e-9);
        check.near("평균 대기 30초 미가산", 3, first.getSteps().get(1).getEnteredSeconds(), 1e-9);
        check.near("실제 하차 완료", 15, first.getSteps().get(1).getExitedSeconds(), 1e-9);
        check.near("하차 뒤 복도 이동", 18, first.getArrivalSeconds(), 1e-9);
        check.near("이전 수업 종료 전 출발 금지", 60, second.getDepartureSeconds(), 1e-9);
        check.near("같은 차량의 최종층에서 재승차", 64, second.getSteps().get(1).getEnteredSeconds(), 1e-9);
        check.near("두 번째 실제 도착", 78, second.getArrivalSeconds(), 1e-9);
        check.near("수업 시작 대비 지각", 18, second.getLatenessSeconds(), 1e-9);
        check.near("마지막 보행과 차량 종료 구분", 77, sim.getCarSimulation().getEndSeconds(), 1e-9);
        check.truth("첫 보행", at(sim, 1).getMovement() == CampusElevatorSimulation.Movement.WALKING);
        check.truth("호출 정각 승강장", at(sim, 2).getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_QUEUE
                && at(sim, 2).getFloor() == f.one);
        check.truth("승차 정각 객실", at(sim, 3).getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_RIDING
                && at(sim, 3).getFloor() == null);
        check.truth("하차 정각 다음 보행", at(sim, 15).getLink() == f.corridor);
        check.truth("도착 정각 수업", at(sim, 18).getState() == CampusElevatorSimulation.State.IN_CLASS);
        check.truth("수업 종료 정각 다음 이동", at(sim, 60).getLink() == f.corridor);
        check.truth("지각 중 수업층 순간이동 없음", at(sim, 70).getState() == CampusElevatorSimulation.State.MOVING);
        check.truth("지각 도착 정각 수업", at(sim, 78).getState() == CampusElevatorSimulation.State.IN_CLASS);
        check.truth("하루 끝 미계상", at(sim, 120).getState() == CampusElevatorSimulation.State.UNACCOUNTED);
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();
        for (int i = 0; i < 4; i++) {
            Thread thread = new Thread(new Runnable() {
                public void run() {
                    try {
                        for (int j = 0; j < 200; j++) {
                            if (at(sim, 3).getMovement() != CampusElevatorSimulation.Movement.ELEVATOR_RIDING
                                    || at(sim, 78).getState() != CampusElevatorSimulation.State.IN_CLASS) {
                                throw new IllegalStateException("동시 조회 결과 불일치");
                            }
                        }
                    } catch (Throwable error) { failure.compareAndSet(null, error); }
                }
            });
            threads.add(thread); thread.start();
        }
        for (Thread thread : threads) thread.join();
        check.truth("동시 조회 불변", failure.get() == null);
        check.truth("되감기", at(sim, 2).getFloor() == f.one);
        rejects(check, "완료 결과 수정 금지", new Runnable() { public void run() { sim.getJourneys().clear(); } });
        rejects(check, "스텝 수정 금지", new Runnable() { public void run() { sim.getJourneys().get("A").get(0).getSteps().clear(); } });
    }

    private void lateAndCapacity(Assertions check) {
        Fixture f = new Fixture(1);
        CampusJourneyPlan a = f.plan("A"), b = f.plan("B"), c = f.plan("C");
        CampusElevatorSimulation sim = f.run(10, a, b, c), reverse = f.run(10, c, b, a);
        boolean late = false, denied = false;
        for (String id : sim.getJourneys().keySet()) {
            List<CampusElevatorSimulation.Journey> list = sim.getJourneys().get(id);
            CampusElevatorSimulation.Journey first = list.get(0), second = list.get(1);
            check.near("실제 도착·수업 종료로 후속 출발 " + id,
                    Math.max(60, first.getArrivalSeconds()), second.getDepartureSeconds(), 1e-9);
            check.near("후속 보행 후에만 호출 " + id, second.getDepartureSeconds() + 3,
                    second.getSteps().get(1).getRequestedSeconds(), 1e-9);
            check.near("입력 학생 순서 독립 " + id, second.getArrivalSeconds(),
                    reverse.getJourneys().get(id).get(1).getArrivalSeconds(), 1e-9);
            late |= first.getArrivalSeconds() > 60;
            denied |= first.getSteps().get(1).getRide().getDeniedBoardings() > 0;
        }
        check.truth("수업 종료 뒤 도착 사례 포함", late);
        check.truth("연계 중 만차 미탑승 포함", denied);
        for (double time = 0; time < 600; time += .5) {
            int queue = 0, onboard = 0;
            List<CampusElevatorSimulation.TravelerSnapshot> snapshot = sim.snapshotAtSeconds(time);
            for (CampusElevatorSimulation.TravelerSnapshot traveler : snapshot) {
                if (traveler.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_QUEUE) queue++;
                if (traveler.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_RIDING) onboard++;
            }
            check.same("학생 상태 한 번씩 보존", 3, snapshot.size());
            check.same("학생 승강장과 차량 큐 일치", queue, sim.getCarSimulation().snapshotAtSeconds(time).getQueuedCount());
            check.same("학생 객실과 차량 객실 일치", onboard, sim.getCarSimulation().snapshotAtSeconds(time).getOnboardCount());
            check.truth("객실 정원 보존", onboard <= 1);
        }
    }

    private void boundariesAndValidation(Assertions check) {
        final Fixture f = new Fixture(1);
        Student student = new Student("빈경로", "학생", "", 1, f.one, 1);
        Schedule first = new Schedule("월", 1, 2, f.one, "", "같은층");
        student.getTimeTable().add(first);
        List<Link> links = new ArrayList<Link>();
        CampusJourneyPlan.Visit visit = new CampusJourneyPlan.Visit(first, 10, links);
        links.add(f.carLink);
        final CampusJourneyPlan plan = new CampusJourneyPlan(student, "월", Arrays.asList(visit));
        CampusElevatorSimulation sim = f.run(0, plan);
        check.truth("첫 출발 전 미계상", at(sim, 9).getState() == CampusElevatorSimulation.State.UNACCOUNTED);
        check.truth("빈 경로 도착 후 대기", at(sim, 10).getState() == CampusElevatorSimulation.State.WAITING);
        check.truth("수업 시작 정각", at(sim, 60).getState() == CampusElevatorSimulation.State.IN_CLASS);
        check.same("보행 전용 일정이 차량 운행 생성 안 함", 0, sim.getCarSimulation().getRides().size());
        check.near("차량 종료에 캠퍼스 사건 미포함", 0, sim.getCarSimulation().getEndSeconds(), 1e-9);
        rejects(check, "학생 중복", new Runnable() { public void run() { f.run(1, plan, plan); } });
        rejects(check, "잘못된 요일", new Runnable() { public void run() {
            new CampusElevatorSimulation(f.campus, f.elevator, f.settings(1), "화", Arrays.asList(plan));
        } });
        final Student broken = new Student("오류", "학생", "", 1, f.one, 1);
        final Schedule target = new Schedule("월", 0, 1, f.room, "", "오류");
        broken.getTimeTable().add(target);
        rejects(check, "끊긴 경로", new Runnable() { public void run() {
            f.run(1, new CampusJourneyPlan(broken, "월", Arrays.asList(
                    new CampusJourneyPlan.Visit(target, 0, Arrays.asList(f.corridor)))));
        } });
        final Link copy = new Link(LinkType.WALK, f.one, f.room, 1, 0);
        rejects(check, "미등록 간선", new Runnable() { public void run() {
            f.run(1, new CampusJourneyPlan(broken, "월", Arrays.asList(
                    new CampusJourneyPlan.Visit(target, 0, Arrays.asList(copy)))));
        } });
        rejects(check, "누락 수업", new Runnable() { public void run() {
            new CampusJourneyPlan(broken, "월", Collections.<CampusJourneyPlan.Visit>emptyList());
        } });
        final Student fast = new Student("표현범위", "학생", "", 1, f.outside, Double.MAX_VALUE);
        final Schedule same = new Schedule("월", 1, 2, f.one, "", "검사");
        fast.getTimeTable().add(same);
        rejects(check, "양수 보행이 0초로 소실되는 입력 거부", new Runnable() { public void run() {
            f.run(1, new CampusJourneyPlan(fast, "월", Arrays.asList(
                    new CampusJourneyPlan.Visit(same, 0, Arrays.asList(f.approach)))));
        } });
        final CampusElevatorSimulation zero = f.run(0, f.plan("0"));
        check.truth("0초 서비스 경계도 완료", zero.getJourneys().get("0").get(1).getArrivalSeconds() > 60);
        rejects(check, "NaN 조회 거부", new Runnable() { public void run() { zero.snapshotAtSeconds(Double.NaN); } });
        final Elevator other = new Elevator("다른호기", Arrays.asList(f.one, f.three), 1, 1, 4, 30, 8, "검사");
        f.campus.addElevator(other);
        final Link otherLink = f.campus.getAdjacentLinks(f.one).get(f.campus.getAdjacentLinks(f.one).size() - 1);
        final Student wrongCar = new Student("다른호기", "학생", "", 1, f.one, 1);
        final Schedule upper = new Schedule("월", 1, 2, f.three, "", "검사");
        wrongCar.getTimeTable().add(upper);
        rejects(check, "다른 호기로 자동 대체 금지", new Runnable() { public void run() {
            f.run(1, new CampusJourneyPlan(wrongCar, "월", Arrays.asList(
                    new CampusJourneyPlan.Visit(upper, 0, Arrays.asList(otherLink)))));
        } });
        final CampusJourneyPlan initial = f.plan("초기");
        rejects(check, "실행 전 출발 조용히 보정 금지", new Runnable() { public void run() {
            new CampusElevatorSimulation(f.campus, f.elevator,
                    new ElevatorRunSettings(f.one, 1, 1, 1, 1, 1, "검사"), "월", Arrays.asList(initial));
        } });
    }

    private void immediateTransfer(Assertions check) {
        Fixture f = new Fixture(1);
        Student student = new Student("연쇄", "학생", "", 1, f.one, 1);
        Schedule first = new Schedule("월", 0, 1, f.three, "", "끝난 수업");
        Schedule second = new Schedule("월", 1, 2, f.one, "", "다음 수업");
        student.getTimeTable().add(first); student.getTimeTable().add(second);
        CampusJourneyPlan plan = new CampusJourneyPlan(student, "월", List.<CampusJourneyPlan.Visit>of(
                new CampusJourneyPlan.Visit(first, 0, List.<Link>of(f.carLink)),
                new CampusJourneyPlan.Visit(second, 60, List.<Link>of(f.carLink))));
        CampusElevatorSimulation sim = f.run(11, plan);
        List<CampusElevatorSimulation.Journey> list = sim.getJourneys().get("연쇄");
        check.near("종료된 수업까지 실제 이동 완료", 63, list.get(0).getArrivalSeconds(), 1e-9);
        check.near("종료된 수업에서는 즉시 다음 이동", 63, list.get(1).getDepartureSeconds(), 1e-9);
        check.near("하차 정각의 새 호출을 닫힘 판단 전에 처리", 63,
                list.get(1).getSteps().get(0).getEnteredSeconds(), 1e-9);
        check.near("연쇄 복귀 실제 도착", 115, list.get(1).getArrivalSeconds(), 1e-9);
        check.same("하차·재승차 정각 객실 중복 없음", 1,
                sim.getCarSimulation().snapshotAtSeconds(63).getOnboardCount());
        check.truth("과거 수업층에 머무는 상태 없음", at(sim, 63).getMovement()
                == CampusElevatorSimulation.Movement.ELEVATOR_RIDING);
        check.same("불변 목록 입력 지원", 2, new CampusElevatorSimulation(f.campus, f.elevator,
                f.settings(11), "월", List.<CampusJourneyPlan>of(plan)).getCarSimulation().getRides().size());
    }

    private static CampusElevatorSimulation.TravelerSnapshot at(CampusElevatorSimulation sim, double seconds) {
        return sim.snapshotAtSeconds(seconds).get(0);
    }
    private static void rejects(Assertions check, String name, Runnable action) {
        boolean rejected = false;
        try { action.run(); } catch (IllegalArgumentException expected) { rejected = true; }
        catch (UnsupportedOperationException expected) { rejected = true; }
        check.truth(name, rejected);
    }
}
