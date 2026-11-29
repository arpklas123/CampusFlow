package campusflow.gui;

import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.CongestionLevel;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Elevator;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.WalkMetrics;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.Scrollable;
import campusflow.simulation.elevator.ElevatorCarSnapshot;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** 상단 인원 요약과 우측 분석. 데이터는 기존 스냅샷에서만 읽는다. */
public class StatsPanel extends JPanel implements Scrollable {
    private final Campus campus;
    private final CampusLayout layout;
    private final CongestionAnalyzer analyzer;
    private final int totalStudents;
    private final JPanel summary = new JPanel(new GridLayout(1, 4, 12, 0));
    private final JLabel[] values = new JLabel[4];
    private final JProgressBar[] bars = new JProgressBar[4];
    private final JLabel[] shares = new JLabel[4];
    private final JLabel lowValue = new JLabel("0", JLabel.CENTER);
    private final JLabel mediumValue = new JLabel("0", JLabel.CENTER);
    private final JLabel highValue = new JLabel("0", JLabel.CENTER);
    private final JPanel floors = rowsPanel();
    private final JPanel stairs = rowsPanel();
    private final JPanel walks = rowsPanel();
    private final JPanel walkQueues = rowsPanel();
    private final DashboardCard scenarioCard;
    private final JPanel elevators = rowsPanel();
    private final DashboardCard elevatorCard;
    private final JLabel elevatorNote = DashboardCard.label("평균 대기 모델 · 실제 배차·만원 미탑승 제외", 11, Theme.MUTED);
    private String lastDetails = "";


    public StatsPanel(Campus campus, CongestionAnalyzer analyzer, int totalStudents) {
        this(campus, analyzer, totalStudents, new CampusLayout());
    }

    public StatsPanel(Campus campus, CongestionAnalyzer analyzer, int totalStudents, CampusLayout layout) {
        this.layout = layout;
        this.campus = campus;
        this.analyzer = analyzer;
        this.totalStudents = totalStudents;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        summary.setOpaque(false);
        String[] names = {"시뮬레이션 집계 인원", "수업 중 인원", "수업 전후 체류", "이동 중 인원"};
        String[] descriptions = {
            "수업 중 + 수업 전후 체류 + 이동 중 인원입니다. 공강 중 층을 떠난 학생 등은 집계하지 않습니다.",
            "선택한 요일과 시각에 대면 수업을 듣는 인원입니다.",
            "수업 후 출발 전 또는 다음 수업에 도착해 층에 머무는 인원입니다. 대기열 길이를 뜻하지 않습니다.",
            "선택한 시각에 계단·보행로·엘리베이터를 이용 중이거나 진입·승강장 대기 중인 인원입니다."
        };
        Color[] colors = {Theme.ACCENT, Theme.LOW, Theme.MEDIUM, Theme.HIGH};
        for (int i = 0; i < names.length; i++) {
            DashboardCard card = new DashboardCard(new BorderLayout(0, 7));
            JLabel caption = DashboardCard.label(names[i], 12, Theme.MUTED);
            caption.setToolTipText(descriptions[i]);
            card.add(caption, BorderLayout.NORTH);
            values[i] = DashboardCard.label("0 명", 25, Theme.INK);
            values[i].setToolTipText(descriptions[i]);
            card.add(values[i], BorderLayout.CENTER);
            JPanel footer = new JPanel(new BorderLayout(0, 7));
            footer.setOpaque(false);
            shares[i] = DashboardCard.label(" ", 11, Theme.MUTED);
            footer.add(shares[i], BorderLayout.NORTH);
            bars[i] = new JProgressBar(0, 1000);
            bars[i].setForeground(colors[i]);
            bars[i].setBackground(Theme.RULE_SOFT);
            bars[i].setBorderPainted(false);
            bars[i].setPreferredSize(new Dimension(0, 4));
            footer.add(bars[i], BorderLayout.SOUTH);
            card.add(footer, BorderLayout.SOUTH);
            summary.add(card);
        }
        DashboardCard levels = section("층별 혼잡도", null);
        JPanel chips = new JPanel(new GridLayout(1, 3, 6, 0));
        chips.setOpaque(false);
        chips.add(chip("여유", lowValue, Theme.LOW, Theme.LOW_WASH));
        chips.add(chip("보통", mediumValue, Theme.MEDIUM, Theme.MEDIUM_WASH));
        chips.add(chip("혼잡", highValue, Theme.HIGH, Theme.HIGH_WASH));
        levels.add(chips, BorderLayout.CENTER);
        addSection(levels);
        addSection(section("혼잡 상위 층", floors));
        DashboardCard stairCard = section("계단 이용 현황", stairs);
        stairCard.add(DashboardCard.label("점유율 80% 이상 혼잡 · 용량은 가정값", 11, Theme.MUTED), BorderLayout.SOUTH);
        addSection(stairCard);
        elevatorCard = section("엘리베이터 이용 현황", elevators);
        elevatorCard.add(elevatorNote, BorderLayout.SOUTH);
        elevatorCard.setVisible(!campus.getElevators().isEmpty());
        addSection(elevatorCard);
        scenarioCard = section("보행 병목 시나리오", walkQueues);
        scenarioCard.setVisible(false);
        addSection(scenarioCard);
        DashboardCard walkCard = section("이동 중인 보행 구간", walks);
        JLabel walkNote = DashboardCard.label("구간 내 이동 인원 · 진입 대기는 별도 표시", 11, Theme.MUTED);
        walkNote.setToolTipText("동시 수용 인원은 미정입니다. 시나리오의 진입 처리 용량과 대기는 보행 병목 카드에 표시합니다.");
        walkCard.add(walkNote, BorderLayout.SOUTH);
        addSection(walkCard);
    }

    public JPanel getSummaryPanel() { return summary; }

    private static JPanel rowsPanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setOpaque(false);
        return panel;
    }

    private DashboardCard section(String title, JPanel rows) {
        DashboardCard card = new DashboardCard(new BorderLayout(0, 12));
        JLabel heading = DashboardCard.label(title, 13, Theme.INK);
        heading.setFont(Theme.sans(Font.BOLD, 13));
        card.add(heading, BorderLayout.NORTH);
        if (rows != null) card.add(rows, BorderLayout.CENTER);
        return card;
    }

    private void addSection(DashboardCard card) {
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(card);
        add(Box.createVerticalStrut(12));
    }

    private JPanel chip(String title, JLabel value, Color color, Color wash) {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setBackground(wash);
        panel.setBorder(BorderFactory.createEmptyBorder(10, 4, 10, 4));
        JLabel caption = DashboardCard.label(title, 11, color.darker());
        caption.setHorizontalAlignment(JLabel.CENTER);
        value.setFont(Theme.sans(Font.BOLD, 23));
        value.setForeground(color.darker());
        panel.add(caption, BorderLayout.NORTH);
        panel.add(value, BorderLayout.CENTER);
        return panel;
    }

    private String levelText(CongestionLevel level) {
        return level == CongestionLevel.HIGH ? "혼잡" : level == CongestionLevel.MEDIUM ? "보통" : "여유";
    }

    private void row(JPanel parent, String title, String description, Color color) {
        JPanel row = new JPanel(new BorderLayout(0, 5));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.RULE_SOFT),
                BorderFactory.createEmptyBorder(8, 0, 10, 0)));
        JLabel name = DashboardCard.label(title, 12, Theme.INK);
        name.setToolTipText(title);
        JLabel detail = DashboardCard.label(description, 11, color);
        detail.setToolTipText(description);
        row.add(name, BorderLayout.NORTH);
        row.add(detail, BorderLayout.CENTER);
        parent.add(row);
    }

    public void update(SimulationSnapshot snapshot) {
        Occupancy occupancy = snapshot.getOccupancy();
        int onCampus = snapshot.getInClassCount() + snapshot.getWaitingCount() + snapshot.getMovingCount();
        int[] counts = {onCampus, snapshot.getInClassCount(), snapshot.getWaitingCount(), snapshot.getMovingCount()};
        for (int i = 0; i < counts.length; i++) {
            values[i].setText(String.format("%,d 명", counts[i]));
            int base = i == 0 ? totalStudents : onCampus;
            double share = base > 0 ? 100.0 * counts[i] / base : 0;
            bars[i].setValue((int) Math.round(share * 10));
            shares[i].setText(i == 0 ? String.format("분석 대상 %,d명 · %.1f%%", totalStudents, share)
                    : String.format("집계 인원 대비 %.1f%%", share));
        }
        int low = 0, medium = 0, high = 0;
        List<Floor> busy = new ArrayList<Floor>();
        for (Floor floor : campus.getFloors()) {
            if (!floor.getBuilding().isLecture()) continue;
            CongestionLevel level = analyzer.analyzeFloor(floor, occupancy);
            if (level == CongestionLevel.LOW) low++;
            else if (level == CongestionLevel.MEDIUM) medium++;
            else high++;
            if (occupancy.getFloorCount(floor) > 0) busy.add(floor);
        }
        lowValue.setText(String.valueOf(low));
        mediumValue.setText(String.valueOf(medium));
        highValue.setText(String.valueOf(high));
        scenarioCard.setVisible(!snapshot.getWalkMetrics().isEmpty());
        elevators.removeAll();
        elevatorNote.setText(snapshot.getElevatorStates().isEmpty()
                ? "평균 대기 모델 · 실제 배차·만원 미탑승 제외" : "가상 사건 운행 · 호기별 유효 한도 적용");
        for (Elevator elevator : campus.getElevators()) {
            ElevatorCarSnapshot car = snapshot.getElevatorStates().get(elevator);
            String detail = car == null ? "이용 수요 " + occupancy.getElevatorDemand(elevator) + "명 · 승강장 대기 "
                    + occupancy.getElevatorQueued(elevator) + "명 · 정원 " + elevator.getCapacity() + "명"
                    : "탑승 " + car.getOnboardCount() + "/" + car.getBoardingCapacity() + "명 · 승강장 대기 "
                    + car.getQueuedCount() + "명";
            row(elevators, elevator.getBuilding().getName() + " · " + elevator.getId(),
                    detail, Theme.ACCENT_DEEP);
        }
        elevatorCard.revalidate();
        elevatorCard.repaint();
        walkQueues.removeAll();
        if (!snapshot.getWalkMetrics().isEmpty()) {
            int walkQueued = 0;
            for (WalkMetrics metrics : snapshot.getWalkMetrics().values()) walkQueued += metrics.queued;
            row(walkQueues, snapshot.getScenarioLabel(),
                    "이동 중 인원에 보행로 진입 대기 " + walkQueued + "명 포함", Theme.MUTED);
            boolean bottleneck = false;
            for (Map.Entry<Link, WalkMetrics> entry : snapshot.getWalkMetrics().entrySet()) {
                WalkMetrics metrics = entry.getValue();
                if (metrics.queued == 0 && !(metrics.getRatio() > 1)) continue;
                bottleneck = true;
                row(walkQueues, layout.linkDisplayName(entry.getKey()),
                        metrics.getStatus() + " · 대기 " + metrics.queued + "명", Theme.HIGH);
            }
            if (!bottleneck) row(walkQueues, "모델상 병목·진입 대기 없음", "선택한 시각 기준 · 현장 미검증", Theme.MUTED);
        }
        scenarioCard.revalidate();
        scenarioCard.repaint();
        sortByFloorRatio(busy, occupancy);
        List<Link> activeStairs = new ArrayList<Link>();
        List<Link> activeWalks = new ArrayList<Link>();
        for (Link link : campus.getLinks()) {
            if (occupancy.getLinkCount(link) <= 0) continue;
            if (link.getType() == LinkType.STAIR) activeStairs.add(link);
            else if (link.getType() == LinkType.WALK) activeWalks.add(link);
        }
        sortByLinkRatio(activeStairs, occupancy);
        sortByLinkCount(activeWalks, occupancy);
        // 동일한 결과에서는 컴포넌트를 재생성하지 않아 스크롤과 레이아웃을 보존한다.
        StringBuilder signature = new StringBuilder("floors:");
        for (Floor floor : busy) signature.append(floor.getId()).append(':').append(occupancy.getFloorCount(floor)).append(';');
        signature.append("stairs:");
        for (Link link : activeStairs) signature.append(link.getName()).append(':').append(occupancy.getLinkCount(link)).append(';');
        signature.append("walks:");
        for (Link link : activeWalks) signature.append(link.getName()).append(':').append(occupancy.getLinkCount(link)).append(';');
        if (signature.toString().equals(lastDetails) && floors.getComponentCount() > 0) return;
        lastDetails = signature.toString();
        floors.removeAll(); stairs.removeAll(); walks.removeAll();
        for (int i = 0; i < Math.min(6, busy.size()); i++) {
            Floor floor = busy.get(i);
            CongestionLevel level = analyzer.analyzeFloor(floor, occupancy);
            String ratio = floor.getCapacity() > 0 ? String.format("%.1f%% · %s", analyzer.getFloorRatio(floor, occupancy) * 100, levelText(level)) : "비율 산정 불가";
            row(floors, floor.getId(), String.format("%,d / %,d명 · %s", occupancy.getFloorCount(floor), floor.getCapacity(), ratio), floor.getCapacity() > 0 ? Theme.of(level).darker() : Theme.MUTED);
        }
        if (busy.isEmpty()) row(floors, "현재 점유 중인 층이 없습니다", "선택한 시각 기준", Theme.MUTED);
        for (int i = 0; i < Math.min(6, activeStairs.size()); i++) {
            Link link = activeStairs.get(i);
            CongestionLevel level = analyzer.analyzeLink(link, occupancy);
            String detail = link.getCapacity() > 0
                    ? String.format("%,d / %,d명 · %.1f%% · %s", occupancy.getLinkCount(link), link.getCapacity(), analyzer.getLinkRatio(link, occupancy) * 100, levelText(level))
                    : String.format("이동 %,d명 · 용량 자료 없음", occupancy.getLinkCount(link));
            row(stairs, link.getName(), detail, link.getCapacity() > 0 ? Theme.of(level).darker() : Theme.MUTED);
        }
        if (activeStairs.isEmpty()) row(stairs, "현재 계단 이동 인원이 없습니다", "선택한 시각 기준 · 쉬는시간에 확인하세요", Theme.MUTED);
        for (int i = 0; i < Math.min(6, activeWalks.size()); i++) {
            Link link = activeWalks.get(i);
            String detail = String.format("이동 %,d명", occupancy.getLinkCount(link));
            if (link.getCapacity() > 0) detail += String.format(" · 용량 %,d명", link.getCapacity());
            row(walks, layout.linkDisplayName(link), detail, Theme.ACCENT_DEEP);
        }
        if (activeWalks.isEmpty()) row(walks, "현재 이동 중인 구간이 없습니다", "선택한 시각 기준", Theme.MUTED);
        revalidate(); repaint();
    }

    public Dimension getPreferredScrollableViewportSize() { return new Dimension(320, 500); }
    public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 18; }
    public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return Math.max(18, visible.height - 18); }
    public boolean getScrollableTracksViewportWidth() { return true; }
    public boolean getScrollableTracksViewportHeight() { return false; }

    private void sortByLinkRatio(List<Link> links, final Occupancy occupancy) {
        Collections.sort(links, new Comparator<Link>() {
            @Override
            public int compare(Link a, Link b) {
                return Double.compare(analyzer.getLinkRatio(b, occupancy),
                        analyzer.getLinkRatio(a, occupancy));
            }
        });
    }

    /** 보도는 용량이 미정이라 점유율이 늘 0이다. 인원 수로 세운다 (이슈 #8). */
    private void sortByLinkCount(List<Link> links, final Occupancy occupancy) {
        Collections.sort(links, new Comparator<Link>() {
            @Override
            public int compare(Link a, Link b) {
                return Integer.compare(occupancy.getLinkCount(b), occupancy.getLinkCount(a));
            }
        });
    }

    private void sortByFloorRatio(List<Floor> floors, final Occupancy occupancy) {
        Collections.sort(floors, new Comparator<Floor>() {
            @Override
            public int compare(Floor a, Floor b) {
                return Double.compare(analyzer.getFloorRatio(b, occupancy),
                        analyzer.getFloorRatio(a, occupancy));
            }
        });
    }
}
