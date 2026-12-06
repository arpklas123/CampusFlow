package campusflow.test;

import campusflow.gui.FloorStackPanel;
import campusflow.io.ElevatorEventLoader;
import campusflow.io.ReportGenerator;
import campusflow.io.DataLoader;
import campusflow.gui.StatsPanel;
import campusflow.model.*;
import campusflow.simulation.*;
import campusflow.simulation.elevator.*;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

public final class ElevatorAppTimelineTest implements TestSuite {
    public String getName() { return "사건 운행·기존 앱 집계·되감기·화면 연결"; }
    public void run(final Assertions check) throws Exception {
        final Fixture f = new Fixture();
        final SimulationEngine engine = f.engine();
        check.truth("명시적 사건 모드", engine.usesElevatorEvents());
        check.truth("사건 앱도 실제 도착 시 선택 기록 생성", !engine.getElevatorTimeline("월").getChoiceDecisions().isEmpty());
        check.near("보행 진입 지연을 포함한 분기점 선택", 2,
                engine.getElevatorTimeline("월").getChoiceDecisions().get(0).getSeconds(), 0);
        check.same("시작은 실제 계획 출발", 0, engine.getDayStartMinutes());
        check.truth("종료가 수업/실제 도착을 포함", engine.getDayEndMinutes() >= 20);
        for (String day : Arrays.asList("월", "화", "일")) for (int minute = 0; minute <= 24; minute++) {
            SimulationSnapshot snapshot = engine.snapshotAt(day, minute);
            Occupancy occupancy = snapshot.getOccupancy();
            int inClass = 0, moving = 0, waiting = 0;
            for (CampusElevatorSimulation.TravelerSnapshot traveler : engine.getElevatorTimeline(day).snapshotAtSeconds(minute * 60)) {
                switch (traveler.getState()) {
                    case IN_CLASS: inClass++; break;
                    case MOVING: moving++; break;
                    case WAITING: case BEFORE_DEPARTURE: waiting++; break;
                    default: break;
                }
            }
            check.same("사건 수업 상태를 그대로 연결", inClass, snapshot.getInClassCount());
            check.same("사건 이동 상태를 그대로 연결", moving, snapshot.getMovingCount());
            check.same("사건 대기 상태를 그대로 연결", waiting, snapshot.getWaitingCount());
            check.same("바닥/구간/진입·승강장 대기의 중복 없는 보존", inClass + moving + waiting,
                    occupancy.getTotalOnFloors() + occupancy.getTotalOnLinks() + occupancy.getTotalQueued());
            for (Map.Entry<Elevator, ElevatorCarSnapshot> entry : snapshot.getElevatorStates().entrySet()) {
                ElevatorCarSnapshot car = entry.getValue();
                check.same("실제 객실과 링크 집계 일치", car.getOnboardCount(), occupancy.getElevatorDemand(entry.getKey()));
                check.same("실제 승강장과 링크 대기 일치", car.getQueuedCount(), occupancy.getElevatorQueued(entry.getKey()));
                check.truth("호기별 한도 유지", car.getOnboardCount() <= car.getBoardingCapacity());
            }
            WalkMetrics metrics = snapshot.getWalkMetrics(f.walk);
            check.same("보행 진입 대기 일치", metrics.queued, occupancy.getQueuedAt(f.home));
            check.truth("보행 큐는 병목 목록에 반영", metrics.queued == 0 || snapshot.getBottlenecks().contains(f.walk));
        }
        check.same("수업 시작이 되어도 이동 중이면 순간이동 없음", 0, engine.snapshotAt("월", 1).getInClassCount());
        check.truth("지각 학생은 여전히 이동", engine.snapshotAt("월", 1).getMovingCount() > 0);
        boolean immutable = false;
        try { engine.snapshotAt("월", 1).getElevatorStates().clear(); } catch (UnsupportedOperationException expected) { immutable = true; }
        check.truth("화면 차량 맵 불변", immutable);
        final AtomicReference<Throwable> error = new AtomicReference<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();
        for (int index = 0; index < 4; index++) {
            Thread thread = new Thread(new Runnable() { public void run() {
                try {
                    for (int i = 24; i >= 0; i--) {
                        SimulationSnapshot a = engine.snapshotAt("월", i), b = engine.snapshotAt("월", i);
                        if (a.getMovingCount() != b.getMovingCount()
                                || a.getOccupancy().getTotalQueued() != b.getOccupancy().getTotalQueued()) throw new AssertionError("조회 순서 의존");
                    }
                } catch (Throwable failure) { error.compareAndSet(null, failure); }
            }});
            threads.add(thread); thread.start();
        }
        for (Thread thread : threads) thread.join();
        check.truth("동시/역순 조회", error.get() == null);
        SwingUtilities.invokeAndWait(new Runnable() { public void run() {
            try {
                FloorStackPanel panel = new FloorStackPanel(f.campus, engine.getCongestionAnalyzer());
                panel.setSize(900, 600); panel.setFocused(f.building); panel.setSnapshot(engine.snapshotAt("월", 1));
                BufferedImage image = new BufferedImage(900, 600, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = image.createGraphics(); panel.paint(g); g.dispose();
                File output = new File("build/elevator-app/fixture.png"); output.getParentFile().mkdirs(); ImageIO.write(image, "png", output);
                new StatsPanel(f.campus, engine.getCongestionAnalyzer(), f.students.size()).update(engine.snapshotAt("월", 1));
            } catch (Throwable failure) { error.compareAndSet(null, failure); }
        }});
        check.truth("실제 층별 컴포넌트 그리기", error.get() == null);
        SimulationSnapshot exported = engine.snapshotAt("월", 1);
        File report = new ReportGenerator().save(new File("build/elevator-app/report"), exported, f.campus, engine.getCongestionAnalyzer());
        int cars = 0;
        for (String line : Files.readAllLines(report.toPath(), StandardCharsets.UTF_8)) {
            String[] cells = DataLoader.splitCsvLine(line);
            if (cells.length != 20 || !"ELEVATOR_DEMAND".equals(cells[2])) continue;
            Elevator elevator = f.campus.getElevators().get(cars++);
            check.same("CSV 객실 합계가 실제 차량과 일치", exported.getElevatorStates().get(elevator).getOnboardCount(), Integer.parseInt(cells[4]));
            check.truth("CSV는 새 운행의 제한을 미반영으로 오기하지 않음", cells[19].contains("호기별 유효 한도 적용") && !cells[19].contains("미반영"));
        }
        check.same("CSV 모든 호기 출력", 2, cars);
        String row = "A,G,one,0,1,1,1,1,100,100,0,60,합성\n";
        String other = "B,G,one,0,1,1,1,1,100,100,0,60,합성\n";
        check.same("CSV 명시적 호기 두 개", 2, load(f.campus, ElevatorEventLoader.HEADER + "\n" + row + other).size());
        for (String bad : Arrays.asList("bad\n", ElevatorEventLoader.HEADER + "\n" + row,
                ElevatorEventLoader.HEADER + "\n" + row + row,
                ElevatorEventLoader.HEADER + "\n" + row.replace(",one,", ",missing,") + other,
                ElevatorEventLoader.HEADER + "\n" + row.replace(",100,100,", ",NaN,100,") + other)) {
            boolean rejected = false;
            try { load(f.campus, bad); } catch (IOException expected) { rejected = expected.getMessage().contains("행:"); }
            check.truth("사건 CSV 오류는 행 진단", rejected);
        }
    }
    private List<ElevatorEventProfile> load(Campus campus, String content) throws Exception {
        File file = File.createTempFile("event-run-", ".csv");
        try { Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8)); return new ElevatorEventLoader().load(file, campus); }
        finally { Files.deleteIfExists(file.toPath()); }
    }
    static final class Fixture {
        final Campus campus = new Campus();
        final Building building = new Building("B", "시험관", PlaceKind.LECTURE, 0, 0);
        final Building outside = new Building("H", "출발지", PlaceKind.GATE, 0, 0);
        final Floor home = new Floor("home", outside, "1", 0, 0), one = new Floor("one", building, "1", 100, 1);
        final Floor three = new Floor("three", building, "3", 100, 1);
        final Link walk = new Link(LinkType.WALK, home, one, 2, 0);
        final List<Student> students = new ArrayList<Student>();
        final List<ElevatorEventProfile> profiles = new ArrayList<ElevatorEventProfile>();
        final Map<Elevator, ElevatorAreaProfile> areas = new LinkedHashMap<Elevator, ElevatorAreaProfile>();
        Fixture() {
            campus.addBuilding(outside); campus.addBuilding(building);
            campus.addFloor(home); campus.addFloor(one); campus.addFloor(three);
            campus.addLink(walk); campus.addLink(new Link(LinkType.STAIR, one, three, 8, 10));
            for (String id : Arrays.asList("A", "B")) {
                Elevator car = new Elevator(id, Arrays.asList(one, three), 5, .1, 10, 0, 0, "합성 사양"); campus.addElevator(car);
                profiles.add(new ElevatorEventProfile(car, one, "G", 0, 1, 1, 1, 1, 100, 100, 0, 60, "합성 선택/서비스"));
                areas.put(car, new ElevatorAreaProfile(id.equals("A") ? .4 : .2, .2, 1, "합성 면적"));
            }
            for (int i = 0; i < 4; i++) {
                Student student = new Student("P" + i, "학생", "", 1, home, 1);
                student.getTimeTable().add(new Schedule("월", 1, 20, three, "301", "합성 수업")); students.add(student);
            }
        }
        SimulationEngine engine() {
            Map<Link, WalkScenario.Profile> limits = new HashMap<Link, WalkScenario.Profile>();
            limits.put(walk, new WalkScenario.Profile(1, 1.0 / 60, "합성 60초 진입 간격"));
            return new SimulationEngine(campus, students, new WalkScenario("보행 검사", 1, limits), profiles, areas);
        }
    }
}
