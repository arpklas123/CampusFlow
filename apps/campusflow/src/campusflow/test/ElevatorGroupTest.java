package campusflow.test;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.Floor;
import campusflow.model.PlaceKind;
import campusflow.simulation.elevator.ElevatorCarSnapshot;
import campusflow.simulation.elevator.ElevatorDemand;
import campusflow.simulation.elevator.ElevatorGroup;
import campusflow.simulation.elevator.ElevatorRequest;
import campusflow.simulation.elevator.ElevatorRide;
import campusflow.simulation.elevator.ElevatorRunSettings;
import campusflow.simulation.elevator.GroupElevatorSimulation;
import campusflow.simulation.elevator.SingleCarSimulation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** 그룹·배차 정책과 수치는 현장값이 아닌 합성 검사다. */
public final class ElevatorGroupTest implements TestSuite {
    public String getName() { return "호기 그룹·결정론적 배차·정보 경계"; }
    public void run(Assertions check) throws Exception {
        dispatchAndTime(check);
        informationAndParity(check);
        replayAndValidation(check);
    }

    private static final class Fixture {
        final Campus campus = new Campus();
        final Building building = new Building("G", "그룹관", PlaceKind.LECTURE, 0, 0);
        final Floor one = new Floor("그룹관-1F", building, "1", 100, 1);
        final Floor two = new Floor("그룹관-2F", building, "2", 100, 1);
        final Floor three = new Floor("그룹관-3F", building, "3", 100, 1);
        final Elevator a, b;
        Fixture(int firstCapacity, int secondCapacity) {
            campus.addBuilding(building); campus.addFloor(one); campus.addFloor(two); campus.addFloor(three);
            a = new Elevator("A", Arrays.asList(one, two, three), firstCapacity, 1, 4, 30, 8, "검사용 사양");
            b = new Elevator("B", Arrays.asList(three, two, one), secondCapacity, 1, 4, 30, 8, "검사용 사양");
            campus.addElevator(b); campus.addElevator(a);
        }
        ElevatorRunSettings settings(Floor floor) {
            return new ElevatorRunSettings(floor, 0, 1, 1, 1, 1, "검사용 세부 시간");
        }
        ElevatorGroup group(Floor aInitial, Floor bInitial, boolean reverse) {
            ElevatorGroup.Member first = new ElevatorGroup.Member(a, settings(aInitial));
            ElevatorGroup.Member second = new ElevatorGroup.Member(b, settings(bInitial));
            return new ElevatorGroup(campus, "합성공동승강장", reverse ? Arrays.asList(second, first) : Arrays.asList(first, second),
                    "검사에서만 같은 승강장을 공유한다고 가정");
        }
        ElevatorRequest request(String id, double time, Floor from, Floor to) {
            return new ElevatorRequest(id, time, from, to);
        }
        GroupElevatorSimulation run(ElevatorGroup group, ElevatorRequest... requests) {
            return new GroupElevatorSimulation(group, new ElevatorDemand(campus, Arrays.asList(requests)));
        }
    }

    private void dispatchAndTime(Assertions check) {
        Fixture f = new Fixture(1, 1);
        GroupElevatorSimulation sim = f.run(f.group(f.one, f.one, true),
                f.request("P", 0, f.one, f.three), f.request("Q", 0, f.one, f.three),
                f.request("R", 0, f.one, f.three));
        check.truth("완전 동률은 호기 ID", sim.getAssignment("P").getElevator() == f.a);
        check.truth("같은 시각 선행 배정량 반영", sim.getAssignment("Q").getElevator() == f.b);
        check.truth("다시 동률이면 ID", sim.getAssignment("R").getElevator() == f.a);
        check.same("배차 직전 A 미완료", 1, sim.getAssignment("Q").getCandidates().get(0).getOutstandingCount());
        check.same("B 첫 배차 전 미완료", 0, sim.getAssignment("Q").getCandidates().get(1).getOutstandingCount());
        check.near("A 첫 하차", 13, sim.getAssignment("P").getRide().getArrivedSeconds(), 1e-9);
        check.near("B 병렬 첫 하차", 13, sim.getAssignment("Q").getRide().getArrivedSeconds(), 1e-9);
        check.near("A 정원 초과 다음 회차", 35, sim.getAssignment("R").getRide().getArrivedSeconds(), 1e-9);
        check.same("A 정원 제한 미탑승", 1, sim.getAssignment("R").getRide().getDeniedBoardings());
        GroupElevatorSimulation nearest = f.run(f.group(f.three, f.one, false), f.request("근접", 0, f.one, f.two));
        check.truth("같은 부하에서 거리로 선택", nearest.getAssignment("근접").getElevator() == f.b);
        check.near("현재 위치의 직접 주행 시간", 8, nearest.getAssignment("근접").getCandidates().get(0).getDirectTravelSeconds(), 1e-9);
        Fixture capacity = new Fixture(1, 2);
        GroupElevatorSimulation normalized = capacity.run(capacity.group(capacity.one, capacity.one, false),
                capacity.request("1", 0, capacity.one, capacity.three), capacity.request("2", 0, capacity.one, capacity.three),
                capacity.request("3", 0, capacity.one, capacity.three));
        check.truth("정원 대비 미완료 요청으로 비교", normalized.getAssignment("3").getElevator() == capacity.b);
        GroupElevatorSimulation completion = f.run(f.group(f.one, f.one, false),
                f.request("P", 0, f.one, f.two), f.request("Q", 9, f.one, f.three),
                f.request("R", 9.5, f.two, f.three));
        check.same("하차 정각에는 기존 완료 전 부하", 1, completion.getAssignment("Q").getCandidates().get(0).getOutstandingCount());
        check.same("하차 이후에는 미완료 감소", 0, completion.getAssignment("R").getCandidates().get(0).getOutstandingCount());
        check.truth("완료 뒤 새 호출에 재사용", completion.getAssignment("R").getElevator() == f.a);
        GroupElevatorSimulation position = f.run(f.group(f.one, f.three, false),
                f.request("P", 0, f.one, f.three), f.request("Q", 5, f.two, f.three));
        check.near("배차 시점 층간 실제 위치 보간", 1.5,
                position.getAssignment("Q").getCandidates().get(0).getPositionLevel(), 1e-9);
        ElevatorRunSettings zero = new ElevatorRunSettings(f.one, 0, 0, 0, 0, 0, "0초 서비스 검사");
        ElevatorGroup zeroGroup = new ElevatorGroup(f.campus, "0초", Arrays.asList(
                new ElevatorGroup.Member(f.a, zero), new ElevatorGroup.Member(f.b, zero)), "검사");
        GroupElevatorSimulation zeroSim = f.run(zeroGroup, f.request("P", 0, f.one, f.three),
                f.request("Q", 0, f.one, f.three), f.request("R", 0, f.one, f.three));
        check.near("0초 서비스 병렬 첫 하차", 8, zeroSim.getAssignment("Q").getRide().getArrivedSeconds(), 0);
        check.near("0초 서비스 초과 대기자 복귀", 24, zeroSim.getAssignment("R").getRide().getArrivedSeconds(), 0);
        check.same("0초 서비스 미탑승 중복 없음", 1, zeroSim.getAssignment("R").getRide().getDeniedBoardings());
    }

    private void informationAndParity(Assertions check) {
        Fixture f = new Fixture(2, 2);
        ElevatorGroup group = f.group(f.one, f.three, false);
        GroupElevatorSimulation first = f.run(group, f.request("P", 0, f.one, f.two));
        GroupElevatorSimulation changed = f.run(group, f.request("P", 0, f.one, f.three),
                f.request("미래", 100, f.three, f.one));
        check.truth("배차 전 목적층을 바꿔도 같은 호출은 같은 배정", first.getAssignment("P").getElevator()
                == changed.getAssignment("P").getElevator());
        check.near("목적층이 배차 비용에 섞이지 않음", first.getAssignment("P").getCandidates().get(0).getDirectTravelSeconds(),
                changed.getAssignment("P").getCandidates().get(0).getDirectTravelSeconds(), 0);
        GroupElevatorSimulation future = f.run(group, f.request("P", 0, f.one, f.two), f.request("미래", 100, f.three, f.one));
        check.near("미래 호출이 과거 완료를 바꾸지 않음", first.getAssignment("P").getRide().getArrivedSeconds(),
                future.getAssignment("P").getRide().getArrivedSeconds(), 0);
        List<ElevatorRequest> requests = new ArrayList<ElevatorRequest>();
        for (int i = 0; i < 40; i++) {
            Floor from = i % 2 == 0 ? f.one : f.three;
            Floor to = i % 3 == 0 ? f.two : (from == f.one ? f.three : f.one);
            requests.add(f.request(String.format("P%02d", i), i * 2.5, from, to));
        }
        ElevatorDemand demand = new ElevatorDemand(f.campus, requests);
        ElevatorGroup solo = new ElevatorGroup(f.campus, "한대", Arrays.asList(new ElevatorGroup.Member(f.a, f.settings(f.one))), "검사");
        SingleCarSimulation reference = new SingleCarSimulation(f.campus, f.a, f.settings(f.one), demand);
        GroupElevatorSimulation actual = new GroupElevatorSimulation(solo, demand);
        for (ElevatorRequest request : requests) {
            ElevatorRide expected = reference.getRide(request.getId()), ride = actual.getAssignment(request.getId()).getRide();
            check.near("한 호기 그룹 승차 기존 코어와 동일", expected.getBoardedSeconds(), ride.getBoardedSeconds(), 0);
            check.near("한 호기 그룹 하차 기존 코어와 동일", expected.getArrivedSeconds(), ride.getArrivedSeconds(), 0);
            check.same("한 호기 그룹 미탑승 동일", expected.getDeniedBoardings(), ride.getDeniedBoardings());
        }
    }

    private void replayAndValidation(Assertions check) throws Exception {
        final Fixture f = new Fixture(2, 3);
        List<ElevatorRequest> requests = new ArrayList<ElevatorRequest>();
        for (int i = 0; i < 36; i++) requests.add(f.request(String.format("호출%02d", i), (i / 4) * 3,
                i % 2 == 0 ? f.one : f.three, f.two));
        final GroupElevatorSimulation sim = new GroupElevatorSimulation(f.group(f.one, f.three, false), new ElevatorDemand(f.campus, requests));
        Collections.reverse(requests);
        GroupElevatorSimulation reverse = new GroupElevatorSimulation(f.group(f.one, f.three, true), new ElevatorDemand(f.campus, requests));
        for (GroupElevatorSimulation.Assignment assignment : sim.getAssignments()) {
            GroupElevatorSimulation.Assignment other = reverse.getAssignment(assignment.getCall().getRequestId());
            check.truth("수요와 호기 순서 독립", assignment.getElevator() == other.getElevator());
            check.near("역순 입력 완료 동일", assignment.getRide().getArrivedSeconds(), other.getRide().getArrivedSeconds(), 0);
        }
        for (double time = 0; time <= 400; time += .5) {
            int queue = 0, onboard = 0, arrived = 0, future = 0;
            for (GroupElevatorSimulation.Assignment assignment : sim.getAssignments()) {
                ElevatorRide ride = assignment.getRide();
                if (time < ride.getRequest().getRequestedSeconds()) future++;
                else if (time < ride.getBoardedSeconds()) queue++;
                else if (time < ride.getArrivedSeconds()) onboard++;
                else arrived++;
            }
            int actualQueue = 0, actualOnboard = 0, actualArrived = 0, actualFuture = 0;
            for (SingleCarSimulation car : sim.getCars().values()) {
                ElevatorCarSnapshot snapshot = car.snapshotAtSeconds(time);
                actualQueue += snapshot.getQueuedCount(); actualOnboard += snapshot.getOnboardCount();
                actualArrived += snapshot.getArrivedCount(); actualFuture += snapshot.getNotArrivedCount();
                check.truth("각 호기 정원 제한", snapshot.getOnboardCount() <= car.getElevator().getCapacity());
            }
            check.same("그룹 큐 중복 없음", queue, actualQueue); check.same("객실 중복 없음", onboard, actualOnboard);
            check.same("하차 중복 없음", arrived, actualArrived); check.same("미도착 중복 없음", future, actualFuture);
            check.same("그룹 인원 보존", 36, actualQueue + actualOnboard + actualArrived + actualFuture);
        }
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();
        final int expected = sim.getCars().get("A").snapshotAtSeconds(5).getQueuedCount();
        for (int i = 0; i < 4; i++) {
            Thread thread = new Thread(new Runnable() { public void run() {
                try {
                    for (int j = 0; j < 100; j++) {
                        sim.getCars().get("A").snapshotAtSeconds(300);
                        if (sim.getCars().get("A").snapshotAtSeconds(5).getQueuedCount() != expected)
                            throw new IllegalStateException("되감기 불일치");
                    }
                } catch (Throwable error) { failure.compareAndSet(null, error); }
            } });
            threads.add(thread); thread.start();
        }
        for (Thread thread : threads) thread.join();
        check.truth("그룹 동시 조회와 되감기", failure.get() == null);
        rejects(check, "배정 목록 불변", new Runnable() { public void run() { sim.getAssignments().clear(); } });
        rejects(check, "후보 목록 불변", new Runnable() { public void run() { sim.getAssignments().get(0).getCandidates().clear(); } });
        rejects(check, "차량 맵 불변", new Runnable() { public void run() { sim.getCars().clear(); } });
        rejects(check, "호기 중복", new Runnable() { public void run() {
            ElevatorGroup.Member member = new ElevatorGroup.Member(f.a, f.settings(f.one));
            new ElevatorGroup(f.campus, "중복", Arrays.asList(member, member), "검사");
        } });
        rejects(check, "시작 시각 불일치", new Runnable() { public void run() {
            new ElevatorGroup(f.campus, "시작", Arrays.asList(new ElevatorGroup.Member(f.a, f.settings(f.one)),
                    new ElevatorGroup.Member(f.b, new ElevatorRunSettings(f.one, 1, 1, 1, 1, 1, "검사"))), "검사");
        } });
        final Elevator limited = new Elevator("일부층", Arrays.asList(f.one, f.two), 1, 1, 4, 30, 8, "검사");
        f.campus.addElevator(limited);
        rejects(check, "상이한 정차층을 같은 그룹으로 추정 금지", new Runnable() { public void run() {
            new ElevatorGroup(f.campus, "범위", Arrays.asList(new ElevatorGroup.Member(f.a, f.settings(f.one)),
                    new ElevatorGroup.Member(limited, f.settings(f.one))), "검사");
        } });
        final ElevatorGroup selected = new ElevatorGroup(f.campus, "부분", List.<ElevatorGroup.Member>of(
                new ElevatorGroup.Member(limited, f.settings(f.one))), "검사");
        rejects(check, "그룹 밖 목적층 거부", new Runnable() { public void run() {
            f.run(selected, f.request("밖", 0, f.one, f.three));
        } });
        check.same("빈 수요 정상", 0, f.run(f.group(f.one, f.three, false)).getAssignments().size());
        rejects(check, "알 수 없는 요청", new Runnable() { public void run() { sim.getAssignment("없음"); } });
    }

    private static void rejects(Assertions check, String name, Runnable action) {
        boolean rejected = false;
        try { action.run(); } catch (IllegalArgumentException expected) { rejected = true; }
        catch (UnsupportedOperationException expected) { rejected = true; }
        check.truth(name, rejected);
    }
}
