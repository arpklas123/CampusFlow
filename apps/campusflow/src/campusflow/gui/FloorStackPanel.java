package campusflow.gui;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Elevator;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.elevator.ElevatorCarSnapshot;

import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.Timer;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 층 단위 화면. 건물마다 층을 아래에서 위로 쌓는다.
 *
 * 굵은 막대가 층 점유율, 그 사이 가는 막대가 계단 통행량이다. 둘을 한 스택에 번갈아
 * 쌓아 별도 화면으로 나누지 않는다 — 층에 사람이 차는 것과 계단으로 사람이 지나는 것은
 * 같은 순간에 일어나는 일이기 때문이다.
 *
 * 건물 하나를 고르면 그 건물만 크게 본다.
 */
public class FloorStackPanel extends JPanel implements Scrollable {
    private static final int CARD_WIDTH = 236;
    private static final int CARD_GAP = 12;
    private static final int PADDING = 14;
    private static final int HEADER = 30;
    private static final int FLOOR_ROW = 16;
    private static final int STAIR_ROW = 6;
    private static final int LABEL_WIDTH = 30;
    private static final int VALUE_WIDTH = 60;

    // 상세 보기 치수
    private static final int DETAIL_TOP = 126;
    private static final int DETAIL_PITCH = 84;
    private static final int DETAIL_CARD = 68;
    private int detailPitch = DETAIL_PITCH;
    private int detailCard = DETAIL_CARD;
    private static final int DETAIL_LANE = 84;
    private static final int QUEUE_WIDTH = 82;
    private static final int DETAIL_FOOTER = 82;

    private final Campus campus;
    private final CampusLayout layout;
    private final CongestionAnalyzer analyzer;
    private final Map<Rectangle, Building> hitBoxes = new HashMap<Rectangle, Building>();

    private SimulationSnapshot snapshot;
    private Building focused;
    private final Map<Elevator, Double> animationOrigins = new HashMap<Elevator, Double>();
    private long animationStarted;
    private long lastSnapshotNanos;
    private double animationDurationNanos = 180000000.0;
    private final Timer cabinAnimation = new Timer(16, new ActionListener() {
        @Override
        public void actionPerformed(ActionEvent event) {
            if (!isShowing() || System.nanoTime() - animationStarted >= animationDurationNanos) {
                cabinAnimation.stop();
                animationOrigins.clear();
            }
            repaint();
        }
    });

    public FloorStackPanel(Campus campus, CongestionAnalyzer analyzer) {
        this(campus, analyzer, new CampusLayout());
    }

    public FloorStackPanel(Campus campus, CongestionAnalyzer analyzer, CampusLayout layout) {
        this.campus = campus;
        this.layout = layout;
        this.analyzer = analyzer;
        setPreferredSize(new Dimension(760, 560));
        setBackground(Theme.GROUND);
        setOpaque(true);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                updateContentHeight();
            }
        });
        updateContentHeight();

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (focused != null) return;
                for (Map.Entry<Rectangle, Building> entry : hitBoxes.entrySet()) {
                    if (entry.getKey().contains(event.getPoint())) {
                        setFocused(entry.getValue());
                        return;
                    }
                }
            }
        });
    }

    private String buildingDisplayName(Building building) {
        CampusLayout.Place place = layout.findByBuilding(building.getName());
        return place == null ? building.getName() : place.getDisplayName();
    }

    public void setSnapshot(SimulationSnapshot snapshot) {
        boolean wasEvents = this.snapshot != null && !this.snapshot.getElevatorStates().isEmpty();
        long now = System.nanoTime();
        boolean animate = isShowing() && this.snapshot != null && snapshot != null
                && this.snapshot.getDay().equals(snapshot.getDay())
                && snapshot.getTimeSeconds() > this.snapshot.getTimeSeconds()
                && snapshot.getTimeSeconds() - this.snapshot.getTimeSeconds() <= 60.001;
        Map<Elevator, Double> origins = new HashMap<Elevator, Double>();
        if (animate) {
            for (Map.Entry<Elevator, ElevatorCarSnapshot> entry : snapshot.getElevatorStates().entrySet()) {
                ElevatorCarSnapshot previous = this.snapshot.getElevatorStates().get(entry.getKey());
                if (previous != null) origins.put(entry.getKey(), displayedLevel(entry.getKey(), previous));
            }
        }
        cabinAnimation.stop();
        animationOrigins.clear();
        animationOrigins.putAll(origins);
        animationDurationNanos = Math.max(16000000.0, Math.min(180000000.0,
                lastSnapshotNanos == 0 ? 180000000.0 : now - lastSnapshotNanos));
        animationStarted = now;
        lastSnapshotNanos = now;
        if (!origins.isEmpty()) cabinAnimation.start();
        this.snapshot = snapshot;
        if (wasEvents != (snapshot != null && !snapshot.getElevatorStates().isEmpty())) updateContentHeight();
        repaint();
    }

    /** 분 단위 스냅샷 사이의 캐빈 위치만 보간한다. 운행 결과는 스냅샷을 따른다. */
    private double displayedLevel(Elevator elevator, ElevatorCarSnapshot car) {
        Double origin = animationOrigins.get(elevator);
        if (origin == null) return car.getPositionLevel();
        double fraction = Math.max(0, Math.min(1,
                (System.nanoTime() - animationStarted) / animationDurationNanos));
        double eased = fraction * fraction * (3 - 2 * fraction);
        return origin + (car.getPositionLevel() - origin) * eased;
    }

    @Override
    public void removeNotify() {
        cabinAnimation.stop();
        animationOrigins.clear();
        super.removeNotify();
    }
    public void setFocused(Building building) {
        Building previous = focused;
        this.focused = building;
        updateContentHeight();
        repaint();
        firePropertyChange("focusedBuilding", previous, building);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return focused != null || (getParent() != null && getParent().getWidth() >= getPreferredSize().width);
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return focused != null || (getParent() != null && getParent().getHeight() >= getPreferredSize().height);
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }

    @Override
    public int getScrollableUnitIncrement(Rectangle visible, int axis, int direction) { return 18; }

    @Override
    public int getScrollableBlockIncrement(Rectangle visible, int axis, int direction) {
        return Math.max(18, (axis == javax.swing.SwingConstants.VERTICAL ? visible.height : visible.width) - 18);
    }
    public Building getFocused() {
        return focused;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        hitBoxes.clear();

        if (snapshot == null) {
            g.dispose();
            return;
        }
        if (focused != null) {
            drawDetail(g);
        } else {
            drawGrid(g);
        }
        g.dispose();
    }

    // ────────────────────────────── 전체 건물

    private void drawGrid(Graphics2D g) {
        int columns = Math.max(1, (getWidth() - PADDING) / (CARD_WIDTH + CARD_GAP));
        int x = PADDING;
        int y = PADDING;
        int rowHeight = 0;
        int column = 0;

        for (Building building : campus.getBuildings()) {
            // 생활관·정류장·교문·편의시설은 층이 하나뿐이고 강의가 없다.
            // 층 스택으로 보여줄 것이 없으므로 강의동만 그린다.
            if (!building.isLecture()) continue;
            int height = cardHeight(building);
            if (column == columns) {
                column = 0;
                x = PADDING;
                y += rowHeight + CARD_GAP;
                rowHeight = 0;
            }
            drawCard(g, building, x, y, height);
            hitBoxes.put(new Rectangle(x, y, CARD_WIDTH, height), building);
            x += CARD_WIDTH + CARD_GAP;
            rowHeight = Math.max(rowHeight, height);
            column++;
        }
    }

    private int cardHeight(Building building) {
        int floors = building.getFloors().size();
        return HEADER + floors * FLOOR_ROW + Math.max(0, floors - 1) * STAIR_ROW
                + 12;
    }

    private int elevatorHeight(Building building) {
        int count = 0;
        for (Elevator elevator : campus.getElevators()) {
            if (elevator.getBuilding() == building) count++;
        }
        return count == 0 ? 0 : count * elevatorRowHeight() + 24;
    }

    private int elevatorRowHeight() {
        return snapshot != null && !snapshot.getElevatorStates().isEmpty() ? 88 : 62;
    }

    private void drawElevators(Graphics2D g, Building building, Occupancy occupancy, int x, int y, int width) {
        boolean shown = false;
        for (Elevator elevator : campus.getElevators()) {
            if (elevator.getBuilding() != building) continue;
            shown = true;
            int queued = occupancy.getElevatorQueued(elevator);
            ElevatorCarSnapshot car = snapshot.getElevatorStates().get(elevator);
            g.setColor(queued > 0 ? Theme.MEDIUM_WASH : Theme.SUNKEN);
            g.fillRoundRect(x + 8, y + 2, width - 16, elevatorRowHeight() - 4, 6, 6);
            g.setFont(Theme.sans(Font.PLAIN, 10f));
            g.setColor(queued > 0 ? Theme.INK : Theme.MUTED);
            String location = car == null ? "" : car.getFloor() != null ? car.getFloor().getDisplayLabel()
                    : "→ " + car.getTargetFloor().getDisplayLabel();
            String state = car == null ? (queued > 0 ? "대기 발생" : "대기 없음") : carState(car) + direction(car) + " " + location;
            g.drawString("승강기 " + elevator.getId() + " · " + state, x + 12, y + 14);
            drawElevatorBar(g, "대기", queued, Theme.MEDIUM, x, y + 20, width);
            if (car == null) drawElevatorBar(g, "수요", occupancy.getElevatorDemand(elevator), Theme.ACCENT, x, y + 38, width);
            else drawElevatorBar(g, "탑승", car.getOnboardCount(), Theme.ACCENT, x, y + 38, width,
                    car.getBoardingCapacity(), car.getOnboardCount() + "/" + car.getBoardingCapacity() + "명");
            if (car != null) drawCarPosition(g, elevator, car, x, y + 68, width);
            y += elevatorRowHeight();
        }
        if (shown) {
            g.setFont(Theme.sans(Font.PLAIN, 9f));
            g.setColor(Theme.MUTED);
            g.drawString(snapshot.getElevatorStates().isEmpty() ? "막대 20명 기준 · 객실 점유율 아님"
                    : "가상 운행 · 탑승 막대는 호기별 유효 한도 기준", x + 12, y + 14);
        }
    }

    private String carState(ElevatorCarSnapshot car) {
        switch (car.getPhase()) {
            case MOVING: return "이동";
            case OPENING: return "문 여는 중";
            case UNLOADING: return "하차";
            case BOARDING: return "승차";
            case CLOSING: return "문 닫는 중";
            default: return "정차";
        }
    }

    private String direction(ElevatorCarSnapshot car) {
        return car.getDirection() == ElevatorCarSnapshot.Direction.UP ? " ↑"
                : car.getDirection() == ElevatorCarSnapshot.Direction.DOWN ? " ↓" : "";
    }

    /** 위치만 연속 좌표를 사용하며 탑승 수/문 단계는 사건 기록 그대로 표시한다. */
    private void drawCarPosition(Graphics2D g, Elevator elevator, ElevatorCarSnapshot car,
                                 int x, int y, int width) {
        List<Floor> stops = elevator.getStops();
        Floor bottom = stops.get(0), top = bottom;
        for (Floor floor : stops) {
            if (Elevator.level(floor) < Elevator.level(bottom)) bottom = floor;
            if (Elevator.level(floor) > Elevator.level(top)) top = floor;
        }
        double low = Elevator.level(bottom), span = Math.max(1, Elevator.level(top) - low);
        int left = x + 48, right = x + width - 48;
        g.setFont(Theme.sans(Font.PLAIN, 9f));
        g.setColor(Theme.MUTED);
        g.drawString(bottom.getDisplayLabel(), x + 12, y + 4);
        String last = top.getDisplayLabel();
        g.drawString(last, x + width - 12 - g.getFontMetrics().stringWidth(last), y + 4);
        g.setColor(Theme.RULE);
        g.drawLine(left, y, right, y);
        for (Floor floor : stops) {
            int at = left + (int) Math.round((right - left) * (Elevator.level(floor) - low) / span);
            g.fillOval(at - 2, y - 2, 4, 4);
        }
        int at = left + (int) Math.round((right - left) * Math.max(0, Math.min(1, (displayedLevel(elevator, car) - low) / span)));
        g.setColor(Theme.ACCENT);
        g.fillRoundRect(at - 6, y - 7, 12, 14, 3, 3);
        g.setColor(Color.WHITE);
        boolean open = car.getPhase() == ElevatorCarSnapshot.Phase.BOARDING || car.getPhase() == ElevatorCarSnapshot.Phase.UNLOADING;
        g.drawLine(at - (open ? 3 : 0), y - 4, at - (open ? 3 : 0), y + 4);
        if (open) g.drawLine(at + 3, y - 4, at + 3, y + 4);
    }

    private void drawElevatorBar(Graphics2D g, String label, int count, Color color,
                                 int x, int y, int width) {
        drawElevatorBar(g, label, count, color, x, y, width, 20, count + "명");
    }

    private void drawElevatorBar(Graphics2D g, String label, int count, Color color,
                                 int x, int y, int width, int scale, String value) {
        int barX = x + 42;
        int barWidth = Math.max(10, width - 102);
        g.setFont(Theme.sans(Font.PLAIN, 10f));
        g.setColor(Theme.MUTED);
        g.drawString(label, x + 12, y + 10);
        g.setColor(Theme.IDLE);
        g.fillRoundRect(barX, y + 1, barWidth, 10, 3, 3);
        if (count > 0) {
            g.setColor(color);
            g.fillRoundRect(barX, y + 1, Math.max(3, (int) Math.round(barWidth * Math.min(1.0, count / (double) scale))), 10, 3, 3);
        }
        g.setColor(count > 0 ? Theme.INK : Theme.FAINT);
        g.drawString(value, x + width - 12 - g.getFontMetrics().stringWidth(value), y + 10);
    }

    private void drawCard(Graphics2D g, Building building, int x, int y, int height) {
        Occupancy occupancy = snapshot.getOccupancy();

        g.setColor(Theme.PANEL);
        g.fill(new RoundRectangle2D.Double(x, y, CARD_WIDTH, height, 10, 10));
        g.setColor(Theme.RULE);
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Double(x, y, CARD_WIDTH, height, 10, 10));

        g.setFont(Theme.sans(Font.BOLD, 13f));
        g.setColor(Theme.INK);
        g.drawString(buildingDisplayName(building), x + 12, y + 20);

        String summary = occupancy.getBuildingCount(building) + "/" + building.getCapacity();
        g.setFont(Theme.mono(Font.PLAIN, 11f));
        g.setColor(Theme.MUTED);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(summary, x + CARD_WIDTH - 12 - fm.stringWidth(summary), y + 20);

        List<Floor> floors = building.getFloors();
        int row = y + HEADER;
        for (int i = floors.size() - 1; i >= 0; i--) {
            drawFloorRow(g, floors.get(i), occupancy, x, row);
            row += FLOOR_ROW;
            if (i > 0) {
                drawStairRow(g, campus.findLink(floors.get(i - 1), floors.get(i), LinkType.STAIR), occupancy, x, row);
                row += STAIR_ROW;
            }
        }
        // 전체 목록은 층·계단만 요약한다. 승강기는 개별 건물 상세에서 표시한다.
    }

    private void drawFloorRow(Graphics2D g, Floor floor, Occupancy occupancy, int x, int y) {
        int count = occupancy.getFloorCount(floor);
        double ratio = analyzer.getFloorRatio(floor, occupancy);

        g.setFont(Theme.mono(Font.PLAIN, 10f));
        g.setColor(floor.isGround() ? Theme.ACCENT : Theme.FAINT);
        String label = floor.getLabel() + "F";
        FontMetrics fm = g.getFontMetrics();
        g.drawString(label, x + 8 + LABEL_WIDTH - fm.stringWidth(label), y + 11);

        int barX = x + 12 + LABEL_WIDTH;
        int barWidth = CARD_WIDTH - LABEL_WIDTH - VALUE_WIDTH - 28;
        g.setColor(Theme.SUNKEN);
        g.fillRoundRect(barX, y + 2, barWidth, 11, 3, 3);

        if (count > 0 && floor.getCapacity() > 0) {
            int filled = Math.max(2, (int) Math.round(barWidth * Math.min(1.0, ratio)));
            g.setColor(Theme.of(analyzer.toLevel(ratio)));
            g.fillRoundRect(barX, y + 2, filled, 11, 3, 3);
        } else if (floor.getCapacity() == 0) {
            g.setColor(Theme.IDLE);
            g.fillRoundRect(barX, y + 2, barWidth, 11, 3, 3);
        }

        String value = count + "/" + floor.getCapacity();
        g.setColor(Theme.MUTED);
        g.drawString(value, x + CARD_WIDTH - 12 - g.getFontMetrics().stringWidth(value), y + 11);
        g.setFont(Theme.sans(Font.BOLD, 9f));
        g.setColor(Theme.INK);
        g.drawString(floor.getCapacity() > 0 ? analyzer.toLevel(ratio).getDescription() : "미정",
                barX + 4, y + 11);
    }

    private void drawStairRow(Graphics2D g, Link stair, Occupancy occupancy, int x, int y) {
        if (stair == null) return;
        int barX = x + 12 + LABEL_WIDTH + 20;
        int barWidth = CARD_WIDTH - LABEL_WIDTH - VALUE_WIDTH - 68;

        g.setColor(Theme.SUNKEN);
        g.fillRoundRect(barX, y + 1, barWidth, 4, 2, 2);

        int count = occupancy.getLinkCount(stair);
        if (count > 0) {
            double ratio = analyzer.getLinkRatio(stair, occupancy);
            int filled = Math.max(3, (int) Math.round(barWidth * Math.min(1.0, ratio)));
            g.setColor(ratio >= 0.5 ? Theme.of(analyzer.toLevel(ratio)) : Theme.ACCENT);
            g.fillRoundRect(barX, y + 1, filled, 4, 2, 2);

            g.setFont(Theme.mono(Font.PLAIN, 9f));
            g.setColor(Theme.ACCENT_DEEP);
            String value = (stair.getCapacity() > 0 ? analyzer.toLevel(ratio).getDescription() : "미정") + " " + count;
            g.drawString(value, x + CARD_WIDTH - 12 - g.getFontMetrics().stringWidth(value), y + 6);
        }
    }

    // ────────────────────────────── 건물 하나

    private List<Elevator> elevators(Building building) {
        List<Elevator> result = new ArrayList<Elevator>();
        for (Elevator elevator : campus.getElevators()) if (elevator.getBuilding() == building) result.add(elevator);
        return result;
    }

    private int detailWidth(Building building) {
        return Math.max(720, 24 * 2 + 240 + 156 + 40 + QUEUE_WIDTH + Math.max(140, 24 + elevators(building).size() * DETAIL_LANE));
    }

    private int detailHeight(Building building) {
        int floorsHeight = Math.max(0, building.getFloors().size() - 1) * DETAIL_PITCH + DETAIL_CARD;

        return DETAIL_TOP + floorsHeight + DETAIL_FOOTER;
    }

    private void drawDetail(Graphics2D g) {
        Occupancy occupancy = snapshot.getOccupancy();
        List<Floor> floors = focused.getFloors();
        List<Elevator> cars = elevators(focused);
        int x = PADDING, y = PADDING;
        int minWidth = detailWidth(focused);
        if (getWidth() <= 0 || getHeight() <= 0) return;
        int headerHeight = 94;
        int footerHeight = cars.isEmpty() ? 44 : 72;
        int rows = Math.max(1, floors.size());
        int minimumHeight = 2 * PADDING + headerHeight + (rows - 1) * 64 + 52 + footerHeight;
        double scale = Math.min(1.0, Math.min(getWidth() / (double) (minWidth + 2 * PADDING),
                getHeight() / (double) minimumHeight));
        g.scale(scale, scale);
        int width = Math.max(minWidth, (int) (getWidth() / scale) - 2 * PADDING);
        int availableHeight = (int) (getHeight() / scale) - 2 * PADDING;
        detailPitch = Math.min(DETAIL_PITCH, (availableHeight - headerHeight - footerHeight + 12) / rows);
        detailCard = Math.min(DETAIL_CARD, detailPitch - 12);
        int height = availableHeight;
        boolean showShafts = false;
        for (Elevator elevator : cars) {
            if (snapshot.getElevatorStates().get(elevator) != null) showShafts = true;
        }
        int queueWidth = cars.isEmpty() ? 0 : QUEUE_WIDTH;
        int carWidth = cars.isEmpty() ? 0 : Math.max(140, 24 + cars.size() * DETAIL_LANE);
        int floorWidth = width - 48 - (cars.isEmpty() ? 20 : 40) - 156 - queueWidth - carWidth;
        int floorX = x + 24, stairX = floorX + floorWidth + 20, queueX = stairX + 156 + 20, carX = queueX + queueWidth;
        int top = y + headerHeight;
        int bottom = top + Math.max(0, floors.size() - 1) * detailPitch;

        surface(g, x, y + 3, width, height, new Color(222, 232, 243), null, 22);
        surface(g, x, y, width, height, Theme.PANEL, Theme.RULE, 22);
        surface(g, floorX, y + 12, 38, 38, Theme.ACCENT_WASH, null, 12);
        g.setColor(Theme.ACCENT);
        g.setStroke(new BasicStroke(2f));
        for (int i = 0; i < 3; i++) g.drawRoundRect(floorX + 10, y + 21 + i * 7, 18, 4, 2, 2);
        g.setFont(Theme.sans(Font.BOLD, 22f)); g.setColor(Theme.INK);
        g.drawString(buildingDisplayName(focused), floorX + 50, centeredBaseline(g, y + 12, 38));
        int titleWidth = g.getFontMetrics().stringWidth(buildingDisplayName(focused));
        g.setFont(Theme.sans(Font.PLAIN, 12f)); g.setColor(Theme.MUTED);
        g.drawString(floors.size() + "개 층  ·  현재 " + occupancy.getBuildingCount(focused) + "명 / 정원 " + focused.getCapacity() + "명", floorX + 70 + titleWidth, centeredBaseline(g, y + 12, 38));
        String clock = snapshot.getDay() + " " + campusflow.model.Schedule.formatTime(snapshot.getTimeMinutes());
        g.setFont(Theme.sans(Font.BOLD, 12f));
        int clockWidth = g.getFontMetrics().stringWidth(clock) + 24;
        surface(g, x + width - 24 - clockWidth, y + 15, clockWidth, 30, Theme.SUNKEN, Theme.RULE_SOFT, 14);
        g.setColor(Theme.MUTED); g.drawString(clock, x + width - 12 - clockWidth, y + 35);
        g.setColor(Theme.RULE_SOFT); g.drawLine(floorX, y + 52, x + width - 24, y + 52);
        heading(g, "층별 점유율", floorX, y + headerHeight - 19);
        heading(g, "계단 통행", stairX + 28, y + headerHeight - 19);
        if (!cars.isEmpty()) heading(g, "승강장 대기", queueX + 6, y + headerHeight - 19);
        if (!cars.isEmpty()) heading(g, showShafts ? "승강기 운행 위치" : "승강기 정차 층", carX + 8, y + headerHeight - 19);


        if (!cars.isEmpty()) surface(g, carX, top - 14, carWidth, bottom - top + detailCard + 66,
                Theme.SUNKEN, Theme.RULE_SOFT, 16);

        // 층 중심선을 승강로까지 연결한다. 표시는 등록된 층과 실제 호기만 사용한다.
        for (int i = floors.size() - 1; i >= 0; i--) {
            int rowY = top + (floors.size() - 1 - i) * detailPitch;
            g.setColor(Theme.RULE);
            g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[] {4, 5}, 0));
            g.drawLine(floorX + floorWidth, rowY + detailCard / 2, (cars.isEmpty() ? stairX + 9 : carX + carWidth - 8), rowY + detailCard / 2);
            if (!cars.isEmpty()) drawFloorQueue(g, occupancy.getElevatorQueuedAt(floors.get(i)), queueX, rowY + detailCard / 2);
            drawDetailFloor(g, floors.get(i), occupancy, floorX, rowY, floorWidth);
            if (i > 0) drawDetailStair(g, campus.findLink(floors.get(i - 1), floors.get(i), LinkType.STAIR),
                    occupancy, stairX, rowY + detailCard / 2, 156);
        }
        int laneWidth = (carWidth - 24) / Math.max(1, cars.size());
        for (int i = 0; i < cars.size(); i++) {
            Elevator elevator = cars.get(i);
            int laneX = carX + 12 + i * laneWidth;
            ElevatorCarSnapshot state = snapshot.getElevatorStates().get(elevator);
            drawStops(g, elevator, laneX + laneWidth / 2, top, floors);
            if (state == null) drawDemand(g, elevator, occupancy, laneX + laneWidth / 2, bottom);
            else drawShaft(g, elevator, state, laneX + laneWidth / 2, top, bottom, floors);
        }

        g.setColor(Theme.RULE_SOFT); g.setStroke(new BasicStroke(1f));
        g.drawLine(floorX, y + height - 18, x + width - 24, y + height - 18);
        g.setFont(Theme.sans(Font.PLAIN, 12f)); g.setColor(Theme.MUTED);
        String guide = "층·계단은 현재 인원 / 등록 정원";
        if (!cars.isEmpty() && !showShafts) guide += "  ·  ○ 정차 가능 층  ·  회색 캐빈은 위치 미제공";
        if (showShafts) guide += "  ·  승강기는 탑승 / 유효 한도";
        g.drawString(guide, floorX, y + height - 3);
    }

    private void drawStops(Graphics2D g, Elevator elevator, int center, int top, List<Floor> floors) {
        g.setFont(Theme.mono(Font.BOLD, 11f));
        int badgeWidth = g.getFontMetrics().stringWidth(elevator.getId()) + 14;
        surface(g, center - badgeWidth / 2, top - 6, badgeWidth, 23, Theme.ACCENT_WASH, null, 10);
        g.setColor(Theme.ACCENT_DEEP);
        centered(g, elevator.getId(), center, top + 10);

        int first = Integer.MAX_VALUE, last = Integer.MIN_VALUE;
        for (Floor stop : elevator.getStops()) {
            int at = levelY(floors, Elevator.level(stop), top);
            first = Math.min(first, at);
            last = Math.max(last, at);
        }
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(Theme.RULE);
        if (first < last) g.drawLine(center, first, center, last);
        for (Floor stop : elevator.getStops()) {
            int at = levelY(floors, Elevator.level(stop), top);
            g.setColor(Theme.PANEL);
            g.fillOval(center - 5, at - 5, 10, 10);
            g.setColor(Theme.ACCENT);
            g.setStroke(new BasicStroke(2f));
            g.drawOval(center - 5, at - 5, 10, 10);
        }

    }

    private void drawFloorQueue(Graphics2D g, int count, int x, int centerY) {
        surface(g, x + 3, centerY - 13, QUEUE_WIDTH - 12, 26, count > 0 ? Theme.MEDIUM_WASH : Theme.SUNKEN, null, 12);
        g.setColor(count > 0 ? Theme.INK : Theme.MUTED);
        g.setFont(Theme.sans(count > 0 ? Font.BOLD : Font.PLAIN, 12f));
        centered(g, count + "명", x + QUEUE_WIDTH / 2 - 3, centerY + 4);
    }

    private void drawDemand(Graphics2D g, Elevator elevator, Occupancy occupancy, int center, int bottom) {
        int demand = occupancy.getElevatorDemand(elevator), queue = occupancy.getElevatorQueued(elevator);
        int base = bottom + detailCard;
        surface(g, center - 15, base - 23, 30, 23, Theme.PANEL, Theme.MUTED, 6);
        surface(g, center - 10, base - 19, 20, 16, Theme.RULE_SOFT, Theme.RULE, 3);
        g.setColor(Theme.MUTED);
        g.drawLine(center, base - 18, center, base - 4);
        g.setFont(Theme.sans(Font.BOLD, 12f));
        g.setColor(demand > 0 ? Theme.ACCENT_DEEP : Theme.MUTED);
        centered(g, "수요 " + demand + "명", center, base + 16);
        g.setFont(Theme.sans(Font.PLAIN, 12f));
        g.setColor(queue > 0 ? Theme.INK : Theme.MUTED);
        centered(g, "대기 " + queue + "명", center, base + 32);
    }

    private void drawDetailFloor(Graphics2D g, Floor floor, Occupancy occupancy, int x, int y, int width) {
        int textY = 22 + (detailCard - 52) / 2;
        int count = occupancy.getFloorCount(floor), capacity = floor.getCapacity();
        double ratio = analyzer.getFloorRatio(floor, occupancy);
        Color tone = count == 0 ? Theme.FAINT : Theme.of(analyzer.toLevel(ratio));
        surface(g, x, y + 2, width, detailCard, Theme.SUNKEN, null, 14);
        surface(g, x, y, width, detailCard, Theme.PANEL, floor.isGround() ? Theme.ACCENT_WASH : Theme.RULE, 14);
        g.setFont(Theme.sans(Font.BOLD, 18f)); g.setColor(floor.isGround() ? Theme.ACCENT : Theme.INK);
        g.drawString(floor.getLabel() + "F", x + 15, y + textY);
        g.setFont(Theme.sans(Font.BOLD, 17f)); g.setColor(Theme.INK);
        g.drawString(count + "명", x + 68, y + textY);
        String ratioText = capacity > 0 ? analyzer.toLevel(ratio).getDescription() + " · " + Math.round(ratio * 100) + "%" : "미정";
        int pillWidth = Math.max(48, g.getFontMetrics().stringWidth(ratioText) + 16);
        int pillY = y + (detailCard - 8 - 23) / 2;
        surface(g, x + width - 14 - pillWidth, pillY, pillWidth, 23,
                count == 0 || capacity == 0 ? Theme.SUNKEN : wash(ratio), null, 10);
        g.setFont(Theme.sans(Font.BOLD, 12f));
        g.setColor(count == 0 || capacity == 0 ? Theme.MUTED : tone.darker());
        centered(g, ratioText, x + width - 14 - pillWidth / 2, centeredBaseline(g, pillY, 23));
        g.setFont(Theme.sans(Font.PLAIN, 12f)); g.setColor(Theme.MUTED);
        int barY = y + detailCard - 7;
        int metadataY = Math.min(y + textY + 18, barY - g.getFontMetrics().getDescent() - 3);
        g.drawString(capacity > 0 ? "정원 " + capacity + "명 · 강의실 " + floor.getRoomCount() + "개" : "등록 정원 없음", x + 68, metadataY);
        progress(g, x + 16, barY, width - 32, 5, ratio, count > 0 && capacity > 0, tone);
    }

    private void drawDetailStair(Graphics2D g, Link stair, Occupancy occupancy, int x, int y, int width) {
        int railX = x + 9;
        int count = stair == null ? 0 : occupancy.getLinkCount(stair);
        double ratio = stair == null ? 0 : analyzer.getLinkRatio(stair, occupancy);
        Color tone = count > 0 ? Theme.of(analyzer.toLevel(ratio)) : Theme.IDLE;
        g.setColor(tone); g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (stair != null) {
            g.drawLine(x - 20, y, railX, y);
            g.drawLine(railX, y, railX, y + detailPitch);
            g.drawLine(x - 20, y + detailPitch, railX, y + detailPitch);
        }
        int cardX = x + 24, cardY = y + detailPitch / 2 - 24;
        surface(g, cardX, cardY, width - 24, 48, count > 0 ? wash(ratio) : Theme.SUNKEN,
                count > 0 ? tone : Theme.RULE_SOFT, 12);
        g.setFont(Theme.sans(Font.BOLD, 12f)); g.setColor(Theme.INK);
        String value = stair == null ? "연결 계단 없음" : stair.getCapacity() > 0 ? count + " / " + stair.getCapacity() + "명" : count + "명 · 정원 미정";
        g.drawString(value, cardX + 10, cardY + 20);
        if (stair != null && stair.getCapacity() > 0) {
            g.setFont(Theme.sans(Font.PLAIN, 10f)); g.setColor(Theme.MUTED);
            String percent = analyzer.toLevel(ratio).getDescription() + " · " + Math.round(ratio * 100) + "%";
            g.drawString(percent, cardX + 10, cardY + 32);
            progress(g, cardX + 10, cardY + 38, width - 44, 4, ratio, count > 0, tone);
        }
    }

    private void drawShaft(Graphics2D g, Elevator elevator, ElevatorCarSnapshot car, int center, int top, int bottom, List<Floor> floors) {
        int at = levelY(floors, displayedLevel(elevator, car), top);
        double loadRatio = (double) car.getOnboardCount() / Math.max(1, car.getBoardingCapacity());
        Color cabin = Theme.of(analyzer.toLevel(loadRatio)).darker();
        surface(g, center - 12, at - 11, 24, 22, cabin, null, 6);
        g.setColor(Color.WHITE); g.setStroke(new BasicStroke(2f));
        boolean open = car.getPhase() == ElevatorCarSnapshot.Phase.BOARDING || car.getPhase() == ElevatorCarSnapshot.Phase.UNLOADING;
        g.drawLine(center - (open ? 4 : 0), at - 8, center - (open ? 4 : 0), at + 8);
        if (open) g.drawLine(center + 4, at - 8, center + 4, at + 8);
        String load = car.getOnboardCount() + " / " + car.getBoardingCapacity() + "명";
        g.setFont(Theme.sans(Font.BOLD, 11f));
        int labelWidth = g.getFontMetrics().stringWidth(load) + 12;
        surface(g, center - labelWidth / 2, at + 25, labelWidth, 20, Theme.ACCENT_WASH, null, 8);
        g.setColor(Theme.ACCENT_DEEP); centered(g, load, center, at + 39);
        g.setFont(Theme.sans(Font.PLAIN, 12f)); g.setColor(Theme.INK);
        centered(g, carState(car) + direction(car), center, bottom + detailCard + 20);
        g.setFont(Theme.sans(Font.PLAIN, 12f)); g.setColor(Theme.MUTED);
        String waiting = "대기 " + car.getQueuedCount() + "명";
        waiting = (car.getFloor() == null ? "→ " + car.getTargetFloor().getLabel() + "F" : car.getFloor().getLabel() + "F") + " · " + waiting;
        centered(g, waiting, center, bottom + detailCard + 37);
    }

    /** 등록 층 사이를 실제 차량의 연속 층 좌표로 보간한다. */
    private int levelY(List<Floor> floors, double position, int top) {
        if (floors.isEmpty()) return top;
        double row = 0;
        if (position <= Elevator.level(floors.get(0))) row = floors.size() - 1;
        else if (position >= Elevator.level(floors.get(floors.size() - 1))) row = 0;
        else for (int i = 1; i < floors.size(); i++) {
            double lower = Elevator.level(floors.get(i - 1)), upper = Elevator.level(floors.get(i));
            if (position <= upper) { row = floors.size() - i - (position - lower) / (upper - lower); break; }
        }
        return top + detailCard / 2 + (int) Math.round(row * detailPitch);
    }

    private Color wash(double ratio) {
        return ratio >= .8 ? Theme.HIGH_WASH : ratio >= .5 ? Theme.MEDIUM_WASH : Theme.LOW_WASH;
    }

    private void progress(Graphics2D g, int x, int y, int width, int height, double ratio, boolean active, Color tone) {
        surface(g, x, y, width, height, Theme.RULE_SOFT, null, height);
        if (active) surface(g, x, y, Math.max(height, (int) Math.round(width * Math.min(1, ratio))), height, tone, null, height);
    }

    private void heading(Graphics2D g, String title, int x, int y) {
        g.setFont(Theme.sans(Font.BOLD, 12f)); g.setColor(Theme.MUTED); g.drawString(title, x, y);
    }

    private int centeredBaseline(Graphics2D g, int top, int height) {
        FontMetrics metrics = g.getFontMetrics();
        return top + (height - metrics.getHeight()) / 2 + metrics.getAscent();
    }

    private void centered(Graphics2D g, String value, int center, int baseline) {
        g.drawString(value, center - g.getFontMetrics().stringWidth(value) / 2, baseline);
    }

    private void surface(Graphics2D g, int x, int y, int width, int height, Color fill, Color border, int radius) {
        if (fill != null) { g.setColor(fill); g.fillRoundRect(x, y, width, height, radius, radius); }
        if (border != null) { g.setStroke(new BasicStroke(1f)); g.setColor(border); g.drawRoundRect(x, y, width, height, radius, radius); }
    }

    /** 크기나 선택이 바뀔 때만 계산한다. 그리기 중에는 레이아웃을 변경하지 않는다. */
    private void updateContentHeight() {
        int height = PADDING * 2;
        if (focused != null) {
            height += detailHeight(focused);
        } else {
            int columns = Math.max(1, (getWidth() - PADDING) / (CARD_WIDTH + CARD_GAP));
            int column = 0;
            int rowHeight = 0;
            for (Building building : campus.getBuildings()) {
                if (!building.isLecture()) continue;
                if (column == columns) {
                    height += rowHeight + CARD_GAP;
                    column = 0;
                    rowHeight = 0;
                }
                rowHeight = Math.max(rowHeight, cardHeight(building));
                column++;
            }
            height += rowHeight;
        }
        int width = focused == null ? 760 : detailWidth(focused) + PADDING * 2;
        if (getPreferredSize().height != height || getPreferredSize().width != width) {
            setPreferredSize(new Dimension(width, height));
            revalidate();
        }
    }
}
