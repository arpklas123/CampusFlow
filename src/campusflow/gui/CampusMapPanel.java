package campusflow.gui;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CongestionLevel;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationSnapshot;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

/**
 * 건물별 층 스택 렌더링.
 *
 * 건물을 카드 하나로 두고 그 안에 층을 아래에서 위로 쌓는다.
 * 층 막대는 점유율, 층 사이 가는 막대는 계단 통행량이다.
 *
 * 목표 화면은 {@code docs/mockup.html} 이며 건물 뷰/층 뷰 전환은 아직 여기 없다.
 */
public class CampusMapPanel extends JPanel {
    private static final Color BACKGROUND_TOP = new Color(248, 251, 255);
    private static final Color BACKGROUND_BOTTOM = new Color(229, 238, 247);
    private static final Color CARD = new Color(255, 255, 255);
    private static final Color CARD_BORDER = new Color(211, 224, 238);
    private static final Color TRACK = new Color(240, 245, 251);
    private static final Color TEXT = new Color(31, 41, 55);
    private static final Color MUTED_TEXT = new Color(93, 108, 126);
    private static final Color ACCENT = new Color(47, 111, 237);

    private static final Color LOW = new Color(72, 187, 120);
    private static final Color MEDIUM = new Color(245, 171, 66);
    private static final Color HIGH = new Color(239, 89, 82);
    private static final Color EMPTY = new Color(214, 223, 233);

    private static final int CARD_WIDTH = 232;
    private static final int CARD_GAP = 12;
    private static final int PADDING = 14;
    private static final int HEADER_HEIGHT = 30;
    private static final int FLOOR_HEIGHT = 15;
    private static final int STAIR_HEIGHT = 5;
    private static final int LABEL_WIDTH = 30;
    private static final int VALUE_WIDTH = 58;

    private final Campus campus;
    private final CongestionAnalyzer analyzer;
    private SimulationSnapshot snapshot;

    public CampusMapPanel(Campus campus, CongestionAnalyzer analyzer) {
        this.campus = campus;
        this.analyzer = analyzer;
        setPreferredSize(new Dimension(760, 520));
        setOpaque(true);
    }

    public void setSnapshot(SimulationSnapshot snapshot) {
        this.snapshot = snapshot;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        g.setPaint(new GradientPaint(0, 0, BACKGROUND_TOP, 0, getHeight(), BACKGROUND_BOTTOM));
        g.fillRect(0, 0, getWidth(), getHeight());

        if (snapshot == null) {
            g.dispose();
            return;
        }

        int columns = Math.max(1, (getWidth() - PADDING) / (CARD_WIDTH + CARD_GAP));
        int x = PADDING;
        int y = PADDING;
        int rowHeight = 0;
        int column = 0;

        for (Building building : campus.getBuildings()) {
            int height = cardHeight(building);
            if (column == columns) {
                column = 0;
                x = PADDING;
                y += rowHeight + CARD_GAP;
                rowHeight = 0;
            }
            drawBuilding(g, building, x, y, height);
            x += CARD_WIDTH + CARD_GAP;
            rowHeight = Math.max(rowHeight, height);
            column++;
        }

        int total = y + rowHeight + PADDING;
        if (total != getPreferredSize().height) {
            setPreferredSize(new Dimension(getPreferredSize().width, total));
            revalidate();
        }
        g.dispose();
    }

    private int cardHeight(Building building) {
        int floors = building.getFloors().size();
        int stairs = Math.max(0, floors - 1);
        return HEADER_HEIGHT + floors * FLOOR_HEIGHT + stairs * STAIR_HEIGHT + 12;
    }

    private void drawBuilding(Graphics2D g, Building building, int x, int y, int height) {
        Occupancy occupancy = snapshot.getOccupancy();

        g.setColor(CARD);
        g.fill(new RoundRectangle2D.Double(x, y, CARD_WIDTH, height, 10, 10));
        g.setColor(CARD_BORDER);
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Double(x, y, CARD_WIDTH, height, 10, 10));

        g.setFont(getFont().deriveFont(Font.BOLD, 13f));
        g.setColor(TEXT);
        g.drawString(building.getName(), x + 12, y + 20);

        String summary = occupancy.getBuildingCount(building) + "/" + building.getCapacity();
        g.setFont(getFont().deriveFont(Font.PLAIN, 11f));
        g.setColor(MUTED_TEXT);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(summary, x + CARD_WIDTH - 12 - fm.stringWidth(summary), y + 20);

        // 위층이 위로 오도록 역순으로 그린다.
        List<Floor> floors = building.getFloors();
        int row = y + HEADER_HEIGHT;
        for (int i = floors.size() - 1; i >= 0; i--) {
            Floor floor = floors.get(i);
            drawFloor(g, floor, occupancy, x, row);
            row += FLOOR_HEIGHT;

            if (i > 0) {
                Link stair = campus.findLink(floors.get(i - 1), floor);
                drawStair(g, stair, occupancy, x, row);
                row += STAIR_HEIGHT;
            }
        }
    }

    private void drawFloor(Graphics2D g, Floor floor, Occupancy occupancy, int x, int y) {
        int count = occupancy.getFloorCount(floor);
        double ratio = analyzer.getFloorRatio(floor, occupancy);

        g.setFont(getFont().deriveFont(Font.PLAIN, 10f));
        g.setColor(floor.isGround() ? ACCENT : MUTED_TEXT);
        String label = floor.getLabel() + "F";
        FontMetrics fm = g.getFontMetrics();
        g.drawString(label, x + 8 + LABEL_WIDTH - fm.stringWidth(label), y + 11);

        int barX = x + 12 + LABEL_WIDTH;
        int barWidth = CARD_WIDTH - LABEL_WIDTH - VALUE_WIDTH - 28;
        g.setColor(TRACK);
        g.fillRoundRect(barX, y + 2, barWidth, 11, 3, 3);

        if (count > 0) {
            int filled = Math.max(2, (int) Math.round(barWidth * Math.min(1.0, ratio)));
            g.setColor(toColor(analyzer.toLevel(ratio)));
            g.fillRoundRect(barX, y + 2, filled, 11, 3, 3);
        } else if (floor.getCapacity() == 0) {
            // 강의실이 없는 층. 노드로는 남아 있으니 비어 있음을 표시한다.
            g.setColor(EMPTY);
            g.fillRoundRect(barX, y + 2, barWidth, 11, 3, 3);
        }

        String value = count + "/" + floor.getCapacity();
        g.setColor(MUTED_TEXT);
        g.drawString(value, x + CARD_WIDTH - 12 - g.getFontMetrics().stringWidth(value), y + 11);
    }

    private void drawStair(Graphics2D g, Link stair, Occupancy occupancy, int x, int y) {
        if (stair == null) return;
        int barX = x + 12 + LABEL_WIDTH + 18;
        int barWidth = CARD_WIDTH - LABEL_WIDTH - VALUE_WIDTH - 64;

        g.setColor(TRACK);
        g.fillRoundRect(barX, y + 1, barWidth, 3, 2, 2);

        int count = occupancy.getLinkCount(stair);
        if (count > 0) {
            double ratio = analyzer.getLinkRatio(stair, occupancy);
            int filled = Math.max(2, (int) Math.round(barWidth * Math.min(1.0, ratio)));
            g.setColor(toColor(analyzer.toLevel(ratio)));
            g.fillRoundRect(barX, y + 1, filled, 3, 2, 2);
        }
    }

    private Color toColor(CongestionLevel level) {
        if (level == CongestionLevel.HIGH) return HIGH;
        if (level == CongestionLevel.MEDIUM) return MEDIUM;
        return LOW;
    }
}
