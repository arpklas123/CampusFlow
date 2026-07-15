package campusflow.simulation;

import campusflow.algorithm.RouteFinder;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Path;
import campusflow.model.Schedule;
import campusflow.model.Student;

import java.util.List;

public class SimulationEngine {
    public static final String[] WEEK_DAYS = {"월", "화", "수", "목", "금"};
    private static final int CLASS_PREPARE_MINUTES = 15;
    private static final int DAY_START_MINUTES = Schedule.parseTime("09:00");
    private static final int DAY_END_MINUTES = Schedule.parseTime("18:00");

    private final Campus campus;
    private final List<Student> students;
    private final RouteFinder routeFinder;
    private final CongestionAnalyzer congestionAnalyzer;
    private int currentDayIndex = 0;
    private int currentTimeMinutes = Schedule.parseTime("09:00");

    public SimulationEngine(Campus campus, List<Student> students) {
        this.campus = campus;
        this.students = students;
        this.routeFinder = new RouteFinder(campus);
        this.congestionAnalyzer = new CongestionAnalyzer();
    }

    public SimulationResult simulateAt(int timeMinutes) {
        return simulateAt(getCurrentDay(), timeMinutes);
    }

    public SimulationResult simulateAt(String day, int timeMinutes) {
        currentTimeMinutes = timeMinutes;
        campus.resetPeople();
        SimulationResult result = new SimulationResult(timeMinutes);

        for (Student student : students) {
            Schedule activeSchedule = student.getTimeTable().findActiveSchedule(day, timeMinutes);
            if (activeSchedule != null) {
                Building classBuilding = campus.getBuilding(activeSchedule.getDestinationBuildingName());
                classBuilding.addPeople(1);
                student.setCurrentBuilding(classBuilding);
                result.addChangedBuilding(classBuilding);
                continue;
            }

            Schedule schedule = student.getTimeTable().findMoveSchedule(day, timeMinutes, CLASS_PREPARE_MINUTES);
            if (schedule == null) {
                student.getCurrentBuilding().addPeople(1);
                continue;
            }
            Building start = student.getCurrentBuilding();
            Building destination = campus.getBuilding(schedule.getDestinationBuildingName());
            if (destination == null) {
                student.getCurrentBuilding().addPeople(1);
                continue;
            }

            List<Building> route = routeFinder.findShortestRoute(start, destination);
            if (route.isEmpty()) {
                start.addPeople(1);
                result.addMovementLog(student.getName() + ": " + start.getName() + "에서 " + destination.getName() + "까지 경로 없음");
                continue;
            }

            if (route.size() == 1) {
                destination.addPeople(1);
                result.addChangedBuilding(destination);
                result.addMovementLog(student.getName() + ": " + schedule.getClassText() + " 대기");
            } else {
                markRoute(route, result);
                student.setCurrentBuilding(destination);
                result.addMovementLog(student.getName() + ": " + schedule.getClassText() + " 이동 - " + toRouteText(route));
            }
        }

        for (Path path : congestionAnalyzer.findBottleneckPaths(campus.getPaths())) {
            result.addBottleneckPath(path);
        }

        return result;
    }

    public SimulationResult nextStep(int minutes) {
        currentTimeMinutes += minutes;
        if (currentTimeMinutes > DAY_END_MINUTES) {
            currentTimeMinutes = DAY_START_MINUTES;
            currentDayIndex = (currentDayIndex + 1) % WEEK_DAYS.length;
        }
        return simulateAt(currentTimeMinutes);
    }

    public String getCurrentDay() {
        return WEEK_DAYS[currentDayIndex];
    }

    public int getCurrentTimeMinutes() {
        return currentTimeMinutes;
    }

    public Campus getCampus() {
        return campus;
    }

    public CongestionAnalyzer getCongestionAnalyzer() {
        return congestionAnalyzer;
    }

    public RouteFinder getRouteFinder() {
        return routeFinder;
    }

    private void markRoute(List<Building> route, SimulationResult result) {
        for (Building building : route) {
            building.addPeople(1);
            result.addChangedBuilding(building);
        }
        for (int i = 0; i < route.size() - 1; i++) {
            Path path = campus.findPath(route.get(i), route.get(i + 1));
            if (path != null) {
                path.addPeople(1);
            }
        }
    }

    private String toRouteText(List<Building> route) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < route.size(); i++) {
            if (i > 0) builder.append(" → ");
            builder.append(route.get(i).getName());
        }
        return builder.toString();
    }
}
