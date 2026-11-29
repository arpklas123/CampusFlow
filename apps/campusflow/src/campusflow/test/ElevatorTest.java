package campusflow.test;

import campusflow.algorithm.RouteFinder;
import campusflow.io.ElevatorLoader;
import campusflow.io.DataLoader;
import campusflow.io.ReportGenerator;
import campusflow.gui.FloorStackPanel;
import campusflow.gui.StatsPanel;
import campusflow.simulation.CongestionAnalyzer;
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
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.Transit;
import campusflow.simulation.elevator.ElevatorDemand;
import campusflow.simulation.elevator.ElevatorHallCall;
import campusflow.simulation.elevator.ElevatorRequest;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

public final class ElevatorTest implements TestSuite {
    public String getName() { return "엘리베이터 선택·대기·입력·인원 보존"; }

    public void run(final Assertions check) throws Exception {
        Campus campus = new Campus();
        Building building = new Building("B", "시험관", PlaceKind.LECTURE, 0, 0);
        campus.addBuilding(building);
        Floor a = new Floor("시험관-1F", building, "1", 100, 1);
        Floor b = new Floor("시험관-2F", building, "2", 100, 1);
        Floor c = new Floor("시험관-6F", building, "6", 100, 1);
        Floor basement = new Floor("시험관-B1F", building, "B1", 100, 1);
        campus.addFloor(a); campus.addFloor(b); campus.addFloor(c); campus.addFloor(basement);
        Link stairs = new Link(LinkType.STAIR, a, c, 120, 40);
        campus.addLink(stairs);
        campus.addLink(new Link(LinkType.STAIR, a, b, 20, 40));
        Elevator elevator = new Elevator("시험호기", Arrays.asList(a, c), 15, 1, 4, 30, 8, "검사용 가정");
        campus.addElevator(elevator);
        demandContract(check, campus, a, c, basement);
        Link lift = campus.findLink(a, c, LinkType.ELEVATOR);
        check.same("계단과 엘리베이터 병렬 등록", 2, campus.findLinks(a, c).size());
        check.truth("계단 종류 조회는 별도 유지", campus.findLink(a, c, LinkType.STAIR) == stairs);
        check.near("한 번 탑승은 대기·정차·5개 층 높이", 58.0 / 60, lift.getTravelMinutes(1), 1e-10);
        check.near("엘리베이터는 보행속도와 독립", lift.getTravelMinutes(.5), lift.getTravelMinutes(3), 1e-10);
        check.same("B1에서 1층은 한 층 높이", 1, Elevator.level(a) - Elevator.level(basement));
        RouteFinder slow = new RouteFinder(campus, .5), fast = new RouteFinder(campus, 3);
        check.truth("느린 보행자는 엘리베이터 선택", slow.findLinks(a, c).get(0) == lift);
        check.truth("빠른 보행자는 계단 선택", fast.findLinks(a, c).get(0) == stairs);
        check.truth("등록하지 않은 중간 층에 엘리베이터 정차 없음", campus.findLink(a, b, LinkType.ELEVATOR) == null);
        check.truth("역방향도 선택 간선 객체 유지", slow.findLinks(c, a).get(0) == lift);
        check.truth("호환 경로 변환도 같은 간선", slow.toLinks(slow.findRoute(a, c)).get(0) == lift);
        Transit mixed = new Transit(b, Arrays.asList(campus.findLink(b, a, LinkType.STAIR), lift), 100, 1);
        check.truth("혼합 경로 첫 간선", mixed.getLinkAt(100.1).getType() == LinkType.STAIR);
        check.truth("혼합 경로 경계에서 승강장 대기", mixed.getLinkAt(100 + 20.0 / 60) == null
                && mixed.getWaitingFloorAt(100 + 20.0 / 60) == a);
        check.truth("평균 대기 종료 정각 탑승 수요", mixed.getLinkAt(100 + 50.0 / 60) == lift);
        check.near("혼합 경로는 간선 시간 합", 78.0 / 60, mixed.getDuration(), 1e-10);

        // 분 단위 스냅샷에서도 출발·대기·도착 경계를 관측하도록 90초 대기를 쓴다.
        Campus queued = new Campus();
        Building hall = new Building("Q", "대기관", PlaceKind.LECTURE, 0, 0);
        queued.addBuilding(hall);
        Floor from = new Floor("대기관-1F", hall, "1", 100, 1);
        Floor to = new Floor("대기관-6F", hall, "6", 100, 1);
        queued.addFloor(from); queued.addFloor(to);
        Elevator waiting = new Elevator("대기호기", Arrays.asList(from, to), 15, 1, 4, 90, 10, "검사용 가정");
        queued.addElevator(waiting);
        Student student = new Student("", "검사 학생", "검사", 1, from, 1);
        student.getTimeTable().add(new Schedule("월", 600, 650, to, "601", "검사 수업"));
        student.getTimeTable().sort();
        final SimulationEngine engine = new SimulationEngine(queued, Collections.singletonList(student));
        SimulationSnapshot atStart = engine.snapshotAt("월", 590);
        check.same("대기는 이동 중 하위 상태", 1, atStart.getMovingCount());
        check.same("승강장 대기 위치", 1, atStart.getOccupancy().getQueuedAt(from));
        check.same("대기는 객실 수요와 중복 없음", 0, atStart.getOccupancy().getTotalOnLinks());
        check.same("호기별 대기 집계", 1, atStart.getOccupancy().getElevatorQueued(waiting));
        check.same("대기 후 이동", 1, engine.snapshotAt("월", 591).getOccupancy().getTotalQueued());
        check.same("도착 정각 대기 종료", 0, engine.snapshotAt("월", 592).getMovingCount());
        check.same("도착 후 수업 전 체류", 1, engine.snapshotAt("월", 592).getWaitingCount());
        for (int minute = 580; minute <= 651; minute++) {
            SimulationSnapshot snapshot = engine.snapshotAt("월", minute);
            check.same("인원 보존 " + minute,
                    snapshot.getInClassCount() + snapshot.getMovingCount() + snapshot.getWaitingCount(),
                    snapshot.getOccupancy().getTotalOnFloors() + snapshot.getOccupancy().getTotalOnLinks()
                            + snapshot.getOccupancy().getTotalQueued());
        }
        engine.snapshotAt("월", 640);
        check.same("되감기 대기 복원", 1, engine.snapshotAt("월", 590).getOccupancy().getTotalQueued());
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        final CountDownLatch done = new CountDownLatch(4);
        for (int i = 0; i < 4; i++) {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        for (int j = 0; j < 20; j++) {
                            if (engine.snapshotAt("월", 590).getOccupancy().getTotalQueued() != 1) {
                                throw new IllegalStateException("동시 조회 결과 불일치");
                            }
                        }
                    } catch (Throwable error) { failure.compareAndSet(null, error); }
                    finally { done.countDown(); }
                }
            }).start();
        }
        check.truth("동시 조회 완료", done.await(10, java.util.concurrent.TimeUnit.SECONDS));
        check.truth("동시 조회 일관성", failure.get() == null);
        report(check, queued, engine, waiting);
        render(check, queued, engine, hall);
        int before = campus.getLinks().size();
        try { campus.addElevator(elevator); check.fail("중복 호기를 허용함"); }
        catch (IllegalArgumentException expected) { check.same("중복 거부 전후 간선 수", before, campus.getLinks().size()); }
        loader(check, campus);
    }

    private void report(Assertions check, Campus campus, SimulationEngine engine, Elevator elevator) throws Exception {
        File directory = Files.createTempDirectory("campus-elevator-report-").toFile();
        File report = null;
        try {
            report = new ReportGenerator().save(directory, engine.snapshotAt("월", 590), campus, engine.getCongestionAnalyzer());
            boolean found = false;
            for (String line : Files.readAllLines(report.toPath(), StandardCharsets.UTF_8)) {
                String[] cells = DataLoader.splitCsvLine(line);
                check.same("보고서 열 수", 20, cells.length);
                if ("ELEVATOR_QUEUE".equals(cells[2])) {
                    found = true;
                    check.same("호기 대기 보고서", 1, Integer.parseInt(cells[4]));
                    check.truth("객실 점유율을 꾸며내지 않음", cells[6].isEmpty() && cells[7].isEmpty() && cells[8].isEmpty());
                }
            }
            check.truth("엘리베이터 대기 보고서 포함", found);
        } finally {
            if (report != null) Files.deleteIfExists(report.toPath());
            Files.deleteIfExists(directory.toPath());
        }
    }

    private void render(final Assertions check, final Campus campus, final SimulationEngine engine,
                        final Building building) throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(new Runnable() {
            public void run() {
                try {
                    FloorStackPanel floors = new FloorStackPanel(campus, engine.getCongestionAnalyzer());
                    floors.setSize(720, 500);
                    floors.setFocused(building);
                    floors.setSnapshot(engine.snapshotAt("월", 590));
                    check.truth("상세 높이에 호기 행 포함", floors.getPreferredSize().height >= 200);
                    StatsPanel stats = new StatsPanel(campus, engine.getCongestionAnalyzer(), 1);
                    stats.update(engine.snapshotAt("월", 590));
                    stats.setSize(420, 1080);
                    stats.doLayout();
                    java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(1140, 1080, java.awt.image.BufferedImage.TYPE_INT_RGB);
                    java.awt.Graphics2D graphics = image.createGraphics();
                    graphics.setColor(java.awt.Color.WHITE); graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
                    floors.paint(graphics);
                    graphics.translate(720, 0);
                    layout(stats);
                    stats.paint(graphics);
                    graphics.dispose();
                    File preview = new File("build/elevator-preview.png");
                    preview.getParentFile().mkdirs();
                    javax.imageio.ImageIO.write(image, "png", preview);
                } catch (Exception failure) { throw new IllegalStateException(failure); }
            }
        });
    }

    private static void layout(java.awt.Container container) {
        container.doLayout();
        for (java.awt.Component child : container.getComponents()) {
            if (child instanceof java.awt.Container) layout((java.awt.Container) child);
        }
    }

    private void demandContract(Assertions check, Campus campus, Floor from, Floor to, Floor unserved) {
        ElevatorRequest first = new ElevatorRequest("A", 59.125, from, to);
        ElevatorRequest second = new ElevatorRequest("B", 59.125, to, from);
        ElevatorRequest later = new ElevatorRequest("C", 60, from, to);
        List<ElevatorRequest> input = new java.util.ArrayList<ElevatorRequest>(Arrays.asList(later, second, first));
        ElevatorDemand demand = new ElevatorDemand(campus, input);
        input.clear();
        check.same("입력 목록 변경과 수요 분리", 3, demand.getRequests().size());
        check.truth("동시 도착은 요청 ID 순서", demand.getRequests().get(0) == first
                && demand.getRequests().get(1) == second && demand.getRequests().get(2) == later);
        ElevatorDemand reversed = new ElevatorDemand(campus, Arrays.asList(first, later, second));
        check.truth("입력 순서를 바꿔도 계산 요청 순서 동일", demand.getRequests().equals(reversed.getRequests()));
        check.near("초 이하 요청 시각 보존", 59.125, demand.getHallCalls().get(0).getRequestedSeconds(), 0);
        check.truth("일반 호출은 출발층과 상행", first.getHallCall().getOrigin() == from
                && first.getHallCall().getDirection() == ElevatorHallCall.Direction.UP);
        check.truth("목적층이 낮으면 하행", second.getHallCall().getDirection() == ElevatorHallCall.Direction.DOWN);
        check.truth("지하 1층에서 1층 호출은 상행", new ElevatorRequest("지하", 0, unserved, from)
                .getHallCall().getDirection() == ElevatorHallCall.Direction.UP);
        check.truth("전체 요청의 목적층은 엔진 입력에 보존", first.getDestination() == to);
        check.truth("호출과 요청의 식별자 연결", demand.getHallCalls().get(0).getRequestId().equals(first.getId()));
        try { demand.getRequests().clear(); check.fail("수요 요청 목록 변경 허용"); }
        catch (UnsupportedOperationException expected) { check.truth("수요 요청 목록 읽기 전용", true); }
        try { demand.getHallCalls().clear(); check.fail("수요 호출 목록 변경 허용"); }
        catch (UnsupportedOperationException expected) { check.truth("수요 호출 목록 읽기 전용", true); }
        check.same("빈 수요 허용", 0, new ElevatorDemand(campus, Collections.<ElevatorRequest>emptyList()).getRequests().size());
        for (double time : new double[] {Double.NaN, Double.POSITIVE_INFINITY, -1}) {
            try { new ElevatorRequest("시간", time, from, to); check.fail("잘못된 도착 시각 허용"); }
            catch (IllegalArgumentException expected) { check.truth("잘못된 도착 시각 거부", true); }
        }
        try { new ElevatorRequest("동층", 0, from, from); check.fail("같은 층 요청 허용"); }
        catch (IllegalArgumentException expected) { check.truth("같은 층 요청 거부", true); }
        Floor other = new Floor("다른관-6F", new Building("OTHER", "다른관", PlaceKind.LECTURE, 0, 0), "6", 100, 1);
        try { new ElevatorRequest("건물", 0, from, other); check.fail("다른 건물 요청 허용"); }
        catch (IllegalArgumentException expected) { check.truth("다른 건물 요청 거부", true); }
        try { new ElevatorRequest("건물없음", 0, new Floor("건물없음-1F", null, "1", 100, 1),
                new Floor("건물없음-6F", null, "6", 100, 1)); check.fail("건물 없는 요청 허용"); }
        catch (IllegalArgumentException expected) { check.truth("건물 없는 요청 거부", true); }
        try { new ElevatorDemand(campus, Arrays.asList(first, new ElevatorRequest(" A ", 70, from, to))); check.fail("중복 요청 허용"); }
        catch (IllegalArgumentException expected) { check.truth("정규화 뒤 중복 요청 거부", true); }
        Floor duplicate = new Floor(from.getId(), from.getBuilding(), from.getLabel(), 100, 1);
        try { new ElevatorDemand(campus, Collections.singletonList(new ElevatorRequest("객체", 0, duplicate, to))); check.fail("미등록 층 객체 허용"); }
        catch (IllegalArgumentException expected) { check.truth("층 ID가 같아도 등록 객체 필요", true); }
        try { new ElevatorDemand(campus, Collections.singletonList(new ElevatorRequest("미정차", 0, unserved, to))); check.fail("서비스 불가 요청 허용"); }
        catch (IllegalArgumentException expected) { check.truth("서비스 불가 요청 사전 거부", true); }
    }

    private void loader(Assertions check, Campus campus) throws Exception {
        File file = File.createTempFile("campus-elevator-", ".csv");
        try {
            String header = ElevatorLoader.HEADER + "\n";
            Files.write(file.toPath(), (header + "미확정,,,,,,,,false,미확정 자료\n").getBytes(StandardCharsets.UTF_8));
            int before = campus.getElevators().size();
            new ElevatorLoader().load(file, campus);
            check.same("미확정 비활성 행은 사양을 추측하지 않음", before, campus.getElevators().size());
            String valid = "추가호기,B,1;6,15,1.0,4,30,8,true,검사용 가정\n";
            Files.write(file.toPath(), (header + valid + "오류호기,B,1;99,15,1,4,30,8,true,검사용 가정\n").getBytes(StandardCharsets.UTF_8));
            try { new ElevatorLoader().load(file, campus); check.fail("없는 정차 층을 허용함"); }
            catch (IllegalArgumentException expected) {
                check.truth("파일·행 번호 오류", expected.getMessage().contains(file.getName() + " 3행"));
                check.same("뒤 행 오류도 전체 등록 취소", before, campus.getElevators().size());
            }
            Files.write(file.toPath(), (header + valid).getBytes(StandardCharsets.UTF_8));
            new ElevatorLoader().load(file, campus);
            check.same("유효한 시나리오 등록", before + 1, campus.getElevators().size());
            Files.write(file.toPath(), (header + "시간오류,B,1;6,15,1,,30,8,true,검사용\n").getBytes(StandardCharsets.UTF_8));
            try { new ElevatorLoader().load(file, campus); check.fail("미확정 층고를 허용함"); }
            catch (IllegalArgumentException expected) { check.truth("미확정 시간은 조용히 기본값을 넣지 않음", expected.getMessage().contains("2행")); }
        } finally { Files.deleteIfExists(file.toPath()); }
    }
}
