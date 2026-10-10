package campusflow.gui;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.CongestionLevel;
import campusflow.model.PlaceKind;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationSnapshot;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 캠퍼스 지도. 현재 구현이 쓰던 건물 단위 표현이다.
 *
 * 건물 원의 색이 혼잡도, 크기가 정원이다. 건물 사이 곡선은 그 순간 이동 중인 인원이고,
 * 건물 위 옅은 원은 그 건물 안에서 층을 옮기는 인원이다.
 *
 * 배치와 보행로는 {@code data/campus_places.csv} / {@code campus_walks.csv} 에서 읽는다.
 * 1픽셀 = 1.1063m 축척으로 생성된 WALK 간선과 같은 보행로를 그린다.
 */
public class CampusMapPanel extends JPanel {
    /** 건물 선택을 프레임에 알린다. */
    public interface BuildingListener {
        void onBuildingSelected(Building building);
    }

    private static final int MARGIN = 46;

    /** 그리는 이동 곡선 수. 통행량 상위만 남긴다 — 목업(inter.slice(0,20))과 같다. */
    private static final int MAX_FLOW_ARCS = 20;

    private final Campus campus;
    private final CampusLayout layout;
    private final CongestionAnalyzer analyzer;
    private final int maxCapacity;
    private BuildingListener buildingListener;
    private SimulationSnapshot snapshot;

    // 화면 좌표 변환 — 마우스 판정에도 쓴다
    private double scale = 1.0;
    private double offsetX;
    private double offsetY;

    public CampusMapPanel(Campus campus, CampusLayout layout, CongestionAnalyzer analyzer) {
        this.campus = campus;
        this.layout = layout;
        this.analyzer = analyzer;
        int maximum = 1;
        for (Building building : campus.getBuildings()) {
            maximum = Math.max(maximum, building.getCapacity());
        }
        this.maxCapacity = maximum;
        setPreferredSize(new Dimension(760, 560));
        setBackground(Theme.SUNKEN);
        setOpaque(true);

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                Building hit = findBuildingAt(event.getX(), event.getY());
                if (hit != null && buildingListener != null) {
                    buildingListener.onBuildingSelected(hit);
                }
            }
        });
    }

    public void setBuildingListener(BuildingListener listener) {
        this.buildingListener = listener;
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

        if (layout.isEmpty() || snapshot == null) {
            g.setColor(Theme.FAINT);
            g.setFont(Theme.sans(Font.PLAIN, 13f));
            g.drawString("캠퍼스 배치 자료가 없습니다 (data/campus_places.csv)", 20, 30);
            g.dispose();
            return;
        }

        updateTransform();
        drawWalks(g);
        drawNonLecturePlaces(g);
        drawFlows(g);
        drawBuildings(g);
        drawLegend(g);
        drawNote(g);
        g.dispose();
    }

    /** 배치 좌표계를 패널 크기에 맞춘다. 비율은 유지한다. */
    private void updateTransform() {
        int[] bounds = layout.getBounds(MARGIN);
        double sx = (double) getWidth() / bounds[2];
        double sy = (double) getHeight() / bounds[3];
        scale = Math.min(sx, sy);
        offsetX = (getWidth() - bounds[2] * scale) / 2.0 - bounds[0] * scale;
        offsetY = (getHeight() - bounds[3] * scale) / 2.0 - bounds[1] * scale;
    }

    private int px(int x) {
        return (int) Math.round(x * scale + offsetX);
    }

    private int py(int y) {
        return (int) Math.round(y * scale + offsetY);
    }

    private int radiusOf(Building building) {
        double base = 15 + Math.sqrt((double) building.getCapacity() / maxCapacity) * 19;
        return (int) Math.round(base * scale);
    }

    private void drawWalks(Graphics2D g) {
        g.setColor(Theme.RULE);
        g.setStroke(new BasicStroke((float) Math.max(2, 7 * scale), BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND, 1f, new float[] {2f, (float) Math.max(4, 9 * scale)}, 0f));
        for (CampusLayout.Walk walk : layout.getWalks()) {
            g.drawLine(px(walk.getFrom().getX()), py(walk.getFrom().getY()),
                    px(walk.getTo().getX()), py(walk.getTo().getY()));
        }
    }

    private void drawNonLecturePlaces(Graphics2D g) {
        g.setFont(Theme.sans(Font.BOLD, (float) Math.max(9, 10 * scale)));
        FontMetrics fm = g.getFontMetrics();
        for (CampusLayout.Place place : layout.getPlaces()) {
            if (place.isLecture()) continue;
            int x = px(place.getX());
            int y = py(place.getY());

            if (place.getKind() == PlaceKind.STOP) {
                int r = (int) Math.round(8 * scale);
                g.setColor(Theme.ACCENT);
                g.fillOval(x - r, y - r, r * 2, r * 2);
                g.setColor(Theme.PANEL);
                g.setStroke(new BasicStroke(2f));
                g.drawOval(x - r, y - r, r * 2, r * 2);
                g.setColor(Theme.MUTED);
                g.drawString(place.getName(),
                        x - fm.stringWidth(place.getName()) / 2, y + r + 12);
                continue;
            }

            int w = fm.stringWidth(place.getName()) + 14;
            int h = fm.getHeight() + 2;
            RoundRectangle2D box = new RoundRectangle2D.Double(x - w / 2.0, y - h / 2.0, w, h, 8, 8);

            switch (place.getKind()) {
                case DORM:
                    g.setStroke(new BasicStroke(1.1f, BasicStroke.CAP_BUTT,
                            BasicStroke.JOIN_MITER, 1f, new float[] {4f, 3f}, 0f));
                    g.setColor(Theme.FAINT);
                    g.draw(box);
                    break;
                case FIELD:
                    g.setColor(new Color(Theme.LOW.getRed(), Theme.LOW.getGreen(),
                            Theme.LOW.getBlue(), 34));
                    g.fill(box);
                    g.setStroke(new BasicStroke(1f));
                    g.setColor(new Color(Theme.LOW.getRed(), Theme.LOW.getGreen(),
                            Theme.LOW.getBlue(), 128));
                    g.draw(box);
                    break;
                case GATE:
                    g.setColor(Theme.ACCENT_WASH);
                    g.fill(box);
                    g.setStroke(new BasicStroke(1.2f));
                    g.setColor(Theme.ACCENT);
                    g.draw(box);
                    break;
                default:
                    g.setColor(Theme.PANEL);
                    g.fill(box);
                    g.setStroke(new BasicStroke(1.2f));
                    g.setColor(Theme.RULE);
                    g.draw(box);
                    break;
            }
            g.setColor(place.getKind() == PlaceKind.GATE
                    ? Theme.ACCENT_DEEP : Theme.MUTED);
            g.drawString(place.getName(), x - fm.stringWidth(place.getName()) / 2,
                    y + fm.getAscent() / 2 - 1);
        }
    }

    /** 건물 간 이동 곡선. 굵기가 인원이다. */
    private void drawFlows(Graphics2D g) {
        Map<String, Integer> flows = snapshot.getBuildingFlows();
        if (flows.isEmpty()) return;

        int max = 1;
        for (Integer value : flows.values()) {
            max = Math.max(max, value);
        }
        g.setFont(Theme.mono(Font.BOLD, 10f));

        // 등교 시간대에는 출발 지점이 13곳이라 조합이 100개를 넘는다. 전부 그리면
        // 곡선이 얽혀 아무것도 읽히지 않으므로 통행량 상위만 그린다. 목업과 같은 수다.
        List<Map.Entry<String, Integer>> ordered =
                new ArrayList<Map.Entry<String, Integer>>(flows.entrySet());
        Collections.sort(ordered, new Comparator<Map.Entry<String, Integer>>() {
            @Override
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return Integer.compare(b.getValue(), a.getValue());
            }
        });

        int drawn = 0;
        for (Map.Entry<String, Integer> entry : ordered) {
            if (drawn >= MAX_FLOW_ARCS) break;
            String[] parts = entry.getKey().split("\\|");
            if (parts.length != 2 || parts[0].equals(parts[1])) continue;
            CampusLayout.Place from = layout.findByBuilding(parts[0]);
            CampusLayout.Place to = layout.findByBuilding(parts[1]);
            if (from == null || to == null) continue;
            drawn++;

            int count = entry.getValue();
            double x1 = px(from.getX());
            double y1 = py(from.getY());
            double x2 = px(to.getX());
            double y2 = py(to.getY());
            double dx = x2 - x1;
            double dy = y2 - y1;
            // 왕복이 겹치지 않도록 한쪽으로 휘게 한다
            double cx = (x1 + x2) / 2 - dy * 0.13;
            double cy = (y1 + y2) / 2 + dx * 0.13;

            Path2D curve = new Path2D.Double();
            curve.moveTo(x1, y1);
            curve.quadTo(cx, cy, x2, y2);

            boolean hot = (double) count / max > 0.55;
            g.setColor(hot ? Theme.HIGH : Theme.ACCENT);
            g.setStroke(new BasicStroke((float) (1.2 + (double) count / max * 10 * scale),
                    BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(curve);
        }
    }

    private void drawBuildings(Graphics2D g) {
        Occupancy occupancy = snapshot.getOccupancy();
        Map<String, Integer> flows = snapshot.getBuildingFlows();

        for (Building building : campus.getBuildings()) {
            // 생활관·정류장·교문 등은 배치 자료에서 작은 표식으로 따로 그린다.
            // 여기서 또 그리면 원과 표식이 겹친다.
            if (!building.isLecture()) continue;
            CampusLayout.Place place = layout.findByBuilding(building.getName());
            if (place == null) continue;

            int x = px(place.getX());
            int y = py(place.getY());
            int r = radiusOf(building);
            int count = occupancy.getBuildingCount(building);
            CongestionLevel level = analyzer.analyzeBuilding(building, occupancy);

            Integer inside = flows.get(building.getName() + "|" + building.getName());
            if (inside != null && inside > 0) {
                int glow = r + 4 + Math.min(10, inside / 6);
                g.setColor(new Color(Theme.ACCENT.getRed(), Theme.ACCENT.getGreen(),
                        Theme.ACCENT.getBlue(), Math.min(90, 26 + inside)));
                g.fillOval(x - glow, y - glow, glow * 2, glow * 2);
            }

            g.setColor(Theme.of(level));
            g.fillOval(x - r, y - r, r * 2, r * 2);
            g.setColor(new Color(255, 255, 255, 140));
            g.setStroke(new BasicStroke(3f));
            g.drawOval(x - r + 4, y - r + 4, r * 2 - 8, r * 2 - 8);
            g.setColor(Theme.PANEL);
            g.setStroke(new BasicStroke(3f));
            g.drawOval(x - r, y - r, r * 2, r * 2);

            g.setFont(Theme.sans(Font.BOLD, (float) Math.max(10, 12 * scale)));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(Theme.INK);
            g.drawString(building.getName(), x - fm.stringWidth(building.getName()) / 2, y + 3);

            String value = count + "/" + building.getCapacity()
                    + (inside != null && inside > 0 ? " ↕" + inside : "");
            g.setFont(Theme.mono(Font.PLAIN, (float) Math.max(8, 9.5 * scale)));
            fm = g.getFontMetrics();
            g.setColor(Theme.MUTED);
            g.drawString(value, x - fm.stringWidth(value) / 2, y + 16);
        }
    }

    private void drawLegend(Graphics2D g) {
        int w = 172;
        int h = 96;
        int x = getWidth() - w - 16;
        int y = getHeight() - h - 16;

        g.setColor(Theme.PANEL);
        g.fillRoundRect(x, y, w, h, 10, 10);
        g.setColor(Theme.RULE);
        g.setStroke(new BasicStroke(1f));
        g.drawRoundRect(x, y, w, h, 10, 10);

        g.setFont(Theme.sans(Font.BOLD, 11f));
        g.setColor(Theme.INK);
        g.drawString("혼잡도", x + 14, y + 20);

        CongestionLevel[] levels = {CongestionLevel.LOW, CongestionLevel.MEDIUM, CongestionLevel.HIGH};
        String[] labels = {"LOW 여유", "MEDIUM 보통", "HIGH 혼잡"};
        g.setFont(Theme.sans(Font.PLAIN, 11f));
        for (int i = 0; i < levels.length; i++) {
            g.setColor(Theme.of(levels[i]));
            g.fillRoundRect(x + 14, y + 30 + i * 18, 12, 12, 4, 4);
            g.setColor(Theme.MUTED);
            g.drawString(labels[i], x + 34, y + 40 + i * 18);
        }
    }

    private void drawNote(Graphics2D g) {
        String note = "배치·보행로 = 선문대 안전보행지도 기준 · 1px = 1.1063m";
        g.setFont(Theme.mono(Font.PLAIN, 10f));
        FontMetrics fm = g.getFontMetrics();
        int w = fm.stringWidth(note) + 14;
        g.setColor(Theme.MEDIUM_WASH);
        g.fillRoundRect(14, 12, w, 18, 4, 4);
        g.setColor(Theme.MEDIUM);
        g.setStroke(new BasicStroke(1f));
        g.drawRoundRect(14, 12, w, 18, 4, 4);
        g.drawString(note, 21, 25);
    }

    private Building findBuildingAt(int screenX, int screenY) {
        if (layout.isEmpty()) return null;
        for (Building building : campus.getBuildings()) {
            // 층 뷰로 넘어갈 것이 없는 노드는 클릭 대상이 아니다.
            if (!building.isLecture()) continue;
            CampusLayout.Place place = layout.findByBuilding(building.getName());
            if (place == null) continue;
            int r = radiusOf(building);
            Point center = new Point(px(place.getX()), py(place.getY()));
            if (center.distance(screenX, screenY) <= r) {
                return building;
            }
        }
        return null;
    }
}
