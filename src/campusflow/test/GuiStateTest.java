package campusflow.test;

import campusflow.gui.CampusFlowFrame;
import campusflow.gui.CampusMapPanel;
import campusflow.gui.FloorStackPanel;
import campusflow.gui.StatsPanel;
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

import javax.swing.SwingUtilities;
import javax.swing.JLabel;
import javax.swing.Timer;
import javax.swing.JPanel;
import javax.swing.JButton;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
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
        } });
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("         JFrame checks skipped: headless environment");
            return;
        }
        checkStartupTimes(check, new SimulationEngine(campus, Collections.emptyList()));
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
                        frame[0].dispose();
                        check.truth("wall clock stops on disposal", !((Timer) field(frame[0], "clockTimer").get(frame[0])).isRunning());
                        check.truth("playback stops on disposal", !((Timer) field(frame[0], "timer").get(frame[0])).isRunning());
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
                {"2026-10-26T23:00:59Z", "화", 540, "조회 범위 밖"},
                {"2026-10-27T12:00:00Z", "화", 1080, "조회 범위 밖"},
                {"2026-10-27T00:00:00Z", "화", 540, ""},
                {"2026-10-27T09:00:00Z", "화", 1080, ""},
                {"2026-10-31T02:20:00Z", "토", 680, ""},
                {"2026-11-01T01:35:00Z", "월", 635, "일요일"},
                {"2026-10-31T15:01:00Z", "월", 540, "일요일"}
            };
            for (Object[] scenario : cases) {
                CampusFlowFrame frame = new CampusFlowFrame(engine, new CampusLayout(),
                        Clock.fixed(Instant.parse((String) scenario[0]), ZoneOffset.UTC));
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
