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
import campusflow.simulation.WalkMetrics;
import campusflow.simulation.query.QueryConversation;
import campusflow.simulation.query.QueryFlow;
import campusflow.simulation.query.QueryDataContext;
import campusflow.simulation.query.QueryPrompt;
import campusflow.simulation.query.QueryScreenContext;
import campusflow.simulation.query.QueryService;
import campusflow.simulation.query.QueryValidator;
import campusflow.model.WalkScenario;

import javax.swing.SwingUtilities;
import javax.swing.JLabel;
import javax.swing.Timer;
import javax.swing.JPanel;
import javax.swing.JButton;
import javax.swing.JTextField;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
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

public class GuiStateTest implements TestSuite {
    public String getName() { return "Swing layout / weekday controls / time boundaries"; }

    public void run(Assertions check) throws Exception {
        checkStats(check);
        checkMapGestures(check);
        Campus campus = new Campus();
        for (int i = 0; i < 4; i++) {
            Building building = new Building("B" + i, "Hall" + i, PlaceKind.LECTURE, 0, 0);
            campus.addBuilding(building);
            campus.addFloor(new Floor("F" + i, building, "1", 100, 1));
        }
        SimulationEngine engine = new SimulationEngine(campus, Collections.emptyList());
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
            check.truth("detail reserves headings, floor card and footer before painting", panel.getPreferredSize().height >= 220);
            checkPaint(check, panel);
            panel.setFocused(null);
            check.truth("grid height restored", panel.getPreferredSize().height > wideHeight);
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
                CampusLayout layout = new CampusLayout();
                Building first = campus.getBuildings().get(0);
                layout.addPlace(new CampusLayout.Place(first.getName(), PlaceKind.LECTURE, first.getName(), 0, 0));
                frame[0] = new CampusFlowFrame(engine, layout,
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
                    check.same("five weekday buttons", 5, days.size());
                    check.truth("Saturday has no weekday button", !days.containsKey("토"));
                    check.truth("current weekday tab is selected", field(days.get("화"), "selected").getBoolean(days.get("화")));
                    SimulationSnapshot initial = (SimulationSnapshot) field(frame[0], "snapshot").get(frame[0]);
                    check.same("initial snapshot weekday", "화", initial.getDay());
                    check.same("initial snapshot minute", 635, initial.getTimeMinutes());
                    StatsPanel stats = (StatsPanel) field(frame[0], "statsPanel").get(frame[0]);
                    check.same("four summary cards above map", 4, stats.getSummaryPanel().getComponentCount());
                    checkFloatingChat(check, frame[0], campus.getBuildings().get(0));
                    checkDetailNavigation(check, frame[0], campus);
                    call(frame[0], "setDay", String.class, "화");
                    call(frame[0], "setDay", String.class, "월");
                    field(frame[0], "currentMinutes").setInt(frame[0], engine.getDayEndMinutes() - 1);
                    call(frame[0], "step", int.class, 1);
                    check.same("end minute remains on Monday", "월", (String) field(frame[0], "currentDay").get(frame[0]));
                    call(frame[0], "step", int.class, 1);
                    check.same("after end is Tuesday", "화", (String) field(frame[0], "currentDay").get(frame[0]));
                    check.same("next day begins at start", engine.getDayStartMinutes(), field(frame[0], "currentMinutes").getInt(frame[0]));
                    call(frame[0], "step", int.class, -1);
                    check.same("reverse wraps to Monday", "월", (String) field(frame[0], "currentDay").get(frame[0]));
                    check.same("reverse reaches inclusive end", engine.getDayEndMinutes(), field(frame[0], "currentMinutes").getInt(frame[0]));
                    call(frame[0], "step", int.class, -engine.getDayEndMinutes());
                    check.same("reverse from Monday skips the weekend", "금", (String) field(frame[0], "currentDay").get(frame[0]));
                    call(frame[0], "step", int.class, 1);
                    check.same("playback after Friday skips the weekend", "월", (String) field(frame[0], "currentDay").get(frame[0]));
                } catch (Exception failure) {
                    throw new RuntimeException(failure);
                }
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

    private void checkFloatingChat(Assertions check, CampusFlowFrame frame, Building building) throws Exception {
        Map<?, ?> views = (Map<?, ?>) field(frame, "viewButtons").get(frame);
        JPanel history = (JPanel) field(frame, "chatHistory").get(frame);
        Container layer = (Container) field(frame, "floatingChat").get(frame);
        JPanel popup = (JPanel) field(layer, "popup").get(layer);
        JButton launch = (JButton) field(layer, "launcher").get(layer);
        JButton close = (JButton) field(layer, "close").get(layer);
        JButton reset = (JButton) field(layer, "reset").get(layer);
        Component map = (Component) field(frame, "mapPanel").get(frame);
        Component clock = (Component) field(frame, "timeLabel").get(frame);
        Component stats = (Component) field(frame, "statsPanel").get(frame);
        Container clockParent = clock.getParent();
        Container statsParent = stats.getParent();

        frame.setSize(1280, 800);
        frame.addNotify();
        frame.validate();
        check.truth("launcher is visible and popup is initially closed", launch.isVisible() && !popup.isVisible());
        check.truth("launcher is at the bottom right", launch.getX() > 800
                && launch.getY() + launch.getHeight() == layer.getHeight());
        launch.doClick(0);
        check.truth("popup opens on top of the visible map", popup.isVisible() && map.isVisible() && !launch.isVisible());
        check.truth("popup fits above the time controls", popup.getX() >= 0 && popup.getY() >= 0
                && popup.getY() + popup.getHeight() == layer.getHeight()
                && !SwingUtilities.isDescendingFrom(clock, layer));
        check.same("chat header shows the simulation cursor", "화요일 10:35 · 시뮬레이션 기준",
                ((JLabel) field(layer, "context").get(layer)).getText());
        check.truth("time controls and stats remain in place",
                clock.getParent() == clockParent && stats.getParent() == statsParent);
        check.same("only simulation views appear as tabs", 2, views.size());
        JPanel suggestions = (JPanel) field(history, "suggestions").get(history);
        ((JButton) suggestions.getComponent(2)).doClick(0);
        check.same("comparison suggestion reaches floating input", "월요일 11:00과 13:00 공학관 층별 점유율 비교해줘",
                ((JTextField) field(history, "input").get(history)).getText());
        Method addQuestion = history.getClass().getDeclaredMethod("addQuestion", String.class, String.class);
        addQuestion.setAccessible(true);
        addQuestion.invoke(history, "교내 혼잡도", "화요일 10:35");
        close.doClick(0);
        check.truth("closing the popup restores the launcher and leaves the map", launch.isVisible()
                && !popup.isVisible() && map.isVisible());
        launch.doClick(0);
        check.same("reopening preserves conversation", 1, field(history, "questionCount").getInt(history));
        call(frame, "step", int.class, 1);
        check.same("time controls update the open popup", "화요일 10:36 · 시뮬레이션 기준",
                ((JLabel) field(layer, "context").get(layer)).getText());
        QueryFlow flow = (QueryFlow) field(frame, "queryFlow").get(frame);
        QueryPrompt prompt = (QueryPrompt) field(frame, "queryPrompt").get(frame);
        Field conversation = field(frame, "chatConversation");
        QueryConversation.Interpreter noNetwork = new QueryConversation.Interpreter() {
            @Override public String interpret(String ignored) {
                throw new AssertionError("대화 초기화 검증에서 모델을 호출했습니다.");
            }
        };
        QueryScreenContext screen = new QueryScreenContext("화", 636);
        QueryConversation.Turn seeded = new QueryConversation()
                .answer(building.getName() + " 11시 화", screen, prompt, flow, noNetwork);
        check.truth("verified chat state is available before reset", seeded.answer().getFirstQuery() != null);
        conversation.set(frame, seeded.conversation());
        reset.doClick(0);
        check.same("explicit reset clears conversation", 0, field(history, "questionCount").getInt(history));
        QueryConversation afterReset = (QueryConversation) conversation.get(frame);
        QueryFlow.ChatAnswer followUp = afterReset.answer("그럼 " + building.getName() + "은?",
                screen, prompt, flow, noNetwork).answer();
        check.truth("clearing the popup also clears the verified query context",
                followUp.getFirstQuery() == null && followUp.getSummary().contains("이어받을"));
        call(frame, "step", int.class, -1);
        check.truth("opening chat does not initialize the HTTP client",
                field(frame, "sunmoonChat").get(frame) == null);
        addQuestion.invoke(history, "Hall0 1층 혼잡도", "화요일 10:35");
        QueryFlow.ChatAnswer answer = new QueryConversation().answerSemantic("Hall0 1층 혼잡도 좀 볼까?",
                screen, prompt, flow, new QueryConversation.Interpreter() {
                    @Override public String interpret(String ignored) {
                        return "{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"Hall0\",\"floor\":\"F0\","
                                + "\"at\":{\"day\":\"화\",\"clock\":\"10:35\"},\"metric\":\"occupancy_ratio\"}";
                    }
                }).answer();
        call(history, "showAnswer", QueryFlow.ChatAnswer.class, answer);
        JButton mapButton = findButton(history, "지도에서 Hall0 위치 보기");
        JButton floorButton = findButton(history, "Hall0 층별 상세 보기");
        check.truth("answer shows both destinations without an evidence toggle",
                mapButton != null && floorButton != null && findButton(history, "근거 펼치기") == null);
        JLabel notice = (JLabel) field(frame, "startupNoticeLabel").get(frame);
        notice.setText("조회 가능 시각 안내");
        notice.setVisible(true);
        frame.validate();
        Rectangle popupBounds = popup.getBounds();
        Rectangle mapBounds = map.getBounds();
        BufferedImage before = paintMap(map);
        int centerX = (int) Math.round(field(map, "offsetX").getDouble(map));
        int centerY = (int) Math.round(field(map, "offsetY").getDouble(map));
        Method radiusOf = map.getClass().getDeclaredMethod("radiusOf", Building.class);
        radiusOf.setAccessible(true);
        int radius = (Integer) radiusOf.invoke(map, building);
        floorButton.doClick(0);
        frame.validate();
        mapButton.doClick(0);
        frame.validate();
        check.truth("map navigation keeps chatbot open at the same size and highlights the building",
                popup.isVisible() && !launch.isVisible() && popupBounds.equals(popup.getBounds())
                        && map.isVisible() && field(map, "selectedBuilding").get(map) == building);
        check.truth("map navigation keeps the map viewport unchanged", mapBounds.equals(map.getBounds()));
        Rectangle changes = changedPixels(before, paintMap(map));
        Rectangle nodeBounds = new Rectangle(centerX - radius - 2, centerY - radius - 2, 2 * radius + 5, 2 * radius + 5);
        check.truth("building selection only changes pixels inside the original node outline",
                !changes.isEmpty() && nodeBounds.contains(changes));
        floorButton.doClick(0);
        frame.validate();
        FloorStackPanel floors = (FloorStackPanel) field(frame, "floorPanel").get(frame);
        check.truth("floor navigation keeps chatbot open at the same size and selects the destination building",
                popup.isVisible() && !launch.isVisible() && popupBounds.equals(popup.getBounds())
                        && floors.getFocused() == building);
        check.same("answer navigation switches to the floor view", "floor", (String) field(frame, "mode").get(frame));
        ((JButton) views.get("map")).doClick(0);
        checkSnapshotCards(check, history);
        Component handle = ((JPanel) popup.getComponent(0)).getComponent(1);
        int originalX = popup.getX();
        int originalY = popup.getY();
        int originalWidth = popup.getWidth();
        int originalHeight = popup.getHeight();
        long now = System.currentTimeMillis();
        handle.dispatchEvent(new java.awt.event.MouseEvent(handle, java.awt.event.MouseEvent.MOUSE_PRESSED,
                now, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, 20, 20, 1, false, java.awt.event.MouseEvent.BUTTON1));
        handle.dispatchEvent(new java.awt.event.MouseEvent(handle, java.awt.event.MouseEvent.MOUSE_DRAGGED,
                now, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, -100, -30, 0, false, java.awt.event.MouseEvent.NOBUTTON));
        handle.dispatchEvent(new java.awt.event.MouseEvent(handle, java.awt.event.MouseEvent.MOUSE_RELEASED,
                now, 0, 20, 20, 1, false, java.awt.event.MouseEvent.BUTTON1));
        check.same("dragging header moves popup horizontally", originalX - 120, popup.getX());
        check.same("dragging header moves popup upward", originalY - 50, popup.getY());
        check.truth("dragging preserves popup size", popup.getWidth() == originalWidth && popup.getHeight() == originalHeight);
        handle.dispatchEvent(new java.awt.event.MouseEvent(handle, java.awt.event.MouseEvent.MOUSE_PRESSED,
                now, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, 20, 20, 1, false, java.awt.event.MouseEvent.BUTTON1));
        handle.dispatchEvent(new java.awt.event.MouseEvent(handle, java.awt.event.MouseEvent.MOUSE_DRAGGED,
                now, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, 20, 50, 0, false, java.awt.event.MouseEvent.NOBUTTON));
        handle.dispatchEvent(new java.awt.event.MouseEvent(handle, java.awt.event.MouseEvent.MOUSE_RELEASED,
                now, 0, 20, 20, 1, false, java.awt.event.MouseEvent.BUTTON1));
        check.same("dragging header moves popup downward", originalY - 20, popup.getY());
        Rectangle moved = popup.getBounds();
        close.doClick(0);
        launch.doClick(0);
        layer.doLayout();
        check.truth("reopening preserves dragged location", moved.equals(popup.getBounds()));
        layer.setSize(320, 280);
        layer.doLayout();
        check.truth("resizing keeps the entire chatbot inside the viewport", new Rectangle(0, 0, 320, 280).contains(popup.getBounds()));
        frame.validate();
        close.doClick(0);
    }

    private void checkSnapshotCards(Assertions check, JPanel history) throws Exception {
        Campus campus = new Campus();
        Building hall = new Building("HALL", "테스트관", PlaceKind.LECTURE, 0, 0);
        Building gate = new Building("GATE", "테스트 교문", PlaceKind.GATE, 20, 0);
        campus.addBuilding(hall);
        campus.addBuilding(gate);
        Floor one = new Floor("HALL-1F", hall, "1", 100, 2);
        Floor two = new Floor("HALL-2F", hall, "2", 100, 2);
        Floor entry = new Floor("GATE-1F", gate, "1", 0, 0);
        campus.addFloor(one);
        campus.addFloor(two);
        campus.addFloor(entry);
        Link stair = new Link(LinkType.STAIR, one, two, 10, 80);
        Link walk = new Link(LinkType.WALK, entry, one, 20, 0);
        campus.addLink(stair);
        campus.addLink(walk);
        final Occupancy occupancy = new Occupancy();
        occupancy.addToFloor(one, 47);
        occupancy.addToLink(stair, 13);
        final WalkMetrics walkMetrics = new WalkMetrics(walk, new WalkScenario.Profile(3, 2, "테스트 근거"),
                0, 0, 0, 0, 2, 5, 0);
        SimulationEngine engine = new SimulationEngine(campus, Collections.emptyList()) {
            @Override public SimulationSnapshot snapshotAt(String day, int minute) {
                return new SimulationSnapshot(day, minute, occupancy, Collections.emptyList(), Collections.emptyList(),
                        47, 20, 0, Collections.emptyMap(), Map.of(walk, walkMetrics), "");
            }
        };
        CampusLayout layout = new CampusLayout();
        QueryFlow flow = new QueryFlow(new QueryValidator(campus, layout),
                new QueryService(campus, engine, engine.getCongestionAnalyzer(), QueryDataContext.localCsv(), layout));
        JPanel transcript = (JPanel) field(history, "transcript").get(history);
        QueryFlow.ChatAnswer walkAnswer = flow.answerForChat(
                "{\"query_type\":\"current_summary\",\"use_screen_time\":true,\"metric\":\"count\",\"targets\":[\"walk\"]}",
                new QueryScreenContext("화", 660, null, walk));
        int walkRow = transcript.getComponentCount();
        call(history, "showAnswer", QueryFlow.ChatAnswer.class, walkAnswer);
        String walkText = labelText((Container) transcript.getComponent(walkRow));
        check.truth("walk with zero moving people still shows total and directional queues in the Swing card",
                walkText.contains("이동 0명 · 진입 대기 7명") && walkText.contains("시작점 2명 · 끝점 5명"));
        check.truth("walk card hides internal IDs and scenario sources",
                !walkText.contains("ENGINE-LINK") && !walkText.contains("테스트 근거"));

        QueryFlow.ChatAnswer multiAnswer = flow.answerForChat(
                "{\"query_type\":\"snapshot_rank\",\"building_id\":\"HALL\",\"day\":\"화\",\"time\":\"11:00\","
                        + "\"metric\":\"occupancy_ratio\",\"targets\":[\"floor\",\"stair\"]}", null);
        int multiRow = transcript.getComponentCount();
        call(history, "showAnswer", QueryFlow.ChatAnswer.class, multiAnswer);
        String multiText = labelText((Container) transcript.getComponent(multiRow));
        check.truth("the same Swing card contains floor and stair metrics",
                multiText.contains("47명 / 100명") && multiText.contains("13명 / 80명")
                        && multiText.contains("계단") && multiText.contains("층"));
    }

    private JButton findButton(Container parent, String text) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JButton button && text.equals(button.getText())) return button;
            if (child instanceof Container container) {
                JButton match = findButton(container, text);
                if (match != null) return match;
            }
        }
        return null;
    }

    private BufferedImage paintMap(Component map) {
        BufferedImage image = new BufferedImage(map.getWidth(), map.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try { map.paint(graphics); } finally { graphics.dispose(); }
        return image;
    }

    private Rectangle changedPixels(BufferedImage before, BufferedImage after) {
        if (before.getWidth() != after.getWidth() || before.getHeight() != after.getHeight()) {
            return new Rectangle(0, 0, Math.max(before.getWidth(), after.getWidth()),
                    Math.max(before.getHeight(), after.getHeight()));
        }
        Rectangle bounds = new Rectangle(0, 0, -1, -1);
        for (int y = 0; y < before.getHeight(); y++) {
            for (int x = 0; x < before.getWidth(); x++) {
                if (before.getRGB(x, y) != after.getRGB(x, y)) bounds.add(new Rectangle(x, y, 1, 1));
            }
        }
        return bounds;
    }

    private void checkStartupTimes(final Assertions check, final SimulationEngine engine) throws Exception {
        SwingUtilities.invokeAndWait(new Runnable() { public void run() {
            Object[][] cases = {
                {"2026-10-26T23:00:59Z", "화", 540, "조회 가능 범위 밖"},
                {"2026-10-27T12:00:00Z", "화", 1080, "조회 가능 범위 밖"},
                {"2026-10-27T00:00:00Z", "화", 540, ""},
                {"2026-10-27T09:00:00Z", "화", 1080, ""},
                {"2026-10-31T02:20:00Z", "월", 680, "주말 화면"},
                {"2026-11-01T01:35:00Z", "월", 635, "주말 화면"},
                {"2026-10-31T15:01:00Z", "월", 540, "주말 화면"}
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
                        check.same("Sunday notice preserves the prior displayed day", "월", (String) field(frame[0], "currentDay").get(frame[0]));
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
                check.same("Saturday now opens Monday", "월", (String) field(window, "currentDay").get(window));
                check.same("early now clamps to data start", 521, field(window, "currentMinutes").getInt(window));
                JLabel notice = (JLabel) field(window, "startupNoticeLabel").get(window);
                check.truth("start adjustment reports applied day and time", notice.isVisible() && notice.getText().contains("시작 시각") && notice.getText().contains("월요일 08:41"));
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

    private void checkMapGestures(final Assertions check)throws Exception {
        final Campus campus=new Campus();
        final Building a=new Building("A","A",PlaceKind.LECTURE,0,0),b=new Building("B","B",PlaceKind.LECTURE,600,400);
        campus.addBuilding(a);campus.addBuilding(b);
        campusflow.model.Floor one=new campusflow.model.Floor("A-1F",a,"1",100,1),two=new campusflow.model.Floor("B-1F",b,"1",100,1);
        campus.addFloor(one);campus.addFloor(two);
        final campusflow.model.Link walk=new campusflow.model.Link(campusflow.model.LinkType.WALK,one,two,720,0);campus.addLink(walk);
        final CampusLayout layout=new CampusLayout();
        CampusLayout.Place pa=new CampusLayout.Place("A",PlaceKind.LECTURE,"A",0,0),pb=new CampusLayout.Place("B",PlaceKind.LECTURE,"B",600,400);
        layout.addPlace(pa);layout.addPlace(pb);layout.addWalk("A","B");
        final SimulationEngine engine=new SimulationEngine(campus,Collections.<campusflow.model.Student>emptyList());
        SwingUtilities.invokeAndWait(new Runnable(){public void run(){try {
            CampusMapPanel panel=new CampusMapPanel(campus,layout,new CongestionAnalyzer());panel.setSize(800,600);panel.doLayout();panel.setSnapshot(engine.snapshotAt("월",600));
            final int[] clicks={0};panel.setBuildingListener(new CampusMapPanel.BuildingListener(){public void onBuildingSelected(Building building){clicks[0]++;}});
            java.awt.Point before=mapPoint(panel,0,0);
            panel.dispatchEvent(new java.awt.event.MouseWheelEvent(panel,MouseEvent.MOUSE_WHEEL,0,0,before.x,before.y,0,false,java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL,1,-2));
            java.awt.Point after=mapPoint(panel,0,0);
            check.truth("지도 휠 확대는 포인터 아래 위치 보존",before.distance(after)<=1.5);
            check.truth("휠 확대 적용",field(panel,"zoom").getDouble(panel)>1);
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_CLICKED,after.x,after.y));
            check.same("확대 후에도 건물 클릭 일치",1,clicks[0]);
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_PRESSED,after.x,after.y));
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_DRAGGED,after.x+50,after.y+25));
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_RELEASED,after.x+50,after.y+25));
            java.awt.Point moved=mapPoint(panel,0,0);
            check.truth("드래그 이동 좌표 반영",Math.abs(moved.x-after.x-50)<=1&&Math.abs(moved.y-after.y-25)<=1);
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_CLICKED,moved.x,moved.y));
            check.same("드래그 완료를 건물 클릭으로 처리하지 않음",1,clicks[0]);
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_PRESSED,moved.x,moved.y));
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_RELEASED,moved.x,moved.y));
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_CLICKED,moved.x,moved.y));
            check.same("드래그 뒤 다음 일반 클릭은 정상",2,clicks[0]);
            double zoom=field(panel,"zoom").getDouble(panel);panel.setSnapshot(engine.snapshotAt("월",601));
            check.near("재생 스냅샷 갱신에도 배율 유지",zoom,field(panel,"zoom").getDouble(panel),0);
            for(int i=0;i<30;i++)panel.zoomIn();
            check.near("지도 확대 상한",4,field(panel,"zoom").getDouble(panel),0);
            check.truth("최대 배율의 확대 버튼 비활성",!((JButton)field(panel,"zoomIn").get(panel)).isEnabled());
            for(int i=0;i<40;i++)panel.zoomOut();
            check.near("지도 축소 하한",.5,field(panel,"zoom").getDouble(panel),0);
            check.truth("최소 배율의 축소 버튼 비활성",!((JButton)field(panel,"zoomOut").get(panel)).isEnabled());
            ((JButton)field(panel,"fitView").get(panel)).doClick(0);
            check.truth("전체 맞춤은 초기 좌표와 배율 복구",mapPoint(panel,0,0).distance(before)<=1&&field(panel,"zoom").getDouble(panel)==1&&field(panel,"panX").getDouble(panel)==0&&field(panel,"panY").getDouble(panel)==0);
            check.same("전체 맞춤 배율 표시","100%",((JLabel)field(panel,"zoomLabel").get(panel)).getText());
            java.awt.Point hidden=mapPoint(panel,600,400);
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_CLICKED,hidden.x,hidden.y));
            check.same("범례 뒤 건물 클릭 차단",2,clicks[0]);
            JButton legendToggle=(JButton)field(panel,"legendToggle").get(panel);
            legendToggle.doClick(0);
            check.same("범례 접기 버튼 문구", "범례 펼치기", legendToggle.getText());
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_CLICKED,hidden.x,hidden.y));
            check.same("접은 범례가 차지하던 지도는 선택 가능",3,clicks[0]);
            panel.setSnapshot(engine.snapshotAt("월",602));panel.setSize(900,650);panel.doLayout();
            check.truth("스냅샷 갱신과 창 크기 변경에도 접힘 유지",!field(panel,"legendExpanded").getBoolean(panel));
            check.truth("접힌 범례 버튼은 오른쪽 아래 유지",legendToggle.getX()+legendToggle.getWidth()==884&&legendToggle.getY()+legendToggle.getHeight()==634);
            panel.setSize(800,600);panel.doLayout();legendToggle.doClick(0);
            check.same("범례 다시 펼치기 문구", "접기", legendToggle.getText());
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_CLICKED,hidden.x,hidden.y));
            check.same("펼친 범례 뒤 지도 클릭은 다시 차단",3,clicks[0]);
            for(int i=0;i<8;i++)panel.zoomIn();
            call(panel,"highlightBuilding",Building.class,b);
            java.awt.Point revealed=mapPoint(panel,600,400);
            check.truth("조회 버튼으로 지정한 건물이 확대 화면에 보임",revealed.x>0&&revealed.x<800&&revealed.y>0&&revealed.y<600);
            check.truth("확대 상태에서 조회 대상 선택 보존",field(panel,"selectedBuilding").get(panel)==b);
            panel.resetView();
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_PRESSED,200,180));
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_DRAGGED,100000,100000));
            panel.dispatchEvent(mapMouse(panel,MouseEvent.MOUSE_RELEASED,100000,100000));
            check.truth("과도한 드래그는 화면을 잃지 않게 제한",Math.abs(field(panel,"panX").getDouble(panel))<800&&Math.abs(field(panel,"panY").getDouble(panel))<600);
            CampusMapPanel empty=new CampusMapPanel(new Campus(),new CampusLayout(),new CongestionAnalyzer());empty.setSize(800,600);empty.zoomIn();empty.zoomOut();empty.resetView();
            check.truth("배치 미제공이면 확대 조작 비활성",!((JButton)field(empty,"zoomIn").get(empty)).isEnabled());
        }catch(Exception failure){throw new RuntimeException(failure);}}});
    }

    private MouseEvent mapMouse(CampusMapPanel panel,int id,int x,int y) {
        return new MouseEvent(panel,id,0,id==MouseEvent.MOUSE_DRAGGED?java.awt.event.InputEvent.BUTTON1_DOWN_MASK:0,x,y,1,false,id==MouseEvent.MOUSE_DRAGGED?MouseEvent.NOBUTTON:MouseEvent.BUTTON1);
    }

    private java.awt.Point mapPoint(CampusMapPanel panel,int x,int y)throws Exception {
        Method update=CampusMapPanel.class.getDeclaredMethod("updateTransform");update.setAccessible(true);update.invoke(panel);
        Method px=CampusMapPanel.class.getDeclaredMethod("px",int.class),py=CampusMapPanel.class.getDeclaredMethod("py",int.class);px.setAccessible(true);py.setAccessible(true);
        return new java.awt.Point((Integer)px.invoke(panel,x),(Integer)py.invoke(panel,y));
    }

    private String labelText(Container parent) {
        StringBuilder text = new StringBuilder();
        for (Component component : parent.getComponents()) {
            if (component instanceof JLabel) text.append(((JLabel) component).getText()).append(' ');
            if (component instanceof JTextComponent) text.append(((JTextComponent) component).getText()).append(' ');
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
