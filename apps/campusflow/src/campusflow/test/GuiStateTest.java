package campusflow.test;

import campusflow.gui.CampusFlowFrame;
import campusflow.gui.CampusMapPanel;
import campusflow.gui.FloorStackPanel;
import campusflow.gui.StatsPanel;
import campusflow.gui.Theme;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.Floor;
import campusflow.model.PlaceKind;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.Occupancy;
import campusflow.simulation.WalkMetrics;
import campusflow.model.WalkScenario;

import javax.swing.SwingUtilities;
import javax.swing.JLabel;
import javax.swing.Timer;
import javax.swing.JPanel;
import javax.swing.JButton;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZoneId;
import java.awt.event.ActionEvent;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

public class GuiStateTest implements TestSuite {
    public String getName() { return "Swing layout / day workers / time boundaries"; }

    public void run(Assertions check) throws Exception {
        checkStats(check);
        Campus campus = new Campus();
        for (int i = 0; i < 4; i++) {
            Building building = new Building("B" + i, "Hall" + i, PlaceKind.LECTURE, 0, 0);
            campus.addBuilding(building);
            campus.addFloor(new Floor("F" + i, building, "1", 100, 1));
        }
        AtomicInteger backgroundQueries = new AtomicInteger();
        SimulationEngine engine = new SimulationEngine(campus, Collections.emptyList()) {
            @Override
            public SimulationSnapshot snapshotAt(String day, int minutes) {
                if (!SwingUtilities.isEventDispatchThread()) backgroundQueries.incrementAndGet();
                return super.snapshotAt(day, minutes);
            }
        };
        SwingUtilities.invokeAndWait(new Runnable() { public void run() {
            FloorStackPanel panel = new FloorStackPanel(campus, new CongestionAnalyzer());
            panel.setSnapshot(engine.snapshotAt("월", 600));
            panel.setSize(760, 560);
            panel.dispatchEvent(new ComponentEvent(panel, ComponentEvent.COMPONENT_RESIZED));
            int wideHeight = panel.getPreferredSize().height;
            panel.setSize(260, 560);
            panel.dispatchEvent(new ComponentEvent(panel, ComponentEvent.COMPONENT_RESIZED));
            check.truth("narrow layout grows before painting", panel.getPreferredSize().height > wideHeight);
            checkPaint(check, panel);
            panel.setFocused(campus.getBuildings().get(0));
            check.same("detail height before painting", 122, panel.getPreferredSize().height);
            checkPaint(check, panel);
            panel.setFocused(null);
            check.truth("grid height restored", panel.getPreferredSize().height > wideHeight);
            checkDetailMetadataGap(check);
        } });
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("         JFrame checks skipped: headless environment");
            return;
        }
        checkStartupTimes(check, new SimulationEngine(campus, Collections.emptyList()));
        checkTimeControls(check, campus);
        CampusFlowFrame[] frame = new CampusFlowFrame[1];
        try {
            SwingUtilities.invokeAndWait(new Runnable() { public void run() {
                frame[0] = new CampusFlowFrame(engine, new CampusLayout(),
                        Clock.fixed(Instant.parse("2026-10-27T01:35:42Z"), ZoneOffset.UTC));
                try {
                    check.truth("wall clock starts independently", ((Timer) field(frame[0], "clockTimer").get(frame[0])).isRunning());
                    check.truth("wall clock displays seconds", ((JLabel) field(frame[0], "clockLabel").get(frame[0])).getText().matches("현재 시각 \\d{2}:\\d{2}:\\d{2}"));
                    check.same("starts on Korean current weekday", "화", (String) field(frame[0], "currentDay").get(frame[0]));
                    check.same("starts at current minute without seconds", 635, field(frame[0], "currentMinutes").getInt(frame[0]));
                    check.same("initial time label matches cursor", "10:35", ((JLabel) field(frame[0], "timeLabel").get(frame[0])).getText());
                    check.same("wall clock uses Korean timezone", "현재 시각 10:35:42", ((JLabel) field(frame[0], "clockLabel").get(frame[0])).getText());
                    check.truth("playback is initially stopped", !((Timer) field(frame[0], "timer").get(frame[0])).isRunning());
                    Map<?, ?> days = (Map<?, ?>) field(frame[0], "dayButtons").get(frame[0]);
                    check.truth("current weekday tab is selected", field(days.get("화"), "selected").getBoolean(days.get("화")));
                    SimulationSnapshot initial = (SimulationSnapshot) field(frame[0], "snapshot").get(frame[0]);
                    check.same("initial snapshot weekday", "화", initial.getDay());
                    check.same("initial snapshot minute", 635, initial.getTimeMinutes());
                    StatsPanel stats = (StatsPanel) field(frame[0], "statsPanel").get(frame[0]);
                    check.same("four summary cards above map", 4, stats.getSummaryPanel().getComponentCount());
                    checkDetailNavigation(check, frame[0], campus);
                    call(frame[0], "setDay", String.class, "화");
                    call(frame[0], "setDay", String.class, "월");
                    Set<?> pending = (Set<?>) field(frame[0], "pendingSeries").get(frame[0]);
                    check.same("two distinct pending days", 2, pending.size());
                    field(frame[0], "currentMinutes").setInt(frame[0], engine.getDayEndMinutes() - 1);
                    call(frame[0], "step", int.class, 1);
                    check.same("end minute remains on Monday", "월", (String) field(frame[0], "currentDay").get(frame[0]));
                    call(frame[0], "step", int.class, 1);
                    check.same("after end is Tuesday", "화", (String) field(frame[0], "currentDay").get(frame[0]));
                    check.same("next day begins at start", engine.getDayStartMinutes(), field(frame[0], "currentMinutes").getInt(frame[0]));
                    call(frame[0], "step", int.class, -1);
                    check.same("reverse wraps to Monday", "월", (String) field(frame[0], "currentDay").get(frame[0]));
                    check.same("reverse reaches inclusive end", engine.getDayEndMinutes(), field(frame[0], "currentMinutes").getInt(frame[0]));
                } catch (Exception failure) {
                    throw new RuntimeException(failure);
                }
            } });
            boolean[] done = {false};
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (!done[0] && System.nanoTime() < deadline) {
                Thread.sleep(20);
                SwingUtilities.invokeAndWait(new Runnable() { public void run() {
                    try {
                        done[0] = ((Set<?>) field(frame[0], "pendingSeries").get(frame[0])).isEmpty();
                    } catch (Exception failure) { throw new RuntimeException(failure); }
                } });
            }
            check.truth("workers release pending days", done[0]);
            check.same("exactly one computation per day",
                    2 * (engine.getDayEndMinutes() - engine.getDayStartMinutes() + 1), backgroundQueries.get());
            SwingUtilities.invokeAndWait(new Runnable() { public void run() {
                try {
                    check.same("both results cached", 2, ((Map<?, ?>) field(frame[0], "seriesCache").get(frame[0])).size());
                    call(frame[0], "setDay", String.class, "화");
                    check.truth("cached day starts no worker", ((Set<?>) field(frame[0], "pendingSeries").get(frame[0])).isEmpty());
                } catch (Exception failure) { throw new RuntimeException(failure); }
            } });
        } finally {
            SwingUtilities.invokeAndWait(new Runnable() { public void run() {
                if (frame[0] != null) {
                    try {
                        call(frame[0], "setPlaying", boolean.class, true);
                        check.truth("playback timer running before disposal", ((Timer) field(frame[0], "timer").get(frame[0])).isRunning());
                        ((Timer) field(frame[0], "minimumSizeTimer").get(frame[0])).start();
                        frame[0].dispose();
                        check.truth("wall clock stops on disposal", !((Timer) field(frame[0], "clockTimer").get(frame[0])).isRunning());
                        check.truth("playback stops on disposal", !((Timer) field(frame[0], "timer").get(frame[0])).isRunning());
                        check.truth("pending minimum size correction stops on disposal", !((Timer) field(frame[0], "minimumSizeTimer").get(frame[0])).isRunning());
                    } catch (Exception failure) {
                        frame[0].dispose();
                        throw new RuntimeException(failure);
                    }
                }
            } });
        }
    }

    private void checkStartupTimes(final Assertions check, final SimulationEngine engine) throws Exception {
        SwingUtilities.invokeAndWait(new Runnable() { public void run() {
            Object[][] cases = {
                {"2026-10-26T23:00:59Z", "화", 540, "조회 가능 범위 밖"},
                {"2026-10-27T12:00:00Z", "화", 1080, "조회 가능 범위 밖"},
                {"2026-10-27T00:00:00Z", "화", 540, ""},
                {"2026-10-27T09:00:00Z", "화", 1080, ""},
                {"2026-10-31T02:20:00Z", "토", 680, ""},
                {"2026-11-01T01:35:00Z", "월", 635, "일요일"},
                {"2026-10-31T15:01:00Z", "월", 540, "일요일"}
            };
            for (Object[] scenario : cases) {
                CampusFlowFrame frame = new CampusFlowFrame(engine, new CampusLayout(),
                        Clock.fixed(Instant.parse((String) scenario[0]), ZoneOffset.UTC), new CampusFlowFrame.TimeNotice() {
                            public void show(String message) { check.truth("unsupported weekday explained before replacement", message.contains("일요일 데이터") && message.contains("월요일")); }
                        });
                try {
                    check.same("startup weekday " + scenario[0], (String) scenario[1], (String) field(frame, "currentDay").get(frame));
                    check.same("startup boundary minute " + scenario[0], ((Integer) scenario[2]).intValue(), field(frame, "currentMinutes").getInt(frame));
                    JLabel notice = (JLabel) field(frame, "startupNoticeLabel").get(frame);
                    check.truth("startup adjustment notice " + scenario[0],
                            ((String) scenario[3]).isEmpty() ? !notice.isVisible()
                                    : notice.isVisible() && notice.getText().contains((String) scenario[3]));
                    if (notice.isVisible()) {
                        call(frame, "step", int.class, 1);
                        check.truth("manual navigation clears startup notice", !notice.isVisible());
                    }
                } catch (Exception failure) { throw new RuntimeException(failure); }
                finally { frame.dispose(); }
            }
        } });
    }

    private static class MutableClock extends Clock {
        private final Instant[] current;
        private final ZoneId zone;
        MutableClock(Instant instant) { this(new Instant[] {instant}, ZoneOffset.UTC); }
        private MutableClock(Instant[] current, ZoneId zone) { this.current = current; this.zone = zone; }
        public ZoneId getZone() { return zone; }
        public Clock withZone(ZoneId next) { return new MutableClock(current, next); }
        public Instant instant() { return current[0]; }
        void setInstant(String value) { current[0] = Instant.parse(value); }
    }

    private void checkTimeControls(final Assertions check, final Campus campus) throws Exception {
        final SimulationEngine engine = new SimulationEngine(campus, Collections.emptyList()) {
            @Override public int getDayStartMinutes() { return 521; }
            @Override public int getDayEndMinutes() { return 1340; }
        };
        SwingUtilities.invokeAndWait(new Runnable() { public void run() {
            final CampusFlowFrame[] frame = new CampusFlowFrame[1];
            final int[] sundayNotices = {0};
            MutableClock clock = new MutableClock(Instant.parse("2026-10-27T01:35:42Z"));
            frame[0] = new CampusFlowFrame(engine, new CampusLayout(), clock, new CampusFlowFrame.TimeNotice() {
                public void show(String message) {
                    sundayNotices[0]++;
                    try {
                        check.same("Sunday notice precedes replacing Saturday", "토", (String) field(frame[0], "currentDay").get(frame[0]));
                    } catch (Exception failure) { throw new RuntimeException(failure); }
                }
            });
            try {
                CampusFlowFrame window = frame[0];
                Map<?, ?> hours = (Map<?, ?>) field(window, "hourButtons").get(window);
                check.truth("08:00 disabled for 08:41 start", !((JButton) hours.get(8)).isEnabled());
                for (int hour = 9; hour <= 22; hour++) {
                    check.truth("hour inside range enabled " + hour, ((JButton) hours.get(hour)).isEnabled());
                }
                check.truth("no shortcut beyond data end", !hours.containsKey(23));
                int before = field(window, "currentMinutes").getInt(window);
                ((JButton) hours.get(8)).doClick(0);
                check.same("disabled hour does not seek", before, field(window, "currentMinutes").getInt(window));
                check.truth("disabled hour explains range", ((JButton) hours.get(8)).getToolTipText().contains("08:41"));
                FloorStackPanel floors = (FloorStackPanel) field(window, "floorPanel").get(window);
                call(window, "setMode", String.class, "floor");
                Building focused = campus.getBuildings().get(0);
                floors.setFocused(focused);
                call(window, "setPlaying", boolean.class, true);
                ((JButton) hours.get(13)).doClick(0);
                check.same("13 hour seeks to 13:00", 780, field(window, "currentMinutes").getInt(window));
                check.same("hour seek preserves weekday", "화", (String) field(window, "currentDay").get(window));
                check.truth("hour seek pauses playback", !((Timer) field(window, "timer").get(window)).isRunning());
                check.truth("exact hour selected", field(hours.get(13), "selected").getBoolean(hours.get(13)));
                call(window, "step", int.class, 1);
                check.truth("non-hour clears hour selection", !field(hours.get(13), "selected").getBoolean(hours.get(13)));
                JButton current = (JButton) field(window, "currentTimeButton").get(window);
                clock.setInstant("2026-10-30T23:10:45Z");
                call(window, "setPlaying", boolean.class, true);
                current.doClick(0);
                check.same("now button reads latest Korean weekday", "토", (String) field(window, "currentDay").get(window));
                check.same("early now clamps to data start", 521, field(window, "currentMinutes").getInt(window));
                JLabel notice = (JLabel) field(window, "startupNoticeLabel").get(window);
                check.truth("start adjustment reports applied day and time", notice.isVisible() && notice.getText().contains("시작 시각") && notice.getText().contains("토요일 08:41"));
                check.truth("now seek pauses playback", !((Timer) field(window, "timer").get(window)).isRunning());
                check.same("now seek preserves view", "floor", (String) field(window, "mode").get(window));
                check.truth("now seek preserves focused building", floors.getFocused() == focused);
                clock.setInstant("2026-10-31T14:50:01Z");
                current.doClick(0);
                check.same("late now clamps to data end", 1340, field(window, "currentMinutes").getInt(window));
                check.truth("end adjustment reports applied time", notice.getText().contains("종료 시각") && notice.getText().contains("22:20"));
                clock.setInstant("2026-11-01T01:15:00Z");
                current.doClick(0);
                check.same("Sunday explained once before now replacement", 1, sundayNotices[0]);
                check.same("Sunday now falls back to Monday", "월", (String) field(window, "currentDay").get(window));
                check.same("Sunday keeps in-range local minute", 615, field(window, "currentMinutes").getInt(window));
                check.truth("Sunday adjustment reports applied weekday", notice.getText().contains("월요일 10:15"));
                ((JButton) hours.get(13)).doClick(0);
                clock.setInstant("2026-11-02T03:45:00Z");
                Timer wallClock = (Timer) field(window, "clockTimer").get(window);
                wallClock.getActionListeners()[0].actionPerformed(new ActionEvent(wallClock, 0, "tick"));
                check.same("wall clock refresh does not overwrite manual seek", 780, field(window, "currentMinutes").getInt(window));
                current.doClick(0);
                check.same("now button explicitly applies latest minute", 765, field(window, "currentMinutes").getInt(window));
                SimulationSnapshot snapshot = (SimulationSnapshot) field(window, "snapshot").get(window);
                check.same("now snapshot matches cursor", 765, snapshot.getTimeMinutes());
                check.same("now time label matches cursor", "12:45", ((JLabel) field(window, "timeLabel").get(window)).getText());
                window.setSize(200, 100);
                check.truth("minimum window width enforced", window.getWidth() >= 1280);
                check.truth("minimum window height enforced", window.getHeight() >= 800);
            } catch (Exception failure) { throw new RuntimeException(failure); }
            finally { frame[0].dispose(); }
        } });
    }

    private void checkDetailNavigation(Assertions check, CampusFlowFrame frame, Campus campus) throws Exception {
        CampusMapPanel map = (CampusMapPanel) field(frame, "mapPanel").get(frame);
        FloorStackPanel floors = (FloorStackPanel) field(frame, "floorPanel").get(frame);
        JButton back = (JButton) field(frame, "backButton").get(frame);
        CampusMapPanel.BuildingListener listener =
                (CampusMapPanel.BuildingListener) field(map, "buildingListener").get(map);
        int minutes = field(frame, "currentMinutes").getInt(frame);

        listener.onBuildingSelected(campus.getBuildings().get(0));
        check.same("map opens floor detail", "floor", (String) field(frame, "mode").get(frame));
        check.truth("map detail exposes return immediately", back.isVisible());
        check.same("map detail names return destination", "← 건물 뷰", back.getText());
        back.doClick(0);
        check.same("map detail returns to map", "map", (String) field(frame, "mode").get(frame));
        check.truth("map return clears detail", floors.getFocused() == null);
        check.truth("map return hides button", !back.isVisible());

        call(frame, "setMode", String.class, "floor");
        floors.setSize(760, 560);
        BufferedImage image = new BufferedImage(760, 560, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try { floors.paint(graphics); } finally { graphics.dispose(); }
        floors.dispatchEvent(new MouseEvent(floors, MouseEvent.MOUSE_CLICKED,
                System.currentTimeMillis(), 0, 20, 20, 1, false));
        check.truth("floor card click opens detail", floors.getFocused() != null);
        check.truth("floor detail exposes return without time refresh", back.isVisible());
        check.same("floor detail names return destination", "← 전체 층 뷰", back.getText());
        back.doClick(0);
        check.same("floor detail returns to floor overview", "floor", (String) field(frame, "mode").get(frame));
        check.truth("floor return clears detail", floors.getFocused() == null);
        check.truth("floor return hides button", !back.isVisible());

        call(frame, "setMode", String.class, "map");
        listener.onBuildingSelected(campus.getBuildings().get(1));
        back.doClick(0);
        check.same("map origin replaces previous floor origin", "map", (String) field(frame, "mode").get(frame));
        check.same("navigation preserves simulation time", minutes, field(frame, "currentMinutes").getInt(frame));
    }

    private void checkStats(final Assertions check) throws Exception {
        SwingUtilities.invokeAndWait(new Runnable() { public void run() {
            Campus campus = new Campus();
            Building building = new Building("B", "본관", PlaceKind.LECTURE, 0, 0);
            campus.addBuilding(building);
            Floor first = new Floor("F1", building, "1", 100, 1);
            Floor second = new Floor("F2", building, "2", 100, 1);
            campus.addFloor(first);
            campus.addFloor(second);
            Link stair = new Link(LinkType.STAIR, first, second, 20, 40);
            Link walk = new Link(LinkType.WALK, first, second, 100, 0);
            campus.addLink(stair);
            campus.addLink(walk);
            CongestionAnalyzer analyzer = new CongestionAnalyzer();
            StatsPanel stats = new StatsPanel(campus, analyzer, 200);
            try {
                for (int count : new int[] {10, 31, 32, 50}) {
                    Occupancy occupancy = new Occupancy();
                    occupancy.addToLink(stair, count);
                    occupancy.addToLink(walk, 5);
                    stats.update(new SimulationSnapshot("월", 600, occupancy,
                            analyzer.findBottlenecks(campus.getLinks(), occupancy),
                            Collections.<String>emptyList(), 0, count + 5, 0,
                            Collections.<String, Integer>emptyMap()));
                    JPanel rows = (JPanel) field(stats, "stairs").get(stats);
                    String text = labelText(rows);
                    check.truth("active stair visible below and above threshold " + count, text.contains(stair.getName()));
                    check.truth("stair congestion threshold " + count, text.contains("혼잡") == (count >= 32));
                    check.truth("zero-capacity walk is not a bottleneck " + count, !analyzer.isBottleneck(walk, occupancy));
                }
                stats.update(new SimulationEngine(campus, Collections.emptyList()).snapshotAt("월", 600));
                check.truth("empty stairs explain current time", labelText((JPanel) field(stats, "stairs").get(stats)).contains("현재 계단 이동 인원이 없습니다"));
                check.truth("zero counts have no NaN", !labelText(stats.getSummaryPanel()).contains("NaN"));
                for (int queued : new int[] {3, 4, 0}) {
                    Occupancy occupancy = new Occupancy();
                    occupancy.addQueuedAt(first, queued);
                    WalkMetrics metrics = new WalkMetrics(walk,
                            new WalkScenario.Profile(3, 1, "검사 가정"), 0,
                            0, 0, 0, queued, 0, 0);
                    stats.update(new SimulationSnapshot("월", 600, occupancy,
                            Collections.<Link>emptyList(), Collections.<String>emptyList(),
                            0, queued, 0, Collections.<String, Integer>emptyMap(),
                            Collections.singletonMap(walk, metrics), "검사 시나리오"));
                    JPanel rows = (JPanel) field(stats, "walkQueues").get(stats);
                    String text = labelText(rows);
                    check.truth("scenario survives dashboard integration", text.contains("검사 시나리오"));
                    check.truth("queue updates independently of link occupancy", text.contains("진입 대기 " + queued + "명 포함"));
                    check.truth("queued-only links remain visible", queued == 0
                            ? text.contains("모델상 병목·진입 대기 없음") : text.contains(walk.getName()) && text.contains("예측 정체"));
                }
                stats.update(new SimulationEngine(campus, Collections.emptyList()).snapshotAt("월", 600));
                check.truth("baseline hides scenario card", !((JPanel) field(stats, "scenarioCard").get(stats)).isVisible());
            } catch (Exception failure) { throw new RuntimeException(failure); }
        } });
    }

    private String labelText(Container parent) {
        StringBuilder text = new StringBuilder();
        for (Component component : parent.getComponents()) {
            if (component instanceof JLabel) text.append(((JLabel) component).getText()).append(' ');
            if (component instanceof Container) text.append(labelText((Container) component));
        }
        return text.toString();
    }

    private void checkDetailMetadataGap(Assertions check) {
        Campus campus = new Campus();
        Building building = new Building("DETAIL", "본관", PlaceKind.LECTURE, 0, 0);
        campus.addBuilding(building);
        campus.addFloor(new Floor("DETAIL-1F", building, "1", 82, 2));
        campus.addFloor(new Floor("DETAIL-2F", building, "2", 555, 11));
        campus.addFloor(new Floor("DETAIL-3F", building, "3", 1200, 120));
        SimulationEngine engine = new SimulationEngine(campus, Collections.emptyList());
        FloorStackPanel panel = new FloorStackPanel(campus, new CongestionAnalyzer());
        panel.setSize(760, 260);
        panel.setFocused(building);
        panel.setSnapshot(engine.snapshotAt("월", 600));

        BufferedImage image = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        FontMetrics metrics;
        try {
            panel.paint(graphics);
            metrics = graphics.getFontMetrics(Theme.mono(Font.PLAIN, 11f));
        } finally {
            graphics.dispose();
        }
        int right = 14 + 720 - 16;
        String[] labels = {"정원 1200 · 강의실 120", "정원 555 · 강의실 11", "정원 82 · 강의실 2"};
        int left = right - metrics.stringWidth(labels[0]);
        int firstGlyph = detailMetadataStart(image, left, right, 54);
        check.truth("first metadata label is visible", firstGlyph >= left);
        for (int i = 0; i < labels.length; i++) {
            int y = 54 + i * 50;
            int labelX = right - metrics.stringWidth(labels[i]);
            check.same("floor metadata follows the actual text width at row " + y,
                    firstGlyph + labelX - left, detailMetadataStart(image, left, right, y));
            check.same("floor has space between its bar and metadata at row " + y,
                    Theme.PANEL.getRGB(), image.getRGB(left - 5, y + 9));
            check.same("floor bars keep the same width at row " + y,
                    Theme.SUNKEN.getRGB(), image.getRGB(left - 16, y + 9));
        }
    }

    private int detailMetadataStart(BufferedImage image, int left, int right, int y) {
        for (int x = left; x < right; x++) {
            for (int scanY = y + 4; scanY < y + 22; scanY++) {
                if (image.getRGB(x, scanY) != Theme.PANEL.getRGB()) return x;
            }
        }
        return -1;
    }

    private void checkPaint(Assertions check, FloorStackPanel panel) {
        Dimension before = panel.getPreferredSize();
        BufferedImage image = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try { panel.paint(graphics); } finally { graphics.dispose(); }
        check.truth("painting leaves preferred size unchanged", before.equals(panel.getPreferredSize()));
    }

    private Field field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private void call(Object object, String name, Class<?> type, Object value) throws Exception {
        Method method = object.getClass().getDeclaredMethod(name, type);
        method.setAccessible(true);
        method.invoke(object, value);
    }
}
