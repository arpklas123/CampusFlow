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
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** 명시적으로 실행하는 3층·정원 2명 가상 예시. 학교 운영 데이터가 아니다. */
public final class SingleCarElevatorDemo {
    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8.name());
        Campus campus = new Campus();
        Building building = new Building("DEMO", "가상관", PlaceKind.LECTURE, 0, 0);
        campus.addBuilding(building);
        Floor one = new Floor("가상관-1F", building, "1", 0, 0);
        Floor two = new Floor("가상관-2F", building, "2", 0, 0);
        Floor three = new Floor("가상관-3F", building, "3", 0, 0);
        campus.addFloor(one); campus.addFloor(two); campus.addFloor(three);
        Elevator elevator = new Elevator("예시호기", Arrays.asList(one, two, three), 2, 1, 4, 30, 8, "예시 사양·실측 아님");
        campus.addElevator(elevator);
        ElevatorRunSettings settings = new ElevatorRunSettings(one, 0, 1, 1, 1, 1, "예시 전용 문/승하차 각 1초");
        ElevatorDemand demand = new ElevatorDemand(campus, Arrays.asList(
                new ElevatorRequest("A", 0, one, three), new ElevatorRequest("B", 0, one, two),
                new ElevatorRequest("C", 0, one, three)));
        SingleCarSimulation simulation = new SingleCarSimulation(campus, elevator, settings, demand);
        out.println("단일 호기 가상 예시: 3층, 정원 2명, 3명 동시 도착. 학교 데이터/실측값 아님.");
        out.println("예시 시각은 0초부터. 주행은 층당 4초, 문 열림/닫힘·1인 승하차 각각 1초.");
        out.println("고정 평균 대기 30초·문/승하차 합계 8초는 운행 대기에 더하지 않음.");
        out.println("요청,승차시작_초,하차완료_초,대기_초,만원미탑승_횟수");
        for (ElevatorRide ride : simulation.getRides()) {
            out.println(ride.getRequest().getId() + "," + ride.getBoardedSeconds() + "," + ride.getArrivedSeconds()
                    + "," + ride.getWaitingSeconds() + "," + ride.getDeniedBoardings());
        }
        out.println("시각_초,상태,방향,대기_명,객실_명,도착_명");
        for (double time : new double[] {0, 1, 2, 5, 10, 17, 27, 39, 40}) {
            ElevatorCarSnapshot snapshot = simulation.snapshotAtSeconds(time);
            out.println(time + "," + phase(snapshot.getPhase()) + "," + direction(snapshot.getDirection()) + ","
                    + snapshot.getQueuedCount() + "," + snapshot.getOnboardCount() + "," + snapshot.getArrivedCount());
        }
    }

    private static String phase(ElevatorCarSnapshot.Phase phase) {
        switch (phase) {
            case IDLE: return "유휴";
            case MOVING: return "이동";
            case OPENING: return "문 열림 중";
            case UNLOADING: return "하차 중";
            case BOARDING: return "승차 중";
            case CLOSING: return "문 닫힘 중";
            default: throw new IllegalArgumentException("알 수 없는 호기 상태입니다.");
        }
    }

    private static String direction(ElevatorCarSnapshot.Direction direction) {
        switch (direction) {
            case IDLE: return "정지";
            case UP: return "상행";
            case DOWN: return "하행";
            default: throw new IllegalArgumentException("알 수 없는 호기 방향입니다.");
        }
    }
}
