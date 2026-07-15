package campusflow.gui;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CongestionLevel;
import campusflow.model.Path;
import campusflow.simulation.CongestionAnalyzer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JPanel;

public class CampusMapPanel extends JPanel {
    private static final Color BACKGROUND_TOP = new Color(248, 251, 255);
    private static final Color BACKGROUND_BOTTOM = new Color(229, 238, 247);
    private static final Color PANEL_BORDER = new Color(210, 222, 236);
    private static final Color TEXT = new Color(31, 41, 55);
    private static final Color MUTED_TEXT = new Color(93, 108, 126);
    private static final Color SHADOW = new Color(30, 41, 59, 32);
    private static final int BUILDING_RADIUS = 34;
    private static final int LEGEND_WIDTH = 168;
    private static final int LEGEND_HEIGHT = 104;
    private static final int LEGEND_MARGIN = 36;

    private final Campus campus;
    private final CongestionAnalyzer analyzer;

    public CampusMapPanel(Campus campus, CongestionAnalyzer analyzer) {
        this.campus = campus;
        this.analyzer = analyzer;
        setPreferredSize(new Dimension(760, 480));
        setBackground(BACKGROUND_TOP);
        setOpaque(true);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        drawBackground(g);
        drawPaths(g);
        drawBuildings(g);
        drawLegend(g);
    }

    private void drawBackground(Graphics2D g) {
        int width = getWidth();
        int height = getHeight();
        g.setPaint(new GradientPaint(0, 0, BACKGROUND_TOP, 0, height, BACKGROUND_BOTTOM));
        g.fillRect(0, 0, width, height);

        g.setColor(new Color(255, 255, 255, 170));
        g.fill(new RoundRectangle2D.Double(18, 18, width - 36, height - 36, 22, 22));
        g.setColor(PANEL_BORDER);
        g.setStroke(new BasicStroke(1.4f));
        g.draw(new RoundRectangle2D.Double(18, 18, width - 36, height - 36, 22, 22));

        g.setColor(new Color(220, 231, 242, 90));
        g.setStroke(new BasicStroke(1));
        for (int x = 54; x < width - 28; x += 48) {
            g.drawLine(x, 34, x, height - 34);
        }
        for (int y = 54; y < height - 28; y += 48) {
            g.drawLine(34, y, width - 34, y);
        }
    }

    private void drawPaths(Graphics2D g) {
        g.setStroke(new BasicStroke(12, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(148, 163, 184, 70));
        for (Path path : campus.getPaths()) {
            g.drawLine(path.getFrom().getX(), path.getFrom().getY() + 2, path.getTo().getX(), path.getTo().getY() + 2);
        }

        g.setStroke(new BasicStroke(8, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (Path path : campus.getPaths()) {
            g.setColor(toColor(analyzer.analyzePath(path)));
            g.drawLine(path.getFrom().getX(), path.getFrom().getY(), path.getTo().getX(), path.getTo().getY());

            int midX = (path.getFrom().getX() + path.getTo().getX()) / 2;
            int midY = (path.getFrom().getY() + path.getTo().getY()) / 2;
            drawPillText(g, path.getCurrentPeople() + "/" + path.getCapacity(), midX + 8, midY - 18);
        }
    }

    private void drawBuildings(Graphics2D g) {
        Font nameFont = getFont().deriveFont(Font.BOLD, 13f);
        Font countFont = getFont().deriveFont(Font.PLAIN, 11f);
        for (Building building : campus.getBuildings()) {
            CongestionLevel level = analyzer.analyzeBuilding(building);
            int x = building.getX() - BUILDING_RADIUS;
            int y = building.getY() - BUILDING_RADIUS;

            g.setColor(SHADOW);
            g.fillOval(x + 4, y + 6, BUILDING_RADIUS * 2, BUILDING_RADIUS * 2);

            g.setColor(toColor(level));
            g.fillOval(x, y, BUILDING_RADIUS * 2, BUILDING_RADIUS * 2);
            g.setColor(new Color(255, 255, 255, 190));
            g.setStroke(new BasicStroke(4));
            g.drawOval(x + 3, y + 3, BUILDING_RADIUS * 2 - 6, BUILDING_RADIUS * 2 - 6);
            g.setColor(new Color(31, 41, 55, 155));
            g.setStroke(new BasicStroke(1.5f));
            g.drawOval(x, y, BUILDING_RADIUS * 2, BUILDING_RADIUS * 2);

            String title = building.getName();
            String count = building.getCurrentPeople() + "/" + building.getCapacity();
            g.setFont(nameFont);
            FontMetrics fm = g.getFontMetrics();
            g.setColor(TEXT);
            g.drawString(title, building.getX() - fm.stringWidth(title) / 2, building.getY() + 4);
            g.setFont(countFont);
            fm = g.getFontMetrics();
            g.setColor(new Color(255, 255, 255, 230));
            g.fillRoundRect(building.getX() - fm.stringWidth(count) / 2 - 6, building.getY() + 10, fm.stringWidth(count) + 12, 16, 12, 12);
            g.setColor(MUTED_TEXT);
            g.drawString(count, building.getX() - fm.stringWidth(count) / 2, building.getY() + 20);
        }
    }

    private void drawLegend(Graphics2D g) {
        Point position = findLegendPosition();
        int x = position.x;
        int y = position.y;

        g.setColor(new Color(255, 255, 255, 220));
        g.fillRoundRect(x, y, LEGEND_WIDTH, LEGEND_HEIGHT, 18, 18);
        g.setColor(PANEL_BORDER);
        g.drawRoundRect(x, y, LEGEND_WIDTH, LEGEND_HEIGHT, 18, 18);

        g.setFont(getFont().deriveFont(Font.BOLD, 13f));
        g.setColor(TEXT);
        g.drawString("혼잡도 범례", x + 16, y + 24);
        g.setFont(getFont().deriveFont(Font.PLAIN, 12f));
        drawLegendItem(g, x + 16, y + 48, toColor(CongestionLevel.LOW), "LOW 여유");
        drawLegendItem(g, x + 16, y + 68, toColor(CongestionLevel.MEDIUM), "MEDIUM 보통");
        drawLegendItem(g, x + 16, y + 88, toColor(CongestionLevel.HIGH), "HIGH 혼잡");
    }

    private Point findLegendPosition() {
        int right = Math.max(LEGEND_MARGIN, getWidth() - LEGEND_WIDTH - LEGEND_MARGIN);
        int bottom = Math.max(LEGEND_MARGIN, getHeight() - LEGEND_HEIGHT - LEGEND_MARGIN);
        Point[] candidates = {
                new Point(right, bottom),
                new Point(right, LEGEND_MARGIN),
                new Point(LEGEND_MARGIN, bottom),
                new Point(LEGEND_MARGIN, LEGEND_MARGIN)
        };

        Point best = candidates[0];
        int bestScore = Integer.MAX_VALUE;
        for (Point candidate : candidates) {
            Rectangle area = new Rectangle(candidate.x - 12, candidate.y - 12, LEGEND_WIDTH + 24, LEGEND_HEIGHT + 24);
            int score = calculateLegendOverlapScore(area);
            if (score < bestScore) {
                best = candidate;
                bestScore = score;
            }
            if (score == 0) {
                break;
            }
        }
        return best;
    }

    private int calculateLegendOverlapScore(Rectangle area) {
        int score = 0;
        int buildingDiameter = BUILDING_RADIUS * 2;
        for (Building building : campus.getBuildings()) {
            Rectangle buildingBounds = new Rectangle(
                    building.getX() - BUILDING_RADIUS - 10,
                    building.getY() - BUILDING_RADIUS - 10,
                    buildingDiameter + 20,
                    buildingDiameter + 20
            );
            if (area.intersects(buildingBounds)) {
                score += 10;
            }
        }

        for (Path path : campus.getPaths()) {
            Line2D line = new Line2D.Double(
                    path.getFrom().getX(),
                    path.getFrom().getY(),
                    path.getTo().getX(),
                    path.getTo().getY()
            );
            if (line.intersects(area)) {
                score += 2;
            }
        }
        return score;
    }

    private void drawLegendItem(Graphics2D g, int x, int y, Color color, String text) {
        g.setColor(color);
        g.fillRoundRect(x, y - 10, 14, 14, 8, 8);
        g.setColor(new Color(31, 41, 55, 90));
        g.drawRoundRect(x, y - 10, 14, 14, 8, 8);
        g.setColor(MUTED_TEXT);
        g.drawString(text, x + 22, y + 2);
    }

    private void drawPillText(Graphics2D g, String text, int x, int y) {
        Font originalFont = g.getFont();
        g.setFont(originalFont.deriveFont(Font.BOLD, 11f));
        FontMetrics fm = g.getFontMetrics();
        int width = fm.stringWidth(text) + 14;
        int height = 20;

        g.setColor(new Color(255, 255, 255, 220));
        g.fillRoundRect(x, y, width, height, 14, 14);
        g.setColor(new Color(148, 163, 184, 130));
        g.drawRoundRect(x, y, width, height, 14, 14);
        g.setColor(TEXT);
        g.drawString(text, x + 7, y + 14);
        g.setFont(originalFont);
    }

    private Color toColor(CongestionLevel level) {
        if (level == CongestionLevel.HIGH) return new Color(239, 89, 82);
        if (level == CongestionLevel.MEDIUM) return new Color(245, 171, 66);
        return new Color(72, 187, 120);
    }
}
