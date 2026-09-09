package campusflow.gui;

import campusflow.model.Campus;
import campusflow.model.CongestionLevel;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationSnapshot;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 오른쪽 요약 패널.
 *
 * 캠퍼스 내 인원을 수업·대기·이동으로 나눠 보여준다. 셋을 합치면 그 시각에 캠퍼스에
 * 있는 인원이고, 쉬는시간에도 이 합계는 끊기지 않는다.
 */
public class StatsPanel extends JPanel {
    private final Campus campus;
    private final CongestionAnalyzer analyzer;
    private final int totalStudents;

    private final JLabel onCampusValue = new JLabel("0");
    private final JLabel inClassValue = new JLabel("0");
    private final JLabel waitingValue = new JLabel("0");
    private final JLabel movingValue = new JLabel("0");
    private final JLabel lowValue = new JLabel("0");
    private final JLabel mediumValue = new JLabel("0");
    private final JLabel highValue = new JLabel("0");
    private final JTextArea details = new JTextArea();

    public StatsPanel(Campus campus, CongestionAnalyzer analyzer, int totalStudents) {
        this.campus = campus;
        this.analyzer = analyzer;
        this.totalStudents = totalStudents;

        setLayout(new BorderLayout(0, 12));
        setBackground(Theme.PANEL);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, Theme.RULE),
                BorderFactory.createEmptyBorder(14, 14, 14, 14)));
        setPreferredSize(new Dimension(300, 0));

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setOpaque(false);
        top.add(sectionTitle("현재 시점"));
        top.add(Box.createVerticalStrut(6));
        top.add(buildTiles());
        top.add(Box.createVerticalStrut(14));
        top.add(sectionTitle("층 혼잡도"));
        top.add(Box.createVerticalStrut(6));
        top.add(buildLevels());

        details.setEditable(false);
        details.setLineWrap(false);
        details.setFont(Theme.mono(Font.PLAIN, 11f));
        details.setForeground(Theme.INK);
        details.setBackground(Theme.SUNKEN);
        details.setMargin(new java.awt.Insets(10, 10, 10, 10));
        JScrollPane scroll = new JScrollPane(details);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.RULE_SOFT));
        scroll.getViewport().setBackground(Theme.SUNKEN);

        JPanel bottom = new JPanel(new BorderLayout(0, 6));
        bottom.setOpaque(false);
        bottom.add(sectionTitle("통행 / 혼잡 상위 층"), BorderLayout.NORTH);
        bottom.add(scroll, BorderLayout.CENTER);

        add(top, BorderLayout.NORTH);
        add(bottom, BorderLayout.CENTER);
    }

    private JLabel sectionTitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.sans(Font.BOLD, 12f));
        label.setForeground(Theme.MUTED);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private JPanel buildTiles() {
        JPanel tiles = new JPanel(new GridLayout(2, 2, 6, 6));
        tiles.setOpaque(false);
        tiles.setAlignmentX(Component.LEFT_ALIGNMENT);
        tiles.setMaximumSize(new Dimension(Integer.MAX_VALUE, 132));
        tiles.add(tile("캠퍼스 내 인원", onCampusValue, Theme.INK));
        tiles.add(tile("수업 중", inClassValue, Theme.INK));
        tiles.add(tile("대기 중", waitingValue, Theme.INK));
        tiles.add(tile("이동 중", movingValue, Theme.ACCENT_DEEP));
        return tiles;
    }

    private JPanel tile(String caption, JLabel value, Color valueColor) {
        JPanel panel = new JPanel(new BorderLayout(0, 2));
        panel.setBackground(Theme.SUNKEN);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.RULE_SOFT),
                BorderFactory.createEmptyBorder(7, 9, 7, 9)));
        JLabel title = new JLabel(caption);
        title.setFont(Theme.sans(Font.PLAIN, 11f));
        title.setForeground(Theme.MUTED);
        value.setFont(Theme.mono(Font.BOLD, 17f));
        value.setForeground(valueColor);
        panel.add(title, BorderLayout.NORTH);
        panel.add(value, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildLevels() {
        JPanel levels = new JPanel(new GridLayout(1, 3, 5, 0));
        levels.setOpaque(false);
        levels.setAlignmentX(Component.LEFT_ALIGNMENT);
        levels.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        levels.add(levelChip("LOW", lowValue, Theme.LOW, Theme.LOW_WASH));
        levels.add(levelChip("MEDIUM", mediumValue, Theme.MEDIUM, Theme.MEDIUM_WASH));
        levels.add(levelChip("HIGH", highValue, Theme.HIGH, Theme.HIGH_WASH));
        return levels;
    }

    private JPanel levelChip(String caption, JLabel value, Color line, Color wash) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(wash);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(line),
                BorderFactory.createEmptyBorder(5, 4, 5, 4)));
        value.setFont(Theme.mono(Font.BOLD, 15f));
        value.setForeground(line);
        value.setHorizontalAlignment(JLabel.CENTER);
        JLabel title = new JLabel(caption, JLabel.CENTER);
        title.setFont(Theme.sans(Font.PLAIN, 10f));
        title.setForeground(line);
        panel.add(value, BorderLayout.CENTER);
        panel.add(title, BorderLayout.SOUTH);
        return panel;
    }

    public void update(SimulationSnapshot snapshot) {
        Occupancy occupancy = snapshot.getOccupancy();
        int onCampus = snapshot.getInClassCount() + snapshot.getWaitingCount()
                + snapshot.getMovingCount();

        onCampusValue.setText(onCampus + " / " + totalStudents);
        inClassValue.setText(String.valueOf(snapshot.getInClassCount()));
        waitingValue.setText(String.valueOf(snapshot.getWaitingCount()));
        movingValue.setText(String.valueOf(snapshot.getMovingCount()));

        int low = 0;
        int medium = 0;
        int high = 0;
        for (Floor floor : campus.getFloors()) {
            // 강의동만 센다. 생활관·정류장 노드는 정원이 0이라 늘 LOW 로 잡혀
            // 같이 세면 여유 층 수가 부풀려진다.
            if (!floor.getBuilding().isLecture()) continue;
            CongestionLevel level = analyzer.analyzeFloor(floor, occupancy);
            if (level == CongestionLevel.LOW) low++;
            else if (level == CongestionLevel.MEDIUM) medium++;
            else high++;
        }
        lowValue.setText(String.valueOf(low));
        mediumValue.setText(String.valueOf(medium));
        highValue.setText(String.valueOf(high));

        details.setText(buildDetails(snapshot, occupancy));
        details.setCaretPosition(0);
    }

    private String buildDetails(SimulationSnapshot snapshot, Occupancy occupancy) {
        StringBuilder builder = new StringBuilder();

        // 계단과 보도를 나눈다. 등교 시간대에는 보도 통행량이 계단을 압도해서
        // 한 목록에 두면 계단 병목이 밀려난다. 보도는 용량이 미정이라(이슈 #8)
        // 점유율로 정렬할 수 없어 인원 수로 세운다.
        List<Link> stairs = new ArrayList<Link>();
        List<Link> walks = new ArrayList<Link>();
        for (Link link : campus.getLinks()) {
            if (occupancy.getLinkCount(link) <= 0) continue;
            if (link.getType() == LinkType.STAIR) {
                stairs.add(link);
            } else {
                walks.add(link);
            }
        }
        sortByLinkRatio(stairs, occupancy);
        sortByLinkCount(walks, occupancy);

        builder.append("■ 계단 통행");
        if (stairs.isEmpty()) {
            builder.append("\n  이동 중인 구간 없음\n");
        } else {
            builder.append(" (").append(stairs.size()).append("개 구간)\n");
            for (int i = 0; i < Math.min(8, stairs.size()); i++) {
                Link link = stairs.get(i);
                builder.append(String.format("  %-16s %3d/%-3d %3d%%%n",
                        link.getName(), occupancy.getLinkCount(link), link.getCapacity(),
                        Math.round(analyzer.getLinkRatio(link, occupancy) * 100)));
            }
        }

        builder.append("\n■ 보도 통행");
        if (walks.isEmpty()) {
            builder.append("\n  이동 중인 구간 없음\n");
        } else {
            builder.append(" (").append(walks.size()).append("개 구간 · 용량 미정)\n");
            for (int i = 0; i < Math.min(8, walks.size()); i++) {
                Link link = walks.get(i);
                builder.append(String.format("  %-22s %4d명%n",
                        link.getName(), occupancy.getLinkCount(link)));
            }
        }

        // 강의동만 본다. 생활관·정류장 노드는 정원이 0이라 점유율이 늘 0이고,
        // 섞이면 실제로 붐비는 강의실 층이 목록에서 밀려난다.
        List<Floor> busy = new ArrayList<Floor>();
        for (Floor floor : campus.getFloors()) {
            if (!floor.getBuilding().isLecture()) continue;
            if (occupancy.getFloorCount(floor) > 0) {
                busy.add(floor);
            }
        }
        sortByFloorRatio(busy, occupancy);

        builder.append("\n■ 혼잡 상위 층\n");
        if (busy.isEmpty()) {
            builder.append("  수업 없음\n");
        } else {
            for (int i = 0; i < Math.min(12, busy.size()); i++) {
                Floor floor = busy.get(i);
                builder.append(String.format("  %-12s %4d/%-4d %3d%%%n",
                        floor.getId(), occupancy.getFloorCount(floor), floor.getCapacity(),
                        Math.round(analyzer.getFloorRatio(floor, occupancy) * 100)));
            }
        }

        if (!snapshot.getMovementLogs().isEmpty()) {
            builder.append("\n■ 이동 로그\n");
            for (int i = 0; i < Math.min(12, snapshot.getMovementLogs().size()); i++) {
                builder.append("  ").append(snapshot.getMovementLogs().get(i)).append("\n");
            }
        }
        return builder.toString();
    }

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
