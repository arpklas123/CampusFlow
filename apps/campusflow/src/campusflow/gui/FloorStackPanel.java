package campusflow.gui;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Elevator;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.elevator.ElevatorCarSnapshot;

import javax.swing.JPanel;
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
public class FloorStackPanel extends JPanel {
    private static final int CARD_WIDTH = 236;
    private static final int CARD_GAP = 12;
    private static final int PADDING = 14;
    private static final int HEADER = 30;
    private static final int FLOOR_ROW = 16;
    private static final int STAIR_ROW = 6;
    private static final int LABEL_WIDTH = 30;
    private static final int VALUE_WIDTH = 60;

    // 상세 보기 치수
    private static final int DETAIL_FLOOR_ROW = 34;
    private static final int DETAIL_STAIR_ROW = 16;
    private static final int DETAIL_LABEL = 54;
    private static final int DETAIL_META_GAP = 12;

    private final Campus campus;
    private final CongestionAnalyzer analyzer;
    private final Map<Rectangle, Building> hitBoxes = new HashMap<Rectangle, Building>();

    private SimulationSnapshot snapshot;
    private Building focused;

    public FloorStackPanel(Campus campus, CongestionAnalyzer analyzer) {
        this.campus = campus;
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

    public void setSnapshot(SimulationSnapshot snapshot) {
        boolean wasEvents = this.snapshot != null && !this.snapshot.getElevatorStates().isEmpty();
        this.snapshot = snapshot;
        if (wasEvents != (snapshot != null && !snapshot.getElevatorStates().isEmpty())) updateContentHeight();
        repaint();
    }

    public void setFocused(Building building) {
        Building previous = focused;
        this.focused = building;
        updateContentHeight();
        repaint();
        firePropertyChange("focusedBuilding", previous, building);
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
                + elevatorHeight(building) + 12;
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
        int at = left + (int) Math.round((right - left) * Math.max(0, Math.min(1, (car.getPositionLevel() - low) / span)));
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
        g.drawString(building.getName(), x + 12, y + 20);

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
        drawElevators(g, building, occupancy, x, row, CARD_WIDTH);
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

        if (count > 0) {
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
            String value = String.valueOf(count);
            g.drawString(value, x + CARD_WIDTH - 12 - g.getFontMetrics().stringWidth(value), y + 6);
        }
    }

    // ────────────────────────────── 건물 하나

    private void drawDetail(Graphics2D g) {
        Occupancy occupancy = snapshot.getOccupancy();
        List<Floor> floors = focused.getFloors();
        int width = Math.min(getWidth() - PADDING * 2, 720);
        int height = HEADER + 14 + floors.size() * DETAIL_FLOOR_ROW
                + Math.max(0, floors.size() - 1) * DETAIL_STAIR_ROW + elevatorHeight(focused) + 16;

        int x = PADDING;
        int y = PADDING;
        g.setColor(Theme.PANEL);
        g.fill(new RoundRectangle2D.Double(x, y, width, height, 12, 12));
        g.setColor(Theme.RULE);
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Double(x, y, width, height, 12, 12));

        g.setFont(Theme.sans(Font.BOLD, 15f));
        g.setColor(Theme.INK);
        g.drawString(focused.getName(), x + 16, y + 24);

        String summary = focused.getFloors().size() + "개 층 · 정원 " + focused.getCapacity()
                + " · 현재 " + occupancy.getBuildingCount(focused) + "명";
        g.setFont(Theme.mono(Font.PLAIN, 11f));
        g.setColor(Theme.MUTED);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(summary, x + width - 16 - fm.stringWidth(summary), y + 24);

        int metaWidth = 0;
        for (Floor floor : floors) {
            metaWidth = Math.max(metaWidth, fm.stringWidth(detailFloorMeta(floor)));
        }
        int metaRight = x + width - 16;
        int metaLeft = Math.max(x + 24 + DETAIL_LABEL, metaRight - metaWidth);

        int row = y + HEADER + 10;
        for (int i = floors.size() - 1; i >= 0; i--) {
            drawDetailFloor(g, floors.get(i), occupancy, x, row, metaLeft, metaRight);
            row += DETAIL_FLOOR_ROW;
            if (i > 0) {
                drawDetailStair(g, campus.findLink(floors.get(i - 1), floors.get(i), LinkType.STAIR),
                        occupancy, x, row, width, metaLeft);
                row += DETAIL_STAIR_ROW;
            }
        }
        drawElevators(g, focused, occupancy, x, row, width);
    }

    private String detailFloorMeta(Floor floor) {
        return "정원 " + floor.getCapacity() + " · 강의실 " + floor.getRoomCount();
    }

    private void drawDetailFloor(Graphics2D g, Floor floor, Occupancy occupancy,
                                 int x, int y, int metaLeft, int metaRight) {
        int count = occupancy.getFloorCount(floor);
        double ratio = analyzer.getFloorRatio(floor, occupancy);

        g.setFont(Theme.mono(Font.BOLD, 13f));
        g.setColor(floor.isGround() ? Theme.ACCENT : Theme.MUTED);
        String label = floor.getLabel() + "F";
        FontMetrics fm = g.getFontMetrics();
        g.drawString(label, x + 16 + DETAIL_LABEL - fm.stringWidth(label), y + 19);

        int barX = x + 24 + DETAIL_LABEL;
        int barWidth = Math.max(0, metaLeft - DETAIL_META_GAP - barX);
        g.setColor(Theme.SUNKEN);
        g.fillRoundRect(barX, y, barWidth, 26, 4, 4);
        g.setColor(Theme.RULE_SOFT);
        g.drawRoundRect(barX, y, barWidth, 26, 4, 4);

        if (count > 0) {
            int filled = Math.min(barWidth, Math.max(2, (int) Math.round(barWidth * Math.min(1.0, ratio))));
            g.setColor(Theme.of(analyzer.toLevel(ratio)));
            g.fillRoundRect(barX, y, filled, 26, 4, 4);
        } else if (floor.getCapacity() == 0) {
            g.setColor(Theme.IDLE);
            g.fillRoundRect(barX, y, barWidth, 26, 4, 4);
        }

        g.setFont(Theme.mono(Font.PLAIN, 11f));
        g.setColor(Theme.INK);
        String inside = count > 0
                ? count + "명 · " + Math.round(ratio * 100) + "%"
                : (floor.getCapacity() > 0 ? "수업 없음" : "강의실 없음");
        if (barWidth > 16) {
            Graphics2D labelGraphics = (Graphics2D) g.create();
            labelGraphics.clipRect(barX + 8, y, barWidth - 16, 26);
            labelGraphics.drawString(inside, barX + 8, y + 17);
            labelGraphics.dispose();
        }

        g.setColor(Theme.MUTED);
        String meta = detailFloorMeta(floor);
        g.drawString(meta, Math.max(metaLeft, metaRight - g.getFontMetrics().stringWidth(meta)), y + 17);
    }

    private void drawDetailStair(Graphics2D g, Link stair, Occupancy occupancy,
                                 int x, int y, int width, int metaLeft) {
        if (stair == null) return;
        g.setFont(Theme.mono(Font.PLAIN, 10f));
        g.setColor(Theme.FAINT);
        FontMetrics fm = g.getFontMetrics();
        g.drawString("계단", x + 16 + DETAIL_LABEL - fm.stringWidth("계단"), y + 11);

        int barX = x + 24 + DETAIL_LABEL + 12;
        int barWidth = Math.max(0, metaLeft - DETAIL_META_GAP - 12 - barX);
        g.setColor(Theme.SUNKEN);
        g.fillRoundRect(barX, y + 3, barWidth, 9, 5, 5);
        g.setColor(Theme.RULE_SOFT);
        g.drawRoundRect(barX, y + 3, barWidth, 9, 5, 5);

        int count = occupancy.getLinkCount(stair);
        if (count > 0) {
            double ratio = analyzer.getLinkRatio(stair, occupancy);
            int filled = Math.min(barWidth, Math.max(3, (int) Math.round(barWidth * Math.min(1.0, ratio))));
            g.setColor(ratio >= 0.5 ? Theme.of(analyzer.toLevel(ratio)) : Theme.ACCENT);
            g.fillRoundRect(barX, y + 3, filled, 9, 5, 5);
        }

        g.setColor(count > 0 ? Theme.ACCENT_DEEP : Theme.FAINT);
        String value = count + "/" + stair.getCapacity();
        fm = g.getFontMetrics();
        g.drawString(value, x + width - 16 - fm.stringWidth(value), y + 11);
    }

    /** 크기나 선택이 바뀔 때만 계산한다. 그리기 중에는 레이아웃을 변경하지 않는다. */
    private void updateContentHeight() {
        int height = PADDING * 2;
        if (focused != null) {
            int floors = focused.getFloors().size();
            height += HEADER + 14 + floors * DETAIL_FLOOR_ROW
                    + Math.max(0, floors - 1) * DETAIL_STAIR_ROW + elevatorHeight(focused) + 16;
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
        if (getPreferredSize().height != height) {
            setPreferredSize(new Dimension(getPreferredSize().width, height));
            revalidate();
        }
    }
}
