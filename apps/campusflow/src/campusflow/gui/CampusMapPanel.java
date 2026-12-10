package campusflow.gui;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.CongestionLevel;
import campusflow.model.PlaceKind;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.WalkMetrics;

import javax.swing.JPanel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.BorderFactory;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Rectangle;
import java.awt.geom.Line2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.ActionListener;
import java.awt.event.ActionEvent;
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
 * 건물 원의 색은 혼잡도, 보행로는 시나리오 진입 대기·수요 상태다.
 * 시나리오 없는 기준선에서는 파란 농도로 구간 인원을 표시한다.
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
    private static final double MIN_ZOOM = .5, MAX_ZOOM = 4;
    private double zoom = 1, panX, panY;
    private boolean legendExpanded = true;
    private final JButton legendToggle = new JButton("접기");
    private Point dragOrigin;
    private double dragPanX, dragPanY;
    private boolean dragged;
    private final JButton zoomOut = new JButton("-"), zoomIn = new JButton("+"), fitView = new JButton("전체 맞춤");
    private final JLabel zoomLabel = new JLabel("100%", JLabel.CENTER);
    private final JPanel viewControls = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0)) {
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.PANEL); g.fillRoundRect(0, 0, getWidth()-1, getHeight()-1, 14, 14);
            g.setColor(Theme.RULE); g.drawRoundRect(0, 0, getWidth()-1, getHeight()-1, 14, 14);g.dispose();
        }
    };

    /** 시간대별 최댓값에 재정규화하지 않는 고정 인원 구간. 용량 판정이 아니다. */
    private static final Color[] WALK_COLORS = {
        new Color(147, 197, 253), new Color(59, 130, 246),
        new Color(29, 78, 216), new Color(30, 58, 138)
    };
    private final List<WalkSegment> walkSegments = new ArrayList<WalkSegment>();
    private WalkSegment selectedWalk;
    private Building selectedBuilding;

    private static class WalkSegment {
        private final CampusLayout.Walk walk;
        private final Link link;
        private WalkSegment(CampusLayout.Walk walk, Link link) {
            this.walk = walk;
            this.link = link;
        }
    }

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
        // 등록된 Link 객체에 직접 연결한다. 출발-도착 집계로 구간 인원을 추정하지 않는다.
        for (CampusLayout.Walk walk : layout.getWalks()) {
            Floor from = layout.resolveWalkFloor(campus, walk.getFrom());
            Floor to = layout.resolveWalkFloor(campus, walk.getTo());
            Link link = from == null || to == null ? null : campus.findLink(from, to);
            if (link == null || link.getType() != LinkType.WALK) {
                throw new IllegalArgumentException("지도와 엔진의 보행로가 다릅니다: "
                        + walk.getFrom().getName() + " - " + walk.getTo().getName());
            }
            walkSegments.add(new WalkSegment(walk, link));
        }
        setToolTipText("");
        setPreferredSize(new Dimension(760, 560));
        setBackground(Theme.SUNKEN);
        setOpaque(true);

        setLayout(null);
        setFocusable(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        buildViewControls();
        MouseAdapter gestures = new MouseAdapter() {
            public void mousePressed(MouseEvent event) {
                if ((!SwingUtilities.isLeftMouseButton(event) && !SwingUtilities.isMiddleMouseButton(event)) || covered(event.getPoint())) return;
                requestFocusInWindow();
                dragOrigin=event.getPoint();dragPanX=panX;dragPanY=panY;dragged=false;
            }
            public void mouseDragged(MouseEvent event) {
                if(dragOrigin==null)return;
                if(!dragged && dragOrigin.distance(event.getPoint())<4)return;
                dragged=true;panX=dragPanX+event.getX()-dragOrigin.x;panY=dragPanY+event.getY()-dragOrigin.y;
                updateTransform();setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));repaint();
            }
            public void mouseReleased(MouseEvent event) {
                dragOrigin=null;setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            }
            public void mouseClicked(MouseEvent event) {
                if(dragged){dragged=false;return;}
                if(event.getButton()!=MouseEvent.BUTTON1 && event.getButton()!=MouseEvent.NOBUTTON)return;
                if(covered(event.getPoint()))return;
                Building hit=findBuildingAt(event.getX(),event.getY());
                if(hit!=null && buildingListener!=null)buildingListener.onBuildingSelected(hit);
                else {selectedBuilding=null;selectedWalk=findWalkAt(event.getX(),event.getY());repaint();}
            }
            public void mouseWheelMoved(MouseWheelEvent event) {
                if(dragOrigin!=null || covered(event.getPoint()))return;
                double turns=Math.max(-8,Math.min(8,event.getPreciseWheelRotation()));
                zoomAt(zoom*Math.pow(1.15,-turns),event.getPoint());event.consume();
            }
        };
        addMouseListener(gestures);addMouseMotionListener(gestures);addMouseWheelListener(gestures);
    }

    private void buildViewControls() {
        viewControls.setOpaque(false);viewControls.setBorder(BorderFactory.createEmptyBorder(6,6,6,6));
        for(JButton button:new JButton[]{zoomOut,zoomIn,fitView}) {
            button.setFont(Theme.sans(Font.BOLD,button==fitView?11f:17f));
            button.setForeground(Theme.INK);button.setBackground(Theme.SUNKEN);
            button.setBorder(BorderFactory.createEmptyBorder(4,10,4,10));
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        zoomLabel.setFont(Theme.sans(Font.BOLD,11f));zoomLabel.setForeground(Theme.MUTED);zoomLabel.setPreferredSize(new Dimension(46,26));
        zoomLabel.setToolTipText("전체 맞춤 대비 확대 비율 · 휠로 확대/축소, 드래그로 이동");
        zoomOut.setToolTipText("축소");zoomOut.getAccessibleContext().setAccessibleName("지도 축소");
        zoomIn.setToolTipText("확대");zoomIn.getAccessibleContext().setAccessibleName("지도 확대");
        fitView.setToolTipText("전체 캠퍼스를 다시 맞춰 표시");
        zoomOut.addActionListener(new ActionListener(){public void actionPerformed(ActionEvent event){zoomOut();}});
        zoomIn.addActionListener(new ActionListener(){public void actionPerformed(ActionEvent event){zoomIn();}});
        fitView.addActionListener(new ActionListener(){public void actionPerformed(ActionEvent event){resetView();}});
        viewControls.add(zoomOut);viewControls.add(zoomLabel);viewControls.add(zoomIn);viewControls.add(fitView);add(viewControls);
        updateViewControls();
        legendToggle.setFont(Theme.sans(Font.BOLD, 11f));
        legendToggle.setForeground(Theme.MUTED);
        legendToggle.setBackground(Theme.PANEL);
        legendToggle.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.RULE), BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        legendToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        legendToggle.setToolTipText("지도 범례 접기/펼치기");
        legendToggle.getAccessibleContext().setAccessibleName("지도 범례 접기");
        legendToggle.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent event) {
                legendExpanded = !legendExpanded;
                legendToggle.setText(legendExpanded ? "접기" : "범례 펼치기");
                legendToggle.getAccessibleContext().setAccessibleName(legendExpanded ? "지도 범례 접기" : "지도 범례 펼치기");
                doLayout();
                repaint();
            }
        });
        add(legendToggle);
    }

    @Override public void doLayout() {
        Dimension size=viewControls.getPreferredSize();
        viewControls.setBounds(Math.max(8,getWidth()-size.width-14),12,size.width,size.height);
        Rectangle legend = legendBounds();
        if (legendExpanded) legendToggle.setBounds(legend.x + legend.width - 62, legend.y + 5, 54, 24);
        else legendToggle.setBounds(legend);
    }

    public void zoomIn(){zoomAt(zoom*1.25,new Point(getWidth()/2,getHeight()/2));}
    public void zoomOut(){zoomAt(zoom/1.25,new Point(getWidth()/2,getHeight()/2));}
    public void resetView(){zoom=1;panX=0;panY=0;dragOrigin=null;dragged=false;setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));updateViewControls();repaint();}

    private void zoomAt(double requested,Point anchor) {
        if(layout.isEmpty()||getWidth()<=0||getHeight()<=0||!Double.isFinite(requested))return;
        updateTransform();
        double worldX=(anchor.x-offsetX)/scale,worldY=(anchor.y-offsetY)/scale;
        double next=Math.max(MIN_ZOOM,Math.min(MAX_ZOOM,requested));
        if(next==zoom)return;
        zoom=next;updateTransform();
        panX+=anchor.x-(worldX*scale+offsetX);panY+=anchor.y-(worldY*scale+offsetY);
        updateTransform();updateViewControls();repaint();
    }

    private void updateViewControls() {
        zoomLabel.setText(Math.round(zoom*100)+"%");
        zoomIn.setEnabled(!layout.isEmpty()&&zoom<MAX_ZOOM);zoomOut.setEnabled(!layout.isEmpty()&&zoom>MIN_ZOOM);fitView.setEnabled(!layout.isEmpty());
    }

    private Rectangle legendBounds() {
        int width = legendExpanded ? 228 : 112, height = legendExpanded ? 208 : 32;
        return new Rectangle(getWidth()-width-16, getHeight()-height-16, width, height);
    }
    private boolean covered(Point point){return legendBounds().contains(point)||viewControls.getBounds().contains(point);}

    private void reveal(int worldX,int worldY) {
        if(getWidth()<=0||getHeight()<=0)return;
        updateTransform();int x=px(worldX),y=py(worldY);
        if(x>=40&&x<=getWidth()-40&&y>=50&&y<=getHeight()-40&&!covered(new Point(x,y)))return;
        panX+=getWidth()*.45-x;panY+=getHeight()*.4-y;updateTransform();
    }

    public void setBuildingListener(BuildingListener listener) {
        this.buildingListener = listener;
    }

    Link getSelectedWalkLink() {
        return selectedWalk == null ? null : selectedWalk.link;
    }

    Building getSelectedBuilding() { return selectedBuilding; }

    boolean canHighlight(Building building) {
        return building.isLecture() && layout.findByBuilding(building.getName()) != null;
    }

    void highlightBuilding(Building building) {
        selectedBuilding = building;
        selectedWalk = null;
        CampusLayout.Place place=layout.findByBuilding(building.getName());
        if(place!=null)reveal(place.getX(),place.getY());
        repaint();
    }

    void setSelectedWalkLink(Link link) {
        selectedBuilding = null;
        selectedWalk = null;
        if (link != null) {
            for (WalkSegment segment : walkSegments) {
                if (segment.link == link) {
                    selectedWalk = segment;
                    List<CampusLayout.Position> points=segment.walk.getPoints();
                    CampusLayout.Position middle=points.get(points.size()/2);reveal(middle.getX(),middle.getY());
                    break;
                }
            }
        }
        repaint();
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
        drawBuildings(g);
        drawLegend(g);
        drawSelectedWalk(g);
        g.dispose();
    }

    /** 배치 좌표계를 패널 크기에 맞춘다. 비율은 유지한다. */
    private void updateTransform() {
        if(layout.isEmpty()||getWidth()<=0||getHeight()<=0)return;
        int[] bounds=layout.getBounds(MARGIN);
        double fit=Math.min((double)getWidth()/bounds[2],(double)getHeight()/bounds[3]);
        scale=fit*zoom;
        double width=bounds[2]*scale,height=bounds[3]*scale;
        double limitX=Math.max(0,(width-getWidth())/2)+getWidth()*.3;
        double limitY=Math.max(0,(height-getHeight())/2)+getHeight()*.3;
        panX=Math.max(-limitX,Math.min(limitX,panX));panY=Math.max(-limitY,Math.min(limitY,panY));
        offsetX=(getWidth()-width)/2-bounds[0]*scale+panX;
        offsetY=(getHeight()-height)/2-bounds[1]*scale+panY;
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


    private static Color walkColor(int count) {
        if (count >= 300) return WALK_COLORS[3];
        if (count >= 150) return WALK_COLORS[2];
        if (count >= 50) return WALK_COLORS[1];
        return count > 0 ? WALK_COLORS[0] : Theme.RULE;
    }

    private Color segmentColor(Link link, int count) {
        WalkMetrics metrics = snapshot.getWalkMetrics(link);
        if (metrics == null) return walkColor(count);
        if (metrics.capacity <= 0) return Theme.FAINT;
        if (metrics.queued > 0) return new Color(220, 38, 38);
        if (metrics.getRatio() > 1) return new Color(217, 119, 6);
        return count > 0 ? WALK_COLORS[1] : Theme.RULE;
    }

    private Path2D walkPath(CampusLayout.Walk walk) {
        Path2D path = new Path2D.Double();
        boolean first = true;
        for (CampusLayout.Position point : walk.getPoints()) {
            if (first) path.moveTo(px(point.getX()), py(point.getY()));
            else path.lineTo(px(point.getX()), py(point.getY()));
            first = false;
        }
        return path;
    }

    private void drawWalks(Graphics2D g) {
        for (WalkSegment segment : walkSegments) {
            Path2D path = walkPath(segment.walk);
            if (segment == selectedWalk) {
                g.setColor(Theme.MEDIUM);
                g.setStroke(new BasicStroke(11f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(path);
            }
            int count = snapshot.getOccupancy().getLinkCount(segment.link);
            g.setColor(segmentColor(segment.link, count));
            g.setStroke(new BasicStroke((float) Math.max(3, 6 * scale),
                    BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(path);
        }
        // 상위 구간 중 건물·다른 숫자와 겹치지 않는 곳만 숫자를 붙인다.
        List<WalkSegment> ordered = new ArrayList<WalkSegment>(walkSegments);
        Collections.sort(ordered, new Comparator<WalkSegment>() {
            @Override
            public int compare(WalkSegment a, WalkSegment b) {
                return Integer.compare(snapshot.getOccupancy().getLinkCount(b.link),
                        snapshot.getOccupancy().getLinkCount(a.link));
            }
        });
        List<Rectangle> occupied = new ArrayList<Rectangle>();
        occupied.add(new Rectangle(getWidth() - 244, getHeight() - 224, 244, 224));
        for (Building building : campus.getBuildings()) {
            if (!building.isLecture()) continue;
            CampusLayout.Place place = layout.findByBuilding(building.getName());
            if (place == null) continue;
            int r = radiusOf(building) + 4;
            occupied.add(new Rectangle(px(place.getX()) - r, py(place.getY()) - r, 2*r, 2*r));
        }
        g.setFont(Theme.sans(Font.BOLD, 11f));
        int shown = 0;
        for (WalkSegment segment : ordered) {
            int count = snapshot.getOccupancy().getLinkCount(segment.link);
            if (count < 50 || shown >= 5) break;
            List<CampusLayout.Position> points = segment.walk.getPoints();
            CampusLayout.Position a = points.get((points.size() - 1) / 2);
            CampusLayout.Position b = points.get((points.size() - 1) / 2 + 1);
            int x = (px(a.getX()) + px(b.getX())) / 2;
            int y = (py(a.getY()) + py(b.getY())) / 2;
            String label = count + "명";
            int w = g.getFontMetrics().stringWidth(label) + 12;
            Rectangle box = new Rectangle(x - w/2, y - 10, w, 20);
            boolean overlaps = false;
            for (Rectangle other : occupied) if (box.intersects(other)) overlaps = true;
            if (overlaps) continue;
            occupied.add(box);
            g.setColor(Theme.PANEL);
            g.fillRoundRect(box.x, box.y, box.width, box.height, 8, 8);
            g.setColor(segmentColor(segment.link, count));
            g.drawString(label, box.x + 6, y + 4);
            shown++;
        }
    }

    private WalkSegment findWalkAt(int x, int y) {
        updateTransform();
        WalkSegment best = null;
        double nearest = 8.0;
        for (WalkSegment segment : walkSegments) {
            List<CampusLayout.Position> points = segment.walk.getPoints();
            for (int i = 1; i < points.size(); i++) {
                CampusLayout.Position a = points.get(i - 1), b = points.get(i);
                double distance = Line2D.ptSegDist(px(a.getX()), py(a.getY()),
                        px(b.getX()), py(b.getY()), x, y);
                if (distance < nearest) { nearest = distance; best = segment; }
            }
        }
        return best;
    }

    private String walkDescription(WalkSegment segment) {
        return "현재 " + snapshot.getOccupancy().getLinkCount(segment.link) + "명 · "
                + Math.round(segment.link.getDistance()) + "m · 용량 미정";
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        if (layout.isEmpty() || covered(event.getPoint())) return null;
        updateTransform();
        for (CampusLayout.Place place : layout.getPlaces()) {
            if (place.getKind() == PlaceKind.DORM
                    && Math.abs(event.getX() - px(place.getX())) <= 25
                    && Math.abs(event.getY() - py(place.getY())) <= 10) {
                return place.getDisplayName();
            }
        }
        if (snapshot == null) return null;
        Building building = findBuildingAt(event.getX(), event.getY());
        if (building != null) {
            CampusLayout.Place place = layout.findByBuilding(building.getName());
            int count = snapshot.getOccupancy().getBuildingCount(building);
            int capacity = building.getCapacity();
            String status = capacity > 0
                    ? analyzer.analyzeBuilding(building, snapshot.getOccupancy()).getDescription() + " · 점유율 "
                        + String.format(java.util.Locale.ROOT, "%.1f%%", analyzer.getBuildingRatio(building, snapshot.getOccupancy()) * 100)
                    : "점유율 미정 · 등록 정원 없음";
            return "<html><b>" + html(place == null ? building.getName() : place.getDisplayName())
                    + "</b><br>" + status + "<br>현재 " + count + "명"
                    + (capacity > 0 ? " / 등록 정원 " + capacity + "명" : "") + "</html>";
        }
        WalkSegment segment = findWalkAt(event.getX(), event.getY());
        if (segment == null) return null;
        WalkMetrics metrics = snapshot.getWalkMetrics(segment.link);
        if (metrics != null) {
            StringBuilder text = new StringBuilder("<html>");
            text.append(html(layout.displayName(segment.link.getFrom().getBuilding().getName()) + " → "
                    + layout.displayName(segment.link.getTo().getBuilding().getName())));
            for (String line : metrics.getDetailLines()) text.append("<br>").append(html(line));
            return text.append("</html>").toString();
        }
        return segment.walk.getFrom().getDisplayName() + " ↔ " + segment.walk.getTo().getDisplayName()
                + " / " + walkDescription(segment);
    }

    private static String html(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void drawSelectedWalk(Graphics2D g) {
        if (selectedWalk == null) return;
        WalkMetrics metrics = snapshot.getWalkMetrics(selectedWalk.link);
        if (metrics != null) {
            List<String> lines = new ArrayList<String>();
            lines.add(layout.displayName(selectedWalk.link.getFrom().getBuilding().getName()) + " → "
                    + layout.displayName(selectedWalk.link.getTo().getBuilding().getName()));
            lines.add("구간 이동 " + snapshot.getOccupancy().getLinkCount(selectedWalk.link) + "명 · "
                    + Math.round(selectedWalk.link.getDistance()) + "m");
            Collections.addAll(lines, metrics.getDetailLines());
            lines.add("점 대기 모델 · 합류부 면적/역류 미반영");
            g.setFont(Theme.sans(Font.PLAIN, 11f));
            int w = Math.min(560, Math.max(280, getWidth() - 276));
            List<String> wrapped = new ArrayList<String>();
            for (String line : lines) {
                String part = "";
                for (int i = 0; i < line.length(); i++) {
                    if (g.getFontMetrics().stringWidth(part + line.charAt(i)) > w - 24) {
                        wrapped.add(part); part = "";
                    }
                    part += line.charAt(i);
                }
                wrapped.add(part);
            }
            int h = wrapped.size() * 17 + 18, y = getHeight() - h - 14;
            g.setColor(Theme.PANEL); g.fillRoundRect(14, y, w, h, 10, 10);
            g.setColor(Theme.RULE); g.drawRoundRect(14, y, w, h, 10, 10);
            g.setColor(Theme.INK);
            for (int i = 0; i < wrapped.size(); i++) g.drawString(wrapped.get(i), 26, y + 20 + i * 17);
            return;
        }
        String title = selectedWalk.walk.getFrom().getDisplayName() + " ↔ "
                + selectedWalk.walk.getTo().getDisplayName();
        g.setFont(Theme.sans(Font.BOLD, 12f));
        String detail = walkDescription(selectedWalk);
        int w = Math.max(g.getFontMetrics().stringWidth(title),
                g.getFontMetrics().stringWidth(detail)) + 24;
        int y = getHeight() - 64;
        g.setColor(Theme.PANEL);
        g.fillRoundRect(14, y, w, 50, 10, 10);
        g.setColor(Theme.INK);
        g.drawString(title, 26, y + 19);
        g.setFont(Theme.sans(Font.PLAIN, 11f));
        g.setColor(Theme.MUTED);
        g.drawString(detail, 26, y + 38);
    }

    private void drawNonLecturePlaces(Graphics2D g) {
        g.setFont(Theme.sans(Font.BOLD, (float) Math.max(9, 10 * scale)));
        FontMetrics fm = g.getFontMetrics();
        for (CampusLayout.Place place : layout.getPlaces()) {
            if (place.isLecture()) continue;
            if (place.getKind().isWalkNode()) {
                int x = px(place.getX()), y = py(place.getY());
                Floor floor = layout.resolveWalkFloor(campus, place);
                int queued = floor == null ? 0 : snapshot.getOccupancy().getQueuedAt(floor);
                if (queued > 0) {
                    g.setColor(new Color(220, 38, 38));
                    g.fillOval(x - 6, y - 6, 12, 12);
                    g.drawString("대기 " + queued, x + 8, y - 5);
                }
                g.setColor(Theme.PANEL);
                g.fillOval(x - 3, y - 3, 6, 6);
                g.setColor(Theme.ACCENT_DEEP);
                g.drawOval(x - 3, y - 3, 6, 6);
                continue;
            }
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
                g.drawString(place.getDisplayName(),
                        x - fm.stringWidth(place.getDisplayName()) / 2, y + r + 12);
                continue;
            }

            int w = fm.stringWidth(place.getDisplayName()) + 14;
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
            g.drawString(place.getDisplayName(), x - fm.stringWidth(place.getDisplayName()) / 2,
                    y + fm.getAscent() / 2 - 1);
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
            g.setColor(building == selectedBuilding ? Theme.ACCENT : Theme.PANEL);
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
        if (!legendExpanded) return;
        int w = 228;
        int h = 208;
        Rectangle box=legendBounds();
        int x=box.x,y=box.y;

        g.setColor(Theme.PANEL);
        g.fillRoundRect(x, y, w, h, 10, 10);
        g.setColor(Theme.RULE);
        g.setStroke(new BasicStroke(1f));
        g.drawRoundRect(x, y, w, h, 10, 10);

        g.setFont(Theme.sans(Font.BOLD, 11f));
        g.setColor(Theme.INK);
        g.drawString("건물 혼잡도", x + 14, y + 20);

        CongestionLevel[] levels = {CongestionLevel.LOW, CongestionLevel.MEDIUM, CongestionLevel.HIGH};
        String[] labels = {"여유", "보통", "혼잡"};
        g.setFont(Theme.sans(Font.PLAIN, 11f));
        for (int i = 0; i < levels.length; i++) {
            g.setColor(Theme.of(levels[i]));
            g.fillRoundRect(x + 14, y + 30 + i * 18, 12, 12, 4, 4);
            g.setColor(Theme.MUTED);
            g.drawString(labels[i], x + 34, y + 40 + i * 18);
        }
        g.setFont(Theme.sans(Font.BOLD, 11f));
        if (!snapshot.getWalkMetrics().isEmpty()) {
            g.drawString("보행로 · 시나리오 예측", x + 14, y + 105);
            String[] names = {"빨강: 진입 대기 발생", "주황: 수요/용량 > 1", "파랑: 모델상 대기 없음", "회색: 미정 또는 이동 0명"};
            Color[] colors = {new Color(220, 38, 38), new Color(217, 119, 6), WALK_COLORS[1], Theme.FAINT};
            for (int i = 0; i < names.length; i++) {
                g.setColor(colors[i]); g.drawString(names[i], x + 14, y + 125 + 16 * i);
            }
            g.setColor(Theme.MUTED);
            g.drawString("길 클릭: 기준·밀도·대기·지연", x + 14, y + 194);
            return;
        }
        g.drawString("길 구간 이동 인원 · 용량 미정", x + 14, y + 105);
        String[] bands = {"1–49명", "50–149명", "150–299명", "300명 이상"};
        for (int i = 0; i < WALK_COLORS.length; i++) {
            g.setColor(WALK_COLORS[i]);
            g.fillRoundRect(x + 14, y + 117 + 16*i, 22, 5, 4, 4);
            g.setColor(Theme.MUTED);
            g.drawString(bands[i], x + 45, y + 123 + 16*i);
        }
        g.drawString("길 클릭: 구간 정보 · 회색: 0명", x + 14, y + 194);
    }

    private Building findBuildingAt(int screenX, int screenY) {
        if (layout.isEmpty()) return null;
        updateTransform();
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
