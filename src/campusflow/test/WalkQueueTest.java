package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.WalkScenarioLoader;
import campusflow.io.ReportGenerator;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.model.WalkScenario;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.WalkMetrics;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class WalkQueueTest implements TestSuite {
    public String getName() { return "Walk queue / scenario / conservation"; }

    private Floor floor(Campus campus, String name, int x) {
        Building building = new Building(name, name, PlaceKind.JUNCTION, x, 0);
        campus.addBuilding(building);
        Floor floor = new Floor(name, building, "1", 0, 0); campus.addFloor(floor); return floor;
    }
    private Link link(Campus campus, Floor a, Floor b, double length) {
        Link link = new Link(LinkType.WALK, a, b, length, 0); campus.addLink(link); return link;
    }
    private Student student(String id, Floor from, Floor to, Floor later) {
        Student student = new Student(id, id, "검사", 1, from, 1);
        student.getTimeTable().add(new Schedule("월", 600, 605, to, "", "첫 수업"));
        if (later != null) student.getTimeTable().add(new Schedule("월", 610, 615, later, "", "다음 수업"));
        student.getTimeTable().sort(); return student;
    }
    private WalkScenario scenario(Link link, double width, double flow) {
        Map<Link, WalkScenario.Profile> profiles = new HashMap<Link, WalkScenario.Profile>();
        profiles.put(link, new WalkScenario.Profile(width, flow, "가정 검사"));
        return new WalkScenario("검사", 1, profiles);
    }

    public void run(Assertions check) throws Exception {
        boundaryChecks(check);
        Campus campus = new Campus();
        Floor a = floor(campus, "A", 0), b = floor(campus, "B", 100);
        Floor junction = floor(campus, "J", 50), end = floor(campus, "E", 60);
        Link aj = link(campus, a, junction, 60), bj = link(campus, b, junction, 60);
        Link trunk = link(campus, junction, end, 60);
        // Aa and BB have identical hash offsets, but distinct deterministic tie-break IDs.
        Student first = student("Aa", a, end, null), second = student("BB", b, end, null);
        final SimulationEngine engine = new SimulationEngine(campus, Arrays.asList(first, second), scenario(trunk, 1, 1.0/60));
        SimulationSnapshot at592 = engine.snapshotAt("월", 592);
        check.same("합류 공용 출구 대기", 1, at592.getWalkMetrics(trunk).queued);
        check.same("합류 노드 대기 위치", 1, at592.getOccupancy().getQueuedAt(junction));
        check.same("대기를 도로 밀도에 섞지 않음", 1, at592.getOccupancy().getLinkCount(trunk));
        check.near("구간 면적 밀도", 1.0/60, at592.getWalkMetrics(trunk).density, 1e-9);
        check.same("예측 정체 상태", "예측 정체", at592.getWalkMetrics(trunk).getStatus());
        check.near("동시 유입 수요", 2, at592.getWalkMetrics(trunk).forwardDemand, 0);
        check.near("반대 방향 수요", 0, at592.getWalkMetrics(trunk).reverseDemand, 0);
        check.near("공유 처리량", 1, at592.getWalkMetrics(trunk).throughput, 0);
        check.same("대기 해소", 0, engine.snapshotAt("월", 594).getWalkMetrics(trunk).queued);
        check.same("수업 도착", 2, engine.snapshotAt("월", 600).getInClassCount());
        check.near("최근 진입자 실제 추가 지연", 60, engine.snapshotAt("월", 593).getWalkMetrics(trunk).admittedDelaySeconds, 1e-6);
        check.same("미정 구간", "미정", at592.getWalkMetrics(aj).getStatus());
        check.truth("미정 밀도", Double.isNaN(at592.getWalkMetrics(aj).density));
        SimulationEngine reversed = new SimulationEngine(campus, Arrays.asList(second, first), scenario(trunk, 1, 1.0/60));
        check.same("입력 순서와 무관한 처리", signature(at592), signature(reversed.snapshotAt("월", 592)));
        SimulationEngine unlimited = new SimulationEngine(campus, Arrays.asList(first, second), scenario(trunk, 0, 0));
        check.same("용량 미정은 제약 없음", 0, unlimited.snapshotAt("월", 592).getOccupancy().getTotalQueued());

        // Opposite directions share a single resource, not a full capacity each.
        SimulationEngine opposite = new SimulationEngine(campus,
                Arrays.asList(student("Aa", junction, end, null), student("BB", end, junction, null)),
                scenario(trunk, 1, 1.0/120));
        check.same("양방향 용량 공유", 1, opposite.snapshotAt("월", 591).getWalkMetrics(trunk).queued);
        check.near("정방향 수요", 1, opposite.snapshotAt("월", 591).getWalkMetrics(trunk).forwardDemand, 0);
        check.near("역방향 수요", 1, opposite.snapshotAt("월", 591).getWalkMetrics(trunk).reverseDemand, 0);
        SimulationEngine single = new SimulationEngine(campus,
                Collections.singletonList(student("", junction, end, null)), scenario(trunk, 1, 1.0/60));
        check.near("요청 시각 포함", 1, single.snapshotAt("월", 590).getWalkMetrics(trunk).forwardDemand, 0);
        check.near("시간창 왼쪽 경계 제외", 0, single.snapshotAt("월", 591).getWalkMetrics(trunk).forwardDemand, 0);
        check.same("단독 통행 불필요 대기 없음", 0, single.snapshotAt("월", 590).getOccupancy().getTotalQueued());
        Student midnight = new Student("", "자정", "검사", 1, junction, 1);
        midnight.getTimeTable().add(new Schedule("월", 0, 5, end, "", "자정 수업"));
        SimulationEngine midnightEngine = new SimulationEngine(campus, Collections.singletonList(midnight), scenario(trunk, 1,1));
        check.same("자정 수업 도착", 1, midnightEngine.snapshotAt("월", 0).getInClassCount());
        check.same("하루 끝 정각", 0, midnightEngine.snapshotAt("월", 5).getInClassCount());

        List<Student> crowd = new ArrayList<Student>();
        for (int i = 0; i < 30; i++) crowd.add(student("S"+i, a, end, b));
        SimulationEngine delayed = new SimulationEngine(campus, crowd, scenario(trunk, 1, 1.0/120));
        check.truth("수업 정각 미도착자는 이동 상태 유지", delayed.snapshotAt("월", 600).getMovingCount() > 0);
        check.truth("하루 끝 지연 포함", delayed.getDayEndMinutes() > 615);
        for (int time = 593; time <= delayed.getDayEndMinutes(); time++) {
            SimulationSnapshot snapshot = delayed.snapshotAt("월", time);
            check.same("이동·대기 보존 " + time, snapshot.getMovingCount(),
                    snapshot.getOccupancy().getTotalOnLinks() + snapshot.getOccupancy().getTotalQueued());
            check.same("층 상태 보존 " + time, snapshot.getInClassCount() + snapshot.getWaitingCount(), snapshot.getOccupancy().getTotalOnFloors());
            check.truth("학생 중복 없음 " + time, snapshot.getMovingCount() + snapshot.getWaitingCount() + snapshot.getInClassCount() <= crowd.size());
            if (time < 605) check.same("초기 수업까지 인원 누락 없음 " + time, crowd.size(),
                    snapshot.getMovingCount() + snapshot.getWaitingCount() + snapshot.getInClassCount());
        }
        check.same("마지막 지연까지 처리", 0, delayed.snapshotAt("월", delayed.getDayEndMinutes()).getMovingCount());
        check.same("되감기", signature(at592), signature(engine.snapshotAt("월", 592)));
        ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            List<Future<String>> results = new ArrayList<Future<String>>();
            for (int i = 0; i < 24; i++) results.add(executor.submit(new Callable<String>() {
                public String call() { engine.snapshotAt("월", 650); return signature(engine.snapshotAt("월", 592)); }
            }));
            for (Future<String> result : results) check.same("동시 조회", signature(at592), result.get());
        } finally { executor.shutdownNow(); }

        WalkMetrics dense = new WalkMetrics(trunk, new WalkScenario.Profile(2, 1, "가정"), 100, 0,0,0,0,0,0);
        check.near("폭에 따른 밀도", 100.0/120, dense.density, 1e-9);
        check.same("수요=용량은 초과 아님", "모델상 대기 없음",
                new WalkMetrics(trunk, new WalkScenario.Profile(1,1,"가정"), 0, 30,30,60,0,0,0).getStatus());
        check.same("수요>용량", "병목 예상",
                new WalkMetrics(trunk, new WalkScenario.Profile(1,1,"가정"), 0, 31,30,60,0,0,0).getStatus());
        check.same("빈 시간표 범위", 540, new SimulationEngine(campus, Collections.<Student>emptyList(), scenario(trunk,1,1)).getDayStartMinutes());
        loaderChecks(check, campus);
        File reports = Files.createTempDirectory("walk-queue-report-").toFile();
        File report = null;
        try {
            report = new ReportGenerator().save(reports, at592, campus, engine.getCongestionAnalyzer());
            List<String> rows = Files.readAllLines(report.toPath(), StandardCharsets.UTF_8);
            int columns = DataLoader.splitCsvLine(rows.get(0)).length;
            boolean foundQueue = false, foundScenario = false;
            for (int i = 1; i < rows.size(); i++) {
                String[] row = DataLoader.splitCsvLine(rows.get(i));
                check.same("보고서 열 정합", columns, row.length);
                if (row[2].equals("QUEUE")) foundQueue = true;
                if (row[2].equals("WALK") && row[3].equals(trunk.getName())) {
                    foundScenario = row[6].isEmpty() && row[18].equals("예측 정체") && row[19].equals("가정 검사");
                }
            }
            check.truth("보고서 대기 위치", foundQueue);
            check.truth("보고서 단위·상태 분리", foundScenario);
        } finally {
            if (report != null) Files.deleteIfExists(report.toPath());
            Files.deleteIfExists(reports.toPath());
        }
        // Real data: deterministic precomputation and queue occupancy invariants at peak.
        DataLoader.CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        SimulationEngine real = new SimulationEngine(data.getCampus(), data.getStudents(),
                new WalkScenarioLoader().load(new File(WalkScenarioLoader.DEFAULT_FILE), data.getCampus()));
        SimulationSnapshot peak = real.snapshotAt("화", 563);
        check.same("실데이터 이동 보존", peak.getMovingCount(), peak.getOccupancy().getTotalOnLinks() + peak.getOccupancy().getTotalQueued());
        check.same("90구간 분석", 90, peak.getWalkMetrics().size());
        check.truth("시나리오 명시", peak.getScenarioLabel().contains("미검증"));
    }

    private void boundaryChecks(Assertions check) {
        for (double extra : new double[] {0, 0.000001}) {
            Campus campus = new Campus();
            Floor a = floor(campus, "A", 0), b = floor(campus, "B", 1);
            Floor c = floor(campus, "C", 2), d = floor(campus, "D", 78), e = floor(campus, "E", 156);
            link(campus, a, b, 1); link(campus, b, c, 1);
            Link last = link(campus, c, d, 76 + extra);
            Link next = link(campus, d, e, 78);
            Student student = new Student("", "경계", "검사", 1, a, 1.3);
            student.getTimeTable().add(new Schedule("월", 580, 590, a, "", "출발"));
            student.getTimeTable().add(new Schedule("월", 591, 600, d, "", "도착"));
            SimulationEngine engine = new SimulationEngine(campus, Collections.singletonList(student), scenario(last, 0, 0));
            check.same("정각 도착과 실제 미세 지연 구분", extra == 0 ? 1 : 0, engine.snapshotAt("월", 591).getInClassCount());
            Student through = new Student("", "통과", "검사", 1, a, 1.3);
            through.getTimeTable().add(new Schedule("월", 580, 590, a, "", "출발"));
            through.getTimeTable().add(new Schedule("월", 592, 600, e, "", "도착"));
            SimulationEngine crossing = new SimulationEngine(campus, Collections.singletonList(through), scenario(next, 0, 0));
            check.same("정각 간선 전환", extra == 0 ? 1 : 0, crossing.snapshotAt("월", 591).getOccupancy().getLinkCount(next));
            check.near("정각 요청 시간창 오른쪽", extra == 0 ? 1 : 0, crossing.snapshotAt("월", 591).getWalkMetrics(next).forwardDemand, 0);
            check.near("정각 요청 시간창 왼쪽", extra == 0 ? 0 : 1, crossing.snapshotAt("월", 592).getWalkMetrics(next).forwardDemand, 0);
        }
        for (double speed : new double[] {0.05, 0.08, 0.1, 1.3}) {
            Campus campus = new Campus();
            Floor a = floor(campus, "A", 0), b = floor(campus, "B", 120);
            Link road = link(campus, a, b, 120);
            Student student = new Student("", "속도", "검사", 1, a, speed);
            student.getTimeTable().add(new Schedule("월", 600, 660, b, "", "수업"));
            SimulationEngine legacy = new SimulationEngine(campus, Collections.singletonList(student));
            SimulationEngine queued = new SimulationEngine(campus, Collections.singletonList(student), scenario(road, 0, 0));
            check.same("속도 하한 도착 " + speed, 1, queued.snapshotAt("월", 600).getInClassCount());
            for (int minute = 580; minute <= 600; minute++) {
                check.same("무제약 이동 일치 " + speed + "/" + minute,
                        legacy.snapshotAt("월", minute).getMovingCount(), queued.snapshotAt("월", minute).getMovingCount());
            }
        }
    }

    private String signature(SimulationSnapshot snapshot) {
        StringBuilder text = new StringBuilder();
        text.append(snapshot.getMovingCount()).append(':').append(snapshot.getInClassCount()).append(':').append(snapshot.getWaitingCount());
        for (WalkMetrics metrics : snapshot.getWalkMetrics().values()) text.append(Arrays.toString(metrics.getDetailLines()));
        return text.toString();
    }

    private void loaderChecks(Assertions check, Campus campus) throws Exception {
        File file = File.createTempFile("walk-scenario-", ".csv");
        String header = "from,to,width_m,flow_per_m_s,source,window_minutes\n";
        try {
            String[] invalid = {"*,*,NaN,1,가정,1", "*,*,-1,1,가정,1", "*,*,1,Infinity,가정,1",
                "*,*,1,1,가정,0", "*,*,1,1,,1", "A,없는층,1,1,가정,1",
                "A,J,1,1,가정,1\nJ,A,2,1,가정,1", "*,*,1,1,가정,1\nA,J,1,1,가정,2",
                "*,*,1,1,가정,1\n*,*,1,1,가정,1"};
            for (String row : invalid) {
                Files.write(file.toPath(), (header + row).getBytes(StandardCharsets.UTF_8));
                try { new WalkScenarioLoader().load(file, campus); check.fail("잘못된 시나리오 허용: " + row); }
                catch (IOException expected) { check.truth("파일·행 진단", expected.getMessage().contains(file.getName()) && expected.getMessage().contains("행")); }
            }
            Files.write(file.toPath(), (header + "*,*,3,1,가정,1\nA,J,0,0,미정,1").getBytes(StandardCharsets.UTF_8));
            WalkScenario loaded = new WalkScenarioLoader().load(file, campus);
            check.near("미정 개별값 우선", 0, loaded.get(campus.findLink(campus.getFloor("A"),campus.getFloor("J"))).capacityPerMinute(),0);
        } finally { Files.deleteIfExists(file.toPath()); }
    }
}
