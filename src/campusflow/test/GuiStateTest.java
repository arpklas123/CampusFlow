package campusflow.test;

import campusflow.gui.CampusFlowFrame;
import campusflow.gui.FloorStackPanel;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.Floor;
import campusflow.model.PlaceKind;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;

import javax.swing.SwingUtilities;
import javax.swing.JLabel;
import javax.swing.Timer;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.ComponentEvent;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

public class GuiStateTest implements TestSuite {
    public String getName() { return "Swing layout / day workers / time boundaries"; }

    public void run(Assertions check) throws Exception {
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
        CampusFlowFrame[] frame = new CampusFlowFrame[1];
        try {
            SwingUtilities.invokeAndWait(new Runnable() { public void run() {
                frame[0] = new CampusFlowFrame(engine, new CampusLayout());
                try {
                    check.truth("wall clock starts independently", ((Timer) field(frame[0], "clockTimer").get(frame[0])).isRunning());
                    check.truth("wall clock displays seconds", ((JLabel) field(frame[0], "clockLabel").get(frame[0])).getText().matches("현재 시각 \\d{2}:\\d{2}:\\d{2}"));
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
