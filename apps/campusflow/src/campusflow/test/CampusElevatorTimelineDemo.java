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
import java.util.Arrays;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/** 원본 데이터·기존 앱을 바꾸지 않는 명시적 합성 시간축 예시. */
public final class CampusElevatorTimelineDemo {
    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8.name());
        Campus campus = new Campus();
        Building building = new Building("가상", "가상관", PlaceKind.LECTURE, 0, 0);
        campus.addBuilding(building);
        Floor entrance = new Floor("입구", building, "B1", 0, 1);
        Floor one = new Floor("1층", building, "1", 100, 1);
        Floor three = new Floor("3층", building, "3", 100, 1);
        Floor room = new Floor("강의실", building, "4", 100, 1);
        campus.addFloor(entrance); campus.addFloor(one); campus.addFloor(three); campus.addFloor(room);
        Elevator elevator = new Elevator("가상호기", Arrays.asList(one, three), 1, 1, 4, 30, 8, "합성 예시");
        campus.addElevator(elevator);
        Link approach = new Link(LinkType.WALK, entrance, one, 2, 0);
        Link corridor = new Link(LinkType.WALK, three, room, 3, 0);
        campus.addLink(approach); campus.addLink(corridor);
        Link carLink = campus.findLink(one, three, LinkType.ELEVATOR);
        Student student = new Student("가상학생", "가상학생", "", 1, entrance, 1);
        Schedule first = new Schedule("월", 0, 1, room, "", "첫 수업");
        Schedule second = new Schedule("월", 1, 2, entrance, "", "다음 수업");
        student.getTimeTable().add(first); student.getTimeTable().add(second);
        CampusJourneyPlan plan = new CampusJourneyPlan(student, "월", Arrays.asList(
                new CampusJourneyPlan.Visit(first, 0, Arrays.asList(approach, carLink, corridor)),
                new CampusJourneyPlan.Visit(second, 10, Arrays.asList(corridor, carLink, approach))));
        CampusElevatorSimulation simulation = new CampusElevatorSimulation(campus, elevator,
                new ElevatorRunSettings(one, 0, 1, 1, 1, 1, "합성 예시: 각 서비스 1초"), "월", Arrays.asList(plan));
        out.println("가상 시나리오 · 현장 미검증 · 자정 기준 초 · 기존 평균 대기/GUI에 미적용");
        out.println("수업,실제 출발,실제 도착,지각 초");
        for (CampusElevatorSimulation.Journey journey : simulation.getJourneys().get("가상학생")) {
            out.println(journey.getSchedule().getSubject() + "," + journey.getDepartureSeconds()
                    + "," + journey.getArrivalSeconds() + "," + journey.getLatenessSeconds());
            for (CampusElevatorSimulation.Step step : journey.getSteps()) {
                out.println("  " + (step.getRide() == null ? "보행" : "승강기") + ","
                        + step.getRequestedSeconds() + "," + step.getEnteredSeconds() + "," + step.getExitedSeconds());
            }
        }
    }
}
