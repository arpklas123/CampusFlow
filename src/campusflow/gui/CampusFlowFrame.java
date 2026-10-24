package campusflow.gui;

import campusflow.io.ReportGenerator;
import campusflow.model.Building;
import campusflow.model.CampusLayout;
import campusflow.model.Days;
import campusflow.model.Schedule;
import campusflow.simulation.DaySeries;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;

/**
 * 메인 창.
 *
 * 화면 설계는 {@code docs/mockup.html} 을 따른다. 전환축은 집계 단위 하나뿐이다 —
 * 건물 뷰와 층 뷰로 같은 시점을 비교한다. 수업과 이동을 별도 화면으로 나누지 않는다.
 */
public class CampusFlowFrame extends JFrame {
    /** 재생 한 번에 넘기는 캠퍼스 시간(분). */
    private static final int STEP_MINUTES = 1;

    private static final int[] SPEEDS = {1, 4, 12};

    private final SimulationEngine engine;
    private final CampusMapPanel mapPanel;
    private final FloorStackPanel floorPanel;
    private final StatsPanel statsPanel;
    private final TimelinePanel timelinePanel;
    private final JScrollPane floorScroll;
    private final CardLayout stageLayout = new CardLayout();
    private final JPanel stage = new JPanel(stageLayout);

    private final JLabel dayLabel = new JLabel();
    private final JLabel timeLabel = new JLabel();
    private final JLabel clockLabel = new JLabel();
    private final JLabel phaseLabel = new JLabel();
    private final JLabel peakLabel = new JLabel();
    private final JButton playButton;
    private final JButton speedButton;
    private final JButton backButton;
    private final Map<String, ViewButton> dayButtons = new HashMap<String, ViewButton>();
    private final Map<String, ViewButton> viewButtons = new HashMap<String, ViewButton>();
    private final Map<String, DaySeries> seriesCache = new HashMap<String, DaySeries>();
    private final Set<String> pendingSeries = new HashSet<String>();

    private final Timer timer;
    private final Timer clockTimer;
    private String currentDay = Days.MONDAY;
    private int currentMinutes;
    private String mode = "map";
    private int speedIndex = 1;
    private SimulationSnapshot snapshot;

    public CampusFlowFrame(SimulationEngine engine, CampusLayout layout) {
        super("CampusFlow — 시간표 기반 캠퍼스 혼잡도 시뮬레이션");
        this.engine = engine;
        this.currentMinutes = engine.getDayStartMinutes();

        this.mapPanel = new CampusMapPanel(engine.getCampus(), layout,
                engine.getCongestionAnalyzer());
        this.floorPanel = new FloorStackPanel(engine.getCampus(), engine.getCongestionAnalyzer());
        this.statsPanel = new StatsPanel(engine.getCampus(), engine.getCongestionAnalyzer(),
                engine.getStudents().size());
        this.timelinePanel = new TimelinePanel();
        this.floorScroll = new JScrollPane(floorPanel);
        this.playButton = new RoundedButton("재생", true);
        this.speedButton = new RoundedButton(SPEEDS[speedIndex] + "×", false);
        this.backButton = new RoundedButton("← 전체 건물", false);

        this.timer = new Timer(200 / SPEEDS[speedIndex], new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                step(STEP_MINUTES);
            }
        });
        final SimpleDateFormat clockFormat = new SimpleDateFormat("HH:mm:ss");
        clockLabel.setText("현재 시각 " + clockFormat.format(new Date()));
        this.clockTimer = new Timer(1000, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                clockLabel.setText("현재 시각 " + clockFormat.format(new Date()));
            }
        });

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                stopTimers();
            }
        });
        setLayout(new BorderLayout());
        getContentPane().setBackground(Theme.GROUND);
        buildLayout();
        wireActions();

        refresh();
        requestSeries(currentDay);
        setMinimumSize(new Dimension(1180, 760));
        pack();
        setLocationRelativeTo(null);
        clockTimer.start();
    }

    private void stopTimers() {
        timer.stop();
        clockTimer.stop();
    }

    @Override
    public void dispose() {
        stopTimers();
        super.dispose();
    }

    // ────────────────────────────── 구성

    private void buildLayout() {
        add(buildTopBar(), BorderLayout.NORTH);

        floorScroll.setBorder(BorderFactory.createEmptyBorder());
        floorScroll.getVerticalScrollBar().setUnitIncrement(18);
        floorScroll.getViewport().setBackground(Theme.GROUND);

        stage.add(mapPanel, "map");
        stage.add(floorScroll, "floor");
        stage.setBorder(BorderFactory.createEmptyBorder(10, 12, 12, 0));
        stage.setOpaque(false);

        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.add(buildTimelineBar(), BorderLayout.NORTH);
        center.add(stage, BorderLayout.CENTER);

        add(center, BorderLayout.CENTER);
        add(statsPanel, BorderLayout.EAST);
    }

    private JPanel buildTopBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 8));
        bar.setBackground(Theme.PANEL);
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.RULE));

        JLabel brand = new JLabel("CampusFlow");
        brand.setFont(Theme.sans(Font.BOLD, 15f));
        brand.setForeground(Theme.INK);
        clockLabel.setFont(Theme.mono(Font.PLAIN, 12f));
        clockLabel.setForeground(Theme.MUTED);
        bar.add(clockLabel);
        bar.add(brand);
        bar.add(Box.createHorizontalStrut(6));

        bar.add(buildViewSwitch());
        bar.add(Box.createHorizontalStrut(10));

        dayLabel.setFont(Theme.sans(Font.BOLD, 15f));
        dayLabel.setForeground(Theme.ACCENT_DEEP);
        dayLabel.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        dayLabel.setOpaque(true);
        dayLabel.setBackground(Theme.ACCENT_WASH);
        timeLabel.setFont(Theme.mono(Font.BOLD, 22f));
        timeLabel.setForeground(Theme.INK);
        phaseLabel.setFont(Theme.mono(Font.PLAIN, 11f));
        phaseLabel.setForeground(Theme.MUTED);
        bar.add(dayLabel);
        bar.add(timeLabel);
        bar.add(phaseLabel);
        bar.add(Box.createHorizontalStrut(10));

        bar.add(buildDaySwitch());
        bar.add(Box.createHorizontalStrut(10));

        bar.add(new RoundedButton("◀", false) {{
            addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    setPlaying(false);
                    step(-STEP_MINUTES);
                }
            });
        }});
        bar.add(playButton);
        bar.add(new RoundedButton("▶", false) {{
            addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    setPlaying(false);
                    step(STEP_MINUTES);
                }
            });
        }});
        bar.add(speedButton);
        bar.add(new RoundedButton("결과 저장", false) {{
            addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    saveResult();
                }
            });
        }});

        backButton.setVisible(false);
        bar.add(backButton);
        return bar;
    }

    private JPanel buildViewSwitch() {
        JPanel group = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        group.setOpaque(false);
        group.add(makeViewButton("map", "건물 뷰"));
        group.add(makeViewButton("floor", "층 뷰"));
        return group;
    }

    private ViewButton makeViewButton(final String key, String text) {
        ViewButton button = new ViewButton(text);
        button.setActive(key.equals(mode));
        button.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                setMode(key);
            }
        });
        viewButtons.put(key, button);
        return button;
    }

    private JPanel buildDaySwitch() {
        JPanel group = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        group.setOpaque(false);
        for (final String day : Days.all()) {
            ViewButton button = new ViewButton(day);
            button.setActive(day.equals(currentDay));
            button.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    setDay(day);
                }
            });
            dayButtons.put(day, button);
            group.add(button);
        }
        return group;
    }

    private JPanel buildTimelineBar() {
        JPanel wrap = new JPanel(new BorderLayout(0, 4));
        wrap.setBackground(Theme.PANEL);
        wrap.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.RULE),
                BorderFactory.createEmptyBorder(8, 12, 10, 12)));

        peakLabel.setFont(Theme.mono(Font.PLAIN, 11f));
        peakLabel.setForeground(Theme.FAINT);
        wrap.add(peakLabel, BorderLayout.NORTH);
        wrap.add(timelinePanel, BorderLayout.CENTER);
        return wrap;
    }

    private void wireActions() {
        playButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                setPlaying(!timer.isRunning());
            }
        });
        speedButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                speedIndex = (speedIndex + 1) % SPEEDS.length;
                speedButton.setText(SPEEDS[speedIndex] + "×");
                timer.setDelay(200 / SPEEDS[speedIndex]);
            }
        });
        backButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                floorPanel.setFocused(null);
                backButton.setVisible(false);
            }
        });
        mapPanel.setBuildingListener(new CampusMapPanel.BuildingListener() {
            @Override
            public void onBuildingSelected(Building building) {
                floorPanel.setFocused(building);
                setMode("floor");
            }
        });
        timelinePanel.setSeekListener(new TimelinePanel.SeekListener() {
            @Override
            public void onSeek(int minutes) {
                setPlaying(false);
                currentMinutes = minutes;
                refresh();
            }
        });
    }

    // ────────────────────────────── 동작

    private void setMode(String next) {
        mode = next;
        stageLayout.show(stage, mode);
        for (Map.Entry<String, ViewButton> entry : viewButtons.entrySet()) {
            entry.getValue().setActive(entry.getKey().equals(mode));
        }
        backButton.setVisible("floor".equals(mode) && floorPanel.getFocused() != null);
    }

    private void setDay(String day) {
        currentDay = day;
        for (Map.Entry<String, ViewButton> entry : dayButtons.entrySet()) {
            entry.getValue().setActive(entry.getKey().equals(day));
        }
        timelinePanel.setSeries(seriesCache.get(day));
        refresh();
        requestSeries(day);
    }

    private void setPlaying(boolean playing) {
        if (playing) {
            timer.start();
        } else {
            timer.stop();
        }
        playButton.setText(playing ? "일시정지" : "재생");
    }

    private void step(int minutes) {
        currentMinutes += minutes;
        if (currentMinutes > engine.getDayEndMinutes()) {
            currentMinutes = engine.getDayStartMinutes();
            setDay(Days.next(currentDay));
            return;
        }
        if (currentMinutes < engine.getDayStartMinutes()) {
            currentMinutes = engine.getDayEndMinutes();
            setDay(Days.previous(currentDay));
            return;
        }
        refresh();
    }

    private void refresh() {
        snapshot = engine.snapshotAt(currentDay, currentMinutes);

        dayLabel.setText(currentDay);
        timeLabel.setText(Schedule.formatTime(currentMinutes));
        phaseLabel.setText(snapshot.getMovingCount() > 0 ? "쉬는시간 이동"
                : (snapshot.getInClassCount() > 0 ? "수업 중" : ""));

        mapPanel.setSnapshot(snapshot);
        floorPanel.setSnapshot(snapshot);
        statsPanel.update(snapshot);
        timelinePanel.setCurrentMinutes(currentMinutes);
        backButton.setVisible("floor".equals(mode) && floorPanel.getFocused() != null);
    }

    /**
     * 하루 추이를 배경에서 계산한다.
     *
     * 800분이 넘는 하루를 1분 단위로 훑으면 2초 가까이 걸린다. 화면이 멈추면 안 되므로
     * 배경 스레드에서 계산하고 끝나면 타임라인에 넣는다.
     */
    private void requestSeries(final String day) {
        if (seriesCache.containsKey(day)) {
            timelinePanel.setSeries(seriesCache.get(day));
            updatePeakLabel(seriesCache.get(day));
            return;
        }
        timelinePanel.setSeries(null);
        peakLabel.setText(day + "요일 추이를 계산하는 중...");
        if (!pendingSeries.add(day)) return;

        new SwingWorker<DaySeries, Void>() {
            @Override
            protected DaySeries doInBackground() {
                return DaySeries.compute(engine, day);
            }

            @Override
            protected void done() {
                try {
                    DaySeries computed = get();
                    seriesCache.put(day, computed);
                    if (day.equals(currentDay)) {
                        timelinePanel.setSeries(computed);
                        updatePeakLabel(computed);
                    }
                } catch (Exception exception) {
                    if (day.equals(currentDay)) {
                        peakLabel.setText("추이 계산 실패: " + exception.getMessage());
                    }
                } finally {
                    pendingSeries.remove(day);
                }
            }
        }.execute();
    }

    private void updatePeakLabel(DaySeries series) {
        int index = series.getPeakMovingMinute() - series.getStartMinutes();
        peakLabel.setText(String.format(
                "면적 = 캠퍼스 내 인원(수업+대기) · 선 = 이동 인원      %s요일 최대 이동 %s · %d명",
                series.getDay(), Schedule.formatTime(series.getPeakMovingMinute()),
                series.getMovingAt(index)));
    }

    private void saveResult() {
        try {
            File file = new ReportGenerator().save(new File("reports"), snapshot,
                    engine.getCampus(), engine.getCongestionAnalyzer());
            JOptionPane.showMessageDialog(this, "결과가 저장되었습니다.\n" + file.getAbsolutePath());
        } catch (Exception exception) {
            JOptionPane.showMessageDialog(this, "결과 저장 실패: " + exception.getMessage(),
                    "오류", JOptionPane.ERROR_MESSAGE);
        }
    }

    // ────────────────────────────── 버튼

    /** 선택 상태를 갖는 세그먼트 버튼. 요일과 뷰 전환에 쓴다. */
    private static class ViewButton extends JButton {
        private boolean selected;

        ViewButton(String text) {
            super(text);
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.sans(Font.BOLD, 12f));
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            setMargin(new Insets(6, 12, 6, 12));
        }

        void setActive(boolean value) {
            this.selected = value;
            setForeground(value ? Color.WHITE : Theme.MUTED);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (selected) {
                g.setColor(Theme.ACCENT);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            } else if (getModel().isRollover()) {
                g.setColor(Theme.RULE_SOFT);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            }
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
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.sans(Font.BOLD, 12f));
            setForeground(primary ? Color.WHITE : Theme.INK);
            setBorder(BorderFactory.createEmptyBorder(7, 13, 7, 13));
            setMargin(new Insets(7, 13, 7, 13));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = primary ? Theme.ACCENT : Theme.SUNKEN;
            if (getModel().isRollover()) {
                fill = primary ? Theme.ACCENT_DEEP : Theme.ACCENT_WASH;
            }
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            if (!primary) {
                g.setColor(Theme.RULE);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
