package campusflow.test;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.Floor;
import campusflow.model.PlaceKind;
import campusflow.simulation.elevator.ElevatorCarSnapshot;
import campusflow.simulation.elevator.ElevatorDemand;
import campusflow.simulation.elevator.ElevatorRequest;
import campusflow.simulation.elevator.ElevatorRide;
import campusflow.simulation.elevator.ElevatorRunSettings;
import campusflow.simulation.elevator.SingleCarSimulation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/** 가상 시간·정원은 검사 전용이며 운영 기본값이 아니다. */
public final class SingleCarElevatorTest implements TestSuite {
    public String getName() { return "단일 호기 운행·정원·미탑승·읽기 전용 조회"; }

    public void run(Assertions check) throws Exception {
        capacityAndBoundaries(check);
        callsWhileMoving(check);
        closingAndZeroTimes(check);
        validation(check);
        replayAndConservation(check);
    }

    private static final class Fixture {
        final Campus campus = new Campus();
        final Building building = new Building("S", "단일관", PlaceKind.LECTURE, 0, 0);
        final Floor basement = new Floor("단일관-B1F", building, "B1", 100, 1);
        final Floor one = new Floor("단일관-1F", building, "1", 100, 1);
        final Floor two = new Floor("단일관-2F", building, "2", 100, 1);
        final Floor three = new Floor("단일관-3F", building, "3", 100, 1);
        final Elevator elevator;
        Fixture(int capacity) {
            campus.addBuilding(building);
            campus.addFloor(basement); campus.addFloor(one); campus.addFloor(two); campus.addFloor(three);
            elevator = new Elevator("시험단일", Arrays.asList(three, one, basement, two),
                    capacity, 1, 4, 30, 8, "검사 전용 등록 사양");
            campus.addElevator(elevator);
        }
        ElevatorRequest request(String id, double time, Floor from, Floor to) {
            return new ElevatorRequest(id, time, from, to);
        }
        ElevatorRunSettings settings(Floor initial) {
            return new ElevatorRunSettings(initial, 0, 1, 1, 1, 1, "검사 전용 시간 가정");
        }
        SingleCarSimulation run(ElevatorRunSettings settings, ElevatorRequest... requests) {
            return new SingleCarSimulation(campus, elevator, settings, new ElevatorDemand(campus, Arrays.asList(requests)));
        }
    }

    private void capacityAndBoundaries(Assertions check) {
        Fixture f = new Fixture(2);
        SingleCarSimulation sim = f.run(f.settings(f.one),
                f.request("A", 0, f.one, f.three), f.request("B", 0, f.one, f.two), f.request("C", 0, f.one, f.three));
        check.near("A 승차는 문 열림 뒤", 1, sim.getRide("A").getBoardedSeconds(), 1e-9);
        check.near("한 명씩 승차", 2, sim.getRide("B").getBoardedSeconds(), 1e-9);
        check.near("중간 목적층 하차 완료", 10, sim.getRide("B").getArrivedSeconds(), 1e-9);
        check.near("중간 정차 시간 반영", 17, sim.getRide("A").getArrivedSeconds(), 1e-9);
        check.near("만원 대기자는 돌아온 뒤 승차", 27, sim.getRide("C").getBoardedSeconds(), 1e-9);
        check.near("대기자 최종 도착", 39, sim.getRide("C").getArrivedSeconds(), 1e-9);
        check.same("같은 출발에서 미탑승 중복 집계 없음", 1, sim.getRide("C").getDeniedBoardings());
        check.near("완료는 마지막 문 닫힘까지", 40, sim.getEndSeconds(), 1e-9);
        ElevatorCarSnapshot before = sim.snapshotAtSeconds(.999);
        check.same("승차 직전 모두 승강장", 3, before.getQueuedCount());
        check.same("승차 정각 객실 집계", 1, sim.snapshotAtSeconds(1).getOnboardCount());
        check.same("정원까지 탑승", 2, sim.snapshotAtSeconds(2).getOnboardCount());
        check.same("미탑승자는 승강장에 남음", 1, sim.snapshotAtSeconds(2).getQueuedCount());
        ElevatorCarSnapshot moving = sim.snapshotAtSeconds(5);
        check.truth("이동 중 현재 정차층 없음", moving.getFloor() == null && moving.getTargetFloor() == f.two);
        check.near("층 사이 연속 위치", 1.25, moving.getPositionLevel(), 1e-9);
        check.truth("이동 상태 표시", moving.getPhase() == ElevatorCarSnapshot.Phase.MOVING);
        check.same("하차 직전 객실에 포함", 2, sim.snapshotAtSeconds(9.999).getOnboardCount());
        check.same("하차 정각 도착 집계", 1, sim.snapshotAtSeconds(10).getArrivedCount());
        check.same("하차 정각 객실 반환", 1, sim.snapshotAtSeconds(10).getOnboardCount());
        check.truth("종료 뒤 마지막 층에서 유휴", sim.snapshotAtSeconds(100).getFloor() == f.three
                && sim.snapshotAtSeconds(100).getPhase() == ElevatorCarSnapshot.Phase.IDLE);
        check.near("고정 평균 대기 30초를 재가산하지 않음", 1, sim.getRide("A").getWaitingSeconds(), 1e-9);
        check.near("실제 도착보다 이른 후속 요청 금지", 42, sim.getRide("C").earliestNextRequestSeconds(10, 3), 1e-9);
        check.near("후속 계획 시각도 보존", 60, sim.getRide("C").earliestNextRequestSeconds(60, 3), 1e-9);
    }

    private void callsWhileMoving(Assertions check) {
        Fixture f = new Fixture(2);
        SingleCarSimulation same = f.run(f.settings(f.one),
                f.request("A", 0, f.one, f.three), f.request("B", 5, f.two, f.three));
        check.near("이동 중 발생한 같은 방향 호출에 정차", 8, same.getRide("B").getBoardedSeconds(), 1e-9);
        check.near("새 중간 정차가 기존 승객 도착을 지연", 16, same.getRide("A").getArrivedSeconds(), 1e-9);
        SingleCarSimulation opposite = f.run(f.settings(f.one),
                f.request("A", 0, f.one, f.three), f.request("B", 5, f.two, f.one));
        check.near("반대 방향 호출은 기존 상행 승객 뒤 처리", 13, opposite.getRide("A").getArrivedSeconds(), 1e-9);
        check.near("반대 방향 승객을 잘못 태우지 않음", 19, opposite.getRide("B").getBoardedSeconds(), 1e-9);
        check.truth("반전 후 하행 운행", opposite.snapshotAtSeconds(22).getDirection() == ElevatorCarSnapshot.Direction.DOWN);
        SingleCarSimulation pickup = f.run(f.settings(f.three), f.request("P", 0, f.one, f.two));
        check.near("초기층에서 호출층으로 이동 후 승차", 9, pickup.getRide("P").getBoardedSeconds(), 1e-9);
        SingleCarSimulation destinationOne = f.run(f.settings(f.one), f.request("P", 0, f.three, f.one));
        SingleCarSimulation destinationTwo = f.run(f.settings(f.one), f.request("P", 0, f.three, f.two));
        check.near("같은 호출의 미탑승 목적층으로 픽업을 바꾸지 않음", destinationOne.getRide("P").getBoardedSeconds(),
                destinationTwo.getRide("P").getBoardedSeconds(), 0);
        SingleCarSimulation future = f.run(f.settings(f.one),
                f.request("A", 0, f.one, f.two), f.request("B", 100, f.three, f.one));
        check.near("미래 호출이 앞선 승객의 운행을 바꾸지 않음", 9, future.getRide("A").getArrivedSeconds(), 1e-9);
        check.truth("미래 요청층으로 미리 주차하지 않음", future.snapshotAtSeconds(50).getFloor() == f.two
                && future.snapshotAtSeconds(50).getPhase() == ElevatorCarSnapshot.Phase.IDLE);
        Fixture full = new Fixture(1);
        SingleCarSimulation bypass = full.run(full.settings(full.one),
                full.request("A", 0, full.one, full.three), full.request("B", 2, full.two, full.three));
        check.same("만원 통과 시 미탑승 기록", 1, bypass.getRide("B").getDeniedBoardings());
        check.near("만원 통과 후 다음 기회 승차", 19, bypass.getRide("B").getBoardedSeconds(), 1e-9);
        SingleCarSimulation exchange = full.run(full.settings(full.one),
                full.request("A", 0, full.one, full.two), full.request("B", 0, full.two, full.three));
        check.near("하차로 생긴 자리에 같은 정차에서 승차", 9, exchange.getRide("B").getBoardedSeconds(), 1e-9);
        check.same("하차 뒤 정상 승차를 만원 미탑승으로 세지 않음", 0, exchange.getRide("B").getDeniedBoardings());
        SingleCarSimulation exactFloor = f.run(f.settings(f.one),
                f.request("A", 0, f.one, f.three), f.request("B", 7, f.two, f.three));
        check.near("층 경계 도착과 같은 시각의 호출 반영", 8, exactFloor.getRide("B").getBoardedSeconds(), 1e-9);
        SingleCarSimulation afterFloor = f.run(f.settings(f.one),
                f.request("A", 0, f.one, f.three), f.request("B", 7.25, f.two, f.three));
        check.near("이미 지난 층의 호출로 진행 중 구간을 되돌리지 않음", 19, afterFloor.getRide("B").getBoardedSeconds(), 1e-9);
        SingleCarSimulation basement = f.run(f.settings(f.basement), f.request("지하", 0, f.basement, f.one));
        check.near("B1에서 1층은 한 층 주행", 9, basement.getRide("지하").getArrivedSeconds(), 1e-9);
    }

    private void closingAndZeroTimes(Assertions check) {
        Fixture f = new Fixture(2);
        SingleCarSimulation late = f.run(f.settings(f.one),
                f.request("A", 0, f.one, f.three), f.request("B", 2.5, f.one, f.three));
        check.near("문 닫힘 시작 뒤 도착자는 다음 기회", 23, late.getRide("B").getBoardedSeconds(), 1e-9);
        SingleCarSimulation boundary = f.run(f.settings(f.one),
                f.request("A", 0, f.one, f.three), f.request("B", 2, f.one, f.three));
        check.near("동시 승차 완료 시각의 신규 도착을 먼저 반영", 2, boundary.getRide("B").getBoardedSeconds(), 1e-9);
        Fixture single = new Fixture(1);
        ElevatorRunSettings instant = new ElevatorRunSettings(single.one, 0, 0, 0, 0, 0, "검사 전용 0초 서비스");
        SingleCarSimulation zero = single.run(instant,
                single.request("A", 0, single.one, single.two), single.request("B", 0, single.one, single.two));
        check.near("0초 서비스 첫 도착", 4, zero.getRide("A").getArrivedSeconds(), 1e-9);
        check.near("0초 서비스도 정원을 지키며 재방문", 8, zero.getRide("B").getBoardedSeconds(), 1e-9);
        check.near("0초 서비스 유한 종료", 12, zero.getEndSeconds(), 1e-9);
        check.same("0초 경계에서 중복 위치 없음", 1, zero.snapshotAtSeconds(0).getOnboardCount());
        SingleCarSimulation empty = f.run(new ElevatorRunSettings(f.two, 100, 1, 1, 1, 1, "빈 시나리오"));
        check.near("빈 수요는 시작 시각에 종료", 100, empty.getEndSeconds(), 0);
        check.truth("시작 전 조회는 초기층 유휴", empty.snapshotAtSeconds(0).getFloor() == f.two
                && empty.snapshotAtSeconds(0).getDirection() == ElevatorCarSnapshot.Direction.IDLE);
        SingleCarSimulation futureStart = f.run(new ElevatorRunSettings(f.one, 100, 1, 1, 1, 1, "미래 시작 검사"),
                f.request("A", 100, f.one, f.two));
        check.truth("첫 사건이 시작 정각이어도 이전 시각은 유휴", futureStart.snapshotAtSeconds(99).getPhase() == ElevatorCarSnapshot.Phase.IDLE
                && futureStart.snapshotAtSeconds(99).getNotArrivedCount() == 1);
    }

    private void validation(Assertions check) {
        Fixture f = new Fixture(2);
        for (double invalid : new double[] {Double.NaN, Double.POSITIVE_INFINITY, -1}) {
            try { new ElevatorRunSettings(f.one, 0, invalid, 0, 0, 0, "검사"); check.fail("잘못된 문 시간 허용"); }
            catch (IllegalArgumentException expected) { check.truth("잘못된 문 시간 거부", true); }
        }
        try { new ElevatorRunSettings(f.one, 0, 0, 0, 0, 0, ""); check.fail("근거 누락 허용"); }
        catch (IllegalArgumentException expected) { check.truth("운행 가정 근거 필수", true); }
        try { f.run(new ElevatorRunSettings(f.one, 10, 1, 1, 1, 1, "검사"), f.request("A", 9, f.one, f.two)); check.fail("시작 전 도착 허용"); }
        catch (IllegalArgumentException expected) { check.truth("시작 전 요청 거부", true); }
        Floor foreign = new Floor(f.one.getId(), f.building, "1", 100, 1);
        try { f.run(f.settings(foreign)); check.fail("미등록 초기층 허용"); }
        catch (IllegalArgumentException expected) { check.truth("초기층 객체 동일성 검증", true); }
        SingleCarSimulation sim = f.run(f.settings(f.one), f.request("A", 0, f.one, f.two));
        for (double invalid : new double[] {Double.NaN, Double.POSITIVE_INFINITY, -1}) {
            try { sim.snapshotAtSeconds(invalid); check.fail("잘못된 조회 시각 허용"); }
            catch (IllegalArgumentException expected) { check.truth("잘못된 조회 시각 거부", true); }
        }
        try { sim.getRides().clear(); check.fail("운행 결과 목록 수정 허용"); }
        catch (UnsupportedOperationException expected) { check.truth("운행 결과 목록 읽기 전용", true); }
        try { sim.getRide("없음"); check.fail("없는 요청 조회 허용"); }
        catch (IllegalArgumentException expected) { check.truth("없는 요청 조회 안내", true); }
        try { sim.getRide("A").earliestNextRequestSeconds(0, Double.NaN); check.fail("잘못된 후속 이동 시간 허용"); }
        catch (IllegalArgumentException expected) { check.truth("후속 이동 시간 검증", true); }
        try { f.run(new ElevatorRunSettings(f.one, Double.MAX_VALUE, 1, 0, 0, 0, "범위 검사"),
                f.request("A", Double.MAX_VALUE, f.one, f.two)); check.fail("표현 불가 양수 시간 증가 허용"); }
        catch (IllegalArgumentException expected) { check.truth("시간 증가가 사라지는 입력 거부", true); }
        Elevator instantCar = new Elevator("표현불가", Arrays.asList(f.one, f.two), 2,
                Double.MAX_VALUE, Double.MIN_VALUE, 0, 0, "검사 전용 극단 사양");
        f.campus.addElevator(instantCar);
        try { new SingleCarSimulation(f.campus, instantCar, f.settings(f.one),
                new ElevatorDemand(f.campus, Collections.singletonList(f.request("A", 0, f.one, f.two))));
            check.fail("0으로 손실된 양수 주행 시간 허용"); }
        catch (IllegalArgumentException expected) { check.truth("표현 불가 주행 시간 거부", true); }
        Floor four = new Floor("단일관-4F", f.building, "4", 100, 1);
        f.campus.addFloor(four);
        f.campus.addElevator(new Elevator("다른호기", Arrays.asList(f.one, four), 2, 1, 4, 0, 0, "검사"));
        try { f.run(f.settings(f.one), f.request("서비스", 0, f.one, four)); check.fail("다른 호기만 정차하는 층 요청 허용"); }
        catch (IllegalArgumentException expected) { check.truth("선택한 단일 호기의 정차 범위 검증", true); }
    }

    private void replayAndConservation(final Assertions check) throws Exception {
        Fixture f = new Fixture(3);
        List<ElevatorRequest> input = new ArrayList<ElevatorRequest>();
        Floor[] floors = { f.one, f.two, f.three };
        for (int i = 0; i < 40; i++) {
            input.add(f.request(String.format("P%03d", i), i * .25,
                    floors[i % 3], floors[(i + 1 + i % 2) % 3]));
        }
        final SingleCarSimulation sim = new SingleCarSimulation(f.campus, f.elevator, f.settings(f.one), new ElevatorDemand(f.campus, input));
        Collections.reverse(input);
        SingleCarSimulation reversed = new SingleCarSimulation(f.campus, f.elevator, f.settings(f.one), new ElevatorDemand(f.campus, input));
        for (ElevatorRide ride : sim.getRides()) {
            ElevatorRide other = reversed.getRide(ride.getRequest().getId());
            check.near("요청 입력 순서와 무관한 승차 시각", ride.getBoardedSeconds(), other.getBoardedSeconds(), 0);
            check.near("요청 입력 순서와 무관한 도착 시각", ride.getArrivedSeconds(), other.getArrivedSeconds(), 0);
            check.truth("요청·승차·도착 시간 순서", ride.getRequest().getRequestedSeconds() <= ride.getBoardedSeconds()
                    && ride.getBoardedSeconds() <= ride.getArrivedSeconds());
        }
        for (double time = 0; time <= sim.getEndSeconds() + 1; time += .25) {
            ElevatorCarSnapshot snapshot = sim.snapshotAtSeconds(time);
            check.same("모든 상태 인원 보존", input.size(), snapshot.getNotArrivedCount() + snapshot.getQueuedCount()
                    + snapshot.getOnboardCount() + snapshot.getArrivedCount());
            check.truth("객실 정원·음수 집계 방지", snapshot.getOnboardCount() >= 0 && snapshot.getOnboardCount() <= 3
                    && snapshot.getQueuedCount() >= 0 && snapshot.getNotArrivedCount() >= 0 && snapshot.getArrivedCount() >= 0);
        }
        final String expected = signature(sim.snapshotAtSeconds(5));
        sim.snapshotAtSeconds(sim.getEndSeconds() + 1);
        check.same("되감기 동일", expected, signature(sim.snapshotAtSeconds(5)));
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        final CountDownLatch done = new CountDownLatch(4);
        for (int i = 0; i < 4; i++) {
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        for (int j = 0; j < 200; j++) {
                            sim.snapshotAtSeconds(j);
                            if (!expected.equals(signature(sim.snapshotAtSeconds(5)))) throw new IllegalStateException("동시 조회 불일치");
                        }
                    } catch (Throwable error) { failure.compareAndSet(null, error); }
                    finally { done.countDown(); }
                }
            }).start();
        }
        check.truth("동시 조회 종료", done.await(10, java.util.concurrent.TimeUnit.SECONDS));
        check.truth("동시 조회 동일", failure.get() == null);
    }

    private static String signature(ElevatorCarSnapshot snapshot) {
        return snapshot.getPhase() + ":" + snapshot.getDirection() + ":" + snapshot.getPositionLevel()
                + ":" + snapshot.getQueuedCount() + ":" + snapshot.getOnboardCount() + ":" + snapshot.getArrivedCount();
    }
}
