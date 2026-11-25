package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.ElevatorLoader;
import campusflow.io.WalkScenarioLoader;
import campusflow.model.Campus;
import campusflow.model.Days;
import campusflow.model.Elevator;
import campusflow.model.ElevatorLink;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationEngine;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** #115의 현재 평균 대기 모델 진단용. 기본 TestRunner의 성공/실패 검사와 구분한다. */
public final class ElevatorRoutingReproduction {
    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8.name());
        File original = new File(ElevatorLoader.DEFAULT_FILE);
        List<String> lines = Files.readAllLines(original.toPath(), StandardCharsets.UTF_8);
        int first = row(lines, "5018-088"), second = row(lines, "5018-089");
        Path swapped = Files.createTempFile("campus-elevator-order-", ".csv");
        try {
            out.println("#115 현재 평균 대기 모델 재현 — 운영 파일 변경 없음");
            report(out, original, true);
            Collections.swap(lines, first, second);
            Files.write(swapped, lines, StandardCharsets.UTF_8);
            out.println("보건 두 호기의 행 순서만 교환한 임시 설정:");
            report(out, swapped.toFile(), false);
            out.println("위 수치는 현재 모델의 계획 구간 건수와 월 09:27 순간 수요다. 실제 객실 인원·고유 이용자 수가 아니다.");
            out.println("일부 호기가 0이라고 진단 명령 자체가 실패하지는 않는다. 호기 배분 개선 완료를 뜻하지 않는다.");
        } finally {
            Files.deleteIfExists(swapped);
        }
    }

    private static int row(List<String> lines, String id) {
        for (int i = 0; i < lines.size(); i++) if (lines.get(i).startsWith(id + ",")) return i;
        throw new IllegalArgumentException("재현에 필요한 기본 호기가 없습니다: " + id);
    }

    private static void report(PrintStream out, File configuration, boolean all) throws Exception {
        DataLoader.CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        Campus campus = data.getCampus();
        new ElevatorLoader().load(configuration, campus);
        SimulationEngine engine = new SimulationEngine(campus, data.getStudents(),
                new WalkScenarioLoader().load(new File(WalkScenarioLoader.DEFAULT_FILE), campus));
        Map<Elevator, Integer> segments = new LinkedHashMap<Elevator, Integer>();
        for (Elevator elevator : campus.getElevators()) segments.put(elevator, 0);
        for (Student student : data.getStudents()) {
            for (String day : Days.all()) {
                Floor origin = student.getStartFloor();
                for (Schedule schedule : student.getTimeTable().getSchedules()) {
                    if (!day.equals(schedule.getDay())) continue;
                    for (Link link : engine.getRouteFinder(student.getWalkingSpeed()).findLinks(origin, schedule.getFloor())) {
                        if (link instanceof ElevatorLink) {
                            Elevator elevator = ((ElevatorLink) link).getElevator();
                            segments.put(elevator, segments.get(elevator) + 1);
                        }
                    }
                    origin = schedule.getFloor();
                }
            }
        }
        Occupancy occupancy = engine.snapshotAt("월", 9 * 60 + 27).getOccupancy();
        out.println("건물,호기,주간_계획_승강기구간,월0927_수요,월0927_승강장대기");
        for (Elevator elevator : campus.getElevators()) {
            if (!all && !"보건".equals(elevator.getBuilding().getName())) continue;
            out.println(elevator.getBuilding().getName() + "," + elevator.getId() + ","
                    + segments.get(elevator) + "," + occupancy.getElevatorDemand(elevator)
                    + "," + occupancy.getElevatorQueued(elevator));
        }
    }
}
