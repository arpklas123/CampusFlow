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
import campusflow.simulation.elevator.ElevatorGroup;
import campusflow.simulation.elevator.ElevatorRunSettings;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 학생 세 명의 다호기 연쇄를 실행하는 합성 예시. 운영 데이터는 변경하지 않는다. */
public final class CampusGroupElevatorDemo {
    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8.name());
        Campus campus = new Campus();
        Building building = new Building("가상", "가상다호기관", PlaceKind.LECTURE, 0, 0);
        campus.addBuilding(building);
        Floor entrance = new Floor("입구", building, "B1", 0, 1);
        Floor one = new Floor("1층", building, "1", 100, 1);
        Floor three = new Floor("3층", building, "3", 100, 1);
        Floor room = new Floor("강의실", building, "4", 100, 1);
        campus.addFloor(entrance); campus.addFloor(one); campus.addFloor(three); campus.addFloor(room);
        Elevator a = new Elevator("A", Arrays.asList(one, three), 1, 1, 4, 30, 8, "합성 사양");
        Elevator b = new Elevator("B", Arrays.asList(one, three), 1, 1, 4, 30, 8, "합성 사양");
        campus.addElevator(a); campus.addElevator(b);
        Link approach = new Link(LinkType.WALK, entrance, one, 2, 0);
        Link corridor = new Link(LinkType.WALK, three, room, 3, 0);
        campus.addLink(approach); campus.addLink(corridor);
        Link planned = campus.findLink(one, three, LinkType.ELEVATOR);
        List<CampusJourneyPlan> plans = new ArrayList<CampusJourneyPlan>();
        for (String id : new String[] { "A", "B", "C" }) {
            Student student = new Student(id, "학생", "", 1, entrance, 1);
            Schedule first = new Schedule("월", 0, 1, room, "", "첫 수업");
            Schedule second = new Schedule("월", 1, 2, entrance, "", "다음 수업");
            student.getTimeTable().add(first); student.getTimeTable().add(second);
            plans.add(new CampusJourneyPlan(student, "월", Arrays.asList(
                    new CampusJourneyPlan.Visit(first, 0, Arrays.asList(approach, planned, corridor)),
                    new CampusJourneyPlan.Visit(second, 60, Arrays.asList(corridor, planned, approach)))));
        }
        ElevatorRunSettings settings = new ElevatorRunSettings(one, 0, 1, 1, 1, 1, "합성 예시 각 서비스 1초");
        ElevatorGroup group = new ElevatorGroup(campus, "가상그룹", Arrays.asList(
                new ElevatorGroup.Member(a, settings), new ElevatorGroup.Member(b, settings)), "합성 공동 승강장 가정");
        CampusElevatorSimulation simulation = new CampusElevatorSimulation(group, "월", plans);
        out.println("합성 다호기 시간축 · 현장 미검증 · 승객별 가상 배정 · Main/GUI 미연결");
        out.println("학생,수업,실제 출발 초,실제 도착 초,실제 호기");
        for (String id : simulation.getJourneys().keySet()) {
            for (CampusElevatorSimulation.Journey journey : simulation.getJourneys().get(id)) {
                String car = "";
                for (CampusElevatorSimulation.Step step : journey.getSteps()) {
                    if (step.getLink() instanceof ElevatorLink) car = ((ElevatorLink) step.getLink()).getElevator().getId();
                }
                out.println(id + "," + journey.getSchedule().getSubject() + "," + journey.getDepartureSeconds()
                        + "," + journey.getArrivalSeconds() + "," + car);
            }
        }
    }
}
