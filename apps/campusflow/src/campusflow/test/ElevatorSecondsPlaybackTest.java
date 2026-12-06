package campusflow.test;
import java.util.Map;

import campusflow.gui.*;
import campusflow.io.*;
import campusflow.model.*;
import campusflow.simulation.*;
import campusflow.simulation.elevator.*;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.Timer;

/** 분 사이의 사건을 놓치지 않고 모든 표시가 같은 시각을 사용하는지 검사한다. */
public final class ElevatorSecondsPlaybackTest implements TestSuite {
    public String getName() { return "초 단위 사건 집계·칸 위치·재생/되감기·CSV 시각"; }
    public void run(final Assertions check) throws Exception {
        final ElevatorAppTimelineTest.Fixture f = new ElevatorAppTimelineTest.Fixture();
        final SimulationEngine engine = f.engine();
        final CampusElevatorSimulation raw = engine.getElevatorTimeline("월");
        for (int half = 0; half <= 1500; half++) {
            double seconds = half / 2.0;
            SimulationSnapshot s = engine.snapshotAtSeconds("월", seconds);
            check.near("소수 초 시각 보존", seconds, s.getTimeSeconds(), 0);
            check.same("호환 분 시각은 내림", half / 120, s.getTimeMinutes());
            Occupancy o = s.getOccupancy();
            int moving = 0, inClass = 0, waiting = 0;
            for (CampusElevatorSimulation.TravelerSnapshot traveler : raw.snapshotAtSeconds(seconds)) {
                switch (traveler.getState()) {
                    case MOVING: moving++; break;
                    case IN_CLASS: inClass++; break;
                    case BEFORE_DEPARTURE: case WAITING: waiting++; break;
                    default: break;
                }
            }
            check.same("반초 이동 집계", moving, s.getMovingCount());
            check.same("반초 수업 집계", inClass, s.getInClassCount());
            check.same("반초 체류 집계", waiting, s.getWaitingCount());
            check.same("반초 인원 보존", moving + inClass + waiting,
                    o.getTotalOnFloors() + o.getTotalOnLinks() + o.getTotalQueued());
            for (Map.Entry<Elevator, ElevatorCarSnapshot> entry : s.getElevatorStates().entrySet()) {
                ElevatorCarSnapshot car = entry.getValue();
                check.near("칸과 전체 집계의 시각 일치", seconds, car.getTimeSeconds(), 0);
                check.same("승하차 인원은 보간하지 않음", car.getOnboardCount(), o.getElevatorDemand(entry.getKey()));
                check.same("승강장도 같은 시각", car.getQueuedCount(), o.getElevatorQueued(entry.getKey()));
            }
            if (half % 120 == 0) {
                SimulationSnapshot minute = engine.snapshotAt("월", half / 120);
                check.same("기존 분 조회와 초 조회 일치", minute.getMovingCount(), s.getMovingCount());
            }
        }
        Elevator a = f.campus.getElevators().get(0);
        ElevatorCarSnapshot before = engine.snapshotAtSeconds("월", 60).getElevatorStates().get(a);
        ElevatorCarSnapshot after = engine.snapshotAtSeconds("월", 60.5).getElevatorStates().get(a);
        check.truth("합성 칸은 분 사이에도 이동 중", before.getPhase() == ElevatorCarSnapshot.Phase.MOVING);
        check.near("0.1m/s·층고10m의 반초 연속 위치", .005, after.getPositionLevel() - before.getPositionLevel(), 1e-9);
        for (GroupElevatorSimulation group : raw.getGroupSimulations().values()) {
            for (SingleCarSimulation car : group.getCars().values()) for (ElevatorRide ride : car.getRides()) {
                double t = ride.getBoardedSeconds();
                check.truth("승차 직전/정각의 객실 인원이 실제 사건에서 바뀜",
                        engine.snapshotAtSeconds("월", Math.nextDown(t)).getElevatorStates().get(car.getElevator()).getOnboardCount()
                        < engine.snapshotAtSeconds("월", t).getElevatorStates().get(car.getElevator()).getOnboardCount());
            }
        }
        for (double invalid : new double[] {-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            boolean rejected = false;
            try { engine.snapshotAtSeconds("월", invalid); } catch (IllegalArgumentException expected) { rejected = true; }
            check.truth("잘못된 초 거부", rejected);
        }
        boolean rejected = false;
        try { new SimulationEngine(f.campus, f.students).snapshotAtSeconds("월", 1); }
        catch (IllegalStateException expected) { rejected = true; }
        check.truth("평균 대기 모드를 초 정밀도로 오인하지 않음", rejected);
        final AtomicReference<Throwable> error = new AtomicReference<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();
        for (int thread = 0; thread < 4; thread++) {
            Thread worker = new Thread(new Runnable() { public void run() {
                try {
                    for (int i = 200; i >= 0; i--) {
                        SimulationSnapshot s = engine.snapshotAtSeconds("월", i + .25);
                        if (s.getMovingCount() != engine.snapshotAtSeconds("월", i + .25).getMovingCount()) throw new AssertionError("되감기/동시 조회");
                    }
                } catch (Throwable failure) { error.compareAndSet(null, failure); }
            }}); threads.add(worker); worker.start();
        }
        for (Thread thread : threads) thread.join();
        check.truth("동시/역순 소수 초 조회", error.get() == null);
        SimulationSnapshot s = engine.snapshotAtSeconds("월", 60.25);
        check.same("초 표시", "00:01:00", s.getClockText());
        check.same("CSV 밀리초 시각", "00:01:00.250", s.getReportTimeText());
        File report = new ReportGenerator().save(new File("build/elevator-seconds/report"), s, f.campus, engine.getCongestionAnalyzer());
        List<String> rows = Files.readAllLines(report.toPath(), StandardCharsets.UTF_8);
        for (String line : rows.subList(1, rows.size())) {
            check.same("모든 CSV 행의 실제 시각 일치", "00:01:00.250", DataLoader.splitCsvLine(line)[1]);
        }
        File second = new ReportGenerator().save(report.getParentFile(), engine.snapshotAtSeconds("월", 60.5), f.campus, engine.getCongestionAnalyzer());
        check.truth("같은 분의 다른 소수 초 저장 파일 구분", !report.equals(second));
        SwingUtilities.invokeAndWait(new Runnable() { public void run() {
            try { checkGui(check, f, engine); } catch (Throwable failure) { error.compareAndSet(null, failure); }
        }});
        if (error.get() != null) throw new AssertionError(error.get());
    }

    private void checkGui(Assertions check, ElevatorAppTimelineTest.Fixture f, SimulationEngine engine) throws Exception {
        FloorStackPanel panel = new FloorStackPanel(f.campus, engine.getCongestionAnalyzer());
        panel.setSize(900, 600); panel.setFocused(f.building);
        for (double t : new double[] {2.5, 60.25, 205.5}) {
            panel.setSnapshot(engine.snapshotAtSeconds("월", t));
            int height = panel.getPreferredSize().height;
            BufferedImage image = new BufferedImage(900, 600, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics(); panel.paint(g); g.dispose();
            File output = new File("build/elevator-seconds/phase-" + t + ".png"); output.getParentFile().mkdirs(); ImageIO.write(image, "png", output);
            check.same("그리는 중 높이 변경 없음", height, panel.getPreferredSize().height);
        }
        checkCabinAnimation(check, f, engine);
        if (GraphicsEnvironment.isHeadless()) { System.out.println("         초 단위 JFrame 검사 생략: 헤드리스"); return; }
        CampusFlowFrame frame = new CampusFlowFrame(engine, new CampusLayout(),
                Clock.fixed(Instant.parse("2026-11-29T15:01:23.250Z"), ZoneOffset.UTC),
                new CampusFlowFrame.TimeNotice() { public void show(String ignored) { } });
        try {
            check.same("화면은 시분 표시", "00:01", ((JLabel) field(frame, "timeLabel").get(frame)).getText());
            invoke(frame, "initializeTime", java.time.ZonedDateTime.class,
                    java.time.ZonedDateTime.parse("2026-11-30T00:20:59+09:00"));
            check.near("종료 분 안에서도 마지막 정각 이후 초는 범위 밖", engine.getDayEndMinutes() * 60.0,
                    field(frame, "currentSeconds").getDouble(frame), 0);
            check.truth("초 단위 경계 보정 안내", ((JLabel) field(frame, "startupNoticeLabel").get(frame)).isVisible());
            field(frame, "currentSeconds").setDouble(frame, 60.25);
            invoke(frame, "stepSeconds", double.class, .5);
            check.near("분 사이 커서", 60.75, ((SimulationSnapshot) field(frame, "snapshot").get(frame)).getTimeSeconds(), 0);
            invoke(frame, "stepSeconds", double.class, -.5);
            check.near("초 되감기", 60.25, ((SimulationSnapshot) field(frame, "snapshot").get(frame)).getTimeSeconds(), 0);
            field(frame, "currentSeconds").setDouble(frame, engine.getDayEndMinutes() * 60.0 - .1);
            invoke(frame, "stepSeconds", double.class, 1.0);
            check.near("끝 정각 포함", engine.getDayEndMinutes() * 60.0,
                    ((SimulationSnapshot) field(frame, "snapshot").get(frame)).getTimeSeconds(), 0);
            invoke(frame, "stepSeconds", double.class, 1.0);
            check.same("끝 다음은 화요일", "화", (String) field(frame, "currentDay").get(frame));
            invoke(frame, "stepSeconds", double.class, -1.0);
            check.same("시작 이전은 월요일", "월", (String) field(frame, "currentDay").get(frame));
            checkPlaybackRates(check, frame, true);
        } finally { frame.dispose(); }
        CampusFlowFrame mean = new CampusFlowFrame(new SimulationEngine(f.campus, f.students), new CampusLayout(),
                Clock.fixed(Instant.parse("2026-11-29T15:01:00Z"), ZoneOffset.UTC),
                new CampusFlowFrame.TimeNotice() { public void show(String ignored) { } });
        try { checkPlaybackRates(check, mean, false); }
        finally { mean.dispose(); }
    }
    private void checkPlaybackRates(Assertions check, CampusFlowFrame frame, boolean events) throws Exception {
        JButton speedButton = (JButton) field(frame, "speedButton").get(frame);
        check.same("기본 배속은 앱 1배", "1×", speedButton.getText());
        check.truth("기준 배속 툴팁", speedButton.getToolTipText().contains("1초당 시뮬레이션 1분"));
        Timer playback = (Timer) field(frame, "timer").get(frame);
        invoke(frame, "setPlaying", boolean.class, true);
        // 설정 배열을 읽어 기대값을 만들지 않고 사용자 계약의 실제 초/초와 대조한다.
        double[] rates = {30, 60, 120, 300};
        String[] labels = {"0.5×", "1×", "2×", "5×"};
        for (int index = 0; index < rates.length; index++) {
            field(frame, "speedIndex").setInt(frame, (index + rates.length - 1) % rates.length);
            long oldClock = System.nanoTime() - 10000000000L;
            field(frame, "lastPlaybackNanos").setLong(frame, oldClock);
            speedButton.doClick(0);
            check.same("배속 순환 표시", labels[index], speedButton.getText());
            check.same("저속과 고속 모두 100ms 표시 요청", 100, playback.getDelay());
            check.truth("배속 변경 때 기준 시계 갱신", field(frame, "lastPlaybackNanos").getLong(frame) > oldClock);
            check.truth("배속 접근성 설명 갱신", speedButton.getAccessibleContext().getAccessibleName().contains(labels[index]));
            field(frame, "currentSeconds").setDouble(frame, 60.25);
            field(frame, "currentMinutes").setInt(frame, 1);
            long past = System.nanoTime() - 250000000L;
            field(frame, "lastPlaybackNanos").setLong(frame, past);
            for (java.awt.event.ActionListener listener : playback.getActionListeners()) {
                listener.actionPerformed(new java.awt.event.ActionEvent(playback, 0, "검사"));
            }
            long tick = field(frame, "lastPlaybackNanos").getLong(frame);
            double expected = 60.25 + (tick - past) / 1000000000.0 * rates[index];
            check.near("경과시간에 실제 배속 적용", expected, field(frame, "currentSeconds").getDouble(frame), 1e-8);
            SimulationSnapshot shown = (SimulationSnapshot) field(frame, "snapshot").get(frame);
            check.near("모드별 조회 정밀도 보존", events ? expected : Math.floor(expected / 60) * 60,
                    shown.getTimeSeconds(), 1e-8);
        }
        invoke(frame, "setPlaying", boolean.class, false);
        long previous = field(frame, "lastPlaybackNanos").getLong(frame);
        field(frame, "lastPlaybackNanos").setLong(frame, previous - 10000000000L);
        invoke(frame, "setPlaying", boolean.class, true);
        check.truth("재개 시 정지 시간 제외", field(frame, "lastPlaybackNanos").getLong(frame) > previous);
        invoke(frame, "setPlaying", boolean.class, false);
    }

    private void checkCabinAnimation(Assertions check, ElevatorAppTimelineTest.Fixture f,
                                     SimulationEngine engine) throws Exception {
        FloorStackPanel animated = new FloorStackPanel(f.campus, engine.getCongestionAnalyzer()) {
            @Override
            public boolean isShowing() { return true; }
        };
        animated.setFocused(f.building);
        try {
            SimulationSnapshot first = engine.snapshotAtSeconds("월", 2.5);
            SimulationSnapshot next = engine.snapshotAtSeconds("월", 60.25);
            animated.setSnapshot(first);
            animated.setSnapshot(next);
            Map<?, ?> origins = (Map<?, ?>) field(animated, "animationOrigins").get(animated);
            check.truth("캐빈 보간 시작 위치 보관", !origins.isEmpty());
            field(animated, "animationDurationNanos").setDouble(animated, 1000000000000.0);
            Method position = FloorStackPanel.class.getDeclaredMethod("displayedLevel",
                    campusflow.model.Elevator.class, campusflow.simulation.elevator.ElevatorCarSnapshot.class);
            position.setAccessible(true);
            for (Map.Entry<campusflow.model.Elevator, campusflow.simulation.elevator.ElevatorCarSnapshot> entry
                    : next.getElevatorStates().entrySet()) {
                double from = first.getElevatorStates().get(entry.getKey()).getPositionLevel();
                double to = entry.getValue().getPositionLevel();
                field(animated, "animationStarted").setLong(animated, System.nanoTime() - 500000000000L);
                double middle = ((Double) position.invoke(animated, entry.getKey(), entry.getValue())).doubleValue();
                check.near("캐빈 보간 중간 위치", (from + to) / 2, middle, 0.001);
                check.near("보간 중 엔진 위치 유지", to, entry.getValue().getPositionLevel(), 0);
            }
            animated.setSnapshot(first);
            check.truth("되감기 시 보간 해제", origins.isEmpty());
            animated.setSnapshot(next);
            animated.setSnapshot(engine.snapshotAtSeconds("화", 60.25));
            check.truth("요일 변경 시 보간 해제", origins.isEmpty());
            javax.swing.JScrollPane pane = new javax.swing.JScrollPane(animated);
            for (int[] size : new int[][] {{1015, 506}, {700, 420}, {1240, 700}}) {
                pane.setSize(size[0], size[1]);
                pane.doLayout();
                pane.getViewport().doLayout();
                check.truth("상세 화면 가로·세로 맞춤", animated.getSize().equals(pane.getViewport().getExtentSize()));
                check.truth("상세 화면 스크롤 없음",
                        !pane.getVerticalScrollBar().isVisible() && !pane.getHorizontalScrollBar().isVisible());
            }
        } finally { animated.removeNotify(); }
        check.truth("패널 제거 시 애니메이션 중지", !((Timer) field(animated, "cabinAnimation").get(animated)).isRunning());
    }
    private Field field(Object object, String name) throws Exception {
        Class<?> type = object instanceof FloorStackPanel ? FloorStackPanel.class : object.getClass();
        Field f = type.getDeclaredField(name); f.setAccessible(true); return f;
    }
    private void invoke(Object object, String name, Class<?> type, Object value) throws Exception {
        Method m = object.getClass().getDeclaredMethod(name, type); m.setAccessible(true); m.invoke(object, value);
    }
}
