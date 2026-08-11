package campusflow.gui;

import campusflow.io.ReportGenerator;
import campusflow.model.CongestionLevel;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.Schedule;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;

public class CampusFlowFrame extends JFrame {
    private static final Color APP_BACKGROUND = new Color(236, 244, 251);
    private static final Color SURFACE = new Color(255, 255, 255);
    private static final Color SURFACE_ALT = new Color(248, 251, 255);
    private static final Color BORDER = new Color(211, 224, 238);
    private static final Color TEXT = new Color(31, 41, 55);
    private static final Color MUTED_TEXT = new Color(93, 108, 126);
    private static final Color PRIMARY = new Color(47, 111, 237);
    private static final Color PRIMARY_HOVER = new Color(36, 92, 205);

    /**
     * 한 틱에 진행하는 캠퍼스 시간(분).
     *
     * 이동은 쉬는시간 앞쪽 몇 분에 몰려 일어나고 한 번에 1분 안팎이면 끝난다.
     * 간격이 10분이면 그 구간을 통째로 건너뛰어 이동이 화면에 잡히지 않는다.
     */
    private static final int STEP_MINUTES = 5;

    private final SimulationEngine engine;
    private final CampusMapPanel mapPanel;
    private final JLabel timeLabel = new JLabel();
    private final JLabel summaryLabel = new JLabel();
    private final JTextArea logArea = new JTextArea(10, 30);
    private final Timer timer;
    private SimulationSnapshot snapshot;

    public CampusFlowFrame(SimulationEngine engine) {
        super("CampusFlow - 시간표 기반 캠퍼스 혼잡도 시뮬레이션");
        this.engine = engine;
        this.mapPanel = new CampusMapPanel(engine.getCampus(), engine.getCongestionAnalyzer());
        this.timer = new Timer(1000, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                runNextStep();
            }
        });

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(10, 10));
        getContentPane().setBackground(APP_BACKGROUND);
        buildLayout();

        snapshot = engine.snapshot();
        refreshView();
        pack();
        setMinimumSize(new Dimension(1100, 680));
        setLocationRelativeTo(null);
    }

    private void buildLayout() {
        JScrollPane mapScroll = new JScrollPane(mapPanel);
        mapScroll.setBorder(BorderFactory.createLineBorder(BORDER));
        mapScroll.getVerticalScrollBar().setUnitIncrement(16);
        mapScroll.getViewport().setBackground(SURFACE_ALT);

        JPanel mapWrap = new JPanel(new BorderLayout());
        mapWrap.setOpaque(false);
        mapWrap.setBorder(BorderFactory.createEmptyBorder(14, 14, 0, 0));
        mapWrap.add(mapScroll, BorderLayout.CENTER);

        JPanel sideWrap = new JPanel(new BorderLayout());
        sideWrap.setOpaque(false);
        sideWrap.setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 14));
        sideWrap.add(createSidePanel(), BorderLayout.CENTER);

        JPanel controlWrap = new JPanel(new BorderLayout());
        controlWrap.setOpaque(false);
        controlWrap.setBorder(BorderFactory.createEmptyBorder(0, 14, 14, 14));
        controlWrap.add(createControlPanel(), BorderLayout.CENTER);

        add(mapWrap, BorderLayout.CENTER);
        add(sideWrap, BorderLayout.EAST);
        add(controlWrap, BorderLayout.SOUTH);
    }

    private JPanel createSidePanel() {
        JPanel side = new RoundedPanel(new BorderLayout(12, 12), SURFACE);
        side.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        side.setPreferredSize(new Dimension(330, 0));

        JPanel status = new RoundedPanel(new GridLayout(2, 1, 4, 4), SURFACE_ALT);
        status.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        timeLabel.setFont(timeLabel.getFont().deriveFont(Font.BOLD, 16f));
        timeLabel.setForeground(TEXT);
        summaryLabel.setFont(summaryLabel.getFont().deriveFont(Font.PLAIN, 12f));
        summaryLabel.setForeground(MUTED_TEXT);
        status.add(timeLabel);
        status.add(summaryLabel);

        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        logArea.setForeground(TEXT);
        logArea.setBackground(SURFACE_ALT);
        logArea.setMargin(new Insets(12, 12, 12, 12));
        JScrollPane scrollPane = new JScrollPane(logArea);
        scrollPane.setBorder(BorderFactory.createLineBorder(BORDER));
        scrollPane.getViewport().setBackground(SURFACE_ALT);

        JLabel logTitle = new JLabel("병목 구간 / 이동 로그");
        logTitle.setFont(logTitle.getFont().deriveFont(Font.BOLD, 14f));
        logTitle.setForeground(TEXT);
        JPanel logPanel = new JPanel(new BorderLayout(0, 8));
        logPanel.setOpaque(false);
        logPanel.add(logTitle, BorderLayout.NORTH);
        logPanel.add(scrollPane, BorderLayout.CENTER);

        side.add(status, BorderLayout.NORTH);
        side.add(logPanel, BorderLayout.CENTER);
        return side;
    }

    private JPanel createControlPanel() {
        JPanel controls = new RoundedPanel(new FlowLayout(FlowLayout.CENTER, 10, 12), SURFACE);
        controls.setBorder(BorderFactory.createEmptyBorder(2, 12, 2, 12));

        JButton startButton = new RoundedButton("시작", true);
        JButton pauseButton = new RoundedButton("일시정지", false);
        JButton nextButton = new RoundedButton("다음 시간(+" + STEP_MINUTES + "분)", false);
        JButton saveButton = new RoundedButton("결과 저장", false);

        startButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                timer.start();
            }
        });
        pauseButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                timer.stop();
            }
        });
        nextButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                runNextStep();
            }
        });
        saveButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                saveResult();
            }
        });

        controls.add(startButton);
        controls.add(pauseButton);
        controls.add(nextButton);
        controls.add(saveButton);
        return controls;
    }

    private void runNextStep() {
        snapshot = engine.advance(STEP_MINUTES);
        refreshView();
    }

    private void refreshView() {
        timeLabel.setText("현재 시간: " + snapshot.getDay() + " "
                + Schedule.formatTime(snapshot.getTimeMinutes()));
        summaryLabel.setText(buildSummaryText());
        logArea.setText(buildLogText());
        logArea.setCaretPosition(0);
        mapPanel.setSnapshot(snapshot);
    }

    private String buildSummaryText() {
        Occupancy occupancy = snapshot.getOccupancy();
        CongestionAnalyzer analyzer = engine.getCongestionAnalyzer();
        int low = 0;
        int medium = 0;
        int high = 0;
        for (Floor floor : engine.getCampus().getFloors()) {
            CongestionLevel level = analyzer.analyzeFloor(floor, occupancy);
            if (level == CongestionLevel.LOW) low++;
            else if (level == CongestionLevel.MEDIUM) medium++;
            else high++;
        }
        return "수업 " + snapshot.getInClassCount() + "명 · 이동 " + snapshot.getMovingCount()
                + "명   |   층 LOW " + low + " / MED " + medium + " / HIGH " + high;
    }

    private String buildLogText() {
        StringBuilder builder = new StringBuilder();
        Occupancy occupancy = snapshot.getOccupancy();
        CongestionAnalyzer analyzer = engine.getCongestionAnalyzer();

        if (snapshot.getBottlenecks().isEmpty()) {
            builder.append("병목 구간: 없음\n\n");
        } else {
            builder.append("병목 구간 ").append(snapshot.getBottlenecks().size()).append("곳\n");
            int shown = 0;
            for (Link link : snapshot.getBottlenecks()) {
                builder.append("- ").append(link.getName()).append(" ")
                        .append(occupancy.getLinkCount(link)).append("/").append(link.getCapacity())
                        .append(" (").append(Math.round(analyzer.getLinkRatio(link, occupancy) * 100))
                        .append("%)\n");
                if (++shown >= 12) {
                    builder.append("... 이하 생략\n");
                    break;
                }
            }
            builder.append("\n");
        }

        builder.append("이동 로그\n");
        if (snapshot.getMovementLogs().isEmpty()) {
            builder.append("- 이동 중인 학생 없음\n");
        }
        for (String log : snapshot.getMovementLogs()) {
            builder.append("- ").append(log).append("\n");
        }
        return builder.toString();
    }

    private void saveResult() {
        try {
            ReportGenerator generator = new ReportGenerator();
            File file = generator.save(new File("reports"), snapshot,
                    engine.getCampus(), engine.getCongestionAnalyzer());
            JOptionPane.showMessageDialog(this, "결과가 저장되었습니다.\n" + file.getAbsolutePath());
        } catch (Exception exception) {
            JOptionPane.showMessageDialog(this, "결과 저장 실패: " + exception.getMessage(),
                    "오류", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static class RoundedPanel extends JPanel {
        private final Color fill;

        RoundedPanel(java.awt.LayoutManager layout, Color fill) {
            super(layout);
            this.fill = fill;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
            g.setColor(BORDER);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static class RoundedButton extends JButton {
        private final boolean primary;

        RoundedButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(getFont().deriveFont(Font.BOLD, 13f));
            setForeground(primary ? Color.WHITE : TEXT);
            setBorder(BorderFactory.createEmptyBorder(9, 16, 9, 16));
            setMargin(new Insets(9, 16, 9, 16));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = primary ? PRIMARY : SURFACE_ALT;
            if (getModel().isRollover()) {
                fill = primary ? PRIMARY_HOVER : new Color(238, 244, 250);
            }
            if (getModel().isPressed()) {
                fill = primary ? new Color(29, 78, 190) : new Color(226, 236, 247);
            }
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            if (!primary) {
                g.setColor(BORDER);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
