package campusflow.test;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.Floor;
import campusflow.model.PlaceKind;
import campusflow.simulation.elevator.ElevatorDemand;
import campusflow.simulation.elevator.ElevatorGroup;
import campusflow.simulation.elevator.ElevatorRequest;
import campusflow.simulation.elevator.ElevatorRunSettings;
import campusflow.simulation.elevator.GroupElevatorSimulation;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** 학교 원본·운영 CSV를 건드리지 않는 합성 그룹 예시. */
public final class ElevatorGroupDemo {
    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8.name());
        Campus campus = new Campus();
        Building building = new Building("가상", "가상그룹관", PlaceKind.LECTURE, 0, 0);
        campus.addBuilding(building);
        Floor one = new Floor("가상-1F", building, "1", 100, 1);
        Floor two = new Floor("가상-2F", building, "2", 100, 1);
        Floor three = new Floor("가상-3F", building, "3", 100, 1);
        campus.addFloor(one); campus.addFloor(two); campus.addFloor(three);
        Elevator a = new Elevator("A", Arrays.asList(one, two, three), 1, 1, 4, 30, 8, "합성 사양");
        Elevator b = new Elevator("B", Arrays.asList(one, two, three), 1, 1, 4, 30, 8, "합성 사양");
        campus.addElevator(a); campus.addElevator(b);
        ElevatorRunSettings settings = new ElevatorRunSettings(one, 0, 1, 1, 1, 1, "합성 예시: 각 서비스 1초");
        ElevatorGroup group = new ElevatorGroup(campus, "가상공동승강장", Arrays.asList(
                new ElevatorGroup.Member(a, settings), new ElevatorGroup.Member(b, settings)), "예시에서만 공동 승강장 가정");
        GroupElevatorSimulation simulation = new GroupElevatorSimulation(group, new ElevatorDemand(campus, Arrays.asList(
                new ElevatorRequest("P", 0, one, three), new ElevatorRequest("Q", 0, one, three),
                new ElevatorRequest("R", 0, one, three))));
        out.println("가상 배차 기준: 미완료 요청/정원 → 직접 주행 시간 → 호기 ID");
        out.println("현장 미검증 · 승객별 배정 · 재배정/버튼 통합/캠퍼스 다호기/GUI 미연결");
        out.println("요청,배정 호기,승차 초,하차 초,미탑승 횟수");
        for (GroupElevatorSimulation.Assignment assignment : simulation.getAssignments()) {
            out.println(assignment.getCall().getRequestId() + "," + assignment.getElevator().getId() + ","
                    + assignment.getRide().getBoardedSeconds() + "," + assignment.getRide().getArrivedSeconds()
                    + "," + assignment.getRide().getDeniedBoardings());
            for (GroupElevatorSimulation.Candidate candidate : assignment.getCandidates()) {
                out.println("  후보 " + candidate.getElevator().getId() + ": 미완료 " + candidate.getOutstandingCount()
                        + "/정원 " + candidate.getElevator().getCapacity() + ", 직접 주행 " + candidate.getDirectTravelSeconds() + "초");
            }
        }
    }
}
